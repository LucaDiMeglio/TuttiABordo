# TuttiABordo — Documentazione Tecnica Android

Documentazione tecnica dell'applicazione Android nativa **`TuttiABordo`** per il monitoraggio in tempo reale del trasporto pubblico universitario UNISA (campus di Fisciano e Baronissi), sviluppata 100% in **Java 11** con **Android Views XML**, **ViewBinding** e **Material Design 3**.

> **Documentazione complementare:** per l'architettura del server Spring Boot, il database MySQL, la sicurezza JWT, il catalogo completo degli endpoint REST/SSE e il deploy su Microsoft Azure, consultare **[`TuttiABordoBackend/DOCS_ARCHITETTURA.md`](https://github.com/LucaDiMeglio/tuttiabordo-backend/blob/main/DOCS_ARCHITETTURA.md)**.

---

## 1. Panoramica e Vincoli Tecnici

L'applicazione ospita **entrambi i ruoli applicativi nello stesso APK**:
- **Passeggero** (smartphone, orientamento portrait): mappa live con fermate e pullman in tempo reale, fermate vicine con ETA, catalogo linee e orari, pianificatore di percorso (*"Come arrivo a..."*), preferiti e luoghi salvati, avvisi di servizio e notifiche locali per le corse seguite.
- **Autista** (tablet a bordo o smartphone, layout dedicato `layout-land/` ad alta leggibilità): accesso autenticato (JWT), selezione corsa, cruscotto di guida con tracciamento GPS reale in background (`DriverTrackingService`) o simulatore lungo la polilinea (`SimulatedGpsProvider`), segnalazione rapida di ritardi e affollamento live, cancellazione corsa e report di affollamento di fine corsa.

| Aspetto | Specifica reale del progetto |
|---|---|
| **Linguaggio** | 100% Java (`sourceCompatibility = 11`, `targetCompatibility = 11`), zero Kotlin/Compose |
| **SDK Android** | `minSdk = 26` (Android 8.0), `compileSdk = 37`, `targetSdk = 37`, AGP `9.5.3` |
| **UI & Binding** | Android Views XML, `ViewBinding` attivo, Material Components `1.14.0`, Edge-to-Edge (`WindowCompat.enableEdgeToEdge`) |
| **Mappe & Posizione** | `play-services-maps:20.1.0`, `play-services-location:21.4.0` (`FusedLocationProviderClient`) |
| **Rete & Serializzazione** | `okhttp:5.5.1`, `okhttp-sse:5.5.1`, `gson:2.15.0` (senza Retrofit né Hilt/Dagger) |
| **Modalità dati** | Switch a compile-time tramite `BuildConfig.REMOTE_BACKEND_ENABLED`: modalità **Cloud Azure (REST + SSE)** oppure **Offline/Demo** locale |

---

## 2. Architettura dei Package

Radice sorgenti: `app/src/main/java/com/example/tuttiabordo/` (92 file Java).

- **`TuttiABordoApp.java`**: sottoclasse di `Application` registrata nel Manifest; inizializza il singleton `TransitRepository` tramite `RepositoryProvider.transit(this)` e collega immediatamente `TripNotificationManager` come `TransitRepository.Listener` globale.

### 2.1 `ui/common/` — Ingresso, sessione e helper UI condivisi (10 classi)
| Classe | Responsabilità |
|---|---|
| `LoginActivity` | Launcher (`MAIN`/`LAUNCHER`). Smista automaticamente l'utente se esiste già una sessione valida in `AuthRepository`; consente accesso immediato come Passeggero o login autenticato Autista (`loginDriverAsync`). |
| `MapUiHelper` | Utility Google Maps: conversione `List<GeoPoint>` → `List<LatLng>`, icone vettoriali personalizzate per bus e fermate, centraggio camera con bounds e stile polilinee. |
| `MapTouchContainer` | Contenitore touch dedicato attorno a `SupportMapFragment` che impedisce ai container scrollabili padre di intercettare i gesti di pan/zoom sulla mappa. |
| `StopArrivalsSheetHelper` | Gestisce il BottomSheet di dettaglio fermata sulla mappa con prossimi arrivi (live e programmati), pulsante preferiti e navigazione verso linea/corsa. |
| `AddressAutocompleteController` | Collega `EditText`/`AutoCompleteTextView` ad `AddressAutocompleteService` gestendo debounce, suggerimenti locali (fermate UNISA + Casa/Università) e risoluzione coordinate su selezione. |
| `LocalSuggestionAdapter` | Adapter pass-through per `AutoCompleteTextView` compatibile con ricerca locale/fuzzy senza filtraggio distruttivo di default. |
| `SavedPlaceDialogHelper` | Dialog Material per impostare o modificare i luoghi personali (*Casa* / *Università*) con autocompletamento indirizzo. |
| `CrowdingUiHelper` | Applica colori e visibilità dei badge/chip di affollamento a partire da `CrowdingPresentation`. |
| `TripStatusUiHelper` | Formatta testo e stile cromatico dello stato corsa (`SCHEDULED`, `ACTIVE`, `DELAYED`, `COMPLETED`, `CANCELLED`). |
| `LocationUiHelper` | Helper centralizzato per richiesta/verifica permessi `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` e lettura dell'ultima posizione nota utente. |

### 2.2 `ui/passenger/` — Esperienza Passeggero (15 classi)
- **`PassengerMainActivity`**: host principale con `BottomNavigationView` a 5 tab (**Mappa**, **Fermate**, **Linee**, **Percorso**, **Preferiti**). Mantiene i 5 Fragment in memoria con transizioni `add`/`hide`/`show` (preservando camera della mappa, query di ricerca e input del route planner) ed espone `focusStopOnMap(stopId)`.
- **5 Fragment di sezione:**
  - `PassengerMapFragment`: `SupportMapFragment` con marker pullman live, fermate, polilinee delle linee, avvisi e `StopArrivalsSheetHelper`. Se il permesso GPS è negato mostra il banner *"Attiva GPS"* (cliccabile sia sul pulsante sia sull'intera card): rilancia la richiesta di permesso e, se Android ha soppresso definitivamente il prompt di sistema, propone un dialog diretto verso le Impostazioni app con riattivazione automatica in `onResume()`.
  - `NearbyStopsFragment` + `NearbyStopAdapter`: elenco fermate ordinate per distanza a piedi da GPS/default UNISA tramite `NearbyStopsFinder`, con badge prossimi arrivi e aggiornamento automatico dell'origine GPS in `onResume()`/`onHiddenChanged()`.
  - `LinesListFragment` + `BusLineAdapter`: catalogo filtrabile delle linee orientate (`11A/R`, `17A/R`, `23A/R`, `83A/R`), con stato preferito e avvisi attivi.
  - `RoutePlannerFragment` + `RouteOptionAdapter`: ricerca *"Come arrivo a..."* con origine GPS/indirizzo/Casa/Università, destinazione, giorno della settimana e ora di partenza (`RoutePlanner`).
  - `FavoritesFragment` + `FavoriteStopAdapter`: accesso rapido a linee preferite, fermate preferite e luoghi salvati *Casa*/*Università*.
- **2 Activity di dettaglio:**
  - `LineDetailActivity` (+ `StopTimelineAdapter`, `TripScheduleAdapter`): mappa della linea con polilinea stradale e pullman attivi, timeline fermate con ETA, lista corse per fascia oraria, badge affollamento live/storico e banner avvisi filtrato e formattato tramite `ServiceAlertPolicy` (niente duplicazioni `(+X min)`, solo l'ultimo avviso di ritardo per corsa, sola cancellazione se la corsa è soppressa, e nessun avviso di ritardo/traffico per corse concluse).
  - `TripDetailActivity` (+ `TripStopTimelineAdapter`): stato dettagliato di una singola corsa (progress fermata per fermata calcolato da `TripScheduleCalculator`, affollamento live/storico, motivazione cancellazione e toggle campanella *"Aggiornami"*).

### 2.3 `ui/driver/` — Esperienza Autista (4 classi)
| Classe | Responsabilità |
|---|---|
| `DriverTripSelectionActivity` + `DriverTripAdapter` | Selezione linea e corsa della giornata, visualizzazione stato corse, logout autista e cancellazione rapida di una corsa programmata. |
| `DriverConsoleActivity` | Console di guida (con layout dedicato `res/layout-land/activity_driver_console.xml` per tablet). Mostra mappa e prossima fermata, avvia/termina/cancella corsa, commuta tra **GPS reale** (`DriverTrackingService`) e **Simulatore** (`SimulatedGpsProvider`), aggiorna affollamento live, pubblica avvisi di ritardo e raccoglie il report di fine corsa. |
| `CancelTripDialogHelper` | Dialog Material con campo motivazione obbligatoria per `cancelTrip(...)`. |

### 2.4 `model/` — Entità immutabili di dominio (14 classi)
Modelli Java immutabili con validazione difensiva delle precondizioni nei costruttori (zero dipendenze da `android.*` o Gson):
- `GeoPoint`, `BusStop`, `BusLine`, `ScheduledTrip`, `VehiclePosition`, `ServiceAlert`, `CrowdingReport`, `TripEvent`, `SavedPlace`, `AddressSuggestion`;
- Enum: `UserRole`, `ServiceDays`, `TripStatus`, `CrowdingLevel`.

### 2.5 `domain/` e `util/` — Motore di dominio Java puro (13 + 5 classi)
Interamente privo di `import android.*`, stateless/thread-safe e coperto da test JUnit JVM:
- **`domain/`**: `EtaCalculator`, `NearbyStopsFinder`, `NearbyStopInfo`, `StopArrival`, `RoutePlanner`, `RouteOption`, `TripScheduleCalculator`, `StopScheduleEntry`, `StopProgressStatus`, `CrowdingAggregator`, `CrowdingForecast`, `CrowdingPresentation`, `ServiceAlertPolicy`.
- **`util/`**: `GeoMath` (formula di Haversine, proiezione punto-segmento, ascissa curvilinea lungo polilinea, bearing), `TimeUtils` (formattazione `HH:mm` da minuto del giorno `[0, 1439]`), `SimpleJsonParser` (parser JSON leggero in Java puro usato da `RoadRouteResolver` e `GooglePlacesParser` per testabilità JVM senza dipendenze Android `org.json`), `PolylineDecoder` (decodifica Google Encoded Polyline), `StopSuggestionIndex` (indice normalizzato per suggerimenti rapidi su linee, comuni e fermate).

### 2.6 `location/` — GPS, Foreground Service, Routing e Autocomplete (8 classi)
| Classe | Responsabilità |
|---|---|
| `LocationProvider` | Interfaccia **Strategy Pattern** (`start(Callback)`, `stop()`, `isRunning()`). |
| `RealGpsProvider` | Implementazione reale su `FusedLocationProviderClient` (`PRIORITY_HIGH_ACCURACY`, intervallo 2s, min 1s, verifica permessi runtime). |
| `SimulatedGpsProvider` | Implementazione simulata su `ScheduledExecutorService` (passo `95m` ogni `1,5s`, calcolo `bearing` con lookahead `25m`, supporto a `updatePath()` a caldo preservando la percentuale di avanzamento e modalità `loopAtTerminus`). |
| `DriverTrackingService` | **Foreground Service** (`foregroundServiceType="location"`) che mantiene attivo `RealGpsProvider` anche a schermo spento durante una corsa attiva e inoltra i fix a `TransitRepository.updateVehiclePosition(...)`. |
| `RoadRouteResolver` | Risolve in background il tracciato stradale reale tra le fermate via API pubblica **OSRM** (`router.project-osrm.org`) con cache `ConcurrentHashMap` e fallback silenzioso sulla spezzata statica. |
| `AddressAutocompleteService`, `GooglePlacesAutocompleteService`, `GooglePlacesParser` | Autocompletamento indirizzi con match immediato sulle fermate UNISA, Google Places API (New) fascia *Essentials* (`sessionToken` UUID v4 + `FieldMask` minimale + cache LRU) e fallback automatico su Photon (`photon.komoot.io`). |

### 2.7 `notification/` — Notifiche di sistema (1 classe)
- **`TripNotificationManager`**: implementa `TransitRepository.Listener`, filtra gli eventi `TripEvent` sulle sole corse presenti in `FollowedTripsRepository` e pubblica notifiche ad alta priorità sul canale `tuttiabordo_trip_updates`.

### 2.8 `data/` — Layer Dati (`repository/`, `source/`, `remote/`)
> **Nota strutturale:** nel progetto non esiste un package separato `data/local/`; tutte le sorgenti locali basate su `SharedPreferences`, il dataset statico UNISA e il simulatore demo risiedono in **`data/source/`**.

- **`data/repository/` (6 classi):** contratti astratti (`TransitRepository`, `AuthRepository`, `FavoritesRepository`, `FollowedTripsRepository`, `UserPlacesRepository`) e Service Locator unico (`RepositoryProvider`).
- **`data/source/` (8 classi):**
  - Implementazioni sempre locali (dati privati del dispositivo): `LocalFavoritesRepository`, `LocalFollowedTripsRepository`, `LocalUserPlacesRepository`.
  - Stack locale/offline (usato quando `REMOTE_BACKEND_ENABLED == false`, più dataset di fallback): `LocalTransitRepository`, `LocalAuthRepository`, `LocalTransitStore`, `UnisaDatasetFactory`, `DemoTripRunner`.
- **`data/remote/` (7 classi):**
  - Stack cloud Azure (usato quando `REMOTE_BACKEND_ENABLED == true`): `ApiClient`, `ApiDtos`, `TransitDtoMapper`, `TokenStore`, `TransitSseClient`, `RemoteAuthRepository`, `RemoteTransitRepository`.

---

## 3. Diagrammi dei Flussi Principali Client

### 3.1 Navigazione Activity e Fragment

```mermaid
flowchart TD
    APP["TuttiABordoApp.onCreate()\nInit TransitRepository + TripNotificationManager"] --> LOGIN["LoginActivity\n(MAIN / LAUNCHER)"]

    LOGIN -- "Ruolo PASSENGER\n(senza credenziali)" --> PMAIN["PassengerMainActivity\n(BottomNavigationView add/hide/show)"]
    LOGIN -- "Ruolo DRIVER\n(loginDriverAsync -> JWT)" --> DSEL["DriverTripSelectionActivity\n(Scelta linea/corsa + cancelTrip)"]

    subgraph Tabs["5 Fragment persistenti lato Passeggero"]
        T1["PassengerMapFragment\n+ StopArrivalsSheetHelper"]
        T2["NearbyStopsFragment"]
        T3["LinesListFragment"]
        T4["RoutePlannerFragment\n+ AddressAutocompleteController"]
        T5["FavoritesFragment\n+ SavedPlaceDialogHelper"]
    end

    PMAIN --> T1
    PMAIN --> T2
    PMAIN --> T3
    PMAIN --> T4
    PMAIN --> T5

    T1 & T2 & T3 & T4 & T5 --> LDET["LineDetailActivity\n(Mappa linea, fermate, corse, avvisi)"]
    T1 & T2 & T4 & LDET --> TDET["TripDetailActivity\n(Timeline corsa, affollamento, Aggiornami)"]

    DSEL -- "Apri corsa" --> DCON["DriverConsoleActivity\n(layout-land tablet, GPS/Simulatore,\nRitardi, Affollamento, Fine/Cancella)"]
    DCON -- "Modalità GPS reale\n(corsa attiva)" --> FGS["DriverTrackingService\n(ForegroundService location)"]
```

### 3.2 Ciclo di vita `DriverTrackingService` e Strategy GPS

```mermaid
sequenceDiagram
    participant UI as DriverConsoleActivity
    participant FGS as DriverTrackingService
    participant REAL as RealGpsProvider (FusedLocation)
    participant SIM as SimulatedGpsProvider
    participant REPO as TransitRepository (Remote/Local)

    UI->>REPO: startTrip(tripId)
    alt Modalità GPS Reale (useSimulator == false)
        UI->>FGS: DriverTrackingService.start(tripId, lineId, label)
        FGS->>FGS: ServiceCompat.startForeground(FOREGROUND_SERVICE_TYPE_LOCATION)
        FGS->>REAL: start(callback) [2s, HIGH_ACCURACY]
        loop Anche a schermo spento
            REAL-->>FGS: onLocationUpdate(GeoPoint, bearing)
            FGS->>REPO: updateVehiclePosition(VehiclePosition)
            REPO-->>UI: onVehiclesChanged() -> aggiorna marker mappa
        end
        UI->>FGS: DriverTrackingService.stop() (su endTrip / cancelTrip)
        FGS->>REAL: stop() + stopSelf()
    else Modalità Simulatore (useSimulator == true)
        UI->>SIM: new SimulatedGpsProvider(line, offset) + start(callback)
        loop Ogni 1.5s (+95m lungo polilinea)
            SIM-->>UI: onLocationUpdate(GeoPoint, bearing)
            UI->>REPO: updateVehiclePosition(VehiclePosition)
        end
        UI->>SIM: stop() (su endTrip / cancelTrip / onDestroy)
    end
```

### 3.3 Pipeline Dati: Repository → Listener → UI e Notifiche

```mermaid
flowchart LR
    subgraph Cloud["Backend Azure (se REMOTE_BACKEND_ENABLED=true)"]
        REST["REST HTTPS\n/bootstrap, /driver/**"]
        SSE["Stream SSE\n/api/v1/transit/stream"]
    end

    subgraph RepoLayer["RemoteTransitRepository (Singleton)"]
        SEED["UnisaDatasetFactory\n(fallback istantaneo)"]
        SYNC["syncExecutor (1 thread)\nrefreshBootstrapAsync()"]
        CMD["commandExecutor (1 thread FIFO)\nOptimistic update + reconciliazione"]
        SSEC["TransitSseClient\n(OkHttp-SSE + backoff 1s..30s)"]
        MAP["TransitDtoMapper\n(validazione difensiva)"]
        CACHE[("Cache in RAM\nsynchronized(stateLock)")]
        LIST["CopyOnWriteArrayList\n<TransitRepository.Listener>"]
    end

    MAIN["Handler(Looper.getMainLooper())\nConsegna sul Main Thread"]
    UI["Activity / Fragment\n(Mappa, Linee, Fermate, Dettagli)"]
    NOTIF["TripNotificationManager\n(filtra FollowedTripsRepository)"]

    SEED --> CACHE
    REST <--> SYNC
    REST <--> CMD
    SSE --> SSEC --> MAP --> CACHE
    SYNC --> MAP
    CMD --> CACHE
    CACHE --> LIST --> MAIN
    MAIN --> UI
    MAIN --> NOTIF
```

---

## 4. Dettaglio Tecnico dei Moduli Core

### 4.1 Mappa Google Maps, Polilinee e Risoluzione Stradale
- **Rendering unificato (`MapUiHelper`):** converte i `GeoPoint` di dominio in `LatLng`, genera `BitmapDescriptor` da risorse vettoriali (`ic_bus`, `ic_stop_pin`) tinteggiate con il colore esadecimale della linea e gestisce il padding della telecamera.
- **Tracciati stradali reali (`RoadRouteResolver`):** il dataset base (`UnisaDatasetFactory`) fornisce coordinate essenziali per avvio immediato anche offline. In modalità locale `LocalTransitRepository` interroga in background **OSRM** (`router.project-osrm.org/route/v1/driving/...`) per ottenere la geometria stradale reale tra le fermate e aggiorna la polilinea delle linee (`onLinesChanged`), facendo aggiornare a caldo anche eventuali `SimulatedGpsProvider` attivi. In modalità remota, le polilinee sono già servite dal backend (`/bootstrap` e `LINE_PATH_UPDATED`).
- **Autocompletamento indirizzi (`GooglePlacesAutocompleteService` + `AddressAutocompleteController`):** esegue prima un match istantaneo sulle 15 fermate UNISA locali (0 chiamate di rete); poi interroga **Google Places API (New)** restando nella fascia *Essentials* tramite `sessionToken` UUID v4, `locationBias` circolare (25 km centrato su Fisciano `40.771, 14.791`) e `FieldMask` minimale (`id,formattedAddress,location` chiamato solo al tap sul risultato). Se `MAPS_API_KEY` manca o la chiamata fallisce, ripiega automaticamente su **Photon** (`photon.komoot.io`).

### 4.2 Motori di Dominio (`domain/` e `util/`)
Tutti gli algoritmi sono in Java puro, testati indipendentemente dall'emulatore Android:
- **Geometria su polilinea (`GeoMath`):** calcola distanze geodetiche con Haversine (`distanceMeters`), proiezione ortogonale locale su segmenti stradali (`distanceAlongPath`) e angolo di direzione (`bearingDegrees`).
- **Calcolo ETA (`EtaCalculator`):**
  - proietta sia la posizione GPS del pullman sia la fermata lungo la polilinea orientata della linea (ascissa curvilinea), evitando errori dovuti a strade curve o doppie carreggiate;
  - applica una tolleranza `STOP_TOLERANCE_METERS = 40.0` m per determinare se il mezzo è ancora alla fermata o l'ha già superata (`OptionalInt.empty()`);
  - stima i minuti residui dividendo la distanza stradale per `line.getAverageSpeedKmh()` (arrotondato per eccesso) e calcola i tempi pedonali a `WALKING_SPEED_KMH = 4.8` km/h.
- **Fermate vicine (`NearbyStopsFinder`):** ordina le fermate per distanza crescente da `origin` e associa i prossimi arrivi dando priorità ai veicoli live (`VehiclePosition`) rispetto agli orari programmati.
- **Pianificatore percorsi (`RoutePlanner`):** date origine, destinazione (fermata o coordinata personalizzata Casa/Università), giorno della settimana e minuto di partenza, propone le soluzioni dirette filtrando le corse attive nel giorno (`ServiceDays`), escludendo le corse `CANCELLED`, rispettando `MAX_WALK_METERS = 2000.0` m per i tratti pedonali (`SAME_PLACE_METERS = 50.0` m) e integrando la previsione di affollamento storico.
- **Timeline corsa (`TripScheduleCalculator`):** combina orario programmato, ritardo corrente (`delayMinutes`) ed eventuale posizione live per marcare ogni fermata come `PASSED`, `NEXT` o `UPCOMING`.
- **Affollamento live e storico (`CrowdingAggregator` + `CrowdingPresentation`):**
  - `CrowdingAggregator` aggrega i report storici per `(lineId, fascia oraria 0..23)` mappando `LOW=1`, `MEDIUM=2`, `HIGH=3` e classificando la media sugli intervalli `[1, 5/3)`, `[5/3, 7/3)`, `[7/3, 3]`;
  - `CrowdingPresentation.resolve(live, historical)` applica la gerarchia unica: **LIVE** (impostato dall'autista) > **HISTORICAL** (*"Generalmente ... affollato"*) > **NONE** (badge nascosto).
- **Politica e formattazione avvisi (`ServiceAlertPolicy`):**
  - centralizza il filtraggio in `LocalTransitRepository`, `RemoteTransitRepository` e `LineDetailActivity`: nella vista generale della linea gli avvisi operativi/ritardo vengono mostrati solo per corse attive (`ACTIVE`/`DELAYED`) e scompaiono non appena una corsa termina (`COMPLETED`);
  - un nuovo avviso di ritardo sulla stessa corsa sostituisce quello precedente (mostrando solo l'ultimo) e la cancellazione di una corsa sopprime eventuali avvisi precedenti di traffico/ritardo lasciando solo l'avviso di cancellazione (`cancel-...`);
  - `formatDisplayMessage(alert)` evita la duplicazione del suffisso `(+X min)` quando il messaggio dell'avviso include già l'indicazione del ritardo.

### 4.3 GPS Reale vs Simulato e Foreground Service
- La selezione della sorgente GPS in `DriverConsoleActivity` sfrutta lo **Strategy Pattern** su `LocationProvider`.
- **GPS Reale (`DriverTrackingService` + `RealGpsProvider`):** quando la corsa parte con il simulatore disattivato, `DriverConsoleActivity` richiede i permessi di posizione (e su Android 13+ anche `POST_NOTIFICATIONS` in modo non bloccante per mostrare l'avviso in barra di stato) e avvia `DriverTrackingService.start(...)` tramite `ContextCompat.startForegroundService`. Il servizio promuove se stesso in primo piano con `ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION`, notifica persistente sul canale `driver_tracking_channel` (`IMPORTANCE_LOW`), e invia ogni fix di `RealGpsProvider` (ogni 2s) direttamente a `RepositoryProvider.transit(this).updateVehiclePosition(...)`. In questo modo la trasmissione prosegue anche a schermo spento o in background.
- **GPS Simulato (`SimulatedGpsProvider`):** utile per test e demo in aula/laboratorio senza muoversi fisicamente; avanza di 95 m ogni 1,5 s lungo `line.getPath()` su uno `ScheduledExecutorService` e consegna le coordinate sul Main Thread.

### 4.4 Notifiche Locali (`TripNotificationManager`)
- Inizializzato in `TuttiABordoApp.onCreate()` così da restare attivo lungo tutto il ciclo di vita del processo.
- Crea il canale `tuttiabordo_trip_updates` (`IMPORTANCE_HIGH`) e verifica a runtime `POST_NOTIFICATIONS` su Android 13+ (API 33+).
- Su `onTripEvent(TripEvent)` controlla `followedTripsRepository.isFollowing(tripId)` e notifica gli eventi `STARTED`, `DELAYED`, `CANCELLED` e `CROWDING_UPDATED`. Il tap sulla notifica apre direttamente `TripDetailActivity` sulla corsa interessata tramite `PendingIntent` (`FLAG_IMMUTABLE`).

### 4.5 Persistenza Locale (`SharedPreferences`) vs Sincronizzazione Remota

| File `SharedPreferences` | Classe proprietaria | Dati salvati | Modalità attiva |
|---|---|---|---|
| `tuttiabordo_favorites` | `LocalFavoritesRepository` | `Set<String>` di linee e fermate preferite (con copie difensive `new HashSet<>`) | Sempre locale |
| `tuttiabordo_followed_trips` | `LocalFollowedTripsRepository` | `Set<String>` di `tripId` seguiti con *"Aggiornami"* | Sempre locale |
| `tuttiabordo_user_places` | `LocalUserPlacesRepository` | JSON di `SavedPlace` per `HOME` e `WORK` | Sempre locale |
| `tuttiabordo_ui_prefs` | `PassengerMapFragment` | Flag `gps_permission_asked` per gestire il retry del permesso GPS e il fallback alle Impostazioni app | Sempre locale |
| `tuttiabordo_auth` | `TokenStore` | `current_role`, `jwt_token`, `jwt_expires_at`, `driver_id`, `driver_name` (auto-invalidazione a scadenza) | Modalità remota (`RemoteAuthRepository`) |
| `tuttiabordo_transit_data` | `LocalTransitStore` | Report utente, avvisi e corse cancellate serializzati in JSON su thread I/O dedicato | Solo modalità offline (`LocalTransitRepository`) |

In **modalità remota (`BuildConfig.REMOTE_BACKEND_ENABLED == true`)**, `RemoteTransitRepository` pre-carica `UnisaDatasetFactory` per evitare schermate vuote offline, sincronizza lo snapshot ufficiale via `GET /api/v1/transit/bootstrap` (`syncExecutor`), mantiene attivo lo stream SSE (`TransitSseClient` con backoff esponenziale `1s → 30s` e re-bootstrap automatico su riconnessione) ed esegue i comandi autista in ordine FIFO (`commandExecutor`) con *optimistic update* locale e riconciliazione tramite `refreshBootstrapAsync()` in caso di errore HTTP/rete (es. `409 Conflict`).

In **modalità offline (`BuildConfig.REMOTE_BACKEND_ENABLED == false`)**, `LocalTransitRepository` usa il dataset UNISA statico, persiste le modifiche utente in `LocalTransitStore` e avvia `DemoTripRunner` (2 pullman simulati in loop su `17A` e `11A`).

---

## 5. Configurazione Build, Sicurezza di Rete e Test Unitari

### 5.1 Configurazione `local.properties` e `BuildConfig`
Il file `TuttiABordo/local.properties` **non è versionato su Git** ed è letto da `app/build.gradle.kts`:

```properties
sdk.dir=<PERCORSO_ANDROID_SDK>
MAPS_API_KEY=<YOUR_GOOGLE_MAPS_API_KEY>
# Lasciare vuoto o commentare per eseguire l'app in modalità offline/demo
API_BASE_URL=https://<YOUR_BACKEND_HOST>
```

Gradle inietta automaticamente:
- `manifestPlaceholders["MAPS_API_KEY"]` in `AndroidManifest.xml` (se assente usa `"MISSING_MAPS_API_KEY"` senza bloccare la build);
- `BuildConfig.MAPS_API_KEY` e `BuildConfig.MAPS_KEY_CONFIGURED`;
- `BuildConfig.API_BASE_URL` e `BuildConfig.REMOTE_BACKEND_ENABLED`.

### 5.2 Sicurezza di rete e R8
- **`app/src/main/res/xml/network_security_config.xml` (release):** `cleartextTrafficPermitted="false"` globalmente, con eccezione solo per `localhost`, `127.0.0.1` e `10.0.2.2`.
- **`app/src/debug/res/xml/network_security_config.xml` (debug):** abilita `cleartextTrafficPermitted="true"` per test su smartphone fisici collegati al backend in rete locale LAN.
- **Ottimizzazione release (R8):** configurata in `app/build.gradle.kts` con keep rules in `app/src/main/keepRules/rules.keep`; tutti i DTO in `ApiDtos.java` usano `@SerializedName` esplicito per preservare il mapping JSON anche con offuscamento/minificazione attivi.

### 5.3 Suite di Test Unitari (`app/src/test/`)
La suite comprende **18 classi di test JUnit 4** per un totale di **146 unit test JVM** eseguibili senza emulatore (`.\gradlew.bat testDebugUnitTest`), oltre a `app/src/androidTest/.../ExampleInstrumentedTest.java`:

| Area | Classi di test | Test | Cosa verifica |
|---|---|---:|---|
| **Dominio (`domain/`)** | `RoutePlannerTest` (20), `EtaCalculatorTest` (16), `CrowdingAggregatorTest` (14), `TripScheduleCalculatorTest` (9), `CrowdingPresentationTest` (6), `NearbyStopsFinderTest` (5), `ScheduledTripStatusTest` (5), `ServiceAlertPolicyTest` (5) | **80** | Calcolo ETA su ascissa curvilinea, soglia 40m, ricerca percorsi diretti e giorni di servizio, aggregazione fasce orarie, gerarchia LIVE/STORICO/NONE, timeline fermate, transizioni stato corsa e politica/formattazione avvisi. |
| **Modelli & Utility (`model/`, `util/`)** | `ModelPreconditionsTest` (9), `SimpleJsonParserTest` (9), `GeoMathAndTimeUtilsTest` (8), `StopSuggestionIndexTest` (5), `PolylineDecoderTest` (4) | **35** | Invarianti difensivi dei modelli, Haversine/proiezioni/bearing, formattazione orari, parser JSON puro, decodifica polyline e indice suggerimenti linee/fermate. |
| **Repository & Mapping (`data/`)** | `LocalTransitRepositoryLifecycleTest` (13), `LocalTransitRepositoryLiveCrowdingTest` (4), `TransitDtoMapperTest` (4) | **21** | Ciclo di vita corse, cancellazioni per data e ripristino, sostituzione avvisi di ritardo/cancellazione, affollamento live, mapping difensivo anti-crash dei DTO remoti. |
| **Location & Parser (`location/`)** | `GooglePlacesParserTest` (6), `RoadRouteResolverParserTest` (4) | **10** | Parsing JSON di Google Places API (New), Photon e risposte OSRM. |
