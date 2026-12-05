package com.eveningoutpost.dexdrip.tables;

import android.app.ActionBar;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.IntToLongFunction;

import static com.google.common.truth.Truth.assertThat;

/**
 * Tests the summary {@link BgReadingTable} shows of the last 24 hours: the number of readings, and the 5-minute
 * readings that are missing, which does not depend on how often the readings come.
 * <p>
 * Whatever the readings, the missing count has been one short of what is missing: the first reading starts the
 * count, so complete data shows -1. The tests keep that, so that 5-minute readings show what they showed before.
 */
public class BgReadingTableMissingTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;

    private long now;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        BgReading.deleteALL();
        now = JoH.tsl();
    }

    // ===== Missing readings ==========================================================================================

    /** Complete 5-minute readings show what they always showed. */
    @Test
    public void subtitle_completeFiveMinuteReadings_showsTheCountOfBefore() {
        // :: Setup
        seedMinutesBack(minute -> minute % 5 == 0);

        // :: Act
        final String subtitle = subtitleAfterResume(1);

        // :: Verify
        assertThat(subtitle).isEqualTo("288 in 24h, bf:0% mis:-1");
    }

    /** 5-minute readings with some missing: the number missing is what the earlier calculation gave. */
    @Test
    public void subtitle_fiveMinuteReadingsWithGaps_showsTheCountOfBefore() {
        // :: Setup
        seedMinutesBack(minute -> minute % 5 == 0 && minute % 50 != 15);

        // :: Act
        final String subtitle = subtitleAfterResume(1);

        // :: Verify
        // 29 of the 288 readings are missing, and the earlier calculation (287 intervals less 259 readings) gave 28
        assertThat(subtitle).isEqualTo("259 in 24h, bf:0% mis:28");
    }

    /** Complete 5-minute readings a few seconds either side of the boundaries of 5-minute slots show the same. */
    @Test
    public void subtitle_completeFiveMinuteReadingsStraddlingSlotBoundaries_showsTheCountOfBefore() {
        // :: Setup
        // the oldest reading is 3 s late and the one after it 3 s early, and so on: pairs of readings fall in the
        // same slot, the slots beginning at the oldest reading
        seedMinutesBack(minute -> minute % 5 == 0, minute -> (minute / 5) % 2 == 1 ? 3_000 : -3_000);

        // :: Act
        final String subtitle = subtitleAfterResume(1);

        // :: Verify
        assertThat(subtitle).isEqualTo("288 in 24h, bf:0% mis:-1");
    }

    /** Complete 1-minute readings show the same missing count as complete 5-minute readings. */
    @Test
    public void subtitle_completeOneMinuteReadings_sameMissingCountAsFiveMinuteReadings() {
        // :: Setup
        seedMinutesBack(minute -> true);

        // :: Act
        final String subtitle = subtitleAfterResume(1);

        // :: Verify
        assertThat(subtitle).isEqualTo("1439 in 24h, bf:0% mis:-1");
    }

    /** 1-minute readings with a gap of half an hour: the 5-minute readings that are missing are counted, not the minutes. */
    @Test
    public void subtitle_oneMinuteReadingsWithGap_countsTheFiveMinuteReadingsMissing() {
        // :: Setup
        seedMinutesBack(minute -> minute < 600 || minute >= 630);

        // :: Act
        final String subtitle = subtitleAfterResume(1);

        // :: Verify
        // the same as 5-minute readings with the 6 readings of the half hour gone: 287 expected less 282 left
        assertThat(subtitle).isEqualTo("1409 in 24h, bf:0% mis:5");
    }

    /** Opening the table again does not count the same readings twice. */
    @Test
    public void subtitle_resumedTwice_countsEachReadingOnce() {
        // :: Setup
        seedMinutesBack(minute -> minute % 5 == 0);

        // :: Act
        final String subtitle = subtitleAfterResume(2);

        // :: Verify
        assertThat(subtitle).isEqualTo("288 in 24h, bf:0% mis:-1");
    }

    // ===== Helpers ===================================================================================================

    private String subtitleAfterResume(final int times) {
        final ActivityController<BgReadingTable> controller = Robolectric.buildActivity(BgReadingTable.class).create().start();
        for (int i = 0; i < times; i++) {
            controller.resume();
            controller.pause();
        }
        final ActionBar actionBar = controller.get().getActionBar();
        assertThat(actionBar).isNotNull();
        return actionBar.getSubtitle().toString();
    }

    private void seedMinutesBack(final IntPredicate present) {
        seedMinutesBack(present, minute -> 0);
    }

    /**
     * Stores a reading for every minute back from 30 seconds ago that is present, minute 0 being that one, with the
     * offset in ms from the minute.
     */
    private void seedMinutesBack(final IntPredicate present, final IntToLongFunction offset) {
        final Sensor sensor = Sensor.create(now - 2 * Constants.DAY_IN_MS);
        ActiveAndroid.beginTransaction();
        try {
            for (int minute = 0; minute < 24 * 60 - 1; minute++) {
                if (present.test(minute)) {
                    final BgReading reading = new BgReading();
                    reading.uuid = UUID.randomUUID().toString();
                    reading.sensor = sensor;
                    reading.sensor_uuid = sensor.uuid;
                    reading.calculated_value = 120;
                    reading.raw_data = 120;
                    reading.timestamp = now - 30_000 - minute * MINUTE + offset.applyAsLong(minute);
                    reading.save();
                }
            }
            ActiveAndroid.setTransactionSuccessful();
        } finally {
            ActiveAndroid.endTransaction();
        }
    }
}
