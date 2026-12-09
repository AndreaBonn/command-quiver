"""Timestamp confrontabili fra formati storici diversi e fra dispositivi in fusi diversi.

Nel database convivono tre formati: ``CURRENT_TIMESTAMP`` di SQLite (UTC, con
spazio), ``datetime.now().isoformat()`` delle versioni precedenti (ora locale,
con "T", senza offset) e l'ISO UTC con offset scritto da ``utc_now_iso``.
Confrontarli come stringhe sbaglia l'ordine: il last-write-wins del sync passa
quindi sempre da ``parse_timestamp``.
"""

import logging
from datetime import datetime, timedelta, timezone

logger = logging.getLogger(__name__)

# Più vecchio di qualsiasi data reale: un timestamp mancante perde ogni confronto
_OLDEST = datetime.min.replace(tzinfo=timezone.utc)


def parse_timestamp(value: str | None) -> datetime:
    """Converte un timestamp salvato in un istante UTC confrontabile.

    Parameters
    ----------
    value : str | None
        Timestamp in uno dei formati storici. Senza offset, il separatore
        decide il fuso: spazio = UTC (SQLite), "T" = ora locale (Python).

    Returns
    -------
    datetime
        Istante con fuso UTC; per valori assenti o non validi un istante
        più vecchio di qualsiasi data reale.
    """
    if not value:
        return _OLDEST
    try:
        # Python 3.10 non legge il suffisso "Z" (UTC): lo riscrive come offset
        normalized = value[:-1] + "+00:00" if value.endswith(("Z", "z")) else value
        moment = datetime.fromisoformat(normalized)
    except ValueError:
        # Un valore corrotto perde ogni confronto last-write-wins: va lasciata traccia
        logger.warning("Timestamp non leggibile, trattato come il più vecchio: %r", value)
        return _OLDEST
    if moment.tzinfo is not None:
        return moment.astimezone(timezone.utc)
    if "T" in value:
        # astimezone() su un datetime naive lo interpreta come ora locale
        return moment.astimezone(timezone.utc)
    return moment.replace(tzinfo=timezone.utc)


def utc_now_iso() -> str:
    """Istante corrente in ISO 8601 UTC con offset: il formato unico delle nuove scritture."""
    return datetime.now(timezone.utc).isoformat()


def deletion_timestamp(updated_at: str | None, now: datetime | None = None) -> str:
    """Istante di cancellazione che batte sempre l'ultima modifica nota dell'entità.

    Il merge fa vincere una tombstone solo se strettamente più recente
    dell'``updated_at``: con l'orologio di un altro dispositivo in anticipo,
    ``now`` da solo perderebbe e la voce risorgerebbe al sync.

    Parameters
    ----------
    updated_at : str | None
        Ultima modifica dell'entità, in uno dei formati storici.
    now : datetime | None
        Istante corrente (UTC); se omesso si legge l'orologio.

    Returns
    -------
    str
        ``max(now, updated_at + 1 ms)`` in ISO UTC con offset ``+00:00``.
    """
    current = now if now is not None else datetime.now(timezone.utc)
    floor = parse_timestamp(updated_at) + timedelta(milliseconds=1)
    return max(current, floor).astimezone(timezone.utc).isoformat()
