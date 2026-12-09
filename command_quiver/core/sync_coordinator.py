"""Coordinamento del sync: una sola sincronizzazione alla volta, debounce e sync finale.

Nessun import di GTK/GLib: timer, main loop e thread arrivano dall'esterno
(``SyncRuntime``), così la logica si prova con scheduler finti e senza display.
"""

import logging
import time
from collections.abc import Callable
from dataclasses import dataclass
from typing import Any, Protocol

from command_quiver.core.sync_engine import SyncResult

logger = logging.getLogger(__name__)

# Secondi di attesa dopo l'ultima modifica prima di pushare
DEBOUNCE_SECONDS = 30


class SyncEngineLike(Protocol):
    """Ciò che il coordinatore chiede al motore di sync."""

    def sync(self) -> SyncResult: ...


class ThreadHandle(Protocol):
    """Thread già avviato, di cui si può attendere la fine."""

    def join(self, timeout: float | None = None) -> None: ...

    def is_alive(self) -> bool: ...


@dataclass(frozen=True)
class SyncRuntime:
    """Equivalenti iniettabili di GLib.timeout_add_seconds, source_remove, idle_add e Thread."""

    schedule: Callable[[int, Callable[[], bool]], int]
    cancel: Callable[[int], None]
    call_on_main: Callable[..., Any]
    spawn: Callable[[Callable[[], object]], ThreadHandle]


class SyncCoordinator:
    """Decide quando far partire il sync e garantisce che non ne girino due insieme."""

    def __init__(
        self,
        make_engine: Callable[[], SyncEngineLike],
        runtime: SyncRuntime,
        on_started: Callable[[], None] | None = None,
        on_finished: Callable[[SyncResult], None] | None = None,
    ) -> None:
        self._make_engine = make_engine
        self._runtime = runtime
        self._on_started = on_started
        self._on_finished = on_finished
        self._engine: SyncEngineLike | None = None
        self._timer_id = 0
        self._running = False
        # Sync dovuta mentre ne gira un'altra: parte appena quella finisce
        # (come resyncRequested su Android)
        self._rerun = False
        self._thread: ThreadHandle | None = None

    @property
    def is_enabled(self) -> bool:
        """Vero se esiste un motore di sync attivo."""
        return self._engine is not None

    @property
    def is_running(self) -> bool:
        """Vero se una sincronizzazione è in corso."""
        return self._running

    @property
    def has_pending_request(self) -> bool:
        """Vero se un sync è in attesa del debounce."""
        return self._timer_id != 0

    def set_enabled(self, enabled: bool) -> None:
        """Attiva (nuovo motore e primo sync subito) o disattiva il sync."""
        if enabled:
            self._engine = self._make_engine()
            self._run_or_defer()
            logger.info("Sync attivato, primo sync avviato")
        else:
            self._cancel_timer()
            self._engine = None
            logger.info("Sync disattivato")

    def request_soon(self) -> None:
        """Programma un sync fra ``DEBOUNCE_SECONDS``; ogni richiesta azzera l'attesa."""
        if self._engine is None:
            return
        self._cancel_timer()
        self._timer_id = self._runtime.schedule(DEBOUNCE_SECONDS, self._on_timer)

    def run_now(self) -> None:
        """Avvia un sync in background, a meno che ne sia già in corso uno."""
        if self._engine is None or self._running:
            # Due push in parallelo usano lo stesso SHA e il secondo prende 409
            return
        self._running = True
        if self._on_started is not None:
            self._on_started()
        engine = self._engine

        def work() -> None:
            try:
                result = engine.sync()
            except Exception:
                logger.exception("Eccezione non gestita nel thread sync")
                result = SyncResult(success=False, message="Errore interno sync")
            self._runtime.call_on_main(self._finish, result)

        self._thread = self._runtime.spawn(work)

    def final_sync(self, timeout: float) -> bool:
        """Sync di chiusura: attende al più ``timeout`` secondi.

        Parameters
        ----------
        timeout : float
            Secondi massimi di attesa in totale, per non bloccare la chiusura
            con la rete lenta. Una sync già in corso viene attesa (non interrotta)
            dentro questo stesso tempo; la sync finale usa quello che resta.

        Returns
        -------
        bool
            False se si è abbandonato per timeout (sync in corso non finita
            o sync finale troppo lenta); True se è finito o non c'era nulla da fare.
        """
        self._cancel_timer()
        # La sync finale esporta tutto: una rimandata partirebbe dal _finish accodato, a chiusura
        # già in corso
        self._rerun = False
        if self._engine is None:
            return True
        engine = self._engine
        remaining = timeout
        if self._running:
            # Un secondo push userebbe lo stesso SHA (409): si attende la sync in corso,
            # così le modifiche fatte dopo il suo avvio partono nella sync finale
            if self._thread is None:
                # Sync segnata in corso senza thread da attendere: mai una seconda sopra
                return True
            deadline = time.monotonic() + timeout
            self._thread.join(timeout=timeout)
            remaining = deadline - time.monotonic()
            if self._thread.is_alive() or remaining <= 0:
                logger.warning("Sync finale timeout, chiusura senza attendere")
                return False
        thread = self._runtime.spawn(lambda: _run_final_sync(engine))
        thread.join(timeout=remaining)
        if thread.is_alive():
            logger.warning("Sync finale timeout, chiusura senza attendere")
            return False
        return True

    def _on_timer(self) -> bool:
        self._timer_id = 0
        self._run_or_defer()
        return False  # Non ripetere

    def _run_or_defer(self) -> None:
        """Sync dovuta (debounce scaduto, sync attivata): se ne gira una, parte alla sua fine.

        Ignorarla lascerebbe la modifica fatta durante la sync ferma fino al CRUD successivo.
        Un "Sincronizza ora" premuto durante una sync resta invece ignorato (``run_now``).
        """
        if self._running:
            self._rerun = True
            logger.info("Sync già in corso, quella dovuta partirà alla sua fine")
            return
        self.run_now()

    def _cancel_timer(self) -> None:
        if self._timer_id:
            self._runtime.cancel(self._timer_id)
            self._timer_id = 0

    def _finish(self, result: SyncResult) -> bool:
        """Eseguita sul main loop: libera il flag e avvisa la UI."""
        self._running = False
        if result.success:
            logger.info("Sync completato: %s", result.message)
        else:
            logger.warning("Sync fallito: %s", result.message)
        if self._on_finished is not None:
            self._on_finished(result)
        rerun, self._rerun = self._rerun, False
        if rerun:
            self.run_now()
        return False  # Rimuovi da idle


def _run_final_sync(engine: SyncEngineLike) -> None:
    """Corpo del thread di chiusura, che non passa da ``_finish``.

    Esito ed eccezioni vanno loggati qui: altrimenti un'eccezione finisce
    nell'excepthook di threading, fuori dal log del progetto, e un sync
    fallito risulta riuscito.
    """
    try:
        result = engine.sync()
    except Exception:
        logger.exception("Eccezione nel sync finale")
        return
    if not result.success:
        logger.warning("Sync finale fallito: %s", result.message)
