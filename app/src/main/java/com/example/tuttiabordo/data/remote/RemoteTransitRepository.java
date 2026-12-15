package com.example.tuttiabordo.data.remote;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.data.source.UnisaDatasetFactory;
import com.example.tuttiabordo.domain.ServiceAlertPolicy;
import com.example.tuttiabordo.location.RoadRouteResolver;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Implementazione remota di {@link TransitRepository} che funge da unica fonte di verità
 * lato Android combinando tre meccanismi:
 * <ol>
 *   <li><b>Cache in memoria thread-safe</b> (protetta da {@code stateLock}), pre-popolata
 *       all'avvio con il dataset offline {@link UnisaDatasetFactory} così la UI è subito
 *       operativa anche prima della prima risposta di rete o in assenza di copertura.</li>
 *   <li><b>Sincronizzazione completa (bootstrap)</b> via {@code GET /api/v1/transit/bootstrap}
 *       su {@code syncExecutor}, eseguita all'avvio, dopo ogni riconnessione SSE e come
 *       meccanismo di riconciliazione se un comando autista fallisce sul server.</li>
 *   <li><b>Aggiornamenti push incrementali via SSE</b> tramite {@link TransitSseClient}
 *       ({@code /api/v1/transit/stream}), che mutano solo l'entità coinvolta e notificano
 *       i {@link Listener} della UI sempre sul Main Thread.</li>
 * </ol>
 *
 * <p>Modello di threading:
 * <ul>
 *   <li>{@code syncExecutor} (single-thread): serializza i refresh di bootstrap per evitare
 *       che risposte fuori ordine sovrascrivano dati più recenti.</li>
 *   <li>{@code commandExecutor} (single-thread): esegue in ordine strettamente FIFO i comandi
 *       dell'autista (es. {@code startTrip} prima di {@code updateVehiclePosition} e {@code endTrip}).</li>
 *   <li>{@code mainExecutor}: garantisce che tutti i callback ai {@link Listener} UI vengano
 *       eseguiti sul Main Thread Android.</li>
 * </ul>
 */
public final class RemoteTransitRepository implements TransitRepository {

    private static final String TAG = "RemoteTransitRepo";
    /** Soglia minima di punti per considerare un tracciato già aderente alla rete stradale. */
    private static final int MIN_REAL_ROAD_PATH_POINTS = 50;
    /** Finestra di deduplicazione (ms) tra eventi SSE ALERT_PUBLISHED e TRIP_EVENT(SERVICE_ALERT). */
    private static final long SERVICE_ALERT_DEDUP_MS = 10_000L;

    private final ApiClient apiClient;
    private final RoadRouteResolver roadRouteResolver;
    private final Executor mainExecutor;
    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService commandExecutor = Executors.newSingleThreadExecutor();
    private final TransitSseClient sseClient;
    // Lock unico su tutte le collezioni in memoria per garantire snapshot coerenti tra letture UI
    // e scritture provenienti dai thread REST/SSE.
    private final Object stateLock = new Object();

    private final Map<String, BusStop> stopsById = new LinkedHashMap<>();
    private final List<BusStop> stops = new ArrayList<>();
    private final Map<String, BusLine> linesById = new LinkedHashMap<>();
    private final Map<String, ScheduledTrip> tripsById = new LinkedHashMap<>();
    private final Map<String, VehiclePosition> activeVehicles = new LinkedHashMap<>();
    private final List<ServiceAlert> alerts = new ArrayList<>();
    private final List<CrowdingReport> crowdingReports = new ArrayList<>();
    private final Map<String, Long> recentServiceAlertNotifiedAt = new LinkedHashMap<>();
    // CopyOnWriteArrayList evita ConcurrentModificationException se un Fragment si registra/deregistra
    // mentre una notifica è in iterazione.
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    public RemoteTransitRepository(ApiClient apiClient) {
        this(apiClient, null);
    }

    public RemoteTransitRepository(ApiClient apiClient, RoadRouteResolver roadRouteResolver) {
        if (apiClient == null) {
            throw new IllegalArgumentException("ApiClient obbligatorio");
        }
        this.apiClient = apiClient;
        this.roadRouteResolver = roadRouteResolver;
        this.mainExecutor = createMainExecutor();
        // Popola subito la cache locale così la mappa e gli orari sono leggibili istantaneamente.
        seedFallbackDataset();
        resolveCoarseRoadPathsAsync();
        this.sseClient = new TransitSseClient(apiClient, new TransitSseClient.Callback() {
            @Override
            public void onConnected(boolean isReconnect) {
                // Solo in caso di riconnessione (non alla prima apertura, già coperta sotto)
                // riscarica lo snapshot completo per colmare eventuali eventi persi offline.
                if (isReconnect) {
                    refreshBootstrapAsync();
                }
            }

            @Override
            public void onEvent(String eventType, String jsonData) {
                handleSseEvent(eventType, jsonData);
            }
        });
        refreshBootstrapAsync();
        this.sseClient.start();
    }

    private static Executor createMainExecutor() {
        Handler handler = new Handler(Looper.getMainLooper());
        return action -> {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action.run();
            } else {
                handler.post(action);
            }
        };
    }

    /**
     * Carica in memoria il dataset statico UNISA come fallback iniziale: se il backend è
     * temporaneamente irraggiungibile, l'app mostra comunque fermate, linee, corse e storico base.
     */
    private void seedFallbackDataset() {
        List<BusLine> fallbackLines = UnisaDatasetFactory.createLines();
        List<ScheduledTrip> fallbackTrips = new ArrayList<>(UnisaDatasetFactory.createTrips());
        fallbackTrips.sort(Comparator.comparingInt(ScheduledTrip::getDepartureMinute)
                .thenComparing(ScheduledTrip::getLineId));

        synchronized (stateLock) {
            for (BusLine line : fallbackLines) {
                linesById.put(line.getId(), line);
                for (BusStop stop : line.getStops()) {
                    stopsById.putIfAbsent(stop.getId(), stop);
                }
            }
            rebuildSortedStopsLocked();
            for (ScheduledTrip trip : fallbackTrips) {
                tripsById.put(trip.getId(), trip);
            }
            crowdingReports.addAll(UnisaDatasetFactory.createSeedReports());
        }
    }

    private void rebuildSortedStopsLocked() {
        stops.clear();
        stops.addAll(stopsById.values());
        stops.sort(Comparator.comparing(BusStop::getName));
    }

    /**
     * Richiede in background lo snapshot completo ({@code /api/v1/transit/bootstrap}) e aggiorna
     * la cache locale; in caso di errore di rete conserva silenziosamente i dati già in memoria.
     */
    public void refreshBootstrapAsync() {
        syncExecutor.execute(() -> {
            try {
                ApiDtos.TransitBootstrapDto dto = apiClient.get(
                        "/api/v1/transit/bootstrap", ApiDtos.TransitBootstrapDto.class);
                if (dto != null) {
                    applyBootstrap(dto);
                }
            } catch (IOException e) {
                Log.w(TAG, "Bootstrap remoto fallito, mantengo cache locale: " + e.getMessage());
            }
        });
    }

    /**
     * Sostituisce atomicamente la cache in memoria con lo snapshot remoto ricevuto.
     *
     * <p>L'ordine di aggiornamento è vincolante: prima {@code stopsById}, poi {@code linesById}
     * (perché ogni linea risolve i propri {@code stopIds} in {@code stopsById}), infine corse,
     * veicoli attivi, avvisi e segnalazioni. Le notifiche ai listener vengono emesse solo fuori
     * dal blocco {@code synchronized} per evitare deadlock con il Main Thread.
     */
    private void applyBootstrap(ApiDtos.TransitBootstrapDto dto) {
        synchronized (stateLock) {
            if (dto.stops != null && !dto.stops.isEmpty()) {
                Map<String, BusStop> nextStops = new LinkedHashMap<>();
                for (ApiDtos.BusStopDto s : dto.stops) {
                    BusStop mapped = TransitDtoMapper.toStop(s);
                    if (mapped != null) {
                        nextStops.put(mapped.getId(), mapped);
                    }
                }
                if (!nextStops.isEmpty()) {
                    stopsById.clear();
                    stopsById.putAll(nextStops);
                    rebuildSortedStopsLocked();
                }
            }
            if (dto.lines != null && !dto.lines.isEmpty()) {
                Map<String, BusLine> nextLines = new LinkedHashMap<>();
                for (ApiDtos.BusLineDto l : dto.lines) {
                    BusLine mapped = TransitDtoMapper.toLine(l, stopsById);
                    if (mapped != null) {
                        nextLines.put(mapped.getId(), mapped);
                    }
                }
                if (!nextLines.isEmpty()) {
                    linesById.clear();
                    linesById.putAll(nextLines);
                }
            }
            if (dto.trips != null && !dto.trips.isEmpty()) {
                List<ScheduledTrip> mappedTrips = new ArrayList<>();
                for (ApiDtos.ScheduledTripDto t : dto.trips) {
                    ScheduledTrip mapped = TransitDtoMapper.toTrip(t);
                    if (mapped != null) {
                        mappedTrips.add(mapped);
                    }
                }
                mappedTrips.sort(Comparator.comparingInt(ScheduledTrip::getDepartureMinute)
                        .thenComparing(ScheduledTrip::getLineId));
                if (!mappedTrips.isEmpty()) {
                    tripsById.clear();
                    for (ScheduledTrip trip : mappedTrips) {
                        tripsById.put(trip.getId(), trip);
                    }
                }
            }
            activeVehicles.clear();
            if (dto.vehicles != null) {
                for (ApiDtos.VehiclePositionDto v : dto.vehicles) {
                    VehiclePosition mapped = TransitDtoMapper.toVehicle(v);
                    if (mapped != null) {
                        activeVehicles.put(mapped.getTripId(), mapped);
                    }
                }
            }
            alerts.clear();
            if (dto.activeAlerts != null) {
                List<ServiceAlert> mappedAlerts = new ArrayList<>(dto.activeAlerts.size());
                for (ApiDtos.ServiceAlertDto a : dto.activeAlerts) {
                    ServiceAlert mapped = TransitDtoMapper.toAlert(a);
                    if (mapped != null) {
                        mappedAlerts.add(mapped);
                    }
                }
                alerts.addAll(ServiceAlertPolicy.normalizeActiveAlerts(
                        mappedAlerts, tripsById, System.currentTimeMillis()));
            }
            if (dto.crowdingReports != null) {
                crowdingReports.clear();
                for (ApiDtos.CrowdingReportDto r : dto.crowdingReports) {
                    CrowdingReport mapped = TransitDtoMapper.toCrowdingReport(r);
                    if (mapped != null) {
                        crowdingReports.add(mapped);
                    }
                }
            }
        }
        notifyLinesChanged();
        notifyTripsChanged();
        notifyVehiclesChanged();
        notifyAlertsChanged();
        notifyCrowdingReportsChanged();
        resolveCoarseRoadPathsAsync();
    }

    /**
     * Se una o più linee in cache dispongono solo di una spezzata grezza (es. seed iniziale
     * prima della migrazione server o fallback offline), risolve in background il percorso
     * stradale reale tramite {@link RoadRouteResolver} aggiornando la sola cache locale senza
     * invocare endpoint riservati al ruolo Autista.
     */
    private void resolveCoarseRoadPathsAsync() {
        if (roadRouteResolver == null) {
            return;
        }
        for (BusLine line : getLines()) {
            if (line.getPath().size() < MIN_REAL_ROAD_PATH_POINTS) {
                roadRouteResolver.resolveAsync(line, this::applyResolvedRoadPathLocally);
            }
        }
    }

    private void applyResolvedRoadPathLocally(String lineId, List<GeoPoint> roadPath) {
        if (roadPath == null || roadPath.size() < 2) {
            return;
        }
        boolean updated;
        synchronized (stateLock) {
            BusLine current = linesById.get(lineId);
            if (current != null && roadPath.size() > current.getPath().size()) {
                linesById.put(lineId, current.withPath(roadPath));
                updated = true;
            } else {
                updated = false;
            }
        }
        if (updated) {
            notifyLinesChanged();
        }
    }

    /**
     * Instrada ciascun evento SSE emesso da {@code TransitEventBroadcaster} sul backend verso
     * il corrispondente aggiornamento incrementale della cache locale.
     *
     * <p>Eventi di servizio come {@code CONNECTED} e {@code HEARTBEAT} (usato per mantenere
     * viva la connessione attraverso proxy/NAT) ricadono nel ramo {@code default} e vengono
     * ignorati senza scatenare inutili refresh UI.
     */
    private void handleSseEvent(String type, String json) {
        try {
            switch (type) {
                case "VEHICLE_UPDATED":
                    ApiDtos.VehiclePositionDto vDto =
                            apiClient.gson().fromJson(json, ApiDtos.VehiclePositionDto.class);
                    VehiclePosition pos = TransitDtoMapper.toVehicle(vDto);
                    if (pos != null) {
                        synchronized (stateLock) {
                            activeVehicles.put(pos.getTripId(), pos);
                        }
                        notifyVehiclesChanged();
                    }
                    break;
                case "VEHICLE_REMOVED":
                    ApiDtos.VehicleRemovedDto remDto =
                            apiClient.gson().fromJson(json, ApiDtos.VehicleRemovedDto.class);
                    if (remDto != null && remDto.tripId != null) {
                        boolean removed;
                        synchronized (stateLock) {
                            removed = activeVehicles.remove(remDto.tripId) != null;
                        }
                        if (removed) {
                            notifyVehiclesChanged();
                        }
                    }
                    break;
                case "TRIP_UPDATED":
                    ApiDtos.ScheduledTripDto tDto =
                            apiClient.gson().fromJson(json, ApiDtos.ScheduledTripDto.class);
                    applyTripUpdate(TransitDtoMapper.toTrip(tDto));
                    break;
                case "ALERT_PUBLISHED":
                    ApiDtos.ServiceAlertDto aDto =
                            apiClient.gson().fromJson(json, ApiDtos.ServiceAlertDto.class);
                    ServiceAlert receivedAlert = TransitDtoMapper.toAlert(aDto);
                    applyAlertUpdate(receivedAlert);
                    emitServiceAlertEventsFromAlert(receivedAlert);
                    break;
                case "CROWDING_REPORT_ADDED":
                    ApiDtos.CrowdingReportDto rDto =
                            apiClient.gson().fromJson(json, ApiDtos.CrowdingReportDto.class);
                    CrowdingReport report = TransitDtoMapper.toCrowdingReport(rDto);
                    if (report != null) {
                        synchronized (stateLock) {
                            crowdingReports.add(report);
                        }
                        notifyCrowdingReportsChanged();
                    }
                    break;
                case "LINE_PATH_UPDATED":
                    ApiDtos.BusLineDto lDto =
                            apiClient.gson().fromJson(json, ApiDtos.BusLineDto.class);
                    BusLine updatedLine;
                    synchronized (stateLock) {
                        updatedLine = TransitDtoMapper.toLine(lDto, stopsById);
                        if (updatedLine != null) {
                            linesById.put(updatedLine.getId(), updatedLine);
                        }
                    }
                    if (updatedLine != null) {
                        notifyLinesChanged();
                    }
                    break;
                case "TRIP_EVENT":
                    ApiDtos.TripEventDto eDto =
                            apiClient.gson().fromJson(json, ApiDtos.TripEventDto.class);
                    TripEvent event;
                    synchronized (stateLock) {
                        event = TransitDtoMapper.toTripEvent(eDto, tripsById, linesById);
                    }
                    if (event != null) {
                        if (event.getType() == TripEvent.Type.SERVICE_ALERT) {
                            notifyServiceAlertIfNew(event);
                        } else {
                            notifyTripEvent(event);
                        }
                    }
                    break;
                default:
                    // CONNECTED / HEARTBEAT
                    break;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Errore parsing evento SSE " + type + ": " + e.getMessage());
        }
    }

    private void applyTripUpdate(ScheduledTrip trip) {
        if (trip == null) {
            return;
        }
        boolean removedAlerts = false;
        synchronized (stateLock) {
            ScheduledTrip previous = tripsById.put(trip.getId(), trip);
            if (trip.getStatus() == TripStatus.COMPLETED) {
                removedAlerts = alerts.removeIf(alert -> trip.getId().equals(alert.getTripId()));
            } else if (trip.isCancelled()) {
                removedAlerts = alerts.removeIf(
                        alert -> trip.getId().equals(alert.getTripId())
                                && !ServiceAlertPolicy.isCancellationAlert(alert));
            } else if (previous != null && previous.isCancelled() && !trip.isCancelled()) {
                removedAlerts = alerts.removeIf(
                        alert -> trip.getId().equals(alert.getTripId())
                                && ServiceAlertPolicy.isCancellationAlert(alert));
            }
        }
        notifyTripsChanged();
        if (removedAlerts) {
            notifyAlertsChanged();
        }
    }

    private void applyAlertUpdate(ServiceAlert alert) {
        replaceAlertUpdate(null, alert);
    }

    private void replaceAlertUpdate(String optimisticId, ServiceAlert alert) {
        if (alert == null) {
            return;
        }
        synchronized (stateLock) {
            if (isAlertForCompletedTripLocked(alert)) {
                return;
            }
            if (!ServiceAlertPolicy.isCancellationAlert(alert) && isAlertForCancelledTripLocked(alert)) {
                return;
            }
            alerts.removeIf(existing ->
                    existing.getId().equals(alert.getId())
                            || existing.getId().equals(optimisticId)
                            || isSupersededByAlert(existing, alert)
                            || isSameNonDelayTripAlert(existing, alert));
            alerts.add(0, alert);
        }
        notifyAlertsChanged();
    }

    private boolean isAlertForCompletedTripLocked(ServiceAlert alert) {
        if (alert.getTripId() == null) {
            return false;
        }
        ScheduledTrip trip = tripsById.get(alert.getTripId());
        return trip != null && trip.getStatus() == TripStatus.COMPLETED;
    }

    private boolean isAlertForCancelledTripLocked(ServiceAlert alert) {
        if (alert.getTripId() == null) {
            return false;
        }
        ScheduledTrip trip = tripsById.get(alert.getTripId());
        return trip != null && trip.isCancelled();
    }

    private static boolean isSupersededByAlert(ServiceAlert existing, ServiceAlert incoming) {
        if (ServiceAlertPolicy.isCancellationAlert(incoming)) {
            return incoming.getTripId() != null && incoming.getTripId().equals(existing.getTripId());
        }
        if (incoming.getDelayMinutes() > 0 && existing.getDelayMinutes() > 0) {
            if (incoming.getTripId() != null) {
                return incoming.getTripId().equals(existing.getTripId());
            }
            return existing.getTripId() == null && incoming.getLineId().equals(existing.getLineId());
        }
        return false;
    }

    private static boolean isSameNonDelayTripAlert(ServiceAlert a, ServiceAlert b) {
        return a.getDelayMinutes() == 0
                && b.getDelayMinutes() == 0
                && a.getTripId() != null
                && a.getTripId().equals(b.getTripId())
                && a.getMessage().equalsIgnoreCase(b.getMessage());
    }

    /**
     * Fallback retrocompatibile per avvisi senza ritardo (es. deviazione temporanea sul percorso):
     * sintetizza il {@link TripEvent.Type#SERVICE_ALERT} anche se il server remoto emette solo
     * {@code ALERT_PUBLISHED}; la deduplicazione impedisce doppie notifiche quando il server
     * emette anche {@code TRIP_EVENT(SERVICE_ALERT)}.
     */
    private void emitServiceAlertEventsFromAlert(ServiceAlert alert) {
        if (alert == null || alert.getDelayMinutes() > 0 || alert.getId().startsWith("cancel-")) {
            return;
        }
        List<TripEvent> events = new ArrayList<>();
        synchronized (stateLock) {
            BusLine line = linesById.get(alert.getLineId());
            if (line == null) {
                return;
            }
            if (alert.getTripId() != null) {
                ScheduledTrip trip = tripsById.get(alert.getTripId());
                if (trip != null && !trip.isCancelled() && trip.getStatus() != TripStatus.COMPLETED) {
                    events.add(new TripEvent(
                            TripEvent.Type.SERVICE_ALERT, trip, line, alert.getMessage(), 0));
                }
            } else {
                for (ScheduledTrip trip : tripsById.values()) {
                    if (trip.getLineId().equals(line.getId()) && trip.isLive()) {
                        events.add(new TripEvent(
                                TripEvent.Type.SERVICE_ALERT, trip, line, alert.getMessage(), 0));
                    }
                }
            }
        }
        for (TripEvent event : events) {
            notifyServiceAlertIfNew(event);
        }
    }

    private void notifyServiceAlertIfNew(TripEvent event) {
        String key = event.getTrip().getId() + "|" + event.getMessage();
        long now = System.currentTimeMillis();
        synchronized (stateLock) {
            Long prev = recentServiceAlertNotifiedAt.get(key);
            if (prev != null && (now - prev) < SERVICE_ALERT_DEDUP_MS) {
                return;
            }
            recentServiceAlertNotifiedAt.entrySet()
                    .removeIf(entry -> (now - entry.getValue()) >= SERVICE_ALERT_DEDUP_MS);
            recentServiceAlertNotifiedAt.put(key, now);
        }
        notifyTripEvent(event);
    }

    // --- Letture da cache --------------------------------------------------------------------

    @Override
    public List<BusLine> getLines() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(linesById.values()));
        }
    }

    @Override
    public BusLine getLine(String lineId) {
        synchronized (stateLock) {
            BusLine line = linesById.get(lineId);
            if (line == null) {
                throw new IllegalArgumentException("Linea inesistente: " + lineId);
            }
            return line;
        }
    }

    @Override
    public List<BusStop> getStops() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(stops));
        }
    }

    @Override
    public BusStop getStop(String stopId) {
        synchronized (stateLock) {
            BusStop stop = stopsById.get(stopId);
            if (stop == null) {
                throw new IllegalArgumentException("Fermata inesistente: " + stopId);
            }
            return stop;
        }
    }

    @Override
    public List<ScheduledTrip> getTrips() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(tripsById.values()));
        }
    }

    @Override
    public List<ScheduledTrip> getTripsForLine(String lineId) {
        List<ScheduledTrip> result = new ArrayList<>();
        synchronized (stateLock) {
            for (ScheduledTrip trip : tripsById.values()) {
                if (trip.getLineId().equals(lineId)) {
                    result.add(trip);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    @Override
    public ScheduledTrip getTrip(String tripId) {
        synchronized (stateLock) {
            ScheduledTrip trip = tripsById.get(tripId);
            if (trip == null) {
                throw new IllegalArgumentException("Corsa inesistente: " + tripId);
            }
            return trip;
        }
    }

    @Override
    public List<VehiclePosition> getCurrentVehicles() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(activeVehicles.values()));
        }
    }

    @Override
    public List<ServiceAlert> getActiveAlerts() {
        long now = System.currentTimeMillis();
        synchronized (stateLock) {
            return ServiceAlertPolicy.normalizeActiveAlerts(alerts, tripsById, now);
        }
    }

    @Override
    public List<CrowdingReport> getCrowdingReports() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(crowdingReports));
        }
    }

    // --- Comandi autista (optimistic update + REST asincrono ordinato) -----------------------
    // Strategia comune a tutti i comandi sottostanti:
    // 1. Validazione sincrona delle precondizioni locali e aggiornamento ottimistico immediato
    //    della cache + UI, così l'autista riceve feedback istantaneo senza attendere la rete.
    // 2. Invio della richiesta REST autenticata (JWT Bearer) sulla coda FIFO `commandExecutor`.
    // 3. Per le transizioni di stato critiche (start/end/cancel/liveCrowding), se la chiamata
    //    remota fallisce (es. 401 token scaduto o 409 conflitto di stato), viene lanciato
    //    `refreshBootstrapAsync()` per riallineare la cache locale alla verità del server.

    @Override
    public void submitCrowdingReport(CrowdingReport report) {
        if (report == null) {
            throw new IllegalArgumentException("Report obbligatorio");
        }
        getLine(report.getLineId());
        synchronized (stateLock) {
            crowdingReports.add(report);
        }
        notifyCrowdingReportsChanged();

        ApiDtos.CreateCrowdingReportRequest body = new ApiDtos.CreateCrowdingReportRequest(
                report.getTripId(), report.getLineId(), report.getMinuteOfDay(),
                report.getLevel().name(), report.getNote());
        commandExecutor.execute(() -> {
            try {
                apiClient.post("/api/v1/driver/crowding-reports", body, true,
                        ApiDtos.CrowdingReportDto.class);
            } catch (IOException e) {
                Log.w(TAG, "Invio report affollamento fallito: " + e.getMessage());
            }
        });
    }

    @Override
    public void publishAlert(ServiceAlert alert) {
        if (alert == null) {
            throw new IllegalArgumentException("Avviso obbligatorio");
        }
        getLine(alert.getLineId());
        boolean updatedTrip = false;
        synchronized (stateLock) {
            if (alert.getTripId() != null) {
                ScheduledTrip target = tripsById.get(alert.getTripId());
                if (target != null && (target.isCancelled() || target.getStatus() == TripStatus.COMPLETED)) {
                    return;
                }
                if (alert.getDelayMinutes() == 0) {
                    long now = System.currentTimeMillis();
                    for (ServiceAlert existing : alerts) {
                        if (existing.isActiveAt(now) && isSameNonDelayTripAlert(existing, alert)) {
                            return;
                        }
                    }
                } else if (target != null) {
                    tripsById.put(target.getId(), target.withDelay(alert.getDelayMinutes()));
                    updatedTrip = true;
                }
            }
        }
        if (updatedTrip) {
            notifyTripsChanged();
        }
        applyAlertUpdate(alert);

        final String optimisticId = alert.getId();
        ApiDtos.PublishAlertRequest body = new ApiDtos.PublishAlertRequest(
                alert.getLineId(), alert.getTripId(), alert.getMessage(), alert.getDelayMinutes());
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ServiceAlertDto created = apiClient.post(
                        "/api/v1/driver/alerts", body, true, ApiDtos.ServiceAlertDto.class);
                ServiceAlert mapped = TransitDtoMapper.toAlert(created);
                if (mapped != null) {
                    replaceAlertUpdate(optimisticId, mapped);
                }
            } catch (IOException e) {
                Log.w(TAG, "Pubblicazione avviso fallita: " + e.getMessage());
            }
        });
    }

    @Override
    public void startTrip(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        ScheduledTrip current = getTrip(tripId);
        if (current.isCancelled()) {
            throw new IllegalStateException("Impossibile avviare una corsa cancellata: " + tripId);
        }
        applyTripUpdate(current.withStatus(TripStatus.ACTIVE));

        String encoded = encodeSegment(tripId);
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ScheduledTripDto dto = apiClient.post(
                        "/api/v1/driver/trips/" + encoded + "/start",
                        null, true, ApiDtos.ScheduledTripDto.class);
                applyTripUpdate(TransitDtoMapper.toTrip(dto));
            } catch (IOException e) {
                Log.w(TAG, "Avvio corsa remoto fallito: " + e.getMessage());
                refreshBootstrapAsync();
            }
        });
    }

    @Override
    public void updateVehiclePosition(VehiclePosition position) {
        if (position == null) {
            throw new IllegalArgumentException("Posizione obbligatoria");
        }
        getLine(position.getLineId());
        synchronized (stateLock) {
            activeVehicles.put(position.getTripId(), position);
        }
        notifyVehiclesChanged();

        String encoded = encodeSegment(position.getTripId());
        ApiDtos.UpdatePositionRequest body = new ApiDtos.UpdatePositionRequest(
                position.getPosition().getLatitude(),
                position.getPosition().getLongitude(),
                position.getBearing(),
                position.getTimestampMillis());
        commandExecutor.execute(() -> {
            try {
                apiClient.put("/api/v1/driver/trips/" + encoded + "/position",
                        body, true, ApiDtos.VehiclePositionDto.class);
            } catch (IOException e) {
                Log.w(TAG, "Invio posizione GPS fallito: " + e.getMessage());
            }
        });
    }

    @Override
    public void endTrip(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        boolean removedVehicle;
        boolean removedAlerts;
        synchronized (stateLock) {
            ScheduledTrip current = tripsById.get(tripId);
            if (current != null && !current.isCancelled()) {
                tripsById.put(tripId, current.withStatus(TripStatus.COMPLETED));
            }
            removedVehicle = activeVehicles.remove(tripId) != null;
            removedAlerts = alerts.removeIf(alert -> tripId.equals(alert.getTripId()));
        }
        notifyTripsChanged();
        if (removedVehicle) {
            notifyVehiclesChanged();
        }
        if (removedAlerts) {
            notifyAlertsChanged();
        }

        String encoded = encodeSegment(tripId);
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ScheduledTripDto dto = apiClient.post(
                        "/api/v1/driver/trips/" + encoded + "/end",
                        null, true, ApiDtos.ScheduledTripDto.class);
                applyTripUpdate(TransitDtoMapper.toTrip(dto));
            } catch (IOException e) {
                Log.w(TAG, "Chiusura corsa remota fallita: " + e.getMessage());
                refreshBootstrapAsync();
            }
        });
    }

    @Override
    public void cancelTrip(String tripId, LocalDate date, String reason) {
        if (date == null) {
            throw new IllegalArgumentException("Data cancellazione obbligatoria");
        }
        if (reason == null || reason.trim().isEmpty()) {
            throw new IllegalArgumentException("Motivazione obbligatoria");
        }
        ScheduledTrip current = getTrip(tripId);
        boolean isToday = date.equals(LocalDate.now());
        boolean removedVehicle = false;
        boolean removedAlerts = false;
        synchronized (stateLock) {
            tripsById.put(tripId, current.cancelledOn(date, reason));
            if (isToday) {
                removedVehicle = activeVehicles.remove(tripId) != null;
                removedAlerts = alerts.removeIf(a -> tripId.equals(a.getTripId()));
            }
        }
        notifyTripsChanged();
        if (removedVehicle) {
            notifyVehiclesChanged();
        }
        if (removedAlerts) {
            notifyAlertsChanged();
        }

        String encoded = encodeSegment(tripId);
        ApiDtos.CancelTripRequest body = new ApiDtos.CancelTripRequest(reason.trim(), date.toString());
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ScheduledTripDto dto = apiClient.post(
                        "/api/v1/driver/trips/" + encoded + "/cancel",
                        body, true, ApiDtos.ScheduledTripDto.class);
                applyTripUpdate(TransitDtoMapper.toTrip(dto));
            } catch (IOException e) {
                Log.w(TAG, "Cancellazione corsa remota fallita: " + e.getMessage());
                refreshBootstrapAsync();
            }
        });
    }

    @Override
    public void restoreTrip(String tripId, LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("Data ripristino obbligatoria");
        }
        ScheduledTrip current = getTrip(tripId);
        boolean isToday = date.equals(LocalDate.now());
        boolean removedAlerts = false;
        synchronized (stateLock) {
            tripsById.put(tripId, current.restoredOn(date));
            if (isToday) {
                removedAlerts = alerts.removeIf(
                        a -> tripId.equals(a.getTripId()) && ServiceAlertPolicy.isCancellationAlert(a));
            }
        }
        notifyTripsChanged();
        if (removedAlerts) {
            notifyAlertsChanged();
        }

        String encoded = encodeSegment(tripId);
        ApiDtos.RestoreTripRequest body = new ApiDtos.RestoreTripRequest(date.toString());
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ScheduledTripDto dto = apiClient.post(
                        "/api/v1/driver/trips/" + encoded + "/restore",
                        body, true, ApiDtos.ScheduledTripDto.class);
                applyTripUpdate(TransitDtoMapper.toTrip(dto));
            } catch (IOException e) {
                Log.w(TAG, "Ripristino corsa remoto fallito: " + e.getMessage());
                refreshBootstrapAsync();
            }
        });
    }

    @Override
    public void updateLiveCrowding(String tripId, CrowdingLevel level) {
        if (level == null) {
            throw new IllegalArgumentException("Livello affollamento obbligatorio");
        }
        ScheduledTrip current = getTrip(tripId);
        if (current.getStatus() == TripStatus.CANCELLED || current.getStatus() == TripStatus.COMPLETED) {
            throw new IllegalStateException("La corsa non è attiva: " + tripId);
        }
        applyTripUpdate(current.withLiveCrowding(level));

        String encoded = encodeSegment(tripId);
        ApiDtos.UpdateCrowdingRequest body = new ApiDtos.UpdateCrowdingRequest(level.name());
        commandExecutor.execute(() -> {
            try {
                ApiDtos.ScheduledTripDto dto = apiClient.put(
                        "/api/v1/driver/trips/" + encoded + "/crowding",
                        body, true, ApiDtos.ScheduledTripDto.class);
                applyTripUpdate(TransitDtoMapper.toTrip(dto));
            } catch (IOException e) {
                Log.w(TAG, "Aggiornamento affollamento live fallito: " + e.getMessage());
                refreshBootstrapAsync();
            }
        });
    }

    @Override
    public void updateLineRoadPath(String lineId, List<GeoPoint> roadPath) {
        if (roadPath == null || roadPath.size() < 2) {
            throw new IllegalArgumentException("Il tracciato richiede almeno due punti");
        }
        BusLine current = getLine(lineId);
        synchronized (stateLock) {
            linesById.put(lineId, current.withPath(roadPath));
        }
        notifyLinesChanged();

        String encoded = encodeSegment(lineId);
        ApiDtos.UpdateRoadPathRequest body =
                new ApiDtos.UpdateRoadPathRequest(TransitDtoMapper.toGeoPointDtos(roadPath));
        commandExecutor.execute(() -> {
            try {
                apiClient.put("/api/v1/driver/lines/" + encoded + "/road-path",
                        body, true, ApiDtos.BusLineDto.class);
            } catch (IOException e) {
                Log.w(TAG, "Aggiornamento tracciato linea fallito: " + e.getMessage());
            }
        });
    }

    // --- Listener ----------------------------------------------------------------------------

    /**
     * Registra un listener UI e gli consegna immediatamente lo snapshot corrente di veicoli,
     * avvisi e corse sul Main Thread (semantica "sticky"), così un nuovo Fragment/ViewModel
     * non deve attendere il prossimo evento SSE per visualizzare i dati live.
     */
    @Override
    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.addIfAbsent(listener);
        List<VehiclePosition> vehiclesSnapshot = getCurrentVehicles();
        List<ServiceAlert> alertsSnapshot = getActiveAlerts();
        List<ScheduledTrip> tripsSnapshot = getTrips();
        mainExecutor.execute(() -> {
            listener.onVehiclesChanged(vehiclesSnapshot);
            listener.onAlertsChanged(alertsSnapshot);
            listener.onTripsChanged(tripsSnapshot);
        });
    }

    @Override
    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyVehiclesChanged() {
        List<VehiclePosition> snapshot = getCurrentVehicles();
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onVehiclesChanged(snapshot);
            }
        });
    }

    private void notifyAlertsChanged() {
        List<ServiceAlert> snapshot = getActiveAlerts();
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onAlertsChanged(snapshot);
            }
        });
    }

    private void notifyTripsChanged() {
        List<ScheduledTrip> snapshot = getTrips();
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onTripsChanged(snapshot);
            }
        });
    }

    private void notifyLinesChanged() {
        List<BusLine> snapshot = getLines();
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onLinesChanged(snapshot);
            }
        });
    }

    private void notifyTripEvent(TripEvent event) {
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onTripEvent(event);
            }
        });
    }

    private void notifyCrowdingReportsChanged() {
        mainExecutor.execute(() -> {
            for (Listener l : listeners) {
                l.onCrowdingReportsChanged();
            }
        });
    }

    /**
     * Codifica in URL-encoding un singolo segmento di path (es. {@code tripId} o {@code lineId})
     * per proteggere gli endpoint REST da eventuali caratteri riservati negli identificativi.
     */
    private static String encodeSegment(String raw) {
        try {
            return URLEncoder.encode(raw, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return raw;
        }
    }
}
