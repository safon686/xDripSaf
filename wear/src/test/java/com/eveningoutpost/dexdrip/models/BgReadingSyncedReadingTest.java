package com.eveningoutpost.dexdrip.models;

import com.activeandroid.query.Delete;
import com.activeandroid.query.Select;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static com.eveningoutpost.dexdrip.models.BgReading.SAME_SAMPLE_TOLERANCE_MS;
import static com.google.common.truth.Truth.assertThat;

/**
 * Which stored reading a reading synced from the phone stands for, if any
 * ({@link BgReading#getForSyncedReading}).
 * <p>
 * The watch used to take any stored reading within 3 minutes for the same one, so with a reading a minute
 * it kept about one row in three and gave the newest value an older time.
 */
public class BgReadingSyncedReadingTest extends RobolectricTestWithConfig {

    private static final long MINUTE = 60_000L;
    private static final long T0 = 1_700_000_000_000L;

    private Sensor sensor;

    @Before
    public void startSensor() {
        sensor = new Sensor();
        sensor.started_at = T0 - 24 * 60 * MINUTE;
        sensor.uuid = "sensor-uuid";
        sensor.save();
    }

    @After
    public void emptyTables() {
        new Delete().from(BgReading.class).execute();
        new Delete().from(Sensor.class).execute();
    }

    private BgReading store(final String uuid, final long timestamp) {
        final BgReading reading = new BgReading();
        reading.uuid = uuid;
        reading.timestamp = timestamp;
        reading.calculated_value = 100;
        reading.raw_data = 100;
        reading.sensor = sensor;
        reading.sensor_uuid = sensor.uuid;
        reading.save();
        return reading;
    }

    @Test
    public void readingAMinuteLaterIsANewReading() {
        store("a", T0);

        assertThat(BgReading.getForSyncedReading("b", T0 + MINUTE)).isNull();
    }

    @Test
    public void readingAMinuteEarlierIsANewReading() {
        store("b", T0 + MINUTE);

        assertThat(BgReading.getForSyncedReading("a", T0)).isNull();
    }

    @Test
    public void everyReadingOfAOneMinuteRunIsItsOwnReading() {
        // each reading arrives after the one before it was stored, as they do from the phone
        for (int i = 0; i < 10; i++) {
            final long timestamp = T0 + i * MINUTE;
            assertThat(BgReading.getForSyncedReading("uuid-" + i, timestamp)).isNull();
            store("uuid-" + i, timestamp);
        }
        assertThat(new Select().from(BgReading.class).count()).isEqualTo(10);
    }

    @Test
    public void readingFiveMinutesLaterIsANewReading() {
        store("a", T0);

        assertThat(BgReading.getForSyncedReading("b", T0 + 5 * MINUTE)).isNull();
    }

    @Test
    public void sameUuidIsTheStoredReadingWhateverItsTime() {
        final BgReading stored = store("a", T0);

        assertThat(BgReading.getForSyncedReading("a", T0).getId()).isEqualTo(stored.getId());
        assertThat(BgReading.getForSyncedReading("a", T0 + 10 * MINUTE).getId()).isEqualTo(stored.getId());
    }

    @Test
    public void sameUuidWinsOverANearerReading() {
        final BgReading stored = store("a", T0);
        store("b", T0 + MINUTE);

        assertThat(BgReading.getForSyncedReading("a", T0 + MINUTE).getId()).isEqualTo(stored.getId());
    }

    @Test
    public void sameTimeUnderAnotherUuidIsTheStoredReading() {
        final BgReading stored = store("a", T0);

        assertThat(BgReading.getForSyncedReading("watch-made", T0).getId()).isEqualTo(stored.getId());
        assertThat(BgReading.getForSyncedReading(null, T0).getId()).isEqualTo(stored.getId());
    }

    @Test
    public void sameSampleSecondsApartIsTheStoredReading() {
        final BgReading stored = store("a", T0);

        assertThat(BgReading.getForSyncedReading("watch-made", T0 + SAME_SAMPLE_TOLERANCE_MS - 1).getId())
                .isEqualTo(stored.getId());
        assertThat(BgReading.getForSyncedReading("watch-made", T0 - SAME_SAMPLE_TOLERANCE_MS + 1).getId())
                .isEqualTo(stored.getId());
        assertThat(BgReading.getForSyncedReading("watch-made", T0 + SAME_SAMPLE_TOLERANCE_MS)).isNull();
    }

    @Test
    public void theNearestReadingIsTheMatch() {
        store("a", T0);
        final BgReading nearer = store("b", T0 + MINUTE);

        assertThat(BgReading.getForSyncedReading("other", T0 + MINUTE - 5_000).getId()).isEqualTo(nearer.getId());
    }

    @Test
    public void readingOfAOneMinuteSourceAtItsWorstJitterIsANewReading() {
        // 10 s early and 10 s late on either side of a 60 s spacing leaves 40 s between two readings
        store("a", T0);

        assertThat(BgReading.getForSyncedReading("b", T0 + MINUTE - 20_000)).isNull();
    }

    @Test
    public void nothingMatchesWithoutAReading() {
        assertThat(BgReading.getForSyncedReading("a", T0)).isNull();
    }
}
