package com.eveningoutpost.dexdrip.models;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.google.common.truth.Truth.assertThat;

/**
 * Various tests for {@link Calibration} class
 *
 * @author asbjorn aarrestad - asbjorn@aarrestad.com 2018.03.
 */
public class CalibrationTest extends RobolectricTestWithConfig {

    @Test
    public void initialCalibration_raisingBg_OK() {
        // :: Setup
        // Add mock sensor
        Sensor mockSensor = new Sensor();
        mockSensor.started_at = System.currentTimeMillis() - (1000 * 60 * 20);
        mockSensor.uuid = UUID.randomUUID().toString();
        mockSensor.save();

        // Add mock bg readings
        addMockBgReading(125, 11, mockSensor);
        addMockBgReading(130, 6, mockSensor);
        addMockBgReading(135, 1, mockSensor);

        // :: Act
        Calibration.initialCalibration(140, 145, RuntimeEnvironment.application.getApplicationContext());

        // :: Verify
        List<Calibration> calibrations = Calibration.getCalibrationsForSensor(Sensor.currentSensor(), 3);
        assertThat(calibrations).hasSize(2);
        Calibration calibration1 = calibrations.get(0);
        assertThat(calibration1.bg).isWithin(0.01).of(145);
        assertThat(calibration1.raw_value).isWithin(0.01).of(135);
        assertThat(calibration1.slope).isWithin(0.001).of(1);
        assertThat(calibration1.intercept).isWithin(0.001).of(9.9);

        Calibration calibration2 = calibrations.get(1);
        assertThat(calibration2.bg).isWithin(0.01).of(140);
        assertThat(calibration2.raw_value).isWithin(0.01).of(130);
        assertThat(calibration2.slope).isWithin(0.001).of(1);
        assertThat(calibration2.intercept).isWithin(0.001).of(10);
    }

    @Test
    public void initialCalibration_fallingBg_OK() {
        // :: Setup
        // Add mock sensor
        Sensor mockSensor = new Sensor();
        mockSensor.started_at = System.currentTimeMillis() - (1000 * 60 * 20);
        mockSensor.uuid = UUID.randomUUID().toString();
        mockSensor.save();

        // Add mock bg readings
        addMockBgReading(135, 11, mockSensor);
        addMockBgReading(130, 6, mockSensor);
        addMockBgReading(125, 1, mockSensor);

        // :: Act
        Calibration.initialCalibration(145, 140, RuntimeEnvironment.application);

        // :: Verify
        List<Calibration> calibrations = Calibration.getCalibrationsForSensor(Sensor.currentSensor(), 3);
        assertThat(calibrations).hasSize(2);
        Calibration calibration1 = calibrations.get(0);
        assertThat(calibration1.bg).isWithin(0.01).of(145);
        assertThat(calibration1.raw_value).isWithin(0.01).of(130);
        assertThat(calibration1.slope).isWithin(0.001).of(1);
        assertThat(calibration1.intercept).isWithin(0.001).of(14.9);

        Calibration calibration2 = calibrations.get(1);
        assertThat(calibration2.bg).isWithin(0.01).of(140);
        assertThat(calibration2.raw_value).isWithin(0.01).of(125);
        assertThat(calibration2.slope).isWithin(0.001).of(1);
        assertThat(calibration2.intercept).isWithin(0.001).of(15);
    }

    /**
     * Characterization: create() reads units/history prefs via
     * PreferenceManager.getDefaultSharedPreferences() and returns null for out-of-range glucose.
     * Exercises the second PreferenceManager call site (distinct from initialCalibration above),
     * locking behaviour across the android.preference → androidx.preference import swap.
     */
    @Test
    public void create_returnsNullWhenGlucoseOutOfRange() {
        // :: Act
        Calibration calibration = Calibration.create(10000, 0, RuntimeEnvironment.application);

        // :: Verify
        assertThat(calibration).isNull();
    }

    /**
     * Regression: two calibrations saved in the same millisecond carry the same sensor age, which
     * made the weight of each one 0/0. The fit came out NaN, was stored as NULL and read back as
     * slope 0, and the calibration was invalidated. {@code initialCalibration} stamps both of its
     * calibrations in a loop and hits this whenever the two saves fall in one millisecond, about
     * every second run in a test; here the tie is forced.
     */
    @Test
    public void rawValueOverride_calibrationsOfEqualSensorAge_fitLineThroughBoth() {
        // :: Setup
        final Sensor mockSensor = new Sensor();
        final long now = System.currentTimeMillis();
        mockSensor.started_at = now - (1000 * 60 * 20);
        mockSensor.uuid = UUID.randomUUID().toString();
        mockSensor.save();

        final Calibration lowCalibration = addMockCalibration(mockSensor, now, 140, 130);
        addMockCalibration(mockSensor, now, 145, 135);

        // :: Act
        // Recalculates the fit through the code that every calibration goes through
        lowCalibration.rawValueOverride(130, RuntimeEnvironment.application);

        // :: Verify
        final List<Calibration> calibrations = Calibration.getCalibrationsForSensor(mockSensor, 3);
        assertThat(calibrations).hasSize(2);
        for (final Calibration calibration : calibrations) {
            assertThat(calibration.slope_confidence).isGreaterThan(0d);
            assertThat(calibration.sensor_confidence).isGreaterThan(0d);
        }
        // The fit is written to one of the two: with equal timestamps the database picks which
        final Calibration fitted = Collections.max(calibrations, Comparator.comparingDouble((Calibration c) -> c.slope));
        assertThat(fitted.slope).isWithin(0.001).of(1);
        assertThat(fitted.intercept).isWithin(0.001).of(10);
    }

    // ===== Internal Helpers ======================================================================

    private Calibration addMockCalibration(Sensor sensor, long timestamp, double bg, double raw) {
        final Calibration calibration = new Calibration();
        calibration.sensor = sensor;
        calibration.sensor_uuid = sensor.uuid;
        calibration.uuid = UUID.randomUUID().toString();
        calibration.timestamp = timestamp;
        calibration.sensor_age_at_time_of_estimation = timestamp - sensor.started_at;
        calibration.bg = bg;
        calibration.raw_value = raw;
        calibration.adjusted_raw_value = raw;
        calibration.estimate_raw_at_time_of_calibration = raw;
        calibration.slope_confidence = 0.5;
        calibration.sensor_confidence = 0.8;
        calibration.save();
        return calibration;
    }

    private void addMockBgReading(int raw_data, int minutes, Sensor sensor) {
        BgReading mockReading = new BgReading();
        mockReading.raw_data = raw_data;
        mockReading.timestamp = System.currentTimeMillis() - (1000 * 60 * minutes);
        mockReading.sensor = sensor;
        mockReading.age_adjusted_raw_value = raw_data + 0.1;
        mockReading.save();
    }
}
