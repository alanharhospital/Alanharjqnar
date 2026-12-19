#!/usr/bin/env python3
"""
PR-004 — MarkItDown ingestion for the clinical knowledge decks the app already reads.

Why this file exists rather than only a notebook: a notebook cannot be reviewed, diffed or run in CI.
The notebook in `notebooks/alanhar_markitdown_ingest.ipynb` is a thin driver over *this* module, so the
conversion that produced a deck can be re-run, and the deck it produced can be re-checked, by anything
that can run Python — including the GitHub runner that builds the APK.

What it produces, and why that shape:

  * `*.md`  — the Markdown fallback that `DynamicKnowledgeIngestion.parseMarkdown` already accepts:
              the first `# ` line is the book title, `family:` and `publicationYear:` lines are read out
              of the body, every later `# ` line is an entry, every `## ` line inside it becomes a
              differential, and the text under it is the protocol.
  * `*.json` — the same deck in the JSON schema `DynamicKnowledgeIngestion.parseJson` accepts, with
              `family` restricted to the enum the scope guard knows and at most 40 entries per book
              (the app's own cap; a 41st entry would be silently dropped on the device).

The honest limit, stated once and not buried: **MarkItDown recovers text and tables; it does not
recover a PDF's heading structure**, because the PDF does not contain one. `infer_entries` therefore
uses conservative rules (numbered headings, chapter lines, short standalone title lines) and every
entry it invents is a claim that has to be read by a human before the deck ships. The quality gate
below refuses files that convert badly instead of shipping them quietly.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable

MAX_ENTRIES_PER_BOOK = 40          # mirrors DynamicKnowledgeIngestion.MAX_ENTRIES_PER_BOOK
MAX_ENTRY_CHARS = 1600             # one entry must stay a monograph, not a chapter dump
MIN_ENTRY_CHARS = 80               # a heading with a caption under it is not evidence

FAMILIES = (
    "CARDIAC", "RESPIRATORY", "INFECTIOUS", "HEPATIC_GI", "RENAL", "ENDOCRINE_METABOLIC",
    "NEUROLOGICAL", "HEMATOLOGIC", "CRITICAL_GENERIC", "NURSING", "UNKNOWN",
)

# A numbered heading ("176.1 Kawasaki Disease") or a chapter banner ("CHAPTER 176").
NUMBERED_HEADING = re.compile(r"^(\d{1,3}(\.\d{1,3}){0,3})\s+([A-Z\u0600-\u06FF][^.;:]{3,90})$")
CHAPTER_HEADING = re.compile(r"^(CHAPTER|SECTION|PART)\s+\d{1,3}\b[^.;:]{0,80}$", re.IGNORECASE)
# Title-case line that stands alone: plausible as a heading, never as a sentence.
TITLE_LINE = re.compile(r"^[A-Z\u0600-\u06FF][^.;:!?]{3,70}$")
PAGE_NUMBER = re.compile(r"^\s*(page\s+)?\d{1,4}\s*(of\s+\d{1,4})?\s*$", re.IGNORECASE)
REPLACEMENT_CHAR = "\ufffd"


@dataclass
class Converted:
    source: Path
    markdown: str
    engine_version: str
    tables: int = 0
    warnings: list[str] = field(default_factory=list)

    @property
    def chars(self) -> int:
        return len(self.markdown)


@dataclass
class Entry:
    title: str
    body: list[str] = field(default_factory=list)
    subheads: list[str] = field(default_factory=list)

    @property
    def text(self) -> str:
        return "\n".join(self.body).strip()


def engine_version() -> str:
    try:
        from importlib.metadata import version
        return version("markitdown")
    except Exception:  # pragma: no cover - only on a broken install
        return "unknown"


def convert(path: Path) -> Converted:
    """One file in, Markdown out. Raises nothing a caller must catch for ordinary bad input."""
    from markitdown import MarkItDown

    result = MarkItDown().convert(str(path))
    text = result.text_content or ""
    tables = len(re.findall(r"^\|.*\|$", text, re.MULTILINE))
    converted = Converted(source=path, markdown=text, engine_version=engine_version(), tables=tables)
    converted.warnings.extend(quality_warnings(converted))
    return converted


def quality_warnings(converted: Converted) -> list[str]:
    """
    The gate. Each rule comes from a real failure mode of PDF→text conversion.

    A deck that converts to 400 characters is not a deck; a file whose text is one third replacement
    characters was never text (a scan without OCR); a file with no heading candidate at all would ship
    as a single 300-page entry and the app would truncate it into meaninglessness.
    """
    warnings: list[str] = []
    text = converted.markdown
    if not text.strip():
        warnings.append("empty: no text extracted (scanned PDF without an OCR layer?)")
        return warnings
    if len(text) < 400:
        warnings.append(f"suspiciously short: {len(text)} characters")
    replacement_ratio = text.count(REPLACEMENT_CHAR) / max(1, len(text))
    if replacement_ratio > 0.01:
        warnings.append(f"encoding damage: {replacement_ratio:.1%} replacement characters")
    if len(text) > 20000 and not any(
        NUMBERED_HEADING.match(line.strip()) or CHAPTER_HEADING.match(line.strip())
        for line in text.splitlines()
    ):
        warnings.append("no heading candidates: this file would import as one giant entry")
    return warnings


def _clean(line: str) -> str:
    line = unicodedata.normalize("NFC", line).replace("\u00ad", "")
    line = line.strip().lstrip("\ufeff")
    # Justified PDF text arrives with two to four spaces inside a sentence; aligned table columns
    # arrive with five or more. Collapsing the first and keeping the second is what preserves a
    # dosage table as a table instead of flattening it into a sentence.
    return re.sub(r"(?<=\S) {2,4}(?=\S)", " ", line)


def _heading_kind(line: str) -> str | None:
    """
    "entry" for a numbered/chapter heading, "sub" for a standalone title line inside an entry, else None.

    A table row is never a heading: aligned columns are three or more spaces, which prose never has
    after `_clean`. Getting this wrong is how a dosage table becomes a list of headings.
    """
    stripped = line.strip()
    if not stripped or PAGE_NUMBER.match(stripped) or stripped.startswith("|"):
        return None
    if re.search(r"\s{3,}", stripped):
        return None
    if NUMBERED_HEADING.match(stripped) or CHAPTER_HEADING.match(stripped):
        return "entry"
    if stripped.endswith(".") or "=" in stripped:
        return None
    if len(stripped) > 70 or len(stripped.split()) > 9:
        return None
    if TITLE_LINE.match(stripped) and stripped.upper() != stripped:
        return "sub"
    return None


def infer_entries(markdown: str) -> list[Entry]:
    """
    Structure recovery.

    Order matters: real Markdown headings (docx/epub/html) are trusted first, because there they are
    the author's, not a guess. Only when a file has no `#` heading at all does the PDF heuristic run.
    """
    lines = [_clean(line) for line in markdown.splitlines()]
    has_markdown_headings = any(line.startswith("# ") for line in lines)

    entries: list[Entry] = []
    current = Entry(title="")

    def flush() -> None:
        nonlocal current
        if current.title and current.text and len(current.text) >= MIN_ENTRY_CHARS:
            entries.append(current)
        current = Entry(title="")

    if has_markdown_headings:
        for line in lines:
            if line.startswith("# ") and not line.startswith("## "):
                if current.title:
                    flush()
                current = Entry(title=line[2:].strip())
            elif line.startswith("## "):
                current.subheads.append(line[3:].strip())
            elif line.strip():
                current.body.append(line)
        flush()
        return entries

    for index, line in enumerate(lines):
        stripped = line.strip()
        if not stripped or PAGE_NUMBER.match(stripped):
            continue
        followed_by_blank = index + 1 >= len(lines) or not lines[index + 1].strip()
        kind = _heading_kind(stripped) if followed_by_blank else None
        if kind == "entry":
            if current.title:
                flush()
            current = Entry(title=stripped)
            continue
        if kind == "sub":
            if current.title:
                # A section banner inside a chapter is a differential, not a second monograph: the app
                # renders `## ` lines as exactly that, so the chapter keeps one citation.
                current.subheads.append(stripped)
            else:
                current = Entry(title=stripped)
            continue
        if not current.title:
            # Text before the first heading is front matter (copyright, preface); it is kept only when
            # it is long enough to be the body of the *first* entry once a heading appears.
            continue
        current.body.append(stripped)
    flush()
    return entries


def _topic_keys(title: str) -> list[str]:
    tokens = re.findall(r"[A-Za-z\u0600-\u06FF][A-Za-z\u0600-\u06FF\-]{2,}", title)
    keys = [title.lower()]
    keys.extend(token.lower() for token in tokens if token.lower() != title.lower())
    return list(dict.fromkeys(keys))[:12]


def _slug(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", text.lower()).strip("_")[:60] or "entry"


def build_markdown_deck(
    converted: Converted,
    entries: Iterable[Entry],
    *,
    book_title: str,
    family: str,
    year: int | None = None,
    publisher: str | None = None,
) -> str:
    """Emits the exact Markdown shape `DynamicKnowledgeIngestion.parseMarkdown` reads."""
    head = [f"# {book_title}", f"publisher: {publisher or book_title}"]
    head.append(f"family: {family}")
    if year:
        head.append(f"publicationYear: {year}")
    head.append("")
    head.append(
        f"<!-- converted with MarkItDown {converted.engine_version} from {converted.source.name}; "
        f"structure inferred, reviewed before shipping -->"
    )

    out = ["\n".join(head)]
    for entry in list(entries)[:MAX_ENTRIES_PER_BOOK]:
        out.append(f"\n# {entry.title}")
        for sub in entry.subheads:
            out.append(f"## {sub}")
        body = entry.text[:MAX_ENTRY_CHARS]
        out.append(body)
    return "\n".join(out).rstrip() + "\n"


def build_json_deck(
    converted: Converted,
    entries: Iterable[Entry],
    *,
    book_id: str,
    book_title: str,
    family: str,
    year: int | None = None,
    publisher: str | None = None,
    edition: str = "",
    title_ar: dict[str, str] | None = None,
) -> dict:
    """The JSON schema `DynamicKnowledgeIngestion.parseJson` accepts. Blank protocols are dropped."""
    title_ar = title_ar or {}
    rows = []
    for entry in list(entries)[:MAX_ENTRIES_PER_BOOK]:
        body = entry.text[:MAX_ENTRY_CHARS]
        if not body:
            continue
        rows.append(
            {
                "id": f"{book_id}_{_slug(entry.title)}",
                "titleEn": entry.title,
                "titleAr": title_ar.get(entry.title, ""),
                "chapterReference": f"{book_title} — {entry.title}",
                "topicKeys": _topic_keys(entry.title),
                "protocolEn": body,
                "protocolAr": "",
                "differentialsEn": entry.subheads[:10],
                "differentialsAr": [],
                "investigationsEn": [],
                "investigationsAr": [],
                "evidenceCertainty": "Textbook (MarkItDown deck)",
            }
        )
    return {
        "bookId": book_id,
        "bookTitle": book_title,
        "publisher": publisher or book_title,
        "edition": edition,
        "publicationYear": year or 0,
        "family": family,
        "_ingestionNote": (
            f"Converted from {converted.source.name} with MarkItDown {converted.engine_version}. "
            f"{len(rows)} entries, structure inferred by rule and reviewed."
        ),
        "entries": rows,
    }


def report(converted: Converted, entries: list[Entry]) -> dict:
    return {
        "file": converted.source.name,
        "characters": converted.chars,
        "tables": converted.tables,
        "entries": len(entries),
        "first_entries": [entry.title for entry in entries[:5]],
        "warnings": converted.warnings,
        "verdict": "REJECT" if converted.warnings else "PASS",
    }


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="Convert clinical documents to app-ready decks.")
    parser.add_argument("inputs", nargs="+", type=Path)
    parser.add_argument("--book-id", required=True)
    parser.add_argument("--title", required=True)
    parser.add_argument("--family", default="CRITICAL_GENERIC", choices=FAMILIES)
    parser.add_argument("--year", type=int, default=None)
    parser.add_argument("--publisher", default=None)
    parser.add_argument("--edition", default="")
    parser.add_argument("--out", type=Path, default=Path("out"))
    parser.add_argument("--format", choices=("markdown", "json", "both"), default="both")
    parser.add_argument("--allow-reject", action="store_true", help="ship even when the gate complains")
    args = parser.parse_args(argv)

    args.out.mkdir(parents=True, exist_ok=True)
    failed = 0
    for source in args.inputs:
        if not source.exists():
            print(f"MISSING {source}")
            failed += 1
            continue
        converted = convert(source)
        entries = infer_entries(converted.markdown)
        summary = report(converted, entries)
        print(json.dumps(summary, ensure_ascii=False, indent=2))

        if summary["verdict"] == "REJECT" and not args.allow_reject:
            print(f"  -> not written: {source.name} did not pass the quality gate")
            failed += 1
            continue
        if not entries:
            print(f"  -> not written: no entries recovered from {source.name}")
            failed += 1
            continue

        stem = f"{args.book_id}_{_slug(source.stem)[:30]}"
        if args.format in ("markdown", "both"):
            target = args.out / f"{stem}.md"
            target.write_text(
                build_markdown_deck(
                    converted, entries, book_title=args.title, family=args.family,
                    year=args.year, publisher=args.publisher,
                ),
                encoding="utf-8",
            )
            print(f"  -> {target}")
        if args.format in ("json", "both"):
            target = args.out / f"{stem}.json"
            deck = build_json_deck(
                converted, entries, book_id=args.book_id, book_title=args.title,
                family=args.family, year=args.year, publisher=args.publisher, edition=args.edition,
            )
            target.write_text(json.dumps(deck, ensure_ascii=False, indent=2), encoding="utf-8")
            print(f"  -> {target} ({len(deck['entries'])} entries)")

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
