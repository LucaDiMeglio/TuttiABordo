package com.example.tuttiabordo.model;

/**
 * Report di affollamento registrato dall'autista a fine corsa.
 * L'orario di riferimento è quello di partenza della corsa (minuti dalla mezzanotte),
 * così da poter aggregare i report per fascia oraria.
 */
public final class CrowdingReport {

    private final String tripId;
    private final String lineId;
    private final int minuteOfDay;
    private final CrowdingLevel level;
    private final String note;

    /**
     * @param note note opzionali dell'autista (null viene normalizzato a stringa vuota)
     * @throws IllegalArgumentException se id, livello o orario non sono validi
     */
    public CrowdingReport(String tripId, String lineId, int minuteOfDay, CrowdingLevel level, String note) {
        if (tripId == null || tripId.isEmpty() || lineId == null || lineId.isEmpty()) {
            throw new IllegalArgumentException("Id corsa e id linea sono obbligatori");
        }
        if (minuteOfDay < 0 || minuteOfDay >= 24 * 60) {
            throw new IllegalArgumentException("Orario non valido: " + minuteOfDay);
        }
        if (level == null) {
            throw new IllegalArgumentException("Livello di affollamento obbligatorio");
        }
        this.tripId = tripId;
        this.lineId = lineId;
        this.minuteOfDay = minuteOfDay;
        this.level = level;
        this.note = note == null ? "" : note.trim();
    }

    public String getTripId() {
        return tripId;
    }

    public String getLineId() {
        return lineId;
    }

    public int getMinuteOfDay() {
        return minuteOfDay;
    }

    public CrowdingLevel getLevel() {
        return level;
    }

    public String getNote() {
        return note;
    }
}
