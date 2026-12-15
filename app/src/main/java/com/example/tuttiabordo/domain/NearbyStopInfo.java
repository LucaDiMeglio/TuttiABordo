package com.example.tuttiabordo.domain;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Riepilogo calcolato per una fermata vicina nella sezione "Fermate" (stile Moovit):
 * distanza a piedi, linee in transito e prossimo passaggio (programmato o stimato GPS).
 */
public final class NearbyStopInfo {

    public static final int NO_TIME = -1;

    private final BusStop stop;
    private final int distanceMeters;
    private final int walkMinutes;
    private final List<BusLine> servingLines;
    private final BusLine nextLine;
    private final String nextTripId;
    private final int nextScheduledMinute;
    private final int nextEstimatedMinute;
    private final int nextDelayMinutes;
    private final int nextEtaMinutes;
    private final boolean liveTracked;

    NearbyStopInfo(BusStop stop, int distanceMeters, int walkMinutes, List<BusLine> servingLines,
                   BusLine nextLine, String nextTripId, int nextScheduledMinute,
                   int nextEstimatedMinute, int nextDelayMinutes, int nextEtaMinutes,
                   boolean liveTracked) {
        this.stop = stop;
        this.distanceMeters = distanceMeters;
        this.walkMinutes = walkMinutes;
        this.servingLines = Collections.unmodifiableList(new ArrayList<>(servingLines));
        this.nextLine = nextLine;
        this.nextTripId = nextTripId;
        this.nextScheduledMinute = nextScheduledMinute;
        this.nextEstimatedMinute = nextEstimatedMinute;
        this.nextDelayMinutes = nextDelayMinutes;
        this.nextEtaMinutes = nextEtaMinutes;
        this.liveTracked = liveTracked;
    }

    public BusStop getStop() {
        return stop;
    }

    public int getDistanceMeters() {
        return distanceMeters;
    }

    public int getWalkMinutes() {
        return walkMinutes;
    }

    public List<BusLine> getServingLines() {
        return servingLines;
    }

    public boolean hasNextArrival() {
        return nextLine != null;
    }

    public BusLine getNextLine() {
        return nextLine;
    }

    public String getNextTripId() {
        return nextTripId;
    }

    public int getNextScheduledMinute() {
        return nextScheduledMinute;
    }

    public int getNextEstimatedMinute() {
        return nextEstimatedMinute;
    }

    public int getNextDelayMinutes() {
        return nextDelayMinutes;
    }

    /** @return minuti all'arrivo (da GPS se live, altrimenti da tabella), oppure {@link #NO_TIME} */
    public int getNextEtaMinutes() {
        return nextEtaMinutes;
    }

    public boolean isLiveTracked() {
        return liveTracked;
    }
}
