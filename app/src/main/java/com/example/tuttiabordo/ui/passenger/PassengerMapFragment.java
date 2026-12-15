package com.example.tuttiabordo.ui.passenger;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.tuttiabordo.BuildConfig;
import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.BottomSheetMapDetailBinding;
import com.example.tuttiabordo.databinding.FragmentPassengerMapBinding;
import com.example.tuttiabordo.domain.EtaCalculator;
import com.example.tuttiabordo.domain.NearbyStopsFinder;
import com.example.tuttiabordo.domain.ServiceAlertPolicy;
import com.example.tuttiabordo.domain.StopArrival;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.common.LocationUiHelper;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.ui.common.StopArrivalsSheetHelper;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tab Mappa lato Passeggero: mostra posizione GPS dell'utente (con fallback controllato tra
 * Salerno e Fisciano se il permesso è negato), fermate UNISA e pullman live da {@link TransitRepository}.
 * Collabora con {@link MapUiHelper}, {@link StopArrivalsSheetHelper} e {@link NearbyStopsFinder}
 * per aprire il riepilogo arrivi al tap su fermate o veicoli.
 */
public class PassengerMapFragment extends Fragment implements OnMapReadyCallback {

    private static final String ARG_FOCUS_STOP_ID = "arg_focus_stop_id";
    private static final String PREFS_UI = "tuttiabordo_ui_prefs";
    private static final String KEY_GPS_PERMISSION_ASKED = "gps_permission_asked";
    private static final String TAG_STOP_PREFIX = "stop:";
    private static final String TAG_BUS_PREFIX = "bus:";
    private static final int MAX_SHEET_ARRIVALS = 6;

    private FragmentPassengerMapBinding binding;
    private TransitRepository transitRepository;
    private FavoritesRepository favoritesRepository;
    private FusedLocationProviderClient locationClient;
    private CancellationTokenSource locationCancelToken;
    private final EtaCalculator etaCalculator = new EtaCalculator();
    private final NearbyStopsFinder stopsFinder = new NearbyStopsFinder();

    private GoogleMap googleMap;
    private final Map<String, Marker> stopMarkersById = new HashMap<>();
    private final Map<String, Marker> busMarkersByTripId = new HashMap<>();
    private List<VehiclePosition> latestVehicles = Collections.emptyList();
    private List<ScheduledTrip> latestTrips = Collections.emptyList();
    private List<ServiceAlert> latestAlerts = Collections.emptyList();
    private boolean hasCenteredOnUser;
    private boolean pendingUserGpsRetry;
    private boolean rationaleBeforeUserRetry;
    @Nullable
    private String focusStopId;

    /** Crea il fragment con eventuale fermata da mettere subito in evidenza sulla mappa. */
    public static PassengerMapFragment newInstance(@Nullable String focusStopId) {
        PassengerMapFragment fragment = new PassengerMapFragment();
        if (focusStopId != null && !focusStopId.isEmpty()) {
            Bundle args = new Bundle();
            args.putString(ARG_FOCUS_STOP_ID, focusStopId);
            fragment.setArguments(args);
        }
        return fragment;
    }

    /**
     * Centra la mappa sulla fermata indicata e ne apre il dettaglio.
     * Se la mappa non è ancora pronta, memorizza la richiesta fino a {@link #onMapReady(GoogleMap)}.
     */
    public void focusStop(@Nullable String stopId) {
        if (stopId == null || stopId.isEmpty()) {
            return;
        }
        if (googleMap != null && binding != null && isAdded()) {
            focusStopOnReadyMap(stopId);
        } else {
            focusStopId = stopId;
        }
    }

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean wasUserRetry = pendingUserGpsRetry;
                boolean hadRationaleBefore = rationaleBeforeUserRetry;
                pendingUserGpsRetry = false;
                rationaleBeforeUserRetry = false;

                boolean granted = Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_FINE_LOCATION))
                        || Boolean.TRUE.equals(result.get(Manifest.permission.ACCESS_COARSE_LOCATION));
                if (granted) {
                    enableMyLocationOnMap();
                } else if (binding != null) {
                    binding.cardGpsDeniedBanner.setVisibility(View.VISIBLE);
                    // Se il sistema ha soppresso il dialog dopo un rifiuto permanente,
                    // guida l'utente alle impostazioni dell'app per concedere il permesso.
                    if (wasUserRetry && !hadRationaleBefore && !shouldShowLocationRationale()) {
                        showOpenAppSettingsDialog();
                    }
                }
            });

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onVehiclesChanged(List<VehiclePosition> vehicles) {
            latestVehicles = vehicles;
            renderVehiclesOnMap();
        }

        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            latestTrips = trips;
        }

        @Override
        public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
            latestAlerts = activeAlerts;
        }

        @Override
        public void onLinesChanged(List<BusLine> lines) {
            renderStopsOnMap();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPassengerMapBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        transitRepository = RepositoryProvider.transit(requireContext());
        favoritesRepository = RepositoryProvider.favorites(requireContext());
        locationClient = LocationServices.getFusedLocationProviderClient(requireContext());
        locationCancelToken = new CancellationTokenSource();
        latestTrips = transitRepository.getTrips();

        if (getArguments() != null && focusStopId == null) {
            focusStopId = getArguments().getString(ARG_FOCUS_STOP_ID);
        }

        if (!BuildConfig.MAPS_KEY_CONFIGURED) {
            binding.cardKeyMissingBanner.setVisibility(View.VISIBLE);
        }

        binding.btnRetryGps.setOnClickListener(v -> onRetryGpsClicked());
        binding.cardGpsDeniedBanner.setOnClickListener(v -> onRetryGpsClicked());

        SupportMapFragment mapFragment = (SupportMapFragment)
                getChildFragmentManager().findFragmentById(R.id.passengerMap);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        // Si registra su TransitRepository nel ciclo visibile per ricevere aggiornamenti SSE/locali.
        transitRepository.addListener(transitListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (googleMap != null && binding != null) {
            if (hasLocationPermission()) {
                enableMyLocationOnMap();
            } else if (hasRequestedLocationBefore()) {
                binding.cardGpsDeniedBanner.setVisibility(View.VISIBLE);
            }
        }
    }

    @Override
    public void onStop() {
        transitRepository.removeListener(transitListener);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        // Annulla eventuali richieste GPS pendenti e rilascia i riferimenti a GoogleMap/ViewBinding per evitare leak.
        if (locationCancelToken != null) {
            locationCancelToken.cancel();
            locationCancelToken = null;
        }
        googleMap = null;
        stopMarkersById.clear();
        busMarkersByTripId.clear();
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        if (binding == null) {
            return;
        }
        this.googleMap = map;
        map.getUiSettings().setZoomControlsEnabled(true);
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(
                MapUiHelper.SALERNO_FISCIANO_CENTER, MapUiHelper.DEFAULT_OVERVIEW_ZOOM));

        renderStopsOnMap();

        map.setOnMarkerClickListener(marker -> {
            Object tag = marker.getTag();
            if (!(tag instanceof String)) {
                return false;
            }
            String value = (String) tag;
            if (value.startsWith(TAG_STOP_PREFIX)) {
                showStopBottomSheet(value.substring(TAG_STOP_PREFIX.length()));
                return true;
            } else if (value.startsWith(TAG_BUS_PREFIX)) {
                showBusBottomSheet(value.substring(TAG_BUS_PREFIX.length()));
                return true;
            }
            return false;
        });

        renderVehiclesOnMap();

        if (focusStopId != null) {
            String targetId = focusStopId;
            focusStopId = null;
            focusStopOnReadyMap(targetId);
        }

        if (hasLocationPermission()) {
            enableMyLocationOnMap();
        } else if (!hasRequestedLocationBefore()) {
            markLocationRequested();
            requestLocationPermissions(false);
        } else {
            binding.cardGpsDeniedBanner.setVisibility(View.VISIBLE);
        }
    }

    private void focusStopOnReadyMap(String targetStopId) {
        hasCenteredOnUser = true;
        try {
            BusStop stop = transitRepository.getStop(targetStopId);
            googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(
                    MapUiHelper.toLatLng(stop.getPosition()), 15.5f));
            showStopBottomSheet(stop.getId());
        } catch (IllegalArgumentException ignored) {
            // Fermata non trovata
        }
    }

    private void renderStopsOnMap() {
        if (googleMap == null || binding == null || !isAdded()) {
            return;
        }
        int stopTint = ContextCompat.getColor(requireContext(), R.color.unisa_primary);
        BitmapDescriptor stopIcon = MapUiHelper.createStopMarkerIcon(requireContext(), stopTint);
        Set<String> currentIds = new HashSet<>();
        for (BusStop stop : transitRepository.getStops()) {
            currentIds.add(stop.getId());
            LatLng pos = MapUiHelper.toLatLng(stop.getPosition());
            Marker existing = stopMarkersById.get(stop.getId());
            if (existing != null) {
                existing.setPosition(pos);
                existing.setTitle(stop.getName());
            } else {
                Marker marker = googleMap.addMarker(new MarkerOptions()
                        .position(pos)
                        .title(stop.getName())
                        .icon(stopIcon)
                        .zIndex(1f));
                if (marker != null) {
                    marker.setTag(TAG_STOP_PREFIX + stop.getId());
                    stopMarkersById.put(stop.getId(), marker);
                }
            }
        }
        List<String> staleIds = new ArrayList<>();
        for (String id : stopMarkersById.keySet()) {
            if (!currentIds.contains(id)) {
                staleIds.add(id);
            }
        }
        for (String staleId : staleIds) {
            Marker removed = stopMarkersById.remove(staleId);
            if (removed != null) {
                removed.remove();
            }
        }
    }

    private void renderVehiclesOnMap() {
        if (binding == null) {
            return;
        }
        if (latestVehicles.isEmpty()) {
            binding.tvActiveBusesBadge.setText(R.string.map_no_active_buses);
        } else {
            binding.tvActiveBusesBadge.setText(getString(
                    R.string.map_active_buses_count, latestVehicles.size()));
        }

        if (googleMap == null) {
            return;
        }

        Set<String> activeTripIds = new HashSet<>();
        for (VehiclePosition vehicle : latestVehicles) {
            activeTripIds.add(vehicle.getTripId());
            LatLng pos = MapUiHelper.toLatLng(vehicle.getPosition());
            Marker existing = busMarkersByTripId.get(vehicle.getTripId());
            if (existing != null) {
                existing.setPosition(pos);
            } else {
                BusLine line = transitRepository.getLine(vehicle.getLineId());
                Marker marker = googleMap.addMarker(new MarkerOptions()
                        .position(pos)
                        .title(line.toString())
                        .icon(MapUiHelper.createBusMarkerIcon(
                                requireContext(), line.getCode(), MapUiHelper.parseLineColor(line)))
                        .zIndex(2f));
                if (marker != null) {
                    marker.setTag(TAG_BUS_PREFIX + vehicle.getTripId());
                    busMarkersByTripId.put(vehicle.getTripId(), marker);
                }
            }
        }

        List<String> staleTripIds = new ArrayList<>();
        for (String tripId : busMarkersByTripId.keySet()) {
            if (!activeTripIds.contains(tripId)) {
                staleTripIds.add(tripId);
            }
        }
        for (String staleId : staleTripIds) {
            Marker removed = busMarkersByTripId.remove(staleId);
            if (removed != null) {
                removed.remove();
            }
        }
    }

    private void showStopBottomSheet(String stopId) {
        BusStop stop;
        try {
            stop = transitRepository.getStop(stopId);
        } catch (IllegalArgumentException e) {
            return;
        }

        List<BusLine> allLines = transitRepository.getLines();
        List<StopArrival> arrivals = stopsFinder.findArrivalsForStop(
                stop, allLines, latestTrips, latestVehicles,
                LocalDate.now().getDayOfWeek(), TimeUtils.nowMinuteOfDay(), MAX_SHEET_ARRIVALS);

        List<BusLine> servingLines = new ArrayList<>();
        for (BusLine line : allLines) {
            if (line.servesStop(stop.getId())) {
                servingLines.add(line);
            }
        }

        StopArrivalsSheetHelper.show(
                requireContext(),
                stop,
                getString(R.string.map_stop_lines_serving),
                arrivals,
                servingLines,
                favoritesRepository,
                0,
                new StopArrivalsSheetHelper.Actions() {
                    @Override
                    public void onArrivalClick(String tripId, String lineId) {
                        openTripDetail(tripId, lineId);
                    }

                    @Override
                    public void onLineClick(String lineId) {
                        openLineDetail(lineId);
                    }
                });
    }

    private void showBusBottomSheet(String tripId) {
        VehiclePosition target = null;
        for (VehiclePosition v : latestVehicles) {
            if (v.getTripId().equals(tripId)) {
                target = v;
                break;
            }
        }
        if (target == null) {
            return;
        }
        BusLine line;
        try {
            line = transitRepository.getLine(target.getLineId());
        } catch (IllegalArgumentException e) {
            return;
        }
        ScheduledTrip trip = null;
        try {
            trip = transitRepository.getTrip(tripId);
        } catch (IllegalArgumentException ignored) {
            // Corsa ad-hoc
        }

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        BottomSheetMapDetailBinding sheet = BottomSheetMapDetailBinding.inflate(getLayoutInflater());
        dialog.setContentView(sheet.getRoot());

        sheet.tvSheetTitle.setText(getString(R.string.map_bus_sheet_title, line.getCode(), line.getName()));
        int nextIndex = etaCalculator.nextStopIndex(line, target.getPosition());
        if (nextIndex >= 0) {
            BusStop nextStop = line.getStops().get(nextIndex);
            int etaMin = etaCalculator.etaToStop(line, target.getPosition(), nextStop).orElse(0);
            String delayInfo = (trip != null && trip.getDelayMinutes() > 0)
                    ? " · " + getString(R.string.line_detail_delay_tag, trip.getDelayMinutes())
                    : "";
            sheet.tvSheetSubtitle.setText(
                    getString(R.string.map_bus_next_stop, nextStop.getName(), etaMin) + delayInfo);
        } else {
            sheet.tvSheetSubtitle.setText(R.string.map_bus_at_terminus);
        }

        ServiceAlert selectedAlert = null;
        for (ServiceAlert alert : latestAlerts) {
            if (!alert.getLineId().equals(line.getId())) {
                continue;
            }
            if (target.getTripId().equals(alert.getTripId())) {
                selectedAlert = alert;
                break;
            }
            if (alert.getTripId() == null && selectedAlert == null) {
                selectedAlert = alert;
            }
        }
        if (selectedAlert != null) {
            sheet.tvSheetAlert.setVisibility(View.VISIBLE);
            sheet.tvSheetAlert.setText(ServiceAlertPolicy.formatDisplayMessage(selectedAlert));
        }

        sheet.tvSheetSectionHeader.setVisibility(View.GONE);
        if (trip != null) {
            final String foundTripId = trip.getId();
            StopArrivalsSheetHelper.addRow(
                    requireContext(),
                    sheet.llSheetRows,
                    getString(R.string.map_bus_open_timeline_row),
                    false,
                    () -> {
                        dialog.dismiss();
                        openTripDetail(foundTripId, line.getId());
                    });
        }

        sheet.btnSheetPrimaryAction.setVisibility(View.VISIBLE);
        sheet.btnSheetPrimaryAction.setText(R.string.action_open_line);
        sheet.btnSheetPrimaryAction.setOnClickListener(v -> {
            dialog.dismiss();
            openLineDetail(line.getId());
        });

        dialog.show();
    }

    private void openLineDetail(String lineId) {
        Intent intent = new Intent(requireContext(), LineDetailActivity.class);
        intent.putExtra(LineDetailActivity.EXTRA_LINE_ID, lineId);
        startActivity(intent);
    }

    private void openTripDetail(String tripId, String lineId) {
        Intent intent = new Intent(requireContext(), TripDetailActivity.class);
        intent.putExtra(TripDetailActivity.EXTRA_TRIP_ID, tripId);
        intent.putExtra(TripDetailActivity.EXTRA_LINE_ID, lineId);
        startActivity(intent);
    }

    private void onRetryGpsClicked() {
        if (!isAdded()) {
            return;
        }
        if (hasLocationPermission()) {
            enableMyLocationOnMap();
            return;
        }
        markLocationRequested();
        requestLocationPermissions(true);
    }

    private void requestLocationPermissions(boolean fromUserAction) {
        pendingUserGpsRetry = fromUserAction;
        rationaleBeforeUserRetry = fromUserAction && shouldShowLocationRationale();
        locationPermissionLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        });
    }

    private boolean shouldShowLocationRationale() {
        return shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                || shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    private boolean hasRequestedLocationBefore() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_GPS_PERMISSION_ASKED, false);
    }

    private void markLocationRequested() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_GPS_PERMISSION_ASKED, true).apply();
    }

    private void showOpenAppSettingsDialog() {
        if (!isAdded()) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.map_gps_settings_dialog_title)
                .setMessage(R.string.map_gps_settings_dialog_message)
                .setPositiveButton(R.string.action_open_settings, (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(Uri.fromParts("package", requireContext().getPackageName(), null));
                    startActivity(intent);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void enableMyLocationOnMap() {
        if (binding == null) {
            return;
        }
        binding.cardGpsDeniedBanner.setVisibility(View.GONE);
        if (googleMap == null || !hasLocationPermission() || locationCancelToken == null) {
            return;
        }
        try {
            googleMap.setMyLocationEnabled(true);
            if (!hasCenteredOnUser) {
                LocationUiHelper.fetchLastOrCurrent(locationClient, locationCancelToken, location -> {
                    if (location != null && googleMap != null && isAdded() && !hasCenteredOnUser) {
                        hasCenteredOnUser = true;
                        googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(
                                new LatLng(location.getLatitude(), location.getLongitude()), 13.5f));
                    }
                });
            }
        } catch (SecurityException ignored) {
            binding.cardGpsDeniedBanner.setVisibility(View.VISIBLE);
        }
    }
}
