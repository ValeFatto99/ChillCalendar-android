import type { CapacitorConfig } from '@capacitor/cli'

// L'interfaccia sta dentro l'app (cartella www, scaricata da `npm run web`) e si
// presenta con l'indirizzo del sito: così le chiamate a /api vanno al server vero
// (vedi MainActivity) con lo stesso cookie di sempre, senza CORS né token.
// Niente `server.url`: con quello l'app tornerebbe a essere un rimando al sito.
const config: CapacitorConfig = {
  appId: 'com.chillcalendar.app',
  appName: 'ChillCalendar',
  webDir: 'www',
  server: { hostname: 'chillcalendar.vercel.app', androidScheme: 'https' },
  plugins: {
    // La toglie l'interfaccia appena c'è qualcosa da vedere; la durata è solo una
    // rete di sicurezza.
    SplashScreen: { launchAutoHide: true, launchShowDuration: 4000, launchFadeOutDuration: 200 },
    // Le pagine arrivano fin sotto l'orologio e tengono conto da sole dei bordi.
    SystemBars: { initialViewportFitValueHint: 'cover' },
    PushNotifications: { presentationOptions: ['badge', 'sound', 'alert'] },
  },
}

export default config
