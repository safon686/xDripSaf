package com.eveningoutpost.dexdrip.utilitymodels;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

/**
 * Tests for the delta text of {@link Unitized#unitizedDeltaString} and its twin
 * {@link BgGraphBuilder#unitizedDeltaString(boolean, boolean, boolean, boolean)}: the delta is per
 * 5 minutes whether readings come every 5 minutes or every minute, and is "???" while there is no
 * reading a step older to measure against.
 */
public class UnitizedDeltaStringTest extends RobolectricTestWithConfig {

    /** Ages in seconds of the readings of 5-minute data that is not on a perfect grid, newest first. */
    private static final int[][] FIVE_MINUTE_TIMINGS = {
            {0, 300, 600, 900},
            {0, 290, 600, 910},   // 4:50 to 5:10 apart
            {0, 295, 590, 885},   // 4:55 apart
            {0, 250, 500, 750},   // 4:10 apart
            {0, 600, 900, 1200},  // a reading missed before the newest
    };

    private Sensor sensor;
    private long newest; // timestamp of the newest reading of a fixture

    // ===== Setup =================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        clearReadings();
        Sensor.deleteAll();
        sensor = Sensor.create(JoH.tsl() - Constants.DAY_IN_MS);
        newest = JoH.tsl() - 20_000;
    }

    // ===== 5-minute data =========================================================================

    /** For 5-minute data the delta is the one between the two newest readings, whatever their timing. */
    @Test
    public void unitizedDeltaString_fiveMinuteData_isTheDeltaOfTheTwoNewestReadings() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            saveAges(minutesAgo -> 150 + 3 * minutesAgo, ages);
            final List<BgReading> latestTwo = BgReading.latest(2);
            final double perFiveMinutes = BgReading.calculateSlope(latestTwo.get(0), latestTwo.get(1)) * 5 * 60 * 1000;
            final String expected = Unitized.unitizedDeltaStringRaw(true, true, perFiveMinutes, true);

            // :: Verify
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo(expected);
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo(expected);
        }
    }

    /** Two readings more than 20 minutes apart show no delta. */
    @Test
    public void unitizedDeltaString_readingsMoreThan20MinutesApart_isUnknown() {
        // :: Setup
        saveAges(minutesAgo -> 150 + 3 * minutesAgo, 0, 21 * 60);

        // :: Verify
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
    }

    // ===== 1-minute data =========================================================================

    /** The same curve sampled every minute shows the delta it shows sampled every 5 minutes. */
    @Test
    public void unitizedDeltaString_oneMinuteAndFiveMinuteData_showTheSameDelta() {
        for (final DoubleUnaryOperator curve : new DoubleUnaryOperator[]{
                minutesAgo -> 150 + 3 * minutesAgo,                       // falling
                minutesAgo -> 150 - 0.7 * minutesAgo,                     // rising
                minutesAgo -> 120 + 3 * Math.max(0, minutesAgo - 3),      // flat for the last 3 minutes
        }) {
            // :: Act
            clearReadings();
            saveAges(curve, every(300, 1500));
            final String fiveMinute = Unitized.unitizedDeltaString(true, true, false, true);
            final String fiveMinuteTwin = BgGraphBuilder.unitizedDeltaString(true, true, false, true);
            clearReadings();
            saveAges(curve, every(60, 1500));
            final String oneMinute = Unitized.unitizedDeltaString(true, true, false, true);
            final String oneMinuteTwin = BgGraphBuilder.unitizedDeltaString(true, true, false, true);

            // :: Verify
            assertThat(fiveMinute).isNotEqualTo("???");
            assertThat(oneMinute).isEqualTo(fiveMinute);
            assertThat(fiveMinuteTwin).isEqualTo(fiveMinute);
            assertThat(oneMinuteTwin).isEqualTo(fiveMinute);
        }
    }

    /** One mg/dL of movement in the last minute shows as +1 per 5 minutes, not +5. */
    @Test
    public void unitizedDeltaString_oneStepInOneMinuteData_isNotScaledUp() {
        // :: Setup
        saveAges(minutesAgo -> minutesAgo == 0 ? 101 : 100, every(60, 600));

        // :: Verify
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo("+1 mg/dl");
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("+1 mg/dl");
    }

    /** Until a reading a step older exists there is nothing to measure against, as with a single reading. */
    @Test
    public void unitizedDeltaString_withoutAReadingAStepOlder_isUnknown() {
        // :: Setup: one reading, then readings up to 4 minutes old
        saveAges(minutesAgo -> 150 + 3 * minutesAgo, 0);
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo("???");

        clearReadings();
        saveAges(minutesAgo -> 150 + 3 * minutesAgo, 0, 60, 120, 180, 240);

        // :: Verify
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
    }

    /** After a gap of more than 20 minutes the delta is unknown until a reading a step older exists after it. */
    @Test
    public void unitizedDeltaString_oneMinuteDataAfterAGap_isUnknown() {
        // :: Setup: two readings a minute apart, the one before them 25 minutes old
        saveAges(minutesAgo -> 150 + 3 * minutesAgo, 0, 60, 25 * 60);

        // :: Verify
        assertThat(Unitized.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
        assertThat(BgGraphBuilder.unitizedDeltaString(true, true, false, true)).isEqualTo("???");
    }

    // ===== Fixtures ==============================================================================

    /** Ages in seconds: 0, step, 2 * step, ... up to and including span. */
    private static int[] every(final int stepSeconds, final int spanSeconds) {
        final int[] ages = new int[spanSeconds / stepSeconds + 1];
        for (int i = 0; i < ages.length; i++) ages[i] = i * stepSeconds;
        return ages;
    }

    /** Saves a reading of the current sensor for each age, in seconds before the newest reading. */
    private void saveAges(final DoubleUnaryOperator curve, final int... agesSeconds) {
        for (final int age : agesSeconds) {
            final double value = curve.applyAsDouble(age / 60d);
            final BgReading reading = new BgReading();
            reading.sensor = sensor;
            reading.sensor_uuid = sensor.uuid;
            reading.timestamp = newest - age * 1000L;
            reading.uuid = UUID.randomUUID().toString();
            reading.calculated_value = value;
            reading.filtered_calculated_value = value;
            reading.raw_data = value;
            reading.filtered_data = value;
            reading.age_adjusted_raw_value = value;
            reading.save();
        }
    }

    /** Deletes the readings and what ActiveAndroid keeps of them: it hands out a cached row for an id the database reuses. */
    private static void clearReadings() {
        BgReading.deleteALL();
        ActiveAndroid.clearCache();
    }
}
