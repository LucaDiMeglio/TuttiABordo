package com.example.tuttiabordo.util;

import java.time.LocalTime;
import java.util.Locale;

/**
 * Utility per orari espressi in minuti dalla mezzanotte.
 */
public final class TimeUtils {

    public static final int MINUTES_PER_DAY = 24 * 60;

    private TimeUtils() {
    }

    /** @return l'orario nel formato {@code HH:mm}; valori oltre la mezzanotte vengono riportati nelle 24 ore */
    public static String format(int minuteOfDay) {
        int normalized = Math.floorMod(minuteOfDay, MINUTES_PER_DAY);
        return String.format(Locale.ITALY, "%02d:%02d", normalized / 60, normalized % 60);
    }

    /** @return minuti dalla mezzanotte corrispondenti a ora e minuti */
    public static int minuteOfDay(int hour, int minute) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("Orario non valido: " + hour + ":" + minute);
        }
        return hour * 60 + minute;
    }

    /** @return minuti trascorsi dalla mezzanotte secondo l'orologio di sistema */
    public static int nowMinuteOfDay() {
        LocalTime now = LocalTime.now();
        return now.getHour() * 60 + now.getMinute();
    }

    /** @return minuti (con frazione dei secondi) trascorsi dalla mezzanotte, utili per animazioni fluide */
    public static double nowFractionalMinuteOfDay() {
        return LocalTime.now().toSecondOfDay() / 60.0;
    }
}
