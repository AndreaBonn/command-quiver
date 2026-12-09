"""Vector condivisi del confronto dei nomi di sezione, letti anche dal test Kotlin."""

import json
from pathlib import Path

import pytest

VECTOR_FILE = Path(__file__).parent.parent / "fixtures" / "section_names" / "casefold.json"
CASES = json.loads(VECTOR_FILE.read_text(encoding="utf-8"))["cases"]


def test_section_name_vector_has_both_outcomes() -> None:
    outcomes = {case["same"] for case in CASES}

    assert outcomes == {True, False}


@pytest.mark.parametrize("case", CASES, ids=lambda case: f"{case['a']}|{case['b']}")
def test_section_names_compare_like_the_desktop(case: dict) -> None:
    # Il desktop confronta con casefold (UNICODE_LOWER in db/database.py, entry_import.py)
    assert (case["a"].casefold() == case["b"].casefold()) is case["same"]
