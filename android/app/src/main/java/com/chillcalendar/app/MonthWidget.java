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
import com.chillcalendar.app.Widgets.Pen;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Il calendario nella schermata Home: il mese intero, con le feste e un pallino per ogni
 * evento, come nell'agenda dell'app, e sotto le schede dei prossimi. Toccando un giorno
 * le schede diventano le sue, e il mese non si muove; toccandolo ancora si apre l'app.
 *
 * Il calendario c'è sempre, anche senza rete o senza account; gli eventi li porta WidgetJob.
 */
public class MonthWidget extends AppWidgetProvider {

    private static final String SHOW = "com.chillcalendar.app.SHOW_MONTH";
    /** Di quanti mesi si può andare indietro e avanti: il sito manda gli eventi di questi (/api/widget). */
    private static final int BACK = 1, AHEAD = 12;
    /** Dopo quanti minuti torna da solo a oggi: chi lo riguarda più tardi vuole sapere cosa c'è adesso. */
    private static final int KEPT = 15;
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
        SharedPreferences.Editor edit = kept(context).edit();
        for (int id : ids) edit.remove("" + id);
        edit.apply();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!SHOW.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        Uri to = intent.getData(); // show://2027-01/42?day=2027-01-06
        if (to == null || to.getLastPathSegment() == null) return;
        kept(context).edit().putString(to.getLastPathSegment(), to.getAuthority() + " " + to.getQueryParameter("day") + " " + LocalDateTime.now()).apply();
        Widgets.draw(context);
    }

    /* ── Il mese e il giorno scelti ────────────────────────────────────── */

    static class Shown {

        YearMonth month;
        /** Null: nessun giorno in particolare. */
        LocalDate day;
        /** Quando torna a oggi; null se è già lì. */
        LocalDateTime until;
    }

    private static SharedPreferences kept(Context context) {
        return context.getSharedPreferences("widget_month", Context.MODE_PRIVATE);
    }

    static Shown shown(Context context, int id, LocalDateTime now) {
        Shown shown = new Shown();
        shown.month = YearMonth.from(now);
        String[] kept = kept(context).getString("" + id, "").split(" ");
        if (kept.length != 3) return shown;
        LocalDateTime at = LocalDateTime.parse(kept[2]);
        if (at.isAfter(now) || !at.plusMinutes(KEPT).isAfter(now)) return shown;
        shown.month = YearMonth.parse(kept[0]);
        if (!kept[1].equals("null")) shown.day = LocalDate.parse(kept[1]);
        shown.until = at.plusMinutes(KEPT);
        return shown;
    }

    private static PendingIntent show(Context context, int id, YearMonth month, LocalDate day) {
        Uri.Builder to = new Uri.Builder().scheme("show").authority(month.toString()).appendPath("" + id);
        if (day != null) to.appendQueryParameter("day", day.toString());
        return Widgets.tap(context, new Intent(SHOW, to.build(), context, MonthWidget.class));
    }

    /* ── Quello che ci sta in uno spazio di `w` × `h` dp ───────────────── */

    static RemoteViews view(Context context, int id, List<WidgetJob.Next> events, LocalDateTime now, int w, int h) {
        if (w <= 0 || h <= 0) { // non tutte le schermate Home lo dicono subito
            w = 300;
            h = 360;
        }
        LocalDate today = now.toLocalDate();
        Shown shown = shown(context, id, now);
        YearMonth month = shown.month, current = YearMonth.from(today);
        LocalDate first = month.atDay(1).minusDays(month.atDay(1).getDayOfWeek().getValue() - 1);
        int weeks = (int) (ChronoUnit.DAYS.between(first, month.atEndOfMonth()) / 7) + 1;

        // Prima il mese, poi le schede intere che ci stanno, o almeno una più bassa. Il posto lasciato alle schede
        // dipende solo dal mese: così toccando un giorno la griglia resta ferma.
        boolean out = events == null && WidgetJob.signedOut(context); // nell'app non c'è nessuno: al posto delle schede si dice cosa fare
        if (out) events = new ArrayList<>();
        if (out) shown.day = null;
        List<WidgetJob.Next> list = list(events, shown, now);
        float grid = h - 16 - 36 - Widgets.dp(context, 16), least = Math.max(27, Pen.BOLD.high(context, 13) + 10), room = grid - weeks * least - 28;
        float card = Widgets.full(context);
        int rows = events == null ? 0 : (int) ((room + 6) / (card + 6));
        if (rows == 0 && events != null && room >= Widgets.low(context)) {
            rows = 1;
            card = Math.min(card, room);
        }
        rows = Math.min(rows, most(events, month, first, weeks, now));
        if (rows == 0) shown.day = null; // senza schede non c'è niente da scegliere
        float cell = Math.min((grid - (rows > 0 ? 28 + rows * (card + 6) - 6 : 0)) / weeks, rows > 0 ? 50 : 1000);
        if (rows > 0) card = Math.min(card + 12, (grid - weeks * cell - 28 + 6) / rows - 6); // quello che avanza alla griglia
        float size = Math.max(9, Math.min(Widgets.dp(context, 16.5f), (Math.min(cell, 44) - over(cell) - 5 - under(cell)) * .66f)); // il numero, sopra i pallini
        int air = Widgets.px(context, Math.max(0, (cell - 44) / 2));

        RemoteViews whole = new RemoteViews(context.getPackageName(), R.layout.widget_month);
        String year = month.getYear() == today.getYear() ? "" : " " + month.getYear(), brief = Widgets.text(month.atDay(1), "MMM");
        whole.setTextViewText(R.id.widget_month_title, Widgets.fit(context, new String[] { Widgets.text(month.atDay(1), "MMMM") + year, brief + year, brief }, Pen.TITLE, 20, w - 16 - 88 - 14));
        for (int line : new int[] { R.id.widget_month_title, R.id.widget_list_title, R.id.widget_list_more }) // le loro righe sono alte 36 e 28dp
            whole.setTextViewTextSize(line, TypedValue.COMPLEX_UNIT_DIP, line == R.id.widget_month_title ? Math.min(30, Widgets.dp(context, 20)) : Math.min(23, Widgets.dp(context, line == R.id.widget_list_title ? 14.5f : 13.5f)));
        whole.setContentDescription(R.id.widget_month_title, month.equals(current) ? "Apri l'agenda" : "Torna al mese in corso");
        whole.setOnClickPendingIntent(R.id.widget_month_title, month.equals(current) ? Widgets.open(context, "/agenda") : show(context, id, current, null));
        arrow(context, whole, R.id.widget_before, id, month.minusMonths(1), !month.minusMonths(1).isBefore(current.minusMonths(BACK)));
        arrow(context, whole, R.id.widget_after, id, month.plusMonths(1), !month.plusMonths(1).isAfter(current.plusMonths(AHEAD)));

        whole.removeAllViews(R.id.widget_weeks);
        for (int i = 0; i < weeks; i++) {
            RemoteViews week = new RemoteViews(context.getPackageName(), R.layout.widget_week);
            week.removeAllViews(R.id.widget_week);
            week.setViewPadding(R.id.widget_week, 0, air, 0, air);
            for (int d = 0; d < 7; d++) {
                LocalDate day = first.plusDays(i * 7L + d);
                RemoteViews box = day(context, day, YearMonth.from(day).equals(month), day.equals(today), day.equals(shown.day), dots(events, day), size, cell);
                // Se c'è posto per le sue schede, il primo tocco le mostra e il secondo apre l'app; se no la apre subito.
                box.setOnClickPendingIntent(R.id.widget_day, rows == 0 || out || day.equals(shown.day) ? Widgets.open(context, "/agenda?giorno=" + day) : show(context, id, month, day));
                week.addView(R.id.widget_week, box);
            }
            whole.addView(R.id.widget_weeks, week);
        }

        whole.setViewVisibility(R.id.widget_list_head, rows > 0 ? View.VISIBLE : View.GONE);
        whole.setViewVisibility(R.id.widget_list, rows > 0 ? View.VISIBLE : View.GONE);
        whole.removeAllViews(R.id.widget_list);
        if (rows == 0) return whole;
        String agenda = shown.day != null ? "/agenda?giorno=" + shown.day : month.equals(current) ? "/agenda" : "/agenda?giorno=" + month.atDay(1);
        whole.setOnClickPendingIntent(R.id.widget_list_head, Widgets.open(context, agenda));
        whole.setTextViewText(R.id.widget_list_title, shown.day != null ? name(shown.day) : month.equals(current) ? context.getString(R.string.widget_coming) : "Eventi di " + Widgets.text(month.atDay(1), "MMMM").toLowerCase());
        Widgets.write(whole, R.id.widget_list_more, list.size() <= rows ? "" : list.size() == rows + 1 ? "e un altro" : "e altri " + (list.size() - rows));
        whole.setViewVisibility(R.id.widget_list_close, shown.day != null ? View.VISIBLE : View.GONE);
        if (shown.day != null) whole.setOnClickPendingIntent(R.id.widget_list_close, show(context, id, month, null));

        // Le schede che mancano lasciano il posto alle altre, che così dicono di più.
        float high = rows * (card + 6) - 6;
        whole.setInt(R.id.widget_list, "setMinimumHeight", Widgets.px(context, high));
        rows = Math.max(1, Math.min(rows, list.size()));
        card = Math.min((high + 6) / rows - 6, 3.7f * Widgets.full(context));
        float k = 1.3f; // in un giorno con poco da dire si scrive più grande, uguale in tutte
        for (int i = 0; i < rows && !list.isEmpty(); i++) k = Math.min(k, Widgets.scale(context, list.get(i), w - 16, card));
        for (int i = 0; i < rows; i++) {
            RemoteViews row = list.isEmpty() ? new RemoteViews(context.getPackageName(), R.layout.widget_none) : card(context, list.get(i), shown.day, now, w - 16, card, k);
            if (list.isEmpty()) {
                row.setInt(R.id.widget_none, "setMinHeight", Widgets.px(context, card));
                if (out) row.setTextViewText(R.id.widget_none, context.getString(R.string.widget_none_out));
                row.setOnClickPendingIntent(R.id.widget_none, Widgets.open(context, agenda));
            }
            RemoteViews box = new RemoteViews(context.getPackageName(), R.layout.widget_box);
            box.removeAllViews(R.id.widget_box);
            box.setViewPadding(R.id.widget_box, 0, i == 0 ? 0 : Widgets.px(context, 6), 0, 0);
            box.addView(R.id.widget_box, row);
            whole.addView(R.id.widget_list, box);
        }
        return whole;
    }

    private static RemoteViews card(Context context, WidgetJob.Next e, LocalDate day, LocalDateTime now, float w, float h, float k) {
        return Widgets.card(context, e, day != null ? Widgets.hours(e, day) : Widgets.when(e, now), w, h, k);
    }

    /** Gli eventi da scrivere sotto: del giorno scelto, del mese scelto, o se no i prossimi. */
    private static List<WidgetJob.Next> list(List<WidgetJob.Next> events, Shown shown, LocalDateTime now) {
        if (events == null || shown.day == null && shown.month.equals(YearMonth.from(now))) return Widgets.coming(events, now);
        List<WidgetJob.Next> list = new ArrayList<>();
        for (WidgetJob.Next e : events) if (shown.day != null ? e.on(shown.day) : in(e, shown.month)) list.add(e);
        if (shown.day != null) list.sort(Comparator.comparing(e -> !e.time.isEmpty())); // chi dura tutto il giorno, in cima
        return list;
    }

    private static boolean in(WidgetJob.Next e, YearMonth month) {
        return !e.day.isAfter(month.atEndOfMonth()) && !e.last.isBefore(month.atDay(1));
    }

    /** Quante schede possono servire: per il giorno più pieno di quelli in vista, o per l'elenco. Almeno una. */
    private static int most(List<WidgetJob.Next> events, YearMonth month, LocalDate first, int weeks, LocalDateTime now) {
        Shown shown = new Shown();
        shown.month = month;
        int most = Math.max(1, list(events, shown, now).size());
        if (events != null) for (int i = 0; i < weeks * 7; i++) {
            LocalDate day = first.plusDays(i);
            int busy = 0;
            for (WidgetJob.Next e : events) if (e.on(day)) busy++;
            most = Math.max(most, busy);
        }
        return most;
    }

    /** I colori degli eventi di quel giorno, uno per pallino. */
    private static List<Integer> dots(List<WidgetJob.Next> events, LocalDate day) {
        List<Integer> dots = new ArrayList<>();
        if (events != null) for (WidgetJob.Next e : events) if (e.on(day) && dots.size() < DOTS.length) dots.add(e.color);
        return dots;
    }

    /** "Venerdì 25 dicembre, Natale" */
    private static String name(LocalDate day) {
        String feast = Feasts.name(day);
        return Widgets.text(day, "EEEE d MMMM") + (feast != null ? ", " + feast : "");
    }

    private static void arrow(Context context, RemoteViews whole, int view, int id, YearMonth to, boolean there) {
        whole.setViewVisibility(view, there ? View.VISIBLE : View.INVISIBLE);
        if (there) whole.setOnClickPendingIntent(view, show(context, id, to, null));
    }

    /** Quanto spazio lasciare sopra il numero e sotto i pallini, perché si capisca di che giorno sono. */
    private static float over(float cell) {
        return Math.max(0, Math.min(3, (cell - 26) * .4f));
    }

    private static float under(float cell) {
        return Math.max(0, Math.min(6, (cell - 26) * .4f));
    }

    private static RemoteViews day(Context context, LocalDate day, boolean inside, boolean today, boolean chosen, List<Integer> dots, float size, float high) {
        // Un disegno per tipo di giorno: i colori stanno lì, così seguono da soli il tema chiaro o scuro.
        RemoteViews cell = new RemoteViews(context.getPackageName(),
            today ? R.layout.widget_day_today : chosen ? R.layout.widget_day_chosen : !inside ? R.layout.widget_day_out
                : Feasts.name(day) != null || day.getDayOfWeek() == DayOfWeek.SUNDAY ? R.layout.widget_day_feast : R.layout.widget_day);
        cell.setTextViewText(R.id.widget_day_number, "" + day.getDayOfMonth());
        cell.setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_DIP, size);
        for (int i = 0; i < dots.size(); i++) {
            cell.setViewVisibility(DOTS[i], View.VISIBLE);
            cell.setInt(DOTS[i], "setColorFilter", dots.get(i));
            if (!inside) cell.setInt(DOTS[i], "setImageAlpha", 110);
        }
        cell.setViewPadding(R.id.widget_day, 0, Widgets.px(context, over(high)), 0, Widgets.px(context, under(high)));
        cell.setContentDescription(R.id.widget_day, name(day) + (dots.isEmpty() ? "" : ", con eventi") + (chosen ? ", scelto: apri nell'agenda" : ""));
        return cell;
    }
}
