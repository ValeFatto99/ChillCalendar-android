package com.chillcalendar.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * Il calendario nella schermata Home: il mese intero, con le feste e un pallino per
 * ogni evento, e sotto quelli in arrivo se c'è spazio. È la griglia dell'agenda dell'app.
 *
 * Il calendario c'è sempre, anche senza rete o senza account; i pallini li porta WidgetJob.
 */
public class MonthWidget extends AppWidgetProvider {

    private static final String TURN = "com.chillcalendar.app.TURN_MONTH";
    /** Di quanti mesi si può andare indietro e avanti: il sito manda i pallini di questi (/api/widget). */
    private static final int BACK = 1, AHEAD = 12;
    private static final int[] DOTS = { R.id.widget_dot_1, R.id.widget_dot_2, R.id.widget_dot_3, R.id.widget_dot_4 };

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
    public void onDeleted(Context context, int[] ids) {
        SharedPreferences.Editor edit = turned(context).edit();
        for (int id : ids) edit.remove("" + id);
        edit.apply();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!TURN.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        Uri to = intent.getData(); // turn://2027-01/42
        if (to == null || to.getLastPathSegment() == null) return;
        turned(context).edit().putString(to.getLastPathSegment(), to.getAuthority() + " " + LocalDate.now()).apply();
        Widgets.draw(context);
    }

    /* ── Il mese scelto con le frecce ──────────────────────────────────── */

    private static SharedPreferences turned(Context context) {
        return context.getSharedPreferences("widget_month", Context.MODE_PRIVATE);
    }

    /** Vale fino a mezzanotte: il giorno dopo il calendario torna da solo al mese in corso. */
    static YearMonth month(Context context, int id, LocalDate today) {
        String[] kept = turned(context).getString("" + id, "").split(" ");
        return kept.length == 2 && kept[1].equals(today.toString()) ? YearMonth.parse(kept[0]) : YearMonth.from(today);
    }

    private static PendingIntent turn(Context context, int id, YearMonth to) {
        Intent intent = new Intent(TURN, new Uri.Builder().scheme("turn").authority(to.toString()).appendPath("" + id).build(), context, MonthWidget.class);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* ── Quello che ci sta in uno spazio di `w` × `h` dp ───────────────── */

    static RemoteViews view(Context context, int id, List<WidgetJob.Next> coming, LocalDateTime now, int w, int h) {
        if (w <= 0 || h <= 0) { // non tutte le schermate Home lo dicono subito
            w = 250;
            h = 280;
        }
        float letters = Widgets.letters(context);
        LocalDate today = now.toLocalDate();
        YearMonth month = month(context, id, today), current = YearMonth.from(today);
        LocalDate first = month.atDay(1).minusDays(month.atDay(1).getDayOfWeek().getValue() - 1);
        int weeks = (int) (ChronoUnit.DAYS.between(first, month.atEndOfMonth()) / 7) + 1;

        // Prima il mese, poi gli eventi in arrivo con lo spazio che resta.
        float grid = h - 16 - 36 - 16 * letters;
        int line = Widgets.line(context), rows = coming == null ? 0 : Math.max(0, Math.min(coming.size(), (int) ((grid - weeks * Math.max(38, 32 * letters) - 6) / line)));
        float cell = (grid - (rows > 0 ? rows * line + 6 : 0)) / weeks;
        float size = Math.max(9, Math.min(15, (cell - 5 - under(cell)) * .62f / letters)); // il numero, sopra i pallini

        int air = Math.round(Math.max(0, (cell - 44) / 2) * context.getResources().getDisplayMetrics().density);

        RemoteViews whole = new RemoteViews(context.getPackageName(), R.layout.widget_month);
        whole.setTextViewText(R.id.widget_month, Widgets.text(month.atDay(1), month.getYear() == today.getYear() ? "MMMM" : "MMMM yyyy"));
        whole.setContentDescription(R.id.widget_month, month.equals(current) ? "Apri l'agenda" : "Torna al mese in corso");
        whole.setOnClickPendingIntent(R.id.widget_month, month.equals(current) ? Widgets.open(context, "/agenda") : turn(context, id, current));
        arrow(context, whole, R.id.widget_before, id, month.minusMonths(1), !month.minusMonths(1).isBefore(current.minusMonths(BACK)));
        arrow(context, whole, R.id.widget_after, id, month.plusMonths(1), !month.plusMonths(1).isAfter(current.plusMonths(AHEAD)));

        Map<String, int[]> dots = WidgetJob.days(context);
        whole.removeAllViews(R.id.widget_weeks);
        for (int i = 0; i < weeks; i++) {
            RemoteViews week = new RemoteViews(context.getPackageName(), R.layout.widget_week);
            week.removeAllViews(R.id.widget_week);
            week.setViewPadding(R.id.widget_week, 0, air, 0, air);
            for (int d = 0; d < 7; d++) {
                LocalDate day = first.plusDays(i * 7L + d);
                week.addView(R.id.widget_week, day(context, day, YearMonth.from(day).equals(month), day.equals(today), dots.get(day.toString()), size, cell));
            }
            whole.addView(R.id.widget_weeks, week);
        }

        whole.setViewVisibility(R.id.widget_rows, rows > 0 ? View.VISIBLE : View.GONE);
        whole.removeAllViews(R.id.widget_rows);
        for (int i = 0; i < rows; i++) whole.addView(R.id.widget_rows, Widgets.row(context, coming.get(i), now, w - 16));
        return whole;
    }

    private static void arrow(Context context, RemoteViews whole, int view, int id, YearMonth to, boolean there) {
        whole.setViewVisibility(view, there ? View.VISIBLE : View.INVISIBLE);
        if (there) whole.setOnClickPendingIntent(view, turn(context, id, to));
    }

    /** Quanto spazio lasciare sotto i pallini, perché si capisca di che giorno sono. */
    private static float under(float cell) {
        return Math.max(0, Math.min(6, (cell - 26) * .4f));
    }

    private static RemoteViews day(Context context, LocalDate day, boolean inside, boolean today, int[] dots, float size, float high) {
        String feast = Feasts.name(day);
        // Un disegno per tipo di giorno: i colori stanno lì, così seguono da soli il tema chiaro o scuro.
        RemoteViews cell = new RemoteViews(context.getPackageName(),
            !inside ? R.layout.widget_day_out : today ? R.layout.widget_day_today : feast != null || day.getDayOfWeek() == DayOfWeek.SUNDAY ? R.layout.widget_day_feast : R.layout.widget_day);
        cell.setTextViewText(R.id.widget_number, "" + day.getDayOfMonth());
        cell.setTextViewTextSize(R.id.widget_number, TypedValue.COMPLEX_UNIT_SP, size);
        for (int i = 0; i < DOTS.length && dots != null && i < dots.length; i++) {
            cell.setViewVisibility(DOTS[i], View.VISIBLE);
            cell.setInt(DOTS[i], "setColorFilter", dots[i]);
            if (!inside) cell.setInt(DOTS[i], "setImageAlpha", 110);
        }
        cell.setViewPadding(R.id.widget_day, 0, 0, 0, Math.round(under(high) * context.getResources().getDisplayMetrics().density));
        cell.setContentDescription(R.id.widget_day, Widgets.text(day, "EEEE d MMMM") + (feast != null ? ", " + feast : "") + (dots != null ? ", con eventi" : ""));
        cell.setOnClickPendingIntent(R.id.widget_day, Widgets.open(context, "/agenda?giorno=" + day));
        return cell;
    }
}
