package com.example.tuttiabordo.location;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.model.GeoPoint;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

/**
 * Implementazione concreta di {@link LocationProvider} basata su {@link FusedLocationProviderClient}.
 * Verifica i permessi runtime prima di richiedere aggiornamenti e gestisce eventuali errori
 * senza provocare crash.
 */
public final class RealGpsProvider implements LocationProvider {

    private static final long UPDATE_INTERVAL_MS = 2000L;
    private static final long MIN_UPDATE_INTERVAL_MS = 1000L;

    private final Context appContext;
    private final FusedLocationProviderClient fusedClient;
    private LocationCallback gmsCallback;
    private boolean running;

    /**
     * @param context contesto Android (viene mantenuto solo {@code ApplicationContext} per evitare leak)
     * @throws IllegalArgumentException se context è null
     */
    public RealGpsProvider(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("Context obbligatorio");
        }
        this.appContext = context.getApplicationContext();
        this.fusedClient = LocationServices.getFusedLocationProviderClient(appContext);
    }

    @SuppressLint("MissingPermission")
    @Override
    public void start(Callback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("Callback obbligatoria");
        }
        stop();

        // Controllo difensivo dei permessi prima di aprire lo stream GPS (evita crash su revoca).
        if (!hasLocationPermission()) {
            callback.onLocationError("Permesso GPS non concesso");
            return;
        }

        // Campionamento ravvicinato ad alta precisione per mantenere fluido il marker sui passeggeri.
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
                .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
                .build();

        gmsCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult result) {
                Location last = result.getLastLocation();
                if (last != null) {
                    float bearing = last.hasBearing() ? last.getBearing() : 0f;
                    callback.onLocationUpdate(
                            new GeoPoint(last.getLatitude(), last.getLongitude()), bearing);
                }
            }
        };

        try {
            // Consegna i fix sul Main Looper come richiesto dal contratto di LocationProvider.
            fusedClient.requestLocationUpdates(request, gmsCallback, Looper.getMainLooper())
                    .addOnFailureListener(e -> {
                        running = false;
                        callback.onLocationError("Impossibile avviare il GPS: " + e.getMessage());
                    });
            running = true;
        } catch (SecurityException e) {
            // Gestisce la revoca dei permessi avvenuta mentre il servizio era in avvio.
            running = false;
            callback.onLocationError("Permesso GPS revocato");
        }
    }

    @Override
    public void stop() {
        if (gmsCallback != null) {
            fusedClient.removeLocationUpdates(gmsCallback);
            gmsCallback = null;
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }
}
