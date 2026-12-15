package com.example.tuttiabordo.ui.passenger;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.data.repository.FollowedTripsRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.ActivityLineDetailBinding;
import com.example.tuttiabordo.domain.ServiceAlertPolicy;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Scheda di dettaglio di una linea: mostra mappa live con polilinea stradale e pullman attivi,
 * avvisi di servizio in tempo reale, partenze cliccabili verso {@link TripDetailActivity}
 * (con campanella "Aggiornami" via {@link FollowedTripsRepository}) e sequenza delle fermate.
 */
public class LineDetailActivity extends AppCompatActivity implements OnMapReadyCallback {

    public static final String EXTRA_LINE_ID = "extra_line_id";
    private static final String STATE_PENDING_FOLLOW_TRIP_ID = "state_pending_follow_trip_id";

    private ActivityLineDetailBinding binding;
    private TransitRepository transitRepository;
    private FavoritesRepository favoritesRepository;
    private FollowedTripsRepository followedTripsRepository;

    private BusLine line;
    private TripScheduleAdapter scheduleAdapter;
    private List<ScheduledTrip> latestLineTrips = Collections.emptyList();
    private List<VehiclePosition> latestVehicles = Collections.emptyList();
    private List<ServiceAlert> latestAlerts = Collections.emptyList();

    private GoogleMap googleMap;
    private Polyline routePolyline;
    private final Map<String, Marker> busMarkersByTripId = new HashMap<>();
    private String pendingFollowTripId;

    // Gestisce il risultato della richiesta POST_NOTIFICATIONS (Android 13+) ricordando la corsa scelta.
    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && pendingFollowTripId != null) {
                    if (!followedTripsRepository.isFollowing(pendingFollowTripId)) {
                        followedTripsRepository.toggleFollow(pendingFollowTripId);
                    }
                    refreshScheduleList();
                    Toast.makeText(this, R.string.trip_notify_enabled_toast, Toast.LENGTH_SHORT).show();
                } else if (!granted) {
                    Toast.makeText(this, R.string.trip_notify_permission_denied, Toast.LENGTH_LONG).show();
                }
                pendingFollowTripId = null;
            });

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onVehiclesChanged(List<VehiclePosition> vehicles) {
            latestVehicles = vehicles;
            renderLiveBuses();
        }

        @Override
        public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
            latestAlerts = activeAlerts;
            renderAlerts();
        }

        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            latestLineTrips = transitRepository.getTripsForLine(line.getId());
            refreshScheduleList();
            renderAlerts();
        }

        @Override
        public void onLinesChanged(List<BusLine> lines) {
            line = transitRepository.getLine(line.getId());
            if (routePolyline != null) {
                routePolyline.setPoints(MapUiHelper.toLatLngPath(line.getPath()));
            }
        }

        @Override
        public void onCrowdingReportsChanged() {
            refreshScheduleList();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityLineDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.lineDetailRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        transitRepository = RepositoryProvider.transit(this);
        favoritesRepository = RepositoryProvider.favorites(this);
        followedTripsRepository = RepositoryProvider.followedTrips(this);

        String lineId = getIntent().getStringExtra(EXTRA_LINE_ID);
        if (lineId == null) {
            finish();
            return;
        }
        try {
            line = transitRepository.getLine(lineId);
        } catch (IllegalArgumentException e) {
            finish();
            return;
        }
        if (savedInstanceState != null) {
            pendingFollowTripId = savedInstanceState.getString(STATE_PENDING_FOLLOW_TRIP_ID);
        }

        binding.toolbar.setTitle(getString(R.string.map_bus_sheet_title, line.getCode(), line.getName()));
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        refreshFavoriteIcon();
        binding.btnDetailFavorite.setOnClickListener(v -> {
            favoritesRepository.toggleFavoriteLine(line.getId());
            refreshFavoriteIcon();
        });

        int lineColor = MapUiHelper.parseLineColor(line);
        binding.rvLineStops.setLayoutManager(new LinearLayoutManager(this));
        binding.rvLineStops.setAdapter(new StopTimelineAdapter(line, lineColor));

        latestLineTrips = transitRepository.getTripsForLine(line.getId());
        scheduleAdapter = new TripScheduleAdapter(line.getId(), new TripScheduleAdapter.Listener() {
            @Override
            public void onTripClick(ScheduledTrip trip) {
                openTripDetail(trip.getId());
            }

            @Override
            public void onFollowToggle(ScheduledTrip trip) {
                handleFollowToggle(trip);
            }
        });
        binding.rvLineSchedule.setLayoutManager(new LinearLayoutManager(this));
        binding.rvLineSchedule.setAdapter(scheduleAdapter);
        refreshScheduleList();

        SupportMapFragment mapFragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.lineDetailMap);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        transitRepository.addListener(transitListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshScheduleList();
    }

    @Override
    protected void onStop() {
        transitRepository.removeListener(transitListener);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingFollowTripId != null) {
            outState.putString(STATE_PENDING_FOLLOW_TRIP_ID, pendingFollowTripId);
        }
    }

    private void handleFollowToggle(ScheduledTrip trip) {
        if (followedTripsRepository.isFollowing(trip.getId())) {
            followedTripsRepository.toggleFollow(trip.getId());
            refreshScheduleList();
            Toast.makeText(this, R.string.trip_notify_disabled_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            pendingFollowTripId = trip.getId();
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        followedTripsRepository.toggleFollow(trip.getId());
        refreshScheduleList();
        Toast.makeText(this, R.string.trip_notify_enabled_toast, Toast.LENGTH_SHORT).show();
    }

    private void openTripDetail(String tripId) {
        Intent intent = new Intent(this, TripDetailActivity.class);
        intent.putExtra(TripDetailActivity.EXTRA_TRIP_ID, tripId);
        intent.putExtra(TripDetailActivity.EXTRA_LINE_ID, line.getId());
        startActivity(intent);
    }

    private void refreshScheduleList() {
        if (scheduleAdapter == null) {
            return;
        }
        scheduleAdapter.submitData(
                latestLineTrips,
                followedTripsRepository.getFollowedTripIds(),
                transitRepository.getCrowdingReports());
    }

    private void refreshFavoriteIcon() {
        boolean fav = favoritesRepository.isFavoriteLine(line.getId());
        binding.btnDetailFavorite.setImageResource(
                fav ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        binding.btnDetailFavorite.setContentDescription(getString(
                fav ? R.string.action_favorite_remove : R.string.action_favorite_add));
    }

    private void renderLiveBuses() {
        List<VehiclePosition> onThisLine = new ArrayList<>();
        for (VehiclePosition v : latestVehicles) {
            if (v.getLineId().equals(line.getId())) {
                onThisLine.add(v);
            }
        }

        if (onThisLine.isEmpty()) {
            binding.tvLineLiveBusesBadge.setText(R.string.map_no_active_buses);
        } else {
            binding.tvLineLiveBusesBadge.setText(getString(
                    R.string.map_active_buses_count, onThisLine.size()));
        }

        if (googleMap == null) {
            return;
        }

        Set<String> activeIds = new HashSet<>();
        int lineColor = MapUiHelper.parseLineColor(line);
        for (VehiclePosition v : onThisLine) {
            activeIds.add(v.getTripId());
            LatLng latLng = MapUiHelper.toLatLng(v.getPosition());
            Marker existing = busMarkersByTripId.get(v.getTripId());
            if (existing != null) {
                existing.setPosition(latLng);
            } else {
                Marker marker = googleMap.addMarker(new MarkerOptions()
                        .position(latLng)
                        .title(line.toString())
                        .icon(MapUiHelper.createBusMarkerIcon(this, line.getCode(), lineColor))
                        .zIndex(2f));
                if (marker != null) {
                    marker.setTag(v.getTripId());
                    busMarkersByTripId.put(v.getTripId(), marker);
                }
            }
        }

        List<String> stale = new ArrayList<>();
        for (String id : busMarkersByTripId.keySet()) {
            if (!activeIds.contains(id)) {
                stale.add(id);
            }
        }
        for (String id : stale) {
            Marker removed = busMarkersByTripId.remove(id);
            if (removed != null) {
                removed.remove();
            }
        }
    }

    private void renderAlerts() {
        binding.llLineAlertsContainer.removeAllViews();
        List<ServiceAlert> visibleAlerts = ServiceAlertPolicy.filterForLine(
                line.getId(), latestAlerts, latestLineTrips, System.currentTimeMillis());
        int count = 0;
        int topGapPx = Math.round(4 * getResources().getDisplayMetrics().density);
        Set<String> renderedLines = new HashSet<>();
        for (ServiceAlert alert : visibleAlerts) {
            String formatted = ServiceAlertPolicy.formatDisplayMessage(alert);
            String bulletText = getString(R.string.line_alert_bullet, formatted, "");
            if (!renderedLines.add(bulletText)) {
                continue;
            }
            TextView tv = new TextView(this);
            tv.setText(bulletText);
            tv.setTextColor(ContextCompat.getColor(this, R.color.alert_banner_fg));
            tv.setTextSize(13f);
            tv.setPadding(0, count == 0 ? 0 : topGapPx, 0, 0);
            binding.llLineAlertsContainer.addView(tv);
            count++;
        }
        binding.cardLineAlerts.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        this.googleMap = map;
        map.getUiSettings().setMapToolbarEnabled(false);
        int lineColor = MapUiHelper.parseLineColor(line);

        routePolyline = map.addPolyline(new PolylineOptions()
                .addAll(MapUiHelper.toLatLngPath(line.getPath()))
                .color(lineColor)
                .width(9f));

        for (BusStop stop : line.getStops()) {
            map.addMarker(new MarkerOptions()
                    .position(MapUiHelper.toLatLng(stop.getPosition()))
                    .title(stop.getName())
                    .icon(MapUiHelper.createStopMarkerIcon(this, lineColor))
                    .zIndex(1f));
        }

        map.setOnMarkerClickListener(marker -> {
            Object tag = marker.getTag();
            if (tag instanceof String) {
                openTripDetail((String) tag);
                return true;
            }
            return false;
        });

        renderLiveBuses();

        map.setOnMapLoadedCallback(() ->
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(
                        MapUiHelper.boundsOf(line.getPath()), 64)));
    }
}
