package com.chillcalendar.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Quello che i due widget, NextWidget e MonthWidget, hanno in comune. */
final class Widgets {

    static final String REDRAW = "com.chillcalendar.app.REDRAW_WIDGET", ANSWER = "com.chillcalendar.app.ANSWER";
    static final String YES = "accepted", MAYBE = "maybe", NO = "declined", WAITING = "waiting";

    /** Il disegno di un widget in uno spazio di `w` × `h` dp. */
    interface Drawing {
        RemoteViews at(int id, int w, int h);
    }

    static int[] ids(Context context, Class<? extends AppWidgetProvider> which) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, which));
    }

    static boolean any(Context context) {
        return ids(context, NextWidget.class).length + ids(context, MonthWidget.class).length > 0;
    }

    /** Ridisegna tutti i widget con gli ultimi dati arrivati. Uno alla volta: se no potrebbe restare il disegno più vecchio. */
    static synchronized void draw(Context context) {
        if (!any(context)) return;
        LocalDateTime now = LocalDateTime.now();
        List<WidgetJob.Next> events = WidgetJob.events(context, now);
        draw(context, NextWidget.class, (id, w, h) -> NextWidget.view(context, events, now, w, h));
        draw(context, MonthWidget.class, (id, w, h) -> MonthWidget.view(context, id, events, now, w, h));

        // "Oggi" cambia a mezzanotte; prima, se un evento finisce, una risposta appena data può andare via o il calendario torna a oggi.
        LocalDateTime next = now.toLocalDate().plusDays(1).atStartOfDay();
        if (events != null) for (WidgetJob.Next e : events) {
            if (!e.over(now) && e.ends.isBefore(next)) next = e.ends.plusMinutes(1);
            if (e.until != null && e.until.isBefore(next)) next = e.until;
        }
        for (int id : ids(context, MonthWidget.class)) {
            LocalDateTime back = MonthWidget.shown(context, id, now).until;
            if (back != null && back.isBefore(next)) next = back;
        }
        // Senza svegliare il telefono: se dorme, si ridisegna quando lo si riprende in mano.
        context.getSystemService(AlarmManager.class).setWindow(
            AlarmManager.RTC, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10 * 60_000,
            PendingIntent.getBroadcast(context, 0, new Intent(REDRAW, null, context, NextWidget.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
        );
    }

    private static void draw(Context context, Class<? extends AppWidgetProvider> which, Drawing drawing) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : ids(context, which)) {
            Bundle size = manager.getAppWidgetOptions(id);
            manager.updateAppWidget(id, new RemoteViews(
                drawing.at(id, size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), // telefono sdraiato
                drawing.at(id, size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)) // e in piedi
            ));
        }
    }

    /** Quelli non ancora finiti, dal più vicino. */
    static List<WidgetJob.Next> coming(List<WidgetJob.Next> events, LocalDateTime now) {
        List<WidgetJob.Next> coming = new ArrayList<>();
        if (events != null) for (WidgetJob.Next e : events) if (!e.over(now)) coming.add(e);
        return coming;
    }

    /* ── La scheda di un evento ────────────────────────────────────────── */

    /** L'altezza giusta di una scheda con tre righe, e la più bassa in cui se ne leggono due. */
    static float full(Context context) {
        return full(context, 1);
    }

    static float low(Context context) {
        return Pen.BOLD.high(context, TITLE) + Pen.PLAIN.high(context, SMALL) + 2 + 12;
    }

    /** I caratteri di una scheda. Dove `k` è più di 1 sono grandi `k` volte tanto. */
    private static final float TITLE = 16.5f, SMALL = 13.5f;

    private static float full(Context context, float k) {
        return Pen.BOLD.high(context, TITLE * k) + 2 * Pen.PLAIN.high(context, SMALL * k) + 4 + 15;
    }

    /** Una riga in più. */
    private static float line(Context context, float k) {
        return Pen.PLAIN.high(context, SMALL * k) + 2;
    }

    /** Quanto si può scrivere in grande in una scheda larga `w` e alta `h`, dicendo tutto: anche i nomi e l'indirizzo. */
    static float scale(Context context, WidgetJob.Next e, float w, float h) {
        for (float k = 1.3f; k > 1.01f; k -= .05f) {
            float room = room(context, e, w), all = full(context, k);
            if (e.where.length > 0) all += Math.min(2, Pen.PLAIN.lines(context, e.where[0], SMALL * k, room)) * line(context, k);
            if (e.who.length > 0 && !e.voting) all += Math.min(2, Pen.PLAIN.lines(context, e.who[0], SMALL * k, room)) * line(context, k);
            if (all <= h) return k;
        }
        return 1;
    }

    /** Se nella scheda c'è posto per rispondere, e quanto ne resta di fianco per le parole. */
    private static boolean asks(Context context, WidgetJob.Next e, float w) {
        return e.asks() && w >= 150 + dp(context, 85);
    }

    private static int state(Context context, WidgetJob.Next e, float w) {
        if (e.personal || asks(context, e, w)) return 0;
        return e.asks() ? R.drawable.widget_asks : e.status.equals(YES) ? R.drawable.widget_in : e.status.equals(WAITING) ? R.drawable.widget_waiting : 0;
    }

    private static float room(Context context, WidgetJob.Next e, float w) {
        return w - 26 - (asks(context, e, w) ? 92 : state(context, e, w) != 0 ? 38 : 0);
    }

    /**
     * Cosa, quando, dove, per quale gruppo e in quanti siete. Più alta del solito dice anche i nomi e l'indirizzo.
     * A un invito si risponde da qui. `when` va dalla forma più lunga alla più corta; `k` è quanto si scrive in grande.
     */
    static RemoteViews card(Context context, WidgetJob.Next e, String[] when, float w, float h, float k) {
        RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.widget_card);
        boolean asks = asks(context, e, w), three = h >= full(context) - 8;
        int state = state(context, e, w);
        float room = room(context, e, w), small = SMALL * k;

        card.setInt(R.id.widget_card, "setMinimumHeight", px(context, h));
        card.setInt(R.id.widget_tint, "setColorFilter", e.color);
        card.setInt(R.id.widget_tint, "setImageAlpha", 48);
        card.setTextViewText(R.id.widget_card_title, e.title);
        card.setTextViewTextSize(R.id.widget_card_title, TypedValue.COMPLEX_UNIT_SP, TITLE * k);
        for (int id : new int[] { R.id.widget_card_line, R.id.widget_card_where, R.id.widget_card_who, R.id.widget_card_brief, R.id.widget_card_group, R.id.widget_card_coming })
            card.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, small);
        // Ogni riga in più ha il suo uso: prima i nomi, poi l'indirizzo, poi quello che non è entrato in una riga sola.
        int more = three ? (int) ((h - full(context, k)) / line(context, k)) : 0;
        boolean names = more > 0 && e.who.length > 0 && !e.voting, address = more > (names ? 1 : 0) && e.where.length > 0;
        more -= (names ? 1 : 0) + (address ? 1 : 0);
        more -= write(context, card, R.id.widget_card_who, names ? e.who : NONE, small, room, 1 + Math.min(1, more));
        write(context, card, R.id.widget_card_where, address ? e.where : NONE, small, room, 1 + Math.min(1, more));
        write(card, R.id.widget_card_line, !three ? "" : address ? fit(context, when, Pen.PLAIN, small, room) : with(context, when, e.voting ? "date da votare" : e.place, small, room));
        write(card, R.id.widget_card_brief, three ? "" : fit(context, when, Pen.PLAIN, small, Math.max(room * .55f, room - 8 - Pen.BOLD.wide(context, e.group, small))));
        card.setTextViewText(R.id.widget_card_group, e.group);
        paint(context, card, R.id.widget_card_group, e.color);
        boolean coming = three && !names && e.coming > 0 && !e.voting; // in due righe non ha posto
        write(card, R.id.widget_card_coming, coming ? "" + e.coming : "");
        card.setViewVisibility(R.id.widget_card_people, coming ? View.VISIBLE : View.GONE);
        if (coming) card.setContentDescription(R.id.widget_card_coming, "Ci sono in " + e.coming);
        card.setOnClickPendingIntent(R.id.widget_card, open(context, e.link));

        card.setViewVisibility(R.id.widget_card_state, state != 0 ? View.VISIBLE : View.GONE);
        if (state != 0) {
            card.setImageViewResource(R.id.widget_card_state, state);
            card.setContentDescription(R.id.widget_card_state, state == R.drawable.widget_in ? "Ci sei" : e.note);
        }
        choice(context, card, R.id.widget_card_yes, e, YES, asks);
        choice(context, card, R.id.widget_card_no, e, NO, asks);
        return card;
    }

    private static final String[] NONE = {};

    /** Scrive la forma più lunga che sta in `lines` righe, e dice quante ne ha usate oltre la prima. */
    private static int write(Context context, RemoteViews card, int id, String[] ways, float size, float room, int lines) {
        String one = fit(context, ways, Pen.PLAIN, size, room), all = lines > 1 && !one.isEmpty() && !one.equals(ways[0]) ? fit(context, ways, Pen.PLAIN, size, room, lines) : one;
        write(card, id, all);
        card.setInt(id, "setMaxLines", all.equals(one) ? 1 : lines);
        return all.equals(one) ? 0 : lines - 1;
    }

    /** "20:30–23:00, Trattoria da Gigi": l'orario si accorcia prima del luogo, che se mai si taglia in fondo. */
    private static String with(Context context, String[] when, String place, float size, float room) {
        if (place.isEmpty()) return fit(context, when, Pen.PLAIN, size, room);
        for (String way : when) if (Pen.PLAIN.wide(context, way + ", " + place, size) <= room) return way + ", " + place;
        String way = fit(context, when, Pen.PLAIN, size, room);
        return room - Pen.PLAIN.wide(context, way, size) > 60 ? way + ", " + place : way;
    }

    /* ── Rispondere a un invito ────────────────────────────────────────── */

    /** Un pulsante tondo, "sì" o "no", per dove non c'è posto per le parole. */
    static void choice(Context context, RemoteViews view, int id, WidgetJob.Next e, String answer, boolean there) {
        view.setViewVisibility(id, there ? View.VISIBLE : View.GONE);
        if (!there) return;
        boolean yes = answer.equals(YES), on = e.said(answer);
        view.setImageViewResource(id, yes ? (on ? R.drawable.widget_yes_on : R.drawable.widget_yes) : on ? R.drawable.widget_no_on : R.drawable.widget_no);
        view.setContentDescription(id, (yes ? e.yes : "No") + (on ? ", scelto: " : ": ") + e.title);
        view.setOnClickPendingIntent(id, answer(context, e, answer));
    }

    static PendingIntent answer(Context context, WidgetJob.Next e, String answer) {
        // L'indirizzo distingue un pulsante dall'altro: senza, Android li crederebbe lo stesso.
        return tap(context, new Intent(ANSWER, new Uri.Builder().scheme("answer").authority(answer).appendPath(e.id).build(), context, NextWidget.class));
    }

    /** Un tocco che resta nella schermata Home. Ha la precedenza: chi tocca sta guardando. */
    static PendingIntent tap(Context context, Intent intent) {
        return PendingIntent.getBroadcast(context, 0, intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Come un link del sito toccato in un'altra app: l'interfaccia si apre su quella pagina. */
    static PendingIntent open(Context context, String link) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(WidgetJob.SITE + link), context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* ── Le parole ─────────────────────────────────────────────────────── */

    /** "Sab 2 gen, 18:00–23:00", "Sab 2 gen, 18:00", "Sab 2, 18:00". L'orario resta sempre. */
    static String[] when(WidgetJob.Next e, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (e.day.isBefore(today) && !e.over(now)) return new String[] { join("In corso", e.during), "In corso" };
        String near = e.day.equals(today) ? "Oggi" : e.day.equals(today.plusDays(1)) ? "Domani" : null, day = near != null ? near : text(e.day, "EEE d MMM");
        boolean clear = near == null && e.day.isAfter(today) && e.day.isBefore(today.plusDays(28)); // il mese si toglie solo se è chiaro qual è
        return new String[] { join(day, e.hours), join(day, e.time), join(clear ? text(e.day, "EEE d") : day, e.time) };
    }

    /** Sotto a un giorno già scritto basta l'orario; se è cominciato prima, fino a quando dura. */
    static String[] hours(WidgetJob.Next e, LocalDate day) {
        if (e.day.isBefore(day)) return new String[] { big(e.during), "Continua" };
        return e.time.isEmpty() ? new String[] { big(e.hours) } : new String[] { e.hours, e.time };
    }

    /** "Domani, 20:30", o una delle due se manca l'altra. */
    static String join(String day, String time) {
        return day.isEmpty() ? big(time) : time.isEmpty() ? day : day + ", " + time;
    }

    /** "Sab 2 gen", con la maiuscola. */
    static String text(LocalDate day, String pattern) {
        return big(day.format(DateTimeFormatter.ofPattern(pattern, Locale.ITALIAN)));
    }

    static String big(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(Locale.ITALIAN) + text.substring(1);
    }

    /** La prima forma che sta in una riga di `room` dp; se nessuna, l'ultima. */
    static String fit(Context context, String[] ways, Pen pen, float size, float room) {
        return fit(context, ways, pen, size, room, 1);
    }

    static String fit(Context context, String[] ways, Pen pen, float size, float room, int lines) {
        for (String way : ways) if (lines == 1 ? pen.wide(context, way, size) <= room : pen.lines(context, way, size, room) <= lines) return way;
        return ways.length == 0 ? "" : ways[ways.length - 1];
    }

    static void write(RemoteViews view, int id, String text) {
        view.setTextViewText(id, text);
        view.setViewVisibility(id, text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Una scritta nel colore di un gruppo, che si legga sul chiaro e sullo scuro. Prima di Android 12 non segue il tema: lì resta nera o bianca. */
    static void paint(Context context, RemoteViews view, int id, int color) {
        if (Build.VERSION.SDK_INT >= 31) view.setColorInt(id, "setTextColor", half(color, 0xFF0B2A2E), half(color, 0xFFE8F2F1));
    }

    /** Un colore dei nostri, che segue il tema del telefono quando può. */
    static void color(Context context, RemoteViews view, int id, int color) {
        if (Build.VERSION.SDK_INT >= 31) view.setColor(id, "setTextColor", color);
        else view.setTextColor(id, context.getColor(color));
    }

    private static int half(int a, int b) {
        return Color.rgb((Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2);
    }

    /** Per misurare una scritta prima di metterla nel widget: `size` in sp, il resto in dp. */
    static final class Pen {

        static final Pen PLAIN = new Pen("sans-serif", Typeface.NORMAL), BOLD = new Pen("sans-serif", Typeface.BOLD), TITLE = new Pen("sans-serif-condensed", Typeface.BOLD);
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        private Pen(String family, int style) {
            paint.setTypeface(Typeface.create(family, style));
        }

        /** Alla grandezza vera, come farà il widget: le lettere si arrotondano al pixel, e in scala i conti non tornano. */
        private TextPaint at(Context context, float size) {
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, context.getResources().getDisplayMetrics()));
            return paint;
        }

        float wide(Context context, String text, float size) {
            return at(context, size).measureText(text) / context.getResources().getDisplayMetrics().density + 1;
        }

        /** Una riga. */
        float high(Context context, float size) {
            Paint.FontMetricsInt line = at(context, size).getFontMetricsInt();
            return (line.descent - line.ascent) / context.getResources().getDisplayMetrics().density;
        }

        /** Quante righe servono, andando a capo tra le parole. */
        int lines(Context context, String text, float size, float room) {
            int width = Math.max(1, (int) (room * context.getResources().getDisplayMetrics().density) - 1);
            return StaticLayout.Builder.obtain(text, 0, text.length(), at(context, size), width).setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY).build().getLineCount();
        }
    }

    /* ── Attrezzi ──────────────────────────────────────────────────────── */

    /** Quanto è grande in dp una scritta di `sp`, per chi vuole i caratteri più grandi. */
    static float dp(Context context, float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.getResources().getDisplayMetrics()) / context.getResources().getDisplayMetrics().density;
    }

    static int px(Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private Widgets() {}
}
