package com.eveningoutpost.dexdrip.models;

import static com.google.common.truth.Truth.assertThat;

import com.activeandroid.query.Select;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Which readings {@link Calibration#adjustRecentBgReadings} recalculates after a calibration.
 * <p>
 * The count was of readings, 30 with "rewrite history": 2.5 hours at 5-minute readings but 30 minutes at
 * 1-minute ones. The readings are now chosen by the time that so many 5-minute readings span; with readings
 * 5 minutes apart nothing changes.
 */
public class CalibrationAdjustRecentReadingsTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;
    private static final long NEWEST = 1_700_000_000_000L;
    private static final double OLD_VALUE = 100;
    private static final double NEW_VALUE = 200; // age adjusted raw value 200 at slope 1 and intercept 0

    private Sensor sensor;
    private Calibration calibration;

    @Before
    public void startSensorWithCalibrations() {
        sensor = new Sensor();
        sensor.started_at = NEWEST - 10 * 24 * 60 * MINUTE;
        sensor.uuid = UUID.randomUUID().toString();
        sensor.save();
        // three calibrations: the readings are blended into the new calibration over the readings chosen
        for (int i = 0; i < 3; i++) {
            calibration = new Calibration();
            calibration.sensor = sensor;
            calibration.sensor_uuid = sensor.uuid;
            calibration.timestamp = NEWEST - (3 - i) * 60 * MINUTE;
            calibration.slope = 1;
            calibration.intercept = 0;
            calibration.slope_confidence = 0.5;
            calibration.sensor_confidence = 0.5;
            calibration.uuid = UUID.randomUUID().toString();
            calibration.save();
        }
    }

    /** Readings {@code spacing} apart, the newest at NEWEST, each a few seconds off the grid. */
    private void store(final int count, final long spacing) {
        for (int k = 0; k < count; k++) {
            final BgReading reading = new BgReading();
            reading.sensor = sensor;
            reading.calibration = calibration;
            reading.uuid = UUID.randomUUID().toString();
            reading.timestamp = NEWEST - k * spacing + (k == 0 ? 0 : ((k * 7) % 41 - 20) * 1000L);
            reading.raw_data = 150;
            reading.age_adjusted_raw_value = NEW_VALUE;
            reading.calculated_value = OLD_VALUE;
            reading.filtered_calculated_value = OLD_VALUE;
            reading.save();
        }
    }

    private static List<BgReading> newestFirst() {
        return new Select().from(BgReading.class).orderBy("timestamp desc").execute();
    }

    /** The blend a calibration gives: the newest reading takes the new value, each older one a little less of it. */
    private static double blended(final int index, final int count) {
        return ((NEW_VALUE * (count - index)) + (OLD_VALUE * index)) / count;
    }

    private static void assertRecalculated(final int count) {
        final List<BgReading> readings = newestFirst();
        for (int k = 0; k < readings.size(); k++) {
            if (k < count) {
                assertThat(readings.get(k).calculated_value).isWithin(1e-9).of(blended(k, count));
            } else {
                assertThat(readings.get(k).calculated_value).isEqualTo(OLD_VALUE);
            }
        }
    }

    // ===== The span ==================================================================================================

    @Test
    public void spanIsHalfAPeriodShortOfThePeriodsCounted() {
        assertThat(Calibration.adjustSpanMs(30)).isEqualTo(147 * MINUTE + 30_000);
        assertThat(Calibration.adjustSpanMs(5)).isEqualTo(22 * MINUTE + 30_000);
        assertThat(Calibration.adjustSpanMs(2)).isEqualTo(7 * MINUTE + 30_000);
    }

    @Test
    public void onlyReadingsWithinTheSpanOfTheNewestAreKept() {
        final List<BgReading> readings = new ArrayList<>();
        for (int age : new int[]{0, 1, 2, 3, 100, 101}) {
            final BgReading reading = new BgReading();
            reading.timestamp = NEWEST - age * MINUTE;
            readings.add(reading);
        }

        assertThat(Calibration.withinSpanOfNewest(readings, 3 * MINUTE + 1)).hasSize(4);
        assertThat(Calibration.withinSpanOfNewest(readings, 3 * MINUTE)).hasSize(3);
        assertThat(Calibration.withinSpanOfNewest(new ArrayList<>(), 3 * MINUTE)).isEmpty();
    }

    // ===== Readings 5 minutes apart: as before =======================================================================

    @Test
    public void thirtyReadingsFiveMinutesApartAreRecalculated() {
        store(40, 5 * MINUTE);

        Calibration.adjustRecentBgReadings(30);

        assertRecalculated(30);
    }

    @Test
    public void twoReadingsFiveMinutesApartAreRecalculated() {
        store(10, 5 * MINUTE);

        Calibration.adjustRecentBgReadings(2);

        assertRecalculated(2);
    }

    @Test
    public void fewerReadingsThanCountedAreAllRecalculated() {
        store(12, 5 * MINUTE);

        Calibration.adjustRecentBgReadings(30);

        assertRecalculated(12);
    }

    // ===== Readings a minute apart: the same time ====================================================================

    @Test
    public void aSpanOfOneMinuteReadingsCoversTheTimeThirtyFiveMinuteReadingsDo() {
        store(200, MINUTE);

        Calibration.adjustRecentBgReadings(30);

        // readings 0 to 147 minutes before the newest
        assertRecalculated(148);
    }

    @Test
    public void twoFiveMinuteReadingsAreEightOneMinuteReadings() {
        store(20, MINUTE);

        Calibration.adjustRecentBgReadings(2);

        assertRecalculated(8);
    }

    // ===== A gap in the readings =====================================================================================

    @Test
    public void readingsBeforeAGapLongerThanTheSpanAreLeftAlone() {
        store(3, 5 * MINUTE);
        // three hours before the newest and earlier: outside the span
        for (int k = 0; k < 5; k++) {
            final BgReading reading = new BgReading();
            reading.sensor = sensor;
            reading.calibration = calibration;
            reading.uuid = UUID.randomUUID().toString();
            reading.timestamp = NEWEST - 180 * MINUTE - k * 5 * MINUTE;
            reading.raw_data = 150;
            reading.age_adjusted_raw_value = NEW_VALUE;
            reading.calculated_value = OLD_VALUE;
            reading.filtered_calculated_value = OLD_VALUE;
            reading.save();
        }

        Calibration.adjustRecentBgReadings(30);

        assertRecalculated(3);
    }
}
