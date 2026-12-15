package com.example.tuttiabordo.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Corsa programmata di una linea, con orario di partenza dal capolinea (minuti dalla mezzanotte),
 * giorni di validità, stato operativo della giornata odierna, eventuale ritardo, affollamento
 * live segnalato dall'autista e mappa delle cancellazioni puntuali per data ({@link LocalDate}).
 * <p>
 * Classe immutabile: le transizioni di stato restituiscono una nuova istanza tramite
 * {@link #withStatus(TripStatus)}, {@link #withDelay(int)}, {@link #withLiveCrowding(CrowdingLevel)},
 * {@link #cancelledOn(LocalDate, String)} e {@link #restoredOn(LocalDate)}.
 */
public final class ScheduledTrip {

    private final String id;
    private final String lineId;
    private final int departureMinute;
    private final ServiceDays serviceDays;
    private final TripStatus status;
    private final int delayMinutes;
    private final String cancellationReason;
    private final CrowdingLevel liveCrowdingLevel;
    private final Map<LocalDate, String> cancelledDates;

    /** Costruttore compatto con validità Lun–Sab e stato {@link TripStatus#SCHEDULED}. */
    public ScheduledTrip(String id, String lineId, int departureMinute) {
        this(id, lineId, departureMinute, ServiceDays.WEEKDAYS_AND_SATURDAY,
                TripStatus.SCHEDULED, 0, "", null, Collections.emptyMap());
    }

    /** Costruttore con giorni di validità espliciti e stato {@link TripStatus#SCHEDULED}. */
    public ScheduledTrip(String id, String lineId, int departureMinute, ServiceDays serviceDays) {
        this(id, lineId, departureMinute, serviceDays, TripStatus.SCHEDULED, 0, "", null,
                Collections.emptyMap());
    }

    /** Costruttore senza affollamento live esplicito. */
    public ScheduledTrip(String id, String lineId, int departureMinute, ServiceDays serviceDays,
                         TripStatus status, int delayMinutes, String cancellationReason) {
        this(id, lineId, departureMinute, serviceDays, status, delayMinutes, cancellationReason,
                null, Collections.emptyMap());
    }

    /** Costruttore senza mappa date cancellate (se {@code CANCELLED}, vale solo per oggi). */
    public ScheduledTrip(String id, String lineId, int departureMinute, ServiceDays serviceDays,
                         TripStatus status, int delayMinutes, String cancellationReason,
                         CrowdingLevel liveCrowdingLevel) {
        this(id, lineId, departureMinute, serviceDays, status, delayMinutes, cancellationReason,
                liveCrowdingLevel, Collections.emptyMap());
    }

    /**
     * @throws IllegalArgumentException se gli id sono vuoti, l'orario è fuori da [0, 1439],
     *                                  giorni/stato sono null o il ritardo è negativo
     */
    public ScheduledTrip(String id, String lineId, int departureMinute, ServiceDays serviceDays,
                         TripStatus status, int delayMinutes, String cancellationReason,
                         CrowdingLevel liveCrowdingLevel, Map<LocalDate, String> cancelledDates) {
        if (id == null || id.trim().isEmpty() || lineId == null || lineId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa e id linea sono obbligatori");
        }
        if (departureMinute < 0 || departureMinute >= 24 * 60) {
            throw new IllegalArgumentException("Orario di partenza non valido: " + departureMinute);
        }
        if (serviceDays == null || status == null) {
            throw new IllegalArgumentException("Giorni di servizio e stato sono obbligatori");
        }
        if (delayMinutes < 0) {
            throw new IllegalArgumentException("Il ritardo non può essere negativo");
        }
        this.id = id;
        this.lineId = lineId;
        this.departureMinute = departureMinute;
        this.serviceDays = serviceDays;
        this.status = status;
        this.delayMinutes = delayMinutes;
        this.cancellationReason = cancellationReason == null ? "" : cancellationReason.trim();
        this.liveCrowdingLevel = (status == TripStatus.CANCELLED || status == TripStatus.COMPLETED)
                ? null : liveCrowdingLevel;

        Map<LocalDate, String> copy = new LinkedHashMap<>();
        if (cancelledDates != null) {
            for (Map.Entry<LocalDate, String> entry : cancelledDates.entrySet()) {
                if (entry.getKey() != null) {
                    String reason = entry.getValue() == null ? "" : entry.getValue().trim();
                    copy.put(entry.getKey(), reason);
                }
            }
        }
        // Retrocompatibilità: se lo stato odierno è CANCELLED ma la mappa è priva della data odierna,
        // lega la cancellazione esclusivamente alla data di oggi (evitando che contagi i giorni futuri).
        if (status == TripStatus.CANCELLED && !copy.containsKey(LocalDate.now())) {
            copy.put(LocalDate.now(), this.cancellationReason);
        }
        this.cancelledDates = Collections.unmodifiableMap(copy);
    }

    public String getId() {
        return id;
    }

    public String getLineId() {
        return lineId;
    }

    /** @return minuti dalla mezzanotte della partenza dal capolinea */
    public int getDepartureMinute() {
        return departureMinute;
    }

    public ServiceDays getServiceDays() {
        return serviceDays;
    }

    public boolean isValidOn(DayOfWeek dayOfWeek) {
        return serviceDays.includes(dayOfWeek);
    }

    public TripStatus getStatus() {
        return status;
    }

    /**
     * Restituisce lo stato operativo effettivo della corsa nella data indicata.
     * Le cancellazioni valgono solo per la data registrata; gli stati live ({@code ACTIVE},
     * {@code DELAYED}, {@code COMPLETED}) riguardano solo la giornata odierna.
     */
    public TripStatus getStatusOn(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        if (isCancelledOn(target)) {
            return TripStatus.CANCELLED;
        }
        if (target.equals(LocalDate.now())) {
            return status == TripStatus.CANCELLED ? TripStatus.SCHEDULED : status;
        }
        return TripStatus.SCHEDULED;
    }

    public int getDelayMinutes() {
        return delayMinutes;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    /** @return mappa non modificabile delle date cancellate ({@code LocalDate -> motivazione}) */
    public Map<LocalDate, String> getCancelledDates() {
        return cancelledDates;
    }

    /** @return true se la corsa è cancellata nella data specificata */
    public boolean isCancelledOn(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        return cancelledDates.containsKey(target);
    }

    /** @return motivazione della cancellazione per la data indicata, oppure stringa vuota */
    public String getCancellationReasonOn(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        String reason = cancelledDates.get(target);
        if (reason != null) {
            return reason;
        }
        return (target.equals(LocalDate.now()) && status == TripStatus.CANCELLED)
                ? cancellationReason : "";
    }

    /** @return affollamento live impostato dall'autista durante la corsa, oppure {@code null} */
    public CrowdingLevel getLiveCrowdingLevel() {
        return liveCrowdingLevel;
    }

    public boolean hasLiveCrowding() {
        return liveCrowdingLevel != null;
    }

    public boolean isLive() {
        return status == TripStatus.ACTIVE || status == TripStatus.DELAYED;
    }

    public boolean isCancelled() {
        return status == TripStatus.CANCELLED || isCancelledOn(LocalDate.now());
    }

    /**
     * Restituisce una copia della corsa con nuovo stato operativo per la giornata odierna.
     *
     * @throws IllegalArgumentException se {@code newStatus} è null
     */
    public ScheduledTrip withStatus(TripStatus newStatus) {
        if (newStatus == null) {
            throw new IllegalArgumentException("Nuovo stato obbligatorio");
        }
        int nextDelay = newStatus == TripStatus.CANCELLED || newStatus == TripStatus.COMPLETED
                ? 0 : delayMinutes;
        String nextReason = newStatus == TripStatus.CANCELLED ? cancellationReason : "";
        CrowdingLevel nextCrowding = (newStatus == TripStatus.CANCELLED || newStatus == TripStatus.COMPLETED)
                ? null : liveCrowdingLevel;
        Map<LocalDate, String> nextCancelled = new LinkedHashMap<>(cancelledDates);
        if (newStatus != TripStatus.CANCELLED) {
            nextCancelled.remove(LocalDate.now());
        }
        return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                newStatus, nextDelay, nextReason, nextCrowding, nextCancelled);
    }

    /**
     * Restituisce una copia della corsa con ritardo aggiornato; se il ritardo è positivo
     * e la corsa non è cancellata/completata, imposta lo stato su {@link TripStatus#DELAYED}.
     *
     * @throws IllegalArgumentException se {@code minutes < 0}
     */
    public ScheduledTrip withDelay(int minutes) {
        if (minutes < 0) {
            throw new IllegalArgumentException("Il ritardo non può essere negativo");
        }
        if (status == TripStatus.CANCELLED || status == TripStatus.COMPLETED) {
            return this;
        }
        TripStatus nextStatus = minutes > 0 ? TripStatus.DELAYED : TripStatus.ACTIVE;
        return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                nextStatus, minutes, "", liveCrowdingLevel, cancelledDates);
    }

    /**
     * Restituisce una copia della corsa con l'affollamento live aggiornato dall'autista.
     * Se la corsa è già cancellata o completata, restituisce l'istanza corrente invariata.
     *
     * @throws IllegalArgumentException se {@code level} è null
     */
    public ScheduledTrip withLiveCrowding(CrowdingLevel level) {
        if (level == null) {
            throw new IllegalArgumentException("Livello di affollamento live obbligatorio");
        }
        if (status == TripStatus.CANCELLED || status == TripStatus.COMPLETED) {
            return this;
        }
        return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                status, delayMinutes, cancellationReason, level, cancelledDates);
    }

    /**
     * Restituisce una copia marcata come {@link TripStatus#CANCELLED} per la data odierna.
     *
     * @throws IllegalArgumentException se la motivazione è vuota
     */
    public ScheduledTrip cancelled(String reason) {
        return cancelledOn(LocalDate.now(), reason);
    }

    /**
     * Restituisce una copia con la cancellazione registrata per la data specificata.
     * Se {@code date} è oggi, aggiorna anche lo stato operativo odierno a {@link TripStatus#CANCELLED};
     * se è una data futura, lascia inalterato lo stato odierno.
     *
     * @throws IllegalArgumentException se data è null o la motivazione è vuota
     */
    public ScheduledTrip cancelledOn(LocalDate date, String reason) {
        if (date == null) {
            throw new IllegalArgumentException("La data di cancellazione è obbligatoria");
        }
        if (reason == null || reason.trim().isEmpty()) {
            throw new IllegalArgumentException("La motivazione della cancellazione è obbligatoria");
        }
        String trimmedReason = reason.trim();
        Map<LocalDate, String> nextCancelled = new LinkedHashMap<>(cancelledDates);
        nextCancelled.put(date, trimmedReason);
        if (date.equals(LocalDate.now())) {
            return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                    TripStatus.CANCELLED, 0, trimmedReason, null, nextCancelled);
        }
        return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                status, delayMinutes, cancellationReason, liveCrowdingLevel, nextCancelled);
    }

    /**
     * Ripristina la corsa rimuovendo la cancellazione per la data specificata.
     * Se {@code date} è oggi e la corsa era {@link TripStatus#CANCELLED}, torna {@link TripStatus#SCHEDULED}.
     *
     * @throws IllegalArgumentException se {@code date} è null
     */
    public ScheduledTrip restoredOn(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("La data di ripristino è obbligatoria");
        }
        Map<LocalDate, String> nextCancelled = new LinkedHashMap<>(cancelledDates);
        nextCancelled.remove(date);
        if (date.equals(LocalDate.now()) && status == TripStatus.CANCELLED) {
            return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                    TripStatus.SCHEDULED, 0, "", null, nextCancelled);
        }
        return new ScheduledTrip(id, lineId, departureMinute, serviceDays,
                status, delayMinutes, cancellationReason, liveCrowdingLevel, nextCancelled);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ScheduledTrip)) return false;
        return id.equals(((ScheduledTrip) o).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
