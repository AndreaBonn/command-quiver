"""Avvisi: un messaggio semplice non copre "Annulla", ma non va perso."""

from unittest.mock import MagicMock

import pytest

from tests.conftest import button_labelled, requires_display, wait_until


@pytest.fixture
def toast(gtk_init):
    from gi.repository import Gtk

    from command_quiver.ui.toast import ToastOverlay

    overlay = ToastOverlay(Gtk.Box())
    yield overlay
    overlay.cancel()


@requires_display
def test_plain_message_waits_for_action_toast_then_shows(toast) -> None:
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=MagicMock(), timeout_ms=30)
    toast.show_message("Impossibile scrivere il file")

    assert toast.message == "Eliminata: A"  # Annulla resta raggiungibile
    # La finestra di annullamento scade da sola: il messaggio in coda compare
    assert wait_until(lambda: toast.message == "Impossibile scrivere il file")


@requires_display
def test_plain_message_after_undo_click_shows(toast) -> None:
    undo = MagicMock()
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=undo)
    toast.show_message("Copiato: B")

    button_labelled(toast, "Annulla").emit("clicked")

    undo.assert_called_once()
    assert toast.message == "Copiato: B"


@requires_display
def test_message_hides_itself_after_its_timeout(toast) -> None:
    toast.show_message("Copiato: Log", timeout_ms=30)
    assert toast.message == "Copiato: Log"

    assert wait_until(lambda: toast.message == "")


@requires_display
def test_undo_clicked_after_its_window_expired_does_nothing(toast, monkeypatch) -> None:
    """Scaduto l'avviso, "Annulla" (ancora visibile mentre si chiude) non annulla più."""
    import sys

    # Un errore in un handler GTK non risale a emit(): PyGObject lo passa a excepthook
    handler_errors: list[BaseException] = []
    monkeypatch.setattr(sys, "excepthook", lambda _t, err, _tb: handler_errors.append(err))
    undo = MagicMock()
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=undo, timeout_ms=30)
    assert wait_until(lambda: toast.message == "")

    button_labelled(toast, "Annulla").emit("clicked")

    undo.assert_not_called()
    assert (toast.message, handler_errors) == ("", [])


@requires_display
def test_undo_clicked_within_its_window_undoes(toast) -> None:
    """Positivo appaiato: prima della scadenza lo stesso clic annulla."""
    undo = MagicMock()
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=undo, timeout_ms=5000)

    button_labelled(toast, "Annulla").emit("clicked")

    undo.assert_called_once_with()


@requires_display
def test_new_message_restarts_the_timer(toast) -> None:
    """Il timer del primo messaggio non nasconde il secondo prima del suo."""
    from tests.conftest import run_loop_for

    toast.show_message("Copiato: A", timeout_ms=30)
    toast.show_message("Copiato: B", timeout_ms=5000)

    run_loop_for(150)  # il timeout di A è scaduto da un pezzo

    assert toast.message == "Copiato: B"


@requires_display
def test_dismiss_action_hides_the_undo_and_shows_the_queued_message(toast) -> None:
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=MagicMock())
    toast.show_message("Copiato: B")

    toast.dismiss_action()

    assert toast.message == "Copiato: B"
    assert not toast._action.get_visible()


@requires_display
def test_dismiss_action_leaves_a_plain_message_alone(toast) -> None:
    toast.show_message("Copiato: B")

    toast.dismiss_action()

    assert toast.message == "Copiato: B"


@requires_display
def test_second_message_hides_after_its_own_timeout(toast) -> None:
    """Positivo appaiato: il secondo messaggio sparisce comunque alla sua scadenza."""
    toast.show_message("Copiato: A", timeout_ms=5000)
    toast.show_message("Copiato: B", timeout_ms=30)

    assert wait_until(lambda: toast.message == "")


def _action_widgets(toast):
    from gi.repository import Gtk

    from tests.conftest import descendants

    widgets = list(descendants(toast))
    button = next(w for w in widgets if isinstance(w, Gtk.Button))
    revealer = next(w for w in widgets if isinstance(w, Gtk.Revealer))
    return button, revealer


@requires_display
def test_plain_toast_has_no_action_button_and_lets_clicks_through(toast) -> None:
    toast.show_message("Copiato: A")

    button, revealer = _action_widgets(toast)

    assert button.get_visible() is False
    assert revealer.get_can_target() is False


@requires_display
def test_action_label_without_handler_shows_no_button(toast) -> None:
    toast.show_message("Copiato: A", action_label="Annulla")

    button, revealer = _action_widgets(toast)

    assert button.get_visible() is False
    assert revealer.get_can_target() is False


@requires_display
def test_action_toast_shows_button_and_is_targetable(toast) -> None:
    toast.show_message("Eliminata: A", action_label="Annulla", on_action=MagicMock())

    button, revealer = _action_widgets(toast)

    assert button.get_visible() is True
    assert button.get_label() == "Annulla"
    assert revealer.get_can_target() is True


def test_long_unbroken_name_wraps_inside_a_narrow_window(toast) -> None:
    # "Copiato: <nome>" con un nome senza spazi non deve uscire dai bordi della finestra
    from gi.repository import Gtk

    toast.show_message("Copiato: " + "n" * 100)

    assert toast._label.measure(Gtk.Orientation.HORIZONTAL, -1)[0] <= 300
    assert "insert-hyphens false" in toast._label.get_attributes().to_string()
