package com.eveningoutpost.dexdrip.stats;

import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import java.text.DecimalFormat;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.IntToDoubleFunction;
import java.util.function.IntToLongFunction;

import static com.google.common.truth.Truth.assertThat;

/**
 * Tests that {@link StatsResult} gives the numbers of 5-minute readings whatever the live sample period was:
 * with readings 5 minutes apart the capture and the glucose variability index are what they were before, and
 * the same curve in readings 1 minute apart, or partly so, gives the same or a comparable result.
 */
public class StatsResultFiveMinuteTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;
    private static final int DAY_MINUTES = 24 * 60;
    private static final DecimalFormat TWO_DECIMALS = new DecimalFormat("#.00");

    private long from;
    private long to;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        BgReading.deleteALL();
        prefs().edit().clear().putString("units", "mgdl").putString("highValue", "170").putString("lowValue", "70").commit();
        from = (System.currentTimeMillis() / MINUTE) * MINUTE - 2 * Constants.DAY_IN_MS;
        to = from + Constants.DAY_IN_MS;
    }

    // ===== Capture with readings 5 minutes apart =====================================================================

    /** A full day of 5-minute readings is 100% captured, as before. */
    @Test
    public void capture_fiveMinuteReadings_fullDay() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getPossibleCaptures()).isEqualTo(288);
        assertThat(result.getTotalReadings()).isEqualTo(288);
        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
    }

    /** Missing 5-minute readings lower the capture by what the earlier formula gave. */
    @Test
    public void capture_fiveMinuteReadingsWithGaps_sameAsTheEarlierFormula() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0 && minute % 50 != 15);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getTotalReadings()).isEqualTo(288 - 29);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:90% (259/288)");
    }

    /** Readings that are not counted in the ranges, such as error values, are not captured. */
    @Test
    public void capture_errorValues_doNotCount() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0, minute -> minute % 50 == 15 ? 12 : curve(minute));

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getTotalReadings()).isEqualTo(288 - 29);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
    }

    /**
     * Complete 5-minute readings a few seconds either side of the boundaries of 5-minute slots, which begin at the
     * start of the window, are 100% captured: the readings are counted, not the slots that hold one.
     */
    @Test
    public void capture_fiveMinuteReadingsStraddlingSlotBoundaries_sameAsTheEarlierFormula() {
        // :: Setup
        // 3 s past a boundary, then 3 s before the next one: pairs of readings fall in the same slot
        seedMinutes(minute -> minute % 5 == 0, StatsResultFiveMinuteTest::curve, minute -> (minute / 5) % 2 == 0 ? 3_000 : -3_000);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getTotalReadings()).isEqualTo(288);
        assertThat(result.getCapturePercentage()).isEqualTo(formerCapturePercentage(result));
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    // ===== Capture with readings 1 minute apart ======================================================================

    /** A full day of 1-minute readings is 100% captured, not five times that. */
    @Test
    public void capture_oneMinuteReadings_fullDay() {
        // :: Setup
        seedMinutes(minute -> true);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getTotalReadings()).isEqualTo(DAY_MINUTES);
        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    /** A gap in 1-minute readings costs the 5-minute readings it covers, the same as in 5-minute readings. */
    @Test
    public void capture_oneMinuteReadingsWithGap_sameAsFiveMinuteReadings() {
        // :: Setup
        seedMinutes(minute -> minute < 600 || minute >= 630);
        final String oneMinute = result().getCapturePercentage(true);
        BgReading.deleteALL();
        seedMinutes(minute -> minute % 5 == 0 && (minute < 600 || minute >= 630));

        // :: Act
        final String fiveMinute = result().getCapturePercentage(true);

        // :: Verify
        assertThat(oneMinute).isEqualTo("Cap:98% (282/288)");
        assertThat(fiveMinute).isEqualTo(oneMinute);
    }

    /** Time stamps that are a few seconds off the minute do not take the capture past 100%. */
    @Test
    public void capture_oneMinuteReadingsWithJitter_notOverHundred() {
        // :: Setup
        seedMinutes(minute -> true, StatsResultFiveMinuteTest::curve, minute -> minute == 0 ? 0 : (((minute * 7919L) % 9) - 4) * 1000);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getCapturePercentage()).isEqualTo(100);
    }

    /** A source that changed from 5-minute to 1-minute readings in the middle of the window is 100% captured. */
    @Test
    public void capture_changeFromFiveToOneMinute_fullDay() {
        // :: Setup
        seedMinutes(minute -> minute >= 720 || minute % 5 == 0);

        // :: Act
        final StatsResult result = result();

        // :: Verify
        assertThat(result.getCapturePercentage()).isEqualTo(100);
        assertThat(result.getCapturePercentage(true)).isEqualTo("Cap:100% (288/288)");
    }

    // ===== Glucose variability index =================================================================================

    /** With 5-minute readings the index and the score are those of the formula as it was. */
    @Test
    public void gvi_fiveMinuteReadings_sameAsTheEarlierFormula() {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final StatsResult result = result();

        // :: Act
        final String gvi = result.getGVI();

        // :: Verify
        assertThat(gvi).isEqualTo(formerGviLine(result, valuesOf(minute -> minute % 5 == 0)));
    }

    /** With 5-minute readings that have gaps and in the order they were stored, nothing is left out. */
    @Test
    public void gvi_fiveMinuteReadingsWithGaps_sameAsTheEarlierFormula() {
        // :: Setup
        final IntPredicate present = minute -> minute % 5 == 0 && minute % 50 != 15 && minute % 70 != 5;
        seedMinutes(present);
        final StatsResult result = result();

        // :: Act
        final String gvi = result.getGVI();

        // :: Verify
        assertThat(gvi).isEqualTo(formerGviLine(result, valuesOf(present)));
    }

    /** The same curve in 1-minute readings gives the same index, which the earlier formula could not. */
    @Test
    public void gvi_oneMinuteReadings_sameAsFiveMinuteReadingsOfTheCurve() throws ParseException {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final StatsResult fiveMinute = result();
        final double fiveMinuteGvi = parseGvi(fiveMinute.getGVI());
        final double fiveMinutePgs = parsePgs(fiveMinute.getGVI());
        BgReading.deleteALL();
        seedMinutes(minute -> true);
        final StatsResult oneMinute = result();

        // :: Act
        final String gvi = oneMinute.getGVI();

        // :: Verify
        assertThat(parseGvi(gvi)).isEqualTo(fiveMinuteGvi);
        assertThat(parsePgs(gvi)).isWithin(fiveMinutePgs * 0.05).of(fiveMinutePgs);
        // the formula as it was, on every minute, is far off
        final double former = formerGvi(valuesOf(minute -> true));
        assertThat(Math.abs(former - fiveMinuteGvi)).isGreaterThan(0.5);
    }

    /** Time stamps that are a few seconds off the minute still give the index of the 5-minute readings. */
    @Test
    public void gvi_oneMinuteReadingsWithJitter_sameAsFiveMinuteReadingsOfTheCurve() throws ParseException {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final double fiveMinuteGvi = parseGvi(result().getGVI());
        BgReading.deleteALL();
        seedMinutes(minute -> true, StatsResultFiveMinuteTest::curve, minute -> minute == 0 ? 0 : (((minute * 7919L) % 9) - 4) * 1000);

        // :: Act
        final double gvi = parseGvi(result().getGVI());

        // :: Verify
        assertThat(gvi).isEqualTo(fiveMinuteGvi);
    }

    /** A source that changed from 5-minute to 1-minute readings gives the index of 5-minute readings throughout. */
    @Test
    public void gvi_changeFromFiveToOneMinute_sameAsFiveMinuteReadingsOfTheCurve() throws ParseException {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final double fiveMinuteGvi = parseGvi(result().getGVI());
        BgReading.deleteALL();
        seedMinutes(minute -> minute >= 720 || minute % 5 == 0);

        // :: Act
        final double gvi = parseGvi(result().getGVI());

        // :: Verify
        assertThat(gvi).isEqualTo(fiveMinuteGvi);
    }

    /** With no readings there is nothing to calculate. */
    @Test
    public void gvi_noReadings_showsNothing() {
        // :: Act
        final String gvi = result().getGVI();

        // :: Verify
        assertThat(gvi).isEqualTo("gvi:?");
    }

    // ===== The earlier calculations ==================================================================================

    /** The capture as it was calculated before: readings over possible captures. */
    private static int formerCapturePercentage(final StatsResult result) {
        return (int) Math.round(result.getTotalReadings() * 100d / result.getPossibleCaptures());
    }

    /** The index as it was calculated before, over the given values in the order they are stored. */
    private static double formerGvi(final double[] values) {
        double first = values[0];
        double last = first;
        double total = 0;
        for (int i = 1; i < values.length; i++) {
            total += Math.sqrt(25 + Math.pow(values[i] - last, 2));
            last = values[i];
        }
        final double ideal = Math.sqrt(Math.pow(values.length * 5, 2) + Math.pow(Math.abs(last - first), 2));
        return (total / ideal * 100) / 100;
    }

    /** The index and the score as they were calculated before, formatted as the result shows them. */
    private static String formerGviLine(final StatsResult result, final double[] values) {
        final double gvi = formerGvi(values);
        double sum = 0;
        for (final double value : values) {
            sum += value;
        }
        final double mean = Math.floor(sum / values.length);
        final double normalPercent = result.getIn() * 100 / result.getTotalReadings();
        final double pgs = (gvi * mean * (1 - normalPercent / 100.0) * 100) / 100;
        return "gvi:" + TWO_DECIMALS.format(gvi) + " pgs:" + TWO_DECIMALS.format(pgs);
    }

    private static double parseGvi(final String line) throws ParseException {
        return TWO_DECIMALS.parse(line.substring("gvi:".length(), line.indexOf(" pgs:"))).doubleValue();
    }

    private static double parsePgs(final String line) throws ParseException {
        return TWO_DECIMALS.parse(line.substring(line.indexOf(" pgs:") + " pgs:".length())).doubleValue();
    }

    // ===== Helpers ===================================================================================================

    /** One day of a curve that goes below, in and above the range, evaluated at a minute of the window. */
    private static double curve(final int minute) {
        return 140 + 60 * Math.sin(2 * Math.PI * minute / 180) + 25 * Math.sin(2 * Math.PI * minute / 47);
    }

    private StatsResult result() {
        return new StatsResult(prefs(), from, to);
    }

    private SharedPreferences prefs() {
        return PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext());
    }

    private static double[] valuesOf(final IntPredicate present) {
        final List<Double> values = new ArrayList<>();
        for (int minute = 0; minute < DAY_MINUTES; minute++) {
            if (present.test(minute)) {
                values.add(curve(minute));
            }
        }
        return values.stream().mapToDouble(Double::doubleValue).toArray();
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
                    reading.calculated_value = value.applyAsDouble(minute);
                    reading.raw_data = reading.calculated_value;
                    reading.timestamp = from + minute * MINUTE + offset.applyAsLong(minute);
                    reading.save();
                }
            }
            ActiveAndroid.setTransactionSuccessful();
        } finally {
            ActiveAndroid.endTransaction();
        }
    }
}
