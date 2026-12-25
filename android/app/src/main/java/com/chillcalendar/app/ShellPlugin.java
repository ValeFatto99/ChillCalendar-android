package com.chillcalendar.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.getcapacitor.JSObject;
import com.getcapacitor.Logger;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;

/**
 * Tiene aggiornata l'interfaccia (i file web mostrati dall'app) senza un nuovo APK.
 *
 * L'interfaccia chiama `update` con l'indirizzo di latest.json: se il sito ne ha una
 * diversa, viene scaricata, controllata e messa da parte per il prossimo avvio. La
 * prima volta che parte deve dire `ready`: se non lo fa, si torna a quella di prima.
 */
@CapacitorPlugin(name = "Shell")
public class ShellPlugin extends Plugin {

    /** Da aumentare quando l'app impara qualcosa che l'interfaccia può pretendere ("shell" in latest.json). */
    private static final int SHELL = 1;

    private static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final int MAX_TRIES = 2;
    private static final long PATIENCE = 20_000;
    private static final long AGAIN = 24 * 60 * 60_000L;

    // Quella in uso, o null se è quella dentro l'APK
    private static String running;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = () -> {
        reject(getContext(), running);
        show();
    };

    /* ── All'avvio ─────────────────────────────────────────────────────── */

    /** La cartella dell'interfaccia con cui partire, o null per quella dentro l'APK. */
    static File pick(Context context) {
        SharedPreferences p = prefs(context);
        long installed = installedAt(context);
        if (p.getLong("installed", 0) != installed) { // APK nuovo: porta con sé la sua
            delete(home(context));
            p.edit().clear().putLong("installed", installed).commit();
        }
        String next = p.getString("next", null);
        int tries = p.getInt("tries", 0);
        if (next != null && tries >= MAX_TRIES) {
            reject(context, next);
            next = null;
        }
        if (next != null) p.edit().putInt("tries", tries + 1).commit();
        running = next != null ? next : p.getString("current", null);
        if (running == null) return null;
        File folder = new File(home(context), running);
        if (new File(folder, "index.html").isFile()) return folder;
        running = null;
        return null;
    }

    @Override
    public void load() {
        if (running != null && running.equals(prefs(getContext()).getString("next", null))) main.postDelayed(giveUp, PATIENCE);
    }

    @Override
    protected void handleOnDestroy() {
        main.removeCallbacks(giveUp);
        worker.shutdown();
    }

    /* ── Dall'interfaccia ──────────────────────────────────────────────── */

    /** L'interfaccia è partita bene. */
    @PluginMethod
    public void ready(PluginCall call) {
        main.removeCallbacks(giveUp);
        SharedPreferences p = prefs(getContext());
        if (running != null && running.equals(p.getString("next", null))) {
            p.edit().putString("current", running).remove("next").remove("tries").apply();
            File[] all = home(getContext()).listFiles();
            if (all != null) for (File f : all) if (!f.getName().equals(running)) delete(f);
        }
        call.resolve();
    }

    /** Cerca un'interfaccia più nuova. `state`: same, ready (pronta per il prossimo avvio) o old (serve un APK più nuovo). */
    @PluginMethod
    public void update(PluginCall call) {
        String address = call.getString("url", "");
        worker.execute(() -> {
            try {
                call.resolve(new JSObject().put("state", look(address)));
            } catch (Exception e) {
                call.reject("Aggiornamento non riuscito: " + e.getMessage());
            }
        });
    }

    /** Riparte subito, con l'interfaccia nuova se ce n'è una pronta. */
    @PluginMethod
    public void restart(PluginCall call) {
        call.resolve();
        main.post(this::show);
    }

    private void show() {
        main.removeCallbacks(giveUp);
        File folder = pick(getContext());
        load();
        if (folder != null) bridge.setServerBasePath(folder.getAbsolutePath());
        else bridge.setServerAssetPath("public");
    }

    private String look(String address) throws Exception {
        SharedPreferences p = prefs(getContext());
        JSONObject latest = new JSONObject(new String(fetch(new URL(address)), StandardCharsets.UTF_8));
        String id = latest.getString("id");
        if (!id.matches("[\\w.-]+") || id.startsWith(".")) throw new IOException("nome non valido");
        if (id.equals(p.getString("next", null))) return "ready";
        if (id.equals(running != null ? running : builtIn())) return "same";
        // Una scartata non è detto che sia guasta: magari il telefono era lento. Dopo un giorno si riprova.
        if (id.equals(p.getString("bad", null)) && System.currentTimeMillis() - p.getLong("rejected", 0) < AGAIN) return "same";
        if (latest.optInt("shell", 1) > SHELL) return "old";

        byte[] zip = fetch(new URL(new URL(address), latest.getString("file")));
        StringBuilder sum = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(zip)) sum.append(String.format("%02x", b));
        if (!sum.toString().equals(latest.getString("sha256"))) throw new IOException("file non integro");

        File folder = new File(home(getContext()), id);
        File partial = new File(home(getContext()), ".partial");
        delete(partial);
        delete(folder);
        unzip(zip, partial);
        if (!new File(partial, "index.html").isFile() || !partial.renameTo(folder)) throw new IOException("file incompleto");
        p.edit().putString("next", id).putInt("tries", 0).commit();
        return "ready";
    }

    /** Solo dal sito dell'app, solo in https. */
    private byte[] fetch(URL url) throws IOException {
        Uri own = Uri.parse(bridge.getLocalUrl());
        if (!url.getProtocol().equals("https") || !url.getHost().equals(own.getHost())) throw new IOException("indirizzo non ammesso");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("risposta " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                copy(in, out);
            }
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private String builtIn() {
        try (InputStream in = getContext().getAssets().open("public/bundle.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return new JSONObject(out.toString("UTF-8")).getString("id");
        } catch (Exception e) {
            return "";
        }
    }

    /* ── Attrezzi ──────────────────────────────────────────────────────── */

    private static void reject(Context context, String id) {
        if (id == null) return;
        Logger.warn("Shell", "L'interfaccia " + id + " non è partita: torno a quella di prima");
        prefs(context).edit().putString("bad", id).putLong("rejected", System.currentTimeMillis()).remove("next").remove("tries").commit();
        delete(new File(home(context), id));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("shell", Context.MODE_PRIVATE);
    }

    private static File home(Context context) {
        return new File(context.getNoBackupFilesDir(), "ui");
    }

    private static long installedAt(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    private static void unzip(byte[] zip, File into) throws IOException {
        String root = into.getCanonicalPath() + File.separator;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                File file = new File(into, e.getName());
                if (!file.getCanonicalPath().startsWith(root)) throw new IOException("nome non valido");
                if (e.isDirectory()) continue;
                file.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(file)) {
                    copy(in, out);
                }
            }
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        int total = 0;
        for (int n; (n = in.read(buffer)) > 0; ) {
            if ((total += n) > MAX_BYTES) throw new IOException("file troppo grande");
            out.write(buffer, 0, n);
        }
    }

    private static void delete(File file) {
        File[] inside = file.listFiles();
        if (inside != null) for (File f : inside) delete(f);
        file.delete();
    }
}
