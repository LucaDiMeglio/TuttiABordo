package com.example.tuttiabordo.ui.passenger;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.tuttiabordo.R;
import com.example.tuttiabordo.data.repository.RepositoryProvider;
import com.example.tuttiabordo.databinding.ActivityPassengerMainBinding;
import com.example.tuttiabordo.ui.common.LoginActivity;

/**
 * Contenitore principale lato Passeggero con {@code BottomNavigationView} a 5 sezioni
 * (Mappa, Fermate, Linee, Percorso, Preferiti) e cambio ruolo rapido in toolbar.
 * Mantiene i 5 Fragment in memoria con transizioni {@code add/hide/show} anziché {@code replace}
 * per preservare camera della mappa, filtri di ricerca e campi del pianificatore al cambio tab.
 */
public class PassengerMainActivity extends AppCompatActivity {

    private static final String STATE_ACTIVE_TAB_ID = "state_active_tab_id";
    private static final String TAG_MAP = "tab_map";
    private static final String TAG_STOPS = "tab_stops";
    private static final String TAG_LINES = "tab_lines";
    private static final String TAG_ROUTE = "tab_route";
    private static final String TAG_FAVORITES = "tab_favorites";

    private static final String[] ALL_TAB_TAGS = {
            TAG_MAP, TAG_STOPS, TAG_LINES, TAG_ROUTE, TAG_FAVORITES
    };

    private ActivityPassengerMainBinding binding;
    @IdRes
    private int activeTabId = R.id.nav_map;
    @Nullable
    private String pendingFocusStopId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityPassengerMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.passengerMainRoot, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, 0);
            return insets;
        });

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigation, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, 0, 0, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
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

        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });

        if (savedInstanceState == null) {
            binding.bottomNavigation.setSelectedItemId(R.id.nav_map);
        } else {
            activeTabId = savedInstanceState.getInt(STATE_ACTIVE_TAB_ID, R.id.nav_map);
            updateToolbarForTab(activeTabId);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_ACTIVE_TAB_ID, activeTabId);
    }

    /**
     * Passa alla tab Mappa e centra la telecamera sulla fermata indicata aprendone il dettaglio.
     */
    public void focusStopOnMap(String stopId) {
        pendingFocusStopId = stopId;
        if (binding.bottomNavigation.getSelectedItemId() == R.id.nav_map) {
            showTab(R.id.nav_map);
        } else {
            binding.bottomNavigation.setSelectedItemId(R.id.nav_map);
        }
    }

    private void showTab(@IdRes int itemId) {
        activeTabId = itemId;
        String targetTag = tagForTab(itemId);
        FragmentManager fm = getSupportFragmentManager();
        Fragment target = fm.findFragmentByTag(targetTag);

        FragmentTransaction tx = fm.beginTransaction();
        for (String tag : ALL_TAB_TAGS) {
            if (tag.equals(targetTag)) {
                continue;
            }
            Fragment existing = fm.findFragmentByTag(tag);
            if (existing != null && !existing.isHidden()) {
                tx.hide(existing);
            }
        }

        if (target == null) {
            target = createFragmentForTab(itemId);
            tx.add(R.id.passengerFragmentContainer, target, targetTag);
        } else {
            tx.show(target);
        }
        tx.commit();

        if (itemId == R.id.nav_map && pendingFocusStopId != null && target instanceof PassengerMapFragment) {
            String stopToFocus = pendingFocusStopId;
            pendingFocusStopId = null;
            ((PassengerMapFragment) target).focusStop(stopToFocus);
        }

        updateToolbarForTab(itemId);
    }

    private void updateToolbarForTab(@IdRes int itemId) {
        if (itemId == R.id.nav_map) {
            binding.toolbar.setTitle("");
            binding.ivToolbarLogo.setVisibility(View.VISIBLE);
        } else {
            binding.ivToolbarLogo.setVisibility(View.GONE);
            binding.toolbar.setTitle(titleForTab(itemId));
        }
    }

    private Fragment createFragmentForTab(@IdRes int itemId) {
        if (itemId == R.id.nav_stops) {
            return new NearbyStopsFragment();
        } else if (itemId == R.id.nav_lines) {
            return new LinesListFragment();
        } else if (itemId == R.id.nav_route) {
            return new RoutePlannerFragment();
        } else if (itemId == R.id.nav_favorites) {
            return new FavoritesFragment();
        }
        String focus = pendingFocusStopId;
        pendingFocusStopId = null;
        return PassengerMapFragment.newInstance(focus);
    }

    private static String tagForTab(@IdRes int itemId) {
        if (itemId == R.id.nav_stops) {
            return TAG_STOPS;
        } else if (itemId == R.id.nav_lines) {
            return TAG_LINES;
        } else if (itemId == R.id.nav_route) {
            return TAG_ROUTE;
        } else if (itemId == R.id.nav_favorites) {
            return TAG_FAVORITES;
        }
        return TAG_MAP;
    }

    private static int titleForTab(@IdRes int itemId) {
        if (itemId == R.id.nav_stops) {
            return R.string.nav_stops;
        } else if (itemId == R.id.nav_lines) {
            return R.string.nav_lines;
        } else if (itemId == R.id.nav_route) {
            return R.string.nav_route;
        } else if (itemId == R.id.nav_favorites) {
            return R.string.nav_favorites;
        }
        return R.string.app_name;
    }
}
