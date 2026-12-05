package com.eveningoutpost.dexdrip.models;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.utils.DexCollectionType;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;

/**
 * Tests for the parts of {@link BgReading} that count in steps of 5 minutes: the alert windows and the
 * previous point of a delta and slope, and for the proximity margin that follows the sample period.
 * <p>
 * Every fixture is one glucose curve, a function of the minutes before the newest reading, sampled
 * either every 5 minutes or every minute. The two samplings must give the same decision and the same
 * slope, and 5-minute data must give what it gave before the windows were made time-based: the same
 * readings as {@code latest(n)}.
 */
public class BgReadingOneMinuteTest extends RobolectricTestWithConfig {

    private static final String NS_FOLLOW_PERIOD = "nsfollow_sample_period_in_minutes";
    private static final long MS_PER_5_MIN = 5 * Constants.MINUTE_IN_MS;

    /** Ages in seconds of the readings of 5-minute data that is not on a perfect grid, newest first. */
    private static final int[][] FIVE_MINUTE_TIMINGS = {
            {0, 300, 600, 900, 1200, 1500},      // on the grid
            {0, 290, 600, 910, 1190, 1500},      // 4:50 to 5:10 apart
            {0, 295, 590, 885, 1180, 1475},      // 4:55 apart
            {0, 250, 500, 750, 1000, 1250},      // 4:10 apart, the closest the 5-minute dedup lets through
            {0, 300, 900, 1200, 1500, 1800},     // one reading missed in the middle
            {0, 600, 900, 1200, 1500, 1800},     // the newest one follows a missed reading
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

    @After
    public void tearDown() {
        Pref.removeItem(DexCollectionType.DEX_COLLECTION_METHOD);
        Pref.removeItem(NS_FOLLOW_PERIOD);
    }

    // ===== Proximity margin ======================================================================

    /** The margin is four fifths of the sample period as it is at the time of the call. */
    @Test
    public void readingProximityMarginMs_followsTheSamplePeriodWithoutRestart() {
        // :: Setup
        DexCollectionType.setDexCollectionType(DexCollectionType.NSFollow);
        save(newest, 100);

        // :: Act and Verify
        Pref.setString(NS_FOLLOW_PERIOD, "5");
        assertThat(BgReading.readingProximityMarginMs()).isEqualTo(240_000L);
        assertThat(BgReading.readingNearTimeStamp(newest + 100_000)).isNotNull();

        Pref.setString(NS_FOLLOW_PERIOD, "1");
        assertThat(BgReading.readingProximityMarginMs()).isEqualTo(48_000L);
        assertThat(BgReading.readingNearTimeStamp(newest + 100_000)).isNull();
        assertThat(BgReading.readingNearTimeStamp(newest + 40_000)).isNotNull();
    }

    // ===== Alert window: readings ================================================================

    /** For 5-minute data, whatever its timing, the window holds the readings latest(n) gives. */
    @Test
    public void getXRecentPoints_fiveMinuteData_isTheSameAsLatest() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            for (final int count : new int[]{3, 4}) {
                // :: Setup
                clearReadings();
                saveAges(falling(3), ages);

                // :: Act
                final List<BgReading> window = BgReading.getXRecentPoints(count);

                // :: Verify
                assertWithMessage("timing " + Arrays.toString(ages) + ", count " + count)
                        .that(uuids(window)).isEqualTo(uuids(BgReading.latest(count)));
            }
        }
    }

    /** 1-minute data gives the readings 5 minutes apart, the ones 5-minute data of the same curve holds. */
    @Test
    public void getXRecentPoints_oneMinuteData_takesReadingsFiveMinutesApart() {
        // :: Setup
        saveAges(falling(3), every(60, 1500));

        // :: Act
        final List<BgReading> window = BgReading.getXRecentPoints(4);

        // :: Verify
        assertThat(window).hasSize(4);
        for (int i = 0; i < 4; i++) {
            assertThat(window.get(i).timestamp).isEqualTo(newest - i * MS_PER_5_MIN);
        }
    }

    /** A reading that follows a gap is paired with the newest reading before the gap, as in 5-minute data. */
    @Test
    public void getXRecentPoints_oneMinuteDataWithGap_matchesFiveMinuteDataWithGap() {
        // :: Setup: readings at 0..3 minutes, none from 4 to 9, then 10 to 25 (5-minute data: 0, 10, 15, 20)
        final List<Integer> ages = new ArrayList<>();
        for (int minute = 0; minute <= 25; minute++) {
            if (minute < 4 || minute >= 10) ages.add(minute * 60);
        }

        // :: Act
        saveAges(falling(3), toArray(ages));
        final List<BgReading> window = BgReading.getXRecentPoints(4);

        // :: Verify
        assertThat(window).hasSize(4);
        assertThat(window.get(0).timestamp).isEqualTo(newest);
        assertThat(window.get(1).timestamp).isEqualTo(newest - 10 * Constants.MINUTE_IN_MS);
        assertThat(window.get(2).timestamp).isEqualTo(newest - 15 * Constants.MINUTE_IN_MS);
        assertThat(window.get(3).timestamp).isEqualTo(newest - 20 * Constants.MINUTE_IN_MS);
    }

    /** One reading, or readings spanning less than the window, give no window. */
    @Test
    public void getXRecentPoints_tooFewReadings_isNull() {
        // :: Setup
        saveAges(falling(3), 0);

        // :: Verify
        assertThat(BgReading.getXRecentPoints(3)).isNull();

        // :: Setup: 11 minutes of 1-minute data hold three readings 5 minutes apart, not four
        clearReadings();
        saveAges(falling(3), every(60, 600));

        // :: Verify
        assertThat(BgReading.getXRecentPoints(3)).hasSize(3);
        assertThat(BgReading.getXRecentPoints(4)).isNull();
    }

    /** Readings closer than a step count once, so a duplicate does not fill a place in the window. */
    @Test
    public void getXRecentPoints_readingsCloserThanAStep_countOnce() {
        // :: Setup
        saveAges(falling(3), 0, 120, 300, 600, 900);

        // :: Act
        final List<BgReading> window = BgReading.getXRecentPoints(4);

        // :: Verify
        assertThat(window).hasSize(4);
        assertThat(window.get(0).timestamp).isEqualTo(newest);
        assertThat(window.get(1).timestamp).isEqualTo(newest - 300_000);
        assertThat(window.get(3).timestamp).isEqualTo(newest - 900_000);
    }

    /** Old readings are no window: the oldest must be within the last (n * 5 + 6) minutes. */
    @Test
    public void getXRecentPoints_staleReadings_isNull() {
        // :: Setup
        newest = JoH.tsl() - 30 * Constants.MINUTE_IN_MS;
        saveAges(falling(3), every(60, 1500));

        // :: Verify
        assertThat(BgReading.getXRecentPoints(4)).isNull();
    }

    // ===== Alert window: decisions ===============================================================

    /** Fall and rise alerts: the decision is the expected one and does not depend on the sampling. */
    @Test
    public void checkForDropRiseAllert_oneMinuteAndFiveMinuteData_decideTheSame() {
        // :: Verify
        // falling 3 mg/dL per minute: fast enough in total and in the last step
        assertDropRiseDecision(falling(3), 2f, true, true);
        assertDropRiseDecision(falling(3), 2f, false, false);
        // falling 1 mg/dL per minute: too slow
        assertDropRiseDecision(falling(1), 2f, true, false);
        // fast fall that stopped in the last 5 minutes: no alert, the last step is too slow
        assertDropRiseDecision(fellAndStopped(), 2f, true, false);
        // rising 3 mg/dL per minute
        assertDropRiseDecision(rising(3), 2f, false, true);
        assertDropRiseDecision(rising(3), 2f, true, false);
        // fall that stopped 3 minutes ago: an alert over 15 minutes, though the last 3 minutes are flat
        assertDropRiseDecision(minutesAgo -> 120 + 3 * Math.max(0, minutesAgo - 3), 2f, true, true);
        // a dip of 30 mg/dL in the last 3 minutes after a flat stretch: too slow over 15 minutes for 4 mg/dL per minute
        assertDropRiseDecision(minutesAgo -> minutesAgo < 3 ? 150 + 10 * minutesAgo : 180, 4f, true, false);
    }

    /** The alert to end when the glucose moves 4 mg/dL in a step, which 5-minute data shows at 0.9 per minute. */
    @Test
    public void trendingToAlertEnd_oneMinuteAndFiveMinuteData_decideTheSame() {
        // :: Verify
        // low alert, rising: 4.5 mg/dL in a step is above 4, and 3.6 in 4 minutes would not be
        assertTrendingToEnd(rising(0.9), false, true);
        assertTrendingToEnd(rising(0.5), false, false);
        // high alert, falling: more than 1 in a step, or more than 2 in two steps
        assertTrendingToEnd(falling(0.3), true, true);
        assertTrendingToEnd(falling(0.1), true, false);
    }

    /** With 5-minute data the decision is made on the same readings as before, so it is the old decision. */
    @Test
    public void checkForDropRiseAllert_fiveMinuteDataWithJitter_decidesAsOnTheGrid() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            saveAges(falling(3), ages);

            // :: Verify
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(BgReading.checkForDropRiseAllert(2f, true)).isTrue();
        }
    }

    // ===== Delta and slope: the pair =============================================================

    /** For 5-minute data, whatever its timing, the pair is the two newest readings, as latest(2) gives. */
    @Test
    public void latestForSlope_fiveMinuteData_isTheSameAsLatestTwo() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            saveAges(falling(3), ages);

            // :: Verify
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(uuids(BgReading.latestForSlope())).isEqualTo(uuids(BgReading.latest(2)));
        }
    }

    /** With 1-minute data the second reading is the one 5 minutes back. */
    @Test
    public void latestForSlope_oneMinuteData_takesTheReadingFiveMinutesBack() {
        // :: Setup
        saveAges(falling(3), every(60, 1500));

        // :: Act
        final List<BgReading> pair = BgReading.latestForSlope();

        // :: Verify
        assertThat(pair).hasSize(2);
        assertThat(pair.get(0).timestamp).isEqualTo(newest);
        assertThat(pair.get(1).timestamp).isEqualTo(newest - MS_PER_5_MIN);
    }

    /** A reading missing from 1-minute data moves the second reading back to the one before the gap. */
    @Test
    public void latestForSlope_oneMinuteDataWithGap_takesTheReadingBeforeTheGap() {
        // :: Setup: no readings from 2 to 7 minutes back
        final List<Integer> ages = new ArrayList<>();
        for (int minute = 0; minute <= 12; minute++) {
            if (minute < 2 || minute > 7) ages.add(minute * 60);
        }
        saveAges(falling(3), toArray(ages));

        // :: Act
        final List<BgReading> pair = BgReading.latestForSlope();

        // :: Verify
        assertThat(pair).hasSize(2);
        assertThat(pair.get(1).timestamp).isEqualTo(newest - 8 * Constants.MINUTE_IN_MS);
    }

    /** No reading, one reading, and readings less than a step old each give the shape latest(2) gives. */
    @Test
    public void latestForSlope_withoutAnOlderReading_hasNoSecondReading() {
        // :: Verify: no reading
        assertThat(BgReading.latestForSlope()).isEmpty();

        // :: Verify: one reading
        saveAges(falling(3), 0);
        assertThat(BgReading.latestForSlope()).hasSize(1);

        // :: Verify: readings 1 to 4 minutes old only
        clearReadings();
        saveAges(falling(3), 0, 60, 120, 180, 240);
        assertThat(BgReading.latestForSlope()).hasSize(1);
        assertThat(BgReading.latestForSlope().get(0).timestamp).isEqualTo(newest);
    }

    /** Without a sensor, and not following, there are no readings: null, as latest(2) gives. */
    @Test
    public void latestForSlope_withoutSensor_isNull() {
        // :: Setup
        Sensor.deleteAll();

        // :: Verify
        assertThat(BgReading.latestForSlope(false)).isNull();
    }

    /** The step is 250 seconds: a reading that old is the second one, a millisecond younger is not. */
    @Test
    public void slopePair_atTheStepBoundary() {
        // :: Setup
        final BgReading latest = reading(newest);
        final BgReading younger = reading(newest - 249_999);
        final BgReading exact = reading(newest - 250_000);
        final BgReading older = reading(newest - 550_000);

        // :: Verify
        assertThat(BgReading.slopePair(Arrays.asList(latest, younger, exact, older))).containsExactly(latest, exact).inOrder();
        assertThat(BgReading.slopePair(Arrays.asList(latest, younger, older))).containsExactly(latest, older).inOrder();
        assertThat(BgReading.slopePair(Arrays.asList(latest, younger))).containsExactly(latest);
        assertThat(BgReading.slopePair(Arrays.asList(latest))).containsExactly(latest);
        assertThat(BgReading.slopePair(Collections.emptyList())).isEmpty();
        assertThat(BgReading.slopePair(null)).isNull();
    }

    // ===== Delta and slope: values ===============================================================

    /** The slope of 1-minute data equals the slope of the same curve sampled every 5 minutes. */
    @Test
    public void currentSlope_oneMinuteAndFiveMinuteData_agree() {
        // the last curve is flat for 3 minutes after a fall, which the last two 1-minute readings do not show
        final DoubleUnaryOperator flatSince3Minutes = minutesAgo -> 120 + 3 * Math.max(0, minutesAgo - 3);
        for (final DoubleUnaryOperator curve : new DoubleUnaryOperator[]{falling(3), rising(0.7), fellAndStopped(), flatSince3Minutes}) {
            // :: Act
            clearReadings();
            saveAges(curve, every(300, 1500));
            final double fiveMinuteSlope = BgReading.currentSlope();
            clearReadings();
            saveAges(curve, every(60, 1500));
            final double oneMinuteSlope = BgReading.currentSlope();

            // :: Verify
            assertThat(oneMinuteSlope).isWithin(1e-12).of(fiveMinuteSlope);
        }
    }

    /** For 5-minute data the slope is the one of the two newest readings, whatever the jitter. */
    @Test
    public void currentSlope_fiveMinuteData_isTheSlopeOfTheTwoNewestReadings() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            saveAges(falling(3), ages);
            final List<BgReading> latestTwo = BgReading.latest(2);

            // :: Verify
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(BgReading.currentSlope())
                    .isEqualTo(BgReading.calculateSlope(latestTwo.get(0), latestTwo.get(1)));
        }
    }

    /** A 1 mg/dL step between two minutes is 1 mg/dL per 5 minutes, not the 5 the last two readings give. */
    @Test
    public void currentSlope_oneStepInOneMinuteData_isNotScaledUp() {
        // :: Setup
        final List<BgReading> readings = saveAges(ago -> ago == 0 ? 101 : 100, every(60, 600));
        final List<BgReading> latestTwo = BgReading.latest(2);

        // :: Act
        final double perFiveMinutes = BgReading.currentSlope() * MS_PER_5_MIN;
        final double ofTheLastTwo = BgReading.calculateSlope(latestTwo.get(0), latestTwo.get(1)) * MS_PER_5_MIN;

        // :: Verify
        assertThat(readings).hasSize(11);
        assertThat(perFiveMinutes).isWithin(1e-9).of(1.0);
        assertThat(ofTheLastTwo).isWithin(1e-9).of(5.0);
    }

    /** The arrow shown before calibration is the same for the same curve sampled every minute or every 5 minutes. */
    @Test
    public void getSlopeArrowSymbolBeforeCalibration_oneMinuteAndFiveMinuteData_showTheSameArrow() {
        // the last curve is flat for 3 minutes after a fall, which the last two 1-minute readings do not show
        final DoubleUnaryOperator flatSince3Minutes = minutesAgo -> 120 + 3 * Math.max(0, minutesAgo - 3);
        for (final DoubleUnaryOperator curve : new DoubleUnaryOperator[]{falling(3), rising(0.7), flatSince3Minutes}) {
            // :: Setup
            final String expected = BgReading.slopeToArrowSymbol((curve.applyAsDouble(0) - curve.applyAsDouble(5)) / 5);
            clearReadings();
            saveAges(curve, every(300, 1500));

            // :: Act
            final String fiveMinute = BgReading.getSlopeArrowSymbolBeforeCalibration();
            clearReadings();
            saveAges(curve, every(60, 1500));
            final String oneMinute = BgReading.getSlopeArrowSymbolBeforeCalibration();

            // :: Verify
            assertThat(fiveMinute).isEqualTo(expected);
            assertThat(oneMinute).isEqualTo(expected);
        }
    }

    /** For 5-minute data the arrow is worked out from the two newest readings, whatever their timing. */
    @Test
    public void getSlopeArrowSymbolBeforeCalibration_fiveMinuteData_usesTheTwoNewestReadings() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            saveAges(falling(3), ages);
            final List<BgReading> latestTwo = BgReading.latestUnCalculated(2);
            final double minutes = (latestTwo.get(0).timestamp - latestTwo.get(1).timestamp) / 60000d;
            final double delta = latestTwo.get(0).raw_data - latestTwo.get(1).raw_data;

            // :: Verify
            assertWithMessage("timing " + Arrays.toString(ages))
                    .that(BgReading.getSlopeArrowSymbolBeforeCalibration())
                    .isEqualTo(BgReading.slopeToArrowSymbol(delta / minutes));
        }
    }

    /** One reading has no slope. */
    @Test
    public void currentSlope_oneReading_isZero() {
        // :: Setup
        saveAges(falling(3), 0);

        // :: Verify
        assertThat(BgReading.currentSlope()).isEqualTo(0d);
    }

    /** The slope stored with each reading: none until a reading a step older exists, then the same as 5-minute data. */
    @Test
    public void findSlope_oneMinuteData_waitsForAReadingAStepOlder() {
        // :: Setup
        final DoubleUnaryOperator curve = falling(3);
        final List<BgReading> fiveMinute = saveAgesFindingSlope(curve, every(300, 1500));
        clearReadings();
        final List<BgReading> oneMinute = saveAgesFindingSlope(curve, every(60, 1500));

        // :: Verify
        // the first reading has no second reading, nor have the next four of 1-minute data
        for (int i = 0; i < 5; i++) {
            assertWithMessage("reading " + i).that(oneMinute.get(i).calculated_value_slope).isEqualTo(0d);
        }
        assertThat(fiveMinute.get(0).calculated_value_slope).isEqualTo(0d);
        // from then on every fifth reading of 1-minute data has the slope of 5-minute data
        for (int i = 1; i < fiveMinute.size(); i++) {
            assertWithMessage("reading " + i)
                    .that(oneMinute.get(i * 5).calculated_value_slope)
                    .isWithin(1e-12).of(fiveMinute.get(i).calculated_value_slope);
        }
        assertThat(oneMinute.get(oneMinute.size() - 1).calculated_value_slope).isLessThan(0d);
    }

    /** The stored slope of 5-minute data is, as before, the one between the reading and the one before it. */
    @Test
    public void findSlope_fiveMinuteData_isTheSlopeToThePreviousReading() {
        for (final int[] ages : FIVE_MINUTE_TIMINGS) {
            // :: Setup
            clearReadings();
            final List<BgReading> readings = saveAgesFindingSlope(falling(3), ages);

            // :: Verify
            assertThat(readings.get(0).calculated_value_slope).isEqualTo(0d);
            for (int i = 1; i < readings.size(); i++) {
                assertWithMessage("timing " + Arrays.toString(ages) + ", reading " + i)
                        .that(readings.get(i).calculated_value_slope)
                        .isEqualTo(BgReading.calculateSlope(readings.get(i), readings.get(i - 1)));
            }
        }
    }

    // ===== Fixtures ==============================================================================

    /** The value that falls by the rate (mg/dL per minute) up to the newest reading, which is 150. */
    private static DoubleUnaryOperator falling(final double rate) {
        return minutesAgo -> 150 + rate * minutesAgo;
    }

    /** The value that rises by the rate (mg/dL per minute) up to the newest reading, which is 150. */
    private static DoubleUnaryOperator rising(final double rate) {
        return minutesAgo -> 150 - rate * minutesAgo;
    }

    /** A fall of 3 mg/dL per minute that ends 5 minutes before the newest reading and stays at 120. */
    private static DoubleUnaryOperator fellAndStopped() {
        return minutesAgo -> minutesAgo >= 5 ? 120 + 3 * (minutesAgo - 5) : 120;
    }

    /** Ages in seconds: 0, step, 2 * step, ... up to and including span. */
    private static int[] every(final int stepSeconds, final int spanSeconds) {
        final int[] ages = new int[spanSeconds / stepSeconds + 1];
        for (int i = 0; i < ages.length; i++) ages[i] = i * stepSeconds;
        return ages;
    }

    private static int[] toArray(final List<Integer> list) {
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Saves a reading for each age (seconds before the newest reading) and returns them oldest first. */
    private List<BgReading> saveAges(final DoubleUnaryOperator curve, final int... agesSeconds) {
        return saveAges(curve, false, agesSeconds);
    }

    /** As saveAges, and gives each reading its slope the moment it is saved, as an insert does. */
    private List<BgReading> saveAgesFindingSlope(final DoubleUnaryOperator curve, final int... agesSeconds) {
        return saveAges(curve, true, agesSeconds);
    }

    private List<BgReading> saveAges(final DoubleUnaryOperator curve, final boolean findSlope, final int... agesSeconds) {
        final int[] oldestFirst = Arrays.stream(agesSeconds).boxed()
                .sorted(Collections.reverseOrder()).mapToInt(Integer::intValue).toArray();
        final List<BgReading> saved = new ArrayList<>();
        for (final int age : oldestFirst) {
            final BgReading reading = save(newest - age * 1000L, curve.applyAsDouble(age / 60d));
            if (findSlope) reading.find_slope();
            saved.add(reading);
        }
        return saved;
    }

    /** Deletes the readings and what ActiveAndroid keeps of them: it hands out a cached row for an id the database reuses. */
    private static void clearReadings() {
        BgReading.deleteALL();
        ActiveAndroid.clearCache();
    }

    /** Saves a reading of the current sensor. The value is the raw value too, as neither may be 0. */
    private BgReading save(final long timestamp, final double value) {
        final BgReading reading = reading(timestamp);
        reading.calculated_value = value;
        reading.filtered_calculated_value = value;
        reading.raw_data = value;
        reading.filtered_data = value;
        reading.age_adjusted_raw_value = value;
        reading.save();
        return reading;
    }

    /** A reading that is not saved. */
    private BgReading reading(final long timestamp) {
        final BgReading reading = new BgReading();
        reading.sensor = sensor;
        reading.sensor_uuid = sensor.uuid;
        reading.timestamp = timestamp;
        reading.uuid = UUID.randomUUID().toString();
        return reading;
    }

    private static List<String> uuids(final List<BgReading> readings) {
        if (readings == null) return null;
        final List<String> uuids = new ArrayList<>();
        for (final BgReading reading : readings) uuids.add(reading.uuid);
        return uuids;
    }

    // ===== Decisions =============================================================================

    /** Checks the decision on the curve sampled every 5 minutes and every minute against the expected one. */
    private void assertDropRiseDecision(final DoubleUnaryOperator curve, final float maxSpeed, final boolean drop, final boolean expected) {
        clearReadings();
        saveAges(curve, every(300, 1500));
        assertWithMessage("5-minute data").that(BgReading.checkForDropRiseAllert(maxSpeed, drop)).isEqualTo(expected);

        clearReadings();
        saveAges(curve, every(60, 1500));
        assertWithMessage("1-minute data").that(BgReading.checkForDropRiseAllert(maxSpeed, drop)).isEqualTo(expected);
    }

    private void assertTrendingToEnd(final DoubleUnaryOperator curve, final boolean above, final boolean expected) {
        clearReadings();
        saveAges(curve, every(300, 1500));
        assertWithMessage("5-minute data").that(BgReading.trendingToAlertEnd(xdrip.getAppContext(), above)).isEqualTo(expected);

        clearReadings();
        saveAges(curve, every(60, 1500));
        assertWithMessage("1-minute data").that(BgReading.trendingToAlertEnd(xdrip.getAppContext(), above)).isEqualTo(expected);
    }
}
