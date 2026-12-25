package com.chillcalendar.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Il prossimo evento nella schermata Home, con quelli dopo se c'è spazio.
 *
 * Disegna quello che WidgetJob ha messo da parte, senza rete. "Oggi" e "Domani" li
 * calcola da sé: per questo si ridisegna a mezzanotte e quando un evento finisce.
 */
public class NextWidget extends AppWidgetProvider {

    private static final String REDRAW = "com.chillcalendar.app.REDRAW_WIDGET";
    private static final int SUN = 0xFFFFCF70, SEA = 0x062226, PETROL = 0xFF0C5359;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        draw(context);
        WidgetJob.run(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle size) {
        draw(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (REDRAW.equals(intent.getAction())) draw(context);
        else super.onReceive(context, intent);
    }

    static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, NextWidget.class));
    }

    /** Ridisegna tutti i widget con gli ultimi dati arrivati. */
    static void draw(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        LocalDateTime now = LocalDateTime.now();
        List<WidgetJob.Next> coming = WidgetJob.coming(context, now);
        int[] ids = ids(context);
        for (int id : ids) {
            Bundle size = manager.getAppWidgetOptions(id);
            manager.updateAppWidget(id, new RemoteViews(
                view(context, coming, now, size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), // telefono sdraiato
                view(context, coming, now, size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)) // e in piedi
            ));
        }
        if (ids.length == 0) return;

        LocalDateTime next = now.toLocalDate().plusDays(1).atStartOfDay();
        if (coming != null && !coming.isEmpty() && coming.get(0).ends.isBefore(next)) next = coming.get(0).ends.plusMinutes(1);
        // Senza svegliare il telefono: se dorme, si ridisegna quando lo si riprende in mano.
        context.getSystemService(AlarmManager.class).setWindow(
            AlarmManager.RTC, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10 * 60_000,
            PendingIntent.getBroadcast(context, 0, new Intent(REDRAW, null, context, NextWidget.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
        );
    }

    /* ── Quello che ci sta in uno spazio di `w` × `h` dp ───────────────── */

    static RemoteViews view(Context context, List<WidgetJob.Next> coming, LocalDateTime now, int w, int h) {
        if (w <= 0 || h <= 0) { // non tutte le schermate Home lo dicono subito
            w = 250;
            h = 110;
        }
        float letters = letters(context);
        int more = coming == null || w < 150 * letters ? 0 : coming.size() - 1, line = Math.round(Math.max(46, 33 * letters));
        boolean tall = h >= 200;
        int rows = Math.min(more, tall ? (h - 146) / line : w >= 260 && h >= 100 ? (h - 16) / line : 0);
        if (rows <= 0) return card(context, coming, now, w, h, outerRadius(context));

        RemoteViews whole = new RemoteViews(context.getPackageName(), tall ? R.layout.widget_tall : R.layout.widget_wide);
        whole.removeAllViews(R.id.widget_next);
        whole.addView(R.id.widget_next, tall
            ? card(context, coming, now, w - 16, h - 16 - rows * line, outerRadius(context) - 8)
            : card(context, coming, now, (w - 16) / 2, h - 16, outerRadius(context) - 8));
        whole.removeAllViews(R.id.widget_rows);
        for (WidgetJob.Next e : coming.subList(1, rows + 1)) {
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_row);
            row.setInt(R.id.widget_dot, "setColorFilter", e.color);
            row.setTextViewText(R.id.widget_row_title, e.title);
            row.setTextViewText(R.id.widget_row_when, when(e, now, 12, Typeface.NORMAL, ((tall ? w - 16 : (w - 16) / 2) - 40) / letters));
            row.setOnClickPendingIntent(R.id.widget_row, open(context, e.link));
            whole.addView(R.id.widget_rows, row);
        }
        return whole;
    }

    /** L'evento sul cielo del suo gruppo; o, se non ce n'è, due parole. */
    private static RemoteViews card(Context context, List<WidgetJob.Next> coming, LocalDateTime now, int w, int h, float radius) {
        float letters = letters(context);
        boolean strip = h < 90 * letters, small = h < 135 * letters, narrow = w < 200 * letters, tight = w < 150 * letters;
        WidgetJob.Next e = coming == null || coming.isEmpty() ? null : coming.get(0);
        String title = e != null ? e.title : context.getString(coming != null ? R.string.widget_free : WidgetJob.signedOut(context) ? R.string.widget_sign_in : R.string.widget_loading);
        String place = e == null || narrow ? "" : e.place.isEmpty() ? e.group : e.place;
        String note = e == null ? "" : !e.note.isEmpty() || place.equals(e.group) ? e.note : e.group;
        int lines = small ? 1 : tight && h >= 200 * letters ? 3 : 2, size = fit(title, strip ? 19 : tight ? 20 : small || w < 180 ? 23 : 28, (w - 32) / letters * (lines * .7f + .3f));

        // Il sole sta in alto a destra, sopra le scritte e con un po' d'aria, perché non tutte le schermate Home danno misure
        // esatte. Dove c'è spazio di fianco basta che stia sopra il titolo, e la prima riga si accorcia.
        float top = h - 11 - (size * 1.15f * lines + (strip ? 0 : 17 * ((place.isEmpty() ? 0 : 1) + (note.isEmpty() ? 0 : 1)))) * letters;
        float sun = strip ? (narrow ? 0 : h * .27f) : Math.max(0, Math.min(30, (top - (narrow ? 17 * letters : 0) - 14) / 2));
        float dp = context.getResources().getDisplayMetrics().density;
        float beside = narrow ? 0 : sun * 2 + 14;
        int side = Math.round(16 * dp), edge = Math.round((strip ? 4 : 11) * dp);

        RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.widget_card);
        card.setViewPadding(R.id.widget_text, side, edge, side, edge);
        card.setInt(R.id.widget_text, "setGravity", strip ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM);
        card.setImageViewBitmap(R.id.widget_sky, sky(context, e == null ? PETROL : e.sky, w, h, radius, sun, strip));
        write(card, R.id.widget_when, e == null ? context.getString(R.string.app_name) : when(e, now, 14, Typeface.BOLD, (w - 32 - beside) / letters), 1, Math.round(beside * dp));
        write(card, R.id.widget_title, title, lines, strip ? Math.round(beside * dp) : 0);
        write(card, R.id.widget_place, strip ? "" : place, 1, 0);
        write(card, R.id.widget_note, strip ? "" : note, 1, 0);
        card.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, size);
        card.setOnClickPendingIntent(R.id.widget_card, open(context, e == null ? "/dashboard" : e.link));
        return card;
    }

    /** Un titolo lungo si scrive un po' più piccolo, prima di tagliarlo. */
    private static int fit(String title, int size, float room) {
        while (size > 17 && wide(title, size, "sans-serif-condensed", Typeface.BOLD) > room) size--;
        return size;
    }

    private static float wide(String text, int size, String font, int style) {
        Paint pen = new Paint();
        pen.setTypeface(Typeface.create(font, style));
        pen.setTextSize(100);
        return pen.measureText(text) * size / 100 + 1;
    }

    private static void write(RemoteViews view, int id, String text, int lines, int beside) {
        view.setTextViewText(id, text);
        view.setInt(id, "setMaxLines", lines);
        view.setViewPadding(id, 0, 0, beside, 0);
        view.setViewVisibility(id, text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Quanto sono ingrandite le scritte, per chi le vuole più grandi. */
    private static float letters(Context context) {
        return context.getResources().getConfiguration().fontScale;
    }

    /** La forma più lunga che ci sta: "Sab 2 gen, 18:00–23:00", "Sab 2 gen, 18:00", "Sab 2, 18:00", "Sab 2 gen". */
    static String when(WidgetJob.Next e, LocalDateTime now, int size, int style, float room) {
        LocalDate today = now.toLocalDate();
        String near = e.day.isBefore(today) ? "In corso" : e.day.equals(today) ? "Oggi" : e.day.equals(today.plusDays(1)) ? "Domani" : null;
        String day = near != null ? near : day(e, "EEE d MMM");
        String brief = near != null || !e.day.isBefore(today.plusDays(28)) ? day : day(e, "EEE d"); // il mese si toglie solo se è chiaro qual è
        String[] ways = e.day.isBefore(today) ? new String[] { day + at(e.during), day } : new String[] { day + at(e.hours), day + at(e.time), brief + at(e.time), day };
        for (String way : ways) if (wide(way, size, "sans-serif", style) <= room) return way;
        return day;
    }

    private static String day(WidgetJob.Next e, String pattern) {
        String day = e.day.format(DateTimeFormatter.ofPattern(pattern, Locale.ITALIAN));
        return day.substring(0, 1).toUpperCase(Locale.ITALIAN) + day.substring(1);
    }

    private static String at(String time) {
        return time.isEmpty() ? "" : ", " + time;
    }

    /** Come un link del sito toccato in un'altra app: l'interfaccia si apre su quell'evento. */
    private static PendingIntent open(Context context, String link) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(WidgetJob.SITE + link), context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* ── Il cielo, il sole e le onde: gli stessi dell'app ──────────────── */

    private static Bitmap sky(Context context, int color, int w, int h, float radius, float sun, boolean strip) {
        // Android mette un limite al peso di un widget: quelli enormi si disegnano meno fitti.
        float scale = Math.min(Math.min(2, context.getResources().getDisplayMetrics().density), (float) Math.sqrt(600_000f / (w * h)));
        Bitmap picture = Bitmap.createBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        canvas.scale(scale, scale);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path shape = new Path();
        shape.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
        canvas.clipPath(shape);
        canvas.drawColor(color | 0xFF000000);

        paint.setColor(SUN);
        canvas.drawCircle(w - sun - 16, strip ? h * .46f : sun + 10, sun, paint);
        for (int i = 0; i < 3; i++) {
            float y = h * (strip ? .52f + i * .17f : .5f + i * .17f), length = 74 + i * 18, high = strip ? 4 : 6;
            Path wave = new Path();
            wave.moveTo(-i * 25, y);
            for (float x = -i * 25; x < w; x += length) {
                wave.rQuadTo(length / 4, -high, length / 2, 0);
                wave.rQuadTo(length / 4, high, length / 2, 0);
            }
            wave.lineTo(w + length, h);
            wave.lineTo(-i * 25, h);
            wave.close();
            paint.setColor(Color.argb(46 + i * 26, Color.red(SEA), Color.green(SEA), Color.blue(SEA)));
            canvas.drawPath(wave, paint);
        }
        return picture;
    }

    private static float outerRadius(Context context) {
        if (Build.VERSION.SDK_INT < 31) return 22;
        return context.getResources().getDimension(android.R.dimen.system_app_widget_background_radius) / context.getResources().getDisplayMetrics().density;
    }
}
