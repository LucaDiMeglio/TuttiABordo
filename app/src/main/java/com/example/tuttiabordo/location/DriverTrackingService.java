package com.example.tuttiabordo.location;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.driver.DriverConsoleActivity;

/**
 * Foreground Service di tipo {@code location} che mantiene attiva la trasmissione GPS dell'autista
 * anche a schermo spento o con l'app in background durante una corsa in svolgimento.
 * Collabora con {@link RealGpsProvider} per l'acquisizione dei fix e inoltra ogni posizione al
 * singleton {@link TransitRepository} (remoto Azure o locale) tramite {@link RepositoryProvider}.
 */
public final class DriverTrackingService extends Service {

    private static final String TAG = "DriverTrackingService";
    private static final String CHANNEL_ID = "driver_tracking_channel";
    private static final int NOTIFICATION_ID = 4101;

    private static final String ACTION_START = "com.example.tuttiabordo.action.START_TRACKING";
    private static final String ACTION_STOP = "com.example.tuttiabordo.action.STOP_TRACKING";
    private static final String EXTRA_TRIP_ID = "extra_trip_id";
    private static final String EXTRA_LINE_ID = "extra_line_id";
    private static final String EXTRA_LINE_LABEL = "extra_line_label";

    private RealGpsProvider gpsProvider;
    private String activeTripId;
    private String activeLineId;

    /** Avvia il servizio in primo piano associandolo alla corsa e linea dell'autista. */
    public static void start(Context context, String tripId, String lineId, String lineLabel) {
        if (context == null || tripId == null || lineId == null) {
            return;
        }
        Intent intent = new Intent(context, DriverTrackingService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_TRIP_ID, tripId);
        intent.putExtra(EXTRA_LINE_ID, lineId);
        intent.putExtra(EXTRA_LINE_LABEL, lineLabel != null ? lineLabel : lineId);
        ContextCompat.startForegroundService(context, intent);
    }

    /** Arresta il tracking GPS in background e chiude il Foreground Service. */
    public static void stop(Context context) {
        if (context == null) {
            return;
        }
        context.stopService(new Intent(context, DriverTrackingService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopTracking();
            stopSelf();
            return START_NOT_STICKY;
        }

        String tripId = intent.getStringExtra(EXTRA_TRIP_ID);
        String lineId = intent.getStringExtra(EXTRA_LINE_ID);
        String lineLabel = intent.getStringExtra(EXTRA_LINE_LABEL);
        if (tripId == null || tripId.trim().isEmpty() || lineId == null || lineId.trim().isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }

        ensureNotificationChannel();
        Notification notification = buildNotification(lineLabel != null ? lineLabel : lineId);
        // Da Android 10 (API 29) il tipo location è obbligatorio per ricevere GPS in background.
        int foregroundType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                : 0;
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType);
        } catch (RuntimeException e) {
            // Gestisce SecurityException/ForegroundServiceStartNotAllowedException se i permessi mancano.
            Log.w(TAG, "Impossibile avviare ForegroundService GPS: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }

        startGpsTracking(tripId, lineId);
        // START_REDELIVER_INTENT conserva tripId/lineId se il sistema riavvia il processo in corsa.
        return START_REDELIVER_INTENT;
    }

    private void startGpsTracking(String tripId, String lineId) {
        stopTracking();
        activeTripId = tripId;
        activeLineId = lineId;

        TransitRepository repo = RepositoryProvider.transit(this);
        gpsProvider = new RealGpsProvider(this);
        gpsProvider.start(new LocationProvider.Callback() {
            @Override
            public void onLocationUpdate(GeoPoint position, float bearing) {
                if (activeTripId == null || activeLineId == null) {
                    return;
                }
                repo.updateVehiclePosition(new VehiclePosition(
                        activeTripId, activeLineId, position, bearing, System.currentTimeMillis()));
            }

            @Override
            public void onLocationError(String reason) {
                Log.w(TAG, "Errore GPS in background: " + reason);
            }
        });
    }

    private void stopTracking() {
        if (gpsProvider != null) {
            gpsProvider.stop();
            gpsProvider = null;
        }
        activeTripId = null;
        activeLineId = null;
    }

    private void ensureNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.driver_tracking_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification(String lineLabel) {
        Intent openIntent = new Intent(this, DriverConsoleActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bus)
                .setContentTitle(getString(R.string.driver_tracking_notif_title, lineLabel))
                .setContentText(getString(R.string.driver_tracking_notif_text))
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setContentIntent(contentIntent)
                .build();
    }

    @Override
    public void onDestroy() {
        stopTracking();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
