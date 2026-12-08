"""Vector condivisi del merge: gli stessi file li legge il test Kotlin del telefono."""

import json
import time
from collections.abc import Callable, Iterator
from pathlib import Path

import pytest

from command_quiver.core.sync_merge import merge_states

VECTORS_DIR = Path(__file__).parent.parent / "fixtures" / "sync_vectors"
VECTOR_FILES = sorted(VECTORS_DIR.glob("*.json"))
DEFAULT_ZONE = "UTC"


def canonical(state: dict) -> dict:
    """Ordina entità e tombstone per uuid: l'ordine delle liste non fa parte del contratto."""
    return {
        key: sorted(value, key=lambda item: item["uuid"]) if isinstance(value, list) else value
        for key, value in state.items()
    }


def test_sync_vectors_exist() -> None:
    assert len(VECTOR_FILES) >= 14


@pytest.fixture
def local_zone(monkeypatch: pytest.MonkeyPatch) -> Iterator[Callable[[str], None]]:
    """Imposta il fuso locale del processo: è quello che legge un timestamp "T" senza offset."""

    def apply(zone: str) -> None:
        monkeypatch.setenv("TZ", zone)
        time.tzset()

    yield apply
    monkeypatch.undo()
    time.tzset()


@pytest.mark.parametrize("path", VECTOR_FILES, ids=lambda path: path.stem)
def test_merge_states_matches_vector(path: Path, local_zone: Callable[[str], None]) -> None:
    vector = json.loads(path.read_text(encoding="utf-8"))
    # Senza zona dichiarata si usa UTC, così il risultato non dipende dal fuso della macchina
    local_zone(vector.get("local_zone", DEFAULT_ZONE))
    merged = merge_states(
        local_state=vector["local"], remote_state=vector["remote"], now=vector["now"]
    )
    assert canonical(merged) == canonical(vector["expected"]), vector["description"]
