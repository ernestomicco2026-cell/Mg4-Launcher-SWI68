# MG4 Launcher (SWI68) — regole del progetto

## Come rispondere
- Rispondere sempre in italiano, in modo leggibile, con spiegazioni semplici.
- Se manca qualcosa (un file, un APK da analizzare, uno strumento), fermarsi e chiedere a Ernesto. Non inventare.

## Codice di altri
- Mai usare, copiare o tradurre codice di MG4Dash (Skittle6938, GPL-3.0), nemmeno per confronto. Dalla 2.0.0 il
  launcher non contiene più la schermata di avvio (BootSplashActivity) né il salvavita (CrashGuard) che ne derivavano.
  Crediti e cartella `licenses/` restano.
- Licenza: GNU GPL-3.0 o successive (file `LICENSE`, paragrafo nel README, voce Licenza in Sistema, riga SPDX in cima
  ai file di codice): non toglierli. Il codice sorgente resta pubblico.

## Git e GitHub
- Niente va su GitHub (codice, APK, README, `releases/latest.json`) senza l'ok esplicito di Ernesto.
  Prima si consegna l'APK da provare, poi, solo dopo l'ok, si fa commit e push.
- Messaggio di commit sempre generico: `Aggiornamento`.
  Autore: `ernestomicco2026-cell <ernesto.micco@gmail.com>`.
  I dettagli delle modifiche vanno solo nel changelog del README.
- Non toccare gli APK vecchi in `releases/` né le Release di GitHub: restano tutti.
  La Release su GitHub la crea da sola l'azione "Release automatica" (`.github/workflows/release-automatica.yml`)
  quando si pubblica `releases/latest.json`, cioè dopo l'ok di Ernesto: non crearla a mano.

## File segreti ed esclusi da git
- `tools/android.jar`, `tools/d8.jar`, `tools/apksig.jar`, `tools/log-token.txt` e ogni token sono esclusi da git
  (vedi `.gitignore`): mai committarli, mai stamparli, mai scriverli in file del repository.
- Il token dei log si prende da `tools/log-token.txt` oppure dalla variabile d'ambiente `MG4_LOG_TOKEN`.

## README
- Il README resta corto: in "Versioni" e "Changelog" c'è solo l'ultima versione. A ogni nuova versione la sezione precedente
  si sposta in cima a `CHANGELOG.md` (italiano e inglese), poi si scrive quella nuova.
- I README dei quattro launcher hanno lo stesso testo: cambiano solo software, immagini e dettagli dell'auto. La sezione
  "Ringraziamenti / Thanks" è uguale per tutti e non si toglie.
- Changelog in italiano e in inglese (sezioni "Versioni" e "Changelog").
- Solo numeri di versione, niente date.

## A ogni nuova versione
- Alzare `VERSION_CODE` e `VERSION_NAME` in `version.properties`.
- Aggiornare le immagini in `docs/*.png` e lo screenshot della home se cambia la grafica.
- Aggiornare il changelog del README (IT + EN).

## Varianti
- La grafica deve restare identica tra le versioni SWI68, SWI69, SWI132 e SWI133.
- Auto della home (dalla 1.4.4): `car_<colore>_<cerchio>.webp` (8 colori × 4 cerchi) in `app/res/drawable-nodpi/`. Il modello
  3D e i file Blender non vanno mai nel repository.
- Le correzioni vanno fatte uguali in tutte le varianti, dove possibile.

## Come compilare
```bash
./build.sh
```
- Serve Java (JDK 17 o più recente), `python3`, `zip`, `unzip`, `curl`.
- MG4 Store dentro l'APK, sempre l'ultimo (dalla 1.4.4): `build.sh` legge `apps.json` del repository Store
  (`https://raw.githubusercontent.com/ernestomicco2026-cell/Store/main/apps.json`, voce `"store"`: versione, file,
  dimensione, sha256) e scarica in `tools/MG4Store.apk` (escluso da git) solo se manca o è diverso; poi controlla
  dimensione, sha256 e firma platform del launcher. Senza rete o con un controllo fallito usa la copia in `tools/` e avvisa
  con la sua versione; senza copia si ferma. Stampa «MG4 Store incluso: <versione>». `STORE_NO_UPDATE=1` salta il controllo;
  `STORE_APK=<percorso>` usa un altro APK. Nel launcher la riga `store.incluso` dice la versione dentro l'APK.
- La versione viene letta da `version.properties`.
- Se mancano `tools/android.jar` o `tools/d8.jar`, `build.sh` li scarica da dl.google.com
  (piattaforma Android API 28 `platform-28_r06` e R8/D8 8.5.35 da Google Maven) e controlla l'hash SHA-256.
  Se d8.jar non contiene la libreria di firma, scarica anche `tools/apksig.jar` (apksig 8.5.2, Google Maven).
  Se lo scaricamento non riesce, si ferma e dice quale file allegare.
- Se manca il token (né `tools/log-token.txt` né `MG4_LOG_TOKEN`), compila lo stesso ma avvisa
  che l'APK non invierà i log.
- Passaggi: aapt2 (risorse) → javac (bytecode 8) → D8 → firma v1+v2 con `keys/platform.p12`.
- `keys/platform.p12` **NON sta nel repository** (decisione di Ernesto del 16/12, vale per tutti i progetti MG4): sta solo
  nell'Occorrente. Per compilare si copia da `ProgettiMG4/Launcher/SWI68/Occorrente/segreti/platform.p12` in `keys/`
  (esclusa da git). Mai committarla, mai generarne una nuova: con una firma diversa l'app non si aggiorna più.
- L'APK esce in `build/MG4Launcher-<VERSION_NAME>.apk` (la cartella `build/` è esclusa da git), con accanto il suo `.sha256`.
  Va copiato in `releases/` solo per una nuova versione, e solo con l'ok di Ernesto.
- Prove automatiche (dalla 1.4.2):
  - `python3 -m unittest discover tests`: compila con javac le classi senza Android (RetroLogic, CameraGuardLogic,
    FestiveCalendar, TileMeasure; dalla 1.4.4 anche IgnitionCycle, ProfileAccLogic, AaTileLogic, ChargePackLogic,
    TextureRule, SwipeLogic, SoundSynth, DoorLockLogic; dalla 2.0.0 HomeRule e ViteBrevi, più il controllo che nel
    manifest ci sia una sola home e non attiva prima dello sblocco) e le prova; ogni prova deve stampare «TUTTE OK»;
  - banco Robolectric (fuori dal repository, nell'Occorrente `strumenti/banco-<versione>.zip`): prove delle parti Android
    e schermate simulate della home e delle impostazioni.
- Testi: le voci nuove vanno in `tools/i18n_new.py` (8 lingue), poi `python3 tools/i18n.py` e `python3 tools/check_i18n.py`
  (0 problemi).
- Dalla 1.4.1 il launcher rifiuta un aggiornamento se `releases/latest.json` non ha lo `sha256` giusto: `build.sh` lo
  scrive da solo in `latest.json` quando l'APK indicato è già in `releases/` (alla pubblicazione: copiare l'APK, scrivere
  latest.json, rilanciare `./build.sh`).
