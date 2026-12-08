"""Test dell'eliminazione rimandata (E7): annullabile per qualche secondo, poi definitiva."""

from unittest.mock import MagicMock, patch

from command_quiver.ui.pending_delete import PendingDeletion


def test_start_does_not_delete_yet() -> None:
    commit = MagicMock()
    with patch("command_quiver.ui.pending_delete.GLib"):
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
    commit.assert_not_called()
    assert pending.entry_id == 7


def test_timeout_commits() -> None:
    commit = MagicMock()
    with patch("command_quiver.ui.pending_delete.GLib") as glib:
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
        timeout_callback = glib.timeout_add.call_args.args[1]
        timeout_callback()
    commit.assert_called_once_with(7)
    assert pending.entry_id is None


def test_undo_cancels_and_never_commits() -> None:
    commit = MagicMock()
    with patch("command_quiver.ui.pending_delete.GLib") as glib:
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
        assert pending.undo() == 7
        glib.source_remove.assert_called_once()
        pending.flush()
    commit.assert_not_called()


def test_new_delete_commits_previous_first() -> None:
    commit = MagicMock()
    with patch("command_quiver.ui.pending_delete.GLib"):
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
        pending.start(8)
    commit.assert_called_once_with(7)
    assert pending.entry_id == 8


def test_flush_commits_pending_now() -> None:
    commit = MagicMock()
    with patch("command_quiver.ui.pending_delete.GLib"):
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
        pending.flush()
        pending.flush()
    commit.assert_called_once_with(7)


class _FakeGLib:
    """Timer GLib finto: tiene i timer vivi e gli id rimossi."""

    SOURCE_REMOVE = False

    def __init__(self) -> None:
        self.live: dict[int, object] = {}
        self.removed: list[int] = []
        self.delays: list[int] = []
        self._next_id = 1

    def timeout_add(self, delay_ms: int, callback) -> int:
        timer_id = self._next_id
        self._next_id += 1
        self.live[timer_id] = callback
        self.delays.append(delay_ms)
        return timer_id

    def source_remove(self, timer_id: int) -> None:
        self.removed.append(timer_id)
        del self.live[timer_id]


def test_undo_window_is_five_seconds() -> None:
    glib = _FakeGLib()
    with patch("command_quiver.ui.pending_delete.GLib", glib):
        PendingDeletion(on_commit=MagicMock()).start(7)
    assert glib.delays == [5000]


def test_second_delete_gets_its_own_full_undo_window() -> None:
    commit = MagicMock()
    glib = _FakeGLib()
    with patch("command_quiver.ui.pending_delete.GLib", glib):
        pending = PendingDeletion(on_commit=commit)
        pending.start(7)
        first_timer = next(iter(glib.live))

        pending.start(8)

        # Il timer della prima non deve restare vivo: scadendo confermerebbe la seconda
        assert glib.removed == [first_timer]
        assert first_timer not in glib.live
        commit.assert_called_once_with(7)
        assert pending.entry_id == 8
        assert glib.delays == [5000, 5000]
        # Positivo appaiato: scade solo il timer della seconda e la conferma
        (second_callback,) = glib.live.values()
        second_callback()
    assert commit.call_args_list[-1].args == (8,)
    assert pending.entry_id is None
