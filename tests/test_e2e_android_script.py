"""Il finto GitHub della prova Android si comporta come quello vero per il client del PC."""

import importlib.util
import threading
from collections.abc import Iterator
from pathlib import Path

import pytest

from command_quiver.core import github_client
from command_quiver.core.github_client import GitHubApiError, GitHubClient

_SCRIPT = Path(__file__).resolve().parent.parent / "scripts" / "e2e_android.py"
_spec = importlib.util.spec_from_file_location("e2e_android", _SCRIPT)
e2e = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(e2e)


@pytest.fixture
def port(monkeypatch: pytest.MonkeyPatch) -> Iterator[int]:
    # run_pc_sync punta il client del PC al server locale: va ripristinato dopo il test
    monkeypatch.setattr(github_client, "_BASE_URL", github_client._BASE_URL)
    server, _state = e2e.make_server(port=0)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    yield server.server_address[1]
    server.shutdown()
    server.server_close()


def test_entry_created_on_one_pc_reaches_another_through_fake_github(
    tmp_path: Path, port: int
) -> None:
    e2e.run_pc_sync(db_path=tmp_path / "a.db", port=port, add="Dal PC A")

    entries = e2e.run_pc_sync(db_path=tmp_path / "b.db", port=port, add=None)

    assert [e["name"] for e in entries if e["name"] == "Dal PC A"] == ["Dal PC A"]


def test_stale_sha_is_rejected_like_github(port: int) -> None:
    github_client._BASE_URL = f"http://127.0.0.1:{port}"
    client = GitHubClient(token=e2e.TOKEN, owner=e2e.OWNER, repo=e2e.REPO)
    first = client.put_file(path="vault.json", content="uno")
    client.put_file(path="vault.json", content="due", sha=first)

    with pytest.raises(GitHubApiError) as error:
        client.put_file(path="vault.json", content="tre", sha=first)

    assert error.value.status_code == 409
    assert client.get_file(path="vault.json").content == "due"


def test_wrong_token_is_unauthorized(port: int) -> None:
    github_client._BASE_URL = f"http://127.0.0.1:{port}"
    client = GitHubClient(token="sbagliato", owner=e2e.OWNER, repo=e2e.REPO)

    with pytest.raises(GitHubApiError) as error:
        client.get_file(path="vault.json")

    assert error.value.status_code == 401
