package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;

/**
 * Singolo passaggio in arrivo a una fermata (GPS live oppure programmato da tabella),
 * usato in modo uniforme nei BottomSheet di dettaglio fermata di Mappa e Fermate vicine.
 */
public final class StopArrival {

    private final BusLine line;
    private final String tripId;
    private final int etaMinutes;
    private final int passMinute;
    private final int delayMinutes;
    private final boolean liveTracked;

    /**
     * @param line         linea in transito
     * @param tripId       identificativo della corsa
     * @param etaMinutes   minuti mancanti all'arrivo (&ge; 0)
     * @param passMinute   minuto dalla mezzanotte stimato/programmato di passaggio alla fermata
     * @param delayMinutes ritardo attivo in minuti (&ge; 0)
     * @param liveTracked  {@code true} se stimato da posizione GPS live, {@code false} se da tabella
     */
    public StopArrival(BusLine line, String tripId, int etaMinutes, int passMinute,
                       int delayMinutes, boolean liveTracked) {
        if (line == null || tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Linea e id corsa sono obbligatori");
        }
        this.line = line;
        this.tripId = tripId;
        this.etaMinutes = Math.max(0, etaMinutes);
        this.passMinute = passMinute;
        this.delayMinutes = Math.max(0, delayMinutes);
        this.liveTracked = liveTracked;
    }

    public BusLine getLine() {
        return line;
    }

    public String getTripId() {
        return tripId;
    }

    /** @return minuti mancanti all'arrivo (&ge; 0) */
    public int getEtaMinutes() {
        return etaMinutes;
    }

    /** @return minuto stimato o programmato di passaggio dalla mezzanotte */
    public int getPassMinute() {
        return passMinute;
    }

    /** @return ritardo attivo in minuti (&ge; 0) */
    public int getDelayMinutes() {
        return delayMinutes;
    }

    /** @return {@code true} se basato su tracciamento GPS live */
    public boolean isLiveTracked() {
        return liveTracked;
    }
}
