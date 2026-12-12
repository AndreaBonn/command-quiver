# 004 Android favorites: plan

Branch: `feat/android-favorites`. Spec madre: `specs/003-android-parity` (ordinamento e riordino locali, R13-R14,
invarianti I6-I7): i comportamenti di quella spec che questa feature tocca sono riscritti sotto come requisiti
`invariato`, ciascuno col test che lo fissa.

## Obiettivo

Sul telefono l'utente marca le voci con una stella e le ritrova in un filtro virtuale «Preferiti», primo fra i
chip; in ogni lista i preferiti stanno in testa. I preferiti sono solo locali (`favorites.json`): non entrano nel
vault, nel sync, nell'export né nel desktop, e i test di contratto col PC non cambiano.

## Research: stato attuale (verificato nel codice)

- Filtro e ordine: `core/LibraryFilter.apply(library, query, sectionUuid, sort, positions)` filtra per sezione
  (null = tutte, sezione sconosciuta = predefinita) e query, poi ordina con `LocalOrder.sort`. `BASIS: measured`.
- La selezione è `LibraryUiState.sectionUuid: String?` (null = «Tutte»), letta in 9 punti del main
  (`LibraryParts.kt:117,124`, `LibraryList.kt:50,53,117`, `LibraryEmpty.kt:37-45`, `LibraryScreen.kt:82`,
  `LibraryReload.kt:16-19`, `MainActivity.kt:159,176`) e in 5 righe di `LibraryViewModelTest.kt:293-313`.
  `BASIS: measured` (grep).
- Riordino: `OrderViewModel.moveEntry(visible, uuid, up)` e `moveEntryTo(visible, uuid, targetIndex)` lavorano
  sulla lista che il chiamante passa; `Reordering.moveStep` restituisce null al bordo di `visible`. Quindi
  passare solo gli uuid del gruppo rende lo spostamento oltre il confine un no-op senza toccare
  `Reordering`/`OrderViewModel`. `BASIS: measured` (`core/Reordering.kt`, `ui/OrderViewModel.kt`).
- Trascinamento: `LibraryList.ReorderableEntries` tiene `dragged` con `remember(visible)` e lo riordina nella
  lambda di `rememberReorderableLazyListState` (`sh.calvin.reorderable` 3.1.0); al rilascio
  `onDragTo(visibleUuids, uuid, target)`. Se il rilascio non salva niente, `visible` non cambia e `dragged`
  resta nell'ordine trascinato: un divieto applicato solo al rilascio lascerebbe a schermo un ordine falso.
  `BASIS: measured` (lettura del codice; il comportamento della libreria quando la lambda non sposta niente è
  `BASIS: inferred`, verificato in T015).
- Riordino abilitato solo in `SortMode.PERSONAL`, a query vuota, fuori dagli esempi (`LibraryList.kt:76`):
  durante una ricerca il riordino non esiste già oggi. `BASIS: measured`.
- Voce nuova: `LibraryViewModel.addEntry` scrive, mette `pinnedUuid`, poi `reload()` e sync; `pinnedFirst` la
  porta in cima tranne in ordine personale. L'editor riceve `EditorStart(sectionUuid = state.sectionUuid)` e con
  null usa la sezione predefinita (`EntryEditorScreen.kt:79`). `BASIS: measured`.
- Persistenza locale di modello: `FileStore.readOrder/writeOrder` (`order.json`, scrittura atomica sotto il lock
  della cartella, file illeggibile = vuoto). `OrderViewModel` scrive sempre l'ultimo stato sotto `Mutex`.
  `allowBackup="false"` nel manifest. `BASIS: measured`.
- Dimensioni: `EntryCard.kt` 244, `MainActivity.kt` 242, `LibraryViewModel.kt` 217 righe (classe vicina al
  limite di 200, già corretta una volta in 003 B16), `LibraryParts.kt` 157, `LibraryList.kt` 135. `BASIS: measured`
  (`wc -l`).
- Su Android «Alt-move» non esiste come tasto (grep `Alt` vuoto): l'equivalente di Alt+↑/↓ del PC sono i
  pulsanti «Sposta su/giù» della card (`onMove`). `BASIS: measured`.
- Nessun gate Kotlin automatico sui limiti dimensionali: si verificano a mano in chiusura (come 003 B16).
  `BASIS: measured` (nessun detekt/ktlint in `app/build.gradle.kts`).

## Definition of Done

Fase 1, stella:
- [ ] R1 Ogni card ha una stella con area di tocco >= 48 dp; il tocco la riempie o la svuota e non copia la voce.
  Esempio: data la voce «git log» non preferita, quando l'utente tocca la stella, allora la stella è piena, la
  descrizione accessibile diventa «Togli git log dai preferiti» e gli appunti non cambiano.
- [ ] R2 Le stelle restano dopo il riavvio dell'app; `working.json` e `vault.json` restano identici byte per byte
  dopo qualsiasi tocco sulla stella. Esempio: stellate 2 voci, app chiusa e riaperta, le stesse 2 sono piene.
- [ ] R3 `favorites.json` illeggibile o assente = nessun preferito, senza errore a schermo; uuid di voci che non
  esistono più sono ignorati nei conteggi e nelle liste.

Fase 2, chip e avvio:
- [ ] R4 Il primo chip è «Preferiti» con icona a stella e il numero dei preferiti presenti, prima di «Tutte»; non
  compare in Sezioni, non si rinomina né si elimina. Selezionato, mostra solo le voci con la stella.
- [ ] R5 All'avvio, con almeno un preferito fra le voci presenti l'app apre su Preferiti; con zero apre su
  «Tutte». La scelta avviene una volta per processo: un sync o un reload successivo non cambia la selezione.
  Esempio: 1 preferito su 20 voci, avvio a freddo, il chip selezionato è Preferiti e la lista ha 1 voce.
- [ ] R6 Tolta l'ultima stella mentre si guarda Preferiti, la selezione resta su Preferiti con uno stato vuoto
  («Nessun preferito», azione «Mostra tutte»). Ogni stella tolta in Preferiti mostra «Tolta dai preferiti ·
  Annulla»; Annulla rimette la stella.
- [ ] R7 «+ Nuova» con Preferiti selezionato apre l'editor sulla sezione predefinita; la voce salvata è già
  stellata e compare subito nella lista Preferiti. Se l'utente cambia sezione nell'editor, la voce va lì ed è
  comunque stellata.

Fase 3, preferiti in testa e riordino:
- [ ] R8 In «Tutte» e in ogni sezione i preferiti vengono prima, poi le altre; ciascun gruppo è ordinato con
  l'ordinamento scelto. Esempio: in A-Z con «zsh» preferita e «awk», «bash» no, l'ordine è zsh, awk, bash.
- [ ] R9 In ordine personale Sposta su/giù e trascinamento agiscono solo dentro il gruppo della voce: sull'ultimo
  preferito «Sposta giù» è disattivato, sulla prima non preferita «Sposta su» è disattivato, e un trascinamento
  oltre il confine non sposta la riga né scrive `order.json`.

Fase 4, ricerca in Preferiti:
- [ ] R10 Con Preferiti selezionato una ricerca mostra due liste con intestazione: «Preferiti» con i risultati
  fra i preferiti, poi «Altre voci» con i risultati fra tutte le altre, senza doppioni; un gruppo senza
  risultati non mostra l'intestazione; nessun risultato in entrambi = stato «nessun risultato» esistente.

Invariati (da specs/003-android-parity):
- [ ] R11 (invariato, da specs/003 R13) Ordinamenti A-Z predefinito, Z-A, recenti, meno recenti, personale,
  con la scelta che resta dopo il riavvio | fissato da: `AT/core/LocalOrderTest.kt`, `AT/ui/OrderViewModelTest.kt`.
- [ ] R12 (invariato, da specs/003 R14) L'ordine personale resta locale: `working.json` non cambia | fissato da:
  `AT/ui/OrderViewModelTest.kt`, `AI/OrderPersistenceTest.kt`.
- [ ] R13 (invariato, da specs/003 I6) Ricerca e filtro in una sezione vera e in «Tutte» trovano le stesse voci
  di oggi (cambia solo l'ordine, R8) | fissato da: `AT/core/LibraryFilterTest.kt`, che non si modifica.

SIGNAL: n/a, perché è una funzione solo locale di un'app personale senza telemetria: non passa dal sync né dal
repo, quindi non lascia tracce osservabili fuori dal telefono. La prova è la verifica su emulatore (T019).

## Assunzioni

- `favorites.json` sta in `filesDir/vault/` accanto a `order.json`, letto e scritto da `FileStore` sotto lo stesso
  lock. Formato: array JSON di uuid ordinato (diff stabile). Perso con la reinstallazione (accettato).
- La stella non si mostra sulle voci di esempio e il chip Preferiti non compare in modalità esempi: gli esempi
  vivono in memoria, una stella lì scriverebbe uuid destinati a restare orfani.
- La stella si attiva solo dopo che `favorites.json` è stato letto (in pratica pochi ms): così un tocco
  anticipato non viene sovrascritto dal file letto dopo. Alternativa di `OrderViewModel` (fondere lo stato
  letto con quello anticipato) scartata: con un insieme una stella tolta prima della lettura non si rappresenta.
- Il chip Preferiti c'è anche con zero preferiti, attenuato come le sezioni vuote: nasconderlo renderebbe la
  funzione invisibile a chi non ha ancora stellato niente. Rivedibile.
- Nelle liste senza ricerca non c'è intestazione né separatore fra i due gruppi: il confine si legge dalle stelle
  piene. Rivedibile se in verifica (T019) il confine non si capisce.
- La voce appena creata (`pinnedUuid`) sale in cima al proprio gruppo, non sopra i preferiti.
- Pulizia degli orfani: una volta per processo, al momento della scelta iniziale (R5), solo se il caricamento è
  riuscito (`loadError == null`) e non si vedono gli esempi. Mai su una libreria vuota per errore. Una voce in
  finestra di Annulla non è orfana: la pulizia usa la libreria del repository, non quella filtrata dalla UI.
- Nell'editor non c'è una stella: la voce creata da Preferiti viene stellata al salvataggio (R7). Se servisse
  vederla nell'editor è un'aggiunta successiva.
- Stima: 5-6,5 giorni (4,5-5,5 g di lavoro + 20% di buffer su codice esistente e test strumentali). Nessun
  `docs/stima.json`: è un piano di spec, non un preventivo.

## Invarianti

- I1 Il vault e il contratto col PC non cambiano | fissato da: `AT/core/DesktopContractTest.kt`,
  `AT/core/SyncMergeVectorTest.kt`, `tests/core/test_android_contract.py`, che non si modificano; in chiusura
  `git diff --stat main -- tests/ command_quiver/ android/app/src/test/kotlin/com/github/commandquiver/android/core/DesktopContractTest.kt android/app/src/test/kotlin/com/github/commandquiver/android/core/SyncMergeVectorTest.kt` è vuoto (T018)
- I2 Un tocco sulla stella non scrive `working.json` né `vault.json` | fissato da: T001 (test FileStore) e T006
  (test strumentale con confronto dei byte)
- I3 L'export non contiene i preferiti | fissato da: `AT/core/LibraryIoExportTest.kt` (invariato: l'export legge
  solo `Library`, che non ha il campo)
- I4 Firma e risultati di `LibraryFilter.apply` | fissato da: `AT/core/LibraryFilterTest.kt` (invariato; il
  raggruppamento nuovo si costruisce sopra `apply`, non lo sostituisce)
- I5 Riordino puro e persistenza dell'ordine | fissato da: `AT/core/ReorderingTest.kt`, `AT/core/MoveStepTest.kt`,
  `AT/ui/OrderViewModelTest.kt` (nessuna modifica a `Reordering`/`OrderViewModel`)
- I6 Una sezione eliminata non resta come filtro: la selezione torna a «Tutte» | fissato da:
  `AT/ui/LibraryViewModelTest.kt:293-313`, adattato solo nei nomi in T007
- I7 Annulla di un'eliminazione rimette la voce con la sua stella | fissato da: test nuovo in T010 (prima che
  T010 tocchi la pulizia degli orfani)

## Disambiguazione

Dove vive lo stato dei preferiti (scelta strutturale):
- Opzione A: `FavoritesViewModel` separato, sul modello di `OrderViewModel`.
- Opzione B: dentro `LibraryViewModel`, accanto alla selezione.
- Opzione C: dentro `VaultRepository`, letto con lo `Snapshot` del reload.

Implicazioni: A replica un precedente già testato (stato locale, `Mutex` sulle scritture, factory), lascia
`LibraryViewModel` sotto il limite di 200 righe per classe, ma la scelta iniziale (R5) e la voce creata da
Preferiti (R7) richiedono un raccordo fra due ViewModel in `MainActivity`. B evita il raccordo ma porta la classe
oltre 200 righe (oggi vicina) e mescola stato locale e stato sincronizzato. C mette un dato che non si sincronizza
nel componente del sync, contro la regola che tiene `order.json` fuori da lì.
Raccomandata: **A**. Il raccordo si limita a due punti: `applyStartSelection(favorites)` una volta e la
callback `onCreated(uuid)` di `addEntry`.

Selezione (decisione dell'utente 5, forma dichiarata): `sealed interface LibrarySelection { All; Favorites;
Section(uuid) }` in `core/`, al posto di `sectionUuid: String?`. `EditorStart.sectionUuid` resta `String?`
perché lì null significa davvero «sezione predefinita».

Decisioni risolte sui punti lasciati aperti:
- Punto 2, ultima stella tolta in Preferiti: **si resta su Preferiti con lo stato vuoto**. Un salto automatico a
  «Tutte» cambierebbe la lista sotto il dito subito dopo un tocco, e toglierebbe all'utente il posto dove
  Annulla ha senso; lo stato vuoto spiega cosa è successo e offre «Mostra tutte» con un tocco. Siccome in
  Preferiti una stella tolta fa sparire la card, ogni rimozione lì ha lo snackbar con Annulla (R6): il tocco
  sbagliato sulla stella non costa una voce da ritrovare.
- Punto 4, «Tutte»: **sì, preferiti in testa anche in Tutte**. Stessa regola in ogni lista; un'eccezione proprio
  nella lista più lunga sarebbe quella dove la regola serve di più e dove l'utente se ne accorgerebbe meno.

## Complessità introdotta

- `core/LibrarySelection.kt` (tipo sigillato) → R4, R5, R7 | più semplice scartata: un valore speciale in
  `sectionUuid` (es. `"__favorites__"`), perché finirebbe nell'editor come uuid di sezione e la scelta dell'utente
  lo esclude
- `core/LibraryView.kt` con `EntryGroups` (raggruppamento puro preferiti/altre) → R8, R10 | scartata: dividere la
  lista dentro il composable, non testabile su JVM
- `core/GroupMove.kt` (indici del riordino dentro il gruppo) → R9 | scartata: modificare `Reordering`, che è il
  port di `ordering.py` del PC e ha i suoi test
- `core/Favorites.kt` (presenti, scelta iniziale) → R3, R5 | nessuna alternativa più semplice: è la logica pura
  estratta dal ViewModel
- `ui/FavoritesViewModel.kt` → R1, R2 (Opzione A) | scartata: Opzione B (limite della classe)
- `favorites.json` → R2 | scartata: campo nel vault, vietato dall'utente
- `ic_star.xml`, `ic_star_border.xml` (vector drawable) → R1, R4 | scartata: `material-icons-extended`,
  dipendenza da qualche MB per due icone; il progetto usa già drawable propri
- Nessuna dipendenza nuova.

## Operazioni

- nessuna, perché è codice dell'app installata con l'APK: il file nuovo nasce al primo tocco sulla stella, non c'è
  migrazione né configurazione di deploy; il rilascio segue il flusso esistente (tag `vX.Y.Z` → `release.yml`).

## Fasi

| Fase | Contenuto | Dipende da | Stima |
|---|---|---|---|
| F1 | Stella sulla card e `favorites.json` (nessun cambio di filtro o ordine) | - | 1-1,25 g |
| F2 | Selezione tipizzata, chip Preferiti, avvio su Preferiti, voce nuova stellata, Annulla | F1 | 1,5-2 g |
| F3 | Preferiti in testa in ogni lista, riordino dentro il gruppo | F2 | 1-1,25 g |
| F4 | Ricerca in Preferiti a due liste | F3 | 0,5-0,75 g |
| F5 | Limiti dimensionali, verifica su emulatore, documentazione | F4 | 0,5 g |

Totale 4,5-5,75 g + buffer 15-20% (test strumentali Compose, comportamento della libreria di trascinamento) =
**5-6,5 giorni**. Ogni fase lascia l'app usabile e rilasciabile: dopo F1 le stelle si salvano e si vedono; dopo
F2 il filtro Preferiti funziona (la ricerca lì cerca solo fra i preferiti); dopo F3 l'ordine è quello finale;
F4 aggiunge le due liste in ricerca.

## Rischi e mitigazioni

- Poiché `sh.calvin.reorderable` sposta la riga a schermo nella lambda di `onMove` (causa), un divieto applicato
  solo al rilascio lascerebbe la riga oltre il confine mentre il dato non cambia (rischio): l'utente vedrebbe un
  ordine falso fino al reload, R9 non verificabile (effetto, +0,5 g). → Il divieto sta nella lambda (non si
  sposta `dragged` se `from` e `to` sono in gruppi diversi); in più al rilascio no-op si riallinea `dragged` a
  `visible`. Comportamento della libreria con lambda che non sposta: UNVERIFIED, si verifica con context7 e test
  strumentale come primo passo di T015.
- Poiché la voce nuova viene stellata da un altro ViewModel (causa), il reload che segue il salvataggio potrebbe
  pubblicare la lista Preferiti prima della stella (rischio): la voce appena creata non comparirebbe in Preferiti
  (effetto, R7 rosso). → `onCreated(uuid)` è chiamata subito dopo `repository.addEntry` e prima di `reload()`;
  `FavoritesViewModel.add` aggiorna lo `StateFlow` in modo sincrono e scrive il file dopo. Test d'ordine in T011.
- Poiché la scelta iniziale dipende da due letture asincrone (libreria e preferiti) (causa), la lista potrebbe
  mostrare «Tutte» per un frame e poi saltare a Preferiti (rischio), un salto visibile a ogni avvio (effetto). →
  La lista resta sulla barra di caricamento finché anche i preferiti non sono letti (T010).
- Poiché la pulizia degli orfani cancella dati locali senza copia (causa), una libreria vuota per errore o una voce
  nascosta dall'Annulla verrebbe scambiata per orfana (rischio), con stelle perse senza modo di recuperarle
  (effetto). → Pulizia solo a caricamento riuscito, fuori dagli esempi, sulla libreria del repository (I7, T010).
- Poiché `LibraryViewModel` è a ridosso del limite di 200 righe per classe ed `EntryCard.kt`/`MainActivity.kt`
  sono sopra 240 righe (causa), le fasi 2-4 potrebbero sforare (rischio), con un'estrazione non pianificata a fine
  lavoro (effetto, +0,5 g). → Stato dei preferiti fuori da `LibraryViewModel` (Opzione A), lista con intestazioni
  in un file nuovo, conteggio in T018 con estrazione se serve.
- Selezione cambiata di tipo in 9 punti (causa): un punto dimenticato non compila, quindi il rischio è basso; il
  rischio vero è un cambio di comportamento infilato nel refactor (effetto: regressione sui chip). → T007 è un
  refactor puro, con la suite intera verde e lo stesso numero di test prima e dopo.

## Fuori scope

- Sync dei preferiti, campo nel vault, preferiti sul desktop: esclusi dall'utente.
- Stella nell'editor e preferiti nell'export/import.
- Sezione «Preferiti» reale, rinominabile o riordinabile.
- Backup dei preferiti (`allowBackup=false` resta).
- Intestazioni dei gruppi fuori dalla ricerca in Preferiti.

## File impattati

Path Kotlin: `A/` = `android/app/src/main/kotlin/com/github/commandquiver/android/`, `AT/` = `.../src/test/...`,
`AI/` = `.../src/androidTest/...`.

| File | Tipo | Scopo |
|---|---|---|
| `A/sync/FileStore.kt` | modifica | `readFavorites`/`writeFavorites`, costante `FAVORITES_FILE` |
| `A/core/Favorites.kt` | nuovo | voci presenti, scelta iniziale |
| `A/core/LibrarySelection.kt` | nuovo | `All` / `Favorites` / `Section(uuid)` |
| `A/core/LibraryView.kt` | nuovo | `EntryGroups`: filtro per selezione, gruppi preferiti/altre, intestazioni |
| `A/core/GroupMove.kt` | nuovo | limiti e indici del riordino dentro il gruppo |
| `A/ui/FavoritesViewModel.kt` | nuovo | stato e scritture dei preferiti |
| `A/ui/LibraryState.kt`, `A/ui/LibraryReload.kt` | modifica | `selection` al posto di `sectionUuid` |
| `A/ui/LibraryViewModel.kt` | modifica | `setSelection`, `applyStartSelection`, `addEntry(onCreated)` |
| `A/ui/LibraryParts.kt` | modifica | chip Preferiti |
| `A/ui/LibraryList.kt` | modifica | gruppi, riordino per gruppo |
| `A/ui/FavoritesSearchList.kt` | nuovo | ricerca in Preferiti a due liste con intestazioni |
| `A/ui/LibraryEmpty.kt` | modifica | stato vuoto di Preferiti |
| `A/ui/LibraryScreen.kt` | modifica | `LibraryActions.onToggleFavorite`, snackbar Annulla stella |
| `A/ui/EntryCard.kt` | modifica | stella 48 dp |
| `A/MainActivity.kt` | modifica | `FavoritesViewModel`, scelta iniziale, voce nuova stellata |
| `android/app/src/main/res/drawable/ic_star.xml`, `ic_star_border.xml` | nuovo | icone |
| `android/app/src/main/res/values{,-en}/strings.xml` | modifica | testi |
| `AT/sync/FileStoreTest.kt`, `AT/ui/LibraryViewModelTest.kt` | modifica | casi nuovi, nomi adattati |
| `AT/core/FavoritesTest.kt`, `AT/core/LibraryViewTest.kt`, `AT/core/GroupMoveTest.kt`, `AT/ui/FavoritesViewModelTest.kt`, `AT/ui/LibraryViewModelFavoritesTest.kt` | nuovo | test JVM |
| `AI/ui/FavoritesScreenTest.kt`, `AI/FavoritesPersistenceTest.kt` | nuovo | test strumentali |
| `android/README.md`, `CLAUDE.md` | modifica | una riga sui preferiti locali |

## Criteri di verifica

- `cd android && ./gradlew testDebugUnitTest lintDebug > g.log 2>&1; grep -E "BUILD (SUCCESSFUL|FAILED)|FAILED" g.log`:
  `BUILD SUCCESSFUL`.
- `cd android && ./gradlew connectedDebugAndroidTest > c.log 2>&1` su AVD `presenze-e2e`: `BUILD SUCCESSFUL`.
- `uv run pytest -q > run.log 2>&1; grep -E "^FAILED|^ERROR| passed| failed" run.log`: verde, stesso numero di test
  di `main` (il desktop non cambia).
- I1: `git diff --stat main -- tests/ command_quiver/` vuoto.
- `wc -l` dei file Kotlin toccati sotto 300, classi sotto 200, funzioni sotto 30 righe di codice.
- Verifica su emulatore T019: screenshot a ~375 dp e click-through registrato (stella, chip, avvio, ricerca,
  riordino, voce nuova, Annulla).

Handoff: `tdd-guide` per i task di logica pura e ViewModel (T001-T003, T008, T010-T011 parte JVM, T013-T014, T016),
delegabili a Codex a gruppi di 2-4 ID; `fullstack-developer` per le parti Compose (T004-T006, T009, T012, T015,
T017) e la verifica T019.
