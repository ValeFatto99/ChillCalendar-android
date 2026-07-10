# ChillCalendar — App Android

Shell nativo (Capacitor) attorno alla web app di ChillCalendar. L'app carica il
sito live (`https://chillcalendar.vercel.app`) e aggiunge le **notifiche push
native** via Firebase Cloud Messaging (FCM).

La logica di registrazione delle push vive nella **web app** (componente
`NativePush`): quando gira dentro l'app, chiede il permesso, si registra a FCM,
manda il token a `/api/push/register` e apre la chat/evento giusto al tap.
Qui c'è solo il guscio nativo.

## Prerequisiti
- **Node.js** 18+
- **Android Studio** (con Android SDK e un emulatore o un telefono in modalità sviluppatore)
- **JDK 17** (incluso in Android Studio)

## Setup (una volta)
```bash
npm install

# Genera il progetto nativo Android (cartella android/)
npx cap add android
```

### Icona e splash (già incluse)
Le immagini sorgente del brand sono in **`resources/`**:
`icon.png` (icona piena), `icon-foreground.png` + `icon-background.png`
(icona adattiva Android), `splash.png` / `splash-dark.png`.

Genera tutte le densità (mipmap + icona adattiva + splash):
```bash
npm run assets      # = capacitor-assets generate --android
```
Poi `npx cap sync`. (Da rifare solo se cambi le immagini in `resources/`.)

### Firebase / push
1. Copia il tuo **`google-services.json`** (dalla console Firebase, app Android
   con package `com.chillcalendar.app`) in:
   ```
   android/app/google-services.json
   ```
2. Aggiungi il plugin Gradle di Google Services:
   - in **`android/build.gradle`**, dentro `buildscript { dependencies { … } }`:
     ```gradle
     classpath 'com.google.gms:google-services:4.4.2'
     ```
   - in **`android/app/build.gradle`**, in cima (dopo gli altri `apply plugin`):
     ```gradle
     apply plugin: 'com.google.gms.google-services'
     ```
   > Il plugin `@capacitor/push-notifications` porta già la dipendenza
   > `firebase-messaging`; serve solo applicare il plugin google-services.

3. Sincronizza e apri in Android Studio:
   ```bash
   npx cap sync
   npx cap open android
   ```
4. In Android Studio: **Run** su emulatore/telefono.

## Test delle notifiche
1. Avvia l'app, fai login, **accetta il permesso notifiche**.
2. Il token viene registrato su `/api/push/register` (lo vedi nei log server se serve).
3. Fai inviare un messaggio in una chat o crea un evento **da un altro account/dispositivo**: dovrebbe arrivare la push. Al tap si apre la schermata giusta.

> Le push dal server partono solo se su Vercel sono impostate le env
> `FCM_PROJECT_ID`, `FCM_CLIENT_EMAIL`, `FCM_PRIVATE_KEY` (dal service account Firebase).

## Aggiornare l'app
Il contenuto è il sito live: ogni deploy su Vercel aggiorna automaticamente
l'app, **senza ripubblicare** sul Play Store. Ripubblichi solo se cambi il
guscio nativo (icona, versione, plugin).

## Pubblicazione sul Play Store (quando sei pronto)
1. Icona/nome: personalizza in `android/app/src/main/res` (o usa `@capacitor/assets`).
2. Versione: `android/app/build.gradle` → `versionCode` / `versionName`.
3. Firma: crea un keystore e configura il signing (Android Studio → Build → Generate Signed Bundle/APK).
4. Genera l'**AAB** e caricalo su **Google Play Console** (account sviluppatore, 25$ una tantum).

## Note
- `applicationId`: `com.chillcalendar.app` (deve combaciare con Firebase).
- Se cambi il dominio di produzione, aggiorna `server.url` in `capacitor.config.ts`.
- Icona notifiche: Android usa un'icona piccola monocromatica; se vuoi quella
  personalizzata, aggiungi `ic_stat_*` in `res/drawable` e configurala (passo di rifinitura).
