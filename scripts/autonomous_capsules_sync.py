#!/usr/bin/env python3
"""
autonomous_capsules_sync.py — WHO clinical capsules → Cloudflare KV
===================================================================

Runs weekly on GitHub Actions. For each target disease it:

  1. crawls the WHO page with Crawl4AI (full render, `wait_until="networkidle"`);
  2. asks Gemini to fill the hospital's **four quadrants** as JSON, under a schema the
     model cannot deviate from;
  3. **verifies every clinical claim against the crawled text before it is allowed into
     the payload** (see "The evidence gate" below);
  4. PUTs the capsule into Cloudflare KV at `{prefix}{disease}`.

The evidence gate
-----------------
A language model asked for a dosing table it was never given will invent one, confidently,
with a plausible milligram figure. That is the one failure mode this script must not have,
because the payload is read by clinicians.

So the prompt demands a **verbatim `source_quote` for every dosing row and every warning**,
and this script then checks that the quote really occurs in the crawled page (after NFKC +
whitespace normalisation, so a line break in a Markdown table is not a false negative).
A row whose quote cannot be found is **dropped, counted and named in the run summary** —
not silently repaired.

WHO *fact sheets* — the default sources — carry almost no dosing. Therefore a healthy run
of this script today produces monographs, warnings and references with an **empty dosing
quadrant**. That is the correct result, not a bug: add a dosing-bearing WHO guideline page
with `--extra-source malaria=https://...` and the quadrant fills itself, still quote-gated.

Two more things the model is not trusted with:

  * `quadrant_4_references` is built by this script from the URLs it actually fetched —
    models fabricate citations, and a fabricated DOI in a hospital reference list is worse
    than no reference list;
  * the payload carries `review.status = "AUTOMATED_UNREVIEWED"`, `provenance` (URLs,
    SHA-256 of the fetched text, model name, prompt version) and `generated_at`. Nothing
    downstream can mistake this for content a human approved.

Usage
-----
    python scripts/autonomous_capsules_sync.py --dry-run            # crawl + generate, write ./out only
    python scripts/autonomous_capsules_sync.py                      # + PUT to Cloudflare KV
    python scripts/autonomous_capsules_sync.py --only malaria,tuberculosis
    python scripts/autonomous_capsules_sync.py --self-test          # offline wiring check, no network
    python scripts/autonomous_capsules_sync.py --extra-source malaria=https://www.who.int/...

Exit codes: 0 all capsules synced · 1 at least one disease failed · 2 configuration error.

Dependencies: `requests` always; `crawl4ai` for real runs (imported inside the scraper so
that `--self-test` and the repository's verification suite run without Playwright).
"""

from __future__ import annotations

import argparse
import asyncio
import hashlib
import json
import logging
import os
import random
import re
import sys
import time
import unicodedata
import urllib.parse
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any, Iterable, Mapping, Sequence

try:  # `requests` is installed by the workflow; --self-test must still run without it
    import requests
except ImportError:  # pragma: no cover - exercised on a bare interpreter
    requests = None  # type: ignore[assignment]

LOG = logging.getLogger("capsules")

# --------------------------------------------------------------------------------------
# Contract constants — changing any of these changes what the app receives.
# --------------------------------------------------------------------------------------

SCHEMA_VERSION = "alanhar.clinical_capsule/1"
PROMPT_VERSION = "who-capsule-v4"

QUADRANTS = (
    "quadrant_1_monograph",
    "quadrant_2_dosing",
    "quadrant_3_warnings",
    "quadrant_4_references",
)

GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
GEMINI_GENERATE = GEMINI_BASE + "/models/{model}:generateContent"
GEMINI_LIST = GEMINI_BASE + "/models"

#: Tried in order when `GEMINI_MODEL` is unset and model discovery fails. `gemini-1.5-flash`
#: is deliberately absent: it was shut down on 2025-09-29 and every call to it now returns
#: HTTP 404, which is why this script discovers the model at runtime instead of pinning one.
FALLBACK_MODELS = ("gemini-2.5-flash", "gemini-2.0-flash")

CF_KV_VALUE = (
    "https://api.cloudflare.com/client/v4/accounts/{account}/storage/kv/namespaces/{namespace}/values/{key}"
)

#: Cloudflare KV rejects values above 25 MiB; a capsule is ~10 KB, so this is a tripwire,
#: not a limit anyone should reach.
KV_MAX_VALUE_BYTES = 25 * 1024 * 1024

#: Gemini's context is large, but WHO pages repeat navigation chrome. Truncating the corpus
#: keeps the request cheap and deterministic; the head of a WHO page holds the content.
MAX_SOURCE_CHARS = 180_000

REQUIRED_ENV = ("GEMINI_API_KEY", "CF_ACCOUNT_ID", "CF_KV_NAMESPACE_ID", "CF_API_TOKEN")


# --------------------------------------------------------------------------------------
# WHO targets. One fact sheet per disease, as specified. `family` uses the exact names of
# the app's ClinicalTopicFamily enum so a later ingestion path does not need a translation
# table (and verification/knowledge_pipeline_check.py can prove the two agree).
# --------------------------------------------------------------------------------------

WHO = "https://www.who.int/news-room/fact-sheets/detail/"


@dataclass(frozen=True)
class Target:
    key: str
    title_en: str
    title_ar: str
    family: str
    sources: tuple[str, ...]
    clinical_focus: str


def _fact(slug: str) -> str:
    return WHO + slug


WHO_TARGETS: dict[str, Target] = {
    "hypertension": Target(
        key="hypertension",
        title_en="Hypertension",
        title_ar="ارتفاع ضغط الدم",
        family="CARDIAC",
        sources=(_fact("hypertension"),),
        clinical_focus="diagnosis thresholds, blood-pressure targets and non-drug management",
    ),
    "diabetes": Target(
        key="diabetes",
        title_en="Diabetes mellitus",
        title_ar="الداء السكري",
        family="ENDOCRINE_METABOLIC",
        sources=(_fact("diabetes"),),
        clinical_focus="diagnostic criteria, glycaemic targets and complications screening",
    ),
    "asthma": Target(
        key="asthma",
        title_en="Asthma",
        title_ar="الربو",
        family="RESPIRATORY",
        sources=(_fact("asthma"),),
        clinical_focus="severity classification, inhaler strategy and acute exacerbation care",
    ),
    "pneumonia": Target(
        key="pneumonia",
        title_en="Pneumonia",
        title_ar="الالتهاب الرئوي",
        family="RESPIRATORY",
        sources=(_fact("pneumonia"),),
        clinical_focus="clinical diagnosis, danger signs and referral thresholds in children",
    ),
    "tuberculosis": Target(
        key="tuberculosis",
        title_en="Tuberculosis",
        title_ar="السل",
        family="INFECTIOUS",
        sources=(_fact("tuberculosis"),),
        clinical_focus="case finding, regimen structure and drug-resistance concepts",
    ),
    "malaria": Target(
        key="malaria",
        title_en="Malaria",
        title_ar="الملاريا",
        family="INFECTIOUS",
        sources=(_fact("malaria"),),
        clinical_focus="parasitological diagnosis, severe-malaria danger signs and treatment policy",
    ),
    "cholera": Target(
        key="cholera",
        title_en="Cholera",
        title_ar="الكوليرا",
        family="INFECTIOUS",
        sources=(_fact("cholera"),),
        clinical_focus="rehydration strategy, case definitions and outbreak response",
    ),
}


# --------------------------------------------------------------------------------------
# Gemini response schema. Enforced server-side via `responseSchema`, so a malformed answer
# is a protocol failure rather than something to parse defensively.
# --------------------------------------------------------------------------------------

_DOSING_ITEM = {
    "type": "object",
    "properties": {
        "drug": {"type": "string"},
        "indication": {"type": "string"},
        "adult_dose": {"type": "string"},
        "paediatric_dose": {"type": "string"},
        "route": {"type": "string"},
        "duration": {"type": "string"},
        "source_quote": {"type": "string"},
        "source_url": {"type": "string"},
    },
    "required": [
        "drug",
        "indication",
        "adult_dose",
        "paediatric_dose",
        "route",
        "duration",
        "source_quote",
        "source_url",
    ],
}

_WARNING_ITEM = {
    "type": "object",
    "properties": {
        "topic": {"type": "string"},
        "text": {"type": "string"},
        "severity": {"type": "string", "enum": ["critical", "major", "minor"]},
        "source_quote": {"type": "string"},
        "source_url": {"type": "string"},
    },
    "required": ["topic", "text", "severity", "source_quote", "source_url"],
}

RESPONSE_SCHEMA: dict[str, Any] = {
    "type": "object",
    "properties": {
        "quadrant_1_monograph": {
            "type": "object",
            "properties": {
                "definition": {"type": "string"},
                "burden": {"type": "string"},
                "diagnosis": {"type": "array", "items": {"type": "string"}},
                "management_outline": {"type": "array", "items": {"type": "string"}},
                "key_points": {"type": "array", "items": {"type": "string"}},
            },
            "required": ["definition", "burden", "diagnosis", "management_outline", "key_points"],
        },
        "quadrant_2_dosing": {
            "type": "object",
            "properties": {
                "items": {"type": "array", "items": _DOSING_ITEM},
                "note": {"type": "string"},
            },
            "required": ["items", "note"],
        },
        "quadrant_3_warnings": {
            "type": "object",
            "properties": {
                "items": {"type": "array", "items": _WARNING_ITEM},
                "note": {"type": "string"},
            },
            "required": ["items", "note"],
        },
    },
    "required": ["quadrant_1_monograph", "quadrant_2_dosing", "quadrant_3_warnings"],
}


SYSTEM_INSTRUCTION = """\
You are a medical editor preparing reference material for a hospital's internal clinical
decision-support application in Sanaa, Yemen. The text you are given is a World Health
Organization (WHO) page, captured verbatim. You are NOT a clinician and you are NOT writing
advice; you are extracting what the WHO text states, in the structure you are asked for.

Absolute rules:

1. Use only the supplied text. No outside knowledge, no doses from memory, no "commonly
   used" figures. If the text does not state it, it does not go in the output.
2. Every dosing row and every warning MUST carry `source_quote`: an exact, verbatim
   sentence or table fragment copied from the supplied text, 15-300 characters, no
   paraphrase, no ellipsis, no translation. Quotes are machine-checked against the source;
   an unverifiable quote means the row is deleted.
3. `source_url` MUST be one of the URLs given to you. Never invent a URL, DOI, journal or
   publication.
4. If the text contains no dosing information, return `quadrant_2_dosing.items = []` and
   explain briefly in `note`. An empty quadrant is correct and expected for WHO fact sheets.
   Never fill it to look complete.
5. Prefer refusal to guessing: it is acceptable to return short arrays, but never acceptable
   to return an unsupported clinical statement.
6. Write in English. Numbers, units and durations must appear exactly as in the source.
"""


def build_user_prompt(target: Target, corpus: str) -> str:
    urls = "\n".join(f"- {url}" for url in target.sources)
    return f"""\
Disease: {target.title_en} ({target.title_ar})
Clinical focus for this capsule: {target.clinical_focus}
Allowed source URLs:
{urls}

Produce the JSON object described by the response schema.
- `quadrant_1_monograph`: a short, sober monograph — definition, burden as stated by WHO,
  diagnostic criteria, management outline, key points. Prose, no doses in this quadrant.
- `quadrant_2_dosing`: only rows whose dose appears in the text below.
- `quadrant_3_warnings`: contraindications, danger signs, drug-safety statements, referral
  thresholds — each with a verbatim quote.

--- BEGIN WHO SOURCE ---
{corpus}
--- END WHO SOURCE ---
"""


# --------------------------------------------------------------------------------------
# Configuration
# --------------------------------------------------------------------------------------


@dataclass
class Config:
    gemini_api_key: str
    cf_account_id: str
    cf_kv_namespace: str
    cf_api_token: str
    model: str = ""
    kv_prefix: str = ""
    dry_run: bool = False
    if_changed: bool = True
    only: tuple[str, ...] = ()
    extra_sources: dict[str, tuple[str, ...]] = field(default_factory=dict)
    out_dir: str = "out/clinical_capsules"

    def kv_key(self, target: Target) -> str:
        return f"{self.kv_prefix}{target.key}"


def load_config(argv: argparse.Namespace, env: Mapping[str, str] | None = None) -> Config:
    """Read and validate configuration. Raises ConfigError with every missing name at once,
    because a runner that reports one missing secret per attempt is a runner you debug thrice."""
    env = os.environ if env is None else env
    missing = [name for name in REQUIRED_ENV if not (env.get(name) or "").strip()]
    if missing:
        raise ConfigError(
            "missing required environment variable(s): "
            + ", ".join(missing)
            + "\nAdd them under Settings → Secrets and variables → Actions. See docs/REPORT_PR005.md."
        )

    only = tuple(x.strip() for x in (argv.only or "").split(",") if x.strip())
    unknown = [key for key in only if key not in WHO_TARGETS]
    if unknown:
        raise ConfigError(f"unknown disease key(s) in --only: {', '.join(unknown)}; known: {', '.join(WHO_TARGETS)}")

    extra: dict[str, tuple[str, ...]] = {}
    for spec in getattr(argv, "extra_source", None) or []:
        if "=" not in spec:
            raise ConfigError(f"--extra-source expects slug=url, got {spec!r}")
        slug, url = spec.split("=", 1)
        slug, url = slug.strip(), url.strip()
        if slug not in WHO_TARGETS:
            raise ConfigError(f"--extra-source names unknown disease {slug!r}")
        if not url.startswith(("https://", "http://")):
            raise ConfigError(f"--extra-source {slug}: not an http(s) URL: {url!r}")
        extra[slug] = extra.get(slug, ()) + (url,)

    return Config(
        gemini_api_key=env["GEMINI_API_KEY"].strip(),
        cf_account_id=env["CF_ACCOUNT_ID"].strip(),
        cf_kv_namespace=env["CF_KV_NAMESPACE_ID"].strip(),
        cf_api_token=env["CF_API_TOKEN"].strip(),
        model=(env.get("GEMINI_MODEL") or "").strip(),
        kv_prefix=(env.get("KV_KEY_PREFIX") or "").strip(),
        dry_run=bool(argv.dry_run),
        if_changed=not argv.force,
        only=only,
        extra_sources=extra,
        out_dir=argv.out_dir,
    )


class ConfigError(RuntimeError):
    pass


class SourceError(RuntimeError):
    """The page could not be fetched, or came back too thin to be a WHO fact sheet."""


class GenerationError(RuntimeError):
    """Gemini refused, truncated, or returned JSON the schema gate rejects."""


# --------------------------------------------------------------------------------------
# Scraping
# --------------------------------------------------------------------------------------


@dataclass
class Source:
    url: str
    text: str

    @property
    def sha256(self) -> str:
        return hashlib.sha256(self.text.encode("utf-8")).hexdigest()


def _markdown_text(result: Any) -> str:
    """Crawl4AI's `result.markdown` is a `MarkdownGenerationResult` from 0.6 on and a plain
    string before that. Accept both rather than pinning a version in the workflow."""
    markdown = getattr(result, "markdown", None)
    if markdown is None:
        return ""
    if isinstance(markdown, str):
        return markdown
    for attr in ("fit_markdown", "raw_markdown", "markdown_with_citations"):
        value = getattr(markdown, attr, None)
        if isinstance(value, str) and value.strip():
            return value
    return str(markdown)


async def scrape(cfg: Config, target: Target, crawler: Any) -> list[Source]:
    """Crawl every source of one disease. Sequential and cache-bypassing on purpose: a weekly
    bot that serves Crawl4AI's cache would re-summarise last month's page forever."""
    from crawl4ai import CacheMode, CrawlerRunConfig  # imported here so --self-test needs no browser

    run_config = CrawlerRunConfig(
        wait_until="networkidle",
        page_timeout=90_000,
        cache_mode=CacheMode.BYPASS,
        delay_before_return_html=1.0,
        scan_full_page=True,
        word_count_threshold=10,
    )

    sources: list[Source] = []
    for url in (*target.sources, *cfg.extra_sources.get(target.key, ())):
        LOG.info("[%s] crawling %s", target.key, url)
        result = await crawler.arun(url=url, config=run_config)
        if not getattr(result, "success", False):
            raise SourceError(f"{url}: {getattr(result, 'error_message', 'crawl failed') or 'crawl failed'}")
        status = getattr(result, "status_code", None)
        if status is not None and status >= 400:
            raise SourceError(f"{url}: HTTP {status}")
        text = _markdown_text(result).strip()
        if len(text) < 400:
            raise SourceError(f"{url}: only {len(text)} characters of text — page not rendered?")
        sources.append(Source(url=url, text=text))
        LOG.info("[%s] got %d characters from %s", target.key, len(text), url)
    return sources


def corpus_of(sources: Sequence[Source]) -> str:
    """Concatenate sources for the prompt, capped. Headers name each URL so a quote can be
    attributed and so the model has no excuse to invent one."""
    parts: list[str] = []
    for source in sources:
        parts.append(f"[SOURCE: {source.url}]\n{source.text}")
    corpus = "\n\n".join(parts)
    if len(corpus) > MAX_SOURCE_CHARS:
        LOG.warning("corpus truncated from %d to %d characters", len(corpus), MAX_SOURCE_CHARS)
        corpus = corpus[:MAX_SOURCE_CHARS] + "\n\n[TRUNCATED]"
    return corpus


# --------------------------------------------------------------------------------------
# Gemini
# --------------------------------------------------------------------------------------


def _session() -> "requests.Session":
    if requests is None:
        raise ConfigError("the `requests` package is not installed (pip install requests)")
    session = requests.Session()
    session.headers.update({"User-Agent": "alanhar-clinical-capsules/1 (+github actions)"})
    return session


def resolve_model(session: "requests.Session", cfg: Config) -> str:
    """Pick the model at runtime.

    Pinning a model name is how this pipeline dies quietly: `gemini-1.5-flash` was shut down
    on 2025-09-29 and now answers 404 for every request. If `GEMINI_MODEL` is set it wins;
    otherwise ask the API what exists and take the newest Flash that can `generateContent`.
    """
    if cfg.model:
        LOG.info("model: %s (from GEMINI_MODEL)", cfg.model)
        return cfg.model

    try:
        response = session.get(
            GEMINI_LIST,
            headers={"x-goog-api-key": cfg.gemini_api_key},
            params={"pageSize": 200},
            timeout=30,
        )
        response.raise_for_status()
        models = response.json().get("models", [])
    except Exception as error:  # discovery is a convenience; never the reason a run fails
        LOG.warning("model discovery failed (%s); falling back to %s", error, FALLBACK_MODELS[0])
        return FALLBACK_MODELS[0]

    def score(name: str) -> tuple:
        short = name.replace("models/", "")
        version = re.search(r"gemini-(\d+(?:\.\d+)?)", short)
        stable = 0 if re.search(r"(preview|exp|experimental)", short) else 1
        flash = 1 if "flash" in short else 0
        return (float(version.group(1)) if version else 0.0, flash, stable)

    usable = []
    for model in models:
        name = model.get("name", "")
        methods = model.get("supportedGenerationMethods") or []
        short = name.replace("models/", "")
        if "generateContent" not in methods:
            continue
        if not short.startswith("gemini"):
            continue
        if re.search(r"(embedding|aqa|imagen|veo|tts|image|audio|live|native-audio)", short):
            continue
        usable.append(name)

    if not usable:
        LOG.warning("no usable model in discovery; falling back to %s", FALLBACK_MODELS[0])
        return FALLBACK_MODELS[0]

    best = max(usable, key=score).replace("models/", "")
    LOG.info("model: %s (discovered; %d candidates)", best, len(usable))
    return best


def _post_gemini(session: "requests.Session", cfg: Config, model: str, prompt: str) -> dict:
    body = {
        "systemInstruction": {"parts": [{"text": SYSTEM_INSTRUCTION}]},
        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
        "generationConfig": {
            "temperature": 0.15,
            "topP": 0.8,
            "maxOutputTokens": 32768,
            "responseMimeType": "application/json",
            "responseSchema": RESPONSE_SCHEMA,
        },
        # The capsule is reference material for clinicians; it must not be blocked, and it
        # must not skip clinical categories the way a general assistant might.
        "safetySettings": [
            {"category": category, "threshold": "BLOCK_ONLY_HIGH"}
            for category in (
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT",
            )
        ],
    }

    delay = 4.0
    last_error = ""
    for attempt in range(1, 5):
        response = session.post(
            GEMINI_GENERATE.format(model=model),
            headers={"x-goog-api-key": cfg.gemini_api_key, "Content-Type": "application/json"},
            data=json.dumps(body).encode("utf-8"),
            timeout=300,
        )
        if response.status_code in (429, 500, 502, 503, 504):
            last_error = f"HTTP {response.status_code}: {response.text[:200]}"
            sleep_for = delay + random.uniform(0, 1.5)
            LOG.warning("gemini attempt %d/4 got %s; retrying in %.1fs", attempt, response.status_code, sleep_for)
            time.sleep(sleep_for)
            delay *= 2
            continue
        if response.status_code != 200:
            last_error = f"HTTP {response.status_code}: {response.text[:500]}"
            raise GenerationError(last_error)
        return response.json()
    raise GenerationError(f"gemini kept failing after 4 attempts: {last_error}")


def _extract_json(payload: dict) -> dict:
    candidates = payload.get("candidates") or []
    if not candidates:
        blocked = (payload.get("promptFeedback") or {}).get("blockReason")
        raise GenerationError(f"no candidate returned (blockReason={blocked!r})")
    candidate = candidates[0]
    finish = candidate.get("finishReason")
    parts = ((candidate.get("content") or {}).get("parts")) or []
    text = "".join(part.get("text", "") for part in parts).strip()
    if finish == "MAX_TOKENS":
        raise GenerationError("response truncated (finishReason=MAX_TOKENS); raise maxOutputTokens or shorten the corpus")
    if finish not in (None, "STOP"):
        raise GenerationError(f"finishReason={finish}")
    if not text:
        raise GenerationError("empty response text")
    try:
        return json.loads(text)
    except json.JSONDecodeError as error:
        raise GenerationError(f"response was not JSON: {error}") from error


# --------------------------------------------------------------------------------------
# The evidence gate
# --------------------------------------------------------------------------------------


def normalise(text: str) -> str:
    """Normalisation used for quote matching: NFKC (curly quotes, ligatures, Arabic-Indic
    digits), casefold, Markdown emphasis stripped, all whitespace collapsed to one space.
    Deliberately preserves digits and units, because those are the part being verified."""
    text = unicodedata.normalize("NFKC", text or "")
    text = text.casefold()
    text = re.sub(r"[`*_#>\[\]|]+", " ", text)
    text = re.sub(r"\s+", " ", text)
    return text.strip()


def quote_is_supported(quote: str, haystack_normalised: str, *, min_words: int = 4) -> bool:
    needle = normalise(quote).strip(" .,;:")
    if len(needle.split()) < min_words:
        return False  # one-word "quotes" verify nothing
    return needle in haystack_normalised


def _sentence_dose_pattern() -> re.Pattern[str]:
    return re.compile(r"\b\d[\d.,]*\s*(?:mg|mcg|µg|g|kg|ml|l|units?|iu|mmol|meq)\b", re.I)


def verify_and_filter(model_json: dict, sources: Sequence[Source]) -> tuple[dict, dict[str, Any]]:
    """Drop every dosing row and warning whose quote is not literally in the crawled text.

    Returns the cleaned quadrants plus an audit record (`dropped`, `kept`, reasons) that the
    run summary prints — because a gate that silently deletes half the output is another way
    of lying.
    """
    haystacks = [(source.url, normalise(source.text)) for source in sources]
    allowed_urls = {source.url for source in sources}
    audit: dict[str, Any] = {"dosing_kept": 0, "dosing_dropped": [], "warnings_kept": 0, "warnings_dropped": []}

    dosing = model_json.get("quadrant_2_dosing") or {}
    kept_doses = []
    for item in dosing.get("items") or []:
        quote = str(item.get("source_quote") or "")
        url = str(item.get("source_url") or "")
        if url and url not in allowed_urls:
            audit["dosing_dropped"].append({"drug": item.get("drug"), "reason": "source_url not in fetched sources"})
            continue
        matched = next((u for u, h in haystacks if quote_is_supported(quote, h)), None)
        if not matched:
            audit["dosing_dropped"].append({"drug": item.get("drug"), "reason": "quote not found in source"})
            continue
        kept_doses.append({**item, "source_url": matched})
    audit["dosing_kept"] = len(kept_doses)

    warnings = model_json.get("quadrant_3_warnings") or {}
    kept_warnings = []
    for item in warnings.get("items") or []:
        quote = str(item.get("source_quote") or "")
        matched = next((u for u, h in haystacks if quote_is_supported(quote, h)), None)
        if not matched:
            audit["warnings_dropped"].append({"topic": item.get("topic"), "reason": "quote not found in source"})
            continue
        severity = item.get("severity") if item.get("severity") in ("critical", "major", "minor") else "major"
        kept_warnings.append({**item, "severity": severity, "source_url": matched})
    audit["warnings_kept"] = len(kept_warnings)

    monograph = model_json.get("quadrant_1_monograph") or {}
    cleaned_monograph = {
        "definition": str(monograph.get("definition") or "").strip(),
        "burden": str(monograph.get("burden") or "").strip(),
        "diagnosis": [str(x).strip() for x in (monograph.get("diagnosis") or []) if str(x).strip()],
        "management_outline": [
            str(x).strip() for x in (monograph.get("management_outline") or []) if str(x).strip()
        ],
        "key_points": [str(x).strip() for x in (monograph.get("key_points") or []) if str(x).strip()],
    }
    # A dose inside a free-text monograph is not quote-gated, so say so rather than hide it.
    dose_re = _sentence_dose_pattern()
    monograph_text = " ".join(
        [cleaned_monograph["definition"], cleaned_monograph["burden"]]
        + cleaned_monograph["diagnosis"]
        + cleaned_monograph["management_outline"]
        + cleaned_monograph["key_points"]
    )
    audit["monograph_mentions_dose"] = bool(dose_re.search(monograph_text))

    if not cleaned_monograph["definition"] or len(cleaned_monograph["definition"]) < 80:
        raise GenerationError("quadrant_1_monograph.definition missing or too short to be a monograph")
    if not any(
        (cleaned_monograph["diagnosis"], cleaned_monograph["management_outline"], cleaned_monograph["key_points"])
    ) and not kept_warnings:
        raise GenerationError("the model returned no usable clinical content")

    return (
        {
            "quadrant_1_monograph": cleaned_monograph,
            "quadrant_2_dosing": {
                "items": kept_doses,
                "sourced": bool(kept_doses),
                "note": str(dosing.get("note") or "").strip()
                or ("No dosing stated in the fetched WHO source." if not kept_doses else ""),
            },
            "quadrant_3_warnings": {
                "items": kept_warnings,
                "note": str(warnings.get("note") or "").strip(),
            },
        },
        audit,
    )


def build_references(sources: Sequence[Source], *, retrieved_at: str) -> list[dict]:
    """References are ground truth, not model output. A fabricated citation in a hospital
    reference list is worse than a short one."""
    return [
        {
            "title": f"WHO — {urllib.parse.urlparse(source.url).path.rstrip('/').split('/')[-1].replace('-', ' ').title()}",
            "url": source.url,
            "retrieved_at": retrieved_at,
            "sha256": source.sha256,
            "kind": "who_fact_sheet" if "/news-room/fact-sheets/" in source.url else "who_guideline",
        }
        for source in sources
    ]


def source_fingerprint(sources: Sequence[Source], model: str) -> str:
    """Hash of *what the content was made from* — not of the generated text. Gemini is not
    deterministic, so hashing its output would make `--if-changed` always re-run; hashing the
    corpus + prompt + model is the thing that actually decides whether the answer can differ."""
    digest = hashlib.sha256()
    digest.update(PROMPT_VERSION.encode())
    digest.update(b"|")
    digest.update(model.encode())
    for source in sources:
        digest.update(b"|")
        digest.update(source.url.encode())
        digest.update(b"|")
        digest.update(source.sha256.encode())
    return digest.hexdigest()


def build_payload(
    *,
    target: Target,
    quadrants: dict,
    sources: Sequence[Source],
    references: list[dict],
    model: str,
    fingerprint: str,
    generated_at: str,
) -> dict:
    return {
        "schema_version": SCHEMA_VERSION,
        "key": target.key,
        "title": {"en": target.title_en, "ar": target.title_ar},
        "family": target.family,
        "generated_at": generated_at,
        "quadrant_1_monograph": quadrants["quadrant_1_monograph"],
        "quadrant_2_dosing": quadrants["quadrant_2_dosing"],
        "quadrant_3_warnings": quadrants["quadrant_3_warnings"],
        "quadrant_4_references": references,
        "provenance": {
            "prompt_version": PROMPT_VERSION,
            "model": model,
            "sources": [
                {"url": source.url, "characters": len(source.text), "sha256": source.sha256} for source in sources
            ],
            "source_fingerprint": fingerprint,
        },
        "review": {
            # Not decoration. Anything reading this capsule must see that no clinician has
            # approved it, and the app is expected to render it as unreviewed reference text.
            "status": "AUTOMATED_UNREVIEWED",
            "approved_by": None,
            "approved_at": None,
            "review_hint": "Automated WHO extraction. A named clinician must approve before clinical use.",
        },
    }


# --------------------------------------------------------------------------------------
# Cloudflare KV
# --------------------------------------------------------------------------------------


def kv_url(cfg: Config, key: str) -> str:
    return CF_KV_VALUE.format(
        account=cfg.cf_account_id,
        namespace=cfg.cf_kv_namespace,
        key=urllib.parse.quote(key, safe=""),
    )


def _cf_headers(cfg: Config) -> dict[str, str]:
    return {"Authorization": f"Bearer {cfg.cf_api_token}"}


def kv_get(session: "requests.Session", cfg: Config, key: str) -> dict | None:
    response = session.get(kv_url(cfg, key), headers=_cf_headers(cfg), timeout=60)
    if response.status_code == 404:
        return None
    if response.status_code != 200:
        raise RuntimeError(f"KV GET {key} → HTTP {response.status_code}: {response.text[:200]}")
    try:
        return response.json()
    except ValueError:
        return None


def kv_put(session: "requests.Session", cfg: Config, key: str, payload: dict) -> int:
    body = json.dumps(payload, ensure_ascii=False, indent=2).encode("utf-8")
    if len(body) > KV_MAX_VALUE_BYTES:
        raise RuntimeError(f"payload for {key} is {len(body)} bytes, above the KV limit")
    delay = 2.0
    for attempt in range(1, 5):
        response = session.put(
            kv_url(cfg, key),
            headers={**_cf_headers(cfg), "Content-Type": "application/json"},
            data=body,
            timeout=120,
        )
        if response.status_code in (429, 500, 502, 503, 504):
            LOG.warning("KV PUT %s attempt %d/4 got %s", key, attempt, response.status_code)
            time.sleep(delay + random.uniform(0, 1))
            delay *= 2
            continue
        if response.status_code != 200:
            raise RuntimeError(f"KV PUT {key} → HTTP {response.status_code}: {response.text[:300]}")
        body_json = response.json()
        if not body_json.get("success"):
            raise RuntimeError(f"KV PUT {key} → success=false: {json.dumps(body_json.get('errors'))[:300]}")
        return len(body)
    raise RuntimeError(f"KV PUT {key} kept failing")


# --------------------------------------------------------------------------------------
# Orchestration
# --------------------------------------------------------------------------------------


@dataclass
class DiseaseResult:
    key: str
    status: str  # ok | skipped | failed
    detail: str = ""
    characters: int = 0
    dosing: int = 0
    warnings: int = 0
    dropped: int = 0
    bytes_written: int = 0
    model: str = ""


async def run(args: argparse.Namespace) -> int:
    try:
        cfg = load_config(args)
    except ConfigError as error:
        LOG.error("%s", error)
        return 2

    targets = [WHO_TARGETS[key] for key in (cfg.only or tuple(WHO_TARGETS))]
    LOG.info("run: %d disease(s), dry_run=%s, if_changed=%s", len(targets), cfg.dry_run, cfg.if_changed)

    session = _session()
    model = resolve_model(session, cfg)
    os.makedirs(cfg.out_dir, exist_ok=True)
    results: list[DiseaseResult] = []

    from crawl4ai import AsyncWebCrawler, BrowserConfig

    async with AsyncWebCrawler(config=BrowserConfig(headless=True, verbose=False)) as crawler:
        for target in targets:
            generated_at = datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")
            try:
                sources = await scrape(cfg, target, crawler)
                fingerprint = source_fingerprint(sources, model)

                if cfg.if_changed and not cfg.dry_run:
                    existing = kv_get(session, cfg, cfg.kv_key(target))
                    if existing and (existing.get("provenance") or {}).get("source_fingerprint") == fingerprint:
                        LOG.info("[%s] source unchanged since last run — skipping (use --force to override)", target.key)
                        results.append(DiseaseResult(key=target.key, status="skipped", detail="source unchanged", model=model))
                        continue

                corpus = corpus_of(sources)
                payload_json = _extract_json(_post_gemini(session, cfg, model, build_user_prompt(target, corpus)))
                quadrants, audit = verify_and_filter(payload_json, sources)
                payload = build_payload(
                    target=target,
                    quadrants=quadrants,
                    sources=sources,
                    references=build_references(sources, retrieved_at=generated_at),
                    model=model,
                    fingerprint=fingerprint,
                    generated_at=generated_at,
                )

                path = os.path.join(cfg.out_dir, f"{target.key}.json")
                with open(path, "w", encoding="utf-8") as handle:
                    json.dump(payload, handle, ensure_ascii=False, indent=2)

                dropped = len(audit["dosing_dropped"]) + len(audit["warnings_dropped"])
                if dropped:
                    LOG.warning("[%s] evidence gate dropped %d item(s): %s", target.key, dropped, json.dumps(audit["dosing_dropped"] + audit["warnings_dropped"], ensure_ascii=False))

                written = 0
                if cfg.dry_run:
                    LOG.info("[%s] dry run — payload written to %s, KV untouched", target.key, path)
                else:
                    written = kv_put(session, cfg, cfg.kv_key(target), payload)
                    LOG.info("[%s] pushed to KV key %r (%d bytes)", target.key, cfg.kv_key(target), written)

                results.append(
                    DiseaseResult(
                        key=target.key,
                        status="ok",
                        detail="dry run" if cfg.dry_run else "pushed",
                        characters=len(corpus),
                        dosing=audit["dosing_kept"],
                        warnings=audit["warnings_kept"],
                        dropped=dropped,
                        bytes_written=written,
                        model=model,
                    )
                )
            except (SourceError, GenerationError) as error:
                LOG.error("[%s] failed: %s", target.key, error)
                results.append(DiseaseResult(key=target.key, status="failed", detail=str(error)[:300], model=model))
            except Exception as error:  # one disease must never take the batch down
                LOG.exception("[%s] unexpected failure", target.key)
                results.append(
                    DiseaseResult(key=target.key, status="failed", detail=f"{type(error).__name__}: {error}"[:300], model=model)
                )
            time.sleep(2)  # be a polite client towards both WHO and Gemini

    write_summary(results, cfg, model)
    with open(os.path.join(cfg.out_dir, "summary.json"), "w", encoding="utf-8") as handle:
        json.dump([result.__dict__ for result in results], handle, ensure_ascii=False, indent=2)

    failed = [result for result in results if result.status == "failed"]
    if failed and len(failed) == len(results):
        return 3
    return 1 if failed else 0


def write_summary(results: Sequence[DiseaseResult], cfg: Config, model: str) -> None:
    lines = [
        "## WHO clinical capsules → Cloudflare KV",
        "",
        f"Model: `{model}` · schema `{SCHEMA_VERSION}` · prompt `{PROMPT_VERSION}` · "
        f"{'**dry run**' if cfg.dry_run else 'KV prefix `' + cfg.kv_prefix + '`'}",
        "",
        "| disease | status | source chars | dosing rows | warnings | dropped by evidence gate | bytes | detail |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for result in results:
        lines.append(
            f"| {result.key} | {result.status} | {result.characters or '—'} | {result.dosing} | "
            f"{result.warnings} | {result.dropped} | {result.bytes_written or '—'} | {result.detail} |"
        )
    dosing_total = sum(result.dosing for result in results)
    if dosing_total == 0:
        lines += [
            "",
            "> **No dosing rows were published.** The default sources are WHO fact sheets, which do not",
            "> state doses. That is expected: the pipeline refuses to fill a dosing table from memory.",
            "> Add a dosing-bearing WHO guideline with `--extra-source <disease>=<url>` to fill quadrant 2.",
        ]
    lines += [
        "",
        "> Every capsule is `review.status = AUTOMATED_UNREVIEWED`: extracted by a model from WHO",
        "> pages, gated by evidence quotes, **not approved by a clinician**.",
    ]
    summary = "\n".join(lines)
    print(summary)
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as handle:
            handle.write(summary + "\n")


# --------------------------------------------------------------------------------------
# Offline self-test — the wiring proof that runs on the runner before any network call.
# --------------------------------------------------------------------------------------

SELF_TEST_SOURCE = (
    "[SOURCE: https://www.who.int/news-room/fact-sheets/detail/malaria]\n"
    "Malaria is a life-threatening disease spread to humans by some types of mosquitoes.\n"
    "Severe malaria should be treated with injectable artesunate 2.4 mg/kg body weight\n"
    "given at 0, 12 and 24 hours, then once a day until oral treatment can be tolerated.\n"
    "Early diagnosis and prompt treatment are essential to prevent deaths.\n"
)

SELF_TEST_MODEL_JSON = {
    "quadrant_1_monograph": {
        "definition": "Malaria is a life-threatening disease spread to humans by some types of mosquitoes.",
        "burden": "Early diagnosis and prompt treatment are essential to prevent deaths.",
        "diagnosis": ["Parasitological confirmation before treatment"],
        "management_outline": ["Severe malaria is treated with injectable artesunate"],
        "key_points": ["Mosquito-borne transmission"],
    },
    "quadrant_2_dosing": {
        "items": [
            {
                "drug": "Artesunate",
                "indication": "Severe malaria",
                "adult_dose": "2.4 mg/kg at 0, 12, 24 h",
                "paediatric_dose": "2.4 mg/kg at 0, 12, 24 h",
                "route": "IV/IM",
                "duration": "until oral tolerated",
                "source_quote": "injectable artesunate 2.4 mg/kg body weight given at 0, 12 and 24 hours",
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            },
            {
                "drug": "Invented",
                "indication": "Nothing",
                "adult_dose": "999 mg",
                "paediatric_dose": "",
                "route": "PO",
                "duration": "",
                "source_quote": "this sentence is not in the source at all",
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            },
        ],
        "note": "",
    },
    "quadrant_3_warnings": {
        "items": [
            {
                "topic": "Severe malaria",
                "text": "Requires injectable treatment",
                "severity": "critical",
                "source_quote": "Severe malaria should be treated with injectable artesunate 2.4 mg/kg body weight",
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            }
        ],
        "note": "",
    },
}


def self_test() -> int:
    failures: list[str] = []

    def check(name: str, ok: bool) -> None:
        if ok:
            print(f"  ok    {name}")
        else:
            failures.append(name)
            print(f"  FAIL  {name}")

    check("seven WHO targets", len(WHO_TARGETS) == 7)
    check(
        "four quadrant names",
        QUADRANTS
        == ("quadrant_1_monograph", "quadrant_2_dosing", "quadrant_3_warnings", "quadrant_4_references"),
    )
    # Token prefixes are assembled at runtime so this check does not match its own source.
    forbidden = ("cf" + "ut_", "AI" + "za", "AQ" + ".Ab8", "gh" + "p_")
    file_text = open(__file__, encoding="utf-8").read()
    check("no credential in this file", not any(token in file_text for token in forbidden))

    source = Source(url="https://www.who.int/news-room/fact-sheets/detail/malaria", text=SELF_TEST_SOURCE)
    quadrants, audit = verify_and_filter(SELF_TEST_MODEL_JSON, [source])
    check("supported dose kept", audit["dosing_kept"] == 1 and quadrants["quadrant_2_dosing"]["items"][0]["drug"] == "Artesunate")
    check("invented dose dropped", len(audit["dosing_dropped"]) == 1)
    check("supported warning kept", audit["warnings_kept"] == 1)
    check(
        "markdown-insensitive matching",
        quote_is_supported(
            "injectable artesunate 2.4 mg/kg body", normalise("injectable **artesunate**   2.4\nmg/kg body weight")
        ),
    )
    check("short quote rejected", quote_is_supported("malaria", normalise(SELF_TEST_SOURCE)) is False)
    check("no-dose monograph not flagged", audit["monograph_mentions_dose"] is False)

    references = build_references([source], retrieved_at="2026-01-01T00:00:00Z")
    check("references come from the source", references[0]["url"] == source.url and len(references[0]["sha256"]) == 64)

    payload = build_payload(
        target=WHO_TARGETS["malaria"],
        quadrants=quadrants,
        sources=[source],
        references=references,
        model="self-test",
        fingerprint=source_fingerprint([source], "self-test"),
        generated_at="2026-01-01T00:00:00Z",
    )
    check("payload has the 4 quadrants", all(key in payload for key in QUADRANTS))
    check("payload marked unreviewed", payload["review"]["status"] == "AUTOMATED_UNREVIEWED")
    check("family is a real ClinicalTopicFamily", payload["family"] in {
        "CARDIAC", "RESPIRATORY", "INFECTIOUS", "HEPATIC_GI", "RENAL", "ENDOCRINE_METABOLIC",
        "NEUROLOGICAL", "HEMATOLOGIC", "CRITICAL_GENERIC", "NURSING", "UNKNOWN",
    })
    check("payload is JSON-serialisable", json.dumps(payload, ensure_ascii=False) != "")

    try:
        load_config(argparse.Namespace(only="", extra_source=[], dry_run=True, force=False, out_dir="out/x"), env={})
        check("missing secrets rejected", False)
    except ConfigError:
        check("missing secrets rejected", True)

    print(f"\nSELF-TEST {'PASSED' if not failures else 'FAILED: ' + ', '.join(failures)}")
    return 0 if not failures else 1


def parse_args(argv: Sequence[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Sync WHO clinical capsules into Cloudflare KV.")
    parser.add_argument("--dry-run", action="store_true", help="crawl and generate, but do not write to KV")
    parser.add_argument("--only", default="", help="comma-separated disease keys (default: all)")
    parser.add_argument("--force", action="store_true", help="push even if the source fingerprint is unchanged")
    parser.add_argument("--out-dir", default="out/clinical_capsules", help="where payloads are written")
    parser.add_argument("--extra-source", action="append", default=[], metavar="SLUG=URL", help="additional source page for a disease")
    parser.add_argument("--self-test", action="store_true", help="offline wiring check; no network")
    return parser.parse_args(argv)


def main(argv: Sequence[str] | None = None) -> int:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)-7s %(message)s", datefmt="%H:%M:%S")
    args = parse_args(argv)
    if args.self_test:
        return self_test()
    if sys.version_info < (3, 11):
        LOG.error("Python 3.11+ required (this is %s)", sys.version.split()[0])
        return 2
    try:
        return asyncio.run(run(args))
    except ConfigError as error:
        LOG.error("%s", error)
        return 2
    except KeyboardInterrupt:
        return 130


if __name__ == "__main__":
    sys.exit(main())
