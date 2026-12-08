"""Ogni modulo UI fissa le versioni GObject che usa prima di importarle."""

import subprocess
import sys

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
