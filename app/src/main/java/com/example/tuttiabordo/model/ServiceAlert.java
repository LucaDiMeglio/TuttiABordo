package com.example.tuttiabordo.model;

/**
 * Avviso di servizio (ritardo, traffico, deviazione, cancellazione) segnalato su una linea
 * o su una corsa specifica. Un avviso resta attivo per {@link #VALIDITY_MILLIS} dalla creazione.
 */
public final class ServiceAlert {

    /** Durata di validità di un avviso: 60 minuti. */
    public static final long VALIDITY_MILLIS = 60L * 60L * 1000L;

    private final String id;
    private final String lineId;
    private final String tripId;
    private final String message;
    private final int delayMinutes;
    private final long createdAtMillis;

    public ServiceAlert(String id, String lineId, String message, int delayMinutes, long createdAtMillis) {
        this(id, lineId, null, message, delayMinutes, createdAtMillis);
    }

    /**
     * @param tripId       id della corsa specifica, oppure null se l'avviso riguarda tutta la linea
     * @param delayMinutes ritardo stimato comunicato ai passeggeri (0 se non quantificabile)
     * @throws IllegalArgumentException se i testi obbligatori sono vuoti o il ritardo è negativo
     */
    public ServiceAlert(String id, String lineId, String tripId, String message,
                        int delayMinutes, long createdAtMillis) {
        if (id == null || id.isEmpty() || lineId == null || lineId.isEmpty()) {
            throw new IllegalArgumentException("Id avviso e id linea sono obbligatori");
        }
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Il messaggio dell'avviso è obbligatorio");
        }
        if (delayMinutes < 0) {
            throw new IllegalArgumentException("Il ritardo non può essere negativo");
        }
        this.id = id;
        this.lineId = lineId;
        this.tripId = (tripId == null || tripId.trim().isEmpty()) ? null : tripId.trim();
        this.message = message.trim();
        this.delayMinutes = delayMinutes;
        this.createdAtMillis = createdAtMillis;
    }

    public String getId() {
        return id;
    }

    public String getLineId() {
        return lineId;
    }

    /** @return id della corsa interessata, oppure null se riguarda l'intera linea */
    public String getTripId() {
        return tripId;
    }

    public String getMessage() {
        return message;
    }

    public int getDelayMinutes() {
        return delayMinutes;
    }

    public long getCreatedAtMillis() {
        return createdAtMillis;
    }

    /** @return true se l'avviso è ancora valido all'istante indicato */
    public boolean isActiveAt(long nowMillis) {
        return nowMillis >= createdAtMillis && nowMillis - createdAtMillis < VALIDITY_MILLIS;
    }
}
