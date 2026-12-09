**English** | [Italiano](README.it.md)

# Command Quiver by Bonn

A personal library of AI prompts and shell commands for the GNOME desktop. Search, organize by sections, copy to clipboard or execute in terminal.

<div align="center">

[![CI](https://github.com/AndreaBonn/command-quiver/actions/workflows/ci.yml/badge.svg)](https://github.com/AndreaBonn/command-quiver/actions/workflows/ci.yml)
[![Tests](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/AndreaBonn/command-quiver/main/badges/test-badge.json)](https://github.com/AndreaBonn/command-quiver/actions/workflows/ci.yml)
[![Coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/AndreaBonn/command-quiver/main/badges/coverage-badge.json)](https://github.com/AndreaBonn/command-quiver/actions/workflows/ci.yml)
[![Ruff](https://img.shields.io/badge/linter-ruff-261230.svg)](https://docs.astral.sh/ruff/)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Security Policy](https://img.shields.io/badge/security-policy-blueviolet.svg)](SECURITY.md)

</div>

## Overview

Command Quiver by Bonn gives you quick access to frequently used AI prompts and shell commands. Entries are stored in a local SQLite database, organized into sections and tags, and searchable by name, content and tag. Clicking an entry copies it to the clipboard; shell commands can also be run in gnome-terminal, after a confirmation.

A companion Android app reads the same library from the GitHub sync repository, so the entries you save on the PC are on your phone too, and the ones you add or edit on the phone come back to the PC.

## Screenshots

![Main window with the sample entries](docs/screenshots/en-main.png)

| New or edited entry | Run confirmation |
|---|---|
| ![Entry editor](docs/screenshots/en-editor.png) | ![Run in the terminal confirmation](docs/screenshots/en-run.png) |

| First launch | GitHub sync |
|---|---|
| ![Welcome screen on an empty library](docs/screenshots/en-welcome.png) | ![GitHub sync dialog](docs/screenshots/en-sync.png) |

## Architecture

```mermaid
%%{init: {'theme': 'default'}}%%
graph LR
  subgraph main_proc["Main Process - GTK4"]
    direction TB
    app["CommandQuiverApp"]
    sidebar["SidebarPanel"]
    sync_coord["SyncCoordinator"]
    sync_eng["SyncEngine"]
    db[("SQLite vault.db")]
    settings["Settings JSON"]
  end

  github["GitHub Private Repo<br/>vault.json"]
  phone["Android app"]

  app --> sidebar
  sidebar -->|"CRUD"| db
  sidebar -->|"Data changed"| app
  sidebar -->|"Language switch"| app
  app --> sync_coord
  sync_coord -->|"Debounce 30s"| sync_eng
  sync_eng -->|"Read/Write"| db
  sync_eng -->|"Contents API<br/>urllib"| github
  phone -->|"Contents API"| github
  app -->|"Load/Save"| settings

  classDef core fill:#2563eb,stroke:#1d4ed8,color:#fff
  classDef data fill:#d97706,stroke:#b45309,color:#fff
  classDef ext fill:#6b7280,stroke:#4b5563,color:#fff
  classDef engine fill:#059669,stroke:#047857,color:#fff

  class app,sidebar core
  class db,settings data
  class github,phone ext
  class sync_coord,sync_eng engine
```

> For detailed technical diagrams (database schema, state machines, UI component tree), see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Features

- Two entry types: AI prompts (copied to the clipboard) and shell commands (copied, or run in gnome-terminal after a confirmation you can turn off per entry)
- Search across names, content and tags, with six sort modes: newest, oldest, name A-Z, name Z-A, custom, most used
- Sections with entry counts, and tags shown as chips: click a tag to filter by it
- Custom order by drag-and-drop or `Alt+↑/↓`
- Deleting an entry can be undone for 5 seconds
- Welcome screen on first launch, with 6 sample entries to try
- Import and export of the whole library as JSON
- Keyboard shortcuts (`Ctrl+?` lists them)
- Bilingual interface (Italian / English) with live language switching
- SQLite persistence with WAL mode, automatic backups and recovery from corruption
- Single-instance enforcement via D-Bus
- Persistent settings (sort order, window size, language)
- Cross-device sync via GitHub private repository, with its status always visible in the bottom bar
- Android companion app on the same library: copy, create, edit and delete entries, manage sections, import and export (it does not run commands)

## Multi-Device Sync

Command Quiver can sync your entries and sections across multiple computers using a private GitHub repository as storage. No external dependencies are needed -- syncing uses only the Python standard library.

### How it works

- On startup, the app pulls from the remote repo and merges new entries
- After each change (create, edit, delete), the app pushes to the repo within 30 seconds
- On shutdown, a final sync is performed. If a sync is already running, the app waits for it (5 seconds at most) and never interrupts it
- Conflicts are resolved automatically: the most recent edit wins
- Deletions propagate to all devices. They travel as tombstones, which are removed after 90 days, locally and in the repository: a device that does not sync for more than 90 days can bring back entries deleted in the meantime

### Sync flow

```mermaid
sequenceDiagram
  autonumber
  participant ui as SidebarPanel
  participant app as App
  participant engine as SyncEngine
  participant db as SQLite
  participant gh as GitHub API

  ui->>app: CRUD operation
  app->>app: Debounce timer 30s

  Note over app: Timer fires

  app->>engine: Start background thread
  activate engine
  engine->>db: Export local state
  db-->>engine: Sections + Entries + Tombstones

  engine->>gh: GET remote file
  gh-->>engine: Remote state + SHA

  engine->>db: Apply remote changes
  Note over engine,db: Create/update entries from remote

  engine->>db: Re-export local state
  db-->>engine: Updated local state

  engine->>engine: Merge last-write-wins by UUID

  engine->>gh: PUT merged state with SHA
  gh-->>engine: New SHA

  engine->>db: Cleanup tombstones older than 90d

  deactivate engine
  engine-->>app: GLib.idle_add callback

  app->>ui: Refresh if entries pulled
```

### Setup

#### 1. Create a private GitHub repository

1. Go to [github.com/new](https://github.com/new)
2. Set **Repository name** to `command-quiver-sync` (or any name you prefer)
3. Set **Visibility** to **Private**
4. Do **not** check "Add a README" -- the repository must be empty
5. Click **Create repository**

#### 2. Create a Personal Access Token

1. Go to [github.com/settings/tokens?type=beta](https://github.com/settings/tokens?type=beta) (Fine-grained tokens)
2. Click **Generate new token**
3. Set **Token name** to `command-quiver-sync`
4. Set **Expiration** to your preference (1 year recommended)
5. Under **Repository access**, select **Only select repositories** and choose your sync repository
6. Under **Permissions > Repository permissions**, set **Contents** to **Read and write**
7. Click **Generate token**
8. Copy the token (starts with `github_pat_...`) -- you will only see it once

#### 3. Configure in Command Quiver

1. Open Command Quiver
2. Click **Sync across devices** in the bottom bar, or open the main menu (☰) and choose **Sync…**
3. Fill in the fields:
   - **Repository**: `your-username/command-quiver-sync`, or paste the repository address copied from GitHub
   - **GitHub token**: paste the token from step 2
4. Click **Test connection** to verify. If it fails, the message says why (expired token, missing permission, repository not found, no network)
5. If successful, click **Enable sync**

#### 4. Set up additional computers

Repeat step 3 on each computer (use the same repository and token). On first launch with sync enabled, the app downloads all entries from the repo and merges them with local data.

To add a phone, see [Android companion app](#android-companion-app).

### Sync data locations

| Path | Content |
|---|---|
| `~/.config/command-quiver/settings.json` | Sync configuration (repo, status) |
| `~/.config/command-quiver/.sync_token` | GitHub token (file permissions: 600) |

## Android companion app

The Android app (`android/`, Kotlin and Jetpack Compose, Android 8.0 or later) works on the same `vault.json` the desktop app writes to the sync repository.

| Feature | On the phone |
|---|---|
| Shared library | Yes, read from the same GitHub repository |
| Copy to clipboard | Yes, one tap |
| Create, edit, delete entries | Yes, with 5 seconds to undo a delete |
| Sections | Create, rename, delete; entries of a deleted section move to the default one ("Generale") |
| Sort | Local only: A-Z, Z-A, newest, oldest, custom (drag or move up/down) |
| Import and export | Same JSON format as the desktop app |
| Language | Italian and English |
| Run commands | No, by design |

The phone keeps a local copy, so the library is readable offline; changes made offline are sent at the next sync. Conflicts follow the same last-write-wins merge as the desktop: the Kotlin port runs the same shared test vectors as the Python code (`tests/fixtures/sync_vectors/`).

### Install

Each release publishes a signed APK next to the `.deb` on the [releases page](https://github.com/AndreaBonn/command-quiver/releases/latest). Download `command-quiver-<version>.apk` on the phone and open it, after allowing installs from that source. To get updates, point [Obtainium](https://github.com/ImranR98/Obtainium) at `https://github.com/AndreaBonn/command-quiver`.

### Configure

Open **Settings** in the app and fill in the same values used on the PC:

| Field | Value |
|---|---|
| Repository | `your-username/command-quiver-sync`, or the repository URL |
| File in the repository (under **Advanced options**) | `vault.json` (default), the same file set on the PC |
| GitHub token | A fine-grained token limited to that repository, Contents read and write |

Then tap **Connect and sync**. The token is encrypted with an Android Keystore key that never leaves the device, and the app data is excluded from cloud backup and device transfer: on a new phone the token must be entered again.

Build instructions, the release signing setup and an end-to-end test without GitHub are in [android/README.md](android/README.md) (in Italian).

## Requirements

- Python >= 3.10
- GTK4 and PyGObject
- gnome-terminal (for shell command execution)
- pycairo (for icon generation)

On Ubuntu/Debian:

```bash
sudo apt install python3-gi python3-gi-cairo gir1.2-gtk-4.0 gnome-terminal
```

## Installation

### From the .deb package (recommended, fastest)

This is the quickest way to install Command Quiver on Ubuntu/Debian.

1. Download the latest `.deb` from the [releases page](https://github.com/AndreaBonn/command-quiver/releases/latest).
2. Install it (apt resolves the system dependencies automatically):

```bash
sudo apt install ./command-quiver_*.deb
```

After installation, launch the app from the GNOME menu or by running `command-quiver` in a terminal.

To start it automatically at login (and restart it on crash):

```bash
systemctl --user enable --now command-quiver.service
```

See [docs/PACKAGING.md](docs/PACKAGING.md) for build, systemd and uninstall details.

### From source

```bash
git clone https://github.com/AndreaBonn/command-quiver.git
cd command-quiver
uv sync
```

## Usage

Start the application:

```bash
uv run python command_quiver/main.py
```

The main window opens on launch. Closing it (window close button or `Ctrl+Q`) quits the application, running a final sync and saving your state first.

In the main window:

- Click **New** in the title bar (or press `Ctrl+N`) to create a prompt or shell command. The name is optional: if you leave it empty, the first line of the content is used
- Click an entry to copy it to the clipboard. Shell commands also have a ▶ button that runs them in the terminal
- Type in the search bar to filter by name, content and tag; `Enter` copies the first match, `Esc` clears the search
- Pick the sort order from the dropdown next to the search bar
- Manage sections with **+ Section**; rename or delete one from its menu or with a right-click
- Open the main menu (☰) for language, sync, import/export, keyboard shortcuts and About

### Keyboard shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl+F` | Go to search |
| `Ctrl+N` | New entry |
| `Enter` | Copy the first match |
| `Esc` | Clear the search |
| `Alt+↑` / `Alt+↓` | Move the selected entry (Custom order) |
| `Ctrl+S` | Save (in the entry window) |
| `Ctrl+Enter` | Save and copy (in the entry window) |
| `Ctrl+?` | Show the shortcut list |
| `Ctrl+Q` | Quit |

### Data locations

| Path | Content |
|---|---|
| `~/.local/share/command-quiver/vault.db` | SQLite database |
| `~/.local/share/command-quiver/vault.auto.bak.*` | Automatic backups (every 5 launches, last 3 kept) |
| `~/.config/command-quiver/settings.json` | User settings |
| `~/.local/share/command-quiver/logs/` | Application logs |

## Testing

```bash
uv run pytest
```

With coverage:

```bash
uv run pytest --cov=command_quiver
```

Lint:

```bash
uv run ruff check .
```

Android (from `android/`):

```bash
./gradlew testDebugUnitTest          # JVM tests, no emulator needed
./gradlew connectedDebugAndroidTest  # needs a running emulator or a connected phone
```

The file format shared by the two apps is pinned by a contract test on each side (`tests/core/test_android_contract.py` and `DesktopContractTest.kt`) on the same fixture.

## Contributing

Contributions are welcome. Open an issue to discuss the change before submitting a pull request. Follow the existing code style (ruff configuration in `pyproject.toml`) and include tests for new functionality.

## Security

For reporting vulnerabilities, see the [security policy](SECURITY.md).

## License

Released under the Apache License 2.0 -- see [LICENSE](LICENSE).

## Author

Andrea Bonacci -- [@AndreaBonn](https://github.com/AndreaBonn)

## Support the project

Command Quiver is free to use. If it helps you and you want to give something back, you can leave a tip via PayPal. The amount is up to you and it is entirely optional.

<div align="center">

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-00457C?logo=paypal&logoColor=white&style=for-the-badge)](https://paypal.me/AndreaBonacci19)

</div>

---

If this project is useful to you, a star on GitHub is appreciated.
