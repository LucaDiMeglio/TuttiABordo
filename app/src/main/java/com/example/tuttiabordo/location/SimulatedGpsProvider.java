package com.example.tuttiabordo.location;

import android.os.Handler;
import android.os.Looper;

import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.util.GeoMath;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Simulatore GPS che avanza lungo la polilinea stradale di una {@link BusLine} ogni 1,5 secondi
 * su un thread background dedicato, calcolando anche il {@code bearing} di marcia.
 * Supporta l'aggiornamento a caldo del tracciato ({@link #updatePath(List)}) quando
 * {@link RoadRouteResolver} completa la risoluzione OSRM, preservando l'avanzamento proporzionale.
 */
public final class SimulatedGpsProvider implements LocationProvider {

    private static final long DEFAULT_TICK_MS = 1500L;
    private static final double DEFAULT_STEP_METERS = 95.0;
    private static final double BEARING_LOOKAHEAD_METERS = 25.0;

    private final double stepMeters;
    private final long tickIntervalMs;
    private final boolean loopAtTerminus;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private List<GeoPoint> path;
    private double totalLengthMeters;
    private double travelledMeters;

    private ScheduledExecutorService executor;
    private ScheduledFuture<?> task;
    private volatile boolean running;

    /** Simulatore standard per la console autista (si ferma al capolinea di arrivo). */
    public SimulatedGpsProvider(BusLine line) {
        this(line, 0.0, DEFAULT_STEP_METERS, DEFAULT_TICK_MS, false);
    }

    /** Simulatore configurabile con offset iniziale e passo personalizzato. */
    public SimulatedGpsProvider(BusLine line, double initialOffsetMeters, double stepMeters) {
        this(line, initialOffsetMeters, stepMeters, DEFAULT_TICK_MS, false);
    }

    /**
     * @param line                linea da percorrere
     * @param initialOffsetMeters distanza iniziale già percorsa in metri (&ge; 0)
     * @param stepMeters          avanzamento in metri ad ogni tick (&gt; 0)
     * @param tickIntervalMs      intervallo di aggiornamento in millisecondi (&gt; 0)
     * @param loopAtTerminus      se {@code true} riparte dal capolinea al termine (utile per demo live)
     * @throws IllegalArgumentException se un parametro viola le precondizioni
     */
    public SimulatedGpsProvider(BusLine line, double initialOffsetMeters, double stepMeters,
                                long tickIntervalMs, boolean loopAtTerminus) {
        if (line == null) {
            throw new IllegalArgumentException("Linea obbligatoria per la simulazione");
        }
        if (initialOffsetMeters < 0 || stepMeters <= 0 || tickIntervalMs <= 0) {
            throw new IllegalArgumentException("Parametri di simulazione non validi");
        }
        this.path = new ArrayList<>(line.getPath());
        this.totalLengthMeters = GeoMath.pathLengthMeters(this.path);
        this.travelledMeters = Math.min(initialOffsetMeters, this.totalLengthMeters);
        this.stepMeters = stepMeters;
        this.tickIntervalMs = tickIntervalMs;
        this.loopAtTerminus = loopAtTerminus;
    }

    /**
     * Sostituisce il tracciato con uno più dettagliato (es. polyline stradale OSRM),
     * mantenendo proporzionalmente l'avanzamento raggiunto dal veicolo.
     */
    public synchronized void updatePath(List<GeoPoint> newPath) {
        if (newPath == null || newPath.size() < 2) {
            return;
        }
        // Conserva la frazione già percorsa così il bus non salta indietro cambiando polilinea.
        double ratio = totalLengthMeters > 0 ? travelledMeters / totalLengthMeters : 0.0;
        this.path = new ArrayList<>(newPath);
        this.totalLengthMeters = GeoMath.pathLengthMeters(this.path);
        this.travelledMeters = Math.max(0.0, Math.min(this.totalLengthMeters, ratio * this.totalLengthMeters));
    }

    /** @return distanza già percorsa lungo il tracciato in metri */
    public synchronized double getTravelledMeters() {
        return travelledMeters;
    }

    @Override
    public synchronized void start(Callback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("Callback obbligatoria");
        }
        stop();

        if (travelledMeters >= totalLengthMeters) {
            travelledMeters = 0.0;
        }
        running = true;
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "simulated-gps-provider");
            t.setDaemon(true);
            return t;
        });

        task = executor.scheduleWithFixedDelay(() -> emitNextStep(callback),
                0L, tickIntervalMs, TimeUnit.MILLISECONDS);
    }

    private void emitNextStep(Callback callback) {
        if (!running) {
            return;
        }
        GeoPoint currentPoint;
        float bearing;
        boolean completed;
        synchronized (this) {
            if (!running) {
                return;
            }
            currentPoint = GeoMath.pointAtDistance(path, travelledMeters);
            // Guarda 25 m avanti lungo la polilinea per orientare l'icona nella direzione di marcia.
            GeoPoint ahead = GeoMath.pointAtDistance(
                    path, Math.min(totalLengthMeters, travelledMeters + BEARING_LOOKAHEAD_METERS));
            bearing = currentPoint.equals(ahead)
                    ? 0f
                    : GeoMath.bearingDegrees(currentPoint, ahead);

            completed = travelledMeters >= totalLengthMeters;
            if (completed) {
                if (loopAtTerminus) {
                    travelledMeters = 0.0;
                    completed = false;
                }
            } else {
                travelledMeters = Math.min(totalLengthMeters, travelledMeters + stepMeters);
            }
        }

        final boolean routeDone = completed;
        mainHandler.post(() -> {
            if (!running) {
                return;
            }
            callback.onLocationUpdate(currentPoint, bearing);
            if (routeDone) {
                stop();
                callback.onRouteCompleted();
            }
        });
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (task != null) {
            task.cancel(false);
            task = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
