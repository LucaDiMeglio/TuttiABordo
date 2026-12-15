package com.example.tuttiabordo.ui.driver;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.ActivityDriverTripSelectionBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.ui.common.LocalSuggestionAdapter;
import com.example.tuttiabordo.ui.common.LoginActivity;
import com.example.tuttiabordo.util.StopSuggestionIndex;
import com.example.tuttiabordo.util.TimeUtils;
import com.google.android.material.chip.Chip;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Selezione della corsa programmata per l'autista, con scelta data (oggi, domani o data futura),
 * filtro live con autocompletamento locale delle fermate ({@link StopSuggestionIndex}),
 * cancellazione/ripristino per singola data tramite {@link CancelTripDialogHelper} e apertura di
 * {@link DriverConsoleActivity}. Su schermi larghi (>= 720dp) passa a griglia 2 colonne.
 */
public class DriverTripSelectionActivity extends AppCompatActivity {

    private static final String STATE_SEARCH_QUERY = "state_search_query";
    private static final String STATE_SELECTED_DATE = "state_selected_date";
    private static final DateTimeFormatter SHORT_DATE_FMT =
            DateTimeFormatter.ofPattern("EEE dd/MM", Locale.ITALY);

    private ActivityDriverTripSelectionBinding binding;
    private TransitRepository transitRepository;
    private final Map<String, BusLine> linesById = new HashMap<>();
    private List<ScheduledTrip> allTrips = new ArrayList<>();
    private DriverTripAdapter adapter;
    private LocalSuggestionAdapter stopSuggestionAdapter;
    private String currentQuery = "";
    private LocalDate selectedDate = LocalDate.now();

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onTripsChanged(List<ScheduledTrip> trips) {
            allTrips = new ArrayList<>(trips);
            applyFilter();
        }

        @Override
        public void onLinesChanged(List<BusLine> lines) {
            refreshLinesAndStopsIndex(lines, transitRepository.getStops());
            applyFilter();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityDriverTripSelectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.driverSelectionRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_logout) {
                RepositoryProvider.auth(this).logout();
                startActivity(new Intent(this, LoginActivity.class));
                finish();
                return true;
            }
            return false;
        });

        if (savedInstanceState != null) {
            currentQuery = savedInstanceState.getString(STATE_SEARCH_QUERY, "");
            String savedIso = savedInstanceState.getString(STATE_SELECTED_DATE);
            if (savedIso != null) {
                try {
                    LocalDate parsed = LocalDate.parse(savedIso);
                    selectedDate = parsed.isBefore(LocalDate.now()) ? LocalDate.now() : parsed;
                } catch (DateTimeParseException ignored) {
                    selectedDate = LocalDate.now();
                }
            }
        }

        transitRepository = RepositoryProvider.transit(this);
        stopSuggestionAdapter = new LocalSuggestionAdapter(this);
        refreshLinesAndStopsIndex(transitRepository.getLines(), transitRepository.getStops());
        allTrips = new ArrayList<>(transitRepository.getTrips());

        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        if (screenWidthDp >= 720) {
            binding.rvDriverTrips.setLayoutManager(new GridLayoutManager(this, 2));
        } else {
            binding.rvDriverTrips.setLayoutManager(new LinearLayoutManager(this));
        }

        adapter = new DriverTripAdapter(allTrips, linesById, new DriverTripAdapter.Listener() {
            @Override
            public void onTripClick(ScheduledTrip trip) {
                handleTripClick(trip);
            }

            @Override
            public void onQuickCancelClick(ScheduledTrip trip) {
                promptCancelTrip(trip);
            }

            @Override
            public void onQuickRestoreClick(ScheduledTrip trip) {
                promptRestoreTrip(trip);
            }
        });
        binding.rvDriverTrips.setAdapter(adapter);

        setupDateSelector();
        setupSearchAutocomplete();
        applyFilter();
    }

    private void setupDateSelector() {
        binding.chipDriverDayToday.setOnClickListener(v -> selectDate(LocalDate.now()));
        binding.chipDriverDayTomorrow.setOnClickListener(v -> selectDate(LocalDate.now().plusDays(1)));
        binding.chipDriverDayPick.setOnClickListener(v -> showDatePicker());
        refreshDateChips();
    }

    private void selectDate(LocalDate date) {
        LocalDate today = LocalDate.now();
        selectedDate = (date == null || date.isBefore(today)) ? today : date;
        refreshDateChips();
        applyFilter();
    }

    private void showDatePicker() {
        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) ->
                        selectDate(LocalDate.of(year, month + 1, dayOfMonth)),
                selectedDate.getYear(),
                selectedDate.getMonthValue() - 1,
                selectedDate.getDayOfMonth());
        long todayStartMillis = LocalDate.now()
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();
        dialog.getDatePicker().setMinDate(todayStartMillis);
        dialog.show();
    }

    private void refreshDateChips() {
        LocalDate today = LocalDate.now();
        LocalDate tomorrow = today.plusDays(1);
        boolean isToday = selectedDate.equals(today);
        boolean isTomorrow = selectedDate.equals(tomorrow);
        boolean isCustom = !isToday && !isTomorrow;

        styleDateChip(binding.chipDriverDayToday, isToday);
        styleDateChip(binding.chipDriverDayTomorrow, isTomorrow);
        styleDateChip(binding.chipDriverDayPick, isCustom);
        binding.chipDriverDayPick.setText(isCustom
                ? selectedDate.format(SHORT_DATE_FMT)
                : getString(R.string.route_day_pick));
    }

    private void styleDateChip(Chip chip, boolean active) {
        int bgColor = ContextCompat.getColor(this,
                active ? R.color.unisa_primary_container : R.color.surface_card);
        int fgColor = ContextCompat.getColor(this,
                active ? R.color.unisa_on_primary_container : R.color.text_primary);
        chip.setChipBackgroundColor(ColorStateList.valueOf(bgColor));
        chip.setTextColor(fgColor);
    }

    private void setupSearchAutocomplete() {
        binding.etSearchDriverTrips.setAdapter(stopSuggestionAdapter);
        binding.etSearchDriverTrips.setOnItemClickListener((parent, view, position, id) -> {
            StopSuggestionIndex.Entry entry = stopSuggestionAdapter.getItem(position);
            if (entry != null) {
                currentQuery = entry.getQueryText();
                applyFilter();
                binding.etSearchDriverTrips.dismissDropDown();
                hideKeyboard(binding.etSearchDriverTrips);
            }
        });
        binding.etSearchDriverTrips.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                binding.etSearchDriverTrips.dismissDropDown();
                hideKeyboard(v);
                return true;
            }
            return false;
        });
        binding.etSearchDriverTrips.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s == null ? "" : s.toString().trim();
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    /**
     * Aggiorna la mappa delle linee e ricostruisce l'indice in memoria delle fermate note una sola
     * volta (evitando ri-normalizzazioni e allocazioni ad ogni carattere digitato).
     */
    private void refreshLinesAndStopsIndex(List<BusLine> lines, List<BusStop> stops) {
        linesById.clear();
        for (BusLine line : lines) {
            linesById.put(line.getId(), line);
        }
        stopSuggestionAdapter.updateIndex(StopSuggestionIndex.fromStops(stops, false, ""));
    }

    private void hideKeyboard(View anchor) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(anchor.getWindowToken(), 0);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SEARCH_QUERY, currentQuery);
        outState.putString(STATE_SELECTED_DATE, selectedDate.toString());
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Si iscrive al repository solo mentre la schermata è visibile per aggiornare gli stati live delle corse.
        transitRepository.addListener(transitListener);
    }

    @Override
    protected void onStop() {
        transitRepository.removeListener(transitListener);
        super.onStop();
    }

    private void applyFilter() {
        List<ScheduledTrip> filtered = new ArrayList<>();
        for (ScheduledTrip trip : allTrips) {
            if (trip.isValidOn(selectedDate.getDayOfWeek()) && matchesQuery(trip, currentQuery)) {
                filtered.add(trip);
            }
        }
        adapter.submitTrips(filtered, selectedDate);
        boolean empty = filtered.isEmpty();
        binding.tvDriverTripsEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.rvDriverTrips.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private boolean matchesQuery(ScheduledTrip trip, String query) {
        if (query == null || query.trim().isEmpty()) {
            return true;
        }
        BusLine line = linesById.get(trip.getLineId());
        if (line == null) {
            return false;
        }
        if (StopSuggestionIndex.matchesNormalized(line.getCode(), query)
                || StopSuggestionIndex.matchesNormalized(line.getName(), query)
                || TimeUtils.format(trip.getDepartureMinute()).contains(query.toLowerCase(Locale.ROOT))) {
            return true;
        }
        for (BusStop stop : line.getStops()) {
            if (StopSuggestionIndex.matchesNormalized(stop.getName(), query)) {
                return true;
            }
        }
        return false;
    }

    private void handleTripClick(ScheduledTrip trip) {
        if (selectedDate.equals(LocalDate.now())) {
            openConsoleForTrip(trip);
        } else {
            Toast.makeText(this, R.string.driver_future_trip_drive_blocked, Toast.LENGTH_LONG).show();
        }
    }

    private void promptCancelTrip(ScheduledTrip trip) {
        BusLine line = linesById.get(trip.getLineId());
        if (line == null) {
            return;
        }
        CancelTripDialogHelper.show(this, line, trip, selectedDate, reason -> {
            transitRepository.cancelTrip(trip.getId(), selectedDate, reason);
            Toast.makeText(this, R.string.driver_trip_cancelled_toast, Toast.LENGTH_LONG).show();
        });
    }

    private void promptRestoreTrip(ScheduledTrip trip) {
        BusLine line = linesById.get(trip.getLineId());
        if (line == null) {
            return;
        }
        CancelTripDialogHelper.showRestoreConfirmation(this, line, trip, selectedDate, () -> {
            transitRepository.restoreTrip(trip.getId(), selectedDate);
            Toast.makeText(this, R.string.driver_trip_restored_toast, Toast.LENGTH_LONG).show();
        });
    }

    private void openConsoleForTrip(ScheduledTrip trip) {
        Intent intent = new Intent(this, DriverConsoleActivity.class);
        intent.putExtra(DriverConsoleActivity.EXTRA_TRIP_ID, trip.getId());
        intent.putExtra(DriverConsoleActivity.EXTRA_LINE_ID, trip.getLineId());
        intent.putExtra(DriverConsoleActivity.EXTRA_DEPARTURE_MINUTE, trip.getDepartureMinute());
        startActivity(intent);
    }
}
