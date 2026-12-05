package com.eveningoutpost.dexdrip.stats;

import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The statistics describe readings that are 5 minutes apart. When readings arrive more often, for example
 * one per minute, they must not count for more: capture counts the readings that remain after thinning,
 * and the glucose variability index uses those readings.
 */
public final class FiveMinuteSamples {

    public static final long SLOT_MS = 5 * Constants.MINUTE_IN_MS;

    // Readings of a 5-minute source are stored at least this far apart (a sixth less than the period, as the
    // deduplication of 5-minute readings and WebServiceSgv use), so all of them are kept.
    static final long MIN_SPACING_MS = SLOT_MS - SLOT_MS / 6;

    private FiveMinuteSamples() {
    }

    /** The rule of thinning: a reading is dropped when it follows the last one kept by less than {@link #MIN_SPACING_MS}. */
    private static boolean followsTooClosely(final long lastKept, final long timestamp) {
        final long gap = timestamp - lastKept;
        return gap >= 0 && gap < MIN_SPACING_MS;
    }

    /**
     * The readings a 5-minute source would have given. A reading that is earlier than the last one kept is
     * not dropped, so the order given is kept. Readings 5 minutes apart are all returned, readings 1 minute
     * apart are reduced to every fifth.
     */
    static List<BgReadingStats> thin(final List<BgReadingStats> readings) {
        final List<BgReadingStats> samples = new ArrayList<>(readings.size());
        long last = 0;
        for (final BgReadingStats reading : readings) {
            if (!samples.isEmpty() && followsTooClosely(last, reading.timestamp)) {
                continue;
            }
            samples.add(reading);
            last = reading.timestamp;
        }
        return samples;
    }

    /** How many readings {@link #thin} keeps of readings with these time stamps, which must be in time order. */
    static int countThinned(final long[] timestamps) {
        int count = 0;
        long last = 0;
        for (final long timestamp : timestamps) {
            if (count > 0 && followsTooClosely(last, timestamp)) {
                continue;
            }
            count++;
            last = timestamp;
        }
        return count;
    }

    /** How many readings {@link #thin} keeps of these readings, which can be in any order. */
    public static int countThinned(final List<BgReading> readings) {
        final long[] timestamps = new long[readings.size()];
        int i = 0;
        for (final BgReading reading : readings) {
            timestamps[i++] = reading.timestamp;
        }
        Arrays.sort(timestamps);
        return countThinned(timestamps);
    }
}
