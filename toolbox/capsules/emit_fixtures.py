#!/usr/bin/env python3
"""
emit_fixtures.py — write the capsule fixtures the Kotlin suite parses.

The Kotlin side of the capsule reader is tested against **this pipeline's own output**, not
against JSON someone typed by hand. That is the whole point of the file: if the payload
contract changes here, the fixtures change with it and the Kotlin parser's tests start
failing, instead of the app quietly failing to read capsules in production.

Run from the repository root:

    python3 toolbox/capsules/emit_fixtures.py

Writes two fixtures into `verification/fixtures/capsules/`:

  * `malaria.json` — a capsule with one quote-verified dosing row and two warnings, i.e. the
    shape a run produces once a dosing-bearing WHO source is added;
  * `hypertension_no_dosing.json` — the shape a WHO *fact sheet* produces on its own: no
    dosing rows, `sourced: false`, and a note explaining why. The app must render this as
    "no dosing in the source", never as a failure.

No network, no API key: `build_payload`, `verify_and_filter` and the rest are pure functions.
"""

from __future__ import annotations

import importlib.util
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
OUT = ROOT / "verification/fixtures/capsules"

MALARIA_SOURCE = """[SOURCE: https://www.who.int/news-room/fact-sheets/detail/malaria]
Malaria is a life-threatening disease caused by parasites that are transmitted to people through the bites of infected female Anopheles mosquitoes. It is preventable and curable.
In 2024, there were an estimated 263 million cases of malaria worldwide and 597 000 malaria deaths.
Early diagnosis and prompt treatment of malaria prevent deaths and reduce transmission. Artemisinin-based combination therapies (ACTs) are recommended for the treatment of uncomplicated malaria.
Severe malaria should be treated with injectable artesunate 2.4 mg/kg body weight given at 0, 12 and 24 hours, then once a day until oral treatment can be tolerated.
Vector control is the main way to prevent and reduce malaria transmission: insecticide-treated nets and indoor residual spraying.
Pregnant women and children under five are at highest risk of severe disease.
"""

MALARIA_MODEL_JSON = {
    "quadrant_1_monograph": {
        "definition": "Malaria is a life-threatening disease caused by parasites transmitted through the bites of infected female Anopheles mosquitoes.",
        "burden": "In 2024, there were an estimated 263 million cases of malaria worldwide and 597 000 malaria deaths.",
        "diagnosis": [
            "Parasitological confirmation before treatment where available",
            "Early diagnosis prevents deaths and reduces transmission",
        ],
        "management_outline": [
            "Artemisinin-based combination therapies for uncomplicated malaria",
            "Injectable artesunate for severe malaria",
        ],
        "key_points": [
            "Insecticide-treated nets and indoor residual spraying are the main vector-control measures",
            "Pregnant women and children under five are at highest risk",
        ],
    },
    "quadrant_2_dosing": {
        "items": [
            {
                "drug": "Artesunate",
                "indication": "Severe malaria",
                "adult_dose": "2.4 mg/kg at 0, 12, 24 h, then once daily",
                "paediatric_dose": "2.4 mg/kg at 0, 12, 24 h, then once daily",
                "route": "IV / IM",
                "duration": "until oral treatment is tolerated",
                "source_quote": (
                    "injectable artesunate 2.4 mg/kg body weight given at 0, 12 and 24 hours, "
                    "then once a day until oral treatment can be tolerated"
                ),
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            }
        ],
        "note": "",
    },
    "quadrant_3_warnings": {
        "items": [
            {
                "topic": "Severe malaria",
                "text": "Requires injectable treatment rather than oral therapy",
                "severity": "critical",
                "source_quote": "Severe malaria should be treated with injectable artesunate 2.4 mg/kg body weight",
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            },
            {
                "topic": "High-risk groups",
                "text": "Pregnant women and children under five are at highest risk of severe disease",
                "severity": "major",
                "source_quote": "Pregnant women and children under five are at highest risk of severe disease",
                "source_url": "https://www.who.int/news-room/fact-sheets/detail/malaria",
            },
        ],
        "note": "",
    },
}

HYPERTENSION_SOURCE = """[SOURCE: https://www.who.int/news-room/fact-sheets/detail/hypertension]
Hypertension is a condition in which the blood vessels have persistently raised pressure, increasing the risk of heart, brain and kidney disease.
Hypertension is diagnosed if, when it is measured on two different days, the systolic blood pressure readings on both days is 140 mmHg or higher and/or the diastolic blood pressure readings on both days is 90 mmHg or higher.
An estimated 1.3 billion adults aged 30-79 years worldwide have hypertension.
"""

HYPERTENSION_MODEL_JSON = {
    "quadrant_1_monograph": {
        "definition": (
            "Hypertension is a condition in which the blood vessels have persistently raised pressure, "
            "increasing the risk of heart, brain and kidney disease."
        ),
        "burden": "An estimated 1.3 billion adults aged 30-79 years worldwide have hypertension.",
        "diagnosis": ["Blood pressure measured on two different days"],
        "management_outline": ["Lifestyle measures and pharmacological treatment"],
        "key_points": ["Often symptomless"],
    },
    # Deliberately empty: a WHO fact sheet states no dose, and the bot publishes that fact
    # rather than filling the quadrant from the model's memory.
    "quadrant_2_dosing": {"items": [], "note": ""},
    "quadrant_3_warnings": {"items": [], "note": ""},
}


def _load_pipeline():
    spec = importlib.util.spec_from_file_location("autonomous_capsules_sync", ROOT / "scripts/autonomous_capsules_sync.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def build(pipeline, slug: str, url: str, text: str, model_json: dict, stamp: str = "2026-12-14T00:03:11Z") -> dict:
    source = pipeline.Source(url=url, text=text)
    quadrants, audit = pipeline.verify_and_filter(model_json, [source])
    payload = pipeline.build_payload(
        target=pipeline.WHO_TARGETS[slug],
        quadrants=quadrants,
        sources=[source],
        references=pipeline.build_references([source], retrieved_at=stamp),
        model="gemini-2.5-flash",
        fingerprint=pipeline.source_fingerprint([source], "gemini-2.5-flash"),
        generated_at=stamp,
    )
    return payload, audit


def main() -> int:
    pipeline = _load_pipeline()
    OUT.mkdir(parents=True, exist_ok=True)

    malaria, malaria_audit = build(
        pipeline,
        "malaria",
        "https://www.who.int/news-room/fact-sheets/detail/malaria",
        MALARIA_SOURCE,
        MALARIA_MODEL_JSON,
    )
    (OUT / "malaria.json").write_text(json.dumps(malaria, ensure_ascii=False, indent=2), encoding="utf-8")

    hypertension, _ = build(
        pipeline,
        "hypertension",
        "https://www.who.int/news-room/fact-sheets/detail/hypertension",
        HYPERTENSION_SOURCE,
        HYPERTENSION_MODEL_JSON,
    )
    (OUT / "hypertension_no_dosing.json").write_text(
        json.dumps(hypertension, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    print(f"malaria: {len(malaria['quadrant_2_dosing']['items'])} dosing row(s), "
          f"{len(malaria['quadrant_3_warnings']['items'])} warning(s), "
          f"{malaria_audit['dosing_kept']} kept / {len(malaria_audit['dosing_dropped'])} dropped")
    print(f"hypertension: {len(hypertension['quadrant_2_dosing']['items'])} dosing row(s) "
          f"(sourced={hypertension['quadrant_2_dosing']['sourced']})")
    print(f"written to {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
