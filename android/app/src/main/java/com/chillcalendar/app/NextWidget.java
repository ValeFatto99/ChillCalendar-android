package com.chillcalendar.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Il prossimo evento nella schermata Home, con quelli dopo se c'è spazio. A un invito
 * si risponde da lì: Vengo, Forse, No, come nell'app.
 *
 * Disegna quello che WidgetJob ha messo da parte, senza rete. "Oggi" e "Domani" li
 * calcola da sé: per questo si ridisegna a mezzanotte e quando un evento finisce.
 */
public class NextWidget extends AppWidgetProvider {

    private static final int SUN = 0xFFFFCF70, SEA = 0x062226, PETROL = 0xFF0C5359;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        Widgets.draw(context);
        WidgetJob.run(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle size) {
        Widgets.draw(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Uri answer = intent.getData(); // answer://accepted/3fc0908c…
        if (Widgets.REDRAW.equals(intent.getAction())) Widgets.draw(context);
        else if (!Widgets.ANSWER.equals(intent.getAction())) super.onReceive(context, intent);
        else if (answer != null && answer.getLastPathSegment() != null) WidgetJob.answer(context, answer.getLastPathSegment(), answer.getAuthority());
    }

    /* ── Quello che ci sta in uno spazio di `w` × `h` dp ───────────────── */

    static RemoteViews view(Context context, List<WidgetJob.Next> coming, LocalDateTime now, int w, int h) {
        if (w <= 0 || h <= 0) { // non tutte le schermate Home lo dicono subito
            w = 250;
            h = 110;
        }
        float letters = Widgets.letters(context), radius = Widgets.outerRadius(context);
        int more = coming == null || w < 150 * letters ? 0 : coming.size() - 1, line = Widgets.line(context);
        boolean tall = h >= 200;
        int rows = Math.min(more, tall ? (h - 146) / line : w >= 260 && h >= 100 ? (h - 16) / line : 0);
        if (rows > 0 && !tall && coming.get(0).asks() && !below(h - 16, letters)) rows = 0; // prima si risponde, poi il resto
        if (rows <= 0) return card(context, coming, now, w, h, radius);

        RemoteViews whole = new RemoteViews(context.getPackageName(), tall ? R.layout.widget_tall : R.layout.widget_wide);
        whole.removeAllViews(R.id.widget_next);
        whole.addView(R.id.widget_next, card(context, coming, now, tall ? w - 16 : (w - 16) / 2, tall ? h - 16 - rows * line : h - 16, radius - 8));
        whole.removeAllViews(R.id.widget_rows);
        for (WidgetJob.Next e : coming.subList(1, rows + 1)) whole.addView(R.id.widget_rows, Widgets.row(context, e, now, tall ? w - 16 : (w - 16) / 2));
        return whole;
    }

    /** L'evento sul cielo del suo gruppo; o, se non ce n'è, due parole. */
    private static RemoteViews card(Context context, List<WidgetJob.Next> coming, LocalDateTime now, int w, int h, float radius) {
        float letters = Widgets.letters(context);
        WidgetJob.Next e = coming == null || coming.isEmpty() ? null : coming.get(0);
        // Le risposte stanno sotto l'evento; dove non c'è altezza, di fianco e senza parole; se no si danno nell'app.
        boolean asks = e != null && e.asks(), under = asks && below(h, letters), side = asks && !under && w >= 160 + 110 * letters;
        int answers = under ? 44 : 0, room = w - 32 - (side ? 92 : 0);
        float high = h - answers + (under ? 17 * letters : 0); // al posto della nota, che direbbe "Da rispondere"
        boolean strip = h < 90 * letters, small = high < 135 * letters, narrow = w < 200 * letters, tight = w < 150 * letters;

        String title = e != null ? e.title : context.getString(coming != null ? R.string.widget_free : WidgetJob.signedOut(context) ? R.string.widget_sign_in : R.string.widget_loading);
        String place = e == null || narrow || strip ? "" : e.place.isEmpty() ? e.group : e.place;
        String note = e == null || under || side || strip ? "" : !e.note.isEmpty() || place.equals(e.group) ? e.note : e.group;
        int lines = small ? 1 : tight && high >= 200 * letters ? 3 : 2, size = fit(title, strip ? 19 : tight ? 20 : small || w < 180 ? 23 : 28, room / letters * (lines * .7f + .3f));
        float low = (h - 8) / letters; // in una striscia bassissima il titolo si stringe, e poi resta da solo
        if (strip) size = Math.min(size, low < 30 ? 19 : (int) (low - 17));
        float text = size * 1.15f * lines + (note.isEmpty() ? 0 : 17), free = (h - 22 - answers) / letters - 17;
        if (text + 17 > free) place = "";
        if (!place.isEmpty()) text += 17;

        // Il sole sta in alto a destra, sopra le scritte e con un po' d'aria, perché non tutte le schermate Home danno misure
        // esatte. Dove c'è spazio di fianco basta che stia sopra il titolo, e la prima riga si accorcia.
        float top = h - 11 - answers - text * letters;
        float sun = side ? 0 : strip ? (narrow ? 0 : h * .27f) : Math.min(30, (top - (narrow ? 17 * letters : 0) - 14) / 2);
        if (sun < 7) sun = 0;
        float dp = context.getResources().getDisplayMetrics().density;
        float beside = narrow || sun == 0 ? 0 : sun * 2 + 14;
        int margin = Math.round(16 * dp), edge = Math.round((strip ? 4 : 11) * dp);

        RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.widget_card);
        card.setViewPadding(R.id.widget_text, margin, edge, margin + Math.round((side ? 92 : 0) * dp), edge);
        card.setInt(R.id.widget_text, "setGravity", strip || side ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM);
        card.setImageViewBitmap(R.id.widget_sky, sky(context, e == null ? PETROL : e.sky, w, h, radius, sun, strip));
        write(card, R.id.widget_when, low < 30 ? "" : e == null ? context.getString(R.string.app_name) : when(e, now, 14, Typeface.BOLD, (room - beside) / letters), 1, Math.round(beside * dp));
        write(card, R.id.widget_title, title, lines, strip ? Math.round(beside * dp) : 0);
        write(card, R.id.widget_place, place, 1, 0);
        write(card, R.id.widget_note, note, 1, 0);
        card.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, size);
        card.setOnClickPendingIntent(R.id.widget_card, Widgets.open(context, e == null ? "/dashboard" : e.link));

        card.setViewVisibility(R.id.widget_answers, under ? View.VISIBLE : View.GONE);
        card.setViewVisibility(R.id.widget_beside, side ? View.VISIBLE : View.GONE);
        if (under) {
            boolean three = w >= 50 + 175 * letters;
            float button = three ? (w - 44) / 3f : (w - 38) / 2f;
            word(context, card, R.id.widget_yes, e, Widgets.YES, wide(e.yes, 14, "sans-serif", Typeface.BOLD) * letters > button - 10 ? "Sì" : e.yes);
            word(context, card, R.id.widget_no, e, Widgets.NO, "No");
            card.setViewVisibility(R.id.widget_maybe, three ? View.VISIBLE : View.GONE);
            if (three) word(context, card, R.id.widget_maybe, e, Widgets.MAYBE, "Forse");
        }
        if (side) {
            sign(context, card, R.id.widget_beside_yes, e, Widgets.YES);
            sign(context, card, R.id.widget_beside_no, e, Widgets.NO);
        }
        return card;
    }

    /** Se in una scheda alta `h` i pulsanti stanno sotto l'evento. */
    private static boolean below(int h, float letters) {
        return h >= 66 + 46 * letters;
    }

    /** Un pulsante sul cielo: chiaro e pieno quando è la risposta data. */
    private static void word(Context context, RemoteViews card, int id, WidgetJob.Next e, String answer, String label) {
        boolean on = e.said(answer);
        card.setTextViewText(id, label);
        card.setTextColor(id, on ? e.sky : Color.WHITE);
        card.setInt(id, "setBackgroundResource", on ? R.drawable.widget_pill_on : R.drawable.widget_pill);
        card.setContentDescription(id, label + (on ? ", scelto: " : ": ") + e.title);
        card.setOnClickPendingIntent(id, Widgets.answer(context, e, answer));
    }

    private static void sign(Context context, RemoteViews card, int id, WidgetJob.Next e, String answer) {
        Widgets.choice(context, card, id, e, answer);
        card.setImageViewResource(id, answer.equals(Widgets.YES) ? R.drawable.widget_check : R.drawable.widget_cross);
        card.setInt(id, "setColorFilter", e.said(answer) ? e.sky : Color.WHITE);
        card.setInt(id, "setBackgroundResource", e.said(answer) ? R.drawable.widget_pill_on : R.drawable.widget_pill);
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

    /** La forma più lunga che ci sta: "Sab 2 gen, 18:00–23:00", "Sab 2 gen, 18:00", "Sab 2, 18:00", "Sab 2 gen". */
    static String when(WidgetJob.Next e, LocalDateTime now, int size, int style, float room) {
        LocalDate today = now.toLocalDate();
        String near = e.day.isBefore(today) ? "In corso" : e.day.equals(today) ? "Oggi" : e.day.equals(today.plusDays(1)) ? "Domani" : null;
        String day = near != null ? near : Widgets.text(e.day, "EEE d MMM");
        String brief = near != null || !e.day.isBefore(today.plusDays(28)) ? day : Widgets.text(e.day, "EEE d"); // il mese si toglie solo se è chiaro qual è
        String[] ways = e.day.isBefore(today) ? new String[] { day + at(e.during), day } : new String[] { day + at(e.hours), day + at(e.time), brief + at(e.time), day };
        for (String way : ways) if (wide(way, size, "sans-serif", style) <= room) return way;
        return day;
    }

    private static String at(String time) {
        return time.isEmpty() ? "" : ", " + time;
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
        if (sun > 0) canvas.drawCircle(w - sun - 16, strip ? h * .46f : sun + 10, sun, paint);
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
}
