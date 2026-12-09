"""SyncCoordinator: debounce, una sola sync alla volta, sync finale. Senza GTK."""

import logging

from command_quiver.core import sync_coordinator as sync_coordinator_module
from command_quiver.core.sync_coordinator import SyncCoordinator, SyncRuntime
from command_quiver.core.sync_engine import SyncResult
from tests.conftest import FakeRuntime


class FakeEngine:
    def __init__(self, outcome: SyncResult | Exception | None = None) -> None:
        self.outcome = outcome or SyncResult(success=True, message="ok")
        self.calls = 0

    def sync(self) -> SyncResult:
        self.calls += 1
        if isinstance(self.outcome, Exception):
            raise self.outcome
        return self.outcome


class Harness:
    """Coordinatore con motore e runtime finti; registra ciò che arriva alla UI."""

    def __init__(self, engine: FakeEngine | None = None, with_callbacks: bool = True) -> None:
        self.runtime = FakeRuntime()
        self.engine = engine or FakeEngine()
        self.started = 0
        self.finished: list[SyncResult] = []
        self.coordinator = SyncCoordinator(
            make_engine=lambda: self.engine,
            runtime=self.runtime.as_runtime(),
            on_started=(lambda: setattr(self, "started", self.started + 1))
            if with_callbacks
            else None,
            on_finished=self.finished.append if with_callbacks else None,
        )

    def enabled(self) -> "Harness":
        """Attiva il sync e lascia terminare il primo sync, lasciando il coordinatore a riposo."""
        self.coordinator.set_enabled(True)
        self.runtime.complete_syncs()
        return self


class TestDebounce:
    def test_request_soon_schedules_a_timer_with_the_debounce_delay(self) -> None:
        h = Harness().enabled()

        h.coordinator.request_soon()

        assert [seconds for _id, seconds in h.runtime.scheduled] == [30]
        assert h.coordinator.has_pending_request

    def test_request_soon_without_sync_enabled_schedules_nothing(self) -> None:
        h = Harness()

        h.coordinator.request_soon()

        assert h.runtime.scheduled == []
        assert not h.coordinator.has_pending_request

    def test_new_request_resets_the_pending_timer(self) -> None:
        h = Harness().enabled()

        h.coordinator.request_soon()
        first_id = h.runtime.scheduled[0][0]
        h.coordinator.request_soon()

        assert h.runtime.cancelled == [first_id]
        assert len(h.runtime.timers) == 1
        assert len(h.runtime.scheduled) == 2

    def test_first_request_has_nothing_to_cancel(self) -> None:
        h = Harness().enabled()

        h.coordinator.request_soon()

        assert h.runtime.cancelled == []

    def test_timer_fire_starts_a_sync_and_clears_the_pending_flag(self) -> None:
        h = Harness().enabled()
        h.coordinator.request_soon()
        before = len(h.runtime.spawned)

        returned = h.runtime.fire_timer()

        assert len(h.runtime.spawned) == before + 1
        assert not h.coordinator.has_pending_request
        assert returned is False  # True farebbe ripetere il timer a GLib

    def test_timer_fire_while_a_sync_is_running_is_ignored(self) -> None:
        h = Harness().enabled()
        h.coordinator.run_now()
        h.coordinator.request_soon()
        running_spawns = len(h.runtime.spawned)

        h.runtime.fire_timer()

        assert len(h.runtime.spawned) == running_spawns


class TestRunNow:
    def test_run_now_starts_one_sync_and_notifies_the_ui(self) -> None:
        h = Harness()
        h.coordinator.set_enabled(True)

        assert len(h.runtime.spawned) == 1
        assert h.started == 1
        assert h.coordinator.is_running

    def test_request_while_running_is_ignored(self) -> None:
        h = Harness()
        h.coordinator.set_enabled(True)

        h.coordinator.run_now()
        h.coordinator.run_now()

        assert len(h.runtime.spawned) == 1
        assert h.started == 1

    def test_debounce_fired_during_a_sync_runs_once_that_sync_ends(self) -> None:
        # Walk M1: enable -> edit -> timer_fires -> thread_done -> main_finish lasciava la modifica
        # senza sync fino al CRUD successivo (CLAUDE.md: "debounced 30s dopo CRUD")
        h = Harness().enabled()
        h.coordinator.run_now()
        h.coordinator.request_soon()
        h.runtime.fire_timer()
        spawned_while_running = len(h.runtime.spawned)

        h.runtime.complete_syncs()

        assert len(h.runtime.spawned) == spawned_while_running + 1
        assert h.coordinator.is_running

    def test_re_enabling_during_a_sync_still_runs_the_first_sync(self) -> None:
        h = Harness()
        h.coordinator.set_enabled(True)
        h.coordinator.set_enabled(False)
        h.coordinator.set_enabled(True)

        h.runtime.complete_syncs()

        assert len(h.runtime.spawned) == 2
        assert h.engine.calls == 1

    def test_request_during_a_sync_is_dropped_if_sync_is_disabled_meanwhile(self) -> None:
        h = Harness().enabled()
        h.coordinator.run_now()
        h.coordinator.request_soon()
        h.runtime.fire_timer()  # sync dovuta, rimandata alla fine di quella in corso
        h.coordinator.set_enabled(False)
        before = len(h.runtime.spawned)

        h.runtime.complete_syncs()

        assert len(h.runtime.spawned) == before
        assert not h.coordinator.is_running

    def test_final_sync_drops_a_deferred_sync_so_closing_starts_no_other(self) -> None:
        h = Harness().enabled()
        h.coordinator.run_now()
        h.coordinator.request_soon()
        h.runtime.fire_timer()
        h.coordinator.final_sync(timeout=5)
        before = len(h.runtime.spawned)

        h.runtime.complete_syncs()

        assert len(h.runtime.spawned) == before

    def test_sync_allowed_again_after_completion(self) -> None:
        h = Harness().enabled()

        h.coordinator.run_now()
        h.runtime.complete_syncs()
        h.coordinator.run_now()

        assert len(h.runtime.spawned) == 3  # primo sync + due run_now
        assert h.engine.calls == 2

    def test_run_now_without_sync_enabled_does_nothing(self) -> None:
        h = Harness()

        h.coordinator.run_now()

        assert h.runtime.spawned == []
        assert h.started == 0

    def test_finish_hands_the_result_to_the_ui_and_frees_the_flag(self) -> None:
        result = SyncResult(success=True, message="fatto", entries_pulled=3)
        h = Harness(FakeEngine(result))

        h.coordinator.set_enabled(True)
        assert h.coordinator.is_running
        returned = h.runtime.complete_syncs()

        assert h.finished == [result]
        assert not h.coordinator.is_running
        assert returned == [False]  # True farebbe ripetere l'idle a GLib

    def test_failed_result_reaches_the_ui_and_is_logged_as_warning(self, caplog) -> None:
        failed = SyncResult(success=False, message="401")
        h = Harness(FakeEngine(failed))

        with caplog.at_level(logging.INFO):
            h.coordinator.set_enabled(True)
            h.runtime.complete_syncs()

        assert h.finished == [failed]
        assert any(r.levelno == logging.WARNING and "401" in r.message for r in caplog.records)

    def test_exception_in_the_thread_becomes_an_error_result_and_frees_the_flag(self) -> None:
        h = Harness(FakeEngine(RuntimeError("rete esplosa")))

        h.coordinator.set_enabled(True)
        h.runtime.complete_syncs()

        (result,) = h.finished
        assert (result.success, result.message) == (False, "Errore interno sync")
        assert not h.coordinator.is_running
        h.coordinator.run_now()
        assert len(h.runtime.spawned) == 2

    def test_works_without_ui_callbacks(self) -> None:
        h = Harness(with_callbacks=False)

        h.coordinator.set_enabled(True)
        h.runtime.complete_syncs()

        assert h.engine.calls == 1
        assert not h.coordinator.is_running


class TestSetEnabled:
    def test_enabling_creates_the_engine_and_starts_the_first_sync(self) -> None:
        h = Harness()
        assert not h.coordinator.is_enabled

        h.coordinator.set_enabled(True)

        assert h.coordinator.is_enabled
        assert len(h.runtime.spawned) == 1

    def test_disabling_cancels_the_pending_timer(self) -> None:
        h = Harness().enabled()
        h.coordinator.request_soon()
        timer_id = h.runtime.scheduled[0][0]

        h.coordinator.set_enabled(False)

        assert h.runtime.cancelled == [timer_id]
        assert h.runtime.timers == {}
        assert not h.coordinator.has_pending_request
        assert not h.coordinator.is_enabled

    def test_after_disabling_no_sync_starts(self) -> None:
        h = Harness().enabled()
        h.coordinator.set_enabled(False)
        before = len(h.runtime.spawned)

        h.coordinator.run_now()
        h.coordinator.request_soon()

        assert len(h.runtime.spawned) == before
        assert h.runtime.timers == {}


class _ScriptedThread:
    """Thread finto che resta vivo finché ``join`` non lo fa terminare (se ``finishes_on_join``)."""

    def __init__(self, finishes_on_join: bool) -> None:
        self._alive = True
        self._finishes = finishes_on_join
        self.joined_with: float | None = None

    def join(self, timeout: float | None = None) -> None:
        self.joined_with = timeout
        if self._finishes:
            self._alive = False

    def is_alive(self) -> bool:
        return self._alive


class _HarnessWithRunningSync:
    """Coordinatore con una sync già in corso il cui thread finisce (o no) durante l'attesa."""

    def __init__(self, finishes_on_join: bool) -> None:
        self.spawned: list[_ScriptedThread] = []
        self._finishes = finishes_on_join
        runtime = FakeRuntime().as_runtime()
        runtime = SyncRuntime(
            schedule=runtime.schedule,
            cancel=runtime.cancel,
            call_on_main=runtime.call_on_main,
            spawn=self._spawn,
        )
        self.coordinator = SyncCoordinator(make_engine=FakeEngine, runtime=runtime)
        self.coordinator.set_enabled(True)  # primo sync: il thread resta in corso
        assert self.coordinator.is_running

    def _spawn(self, _target) -> _ScriptedThread:
        # Il thread della sync in corso finisce solo se atteso; quello finale subito
        thread = _ScriptedThread(finishes_on_join=self._finishes or bool(self.spawned))
        self.spawned.append(thread)
        return thread

    @property
    def running_thread(self) -> _ScriptedThread:
        return self.spawned[0]

    @property
    def final_thread(self) -> _ScriptedThread:
        return self.spawned[1]


class TestFinalSync:
    def test_final_sync_within_timeout_returns_true(self) -> None:
        h = Harness().enabled()
        before = len(h.runtime.spawned)

        done = h.coordinator.final_sync(timeout=5)

        assert done is True
        assert len(h.runtime.spawned) == before + 1
        assert h.runtime.threads[-1].joined_with == 5

    def test_final_sync_past_timeout_is_abandoned_with_a_warning(self, caplog) -> None:
        h = Harness().enabled()
        h.runtime.threads_stay_alive = True

        with caplog.at_level(logging.WARNING):
            done = h.coordinator.final_sync(timeout=5)

        assert done is False
        assert "Sync finale timeout" in caplog.text

    def test_final_sync_waits_for_running_sync_then_pushes(self, monkeypatch) -> None:
        h = _HarnessWithRunningSync(finishes_on_join=True)
        # La sync in corso finisce dopo 2 dei 5 secondi: alla finale ne restano 3
        clock = iter([100.0, 102.0])
        monkeypatch.setattr(sync_coordinator_module.time, "monotonic", lambda: next(clock))

        done = h.coordinator.final_sync(timeout=5)

        assert done is True
        assert h.running_thread.joined_with == 5
        # La sync in corso non è stata interrotta e ne è partita una finale dopo
        assert len(h.spawned) == 2
        assert h.final_thread.joined_with == 3

    def test_final_sync_with_no_time_left_does_not_start_another(self, monkeypatch, caplog) -> None:
        h = _HarnessWithRunningSync(finishes_on_join=True)
        # La sync in corso finisce proprio allo scadere dei 5 secondi
        clock = iter([100.0, 105.0])
        monkeypatch.setattr(sync_coordinator_module.time, "monotonic", lambda: next(clock))

        with caplog.at_level(logging.WARNING):
            done = h.coordinator.final_sync(timeout=5)

        assert done is False
        assert len(h.spawned) == 1
        assert "Sync finale timeout" in caplog.text

    def test_final_sync_never_starts_a_second_sync_without_a_thread_to_wait(self) -> None:
        h = _HarnessWithRunningSync(finishes_on_join=True)
        # Sync segnata in corso ma senza thread (spawn fallito dopo _running = True)
        h.coordinator._thread = None

        done = h.coordinator.final_sync(timeout=5)

        assert done is True
        assert len(h.spawned) == 1

    def test_final_sync_gives_up_when_running_sync_outlasts_the_timeout(self, caplog) -> None:
        h = _HarnessWithRunningSync(finishes_on_join=False)

        with caplog.at_level(logging.WARNING):
            done = h.coordinator.final_sync(timeout=5)

        assert done is False
        assert h.running_thread.joined_with == 5
        assert len(h.spawned) == 1  # nessuna seconda sync sopra quella in corso
        assert "Sync finale timeout" in caplog.text

    def test_final_sync_without_sync_enabled_does_nothing(self) -> None:
        h = Harness()

        assert h.coordinator.final_sync(timeout=5) is True
        assert h.runtime.spawned == []

    def test_final_sync_cancels_the_pending_debounce(self) -> None:
        h = Harness().enabled()
        h.coordinator.request_soon()
        timer_id = h.runtime.scheduled[0][0]

        h.coordinator.final_sync(timeout=5)

        assert h.runtime.cancelled == [timer_id]
        assert not h.coordinator.has_pending_request


class TestFinalSyncOutcome:
    """Il thread di chiusura riporta l'esito nel log del progetto, non nel vuoto."""

    def test_final_sync_exception_is_logged_not_raised(self, caplog) -> None:
        h = Harness().enabled()
        h.engine.outcome = RuntimeError("disco pieno")

        with caplog.at_level(logging.ERROR, logger="command_quiver.core.sync_coordinator"):
            h.coordinator.final_sync(timeout=5)
            h.runtime.complete_syncs()

        errors = [r for r in caplog.records if r.levelno == logging.ERROR]
        assert len(errors) == 1
        assert errors[0].exc_info is not None

    def test_final_sync_failed_result_is_logged_as_warning(self, caplog) -> None:
        h = Harness().enabled()
        h.engine.outcome = SyncResult(success=False, message="Token non valido")

        with caplog.at_level(logging.WARNING, logger="command_quiver.core.sync_coordinator"):
            h.coordinator.final_sync(timeout=5)
            h.runtime.complete_syncs()

        assert "Token non valido" in caplog.text

    def test_final_sync_success_logs_no_warning(self, caplog) -> None:
        """Positivo appaiato: un sync finale riuscito non produce avvisi."""
        h = Harness().enabled()

        with caplog.at_level(logging.WARNING, logger="command_quiver.core.sync_coordinator"):
            h.coordinator.final_sync(timeout=5)
            h.runtime.complete_syncs()

        assert [r for r in caplog.records if r.levelno >= logging.WARNING] == []
