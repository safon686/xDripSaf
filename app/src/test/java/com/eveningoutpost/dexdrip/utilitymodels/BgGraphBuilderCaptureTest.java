package com.eveningoutpost.dexdrip.utilitymodels;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;

import static com.google.common.truth.Truth.assertThat;

/**
 * Tests the capture percentage that {@link BgGraphBuilder} works out for a window of a day: it counts the
 * readings that remain after thinning to 5 minutes apart, so readings 1 minute apart do not take it past 100%.
 */
public class BgGraphBuilderCaptureTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;
    private static final int DAY_MINUTES = 24 * 60;

    private long start;
    private long end;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        BgReading.deleteALL();
        start = (System.currentTimeMillis() / MINUTE) * MINUTE - 2 * Constants.DAY_IN_MS;
        end = start + Constants.DAY_IN_MS;
    }

    // ===== Capture ===================================================================================================

    /** A full day of 5-minute readings is 100%, as before. */
    @Test
    public void capture_fiveMinuteReadings_fullDay() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);

        // :: Act
        build();

        // :: Verify
        assertThat(BgGraphBuilder.capturePercentage).isEqualTo(100d);
    }

    /** Missing 5-minute readings give the percentage the earlier formula gave: readings over slots, rounded down. */
    @Test
    public void capture_fiveMinuteReadingsWithGaps_sameAsTheEarlierFormula() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0 && minute % 50 != 15);

        // :: Act
        build();

        // :: Verify
        assertThat(BgGraphBuilder.capturePercentage).isEqualTo((double) ((288 - 29) * 100 / 288));
    }

    /**
     * Complete 5-minute readings a few seconds either side of the boundaries of 5-minute slots, which begin at the
     * start of the window, are 100%: the readings are counted, not the slots that hold one.
     */
    @Test
    public void capture_fiveMinuteReadingsStraddlingSlotBoundaries_fullDay() {
        // :: Setup
        // 3 s past a boundary, then 3 s before the next one: pairs of readings fall in the same slot
        seedMinutes(minute -> minute % 5 == 0, minute -> (minute / 5) % 2 == 0 ? 3_000 : -3_000);

        // :: Act
        build();

        // :: Verify
        assertThat(BgGraphBuilder.capturePercentage).isEqualTo(100d);
    }

    /** A full day of 1-minute readings is 100%, not five times that. */
    @Test
    public void capture_oneMinuteReadings_fullDay() {
        // :: Setup
        seedMinutes(minute -> true);

        // :: Act
        build();

        // :: Verify
        assertThat(BgGraphBuilder.capturePercentage).isEqualTo(100d);
    }

    /** A gap in 1-minute readings costs the 5-minute readings it covers. */
    @Test
    public void capture_oneMinuteReadingsWithGap_losesTheReadingsOfTheGap() {
        // :: Setup
        seedMinutes(minute -> minute < 600 || minute >= 630);

        // :: Act
        build();

        // :: Verify
        assertThat(BgGraphBuilder.capturePercentage).isEqualTo((double) ((288 - 6) * 100 / 288));
    }

    // ===== Helpers ===================================================================================================

    private BgGraphBuilder build() {
        return new BgGraphBuilder(xdrip.getAppContext(), start, end);
    }

    private void seedMinutes(final IntPredicate present) {
        seedMinutes(present, minute -> 0);
    }

    /** Stores a reading for every minute of the day that is present, with the offset in ms from the minute. */
    private void seedMinutes(final IntPredicate present, final IntToLongFunction offset) {
        ActiveAndroid.beginTransaction();
        try {
            for (int minute = 0; minute < DAY_MINUTES; minute++) {
                if (present.test(minute)) {
                    final BgReading reading = new BgReading();
                    reading.uuid = UUID.randomUUID().toString();
                    reading.calculated_value = 120;
                    reading.raw_data = 120;
                    reading.timestamp = start + minute * MINUTE + offset.applyAsLong(minute);
                    reading.save();
                }
            }
            ActiveAndroid.setTransactionSuccessful();
        } finally {
            ActiveAndroid.endTransaction();
        }
    }
}
