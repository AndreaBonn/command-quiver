"""Vector condivisi del merge: gli stessi file li legge il test Kotlin del telefono."""

import json
from pathlib import Path

import pytest

from command_quiver.core.sync_merge import merge_states

VECTORS_DIR = Path(__file__).parent.parent / "fixtures" / "sync_vectors"
VECTOR_FILES = sorted(VECTORS_DIR.glob("*.json"))


def canonical(state: dict) -> dict:
    """Ordina entità e tombstone per uuid: l'ordine delle liste non fa parte del contratto."""
    return {
        key: sorted(value, key=lambda item: item["uuid"]) if isinstance(value, list) else value
        for key, value in state.items()
    }


def test_sync_vectors_exist() -> None:
    assert len(VECTOR_FILES) >= 14


@pytest.mark.parametrize("path", VECTOR_FILES, ids=lambda path: path.stem)
def test_merge_states_matches_vector(path: Path) -> None:
    vector = json.loads(path.read_text(encoding="utf-8"))
    merged = merge_states(
        local_state=vector["local"], remote_state=vector["remote"], now=vector["now"]
    )
    assert canonical(merged) == canonical(vector["expected"]), vector["description"]
