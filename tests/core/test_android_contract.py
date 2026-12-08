"""Contratto con l'app Android: il vault scritto dal telefono passa dal vero sync del PC.

Il file atteso lo genera e lo verifica DesktopContractTest.kt (android/), con la stessa
funzione che il telefono usa per inviare le voci create lì.
"""

import json
from pathlib import Path

from command_quiver.core.timestamps import parse_timestamp
from tests.core.test_sync_engine_flows import Device, FakeRemote

FIXTURES = Path(__file__).parent.parent / "fixtures" / "android"
PHONE_ENTRY_UUID = "44444444-4444-4444-8444-444444444444"


def _remote_with_phone_entry() -> FakeRemote:
    remote = FakeRemote()
    remote.content = (FIXTURES / "vault_with_phone_entry.json").read_text(encoding="utf-8")
    remote.sha = "1"
    return remote


def _phone_entry_row(device: Device):
    return device.db.connection.execute(
        "SELECT e.name, e.content, e.type, e.tags, e.created_at, e.updated_at, s.name AS section "
        "FROM entries e JOIN sections s ON s.id = e.section_id WHERE e.uuid = ?",
        (PHONE_ENTRY_UUID,),
    ).fetchone()


def test_pc_sync_imports_entry_created_on_phone_with_every_field(tmp_path: Path) -> None:
    device = Device(db_path=tmp_path / "pc.db", remote=_remote_with_phone_entry())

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


def test_phone_timestamp_is_readable_by_pc_not_treated_as_oldest() -> None:
    state = json.loads((FIXTURES / "vault_with_phone_entry.json").read_text(encoding="utf-8"))
    phone = next(e for e in state["entries"] if e["uuid"] == PHONE_ENTRY_UUID)

    moment = parse_timestamp(phone["updated_at"])

    assert moment.isoformat() == "2026-12-08T10:15:30.123456+00:00"


def test_phone_entry_survives_pc_push_back(tmp_path: Path) -> None:
    remote = _remote_with_phone_entry()
    device = Device(db_path=tmp_path / "pc.db", remote=remote)

    device.engine.sync()
    device.add_entry(name="Dal PC")
    device.engine.sync()

    uuids = {entry["uuid"] for entry in remote.state["entries"]}
    assert PHONE_ENTRY_UUID in uuids
    assert len(uuids) == len(remote.state["entries"])
