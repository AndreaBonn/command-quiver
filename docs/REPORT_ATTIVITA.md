# Report Attività

## 2026-06-23 | Sessione #1 [FEATURE] [BUILD]

### Richiesta
Creare un pacchetto `.deb` di Command Quiver, così da poter installare l'app come
un normale programma Ubuntu (apt / doppio clic) invece di eseguirla dal codice, e
renderla gestibile con systemd per l'avvio automatico e il riavvio.

### Azioni Eseguite
Lavoro svolto con workflow RPI (Research, Plan, Implement) con approvazione
esplicita tra le fasi.

- Creato il packaging Debian costruito con `dpkg-deb`, senza toolchain aggiuntiva.
- Scritto `scripts/build-deb.sh`: build riproducibile che legge la versione da
  `command_quiver/__init__.py`, genera le icone hicolor multi-size (32/48/64/128)
  da `icon.png`, assembla la struttura e produce `dist/command-quiver_1.0.0_all.deb`.
- Definito il layout del pacchetto: payload Python in `/usr/lib/command-quiver/`,
  wrapper eseguibile `/usr/bin/command-quiver` (imposta `PYTHONPATH`), desktop
  entry in `/usr/share/applications`, icone in `/usr/share/icons/hicolor`,
  `copyright` e `changelog.Debian.gz` in `/usr/share/doc`.
- Aggiunto un systemd user service installato disabilitato, con `Restart=on-failure`
  (riavvio solo su crash, non alla chiusura volontaria della finestra) e guardia
  anti restart-loop (`StartLimitBurst=3` / `StartLimitIntervalSec=30`). Si attiva
  con `systemctl --user enable --now command-quiver.service`.
- Dichiarate le dipendenze runtime risolte da apt: `python3 (>=3.10)`,
  `python3-gi`, `python3-gi-cairo`, `gir1.2-gtk-4.0`, `gnome-terminal`.
- Scritti i maintainer scripts `postinst`/`prerm`/`postrm` idempotenti (aggiornano
  cache icone e desktop database).
- Aggiunta la documentazione `docs/PACKAGING.md` (build, installazione, gestione
  systemd, disinstallazione).
- Gli script `install.sh`/`uninstall.sh` esistenti restano come metodo alternativo.

Verifiche superate: build OK, `dpkg-deb --info`/`--contents` corretti, permessi
normalizzati 644/755, payload importabile (`command_quiver.main --version` stampa
"Command Quiver 1.0.0"), `systemd-analyze verify` OK, syntax check bash su tutti
gli script, code-review (un finding errato sul tray respinto perché il tray è già
stato rimosso in precedenza; due finding validi applicati: estrazione versione
robusta e guardia restart-loop).

### File Modificati
| File | Tipo | Descrizione |
|------|------|-------------|
| `packaging/deb/control.in` | Crea | Metadata Debian e dipendenze (versione iniettata a build) |
| `packaging/deb/command-quiver` | Crea | Wrapper eseguibile con PYTHONPATH |
| `packaging/deb/command-quiver.service` | Crea | systemd user unit, Restart=on-failure + anti restart-loop |
| `packaging/deb/postinst` | Crea | Aggiorna cache icone e desktop database |
| `packaging/deb/prerm` | Crea | No-op sicuro (service fermato dall'utente) |
| `packaging/deb/postrm` | Crea | Cleanup cache su remove/purge |
| `packaging/deb/copyright` | Crea | Licenza Apache-2.0 in formato DEP-5 |
| `scripts/build-deb.sh` | Crea | Build riproducibile del .deb con dpkg-deb |
| `docs/PACKAGING.md` | Crea | Guida build, installazione, systemd, disinstallazione |

### Note per il Cliente
Adesso Command Quiver può essere distribuito come un normale file di
installazione di Ubuntu (il file `.deb`). Chi lo riceve lo installa come qualsiasi
altro programma, con un doppio clic o da terminale, e il sistema si occupa da solo
di scaricare i componenti necessari.

Dopo l'installazione è possibile far partire l'app automaticamente all'accesso al
computer. In quel caso l'app si riavvia da sola solo se va in errore in modo
imprevisto, mentre se sei tu a chiudere la finestra resta chiusa, come ti aspetti.
L'attivazione di questo avvio automatico è facoltativa e si fa con un solo comando,
spiegato nella guida tecnica.

I dati e le impostazioni personali non vengono toccati né dall'installazione né
dalla rimozione.

### Riepilogo
- Complessità: Media
- Stato: Completato (commit `604b631` su `main`; gli artefatti `dist/` e `build/`
  sono esclusi dal repository)

## 2026-10-19 | Sessione #2 [FEATURE] [FIX] [UX]

### Richiesta
Analizzare l'usabilità di Command Quiver con la skill `ux-improver` e applicare i
miglioramenti proposti all'interfaccia GTK4.

### Azioni Eseguite
**Analisi.** Prodotto un mockup interattivo con 40 proposte in
`docs/ux-proposte/index.html`. Le schermate sono ricostruite dal render reale
dell'app in GTK4.

**Implementazione.** Sul branch `feature/ux-improvements` sono state applicate 39
proposte su 40. Le modifiche sono ancora da committare.

- Barra del titolo GNOME con il pulsante "+ Nuova" e un menu (lingua,
  sincronizzazione, importa/esporta, scorciatoie, informazioni).
- Lista delle voci: anteprima del contenuto, tag cliccabili e badge "Comando" e
  "Prompt". Il badge "Prompt" era invisibile perché `@accent_color` non esiste nel
  tema GTK4.
- Avviso "Copiato" dopo la copia negli appunti.
- Conferma prima di eseguire un comando, con l'opzione "non chiedere più".
- Ordinamento accanto alla barra di ricerca. Esc ora svuota la ricerca e non chiude
  più l'app; per uscire si usa Ctrl+Q.
- Schermata di benvenuto con 6 esempi. Stati vuoti per una sezione senza voci e per
  una ricerca senza risultati. Le sezioni iniziali vengono create nella lingua
  scelta.
- Editor: nome facoltativo, tipo spiegato, sezione preimpostata, segnaposto e tag
  a etichette.
- Finestra di sincronizzazione: spiegazione, link per creare il token, campo unico
  utente/repository, errori specifici e pulsante "Sincronizza ora". Lo stato di
  sincronizzazione ora riflette l'esito reale: prima mostrava "Sync OK" prima di
  aver sincronizzato e "0 inviate" in ogni caso.
- Import ed export della libreria in JSON.

**Proposte M8 ed E7, approvate e implementate.**
- E7, eliminazione con Annulla: l'eliminazione non chiede conferma. La voce sparisce
  subito e per 5 secondi compare "Eliminata · Annulla". La cancellazione vera avviene
  alla scadenza dei 5 secondi, a una nuova eliminazione, al cambio lingua o alla
  chiusura dell'app. In questo modo la sincronizzazione non vede voci cancellate e
  poi ricreate.
- M8, riordino per trascinamento: nell'ordine Personale le voci si spostano
  trascinando la maniglia. Le frecce su/giù sono state sostituite da Alt+↑/↓ sulla
  riga selezionata.

**Non approvata** (1 proposta): Y6, creazione del repository da app.

**Bug preesistenti corretti**
- L'ordinamento "Più usati" non sopravviveva al riavvio, perché mancava in
  `VALID_SORT_ORDERS`.
- Le sezioni iniziali eliminate ricomparivano al riavvio, perché il seed girava a
  ogni avvio.
- La fixture `gtk_init` faceva saltare i test UI lanciati da soli.

**Fix emersi dalla code review**
- Import con `section_name` non testuale.
- Test di connessione senza esito in caso di timeout.
- Sincronizzazioni sovrapposte.

**Seconda code review.** Corretti 6 punti:
- cambio lingua con una cancellazione in attesa;
- l'avviso "Copiato" nascondeva Annulla;
- Alt+↑/↓ sullo stato vuoto;
- spostamento da tastiera con posizioni duplicate in "Tutti";
- conteggi delle sezioni dopo la modifica delle sezioni;
- sincronizzazione finale con una sincronizzazione già in corso.

**Scomposizione dei file.** I file dell'interfaccia sopra le 300 righe sono stati
scomposti nei nuovi moduli `library_controller`, `pending_delete`, `row_dnd`,
`search_bar` (con debounce), `editor_widgets` e `section_row`. Restano sopra le 300
righe i file preesistenti `db/queries.py`, `db/database.py` e `core/sync_engine.py`.

**Verifica.** 407 test verdi, ruff pulito. Click-through sull'app reale tramite GTK
Broadway e Chrome. Trascinamento, Elimina e Annulla, filtro per tag ed esempi sono
stati verificati anche con mouse reale su un display X virtuale (Xvfb + xdotool).
Importa/esporta è coperto da un test che percorre il flusso completo su database
reali; la finestra di scelta del file è simulata.

### File Modificati
| Area | Tipo | Descrizione |
|------|------|-------------|
| `docs/ux-proposte/` | Crea | Mockup interattivo con le 40 proposte |
| `command_quiver/ui/` | Crea/Modifica | Nuovi componenti (header, barra di ricerca, stato, toast, stati vuoti, conferma di esecuzione, scorciatoie, tag, azioni libreria) e modifiche a sidebar, lista, editor, pannello sezioni, stili, finestra di sync |
| `command_quiver/core/` | Crea/Modifica | Nuovi moduli `library_io`, `presentation`, `repo_ref`, `samples`, `sync_status`, `locales/`; modifiche a i18n, settings, sync engine, client GitHub |
| `command_quiver/app.py`, `command_quiver/db/database.py` | Modifica | Ciclo di vita dell'app, seed delle sezioni e ordinamento |
| `tests/` | Crea/Modifica | Nuovi test per i moduli aggiunti e per la finestra di sync; aggiornati conftest e test esistenti |
| `CLAUDE.md` | Modifica | Struttura aggiornata |

### Note per il Cliente
L'app è stata resa più facile da usare, partendo da un'analisi delle schermate
reali. Alla prima apertura compare una schermata di benvenuto con alcuni esempi da
cui partire. Ogni voce mostra un'anteprima e un'etichetta che dice se è un comando o
un prompt, e dopo ogni copia appare un avviso di conferma. Prima di eseguire un
comando l'app chiede conferma, ma si può scegliere di non vedere più la domanda.

Il tasto Esc ora cancella solo la ricerca invece di chiudere l'app, che si chiude
con Ctrl+Q. La finestra di sincronizzazione spiega i passaggi e ora mostra lo stato
reale, mentre prima poteva indicare un successo non ancora avvenuto.

Sono stati corretti anche due difetti già presenti: l'ordinamento scelto non veniva
ricordato dopo il riavvio e le sezioni iniziali cancellate tornavano da sole.

Ora le voci si riordinano trascinandole, e una voce eliminata si può recuperare
entro 5 secondi con il pulsante Annulla. Resta ferma una sola proposta, non ancora
approvata: creare il repository di sincronizzazione direttamente dall'app.

### Riepilogo
- Complessità: Alta
- Stato: Implementato e verificato, non ancora committato (branch
  `feature/ux-improvements`); 39 proposte su 40 applicate, Y6 non approvata

## 2026-10-19 | Sessione #3 [REFACTOR] [TEST] [FIX]

### Richiesta
Scomporre i moduli troppo grandi del progetto e coprirli con test comportamentali,
seguendo il workflow Research, Plan, Implement. Gli artefatti di piano sono in
`specs/001-god-module-split/`.

### Azioni Eseguite
**Scomposizione dei moduli.**
- `command_quiver/db/queries.py` (649 righe) è diviso in `section_repository`,
  `entry_repository`, `tombstone_repository`, `sync_repository` ed `entry_import`.
- `command_quiver/db/database.py` è diviso in `database`, `schema` e `backup`.
- In `command_quiver/core/sync_engine.py` le regole pure del sync (merge LWW,
  tombstone, piano del pull) sono in `sync_merge.py`.
- Il coordinamento del sync è estratto da `app.py` in `core/sync_coordinator.py`.
- UI: fusi i due dialog gemelli delle sezioni, estratta la logica pura da
  `section_panel` ed `entry_editor`, rimossa l'API legacy dei callback.
- Client GitHub: `build_request` è ora una funzione pura.

**Bug corretti**, ciascuno con test di regressione in un commit `fix` separato.
- B1: un secondo dispositivo con sezioni omonime falliva al primo sync.
- B2: timestamp in formati misti venivano confrontati come stringhe.
- B3, B3b, B7: il pull ignorava la regola delle tombstone, quindi voci cancellate
  risorgevano e alcune modifiche andavano perse.
- B4: la sezione di default poteva essere cancellata da remoto.
- B6, B9: sezioni del seed senza uuid e database ricreato non migrato.
- B8: delete e tombstone avvenivano in due transazioni diverse.
- B10: voci orfane senza sezione.
- B11: un repository errato veniva mostrato come errore di rete.
- B12: `created_at` vuoto.
- B14: la suite di test sovrascriveva il vero `~/.config/command-quiver/settings.json`.
- B15: un comando con commento finale chiudeva subito il terminale.
- B16: un database bloccato veniva ricreato come se fosse corrotto.
- B17: errori del sync finale, di rete in lettura, di timestamp e backup parziali
  non finivano nel log.
- `Gdk` veniva importato senza `require_version` in 9 moduli.

**Misure.**

| Voce | Prima | Dopo |
|------|-------|------|
| Test | 411 | 862 |
| Coverage | 85% (righe e rami combinati) | righe 99,9%, rami 97,1% |
| Floor CI | 70% righe | 95% rami |

In `ci.yml` sono stati anche ridotti i permessi al minimo e fissate le action a SHA.
Il lavoro è in circa 40 commit atomici su `main`, da `9799abc` a `c674f83`. Nessun
push.

### Aperti
- B13: la lista voci si tronca a 500 elementi senza avviso. La soluzione spetta a una
  decisione dell'utente.
- `SidebarPanel` ed `EntryEditorDialog` restano sopra le 200 righe per classe, come
  eccezioni dichiarate.
- Il test-audit finale ha coperto solo il gruppo app e utilità: gli altri 4 worker
  sono stati fermati dall'utente, quindi i restanti gruppi non hanno un audit
  completato.

### Azione richiesta all'utente
Il sync GitHub risulta disattivato dal 2 ottobre, perché i test riscrivevano
`~/.config/command-quiver/settings.json` (bug B14, ora corretto). Il token è ancora
presente. Nel dialog di sincronizzazione (menu ☰) vanno reinseriti owner e
repository. Finché non lo si fa, le voci non si sincronizzano tra dispositivi.

### File Modificati
| Area | Tipo | Descrizione |
|------|------|-------------|
| `command_quiver/db/` | Crea/Modifica | Repository separati, `schema.py`, `backup.py`, `entry_import.py`; rimosso `queries.py` |
| `command_quiver/core/` | Crea/Modifica | `sync_merge.py`, `sync_coordinator.py`, `build_request` puro nel client GitHub |
| `command_quiver/ui/`, `command_quiver/app.py` | Modifica | Dialog sezioni fusi, logica pura estratta, API callback legacy rimossa |
| `tests/` | Crea/Modifica | Da 411 a 862 test, con regressioni per ogni bug |
| `.github/workflows/ci.yml` | Modifica | Floor 95% rami, permessi minimi, action pinnate a SHA |
| `specs/001-god-module-split/` | Crea | Artefatti del workflow RPI |

### Note per il Cliente
Il codice è stato riorganizzato in parti più piccole, così da essere più semplice da
mantenere. Durante il lavoro sono emersi e sono stati corretti diversi difetti, tra
cui voci cancellate che ricomparivano dopo la sincronizzazione e modifiche che a volte
andavano perse. Anche i controlli automatici sono molto più estesi: da 411 a 862
verifiche.

Va fatta una cosa a mano: la sincronizzazione con GitHub è ferma dal 2 ottobre, per
un difetto dei test ora corretto. Basta aprire la finestra di sincronizzazione e
reinserire utente e repository. Il token è ancora salvato.

Resta aperta una decisione: la lista delle voci mostra al massimo 500 elementi senza
avvisare. Va deciso come comportarsi oltre quel limite.

### Riepilogo
- Complessità: Alta
- Stato: Completato su `main` (commit `9799abc`..`c674f83`, nessun push); aperti B13,
  due classi UI oltre i limiti e il test-audit incompleto

## 2026-10-19 | Sessione #4 [REFACTOR] [TEST] [FIX]

### Richiesta
Fase 2 della scomposizione dei moduli grandi e audit di qualità dei test (core, sync,
db, ui), per avere una copertura "vera": test che falliscono davvero quando il codice
sbaglia, non solo righe eseguite. Workflow Research, Plan, Implement; gli artefatti di
piano sono in `specs/002-god-module-split-phase2/`.

### Azioni Eseguite
**Audit dei test.** 5 worker hanno cercato mutanti sopravvissuti (modifiche al codice
che nessun test nota). Sono stati confermati 50 mutanti eseguendoli uno per uno; tutti
sono stati uccisi dai test nuovi, verificato rieseguendo i mutanti. Due finding dei
worker sono stati smentiti dall'esecuzione e scartati.

**Difetti di produzione corretti**, ognuno con un test visto rosso prima del fix.
- Un comando con errore di sintassi o con `exit` chiudeva il terminale prima di
  mostrare l'errore. Ora gira in una bash annidata.
- L'import si interrompeva a metà con sezioni che differiscono solo per le maiuscole
  ("git" e "Git").
- Il token GitHub veniva creato per un istante con i permessi dell'umask, prima del
  `chmod 600`. Ora il file nasce con permessi 600. Il `security-reviewer` non ha
  trovato problemi sfruttabili residui.
- L'app non partiva con un `settings.json` non valido (lista JSON, byte non UTF-8,
  path illeggibile), nonostante la docstring promettesse i valori di default. Stesso
  difetto nella lettura del token.
- Nella ricerca `_` e `%` facevano da jolly: cercare `my_var` trovava `myXvar`.
- `cancel()` della ricerca non annullava una ricerca digitata nei 150 ms precedenti
  (doppio debounce, GTK e nostro). Ora c'è un solo debounce da 250 ms e i risultati
  arrivano anche più rapidi.

**Difetto dei test.** Le eccezioni dentro gli handler GTK venivano stampate e ignorate
da PyGObject, quindi un clic che andava in crash dava comunque un test verde. Ora una
fixture autouse fa fallire il test. Attivarla ha fatto emergere timer lasciati da test
precedenti, che scattavano a database chiuso: ora vengono annullati nel teardown.

**Refactor.**
- `SectionRow` ricava l'id dalla sezione (eliminato uno stato incoerente).
- `describe_sync_status` riceve `SyncSettings` e `SyncResult` invece di una tupla
  posizionale.
- `RunConfirmDialog` e `SyncSetupDialog` sono spezzati in funzioni sotto le 30 righe.
- `entry_payload` (puro) ed `EditorRequest` (da 7 a 4 parametri) sono in
  `command_quiver/ui/editor_request.py`; `entry_editor.py` scende sotto le 300 righe.

**Misure.**

| Voce | Prima | Dopo |
|------|-------|------|
| Test | 862 | 962 |
| Copertura righe | 99,9% | 99,97% |
| Copertura rami | ~97,7% | 98,09% |
| Copertura combinata | - | 99,7% |
| Floor CI (`--cov-fail-under`, misura la combinata) | 95 | 98 |

**Gate.** `code-reviewer`: APPROVE, con rilievi applicati (file oltre 300 righe,
keyword argument, commento ripristinato). `type-design-analyzer`: APPROVE su
`EditorRequest`. `/analyze`: 1 CRITICAL (funzione a 33 righe), corretto, poi artefatti
allineati. Verifica runtime: avvio reale dell'app con HOME e D-Bus isolati, migrazioni,
finestra presentata e chiusura ordinata, senza errori nel log.

Il lavoro è in 27 commit su `main`, da `3a6aaf5` a `16bc4ad`. Nessun push.

### Non Fatto, con Motivo
- Gate automatico dei limiti dimensionali (T1): non richiesto, resta una proposta.
- Rimozione di `confirm_and_run`: rifiutata, tre test la usano direttamente.
- `SidebarPanel` non scomposta: è la composition root, 195 righe di codice.
- 5 rami irraggiungibili segnalati e non rimossi: `db/schema.py:212`,
  `ui/entry_list.py:276` e `281`, `ui/section_panel.py:191`, `ui/sync_dialog.py:222`,
  `ui/library_controller.py:93`.
- 3 rami a basso valore lasciati senza test: `ui/entry_list.py:261`,
  `ui/section_panel.py:181`, `ui/sidebar.py:270`.

### Aperti / Decisioni per l'Utente
- B13: la lista si tronca a 500 voci senza avviso, ancora aperto.
- La conferma di esecuzione mostra solo i primi 600 caratteri del comando ma esegue il
  comando intero: una voce importata può nascondere la coda. Da decidere tra scroll con
  il testo completo o un avviso di troncamento.
- Sync: se la versione locale è più vecchia di una tombstone e la remota è più nuova,
  la voce viene scartata invece di far vincere la remota (`sync_merge.py:81`). Scenario
  raro, da decidere.
- L'ordine delle sezioni non si propaga fra dispositivi (viene esportato ma non
  applicato al pull). È voluto?
- Il log "DB legacy rilevato con schema v1" compare anche su un database appena
  creato. Fuorviante, preesistente.

### File Modificati
| Area | Tipo | Descrizione |
|------|------|-------------|
| `command_quiver/core/` | Modifica | Esecuzione comandi in bash annidata, token creato con permessi 600, lettura robusta di `settings.json`, `describe_sync_status` con parametri tipizzati |
| `command_quiver/db/` | Modifica | Escape di `_` e `%` nella ricerca, import con sezioni che differiscono per maiuscole |
| `command_quiver/ui/` | Crea/Modifica | `editor_request.py`, debounce unico di ricerca, `SectionRow`, dialog spezzati |
| `tests/` | Crea/Modifica | Da 862 a 962 test, fixture autouse sulle eccezioni GTK, teardown dei timer |
| `.github/workflows/ci.yml` | Modifica | Floor di copertura da 95 a 98 |
| `specs/002-god-module-split-phase2/` | Crea | Piano, specifica e task del workflow RPI |

### Note per il Cliente
Il codice è più ordinato e i controlli automatici sono più severi: da 862 a 962
verifiche. Abbiamo anche controllato che questi controlli scoprano davvero gli errori,
introducendo di proposito dei difetti e verificando che venissero notati.

Sono stati corretti sei difetti. La ricerca con i simboli "_" e "%" restituiva
risultati sbagliati. L'app non si avviava se il file delle impostazioni era rovinato.
Per un istante molto breve il codice di accesso alla sincronizzazione poteva essere
letto da altri utenti dello stesso computer. Un comando con un errore chiudeva la
finestra prima di mostrarlo, e l'importazione si fermava a metà con sezioni dal nome
quasi uguale. Infine una ricerca scritta un attimo prima di cambiare lingua restava
in sospeso e partiva dopo; ora no, e i risultati compaiono anche un po' prima.

Restano da decidere alcuni comportamenti, elencati sopra.

### Riepilogo
- Complessità: Alta
- Stato: Completato su `main` (commit `3a6aaf5`..`16bc4ad`, nessun push); aperti B13 e
  le quattro decisioni elencate, più i rami irraggiungibili segnalati

## 2026-10-19 | Sessione #5 [DOCS]

### Richiesta
Riallineare la documentazione all'app dopo il rework dell'interfaccia.

### Azioni Eseguite
- `README.md` e `README.it.md`: nuova sezione Schermate (`docs/screenshots/{en,it}-{main,editor,run,sync,welcome}.png`); elenco funzioni riscritto (6 ordinamenti, ricerca su nomi, contenuti e tag, tag cliccabili, annulla eliminazione entro 5 s, benvenuto con 6 esempi, import/export JSON, scorciatoie, backup automatici; tolto "tema", non usato); setup sync con campo unico Repository (utente/repo o URL) aperto dalla barra in basso o dal menu ☰; Utilizzo riscritto (pulsante Nuova nella header bar, Esc svuota la ricerca e non chiude, uscita con Ctrl+Q, lingua dal menu ☰) con tabella scorciatoie e percorso dei backup.
- `docs/ARCHITECTURE.md` e `.it.md`: albero UI rifatto (HeaderBar, SearchBar, ToastOverlay, SyncStatusBar, dialog), Ctrl+Q nel ciclo di vita, colonne `use_count` e `last_used_at` nello schema ER.
- `SECURITY.md` e `.it.md`: versione supportata 2.1.x; misure riscritte (citavano `db/queries.py`, inesistente, e negavano l'uso di credenziali pur esistendo il token GitHub); tolta l'interfaccia D-Bus con Toggle/NewEntry, non più presente; aggiunti conferma di esecuzione, token con permessi 600, limiti di import e nota sui log, che contengono i primi 80 caratteri dei comandi.
- `docs/PACKAGING.md`: esempio di installazione senza la versione fissa 1.0.0.
- Screenshot generati avviando l'app reale su Xvfb con HOME isolato e voci di esempio; i dialog sono senza barra del titolo (nessun window manager).

### Aperti
- Descrizione del repo GitHub ancora "lives in your system tray" (tray rimosso).
- Chiavi di traduzione inutilizzate: `sidebar.new_entry`, `sidebar.language`, `entry_list.row_tooltip`.
- Nome sezione "Shell Commands" troncato nel pannello sezioni a 1000 px.

## 2026-12-08 | Sessione #6 [FEATURE] [TEST] [FIX]

### Richiesta
App Android companion: una app per il telefono che mostra la libreria di Command Quiver, copia le voci negli appunti e permette di crearne di nuove, sincronizzandosi con lo stesso `vault.json` del desktop.

### Azioni Eseguite
Lavoro sul branch `feature/android-companion`, in 8 commit atomici (`git log --oneline main..feature/android-companion`):

- `0ef8a15` build(android): impalcatura del progetto Gradle
- `b5bedd9` feat(android): lettura di `vault.json` e aggiunta delle voci create dal telefono
- `f77defa` feat(android): client per la GitHub Contents API
- `7827952` test: contratto del file fra app Android e sync del desktop
- `4339283` feat(android): copia locale della libreria, coda delle voci nuove e sync
- `c454115` feat(android): impostazioni di sync, token cifrato con il Keystore
- `01c98fe` feat(android): interfaccia Compose per consultare, copiare e creare voci
- `18f7082` test: finto GitHub e prova end-to-end telefono-PC

Il telefono aggiunge voci in coda al file e non modifica né elimina nulla (scelta voluta, vedi KDoc di `VaultCodec.kt`). Guida in `android/README.md`.

**Difetti trovati e corretti durante il lavoro (D1-D17).** I principali:
- un `null` JSON veniva letto come testo "null" su Android;
- il redirect su una PUT non veniva seguito;
- rate limit e file troppo grandi venivano scambiati per problemi di permessi;
- con due istanze dell'app si perdevano voci in coda;
- gli snackbar non erano mai visibili;
- il Keystore veniva letto sul main thread.

### Verifiche
- 67 test JVM (`./gradlew --offline testDebugUnitTest`, ricontati in `app/build/test-results`), tutti verdi.
- 8 test strumentali su emulatore API 35 (risultati in `app/build/outputs/androidTest-results`, non rieseguiti in questa sessione).
- Suite Python: 968 test verdi (rieseguita in questa sessione).
- Prova completa telefono-PC sull'emulatore con `scripts/e2e_android.py`, anche offline.

### Aperti
- Prova sul telefono reale con il repository e il token veri (a cura dell'utente).
- Release firmata non ancora prodotta: servono le variabili `CQ_KEYSTORE_*` e `CQ_KEY_*`.

### Note per il Cliente
Esiste una prima versione dell'app per Android. Mostra sul telefono le stesse voci che hai sul computer, e con un tocco copia una voce per incollarla dove serve. Puoi anche scrivere voci nuove dal telefono: compaiono sul computer alla sincronizzazione successiva. Senza connessione l'app funziona comunque, e le voci nuove aspettano di essere inviate. L'app non esegue comandi e non cancella né modifica voci esistenti, per evitare errori. Prima di usarla ogni giorno va provata sul tuo telefono con il tuo repository.

### Riepilogo
- Complessità: Alta
- Stato: Completato lato codice e test (branch `feature/android-companion`, non unito a `main`); resta la prova sul telefono reale

## 2026-12-08 | Sessione #7 [TEST] [REFACTOR]

### Richiesta
Audit della qualità dei test e rimedio (desktop e Android), sul branch `test/audit-remediation`.

### Azioni Eseguite
**Audit.** La copertura del desktop era già al 99% di righe e rami, ma 31 mutanti plausibili su 35 sopravvivevano alla suite: errori realistici che nessun test intercettava. Le aree scoperte: quoting dei comandi shell, Annulla dell'eliminazione, ritenzione delle tombstone a 90 giorni, istanza singola, timeout di rete, regole delle tombstone su Android, retry solo sui conflitti. Su Android mancava uno strumento di coverage e `LibraryViewModel` non aveva test.

**Rimedio.**
- Test nuovi o rafforzati su core, db, app, ui, Android JVM e su dispositivo. Ogni test nuovo è stato visto fallire sotto il mutante del suo finding.
- Mutanti uccisi: desktop 51/51 verificati, Android JVM 13/13 più 8/8 sul ViewModel, dispositivo 2/2.
- Refactor di `LibraryViewModel` con dipendenze iniettate, a comportamento invariato, per renderlo testabile.
- JaCoCo attivato sui test JVM Android (solo build debug, release invariata): 48,1% delle righe.
- Codice morto rimosso in un commit separato, solo dove morto e inutile: `EntryRow._show_terminal_error` e un ramo sempre vero in `schema._apply_migration`. I guard non raggiungibili oggi ma utili sono stati tenuti.

**Commit** (`git log --oneline main..test/audit-remediation`):
- `74660a3` test(core)
- `29d2c84` test(db)
- `8ebf9d5` test(app)
- `dc01832` test(ui)
- `d4ea2cf` refactor: codice morto
- `d51e7da` test(android): JVM
- `7d344dc` refactor(android): ViewModel
- `80c9949` build(android): JaCoCo
- `85e2a18` test(android): dispositivo

### Verifiche
- Suite Python: 1053 test verdi (erano 968), copertura 99% di righe e rami; 6 rami parziali, tutti guard tenuti apposta.
- Android: 104 test JVM verdi (erano 67).
- 25 test su emulatore verdi (erano 8).
- `assembleRelease` verde, senza classi JaCoCo nell'APK.
- Avvio a freddo e rotazione dell'app sull'emulatore senza crash.

### Aperti
- D1: in `LibraryViewModel.kt` (attorno alle righe 86-103) un sync richiesto mentre il sync in corso sta chiudendo viene perso: la voce resta "Da inviare" fino al sync successivo. Riprodotto con un test, non corretto (decisione dell'utente).
- Test preesistente instabile `tests/ui/test_run_confirm.py:320` (`test_dialog_enter_runs_through_the_default_button`): fallisce raramente e solo sotto carico CPU pesante (1 run su 15 con carico artificiale), causa non identificata.
- Possibili difetti di produzione emersi dall'audit, non verificati a runtime:
  - timestamp con "Z" che perdono il confronto di sync;
  - su Android un 404 da repo privato senza accesso mostrato come "Sincronizzato";
  - tombstone remote mai ripulite, quindi `vault.json` cresce;
  - collisione di nomi di sezione con maiuscole diverse non gestita nel sync;
  - oltre 500 voci per vista il resto non si vede.
- Domande di specifica:
  - precedenza fra sync in corso ed esito fallito nella barra di stato;
  - vault remoto senza `entries`;
  - sync finale saltato se un sync è già in corso;
  - coda del toast di un solo messaggio;
  - anteprima tagliata a 600 caratteri senza indicarlo;
  - plurale "1 voci".

### Note per il Cliente
I controlli automatici dell'app ora intercettano molti più errori di prima, anche sul telefono. L'audit ha anche fatto emergere alcuni comportamenti su cui serve una decisione, e un difetto sul telefono: una voce appena creata può restare in attesa di invio fino alla sincronizzazione successiva. Non si perde nessun dato.

### Riepilogo
- Complessità: Alta
- Stato: Completato lato test e coverage (branch `test/audit-remediation`, non unito a `main` e non pushato); restano D1 e le domande aperte

## 2026-12-08 | Sessione #8 [FIX] [TEST]

### Richiesta
Dopo l'audit dei test (sessione #7), correggere i difetti emersi sul branch `test/audit-remediation`. L'utente ha indicato di correggere D1, di lasciare il secondo punto e di correggere gli altri se risultavano difetti veri. Ha poi accettato le raccomandazioni sulle decisioni di specifica rimaste aperte.

### Azioni Eseguite
**Difetti corretti.** Ogni correzione ha un test di regressione visto rosso prima e verde dopo.
- D1 (Android): una sincronizzazione richiesta mentre la precedente sta finendo non va più persa. Il controllo della richiesta avviene ora dopo il ricaricamento, e la nuova voce parte subito invece di restare "Da inviare" fino al giro successivo (`564694f`).
- P2 (Android): un repo non accessibile viene segnalato invece di mostrare "Sincronizzato". GitHub risponde 404 sia per un `vault.json` mancante sia per un repo privato non visibile; con coda vuota si verifica ora il repo, come fa il desktop (`8be8f3d`).
- P1: i timestamp con "Z" vengono letti come UTC anche su Python 3.10, dove `fromisoformat` non li accetta e il valore perdeva ogni confronto di sync. CI e sviluppo girano su 3.12, quindi un test simula il comportamento di 3.10 (`14310ec`).
- P3: le tombstone più vecchie di 90 giorni vengono tolte anche dal vault remoto, che prima cresceva senza limite. Il limite resta documentato in `CLAUDE.md`: un dispositivo offline per più di 90 giorni può far ricomparire voci cancellate nel frattempo (`e0ed195`).
- P5: la lista mostra tutte le voci invece di fermarsi in silenzio a 500. La UI usa `EntryRepository.UNLIMITED`; il default di 500 resta invariato per gli altri chiamanti. I tempi di rendering con migliaia di righe non sono stati misurati (`308b52c`).

**Decisioni di specifica applicate.**
- Barra di stato: durante una nuova sync dopo un fallimento mostra "in corso", e se fallisce di nuovo torna l'errore (`12ed236`, solo test).
- Chiusura dell'app: si attende la sync in corso entro 5 secondi, poi si fa la sync finale col tempo residuo; se non c'è tempo si esce con un avviso nel log, senza mai avviare un secondo push sovrapposto (`7a72f35`). Decisione (c).
- Anteprima del comando nel dialog di esecuzione: oltre 600 caratteri compare la riga con il numero di caratteri non mostrati; l'esecuzione usa sempre il comando intero (`44a1fbb`).
- Singolare per una voce importata, esportata o di esempio, in italiano e in inglese (`ca683cd`).
- Android: un file remoto senza `entries` o senza `format_version` non è un vault Command Quiver e viene rifiutato con il messaggio di file non valido. Prima il telefono ci scriveva dentro e lo sovrascriveva su GitHub (`e9b911f`). Decisione (b).

**Non confermato.** Il confronto dei nomi di sezione remoti con maiuscole diverse non produce errore: due test lo fissano (`4279086`). P4 non è riproducibile ed è stato scartato.

**Lasciato su indicazione dell'utente.** La decisione (d) e il test instabile preesistente `tests/ui/test_run_confirm.py:320` (`test_dialog_enter_runs_through_the_default_button`), riprodotto 1 volta su 15 sotto carico CPU, causa non trovata.

### Verifiche
- `uv run pytest`: 1088 test verdi (erano 1053), ruff pulito.
- `./gradlew testDebugUnitTest assembleDebug`: verdi.
- `code-reviewer` eseguito su ogni gruppo di modifiche, nessun finding bloccante aperto.

### Aperti
- Test su emulatore (`connectedDebugAndroidTest`) da rieseguire dopo D1, P2 e il rifiuto del file non valido.
- Verifica a runtime dell'app desktop dopo i fix.
- Push del branch e PR da autorizzare.
- Prova della release firmata sul telefono reale, a cura dell'utente.

### Note per il Cliente
Sono stati corretti i difetti emersi dall'audit. Sul telefono, una voce appena creata ora parte subito invece di aspettare la sincronizzazione successiva, e se il repository non è raggiungibile l'app lo dice invece di mostrare "Sincronizzato". Sul computer l'elenco mostra tutte le voci, la chiusura dell'app aspetta che l'invio in corso finisca, e l'anteprima di un comando molto lungo indica quanto testo non mostra. Un file estraneo sul repository non viene più sovrascritto dal telefono. Prima di usare le novità ogni giorno vanno provate sul telefono con la versione firmata.

### Riepilogo
- Complessità: Media
- Stato: Completato lato codice e test (branch `test/audit-remediation`, non unito a `main` e non pushato); restano i test su emulatore, la verifica a runtime del desktop e la prova sul telefono reale

## 2026-12-08 | Sessione #9 [UX] [FEATURE] [TEST]

### Richiesta
Analizzare l'esperienza d'uso dell'app Android per chi la apre la prima volta e applicare le migliorie scelte. L'utente ha scelto 43 proposte su 44; la V16 (modificare ed eliminare le voci dal telefono) è stata rimandata perché ha allargato la richiesta: l'app Android deve diventare lo stesso strumento del desktop.

### Azioni Eseguite
- Analisi UX con 44 proposte codificate, consegnata come mockup a interruttori in `docs/ux-proposte/android/index.html` (`aa526a5`).
- Applicate 43 proposte su libreria, editor e collegamento al PC (`cdf7ff7`), unite a `main` con il merge `920ef19`. Fra le principali: voci di esempio al primo avvio tenute solo in memoria e mai inviate, filtro per tag (`#tag` cerca il tag esatto oppure il testo, così `#!/bin/bash` resta cercabile), palette fissa con i badge del desktop (blu prompt, verde comando), lessico allineato al desktop ("Comando", "Prompt AI", "Collega il PC"), bozza dell'editor con conferma prima di uscire, voce non ancora inviata in cima alla lista.

### Verifiche
- 147 test JVM e 38 test su emulatore verdi, `lintDebug` pulito.
- Prova manuale sull'emulatore con un finto GitHub: primo avvio, esempi, copia, filtro per tag, collegamento con token sbagliato e giusto, ricerca vuota che propone di creare la voce, bozza, voce offline, invio di 4 voci, "Libreria già aggiornata", tema scuro.
- `code-reviewer` eseguito sul diff. Le correzioni fatte dopo i suoi rilievi non sono state ricontrollate.

### Aperti
- V16 e parità con il desktop (modifica, eliminazione con Annulla, sezioni, ordinamento locale, import/export, lingua): piano in preparazione sul branch `feat/android-parity`.
- Rilievi minori non corretti, già presenti prima: una rotazione dello schermo durante il salvataggio può bloccare l'editor o creare un duplicato; un errore nel salvare l'ora dell'ultima sync può segnalare un fallimento su una sync riuscita; il caricamento delle impostazioni può sovrascrivere lo stato di un salvataggio in corso.
- Tastiera per i comandi: correzione automatica e maiuscole disattivate, ma Gboard mostra comunque i suggerimenti; l'effetto reale non è verificabile dall'emulatore.
- Push di `main` non autorizzato.

### Note per il Cliente
L'app sul telefono è più chiara al primo avvio: mostra voci di esempio, spiega come collegarsi al computer e usa le stesse parole e gli stessi colori dell'app desktop. Per ora dal telefono si possono ancora solo aggiungere voci; modificarle ed eliminarle arriverà con il prossimo lavoro.

### Riepilogo
- Complessità: Media
- Stato: Completato e unito a `main` in locale, non pushato; V16 rimandata al piano di parità
