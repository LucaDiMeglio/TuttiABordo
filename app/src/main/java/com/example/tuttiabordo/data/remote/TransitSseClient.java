package com.example.tuttiabordo.data.remote;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.Response;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;

/**
 * Client Server-Sent Events (SSE) responsabile di mantenere aperto lo stream in tempo reale
 * verso {@code /api/v1/transit/stream} con riconnessione automatica a backoff esponenziale.
 *
 * <p>Gestione della concorrenza e resilienza:
 * <ul>
 *   <li>{@code started} ({@link AtomicBoolean}) garantisce che {@link #start()} sia idempotente
 *       e impedisce la creazione di più stream paralleli sullo stesso repository.</li>
 *   <li>{@code activeSource} è {@code volatile} perché viene scritto dal thread dello scheduler
 *       e letto/cancellato potenzialmente da altri thread in {@link #stop()}.</li>
 *   <li>{@code hasConnectedOnce} distingue la prima connessione dalle riconnessioni successive:
 *       alla riconnessione passa {@code isReconnect = true} a {@link Callback#onConnected(boolean)}
 *       così il repository può rilanciare un {@code /bootstrap} per recuperare gli eventi persi
 *       durante la finestra di disconnessione.</li>
 *   <li>In caso di caduta di rete o chiusura lato server (es. timeout proxy Azure), il ritardo
 *       raddoppia ad ogni tentativo da 1s fino a un massimo di 30s per non saturare batteria e
 *       server, e si azzera subito appena la connessione torna attiva.</li>
 * </ul>
 */
final class TransitSseClient {

    private static final String TAG = "TransitSseClient";
    private static final String STREAM_PATH = "/api/v1/transit/stream";
    private static final long INITIAL_BACKOFF_MS = 1_000L;
    private static final long MAX_BACKOFF_MS = 30_000L;

    /**
     * Callback invocata sui thread di rete di OkHttp; chi la implementa deve sincronizzare
     * lo stato interno e fare dispatch sul Main Thread prima di aggiornare la UI.
     */
    interface Callback {
        /**
         * Notifica l'apertura dello stream SSE.
         *
         * @param isReconnect {@code false} alla prima apertura, {@code true} dopo una caduta
         *                    (segnala che è opportuno riallineare lo stato via REST bootstrap)
         */
        void onConnected(boolean isReconnect);

        /**
         * Notifica un singolo evento SSE con tipo (campo {@code event:}) e payload JSON grezzo
         * (campo {@code data:}).
         */
        void onEvent(String eventType, String jsonData);
    }

    private final ApiClient apiClient;
    private final Callback callback;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean hasConnectedOnce = new AtomicBoolean(false);
    private final AtomicLong backoffMs = new AtomicLong(INITIAL_BACKOFF_MS);
    private volatile EventSource activeSource;

    TransitSseClient(ApiClient apiClient, Callback callback) {
        this.apiClient = apiClient;
        this.callback = callback;
    }

    /**
     * Avvia lo stream SSE una sola volta; chiamate successive mentre è già avviato vengono ignorate.
     */
    void start() {
        if (started.compareAndSet(false, true)) {
            connectNow();
        }
    }

    /**
     * Arresta definitivamente il client, chiude l'eventuale {@link EventSource} attiva
     * e termina lo scheduler dei retry per evitare riconnessioni post-chiusura.
     */
    void stop() {
        started.set(false);
        EventSource current = activeSource;
        activeSource = null;
        if (current != null) {
            current.cancel();
        }
        scheduler.shutdownNow();
    }

    /**
     * Apre una nuova connessione {@link EventSource} verso il backend e collega i listener
     * di apertura, ricezione evento, chiusura ordinata ed errore di trasporto.
     */
    private void connectNow() {
        if (!started.get()) {
            return;
        }
        activeSource = apiClient.openSse(STREAM_PATH, new EventSourceListener() {
            @Override
            public void onOpen(@NonNull EventSource eventSource, @NonNull Response response) {
                // Connessione ristabilita: resetta il backoff esponenziale al valore minimo.
                backoffMs.set(INITIAL_BACKOFF_MS);
                // Alla prima apertura compareAndSet(false, true) restituisce true -> reconnect = false.
                // A tutte le aperture successive restituisce false -> reconnect = true.
                boolean reconnect = !hasConnectedOnce.compareAndSet(false, true);
                callback.onConnected(reconnect);
            }

            @Override
            public void onEvent(@NonNull EventSource eventSource, @Nullable String id,
                                @Nullable String type, @NonNull String data) {
                // Inoltra solo eventi tipizzati (event: ...), ignorando eventuali commenti/frame privi di nome.
                if (type != null && !type.isEmpty()) {
                    callback.onEvent(type, data);
                }
            }

            @Override
            public void onClosed(@NonNull EventSource eventSource) {
                // Anche una chiusura pulita lato server (es. restart App Service) richiede riconnessione.
                scheduleReconnect();
            }

            @Override
            public void onFailure(@NonNull EventSource eventSource, @Nullable Throwable t,
                                  @Nullable Response response) {
                Log.w(TAG, "Stream SSE interrotto: " + (t != null ? t.getMessage() : "connessione chiusa"));
                scheduleReconnect();
            }
        });
    }

    /**
     * Pianifica il prossimo tentativo di connessione calcolando in modo atomico il ritardo
     * corrente e preparando il raddoppio (limitato a {@link #MAX_BACKOFF_MS}) per l'eventuale
     * fallimento successivo.
     */
    private void scheduleReconnect() {
        if (!started.get()) {
            return;
        }
        long delay = backoffMs.getAndUpdate(prev -> Math.min(prev * 2L, MAX_BACKOFF_MS));
        try {
            scheduler.schedule(this::connectNow, delay, TimeUnit.MILLISECONDS);
        } catch (RuntimeException ignored) {
            // Scheduler già arrestato
        }
    }
}
