package com.eveningoutpost.dexdrip;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.content.Intent;
import android.os.Bundle;

import com.activeandroid.query.Delete;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.Libre2RawValue;
import com.eveningoutpost.dexdrip.models.UserError;
import com.eveningoutpost.dexdrip.utilitymodels.Intents;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.utilitymodels.StatusItem;
import com.eveningoutpost.dexdrip.utils.DexCollectionType;
import com.eveningoutpost.dexdrip.utils.LibreSamplePeriod;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

/**
 * Tests for the automatic Libre sample interval in {@link LibreReceiver}: live readings from the Libre app are given
 * to the detector, its decision becomes the period in use for the automatic setting, is kept for the next start and
 * logged, and the status page shows it.
 * <p>
 * Most tests give the readings to the receiver's own method with times they choose. Two send real broadcasts, which
 * the receiver handles on a thread of its own: one at a time, with the clock moved on between them.
 */
// JoH is instrumented so that ShadowSystemClock.advanceBy() reaches JoH.tsl(), which the receiver takes the time of a
// reading from
@Config(instrumentedPackages = {"com.eveningoutpost.dexdrip.models.JoH"})
public class LibreReceiverSamplePeriodTest extends RobolectricTestWithConfig {

    private static final String SERIAL = "0M0000TEST";
    private static final long MINUTE = 60_000L;
    private static final long ONE_MINUTE = MINUTE;
    private static final long FIVE_MINUTES = 5 * MINUTE;
    /** How long a live reading takes to reach the phone. */
    private static final long LATENCY = 5_000L;

    private long start;
    /** How many readings were given to the receiver's method, for the helper that continues the series. */
    private int fed;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        forgetDecision();
        DexCollectionType.setDexCollectionType(DexCollectionType.LibreReceiver);
        new Delete().from(UserError.class).execute(); // log rows outlive each test, and these tests count them
        start = JoH.tsl();
        fed = 0;
    }

    @After
    public void tearDown() {
        forgetDecision();
    }

    /** As on a first start: five minutes decided, no time, and no detector yet. */
    private static void forgetDecision() {
        LibreSamplePeriod.setDetected(FIVE_MINUTES, 0);
        LibreReceiver.resetSamplePeriodDetectorForTests();
    }

    // ===== The decision becomes the period ===========================================================================

    /** Readings with a value of their own every minute turn the automatic period to one minute, once enough have come. */
    @Test
    public void detectSamplePeriod_variedMinuteReadings_automatic_oneMinute() {
        // :: Act
        feedVaried(10);
        final long beforeEnough = period();
        feedVaried(1);

        // :: Verify
        assertThat(beforeEnough).isEqualTo(FIVE_MINUTES);
        assertThat(period()).isEqualTo(ONE_MINUTE);
    }

    /** A source that repeats each value for five minutes is left on five minutes, though readings come every minute. */
    @Test
    public void detectSamplePeriod_repeatedFiveMinuteValues_automatic_staysFiveMinutes() {
        // :: Act
        for (int i = 0; i < 60; i++) {
            feed(i, 100.0 + 3.0 * (i / 5));
        }

        // :: Verify
        assertThat(period()).isEqualTo(FIVE_MINUTES);
    }

    /** The detector's decision is the period of the Libre receiver only: Li3, which is not detected, stays on five. */
    @Test
    public void detectSamplePeriod_oneMinuteDecided_li3StaysFiveMinutes() {
        // :: Act
        feedVaried(30);

        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(FIVE_MINUTES);
    }

    /**
     * A mode set by hand is used as set, whatever the detector decides, and the decision is kept for when the setting
     * goes back to automatic, which then takes it at once.
     */
    @Test
    public void detectSamplePeriod_alwaysFiveMinutes_decisionKeptButNotUsed() {
        // :: Setup
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");

        // :: Act
        feedVaried(30);

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(ONE_MINUTE);
        assertThat(period()).isEqualTo(FIVE_MINUTES);

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "auto");
        assertThat(period()).isEqualTo(ONE_MINUTE);
    }

    /** Always one minute holds when the detector decides on five minutes. */
    @Test
    public void detectSamplePeriod_alwaysOneMinute_fiveMinuteSource_stillOneMinute() {
        // :: Setup
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");

        // :: Act
        for (int i = 0; i < 60; i++) {
            feed(i, 100.0 + 3.0 * (i / 5));
        }

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(FIVE_MINUTES);
        assertThat(period()).isEqualTo(ONE_MINUTE);
    }

    /**
     * A detector that starts from a decision kept before, as after a restart, goes on from it: here it is one minute,
     * and repeated five-minute values then turn it back to five. Starting from five it would have stayed there, and
     * the one minute that was kept would have stayed in use.
     */
    @Test
    public void detectSamplePeriod_startsFromTheKeptDecision() {
        // :: Setup
        LibreSamplePeriod.setDetected(ONE_MINUTE, start - 20 * MINUTE);
        LibreReceiver.resetSamplePeriodDetectorForTests();

        // :: Act
        for (int i = 0; i < 60; i++) {
            feed(i, 100.0 + 3.0 * (i / 5));
        }

        // :: Verify
        assertThat(period()).isEqualTo(FIVE_MINUTES);
    }

    // ===== Log =======================================================================================================

    /** A change is one line in the event log; the readings that follow it are not. */
    @Test
    public void detectSamplePeriod_change_oneEventLogLine() {
        // :: Act
        feedVaried(40);

        // :: Verify
        assertThat(sampleIntervalEvents()).isEqualTo(1);
    }

    /** The line says what the period became and what it was. */
    @Test
    public void detectSamplePeriod_change_logLineNamesTheNewAndOldPeriod() {
        // :: Act
        feedVaried(11);

        // :: Verify
        assertThat(sampleIntervalEventText()).isEqualTo("Libre sample interval: now 1 minute (was 5 minutes)");
    }

    /** A fault in the detector is logged and does not reach the caller, so the reading is still stored. */
    @Test
    public void detectSamplePeriod_faultInTheDetector_loggedNotThrown() {
        // :: Act
        LibreReceiver.detectSamplePeriod(null, start);

        // :: Verify
        assertThat(period()).isEqualTo(FIVE_MINUTES);
        assertThat(logged("Libre sample interval detection failed")).isTrue();
    }

    // ===== Status ====================================================================================================

    /** Automatic shows what the detector decided, five minutes before it has decided anything. */
    @Test
    public void megaStatus_automatic_showsWhatWasDetected() {
        // :: Act & Verify
        assertThat(sampleIntervalRow()).isEqualTo("Automatic, 5 minutes detected");

        feedVaried(11);
        assertThat(sampleIntervalRow()).isEqualTo("Automatic, 1 minute detected");
    }

    /** A mode set by hand is shown as set. */
    @Test
    public void megaStatus_modeSetByHand_showsThatMode() {
        // :: Act & Verify
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");
        assertThat(sampleIntervalRow()).isEqualTo("Always 1 minute");

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");
        assertThat(sampleIntervalRow()).isEqualTo("Always 5 minutes");
    }

    // ===== Broadcasts ================================================================================================

    /**
     * Live broadcasts from the Libre app reach the detector through the receiver: eleven readings a minute apart, each
     * with a value of its own, turn the automatic period to one minute.
     */
    @Test
    public void onReceive_variedMinuteBroadcasts_automatic_oneMinute() {
        // :: Act
        for (int i = 0; i < 10; i++) {
            deliverBroadcast(varied(i));
        }
        final long beforeEnough = period();
        deliverBroadcast(varied(10));

        // :: Verify
        assertThat(beforeEnough).isEqualTo(FIVE_MINUTES);
        assertThat(period()).isEqualTo(ONE_MINUTE);
    }

    /**
     * A scan is not a stream of live readings, so it is not given to the detector: twenty scans a minute apart, each
     * with a live reading of its own, leave the period as it was.
     */
    @Test
    public void onReceive_scanBroadcasts_notGivenToTheDetector() {
        // :: Act
        for (int i = 0; i < 20; i++) {
            deliverScan(varied(i));
        }

        // :: Verify
        assertThat(period()).isEqualTo(FIVE_MINUTES);
        assertThat(LibreSamplePeriod.detectedAtMs()).isEqualTo(0L);
    }

    // ===== Helpers ===================================================================================================

    private static long period() {
        return DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver);
    }

    /** A source with a value of its own at every reading. */
    private static double varied(final int i) {
        return 100.0 + 0.5 * i + (i % 2) * 2.0;
    }

    private void feedVaried(final int count) {
        final int first = fed;
        for (int i = first; i < first + count; i++) {
            feed(i, varied(i));
        }
    }

    /** Gives the receiver the reading that was sent at the minute i after the start and reached the phone at once. */
    private void feed(final int i, final double glucose) {
        fed = i + 1;
        final Libre2RawValue reading = new Libre2RawValue();
        reading.serial = SERIAL;
        reading.timestamp = start + i * MINUTE;
        reading.glucose = glucose;
        LibreReceiver.detectSamplePeriod(reading, reading.timestamp + LATENCY);
    }

    /** Sends the receiver a LIBRE2_BG broadcast as the Libre app does, with the clock's now as its own time. */
    private void deliverBroadcast(final double glucose) {
        final Bundle bleManager = new Bundle();
        bleManager.putString("sensorSerial", SERIAL);
        deliver(new Intent(Intents.LIBRE2_BG)
                .putExtra("glucose", glucose)
                .putExtra("timestamp", JoH.tsl())
                .putExtra("bleManager", bleManager));
    }

    /** Sends the receiver a LIBRE2_SCAN broadcast whose one real-time reading has the clock's now as its own time. */
    private void deliverScan(final double glucose) {
        final Bundle reading = new Bundle();
        reading.putDouble("glucoseValue", glucose);
        reading.putLong("timestamp", JoH.tsl());
        final Bundle realTime = new Bundle();
        realTime.putBundle("0", reading);
        final Bundle scan = new Bundle();
        scan.putBundle("realTimeGlucoseReadings", realTime);
        deliver(new Intent(Intents.LIBRE2_SCAN).putExtra("sas", scan));
    }

    /**
     * Gives the receiver the broadcast a few seconds after its time, waits until the receiver has handled it, and moves
     * the clock on to the next minute.
     */
    private static void deliver(final Intent intent) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(LATENCY));

        new LibreReceiver().onReceive(RuntimeEnvironment.getApplication(), intent);

        Await.awaitAtMost(LibreReceiverSamplePeriodTest::receiverThreadsFinished, 10_000);
        assertWithMessage("receiver finished with " + intent.getAction()).that(receiverThreadsFinished()).isTrue();
        ShadowSystemClock.advanceBy(Duration.ofMillis(MINUTE - LATENCY));
    }

    /** The receiver handles each broadcast on a thread of its own: true once none is left. */
    private static boolean receiverThreadsFinished() {
        for (final Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && thread.getClass().getName().startsWith(LibreReceiver.class.getName() + "$")) {
                return false;
            }
        }
        return true;
    }

    private static String sampleIntervalRow() {
        final String name = xdrip.gs(R.string.libre_sample_interval_title);
        for (final StatusItem item : LibreReceiver.megaStatus()) {
            if (name.equals(item.name)) {
                return item.value;
            }
        }
        return null;
    }

    /** Whether the event log or the error log has a line that starts with the text. */
    private static boolean logged(final String prefix) {
        for (final UserError entry : UserError.all()) {
            if (entry.message.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static int sampleIntervalEvents() {
        int count = 0;
        for (final UserError entry : UserError.all()) {
            if (entry.severity == 5 && entry.message.startsWith("Libre sample interval")) {
                count++;
            }
        }
        return count;
    }

    private static String sampleIntervalEventText() {
        for (final UserError entry : UserError.all()) {
            if (entry.severity == 5 && entry.message.startsWith("Libre sample interval")) {
                return entry.message;
            }
        }
        return null;
    }
}
