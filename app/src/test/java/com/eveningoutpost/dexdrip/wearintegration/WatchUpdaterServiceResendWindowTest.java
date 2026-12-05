package com.eveningoutpost.dexdrip.wearintegration;

import static com.google.common.truth.Truth.assertThat;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;

import org.junit.Test;

import java.util.List;

/**
 * How far back {@link WatchUpdaterService} resends readings to the watch: 5 hours, which the watch faces keep,
 * whatever the spacing of the readings, and at most the newest 240 so that the one Data Layer item stays small.
 * It used to be the newest 60 readings, so 1 hour of readings a minute apart.
 */
public class WatchUpdaterServiceResendWindowTest extends RobolectricTestWithConfig {

    private static final long NOW = 1_700_000_000_000L;
    private static final long FIVE_HOURS = 5 * Constants.HOUR_IN_MS;

    // ===== The start of the window ===================================================================================

    @Test
    public void everythingIsResentFromFiveHoursBackWhenNoStartIsGiven() {
        assertThat(WatchUpdaterService.resendStartTime(0, NOW)).isEqualTo(NOW - FIVE_HOURS);
    }

    @Test
    public void aStartOlderThanFiveHoursIsCutToFiveHours() {
        assertThat(WatchUpdaterService.resendStartTime(NOW - 8 * Constants.HOUR_IN_MS, NOW)).isEqualTo(NOW - FIVE_HOURS);
    }

    @Test
    public void aRecentStartIsKept() {
        final long since = NOW - 30 * Constants.MINUTE_IN_MS;

        assertThat(WatchUpdaterService.resendStartTime(since, NOW)).isEqualTo(since);
    }

    // ===== What the window holds =====================================================================================

    /** Stores readings {@code spacing} apart for 8 hours, the newest one a minute before {@code NOW}. */
    private static void store(final long spacing) {
        for (long age = Constants.MINUTE_IN_MS; age <= 8 * Constants.HOUR_IN_MS; age += spacing) {
            final BgReading reading = new BgReading();
            reading.timestamp = NOW - age;
            reading.calculated_value = 100;
            reading.raw_data = 100;
            reading.save();
        }
    }

    private static List<BgReading> inTheWindow() {
        return BgReading.latestForGraph(WatchUpdaterService.RESEND_MAX_READINGS, WatchUpdaterService.resendStartTime(0, NOW), NOW);
    }

    @Test
    public void oneMinuteReadingsAreBoundedToTheNewestFourHours() {
        store(Constants.MINUTE_IN_MS);

        final List<BgReading> resent = inTheWindow();

        // the newest 240 of the 300 readings in the 5 hours: 1 to 240 minutes old
        assertThat(resent).hasSize(240);
        assertThat(NOW - resent.get(resent.size() - 1).timestamp).isEqualTo(240 * Constants.MINUTE_IN_MS);
    }

    @Test
    public void fiveHoursOfFiveMinuteReadingsFitTheWindowAsBefore() {
        store(5 * Constants.MINUTE_IN_MS);

        final List<BgReading> resent = inTheWindow();

        // readings 1, 6, ... 296 minutes old: the same 60 readings the old count of 60 gave
        assertThat(resent).hasSize(60);
        assertThat(NOW - resent.get(resent.size() - 1).timestamp).isEqualTo(296 * Constants.MINUTE_IN_MS);
    }

    @Test
    public void theBoundHoldsAllOfTheSpanAtFiveMinutesAndKeepsTheItemUnderItsLimit() {
        // all of the span at the slowest rate in use, and at about 285 bytes a reading under 70 KB in the one item
        assertThat(WatchUpdaterService.RESEND_MAX_READINGS).isAtLeast((int) (FIVE_HOURS / (5 * Constants.MINUTE_IN_MS)));
        assertThat(WatchUpdaterService.RESEND_MAX_READINGS * 285).isLessThan(70_000);
    }
}
