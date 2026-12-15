package com.example.tuttiabordo.data.repository;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.model.VehiclePosition;

import java.time.LocalDate;
import java.util.List;

/**
 * Contratto principale del layer dati del trasporto universitario (Repository + Observer Pattern).
 * Activity, Fragment e servizi dipendono esclusivamente da questa interfaccia: l'implementazione
 * concreta (locale offline oppure remota REST/SSE verso TuttiABordoBackend) viene selezionata da
 * {@link RepositoryProvider} senza impattare la UI o il dominio.
 */
public interface TransitRepository {

    /**
     * Osservatore degli aggiornamenti live. Tutte le callback sono consegnate sul Main Thread.
     */
    interface Listener {
        /** Posizioni correnti di tutti i mezzi in servizio. */
        default void onVehiclesChanged(List<VehiclePosition> vehicles) {
        }

        /** Avvisi di servizio attualmente attivi. */
        default void onAlertsChanged(List<ServiceAlert> activeAlerts) {
        }

        /** L'elenco delle corse o lo stato di una corsa (ACTIVE/DELAYED/CANCELLED) è cambiato. */
        default void onTripsChanged(List<ScheduledTrip> trips) {
        }

        /** Il tracciato stradale di una o più linee è stato aggiornato (es. risoluzione OSRM). */
        default void onLinesChanged(List<BusLine> lines) {
        }

        /** Evento operativo discreto su una corsa (partenza, ritardo, cancellazione). */
        default void onTripEvent(TripEvent event) {
        }

        /** Lo storico dell'affollamento è cambiato (nuovo report registrato). */
        default void onCrowdingReportsChanged() {
        }
    }

    /** @return tutte le linee (vista non modificabile) */
    List<BusLine> getLines();

    /**
     * @return la linea con l'id indicato
     * @throws IllegalArgumentException se la linea non esiste
     */
    BusLine getLine(String lineId);

    /** @return tutte le fermate distinte della rete (vista non modificabile) */
    List<BusStop> getStops();

    /**
     * @return la fermata con l'id indicato
     * @throws IllegalArgumentException se la fermata non esiste
     */
    BusStop getStop(String stopId);

    /** @return tutte le corse programmate con stato aggiornato, ordinate per orario di partenza */
    List<ScheduledTrip> getTrips();

    /** @return le corse della linea indicata, ordinate per orario di partenza */
    List<ScheduledTrip> getTripsForLine(String lineId);

    /**
     * @return la corsa con l'id indicato
     * @throws IllegalArgumentException se la corsa non esiste
     */
    ScheduledTrip getTrip(String tripId);

    /** @return snapshot corrente delle posizioni live di tutti i mezzi attivi */
    List<VehiclePosition> getCurrentVehicles();

    /** @return snapshot corrente degli avvisi di servizio attivi */
    List<ServiceAlert> getActiveAlerts();

    /** @return copia dello storico dei report di affollamento */
    List<CrowdingReport> getCrowdingReports();

    /**
     * Registra un report di fine corsa e lo rende disponibile alle statistiche.
     *
     * @throws IllegalArgumentException se il report è null o si riferisce a una linea inesistente
     */
    void submitCrowdingReport(CrowdingReport report);

    /**
     * Pubblica un avviso di servizio visibile immediatamente ai passeggeri.
     * Se l'avviso specifica un ritardo (&gt; 0), aggiorna lo stato delle corse interessate
     * a {@code DELAYED} ed emette un {@link TripEvent}.
     *
     * @throws IllegalArgumentException se l'avviso è null o si riferisce a una linea inesistente
     */
    void publishAlert(ServiceAlert alert);

    /**
     * Segna l'avvio operativo di una corsa ({@code ACTIVE}) ed emette un {@link TripEvent}.
     * Precondizione: {@code tripId} esistente e non {@code CANCELLED}.
     * Postcondizione: la corsa risulta {@code ACTIVE} con evento {@link TripEvent.Type#STARTED}.
     *
     * @param tripId identificativo della corsa da avviare
     * @throws IllegalArgumentException se l'id corsa è vuoto o non esiste
     * @throws IllegalStateException    se la corsa è già stata cancellata
     */
    void startTrip(String tripId);

    /**
     * Aggiorna la posizione live di un mezzo guidato da un autista. Invocabile da qualsiasi thread.
     *
     * @param position posizione aggiornata del veicolo
     * @throws IllegalArgumentException se la posizione è null o la linea non esiste
     */
    void updateVehiclePosition(VehiclePosition position);

    /**
     * Segnala la conclusione regolare di una corsa ({@code COMPLETED}): il mezzo non è più attivo.
     * Operazione idempotente se la corsa è già conclusa o cancellata.
     *
     * @param tripId identificativo della corsa da concludere
     * @throws IllegalArgumentException se l'id corsa è vuoto
     */
    void endTrip(String tripId);

    /**
     * Cancella una corsa per la data odierna ({@code CANCELLED}) con motivazione, ferma l'eventuale
     * tracciamento live, pubblica un avviso di servizio e notifica gli osservatori.
     *
     * @throws IllegalArgumentException se id corsa non esiste o la motivazione è vuota
     */
    default void cancelTrip(String tripId, String reason) {
        cancelTrip(tripId, LocalDate.now(), reason);
    }

    /**
     * Cancella una corsa per una data specifica ({@link LocalDate}) con motivazione.
     * Se {@code date} è oggi, interrompe anche l'eventuale mezzo live e pubblica l'avviso di linea;
     * se è una data futura, la corsa resta regolare negli altri giorni.
     *
     * @throws IllegalArgumentException se id corsa non esiste, la data è null o la motivazione è vuota
     */
    void cancelTrip(String tripId, LocalDate date, String reason);

    /**
     * Ripristina una corsa cancellata per la data odierna e notifica i passeggeri che la seguono.
     *
     * @throws IllegalArgumentException se id corsa non esiste
     */
    default void restoreTrip(String tripId) {
        restoreTrip(tripId, LocalDate.now());
    }

    /**
     * Ripristina una corsa cancellata nella data indicata, rimuove l'eventuale avviso di
     * cancellazione ed emette un {@link TripEvent} di tipo {@link TripEvent.Type#RESTORED}.
     *
     * @throws IllegalArgumentException se id corsa non esiste o {@code date} è null
     */
    void restoreTrip(String tripId, LocalDate date);

    /**
     * Aggiorna in tempo reale l'affollamento live segnalato dall'autista e notifica gli osservatori.
     * Precondizione: {@code tripId} esistente e non cancellata/completata; {@code level != null}.
     * Postcondizione: stato corsa aggiornato ed emissione di {@link TripEvent.Type#CROWDING_UPDATED}.
     *
     * @throws IllegalArgumentException se {@code tripId} non esiste o {@code level} è null
     * @throws IllegalStateException    se la corsa è già cancellata o conclusa
     */
    void updateLiveCrowding(String tripId, com.example.tuttiabordo.model.CrowdingLevel level);

    /**
     * Aggiorna il tracciato stradale di una linea (es. al completamento della query OSRM).
     *
     * @throws IllegalArgumentException se la linea non esiste o il tracciato ha meno di 2 punti
     */
    void updateLineRoadPath(String lineId, List<GeoPoint> roadPath);

    /**
     * Registra un osservatore. Subito dopo riceve lo stato corrente di mezzi, avvisi e corse.
     */
    void addListener(Listener listener);

    /** Rimuove un osservatore precedentemente registrato (operazione idempotente). */
    void removeListener(Listener listener);
}
