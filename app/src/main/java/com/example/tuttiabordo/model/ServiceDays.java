package com.example.tuttiabordo.model;

import java.time.DayOfWeek;

/**
 * Giorni della settimana in cui una corsa programmata è effettuata.
 */
public enum ServiceDays {
    /** Solo giorni feriali universitari (Lunedì–Venerdì). */
    WEEKDAYS,
    /** Dal Lunedì al Sabato (esclusa la Domenica). */
    WEEKDAYS_AND_SATURDAY,
    /** Tutti i giorni della settimana, festivi inclusi. */
    DAILY;

    /**
     * Verifica se la corsa è prevista nel giorno indicato.
     *
     * @param day giorno della settimana
     * @return true se il servizio è attivo in quel giorno
     * @throws IllegalArgumentException se {@code day} è null
     */
    public boolean includes(DayOfWeek day) {
        if (day == null) {
            throw new IllegalArgumentException("Giorno della settimana obbligatorio");
        }
        switch (this) {
            case WEEKDAYS:
                return day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY;
            case WEEKDAYS_AND_SATURDAY:
                return day != DayOfWeek.SUNDAY;
            case DAILY:
            default:
                return true;
        }
    }
}
