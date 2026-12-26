package com.chillcalendar.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.webkit.CookieManager;
import com.getcapacitor.Logger;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Chiede al sito cosa c'è in programma (/api/widget), con lo stesso login dell'app, e
 * lo mette da parte per i widget. Prima ancora gli porta le risposte date da lì.
 */
public class WidgetJob extends JobService {

    static final String SITE = "https://chillcalendar.vercel.app";
    private static final int ID = 7201;
    /** Una risposta data dal widget resta in vista almeno così, per chi cambia idea o ha toccato per sbaglio. */
    private static final long KEPT = 60_000;
    // Uno alla volta: due risposte di fila devono arrivare nell'ordine in cui sono state date.
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();

    /** Appena c'è rete. Se nessuno ha messo un widget, non fa niente. */
    static void run(Context context) {
        run(context, false);
    }

    private static void run(Context context, boolean soon) {
        if (!Widgets.any(context)) return;
        JobInfo.Builder job = new JobInfo.Builder(ID, new ComponentName(context, WidgetJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
        if (soon && Build.VERSION.SDK_INT >= 31) job.setExpedited(true); // qualcuno ha appena toccato: anche col risparmio energetico
        context.getSystemService(JobScheduler.class).schedule(job.build());
    }

    @Override
    public boolean onStartJob(JobParameters job) {
        worker.execute(() -> {
            boolean again = false;
            try {
                fetch();
                Widgets.draw(this);
            } catch (Exception e) { // rete caduta a metà, WebView in aggiornamento: Android riprova, sempre più di rado
                Logger.warn("Widget", "Non aggiornato: " + e);
                again = true;
            }
            jobFinished(job, again);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) {
        return true;
    }

    private void fetch() throws IOException, JSONException {
        String cookies = CookieManager.getInstance().getCookie(SITE);
        if (cookies == null || !cookies.contains("cc_session=")) {
            keep(null);
            return;
        }
        send(cookies);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = ask("/api/widget?all", cookies, null, out);
        if (code == 401) keep(null);
        if (code == 200) keep(new JSONObject(out.toString("UTF-8"))); // altrimenti il sito ha un problema: restano gli ultimi dati
    }

    /** Le risposte date dal widget, una per volta. */
    private void send(String cookies) throws IOException, JSONException {
        for (String id; (id = unsent(this)) != null; ) {
            String status = answers(this).getJSONObject(id).getString("status");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int code = ask("/api/attendance", cookies, new JSONObject().put("eventId", id).put("status", status), out);
            if (code == 401) return; // non c'è più nessuno: lo dirà anche /api/widget
            if (code == 429 || code >= 500) throw new IOException("risposta " + code);
            sent(this, id, status, code == 200 ? new JSONObject(out.toString("UTF-8")).optString("status", status) : null);
        }
    }

    private static int ask(String path, String cookies, JSONObject body, ByteArrayOutputStream out) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(SITE + path).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(20_000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Cookie", cookies);
        try {
            if (body != null) {
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                try (OutputStream to = c.getOutputStream()) {
                    to.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = c.getResponseCode();
            if (code != 200) return code;
            byte[] buffer = new byte[8 * 1024];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            return code;
        } finally {
            c.disconnect();
        }
    }

    /* ── Gli ultimi dati arrivati ──────────────────────────────────────── */

    /** Null: nell'app non c'è nessuno, e di chi c'era non resta niente. */
    private void keep(JSONObject all) throws JSONException {
        synchronized (WidgetJob.class) {
            SharedPreferences.Editor edit = prefs(this).edit();
            if (all == null) edit.clear().putString("events", "");
            else edit.putString("events", all.getJSONArray("events").toString()).remove("days"); // "days" era della 2.2.0
            edit.apply();
        }
    }

    static boolean signedOut(Context context) {
        return "".equals(prefs(context).getString("events", null));
    }

    /** Gli eventi dal mese scorso in poi, in ordine di giorno; null se non si sa. */
    static synchronized List<Next> events(Context context, LocalDateTime now) {
        String events = prefs(context).getString("events", "");
        if (events.isEmpty()) return null;
        List<Next> list = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(events);
            JSONObject answers = answers(context);
            for (int i = 0; i < all.length(); i++) {
                JSONObject e = all.getJSONObject(i);
                list.add(new Next(e, (JSONObject) answers.remove(e.getString("id")), now));
            }
            // Quelli a cui si è appena detto no: il sito non li manda più, ma si può ancora cambiare idea.
            for (Iterator<String> left = answers.keys(); left.hasNext(); ) {
                JSONObject answer = answers.getJSONObject(left.next());
                if (recent(answer, now)) list.add(new Next(answer.getJSONObject("event"), answer, now));
            }
        } catch (JSONException | RuntimeException e) {
            Logger.warn("Widget", "Dati non leggibili: " + e);
            return null;
        }
        list.sort(Comparator.comparing((Next e) -> e.day).thenComparing(e -> e.time)); // chi dura tutto il giorno non ha orario: viene prima
        return list;
    }

    /* ── Le risposte date dal widget ───────────────────────────────────── */
    // Per ogni evento: cosa si è risposto, quando, se il sito lo sa già, e l'evento stesso.

    /** Si vede subito; al sito arriva appena c'è rete. */
    static void answer(Context context, String id, String status) {
        LocalDateTime now = LocalDateTime.now();
        synchronized (WidgetJob.class) {
            List<Next> events = events(context, now);
            if (events != null) for (Next e : events) {
                if (!e.id.equals(id) || e.said(status)) continue; // toccare due volte non cambia niente
                try {
                    JSONObject all = answers(context);
                    for (Iterator<String> ids = all.keys(); ids.hasNext(); ) if (!recent(all.getJSONObject(ids.next()), now)) ids.remove();
                    all.put(id, new JSONObject().put("status", status).put("at", System.currentTimeMillis()).put("sent", false).put("event", e.json));
                    prefs(context).edit().putString("answers", all.toString()).apply();
                } catch (JSONException x) {
                    Logger.warn("Widget", "Risposta non salvata: " + x);
                }
            }
        }
        Widgets.draw(context);
        run(context, true);
    }

    private static synchronized String unsent(Context context) throws JSONException {
        JSONObject all = answers(context);
        for (Iterator<String> ids = all.keys(); ids.hasNext(); ) {
            String id = ids.next();
            if (!all.getJSONObject(id).getBoolean("sent")) return id;
        }
        return null;
    }

    /** Il sito l'ha presa, e può averla cambiata: senza più posti chi dice sì è in lista. Null: non l'ha accettata. */
    private static synchronized void sent(Context context, String id, String status, String taken) throws JSONException {
        JSONObject all = answers(context), answer = all.optJSONObject(id);
        if (answer == null || !answer.getString("status").equals(status)) return; // nel frattempo si è cambiata idea: parte anche quella
        if (taken == null) all.remove(id);
        else answer.put("status", taken).put("sent", true);

        JSONArray events = new JSONArray(prefs(context).getString("events", "[]")), after = new JSONArray();
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.getJSONObject(i);
            if (taken != null && e.getString("id").equals(id)) {
                if (taken.equals(Widgets.NO)) continue;
                e.put("status", taken).put("note", taken.equals(Widgets.YES) ? "Ci sei" : taken.equals(Widgets.MAYBE) ? "Forse" : "In lista d'attesa");
            }
            after.put(e);
        }
        prefs(context).edit().putString("answers", all.toString()).putString("events", after.toString()).apply();
    }

    private static boolean recent(JSONObject answer, LocalDateTime now) throws JSONException {
        return !answer.getBoolean("sent") || until(answer).isAfter(now);
    }

    private static LocalDateTime until(JSONObject answer) throws JSONException {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(answer.getLong("at") + KEPT), ZoneId.systemDefault());
    }

    private static JSONObject answers(Context context) throws JSONException {
        return new JSONObject(prefs(context).getString("answers", "{}"));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    static class Next {

        final String id, title, time, hours, during, place, group, note, link, yes, status;
        /** Dove, e chi viene, in sempre meno parole: si scrive la prima forma che ci sta. */
        final String[] where, who;
        final int color, sky, coming;
        final LocalDate day, last;
        final LocalDateTime ends;
        /** Il gruppo sta ancora scegliendo la data, e si vota nell'app; o è un impegno di una persona sola. */
        final boolean voting, personal;
        /** Fino a quando resta in vista la risposta appena data; null se non ce n'è una, o se deve ancora partire. */
        final LocalDateTime until;
        final JSONObject json;
        private final boolean open, fresh;

        Next(JSONObject e, JSONObject answer, LocalDateTime now) throws JSONException {
            json = e;
            id = e.getString("id");
            title = e.getString("title");
            time = e.getString("time");
            hours = e.getString("hours");
            during = e.getString("during");
            place = e.getString("place");
            group = e.getString("group");
            note = e.getString("note");
            link = e.getString("link");
            where = ways(e, "where", place);
            who = ways(e, "who", note);
            coming = e.optInt("coming");
            voting = e.optBoolean("voting");
            personal = e.optBoolean("personal");
            color = Color.parseColor(e.getString("color"));
            sky = Color.parseColor(e.getString("sky"));
            day = LocalDate.parse(e.getString("day"));
            last = LocalDate.parse(e.optString("last", e.getString("day")));
            ends = LocalDateTime.parse(e.getString("ends"));
            open = e.optBoolean("asks") && !over(now);
            fresh = answer != null && recent(answer, now);
            until = fresh && answer.getBoolean("sent") ? until(answer) : null;
            status = fresh ? answer.getString("status") : e.optString("status");
            yes = status.equals(Widgets.WAITING) ? "In lista" : until != null && status.equals(Widgets.YES) ? "Vengo" : e.optString("yes", "Vengo");
        }

        /** Finché i dati sono quelli presi dalla 2.2.0, che di forme ne aveva una. */
        private static String[] ways(JSONObject e, String name, String only) throws JSONException {
            JSONArray all = e.optJSONArray(name);
            if (all == null) return only.isEmpty() ? new String[0] : new String[] { only };
            String[] ways = new String[all.length()];
            for (int i = 0; i < ways.length; i++) ways[i] = all.getString(i);
            return ways;
        }

        boolean over(LocalDateTime now) {
            return now.isAfter(ends.plusSeconds(59));
        }

        boolean on(LocalDate day) {
            return !day.isBefore(this.day) && !day.isAfter(last);
        }

        /** Un invito a cui rispondere, o la risposta appena data. Quelle di prima si cambiano nell'app. */
        boolean asks() {
            return open && (fresh || status.isEmpty() || status.equals(Widgets.MAYBE));
        }

        boolean said(String answer) {
            return status.equals(answer) || (answer.equals(Widgets.YES) && status.equals(Widgets.WAITING));
        }
    }
}
