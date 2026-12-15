package com.example.tuttiabordo.notification;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FollowedTripsRepository;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.model.TripEvent;
import com.example.tuttiabordo.ui.passenger.TripDetailActivity;
import com.example.tuttiabordo.util.TimeUtils;

/**
 * Gestore delle notifiche Android di sistema per le corse seguite tramite "Aggiornami".
 * Si registra come Observer su {@link TransitRepository} all'avvio di {@code TuttiABordoApp}
 * e filtra i {@link TripEvent} attraverso {@link FollowedTripsRepository}, aprendo
 * {@link TripDetailActivity} al tap sulla notifica.
 */
public final class TripNotificationManager implements TransitRepository.Listener {

    public static final String CHANNEL_ID = "tuttiabordo_trip_updates";

    private final Context appContext;
    private final FollowedTripsRepository followedTripsRepository;

    /**
     * Crea il canale di notifica e registra il gestore sul repository.
     *
     * @throws IllegalArgumentException se uno dei parametri è null
     */
    public TripNotificationManager(Context context, TransitRepository transitRepository,
                                   FollowedTripsRepository followedTripsRepository) {
        if (context == null || transitRepository == null || followedTripsRepository == null) {
            throw new IllegalArgumentException("Context e repository sono obbligatori");
        }
        this.appContext = context.getApplicationContext();
        this.followedTripsRepository = followedTripsRepository;
        ensureChannel();
        transitRepository.addListener(this);
    }

    @Override
    public void onTripEvent(TripEvent event) {
        // Ignora gli eventi delle corse non seguite dall'utente per evitare notifiche indesiderate.
        if (event == null || !followedTripsRepository.isFollowing(event.getTrip().getId())) {
            return;
        }
        if (!hasNotificationPermission()) {
            return;
        }
        showNotification(event);
    }

    @SuppressLint("MissingPermission")
    private void showNotification(TripEvent event) {
        String timeStr = TimeUtils.format(event.getTrip().getDepartureMinute());
        String title = buildTitle(event, timeStr);

        Intent detailIntent = new Intent(appContext, TripDetailActivity.class);
        detailIntent.putExtra(TripDetailActivity.EXTRA_TRIP_ID, event.getTrip().getId());
        detailIntent.putExtra(TripDetailActivity.EXTRA_LINE_ID, event.getLine().getId());
        detailIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(
                appContext, event.getTrip().getId().hashCode(), detailIntent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bus)
                .setContentTitle(title)
                .setContentText(event.getMessage())
                .setStyle(new NotificationCompat.BigTextStyle().bigText(event.getMessage()))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        // Combina tripId e tipo evento così notifiche distinte (es. ritardo e cancellazione) non si sovrascrivono.
        int notificationId = (event.getTrip().getId() + "_" + event.getType().name()).hashCode();
        NotificationManagerCompat.from(appContext).notify(notificationId, builder.build());
    }

    private String buildTitle(TripEvent event, String timeStr) {
        String code = event.getLine().getCode();
        switch (event.getType()) {
            case STARTED:
                return appContext.getString(R.string.notification_title_started, code, timeStr);
            case DELAYED:
                return appContext.getString(R.string.notification_title_delayed,
                        code, timeStr, event.getDelayMinutes());
            case SERVICE_ALERT:
                return appContext.getString(R.string.notification_title_service_alert, code, timeStr);
            case CANCELLED:
                return appContext.getString(R.string.notification_title_cancelled, code, timeStr);
            case RESTORED:
                return appContext.getString(R.string.notification_title_restored, code, timeStr);
            case CROWDING_UPDATED:
                return appContext.getString(R.string.notification_title_crowding, code, timeStr);
            default:
                return appContext.getString(R.string.notification_title_default, code, timeStr);
        }
    }

    private boolean hasNotificationPermission() {
        // Il permesso runtime POST_NOTIFICATIONS è richiesto solo da Android 13 (API 33) in poi.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureChannel() {
        NotificationManager manager = appContext.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                appContext.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(appContext.getString(R.string.notification_channel_desc));
        manager.createNotificationChannel(channel);
    }
}
