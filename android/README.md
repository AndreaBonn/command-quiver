# Command Quiver per Android

App companion di Command Quiver. Mostra sul telefono la stessa libreria di prompt e comandi dell'app desktop GNOME, la copia negli appunti con un tocco e permette di gestirla come sul PC: voci, sezioni, ordine, import ed export.

## Cosa fa

| Funzione | Sul telefono | Note |
|---|---|---|
| Libreria condivisa | sì | legge `vault.json`, lo stesso file che il PC sincronizza nel repository GitHub privato |
| Copia negli appunti | sì | un tocco sulla voce o su "Copia" |
| Crea, modifica, elimina voci | sì | "Annulla" per 5 secondi dopo un'eliminazione, come sul PC; tutto arriva al PC al sync successivo |
| Sezioni | sì | icona a forma di cartella (`ui/SectionsScreen.kt`): crea, rinomina, elimina; le voci di una sezione eliminata passano in Generale, che non si elimina |
| Ordinamento | sì, solo locale | A-Z, Z-A, più recenti, più vecchie, personale; l'ordine personale si cambia con "Sposta su/giù" o tenendo premuta una voce e trascinandola. Ordine e modo restano sul telefono e non si sincronizzano, come sul PC |
| Preferiti | sì, solo sul telefono | la stella su una voce la mette nei Preferiti, la prima chip in alto. Con almeno un preferito l'app si apre lì. In ogni lista i preferiti stanno in testa; cercando dai Preferiti compaiono prima i preferiti che combaciano, poi le altre voci. Non si sincronizzano con il PC (`favorites.json` resta sul telefono) e si perdono reinstallando l'app |
| Import ed export | sì | menu ⋮ accanto ai filtri: stesso formato del PC (`command-quiver-export.json`); le voci importate sono copie nuove, oltre 10.000 voci il resto viene ignorato come sul PC |
| Lingua | italiano, inglese | al primo avvio segue la lingua del telefono, poi si sceglie dalle impostazioni |
| Esecuzione dei comandi | no, per scelta | il telefono copia i comandi, non li esegue |

## Funzionamento offline

L'app tiene una copia locale della libreria, quindi si consulta anche senza rete. Le voci create, modificate o eliminate offline sono segnate "Da inviare" e partono al sync successivo (`sync/VaultRepository.kt`).

I file locali sono due: `vault.json` è l'ultima copia del repository, `working.json` la stessa copia con le modifiche fatte sul telefono. Chi aggiorna dalla versione che aggiungeva solo voci non deve fare niente: al primo avvio le voci ancora in coda (`pending.json`) entrano in `working.json`. Se `working.json` risulta illeggibile, il sync lo sposta in `working.json.corrupt` e lo ricostruisce dal repository.

## Conflitti con il PC

Il telefono usa lo stesso merge del desktop (`core/SyncMerge.kt`, port di `command_quiver/core/sync_merge.py`): per ogni voce vince la modifica con `updated_at` più recente, e un'eliminazione vince se è più recente dell'ultima modifica. Se la stessa voce cambia sul telefono e sul PC fra due sync, resta solo una delle due versioni.

Una sezione creata sul telefono senza rete con lo stesso nome di una già presente sul PC, anche con maiuscole diverse, non diventa un doppione: al sync il telefono adotta quella del PC e ci sposta le proprie voci (`adoptSameNameSections` in `core/VaultEdits.kt`).

Le eliminazioni viaggiano come tombstone, che si cancellano dopo 90 giorni. Un dispositivo rimasto senza sync per più di 90 giorni può far ricomparire voci eliminate nel frattempo.

## Requisiti

- Android 8.0 o successivo (minSdk 26).
- Per compilare: JDK 17 o successivo (verificato con il 21) e Android SDK con la piattaforma 37. Il progetto usa il wrapper `./gradlew`.

## Installazione dell'APK debug

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Senza `adb` si copia l'APK sul telefono e lo si apre da lì, dopo aver consentito l'installazione da origini sconosciute.

## Configurazione

Aprire Impostazioni e compilare:

| Campo | Valore |
|---|---|
| Repository | `utente/repo` oppure l'URL del repository |
| File nel repository | `vault.json` (predefinito). Deve essere lo stesso file impostato sul PC |
| Token GitHub | Token fine-grained limitato a quel repository, permesso Contents in lettura e scrittura |

Il token è cifrato con una chiave dell'Android Keystore che non lascia il dispositivo (`settings/SyncSettings.kt`). Backup nel cloud e trasferimento a un nuovo telefono sono esclusi (`app/src/main/res/xml/data_extraction_rules.xml`): sul nuovo telefono il token va reinserito.

## Test

```bash
cd android
./gradlew testDebugUnitTest          # test JVM, senza emulatore
./gradlew connectedDebugAndroidTest  # richiede un emulatore o un telefono collegato
./gradlew createDebugUnitTestCoverageReport  # coverage dei test JVM
```

Il report di coverage è in `app/build/reports/coverage/test/debug/index.html` (e `report.xml`). Il primo giro scarica JaCoCo, quindi serve la rete.

Il contratto col PC è fissato da due test che condividono un file atteso: `tests/core/test_android_contract.py` (lato Python) e `DesktopContractTest.kt` (lato Android). Se il formato scritto dal telefono cambia di proposito, il file atteso si rigenera con `CQ_UPDATE_GOLDEN=1 ./gradlew testDebugUnitTest`, poi si rilancia il test Python.

## Prova completa telefono-PC senza GitHub

`scripts/e2e_android.py` (dalla radice del repository) avvia un finto GitHub locale e un PC simulato che esegue il vero sync del desktop.

1. Finto server: `uv run python scripts/e2e_android.py serve --port 8799`
2. APK che punta al finto server, dall'emulatore: `cd android && ./gradlew assembleDebug -PcqApiBase=http://10.0.2.2:8799`
3. PC simulato: `uv run python scripts/e2e_android.py pc --db /tmp/pc.db --port 8799 --add "Dal PC"` (`--add` è facoltativo e crea prima una voce sul PC)

Nell'app impostare repository `bonn/vault` e token `test-token`.

## Release firmata

La build release si firma se sono definite queste quattro variabili, come variabili d'ambiente o proprietà Gradle (`app/build.gradle.kts`):

- `CQ_KEYSTORE_PATH`
- `CQ_KEYSTORE_PASSWORD`
- `CQ_KEY_ALIAS`
- `CQ_KEY_PASSWORD`

Senza, `assembleRelease` produce solo un APK non firmato, che il telefono non installa.

Su questa macchina la chiave è `~/.android-keys/command-quiver-release.jks` e le quattro variabili stanno in `~/.gradle/gradle.properties`, entrambi fuori dal repository e leggibili solo dal proprietario. I `.gitignore` escludono comunque `*.jks` e `*.keystore`.

**Conservare una copia della chiave e della password** (il file `.jks` più le righe `CQ_` di `~/.gradle/gradle.properties`) in un posto sicuro fuori da questo PC. Android accetta un aggiornamento solo se è firmato con la stessa chiave: senza, la versione successiva si installa solo disinstallando l'app, e con lei le voci non ancora inviate.

## Release pubblicata da GitHub

Un tag `vX.Y.Z` fa partire `.github/workflows/release.yml`, che compila il `.deb` e l'APK firmato e li allega alla stessa release. La versione dell'APK è quella di `command_quiver/__init__.py`, e `versionCode` ne deriva (2.3.0 diventa 20300): basta alzare la versione del progetto e l'aggiornamento Android è accettato.

La firma in CI usa quattro Secrets del repository: `CQ_KEYSTORE_BASE64` (il file `.jks` in base64), `CQ_KEYSTORE_PASSWORD`, `CQ_KEY_ALIAS`, `CQ_KEY_PASSWORD`. Il workflow controlla l'impronta SHA-256 del certificato prima di pubblicare: un APK firmato con un'altra chiave fa fallire la release invece di arrivare al telefono. I Secrets non si possono rileggere, quindi non sostituiscono la copia di sicurezza della chiave.

Le note scritte a mano per una versione stanno in `.github/release-notes/vX.Y.Z.md` e precedono l'elenco generato delle modifiche.

Sul telefono gli aggiornamenti arrivano con [Obtainium](https://github.com/ImranR98/Obtainium), puntato su `https://github.com/AndreaBonn/command-quiver`.

## Installare e aggiornare la release a mano

```bash
cd android
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Per una versione nuova si alza `versionCode` (e `versionName`) in `app/build.gradle.kts`, si ricompila e si installa sopra con lo stesso comando, o aprendo l'APK sul telefono. Voci, coda e impostazioni restano. L'app non si aggiorna da sola: fuori dal Play Store l'aggiornamento è sempre un'installazione fatta a mano.

Chi ha installato l'APK debug deve disinstallarlo una volta prima di passare alla release, perché le due sono firmate con chiavi diverse.
