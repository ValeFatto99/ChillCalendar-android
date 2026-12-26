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
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import com.chillcalendar.app.Widgets.Pen;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Il prossimo evento nella schermata Home, come un biglietto: la data in grande sul cielo
 * del suo gruppo, e di fianco tutto il resto. A un invito si risponde da lì: Vengo, Forse,
 * No, come nell'app. Sotto, se c'è altezza, quelli dopo.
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

    static RemoteViews view(Context context, List<WidgetJob.Next> events, LocalDateTime now, int w, int h) {
        if (w <= 0 || h <= 0) { // non tutte le schermate Home lo dicono subito
            w = 300;
            h = 180;
        }
        List<WidgetJob.Next> coming = Widgets.coming(events, now);
        // Sotto il biglietto, ognuno nella sua scheda, quelli dopo: tanti quanti ce ne stanno interi.
        float card = Widgets.full(context), least = 26 + Pen.BOLD.high(context, 14) + Pen.TITLE.high(context, 25) + Pen.BOLD.high(context, 15) + 2 * Pen.PLAIN.high(context, 14.5f) + 9;
        if (w < WIDE) least += 48;
        if (!coming.isEmpty() && (coming.get(0).asks() || coming.get(0).voting)) least += 50;
        int rows = Math.max(0, Math.min(coming.size() - 1, (int) ((h - 10 - least) / (card - 5 + 6))));
        if (rows > 0) card = Math.min(card + 4, (h - 10 - least) / rows - 6);

        RemoteViews whole = new RemoteViews(context.getPackageName(), R.layout.widget_next);
        whole.removeAllViews(R.id.widget_ticket);
        whole.addView(R.id.widget_ticket, new Ticket(context, coming, events == null, now, w, rows > 0 ? h - 10 - rows * (card + 6) : h, rows > 0).view);
        whole.setViewVisibility(R.id.widget_rows, rows > 0 ? View.VISIBLE : View.GONE);
        whole.removeAllViews(R.id.widget_rows);
        for (int i = 1; i <= rows; i++) whole.addView(R.id.widget_rows, row(context, coming.get(i), now, w, card));
        return whole;
    }

    /** Sotto questa larghezza la data va in alto invece che di fianco. */
    private static final int WIDE = 230;

    private static RemoteViews row(Context context, WidgetJob.Next e, LocalDateTime now, float w, float high) {
        LocalDate today = now.toLocalDate(), day = e.day.isBefore(today) ? today : e.day;
        RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_row);
        boolean dated = w >= WIDE;
        row.setViewVisibility(R.id.widget_date, dated ? View.VISIBLE : View.GONE);
        row.setTextViewText(R.id.widget_weekday, day.equals(today) ? "oggi" : Widgets.text(day, "EEE").toLowerCase());
        row.setTextViewText(R.id.widget_number, "" + day.getDayOfMonth());
        row.setTextViewText(R.id.widget_month, Widgets.text(day, "MMM").toLowerCase());
        row.removeAllViews(R.id.widget_box);
        row.addView(R.id.widget_box, Widgets.card(context, e, dated ? Widgets.hours(e, day) : Widgets.when(e, now), w - (dated ? 64 : 16), high, 1));
        return row;
    }

    /* ── Il biglietto ──────────────────────────────────────────────────── */

    private static class Ticket {

        final RemoteViews view;
        private final Context context;
        private final LocalDateTime now;
        /** Il prossimo evento, e quello dopo ancora se non è già scritto sotto. Null: non c'è. */
        private final WidgetJob.Next e, then;
        private final boolean asks;
        /** Dove si è stretti in altezza: caratteri un po' più piccoli e meno margine. */
        private final boolean strip;

        Ticket(Context context, List<WidgetJob.Next> coming, boolean unknown, LocalDateTime now, float w, float h, boolean rows) {
            this.context = context;
            this.now = now;
            e = coming.isEmpty() ? null : coming.get(0);
            then = rows || coming.size() < 2 ? null : coming.get(1);
            asks = e != null && e.asks();

            boolean beside = w >= WIDE || w > h * (h < 100 ? 1.45f : 1.6f), act = asks || e != null && e.voting;
            float top = beside ? 0 : Math.max(40, Math.min(76, h * .3f)), line = beside ? 0 : Math.min(32, h * .32f);
            // Nel più piccolo la data in alto prende una riga sola: così c'è posto anche per il gruppo. Lo stesso, se serve, per i pulsanti.
            strip = h < (beside ? 100 : 122) || act && rest(h - top - 16, false) < 50 && rest(h - line - 12, true) >= 50;
            view = new RemoteViews(context.getPackageName(), beside ? R.layout.widget_ticket : R.layout.widget_ticket_narrow);
            float date = beside ? Math.max(48, Math.min(118, Math.min(w * (w < WIDE ? .31f : .35f), h * 1.1f))) : strip ? line : top;
            float left = !beside ? 13 : !strip ? 15 : w < WIDE ? 9 : 12, right = !beside ? 13 : !strip ? 14 : w < WIDE ? 5 : 10, edge = strip ? (h < 100 ? 4 : 6) : h < 150 || !beside ? 8 : 12;
            if (asks && beside && rest(h - 2 * edge, strip) < 50) { // i pulsanti vanno di fianco: se non ci stanno si stringe la data
                float spare = w - left - right - 97 - Widgets.dp(context, 75);
                if (spare >= 48) date = Math.min(date, spare);
            }
            view.setViewPadding(R.id.widget_details, px(left), px(edge), px(right), px(edge));
            view.setOnClickPendingIntent(R.id.widget_open, Widgets.open(context, e == null ? "/dashboard" : e.link));
            LocalDate today = now.toLocalDate(), day = e == null || e.day.isBefore(today) ? today : e.day; // di uno già in corso, il giorno di oggi
            view.setImageViewBitmap(R.id.widget_sky, date(context, day, e == null ? PETROL : e.sky, beside ? date : w, beside ? h : date, beside, rows));
            view.setContentDescription(R.id.widget_sky, Widgets.text(day, "EEEE d MMMM"));

            // Dove avanza spazio si scrive più grande, purché ci stia ancora tutto.
            String[] words = e != null ? null : unknown ? (WidgetJob.signedOut(context) ? new String[] { text(R.string.widget_sign_in), text(R.string.widget_sign_in_more) } : new String[] { text(R.string.widget_loading), "" })
                : new String[] { text(R.string.widget_free), text(R.string.widget_free_more) };
            for (int k = 13; !details(words, k / 10f, w - (beside ? date : 0) - left - right, h - (beside ? 0 : date) - 2 * edge); k--) {}
        }

        /** Quanto resta sotto le tre righe che servono sempre: il gruppo, il titolo e quando. */
        private float rest(float high, boolean strip) {
            return high - 2 - Pen.BOLD.high(context, strip ? 13 : 14.5f) - Pen.TITLE.high(context, strip ? 16 : 18) - Pen.BOLD.high(context, strip ? 14 : 15) - 3;
        }

        private String text(int id) {
            return context.getString(id);
        }

        private int px(float dp) {
            return Widgets.px(context, dp);
        }

        /**
         * Le righe di fianco alla data, con caratteri grandi `k` volte il normale: prima quello che serve di più,
         * poi il resto finché c'è altezza. Falso se così grandi non ci sta tutto, e si può ancora stringere.
         */
        private boolean details(String[] words, float k, float room, float high) {
            float big = strip ? 19 : 25 * k, least = strip ? 16 : 18, bold = strip ? (high < 60 ? 13.5f : 14) : 15 * k, small = strip ? (high < 60 ? 12.5f : 13) : 14.5f * k;
            boolean act = asks || e != null && e.voting;
            String title = e == null ? words[0] : e.title;
            // Il titolo e l'orario ci sono sempre: in una riga sola della Home, o con i caratteri giganti, si stringono loro.
            high -= 2; // gli arrotondamenti
            float tight = 1;
            while (tight > .4f && Pen.TITLE.high(context, least * tight) + (e != null ? Pen.BOLD.high(context, bold * tight) + 3 : 0) > high) tight -= .04f;
            if (tight < 1) {
                least = big = least * tight;
                bold *= tight;
            }
            float line = Pen.BOLD.high(context, bold) + 3, low = Pen.PLAIN.high(context, small) + 3;

            high -= Pen.TITLE.high(context, least) + (e != null ? line : 0);
            boolean group = e != null && high >= Pen.BOLD.high(context, small);
            if (group) high -= Pen.BOLD.high(context, small);
            boolean under = act && high >= 50, side = asks && !under && room >= 96 + Widgets.dp(context, 75);
            if (under) high -= 50;
            if (side) room -= 96;

            // Un titolo lungo va a capo, o si scrive un po' più piccolo, prima di tagliarlo: righe, dalla grandezza, alla grandezza.
            float spare = high + Pen.TITLE.high(context, least), size = 0, more = Math.min(big, 24 * k);
            float[][] ways = strip || tight < 1 ? new float[][] { { 1, big, least }, { 2, big, least }, { 1, least, 14 }, { 2, least, 14 } } : new float[][] { { 1, big, 20 }, { 2, more, 17 }, { 3, more, 17 } };
            int lines = 0;
            for (float[] way : ways) if (size == 0) {
                lines = (int) way[0];
                for (float s = way[1]; s >= way[2] && size == 0; s--) if (tall(s, lines) <= spare && Pen.TITLE.lines(context, title, s, room) <= lines) size = s;
            }
            boolean whole = size > 0;
            if (!whole) {
                size = least;
                lines = tall(size, 2) <= spare ? 2 : 1;
            }
            high = spare - tall(size, lines);

            String where = "", who = "", brief = "";
            int whereLines = 1, whoLines = 1;
            if (e != null) {
                if (e.where.length > 0 && high >= low) {
                    where = Widgets.fit(context, e.where, Pen.PLAIN, small, room);
                    high -= low;
                } else whole &= e.where.length == 0;
                if (e.who.length > 0 && !e.voting && high >= low) {
                    who = Widgets.fit(context, e.who, Pen.PLAIN, small, room);
                    high -= low;
                } else whole &= e.who.length == 0 || e.voting;
            }
            if (e == null && !words[1].isEmpty() && high >= low) { // tutta, o niente
                whereLines = Pen.PLAIN.lines(context, words[1], small, room);
                if (whereLines <= 2 && high >= low * whereLines) where = words[1];
            }
            boolean next = then != null && !act && room >= 165 && high >= 48;
            if (next) high -= 48;
            whole &= then == null || act || next || room < 165;
            if (!who.isEmpty() && !who.equals(e.who[0]) && high >= low - 3) {
                who = Widgets.fit(context, e.who, Pen.PLAIN, small, room, whoLines = 2);
                high -= low - 3;
            }
            if (e != null && !where.isEmpty() && !where.equals(e.where[0]) && high >= low - 3) {
                where = Widgets.fit(context, e.where, Pen.PLAIN, small, room, whereLines = 2);
                high -= low - 3;
            }
            boolean along = strip && where.isEmpty();
            String when = e == null ? "" : Widgets.fit(context, left(along, group), Pen.BOLD, bold, room);
            whole &= e == null ? !where.isEmpty() || words[1].isEmpty()
                : (who.isEmpty() || who.equals(e.who[0])) && (where.isEmpty() || where.equals(e.where[0])) && when.equals(Widgets.fit(context, left(along, group), Pen.BOLD, 15, room));
            if (k > 1 && !strip && (!whole || high < 0)) return false;

            write(R.id.widget_group, group ? e.group : "", small, 1);
            if (group) Widgets.paint(context, view, R.id.widget_group, e.color);
            write(R.id.widget_title, title, size, lines);
            write(R.id.widget_when, when, bold, 1);
            write(R.id.widget_where, where, small, whereLines);
            write(R.id.widget_who, who, small, whoLines);
            answers(under, side, room);
            then(next, room);
            return true;
        }

        /** Quanto è alto un titolo: tra una riga e l'altra c'è un po' meno spazio. */
        private float tall(float size, int lines) {
            return Pen.TITLE.high(context, size) * (1 + .9f * (lines - 1));
        }

        /**
         * Con la data già in grande basta quanto manca: "Domani, 20:30–23:00", "Tra 3 giorni, alle 21:00". Nel più
         * stretto resta l'orario, che altrove non c'è. Se c'è posto di fianco ci va anche il luogo, o il gruppo se non ha una riga sua.
         */
        private String[] left(boolean along, boolean group) {
            if (e.voting) return new String[] { "Date da votare", "Da votare" };
            long days = ChronoUnit.DAYS.between(now.toLocalDate(), e.day);
            String day = days < 0 ? "In corso" : days == 0 ? "Oggi" : days == 1 ? "Domani" : days <= 30 ? "Tra " + days + " giorni" : "", hours = days < 0 ? e.during : e.hours;
            List<String> ways = new ArrayList<>();
            String all = Widgets.join(day, hours.equals(e.time) && days > 1 && days <= 30 ? "alle " + hours : hours);
            if (!group) ways.add(all + ", " + e.group);
            else if (along) for (String place : e.where) ways.add(all + ", " + place);
            ways.add(all);
            if (days >= 0 && !e.time.isEmpty()) {
                ways.add(Widgets.join(day, e.time));
                ways.add("Alle " + e.time);
                ways.add(e.time);
            } else ways.add(day.isEmpty() ? all : day);
            return ways.toArray(new String[0]);
        }

        private void write(int id, String text, float size, int lines) {
            Widgets.write(view, id, text);
            view.setInt(id, "setMaxLines", lines);
            view.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, size);
        }

        private void answers(boolean under, boolean side, float room) {
            view.setViewVisibility(R.id.widget_answers, under ? View.VISIBLE : View.GONE);
            Widgets.choice(context, view, R.id.widget_beside_yes, e, Widgets.YES, side);
            Widgets.choice(context, view, R.id.widget_beside_no, e, Widgets.NO, side);
            if (!under) return;
            float vengo = Pen.BOLD.wide(context, "Vengo", 14) + 12;
            boolean three = asks && room >= 3 * vengo + 14;
            view.setViewVisibility(R.id.widget_maybe, three ? View.VISIBLE : View.GONE);
            view.setViewVisibility(R.id.widget_no, asks ? View.VISIBLE : View.GONE);
            if (!asks) { // si vota nell'app
                view.setTextViewText(R.id.widget_yes, e.status.isEmpty() ? "Vota la data" : "Guarda i voti");
                view.setInt(R.id.widget_yes, "setBackgroundResource", R.drawable.widget_answer);
                view.setOnClickPendingIntent(R.id.widget_yes, Widgets.open(context, e.link));
                return;
            }
            float button = three ? (room - 14) / 3 : (room - 7) / 2;
            answer(R.id.widget_yes, Widgets.YES, Pen.BOLD.wide(context, e.yes, 14) > button - 8 ? "Sì" : e.yes, R.drawable.widget_answer_yes);
            answer(R.id.widget_maybe, Widgets.MAYBE, "Forse", R.drawable.widget_answer_maybe);
            answer(R.id.widget_no, Widgets.NO, "No", R.drawable.widget_answer_no);
        }

        /** Un pulsante: del suo colore quando è la risposta data. */
        private void answer(int id, String answer, String label, int said) {
            boolean on = e.said(answer);
            view.setTextViewText(id, label);
            if (on) Widgets.color(context, view, id, R.color.widget_surface);
            view.setInt(id, "setBackgroundResource", on ? said : R.drawable.widget_answer);
            view.setContentDescription(id, label + (on ? ", scelto: " : ": ") + e.title);
            view.setOnClickPendingIntent(id, Widgets.answer(context, e, answer));
        }

        private void then(boolean there, float room) {
            view.setViewVisibility(R.id.widget_then, there ? View.VISIBLE : View.GONE);
            if (!there) return;
            long days = ChronoUnit.DAYS.between(now.toLocalDate(), then.day);
            String day = days <= 0 ? "oggi" : days == 1 ? "domani" : Widgets.text(then.day, days < 28 ? "EEE d" : "EEE d MMM").toLowerCase();
            view.setTextViewText(R.id.widget_then_title, then.title);
            view.setTextViewText(R.id.widget_then_day, day);
            // "Poi" lascia il posto a un titolo che se no si taglierebbe
            room -= 22 + 7 + 7 + Pen.PLAIN.wide(context, text(R.string.widget_then), 14) + Pen.PLAIN.wide(context, day, 14);
            view.setViewVisibility(R.id.widget_then_word, Pen.BOLD.wide(context, then.title, 14) > room ? View.GONE : View.VISIBLE);
            view.setOnClickPendingIntent(R.id.widget_then, Widgets.open(context, then.link));
        }
    }

    /* ── La data ───────────────────────────────────────────────────────── */

    /**
     * Il giorno, in grande, sul cielo del gruppo con il sole e le onde dell'app. È un disegno solo, così resta
     * proporzionato in ogni misura. È largo e alto `w` × `h` dp anche quando lo si mostra: la misura la porta con sé.
     */
    private static Bitmap date(Context context, LocalDate day, int color, float w, float h, boolean beside, boolean rows) {
        // Android mette un limite al peso di un widget: quelli enormi si disegnano meno fitti.
        int dots = Math.min(Math.min(480, context.getResources().getDisplayMetrics().densityDpi), (int) (Math.sqrt(600_000f / (w * h)) * DisplayMetrics.DENSITY_DEFAULT));
        float scale = dots / (float) DisplayMetrics.DENSITY_DEFAULT;
        Bitmap picture = Bitmap.createBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), Bitmap.Config.ARGB_8888);
        picture.setDensity(dots);
        Canvas canvas = new Canvas(picture);
        canvas.scale(scale, scale);
        if (Build.VERSION.SDK_INT < 31) { // da Android 12 gli angoli del widget si tagliano da soli
            float round = 22, low = beside && !rows ? round : 0, end = beside ? 0 : round;
            Path shape = new Path();
            shape.addRoundRect(0, 0, w, h, new float[] { round, round, end, end, 0, 0, low, low }, Path.Direction.CW);
            canvas.clipPath(shape);
        }
        canvas.drawColor(color | 0xFF000000);

        // Prima le misure: il numero più grande che ci sta, con il giorno sopra e il mese sotto; o tutti e due di lato.
        Paint big = pen("sans-serif-condensed"), small = pen("sans-serif");
        float digit = rise(big, "0"), letter = rise(small, "d"), size, label, left, top, right;
        boolean line = !beside && h < 38;
        String weekday = Widgets.text(day, "EEE").toLowerCase(), month = Widgets.text(day, "MMM").toLowerCase(), whole = Widgets.text(day, "MMMM").toLowerCase(), number = "" + day.getDayOfMonth();
        if (beside) {
            label = Math.min(Widgets.dp(context, h < 100 ? 12 : h < 130 ? 13.5f : 15), h * .17f);
            if (h < 76) weekday = "";
            int words = weekday.isEmpty() ? 1 : 2;
            size = Math.min(68, Math.min((h - (h < 100 ? 15 : 20) - words * label * letter) / (digit + words * GAP), (w - 14) / wide(big, "00", 1)));
            top = (h - words * (label * letter + size * GAP) - size * digit) / 2 + (words - 1) * (label * letter + size * GAP);
            left = w / 2;
            right = left + wide(small, weekday, label) / 2;
            if (wide(small, whole, label) <= w - 14) month = whole;
        } else if (line) { // "dom 27 dic"
            size = h * .84f;
            label = Math.min(Widgets.dp(context, 13), h * .44f);
            top = (h - size * digit) / 2;
            left = 13 + wide(small, weekday, label) + 5 + wide(big, number, size) / 2;
            right = left + wide(big, number, size) / 2 + 5 + wide(small, month, label);
        } else {
            size = Math.min(h * .78f, w * .4f / wide(big, "00", 1));
            label = Math.min(Widgets.dp(context, h < 56 ? 12 : 14), size * digit * .42f / letter);
            top = (h - size * digit) / 2;
            left = 13 + wide(big, number, size) / 2;
            right = 13 + wide(big, number, size) + 9 + Math.max(wide(small, weekday, label), wide(small, month, label));
        }

        // Il sole, se non finisce sotto le parole.
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sun = beside ? w * .11f : h * .2f, x = beside ? w * .81f : w - 26, y = beside ? 13 + w * .1f : h * .42f;
        paint.setColor(SUN);
        if (x - sun > right + 8 && (!beside || y + sun < top - 2 || weekday.isEmpty() && x - sun > left + wide(big, number, size) / 2)) canvas.drawCircle(x, y, sun, paint);
        for (int i = 0; i < 3; i++) {
            float at = h * (.56f + i * .15f), length = 74 + i * 18, high = Math.min(6, h * .06f);
            Path wave = new Path();
            wave.moveTo(-i * 25, at);
            for (float from = -i * 25; from < w; from += length) {
                wave.rQuadTo(length / 4, -high, length / 2, 0);
                wave.rQuadTo(length / 4, high, length / 2, 0);
            }
            wave.lineTo(w + length, h);
            wave.lineTo(-i * 25, h);
            wave.close();
            paint.setColor(Color.argb(46 + i * 26, Color.red(SEA), Color.green(SEA), Color.blue(SEA)));
            canvas.drawPath(wave, paint);
        }

        big.setTextSize(size);
        small.setTextSize(label);
        float foot = top + size * digit;
        canvas.drawText(number, left, foot, big);
        if (beside) {
            canvas.drawText(weekday, left, top - size * GAP, small);
            canvas.drawText(month, left, foot + size * GAP + label * letter, small);
        } else {
            float next = left + wide(big, number, size) / 2 + (line ? 5 : 9);
            small.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(weekday, line ? 13 : next, line ? foot : top + label * letter, small);
            canvas.drawText(month, next, foot, small);
        }
        return picture;
    }

    /** Lo spazio tra il numero e le parole sopra e sotto, rispetto alla sua grandezza. */
    private static final float GAP = .145f;

    private static Paint pen(String family) {
        Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setTypeface(Typeface.create(family, Typeface.BOLD));
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setColor(Color.WHITE);
        return pen;
    }

    /** Quanto sale un segno sopra la riga, rispetto alla grandezza del carattere. */
    private static float rise(Paint pen, String sign) {
        Rect box = new Rect();
        pen.setTextSize(1000);
        pen.getTextBounds(sign, 0, sign.length(), box);
        return -box.top / 1000f;
    }

    private static float wide(Paint pen, String text, float size) {
        pen.setTextSize(1000);
        return pen.measureText(text) / 1000 * size;
    }
}
