"""Stati vuoti della lista: cosa legge l'utente e quali azioni gli vengono offerte."""

from unittest.mock import MagicMock, call

import pytest

from command_quiver.core.i18n import init as i18n_init
from tests.conftest import button_labelled, descendants, requires_display


@pytest.fixture(autouse=True)
def _italian() -> None:
    i18n_init("it")


def _actions() -> dict[str, MagicMock]:
    return {
        name: MagicMock()
        for name in ("on_create", "on_add_samples", "on_search_all", "on_clear_search")
    }


@requires_display
def test_empty_section_add_button_calls_create(gtk_init) -> None:
    widget, actions = _build(library_empty=False, section_name="Git")
    button_labelled(widget, "Aggiungi in Git").emit("clicked")
    assert {name: action.call_args_list for name, action in actions.items()} == {
        "on_create": [call()],
        "on_add_samples": [],
        "on_search_all": [],
        "on_clear_search": [],
    }


def _build(**context):
    from command_quiver.ui.empty_states import EmptyActions, EmptyContext, build_empty_state

    actions = _actions()
    return build_empty_state(EmptyContext(**context), EmptyActions(**actions)), actions


def _texts(widget) -> list[str]:
    from gi.repository import Gtk

    return [w.get_label() for w in descendants(widget) if isinstance(w, Gtk.Label)]


def _button_labels(widget) -> list[str]:
    from gi.repository import Gtk

    return [w.get_label() for w in descendants(widget) if isinstance(w, Gtk.Button)]


@requires_display
class TestSearchEmpty:
    def test_query_takes_priority_over_empty_library(self, gtk_init) -> None:
        widget, _actions = _build(library_empty=True, query="zzz")

        assert "Nessun risultato per «zzz»" in _texts(widget)
        assert _button_labels(widget) == ["Cancella ricerca"]

    def test_search_in_all_sections_echoes_query_and_offers_only_clear(self, gtk_init) -> None:
        widget, actions = _build(library_empty=False, query="zzz", section_name=None)

        assert "Nessun risultato per «zzz»" in _texts(widget)
        assert _button_labels(widget) == ["Cancella ricerca"]
        button_labelled(widget, "Cancella ricerca").emit("clicked")
        actions["on_clear_search"].assert_called_once_with()

    def test_search_in_a_section_names_it_and_offers_to_widen(self, gtk_init) -> None:
        widget, actions = _build(library_empty=False, query="zzz", section_name="Git")

        assert "Nessun risultato per «zzz» in Git" in _texts(widget)
        assert "La ricerca guarda solo nella sezione selezionata." in _texts(widget)
        assert _button_labels(widget) == ["Cerca in tutte le sezioni", "Cancella ricerca"]
        button_labelled(widget, "Cerca in tutte le sezioni").emit("clicked")
        actions["on_search_all"].assert_called_once_with()


@requires_display
class TestWelcomeActions:
    @pytest.mark.parametrize(
        ("label", "callback"),
        [("Crea la prima voce", "on_create"), ("Prova con 6 esempi", "on_add_samples")],
    )
    def test_welcome_button_calls_matching_action(self, gtk_init, label, callback) -> None:
        widget, actions = _build(library_empty=True)

        button_labelled(widget, label).emit("clicked")

        assert {name: action.call_args_list for name, action in actions.items()} == {
            name: [call()] if name == callback else [] for name in actions
        }


@requires_display
@pytest.mark.parametrize("section_name", [None, "Generale"], ids=["all", "in-section"])
def test_search_empty_long_query_without_spaces_does_not_widen_the_window(
    gtk_init, section_name
) -> None:
    # Una URL incollata nella ricerca non deve imporre la propria larghezza alla finestra
    from gi.repository import Gtk

    short, _ = _build(library_empty=False, query="zzz", section_name=section_name)
    long_url, _ = _build(
        library_empty=False, query="https://x.example/" + "a" * 300, section_name=section_name
    )

    def minimum_width(widget) -> int:
        return widget.measure(Gtk.Orientation.HORIZONTAL, -1)[0]

    assert minimum_width(long_url) <= minimum_width(short) + 50


@requires_display
@pytest.mark.parametrize("name", ["s" * 60, "parola " * 9], ids=["unbroken", "spaced"])
def test_section_empty_long_name_does_not_widen_the_window(gtk_init, name) -> None:
    # Il nome della sezione compare nel titolo e nel bottone: nessuno dei due allarga la finestra
    from gi.repository import Gtk

    short, _ = _build(library_empty=False, section_name="Generale")
    long_name, _ = _build(library_empty=False, section_name=name)

    def minimum_width(widget) -> int:
        return widget.measure(Gtk.Orientation.HORIZONTAL, -1)[0]

    assert minimum_width(long_name) <= minimum_width(short) + 50
    assert f"Aggiungi in {name}" in _button_labels(long_name)
    button = button_labelled(long_name, f"Aggiungi in {name}")
    assert button.get_tooltip_text() == f"Aggiungi in {name}"


@requires_display
@pytest.mark.parametrize(
    "context",
    [{"query": "https://x.example/" + "a" * 300}, {"section_name": "s" * 60}],
    ids=["search-title", "section-title"],
)
def test_empty_title_breaks_without_showing_hyphens(gtk_init, context) -> None:
    # Il titolo fa l'eco di ciò che l'utente ha scritto: un trattino a capo lo altererebbe
    from gi.repository import Gtk

    echoed = next(iter(context.values()))
    widget, _ = _build(library_empty=False, **context)

    title = next(
        w for w in descendants(widget) if isinstance(w, Gtk.Label) and echoed in w.get_label()
    )
    attributes = title.get_attributes()

    assert attributes is not None
    assert "insert-hyphens false" in attributes.to_string()
