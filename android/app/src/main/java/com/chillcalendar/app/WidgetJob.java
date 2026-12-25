package com.chillcalendar.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.webkit.CookieManager;
import com.getcapacitor.Logger;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Chiede al sito cosa c'è in programma (/api/widget), con lo stesso login dell'app,
 * e lo mette da parte per NextWidget.
 */
public class WidgetJob extends JobService {

    static final String SITE = "https://chillcalendar.vercel.app";
    private static final int ID = 7201;

    /** Appena c'è rete. Se nessuno ha messo il widget, non fa niente. */
    static void run(Context context) {
        if (NextWidget.ids(context).length == 0) return;
        context.getSystemService(JobScheduler.class).schedule(
            new JobInfo.Builder(ID, new ComponentName(context, WidgetJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()
        );
    }

    @Override
    public boolean onStartJob(JobParameters job) {
        new Thread(() -> {
            boolean again = false;
            try {
                fetch();
                NextWidget.draw(this);
            } catch (Exception e) { // rete caduta a metà, WebView in aggiornamento: Android riprova, sempre più di rado
                Logger.warn("Widget", "Non aggiornato: " + e);
                again = true;
            }
            jobFinished(job, again);
        }).start();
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
        HttpURLConnection c = (HttpURLConnection) new URL(SITE + "/api/widget").openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(20_000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Cookie", cookies);
        try {
            int code = c.getResponseCode();
            if (code == 401) keep(null);
            if (code != 200) return; // il sito ha un problema: restano gli ultimi dati
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8 * 1024];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            keep(new JSONObject(out.toString("UTF-8")).getJSONArray("events").toString());
        } finally {
            c.disconnect();
        }
    }

    /* ── Gli ultimi dati arrivati ──────────────────────────────────────── */

    /** Null: nell'app non c'è nessuno, e di chi c'era non resta niente. */
    private void keep(String events) {
        prefs(this).edit().putString("events", events == null ? "" : events).apply();
    }

    static boolean signedOut(Context context) {
        return "".equals(prefs(context).getString("events", null));
    }

    /** Gli eventi non ancora finiti, dal più vicino; null se non si sa. */
    static List<Next> coming(Context context, LocalDateTime now) {
        String events = prefs(context).getString("events", "");
        if (events.isEmpty()) return null;
        List<Next> list = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(events);
            for (int i = 0; i < all.length(); i++) {
                Next e = new Next(all.getJSONObject(i));
                if (!now.isAfter(e.ends.plusSeconds(59))) list.add(e);
            }
        } catch (JSONException | RuntimeException e) {
            Logger.warn("Widget", "Dati non leggibili: " + e);
            return null;
        }
        return list;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    static class Next {

        final String title, time, hours, during, place, group, note, link;
        final int color, sky;
        final LocalDate day;
        final LocalDateTime ends;

        Next(JSONObject e) throws JSONException {
            title = e.getString("title");
            time = e.getString("time");
            hours = e.getString("hours");
            during = e.getString("during");
            place = e.getString("place");
            group = e.getString("group");
            note = e.getString("note");
            link = e.getString("link");
            color = Color.parseColor(e.getString("color"));
            sky = Color.parseColor(e.getString("sky"));
            day = LocalDate.parse(e.getString("day"));
            ends = LocalDateTime.parse(e.getString("ends"));
        }
    }
}
