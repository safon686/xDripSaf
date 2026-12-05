package com.eveningoutpost.dexdrip.stats;

import com.eveningoutpost.dexdrip.utilitymodels.Constants;

/**
 * The statistics describe readings that are 5 minutes apart. When readings arrive more often, for example
 * one per minute, they must not count for more: capture counts the readings that remain after thinning.
 */
public final class FiveMinuteSamples {

    public static final long SLOT_MS = 5 * Constants.MINUTE_IN_MS;

    // Readings of a 5-minute source are stored at least this far apart (a sixth less than the period, as the
    // deduplication of 5-minute readings and WebServiceSgv use), so all of them are kept.
    static final long MIN_SPACING_MS = SLOT_MS - SLOT_MS / 6;

    private FiveMinuteSamples() {
    }

    /**
     * How many readings a 5-minute source would have given, of readings with these time stamps, which must
     * be in time order. A reading is dropped when it follows the last one kept by less than
     * {@link #MIN_SPACING_MS}; a reading that is earlier than the last one kept is not dropped. Readings 5
     * minutes apart are all counted, readings 1 minute apart are reduced to every fifth.
     */
    static int countThinned(final long[] timestamps) {
        int count = 0;
        long last = 0;
        for (final long timestamp : timestamps) {
            final long gap = timestamp - last;
            if (count > 0 && gap >= 0 && gap < MIN_SPACING_MS) {
                continue;
            }
            count++;
            last = timestamp;
        }
        return count;
    }
}
