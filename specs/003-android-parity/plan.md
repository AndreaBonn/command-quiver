# 003 Android parity: plan

Branch: `feat/android-parity`. Spec madre: nessuna (l'app Android non ha una cartella in `specs/`); il
contratto esistente col PC è fissato da `tests/core/test_android_contract.py` + `DesktopContractTest.kt`,
trattati qui come invarianti.

## Obiettivo

L'app Android diventa lo stesso strumento del `.deb` sul telefono: le voci si creano, modificano ed eliminano
(con Annulla), le sezioni si creano, rinominano ed eliminano, ordinamento e riordino sono locali al dispositivo,
import/export JSON nel formato del PC, lingua it/en a scelta. Il sync del telefono usa le stesse regole del PC
(last-write-wins su `updated_at`, tombstone, pulizia a 90 giorni), verificate da test vector condivisi
Python/Kotlin. Resta esclusa l'esecuzione dei comandi.

## Research: stato attuale (verificato nel codice)

- Stato locale del telefono: `FileStore` in `filesDir/vault/` con tre file: `vault.json` (ultima copia del
  remoto, sostituita a ogni sync), `pending.json` (voci create qui e non inviate, tipizzate `Entry`),
  `last_sync.txt`. Scritture atomiche con fsync + rename. `BASIS: measured` (`sync/FileStore.kt`).
- Sync: `VaultRepository.sync()` legge il remoto, se la coda è vuota sostituisce la copia locale (dopo averla
  validata), altrimenti `VaultCodec.mergePending` aggiunge in coda le voci sconosciute e fa PUT con lo sha,
  3 tentativi su CONFLICT. Non esiste merge LWW lato telefono. `BASIS: measured`.
- `VaultCodec.parseLibrary` applica già le tombstone come `tombstone_wins` (pareggio all'entità) e converte in
  tipi `Entry`/`Section` perdendo i campi sconosciuti (`icon` delle sezioni). `mergePending` invece lavora su
  `JSONObject` e conserva i campi sconosciuti. `BASIS: measured`.
- Voci con sezione sconosciuta finiscono nella predefinita in lettura (`LibraryFilter.effectiveSection`), come
  il PC. `BASIS: measured`.
- Ordinamento oggi: solo alfabetico per nome (`LibraryFilter.apply`). `BASIS: measured`.
- Testi: solo `res/values/strings.xml` (110 voci, italiano), nessun `values-en`. `MainActivity` estende
  `ComponentActivity`, niente AppCompat. `AndroidUiTexts` legge le stringhe dall'`Application`. `BASIS: measured`.
- Dimensioni: `LibraryViewModel.kt` 273 righe, `EntryCard.kt` 195, `LibraryScreen.kt` 191: le fasi 3-6
  sforerebbero il limite di 300 senza un'estrazione preliminare. `BASIS: measured` (wc -l).
- PC: `merge_states` è l'unica funzione che serve al telefono. `plan_remote_changes` esiste perché il PC deve
  applicare il remoto a un DB SQLite con vincoli (UNIQUE sul nome sezione, id locali); il telefono tiene lo
  stato come documento JSON e non ha quel problema. `BASIS: measured` (`core/sync_engine.py::_pull_and_apply`).
- PC, eliminazione sezione: sposta le voci in Generale **senza** toccare il loro `updated_at`, scrive la
  tombstone di sezione; un altro dispositivo che riceve la tombstone sposta le voci da sé. `BASIS: measured`
  (`db/section_repository.py::delete`).
- PC: nessuna UI riordina le sezioni (`position` si scrive solo alla creazione, max+1). `BASIS: measured`
  (grep su `ui/section_*.py` e `db/section_repository.py`).
- PC, ordinamenti: recenti, meno recenti, A-Z, Z-A, personale (`personal_pos`, locale), uso (`use_count`,
  locale). `personal_pos` non entra nel vault. `BASIS: measured`.

## Definition of Done

Fase 1, merge condiviso (nessun cambiamento visibile):
- [ ] R1 La stessa cartella `tests/fixtures/sync_vectors/` è eseguita da `tests/core/test_sync_vectors.py`
  (contro `merge_states`) e da `SyncMergeVectorTest.kt` (contro il port Kotlin); entrambi verdi. Esempio: dato
  locale `{uuid A, updated_at 10:00}` e remoto `{uuid A, updated_at 10:00, name diverso}`, quando si unisce,
  allora vince il locale (pareggio al locale).
- [ ] R2 Un telefono già installato con voci in `pending.json` aggiorna l'app e, al primo avvio, vede le stesse
  voci segnate "Da inviare"; al sync arrivano al PC una sola volta.
- [ ] R3 Un telefono senza modifiche locali non fa PUT al sync (nessun commit vuoto nel repo).
- [ ] R4 Il telefono non invia mai un vault in cui un'entità del remoto manca senza una tombstone che la copra:
  il sync si ferma con errore invece di scrivere.

Fase 2, lingua:
- [ ] R5 In Impostazioni l'utente sceglie Italiano o English; l'interfaccia cambia subito e la scelta resta dopo
  il riavvio. Senza scelta: italiano se la lingua di sistema è italiano, altrimenti inglese.
- [ ] R6 Un test JVM fallisce se `values/strings.xml` e `values-en/strings.xml` non hanno le stesse chiavi, gli
  stessi segnaposto e le stesse quantità dei plurali.

Fase 3, modifica ed eliminazione voci:
- [ ] R7 Dalla card l'utente modifica una voce; dopo il sync il PC (vero `SyncEngine`) mostra il contenuto nuovo
  con lo stesso uuid e `created_at` invariato.
- [ ] R8 L'utente elimina una voce: sparisce subito, compare "Eliminata · Annulla" per 5 s; Annulla la
  ripristina senza scritture; scaduti i 5 s la voce è eliminata e dopo il sync il PC non la ha più e conserva
  la tombstone.
- [ ] R9 Una modifica fatta sul telefono offline e una cancellazione dello stesso uuid fatta dopo sul PC: vince
  la cancellazione su entrambi i lati; al contrario (cancellazione prima, modifica dopo) vince la modifica.

Fase 4, sezioni:
- [ ] R10 L'utente crea, rinomina ed elimina sezioni; un nome già usato (confronto case-insensitive) è
  rifiutato con messaggio; la sezione predefinita non si elimina.
- [ ] R11 Eliminata una sezione sul telefono, le sue voci si vedono in Generale sul telefono e, dopo il sync, sul
  PC.
- [ ] R12 Una sezione creata sul telefono offline con lo stesso nome di una già sul remoto non produce due
  sezioni omonime: dopo il sync ne resta una sola sul vault e sul PC, con dentro le voci di entrambe.

Fase 5, ordinamento e riordino locali:
- [ ] R13 L'utente sceglie l'ordinamento A-Z (predefinito, come oggi), Z-A, più recenti, meno recenti,
  personale; la scelta resta dopo il riavvio.
- [ ] R14 In ordinamento personale l'utente sposta una voce (Sposta su/giù e trascinamento); l'ordine resta
  dopo il riavvio e `working.json` non cambia (nessun sync, nessun effetto sul PC).

Fase 6, import/export:
- [ ] R15 Un file esportato dal PC si importa sul telefono: stesse voci, sezioni create per nome se mancano;
  un file non valido dà un messaggio e non scrive nulla.
- [ ] R16 Un file esportato dal telefono è accettato da `parse_import` del PC con le stesse voci.
- [ ] R17 Le regole di parsing/normalizzazione sono fissate da vector condivisi in `tests/fixtures/library_io/`,
  eseguiti da pytest e da gradle.

SIGNAL: commit su `vault.json` nel repo di sync con messaggio `sync: <N> changes from Android`, letto con
`gh api "repos/<owner>/<repo>/commits?path=vault.json&per_page=10" --jq '.[].commit.message'`, più il PC che
dopo il suo sync mostra la modifica | atteso almeno un commit "from Android" con modifica o eliminazione e
nessuna voce cancellata ricomparsa sul PC | entro la prima settimana d'uso dopo l'installazione dell'APK. È un
client personale senza telemetria: il segnale è il repo di sync stesso, nessun task di strumentazione oltre al
messaggio di commit (T008).

## Assunzioni

- Il PC installato è la versione corrente (`merge_states` con pulizia a 90 gg); un PC precedente al LWW non è
  supportato. Da confermare solo se esistono PC vecchi in uso.
- Il formato `vault.json` resta `format_version: 1` senza campi nuovi: niente bump, così un telefono con l'app
  vecchia (solo aggiunta) continua a funzionare sullo stesso repo. `BASIS: measured` sul codice vecchio:
  `mergePending` preserva tutto il resto del file.
- Il riordino delle sezioni NON si offre sul telefono: il PC non lo ha (measured), la parità non lo chiede, e
  `position` resta sincronizzata come oggi (nuova sezione = max+1, come il PC). Se un giorno lo si aggiunge su
  entrambi, segue il sync del campo esistente, non uno stato locale.
- Ordinamento "per uso" del PC escluso: l'utente ha chiesto nome/data, e l'uso sul telefono è un altro dato
  (copie, non esecuzioni).
- Annulla dell'eliminazione: la cancellazione è scritta solo allo scadere dei 5 s o quando l'app va in
  background (`onStop`, come il `flush` del PC alla chiusura). Se il processo muore nei 5 s la voce resta: si
  perde una cancellazione, mai una voce.
- Lingua di default per chi aggiorna: segue il sistema (it se il telefono è in italiano). Chi ha il telefono in
  inglese vedrà l'app in inglese dopo l'aggiornamento.
- Su modifica, `updated_at = max(adesso, updated_at precedente + 1 ms)`: con l'orologio del telefono indietro
  rispetto al PC una modifica appena fatta perderebbe in silenzio contro la versione che sta modificando. È
  una regola di scrittura del telefono, non del merge, quindi i vector restano identici al PC.

## Invarianti

- I1 Il vault scritto dal telefono per una voce creata passa dal vero sync del PC con ogni campo | fissato da:
  `tests/core/test_android_contract.py::test_pc_sync_imports_entry_created_on_phone_with_every_field` +
  `DesktopContractTest.kt` (golden nuovo `vault_phone_sync.json` in T007, il vecchio resta per la migrazione)
- I2 Campi sconosciuti di entità e radice del vault sopravvivono a un sync del telefono | fissato da:
  `VaultCodecTest::mergePending_appendsNewEntryAndPreservesUnknownFields` + vector `unknown_fields` (T001)
- I3 `tombstone_wins` a pareggio conserva l'entità | fissato da: `VaultCodecTest::parseLibrary_equalTombstoneKeepsEntry`
  + vector `tombstone_tie` (T001)
- I4 Un telefono con l'app vecchia (solo aggiunta) legge e scrive un vault prodotto dall'app nuova | fissato da:
  T007, `parseLibrary` + `mergePending` sul golden nuovo
- I5 Comportamento del sync oggi coperto (repo senza file, CONFLICT, vault remoto rotto non cancella la copia
  locale, voce creata durante il sync resta in coda) | fissato da: i 24 test di
  `android/app/src/test/.../sync/VaultRepositoryTest.kt`, che restano verdi in T006 (adattati solo nei nomi dei
  file locali)
- I6 Ordinamento predefinito A-Z e ricerca/filtro invariati | fissato da: `LibraryFilterTest.kt`
- I7 `personal_pos` del PC e l'ordine personale del telefono non entrano mai nel vault | fissato da:
  `tests/db/test_sync_repository.py` (export) + test T030 (riordino non cambia `working.json`)
- I8 La sezione predefinita non si elimina | fissato da: test T022

## Disambiguazione

Approcci per lo stato locale del telefono (fase 1, architetturale):
- Opzione A: documento di lavoro. `vault.json` resta la copia dell'ultimo remoto ("base"), `working.json` è il
  vault con le modifiche locali già applicate. Sync = `mergeStates(working, remote)`, PUT, base = risultato,
  working = `mergeStates(working corrente, risultato)` per non perdere ciò che è cambiato durante la rete.
  "Da inviare" = differenza fra working e base.
- Opzione B: coda di operazioni (`ops.json`: crea/modifica/elimina), riapplicata sul remoto a ogni sync.
- Opzione C: database Room locale come sul PC, con `plan_remote_changes` portato.

Implicazioni: A riusa `merge_states` così com'è (i vector la verificano tutta) e lo stato del telefono ha la
stessa forma del file remoto; B richiede una semantica di replay che il PC non ha, quindi regole nuove da
inventare e da testare fuori dai vector; C porta anche `plan_remote_changes`, i conflitti di nome e un
dipendenza nuova (Room) per un documento che sta in memoria.
Raccomandata: **A**. Dalla scelta discende che `plan_remote_changes` non si porta.

Riordino a trascinamento (fase 5, implementativa, scelta dichiarata): Sposta su/giù nel menu della card è
obbligatorio comunque (WCAG 2.2 2.5.7 chiede un'alternativa al trascinamento, e corrisponde ad Alt+↑/↓ del PC);
il trascinamento sopra si fa con la libreria `sh.calvin.reorderable` se compatibile col BOM Compose
2026.06 (UNVERIFIED: versione e compatibilità da verificare via context7/Maven in T033 prima di scrivere
codice), altrimenti a mano con `detectDragGesturesAfterLongPress`. Vedi Q1.

## Complessità introdotta

- `core/SyncMerge.kt` (port di `merge_states`) → R1, R4 | più semplice scartata: restare in sola aggiunta,
  perché modifica/elimina senza LWW sovrascrive o resuscita voci del PC
- `working.json` accanto a `vault.json` → R2, R7, R8 | scartata: modificare `vault.json` in place, perché senza
  base non si sa cosa è "Da inviare" e se fare PUT (R3)
- `order.json` locale (uuid → posizione) → R14 | scartata: campo nel vault, vietato dall'utente
- `values-en/strings.xml` + preferenza lingua senza AppCompat → R5 | scartata: AppCompat +
  `AppCompatActivity` (dipendenza nuova e cambio della classe base solo per il selettore)
- Possibile dipendenza `sh.calvin.reorderable` → R14 (trascinamento) | scartata: drag scritto a mano, più
  codice fragile da mantenere; da confermare in T033
- `SettingsViewModel` estratto da `LibraryViewModel` → serve a restare sotto 300 righe con le fasi 3-6 |
  scartata: un solo ViewModel, che supererebbe il limite già in fase 3

## Operazioni

- nessuna, perché è codice di un'app installata a mano o con Obtainium: la migrazione dello stato locale gira
  da sola al primo avvio (T004), il rilascio segue il flusso esistente (tag `vX.Y.Z` → `release.yml`), fuori
  scope di questo piano.

## Fasi (ordine rivisto)

| Fase | Contenuto | Dipende da | Stima |
|---|---|---|---|
| F1 | Port `merge_states` + vector condivisi + stato locale base/working + migrazione | - | 2-2,5 g |
| F2 | Lingua it/en con gate di parità | - | 1-1,5 g |
| F3 | Modifica ed eliminazione voci con Annulla | F1 | 1,5-2 g |
| F4 | Sezioni crea/rinomina/elimina + adozione omonime | F1 (F3 per il ViewModel estratto) | 2-2,5 g |
| F5 | Ordinamento e riordino locali | - (usa F3 per il menu della card) | 1,5-2 g |
| F6 | Import/export JSON | F4 (crea sezioni per nome) | 1,5-2 g |

Totale 9,5-12,5 g + buffer 20% (codice esistente, sync con dati reali) = **11,5-15 giorni**.

Riordino rispetto alla proposta: la lingua passa da ultima a seconda. Non è una dipendenza tecnica ma di costo:
con la lingua per ultima, tutte le stringhe nuove di F3-F6 si traducono in blocco alla fine; con il gate di
parità acceso in F2, ogni fase successiva nasce bilingue e il gate la ferma se manca una traduzione. Import
dopo sezioni è invece una dipendenza reale (import crea sezioni mancanti per nome). Ogni fase lascia l'app
usabile e rilasciabile da sola.

## Rischi e mitigazioni

- Il telefono ora riscrive l'intero vault: un difetto del port cancella voci del PC per tutti i dispositivi →
  vector condivisi (R1), guardia "nessuna perdita senza tombstone" prima del PUT (R4, T006), golden passati dal
  vero `SyncEngine` (T007, T017, T025).
- Conflitti telefono/PC sulla stessa voce: LWW perde in silenzio la modifica più vecchia, come fra due PC oggi
  → accettato e documentato nel README; mitigazione sull'orologio indietro con la regola `+1 ms` (Assunzioni).
- Dispositivo offline oltre 90 giorni resuscita voci cancellate (limite già noto del PC) → documentato; il
  telefono non lo peggiora perché usa la stessa pulizia.
- Compatibilità del formato: telefono vecchio (solo aggiunta) e nuovo sullo stesso repo → nessun campo nuovo,
  `format_version` invariato, I4.
- Migrazione stato locale: voci in `pending.json` perse o duplicate → migrazione idempotente (si riapplica
  `mergePending`, che salta gli uuid noti), `pending.json` cancellato solo dopo il primo PUT riuscito, così
  anche un ritorno all'APK precedente non perde voci (T004).
- Voci spostate in Generale: il PC non aggiorna `updated_at`, il telefono neanche (stessa scelta) → lo
  spostamento si ricava in lettura dalla tombstone di sezione su entrambi i lati; R11 verificato dal golden.
- Sezioni omonime create offline (equivalente di B1 del PC) → adozione dell'uuid remoto prima del merge (T024).
- Testi: `AndroidUiTexts` legge dall'`Application`, che non segue il locale dell'Activity → `UiTexts` riceve il
  contesto localizzato (T012); verificato su emulatore. UNVERIFIED: comportamento di `createConfigurationContext`
  con Compose `stringResource`, va provato in T012 prima del resto della fase.

## Decisioni dell'utente (2026-12-08)

- Q1 Trascinamento: libreria `sh.calvin.reorderable` più Sposta su/giù, come il desktop (trascinamento e
  Alt+↑/↓). T033 ne verifica compatibilità e licenza prima di adottarla; se fallisce, ripiego a mano con
  `detectDragGesturesAfterLongPress`.
- Q2 Lingua: al primo avvio dopo l'aggiornamento l'app segue la lingua di sistema, poi si cambia dalle
  impostazioni.
- Piano approvato: si parte da F1.

## Fuori scope

- Esecuzione dei comandi (esclusa dall'utente).
- Riordino delle sezioni (il PC non lo ha).
- Ordinamento per uso.
- Risoluzione interattiva dei conflitti (resta LWW come sul PC).
- Bump di versione, CHANGELOG e release: seguono il flusso esistente dopo il merge.
- Port di `plan_remote_changes` (non serve con l'opzione A).

## File impattati

| File | Tipo | Scopo |
|---|---|---|
| `tests/fixtures/sync_vectors/*.json` | nuovo | vector condivisi del merge |
| `tests/core/test_sync_vectors.py` | nuovo | runner Python dei vector |
| `android/.../core/SyncMerge.kt` | nuovo | port di `merge_states` su `JSONObject` |
| `android/.../core/VaultEdits.kt` | nuovo | modifiche pure al documento: voce, tombstone, sezioni, differenza base/working |
| `android/.../core/VaultCodec.kt` | modifica | commento di testa; `mergePending` resta per la migrazione |
| `android/.../sync/FileStore.kt` | modifica | `working.json`, `order.json`, migrazione |
| `android/.../sync/VaultRepository.kt` | modifica | sync con merge, operazioni di modifica |
| `android/.../ui/LibraryViewModel.kt` | modifica | modifica/elimina, sezioni, ordinamento, import |
| `android/.../ui/SettingsViewModel.kt` | nuovo | form impostazioni e lingua, estratti |
| `android/.../ui/EntryCard.kt`, `EntryEditorScreen.kt`, `LibraryScreen.kt`, `SettingsScreen.kt` | modifica | azioni e schermate |
| `android/.../ui/SectionsScreen.kt` | nuovo | gestione sezioni |
| `android/.../core/LibraryFilter.kt`, `core/LocalOrder.kt`, `core/Reordering.kt` | modifica/nuovo | ordinamento e riordino |
| `android/.../core/LibraryIo.kt` | nuovo | import/export |
| `android/.../settings/UiPrefs.kt` | nuovo | lingua, ordinamento (SharedPreferences `ui`) |
| `android/.../MainActivity.kt` | modifica | contesto localizzato, navigazione, SAF |
| `android/app/src/main/res/values{,-en}/strings.xml` | modifica/nuovo | testi |
| `tests/fixtures/android/*.json`, `tests/core/test_android_contract.py`, `DesktopContractTest.kt` | modifica | golden nuovi |
| `tests/fixtures/library_io/*.json`, `tests/core/test_library_io_vectors.py` | nuovo | vector import/export |
| `android/README.md`, `CLAUDE.md` | modifica | riga "Il telefono aggiunge solo voci in coda", sezione "Cosa fa" |

## Criteri di verifica

- `uv run pytest -q > run.log 2>&1; grep -E "^FAILED|^ERROR| passed| failed" run.log`: verde.
- `cd android && ./gradlew testDebugUnitTest lintDebug > g.log 2>&1; grep -E "BUILD (SUCCESSFUL|FAILED)" g.log`.
- `cd android && ./gradlew connectedDebugAndroidTest` su AVD `presenze-e2e`.
- Prova a due dispositivi senza GitHub: `scripts/e2e_android.py serve` + emulatore + `pc --db /tmp/pc.db`,
  sequenza in T039.
- `wc -l` dei file Kotlin toccati sotto 300; funzioni sotto 30 righe di codice.

Handoff: `tdd-guide` per F1, F3, F4, F6 (logica pura e repository test-first, delegabile a Codex per task di
2-4 ID); `fullstack-developer` per le schermate Compose di F2-F6.
