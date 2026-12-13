#!/usr/bin/env python3
"""
Generates the small sample "textbook chapter" PDF the MarkItDown pipeline is tested against.

It is a fixture, not a textbook: three headings, a dosage table and enough prose that the structure
recovery has something honest to recover. Keeping the generator in the repository means the fixture can
be rebuilt (`python make_sample_pdf.py out.pdf`) instead of being an opaque binary someone uploaded
once.
"""

import sys
from pathlib import Path

from fpdf import FPDF

CHAPTER = [
    ("Chapter 176", True),
    ("Kawasaki Disease", True),
    ("", False),
    ("176.1 Kawasaki Disease", True),
    ("", False),
    (
        "Kawasaki disease is an acute, self-limited vasculitis of childhood that predominantly affects "
        "medium-sized arteries, with a predilection for the coronary arteries. It is the leading cause of "
        "acquired heart disease in children in high-income countries.",
        False,
    ),
    ("", False),
    ("Clinical Findings", True),
    ("", False),
    (
        "Diagnosis is clinical: fever for at least five days plus four of the five principal features "
        "(bilateral conjunctival injection, oral mucous membrane changes, extremity changes, rash, "
        "cervical lymphadenopathy). Incomplete presentations are common under one year of age.",
        False,
    ),
    ("", False),
    ("176.2 Treatment", True),
    ("", False),
    (
        "Intravenous immunoglobulin 2 g/kg as a single infusion over 10 to 12 hours, together with "
        "high-dose aspirin 80 to 100 mg/kg/day in four divided doses until the fever has been absent for "
        "48 hours, then low-dose aspirin 3 to 5 mg/kg/day for six to eight weeks.",
        False,
    ),
    ("", False),
    ("Table 176-1. Regimen", True),
    ("", False),
    ("Agent                  Dose                              Duration", False),
    ("IVIG                   2 g/kg single infusion            once", False),
    ("Aspirin (high dose)    80-100 mg/kg/day divided q6h      until afebrile 48 h", False),
    ("Aspirin (low dose)     3-5 mg/kg/day once daily          6-8 weeks", False),
    ("", False),
    ("176.3 Coronary Follow-up", True),
    ("", False),
    (
        "Echocardiography at diagnosis, at two weeks and at six to eight weeks. A z score of the left "
        "anterior descending artery above 2.5 identifies patients who need cardiology follow-up and, if "
        "the aneurysm is giant, lifelong surveillance.",
        False,
    ),
]


def build(target: Path) -> Path:
    pdf = FPDF(format="A4")
    pdf.set_auto_page_break(auto=True, margin=18)
    pdf.add_page()
    for text, bold in CHAPTER:
        if not text:
            pdf.ln(4)
            continue
        pdf.set_font("Helvetica", "B" if bold else "", 12 if bold else 10)
        pdf.multi_cell(0, 6, text)
        pdf.ln(2)
    target.parent.mkdir(parents=True, exist_ok=True)
    pdf.output(str(target))
    return target


if __name__ == "__main__":
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "sample_chapter.pdf")
    print(build(out))
