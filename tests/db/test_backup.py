"""Backup periodici verificati sul filesystem e con SQLite reali."""

import logging
import os
import re
import sqlite3
from pathlib import Path

import pytest

from command_quiver.db.backup import auto_backup


def test_auto_backup_missing_database_skips_counter(tmp_path: Path) -> None:
    with sqlite3.connect(tmp_path / "source.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert not (tmp_path / ".backup_counter").exists()


def test_auto_backup_first_start_writes_counter_one(tmp_path: Path) -> None:
    """Positivo appaiato: con il database presente il contatore parte."""
    with sqlite3.connect(tmp_path / "vault.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert (tmp_path / ".backup_counter").read_text() == "1"


def test_auto_backup_unwritable_counter_does_not_raise(tmp_path: Path) -> None:
    # Una directory al posto del file rende impossibile scrivere il contatore
    counter = tmp_path / ".backup_counter"
    counter.mkdir()

    with sqlite3.connect(tmp_path / "vault.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert counter.is_dir()
    assert list(tmp_path.glob("vault.auto.bak.*")) == []


def test_auto_backup_fifth_start_updates_counter(tmp_path: Path) -> None:
    (tmp_path / ".backup_counter").write_text("4")

    with sqlite3.connect(tmp_path / "vault.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert (tmp_path / ".backup_counter").read_text() == "5"


def test_auto_backup_fifth_start_copies_committed_rows(tmp_path: Path) -> None:
    path = tmp_path / "vault.db"
    (tmp_path / ".backup_counter").write_text("4")
    with sqlite3.connect(path) as connection:
        connection.execute("CREATE TABLE saved (value TEXT)")
        connection.execute("INSERT INTO saved VALUES ('preserved')")
        connection.commit()

        auto_backup(connection, db_path=path)

    backup = next(tmp_path.glob("vault.auto.bak.*"))
    with sqlite3.connect(backup) as reader:
        assert reader.execute("SELECT value FROM saved").fetchall() == [("preserved",)]


def _prepare_four_backups(tmp_path: Path, oldest_is_dir: bool) -> Path:
    """Quattro backup per una soglia di tre: il più vecchio va eliminato."""
    oldest = tmp_path / "vault.auto.bak.20000101T000000"
    if oldest_is_dir:
        oldest.mkdir()
    else:
        oldest.touch()
    for day in ("02", "03"):
        (tmp_path / f"vault.auto.bak.200001{day}T000000").touch()
    (tmp_path / ".backup_counter").write_text("4")
    return oldest


def test_auto_backup_failed_prune_logs_warning_with_path(
    tmp_path: Path, caplog: pytest.LogCaptureFixture
) -> None:
    """Regressione DC4: la rimozione fallita di un vecchio backup non resta silenziosa."""
    # Una directory al posto del file fa fallire unlink()
    oldest = _prepare_four_backups(tmp_path, oldest_is_dir=True)

    with (
        sqlite3.connect(tmp_path / "vault.db") as connection,
        caplog.at_level(logging.WARNING, logger="command_quiver.db.backup"),
    ):
        auto_backup(connection, db_path=tmp_path / "vault.db")

    warnings = [r for r in caplog.records if r.levelno == logging.WARNING]
    assert len(warnings) == 1
    assert str(oldest) in warnings[0].getMessage()


def test_auto_backup_successful_prune_removes_oldest_without_warning(
    tmp_path: Path, caplog: pytest.LogCaptureFixture
) -> None:
    """Positivo appaiato: quando unlink riesce nessun avviso e il più vecchio sparisce."""
    oldest = _prepare_four_backups(tmp_path, oldest_is_dir=False)

    with (
        sqlite3.connect(tmp_path / "vault.db") as connection,
        caplog.at_level(logging.WARNING, logger="command_quiver.db.backup"),
    ):
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert [r for r in caplog.records if r.levelno == logging.WARNING] == []
    assert not oldest.exists()


class _FailingConnection:
    """Connessione la cui copia di backup fallisce a metà."""

    def backup(self, target: sqlite3.Connection) -> None:
        target.execute("CREATE TABLE half (x)")
        raise sqlite3.OperationalError("disk I/O error")


def test_auto_backup_failure_leaves_no_partial_copy(tmp_path: Path) -> None:
    """Una copia incompleta conterebbe fra le tre conservate, scalzandone una buona."""
    (tmp_path / "vault.db").touch()
    (tmp_path / ".backup_counter").write_text("4")

    auto_backup(_FailingConnection(), db_path=tmp_path / "vault.db")

    assert list(tmp_path.glob("vault.auto.bak.*")) == []


@pytest.mark.skipif(os.geteuid() == 0, reason="root ignora i permessi di scrittura")
def test_auto_backup_read_only_counter_creates_no_backup(tmp_path: Path) -> None:
    """Senza contatore scrivibile il quinto avvio non è contabile: niente copia.

    Il caso positivo appaiato è test_auto_backup_fifth_start_copies_committed_rows.
    """
    counter = tmp_path / ".backup_counter"
    counter.write_text("4")
    counter.chmod(0o444)

    with sqlite3.connect(tmp_path / "vault.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    assert list(tmp_path.glob("vault.auto.bak.*")) == []
    assert counter.read_text() == "4"


def test_auto_backup_name_carries_date_and_time_to_the_second(tmp_path: Path) -> None:
    (tmp_path / ".backup_counter").write_text("4")

    with sqlite3.connect(tmp_path / "vault.db") as connection:
        auto_backup(connection, db_path=tmp_path / "vault.db")

    names = [p.name for p in tmp_path.glob("vault.auto.bak.*")]
    assert len(names) == 1
    assert re.fullmatch(r"vault\.auto\.bak\.\d{8}T\d{6}", names[0])
