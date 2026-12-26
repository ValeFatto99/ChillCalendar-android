# ChillCalendar per Android

L'app Android di [ChillCalendar](https://chillcalendar.vercel.app).

**Scarica l'ultima versione:** https://github.com/ValeFatto99/ChillCalendar-android/releases/latest
(serve Android 8 o più recente)

L'interfaccia sta dentro il telefono e dalla rete arrivano solo i dati: l'app si
apre anche senza connessione, con gli ultimi dati visti. È la stessa interfaccia
del sito, che a ogni pubblicazione ne prepara una versione impacchettata per l'app.

## Come funziona

- **`npm run web`** scarica in `www/` l'interfaccia pubblicata con il sito
  (`/app/latest.json` indica uno zip e la sua impronta). `cap sync` la mette nell'APK.
- **Capacitor** la serve con l'indirizzo del sito (`server.hostname`). `MainActivity`
  lascia andare in rete solo ciò che sta sotto `/api/`: così cookie e login sono quelli
  di sempre, senza CORS né token.
- **`ShellPlugin`** tiene aggiornata l'interfaccia: la scarica in silenzio, ne controlla
  l'impronta e la usa dal prossimo avvio. Se quella nuova non parte per due volte, torna
  alla precedente.
- **Login con Google**: avviene nel browser, perché Google lo blocca dentro le app. Al
  termine il sito apre `com.chillcalendar.app://auth?token=…`, che riporta nell'app.
- **Notifiche**: Firebase Cloud Messaging.
- **Widget**: sono due, `NextWidget` (il prossimo evento, come un biglietto con la data in
  grande) e `MonthWidget` (il calendario del mese, che c'è anche senza rete: toccando un giorno
  mostra i suoi eventi). `Widgets` ha la scheda di un evento, che usano tutti e due, e misura le
  scritte: ogni widget si disegna per lo spazio che ha, e dove ce n'è di più dice di più.
  `WidgetJob` chiede i dati al sito (`/api/widget?all`, con lo stesso login dell'app) uscendo
  dall'app, quando arriva una notifica di un evento e ogni 6 ore.
- **Rispondere agli inviti dal widget**: la risposta si vede subito e `WidgetJob` la porta al
  sito (`/api/attendance`) appena c'è rete. Resta in vista almeno un minuto, per cambiare idea.

## Cosa non deve cambiare

- Il package `com.chillcalendar.app` e la **chiave di firma**: con un'altra chiave i
  telefoni che hanno già l'app rifiutano l'aggiornamento.
- Il ritorno dal login, `com.chillcalendar.app://auth`.
- Il nome del file pubblicato, `ChillCalendar.apk`: è il link di download del sito.
- Il plugin `Shell` e i suoi metodi `ready`, `update`, `restart`: li chiama l'interfaccia.
- Il plugin `Widget` con i metodi `add` e `addMonth`, che chiama l'interfaccia, e i nomi delle
  classi `NextWidget` e `MonthWidget`: con un altro nome il widget sparisce a chi l'ha già messo.
- Niente `server.url` in `capacitor.config.ts`: l'app tornerebbe a essere un rimando al sito.

Il repository è pubblico: chiave di firma, password e `google-services.json` non vanno
mai committati (sono nel `.gitignore`).

## Compilare sul proprio computer

Servono **Node 24** e **Android Studio** aggiornato (con Java 21).

1. Metti `google-services.json` (console Firebase) in `android/app/`. Senza, l'app si
   compila ma si chiude quando si attivano le notifiche.
2. Solo per la versione firmata: metti in `android/` la chiave e `keystore.properties`:
   ```properties
   storeFile=nome-del-file.keystore
   storePassword=…
   keyAlias=…
   keyPassword=…
   ```
   `storeFile` parte dalla cartella `android/`. Senza questo file la release esce non firmata.
3. Compila:
   ```bash
   npm install
   npm run sync     # scarica l'interfaccia e la mette nel progetto
   npm run open     # apre Android Studio
   ```
   Oppure, senza Android Studio: `cd android && ./gradlew assembleDebug assembleRelease`

Una versione di debug ha una firma diversa: non si installa sopra quella pubblicata, e i
link del sito si aprono nel browser invece che nell'app.

## Pubblicare

Compila, firma e pubblica il workflow **Pubblica l'app** (`.github/workflows/release.yml`),
che si ferma se la firma o la versione non sono quelle giuste.

**Una volta sola**, in *Settings → Secrets and variables → Actions*, cinque segreti:

| Nome | Valore |
|---|---|
| `KEYSTORE_BASE64` | la chiave di firma in forma di testo: `base64 -w0 nome-del-file.keystore` |
| `KEYSTORE_PASSWORD` | `storePassword` in `keystore.properties` |
| `KEY_ALIAS` | `keyAlias` nello stesso file |
| `KEY_PASSWORD` | `keyPassword` nello stesso file |
| `GOOGLE_SERVICES_JSON` | tutto il contenuto di `google-services.json` |

**Per provare**: *Actions → Pubblica l'app → Run workflow*. Non pubblica niente: l'APK
firmato è l'allegato `ChillCalendar`, in fondo alla pagina dell'esecuzione. Si installa
sopra l'app attuale, senza disinstallarla.

**Per pubblicare**, con tutto su `main`:

```bash
git tag v2.0.0
git push origin v2.0.0
```

**Senza workflow** (per esempio se mancano i segreti): compila l'APK firmato con
`npm run sync` e `cd android && ./gradlew assembleRelease`, rinomina `app-release.apk` in
`ChillCalendar.apk` e crea a mano una release con il tag della versione, allegando il file
**prima** di pubblicarla: senza, il link di download del sito resterebbe senza APK. Il tag
avvia comunque il workflow, che in questo caso finisce in errore: non tocca la release.

## Quando serve un nuovo APK

- **Cambia il sito**: non serve. L'app scarica da sola la nuova interfaccia.
- **Cambia l'app** (plugin, permessi, icona, Capacitor): in `android/app/build.gradle`
  aumenta `versionCode` di uno e aggiorna `versionName`, poi crea il tag con lo stesso
  numero (`versionName "2.3.0"` → `v2.3.0`).
- **L'interfaccia pretende qualcosa di nuovo dall'app**: aumenta `SHELL` in
  `ShellPlugin.java` e, solo dopo aver pubblicato l'APK, lo stesso numero in
  `scripts/build-app.mjs` del sito. Chi ha l'app vecchia tiene l'interfaccia che ha
  finché non la aggiorna.

## Se qualcosa non va

- **L'app si chiude poco dopo l'accesso**: è stata compilata senza `google-services.json`.
- **Schermo bianco all'avvio**: con la versione di debug, guarda `chrome://inspect` dal
  computer e `adb logcat | grep -i "capacitor\|shell"`.
- **`npm run web` risponde 404**: l'ultima pubblicazione del sito non è riuscita.
- **«App non installata»**: la firma è diversa. Non far disinstallare l'app a nessuno:
  controlla la chiave usata.
