package com.eveningoutpost.dexdrip;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;

import com.activeandroid.query.Delete;
import com.activeandroid.query.Select;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.Calibration;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.google.android.gms.wearable.DataMap;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * What the watch stores when the phone syncs readings to it ({@code ListenerService.syncBgData}).
 * <p>
 * Readings a minute apart each get their own row with their own time; a reading that is sent again
 * updates its row instead of adding one; readings five minutes apart behave as they always did.
 */
public class ListenerServiceSyncBgDataTest extends RobolectricTestWithConfig {

    private static final long MINUTE = 60_000L;
    private static final String CALIBRATION_UUID = "calibration-uuid";

    private long start;
    private ListenerService service;

    @Before
    public void startSensorAndCalibration() {
        // a whole second, so that times written as a double and read back stay exact
        start = (System.currentTimeMillis() / 1000) * 1000 - 120 * MINUTE;
        final Sensor sensor = new Sensor();
        sensor.started_at = start - 60 * MINUTE;
        sensor.uuid = "sensor-uuid";
        sensor.save();
        final Calibration calibration = new Calibration();
        calibration.uuid = CALIBRATION_UUID;
        calibration.sensor = sensor;
        calibration.sensor_uuid = sensor.uuid;
        calibration.timestamp = start - 30 * MINUTE;
        calibration.save();
        service = Robolectric.buildService(ListenerService.class).get();
    }

    @After
    public void emptyTables() {
        new Delete().from(BgReading.class).execute();
        new Delete().from(Calibration.class).execute();
        new Delete().from(Sensor.class).execute();
    }

    private static BgReading reading(final String uuid, final long timestamp, final double value) {
        final BgReading reading = new BgReading();
        reading.uuid = uuid;
        reading.timestamp = timestamp;
        reading.calculated_value = value;
        reading.raw_data = value;
        reading.calibration_uuid = CALIBRATION_UUID;
        return reading;
    }

    /** Syncs the readings to the watch the way the phone sends them: one JSON record each. */
    private void sync(final BgReading... readings) throws Exception {
        final ArrayList<DataMap> entries = new ArrayList<>();
        for (final BgReading reading : readings) {
            final DataMap entry = new DataMap();
            entry.putString("bgs", reading.toS());
            entry.putString("calibrationUuid", CALIBRATION_UUID);
            entries.add(entry);
        }
        final DataMap dataMap = new DataMap();
        dataMap.putInt("battery", 50);
        dataMap.putDataMapArrayList("entries", entries);

        final Method syncBgData = ListenerService.class.getDeclaredMethod("syncBgData", DataMap.class, Context.class);
        syncBgData.setAccessible(true);
        syncBgData.invoke(service, dataMap, RuntimeEnvironment.getApplication());
    }

    private static List<BgReading> stored() {
        return new Select().from(BgReading.class).orderBy("timestamp asc").execute();
    }

    @Test
    public void readingsAMinuteApartAreAllStoredWithTheirOwnTime() throws Exception {
        final int count = 10;
        final BgReading[] readings = new BgReading[count];
        for (int i = 0; i < count; i++) {
            readings[i] = reading("uuid-" + i, start + i * MINUTE, 100 + i);
        }

        sync(readings);

        final List<BgReading> rows = stored();
        assertThat(rows).hasSize(count);
        for (int i = 0; i < count; i++) {
            assertThat(rows.get(i).timestamp).isEqualTo(start + i * MINUTE);
            assertThat(rows.get(i).calculated_value).isEqualTo(100.0 + i);
        }
    }

    @Test
    public void readingsAMinuteApartAreStoredOneByOneAsTheyArrive() throws Exception {
        for (int i = 0; i < 6; i++) {
            sync(reading("uuid-" + i, start + i * MINUTE, 100 + i));
        }

        final List<BgReading> rows = stored();
        assertThat(rows).hasSize(6);
        // the newest value carries the newest time
        assertThat(rows.get(5).timestamp).isEqualTo(start + 5 * MINUTE);
        assertThat(rows.get(5).calculated_value).isEqualTo(105.0);
    }

    @Test
    public void aReadingSentAgainUpdatesItsRowOnly() throws Exception {
        sync(reading("uuid-0", start, 100), reading("uuid-1", start + MINUTE, 101));

        // the phone recalculated the second one and sends it again
        sync(reading("uuid-1", start + MINUTE, 150));

        final List<BgReading> rows = stored();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).calculated_value).isEqualTo(100.0);
        assertThat(rows.get(1).timestamp).isEqualTo(start + MINUTE);
        assertThat(rows.get(1).calculated_value).isEqualTo(150.0);
    }

    @Test
    public void aReadingSentAgainWithoutItsUuidUpdatesTheRowAtThatTime() throws Exception {
        sync(reading("uuid-0", start, 100), reading("uuid-1", start + MINUTE, 101));

        sync(reading("other-uuid", start + MINUTE, 150));

        final List<BgReading> rows = stored();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).calculated_value).isEqualTo(100.0);
        assertThat(rows.get(1).uuid).isEqualTo("uuid-1");
        assertThat(rows.get(1).calculated_value).isEqualTo(150.0);
    }

    @Test
    public void readingsFiveMinutesApartAreStoredAndUpdatedAsBefore() throws Exception {
        sync(reading("uuid-0", start, 100), reading("uuid-5", start + 5 * MINUTE, 105),
                reading("uuid-10", start + 10 * MINUTE, 110));
        sync(reading("uuid-5", start + 5 * MINUTE, 155));

        final List<BgReading> rows = stored();
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).calculated_value).isEqualTo(100.0);
        assertThat(rows.get(1).calculated_value).isEqualTo(155.0);
        assertThat(rows.get(2).calculated_value).isEqualTo(110.0);
    }
}
