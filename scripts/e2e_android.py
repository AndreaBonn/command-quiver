"""Prova end-to-end fra l'app Android e il sync del PC, senza toccare GitHub.

Due sottocomandi:

- ``serve``: finto GitHub locale (Contents API di un solo repo) per l'emulatore, che lo
  raggiunge su http://10.0.2.2:<porta>. L'APK va compilato con
  ``./gradlew assembleDebug -PcqApiBase=http://10.0.2.2:<porta>``.
- ``pc``: un'installazione del desktop con database proprio, che esegue il vero
  ``SyncEngine`` contro quel server; con ``--add`` crea prima una voce.

Esempio::

    uv run python scripts/e2e_android.py serve --port 8765
    uv run python scripts/e2e_android.py pc --db /tmp/pc.db --port 8765 --add "Dal PC"
"""

import argparse
import base64
import hashlib
import json
import logging
import re
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from command_quiver.core import github_client
from command_quiver.core.settings import Settings
from command_quiver.core.sync_engine import SyncEngine
from command_quiver.db.database import Database
from command_quiver.db.entry_repository import EntryRepository
from command_quiver.db.models import EntryCreate
from command_quiver.db.section_repository import SectionRepository

logger = logging.getLogger("e2e_android")

TOKEN = "test-token"
OWNER = "bonn"
REPO = "vault"
_CONTENTS = re.compile(rf"^/repos/{OWNER}/{REPO}/contents/(.+)$")
_HTTP_OK = 200
_HTTP_CREATED = 201


class FakeGitHubState:
    """File del repo finto con lo sha calcolato come git: cambia a ogni contenuto diverso."""

    def __init__(self) -> None:
        self.files: dict[str, str] = {}
        self.lock = threading.Lock()

    @staticmethod
    def sha_of(content: str) -> str:
        data = content.encode("utf-8")
        return hashlib.sha1(b"blob %d\0" % len(data) + data, usedforsecurity=False).hexdigest()


def _make_handler(state: FakeGitHubState) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: object) -> None:
            logger.info("%s %s", self.command, format % args)

        def _reply(self, status: int, body: dict) -> None:
            data = json.dumps(body).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def _authorized(self) -> bool:
            if self.headers.get("Authorization") == f"Bearer {TOKEN}":
                return True
            self._reply(status=401, body={"message": "Bad credentials"})
            return False

        def do_GET(self) -> None:
            if not self._authorized():
                return
            if self.path == f"/repos/{OWNER}/{REPO}":
                return self._reply(status=_HTTP_OK, body={"full_name": f"{OWNER}/{REPO}"})
            match = _CONTENTS.match(self.path)
            with state.lock:
                content = state.files.get(match.group(1)) if match else None
            if content is None:
                return self._reply(status=404, body={"message": "Not Found"})
            encoded = base64.encodebytes(content.encode("utf-8")).decode("ascii")
            self._reply(
                status=_HTTP_OK,
                body={"content": encoded, "encoding": "base64", "sha": state.sha_of(content)},
            )

        def do_PUT(self) -> None:
            body = json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0"))))
            if not self._authorized():
                return
            match = _CONTENTS.match(self.path)
            if match is None:
                return self._reply(status=404, body={"message": "Not Found"})
            self._reply(*_put_file(state=state, path=match.group(1), body=body))

    return Handler


def _put_file(state: FakeGitHubState, path: str, body: dict) -> tuple[int, dict]:
    """Scrittura con le stesse regole di GitHub: sha obbligatorio e corrente per aggiornare."""
    sent = body.get("sha", "")
    with state.lock:
        current = state.files.get(path)
        if current is None and sent:
            return 404, {"message": "Not Found"}
        if current is not None and not sent:
            return 422, {"message": 'Invalid request.\n\n"sha" wasn\'t supplied.'}
        if current is not None and sent != state.sha_of(current):
            return 409, {"message": f"{path} does not match {sent}"}
        content = base64.b64decode(body["content"]).decode("utf-8")
        state.files[path] = content
    status = _HTTP_OK if current is not None else _HTTP_CREATED
    return status, {"content": {"sha": state.sha_of(content)}}


def make_server(port: int) -> tuple[ThreadingHTTPServer, FakeGitHubState]:
    """Server del finto GitHub su tutte le interfacce, così l'emulatore lo raggiunge da 10.0.2.2."""
    state = FakeGitHubState()
    return ThreadingHTTPServer(("0.0.0.0", port), _make_handler(state)), state


def run_pc_sync(db_path: Path, port: int, add: str | None) -> list[dict]:
    """Esegue il sync del desktop contro il finto GitHub e restituisce le voci del suo database."""
    github_client._BASE_URL = f"http://127.0.0.1:{port}"
    db = Database(db_path=db_path)
    db.initialize(language="it")
    engine = SyncEngine(db=db, settings=Settings())
    engine._create_client = lambda: github_client.GitHubClient(token=TOKEN, owner=OWNER, repo=REPO)
    if add:
        section_id = SectionRepository(db.connection).get_default_section_id()
        EntryRepository(db.connection).create(
            EntryCreate(name=add, content=f"echo {add}", section_id=section_id)
        )
    result = engine.sync()
    if not result.success:
        raise RuntimeError(f"Sync del PC fallito: {result.message}")
    rows = db.connection.execute(
        "SELECT e.uuid, e.name, e.content, e.type, e.tags, s.name AS section "
        "FROM entries e JOIN sections s ON s.id = e.section_id ORDER BY e.name"
    ).fetchall()
    return [dict(row) for row in rows]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    commands = parser.add_subparsers(dest="command", required=True)
    serve = commands.add_parser("serve", help="avvia il finto GitHub")
    serve.add_argument("--port", type=int, default=8765)
    pc = commands.add_parser("pc", help="sync del desktop contro il finto GitHub")
    pc.add_argument("--db", type=Path, required=True)
    pc.add_argument("--port", type=int, default=8765)
    pc.add_argument("--add", help="nome di una voce da creare sul PC prima del sync")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    if args.command == "serve":
        server, _state = make_server(port=args.port)
        logger.info(
            "Finto GitHub pronto su porta %d (emulatore: http://10.0.2.2:%d)", args.port, args.port
        )
        server.serve_forever()
    else:
        print(
            json.dumps(
                run_pc_sync(db_path=args.db, port=args.port, add=args.add),
                ensure_ascii=False,
                indent=2,
            )
        )


if __name__ == "__main__":
    main()
