"""Vector condivisi dell'import: gli stessi file li legge il test Kotlin del telefono."""

import json
from pathlib import Path

import pytest

from command_quiver.core.library_io import InvalidExportError, parse_import
from command_quiver.db.entry_import import normalize_import_item

VECTORS_DIR = Path(__file__).parent.parent / "fixtures" / "library_io"
VECTOR_FILES = sorted(VECTORS_DIR.glob("*.json"))
# Il desktop segnala l'errore con un messaggio: il vector usa una categoria stabile
ERROR_CATEGORIES = {
    "JSON non valido": "invalid_json",
    "formato sconosciuto": "unknown_format",
    "nessuna lista di voci": "not_a_list",
    "nessuna voce valida": "no_valid_entries",
}


def import_like_desktop(text: str) -> list[dict]:
    """Quello che il PC importa: `parse_import` e poi la normalizzazione di ogni voce."""
    normalized = (normalize_import_item(item) for item in parse_import(text))
    return [item for item in normalized if item is not None]


def test_library_io_vectors_exist() -> None:
    assert len(VECTOR_FILES) >= 20


def test_library_io_vectors_cover_every_error_category() -> None:
    errors = {json.loads(path.read_text(encoding="utf-8")).get("error") for path in VECTOR_FILES}

    assert set(ERROR_CATEGORIES.values()) <= errors


@pytest.mark.parametrize("path", VECTOR_FILES, ids=lambda path: path.stem)
def test_import_matches_vector(path: Path) -> None:
    vector = json.loads(path.read_text(encoding="utf-8"))

    if "error" in vector:
        with pytest.raises(InvalidExportError) as raised:
            import_like_desktop(vector["input"])
        assert ERROR_CATEGORIES[str(raised.value)] == vector["error"], vector["description"]
    else:
        assert import_like_desktop(vector["input"]) == vector["expected"], vector["description"]
