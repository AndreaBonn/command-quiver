"""Test per EntryRow e EntryListWidget: rendering, azioni copia/esegui."""

from unittest.mock import MagicMock, patch

from command_quiver.db.models import Entry
from tests.conftest import descendants, requires_display


def _make_entry(
    entry_id: int = 1,
    name: str = "Test Entry",
    content: str = "echo hello",
    entry_type: str = "shell",
    section_id: int = 1,
) -> Entry:
    """Helper per creare un Entry di test."""
    return Entry(
        id=entry_id,
        name=name,
        content=content,
        section_id=section_id,
        type=entry_type,
        tags="test",
        personal_pos=0,
        created_at="2026-01-01",
        updated_at="2026-01-01",
        section_name="Shell Commands",
    )


def _row_count(widget) -> int:
    """Righe realmente presenti nel list box (non la lista logica ``.entries``)."""
    count = 0
    while widget._list_box.get_row_at_index(count) is not None:
        count += 1
    return count


def _button_icons(root) -> list[str]:
    from gi.repository import Gtk

    return [w.get_icon_name() for w in descendants(root) if isinstance(w, Gtk.Button)]


@requires_display
class TestEntryRow:
    """Test widget riga voce."""

    def test_creates_with_shell_entry(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(entry_type="shell")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))
        labels = [w.get_label() for w in descendants(row) if hasattr(w, "get_label")]
        assert {"Test Entry", "echo hello", "Comando", "test"} <= set(labels)

    def test_creates_with_prompt_entry(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(entry_type="prompt")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))
        labels = [w.get_label() for w in descendants(row) if hasattr(w, "get_label")]
        assert {"Test Entry", "echo hello", "Prompt", "test"} <= set(labels)

    def test_long_name_uses_end_ellipsis_and_keeps_full_label(self, gtk_init) -> None:
        from gi.repository import Gtk, Pango

        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        long_name = "A" * 50
        entry = _make_entry(name=long_name)
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))
        label = next(
            w
            for w in descendants(row)
            if isinstance(w, Gtk.Label) and w.has_css_class("entry-name")
        )
        assert (label.get_label(), label.get_ellipsize()) == (long_name, Pango.EllipsizeMode.END)

    def test_execute_button_present_for_shell_and_absent_for_prompt(self, gtk_init) -> None:
        from gi.repository import Gtk

        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        buttons = {}
        for kind in ("shell", "prompt"):
            row = EntryRow(
                entry=_make_entry(entry_type=kind), callbacks=RowCallbacks(on_edit=lambda _: None)
            )
            buttons[kind] = [
                w.get_icon_name() for w in descendants(row) if isinstance(w, Gtk.Button)
            ]

        icon = "media-playback-start-symbolic"
        assert (buttons["shell"].count(icon), buttons["prompt"].count(icon)) == (1, 0)

    def test_copy_records_entry_id_for_usage_ranking(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        used: list[int] = []
        row = EntryRow(
            entry=_make_entry(entry_id=42),
            callbacks=RowCallbacks(on_edit=lambda _: None, on_use=used.append),
        )
        with patch("command_quiver.ui.entry_list.copy_to_clipboard", return_value=True):
            row._copy_btn.emit("clicked")

        assert used == [42]

    def test_execute_records_entry_id_for_usage_ranking(self, gtk_init) -> None:
        from gi.repository import Gtk

        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        used: list[int] = []
        row = EntryRow(
            entry=_make_entry(entry_id=73),
            callbacks=RowCallbacks(on_edit=lambda _: None, on_use=used.append),
        )
        button = next(
            w
            for w in descendants(row)
            if isinstance(w, Gtk.Button) and w.get_icon_name() == "media-playback-start-symbolic"
        )
        with patch("command_quiver.ui.entry_list.execute_in_terminal", return_value=True):
            button.emit("clicked")

        assert used == [73]

    def test_copy_button_calls_clipboard(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(content="docker ps -a")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        with patch(
            "command_quiver.ui.entry_list.copy_to_clipboard",
            return_value=True,
        ) as mock_copy:
            row._on_copy(None)
            mock_copy.assert_called_once_with("docker ps -a")

    def test_copy_feedback_changes_icon(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry()
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        with patch(
            "command_quiver.ui.entry_list.copy_to_clipboard",
            return_value=True,
        ):
            row._on_copy(None)
            assert row._copy_btn.get_icon_name() == "object-select-symbolic"

    def test_copy_no_feedback_on_failure(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry()
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        with patch(
            "command_quiver.ui.entry_list.copy_to_clipboard",
            return_value=False,
        ):
            row._on_copy(None)
            # Icona non cambiata
            assert row._copy_btn.get_icon_name() == "edit-copy-symbolic"

    def test_reset_copy_icon(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry()
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))
        with patch("command_quiver.ui.entry_list.copy_to_clipboard", return_value=True):
            row._on_copy(None)
        assert row._copy_btn.has_css_class("copy-success")

        result = row._reset_copy_icon()
        assert row._copy_btn.get_icon_name() == "edit-copy-symbolic"
        assert not row._copy_btn.has_css_class("copy-success")
        # Deve restituire SOURCE_REMOVE per fermare il timer
        from gi.repository import GLib

        assert result == GLib.SOURCE_REMOVE

    def test_execute_calls_terminal(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(content="ls -la", entry_type="shell")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        with patch(
            "command_quiver.ui.entry_list.execute_in_terminal",
            return_value=True,
        ) as mock_exec:
            row._on_execute(None)
            mock_exec.assert_called_once_with("ls -la")

    def test_execute_handles_terminal_not_found(self, gtk_init) -> None:
        from command_quiver.core.executor import TerminalNotFoundError
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(entry_type="shell")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        with patch(
            "command_quiver.ui.entry_list.execute_in_terminal",
            side_effect=TerminalNotFoundError(),
        ):
            # Non deve sollevare eccezioni
            row._on_execute(None)


@requires_display
class TestEntryListWidget:
    """Test widget lista voci."""

    def test_creates_empty_list(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        assert widget.entries == []
        assert _row_count(widget) == 0

    def test_update_entries_populates_list(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        entries = [_make_entry(entry_id=i, name=f"Entry {i}") for i in range(3)]

        widget.update_entries(entries)
        assert len(widget.entries) == 3
        assert _row_count(widget) == 3

    def test_update_entries_clears_previous(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))

        # Prima popolazione
        widget.update_entries([_make_entry(entry_id=1)])
        # Seconda popolazione
        entries = [_make_entry(entry_id=i) for i in range(5)]
        widget.update_entries(entries)
        assert len(widget.entries) == 5
        assert _row_count(widget) == 5

    def test_update_entries_with_fewer_entries_shrinks_rows(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        widget.update_entries([_make_entry(entry_id=i) for i in range(3)])
        assert _row_count(widget) == 3

        widget.update_entries([_make_entry(entry_id=9)])

        assert _row_count(widget) == 1
        assert widget._list_box.get_row_at_index(0).get_child().entry.id == 9

    def test_update_with_empty_list(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        widget.update_entries([_make_entry()])
        assert _row_count(widget) == 1
        widget.update_entries([])
        assert widget.entries == []
        assert _row_count(widget) == 0

    def test_row_activated_copies_content(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        entry = _make_entry()
        widget.update_entries([entry])

        # Simula attivazione della prima riga -> deve copiare, non aprire editor
        row = widget._list_box.get_row_at_index(0)
        assert row is not None
        with patch(
            "command_quiver.ui.entry_list.copy_to_clipboard", return_value=True
        ) as mock_copy:
            widget._on_row_activated(widget._list_box, row)
            mock_copy.assert_called_once_with(entry.content)


@requires_display
class TestEntryRowEditClick:
    """Test click su bottone modifica."""

    def test_edit_click_calls_callback(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry()
        mock_edit = MagicMock()
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=mock_edit))

        row._on_edit_clicked(None)
        mock_edit.assert_called_once_with(entry)


@requires_display
class TestEntryRowTerminalError:
    """Test dialog errore terminale."""

    def test_terminal_error_no_crash_without_window(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(entry_type="shell")
        row = EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock()))

        # get_root() non restituisce una Window → noop
        row._show_terminal_error("Test error")

    def test_update_entries_with_show_move_builds_rows_without_arrow_buttons(
        self, gtk_init
    ) -> None:
        """Lo spostamento è per maniglia e Alt+frecce: nessun bottone freccia nelle righe."""
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(
            RowCallbacks(on_edit=MagicMock(), on_move=MagicMock(), on_reorder=MagicMock())
        )
        entries = [_make_entry(entry_id=i, name=f"E{i}") for i in range(3)]

        widget.update_entries(entries, show_move=True)

        assert _row_count(widget) == 3
        for index in range(3):
            row = widget._list_box.get_row_at_index(index).get_child()
            icons = _button_icons(row)
            assert "edit-copy-symbolic" in icons  # la ricerca vede davvero i pulsanti
            assert "go-up-symbolic" not in icons
            assert "go-down-symbolic" not in icons
            assert row.drag_handle is not None


@requires_display
class TestKeyboardReorder:
    """M8: nell'ordine Personale Alt+↑/↓ sposta la riga selezionata (al posto delle frecce)."""

    def _widget(self, on_move: MagicMock, show_move: bool = True):
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock(), on_move=on_move))
        widget.update_entries([_make_entry(entry_id=i, name=f"E{i}") for i in range(3)], show_move)
        widget._list_box.set_focus_child(widget._list_box.get_row_at_index(1))
        return widget

    def _press(self, widget, keyval: int, alt: bool = True) -> bool:
        from gi.repository import Gdk

        state = Gdk.ModifierType.ALT_MASK if alt else Gdk.ModifierType(0)
        return widget._on_key_pressed(None, keyval, 0, state)

    def test_alt_up_moves_focused_row_up(self, gtk_init) -> None:
        from gi.repository import Gdk

        on_move = MagicMock()
        assert self._press(self._widget(on_move), Gdk.KEY_Up) is True
        on_move.assert_called_once_with(1, -1)

    def test_alt_down_moves_focused_row_down(self, gtk_init) -> None:
        from gi.repository import Gdk

        on_move = MagicMock()
        self._press(self._widget(on_move), Gdk.KEY_Down)
        on_move.assert_called_once_with(1, 1)

    def test_plain_arrows_keep_normal_navigation(self, gtk_init) -> None:
        from gi.repository import Gdk

        on_move = MagicMock()
        assert self._press(self._widget(on_move), Gdk.KEY_Down, alt=False) is False
        on_move.assert_not_called()

    def test_no_move_outside_personal_order(self, gtk_init) -> None:
        from gi.repository import Gdk

        on_move = MagicMock()
        assert self._press(self._widget(on_move, show_move=False), Gdk.KEY_Up) is False
        on_move.assert_not_called()

    def test_rows_have_no_arrow_buttons(self, gtk_init) -> None:
        from gi.repository import Gtk

        widget = self._widget(MagicMock())
        row = widget._list_box.get_row_at_index(0).get_child()
        icons = []
        pending = [row]
        while pending:
            child = pending.pop().get_first_child()
            while child is not None:
                if isinstance(child, Gtk.Button):
                    icons.append(child.get_icon_name())
                pending.append(child)
                child = child.get_next_sibling()
        assert "edit-copy-symbolic" in icons  # la ricerca vede davvero i pulsanti
        assert "go-up-symbolic" not in icons
        assert "go-down-symbolic" not in icons


@requires_display
def test_alt_arrow_on_empty_state_does_not_crash(gtk_init) -> None:
    from gi.repository import Gdk, Gtk

    from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

    on_move = MagicMock()
    widget = EntryListWidget(RowCallbacks(on_edit=MagicMock(), on_move=on_move))
    placeholder = Gtk.Box()
    widget.update_entries([], show_move=True, empty_state=placeholder)
    with patch.object(widget._list_box, "get_focus_child", return_value=placeholder):
        handled = widget._on_key_pressed(None, Gdk.KEY_Up, 0, Gdk.ModifierType.ALT_MASK)
    assert handled is False
    on_move.assert_not_called()


@requires_display
class TestRowCallbacks:
    def _row(self, entry_type="shell", **callbacks):
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks

        entry = _make_entry(entry_type=entry_type)
        return EntryRow(entry=entry, callbacks=RowCallbacks(on_edit=MagicMock(), **callbacks))

    def test_clicking_a_tag_chip_passes_the_tag(self, gtk_init) -> None:
        from tests.conftest import button_labelled

        on_tag = MagicMock()
        row = self._row(on_tag=on_tag)

        button_labelled(row, "test").emit("clicked")

        on_tag.assert_called_once_with("test")

    def test_tag_chip_without_handler_does_nothing(self, gtk_init) -> None:
        from tests.conftest import button_labelled

        row = self._row()

        button_labelled(row, "test").emit("clicked")  # nessuna eccezione, nessuna azione

    def test_run_handler_decides_instead_of_running_directly(self, gtk_init) -> None:
        from tests.conftest import descendants

        on_run = MagicMock()
        row = self._row(on_run=on_run)
        run_button = next(
            b
            for b in descendants(row)
            if hasattr(b, "get_icon_name") and b.get_icon_name() == "media-playback-start-symbolic"
        )

        with patch("command_quiver.ui.entry_list.execute_in_terminal") as execute:
            run_button.emit("clicked")

        on_run.assert_called_once_with(row.entry)
        execute.assert_not_called()

    def test_copy_first_on_empty_list_returns_false(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        widget.update_entries([])

        assert widget.copy_first() is False

    def test_copy_first_copies_first_row_and_returns_true(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock()))
        widget.update_entries([_make_entry(1, content="uno"), _make_entry(2, content="due")])

        with patch("command_quiver.ui.entry_list.copy_to_clipboard", return_value=True) as copy:
            assert widget.copy_first() is True

        copy.assert_called_once_with("uno")


@requires_display
class TestTerminalErrorDialog:
    def test_error_dialog_shown_on_a_window_with_the_reason(self, gtk_init) -> None:
        from gi.repository import Gtk

        from command_quiver.core.i18n import init as i18n_init
        from command_quiver.ui import entry_list

        i18n_init("it")
        parent = Gtk.Window()
        with patch.object(entry_list.Gtk, "AlertDialog") as alert:
            entry_list.show_terminal_error(parent=parent, message="gnome-terminal assente")

        assert alert.call_args.kwargs["detail"] == "gnome-terminal assente"
        alert.return_value.show.assert_called_once_with(parent)

    def test_error_dialog_not_shown_without_a_window(self, gtk_init) -> None:
        from command_quiver.ui import entry_list

        with patch.object(entry_list.Gtk, "AlertDialog") as alert:
            entry_list.show_terminal_error(parent=None, message="x")

        alert.assert_not_called()


@requires_display
class TestKeyboardReorderEdges:
    """Alt+frecce: focus dopo il riordino e casi senza on_move o con lista svuotata."""

    def _press_up(self, widget) -> bool:
        from gi.repository import Gdk

        return widget._on_key_pressed(None, Gdk.KEY_Up, 0, Gdk.ModifierType.ALT_MASK)

    def test_focus_follows_moved_row_after_list_rebuild(self, gtk_init) -> None:
        from gi.repository import Gtk

        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks
        from tests.conftest import wait_until

        entries = [_make_entry(entry_id=i, name=f"E{i}") for i in range(3)]
        holder: dict = {}

        def on_move(entry_id: int, direction: int) -> None:
            # Come il contenitore: ricostruisce la lista con la voce spostata in alto
            moved = [e for e in entries if e.id == entry_id]
            rest = [e for e in entries if e.id != entry_id]
            holder["widget"].update_entries(moved + rest, show_move=True)

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock(), on_move=on_move))
        holder["widget"] = widget
        widget.update_entries(entries, show_move=True)
        window = Gtk.Window(child=widget)
        window.present()
        try:
            widget._list_box.set_focus_child(widget._list_box.get_row_at_index(2))

            assert self._press_up(widget) is True

            assert wait_until(lambda: window.get_focus() is not None)
            focused = window.get_focus()
            assert widget._list_box.get_row_at_index(0).get_child().entry.id == 2
            assert focused is widget._list_box.get_row_at_index(0)
        finally:
            window.destroy()

    def test_alt_up_without_on_move_does_not_raise(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock(), on_move=None))
        widget.update_entries([_make_entry(entry_id=i) for i in range(3)], show_move=True)
        widget._list_box.set_focus_child(widget._list_box.get_row_at_index(1))

        assert self._press_up(widget) is False

    def test_alt_up_when_rebuild_drops_the_moved_entry_still_handles_key(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryListWidget, RowCallbacks

        holder: dict = {}
        on_move = MagicMock(side_effect=lambda _id, _dir: holder["w"].update_entries([]))
        widget = EntryListWidget(RowCallbacks(on_edit=MagicMock(), on_move=on_move))
        holder["w"] = widget
        widget.update_entries([_make_entry(entry_id=i) for i in range(3)], show_move=True)
        widget._list_box.set_focus_child(widget._list_box.get_row_at_index(1))

        assert self._press_up(widget) is True

        on_move.assert_called_once_with(1, -1)
        assert _row_count(widget) == 0


@requires_display
class TestRowDropTarget:
    """Rilasciare una riga su un'altra chiama on_reorder(trascinata, destinazione)."""

    def _drop_target(self, row):
        from gi.repository import Gtk

        controllers = row.observe_controllers()
        targets = [
            c
            for c in (controllers.get_item(i) for i in range(controllers.get_n_items()))
            if isinstance(c, Gtk.DropTarget)
        ]
        assert len(targets) == 1
        return targets[0]

    def test_drop_on_row_reports_dragged_and_target_ids(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks
        from tests.conftest import wait_until

        on_reorder = MagicMock()
        row = EntryRow(
            entry=_make_entry(entry_id=4),
            callbacks=RowCallbacks(on_edit=MagicMock(), on_reorder=on_reorder),
            show_move=True,
        )

        accepted = self._drop_target(row).emit("drop", 9, 0.0, 0.0)

        assert accepted is True
        assert wait_until(lambda: on_reorder.called)
        on_reorder.assert_called_once_with(9, 4)

    def test_drop_of_row_on_itself_is_refused(self, gtk_init) -> None:
        from command_quiver.ui.entry_list import EntryRow, RowCallbacks
        from tests.conftest import run_loop_for

        on_reorder = MagicMock()
        row = EntryRow(
            entry=_make_entry(entry_id=4),
            callbacks=RowCallbacks(on_edit=MagicMock(), on_reorder=on_reorder),
            show_move=True,
        )

        accepted = self._drop_target(row).emit("drop", 4, 0.0, 0.0)
        run_loop_for(50)

        assert not accepted
        on_reorder.assert_not_called()
