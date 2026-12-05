package com.eveningoutpost.dexdrip.utils;

import static com.eveningoutpost.dexdrip.utilitymodels.Constants.MMOLL_TO_MGDL;
import static com.eveningoutpost.dexdrip.utils.LibreSamplePeriodDetector.FIVE_MINUTES_MS;
import static com.eveningoutpost.dexdrip.utils.LibreSamplePeriodDetector.ONE_MINUTE_MS;
import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;

/**
 * Tests for {@link LibreSamplePeriodDetector}: which sources it takes for one-minute and which for five-minute data,
 * that it holds the period when it cannot tell, whatever the clock, the gaps and the late readings do, and that a new
 * sensor puts it back to five minutes.
 * <p>
 * A reading is fed as the source would send it: its own time moves on by the spacing and it reaches the phone a few
 * seconds later. The helpers return the number of the reading that changed the period, counting from 1, or 0.
 */
public class LibreSamplePeriodDetectorTest {

    private static final String SERIAL = "0M0000TEST";
    private static final long START = 1_700_000_000_000L;
    private static final long MINUTE = 60_000L;
    /** How long a live reading takes to reach the phone. */
    private static final long LATENCY = 5_000L;
    /** The latest a reading may reach the phone after its own time and still be live, and the furthest ahead of it. */
    private static final long LIVE_AGE = 120_000L;
    private static final long LIVE_AHEAD = 30_000L;
    /** The least time between two changes of the period. */
    private static final long DWELL = 10 * MINUTE;

    /** Own time of the next reading, before any jitter. */
    private long clock;
    /** How many readings were fed, for the values that depend on the position. */
    private int fed;
    private LibreSamplePeriodDetector detector;

    @Before
    public void setUp() {
        clock = START;
        fed = 0;
        detector = new LibreSamplePeriodDetector(FIVE_MINUTES_MS, 0);
    }

    // ================================================= Values ==================================================

    /** A source that gives a value of its own every reading: no two in a row are the same. */
    private static double varied(final int i) {
        return 100.0 + 0.5 * i + (i % 2) * 2.0;
    }

    /** A source whose value changes every fifth reading and repeats in between. */
    private static double stair(final int i) {
        return 100.0 + 3.0 * (i / 5);
    }

    private static double flat(final int i) {
        return 100.0;
    }

    /** A source whose value steps up every five readings from the tenth, the given number of times, and then holds. */
    private static double stepsEveryFive(final int i, final int steps) {
        final int done = i < 10 ? 0 : (i - 10) / 5 + 1;
        return 100.0 + 3.0 * Math.min(steps, done);
    }

    /** What a source that rounds to 0.1 mmol/L sends for a value in mg/dL. */
    private static double roundedToTenthMmol(final double mgdl) {
        return Math.round(mgdl / MMOLL_TO_MGDL * 10) / 10.0 * MMOLL_TO_MGDL;
    }

    /** The own time of reading i is off by up to ten seconds. */
    private static long jitter(final int i) {
        final long[] pattern = {-10_000, 10_000, 5_000, -5_000};
        return pattern[i % pattern.length];
    }

    // ================================================= Feeding =================================================

    /** Feeds readings the spacing apart; returns the number of the reading that changed the period, or 0. */
    private int feed(final int count, final long spacingMs, final IntToDoubleFunction values) {
        return feed(count, spacingMs, values, false);
    }

    private int feed(final int count, final long spacingMs, final IntToDoubleFunction values, final boolean jittered) {
        return feedAs(SERIAL, count, spacingMs, values, jittered);
    }

    /** Feeds readings of the sensor with the serial number, a minute apart, and returns the number of the reading that
     * changed the period, or 0. */
    private int feedAs(final String serial, final int count, final IntToDoubleFunction values) {
        return feedAs(serial, count, MINUTE, values, false);
    }

    private int feedAs(final String serial, final int count, final long spacingMs, final IntToDoubleFunction values,
                       final boolean jittered) {
        int changedAt = 0;
        for (int n = 1; n <= count; n++) {
            final long own = clock + (jittered ? jitter(fed) : 0);
            if (detector.onSample(serial, own, values.applyAsDouble(fed), own + LATENCY) && changedAt == 0) {
                changedAt = n;
            }
            clock += spacingMs;
            fed++;
        }
        return changedAt;
    }

    private boolean feedOne(final long spacingMs, final IntToDoubleFunction values) {
        return feed(1, spacingMs, values) == 1;
    }

    /** The number of times the period changed over the readings, which must be none or one in a steady source. */
    private int countChanges(final int count, final long spacingMs, final IntToDoubleFunction values,
                             final boolean jittered) {
        int changes = 0;
        for (int n = 0; n < count; n++) {
            final long own = clock + (jittered ? jitter(fed) : 0);
            if (detector.onSample(SERIAL, own, values.applyAsDouble(fed), own + LATENCY)) {
                changes++;
            }
            clock += spacingMs;
            fed++;
        }
        return changes;
    }

    // ================================================ Starting up ==============================================

    /** With nothing saved, the detector starts on five minutes, which is right for every source. */
    @Test
    public void newDetector_noSavedPeriod_fiveMinutes() {
        // :: Act
        final LibreSamplePeriodDetector fresh = new LibreSamplePeriodDetector(0, 0);

        // :: Verify
        assertThat(fresh.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** A saved period and the time it was decided at are taken back as they were. */
    @Test
    public void newDetector_savedOneMinute_restored() {
        // :: Act
        final LibreSamplePeriodDetector restored = new LibreSamplePeriodDetector(ONE_MINUTE_MS, START);

        // :: Verify
        assertThat(restored.periodMs()).isEqualTo(ONE_MINUTE_MS);
        assertThat(restored.decidedAtMs()).isEqualTo(START);
    }

    /** Something saved that is neither period is not taken as one: the detector starts on five minutes. */
    @Test
    public void newDetector_savedNonsense_fiveMinutes() {
        // :: Act
        final LibreSamplePeriodDetector restored = new LibreSamplePeriodDetector(123_456, START);

        // :: Verify
        assertThat(restored.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    // ============================================ Five minutes to one ===========================================

    /**
     * A source with a value of its own every minute is one-minute data. Eight spacings are needed to judge the
     * spacing and three readings in a row to confirm it, so the change comes on the eleventh reading.
     */
    @Test
    public void variedMinuteReadings_fiveToOne_onTheEleventhReading() {
        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** The time the period changed at is the time the changing reading reached the phone. */
    @Test
    public void variedMinuteReadings_changeIsTimedAtTheReceiveTime() {
        // :: Act
        feed(11, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(detector.decidedAtMs()).isEqualTo(START + 10 * MINUTE + LATENCY);
    }

    /** Ten readings are too few: nothing is decided before the eleventh. */
    @Test
    public void variedMinuteReadings_tenReadings_noChange() {
        // :: Act
        final int changedAt = feed(10, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** A clock that is a few seconds off from reading to reading does not stop the change, nor repeat it. */
    @Test
    public void variedMinuteReadings_jitteredClock_changesOnceAndHolds() {
        // :: Act
        final int changes = countChanges(120, MINUTE, LibreSamplePeriodDetectorTest::varied, true);

        // :: Verify
        assertThat(changes).isEqualTo(1);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** A source that sends every minute but repeats each value for five minutes is five-minute data. */
    @Test
    public void repeatedBlocksAtMinuteSpacing_staysFiveMinutes() {
        // :: Act
        final int changes = countChanges(360, MINUTE, LibreSamplePeriodDetectorTest::stair, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** The same repeated blocks with a clock a few seconds off stay five-minute data too. */
    @Test
    public void repeatedBlocksAtMinuteSpacing_jitteredClock_staysFiveMinutes() {
        // :: Act
        final int changes = countChanges(360, MINUTE, LibreSamplePeriodDetectorTest::stair, true);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** A source that sends every five minutes is five-minute data. */
    @Test
    public void fiveMinuteSpacing_staysFiveMinutes() {
        // :: Act
        final int changes = countChanges(72, 5 * MINUTE, LibreSamplePeriodDetectorTest::varied, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** A flat stretch gives no changes of value to judge by, so the period stays as it was. */
    @Test
    public void flatReadingsAtMinuteSpacing_fiveMinutes_stays() {
        // :: Act
        final int changes = countChanges(120, MINUTE, LibreSamplePeriodDetectorTest::flat, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** A spacing between the two limits, two minutes, is neither: the period stays as it was. */
    @Test
    public void twoMinuteSpacing_fiveMinutes_stays() {
        // :: Act
        final int changes = countChanges(60, 2 * MINUTE, LibreSamplePeriodDetectorTest::varied, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** Values that differ by no more than the tolerance are the same value, so they are not changes. */
    @Test
    public void tinyDifferences_areNotChangesOfValue() {
        // :: Act
        final int changes = countChanges(60, MINUTE, i -> 100.0 + (i % 2) * 0.04, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** Differences just over the tolerance are changes, so a source that varies by that much is one-minute data. */
    @Test
    public void smallDifferencesOverTheTolerance_areChangesOfValue() {
        // :: Act
        final int changedAt = feed(30, MINUTE, i -> 100.0 + (i % 2) * 0.06);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    // ============================================ One minute to five ============================================

    /** A source that sends every five minutes is five-minute data, even where one-minute data was decided. */
    @Test
    public void fiveMinuteSpacing_oneToFive_onTheEleventhReading() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changedAt = feed(30, 5 * MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /**
     * A source that repeats each value for five minutes is five-minute data, even at one reading a minute. The fifth
     * change of value, twenty-five readings in, is the first that can show it, and three readings confirm it.
     */
    @Test
    public void repeatedBlocksAtMinuteSpacing_oneToFive_onTheTwentyEighthReading() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changedAt = feed(60, MINUTE, LibreSamplePeriodDetectorTest::stair);

        // :: Verify
        assertThat(changedAt).isEqualTo(28);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** The same repeated blocks with the clock a few seconds off from reading to reading are still five-minute data. */
    @Test
    public void repeatedBlocksAtMinuteSpacing_jitteredClock_oneToFive() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changedAt = feed(120, MINUTE, LibreSamplePeriodDetectorTest::stair, true);

        // :: Verify
        assertThat(changedAt).isGreaterThan(0);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /**
     * The widest spacing between changes that is still five-minute data, five and a half minutes, is six readings when
     * they come every 55 seconds, so five such changes span twenty-five readings, which the ring has to hold.
     */
    @Test
    public void repeatedBlocksOfTheWidestSpacing_oneToFive() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changedAt = feed(120, 55_000L, i -> 100.0 + 3.0 * (i / 6));

        // :: Verify
        assertThat(changedAt).isEqualTo(33);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /**
     * Five changes of value five minutes apart are five-minute data, even at one reading a minute: the change comes on
     * the thirty-third reading, two after the fifth change, which confirm it.
     */
    @Test
    public void fiveChangesFiveMinutesApart_atMinuteSpacing_oneToFive() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changedAt = feed(120, MINUTE, i -> stepsEveryFive(i, 5));

        // :: Verify
        assertThat(changedAt).isEqualTo(33);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
    }

    /** Four are not enough, however long the value holds after them. */
    @Test
    public void fourChangesFiveMinutesApart_atMinuteSpacing_oneMinuteStays() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changes = countChanges(120, MINUTE, i -> stepsEveryFive(i, 4), false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /**
     * Three changes of value five minutes apart at the end of real one-minute data are not five-minute data: rounded
     * real data on a slow trend gives that by chance. The earlier rule took three for five-minute data and went to
     * five minutes on this.
     */
    @Test
    public void threeChangesFiveMinutesApart_afterRealData_oneMinuteStays() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);
        // real values for twenty readings, then one that holds for five readings, then three steps five readings apart
        final IntToDoubleFunction values = i -> i < 20
                ? varied(i)
                : varied(19) + 3.0 * Math.min(3, (i - 20) / 5);

        // :: Act
        final int changes = countChanges(100, MINUTE, values, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /**
     * Real one-minute data that a source rounds to 0.1 mmol/L, on a trend of 0.36 mg/dL a minute, changes value about
     * every five minutes, and by chance three changes in a row come five minutes apart. The earlier rule took those
     * for five-minute data and changed the period four to six times in six hours on each of these runs. It has to
     * stay on one minute.
     */
    @Test
    public void roundedSlowTrend_oneMinuteData_staysOneMinute() {
        for (final long seed : new long[]{1, 2, 4, 5, 7}) {
            // :: Setup
            final LibreSamplePeriodDetector rounded = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);
            final Random noise = new Random(seed);

            // :: Act
            int changes = 0;
            for (int i = 0; i < 360; i++) {
                final long own = START + i * MINUTE;
                final double value = roundedToTenthMmol(100.0 + 0.36 * i + 0.5 * noise.nextGaussian());
                if (rounded.onSample(SERIAL, own, value, own + LATENCY)) {
                    changes++;
                }
            }

            // :: Verify
            assertWithMessage("changes of the period, seed " + seed).that(changes).isEqualTo(0);
            assertThat(rounded.periodMs()).isEqualTo(ONE_MINUTE_MS);
        }
    }

    /** A flat stretch is no reason to leave one-minute data. */
    @Test
    public void flatReadingsAtMinuteSpacing_oneMinute_stays() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changes = countChanges(120, MINUTE, LibreSamplePeriodDetectorTest::flat, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** The spacing between the limits holds one-minute data as it holds five-minute data. */
    @Test
    public void twoMinuteSpacing_oneMinute_stays() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final int changes = countChanges(60, 2 * MINUTE, LibreSamplePeriodDetectorTest::varied, false);

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** A source that is one-minute data for hours is changed once and then left alone. */
    @Test
    public void variedMinuteReadings_sixHours_oneChange() {
        // :: Act
        final int changes = countChanges(360, MINUTE, LibreSamplePeriodDetectorTest::varied, true);

        // :: Verify
        assertThat(changes).isEqualTo(1);
    }

    /** A source that turns from one-minute data into repeated blocks goes back to five minutes, and stays there. */
    @Test
    public void sourceTurnsFromVariedToRepeatedBlocks_backToFiveMinutes() {
        // :: Setup
        feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
        final int from = fed;

        // :: Act
        final int changedAt = feed(60, MINUTE, i -> stair(i - from));

        // :: Verify
        // the jump to the repeated blocks is the first change of value, and four steps follow it five readings apart
        assertThat(changedAt).isEqualTo(23);
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
        assertThat(countChanges(120, MINUTE, i -> stair(i - from), false)).isEqualTo(0);
    }

    // ================================================ Late readings =============================================

    /**
     * Readings that reach the phone long after their own time, as a backlog sent in a burst does, are no evidence
     * of the rate: after thirty of them the change still takes ten live readings and the eleventh.
     */
    @Test
    public void lateBurst_isIgnored() {
        // :: Act
        boolean changedByBurst = false;
        for (int i = 0; i < 30; i++) {
            final long own = START + i * MINUTE;
            changedByBurst |= detector.onSample(SERIAL, own, varied(i), START + 40 * MINUTE);
        }
        clock = START + 40 * MINUTE;
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedByBurst).isFalse();
        assertThat(changedAt).isEqualTo(11);
    }

    /** A reading exactly at the latest age that counts as live is live. */
    @Test
    public void readingAtTheLatestLiveAge_isLive() {
        // :: Act
        final int changedAt = feedWithAge(15, LIVE_AGE);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    /** A reading a millisecond older than that is late. */
    @Test
    public void readingJustOverTheLatestLiveAge_isLate() {
        // :: Act
        final int changedAt = feedWithAge(40, LIVE_AGE + 1);

        // :: Verify
        assertThat(changedAt).isEqualTo(0);
    }

    /** A reading exactly at the furthest it may be ahead of the phone's clock is live. */
    @Test
    public void readingAtTheFurthestLiveAhead_isLive() {
        // :: Act
        final int changedAt = feedWithAge(15, -LIVE_AHEAD);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    /** A reading a millisecond further ahead is not live. */
    @Test
    public void readingJustOverTheFurthestLiveAhead_isNotLive() {
        // :: Act
        final int changedAt = feedWithAge(40, -LIVE_AHEAD - 1);

        // :: Verify
        assertThat(changedAt).isEqualTo(0);
    }

    /** Feeds varied readings a minute apart, each reaching the phone the age after its own time. */
    private int feedWithAge(final int count, final long ageMs) {
        int changedAt = 0;
        for (int n = 1; n <= count; n++) {
            if (detector.onSample(SERIAL, clock, varied(fed), clock + ageMs) && changedAt == 0) {
                changedAt = n;
            }
            clock += MINUTE;
            fed++;
        }
        return changedAt;
    }

    // ============================================= Repeats and oddities ==========================================

    /**
     * A reading sent twice, or one older than the newest, is dropped and does not count as a confirming reading: the
     * change still comes on the eleventh distinct reading.
     */
    @Test
    public void repeatedAndOlderReadings_areDropped() {
        // :: Setup
        feed(9, MINUTE, LibreSamplePeriodDetectorTest::varied);
        final long newest = clock - MINUTE;

        // :: Act
        final boolean repeated = detector.onSample(SERIAL, newest, varied(8), newest + LATENCY);
        final boolean older = detector.onSample(SERIAL, newest - 30_000, varied(8) + 5, newest + LATENCY);
        final int changedAt = feed(5, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(repeated).isFalse();
        assertThat(older).isFalse();
        assertThat(changedAt).isEqualTo(2);
    }

    /**
     * A value that is not a number is dropped, and does not count as a reading: after twelve of them the change still
     * takes the eleven readings that have a value. Taken in, they would fill the ring and the change would come five
     * readings in.
     */
    @Test
    public void valueNotANumber_isDropped() {
        // :: Setup
        boolean changedByThem = false;
        for (int n = 0; n < 12; n++) {
            changedByThem |= detector.onSample(SERIAL, clock, Double.NaN, clock + LATENCY);
            clock += MINUTE;
            fed++;
        }

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedByThem).isFalse();
        assertThat(changedAt).isEqualTo(11);
    }

    /** An infinite value is dropped as well: taken in, it would make the reading after it a change of value. */
    @Test
    public void valueInfinite_isDropped() {
        // :: Setup
        boolean changedByThem = false;
        for (int n = 0; n < 12; n++) {
            changedByThem |= detector.onSample(SERIAL, clock, n % 2 == 0 ? Double.POSITIVE_INFINITY
                    : Double.NEGATIVE_INFINITY, clock + LATENCY);
            clock += MINUTE;
            fed++;
        }

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedByThem).isFalse();
        assertThat(changedAt).isEqualTo(11);
    }

    // ================================================= Gaps and sensors =========================================

    /**
     * After a pause of more than fifteen minutes the readings from before count for nothing: the change takes eleven
     * readings after the pause, not the three that would have been left.
     */
    @Test
    public void gap_startsTheEvidenceAgain() {
        // :: Setup
        feed(8, MINUTE, LibreSamplePeriodDetectorTest::varied);
        clock += 20 * MINUTE;

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    /**
     * A pause of fifteen minutes or less does not start the evidence again: the spacings from before still count, and
     * the change comes on the fifth reading after the pause, once three changes of value have followed it.
     */
    @Test
    public void shortPause_keepsTheEvidence() {
        // :: Setup
        feed(8, MINUTE, LibreSamplePeriodDetectorTest::varied);
        clock += 14 * MINUTE;

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(5);
    }

    /** A pause does not change the period, nor the time it was decided at. */
    @Test
    public void gap_leavesThePeriodAsItWas() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, START - MINUTE);
        feed(12, MINUTE, LibreSamplePeriodDetectorTest::varied);
        clock += 30 * MINUTE;

        // :: Act
        final int changedAt = feed(5, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
        assertThat(detector.decidedAtMs()).isEqualTo(START - MINUTE);
    }

    /** The readings of another sensor are no evidence for a new one. */
    @Test
    public void serialChange_startsTheEvidenceAgain() {
        // :: Setup
        feed(8, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Act
        int changedAt = 0;
        for (int n = 1; n <= 30; n++) {
            if (detector.onSample("0M0000NEW", clock, varied(fed), clock + LATENCY) && changedAt == 0) {
                changedAt = n;
            }
            clock += MINUTE;
            fed++;
        }

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    /**
     * A new sensor, which may measure every five minutes where the one before measured every minute, puts the period
     * back to five minutes at once: its first reading changes it, and the time of the change is that reading's.
     */
    @Test
    public void newSerial_atOneMinute_backToFiveMinutesAtOnce() {
        // :: Setup
        feed(11, MINUTE, LibreSamplePeriodDetectorTest::varied);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);

        // :: Act
        final boolean changed = detector.onSample("0M0000NEW", clock, varied(fed), clock + LATENCY);

        // :: Verify
        assertThat(changed).isTrue();
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
        assertThat(detector.decidedAtMs()).isEqualTo(clock + LATENCY);
    }

    /** Where the period is five minutes already, a new sensor changes nothing and nothing is reported. */
    @Test
    public void newSerial_atFiveMinutes_changesNothing() {
        // :: Setup
        feed(5, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Act
        final boolean changed = detector.onSample("0M0000NEW", clock, varied(fed), clock + LATENCY);

        // :: Verify
        assertThat(changed).isFalse();
        assertThat(detector.periodMs()).isEqualTo(FIVE_MINUTES_MS);
        assertThat(detector.decidedAtMs()).isEqualTo(0);
    }

    /**
     * One-minute data on the new sensor comes back as from a start: eleven readings, the first of which is the one that
     * put the period back, and not sooner, for the minimum time since that change is ten minutes.
     */
    @Test
    public void newSerial_oneMinuteDataOnTheNewSensor_backToOneMinuteOnTheEleventhReading() {
        // :: Setup
        feed(11, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Act
        final List<Integer> changedAt = new ArrayList<>();
        for (int n = 1; n <= 30; n++) {
            if (feedAs("0M0000NEW", 1, LibreSamplePeriodDetectorTest::varied) == 1) {
                changedAt.add(n);
            }
        }

        // :: Verify
        assertThat(changedAt).containsExactly(1, 11).inOrder();
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** The first serial number seen is not a new sensor: a period kept from before, as after a restart, stays. */
    @Test
    public void firstSerialSeen_isNotANewSensor() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(ONE_MINUTE_MS, 0);

        // :: Act
        final boolean changed = detector.onSample(SERIAL, clock, 100.0, clock + LATENCY);

        // :: Verify
        assertThat(changed).isFalse();
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /**
     * A reading with no serial number, null or empty, is taken as the sensor before it: it neither puts the period
     * back nor starts the evidence again, so the change comes as if the readings had carried the serial number.
     */
    @Test
    public void readingWithoutSerial_isTakenAsTheSensorBefore() {
        // :: Setup
        feed(8, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Act
        final int withNull = feedAs(null, 1, LibreSamplePeriodDetectorTest::varied);
        final int withEmpty = feedAs("", 1, LibreSamplePeriodDetectorTest::varied);
        final int changedAt = feed(10, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(withNull).isEqualTo(0);
        assertThat(withEmpty).isEqualTo(0);
        assertThat(changedAt).isEqualTo(1); // the twelfth reading in all, with the two without a serial number
    }

    /** A source that never gives a serial number is judged like any other. */
    @Test
    public void readingsWithoutAnySerial_stillDecide() {
        // :: Act
        final int changedAt = feedAs(null, 30, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    /** A source that gives its serial number only now and then is not taken for a new sensor each time. */
    @Test
    public void serialNumberNowAndThen_noPeriodChangeFromIt() {
        // :: Setup
        feed(11, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Act
        int changes = 0;
        for (int n = 0; n < 60; n++) {
            if (feedAs(n % 3 == 0 ? SERIAL : null, 1, LibreSamplePeriodDetectorTest::varied) == 1) {
                changes++;
            }
        }

        // :: Verify
        assertThat(changes).isEqualTo(0);
        assertThat(detector.periodMs()).isEqualTo(ONE_MINUTE_MS);
    }

    // ==================================================== Dwell =================================================

    /**
     * A period decided less than ten minutes before is not changed: the change waits, and comes on the first reading
     * that confirms it ten minutes after that.
     */
    @Test
    public void recentDecision_changeWaitsForTheMinimumTime() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(FIVE_MINUTES_MS, START + 5 * MINUTE);

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(16);
        assertThat(detector.decidedAtMs() - (START + 5 * MINUTE)).isAtLeast(DWELL);
    }

    /** A time of the last decision that lies ahead of the clock, as after the clock was set back, does not hold. */
    @Test
    public void decisionTimeAheadOfTheClock_doesNotHoldTheChange() {
        // :: Setup
        detector = new LibreSamplePeriodDetector(FIVE_MINUTES_MS, START + 10 * 24 * 60 * MINUTE);

        // :: Act
        final int changedAt = feed(30, MINUTE, LibreSamplePeriodDetectorTest::varied);

        // :: Verify
        assertThat(changedAt).isEqualTo(11);
    }

    /**
     * A source that keeps turning from one-minute data to repeated blocks and back would change the period every
     * few readings: the changes are held to the minimum time apart. A cycle is long enough for the repeated blocks to
     * be known, and short enough for the minimum time to be what holds the next change back: at thirty readings the
     * changes would be twelve minutes apart whatever the minimum is.
     */
    @Test
    public void sourceThatKeepsTurning_changesNeverCloserThanTheMinimumTime() {
        // :: Act
        final List<Long> decidedAt = new ArrayList<>();
        for (int cycle = 0; cycle < 10; cycle++) {
            final int from = fed;
            final IntToDoubleFunction values = cycle % 2 == 0
                    ? LibreSamplePeriodDetectorTest::varied
                    : i -> stair(i - from);
            for (int n = 0; n < 24; n++) {
                if (feedOne(MINUTE, values)) {
                    decidedAt.add(detector.decidedAtMs());
                }
            }
        }

        // :: Verify
        assertThat(decidedAt.size()).isAtLeast(6);
        for (int i = 1; i < decidedAt.size(); i++) {
            assertThat(decidedAt.get(i) - decidedAt.get(i - 1)).isAtLeast(DWELL);
        }
    }
}
