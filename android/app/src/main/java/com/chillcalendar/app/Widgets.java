package com.chillcalendar.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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

    /** Ridisegna tutti i widget con gli ultimi dati arrivati. */
    static void draw(Context context) {
        if (!any(context)) return;
        LocalDateTime now = LocalDateTime.now();
        List<WidgetJob.Next> coming = WidgetJob.coming(context, now);
        draw(context, NextWidget.class, (id, w, h) -> NextWidget.view(context, coming, now, w, h));
        draw(context, MonthWidget.class, (id, w, h) -> MonthWidget.view(context, id, coming, now, w, h));

        // "Oggi" cambia a mezzanotte; prima, se un evento finisce o una risposta appena data può andare via.
        LocalDateTime next = now.toLocalDate().plusDays(1).atStartOfDay();
        if (coming != null) for (WidgetJob.Next e : coming) {
            if (e.ends.isBefore(next)) next = e.ends.plusMinutes(1);
            if (e.until != null && e.until.isBefore(next)) next = e.until;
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

    /* ── Le righe degli eventi dopo ────────────────────────────────────── */

    /** Quanto è alta una riga, in dp. */
    static int line(Context context) {
        return Math.round(Math.max(46, 33 * letters(context)));
    }

    /** Un evento in una riga larga `w` dp. Con abbastanza posto, a un invito si risponde da lì. */
    static RemoteViews row(Context context, WidgetJob.Next e, LocalDateTime now, int w) {
        float letters = letters(context);
        boolean asks = e.asks() && w >= 150 + 110 * letters;
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_row);
        row.setInt(R.id.widget_dot, "setColorFilter", e.color);
        row.setTextViewText(R.id.widget_row_title, e.title);
        row.setTextViewText(R.id.widget_row_when, NextWidget.when(e, now, 12, android.graphics.Typeface.NORMAL, (w - (asks ? 128 : 40)) / letters));
        row.setOnClickPendingIntent(R.id.widget_row, open(context, e.link));
        row.setViewVisibility(R.id.widget_row_answers, asks ? View.VISIBLE : View.GONE);
        if (asks) {
            choice(context, row, R.id.widget_row_yes, e, YES);
            choice(context, row, R.id.widget_row_no, e, NO);
        }
        return row;
    }

    /* ── Rispondere a un invito ────────────────────────────────────────── */

    /** Un pulsante tondo, "sì" o "no", per dove non c'è posto per le parole. */
    static void choice(Context context, RemoteViews view, int id, WidgetJob.Next e, String answer) {
        boolean yes = answer.equals(YES), on = e.said(answer);
        view.setImageViewResource(id, yes ? (on ? R.drawable.widget_yes_on : R.drawable.widget_yes) : on ? R.drawable.widget_no_on : R.drawable.widget_no);
        view.setContentDescription(id, (yes ? e.yes : "No") + (on ? ", scelto: " : ": ") + e.title);
        view.setOnClickPendingIntent(id, answer(context, e, answer));
    }

    static PendingIntent answer(Context context, WidgetJob.Next e, String answer) {
        // L'indirizzo distingue un pulsante dall'altro: senza, Android li crederebbe lo stesso.
        Intent intent = new Intent(ANSWER, new Uri.Builder().scheme("answer").authority(answer).appendPath(e.id).build(), context, NextWidget.class);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* ── Attrezzi ──────────────────────────────────────────────────────── */

    /** Come un link del sito toccato in un'altra app: l'interfaccia si apre su quella pagina. */
    static PendingIntent open(Context context, String link) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(WidgetJob.SITE + link), context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Quanto sono ingrandite le scritte, per chi le vuole più grandi. */
    static float letters(Context context) {
        return context.getResources().getConfiguration().fontScale;
    }

    static float outerRadius(Context context) {
        if (Build.VERSION.SDK_INT < 31) return 22;
        return context.getResources().getDimension(android.R.dimen.system_app_widget_background_radius) / context.getResources().getDisplayMetrics().density;
    }

    /** "Sab 2 gen", con la maiuscola. */
    static String text(LocalDate day, String pattern) {
        String text = day.format(DateTimeFormatter.ofPattern(pattern, Locale.ITALIAN));
        return text.substring(0, 1).toUpperCase(Locale.ITALIAN) + text.substring(1);
    }

    private Widgets() {}
}
