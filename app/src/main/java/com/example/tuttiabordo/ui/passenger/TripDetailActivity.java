package com.example.tuttiabordo.ui.passenger;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FollowedTripsRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.ActivityTripDetailBinding;
import com.example.tuttiabordo.domain.CrowdingAggregator;
import com.example.tuttiabordo.domain.CrowdingForecast;
import com.example.tuttiabordo.domain.CrowdingPresentation;
import com.example.tuttiabordo.domain.StopScheduleEntry;
import com.example.tuttiabordo.domain.TripScheduleCalculator;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.model.TripStatus;
import com.example.tuttiabordo.model.VehiclePosition;
import com.example.tuttiabordo.ui.common.CrowdingUiHelper;
import com.example.tuttiabordo.ui.common.MapUiHelper;
import com.example.tuttiabordo.ui.common.TripStatusUiHelper;
import com.example.tuttiabordo.util.TimeUtils;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;

/**
 * Scheda di dettaglio di una singola corsa: combina {@link TripScheduleCalculator} e
 * {@link CrowdingAggregator} per mostrare la timeline fermata-per-fermata con orari live/stimati,
 * affollamento, stato di cancellazione e pulsante "Aggiornami" ({@link FollowedTripsRepository}).
 */
public class TripDetailActivity extends AppCompatActivity {

    public static final String EXTRA_TRIP_ID = "extra_trip_id";
    public static final String EXTRA_LINE_ID = "extra_line_id";
    public static final String EXTRA_TRIP_DATE = "extra_trip_date";

    private ActivityTripDetailBinding binding;
    private TransitRepository transitRepository;
    private FollowedTripsRepository followedTripsRepository;
    private final TripScheduleCalculator calculator = new TripScheduleCalculator();
    private final CrowdingAggregator crowdingAggregator = new CrowdingAggregator();

    private String tripId;
    private LocalDate serviceDate = LocalDate.now();
    private BusLine line;
    private ScheduledTrip trip;
    private TripStopTimelineAdapter timelineAdapter;

    private VehiclePosition matchingVehicle;
    private List<ServiceAlert> latestAlerts = Collections.emptyList();

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    enableNotificationsForTrip();
                } else {
                    Toast.makeText(this, R.string.trip_notify_permission_denied, Toast.LENGTH_LONG).show();
                }
            });

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onVehiclesChanged(List<VehiclePosition> vehicles) {
            // Ricalcola la timeline solo se la posizione del veicolo di questa corsa è effettivamente cambiata.
            VehiclePosition nextMatch = findMatchingVehicle(vehicles);
            if (!isSameVehiclePosition(matchingVehicle, nextMatch)) {
                matchingVehicle = nextMatch;
                refreshTimeline();
            }
        }

        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            for (ScheduledTrip t : trips) {
                if (t.getId().equals(tripId)) {
                    trip = t;
                    break;
                }
            }
            refreshHeader();
            refreshTimeline();
        }

        @Override
        public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
            latestAlerts = activeAlerts;
            refreshTimeline();
        }

        @Override
        public void onCrowdingReportsChanged() {
            refreshHeader();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityTripDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.tripDetailRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        transitRepository = RepositoryProvider.transit(this);
        followedTripsRepository = RepositoryProvider.followedTrips(this);

        tripId = getIntent().getStringExtra(EXTRA_TRIP_ID);
        String lineId = getIntent().getStringExtra(EXTRA_LINE_ID);
        String rawDate = getIntent().getStringExtra(EXTRA_TRIP_DATE);
        if (rawDate != null && !rawDate.trim().isEmpty()) {
            try {
                serviceDate = LocalDate.parse(rawDate.trim());
            } catch (DateTimeParseException ignored) {
                serviceDate = LocalDate.now();
            }
        }
        if (tripId == null) {
            finish();
            return;
        }

        try {
            trip = transitRepository.getTrip(tripId);
            line = transitRepository.getLine(lineId != null ? lineId : trip.getLineId());
        } catch (IllegalArgumentException e) {
            finish();
            return;
        }

        binding.toolbar.setTitle(getString(
                R.string.trip_detail_title, TimeUtils.format(trip.getDepartureMinute())));
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        int lineColor = MapUiHelper.parseLineColor(line);
        binding.tvTripLineCode.setText(line.getCode());
        binding.tvTripLineCode.setBackgroundTintList(ColorStateList.valueOf(lineColor));
        binding.tvTripLineName.setText(line.getName());

        timelineAdapter = new TripStopTimelineAdapter(lineColor);
        binding.rvTripTimeline.setLayoutManager(new LinearLayoutManager(this));
        binding.rvTripTimeline.setAdapter(timelineAdapter);

        binding.btnNotifyTrip.setOnClickListener(v -> onNotifyButtonClicked());

        matchingVehicle = findMatchingVehicle(transitRepository.getCurrentVehicles());
        latestAlerts = transitRepository.getActiveAlerts();
        refreshHeader();
        refreshNotifyButton();
        refreshTimeline();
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

    private void onNotifyButtonClicked() {
        if (followedTripsRepository.isFollowing(tripId)) {
            followedTripsRepository.toggleFollow(tripId);
            refreshNotifyButton();
            Toast.makeText(this, R.string.trip_notify_disabled_toast, Toast.LENGTH_SHORT).show();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }

        enableNotificationsForTrip();
    }

    private void enableNotificationsForTrip() {
        if (!followedTripsRepository.isFollowing(tripId)) {
            followedTripsRepository.toggleFollow(tripId);
        }
        refreshNotifyButton();
        Toast.makeText(this, R.string.trip_notify_enabled_toast, Toast.LENGTH_SHORT).show();
    }

    private void refreshHeader() {
        boolean isToday = serviceDate.equals(LocalDate.now());
        boolean cancelledForDate = trip.isCancelledOn(serviceDate);
        TripStatusUiHelper.bindStatusPill(binding.tvTripStatusPill, trip, serviceDate, true);
        if (cancelledForDate) {
            binding.tvTripCancelledBanner.setVisibility(View.VISIBLE);
            binding.tvTripCancelledBanner.setText(getString(
                    R.string.trip_detail_cancelled_banner, trip.getCancellationReasonOn(serviceDate)));
            binding.btnNotifyTrip.setVisibility(View.VISIBLE);
            CrowdingUiHelper.bindBadge(binding.tvTripCrowdingBadge, null);
        } else {
            binding.tvTripCancelledBanner.setVisibility(View.GONE);
            binding.btnNotifyTrip.setVisibility(View.VISIBLE);
            int hourSlot = CrowdingAggregator.hourSlotOf(trip.getDepartureMinute());
            CrowdingForecast historical = crowdingAggregator.forecast(
                    transitRepository.getCrowdingReports(), line.getId(), hourSlot);
            CrowdingPresentation presentation = CrowdingPresentation.resolve(
                    isToday ? trip.getLiveCrowdingLevel() : null, historical);
            CrowdingUiHelper.bindBadge(binding.tvTripCrowdingBadge, presentation);
        }
    }

    private void refreshNotifyButton() {
        boolean following = followedTripsRepository.isFollowing(tripId);
        binding.btnNotifyTrip.setText(following ? R.string.trip_notify_on : R.string.trip_notify_off);
        binding.btnNotifyTrip.setIconResource(following ? R.drawable.ic_bell : R.drawable.ic_bell_off);
        int bgColor = ContextCompat.getColor(this,
                following ? R.color.unisa_secondary_container : R.color.surface_card);
        int fgColor = ContextCompat.getColor(this,
                following ? R.color.unisa_on_secondary_container : R.color.unisa_primary);
        binding.btnNotifyTrip.setBackgroundTintList(ColorStateList.valueOf(bgColor));
        binding.btnNotifyTrip.setTextColor(fgColor);
        binding.btnNotifyTrip.setIconTint(ColorStateList.valueOf(fgColor));
    }

    private VehiclePosition findMatchingVehicle(List<VehiclePosition> vehicles) {
        if (!serviceDate.equals(LocalDate.now())) {
            return null;
        }
        for (VehiclePosition v : vehicles) {
            if (v.getTripId().equals(tripId)) {
                return v;
            }
        }
        return null;
    }

    private static boolean isSameVehiclePosition(VehiclePosition a, VehiclePosition b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.getTimestampMillis() == b.getTimestampMillis()
                && a.getPosition().equals(b.getPosition());
    }

    private void refreshTimeline() {
        boolean isToday = serviceDate.equals(LocalDate.now());
        TripStatus statusForDate = trip.getStatusOn(serviceDate);
        int activeDelay = 0;
        if (isToday && statusForDate != TripStatus.COMPLETED && statusForDate != TripStatus.CANCELLED) {
            for (ServiceAlert alert : latestAlerts) {
                boolean matchesLine = alert.getLineId().equals(line.getId());
                boolean matchesTrip = alert.getTripId() == null || alert.getTripId().equals(tripId);
                if (matchesLine && matchesTrip && alert.getDelayMinutes() > activeDelay) {
                    activeDelay = alert.getDelayMinutes();
                }
            }
        }

        ScheduledTrip effectiveTrip = isToday
                ? trip
                : new ScheduledTrip(
                        trip.getId(),
                        trip.getLineId(),
                        trip.getDepartureMinute(),
                        trip.getServiceDays(),
                        statusForDate,
                        0,
                        trip.getCancellationReasonOn(serviceDate),
                        null,
                        trip.getCancelledDates());
        List<StopScheduleEntry> entries = calculator.calculate(
                effectiveTrip, line, isToday ? matchingVehicle : null, activeDelay);
        timelineAdapter.submitEntries(entries);
    }
}
