package com.eveningoutpost.dexdrip;

import com.activeandroid.query.Select;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.Calibration;
import com.eveningoutpost.dexdrip.models.GlucoseData;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.utils.DexCollectionType;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.google.common.truth.Truth.assertThat;

/**
 * Tests that the history from a Libre sensor is stored at 5 minutes, whatever the live sample period is: the
 * history is interpolated, so at the live period of 1 minute it would otherwise make five times as many
 * readings that were never measured.
 */
public class LibreAlarmReceiverHistoryTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;

    private MockedStatic<DexCollectionType> collectionType;
    private long start;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        BgReading.deleteALL();
        start = ((System.currentTimeMillis() / MINUTE) * MINUTE) - 3 * Constants.HOUR_IN_MS;
    }

    @After
    public void tearDown() {
        if (collectionType != null) {
            collectionType.close();
        }
    }

    // ===== Readings from the history =================================================================================

    /** At a live period of 5 minutes the history is stored every 5 minutes. */
    @Test
    public void insertFromHistory_livePeriodFiveMinutes_storesEveryFiveMinutes() {
        // :: Setup
        setLivePeriod(MINUTE * 5);

        // :: Act
        LibreAlarmReceiver.insertFromHistory(history(), false);

        // :: Verify
        assertEveryFiveMinutes(storedReadings(), 13);
    }

    /** At a live period of 1 minute the history is still stored every 5 minutes. */
    @Test
    public void insertFromHistory_livePeriodOneMinute_storesEveryFiveMinutes() {
        // :: Setup
        setLivePeriod(MINUTE);

        // :: Act
        LibreAlarmReceiver.insertFromHistory(history(), false);

        // :: Verify
        assertEveryFiveMinutes(storedReadings(), 13);
    }

    /** The same holds when the raw values are what is stored. */
    @Test
    public void insertFromHistory_livePeriodOneMinute_rawValuesStoredEveryFiveMinutes() {
        // :: Setup
        setLivePeriod(MINUTE);
        addCalibration(Sensor.create(start - Constants.HOUR_IN_MS));

        // :: Act
        LibreAlarmReceiver.insertFromHistory(history(), true);

        // :: Verify
        assertEveryFiveMinutes(storedReadings(), 13);
    }

    /** Where live 1-minute readings are missing, the history fills the hole every 5 minutes and leaves the readings alone. */
    @Test
    public void insertFromHistory_livePeriodOneMinute_fillsAHoleEveryFiveMinutes() {
        // :: Setup
        setLivePeriod(MINUTE);
        for (int minute = 0; minute <= 60; minute++) {
            if (minute < 20 || minute > 40) {
                BgReading.bgReadingInsertFromInt(120, start + minute * MINUTE, MINUTE / 2, false, "live");
            }
        }
        assertThat(storedReadings()).hasSize(40);

        // :: Act
        LibreAlarmReceiver.insertFromHistory(history(), false);

        // :: Verify
        final List<BgReading> readings = storedReadings();
        assertThat(readings).hasSize(43);
        for (final BgReading reading : readings) {
            final long minute = (reading.timestamp - start) / MINUTE;
            if (minute >= 20 && minute <= 40) {
                assertThat(minute % 5).isEqualTo(0);
                assertThat(reading.source_info).isEqualTo(LibreAlarmReceiver.LIBRE_SOURCE_INFO);
            }
        }
    }

    // ===== Helpers ===================================================================================================

    /** Makes the collection type give this live sample period; the history must not depend on it. */
    private void setLivePeriod(final long period) {
        collectionType = Mockito.mockStatic(DexCollectionType.class, Mockito.CALLS_REAL_METHODS);
        collectionType.when(DexCollectionType::getCurrentSamplePeriod).thenReturn(period);
        collectionType.when(DexCollectionType::getCurrentDeduplicationPeriod).thenReturn(period - period / 6);
    }

    private void addCalibration(final Sensor sensor) {
        final Calibration calibration = new Calibration();
        calibration.sensor = sensor;
        calibration.sensor_uuid = sensor.uuid;
        calibration.uuid = UUID.randomUUID().toString();
        calibration.timestamp = start - MINUTE;
        calibration.slope = 1;
        calibration.intercept = 0;
        calibration.slope_confidence = 0.5;
        calibration.sensor_confidence = 0.8;
        calibration.save();
    }

    /** What a Libre sensor sends as its history: a value every 15 minutes for an hour, as LibreReceiver passes it on. */
    private List<GlucoseData> history() {
        final int[] values = {100, 130, 160, 140, 110};
        final List<GlucoseData> history = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            final GlucoseData data = new GlucoseData(values[i], start + i * 15 * MINUTE);
            data.glucoseLevel = data.glucoseLevelRaw;
            history.add(data);
        }
        return history;
    }

    private static List<BgReading> storedReadings() {
        return new Select().from(BgReading.class).orderBy("timestamp asc").execute();
    }

    private static void assertEveryFiveMinutes(final List<BgReading> readings, final int expectedCount) {
        assertThat(readings).hasSize(expectedCount);
        for (int i = 1; i < readings.size(); i++) {
            assertThat(readings.get(i).timestamp - readings.get(i - 1).timestamp).isEqualTo(5 * MINUTE);
        }
    }
}
