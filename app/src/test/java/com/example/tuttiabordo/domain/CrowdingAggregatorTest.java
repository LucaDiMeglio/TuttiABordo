package com.example.tuttiabordo.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.tuttiabordo.model.CrowdingLevel;
import com.example.tuttiabordo.model.CrowdingReport;
import com.example.tuttiabordo.util.TimeUtils;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit test Black-Box e White-Box per {@link CrowdingAggregator} e {@link CrowdingForecast}.
 */
public class CrowdingAggregatorTest {

    private CrowdingAggregator aggregator;

    @Before
    public void setUp() {
        aggregator = new CrowdingAggregator();
    }

    // --- hourSlotOf: confini delle fasce orarie ---------------------------------------------

    @Test
    public void hourSlotOf_boundaryValues() {
        assertEquals(0, CrowdingAggregator.hourSlotOf(0));       // 00:00
        assertEquals(0, CrowdingAggregator.hourSlotOf(59));      // 00:59
        assertEquals(1, CrowdingAggregator.hourSlotOf(60));      // 01:00
        assertEquals(8, CrowdingAggregator.hourSlotOf(TimeUtils.minuteOfDay(8, 0)));
        assertEquals(8, CrowdingAggregator.hourSlotOf(TimeUtils.minuteOfDay(8, 59)));
        assertEquals(23, CrowdingAggregator.hourSlotOf(1439));   // 23:59
    }

    @Test(expected = IllegalArgumentException.class)
    public void hourSlotOf_negativeMinute_throws() {
        CrowdingAggregator.hourSlotOf(-1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void hourSlotOf_minute1440_throws() {
        CrowdingAggregator.hourSlotOf(1440);
    }

    // --- classify: soglie 5/3 e 7/3 ---------------------------------------------------------

    @Test
    public void classify_thresholdBoundaries() {
        assertEquals(CrowdingLevel.LOW, CrowdingAggregator.classify(1.0));
        assertEquals(CrowdingLevel.LOW, CrowdingAggregator.classify(1.66));
        assertEquals(CrowdingLevel.MEDIUM, CrowdingAggregator.classify(5.0 / 3.0));
        assertEquals(CrowdingLevel.MEDIUM, CrowdingAggregator.classify(2.0));
        assertEquals(CrowdingLevel.MEDIUM, CrowdingAggregator.classify(2.33));
        assertEquals(CrowdingLevel.HIGH, CrowdingAggregator.classify(7.0 / 3.0));
        assertEquals(CrowdingLevel.HIGH, CrowdingAggregator.classify(3.0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void classify_belowRange_throws() {
        CrowdingAggregator.classify(0.99);
    }

    @Test(expected = IllegalArgumentException.class)
    public void classify_aboveRange_throws() {
        CrowdingAggregator.classify(3.01);
    }

    // --- forecast: lista vuota, filtraggio per linea e fascia, medie ------------------------

    @Test
    public void forecast_emptyReportList_returnsNoData() {
        CrowdingForecast forecast = aggregator.forecast(Collections.emptyList(), "17A", 8);
        assertFalse(forecast.hasData());
        assertEquals(0, forecast.getSampleCount());
        assertEquals(8, forecast.getHourSlot());
    }

    @Test(expected = IllegalStateException.class)
    public void forecast_noData_getLevelThrows() {
        CrowdingForecast forecast = aggregator.forecast(Collections.emptyList(), "17A", 8);
        forecast.getLevel();
    }

    @Test
    public void forecast_filtersByLineAndHourSlotAndComputesAverage() {
        List<CrowdingReport> reports = Arrays.asList(
                new CrowdingReport("t1", "17A", TimeUtils.minuteOfDay(8, 0), CrowdingLevel.HIGH, ""),
                new CrowdingReport("t2", "17A", TimeUtils.minuteOfDay(8, 59), CrowdingLevel.MEDIUM, ""),
                // Fascia adiacente 09:00: non deve rientrare nella fascia 8
                new CrowdingReport("t3", "17A", TimeUtils.minuteOfDay(9, 0), CrowdingLevel.LOW, ""),
                // Altra linea nella stessa fascia: non deve rientrare
                new CrowdingReport("t4", "11A", TimeUtils.minuteOfDay(8, 15), CrowdingLevel.LOW, "")
        );

        CrowdingForecast slot8 = aggregator.forecast(reports, "17A", 8);
        assertTrue(slot8.hasData());
        assertEquals(2, slot8.getSampleCount());
        assertEquals(2.5, slot8.getAverageScore(), 0.0001);
        assertEquals(CrowdingLevel.HIGH, slot8.getLevel());

        CrowdingForecast slot9 = aggregator.forecast(reports, "17A", 9);
        assertTrue(slot9.hasData());
        assertEquals(1, slot9.getSampleCount());
        assertEquals(CrowdingLevel.LOW, slot9.getLevel());
    }

    // --- Precondizioni non valide -----------------------------------------------------------

    @Test(expected = IllegalArgumentException.class)
    public void forecast_nullReports_throws() {
        aggregator.forecast(null, "17A", 8);
    }

    @Test(expected = IllegalArgumentException.class)
    public void forecast_containsNullReport_throws() {
        aggregator.forecast(Collections.singletonList(null), "17A", 8);
    }

    @Test(expected = IllegalArgumentException.class)
    public void forecast_blankLineId_throws() {
        aggregator.forecast(Collections.emptyList(), "  ", 8);
    }

    @Test(expected = IllegalArgumentException.class)
    public void forecast_negativeHourSlot_throws() {
        aggregator.forecast(Collections.emptyList(), "17A", -1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void forecast_hourSlot24_throws() {
        aggregator.forecast(Collections.emptyList(), "17A", 24);
    }
}
