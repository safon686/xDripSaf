package com.eveningoutpost.dexdrip;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.utils.DexCollectionType;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

/**
 * Characterization tests for {@link BestGlucose}, locking in the behaviour that flows through
 * its {@code PreferenceManager.getDefaultSharedPreferences()} usage before/after the
 * android.preference → androidx.preference import swap, and the delta and slope it shows, which
 * are in steps of 5 minutes whether readings come every 5 minutes or every minute.
 *
 * @author Asbjørn Aarrestad
 */
public class BestGlucoseTest extends RobolectricTestWithConfig {

    private Sensor sensor;
    private long newest; // timestamp of the newest reading of a fixture

    // --- Setup ---

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        // a source without raw value limits, so the raw values of the fixtures pass the sanity check
        DexCollectionType.setDexCollectionType(DexCollectionType.NSFollow);
        BgReading.deleteALL();
        Sensor.deleteAll();
        ActiveAndroid.clearCache();
        sensor = Sensor.create(JoH.tsl() - Constants.DAY_IN_MS);
        newest = JoH.tsl() - 20_000;
    }

    @After
    public void tearDown() {
        Pref.removeItem(DexCollectionType.DEX_COLLECTION_METHOD);
    }

    // --- getDisplayGlucose ---

    /** Characterization: with no readings in the database, getDisplayGlucose returns null. */
    @Test
    public void getDisplayGlucose_returnsNullWhenNoReadings() {
        // :: Act
        final BestGlucose.DisplayGlucose displayGlucose = BestGlucose.getDisplayGlucose();

        // :: Verify
        assertThat(displayGlucose).isNull();
    }

    /** One reading has no previous point, so no delta is shown. */
    @Test
    public void getDisplayGlucose_oneReading_showsNoDelta() {
        // :: Setup
        saveAges(minutesAgo -> 120, 0);

        // :: Act
        final BestGlucose.DisplayGlucose displayGlucose = BestGlucose.getDisplayGlucose();

        // :: Verify
        assertThat(displayGlucose.unitized_delta).isEqualTo("???");
    }

    /** For 5-minute data the delta is measured to the reading before, whatever its timing. */
    @Test
    public void getDisplayGlucose_fiveMinuteData_measuresToTheReadingBefore() {
        for (final int[] ages : new int[][]{
                {0, 300, 600, 900},
                {0, 290, 600, 910},   // 4:50 to 5:10 apart
                {0, 295, 590, 885},   // 4:55 apart
                {0, 250, 500, 750},   // 4:10 apart
                {0, 600, 900, 1200},  // a reading missed before the newest
        }) {
            // :: Setup
            clearReadings();
            saveAges(minutesAgo -> 150 + 3 * minutesAgo, ages);
            final List<BgReading> latestTwo = BgReading.latest(2);
            final BgReading latest = latestTwo.get(0);
            final BgReading before = latestTwo.get(1);

            // :: Act
            final BestGlucose.DisplayGlucose displayGlucose = BestGlucose.getDisplayGlucose();

            // :: Verify
            final String timing = Arrays.toString(ages);
            assertWithMessage(timing).that(displayGlucose.delta_mgdl)
                    .isEqualTo(latest.calculated_value - before.calculated_value);
            assertWithMessage(timing).that(displayGlucose.slope)
                    .isEqualTo((before.calculated_value - latest.calculated_value) / (before.timestamp - latest.timestamp));
        }
    }

    /** The same curve sampled every minute shows the delta, slope and arrow it shows sampled every 5 minutes. */
    @Test
    public void getDisplayGlucose_oneMinuteAndFiveMinuteData_showTheSameDelta() {
        for (final DoubleUnaryOperator curve : new DoubleUnaryOperator[]{
                minutesAgo -> 150 + 3 * minutesAgo,                       // falling
                minutesAgo -> 150 - 0.7 * minutesAgo,                     // rising
                minutesAgo -> 120 + 3 * Math.max(0, minutesAgo - 3),      // flat for the last 3 minutes
        }) {
            // :: Act
            clearReadings();
            saveAges(curve, every(300, 1500));
            final BestGlucose.DisplayGlucose fiveMinute = BestGlucose.getDisplayGlucose();
            clearReadings();
            saveAges(curve, every(60, 1500));
            final BestGlucose.DisplayGlucose oneMinute = BestGlucose.getDisplayGlucose();

            // :: Verify
            assertThat(oneMinute.delta_mgdl).isWithin(1e-9).of(fiveMinute.delta_mgdl);
            assertThat(oneMinute.slope).isWithin(1e-12).of(fiveMinute.slope);
            assertThat(oneMinute.delta_name).isEqualTo(fiveMinute.delta_name);
            assertThat(oneMinute.delta_arrow).isEqualTo(fiveMinute.delta_arrow);
            assertThat(oneMinute.unitized_delta).isEqualTo(fiveMinute.unitized_delta);
            assertThat(oneMinute.unitized_delta_no_units).isEqualTo(fiveMinute.unitized_delta_no_units);
        }
    }

    /** One mg/dL of movement in the last minute shows as +1 per 5 minutes, not as +5. */
    @Test
    public void getDisplayGlucose_oneStepInOneMinuteData_isNotScaledUp() {
        // :: Setup
        saveAges(minutesAgo -> minutesAgo == 0 ? 101 : 100, every(60, 600));

        // :: Act
        final BestGlucose.DisplayGlucose displayGlucose = BestGlucose.getDisplayGlucose();

        // :: Verify
        assertThat(displayGlucose.delta_mgdl).isWithin(1e-9).of(1.0);
        assertThat(displayGlucose.unitized_delta_no_units).isEqualTo("+1");
    }

    // --- Fixtures ---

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
