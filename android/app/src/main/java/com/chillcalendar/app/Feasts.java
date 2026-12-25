package com.chillcalendar.app;

import java.time.LocalDate;

/** Le feste nazionali italiane: le stesse del sito (lib/holidays.ts). */
final class Feasts {

    /** Il nome della festa di quel giorno, o null. */
    static String name(LocalDate day) {
        switch (day.getMonthValue() * 100 + day.getDayOfMonth()) {
            case 101: return "Capodanno";
            case 106: return "Epifania";
            case 425: return easter(day, "Liberazione");
            case 501: return "Festa del Lavoro";
            case 602: return "Festa della Repubblica";
            case 815: return "Ferragosto";
            case 1101: return "Ognissanti";
            case 1208: return "Immacolata";
            case 1225: return "Natale";
            case 1226: return "Santo Stefano";
            default: return easter(day, null);
        }
    }

    private static String easter(LocalDate day, String other) {
        LocalDate sunday = easter(day.getYear());
        return day.equals(sunday) ? "Pasqua" : day.equals(sunday.plusDays(1)) ? "Pasquetta" : other;
    }

    /** L'algoritmo di Meeus. */
    private static LocalDate easter(int year) {
        int a = year % 19, b = year / 100, c = year % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        return LocalDate.of(year, (h + l - 7 * m + 114) / 31, (h + l - 7 * m + 114) % 31 + 1);
    }

    private Feasts() {}
}
