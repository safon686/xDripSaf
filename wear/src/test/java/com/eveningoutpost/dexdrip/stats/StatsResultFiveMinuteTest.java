package com.eveningoutpost.dexdrip.stats;

import static com.google.common.truth.Truth.assertThat;

import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.activeandroid.ActiveAndroid;
import com.activeandroid.query.Delete;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntToLongFunction;

/**
 * Tests that the watch's {@link StatsResult} gives the capture of 5-minute readings whatever the spacing of
 * the readings was: with readings 5 minutes apart it is what it was before, and the same curve in readings
 * 1 minute apart gives the same capture, not five times as much.
 */
public class StatsResultFiveMinuteTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;
    private static final int DAY_MINUTES = 24 * 60;

    private long from;
    private long to;

    // ===== Setup =====================================================================================================

    @Before
    public void startOfADay() {
        prefs().edit().clear().putString("units", "mgdl").putString("highValue", "170").putString("lowValue", "70").commit();
        from = (System.currentTimeMillis() / MINUTE) * MINUTE - 2 * Constants.DAY_IN_MS;
        to = from + Constants.DAY_IN_MS;
    }

    @After
    public void emptyTables() {
        new Delete().from(BgReading.class).execute();
    }

    // ===== Capture with readings 5 minutes apart =====================================================================

    /** A full day of 5-minute readings is 100% captured, as before. */
    @Test
    public void capture_fiveMinuteReadings_fullDay() {
        seedMinutes(minute -> minute % 5 == 0);

        final StatsResult result = result();

        assertThat(result.getPossibleCaptures()).isEqualTo(288);
        assertThat(result.getTotalReadings()).isEqualTo(288);
        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
    }

    /** Missing 5-minute readings lower the capture by what the earlier formula gave. */
    @Test
    public void capture_fiveMinuteReadingsWithGaps_sameAsTheEarlierFormula() {
        seedMinutes(minute -> minute % 5 == 0 && minute % 50 != 15);

        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(288 - 29);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:90% (259/288)");
    }

    /** Readings that are not counted in the ranges, such as error values, are not captured. */
    @Test
    public void capture_errorValues_doNotCount() {
        seedMinutes(minute -> minute % 5 == 0, minute -> minute % 50 == 15 ? 12 : curve(minute));

        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(288 - 29);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:90% (259/288)");
    }

    /** Five-minute readings a few seconds apart from exact, in the middle of the 5 minutes, are all captured. */
    @Test
    public void capture_fiveMinuteReadingsWithJitter_sameAsTheEarlierFormula() {
        seedMinutes(minute -> minute % 5 == 0, StatsResultFiveMinuteTest::curve, minute -> 150_000 + (((minute * 7919L) % 9) - 4) * 1000);

        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(288);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    /**
     * Complete 5-minute readings a few seconds either side of the boundaries of 5-minute slots, which begin at the
     * start of the window, are 100% captured: the readings are counted, not the slots that hold one.
     */
    @Test
    public void capture_fiveMinuteReadingsStraddlingSlotBoundaries_sameAsTheEarlierFormula() {
        // 3 s past a boundary, then 3 s before the next one: pairs of readings fall in the same slot
        seedMinutes(minute -> minute % 5 == 0, StatsResultFiveMinuteTest::curve, minute -> (minute / 5) % 2 == 0 ? 3_000 : -3_000);

        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(288);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    // ===== Capture with readings 1 minute apart ======================================================================

    /** A full day of 1-minute readings is 100% captured, not five times that. */
    @Test
    public void capture_oneMinuteReadings_fullDay() {
        seedMinutes(minute -> true);

        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(DAY_MINUTES);
        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    /** A gap in 1-minute readings costs the 5-minute readings it covers, the same as in 5-minute readings. */
    @Test
    public void capture_oneMinuteReadingsWithGap_sameAsFiveMinuteReadings() {
        seedMinutes(minute -> minute < 600 || minute >= 630);
        final String oneMinute = result().getCapturePercentage(true);
        new Delete().from(BgReading.class).execute();
        seedMinutes(minute -> minute % 5 == 0 && (minute < 600 || minute >= 630));

        final String fiveMinute = result().getCapturePercentage(true);

        assertThat(oneMinute).isEqualTo("Cap:98% (282/288)");
        assertThat(fiveMinute).isEqualTo(oneMinute);
    }

    /** Time stamps that are a few seconds off the minute do not take the capture past 100%. */
    @Test
    public void capture_oneMinuteReadingsWithJitter_notOverHundred() {
        seedMinutes(minute -> true, StatsResultFiveMinuteTest::curve, minute -> minute == 0 ? 0 : (((minute * 7919L) % 9) - 4) * 1000);

        final StatsResult result = result();

        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    /** Every minute of the day but with error values in part of it: the 5-minute readings they cover are lost. */
    @Test
    public void capture_oneMinuteErrorValues_costTheReadingsTheyCover() {
        // minutes 600 to 629 all error values: 6 5-minute readings with nothing counted
        seedMinutes(minute -> true, minute -> minute >= 600 && minute < 630 ? 12 : curve(minute));

        final StatsResult result = result();

        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:98% (282/288)");
    }

    /** No readings at all: nothing captured. */
    @Test
    public void capture_noReadings_isZero() {
        final StatsResult result = result();

        assertThat(result.getTotalReadings()).isEqualTo(0);
        assertThat(result.getCapturePercentage()).isEqualTo(0);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:0% (0/288)");
    }

    // ===== Helpers ===================================================================================================

    private static int formerCapturePercentage(final StatsResult result) {
        return (int) Math.round(result.getTotalReadings() * 100d / result.getPossibleCaptures());
    }

    private static double curve(final int minute) {
        return 140 + 60 * Math.sin(2 * Math.PI * minute / 180) + 25 * Math.sin(2 * Math.PI * minute / 47);
    }

    private StatsResult result() {
        return new StatsResult(prefs(), from, to);
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext());
    }

    private void seedMinutes(final IntPredicate present) {
        seedMinutes(present, StatsResultFiveMinuteTest::curve, minute -> 0);
    }

    private void seedMinutes(final IntPredicate present, final IntToDoubleFunction value) {
        seedMinutes(present, value, minute -> 0);
    }

    /** Stores a reading for every minute of the day that is present, with the value and the offset in ms from the minute. */
    private void seedMinutes(final IntPredicate present, final IntToDoubleFunction value, final IntToLongFunction offset) {
        ActiveAndroid.beginTransaction();
        try {
            for (int minute = 0; minute < DAY_MINUTES; minute++) {
                if (present.test(minute)) {
                    final BgReading reading = new BgReading();
                    reading.uuid = UUID.randomUUID().toString();
                    reading.timestamp = from + minute * MINUTE + offset.applyAsLong(minute);
                    reading.calculated_value = value.applyAsDouble(minute);
                    reading.raw_data = 100;
                    reading.save();
                }
            }
            ActiveAndroid.setTransactionSuccessful();
        } finally {
            ActiveAndroid.endTransaction();
        }
    }
}
