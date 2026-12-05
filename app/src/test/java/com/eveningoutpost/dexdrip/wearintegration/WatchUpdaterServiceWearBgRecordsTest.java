package com.eveningoutpost.dexdrip.wearintegration;

import static com.google.common.truth.Truth.assertThat;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.Calibration;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.google.android.gms.wearable.DataMap;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * How many readings {@link WatchUpdaterService} puts in the one Data Layer item that carries readings to the
 * watch's database. After a calibration at one reading a minute there are more than the item can take, and
 * the watch gets the newest ones.
 */
public class WatchUpdaterServiceWearBgRecordsTest extends RobolectricTestWithConfig {

    private static final long NOW = 1_700_000_000_000L;

    private static BgReading reading(final long timestamp) {
        final BgReading bg = new BgReading();
        bg.uuid = UUID.randomUUID().toString();
        bg.timestamp = timestamp;
        bg.calculated_value = 123.456;
        bg.filtered_calculated_value = 123.456;
        bg.raw_data = 16890.5;
        bg.filtered_data = 16890.5;
        bg.age_adjusted_raw_value = 16890.5;
        bg.calculated_value_slope = -0.01234567;
        bg.a = 0.0001234;
        bg.b = -0.123;
        bg.c = 123.456;
        bg.ra = 0.0001234;
        bg.rb = -0.123;
        bg.rc = 123.456;
        bg.calibration_uuid = UUID.randomUUID().toString();
        bg.sensor_uuid = UUID.randomUUID().toString();
        bg.noise = "1";
        bg.dg_delta_name = "Flat";
        bg.source_info = "Libre2 Native";
        return bg;
    }

    /** Readings a minute apart, oldest first, as the upload queue holds them. */
    private static List<BgReading> oldestFirst(final int count) {
        final List<BgReading> readings = new ArrayList<>();
        for (int k = count - 1; k >= 0; k--) {
            readings.add(reading(NOW - k * Constants.MINUTE_IN_MS));
        }
        return readings;
    }

    @Test
    public void aShortListIsSentAsItIs() {
        final List<BgReading> readings = oldestFirst(WatchUpdaterService.WEAR_BG_MAX_RECORDS);

        assertThat(WatchUpdaterService.newestOf(readings, WatchUpdaterService.WEAR_BG_MAX_RECORDS)).isSameInstanceAs(readings);
    }

    @Test
    public void aLongListKeepsTheNewestReadings() {
        final List<BgReading> readings = oldestFirst(148);

        final List<BgReading> sent = WatchUpdaterService.newestOf(readings, WatchUpdaterService.WEAR_BG_MAX_RECORDS);

        assertThat(sent).hasSize(WatchUpdaterService.WEAR_BG_MAX_RECORDS);
        for (final BgReading bg : sent) {
            // readings 0 to 89 minutes before the newest
            assertThat(NOW - bg.timestamp).isLessThan(WatchUpdaterService.WEAR_BG_MAX_RECORDS * Constants.MINUTE_IN_MS);
        }
        assertThat(readings).hasSize(148); // the caller's list is left alone
    }

    @Test
    public void theNewestAreKeptWhateverTheOrderOfTheList() {
        final List<BgReading> newestFirst = oldestFirst(148);
        Collections.reverse(newestFirst);

        final List<BgReading> sent = WatchUpdaterService.newestOf(newestFirst, WatchUpdaterService.WEAR_BG_MAX_RECORDS);

        assertThat(sent).hasSize(WatchUpdaterService.WEAR_BG_MAX_RECORDS);
        for (final BgReading bg : sent) {
            assertThat(NOW - bg.timestamp).isLessThan(WatchUpdaterService.WEAR_BG_MAX_RECORDS * Constants.MINUTE_IN_MS);
        }
    }

    @Test
    public void everyReadingTheCalibrationRewriteGivesAtFiveMinutesStillGoes() {
        // 30 readings 5 minutes apart, which "rewrite history" recalculates, are well within the bound
        assertThat(WatchUpdaterService.WEAR_BG_MAX_RECORDS).isAtLeast(30);
        assertThat(Calibration.adjustSpanMs(30) / (5 * Constants.MINUTE_IN_MS) + 1).isAtMost((long) WatchUpdaterService.WEAR_BG_MAX_RECORDS);
    }

    @Test
    public void theItemWithTheMostReadingsIsUnderSeventyKilobytes() {
        final List<BgReading> readings = WatchUpdaterService.newestOf(oldestFirst(200), WatchUpdaterService.WEAR_BG_MAX_RECORDS);

        // the item as sendWearBgData builds it: the last reading and the list of the readings
        final DataMap entries = WatchUpdaterService.dataMap(reading(NOW));
        final ArrayList<DataMap> dataMaps = new ArrayList<>();
        for (final BgReading bg : readings) {
            dataMaps.add(WatchUpdaterService.dataMap(bg));
        }
        entries.putLong("time", NOW);
        entries.putInt("battery", 100);
        entries.putDataMapArrayList("entries", dataMaps);

        assertThat(entries.toByteArray().length).isLessThan(70_000);
    }
}
