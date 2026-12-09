# Tasks 003 Android parity

Formato: stima / verify / livello / dip / par / rollback / requisiti. Un commit per task.
Path Kotlin abbreviati: `A/` = `android/app/src/main/kotlin/com/github/commandquiver/android/`,
`AT/` = `android/app/src/test/kotlin/com/github/commandquiver/android/`,
`AI/` = `android/app/src/androidTest/kotlin/com/github/commandquiver/android/`.
Comandi (redirect, poi grep del marcatore):
- Python: `uv run pytest -q <file> > run.log 2>&1; grep -E "^FAILED|^ERROR| passed| failed" run.log`
- JVM: `cd android && ./gradlew testDebugUnitTest --tests '<pattern>' > g.log 2>&1; grep -E "BUILD (SUCCESSFUL|FAILED)|FAILED" g.log`
- Emulatore: AVD `presenze-e2e`, `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<classe>`

Ogni fase termina con la suite intera verde (pytest + `testDebugUnitTest lintDebug`) e si può mergiare da sola.

## F1 Merge condiviso e stato locale (nessun cambiamento visibile)

- [x] T001 Vector condivisi del merge + runner Python. Formato di un file `tests/fixtures/sync_vectors/<caso>.json`:
  `{"description", "local", "remote", "now", "expected"}`; confronto canonico (entità e tombstone ordinate per
  uuid, chiavi non ordinate). Casi: locale più recente, remoto più recente, pareggio (vince locale), tombstone
  più recente cancella, tombstone pari conserva, tombstone più vecchia conserva, tombstone duplicate (vince la
  più recente in entrambi gli ordini), tombstone scaduta oltre 90 gg rimossa, tombstone esattamente al limite
  conservata, campi sconosciuti conservati (entità e `icon` sezione), sezioni LWW, formati misti (`+00:00`,
  `Z`, SQLite con spazio). Niente timestamp con "T" senza offset (dipendono dal fuso del processo).
  `tests/core/test_sync_vectors.py` parametrizzato sui file, chiama `merge_states`. 30m.
  verify: pytest verde con N casi = N file; mutazione `>=` → `>` in `merge_entities` fa fallire `tie_local_wins`;
  ripristino | livello unit | dip - | par ok | rollback revert | R1, I2, I3
- [x] T002 `A/core/SyncMerge.kt`: `mergeTombstones`, `tombstoneWins`, `mergeEntities`, `mergeStates(local,
  remote, now): JSONObject` su `JSONObject` (conserva i campi sconosciuti), date via `Timestamps.parse`, costante
  `TOMBSTONE_MAX_AGE_DAYS = 90`. `AT/core/SyncMergeVectorTest.kt` legge `File("../../tests/fixtures/sync_vectors")`
  come `DesktopContractTest`. 30m.
  verify: JVM `*SyncMergeVectorTest` rosso prima (classe assente), verde dopo con lo stesso numero di casi di
  T001; mutazione del pareggio → rosso | livello unit | dip T001 | par seq | rollback revert | R1
- [x] T003 `A/core/VaultEdits.kt` parte 1: `changedUuids(base, working): Set<String>` (entità diverse dalla base
  o assenti, tombstone assenti dalla base) e `checkNoSilentLoss(remote, merged)` che solleva
  `VaultFormatException` se un uuid del remoto manca da `merged` senza tombstone. Test con casi positivi e
  negativi appaiati. 25m.
  verify: JVM `*VaultEditsTest` verde; il test del caso "entità rimossa senza tombstone" fallisce se la guardia
  ritorna sempre ok | livello unit | dip T002 | par seq | rollback revert | R3, R4
- [x] T004 `A/sync/FileStore.kt`: `readWorking/writeWorking` (`working.json`), `vault.json` resta la base.
  Migrazione al primo accesso se `working.json` manca: `working = VaultCodec.mergePending(base ?: null,
  pending, now)`, scrittura atomica; `pending.json` NON si cancella qui (lo toglie T006 dopo il primo PUT
  riuscito, così un ritorno all'APK precedente non perde voci). Test: installazione vecchia (base + pending),
  installazione nuova, `working.json` già presente con `pending.json` ancora lì (nessun duplicato). 30m.
  verify: JVM `*FileStoreTest` verde con i 3 casi nuovi; mutazione "migra sempre" → duplicato rilevato |
  livello unit | dip T003 | par seq | rollback revert (i file vecchi restano leggibili) | R2
- [x] T005 `VaultRepository.library()` legge `working.json` via `parseLibrary`; `pendingUuids()` = | dip: T004
  `changedUuids(base, working)` ristretto alle voci; `addEntry` scrive nel working invece che in
  `pending.json`. 25m.
  verify: JVM `*VaultRepositoryTest` verde (I5) + test nuovo "voce creata è in library() e in pendingUuids()";
  il test su `pending.json` inesistente non deve più toccarlo | livello integrazione (FileStore reale su tmp) |
  dip T004 | par seq | rollback revert | R2, I5
- [x] T006 `VaultRepository.sync()` sul merge: senza cambi locali solo pull (comportamento attuale: valida, | dip: T005
  `checkRepo` se il remoto manca, base = working = remoto); con cambi `merged = mergeStates(working, remote,
  now)`, `checkNoSilentLoss`, PUT con sha, CONFLICT → rilegge e riunisce (max 3), dopo il PUT base = merged,
  working = `mergeStates(working letto adesso, merged, now)`, poi cancella `pending.json` se c'è. Test nuovi:
  modifica remota arriva, tombstone remota arriva, voce creata durante la rete resta, CONFLICT riunisce col
  remoto nuovo, nessun PUT senza cambi (FakeGitHub conta i PUT). 30m.
  verify: JVM `*VaultRepositoryTest` verde, 24 test esistenti inclusi (I5); `FakeGitHub` registra 0 PUT nel
  caso senza cambi | livello integrazione | dip T005 | par seq | rollback revert | R3, R4, I5
- [x] T007 Contratto: `DesktopContractTest.kt` aggiunge un test che produce `tests/fixtures/android/vault_phone_sync.json` | dip: T006
  col percorso nuovo (base `vault_base.json` + voce creata + `mergeStates`) e verifica che `parseLibrary` e
  `mergePending` (il codice dell'app vecchia) lo leggano. `test_android_contract.py` aggiunge lo stesso controllo
  del test esistente sul golden nuovo. Generazione con `CQ_UPDATE_GOLDEN=1`. 25m.
  verify: con il golden appena scritto entrambi verdi; modificando a mano un campo del golden il test Kotlin
  fallisce | livello integrazione (vero `SyncEngine`) | dip T006 | par seq | rollback revert | I1, I4
- [x] T008 Messaggio di commit `sync: <N> changes from Android` (N = `changedUuids` al momento del PUT, al | dip: T006
  singolare per 1) e commento di testa di `VaultCodec.kt`/`VaultRepository.kt` riscritti (non "solo aggiunta").
  15m.
  verify: JVM test sul messaggio con 1 e 3 cambi | livello unit | dip T006 | par seq | rollback revert | SIGNAL

### F1 difetti e review (emersi dalla review di T001-T004)

- [x] R1 `code-reviewer` su d62b4b3..0af8f09 (sync sul working, lock, golden), finding bloccanti corretti prima di F3 | dip: T008
  verify: ritorno del reviewer senza CRITICAL/HIGH aperti
  esito: nessun bloccante. CR-D1 (MEDIO, working illeggibile bloccava libreria e sync) corretto: il sync lo
  sposta in `working.json.corrupt` e lo rigenera dalla base; il sync all'avvio ora dipende dalle impostazioni e
  non dallo snapshot (con la libreria illeggibile non partiva), provato sull'emulatore. CR-D2 (crash fra scrittura di vault e working:
  un PUT spurio al giro dopo, nessuna perdita) accettato: invertire l'ordine lo sposta senza toglierlo.
  CR-D3 (campi top-level sconosciuti del remoto scartati dal merge) accettato: `merge_states` fa lo stesso
- [x] B1 `Timestamps.kt`: suffisso "z" minuscolo letto come UTC, come `timestamps.py:38`. Premessa corretta la sera: java.time lo legge già come UTC (parser ISO case-insensitive), la voce diventa un vector di regressione condiviso, nessun fix | dip: T008
  verify: vector `lowercase_z_suffix` verde in pytest e JVM; discrimina: se la z cadesse su OLDEST vincerebbe il remoto
- [x] B2 `SyncMerge.kt:84`: tombstone senza `deleted_at` solleva `VaultFormatException` (Python: KeyError), non sparisce in silenzio | dip: T008
  verify: test JVM rosso prima (tombstone scartata), verde dopo
- [x] B3 Vector con `local_zone` (es. Europe/Rome) per timestamp "T" senza offset scritti dalle versioni vecchie del desktop: runner Python con TZ+tzset, runner Kotlin con ZoneId; casi ora legale e bordo dei 90 giorni | dip: B1
  verify: pytest e JVM verdi sugli stessi file; mutazione ZoneOffset.UTC al posto della zona nel runner Kotlin -> rosso

## F2 Lingua

- [x] T009 Gate di parità `AT/ui/StringsParityTest.kt`: legge `src/main/res/values/strings.xml` e
  `values-en/strings.xml`, confronta chiavi di `string` e `plurals`, segnaposto (`%1$s`, `%1$d`) e quantità dei
  plurali. 25m.
  verify: rosso sul commit di partenza (`values-en` assente, il test lo nomina); verde con T010 | livello unit |
  dip - | par ok | rollback revert | R6
- [x] T010 `values-en/strings.xml` con le 110 voci, riusando la terminologia di `command_quiver/core/locales/en.py` (Sera: default, terminologia di locales/en.py; dove manca la scrivo io e la elenco al mattino) | dip: T009
  dove il concetto coincide (Prompt, Command, Section, Sync). 30m.
  verify: `*StringsParityTest` verde | livello unit | dip T009 | par seq | rollback revert | R5, R6
- [x] T011 `A/settings/UiPrefs.kt` (SharedPreferences `ui`, già usate da `MainActivity` per `has_copied`):
  lingua salvata `it`/`en` o assente, funzione pura `resolveLanguage(saved, systemTag)` (saved vince, altrimenti
  `it*` → it, tutto il resto → en). 20m.
  verify: JVM `*UiPrefsTest`: `(null,"it-IT")→it`, `(null,"de-DE")→en`, `("it","en-US")→it` | livello unit |
  dip - | par ok | rollback revert | R5
- [x] T012 Applicazione: `MainActivity.attachBaseContext` con `createConfigurationContext` sulla lingua (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T010,T011
  risolta; `AndroidUiTexts` riceve lo stesso contesto localizzato (non l'`Application` nuda); selettore
  Italiano/English in `SettingsScreen`, `recreate()` al cambio. Prima di tutto la prova che
  `stringResource` segue il contesto (UNVERIFIED in plan). Test su emulatore: scegli English → la barra mostra
  "Settings"; riavvio dell'Activity → resta English; i messaggi del ViewModel (es. sync) in inglese. 30m.
  verify: `connectedDebugAndroidTest` classe `LanguageTest` verde | livello e2e | dip T010, T011 | par seq |
  rollback revert | R5

## F3 Modifica ed eliminazione voci

- [x] T013 Estrazione preliminare: form impostazioni (`openSettings`, `saveSettings`, `loadSettingsForm`,
  `clearSettingsError`, `fieldOf`, `settingsState`) da `LibraryViewModel` a `A/ui/SettingsViewModel.kt`, con
  callback `onConfigured` che avvia il sync. Comportamento invariato; test spostati. 30m.
  verify: JVM `*ViewModel*` tutti verdi con lo stesso conteggio di prima; `wc -l A/ui/LibraryViewModel.kt` < 220
  | livello unit | dip - | par ok | rollback revert | I5
- [x] T014 `VaultEdits.updateEntry(working, uuid, draft, now)`: conserva `uuid`, `created_at` e campi | dip: T006
  sconosciuti, `updated_at = max(now, vecchio + 1 ms)`, nome di ripiego da contenuto, tag normalizzati come
  `addEntry`; contenuto vuoto o uuid sconosciuto → errore. 25m.
  verify: JVM `*VaultEditsTest` casi: modifica normale, orologio indietro (updated_at vecchio nel futuro →
  vecchio + 1 ms), campo sconosciuto conservato, uuid assente | livello unit | dip T006 | par ok | rollback
  revert | R7
- [x] T015 `VaultEdits.deleteEntry(working, uuid, now)`: toglie la voce e aggiunge tombstone `{uuid, | dip: T006
  entity_type: "entry", deleted_at}` (sempre, anche per voci mai inviate, come il PC). 20m.
  verify: JVM test: voce assente da `parseLibrary(working)`, tombstone presente, `changedUuids` la contiene |
  livello unit | dip T006 | par ok | rollback revert | R8
- [x] T016 `VaultRepository.updateEntry/deleteEntry` sotto `store.lock`, scrittura atomica del working. 20m. | dip: T014,T015
  verify: JVM `*VaultRepositoryTest` nuovi: modifica poi sync → il PUT contiene la versione nuova; elimina poi
  sync → PUT con tombstone | livello integrazione | dip T014, T015 | par seq | rollback revert | R7, R8
- [x] T017 Golden `vault_phone_edit.json` e `vault_phone_delete.json` (Kotlin, `CQ_UPDATE_GOLDEN=1`) + test | dip: T016
  Python con `Device`/`FakeRemote` di `tests/core/test_sync_engine_flows.py`: PC con la voce vecchia sincronizza
  → contenuto nuovo, stesso uuid, `created_at` invariato; PC sincronizza il delete → voce sparita, tombstone in
  `sync_tombstones`; R9 nei due ordini (cancellazione PC dopo modifica telefono e viceversa, con
  `set_entry_updated_at`). 30m.
  verify: pytest `tests/core/test_android_contract.py` verde; rosso se il golden porta `updated_at` uguale al
  vecchio | livello integrazione | dip T016 | par seq | rollback revert | R7, R8, R9
- [x] T018 `LibraryViewModel`: `saveEdit(uuid, draft)`, `requestDelete(uuid)` (uuid in `pendingDeleteUuid`, | dip: T013,T016
  escluso dalla lista), `undoDelete()`, commit dopo `UNDO_WINDOW_MS = 5000` o su `flushPendingDelete()`
  chiamato da `onStop`; una nuova eliminazione conferma la precedente; dopo il commit parte il sync se
  configurato. 30m.
  verify: JVM con `runTest` e tempo virtuale: nascosta subito, undo non chiama il repository, a 5000 ms
  `deleteEntry` una volta, seconda eliminazione conferma la prima | livello unit (repository reale su tmp) |
  dip T013, T016 | par seq | rollback revert | R8
- [x] T019 UI modifica: azioni "Modifica"/"Elimina" sulla card come nel mockup V16 | dip: T018
  (`docs/ux-proposte/android/index.html`), `EntryEditorScreen` in modalità modifica (titolo "Modifica voce",
  campi precompilati, salva → `saveEdit`), navigazione `Screen.EDITOR` con uuid opzionale salvabile. Stringhe it+en.
  30m.
  verify: `connectedDebugAndroidTest` `EntryEditorScreenTest` nuovo caso: modifica contenuto → la card mostra il
  testo nuovo; `*StringsParityTest` verde | livello e2e | dip T018 | par seq | rollback revert | R7
- [x] T020 UI eliminazione: Snackbar "Eliminata" con azione "Annulla" per 5 s, `flushPendingDelete` da (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T019
  `MainActivity.onStop`. Stringhe it+en. 25m.
  verify: emulatore: elimina → voce sparita → Annulla → voce tornata; elimina e attendi → voce assente dopo
  riavvio dell'Activity | livello e2e | dip T019 | par seq | rollback revert | R8
- [x] T021 Documentazione: `android/README.md` ("Cosa fa", sezione su conflitti LWW e limite dei 90 giorni, | dip: T020
  migrazione automatica), `CLAUDE.md` riga "Il telefono aggiunge solo voci in coda (`core/VaultCodec.mergePending`)
  ... va portato `sync_merge.py`" sostituita con: il telefono usa il port di `merge_states` (`core/SyncMerge.kt`)
  verificato dai vector `tests/fixtures/sync_vectors/`; un cambio al merge va su entrambi i lati. 15m.
  verify: `grep -n "aggiunge solo voci" CLAUDE.md android/README.md` vuoto | livello - | dip T020 | par ok |
  rollback revert | -

### F3 difetti (review di 179ca47^..0df1194)

- [x] B4 Rotazione o cambio lingua confermano l'eliminazione in attesa e tolgono l'Annulla: `MainActivity.onStop` chiama `flushPendingDelete` anche con `isChangingConfigurations` (CR-D4) | dip: T020
  verify: test strumentale: elimina, `recreate()` dell'Activity, lo snackbar Annulla c'è ancora e Annulla riporta la voce; rosso prima del fix
- [x] B5 `deleteEntry` scrive `deleted_at = now` senza floor: con `updated_at` della voce nel futuro la tombstone perde e la voce risorge al sync (CR-D5). Fix: `deleted_at` monotono come `updateEntry` | dip: T016
  verify: test JVM `deleteEntry` + `SyncMerge.mergeStates` con `updated_at` = now + 1 h: la voce resta eliminata; rosso prima
- [x] B6 Lo snackbar Annulla aspetta un messaggio già a schermo sullo stesso `SnackbarHostState` e può non comparire mai (CR-D6). Fix: chiudere il messaggio corrente prima di mostrare l'Annulla | dip: T020
  verify: test Compose: messaggio a schermo, poi eliminazione, lo snackbar Annulla compare subito; rosso prima

- [x] B7 Gemello di B5 sul desktop: `insert_tombstone` (`command_quiver/db/tombstone_repository.py:13`) scrive `deleted_at = utc_now_iso()`; con `updated_at` della voce o sezione nel futuro (orologio del telefono avanti) la cancellazione del PC perde il merge e l'entità risorge. Fix: `deleted_at` = max(now, updated_at + 1 ms) nelle eliminazioni di voci e sezioni | dip: B5
  verify: pytest: voce con updated_at fra un'ora, eliminata sul PC, merge col remoto che la contiene: resta eliminata; rosso prima

## F4 Sezioni

- [x] T022 `A/core/SectionRules.kt` puro: nome non vuoto (trim), unico per confronto case-insensitive escluso se | dip: T006
  stesso (come `UNICODE_LOWER` del PC: `lowercase(Locale.ROOT)` su Unicode), predefinita non eliminabile,
  posizione nuova = max + 1. Prima leggere `command_quiver/ui/section_manager.py` per i messaggi. 25m.
  verify: JVM `*SectionRulesTest`: "git" vs "Git" rifiutato, rinomina a sé stessa ammessa, predefinita rifiutata
  | livello unit | dip T006 | par ok | rollback revert | R10, I8
- [x] T023 `VaultEdits.createSection/renameSection/deleteSection`: nuova sezione `{uuid, name, icon: "folder", | dip: T022
  position, is_default: 0, updated_at}`; rinomina aggiorna nome e `updated_at` conservando i campi
  sconosciuti; elimina = rimozione + tombstone `entity_type: "section"`, voci invariate (in lettura vanno nella
  predefinita, come fa già `LibraryFilter.effectiveSection`). 30m.
  verify: JVM: dopo delete `LibraryFilter.apply(..., sectionUuid = predefinita)` contiene le voci della sezione
  eliminata | livello unit | dip T022 | par seq | rollback revert | R10, R11
- [x] T024 Adozione omonime prima del merge: funzione pura `adoptSameNameSections(base, working, remote)`: una | dip: T023
  sezione del working assente dalla base con nome uguale (case-insensitive) a una del remoto con uuid diverso
  viene tolta e le voci che la usano passano all'uuid remoto con `updated_at` aggiornato. Chiamata da
  `VaultRepository.sync` prima di `mergeStates`. 30m.
  verify: JVM: telefono crea "Server" offline, remoto ha "Server" → merged con una sola "Server" e le voci del
  telefono dentro; caso negativo appaiato: nome diverso → nessuna adozione | livello integrazione | dip T023 |
  par seq | rollback revert | R12
- [x] T025 Golden `vault_phone_sections.json` (crea "Telefono", rinomina "Server" → "Server prod", elimina una | dip: T024
  sezione con voci) + test Python col vero sync: il PC ha la sezione nuova e quella rinominata, le voci della
  sezione eliminata sono in Generale; più il caso R12 con un PC che ha già "Server". 30m.
  verify: pytest `tests/core/test_android_contract.py` verde; rosso se il golden scrive due "Server" | livello
  integrazione | dip T024 | par seq | rollback revert | R10, R11, R12
- [x] B8 Il desktop crea le sezioni scaricate dal sync con `updated_at = adesso` (`command_quiver/db/sync_repository.py:39`, `create_section_with_uuid`) invece dell'`updated_at` remoto: al push successivo il PC ripubblica la sezione più recente di quanto è, e una rinomina fatta offline sul telefono prima di quel momento perde il LWW anche se sul PC nessuno l'ha toccata | dip: T025
  verify: pytest: telefono rinomina offline al tempo T1, PC scarica la sezione originale dopo T1 e pusha, telefono sincronizza: vince la rinomina; rosso prima. Togliere dai test di `test_android_contract.py` il riallineamento manuale degli `updated_at` delle sezioni dopo il primo sync, se non serve più

- [x] T026 `VaultRepository` + `LibraryViewModel`: `createSection/renameSection/deleteSection` con errori di | dip: T023
  validazione restituiti come messaggio (it+en), sync dopo ogni scrittura se configurato. 25m.
  verify: JVM `*LibraryViewModelTest` nuovi: nome duplicato → messaggio, nessuna scrittura | livello unit |
  dip T023 | par seq | rollback revert | R10
- [x] T027 UI `A/ui/SectionsScreen.kt`: elenco, aggiungi, rinomina (dialog), elimina con conferma "Le N voci (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T026
  andranno in Generale"; ingresso da menu della libreria; predefinita senza "Elimina". Stringhe it+en. 30m.
  verify: emulatore `SectionsScreenTest`: crea "Prova" → compare nel filtro sezioni; elimina → voci visibili in
  Generale | livello e2e | dip T026 | par seq | rollback revert | R10, R11
- [x] T028 README android: sezioni, adozione delle omonime. 10m. | dip: T027
  verify: README menziona `SectionsScreen` e la regola di adozione | livello - | dip T027 | par ok | rollback
  revert | -

## F5 Ordinamento e riordino locali

- [x] T029 `A/core/LocalOrder.kt`: enum `SortMode { NAME_ASC (predefinito), NAME_DESC, RECENT, OLDEST, PERSONAL }`,
  ordinamento puro (date via `Timestamps.parse` su `created_at`, come `chronological_*` del PC; personale =
  posizione poi nome, voci senza posizione in fondo per nome). `LibraryFilter.apply` riceve il modo con default
  `NAME_ASC`. 25m.
  verify: JVM `*LocalOrderTest` + `LibraryFilterTest` invariato verde (I6) | livello unit | dip - | par ok |
  rollback revert | R13, I6
- [x] T030 `A/core/Reordering.kt`: port di `command_quiver/core/ordering.py::reorder_positions` su uuid, con i 7 | dip: T029
  casi di `tests/core/test_ordering.py` riscritti in Kotlin; `FileStore.readOrder/writeOrder` (`order.json`,
  uuid → posizione, fuori da `working.json`). 30m.
  verify: JVM `*ReorderingTest` verde; test che un riordino lascia `working.json` byte-identico e
  `changedUuids` vuoto (I7) | livello unit | dip T029 | par seq | rollback revert | R14, I7
- [x] T031 `UiPrefs` salva il modo; `LibraryViewModel.setSort`, `moveEntry(uuid, up/down)`; selettore (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T030
  ordinamento nella barra della libreria. Stringhe it+en. 25m.
  verify: JVM: setSort persiste e ricarica; emulatore: scegli "Più recenti" → ordine cambia e resta dopo
  `recreate()` | livello e2e | dip T030 | par seq | rollback revert | R13
- [x] T032 "Sposta su"/"Sposta giù" nel menu della card, visibili solo in ordinamento personale senza ricerca (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T031
  attiva (alternativa al trascinamento richiesta da WCAG 2.5.7). 20m.
  verify: emulatore: sposta giù la prima voce → è seconda, resta dopo riavvio | livello e2e | dip T031 | par seq
  | rollback revert | R14
- [x] T033 Trascinamento. Prima: verificare via context7/Maven versione e compatibilità di (Sera: S1 A - scarico sh.calvin.reorderable da Maven, versione pinnata, un solo tentativo di build; se incompatibile o licenza non adatta, ripiego a mano) | dip: T032
  `sh.calvin.reorderable` col BOM Compose 2026.06 e la licenza (decisione Q1). Poi pressione lunga +
  trascinamento in `LibraryScreen` che chiama la stessa `moveEntry`/`reorder`. 30m.
  verify: emulatore: trascina la terza voce in cima → ordine salvato; `./gradlew lintDebug` verde con la
  dipendenza pinnata | livello e2e | dip T032 | par seq | rollback revert (rimozione dipendenza) | R14

## F6 Import/export

- [x] T034 Vector `tests/fixtures/library_io/*.json` (`{"input": <testo>, "expected": [voci normalizzate] |
  "error": "<categoria>"}`): con intestazione, lista nuda, formato sconosciuto, JSON non valido, voci senza nome
  o contenuto saltate, `section_name` non stringa → Generale, trim di nome e contenuto, tipo sconosciuto →
  prompt, campi oltre `MAX_FIELD_LENGTH` troncati. Runner Python `tests/core/test_library_io_vectors.py`
  (`parse_import` + `normalize_import_item`), port `A/core/LibraryIo.kt` + `AT/core/LibraryIoVectorTest.kt`. 30m.
  verify: entrambi verdi sugli stessi file; mutazione del trim lato Kotlin → rosso | livello unit | dip - |
  par ok | rollback revert | R15, R17
- [x] T035 Export Kotlin: `{"format": "command-quiver-export", "version": 1, "entries": [...]}` con | dip: T034
  `section_name` (orfane → nome della predefinita), indent 2, newline finale; golden
  `tests/fixtures/android/export_from_phone.json` + test Python che lo passa a `parse_import` e confronta le
  voci. 25m.
  verify: pytest e JVM verdi; rosso se l'export omette `format` | livello integrazione | dip T034 | par seq |
  rollback revert | R16
- [x] T036 `VaultRepository.importEntries(items)`: limite `MAX_IMPORT_ENTRIES = 10_000`, sezioni per nome | dip: T035,T023
  case-insensitive create se mancano (T023), uuid e timestamp nuovi, una sola scrittura del working (tutto o
  niente), ritorna il numero importato. 25m.
  verify: JVM: import di 3 voci con una sezione nuova → 3 voci, 1 sezione; file invalido → working
  byte-identico | livello integrazione | dip T035, T023 | par seq | rollback revert | R15
- [x] T037 UI: "Importa"/"Esporta" nel menu, `ActivityResultContracts.OpenDocument`/`CreateDocument` | dip: T036
  (`application/json`, nome `command-quiver-export.json` come il PC), lettura/scrittura stream su IO, messaggi
  "Importate N voci" e errori it+en. 30m.
  verify: JVM ViewModel con stream finti (ok, invalido); emulatore a mano: esporta, reimporta → conteggio
  atteso | livello e2e | dip T036 | par seq | rollback revert | R15, R16
- [x] T038 README android: import/export, ordinamento, lingua; tabella "Cosa fa / cosa non fa" (solo | dip: T037
  esecuzione esclusa). 15m.
  verify: README coerente con le funzioni presenti, nessuna frase "non modifica" | livello - | dip T037 | par ok
  | rollback revert | -

### Difetti emersi in chiusura

- [x] B9 `LanguageTest` non è isolato: se l'app sul dispositivo è già collegata a un repository, `choosingEnglish_switchesTheScreenAndSurvivesRestart` va rosso (osservato due volte stanotte, dopo il click-through di T019 e di T039) | dip: T012
  verify: il test azzera anche `SyncSettings` prima e dopo; `connectedDebugAndroidTest` classe `LanguageTest` verde

### Difetti della review finale (0df1194..f4f8a)

- [x] B10 `adoptSameNameSections` adotta l'omonima remota anche quando il working ha la sua tombstone: sezione eliminata e ricreata con lo stesso nome prima del sync sparisce e le voci cadono in Generale (CR-D9, riprodotto) | dip: B9
  verify: test JVM deleteSection + createSection + sync: resta la sezione nuova con le sue voci; rosso prima
- [x] B11 Confronto dei nomi di sezione diverso dal desktop: `lowercase(Locale.ROOT)` contro `str.casefold` ("Straße"/"STRASSE", sigma finale) (CR-D10) | dip: B10
  verify: vector condiviso Python/Kotlin sul confronto dei nomi; rosso in Kotlin prima
- [x] B12 Il limite di 10.000 voci si applica dopo la normalizzazione, il desktop tronca la lista grezza prima (CR-D11). Scartata: falso positivo, il percorso reale del desktop (`ui/library_actions.py:106-111`) chiama `parse_import` che scarta le invalide e poi `import_entries` tronca le valide, come il telefono | dip: B11
  verify: vector library_io con voci invalide intercalate oltre il limite, stesso conteggio sui due lati; rosso prima
- [x] B13 L'import legge l'intero file senza tetto: un file enorme dà OutOfMemoryError, che `LibraryTransfer` non cattura e chiude l'app (CR-D12) | dip: B12
  verify: test JVM: stream oltre il limite → errore di lettura localizzato, nessuna scrittura; rosso prima
- [x] B14 L'export include la voce ancora nella finestra di Annulla (CR-D14) | dip: B13
  verify: test JVM: elimina, esporta subito, la voce non è nel file; rosso prima
- [x] B15 Una scrittura di sezione in corso durante una rotazione chiama la callback della composizione vecchia: il dialog nuovo resta aperto e un secondo Salva dà "duplicato" (CR-D16, da riprodurre). Non riprodotto: test strumentale con recreate in due ordini, il dialog si chiude in entrambi; tenuto come guardia (`SectionDialogRecreateTest`) | dip: B14
  verify: test strumentale con recreate durante il salvataggio, o dichiarato non riproducibile con l'evidenza
- [x] B16 Limiti dimensionali sul codice nuovo: classe `LibraryViewModel` oltre 200 righe, `LibraryContent` e `SectionsScreen` oltre 30 righe per funzione (CR-D15) | dip: B15
  verify: conteggi sotto soglia, suite JVM e strumentale verdi con lo stesso numero di test

## Chiusura

- [x] T039 Prova a due dispositivi senza GitHub: `uv run python scripts/e2e_android.py serve --port 8799`, APK (Sera: default, prove su AVD presenze-e2e con finto GitHub locale) | dip: T038
  con `-PcqApiBase=http://10.0.2.2:8799`, `pc --db /tmp/pc.db --port 8799 --add "Dal PC"`; sul telefono
  modifica "Dal PC", elimina un'altra voce, crea una sezione; poi `pc --db /tmp/pc.db --port 8799` e lettura
  del DB. Esiti registrati (comando → osservato). 30m.
  verify: `sqlite3 /tmp/pc.db "select name, content from entries"` mostra la modifica, non la voce eliminata,
  e la sezione nuova esiste | livello e2e | dip T038 | par seq | rollback - | R7, R8, R10
