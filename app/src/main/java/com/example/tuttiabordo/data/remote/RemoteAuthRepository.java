package com.example.tuttiabordo.data.remote;

import android.os.Handler;
import android.os.Looper;

import com.example.tuttiabordo.data.repository.AuthRepository;
import com.example.tuttiabordo.model.UserRole;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Implementazione remota di {@link AuthRepository} che autentica gli autisti contro
 * {@code POST /api/v1/auth/login} e persiste il token JWT ottenuto in {@link TokenStore}.
 *
 * <p>Gestione dei thread: la UI Android invoca {@link #loginDriverAsync}, che esegue la chiamata
 * di rete su un {@link ExecutorService} dedicato a singolo thread (evitando {@code NetworkOnMainThreadException}
 * e serializzando eventuali click ripetuti) e recapita sempre la callback sul Main Thread tramite
 * {@code mainHandler}.
 */
public final class RemoteAuthRepository implements AuthRepository {

    private final ApiClient apiClient;
    private final TokenStore tokenStore;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public RemoteAuthRepository(ApiClient apiClient, TokenStore tokenStore) {
        if (apiClient == null || tokenStore == null) {
            throw new IllegalArgumentException("ApiClient e TokenStore sono obbligatori");
        }
        this.apiClient = apiClient;
        this.tokenStore = tokenStore;
    }

    /**
     * Variante sincrona del login autista (da invocare solo fuori dal Main Thread, ad es. in test
     * o flussi background). In caso di successo salva il JWT e i metadati dell'autista nello store.
     */
    @Override
    public boolean loginDriver(String username, String password) {
        if (username == null || password == null
                || username.trim().isEmpty() || password.isEmpty()) {
            return false;
        }
        try {
            // authenticated = false perché l'endpoint /api/v1/auth/login è pubblico.
            ApiDtos.LoginResponse res = apiClient.post(
                    "/api/v1/auth/login",
                    new ApiDtos.LoginRequest(username.trim(), password),
                    false,
                    ApiDtos.LoginResponse.class);
            if (res == null || res.token == null || res.token.trim().isEmpty()) {
                return false;
            }
            tokenStore.saveDriverSession(res.token, res.driverId, res.fullName, res.expiresAtMillis);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    /**
     * Variante asincrona usata dalla schermata di login per non bloccare la UI.
     *
     * <p>Distingue semanticamente gli esiti per mostrare messaggi mirati all'utente:
     * <ul>
     *   <li>Campi vuoti o HTTP 400/401/403 → {@link LoginCallback#onInvalidCredentials()}.</li>
     *   <li>Altri codici HTTP (es. 5xx) o errori di rete/timeout → {@link LoginCallback#onNetworkError(String)}.</li>
     *   <li>Token valido ricevuto → salvataggio in {@link TokenStore} e {@link LoginCallback#onSuccess()}.</li>
     * </ul>
     */
    @Override
    public void loginDriverAsync(String username, String password, LoginCallback callback) {
        if (callback == null) {
            return;
        }
        if (username == null || password == null
                || username.trim().isEmpty() || password.isEmpty()) {
            mainHandler.post(callback::onInvalidCredentials);
            return;
        }
        executor.execute(() -> {
            try {
                ApiDtos.LoginResponse res = apiClient.post(
                        "/api/v1/auth/login",
                        new ApiDtos.LoginRequest(username.trim(), password),
                        false,
                        ApiDtos.LoginResponse.class);
                if (res != null && res.token != null && !res.token.trim().isEmpty()) {
                    tokenStore.saveDriverSession(
                            res.token, res.driverId, res.fullName, res.expiresAtMillis);
                    mainHandler.post(callback::onSuccess);
                } else {
                    mainHandler.post(callback::onInvalidCredentials);
                }
            } catch (ApiClient.ApiException e) {
                // 400/401/403 indicano credenziali errate o accesso negato, non un problema di rete.
                int code = e.getStatusCode();
                if (code == 400 || code == 401 || code == 403) {
                    mainHandler.post(callback::onInvalidCredentials);
                } else {
                    mainHandler.post(() -> callback.onNetworkError(e.getMessage()));
                }
            } catch (IOException e) {
                mainHandler.post(() -> callback.onNetworkError(e.getMessage()));
            }
        });
    }

    /**
     * Attiva la modalità passeggero senza alcuna chiamata di rete (gli endpoint di lettura e SSE
     * sono pubblici sul backend).
     */
    @Override
    public void enterAsPassenger() {
        tokenStore.savePassengerSession();
    }

    @Override
    public UserRole getCurrentRole() {
        return tokenStore.getCurrentRole();
    }

    /**
     * Termina la sessione locale cancellando il JWT. Poiché il backend è stateless, non è
     * necessaria alcuna chiamata remota di logout.
     */
    @Override
    public void logout() {
        tokenStore.clear();
    }
}
