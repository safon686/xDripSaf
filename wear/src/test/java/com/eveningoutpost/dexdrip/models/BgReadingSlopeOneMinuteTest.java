package com.eveningoutpost.dexdrip.models;

import static com.google.common.truth.Truth.assertThat;

import com.activeandroid.query.Delete;
import com.eveningoutpost.dexdrip.BestGlucose;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.utilitymodels.BgGraphBuilder;
import com.eveningoutpost.dexdrip.utilitymodels.Unitized;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

/**
 * The previous point of a delta and a slope on the watch ({@link BgReading#latestForSlope}): the newest
 * reading at least one 5-minute step older than the newest. The same rule as on the phone.
 * <p>
 * Every fixture is one glucose curve, a function of the minutes before the newest reading, sampled either
 * every 5 minutes or every minute. The two samplings must give the same delta and slope, and 5-minute
 * data must give what it gave before: the pair {@code latest(2)} returns.
 */
public class BgReadingSlopeOneMinuteTest extends RobolectricTestWithConfig {

    private static final long MINUTE = 60_000L;
    private static final long NEWEST = 1_700_000_000_000L;

    /** A curve that is not a straight line, so a wrong previous point shows in the delta. */
    private static final DoubleUnaryOperator CURVE = minutesBefore -> 150 - 1.5 * minutesBefore + 0.02 * minutesBefore * minutesBefore;

    private Sensor sensor;

    @Before
    public void startSensor() {
        sensor = new Sensor();
        sensor.started_at = NEWEST - 24 * 60 * MINUTE;
        sensor.uuid = UUID.randomUUID().toString();
        sensor.save();
    }

    @After
    public void emptyTables() {
        new Delete().from(BgReading.class).execute();
        new Delete().from(Sensor.class).execute();
    }

    private static BgReading reading(final long timestamp, final double value) {
        final BgReading reading = new BgReading();
        reading.uuid = UUID.randomUUID().toString();
        reading.timestamp = timestamp;
        reading.calculated_value = value;
        reading.filtered_calculated_value = value;
        reading.raw_data = value;
        return reading;
    }

    /** Stores the curve every {@code stepMinutes} minutes for 40 minutes, the newest reading at NEWEST. */
    private void store(final int stepMinutes) {
        for (int minutes = 0; minutes <= 40; minutes += stepMinutes) {
            final BgReading reading = reading(NEWEST - minutes * MINUTE, CURVE.applyAsDouble(minutes));
            reading.sensor = sensor;
            reading.sensor_uuid = sensor.uuid;
            reading.save();
        }
    }

    private static List<BgReading> readingsAt(final int... secondsBefore) {
        final List<BgReading> readings = new ArrayList<>();
        for (final int seconds : secondsBefore) {
            readings.add(reading(NEWEST - seconds * 1000L, 100));
        }
        return readings;
    }

    // ===== The pair ==================================================================================================

    @Test
    public void readingsFiveMinutesApartGiveTheNewestTwo() {
        final List<BgReading> readings = readingsAt(0, 300, 600, 900);

        assertThat(BgReading.slopePair(readings)).containsExactly(readings.get(0), readings.get(1)).inOrder();
    }

    @Test
    public void readingsAMinuteApartGiveTheOneFiveMinutesBack() {
        final List<BgReading> readings = readingsAt(0, 60, 120, 180, 240, 300, 360);

        assertThat(BgReading.slopePair(readings)).containsExactly(readings.get(0), readings.get(5)).inOrder();
    }

    @Test
    public void theGapThatCountsIsFourMinutesTenSeconds() {
        assertThat(BgReading.FIVE_MINUTE_STEP_MIN_GAP_MS).isEqualTo(250_000L);

        final List<BgReading> atTheGap = readingsAt(0, 249, 250, 251);
        assertThat(BgReading.slopePair(atTheGap)).containsExactly(atTheGap.get(0), atTheGap.get(2)).inOrder();
    }

    @Test
    public void aSingleReadingWhenNoneIsOldEnough() {
        final List<BgReading> readings = readingsAt(0, 60, 120, 180);

        assertThat(BgReading.slopePair(readings)).containsExactly(readings.get(0));
    }

    @Test
    public void nothingToPairIsLeftAsItIs() {
        assertThat(BgReading.slopePair(null)).isNull();
        assertThat(BgReading.slopePair(Collections.emptyList())).isEmpty();
        final List<BgReading> one = readingsAt(0);
        assertThat(BgReading.slopePair(one)).isSameInstanceAs(one);
    }

    @Test
    public void fiveMinuteReadingsOffTheGridKeepTheirNeighbours() {
        // each of these is 4:10 to 5:50 from the one before, as 5-minute data is, and keeps its pair of latest(2)
        for (final int[] seconds : new int[][]{{0, 290, 600, 910}, {0, 250, 500, 750}, {0, 350, 700, 1050}, {0, 600, 900, 1200}}) {
            final List<BgReading> readings = readingsAt(seconds);

            assertThat(BgReading.slopePair(readings)).containsExactly(readings.get(0), readings.get(1)).inOrder();
        }
    }

    // ===== The same curve at 1 minute and at 5 minutes ===============================================================

    @Test
    public void latestForSlopeIsLatestTwoForFiveMinuteData() {
        store(5);

        final List<BgReading> pair = BgReading.latestForSlope(false);

        assertThat(pair).hasSize(2);
        assertThat(pair.get(0).getId()).isEqualTo(BgReading.latest(2, false).get(0).getId());
        assertThat(pair.get(1).getId()).isEqualTo(BgReading.latest(2, false).get(1).getId());
    }

    @Test
    public void latestForSlopeIsTheReadingFiveMinutesBackForOneMinuteData() {
        store(1);

        final List<BgReading> pair = BgReading.latestForSlope(false);

        assertThat(pair).hasSize(2);
        assertThat(pair.get(0).timestamp).isEqualTo(NEWEST);
        assertThat(pair.get(1).timestamp).isEqualTo(NEWEST - 5 * MINUTE);
    }

    @Test
    public void currentSlopeIsTheSameAtOneAndAtFiveMinutes() {
        store(5);
        final double fiveMinute = BgReading.currentSlope(false);
        new Delete().from(BgReading.class).execute();
        store(1);
        final double oneMinute = BgReading.currentSlope(false);

        assertThat(oneMinute).isWithin(1e-12).of(fiveMinute);
        // and it is the slope over 5 minutes
        assertThat(oneMinute).isWithin(1e-12).of((CURVE.applyAsDouble(0) - CURVE.applyAsDouble(5)) / (5 * MINUTE));
    }

    @Test
    public void deltaStringIsTheSameAtOneAndAtFiveMinutes() {
        store(5);
        final String fiveMinute = BgGraphBuilder.unitizedDeltaString(true, true, false, true);
        final String fiveMinuteUnitized = Unitized.unitizedDeltaString(true, true, false, true);
        new Delete().from(BgReading.class).execute();
        store(1);

        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo(fiveMinute);
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo(fiveMinuteUnitized);
        // 150 at the newest, 5 minutes back 150 - 7.5 + 0.5 = 143: a delta of 7 per 5 minutes
        assertThat(fiveMinute).isEqualTo("+7 mg/dl");
    }

    @Test
    public void deltaStringIsNotAFiveFoldedMinuteStepForOneMinuteData() {
        store(1);

        // the last two readings are 1 minute apart and differ by 1.48, which scaled to 5 minutes would show +7.4
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("+7 mg/dl");
    }

    @Test
    public void displayGlucoseDeltaIsTheSameAtOneAndAtFiveMinutes() {
        store(5);
        final BestGlucose.DisplayGlucose fiveMinute = BestGlucose.getDisplayGlucose();
        new Delete().from(BgReading.class).execute();
        store(1);
        final BestGlucose.DisplayGlucose oneMinute = BestGlucose.getDisplayGlucose();

        assertThat(oneMinute.unitized_delta).isEqualTo(fiveMinute.unitized_delta);
        assertThat(oneMinute.slope).isWithin(1e-12).of(fiveMinute.slope);
        assertThat(oneMinute.delta_arrow).isEqualTo(fiveMinute.delta_arrow);
    }

    @Test
    public void findSlopeMeasuresAgainstTheReadingFiveMinutesBack() {
        store(1);
        final BgReading newest = BgReading.last(false);

        newest.find_slope();

        assertThat(newest.calculated_value_slope).isWithin(1e-12).of((CURVE.applyAsDouble(0) - CURVE.applyAsDouble(5)) / (5 * MINUTE));
    }

    @Test
    public void findSlopeIsAsBeforeForFiveMinuteData() {
        store(5);
        final BgReading newest = BgReading.last(false);

        newest.find_slope();

        assertThat(newest.calculated_value_slope).isWithin(1e-12).of((CURVE.applyAsDouble(0) - CURVE.applyAsDouble(5)) / (5 * MINUTE));
    }

    @Test
    public void aSingleReadingHasNoSlope() {
        final BgReading only = reading(NEWEST, 150);
        only.sensor = sensor;
        only.sensor_uuid = sensor.uuid;
        only.save();

        assertThat(BgReading.currentSlope(false)).isEqualTo(0d);
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
    }

    @Test
    public void onlyReadingsLessThanAStepApartHaveNoSlopeEither() {
        for (int i = 0; i < 4; i++) {
            final BgReading reading = reading(NEWEST - i * MINUTE, 150 - i);
            reading.sensor = sensor;
            reading.sensor_uuid = sensor.uuid;
            reading.save();
        }

        assertThat(BgReading.latestForSlope(false)).hasSize(1);
        assertThat(BgReading.currentSlope(false)).isEqualTo(0d);
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
    }
}
