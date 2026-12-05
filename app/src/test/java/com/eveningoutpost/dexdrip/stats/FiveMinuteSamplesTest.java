package com.eveningoutpost.dexdrip.stats;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.google.common.truth.Truth.assertThat;

/**
 * Tests for {@link FiveMinuteSamples}, which makes the statistics describe 5-minute readings whatever the
 * live sample period was: it keeps every reading of a 5-minute source and reduces denser readings.
 */
public class FiveMinuteSamplesTest extends RobolectricTestWithConfig {

    private static final long MINUTE = 60_000;
    private static final long START = 1_700_000_000_000L;

    // ===== thin ======================================================================================================

    /** Readings 5 minutes apart are all kept, in the same order. */
    @Test
    public void thin_readingsFiveMinutesApart_returnsAllOfThem() {
        // :: Setup
        final List<BgReadingStats> readings = readings(MINUTE * 5, 50);

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).containsExactlyElementsIn(readings).inOrder();
    }

    /** Readings a little under 5 minutes apart, as a 5-minute source stores them, are all kept. */
    @Test
    public void thin_readingsAtTheDeduplicationDistance_returnsAllOfThem() {
        // :: Setup
        final List<BgReadingStats> readings = readings(FiveMinuteSamples.MIN_SPACING_MS, 50);

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).hasSize(50);
    }

    /** Readings 1 minute apart are reduced to every fifth one, starting with the first. */
    @Test
    public void thin_readingsOneMinuteApart_returnsEveryFifth() {
        // :: Setup
        final List<BgReadingStats> readings = readings(MINUTE, 61);

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).hasSize(13);
        for (int i = 0; i < samples.size(); i++) {
            assertThat(samples.get(i)).isSameInstanceAs(readings.get(i * 5));
        }
    }

    /** A little jitter in the time stamps of 1-minute readings does not let a reading 4 minutes later through. */
    @Test
    public void thin_oneMinuteReadingsWithJitter_returnsOneReadingPerFiveMinutes() {
        // :: Setup
        final List<BgReadingStats> readings = readings(MINUTE, 300);
        for (int i = 1; i < readings.size(); i++) {
            readings.get(i).timestamp += (((i * 7919L) % 9) - 4) * 1000; // -4 s to +4 s, repeatable
        }

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).hasSize(60);
        for (int i = 1; i < samples.size(); i++) {
            assertThat(samples.get(i).timestamp - samples.get(i - 1).timestamp).isAtLeast(FiveMinuteSamples.MIN_SPACING_MS);
        }
    }

    /** A source that changes from 5-minute to 1-minute readings gives one reading per 5 minutes throughout. */
    @Test
    public void thin_changeFromFiveToOneMinute_returnsOneReadingPerFiveMinutes() {
        // :: Setup
        final List<BgReadingStats> readings = readings(MINUTE * 5, 10);
        final long changeAt = START + 10 * 5 * MINUTE;
        for (int i = 0; i < 50; i++) {
            readings.add(reading(changeAt + i * MINUTE));
        }

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).hasSize(20);
        for (int i = 1; i < samples.size(); i++) {
            assertThat(samples.get(i).timestamp - samples.get(i - 1).timestamp).isEqualTo(MINUTE * 5);
        }
    }

    /** A reading that is older than the one before it is kept, as readings given out of order were before. */
    @Test
    public void thin_readingOlderThanThePreviousOne_isKept() {
        // :: Setup
        final List<BgReadingStats> readings = new ArrayList<>(Arrays.asList(
                reading(START + 20 * MINUTE),
                reading(START + 10 * MINUTE),
                reading(START + 15 * MINUTE)));

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).containsExactlyElementsIn(readings).inOrder();
    }

    /** Readings with the same time stamp count once. */
    @Test
    public void thin_readingsWithTheSameTimestamp_countOnce() {
        // :: Setup
        final List<BgReadingStats> readings = Arrays.asList(reading(START), reading(START), reading(START + 5 * MINUTE));

        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(readings);

        // :: Verify
        assertThat(samples).hasSize(2);
    }

    /** No readings give no samples. */
    @Test
    public void thin_noReadings_returnsNone() {
        // :: Act
        final List<BgReadingStats> samples = FiveMinuteSamples.thin(new ArrayList<>());

        // :: Verify
        assertThat(samples).isEmpty();
    }

    // ===== countThinned ==============================================================================================

    /** Readings 5 minutes apart are all counted. */
    @Test
    public void countThinned_readingsFiveMinutesApart_countsEachReading() {
        // :: Act
        final int count = FiveMinuteSamples.countThinned(bgReadings(MINUTE * 5, 288));

        // :: Verify
        assertThat(count).isEqualTo(288);
    }

    /** Readings 1 minute apart are counted as every fifth one: the count stays that of 5-minute readings. */
    @Test
    public void countThinned_readingsOneMinuteApart_countsEveryFifth() {
        // :: Act
        final int count = FiveMinuteSamples.countThinned(bgReadings(MINUTE, 288 * 5));

        // :: Verify
        assertThat(count).isEqualTo(288);
    }

    /** A gap costs the readings it covers, however dense the readings around it are. */
    @Test
    public void countThinned_gapOfThirtyMinutes_costsSixReadings() {
        // :: Setup
        final List<BgReading> readings = new ArrayList<>();
        for (int i = 0; i < 288 * 5; i++) {
            if (i < 600 || i >= 630) {
                readings.add(bgReading(START + i * MINUTE));
            }
        }

        // :: Act
        final int count = FiveMinuteSamples.countThinned(readings);

        // :: Verify
        assertThat(count).isEqualTo(288 - 6);
    }

    /** Readings that straddle the boundaries of 5-minute slots are counted once each, wherever the slots begin. */
    @Test
    public void countThinned_fiveMinuteReadingsStraddlingSlotBoundaries_countsEachReading() {
        // :: Setup
        // 2 s past a boundary, then 2 s before the next one: pairs of readings fall in the same slot
        final List<BgReading> readings = new ArrayList<>();
        for (int i = 0; i < 288; i++) {
            readings.add(bgReading(START + i * MINUTE * 5 + (i % 2 == 0 ? 2_000 : -2_000)));
        }

        // :: Act
        final int count = FiveMinuteSamples.countThinned(readings);

        // :: Verify
        assertThat(count).isEqualTo(288);
    }

    /** The count is the same whatever the order of the readings, as the newest-first lists of the app are. */
    @Test
    public void countThinned_readingsNewestFirst_sameAsOldestFirst() {
        // :: Setup
        final List<BgReading> readings = bgReadings(MINUTE, 61);
        final int oldestFirst = FiveMinuteSamples.countThinned(readings);
        Collections.reverse(readings);

        // :: Act
        final int count = FiveMinuteSamples.countThinned(readings);

        // :: Verify
        assertThat(oldestFirst).isEqualTo(13);
        assertThat(count).isEqualTo(oldestFirst);
    }

    /** Counting time stamps gives the number of readings {@link FiveMinuteSamples#thin} keeps. */
    @Test
    public void countThinned_timestamps_sameAsThin() {
        // :: Setup
        final List<BgReadingStats> readings = readings(MINUTE, 300);
        for (int i = 1; i < readings.size(); i++) {
            readings.get(i).timestamp += (((i * 7919L) % 9) - 4) * 1000; // -4 s to +4 s, repeatable
        }
        final long[] timestamps = readings.stream().mapToLong(reading -> reading.timestamp).toArray();

        // :: Act
        final int count = FiveMinuteSamples.countThinned(timestamps);

        // :: Verify
        assertThat(count).isEqualTo(FiveMinuteSamples.thin(readings).size());
        assertThat(count).isEqualTo(60);
    }

    /** No readings count for nothing. */
    @Test
    public void countThinned_noReadings_isZero() {
        // :: Act
        final int count = FiveMinuteSamples.countThinned(new ArrayList<BgReading>());

        // :: Verify
        assertThat(count).isEqualTo(0);
        assertThat(FiveMinuteSamples.countThinned(new long[0])).isEqualTo(0);
    }

    // ===== Helpers ===================================================================================================

    private static BgReadingStats reading(final long timestamp) {
        final BgReadingStats reading = new BgReadingStats();
        reading.timestamp = timestamp;
        reading.calculated_value = 100;
        return reading;
    }

    private static List<BgReadingStats> readings(final long spacing, final int count) {
        final List<BgReadingStats> readings = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            readings.add(reading(START + i * spacing));
        }
        return readings;
    }

    private static BgReading bgReading(final long timestamp) {
        final BgReading reading = new BgReading();
        reading.timestamp = timestamp;
        return reading;
    }

    private static List<BgReading> bgReadings(final long spacing, final int count) {
        final List<BgReading> readings = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            readings.add(bgReading(START + i * spacing));
        }
        return readings;
    }
}
