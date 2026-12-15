package com.example.tuttiabordo.data.remote;

import com.google.gson.Gson;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;

/**
 * Client HTTP e SSE centralizzato verso il backend TuttiABordo, costruito su OkHttp e Gson.
 *
 * <p>Gestisce due istanze {@link OkHttpClient} che condividono lo stesso connection pool interno
 * (via {@code newBuilder()}):
 * <ul>
 *   <li>{@code httpClient}: per le chiamate REST brevi, con timeout espliciti di connessione,
 *       lettura e scrittura per evitare blocchi prolungati su reti mobili instabili.</li>
 *   <li>{@code sseClient}: derivato dal primo ma con {@code readTimeout = 0} (infinito),
 *       indispensabile affinché la connessione Server-Sent Events verso
 *       {@code /api/v1/transit/stream} resti aperta tra un evento e l'heartbeat successivo.</li>
 * </ul>
 *
 * <p>Tutte le chiamate REST ({@link #get}, {@link #post}, {@link #put}) sono sincrone e devono
 * essere invocate su un thread di background.
 */
public final class ApiClient {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    /**
     * Eccezione dedicata agli errori applicativi/HTTP restituiti dal backend (codici 4xx/5xx)
     * o alla mancanza locale del token JWT prima dell'invio di una richiesta autenticata.
     * Espone {@link #getStatusCode()} per permettere ai repository di distinguere, ad esempio,
     * un errore di credenziali (401/403) da un guasto temporaneo del server (5xx).
     */
    public static final class ApiException extends IOException {
        private final int statusCode;

        public ApiException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int getStatusCode() {
            return statusCode;
        }
    }

    private final String baseUrl;
    private final TokenStore tokenStore;
    private final Gson gson = new Gson();
    private final OkHttpClient httpClient;
    private final OkHttpClient sseClient;

    public ApiClient(String baseUrl, TokenStore tokenStore) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("API base URL obbligatorio");
        }
        // Rimuove eventuali slash finali così la concatenazione (baseUrl + "/api/...") è sempre pulita.
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.tokenStore = tokenStore;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build();
        // newBuilder() riutilizza il pool di connessioni e il dispatcher, azzerando solo il readTimeout
        // per impedire a OkHttp di chiudere lo stream SSE dopo 15 secondi di inattività.
        this.sseClient = httpClient.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build();
    }

    /**
     * Espone l'istanza {@link Gson} condivisa per deserializzare anche i payload degli eventi SSE.
     */
    public Gson gson() {
        return gson;
    }

    /**
     * Esegue una richiesta HTTP GET pubblica (senza header {@code Authorization}) e deserializza
     * la risposta JSON nel tipo richiesto.
     */
    public <T> T get(String path, Class<T> responseType) throws IOException {
        Request request = baseRequest(path, false).get().build();
        return execute(request, responseType);
    }

    /**
     * Esegue una richiesta HTTP POST con payload serializzato in JSON.
     *
     * <p>Se {@code body} è {@code null} (es. comandi {@code /start} o {@code /end}), invia comunque
     * un corpo vuoto con Content-Type JSON come richiesto da OkHttp per i metodi POST.
     *
     * @param authenticated se {@code true}, allega l'header {@code Authorization: Bearer <jwt>}
     */
    public <T> T post(String path, Object body, boolean authenticated, Class<T> responseType)
            throws IOException {
        RequestBody reqBody = body == null
                ? RequestBody.create("", JSON)
                : RequestBody.create(gson.toJson(body), JSON);
        Request request = baseRequest(path, authenticated).post(reqBody).build();
        return execute(request, responseType);
    }

    /**
     * Esegue una richiesta HTTP PUT con payload JSON (usata per aggiornamenti idempotenti
     * di stato live come posizione GPS, affollamento o percorso stradale).
     *
     * @param authenticated se {@code true}, allega l'header {@code Authorization: Bearer <jwt>}
     */
    public <T> T put(String path, Object body, boolean authenticated, Class<T> responseType)
            throws IOException {
        RequestBody reqBody = RequestBody.create(gson.toJson(body), JSON);
        Request request = baseRequest(path, authenticated).put(reqBody).build();
        return execute(request, responseType);
    }

    /**
     * Apre una connessione Server-Sent Events verso il percorso indicato usando {@code sseClient}.
     *
     * <p>Gli header {@code Accept: text/event-stream} e {@code Cache-Control: no-cache} segnalano
     * a eventuali proxy/gateway (incluso il reverse proxy di Azure App Service) di inoltrare il
     * flusso in tempo reale senza buffering né caching.
     */
    public EventSource openSse(String path, EventSourceListener listener) {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .get()
                .build();
        return EventSources.createFactory(sseClient).newEventSource(request, listener);
    }

    /**
     * Costruisce la richiesta base con URL completo e header comuni; se la chiamata richiede
     * autenticazione, legge il token valido da {@link TokenStore} e fallisce subito con
     * {@link ApiException} 401 qualora la sessione autista sia assente o già scaduta.
     */
    private Request.Builder baseRequest(String path, boolean authenticated) throws ApiException {
        Request.Builder builder = new Request.Builder()
                .url(baseUrl + path)
                .header("Accept", "application/json");
        if (authenticated) {
            String token = tokenStore != null ? tokenStore.getValidToken() : null;
            if (token == null) {
                throw new ApiException(401, "Sessione autista assente o scaduta");
            }
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    /**
     * Esegue la chiamata OkHttp chiudendo sempre la {@link Response} (try-with-resources) per
     * restituire la connessione al pool; converte gli status non 2xx in {@link ApiException}.
     */
    private <T> T execute(Request request, Class<T> responseType) throws IOException {
        try (Response response = httpClient.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String raw = responseBody != null ? responseBody.string() : "";
            if (!response.isSuccessful()) {
                throw new ApiException(response.code(),
                        raw.isEmpty() ? "HTTP " + response.code() : raw);
            }
            if (responseType == Void.class || raw.isEmpty()) {
                return null;
            }
            return gson.fromJson(raw, responseType);
        }
    }
}
