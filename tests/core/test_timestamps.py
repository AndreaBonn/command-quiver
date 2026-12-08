"""Test della normalizzazione dei timestamp salvati in formati storici diversi."""

import logging
import time
from datetime import datetime, timedelta, timezone

import pytest

from command_quiver.core.timestamps import deletion_timestamp, parse_timestamp, utc_now_iso


def test_parse_timestamp_sqlite_default_format_is_read_as_utc() -> None:
    # CURRENT_TIMESTAMP di SQLite: UTC, separatore spazio, senza offset
    parsed = parse_timestamp("2026-10-10 12:00:00")

    assert parsed == datetime(2026, 10, 10, 12, 0, tzinfo=timezone.utc)


@pytest.fixture
def rome_timezone(monkeypatch: pytest.MonkeyPatch):
    # Fuso diverso da UTC: su una macchina in UTC "locale" e "UTC" coinciderebbero
    monkeypatch.setenv("TZ", "Europe/Rome")
    time.tzset()
    yield
    monkeypatch.undo()
    time.tzset()


@pytest.mark.usefixtures("rome_timezone")
def test_parse_timestamp_naive_iso_is_read_as_local_time() -> None:
    # datetime.now().isoformat(): ora locale, separatore "T", senza offset.
    # A ottobre Roma è UTC+2
    parsed = parse_timestamp("2026-10-10T12:00:00")

    assert parsed == datetime(2026, 10, 10, 10, 0, tzinfo=timezone.utc)


def test_parse_timestamp_with_offset_keeps_the_instant() -> None:
    parsed = parse_timestamp("2026-10-10T14:00:00+02:00")

    assert parsed == datetime(2026, 10, 10, 12, 0, tzinfo=timezone.utc)


@pytest.mark.parametrize("value", ["", None, "non è una data"], ids=["empty", "none", "garbage"])
def test_parse_timestamp_missing_or_invalid_is_older_than_any_date(value: str | None) -> None:
    parsed = parse_timestamp(value)

    assert parsed < parse_timestamp("1970-01-01 00:00:00")


def test_parse_timestamp_orders_mixed_formats_by_instant() -> None:
    """Regressione B2: a confronto di stringhe "T" vinceva sempre sullo spazio."""
    earlier_utc = "2026-10-10T11:00:00+00:00"
    later_sqlite = "2026-10-10 12:00:00"

    assert parse_timestamp(later_sqlite) > parse_timestamp(earlier_utc)


def test_utc_now_iso_is_current_utc_instant_with_offset() -> None:
    before = datetime.now(timezone.utc)

    value = utc_now_iso()

    moment = datetime.fromisoformat(value)
    assert moment.utcoffset() == timedelta(0)
    assert before <= moment <= datetime.now(timezone.utc)


def test_parse_timestamp_unparsable_value_is_logged(caplog: pytest.LogCaptureFixture) -> None:
    """Un timestamp corrotto perde ogni confronto LWW: almeno deve restare una traccia."""
    with caplog.at_level(logging.WARNING, logger="command_quiver.core.timestamps"):
        parse_timestamp("non è una data")

    assert "non è una data" in caplog.text


@pytest.mark.parametrize("value", ["", None], ids=["empty", "none"])
def test_parse_timestamp_missing_value_is_not_logged(
    caplog: pytest.LogCaptureFixture, value: str | None
) -> None:
    """Positivo appaiato: un timestamp assente è legittimo (record storici), niente avviso."""
    with caplog.at_level(logging.WARNING, logger="command_quiver.core.timestamps"):
        parse_timestamp(value)

    assert caplog.records == []


def test_parse_timestamp_z_suffix_is_read_as_utc() -> None:
    # "Z" è UTC in ISO 8601: Python 3.10 non lo legge con fromisoformat
    parsed = parse_timestamp("2026-01-02T00:00:00Z")

    assert parsed == datetime(2026, 1, 2, tzinfo=timezone.utc)


def test_parse_timestamp_z_suffix_wins_last_write_wins_against_older_offset_form() -> None:
    newer_z = parse_timestamp("2026-01-02T00:00:00Z")
    older_offset = parse_timestamp("2026-01-01T00:00:00+00:00")

    assert newer_z > older_offset


def test_parse_timestamp_z_suffix_is_not_logged_as_unreadable(
    caplog: pytest.LogCaptureFixture,
) -> None:
    with caplog.at_level(logging.WARNING, logger="command_quiver.core.timestamps"):
        parse_timestamp("2026-01-02T00:00:00Z")

    assert caplog.records == []


class _Py310Datetime(datetime):
    """fromisoformat come su Python 3.10, il minimo supportato: rifiuta il suffisso "Z"."""

    @classmethod
    def fromisoformat(cls, date_string: str) -> datetime:
        if date_string.endswith(("Z", "z")):
            raise ValueError(f"Invalid isoformat string: {date_string!r}")
        return super().fromisoformat(date_string)


def test_parse_timestamp_z_suffix_is_read_as_utc_on_python_310(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    # CI e sviluppo girano su 3.12, dove "Z" è già accettato: senza simulare la 3.10
    # la regressione non andrebbe mai rossa in nessun ambiente
    from command_quiver.core import timestamps

    monkeypatch.setattr(timestamps, "datetime", _Py310Datetime)

    assert parse_timestamp("2026-01-02T00:00:00Z") == datetime(2026, 1, 2, tzinfo=timezone.utc)
    assert parse_timestamp("2026-01-02T00:00:00+00:00") == datetime(2026, 1, 2, tzinfo=timezone.utc)


NOW = datetime(2026, 12, 9, 12, 0, tzinfo=timezone.utc)


def test_deletion_timestamp_past_updated_at_returns_now() -> None:
    assert deletion_timestamp(updated_at="2026-12-09T11:00:00+00:00", now=NOW) == (
        "2026-12-09T12:00:00+00:00"
    )


def test_deletion_timestamp_future_updated_at_is_one_millisecond_later() -> None:
    result = deletion_timestamp(updated_at="2026-12-09T13:00:00+00:00", now=NOW)

    assert result == "2026-12-09T13:00:00.001000+00:00"


def test_deletion_timestamp_equal_to_now_is_one_millisecond_later() -> None:
    result = deletion_timestamp(updated_at="2026-12-09T12:00:00+00:00", now=NOW)

    assert result == "2026-12-09T12:00:00.001000+00:00"


@pytest.mark.parametrize("missing", [None, "", "non una data"])
def test_deletion_timestamp_missing_or_invalid_updated_at_returns_now(missing) -> None:
    assert deletion_timestamp(updated_at=missing, now=NOW) == "2026-12-09T12:00:00+00:00"


def test_deletion_timestamp_reads_sqlite_format_as_utc() -> None:
    # "2026-12-09 13:00:00" senza offset e con spazio = UTC
    result = deletion_timestamp(updated_at="2026-12-09 13:00:00", now=NOW)

    assert result == "2026-12-09T13:00:00.001000+00:00"


def test_deletion_timestamp_offset_updated_at_is_written_in_utc_never_z() -> None:
    result = deletion_timestamp(updated_at="2026-12-09T15:00:00+02:00", now=NOW)

    assert result == "2026-12-09T13:00:00.001000+00:00"
    assert "Z" not in result


def test_deletion_timestamp_without_now_uses_current_time() -> None:
    before = datetime.now(timezone.utc)

    result = deletion_timestamp(updated_at=None)

    assert before <= datetime.fromisoformat(result) <= datetime.now(timezone.utc)
