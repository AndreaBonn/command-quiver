"""Contratto con l'app Android: il vault scritto dal telefono passa dal vero sync del PC.

I file attesi li genera e li verifica DesktopContractTest.kt (android/), con le stesse
funzioni che il telefono usa per inviare le voci create lì.
"""

import json
from pathlib import Path

import pytest

from command_quiver.core.timestamps import parse_timestamp
from tests.core.test_sync_engine_flows import Device, FakeRemote

FIXTURES = Path(__file__).parent.parent / "fixtures" / "android"
PHONE_ENTRY_UUID = "44444444-4444-4444-8444-444444444444"
# Il file scritto dal telefono: aggiunta in coda (APK precedente) e sync col merge (APK attuale)
GOLDEN_FILES = ["vault_with_phone_entry.json", "vault_phone_sync.json"]


def _remote_with_phone_entry(golden: str) -> FakeRemote:
    remote = FakeRemote()
    remote.content = (FIXTURES / golden).read_text(encoding="utf-8")
    remote.sha = "1"
    return remote


def _phone_entry_row(device: Device):
    return device.db.connection.execute(
        "SELECT e.name, e.content, e.type, e.tags, e.created_at, e.updated_at, s.name AS section "
        "FROM entries e JOIN sections s ON s.id = e.section_id WHERE e.uuid = ?",
        (PHONE_ENTRY_UUID,),
    ).fetchone()


@pytest.mark.parametrize("golden", GOLDEN_FILES)
def test_pc_sync_imports_entry_created_on_phone_with_every_field(
    tmp_path: Path, golden: str
) -> None:
    device = Device(db_path=tmp_path / "pc.db", remote=_remote_with_phone_entry(golden))

    result = device.engine.sync()

    assert result.success, result.message
    row = _phone_entry_row(device)
    assert row is not None
    assert row["name"] == "Log nginx"
    assert row["content"] == 'sudo tail -f /var/log/nginx/error.log\n# perché "così"'
    assert row["type"] == "shell"
    assert row["tags"] == "server, log"
    assert row["section"] == "Server"
    assert row["created_at"] == "2026-12-08T10:15:30.123456+00:00"


@pytest.mark.parametrize("golden", GOLDEN_FILES)
def test_phone_timestamp_is_readable_by_pc_not_treated_as_oldest(golden: str) -> None:
    state = json.loads((FIXTURES / golden).read_text(encoding="utf-8"))
    phone = next(e for e in state["entries"] if e["uuid"] == PHONE_ENTRY_UUID)

    moment = parse_timestamp(phone["updated_at"])

    assert moment.isoformat() == "2026-12-08T10:15:30.123456+00:00"


@pytest.mark.parametrize("golden", GOLDEN_FILES)
def test_phone_entry_survives_pc_push_back(tmp_path: Path, golden: str) -> None:
    remote = _remote_with_phone_entry(golden)
    device = Device(db_path=tmp_path / "pc.db", remote=remote)

    device.engine.sync()
    device.add_entry(name="Dal PC")
    device.engine.sync()

    uuids = {entry["uuid"] for entry in remote.state["entries"]}
    assert PHONE_ENTRY_UUID in uuids
    assert len(uuids) == len(remote.state["entries"])
