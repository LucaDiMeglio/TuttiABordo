package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.data.source.UnisaDatasetFactory;
import com.example.tuttiabordo.model.BusLine;
import com.example.tuttiabordo.model.BusStop;
import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.model.GeoPoint;
import com.example.tuttiabordo.model.ScheduledTrip;
import com.example.tuttiabordo.util.TimeUtils;

import org.junit.Before;
import org.junit.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Unit test Black-Box e White-Box per {@link RoutePlanner} sul dataset UNISA,
 * inclusi filtro giorno/ora, destinazioni Casa/Lavoro ({@code planToPoint}) e corse cancellate.
 */
public class RoutePlannerTest {

    private List<BusLine> lines;
    private List<ScheduledTrip> trips;
    private List<CrowdingReport> reports;
    private RoutePlanner planner;

    private BusStop salernoStazione;
    private BusStop campusFisciano;
    private BusStop noceraInf;

    @Before
    public void setUp() {
        lines = UnisaDatasetFactory.createLines();
        trips = UnisaDatasetFactory.createTrips();
        reports = UnisaDatasetFactory.createSeedReports();
        planner = new RoutePlanner(lines, trips, reports);

        salernoStazione = findStop("SA_FS");
        campusFisciano = findStop("UNISA_FIS");
        noceraInf = findStop("NOC_INF");
    }

    private BusStop findStop(String stopId) {
        for (BusLine line : lines) {
            for (BusStop stop : line.getStops()) {
                if (stop.getId().equals(stopId)) {
                    return stop;
                }
            }
        }
        throw new AssertionError("Fermata non trovata nel dataset: " + stopId);
    }

    // --- Classi valide e ordinamento --------------------------------------------------------

    @Test
    public void plan_fromSalernoStationToFisciano_returnsDirectLinesOrderedByArrival() {
        int now = TimeUtils.minuteOfDay(8, 0);
        List<RouteOption> options = planner.plan(salernoStazione.getPosition(), campusFisciano, now);

        // Sia Linea 17A (diretta) sia Linea 11A servono Salerno Stazione -> Fisciano
        assertTrue(options.size() >= 2);
        for (int i = 1; i < options.size(); i++) {
            RouteOption prev = options.get(i - 1);
            RouteOption curr = options.get(i);
            assertTrue(prev.hasTrip());
            assertTrue(curr.hasTrip());
            assertTrue(prev.getFinalArrivalMinute() <= curr.getFinalArrivalMinute());
        }

        RouteOption best = options.get(0);
        assertEquals("SA_FS", best.getBoardingStop().getId());
        assertEquals("UNISA_FIS", best.getAlightingStop().getId());
        assertEquals(0, best.getWalkMeters());
        assertTrue(best.getRideMinutes() > 0);
    }

    @Test
    public void plan_includesHistoricalCrowdingForecastForSelectedHourSlot() {
        // Fascia 08:00 sulla 17A -> HIGH nel seed; fascia 13:00 -> LOW nel seed
        List<RouteOption> morning = planner.plan(
                salernoStazione.getPosition(), campusFisciano, DayOfWeek.MONDAY, TimeUtils.minuteOfDay(7, 50));
        RouteOption morning17 = findOptionByLine(morning, "17A");
        assertNotNull(morning17);
        assertTrue(morning17.getCrowding().hasData());
        assertEquals(CrowdingLevel.HIGH, morning17.getCrowding().getLevel());

        List<RouteOption> earlyAfternoon = planner.plan(
                salernoStazione.getPosition(), campusFisciano, DayOfWeek.MONDAY, TimeUtils.minuteOfDay(13, 45));
        RouteOption afternoon17 = findOptionByLine(earlyAfternoon, "17A");
        assertNotNull(afternoon17);
        assertTrue(afternoon17.getCrowding().hasData());
        assertEquals(CrowdingLevel.LOW, afternoon17.getCrowding().getLevel());
    }

    @Test
    public void plan_filtersByDayOfWeek_sundayKeepsOnlyDailyTrips() {
        // Di domenica circola solo la Linea 11A (DAILY), mentre la 17A (Lun-Sab) non ha corse
        List<RouteOption> sundayOptions = planner.plan(
                salernoStazione.getPosition(), campusFisciano, DayOfWeek.SUNDAY, TimeUtils.minuteOfDay(7, 45));
        RouteOption sunday11 = findOptionByLine(sundayOptions, "11A");
        RouteOption sunday17 = findOptionByLine(sundayOptions, "17A");

        assertNotNull(sunday11);
        assertTrue(sunday11.hasTrip());
        assertTrue(sunday11.getTrip().isValidOn(DayOfWeek.SUNDAY));

        assertNotNull(sunday17);
        assertFalse(sunday17.hasTrip());
    }

    @Test
    public void plan_excludesCancelledTripsAndPicksNextAvailable() {
        List<ScheduledTrip> modifiedTrips = new ArrayList<>();
        for (ScheduledTrip t : trips) {
            if ("17A-0800".equals(t.getId())) {
                modifiedTrips.add(t.cancelled("Guasto meccanico"));
            } else {
                modifiedTrips.add(t);
            }
        }
        RoutePlanner customPlanner = new RoutePlanner(lines, modifiedTrips, reports);
        List<RouteOption> options = customPlanner.plan(
                salernoStazione.getPosition(), campusFisciano, DayOfWeek.MONDAY, TimeUtils.minuteOfDay(7, 55));

        RouteOption opt17 = findOptionByLine(options, "17A");
        assertNotNull(opt17);
        assertTrue(opt17.hasTrip());
        assertFalse(opt17.getTrip().isCancelled());
        assertTrue(opt17.getTrip().getDepartureMinute() > TimeUtils.minuteOfDay(8, 0));
    }

    @Test
    public void plan_byDate_cancellationTodayDoesNotAffectTomorrow() {
        // Scegliamo due giorni feriali consecutivi (Lunedì e Martedì) in cui la 17A circola
        LocalDate monday = LocalDate.of(2026, 6, 1);
        LocalDate tuesday = monday.plusDays(1);

        List<ScheduledTrip> modifiedTrips = new ArrayList<>();
        for (ScheduledTrip t : trips) {
            if ("17A-0800".equals(t.getId())) {
                modifiedTrips.add(t.cancelledOn(monday, "Guasto odierno"));
            } else {
                modifiedTrips.add(t);
            }
        }
        RoutePlanner customPlanner = new RoutePlanner(lines, modifiedTrips, reports);

        // Lunedì: la 17A-0800 è cancellata, quindi viene selezionata una corsa successiva
        List<RouteOption> mondayOptions = customPlanner.plan(
                salernoStazione.getPosition(), campusFisciano, monday, TimeUtils.minuteOfDay(7, 55));
        RouteOption monday17 = findOptionByLine(mondayOptions, "17A");
        assertNotNull(monday17);
        assertTrue(monday17.hasTrip());
        assertNotEquals("17A-0800", monday17.getTrip().getId());

        // Martedì: la 17A-0800 è regolarmente attiva e viene proposta
        List<RouteOption> tuesdayOptions = customPlanner.plan(
                salernoStazione.getPosition(), campusFisciano, tuesday, TimeUtils.minuteOfDay(7, 55));
        RouteOption tuesday17 = findOptionByLine(tuesdayOptions, "17A");
        assertNotNull(tuesday17);
        assertTrue(tuesday17.hasTrip());
        assertEquals("17A-0800", tuesday17.getTrip().getId());
    }

    @Test
    public void planToPoint_homeToWorkCoordinates_computesBoardingAndFinalWalk() {
        // Casa vicino Salerno Stazione (~150 m) -> Lavoro vicino Campus Fisciano (~180 m)
        GeoPoint home = new GeoPoint(40.6745, 14.7730);
        GeoPoint work = new GeoPoint(40.7742, 14.7925);

        List<RouteOption> options = planner.planToPoint(
                home, work, DayOfWeek.TUESDAY, TimeUtils.minuteOfDay(8, 0));

        assertFalse(options.isEmpty());
        RouteOption best = options.get(0);
        assertTrue(best.hasTrip());
        assertTrue(best.getWalkMeters() > 0);
        assertTrue(best.getAlightingWalkMeters() > 0);
        assertEquals(best.getArrivalMinute() + best.getAlightingWalkMinutes(), best.getFinalArrivalMinute());
    }

    @Test
    public void planToPoint_arbitraryRealAddresses_computesNearestBoardingAlightingAndWalks() {
        // Via Isolella 1/b, Fisciano -> Corso Garibaldi, Salerno (linea 17R ritorno verso Salerno)
        GeoPoint viaIsolellaFisciano = new GeoPoint(40.7685, 14.7895);
        GeoPoint corsoGaribaldiSalerno = new GeoPoint(40.6752, 14.7690);

        List<RouteOption> options = planner.planToPoint(
                viaIsolellaFisciano, corsoGaribaldiSalerno,
                DayOfWeek.WEDNESDAY, TimeUtils.minuteOfDay(13, 30));

        assertFalse(options.isEmpty());
        RouteOption best = options.get(0);
        assertTrue(best.hasTrip());
        assertTrue(best.getWalkMeters() > 0);
        assertTrue(best.getWalkMinutes() >= 1);
        assertTrue(best.getAlightingWalkMeters() > 0);
        assertTrue(best.getAlightingWalkMinutes() >= 1);
        assertTrue(best.getRideMinutes() > 0);
        assertEquals(best.getArrivalMinute() + best.getAlightingWalkMinutes(), best.getFinalArrivalMinute());
    }

    @Test
    public void plan_liveCrowdingOnTripOverridesHistoricalInRouteOptionPresentation() {
        // La 17A delle 08:00 ha storico HIGH nel seed; impostiamo live LOW sulla corsa
        List<ScheduledTrip> modifiedTrips = new ArrayList<>();
        for (ScheduledTrip t : trips) {
            if ("17A-0800".equals(t.getId())) {
                modifiedTrips.add(t.withLiveCrowding(CrowdingLevel.LOW));
            } else {
                modifiedTrips.add(t);
            }
        }
        RoutePlanner customPlanner = new RoutePlanner(lines, modifiedTrips, reports);
        List<RouteOption> options = customPlanner.plan(
                salernoStazione.getPosition(), campusFisciano, DayOfWeek.MONDAY, TimeUtils.minuteOfDay(7, 50));

        RouteOption opt17 = findOptionByLine(options, "17A");
        assertNotNull(opt17);
        assertTrue(opt17.hasTrip());
        assertEquals("17A-0800", opt17.getTrip().getId());

        CrowdingPresentation presentation = opt17.getCrowdingPresentation();
        assertTrue(presentation.isVisible());
        assertTrue(presentation.isLive());
        assertEquals(CrowdingLevel.LOW, presentation.getLevel());
        assertEquals("Poco affollato", presentation.getLabel());
    }

    // --- Valori limite e scenari di bordo ---------------------------------------------------

    @Test
    public void plan_lateAtNight_returnsOptionsWithoutRemainingTrips() {
        int lateNight = TimeUtils.minuteOfDay(23, 30);
        List<RouteOption> options = planner.plan(salernoStazione.getPosition(), campusFisciano, lateNight);

        assertFalse(options.isEmpty());
        for (RouteOption opt : options) {
            assertFalse(opt.hasTrip());
            assertEquals(RouteOption.NO_TIME, opt.getBoardingMinute());
            assertEquals(RouteOption.NO_TIME, opt.getArrivalMinute());
            assertEquals(RouteOption.NO_TIME, opt.getRideMinutes());
        }
    }

    @Test
    public void plan_originFarFromNetwork_returnsEmptyList() {
        GeoPoint farAway = new GeoPoint(41.9028, 12.4964);
        List<RouteOption> options = planner.plan(farAway, campusFisciano, TimeUtils.minuteOfDay(8, 0));
        assertTrue(options.isEmpty());
    }

    @Test
    public void plan_noDirectLineBetweenUnconnectedBranches_returnsEmptyList() {
        List<RouteOption> options = planner.plan(
                noceraInf.getPosition(), salernoStazione, TimeUtils.minuteOfDay(8, 0));
        assertTrue(options.isEmpty());
    }

    @Test
    public void isAtDestination_respectsThreshold() {
        assertTrue(RoutePlanner.isAtDestination(campusFisciano.getPosition(), campusFisciano));
        assertFalse(RoutePlanner.isAtDestination(salernoStazione.getPosition(), campusFisciano));
    }

    // --- Precondizioni non valide -----------------------------------------------------------

    @Test(expected = IllegalArgumentException.class)
    public void plan_sameOriginAndDestination_throws() {
        planner.plan(campusFisciano.getPosition(), campusFisciano, TimeUtils.minuteOfDay(8, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void planToPoint_sameOriginAndDestination_throws() {
        planner.planToPoint(campusFisciano.getPosition(), campusFisciano.getPosition(),
                DayOfWeek.MONDAY, TimeUtils.minuteOfDay(8, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_nullDayOfWeek_throws() {
        planner.plan(salernoStazione.getPosition(), campusFisciano, (DayOfWeek) null, TimeUtils.minuteOfDay(8, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_nullDate_throws() {
        planner.plan(salernoStazione.getPosition(), campusFisciano, (LocalDate) null, TimeUtils.minuteOfDay(8, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_negativeMinute_throws() {
        planner.plan(salernoStazione.getPosition(), campusFisciano, -1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_minuteOutOfDay_throws() {
        planner.plan(salernoStazione.getPosition(), campusFisciano, 1440);
    }

    @Test(expected = IllegalArgumentException.class)
    public void plan_nullOrigin_throws() {
        planner.plan(null, campusFisciano, TimeUtils.minuteOfDay(8, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void constructor_nullLines_throws() {
        new RoutePlanner(null, trips, reports);
    }

    private static RouteOption findOptionByLine(List<RouteOption> options, String lineId) {
        for (RouteOption opt : options) {
            if (lineId.equals(opt.getLine().getId())) {
                return opt;
            }
        }
        return null;
    }
}
