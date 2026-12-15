package com.example.tuttiabordo.ui.common;

import android.annotation.SuppressLint;
import android.location.Location;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

/**
 * Helper leggero per ottenere l'ultima posizione GPS nota con fallback automatico
 * a {@link FusedLocationProviderClient#getCurrentLocation} quando la cache di Play Services
 * è vuota (es. emulatore appena avviato o GPS appena abilitato).
 */
public final class LocationUiHelper {

    /** Callback invocata sul Main Thread con la posizione ottenuta oppure {@code null}. */
    public interface LocationResultCallback {
        void onLocationResult(@Nullable Location location);
    }

    private LocationUiHelper() {
    }

    /**
     * Tenta prima {@code getLastLocation()} (istantaneo); se restituisce {@code null} o fallisce,
     * richiede un fix fresco bilanciato cancellabile tramite {@code cancellationTokenSource}.
     * <p>
     * Precondizione: il chiamante ha già verificato il permesso runtime di localizzazione.
     *
     * @param client                  client FusedLocationProvider
     * @param cancellationTokenSource token da annullare in {@code onDestroyView()}
     * @param callback                destinatario del risultato (può ricevere {@code null})
     */
    @SuppressLint("MissingPermission")
    public static void fetchLastOrCurrent(@NonNull FusedLocationProviderClient client,
                                          @NonNull CancellationTokenSource cancellationTokenSource,
                                          @NonNull LocationResultCallback callback) {
        client.getLastLocation()
                .addOnSuccessListener(last -> {
                    if (last != null) {
                        callback.onLocationResult(last);
                        return;
                    }
                    requestFreshLocation(client, cancellationTokenSource, callback);
                })
                .addOnFailureListener(e ->
                        requestFreshLocation(client, cancellationTokenSource, callback));
    }

    @SuppressLint("MissingPermission")
    private static void requestFreshLocation(@NonNull FusedLocationProviderClient client,
                                             @NonNull CancellationTokenSource cancellationTokenSource,
                                             @NonNull LocationResultCallback callback) {
        if (cancellationTokenSource.getToken().isCancellationRequested()) {
            return;
        }
        client.getCurrentLocation(
                        Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                        cancellationTokenSource.getToken())
                .addOnSuccessListener(callback::onLocationResult)
                .addOnFailureListener(e -> callback.onLocationResult(null));
    }
}
