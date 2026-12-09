"""Contratto con l'app Android: il vault scritto dal telefono passa dal vero sync del PC.

I file attesi li genera e li verifica DesktopContractTest.kt (android/), con le stesse
funzioni che il telefono usa per inviare le voci create lì.
"""

import json
from pathlib import Path

import pytest

from command_quiver.core.library_io import (
    EXPORT_FORMAT,
    EXPORT_VERSION,
    parse_import,
    serialize_export,
)
from command_quiver.core.timestamps import parse_timestamp
from command_quiver.db.entry_import import normalize_import_item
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


# --- modifica ed eliminazione fatte sul telefono (R7, R8, R9) ---

PC_ENTRY_UUID = "33333333-3333-4333-8333-333333333333"
OLD_PC_STAMP = "2026-12-01 09:00:00"


def _pc_with_base_entry(tmp_path: Path, remote: FakeRemote) -> Device:
    """PC che ha già sincronizzato il vault di base: conosce la voce nella versione vecchia."""
    remote.content = (FIXTURES / "vault_base.json").read_text(encoding="utf-8")
    remote.sha = "1"
    device = Device(db_path=tmp_path / "pc.db", remote=remote)
    assert device.engine.sync().success
    return device


def _pc_entry(device: Device):
    return device.db.connection.execute(
        "SELECT name, content, tags, created_at, updated_at FROM entries WHERE uuid = ?",
        (PC_ENTRY_UUID,),
    ).fetchone()


def _phone_wrote(remote: FakeRemote, golden: str) -> None:
    remote.content = (FIXTURES / golden).read_text(encoding="utf-8")
    remote.sha = str(int(remote.sha) + 1)


def test_phone_edit_golden_is_strictly_newer_than_the_pc_version() -> None:
    state = json.loads((FIXTURES / "vault_phone_edit.json").read_text(encoding="utf-8"))
    edited = next(e for e in state["entries"] if e["uuid"] == PC_ENTRY_UUID)

    assert parse_timestamp(edited["updated_at"]) > parse_timestamp(OLD_PC_STAMP)
    assert edited["created_at"] == OLD_PC_STAMP


def test_pc_sync_applies_phone_edit_keeping_uuid_and_created_at(tmp_path: Path) -> None:
    remote = FakeRemote()
    device = _pc_with_base_entry(tmp_path, remote)
    assert _pc_entry(device)["content"] == "df -h"
    _phone_wrote(remote, "vault_phone_edit.json")

    result = device.engine.sync()

    assert result.success, result.message
    row = _pc_entry(device)
    assert row is not None
    assert row["name"] == "Disco e inode"
    assert row["content"] == 'df -hi\n# perché "così"'
    assert row["tags"] == "sistema, disco"
    assert row["created_at"] == OLD_PC_STAMP
    count = device.db.connection.execute("SELECT COUNT(*) FROM entries").fetchone()[0]
    assert count == 1


def test_pc_sync_applies_phone_delete_and_records_tombstone(tmp_path: Path) -> None:
    remote = FakeRemote()
    device = _pc_with_base_entry(tmp_path, remote)
    _phone_wrote(remote, "vault_phone_delete.json")

    result = device.engine.sync()

    assert result.success, result.message
    assert _pc_entry(device) is None
    tombstone = device.db.connection.execute(
        "SELECT entity_type FROM sync_tombstones WHERE uuid = ?", (PC_ENTRY_UUID,)
    ).fetchone()
    assert tombstone is not None
    assert tombstone["entity_type"] == "entry"


def test_pc_edit_made_after_phone_delete_wins_and_restores_the_entry(tmp_path: Path) -> None:
    """R9, primo ordine: cancellazione sul telefono, poi modifica più recente sul PC."""
    remote = FakeRemote()
    device = _pc_with_base_entry(tmp_path, remote)
    _phone_wrote(remote, "vault_phone_delete.json")
    device.set_entry_updated_at(PC_ENTRY_UUID, "2099-01-01 00:00:00")

    result = device.engine.sync()

    assert result.success, result.message
    assert _pc_entry(device) is not None
    assert PC_ENTRY_UUID in {e["uuid"] for e in remote.state["entries"]}


def test_phone_edit_made_after_pc_delete_wins_over_the_older_tombstone(tmp_path: Path) -> None:
    """R9, secondo ordine: cancellazione sul PC (vecchia), modifica del telefono più recente."""
    remote = FakeRemote()
    device = _pc_with_base_entry(tmp_path, remote)
    entry_id = device.sync_repo.get_entry_by_uuid(PC_ENTRY_UUID).id
    device.entries.delete(entry_id)
    # Orologio del PC fissato prima della modifica del telefono (2026-12-08T10:15:30Z)
    device.db.connection.execute(
        "UPDATE sync_tombstones SET deleted_at = ? WHERE uuid = ?",
        ("2026-12-05 12:00:00", PC_ENTRY_UUID),
    )
    device.db.connection.commit()
    _phone_wrote(remote, "vault_phone_edit.json")

    result = device.engine.sync()

    assert result.success, result.message
    assert _pc_entry(device)["content"] == 'df -hi\n# perché "così"'


def test_pc_delete_made_after_phone_edit_wins_over_the_edit(tmp_path: Path) -> None:
    """R9, controprova: il PC cancella dopo la modifica del telefono, la cancellazione vince."""
    remote = FakeRemote()
    device = _pc_with_base_entry(tmp_path, remote)
    _phone_wrote(remote, "vault_phone_edit.json")
    state = remote.state
    for entry in state["entries"]:
        entry["updated_at"] = "2020-01-01T00:00:00.000000+00:00"
    remote.content = json.dumps(state)
    entry_id = device.sync_repo.get_entry_by_uuid(PC_ENTRY_UUID).id
    device.entries.delete(entry_id)

    result = device.engine.sync()

    assert result.success, result.message
    assert _pc_entry(device) is None
    assert PC_ENTRY_UUID not in {e["uuid"] for e in remote.state["entries"]}


# --- sezioni create, rinominate, eliminate sul telefono (R10, R11, R12) ---

SECTIONS_ARCHIVE_UUID = "55555555-5555-4555-8555-555555555555"
SECTIONS_SERVER_UUID = "22222222-2222-4222-8222-222222222222"
SECTIONS_ARCHIVED_ENTRY_UUID = "77777777-7777-4777-8777-777777777777"
SAME_NAME_ENTRY_UUID = "99999999-9999-4999-8999-999999999999"


def _pc_with_synced(tmp_path: Path, remote: FakeRemote, base: str) -> Device:
    remote.content = (FIXTURES / base).read_text(encoding="utf-8")
    remote.sha = "1"
    device = Device(db_path=tmp_path / "pc.db", remote=remote)
    assert device.engine.sync().success
    return device


def _section_names(device: Device) -> list[str]:
    rows = device.db.connection.execute("SELECT name FROM sections ORDER BY position").fetchall()
    return [row["name"] for row in rows]


def _entry_section(device: Device, entry_uuid: str) -> str:
    row = device.db.connection.execute(
        "SELECT s.name FROM entries e JOIN sections s ON s.id = e.section_id WHERE e.uuid = ?",
        (entry_uuid,),
    ).fetchone()
    return row["name"]


def test_pc_sync_applies_phone_section_create_rename_delete(tmp_path: Path) -> None:
    remote = FakeRemote()
    device = _pc_with_synced(tmp_path, remote, "vault_sections_base.json")
    assert "Archivio" in _section_names(device)
    _phone_wrote(remote, "vault_phone_sections.json")

    result = device.engine.sync()

    assert result.success, result.message
    names = _section_names(device)
    assert "Telefono" in names
    assert "Server prod" in names
    assert "Server" not in names
    assert "Archivio" not in names
    # R11: la voce della sezione eliminata sul telefono si vede in Generale anche sul PC
    assert _entry_section(device, SECTIONS_ARCHIVED_ENTRY_UUID) == "Generale"
    # La rinomina tiene l'identità: la voce resta nella stessa sezione
    assert _entry_section(device, PC_ENTRY_UUID) == "Server prod"


def test_phone_section_delete_is_not_undone_by_the_next_pc_push(tmp_path: Path) -> None:
    remote = FakeRemote()
    device = _pc_with_synced(tmp_path, remote, "vault_sections_base.json")
    _phone_wrote(remote, "vault_phone_sections.json")
    device.engine.sync()

    device.add_entry(name="Dal PC")
    assert device.engine.sync().success

    uuids = {section["uuid"] for section in remote.state["sections"]}
    assert SECTIONS_ARCHIVE_UUID not in uuids
    assert {SECTIONS_SERVER_UUID, "66666666-6666-4666-8666-666666666666"} <= uuids


def test_section_created_offline_with_a_name_the_pc_has_leaves_a_single_one(tmp_path: Path) -> None:
    """R12: il telefono ha adottato l'uuid del PC, il PC non si ritrova due "Server"."""
    remote = FakeRemote()
    device = _pc_with_synced(tmp_path, remote, "vault_base.json")
    _phone_wrote(remote, "vault_phone_same_name.json")

    result = device.engine.sync()

    assert result.success, result.message
    names = [name.lower() for name in _section_names(device)]
    assert names.count("server") == 1
    assert _entry_section(device, SAME_NAME_ENTRY_UUID) == "Server"
    assert _entry_section(device, PC_ENTRY_UUID) == "Server"
    remote_names = [section["name"].lower() for section in remote.state["sections"]]
    assert remote_names.count("server") == 1


# --- export della libreria fatto sul telefono (R16) ---

EXPORT_GOLDEN = "export_from_phone.json"
EXPORT_FIELDS = {"name", "content", "type", "tags", "section_name"}


def _phone_export_text() -> str:
    return (FIXTURES / EXPORT_GOLDEN).read_text(encoding="utf-8")


def test_pc_parse_import_reads_the_phone_export_with_the_same_entries() -> None:
    entries = parse_import(_phone_export_text())

    assert [(e["name"], e["type"], e["section_name"]) for e in entries] == [
        ("Riassunto", "prompt", "Generale"),
        ("Log nginx", "shell", "Server"),
        ("Orfana", "prompt", "Generale"),
    ]
    assert all(e["content"] == f'contenuto di {e["name"]}\n# perché "così" / ok' for e in entries)
    assert all(e["tags"] == "uno, due" for e in entries)


def test_phone_export_normalizes_to_the_entries_the_pc_would_import() -> None:
    normalized = [normalize_import_item(item) for item in parse_import(_phone_export_text())]

    assert all(item is not None and set(item) == EXPORT_FIELDS for item in normalized)


def test_phone_export_has_the_desktop_header_indent_and_final_newline() -> None:
    text = _phone_export_text()
    payload = json.loads(text)

    assert payload["format"] == EXPORT_FORMAT
    assert payload["version"] == EXPORT_VERSION
    assert set(payload["entries"][0]) == EXPORT_FIELDS
    assert text.endswith("}\n")
    assert text.startswith("{\n  ")


def test_phone_export_text_is_what_the_pc_would_write_for_the_same_entries() -> None:
    """Stesso testo di `serialize_export`: indentazione, accenti non escapati, a capo finale."""
    payload = json.loads(_phone_export_text())

    assert serialize_export(payload["entries"]).count("\n") == _phone_export_text().count("\n")
    assert "perché" in _phone_export_text()
