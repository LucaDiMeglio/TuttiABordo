package com.example.tuttiabordo.ui.passenger;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.FragmentNearbyStopsBinding;
import com.example.tuttiabordo.domain.NearbyStopInfo;
import com.example.tuttiabordo.domain.NearbyStopsFinder;
import com.example.tuttiabordo.domain.StopArrival;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.common.LocationUiHelper;
import com.example.tuttiabordo.ui.common.StopArrivalsSheetHelper;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * Tab Fermate lato Passeggero: ordina le fermate UNISA per distanza a piedi tramite
 * {@link NearbyStopsFinder} (usando GPS o fallback sul centro di Salerno) e apre il BottomSheet
 * dei prossimi passaggi live/programmati tramite {@link StopArrivalsSheetHelper}.
 */
public class NearbyStopsFragment extends Fragment {

    private static final GeoPoint SALERNO_CENTER = new GeoPoint(40.6757, 14.7726);
    private static final long VEHICLE_REFRESH_MIN_INTERVAL_MS = 2500L;
    private static final int MAX_SHEET_ARRIVALS = 6;

    private FragmentNearbyStopsBinding binding;
    private TransitRepository transitRepository;
    private FavoritesRepository favoritesRepository;
    private FusedLocationProviderClient locationClient;
    private CancellationTokenSource locationCancelToken;
    private NearbyStopAdapter adapter;

    private final NearbyStopsFinder finder = new NearbyStopsFinder();

    private GeoPoint userOrigin = SALERNO_CENTER;
    private boolean usingFallbackOrigin = true;
    private List<VehiclePosition> latestVehicles = Collections.emptyList();
    private List<ScheduledTrip> latestTrips = Collections.emptyList();
    private long lastVehicleRefreshUptimeMs = 0L;

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onVehiclesChanged(List<VehiclePosition> vehicles) {
            latestVehicles = vehicles;
            // Salta il ricalcolo finché la tab è nascosta (verrà eseguito subito in onHiddenChanged).
            if (isHidden()) {
                return;
            }
            // Throttling di 2,5 s per evitare riordini e redraw continui della RecyclerView ad ogni fix GPS.
            long now = SystemClock.uptimeMillis();
            if (now - lastVehicleRefreshUptimeMs >= VEHICLE_REFRESH_MIN_INTERVAL_MS) {
                lastVehicleRefreshUptimeMs = now;
                refreshStops();
            }
        }

        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            latestTrips = trips;
            if (!isHidden()) {
                refreshStops();
            }
        }

        @Override
        public void onCrowdingReportsChanged() {
            if (!isHidden()) {
                refreshStops();
            }
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentNearbyStopsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        transitRepository = RepositoryProvider.transit(requireContext());
        favoritesRepository = RepositoryProvider.favorites(requireContext());
        locationClient = LocationServices.getFusedLocationProviderClient(requireContext());
        locationCancelToken = new CancellationTokenSource();

        adapter = new NearbyStopAdapter(this::showStopArrivalsSheet);
        binding.rvNearbyStops.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvNearbyStops.setAdapter(adapter);

        latestVehicles = transitRepository.getCurrentVehicles();
        latestTrips = transitRepository.getTrips();

        resolveUserOrigin();
        refreshStops();
    }

    @Override
    public void onStart() {
        super.onStart();
        transitRepository.addListener(transitListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (usingFallbackOrigin && hasLocationPermission()) {
            resolveUserOrigin();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isAdded()) {
            lastVehicleRefreshUptimeMs = SystemClock.uptimeMillis();
            if (usingFallbackOrigin && hasLocationPermission()) {
                resolveUserOrigin();
            } else {
                refreshStops();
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
        if (locationCancelToken != null) {
            locationCancelToken.cancel();
            locationCancelToken = null;
        }
        binding = null;
        super.onDestroyView();
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void resolveUserOrigin() {
        if (!hasLocationPermission() || locationCancelToken == null) {
            userOrigin = SALERNO_CENTER;
            usingFallbackOrigin = true;
            return;
        }

        LocationUiHelper.fetchLastOrCurrent(locationClient, locationCancelToken, location -> {
            if (binding == null) {
                return;
            }
            if (location != null) {
                userOrigin = new GeoPoint(location.getLatitude(), location.getLongitude());
                usingFallbackOrigin = false;
            } else {
                userOrigin = SALERNO_CENTER;
                usingFallbackOrigin = true;
            }
            refreshStops();
        });
    }

    private void refreshStops() {
        if (binding == null) {
            return;
        }
        binding.cardNearbyFallback.setVisibility(usingFallbackOrigin ? View.VISIBLE : View.GONE);
        DayOfWeek today = LocalDate.now().getDayOfWeek();
        int nowMinute = TimeUtils.nowMinuteOfDay();

        List<NearbyStopInfo> nearby = finder.findNearby(
                userOrigin,
                transitRepository.getStops(),
                transitRepository.getLines(),
                latestTrips,
                latestVehicles,
                today,
                nowMinute);
        adapter.submitItems(nearby, latestTrips, transitRepository.getCrowdingReports());
    }

    private void showStopArrivalsSheet(NearbyStopInfo info) {
        String distSubtitle = info.getDistanceMeters() < 1000
                ? getString(R.string.nearby_stop_distance_walk, info.getDistanceMeters(), info.getWalkMinutes())
                : getString(R.string.nearby_stop_distance_km, info.getDistanceMeters() / 1000.0, info.getWalkMinutes());

        List<StopArrival> arrivals = finder.findArrivalsForStop(
                info.getStop(),
                transitRepository.getLines(),
                latestTrips,
                latestVehicles,
                LocalDate.now().getDayOfWeek(),
                TimeUtils.nowMinuteOfDay(),
                MAX_SHEET_ARRIVALS);

        StopArrivalsSheetHelper.show(
                requireContext(),
                info.getStop(),
                distSubtitle,
                arrivals,
                Collections.emptyList(),
                favoritesRepository,
                R.string.action_show_on_map,
                new StopArrivalsSheetHelper.Actions() {
                    @Override
                    public void onArrivalClick(String tripId, String lineId) {
                        Intent intent = new Intent(requireContext(), TripDetailActivity.class);
                        intent.putExtra(TripDetailActivity.EXTRA_TRIP_ID, tripId);
                        intent.putExtra(TripDetailActivity.EXTRA_LINE_ID, lineId);
                        startActivity(intent);
                    }

                    @Override
                    public void onPrimaryActionClick() {
                        if (getActivity() instanceof PassengerMainActivity) {
                            ((PassengerMainActivity) getActivity()).focusStopOnMap(info.getStop().getId());
                        }
                    }
                });
    }
}
