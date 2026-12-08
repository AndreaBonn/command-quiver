"""Ogni modulo UI fissa le versioni GObject che usa prima di importarle."""

import ast
import subprocess
import sys
from pathlib import Path

import pytest

# Moduli che importano Gdk: senza require_version PyGObject avvisa e,
# con più versioni installate, può caricare quella sbagliata
_GDK_MODULES = [
    "entry_editor",
    "entry_list",
    "row_dnd",
    "run_confirm",
    "section_row",
    "shortcuts_dialog",
    "sidebar",
    "styles",
    "sync_dialog",
]


@pytest.mark.parametrize("module", _GDK_MODULES)
def test_import_ui_module_alone_raises_no_gi_warning(module: str) -> None:
    # Processo nuovo: nessun altro modulo ha già fissato la versione di Gdk. Errore solo su
    # PyGIWarning (versione non fissata): PyGObject recenti emettono deprecazioni proprie
    # all'import di Gtk, che non dipendono da questi moduli. Il filtro sta nel codice e non in
    # "-W": lì una categoria di un modulo non ancora importato viene ignorata senza errore.
    code = (
        "import warnings, gi; "
        "warnings.simplefilter('error', gi.PyGIWarning); "
        f"import command_quiver.ui.{module}"
    )
    result = subprocess.run(
        [sys.executable, "-c", code],
        capture_output=True,
        text=True,
        check=False,
    )

    assert result.returncode == 0, result.stderr


# Moduli con più versioni installabili: senza require_version PyGObject avvisa e può
# caricare quella sbagliata. Gio, GLib, GObject e Pango hanno una sola versione.
_VERSIONED = {"Gtk", "Gdk"}
_PACKAGE = Path(__file__).resolve().parents[2] / "command_quiver"


def _unpinned_imports(source: str) -> list[str]:
    """Moduli versionati importati da gi.repository prima (o senza) un require_version."""
    pinned: set[str] = set()
    problems: list[str] = []
    nodes = sorted(
        (n for n in ast.walk(ast.parse(source)) if isinstance(n, (ast.Expr, ast.ImportFrom))),
        key=lambda n: n.lineno,
    )
    for node in nodes:
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call):
            call = node.value
            if (
                isinstance(call.func, ast.Attribute)
                and call.func.attr == "require_version"
                and call.args
                and isinstance(call.args[0], ast.Constant)
            ):
                pinned.add(call.args[0].value)
        elif isinstance(node, ast.ImportFrom) and node.module == "gi.repository":
            problems += [a.name for a in node.names if a.name in _VERSIONED - pinned]
    return problems


def test_every_gtk_gdk_import_in_the_package_is_pinned_first() -> None:
    files = sorted(_PACKAGE.rglob("*.py"))
    importing = [f for f in files if "gi.repository" in f.read_text(encoding="utf-8")]
    assert len(importing) > 10  # il controllo guarda davvero i moduli UI

    unpinned = {
        str(f.relative_to(_PACKAGE)): _unpinned_imports(f.read_text(encoding="utf-8"))
        for f in importing
    }

    assert {k: v for k, v in unpinned.items() if v} == {}


def test_unpinned_import_check_detects_missing_and_late_require_version() -> None:
    pinned = 'import gi\ngi.require_version("Gtk", "4.0")\nfrom gi.repository import Gtk\n'
    missing = "import gi\nfrom gi.repository import Gtk, GLib\n"
    late = 'import gi\nfrom gi.repository import Gdk\ngi.require_version("Gdk", "4.0")\n'
    wrong_module = 'import gi\ngi.require_version("Gtk", "4.0")\nfrom gi.repository import Gdk\n'

    assert _unpinned_imports(pinned) == []
    assert _unpinned_imports(missing) == ["Gtk"]
    assert _unpinned_imports(late) == ["Gdk"]
    assert _unpinned_imports(wrong_module) == ["Gdk"]
