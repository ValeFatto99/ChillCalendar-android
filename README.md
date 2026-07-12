# ChillCalendar — App Android

Shell nativo (Capacitor) attorno alla web app di ChillCalendar. L'app carica il
sito live (`https://chillcalendar.vercel.app`) e aggiunge le **notifiche push
native** via Firebase Cloud Messaging (FCM).

La logica di registrazione delle push vive nella **web app** (componente
`NativePush`): quando gira dentro l'app, chiede il permesso, si registra a FCM,
manda il token a `/api/push/register` e apre la chat/evento giusto al tap.
Qui c'è solo il guscio nativo.

## Login Google (deep link)
Google blocca OAuth nelle WebView, quindi il login apre una **scheda browser di
sistema** (`@capacitor/browser`). A fine login il callback web apre il deep link
`com.chillcalendar.app://auth?token=…` che riporta l'app in primo piano:
l'intent-filter è registrato in `android/app/src/main/AndroidManifest.xml`
sulla `MainActivity` (scheme `com.chillcalendar.app`, host `auth` — **non
cambiarli**). Il componente web `NativeAuth` riceve l'evento `appUrlOpen`
(`@capacitor/app`), chiude la scheda e scambia il token monouso con il cookie
di sessione nella WebView.

## Prerequisiti
- **Node.js** 18+
- **Android Studio** (con Android SDK e un emulatore o un telefono in modalità sviluppatore)
- **JDK 17** (incluso in Android Studio)

## Setup (una volta)
La cartella `android/` è già nel repo (generata con `npx cap add android` e
poi modificata: intent-filter del deep link + permesso `POST_NOTIFICATIONS`).
```bash
npm install
npx cap sync android
```

### Icona e splash (da generare in locale)
Le immagini sorgente del brand sono in **`resources/`**:
`icon.png` (icona piena), `icon-foreground.png` + `icon-background.png`
(icona adattiva Android), `splash.png` / `splash-dark.png`.

Le densità generate non sono ancora nel repo (l'app usa il logo Capacitor di
default finché non le generi). Genera tutte le densità (mipmap + icona
adattiva + splash):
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
   Il file è nel `.gitignore` (va copiato a mano su ogni macchina di sviluppo).
2. Il plugin Gradle di Google Services è già configurato: il classpath è in
   `android/build.gradle` e `android/app/build.gradle` lo applica
   automaticamente **solo se** `google-services.json` è presente. Senza il
   file l'app compila lo stesso, ma le push non funzionano.

3. Sincronizza e apri in Android Studio:
   ```bash
   npx cap sync
   npx cap open android
   ```
4. In Android Studio: **Run** su emulatore/telefono.

## Test del login Google
1. Tap su "Accedi con Google" → si apre la scheda browser di sistema (con barra URL).
2. Scegli l'account → compare "Accesso completato ✅ Ritorno all'app…".
3. **L'app deve tornare in primo piano da sola**, loggata (dashboard o complete-profile).

Se resta bloccato su "Accesso completato": verifica con `adb logcat` che
l'intent `VIEW com.chillcalendar.app://auth` arrivi all'app, e ispeziona la
WebView da `chrome://inspect` su Chrome desktop.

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
