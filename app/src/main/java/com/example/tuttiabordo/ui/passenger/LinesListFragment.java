package com.example.tuttiabordo.ui.passenger;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.databinding.FragmentLinesListBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.ui.common.LocalSuggestionAdapter;
import com.example.tuttiabordo.util.StopSuggestionIndex;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tab Linee lato Passeggero: elenco filtrabile delle linee universitarie con autocompletamento
 * locale in memoria per comuni e fermate ({@link StopSuggestionIndex}), badge avvisi live da
 * {@link TransitRepository} e preferiti locali da {@link FavoritesRepository}.
 * Al tap su una linea apre {@link LineDetailActivity}.
 */
public class LinesListFragment extends Fragment {

    private FragmentLinesListBinding binding;
    private TransitRepository transitRepository;
    private FavoritesRepository favoritesRepository;
    private BusLineAdapter adapter;
    private LocalSuggestionAdapter suggestionAdapter;

    private String currentQuery = "";
    private Set<String> alertedLineIds = new HashSet<>();

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
            alertedLineIds = new HashSet<>();
            for (ServiceAlert alert : activeAlerts) {
                alertedLineIds.add(alert.getLineId());
            }
            refreshList();
        }

        @Override
        public void onLinesChanged(List<BusLine> lines) {
            refreshSuggestionIndex();
            refreshList();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLinesListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        transitRepository = RepositoryProvider.transit(requireContext());
        favoritesRepository = RepositoryProvider.favorites(requireContext());

        adapter = new BusLineAdapter(new BusLineAdapter.Listener() {
            @Override
            public void onLineClick(BusLine line) {
                Intent intent = new Intent(requireContext(), LineDetailActivity.class);
                intent.putExtra(LineDetailActivity.EXTRA_LINE_ID, line.getId());
                startActivity(intent);
            }

            @Override
            public void onFavoriteToggle(BusLine line) {
                favoritesRepository.toggleFavoriteLine(line.getId());
                refreshList();
            }
        });

        binding.rvLines.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvLines.setAdapter(adapter);

        setupSearchAutocomplete();
        refreshList();
    }

    private void setupSearchAutocomplete() {
        suggestionAdapter = new LocalSuggestionAdapter(requireContext());
        refreshSuggestionIndex();
        binding.etSearchLines.setAdapter(suggestionAdapter);
        binding.etSearchLines.setOnItemClickListener((parent, view, position, id) -> {
            StopSuggestionIndex.Entry entry = suggestionAdapter.getItem(position);
            if (entry != null) {
                currentQuery = entry.getQueryText();
                refreshList();
                binding.etSearchLines.dismissDropDown();
                hideKeyboard(binding.etSearchLines);
            }
        });
        binding.etSearchLines.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                binding.etSearchLines.dismissDropDown();
                hideKeyboard(v);
                return true;
            }
            return false;
        });
        binding.etSearchLines.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s == null ? "" : s.toString().trim();
                refreshList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void refreshSuggestionIndex() {
        if (suggestionAdapter == null || !isAdded()) {
            return;
        }
        String suffix = getString(R.string.lines_suggestion_municipality_suffix);
        suggestionAdapter.updateIndex(
                StopSuggestionIndex.fromStops(transitRepository.getStops(), true, suffix));
    }

    private void hideKeyboard(View anchor) {
        if (!isAdded()) {
            return;
        }
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(anchor.getWindowToken(), 0);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        transitRepository.addListener(transitListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshList();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // PassengerMainActivity usa hide/show (non replace): riallinea i preferiti tornando visibile.
        if (!hidden && isAdded()) {
            refreshList();
        }
    }

    @Override
    public void onStop() {
        transitRepository.removeListener(transitListener);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        binding = null;
        suggestionAdapter = null;
        super.onDestroyView();
    }

    private void refreshList() {
        if (binding == null) {
            return;
        }
        List<BusLine> filtered = new ArrayList<>();
        for (BusLine line : transitRepository.getLines()) {
            if (matchesQuery(line, currentQuery)) {
                filtered.add(line);
            }
        }
        adapter.submitData(filtered, favoritesRepository.getFavoriteLineIds(), alertedLineIds);
        binding.tvLinesEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static boolean matchesQuery(BusLine line, String query) {
        if (query == null || query.trim().isEmpty()) {
            return true;
        }
        if (StopSuggestionIndex.matchesNormalized(line.getCode(), query)
                || StopSuggestionIndex.matchesNormalized(line.getName(), query)) {
            return true;
        }
        for (BusStop stop : line.getStops()) {
            if (StopSuggestionIndex.matchesNormalized(stop.getName(), query)) {
                return true;
            }
        }
        return false;
    }
}
