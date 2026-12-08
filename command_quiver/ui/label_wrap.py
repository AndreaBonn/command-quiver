"""A capo per label con testo dell'utente (URL, base64, nomi senza spazi)."""

import gi

gi.require_version("Gtk", "4.0")
from gi.repository import Pango


def without_hyphens() -> Pango.AttrList:
    """A capo dentro una parola senza il trattino: il testo mostrato resta quello vero."""
    attributes = Pango.AttrList()
    attributes.insert(Pango.attr_insert_hyphens_new(False))
    return attributes
