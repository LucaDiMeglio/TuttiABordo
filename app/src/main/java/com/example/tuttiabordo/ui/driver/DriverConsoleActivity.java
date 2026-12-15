package com.example.tuttiabordo.ui.driver;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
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

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.ActivityDriverConsoleBinding;
import com.example.tuttiabordo.databinding.DialogCrowdingReportBinding;
import com.example.tuttiabordo.domain.CrowdingPresentation;
import com.example.tuttiabordo.domain.EtaCalculator;
import com.example.tuttiabordo.location.DriverTrackingService;
import com.example.tuttiabordo.location.LocationProvider;
import com.example.tuttiabordo.location.SimulatedGpsProvider;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Console di guida dell'autista (con layout dedicato {@code layout-land/} per tablet).
 * Applica lo Strategy Pattern tramite {@link LocationProvider} per commutare a caldo tra
 * {@link SimulatedGpsProvider} (in-process) e {@link DriverTrackingService} (GPS reale in
 * Foreground Service), e gestisce ciclo corsa, ritardi, affollamento live e report di fine corsa.
 */
public class DriverConsoleActivity extends AppCompatActivity implements OnMapReadyCallback {

    public static final String EXTRA_TRIP_ID = "extra_trip_id";
    public static final String EXTRA_LINE_ID = "extra_line_id";
    public static final String EXTRA_DEPARTURE_MINUTE = "extra_departure_minute";

    private static final String STATE_TRIP_RUNNING = "state_trip_running";
    private static final String STATE_USE_SIMULATOR = "state_use_simulator";
    private static final String STATE_SIM_OFFSET = "state_sim_offset";
    private static final String STATE_LIVE_CROWDING = "state_live_crowding";
    private static final String STATE_NOTIF_PERM_REQUESTED = "state_notif_perm_requested";

    private ActivityDriverConsoleBinding binding;
    private TransitRepository transitRepository;
    private final EtaCalculator etaCalculator = new EtaCalculator();

    private String tripId;
    private int departureMinute;
    private BusLine line;
    private boolean tripCancelled;
    private boolean tripCompleted;

    private GoogleMap googleMap;
    private Marker busMarker;
    private Polyline routePolyline;

    private LocationProvider locationProvider;
    private boolean tripRunning;
    private boolean useSimulator = true;
    private double simOffsetMeters = 0.0;
    private CrowdingLevel selectedLiveCrowding;
    private boolean updatingCrowdingToggle;
    private boolean notificationPermissionRequested;

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onVehiclesChanged(List<VehiclePosition> vehicles) {
            // In modalità GPS reale i fix arrivano dal ForegroundService via repository: aggiorna il marker locale.
            if (useSimulator || !tripRunning || tripId == null) {
                return;
            }
            for (VehiclePosition v : vehicles) {
                if (tripId.equals(v.getTripId())) {
                    renderBusPosition(v.getPosition());
                    break;
                }
            }
        }

        @Override
        public void onLinesChanged(List<BusLine> lines) {
            if (line == null) {
                return;
            }
            BusLine updated = transitRepository.getLine(line.getId());
            line = updated;
            if (locationProvider instanceof SimulatedGpsProvider) {
                ((SimulatedGpsProvider) locationProvider).updatePath(updated.getPath());
            }
            if (routePolyline != null) {
                routePolyline.setPoints(MapUiHelper.toLatLngPath(updated.getPath()));
            }
        }

        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            if (tripId == null) {
                return;
            }
            for (ScheduledTrip t : trips) {
                if (tripId.equals(t.getId())) {
                    boolean nowCancelled = t.isCancelled();
                    boolean nowCompleted = t.getStatus() == TripStatus.COMPLETED;
                    if (nowCancelled != tripCancelled || nowCompleted != tripCompleted) {
                        tripCancelled = nowCancelled;
                        tripCompleted = nowCompleted;
                        if (tripCancelled || tripCompleted) {
                            stopLocationProvider();
                            tripRunning = false;
                        }
                        refreshTripUiState();
                    }
                    break;
                }
            }
        }
    };

    private final ActivityResultLauncher<String[]> gpsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean granted = Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_FINE_LOCATION))
                        || Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_COARSE_LOCATION));
                if (granted) {
                    useSimulator = false;
                    updateGpsModeLabel();
                    if (tripRunning) {
                        restartActiveLocationProvider();
                    }
                    if (isNotificationPermissionMissing()) {
                        Toast.makeText(this, R.string.driver_tracking_notif_permission_denied,
                                Toast.LENGTH_LONG).show();
                    }
                } else {
                    Toast.makeText(this, R.string.driver_gps_fallback_sim, Toast.LENGTH_LONG).show();
                    useSimulator = true;
                    binding.switchSimulator.setChecked(true);
                    updateGpsModeLabel();
                }
            });

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    Toast.makeText(this, R.string.driver_tracking_notif_permission_denied,
                            Toast.LENGTH_LONG).show();
                } else if (tripRunning && !useSimulator && hasLocationPermission()) {
                    // Ri-notifica il ForegroundService così la notifica persistente compare subito.
                    DriverTrackingService.start(this, tripId, line.getId(), line.toString());
                }
            });

    private final LocationProvider.Callback locationCallback = new LocationProvider.Callback() {
        @Override
        public void onLocationUpdate(GeoPoint position, float bearing) {
            handleNewBusPosition(position, bearing);
        }

        @Override
        public void onLocationError(String reason) {
            Toast.makeText(DriverConsoleActivity.this, reason, Toast.LENGTH_LONG).show();
            // Fallback non bloccante al simulatore se il GPS reale non è disponibile
            if (!useSimulator && tripRunning) {
                useSimulator = true;
                binding.switchSimulator.setChecked(true);
                updateGpsModeLabel();
                restartActiveLocationProvider();
            }
        }

        @Override
        public void onRouteCompleted() {
            binding.tvDriverStatusBadge.setText(R.string.driver_status_completed);
            binding.tvNextStopName.setText(R.string.driver_next_stop_none);
            binding.tvNextStopMeta.setText("");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityDriverConsoleBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.driverConsoleRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        transitRepository = RepositoryProvider.transit(this);
        tripId = getIntent().getStringExtra(EXTRA_TRIP_ID);
        String lineId = getIntent().getStringExtra(EXTRA_LINE_ID);
        departureMinute = getIntent().getIntExtra(EXTRA_DEPARTURE_MINUTE, TimeUtils.nowMinuteOfDay());

        if (tripId == null || lineId == null) {
            finish();
            return;
        }
        ScheduledTrip currentTrip;
        try {
            line = transitRepository.getLine(lineId);
            currentTrip = transitRepository.getTrip(tripId);
        } catch (IllegalArgumentException e) {
            finish();
            return;
        }
        tripCancelled = currentTrip.isCancelled();
        tripCompleted = currentTrip.getStatus() == TripStatus.COMPLETED;
        selectedLiveCrowding = currentTrip.getLiveCrowdingLevel();

        if (savedInstanceState != null) {
            tripRunning = savedInstanceState.getBoolean(STATE_TRIP_RUNNING, false) && !tripCancelled;
            useSimulator = savedInstanceState.getBoolean(STATE_USE_SIMULATOR, true);
            simOffsetMeters = savedInstanceState.getDouble(STATE_SIM_OFFSET, 0.0);
            notificationPermissionRequested = savedInstanceState.getBoolean(
                    STATE_NOTIF_PERM_REQUESTED, false);
            String savedCrowding = savedInstanceState.getString(STATE_LIVE_CROWDING);
            if (savedCrowding != null) {
                try {
                    selectedLiveCrowding = CrowdingLevel.valueOf(savedCrowding);
                } catch (IllegalArgumentException ignored) {
                    // Mantiene valore dal repository
                }
            }
        }

        setupToolbar();
        setupControls();

        SupportMapFragment mapFragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.driverMapFragment);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }

        if (tripRunning) {
            restartActiveLocationProvider();
        } else {
            updateNextStopCard(line.getPath().get(0));
        }
        refreshTripUiState();
    }

    @Override
    protected void onStart() {
        super.onStart();
        transitRepository.addListener(transitListener);
    }

    @Override
    protected void onStop() {
        transitRepository.removeListener(transitListener);
        super.onStop();
    }

    private void setupToolbar() {
        binding.toolbar.setTitle(getString(R.string.map_bus_sheet_title, line.getCode(), line.getName()));
        binding.toolbar.setSubtitle(getString(R.string.driver_trip_departure, TimeUtils.format(departureMinute)));
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupControls() {
        binding.switchSimulator.setChecked(useSimulator);
        updateGpsModeLabel();

        binding.switchSimulator.setOnCheckedChangeListener((buttonView, isChecked) -> {
            // Ignora i cambi programmatici dello switch (es. ripristino stato o fallback permessi).
            if (!buttonView.isPressed()) {
                return;
            }
            // Prima di passare al GPS reale verifica i permessi runtime; su Android 13+ richiede
            // nello stesso flusso anche POST_NOTIFICATIONS per rendere visibile il ForegroundService.
            if (!isChecked && !hasLocationPermission()) {
                List<String> permissions = new ArrayList<>();
                permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
                permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && needsTrackingNotificationPermission()) {
                    notificationPermissionRequested = true;
                    permissions.add(Manifest.permission.POST_NOTIFICATIONS);
                }
                gpsPermissionLauncher.launch(permissions.toArray(new String[0]));
                return;
            }
            useSimulator = isChecked;
            updateGpsModeLabel();
            if (!useSimulator) {
                requestTrackingNotificationPermissionIfNeeded();
            }
            if (tripRunning) {
                restartActiveLocationProvider();
            }
        });

        binding.btnToggleTrip.setOnClickListener(v -> {
            if (tripCancelled) {
                return;
            }
            if (!tripRunning) {
                startTrip();
            } else {
                endTripAndAskCrowding();
            }
        });

        binding.btnSendAlert.setOnClickListener(v -> showQuickAlertDialog());
        binding.btnCancelTrip.setOnClickListener(v -> {
            if (tripCancelled) {
                showRestoreTripDialog();
            } else {
                showCancelTripDialog();
            }
        });

        binding.tgLiveCrowding.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (updatingCrowdingToggle || !isChecked || !tripRunning || tripCancelled) {
                return;
            }
            CrowdingLevel level;
            if (checkedId == R.id.btnLiveCrowdingLow) {
                level = CrowdingLevel.LOW;
            } else if (checkedId == R.id.btnLiveCrowdingHigh) {
                level = CrowdingLevel.HIGH;
            } else {
                level = CrowdingLevel.MEDIUM;
            }
            selectedLiveCrowding = level;
            transitRepository.updateLiveCrowding(tripId, level);
            Toast.makeText(this,
                    getString(R.string.driver_live_crowding_updated, CrowdingPresentation.liveLabel(level)),
                    Toast.LENGTH_SHORT).show();
        });
    }

    private void startTrip() {
        try {
            transitRepository.startTrip(tripId);
        } catch (IllegalStateException e) {
            tripCancelled = true;
            refreshTripUiState();
            return;
        }
        tripCompleted = false;
        tripRunning = true;
        restartActiveLocationProvider();
        refreshTripUiState();
    }

    private void endTripAndAskCrowding() {
        stopLocationProvider();
        tripRunning = false;
        tripCompleted = true;
        simOffsetMeters = 0.0;
        transitRepository.endTrip(tripId);
        refreshTripUiState();
        showCrowdingReportDialog();
    }

    private void showCancelTripDialog() {
        if (tripCancelled) {
            return;
        }
        ScheduledTrip current = transitRepository.getTrip(tripId);
        CancelTripDialogHelper.show(this, line, current, LocalDate.now(), reason -> {
            stopLocationProvider();
            tripRunning = false;
            tripCancelled = true;
            if (busMarker != null) {
                busMarker.remove();
                busMarker = null;
            }
            transitRepository.cancelTrip(tripId, LocalDate.now(), reason);
            refreshTripUiState();
            Toast.makeText(this, R.string.driver_trip_cancelled_toast, Toast.LENGTH_LONG).show();
        });
    }

    private void showRestoreTripDialog() {
        if (!tripCancelled) {
            return;
        }
        ScheduledTrip current = transitRepository.getTrip(tripId);
        CancelTripDialogHelper.showRestoreConfirmation(this, line, current, LocalDate.now(), () -> {
            transitRepository.restoreTrip(tripId, LocalDate.now());
            tripCancelled = false;
            refreshTripUiState();
            Toast.makeText(this, R.string.driver_trip_restored_toast, Toast.LENGTH_LONG).show();
        });
    }

    private void restartActiveLocationProvider() {
        // Salva i metri percorsi dal simulatore prima di sostituire il provider (es. rotazione o cambio sorgente).
        if (locationProvider instanceof SimulatedGpsProvider) {
            simOffsetMeters = ((SimulatedGpsProvider) locationProvider).getTravelledMeters();
        }
        stopLocalLocationProvider();

        // Strategy Pattern: simulatore in-process oppure GPS reale in ForegroundService.
        if (useSimulator) {
            DriverTrackingService.stop(this);
            locationProvider = new SimulatedGpsProvider(line, simOffsetMeters, 110.0);
            locationProvider.start(locationCallback);
        } else if (hasLocationPermission()) {
            requestTrackingNotificationPermissionIfNeeded();
            DriverTrackingService.start(this, tripId, line.getId(), line.toString());
        } else {
            // Fallback sicuro al simulatore se il permesso GPS manca al ripristino della corsa.
            Toast.makeText(this, R.string.driver_gps_fallback_sim, Toast.LENGTH_LONG).show();
            useSimulator = true;
            binding.switchSimulator.setChecked(true);
            locationProvider = new SimulatedGpsProvider(line, simOffsetMeters, 110.0);
            locationProvider.start(locationCallback);
        }
        refreshTripUiState();
    }

    private void stopLocalLocationProvider() {
        if (locationProvider != null) {
            if (locationProvider instanceof SimulatedGpsProvider) {
                simOffsetMeters = ((SimulatedGpsProvider) locationProvider).getTravelledMeters();
            }
            locationProvider.stop();
            locationProvider = null;
        }
    }

    private void stopLocationProvider() {
        stopLocalLocationProvider();
        DriverTrackingService.stop(this);
    }

    private void handleNewBusPosition(GeoPoint position, float bearing) {
        transitRepository.updateVehiclePosition(
                new VehiclePosition(tripId, line.getId(), position, bearing, System.currentTimeMillis()));
        renderBusPosition(position);
    }

    private void renderBusPosition(GeoPoint position) {
        updateNextStopCard(position);

        if (googleMap != null) {
            LatLng latLng = MapUiHelper.toLatLng(position);
            if (busMarker == null) {
                busMarker = googleMap.addMarker(new MarkerOptions()
                        .position(latLng)
                        .title(line.toString())
                        .icon(MapUiHelper.createBusMarkerIcon(
                                this, line.getCode(), MapUiHelper.parseLineColor(line))));
            } else {
                busMarker.setPosition(latLng);
            }
            googleMap.animateCamera(CameraUpdateFactory.newLatLng(latLng));
        }
    }

    private void updateNextStopCard(GeoPoint busPosition) {
        int nextIndex = etaCalculator.nextStopIndex(line, busPosition);
        if (nextIndex < 0) {
            binding.tvNextStopName.setText(R.string.driver_next_stop_none);
            binding.tvNextStopMeta.setText("");
            return;
        }
        BusStop nextStop = line.getStops().get(nextIndex);
        int remainingMeters = (int) Math.max(0, Math.round(
                etaCalculator.remainingMeters(line, busPosition, nextStop)));
        int etaMinutes = etaCalculator.etaToStop(line, busPosition, nextStop).orElse(0);
        binding.tvNextStopName.setText(nextStop.getName());
        binding.tvNextStopMeta.setText(getString(
                R.string.driver_next_stop_distance, remainingMeters, etaMinutes));
    }

    private void refreshTripUiState() {
        if (tripCancelled) {
            binding.tvDriverStatusBadge.setText(R.string.driver_status_cancelled);
            binding.tvDriverStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.cancelled_fg));
            binding.tvDriverStatusBadge.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.cancelled_bg)));
            binding.btnToggleTrip.setEnabled(false);
            binding.btnSendAlert.setEnabled(false);
            binding.btnCancelTrip.setEnabled(true);
            binding.btnCancelTrip.setText(R.string.driver_restore_trip);
            binding.btnCancelTrip.setIconResource(R.drawable.ic_restore);
            int restoreColor = ContextCompat.getColor(this, R.color.driver_start_bg);
            binding.btnCancelTrip.setTextColor(restoreColor);
            binding.btnCancelTrip.setIconTint(ColorStateList.valueOf(restoreColor));
            binding.btnCancelTrip.setStrokeColor(ColorStateList.valueOf(restoreColor));
            binding.switchSimulator.setEnabled(false);
            binding.llDriverLiveCrowding.setVisibility(View.GONE);
            return;
        }

        binding.tvDriverStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.white));
        binding.tvDriverStatusBadge.setBackgroundTintList(
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.unisa_primary_dark)));
        binding.btnToggleTrip.setEnabled(true);
        binding.btnSendAlert.setEnabled(!tripCompleted);
        binding.btnCancelTrip.setEnabled(true);
        binding.btnCancelTrip.setText(R.string.driver_cancel_trip);
        binding.btnCancelTrip.setIconResource(R.drawable.ic_cancel);
        int cancelColor = ContextCompat.getColor(this, R.color.driver_cancel_bg);
        binding.btnCancelTrip.setTextColor(cancelColor);
        binding.btnCancelTrip.setIconTint(ColorStateList.valueOf(cancelColor));
        binding.btnCancelTrip.setStrokeColor(ColorStateList.valueOf(cancelColor));
        binding.switchSimulator.setEnabled(true);

        if (tripRunning) {
            binding.btnToggleTrip.setText(R.string.driver_end_trip);
            binding.btnToggleTrip.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.driver_stop_bg)));
            binding.tvDriverStatusBadge.setText(useSimulator
                    ? R.string.driver_status_running_sim
                    : R.string.driver_status_running_real);
            binding.llDriverLiveCrowding.setVisibility(View.VISIBLE);
            syncLiveCrowdingToggle();
        } else {
            binding.btnToggleTrip.setText(R.string.driver_start_trip);
            binding.btnToggleTrip.setBackgroundTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.driver_start_bg)));
            binding.tvDriverStatusBadge.setText(R.string.driver_status_idle);
            binding.llDriverLiveCrowding.setVisibility(View.GONE);
        }
    }

    private void syncLiveCrowdingToggle() {
        updatingCrowdingToggle = true;
        if (selectedLiveCrowding == null) {
            binding.tgLiveCrowding.clearChecked();
        } else if (selectedLiveCrowding == CrowdingLevel.LOW) {
            binding.tgLiveCrowding.check(R.id.btnLiveCrowdingLow);
        } else if (selectedLiveCrowding == CrowdingLevel.HIGH) {
            binding.tgLiveCrowding.check(R.id.btnLiveCrowdingHigh);
        } else {
            binding.tgLiveCrowding.check(R.id.btnLiveCrowdingMedium);
        }
        updatingCrowdingToggle = false;
    }

    private void updateGpsModeLabel() {
        binding.tvGpsModeLabel.setText(useSimulator
                ? R.string.driver_switch_sim
                : R.string.driver_switch_real);
    }

    private void showQuickAlertDialog() {
        final String detourMessage = getString(R.string.driver_alert_opt_detour);
        final boolean detourAlreadySent = hasActiveNonDelayAlert(detourMessage);
        final String[] messages = {
                getString(R.string.driver_alert_opt_traffic_10),
                getString(R.string.driver_alert_opt_delay_20),
                detourMessage
        };
        final String[] labels = {
                messages[0],
                messages[1],
                detourAlreadySent
                        ? getString(R.string.driver_alert_opt_detour_active, detourMessage)
                        : detourMessage
        };
        final int[] delays = {10, 20, 0};

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.driver_alert_dialog_title)
                .setItems(labels, (dialog, which) -> {
                    if (delays[which] == 0 && detourAlreadySent) {
                        Toast.makeText(this, R.string.driver_alert_detour_already_sent,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ServiceAlert alert = new ServiceAlert(
                            "alert-" + UUID.randomUUID().toString().substring(0, 8),
                            line.getId(),
                            tripId,
                            messages[which],
                            delays[which],
                            System.currentTimeMillis());
                    transitRepository.publishAlert(alert);
                    Toast.makeText(this, R.string.driver_alert_sent, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private boolean hasActiveNonDelayAlert(String message) {
        for (ServiceAlert alert : transitRepository.getActiveAlerts()) {
            if (alert.getDelayMinutes() == 0
                    && tripId.equals(alert.getTripId())
                    && message.equalsIgnoreCase(alert.getMessage())) {
                return true;
            }
        }
        return false;
    }

    private void showCrowdingReportDialog() {
        DialogCrowdingReportBinding dialogBinding = DialogCrowdingReportBinding.inflate(
                LayoutInflater.from(this));

        // Pre-seleziona l'ultimo affollamento live impostato in corsa, se disponibile
        if (selectedLiveCrowding == CrowdingLevel.LOW) {
            dialogBinding.rgCrowdingLevel.check(R.id.rbCrowdingLow);
        } else if (selectedLiveCrowding == CrowdingLevel.HIGH) {
            dialogBinding.rgCrowdingLevel.check(R.id.rbCrowdingHigh);
        } else {
            dialogBinding.rgCrowdingLevel.check(R.id.rbCrowdingMedium);
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.driver_crowding_dialog_title)
                .setView(dialogBinding.getRoot())
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    CrowdingLevel selected = CrowdingLevel.MEDIUM;
                    int checkedId = dialogBinding.rgCrowdingLevel.getCheckedRadioButtonId();
                    if (checkedId == R.id.rbCrowdingLow) {
                        selected = CrowdingLevel.LOW;
                    } else if (checkedId == R.id.rbCrowdingHigh) {
                        selected = CrowdingLevel.HIGH;
                    }
                    String notes = dialogBinding.etCrowdingNotes.getText() == null
                            ? "" : dialogBinding.etCrowdingNotes.getText().toString();

                    CrowdingReport report = new CrowdingReport(
                            tripId + "-" + System.currentTimeMillis(),
                            line.getId(),
                            departureMinute,
                            selected,
                            notes);
                    transitRepository.submitCrowdingReport(report);
                    Toast.makeText(this, R.string.driver_crowding_saved, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        this.googleMap = map;
        map.getUiSettings().setZoomControlsEnabled(true);

        int lineColor = MapUiHelper.parseLineColor(line);
        routePolyline = map.addPolyline(new PolylineOptions()
                .addAll(MapUiHelper.toLatLngPath(line.getPath()))
                .color(lineColor)
                .width(10f));

        for (BusStop stop : line.getStops()) {
            map.addMarker(new MarkerOptions()
                    .position(MapUiHelper.toLatLng(stop.getPosition()))
                    .title(stop.getName())
                    .icon(MapUiHelper.createStopMarkerIcon(this, lineColor)));
        }

        map.setOnMapLoadedCallback(() ->
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(
                        MapUiHelper.boundsOf(line.getPath()), 80)));
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isNotificationPermissionMissing() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false;
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    private boolean needsTrackingNotificationPermission() {
        return isNotificationPermissionMissing() && !notificationPermissionRequested;
    }

    private void requestTrackingNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && needsTrackingNotificationPermission()) {
            notificationPermissionRequested = true;
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (locationProvider instanceof SimulatedGpsProvider) {
            simOffsetMeters = ((SimulatedGpsProvider) locationProvider).getTravelledMeters();
        }
        outState.putBoolean(STATE_TRIP_RUNNING, tripRunning);
        outState.putBoolean(STATE_USE_SIMULATOR, useSimulator);
        outState.putDouble(STATE_SIM_OFFSET, simOffsetMeters);
        outState.putBoolean(STATE_NOTIF_PERM_REQUESTED, notificationPermissionRequested);
        if (selectedLiveCrowding != null) {
            outState.putString(STATE_LIVE_CROWDING, selectedLiveCrowding.name());
        }
    }

    @Override
    protected void onDestroy() {
        stopLocalLocationProvider();
        // Se l'activity termina definitivamente (non rotazione), fermiamo servizio GPS e corsa attiva
        if (isFinishing()) {
            DriverTrackingService.stop(this);
            if (tripRunning && !tripCancelled && tripId != null) {
                transitRepository.endTrip(tripId);
            }
        }
        super.onDestroy();
    }
}
