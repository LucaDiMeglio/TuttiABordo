package com.example.tuttiabordo.data.repository;

import android.content.Context;

import com.example.tuttiabordo.BuildConfig;
import com.example.tuttiabordo.data.remote.ApiClient;
import com.example.tuttiabordo.data.remote.RemoteAuthRepository;
import com.example.tuttiabordo.data.remote.RemoteTransitRepository;
import com.example.tuttiabordo.data.remote.TokenStore;
import com.example.tuttiabordo.data.source.LocalAuthRepository;
import com.example.tuttiabordo.data.source.LocalFavoritesRepository;
import com.example.tuttiabordo.data.source.LocalFollowedTripsRepository;
import com.example.tuttiabordo.data.source.LocalTransitRepository;
import com.example.tuttiabordo.data.source.LocalUserPlacesRepository;
import com.example.tuttiabordo.location.AddressAutocompleteService;
import com.example.tuttiabordo.location.GooglePlacesAutocompleteService;
import com.example.tuttiabordo.location.RoadRouteResolver;

/**
 * Service Locator centralizzato dell'applicazione: istanzia e condivide i singleton dei repository
 * tramite double-checked locking, mantenendo UI e dominio indipendenti dall'implementazione concreta.
 * Quando {@code API_BASE_URL} è configurato in {@code local.properties}, espone le implementazioni
 * remote ({@link RemoteTransitRepository} e {@link RemoteAuthRepository}); altrimenti seleziona i
 * repository locali offline, lasciando sempre locali i dati privati del dispositivo (preferiti,
 * corse seguite e luoghi personali).
 */
public final class RepositoryProvider {

    private static volatile RoadRouteResolver roadRouteResolver;
    private static volatile AddressAutocompleteService addressAutocompleteService;
    private static volatile TokenStore tokenStore;
    private static volatile ApiClient apiClient;
    private static volatile TransitRepository transitRepository;
    private static volatile FavoritesRepository favoritesRepository;
    private static volatile FollowedTripsRepository followedTripsRepository;
    private static volatile UserPlacesRepository userPlacesRepository;
    private static volatile AuthRepository authRepository;

    private RepositoryProvider() {
    }

    /** @return istanza singleton del risolutore stradale OSRM */
    public static RoadRouteResolver roadRouteResolver() {
        if (roadRouteResolver == null) {
            synchronized (RepositoryProvider.class) {
                if (roadRouteResolver == null) {
                    roadRouteResolver = new RoadRouteResolver();
                }
            }
        }
        return roadRouteResolver;
    }

    private static TokenStore tokenStore(Context context) {
        if (tokenStore == null) {
            synchronized (RepositoryProvider.class) {
                if (tokenStore == null) {
                    tokenStore = new TokenStore(context.getApplicationContext());
                }
            }
        }
        return tokenStore;
    }

    private static ApiClient apiClient(Context context) {
        if (apiClient == null) {
            synchronized (RepositoryProvider.class) {
                if (apiClient == null) {
                    apiClient = new ApiClient(BuildConfig.API_BASE_URL, tokenStore(context));
                }
            }
        }
        return apiClient;
    }

    /** @return istanza singleton di {@link AddressAutocompleteService} (Google Places New + fallback) */
    public static AddressAutocompleteService addressAutocomplete(Context context) {
        if (addressAutocompleteService == null) {
            synchronized (RepositoryProvider.class) {
                if (addressAutocompleteService == null) {
                    Context appCtx = context.getApplicationContext();
                    addressAutocompleteService = new GooglePlacesAutocompleteService(
                            appCtx, transit(appCtx).getStops());
                }
            }
        }
        return addressAutocompleteService;
    }

    /**
     * Restituisce il singleton di {@link TransitRepository} scegliendo tra stack remoto Azure
     * e modalità offline/demo in base al flag di build {@code REMOTE_BACKEND_ENABLED}.
     */
    public static TransitRepository transit(Context context) {
        if (transitRepository == null) {
            synchronized (RepositoryProvider.class) {
                if (transitRepository == null) {
                    // Usa sempre ApplicationContext per evitare memory leak verso Activity.
                    Context appCtx = context.getApplicationContext();
                    if (BuildConfig.REMOTE_BACKEND_ENABLED) {
                        transitRepository = new RemoteTransitRepository(
                                apiClient(appCtx), roadRouteResolver());
                    } else {
                        transitRepository = new LocalTransitRepository(appCtx, roadRouteResolver());
                    }
                }
            }
        }
        return transitRepository;
    }

    /** @return istanza singleton di {@link FavoritesRepository} */
    public static FavoritesRepository favorites(Context context) {
        if (favoritesRepository == null) {
            synchronized (RepositoryProvider.class) {
                if (favoritesRepository == null) {
                    favoritesRepository = new LocalFavoritesRepository(context.getApplicationContext());
                }
            }
        }
        return favoritesRepository;
    }

    /** @return istanza singleton di {@link FollowedTripsRepository} */
    public static FollowedTripsRepository followedTrips(Context context) {
        if (followedTripsRepository == null) {
            synchronized (RepositoryProvider.class) {
                if (followedTripsRepository == null) {
                    followedTripsRepository = new LocalFollowedTripsRepository(context.getApplicationContext());
                }
            }
        }
        return followedTripsRepository;
    }

    /** @return istanza singleton di {@link UserPlacesRepository} */
    public static UserPlacesRepository userPlaces(Context context) {
        if (userPlacesRepository == null) {
            synchronized (RepositoryProvider.class) {
                if (userPlacesRepository == null) {
                    userPlacesRepository = new LocalUserPlacesRepository(context.getApplicationContext());
                }
            }
        }
        return userPlacesRepository;
    }

    /** @return istanza singleton di {@link AuthRepository} */
    public static AuthRepository auth(Context context) {
        if (authRepository == null) {
            synchronized (RepositoryProvider.class) {
                if (authRepository == null) {
                    Context appCtx = context.getApplicationContext();
                    if (BuildConfig.REMOTE_BACKEND_ENABLED) {
                        authRepository = new RemoteAuthRepository(apiClient(appCtx), tokenStore(appCtx));
                    } else {
                        authRepository = new LocalAuthRepository(appCtx);
                    }
                }
            }
        }
        return authRepository;
    }
}
