package com.example.tuttiabordo.ui.passenger;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.data.repository.UserPlacesRepository;
import com.example.tuttiabordo.databinding.FragmentRoutePlannerBinding;
import com.example.tuttiabordo.domain.RouteOption;
import com.example.tuttiabordo.domain.RoutePlanner;
import com.example.tuttiabordo.location.AddressAutocompleteService;
import com.example.tuttiabordo.model.AddressSuggestion;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.SavedPlace;
import com.example.tuttiabordo.ui.common.AddressAutocompleteController;
import com.example.tuttiabordo.ui.common.LocationUiHelper;
import com.example.tuttiabordo.ui.common.SavedPlaceDialogHelper;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Tab Percorso ("Come arrivo a..."): coordina {@link AddressAutocompleteController},
 * {@link UserPlacesRepository} (Casa/Università) e il motore puro {@link RoutePlanner} per
 * proporre le linee dirette con tratti pedonali, orario di arrivo e previsione di affollamento.
 */
public class RoutePlannerFragment extends Fragment {

    private static final DateTimeFormatter SHORT_DATE_FMT =
            DateTimeFormatter.ofPattern("EEE dd/MM", Locale.ITALY);

    private FragmentRoutePlannerBinding binding;
    private TransitRepository transitRepository;
    private UserPlacesRepository userPlacesRepository;
    private AddressAutocompleteService autocompleteService;
    private FusedLocationProviderClient locationClient;
    private CancellationTokenSource locationCancelToken;
    private RouteOptionAdapter adapter;
    private List<BusStop> stops;

    private AddressAutocompleteController originController;
    private AddressAutocompleteController destController;

    private boolean originUseGps = true;
    private SavedPlace.Type originQuickPlace;
    private SavedPlace.Type destQuickPlace;

    private LocalDate selectedDate = LocalDate.now();
    /** Minuti dalla mezzanotte, oppure -1 per indicare "Adesso". */
    private int selectedTimeMinute = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRoutePlannerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        transitRepository = RepositoryProvider.transit(requireContext());
        userPlacesRepository = RepositoryProvider.userPlaces(requireContext());
        autocompleteService = RepositoryProvider.addressAutocomplete(requireContext());
        locationClient = LocationServices.getFusedLocationProviderClient(requireContext());
        locationCancelToken = new CancellationTokenSource();
        stops = transitRepository.getStops();

        setupAutocompleteFields();
        setupQuickChips();
        setupDateTimeChips();

        adapter = new RouteOptionAdapter(option -> {
            if (option.hasTrip()) {
                Intent intent = new Intent(requireContext(), TripDetailActivity.class);
                intent.putExtra(TripDetailActivity.EXTRA_TRIP_ID, option.getTrip().getId());
                intent.putExtra(TripDetailActivity.EXTRA_LINE_ID, option.getLine().getId());
                intent.putExtra(TripDetailActivity.EXTRA_TRIP_DATE, selectedDate.toString());
                startActivity(intent);
            } else {
                Intent intent = new Intent(requireContext(), LineDetailActivity.class);
                intent.putExtra(LineDetailActivity.EXTRA_LINE_ID, option.getLine().getId());
                startActivity(intent);
            }
        });
        binding.rvRouteOptions.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvRouteOptions.setAdapter(adapter);

        binding.btnSearchRoute.setOnClickListener(v -> runRouteSearch());
    }

    @Override
    public void onResume() {
        super.onResume();
        syncSavedPlaceChips();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // Riallinea i chip Casa/Università se l'utente li ha modificati nella tab Preferiti.
        if (!hidden && isAdded()) {
            syncSavedPlaceChips();
        }
    }

    private void syncSavedPlaceChips() {
        if (binding == null) {
            return;
        }
        // Riallinea i chip rapidi nel caso Casa/Lavoro sia stato modificato dai Preferiti
        if (originQuickPlace != null) {
            SavedPlace updated = userPlacesRepository.getPlace(originQuickPlace);
            if (updated != null) {
                applySavedPlace(updated, true);
            }
        }
        if (destQuickPlace != null) {
            SavedPlace updated = userPlacesRepository.getPlace(destQuickPlace);
            if (updated != null) {
                applySavedPlace(updated, false);
            }
        }
        refreshChipHighlights();
    }

    private void setupAutocompleteFields() {
        originController = new AddressAutocompleteController(
                binding.tilOrigin,
                binding.actvOrigin,
                autocompleteService,
                new AddressAutocompleteController.Listener() {
                    @Override
                    public void onSuggestionValidated(AddressSuggestion suggestion) {
                        originUseGps = false;
                        originQuickPlace = null;
                        refreshChipHighlights();
                    }

                    @Override
                    public void onSelectionInvalidated() {
                        originUseGps = false;
                        originQuickPlace = null;
                        refreshChipHighlights();
                    }
                });

        destController = new AddressAutocompleteController(
                binding.tilDestination,
                binding.actvDestination,
                autocompleteService,
                new AddressAutocompleteController.Listener() {
                    @Override
                    public void onSuggestionValidated(AddressSuggestion suggestion) {
                        destQuickPlace = null;
                        refreshChipHighlights();
                    }

                    @Override
                    public void onSelectionInvalidated() {
                        destQuickPlace = null;
                        refreshChipHighlights();
                    }
                });

        // Default comodi: Origine = GPS attuale, Destinazione = Campus UNISA Fisciano
        selectOriginGps();
        BusStop defaultDest = findDefaultDestinationStop();
        if (defaultDest != null) {
            destController.setProgrammaticSelection(AddressSuggestion.fromLocalStop(defaultDest));
        }
        refreshChipHighlights();
    }

    @Nullable
    private BusStop findDefaultDestinationStop() {
        for (BusStop stop : stops) {
            if ("UNISA_FIS".equals(stop.getId())) {
                return stop;
            }
        }
        return stops.isEmpty() ? null : stops.get(0);
    }

    private void selectOriginGps() {
        originUseGps = true;
        originQuickPlace = null;
        originController.setProgrammaticTextWithoutSuggestion(
                getString(R.string.route_origin_current_gps));
        refreshChipHighlights();
    }

    private void setupQuickChips() {
        binding.chipOriginGps.setOnClickListener(v -> selectOriginGps());
        binding.chipOriginHome.setOnClickListener(v -> selectOrConfigurePlace(SavedPlace.Type.HOME, true));
        binding.chipOriginWork.setOnClickListener(v -> selectOrConfigurePlace(SavedPlace.Type.WORK, true));
        binding.chipDestHome.setOnClickListener(v -> selectOrConfigurePlace(SavedPlace.Type.HOME, false));
        binding.chipDestWork.setOnClickListener(v -> selectOrConfigurePlace(SavedPlace.Type.WORK, false));

        // Pressione lunga sui chip Casa/Lavoro permette di riconfigurare subito l'indirizzo
        binding.chipOriginHome.setOnLongClickListener(v -> {
            openPlaceConfig(SavedPlace.Type.HOME, true);
            return true;
        });
        binding.chipOriginWork.setOnLongClickListener(v -> {
            openPlaceConfig(SavedPlace.Type.WORK, true);
            return true;
        });
        binding.chipDestHome.setOnLongClickListener(v -> {
            openPlaceConfig(SavedPlace.Type.HOME, false);
            return true;
        });
        binding.chipDestWork.setOnLongClickListener(v -> {
            openPlaceConfig(SavedPlace.Type.WORK, false);
            return true;
        });
    }

    private void selectOrConfigurePlace(SavedPlace.Type type, boolean forOrigin) {
        SavedPlace existing = userPlacesRepository.getPlace(type);
        if (existing == null) {
            openPlaceConfig(type, forOrigin);
            return;
        }
        applySavedPlace(existing, forOrigin);
    }

    private void applySavedPlace(SavedPlace place, boolean forOrigin) {
        AddressSuggestion suggestion = AddressSuggestion.resolvedAddress(
                null, place.getAddress(), place.getLabel(), place.getPosition());
        if (forOrigin) {
            originUseGps = false;
            originQuickPlace = place.getType();
            originController.setProgrammaticSelection(suggestion);
        } else {
            destQuickPlace = place.getType();
            destController.setProgrammaticSelection(suggestion);
        }
        refreshChipHighlights();
    }

    private void openPlaceConfig(SavedPlace.Type type, boolean selectForOrigin) {
        SavedPlaceDialogHelper.show(requireContext(), type, saved -> {
            if (binding == null) {
                return;
            }
            applySavedPlace(saved, selectForOrigin);
        });
    }

    private void setupDateTimeChips() {
        refreshDateTimeChipLabels();

        binding.chipDaySelector.setOnClickListener(v -> {
            String[] choices = {
                    getString(R.string.route_day_today),
                    getString(R.string.route_day_tomorrow),
                    getString(R.string.route_day_pick)
            };
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.route_day_pick)
                    .setItems(choices, (dialog, which) -> {
                        if (which == 0) {
                            applySelectedDate(LocalDate.now());
                        } else if (which == 1) {
                            applySelectedDate(LocalDate.now().plusDays(1));
                        } else {
                            showDatePicker();
                        }
                    })
                    .show();
        });

        binding.chipTimeSelector.setOnClickListener(v -> showTimePicker());
    }

    private void applySelectedDate(LocalDate newDate) {
        LocalDate today = LocalDate.now();
        selectedDate = newDate.isBefore(today) ? today : newDate;
        if (selectedDate.equals(today)
                && selectedTimeMinute >= 0
                && selectedTimeMinute < TimeUtils.nowMinuteOfDay()) {
            selectedTimeMinute = -1;
            Toast.makeText(requireContext(), R.string.route_time_reset_to_now, Toast.LENGTH_SHORT).show();
        }
        refreshDateTimeChipLabels();
    }

    private void showDatePicker() {
        DatePickerDialog dialog = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) ->
                        applySelectedDate(LocalDate.of(year, month + 1, dayOfMonth)),
                selectedDate.getYear(),
                selectedDate.getMonthValue() - 1,
                selectedDate.getDayOfMonth()
        );
        long todayStartMillis = LocalDate.now()
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();
        dialog.getDatePicker().setMinDate(todayStartMillis);
        dialog.show();
    }

    private void showTimePicker() {
        int nowMin = TimeUtils.nowMinuteOfDay();
        int baseMinute = selectedTimeMinute >= 0 ? selectedTimeMinute : nowMin;
        if (selectedDate.equals(LocalDate.now()) && baseMinute < nowMin) {
            baseMinute = nowMin;
        }
        int initialHour = baseMinute / 60;
        int initialMin = baseMinute % 60;

        TimePickerDialog dialog = new TimePickerDialog(
                requireContext(),
                (view, hourOfDay, minute) -> {
                    int pickedMinute = hourOfDay * 60 + minute;
                    if (selectedDate.equals(LocalDate.now())
                            && pickedMinute < TimeUtils.nowMinuteOfDay()) {
                        Toast.makeText(requireContext(), R.string.route_past_time_not_allowed,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    selectedTimeMinute = pickedMinute;
                    refreshDateTimeChipLabels();
                },
                initialHour,
                initialMin,
                true);
        dialog.setButton(TimePickerDialog.BUTTON_NEUTRAL, getString(R.string.route_time_now), (d, w) -> {
            selectedTimeMinute = -1;
            refreshDateTimeChipLabels();
        });
        dialog.show();
    }

    private void refreshDateTimeChipLabels() {
        LocalDate today = LocalDate.now();
        if (selectedDate.equals(today)) {
            binding.chipDaySelector.setText(R.string.route_day_today);
        } else if (selectedDate.equals(today.plusDays(1))) {
            binding.chipDaySelector.setText(R.string.route_day_tomorrow);
        } else {
            binding.chipDaySelector.setText(selectedDate.format(SHORT_DATE_FMT));
        }

        if (selectedTimeMinute < 0) {
            binding.chipTimeSelector.setText(R.string.route_time_now);
        } else {
            binding.chipTimeSelector.setText(TimeUtils.format(selectedTimeMinute));
        }
    }

    private void refreshChipHighlights() {
        if (binding == null) {
            return;
        }
        styleChip(binding.chipOriginGps, originUseGps);
        styleChip(binding.chipOriginHome, !originUseGps && originQuickPlace == SavedPlace.Type.HOME);
        styleChip(binding.chipOriginWork, !originUseGps && originQuickPlace == SavedPlace.Type.WORK);
        styleChip(binding.chipDestHome, destQuickPlace == SavedPlace.Type.HOME);
        styleChip(binding.chipDestWork, destQuickPlace == SavedPlace.Type.WORK);
    }

    private void styleChip(Chip chip, boolean active) {
        int bgColor = ContextCompat.getColor(requireContext(),
                active ? R.color.unisa_primary_container : R.color.surface_card);
        int fgColor = ContextCompat.getColor(requireContext(),
                active ? R.color.unisa_on_primary_container : R.color.text_primary);
        chip.setChipBackgroundColor(ColorStateList.valueOf(bgColor));
        chip.setTextColor(fgColor);
        chip.setChipIconTint(ColorStateList.valueOf(fgColor));
    }

    private void runRouteSearch() {
        if (binding == null || stops.isEmpty()) {
            return;
        }
        hideKeyboard();
        if (originController.isResolving() || destController.isResolving()) {
            showMessage(R.string.place_resolving_coordinates);
            return;
        }

        // Validazione destinazione
        AddressSuggestion destSuggestion = destController.getValidatedSuggestion();
        if (destSuggestion == null || !destSuggestion.isCoordinatesResolved()) {
            binding.tilDestination.setError(getString(R.string.place_error_select_suggestion));
            showMessage(R.string.route_select_valid_destination);
            return;
        }
        binding.tilDestination.setError(null);

        BusStop destStop = null;
        GeoPoint destPoint = null;
        if (destSuggestion.isLocalStop()) {
            destStop = transitRepository.getStop(destSuggestion.getLocalStopId());
        } else {
            destPoint = destSuggestion.getPosition();
        }

        // Validazione origine (GPS oppure indirizzo/fermata/Casa/Lavoro validato)
        if (originUseGps) {
            binding.tilOrigin.setError(null);
            resolveGpsAndPlan(destStop, destPoint);
        } else {
            AddressSuggestion originSuggestion = originController.getValidatedSuggestion();
            if (originSuggestion == null || !originSuggestion.isCoordinatesResolved()) {
                binding.tilOrigin.setError(getString(R.string.place_error_select_suggestion));
                showMessage(R.string.route_select_valid_origin);
                return;
            }
            binding.tilOrigin.setError(null);
            executePlan(originSuggestion.getPosition(), destStop, destPoint);
        }
    }

    @SuppressLint("MissingPermission")
    private void resolveGpsAndPlan(@Nullable BusStop destStop, @Nullable GeoPoint destPoint) {
        boolean hasPerm = ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!hasPerm || locationCancelToken == null) {
            showMessage(R.string.route_no_gps);
            return;
        }

        LocationUiHelper.fetchLastOrCurrent(locationClient, locationCancelToken, location -> {
            if (binding == null) {
                return;
            }
            if (location == null) {
                showMessage(R.string.route_no_gps);
                return;
            }
            executePlan(new GeoPoint(location.getLatitude(), location.getLongitude()), destStop, destPoint);
        });
    }

    private void executePlan(GeoPoint origin, @Nullable BusStop destStop, @Nullable GeoPoint destPoint) {
        int nowMin = TimeUtils.nowMinuteOfDay();
        if (selectedDate.equals(LocalDate.now())
                && selectedTimeMinute >= 0
                && selectedTimeMinute < nowMin) {
            showMessage(R.string.route_past_time_not_allowed);
            return;
        }
        int departureMinute = selectedTimeMinute >= 0 ? selectedTimeMinute : nowMin;

        RoutePlanner planner = new RoutePlanner(
                transitRepository.getLines(),
                transitRepository.getTrips(),
                transitRepository.getCrowdingReports());

        List<RouteOption> results;
        if (destStop != null) {
            if (RoutePlanner.isAtDestination(origin, destStop)) {
                showMessage(R.string.route_same_place);
                return;
            }
            results = planner.plan(origin, destStop, selectedDate, departureMinute);
        } else if (destPoint != null) {
            if (RoutePlanner.isSamePlace(origin, destPoint)) {
                showMessage(R.string.route_same_place);
                return;
            }
            results = planner.planToPoint(origin, destPoint, selectedDate, departureMinute);
        } else {
            return;
        }

        if (results.isEmpty()) {
            showMessage(R.string.route_no_results);
            return;
        }
        binding.tvRouteMessage.setVisibility(View.GONE);
        binding.rvRouteOptions.setVisibility(View.VISIBLE);
        adapter.submitOptions(results);
        binding.routeScrollView.post(() -> {
            if (binding != null) {
                binding.routeScrollView.smoothScrollTo(0, binding.rvRouteOptions.getTop());
            }
        });
    }

    private void hideKeyboard() {
        if (binding == null || !isAdded()) {
            return;
        }
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.getRoot().getWindowToken(), 0);
        }
        binding.actvOrigin.clearFocus();
        binding.actvDestination.clearFocus();
    }

    private void showMessage(int stringRes) {
        binding.rvRouteOptions.setVisibility(View.GONE);
        binding.tvRouteMessage.setVisibility(View.VISIBLE);
        binding.tvRouteMessage.setText(stringRes);
    }

    @Override
    public void onDestroyView() {
        if (locationCancelToken != null) {
            locationCancelToken.cancel();
            locationCancelToken = null;
        }
        if (originController != null) {
            originController.detach();
            originController = null;
        }
        if (destController != null) {
            destController.detach();
            destController = null;
        }
        binding = null;
        super.onDestroyView();
    }
}
