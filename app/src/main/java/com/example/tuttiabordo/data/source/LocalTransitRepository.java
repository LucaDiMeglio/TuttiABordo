package com.example.tuttiabordo.data.source;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.domain.CrowdingPresentation;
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
import com.example.tuttiabordo.util.TimeUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

/**
 * Implementazione locale in memoria di {@link TransitRepository}, usata quando il backend remoto
 * non è configurato ({@code REMOTE_BACKEND_ENABLED == false}) e nei test unitari di ciclo di vita.
 * Collabora con {@link LocalTransitStore} per la persistenza su {@code SharedPreferences},
 * {@link DemoTripRunner} per i 2 mezzi dimostrativi e {@link RoadRouteResolver} per i tracciati OSRM;
 * tutte le notifiche agli {@link Listener} vengono consegnate sul Main Thread.
 */
public final class LocalTransitRepository implements TransitRepository {

    private static final DateTimeFormatter SHORT_DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM", Locale.ITALY);

    private final LocalTransitStore store;
    private final DemoTripRunner demoRunner = new DemoTripRunner();
    private final Executor mainThreadExecutor;
    private final Object stateLock = new Object();

    // Stato linee/fermate (le linee possono ricevere un path stradale aggiornato da OSRM)
    private final Map<String, BusLine> linesById = new LinkedHashMap<>();
    private final List<BusStop> stops;
    private final Map<String, BusStop> stopsById;

    // Stato mutabile protetto da stateLock
    private final Map<String, ScheduledTrip> tripsById = new LinkedHashMap<>();
    private final List<CrowdingReport> crowdingReports = new ArrayList<>();
    private final List<ServiceAlert> alerts = new ArrayList<>();
    private final Map<String, VehiclePosition> activeVehicles = new LinkedHashMap<>();

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    public LocalTransitRepository(Context context, RoadRouteResolver roadRouteResolver) {
        this(requireSharedPrefs(context), createAndroidMainExecutor(), roadRouteResolver, true);
    }

    /** Factory in memoria per unit test JUnit senza dipendenze da Looper o SharedPreferences. */
    static LocalTransitRepository createInMemoryForTesting() {
        return new LocalTransitRepository(null, Runnable::run, null, false);
    }

    private static SharedPreferences requireSharedPrefs(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        return context.getApplicationContext()
                .getSharedPreferences(LocalTransitStore.PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static Executor createAndroidMainExecutor() {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        return action -> {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action.run();
            } else {
                mainHandler.post(action);
            }
        };
    }

    private LocalTransitRepository(SharedPreferences prefs, Executor mainThreadExecutor,
                                   RoadRouteResolver roadRouteResolver, boolean startDemoTrips) {
        this.store = new LocalTransitStore(prefs);
        this.mainThreadExecutor = mainThreadExecutor;

        List<BusLine> createdLines = UnisaDatasetFactory.createLines();
        Map<String, BusStop> stopMap = new LinkedHashMap<>();
        synchronized (stateLock) {
            for (BusLine line : createdLines) {
                linesById.put(line.getId(), line);
                for (BusStop stop : line.getStops()) {
                    stopMap.putIfAbsent(stop.getId(), stop);
                }
            }
        }
        this.stopsById = Collections.unmodifiableMap(stopMap);

        List<BusStop> sortedStops = new ArrayList<>(stopMap.values());
        sortedStops.sort(Comparator.comparing(BusStop::getName));
        this.stops = Collections.unmodifiableList(sortedStops);

        List<ScheduledTrip> sortedTrips = new ArrayList<>(UnisaDatasetFactory.createTrips());
        sortedTrips.sort(Comparator.comparingInt(ScheduledTrip::getDepartureMinute)
                .thenComparing(ScheduledTrip::getLineId));

        Set<String> validLineIds = Collections.unmodifiableSet(linesById.keySet());
        long nowMillis = System.currentTimeMillis();
        Map<String, Map<LocalDate, String>> persistedCancellations = store.loadCancelledTrips();
        List<CrowdingReport> persistedReports = store.loadUserReports(validLineIds);
        List<ServiceAlert> persistedAlerts = store.loadUserAlerts(validLineIds, nowMillis);

        synchronized (stateLock) {
            for (ScheduledTrip trip : sortedTrips) {
                Map<LocalDate, String> cancelByDate = persistedCancellations.get(trip.getId());
                ScheduledTrip restored = trip;
                if (cancelByDate != null) {
                    for (Map.Entry<LocalDate, String> entry : cancelByDate.entrySet()) {
                        restored = restored.cancelledOn(entry.getKey(), entry.getValue());
                    }
                }
                tripsById.put(trip.getId(), restored);
            }
            crowdingReports.addAll(UnisaDatasetFactory.createSeedReports());
            crowdingReports.addAll(persistedReports);

            alerts.add(UnisaDatasetFactory.createDemoAlert(nowMillis));
            alerts.addAll(persistedAlerts);
        }

        if (startDemoTrips) {
            startPrepopulatedDemoTrips();
        }

        if (roadRouteResolver != null) {
            for (BusLine line : getLines()) {
                roadRouteResolver.resolveAsync(line, this::updateLineRoadPath);
            }
        }
    }

    private void startPrepopulatedDemoTrips() {
        int nowMin = TimeUtils.nowMinuteOfDay();
        ScheduledTrip trip17 = pickDemoTripForLine("17A", nowMin);
        ScheduledTrip trip11 = pickDemoTripForLine("11A", nowMin);

        if (trip17 != null) {
            launchBackgroundDemoTrip(trip17, 5, 0.22,
                    "Traffico intenso sul raccordo Salerno–Avellino (+5 min)");
        }
        if (trip11 != null) {
            launchBackgroundDemoTrip(trip11, 0, 0.42, null);
        }
    }

    private ScheduledTrip pickDemoTripForLine(String lineId, int nowMin) {
        ScheduledTrip closest = null;
        int bestDelta = Integer.MAX_VALUE;
        synchronized (stateLock) {
            for (ScheduledTrip trip : tripsById.values()) {
                if (!trip.getLineId().equals(lineId) || trip.isCancelled()) {
                    continue;
                }
                int delta = Math.abs(trip.getDepartureMinute() - nowMin);
                if (delta < bestDelta) {
                    bestDelta = delta;
                    closest = trip;
                }
            }
        }
        return closest;
    }

    private void launchBackgroundDemoTrip(ScheduledTrip trip, int delayMinutes,
                                          double initialRatio, String delayAlertMsg) {
        BusLine line;
        synchronized (stateLock) {
            line = linesById.get(trip.getLineId());
            if (line == null) {
                return;
            }
            ScheduledTrip updated = delayMinutes > 0
                    ? trip.withStatus(TripStatus.ACTIVE).withDelay(delayMinutes)
                    : trip.withStatus(TripStatus.ACTIVE);
            tripsById.put(trip.getId(), updated);

            if (delayMinutes > 0 && delayAlertMsg != null) {
                alerts.add(0, new ServiceAlert(
                        UnisaDatasetFactory.SEED_PREFIX + "delay-" + trip.getId(),
                        line.getId(), trip.getId(), delayAlertMsg, delayMinutes,
                        System.currentTimeMillis()));
            }
        }

        demoRunner.startDemoTrip(trip.getId(), line, initialRatio,
                position -> updateVehiclePositionInternal(position, false));
    }

    @Override
    public List<BusLine> getLines() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(linesById.values()));
        }
    }

    @Override
    public BusLine getLine(String lineId) {
        if (lineId == null || lineId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id linea obbligatorio");
        }
        synchronized (stateLock) {
            BusLine line = linesById.get(lineId);
            if (line == null) {
                throw new IllegalArgumentException("Linea non trovata: " + lineId);
            }
            return line;
        }
    }

    @Override
    public List<BusStop> getStops() {
        return stops;
    }

    @Override
    public BusStop getStop(String stopId) {
        if (stopId == null || stopId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id fermata obbligatorio");
        }
        BusStop stop = stopsById.get(stopId);
        if (stop == null) {
            throw new IllegalArgumentException("Fermata non trovata: " + stopId);
        }
        return stop;
    }

    @Override
    public List<ScheduledTrip> getTrips() {
        synchronized (stateLock) {
            return snapshotTripsLocked();
        }
    }

    @Override
    public List<ScheduledTrip> getTripsForLine(String lineId) {
        if (lineId == null || lineId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id linea obbligatorio");
        }
        synchronized (stateLock) {
            requireLineExistsLocked(lineId);
            List<ScheduledTrip> result = new ArrayList<>();
            for (ScheduledTrip trip : tripsById.values()) {
                if (trip.getLineId().equals(lineId)) {
                    result.add(trip);
                }
            }
            return Collections.unmodifiableList(result);
        }
    }

    @Override
    public ScheduledTrip getTrip(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        synchronized (stateLock) {
            ScheduledTrip trip = tripsById.get(tripId);
            if (trip == null) {
                throw new IllegalArgumentException("Corsa non trovata: " + tripId);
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
        synchronized (stateLock) {
            return activeAlertsLocked(System.currentTimeMillis());
        }
    }

    @Override
    public List<CrowdingReport> getCrowdingReports() {
        synchronized (stateLock) {
            return Collections.unmodifiableList(new ArrayList<>(crowdingReports));
        }
    }

    @Override
    public void submitCrowdingReport(CrowdingReport report) {
        if (report == null) {
            throw new IllegalArgumentException("Il report di affollamento non può essere null");
        }
        List<CrowdingReport> userReportsToSave;
        synchronized (stateLock) {
            requireLineExistsLocked(report.getLineId());
            crowdingReports.add(report);
            userReportsToSave = extractUserReportsLocked();
        }
        store.saveUserReportsAsync(userReportsToSave);
        notifyCrowdingReportsChanged();
    }

    @Override
    public void publishAlert(ServiceAlert alert) {
        if (alert == null) {
            throw new IllegalArgumentException("L'avviso di servizio non può essere null");
        }
        List<ServiceAlert> activeSnapshot;
        List<ServiceAlert> userAlertsToSave;
        List<ScheduledTrip> tripsSnapshot = null;
        List<TripEvent> eventsToEmit = new ArrayList<>();

        synchronized (stateLock) {
            BusLine line = requireLineExistsLocked(alert.getLineId());
            if (alert.getTripId() != null) {
                ScheduledTrip target = tripsById.get(alert.getTripId());
                if (target != null && (target.isCancelled() || target.getStatus() == TripStatus.COMPLETED)) {
                    return;
                }
                if (alert.getDelayMinutes() == 0
                        && hasActiveNonDelayAlertLocked(alert.getTripId(), alert.getMessage(),
                        System.currentTimeMillis())) {
                    return;
                }
            }
            if (alert.getDelayMinutes() > 0) {
                removePreviousDelayAlertsLocked(alert.getLineId(), alert.getTripId());
            }
            alerts.add(0, alert);

            if (alert.getDelayMinutes() > 0) {
                if (alert.getTripId() != null) {
                    ScheduledTrip t = tripsById.get(alert.getTripId());
                    if (t != null && !t.isCancelled() && t.getStatus() != TripStatus.COMPLETED) {
                        ScheduledTrip delayed = t.withDelay(alert.getDelayMinutes());
                        tripsById.put(t.getId(), delayed);
                        eventsToEmit.add(new TripEvent(TripEvent.Type.DELAYED, delayed, line,
                                alert.getMessage(), alert.getDelayMinutes()));
                    }
                } else {
                    for (ScheduledTrip t : new ArrayList<>(tripsById.values())) {
                        if (t.getLineId().equals(line.getId()) && t.isLive()) {
                            ScheduledTrip delayed = t.withDelay(alert.getDelayMinutes());
                            tripsById.put(t.getId(), delayed);
                            eventsToEmit.add(new TripEvent(TripEvent.Type.DELAYED, delayed, line,
                                    alert.getMessage(), alert.getDelayMinutes()));
                        }
                    }
                }
                tripsSnapshot = snapshotTripsLocked();
            } else {
                // Avviso senza ritardo numerico (es. deviazione temporanea sul percorso):
                // notifica chi segue la corsa senza alterarne lo stato in DELAYED.
                if (alert.getTripId() != null) {
                    ScheduledTrip t = tripsById.get(alert.getTripId());
                    if (t != null && !t.isCancelled() && t.getStatus() != TripStatus.COMPLETED) {
                        eventsToEmit.add(new TripEvent(TripEvent.Type.SERVICE_ALERT, t, line,
                                alert.getMessage(), 0));
                    }
                } else {
                    for (ScheduledTrip t : new ArrayList<>(tripsById.values())) {
                        if (t.getLineId().equals(line.getId()) && t.isLive()) {
                            eventsToEmit.add(new TripEvent(TripEvent.Type.SERVICE_ALERT, t, line,
                                    alert.getMessage(), 0));
                        }
                    }
                }
            }

            activeSnapshot = activeAlertsLocked(System.currentTimeMillis());
            userAlertsToSave = extractUserAlertsLocked();
        }

        store.saveUserAlertsAsync(userAlertsToSave);
        notifyAlertsChanged(activeSnapshot);
        if (tripsSnapshot != null) {
            notifyTripsChanged(tripsSnapshot);
        }
        for (TripEvent event : eventsToEmit) {
            notifyTripEvent(event);
        }
    }

    @Override
    public void startTrip(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        ScheduledTrip started;
        BusLine line;
        List<ScheduledTrip> tripsSnapshot;

        synchronized (stateLock) {
            ScheduledTrip existing = tripsById.get(tripId);
            if (existing == null) {
                throw new IllegalArgumentException("Corsa non trovata: " + tripId);
            }
            if (existing.isCancelled()) {
                throw new IllegalStateException("Impossibile avviare una corsa cancellata");
            }
            line = linesById.get(existing.getLineId());
            started = existing.withStatus(TripStatus.ACTIVE);
            tripsById.put(tripId, started);
            tripsSnapshot = snapshotTripsLocked();
        }
        demoRunner.stopDemoTrip(tripId);

        notifyTripsChanged(tripsSnapshot);
        if (line != null) {
            notifyTripEvent(new TripEvent(
                    TripEvent.Type.STARTED,
                    started,
                    line,
                    "Corsa delle " + TimeUtils.format(started.getDepartureMinute()) + " partita dal capolinea",
                    started.getDelayMinutes()));
        }
    }

    @Override
    public void updateVehiclePosition(VehiclePosition position) {
        updateVehiclePositionInternal(position, true);
    }

    private void updateVehiclePositionInternal(VehiclePosition position, boolean fromDriver) {
        if (position == null) {
            throw new IllegalArgumentException("La posizione del mezzo non può essere null");
        }
        List<VehiclePosition> vehiclesSnapshot;
        List<ScheduledTrip> tripsSnapshot = null;

        synchronized (stateLock) {
            requireLineExistsLocked(position.getLineId());
            ScheduledTrip trip = tripsById.get(position.getTripId());
            if (trip != null && (trip.isCancelled() || trip.getStatus() == TripStatus.COMPLETED)) {
                return;
            }
            if (fromDriver && trip != null && trip.getStatus() == TripStatus.SCHEDULED) {
                tripsById.put(trip.getId(), trip.withStatus(TripStatus.ACTIVE));
                tripsSnapshot = snapshotTripsLocked();
            }
            activeVehicles.put(position.getTripId(), position);
            vehiclesSnapshot = Collections.unmodifiableList(new ArrayList<>(activeVehicles.values()));
        }

        notifyVehiclesChanged(vehiclesSnapshot);
        if (tripsSnapshot != null) {
            notifyTripsChanged(tripsSnapshot);
        }
    }

    @Override
    public void endTrip(String tripId) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        List<VehiclePosition> vehiclesSnapshot = null;
        List<ScheduledTrip> tripsSnapshot = null;
        List<ServiceAlert> alertsSnapshot = null;
        List<ServiceAlert> userAlertsToSave = null;

        demoRunner.stopDemoTrip(tripId);
        synchronized (stateLock) {
            boolean removedVehicle = activeVehicles.remove(tripId) != null;
            ScheduledTrip existing = tripsById.get(tripId);
            if (existing != null && !existing.isCancelled() && existing.getStatus() != TripStatus.COMPLETED) {
                tripsById.put(tripId, existing.withStatus(TripStatus.COMPLETED));
                tripsSnapshot = snapshotTripsLocked();
            }
            boolean removedAlerts = alerts.removeIf(alert -> tripId.equals(alert.getTripId()));
            if (removedAlerts) {
                alertsSnapshot = activeAlertsLocked(System.currentTimeMillis());
                userAlertsToSave = extractUserAlertsLocked();
            }
            if (removedVehicle || tripsSnapshot != null) {
                vehiclesSnapshot = Collections.unmodifiableList(new ArrayList<>(activeVehicles.values()));
            }
        }
        if (userAlertsToSave != null) {
            store.saveUserAlertsAsync(userAlertsToSave);
        }
        if (vehiclesSnapshot != null) {
            notifyVehiclesChanged(vehiclesSnapshot);
        }
        if (tripsSnapshot != null) {
            notifyTripsChanged(tripsSnapshot);
        }
        if (alertsSnapshot != null) {
            notifyAlertsChanged(alertsSnapshot);
        }
    }

    @Override
    public void cancelTrip(String tripId, LocalDate date, String reason) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        if (date == null) {
            throw new IllegalArgumentException("Data cancellazione obbligatoria");
        }
        if (reason == null || reason.trim().isEmpty()) {
            throw new IllegalArgumentException("Motivazione cancellazione obbligatoria");
        }

        LocalDate today = LocalDate.now();
        boolean isToday = date.equals(today);
        ScheduledTrip cancelled;
        BusLine line;
        List<VehiclePosition> vehiclesSnapshot = null;
        List<ScheduledTrip> tripsSnapshot;
        List<ServiceAlert> alertsSnapshot = null;
        List<ServiceAlert> userAlertsToSave = null;
        Map<String, Map<LocalDate, String>> cancelledMapToSave;

        synchronized (stateLock) {
            ScheduledTrip existing = tripsById.get(tripId);
            if (existing == null) {
                throw new IllegalArgumentException("Corsa non trovata: " + tripId);
            }
            line = requireLineExistsLocked(existing.getLineId());
            if (isToday) {
                activeVehicles.remove(tripId);
                vehiclesSnapshot = Collections.unmodifiableList(new ArrayList<>(activeVehicles.values()));
            }

            cancelled = existing.cancelledOn(date, reason);
            tripsById.put(tripId, cancelled);

            if (isToday) {
                // La cancellazione sostituisce qualsiasi avviso precedente sulla corsa (ritardi, traffico, deviazioni).
                alerts.removeIf(a -> tripId.equals(a.getTripId()));
                String alertText = "Corsa " + TimeUtils.format(existing.getDepartureMinute())
                        + " cancellata: " + reason.trim();
                ServiceAlert alert = new ServiceAlert(
                        ServiceAlertPolicy.CANCELLATION_ID_PREFIX
                                + UUID.randomUUID().toString().substring(0, 8),
                        line.getId(), tripId, alertText, 0, System.currentTimeMillis());
                alerts.add(0, alert);
                alertsSnapshot = activeAlertsLocked(System.currentTimeMillis());
                userAlertsToSave = extractUserAlertsLocked();
            }

            tripsSnapshot = snapshotTripsLocked();
            cancelledMapToSave = extractCancelledTripsLocked();
        }

        if (isToday) {
            demoRunner.stopDemoTrip(tripId);
        }

        if (userAlertsToSave != null) {
            store.saveUserAlertsAsync(userAlertsToSave);
        }
        store.saveCancelledTripsAsync(cancelledMapToSave);

        if (vehiclesSnapshot != null) {
            notifyVehiclesChanged(vehiclesSnapshot);
        }
        notifyTripsChanged(tripsSnapshot);
        if (alertsSnapshot != null) {
            notifyAlertsChanged(alertsSnapshot);
        }
        String eventMessage = isToday
                ? "Corsa delle " + TimeUtils.format(cancelled.getDepartureMinute())
                + " cancellata (" + reason.trim() + ")"
                : "Corsa del " + date.format(SHORT_DATE_FMT) + " ore "
                + TimeUtils.format(cancelled.getDepartureMinute())
                + " cancellata (" + reason.trim() + ")";
        notifyTripEvent(new TripEvent(TripEvent.Type.CANCELLED, cancelled, line, eventMessage, 0));
    }

    @Override
    public void restoreTrip(String tripId, LocalDate date) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        if (date == null) {
            throw new IllegalArgumentException("Data ripristino obbligatoria");
        }

        LocalDate today = LocalDate.now();
        boolean isToday = date.equals(today);
        ScheduledTrip restored;
        BusLine line;
        List<ScheduledTrip> tripsSnapshot;
        List<ServiceAlert> alertsSnapshot = null;
        List<ServiceAlert> userAlertsToSave = null;
        Map<String, Map<LocalDate, String>> cancelledMapToSave;

        synchronized (stateLock) {
            ScheduledTrip existing = tripsById.get(tripId);
            if (existing == null) {
                throw new IllegalArgumentException("Corsa non trovata: " + tripId);
            }
            if (!existing.isCancelledOn(date)) {
                return;
            }
            line = requireLineExistsLocked(existing.getLineId());
            restored = existing.restoredOn(date);
            tripsById.put(tripId, restored);

            if (isToday) {
                boolean removedAlerts = alerts.removeIf(
                        a -> tripId.equals(a.getTripId()) && ServiceAlertPolicy.isCancellationAlert(a));
                if (removedAlerts) {
                    alertsSnapshot = activeAlertsLocked(System.currentTimeMillis());
                    userAlertsToSave = extractUserAlertsLocked();
                }
            }
            tripsSnapshot = snapshotTripsLocked();
            cancelledMapToSave = extractCancelledTripsLocked();
        }

        if (userAlertsToSave != null) {
            store.saveUserAlertsAsync(userAlertsToSave);
        }
        store.saveCancelledTripsAsync(cancelledMapToSave);

        notifyTripsChanged(tripsSnapshot);
        if (alertsSnapshot != null) {
            notifyAlertsChanged(alertsSnapshot);
        }
        String eventMessage = isToday
                ? "Corsa delle " + TimeUtils.format(restored.getDepartureMinute())
                + " ripristinata e nuovamente regolare"
                : "Corsa del " + date.format(SHORT_DATE_FMT) + " ore "
                + TimeUtils.format(restored.getDepartureMinute())
                + " ripristinata e nuovamente regolare";
        notifyTripEvent(new TripEvent(TripEvent.Type.RESTORED, restored, line, eventMessage, 0));
    }

    @Override
    public void updateLiveCrowding(String tripId, CrowdingLevel level) {
        if (tripId == null || tripId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id corsa obbligatorio");
        }
        if (level == null) {
            throw new IllegalArgumentException("Livello di affollamento live obbligatorio");
        }

        ScheduledTrip updated;
        BusLine line;
        List<ScheduledTrip> tripsSnapshot;

        synchronized (stateLock) {
            ScheduledTrip existing = tripsById.get(tripId);
            if (existing == null) {
                throw new IllegalArgumentException("Corsa non trovata: " + tripId);
            }
            if (existing.isCancelled() || existing.getStatus() == TripStatus.COMPLETED) {
                throw new IllegalStateException("Impossibile aggiornare l'affollamento di una corsa chiusa o cancellata");
            }
            line = requireLineExistsLocked(existing.getLineId());
            updated = existing.withLiveCrowding(level);
            tripsById.put(tripId, updated);
            tripsSnapshot = snapshotTripsLocked();
        }

        notifyTripsChanged(tripsSnapshot);
        notifyTripEvent(new TripEvent(
                TripEvent.Type.CROWDING_UPDATED,
                updated,
                line,
                "Affollamento aggiornato in diretta: " + CrowdingPresentation.liveLabel(level),
                updated.getDelayMinutes()));
    }

    @Override
    public void updateLineRoadPath(String lineId, List<GeoPoint> roadPath) {
        if (lineId == null || lineId.trim().isEmpty()) {
            throw new IllegalArgumentException("Id linea obbligatorio");
        }
        if (roadPath == null || roadPath.size() < 2) {
            throw new IllegalArgumentException("Il tracciato stradale richiede almeno 2 punti");
        }
        List<BusLine> linesSnapshot;

        synchronized (stateLock) {
            BusLine existing = requireLineExistsLocked(lineId);
            linesById.put(lineId, existing.withPath(roadPath));
            linesSnapshot = Collections.unmodifiableList(new ArrayList<>(linesById.values()));
        }

        demoRunner.updateRoadPathForLine(lineId, roadPath);
        notifyLinesChanged(linesSnapshot);
    }

    @Override
    public void addListener(Listener listener) {
        if (listener == null) {
            throw new IllegalArgumentException("Listener non può essere null");
        }
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }

        List<VehiclePosition> vehiclesSnapshot;
        List<ServiceAlert> alertsSnapshot;
        List<ScheduledTrip> tripsSnapshot;
        synchronized (stateLock) {
            vehiclesSnapshot = Collections.unmodifiableList(new ArrayList<>(activeVehicles.values()));
            alertsSnapshot = activeAlertsLocked(System.currentTimeMillis());
            tripsSnapshot = snapshotTripsLocked();
        }
        postToMain(() -> {
            if (listeners.contains(listener)) {
                listener.onVehiclesChanged(vehiclesSnapshot);
                listener.onAlertsChanged(alertsSnapshot);
                listener.onTripsChanged(tripsSnapshot);
            }
        });
    }

    @Override
    public void removeListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.remove(listener);
    }

    // --- Helper interni protetti da stateLock ------------------------------------------------

    private BusLine requireLineExistsLocked(String lineId) {
        BusLine line = linesById.get(lineId);
        if (line == null) {
            throw new IllegalArgumentException("Linea inesistente: " + lineId);
        }
        return line;
    }

    private List<ScheduledTrip> snapshotTripsLocked() {
        return Collections.unmodifiableList(new ArrayList<>(tripsById.values()));
    }

    private List<ServiceAlert> activeAlertsLocked(long nowMillis) {
        return ServiceAlertPolicy.normalizeActiveAlerts(alerts, tripsById, nowMillis);
    }

    private void removePreviousDelayAlertsLocked(String lineId, String tripId) {
        alerts.removeIf(existing -> existing.getDelayMinutes() > 0
                && (tripId != null
                        ? tripId.equals(existing.getTripId())
                        : existing.getTripId() == null && lineId.equals(existing.getLineId())));
    }

    private boolean hasActiveNonDelayAlertLocked(String tripId, String message, long nowMillis) {
        for (ServiceAlert existing : alerts) {
            if (existing.getDelayMinutes() == 0
                    && tripId.equals(existing.getTripId())
                    && existing.getMessage().equalsIgnoreCase(message)
                    && existing.isActiveAt(nowMillis)) {
                return true;
            }
        }
        return false;
    }

    private List<CrowdingReport> extractUserReportsLocked() {
        List<CrowdingReport> userReports = new ArrayList<>();
        for (CrowdingReport report : crowdingReports) {
            if (!report.getTripId().startsWith(UnisaDatasetFactory.SEED_PREFIX)) {
                userReports.add(report);
            }
        }
        return userReports;
    }

    private List<ServiceAlert> extractUserAlertsLocked() {
        long now = System.currentTimeMillis();
        List<ServiceAlert> userAlerts = new ArrayList<>();
        for (ServiceAlert alert : alerts) {
            if (!alert.getId().startsWith(UnisaDatasetFactory.SEED_PREFIX) && alert.isActiveAt(now)) {
                userAlerts.add(alert);
            }
        }
        return userAlerts;
    }

    private Map<String, Map<LocalDate, String>> extractCancelledTripsLocked() {
        LocalDate today = LocalDate.now();
        Map<String, Map<LocalDate, String>> cancelled = new HashMap<>();
        for (ScheduledTrip trip : tripsById.values()) {
            Map<LocalDate, String> validDates = new LinkedHashMap<>();
            for (Map.Entry<LocalDate, String> entry : trip.getCancelledDates().entrySet()) {
                if (!entry.getKey().isBefore(today)) {
                    validDates.put(entry.getKey(), entry.getValue());
                }
            }
            if (!validDates.isEmpty()) {
                cancelled.put(trip.getId(), validDates);
            }
        }
        return cancelled;
    }

    private void notifyVehiclesChanged(List<VehiclePosition> snapshot) {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onVehiclesChanged(snapshot);
            }
        });
    }

    private void notifyAlertsChanged(List<ServiceAlert> snapshot) {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onAlertsChanged(snapshot);
            }
        });
    }

    private void notifyTripsChanged(List<ScheduledTrip> snapshot) {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onTripsChanged(snapshot);
            }
        });
    }

    private void notifyLinesChanged(List<BusLine> snapshot) {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onLinesChanged(snapshot);
            }
        });
    }

    private void notifyTripEvent(TripEvent event) {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onTripEvent(event);
            }
        });
    }

    private void notifyCrowdingReportsChanged() {
        postToMain(() -> {
            for (Listener listener : listeners) {
                listener.onCrowdingReportsChanged();
            }
        });
    }

    private void postToMain(Runnable action) {
        mainThreadExecutor.execute(action);
    }
}
