package com.example.tuttiabordo.ui.passenger;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.FavoritesRepository;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.data.repository.TransitRepository;
import com.example.tuttiabordo.data.repository.UserPlacesRepository;
import com.example.tuttiabordo.databinding.FragmentFavoritesBinding;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.SavedPlace;
import com.example.tuttiabordo.model.ServiceAlert;
import com.example.tuttiabordo.ui.common.SavedPlaceDialogHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tab Preferiti lato Passeggero: gestisce Casa/Università tramite {@link UserPlacesRepository} e
 * {@link SavedPlaceDialogHelper}, e mostra linee e fermate preferite salvate in
 * {@link FavoritesRepository} arricchite dagli avvisi live di {@link TransitRepository}.
 */
public class FavoritesFragment extends Fragment {

    private FragmentFavoritesBinding binding;
    private TransitRepository transitRepository;
    private FavoritesRepository favoritesRepository;
    private UserPlacesRepository userPlacesRepository;
    private BusLineAdapter linesAdapter;
    private FavoriteStopAdapter stopsAdapter;
    private Set<String> alertedLineIds = new HashSet<>();

    private final TransitRepository.Listener transitListener = new TransitRepository.Listener() {
        @Override
        public void onAlertsChanged(List<ServiceAlert> activeAlerts) {
            alertedLineIds = new HashSet<>();
            for (ServiceAlert alert : activeAlerts) {
                alertedLineIds.add(alert.getLineId());
            }
            refreshFavorites();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFavoritesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        transitRepository = RepositoryProvider.transit(requireContext());
        favoritesRepository = RepositoryProvider.favorites(requireContext());
        userPlacesRepository = RepositoryProvider.userPlaces(requireContext());

        binding.cardFavHome.setOnClickListener(v ->
                SavedPlaceDialogHelper.show(requireContext(), SavedPlace.Type.HOME, place -> refreshSavedPlaces()));
        binding.cardFavWork.setOnClickListener(v ->
                SavedPlaceDialogHelper.show(requireContext(), SavedPlace.Type.WORK, place -> refreshSavedPlaces()));

        linesAdapter = new BusLineAdapter(new BusLineAdapter.Listener() {
            @Override
            public void onLineClick(BusLine line) {
                openLineDetail(line.getId());
            }

            @Override
            public void onFavoriteToggle(BusLine line) {
                favoritesRepository.toggleFavoriteLine(line.getId());
                refreshFavorites();
            }
        });
        binding.rvFavoriteLines.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvFavoriteLines.setAdapter(linesAdapter);

        stopsAdapter = new FavoriteStopAdapter(transitRepository.getLines(),
                new FavoriteStopAdapter.Listener() {
                    @Override
                    public void onStopClick(BusStop stop) {
                        showServingLinesDialog(stop);
                    }

                    @Override
                    public void onRemoveFavorite(BusStop stop) {
                        favoritesRepository.toggleFavoriteStop(stop.getId());
                        refreshFavorites();
                    }
                });
        binding.rvFavoriteStops.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvFavoriteStops.setAdapter(stopsAdapter);

        refreshSavedPlaces();
        refreshFavorites();
    }

    @Override
    public void onStart() {
        super.onStart();
        transitRepository.addListener(transitListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshSavedPlaces();
        refreshFavorites();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // Con la navigazione add/hide/show, aggiorna preferiti e luoghi quando la tab torna in primo piano.
        if (!hidden && isAdded()) {
            refreshSavedPlaces();
            refreshFavorites();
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
        super.onDestroyView();
    }

    private void refreshSavedPlaces() {
        if (binding == null) {
            return;
        }
        SavedPlace home = userPlacesRepository.getPlace(SavedPlace.Type.HOME);
        SavedPlace work = userPlacesRepository.getPlace(SavedPlace.Type.WORK);
        binding.tvFavHomeAddress.setText(home != null ? home.getAddress() : getString(R.string.route_place_not_set));
        binding.tvFavWorkAddress.setText(work != null ? work.getAddress() : getString(R.string.route_place_not_set));
    }

    private void refreshFavorites() {
        if (binding == null) {
            return;
        }
        Set<String> favLineIds = favoritesRepository.getFavoriteLineIds();
        Set<String> favStopIds = favoritesRepository.getFavoriteStopIds();

        List<BusLine> favLines = new ArrayList<>();
        for (BusLine line : transitRepository.getLines()) {
            if (favLineIds.contains(line.getId())) {
                favLines.add(line);
            }
        }
        List<BusStop> favStops = new ArrayList<>();
        for (BusStop stop : transitRepository.getStops()) {
            if (favStopIds.contains(stop.getId())) {
                favStops.add(stop);
            }
        }

        linesAdapter.submitData(favLines, favLineIds, alertedLineIds);
        stopsAdapter.submitStops(favStops);

        boolean allEmpty = favLines.isEmpty() && favStops.isEmpty();
        binding.llFavoritesEmpty.setVisibility(allEmpty ? View.VISIBLE : View.GONE);
        binding.tvFavLinesHeader.setVisibility(favLines.isEmpty() ? View.GONE : View.VISIBLE);
        binding.tvFavStopsHeader.setVisibility(favStops.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showServingLinesDialog(BusStop stop) {
        List<BusLine> serving = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (BusLine line : transitRepository.getLines()) {
            if (line.servesStop(stop.getId())) {
                serving.add(line);
                labels.add(getString(R.string.line_code_name_label, line.getCode(), line.getName()));
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(stop.getName())
                .setItems(labels.toArray(new String[0]), (dialog, which) ->
                        openLineDetail(serving.get(which).getId()))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void openLineDetail(String lineId) {
        Intent intent = new Intent(requireContext(), LineDetailActivity.class);
        intent.putExtra(LineDetailActivity.EXTRA_LINE_ID, lineId);
        startActivity(intent);
    }
}
