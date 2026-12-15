# TuttiABordo — App Android (UNISA Transit)

Applicazione Android nativa per il monitoraggio in tempo reale del trasporto pubblico universitario verso i campus UNISA di **Fisciano** e **Baronissi**. Integra in un unico APK sia la modalità **Passeggero** (smartphone) sia la console **Autista** (tablet landscape / smartphone).

## Stack tecnologico
- **Linguaggio:** 100% Java 11 (`minSdk 26`, `compileSdk 37`, `targetSdk 37`, AGP `9.5.3`)
- **UI:** Android Views XML, `ViewBinding`, Material Components `1.14.0`, layout dedicato `layout-land/` per console autista
- **Mappe & Posizione:** Google Maps SDK (`20.1.0`), FusedLocationProviderClient (`21.4.0`), Foreground Service `location`
- **Rete & Real-time:** OkHttp `5.5.1`, OkHttp-SSE `5.5.1` (Server-Sent Events), Gson `2.15.0`
- **Testing:** JUnit 4 (146 unit test JVM in 18 classi)

## Prerequisiti
- **Android Studio** aggiornato con Android SDK (API 37) e JDK 11/17
- Una chiave **Google Maps SDK for Android** (e facoltativamente Places API New) per visualizzare le tile della mappa
- *(Opzionale)* Il backend **`TuttiABordoBackend`** in esecuzione in locale o su Azure; senza `API_BASE_URL` l'app funziona comunque in **modalità offline/demo** con pullman simulati

## Configurazione locale (`local.properties`)
Creare o aggiornare `TuttiABordo/local.properties` *(file escluso da Git, mai committare chiavi reali)*:

```properties
sdk.dir=<PERCORSO_ANDROID_SDK>
MAPS_API_KEY=<YOUR_GOOGLE_MAPS_API_KEY>

# Opzionale: impostare per collegarsi al backend REST/SSE.
# Lasciare vuoto o commentato per eseguire in modalità demo offline.
API_BASE_URL=https://<YOUR_BACKEND_HOST>
```

> **Test con backend locale:** da emulatore Android usare `API_BASE_URL=http://10.0.2.2:8080`; da smartphone fisico sulla stessa Wi-Fi (build `debug`) usare `API_BASE_URL=http://<IP_LAN_PC>:8080`.

## Build, avvio e test

Da **Android Studio**, sincronizzare Gradle ed eseguire la configurazione `app` su emulatore o dispositivo fisico. Da terminale Windows (PowerShell):

```powershell
# Eseguire tutti i 146 unit test JVM (non richiede emulatore)
.\gradlew.bat testDebugUnitTest

# Compilare l'APK di debug
.\gradlew.bat assembleDebug
```

Su Linux/macOS usare `./gradlew` al posto di `.\gradlew.bat`.

## Documentazione del progetto
- **[`README.md`](README.md)** — Guida rapida di avvio, configurazione e mappa dei file.
- **[`DOCS_ANDROID.md`](DOCS_ANDROID.md)** — Documentazione tecnica completa dell'app Android (package, diagrammi Mermaid, motori di dominio, GPS/ForegroundService, persistenza e suite test).
- **[`TuttiABordoBackend/DOCS_ARCHITETTURA.md`](https://github.com/LucaDiMeglio/tuttiabordo-backend/blob/main/DOCS_ARCHITETTURA.md)** — Architettura end-to-end, backend Spring Boot, schema MySQL, sicurezza JWT, API REST/SSE e deploy Azure.

## Mappa di ingresso rapida

| Se vuoi modificare... | Apri questi file (`app/src/main/java/com/example/tuttiabordo/`) |
|---|---|
| Login, selezione ruolo o gestione token JWT | `ui/common/LoginActivity.java`, `data/remote/RemoteAuthRepository.java`, `data/remote/TokenStore.java` |
| Mappa Passeggero, marker, polilinee o bottom sheet fermata | `ui/passenger/PassengerMapFragment.java`, `ui/common/MapUiHelper.java`, `ui/common/StopArrivalsSheetHelper.java` |
| Tab Fermate vicine, Linee, Dettaglio linea/corsa o Preferiti | `ui/passenger/PassengerMainActivity.java`, `NearbyStopsFragment.java`, `LinesListFragment.java`, `LineDetailActivity.java`, `TripDetailActivity.java`, `FavoritesFragment.java` |
| Pianificatore *"Come arrivo a..."* e autocomplete indirizzi | `ui/passenger/RoutePlannerFragment.java`, `domain/RoutePlanner.java`, `ui/common/AddressAutocompleteController.java`, `location/GooglePlacesAutocompleteService.java` |
| Console Autista, GPS reale/simulato e tracciamento in background | `ui/driver/DriverConsoleActivity.java`, `DriverTripSelectionActivity.java`, `location/DriverTrackingService.java`, `RealGpsProvider.java`, `SimulatedGpsProvider.java` |
| Calcolo ETA, ascissa curvilinea, affollamento o politica avvisi | `domain/EtaCalculator.java`, `util/GeoMath.java`, `domain/CrowdingAggregator.java`, `domain/CrowdingPresentation.java`, `domain/TripScheduleCalculator.java`, `domain/ServiceAlertPolicy.java` |
| Chiamate REST, stream SSE, DTO o cache remota | `data/remote/ApiClient.java`, `ApiDtos.java`, `TransitDtoMapper.java`, `TransitSseClient.java`, `RemoteTransitRepository.java` |
| Dataset UNISA, modalità offline/demo o preferenze locali | `data/repository/RepositoryProvider.java`, `data/source/UnisaDatasetFactory.java`, `LocalTransitRepository.java`, `DemoTripRunner.java`, `LocalFavoritesRepository.java` |
| Notifiche locali *"Aggiornami"* | `TuttiABordoApp.java`, `notification/TripNotificationManager.java`, `data/source/LocalFollowedTripsRepository.java` |
| Dipendenze, `BuildConfig`, sicurezza di rete o Manifest | `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml` |
