"""Test di proprietà del SyncCoordinator: tutti gli stati raggiungibili, non solo i casi scritti.

Il coordinatore vero viene ricostruito da un dict a ogni passo; finti solo i thread e la
coda del main loop. Campo fantasma ``owed``: una sync è stata chiesta (CRUD a sync attivo,
o attivazione) e nessuna sync è partita dopo la richiesta.
"""

from command_quiver.core.sync_coordinator import SyncCoordinator, SyncRuntime
from command_quiver.core.sync_engine import SyncResult
from tests.state_walk import walk

_TIMER_ID = 7
_CLOSE_TIMEOUT = 5


class _Engine:
    def sync(self) -> SyncResult:
        return SyncResult(success=True, message="ok")


class _Thread:
    """Thread finto: con la rete veloce, join lo fa finire dentro il timeout."""

    def __init__(self, rec: dict, alive: bool) -> None:
        self.rec = rec
        self.alive = alive

    def join(self, timeout: float | None = None) -> None:
        if self.alive:
            self.alive = False
            self.rec["queued_finish"] = True

    def is_alive(self) -> bool:
        return self.alive


def _build(s: dict) -> tuple[SyncCoordinator, dict]:
    rec = {"spawned": 0, "queued_finish": s["queued_finish"], "ui_pending": s["ui_pending"]}

    def spawn(_target: object) -> _Thread:
        rec["spawned"] += 1
        return _Thread(rec=rec, alive=True)

    runtime = SyncRuntime(
        schedule=lambda _sec, _cb: _TIMER_ID,
        cancel=lambda _tid: None,
        call_on_main=lambda _fn, *_a: rec.__setitem__("queued_finish", True),
        spawn=spawn,
    )
    c = SyncCoordinator(
        make_engine=_Engine,
        runtime=runtime,
        on_started=lambda: rec.__setitem__("ui_pending", True),
        on_finished=lambda _r: rec.__setitem__("ui_pending", False),
    )
    c._engine = _Engine() if s["enabled"] else None
    c._timer_id = _TIMER_ID if s["timer"] else 0
    c._running = s["running"]
    c._rerun = s["rerun"]
    c._thread = None if s["thread"] == "none" else _Thread(rec=rec, alive=s["thread"] == "alive")
    return c, rec


def _read(c: SyncCoordinator, rec: dict, s: dict) -> dict:
    thread = "none" if c._thread is None else ("alive" if c._thread.is_alive() else "done")
    return {
        **s,
        "enabled": c.is_enabled,
        "timer": c.has_pending_request,
        "running": c.is_running,
        "rerun": c._rerun,
        "thread": thread,
        "queued_finish": rec["queued_finish"],
        "ui_pending": rec["ui_pending"],
        "alive_threads": s["alive_threads"] + rec["spawned"],
        "owed": False if rec["spawned"] else s["owed"],
    }


def _step(action):
    def event(s: dict) -> dict:
        if s["closed"]:
            return s
        c, rec = _build(s)
        owed = action(c, s)
        out = _read(c, rec, s)
        if owed is not None and not rec["spawned"]:
            out["owed"] = owed
        return out

    return event


def _edit(c: SyncCoordinator, s: dict) -> bool:
    # CRUD nella sidebar -> on_data_changed -> request_soon (app.py)
    c.request_soon()
    return True if s["enabled"] else s["owed"]


def _enable(c: SyncCoordinator, s: dict) -> bool | None:
    if s["enabled"]:
        return None
    c.set_enabled(True)
    return True


def _disable(c: SyncCoordinator, s: dict) -> bool | None:
    if not s["enabled"]:
        return None
    c.set_enabled(False)
    return False  # sync spenta: la riattivazione esporta tutto


def _timer(c: SyncCoordinator, s: dict) -> None:
    if s["timer"]:
        c._on_timer()


def _sync_now(c: SyncCoordinator, _s: dict) -> None:
    c.run_now()


def _thread_done(s: dict) -> dict:
    # Copia di work() in sync_coordinator.py: engine.sync(), poi call_on_main(_finish)
    if s["closed"] or s["alive_threads"] == 0:
        return s
    out = {**s, "alive_threads": s["alive_threads"] - 1, "queued_finish": True}
    if s["thread"] == "alive":
        out["thread"] = "done"
    return out


def _main_finish(s: dict) -> dict:
    if s["closed"] or not s["queued_finish"]:
        return s
    c, rec = _build(s)
    rec["queued_finish"] = False
    c._finish(SyncResult(success=True, message="ok"))
    return _read(c, rec, s)


def _close(s: dict) -> dict:
    if s["closed"]:
        return s
    c, rec = _build(s)
    finished = c.final_sync(timeout=_CLOSE_TIMEOUT)
    out = _read(c, rec, s)
    # La sync finale gira dentro final_sync ed esporta tutto
    return {**out, "closed": True, "alive_threads": 0, "owed": s["owed"] and not finished}


INIT = {
    "enabled": False,
    "timer": False,
    "running": False,
    "rerun": False,
    "thread": "none",
    "queued_finish": False,
    "ui_pending": False,
    "alive_threads": 0,
    "owed": False,
    "closed": False,
}
EVENTS = {
    "edit": _step(_edit),
    "enable": _step(_enable),
    "disable": _step(_disable),
    "timer_fires": _step(_timer),
    "sync_now": _step(_sync_now),
    "thread_done": _thread_done,
    "main_finish": _main_finish,
    "close": _close,
}


def _one_sync_at_a_time(s: dict) -> bool:
    # Docstring del modulo: "una sola sincronizzazione alla volta" (due push -> 409)
    return s["alive_threads"] <= 1


def _asked_sync_never_forgotten(s: dict) -> bool:
    # CLAUDE.md: sync "debounced 30s dopo CRUD"; set_enabled: "primo sync subito"
    idle = not (s["timer"] or s["running"] or s["queued_finish"] or s["alive_threads"])
    return not (s["owed"] and s["enabled"] and idle and not s["closed"])


def _ui_pending_iff_running(s: dict) -> bool:
    # SyncStatusBar: "in corso" solo mentre una sync gira davvero
    return s["closed"] or s["ui_pending"] == s["running"]


RULES = {
    "one sync at a time": _one_sync_at_a_time,
    "asked sync never forgotten": _asked_sync_never_forgotten,
    "ui pending iff running": _ui_pending_iff_running,
}


def test_every_reachable_state_keeps_the_coordinator_invariants() -> None:
    result = walk(init=INIT, events=EVENTS, rules=RULES, final=lambda s: s["closed"])

    assert result.violations == {}
    assert result.dead_ends == []
    assert result.states > 20


def test_each_invariant_can_fail() -> None:
    # Senza un caso che le viola, le regole potrebbero essere vere per costruzione
    assert not _one_sync_at_a_time({**INIT, "alive_threads": 2})
    assert not _asked_sync_never_forgotten({**INIT, "enabled": True, "owed": True})
    assert not _ui_pending_iff_running({**INIT, "ui_pending": True})
