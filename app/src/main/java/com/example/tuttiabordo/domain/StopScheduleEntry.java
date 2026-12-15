package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusStop;

/**
 * Riga calcolata della timeline di una corsa per una singola fermata: confronta orario
 * programmato da tabella con eventuale orario stimato dal GPS/ritardo e stato di avanzamento.
 */
public final class StopScheduleEntry {

    private final BusStop stop;
    private final int scheduledMinute;
    private final int estimatedMinute;
    private final int delayMinutes;
    private final boolean hasLiveEstimate;
    private final StopProgressStatus progressStatus;

    StopScheduleEntry(BusStop stop, int scheduledMinute, int estimatedMinute,
                      int delayMinutes, boolean hasLiveEstimate, StopProgressStatus progressStatus) {
        this.stop = stop;
        this.scheduledMinute = scheduledMinute;
        this.estimatedMinute = estimatedMinute;
        this.delayMinutes = delayMinutes;
        this.hasLiveEstimate = hasLiveEstimate;
        this.progressStatus = progressStatus;
    }

    public BusStop getStop() {
        return stop;
    }

    /** @return orario programmato da tabella in minuti dalla mezzanotte */
    public int getScheduledMinute() {
        return scheduledMinute;
    }

    /** @return orario stimato (GPS/ritardo) in minuti dalla mezzanotte; coincide con programmato se in orario */
    public int getEstimatedMinute() {
        return estimatedMinute;
    }

    /** @return ritardo stimato in minuti (&ge; 0) */
    public int getDelayMinutes() {
        return delayMinutes;
    }

    /** @return true se è disponibile una stima live (corsa attiva o ritardo attivo) */
    public boolean hasLiveEstimate() {
        return hasLiveEstimate;
    }

    public StopProgressStatus getProgressStatus() {
        return progressStatus;
    }
}
