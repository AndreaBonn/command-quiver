# Tasks 004 Android favorites

Formato: stima / verify / livello / dip / par / rollback / requisiti. Un commit per task; test prima del codice
(rosso, poi verde) per ogni task con logica.
Path Kotlin abbreviati: `A/` = `android/app/src/main/kotlin/com/github/commandquiver/android/`,
`AT/` = `android/app/src/test/kotlin/com/github/commandquiver/android/`,
`AI/` = `android/app/src/androidTest/kotlin/com/github/commandquiver/android/`.
Comandi (redirect, poi grep del marcatore):
- JVM: `cd android && ./gradlew testDebugUnitTest --tests '<pattern>' > g.log 2>&1; grep -E "BUILD (SUCCESSFUL|FAILED)|FAILED" g.log`
- Emulatore: AVD `presenze-e2e` (`ANDROID_SDK_ROOT=~/Android/Sdk ~/Android/Sdk/emulator/emulator -avd presenze-e2e -no-snapshot-save -no-audio`),
  `cd android && ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<classe> > c.log 2>&1; grep -E "BUILD (SUCCESSFUL|FAILED)|FAILED" c.log`
- Fine fase: `cd android && ./gradlew testDebugUnitTest lintDebug` verde e `git diff --stat main -- tests/ command_quiver/` vuoto.

## F1 Stella e file dei preferiti (nessun cambio di filtro o ordine)

- [x] T001 `A/sync/FileStore.kt`: `readFavorites(): Set<String>` e `writeFavorites(uuids: Set<String>)` su | dip: -
  `favorites.json` (array JSON di stringhe, scritto ordinato, `writeAtomically` sotto `lock` come `order.json`);
  file assente, JSON rotto, non-array = insieme vuoto; elementi non stringa saltati. Test in `AT/sync/FileStoreTest.kt`:
  roundtrip, assente, rotto, array misto, e `working.json`/`vault.json` con gli stessi byte dopo `writeFavorites`
  (caso positivo appaiato: `writeWorking` invece li cambia). 25m.
  verify: JVM `*FileStoreTest*` rosso prima (metodi assenti), verde dopo; mutazione "scrive in working.json" fa
  fallire il confronto dei byte | livello unit | dip - | par ok | rollback revert | R2, R3, I2
- [x] T002 `A/core/Favorites.kt`: `present(favorites: Set<String>, library: Library): Set<String>` (solo uuid | dip: -
  di voci esistenti; `startSelection` si aggiunge in T010, dopo il tipo di T007). Test `AT/core/FavoritesTest.kt`: orfani ignorati, insieme vuoto, libreria vuota. 15m.
  verify: JVM `*FavoritesTest*` rosso prima, verde dopo | livello unit | dip - | par ok | rollback revert | R3
- [x] T003 `A/ui/FavoritesViewModel.kt`: `FavoritesState(loaded: Boolean = false, uuids: Set<String> = emptySet())`; | dip: T001,T002
  `init` legge `store.readFavorites()` su `io` e mette `loaded = true`; `toggle(uuid)` e `add(uuid)` ignorati
  finché `loaded` è falso (Assunzioni del plan), aggiornano lo `StateFlow` in modo sincrono e scrivono l'ultimo
  stato sotto `Mutex` (come `OrderViewModel.save`); `prune(present: Set<String>)` scrive solo se cambia qualcosa;
  `factory(app)` su `File(app.filesDir, "vault")`. Test `AT/ui/FavoritesViewModelTest.kt` con `FileStore` su
  cartella temporanea e `UnconfinedTestDispatcher` (schema di `OrderViewModelTest`): toggle persiste e si
  rilegge da un ViewModel nuovo, doppio toggle torna vuoto, toggle prima della lettura non sovrascrive il file,
  prune toglie solo gli orfani e non scrive se non ce ne sono. 30m.
  verify: JVM `*FavoritesViewModelTest*` rosso prima, verde dopo | livello integrazione (ViewModel + FileStore
  vero) | dip T001, T002 | par seq | rollback revert | R1, R2, R3
- [x] T004 Risorse: `res/drawable/ic_star.xml`, `ic_star_border.xml` (24 dp, stesso stile degli altri `ic_*`); | dip: -
  stringhe it/en `action_favorite_add` («Aggiungi %1$s ai preferiti» / «Add %1$s to favorites»),
  `action_favorite_remove` («Togli %1$s dai preferiti» / «Remove %1$s from favorites»). 10m.
  verify: `StringsParityTest` rosso con la chiave solo in `values/` (prova a metà), verde con entrambe; `lintDebug`
  senza warning nuovi | livello unit | dip - | par ok | rollback revert | R1
- [x] T005 Stella sulla card: `EntryCardInfo.favorite: Boolean` e `showFavorite: Boolean`, | dip: T003,T004
  `EntryCardActions.onToggleFavorite`; `IconToggleButton` da 48 dp come primo elemento di `ManageButtons`
  (`A/ui/EntryCard.kt`), `checked = favorite`, descrizione dalle stringhe di T004. `LibraryActions.onToggleFavorite: (String) -> Unit`,
  `LibraryScreen`/`LibraryContent` ricevono `favorites: FavoritesState` (come `order`); `showFavorite = favorites.loaded && !state.showingDemo`.
  `MainActivity`: `FavoritesViewModel by viewModels`, collegamento a `toggle`. Test `AI/ui/FavoritesScreenTest.kt`
  (primo caso): tocco sulla stella → `assertIsOn()`, descrizione «Togli … dai preferiti», `onCopy` non chiamato;
  in modalità esempi la stella non esiste (caso positivo appaiato: fuori dagli esempi esiste). 30m.
  verify: strumentale `com.github.commandquiver.android.ui.FavoritesScreenTest` rosso prima (nodo assente),
  verde dopo; `wc -l A/ui/EntryCard.kt A/MainActivity.kt` sotto 300 | livello e2e (Compose) | dip T003, T004 |
  par seq | rollback revert | R1
- [ ] T006 `AI/FavoritesPersistenceTest.kt` (schema di `OrderPersistenceTest`): stella su 2 voci, nuova Activity, | dip: T005
  le stesse 2 piene; byte di `working.json` e `vault.json` identici prima e dopo i tocchi. 20m.
  verify: strumentale `com.github.commandquiver.android.FavoritesPersistenceTest` verde; mutazione "toggle non
  scrive il file" lo fa fallire | livello e2e | dip T005 | par seq | rollback revert | R2, I2

## F2 Selezione tipizzata, chip Preferiti, avvio

- [ ] T007 Refactor senza cambio di comportamento: `A/core/LibrarySelection.kt` con | dip: T006
  `sealed interface LibrarySelection { data object All; data object Favorites; data class Section(val uuid: String) }`;
  `LibraryUiState.selection: LibrarySelection = All` al posto di `sectionUuid`; `LibraryViewModel.setSelection`
  al posto di `setSection`; adattati `LibraryReload.kt` (sezione sparita → `All`, I6), `LibraryParts.kt`,
  `LibraryList.kt`, `LibraryEmpty.kt`, `LibraryScreen.kt`, `MainActivity.kt` (`EditorStart.sectionUuid` =
  uuid se `Section`, altrimenti null) e le 5 righe di `AT/ui/LibraryViewModelTest.kt:293-313` (solo nomi).
  `Favorites` esiste ma nessun punto della UI la produce ancora. 30m.
  verify: `grep -rn "sectionUuid" A/ui/LibraryState.kt A/ui/LibraryViewModel.kt` vuoto (oggi 2 righe); JVM e
  strumentali interi verdi con lo stesso numero di test di prima del task | livello integrazione | dip T006 |
  par seq | rollback revert | I6, R13
- [ ] T008 `A/core/LibraryView.kt`: `data class EntryGroups(val favorites: List<Entry>, val others: List<Entry>, val headed: Boolean)` | dip: T007
  e `LibraryView.groups(library, query, selection, favorites, sort, positions): EntryGroups`. In questa fase:
  `All`/`Section` → `others = LibraryFilter.apply(...)` com'è oggi, `favorites` vuota; `Favorites` → le voci
  presenti con la stella, filtrate dalla query e ordinate, `others` vuota; `headed = false`. Costruito sopra
  `LibraryFilter.apply`, che non cambia (I4). Test `AT/core/LibraryViewTest.kt` con valori concreti. 25m.
  verify: JVM `*LibraryViewTest*` rosso prima, verde dopo; `*LibraryFilterTest*` verde senza modifiche
  (`git diff --stat -- AT/core/LibraryFilterTest.kt` vuoto) | livello unit | dip T007 | par seq | rollback revert | R4, I4
- [ ] T009 Chip e stato vuoto: in `SectionChips` (`A/ui/LibraryParts.kt:116`) un `FilterChip` «Preferiti  N» con | dip: T005,T008
  `leadingIcon` `ic_star`, prima di «Tutte», `N = Favorites.present(...).size`, attenuato con `EMPTY_SECTION_ALPHA`
  se 0, assente in modalità esempi; `LibraryList.rememberVisibleEntries` usa `LibraryView.groups` (concatena
  `favorites + others`). In `NoEntries` (`A/ui/LibraryEmpty.kt`) il caso `Favorites` senza query: titolo
  «Nessun preferito», corpo «Tocca la stella su una voce per trovarla qui», azione «Mostra tutte» →
  `setSelection(All)`. Stringhe it/en (`section_favorites`, `empty_favorites_title`, `empty_favorites_body`,
  `action_show_all`). Casi in `FavoritesScreenTest`: chip primo, tocco → solo voci stellate; zero preferiti →
  stato vuoto e «Mostra tutte» seleziona Tutte; il chip non compare in `SectionsScreen`. 30m.
  verify: strumentale `FavoritesScreenTest` rosso prima, verde dopo; `StringsParityTest` verde | livello e2e |
  dip T005, T008 | par seq | rollback revert | R4, R6 (stato vuoto)
- [ ] T010 Avvio su Preferiti e pulizia: `Favorites.startSelection(present)` (`Favorites` se non vuoto, altrimenti | dip: T009
  `All`); `LibraryViewModel.applyStartSelection(favorites: Set<String>): Set<String>?` agisce una volta per
  istanza (flag privato), imposta la selezione e restituisce l'insieme dei presenti da usare per `prune` solo se
  `loadError == null` e non si vedono gli esempi, altrimenti null; la libreria usata è quella del repository
  (una voce in Annulla non è orfana, I7). `MainActivity`: `LaunchedEffect(state.loaded, favorites.loaded)` chiama
  `applyStartSelection` e poi `favoritesViewModel.prune`; `LibraryContent` resta sulla barra di caricamento finché
  `favorites.loaded` è falso. Test `AT/ui/LibraryViewModelFavoritesTest.kt`: 1 preferito → `Favorites`; 0 → `All`;
  seconda chiamata dopo un reload non cambia la selezione scelta dall'utente; errore di caricamento → `All` e
  null (niente pulizia); elimina + Annulla mantiene la stella (I7, scritto per primo). 30m.
  verify: JVM `*LibraryViewModelFavoritesTest*` rosso prima, verde dopo; `wc -l A/ui/LibraryViewModel.kt` e
  righe della classe sotto 200 | livello integrazione | dip T009 | par seq | rollback revert | R5, R3, I7
- [ ] T011 Voce nuova da Preferiti: `LibraryViewModel.addEntry(draft, onCreated: (String) -> Unit = {})` chiama | dip: T010
  `onCreated(entry.uuid)` subito dopo `repository.addEntry` e prima di `reload()`; `MainActivity` memorizza
  all'apertura dell'editor `editorStarsNew` (`rememberSaveable`, vero se `selection == Favorites`) e in `onSave`
  passa `onCreated = { if (editorStarsNew) favoritesViewModel.add(it) }`. Test JVM in
  `LibraryViewModelFavoritesTest`: `onCreated` riceve l'uuid della voce salvata ed è chiamata prima che lo stato
  pubblichi la libreria con la voce; un salvataggio fallito non la chiama. Caso in `FavoritesScreenTest`: da
  Preferiti «+ Nuova» → editor sulla sezione predefinita → Salva → la voce è nella lista Preferiti con la stella
  piena. 30m.
  verify: JVM e strumentale rossi prima, verdi dopo | livello integrazione + e2e | dip T010 | par seq |
  rollback revert | R7
- [ ] T012 Annulla della stella in Preferiti: togliendo una stella con `selection == Favorites` compare lo | dip: T011
  snackbar «Tolta dai preferiti» con «Annulla» (schema di `UndoDeleteSnackbar` in `A/ui/LibraryScreen.kt:176`,
  stato dell'ultima voce tolta in `FavoritesState.lastRemoved` o nel chiamante); Annulla → `add(uuid)`. Tolta
  l'ultima: si resta su Preferiti con lo stato vuoto di T009. Stringa `favorite_removed` it/en. Caso in
  `FavoritesScreenTest`: 1 preferito, tocco sulla stella → stato vuoto e snackbar; Annulla → la voce torna. 25m.
  verify: strumentale `FavoritesScreenTest` rosso prima, verde dopo | livello e2e | dip T011 | par seq |
  rollback revert | R6

## F3 Preferiti in testa e riordino dentro il gruppo

- [ ] T013 `LibraryView.groups` per `All` e `Section`: le voci di `LibraryFilter.apply` divise in stellate e no, | dip: T012
  ordine relativo conservato (quindi ciascun gruppo è ordinato da `LocalOrder.sort`); `pinnedFirst` applicato a
  ciascun gruppo, non alla lista intera. Test in `LibraryViewTest`: A-Z con «zsh» stellata → zsh, awk, bash;
  RECENT; PERSONAL con posizioni (una voce non stellata con posizione 0 resta sotto i preferiti); voce appena
  creata non stellata non sale sopra i preferiti. 25m.
  verify: JVM `*LibraryViewTest*` rosso prima (oggi `favorites` è vuota per All), verde dopo;
  `*LocalOrderTest*` e `*LibraryFilterTest*` verdi senza modifiche | livello unit | dip T012 | par seq |
  rollback revert | R8, R11, R13
- [ ] T014 `A/core/GroupMove.kt`: `groupOf(groups: EntryGroups, uuid): List<String>` (uuid del gruppo della voce), | dip: T013
  `canMove(groups, uuid, up): Boolean`, `targetInGroup(groups, uuid, targetIndex: Int): Int?` (indice nella lista
  intera → indice nel gruppo, null se fuori dal gruppo). Test `AT/core/GroupMoveTest.kt`: ultimo preferito non
  scende, prima non preferita non sale, destinazione oltre il confine → null, dentro il gruppo → indice tradotto,
  gruppo dei preferiti vuoto. 20m.
  verify: JVM `*GroupMoveTest*` rosso prima, verde dopo | livello unit | dip T013 | par ok (con T013 già chiuso)
  | rollback revert | R9
- [ ] T015 Riordino per gruppo in `A/ui/LibraryList.kt`. Primo passo: context7 su `sh.calvin.reorderable` 3.1.0 | dip: T014
  per il comportamento quando la lambda di `onMove` non sposta l'elemento (annotare la fonte nel commit). Poi:
  `canMoveUp/Down` da `GroupMove.canMove`; `onMove` riceve `GroupMove.groupOf(...)` invece di tutti gli uuid; la
  lambda di `rememberReorderableLazyListState` non sposta `dragged` se `from` e `to` sono in gruppi diversi; al
  rilascio `targetInGroup` → `onDragTo(gruppo, uuid, indice)`, e con null `dragged` torna a `visible`.
  `OrderViewModel` e `Reordering` non cambiano (I5). Casi in `FavoritesScreenTest` (schema di `OrderScreenTest`),
  ordine personale: «Sposta giù» disattivato sull'ultimo preferito; «Sposta su» su una non preferita la sposta
  solo fra le non preferite; dopo un trascinamento oltre il confine l'ordine a schermo è quello di partenza e
  `order.json` non esiste o non cambia. 30m.
  verify: strumentale `FavoritesScreenTest` e `OrderScreenTest` verdi (il primo rosso prima); JVM
  `*ReorderingTest* *MoveStepTest* *OrderViewModelTest*` verdi senza modifiche | livello e2e | dip T014 |
  par seq | rollback revert | R9, R12, I5

## F4 Ricerca in Preferiti a due liste

- [ ] T016 `LibraryView.groups` per `Favorites` con query non vuota: `favorites` = risultati di | dip: T015
  `LibraryFilter.apply(sectionUuid = null)` con la stella, `others` = gli altri risultati, `headed = true`;
  senza query resta il comportamento di T008. Test in `LibraryViewTest`: nessun doppione (unione = risultati
  di `apply`), ogni gruppo nell'ordine scelto, ricerca `#tag`, ricerca in una `Section` con `headed = false` e
  stesse voci di `apply` (R13). 20m.
  verify: JVM `*LibraryViewTest*` rosso prima, verde dopo | livello unit | dip T015 | par seq | rollback revert | R10, R13
- [ ] T017 `A/ui/FavoritesSearchList.kt`: con `groups.headed` la lista è un `LazyColumn` senza riordino (in | dip: T016
  ricerca il riordino è già spento) con intestazione «Preferiti» e «Altre voci» (`Modifier.semantics { heading() }`),
  un gruppo vuoto senza intestazione; entrambi vuoti → `NoEntries` col caso ricerca globale (corpo
  `empty_search_body`, azione «Crea da query»). `LibraryContent` sceglie fra questa lista e
  `ReorderableEntries`. Stringhe it/en `header_favorites`, `header_others`. Casi in `FavoritesScreenTest`:
  query che trova 1 preferito e 2 altre → due intestazioni, 3 card, nessun doppione; query che trova solo altre
  → solo «Altre voci»; ricerca in una sezione vera → nessuna intestazione. 30m.
  verify: strumentale `FavoritesScreenTest` rosso prima, verde dopo; `StringsParityTest` verde | livello e2e |
  dip T016 | par seq | rollback revert | R10

## F5 Chiusura

- [ ] T018 Limiti e invarianti: `wc -l` dei file Kotlin toccati (< 300), classi < 200, funzioni < 30 righe di | dip: T017
  codice (metrica del progetto: righe di codice, docstring e commenti esclusi); estrazione se un file sfora.
  `git diff --stat main -- tests/ command_quiver/ AT/core/DesktopContractTest.kt AT/core/SyncMergeVectorTest.kt AT/core/LibraryFilterTest.kt AT/core/ReorderingTest.kt AT/ui/OrderViewModelTest.kt`
  vuoto. Suite intere: JVM + `lintDebug`, strumentali, `uv run pytest`. 20m.
  verify: i tre comandi `BUILD SUCCESSFUL` / pytest verde; il `git diff --stat` stampa niente | livello
  integrazione | dip T017 | par seq | rollback - | I1, I3, I4, I5
- [ ] T019 Verifica su emulatore (AVD `presenze-e2e`, dati demo con `scripts/e2e_android.py serve --port 8799` e | dip: T018
  APK con `-PcqApiBase=http://10.0.2.2:8799`, vedi `android/README.md`). Larghezza ~375 dp:
  `~/Android/Sdk/platform-tools/adb shell wm density 461` (1080 px / (461/160) = 374,8 dp), alla fine
  `adb shell wm density reset`. Screenshot con `adb exec-out screencap -p > <scratchpad>/004-<passo>.png` a ogni
  passo. Click-through, esito registrato per ciascuno (azione → osservato):
  1. avvio a freddo senza preferiti → chip «Tutte» selezionato, «Preferiti 0» attenuato primo;
  2. stella su 2 voci → piene, nessuna copia negli appunti, «Preferiti 2»;
  3. chiusura e riapertura → si apre su Preferiti con 2 voci;
  4. in «Tutte» e in una sezione → i 2 preferiti in testa;
  5. ordine personale: «Sposta giù» sull'ultimo preferito disattivato, trascinamento di una non preferita sopra un
     preferito → torna al suo posto;
  6. ricerca in Preferiti con risultati nei due gruppi → due intestazioni; in una sezione → nessuna;
  7. «+ Nuova» da Preferiti → editor su Generale, Salva → voce stellata in Preferiti;
  8. tolta una stella in Preferiti → snackbar, Annulla la rimette; tolta l'ultima → stato vuoto, «Mostra tutte»;
  9. lingua English dalle impostazioni → chip, intestazioni e descrizioni in inglese;
  10. TalkBack o `uiautomator dump`: la stella annuncia stato e nome della voce.
  Controlli mai azionati si dichiarano non verificati. 30m.
  verify: 10 esiti registrati e screenshot salvati; `adb shell run-as com.github.commandquiver.android cat files/vault/favorites.json`
  mostra gli uuid stellati | livello e2e | dip T018 | par seq | rollback - | R1-R10
- [ ] T020 Documentazione: in `android/README.md` un paragrafo «Preferiti» (solo sul telefono, non sincronizzati, | dip: T019
  persi con la reinstallazione); in `CLAUDE.md` § App Android una riga su `favorites.json` locale come
  `order.json`. 10m.
  verify: `grep -n "favorites.json" CLAUDE.md android/README.md` trova entrambe le righe (oggi niente) | livello - |
  dip T019 | par ok | rollback revert | -
