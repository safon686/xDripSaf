package com.eveningoutpost.dexdrip.stats;

import android.os.Looper;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.activeandroid.ActiveAndroid;
import com.eveningoutpost.dexdrip.R;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.xdrip;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;

import java.util.UUID;
import java.util.function.IntPredicate;

import static com.google.common.truth.Truth.assertThat;
import static org.robolectric.Shadows.shadowOf;

/**
 * Tests that the glucose variability index on the first statistics page, {@link FirstPageFragment}, is that of
 * 5-minute readings whatever the live sample period was.
 */
public class FirstPageFragmentGviTest extends RobolectricTestWithConfig {

    private static final long MINUTE = Constants.MINUTE_IN_MS;
    private static final long TIMEOUT_MS = 10_000;

    private int originalStatsState;
    private long from;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        BgReading.deleteALL();
        PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext()).edit().clear().commit();
        originalStatsState = StatsActivity.state;
        StatsActivity.state = StatsActivity.D7; // deterministic 7-day window
        from = (System.currentTimeMillis() / MINUTE) * MINUTE - 2 * Constants.DAY_IN_MS;
    }

    @After
    public void tearDown() {
        StatsActivity.state = originalStatsState; // mutable public static shared with other tests
    }

    // ===== GVI =======================================================================================================

    /** The same curve in 1-minute readings gives the index it gives in 5-minute readings. */
    @Test
    public void gvi_oneMinuteReadings_sameAsFiveMinuteReadingsOfTheCurve() throws InterruptedException {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final String fiveMinute = gviLine();
        BgReading.deleteALL();
        seedMinutes(minute -> true);

        // :: Act
        final String oneMinute = gviLine();

        // :: Verify
        assertThat(fiveMinute).startsWith("GVI:");
        assertThat(oneMinute).isEqualTo(fiveMinute);
    }

    /** A source that changed from 5-minute to 1-minute readings gives the index of 5-minute readings throughout. */
    @Test
    public void gvi_changeFromFiveToOneMinute_sameAsFiveMinuteReadingsOfTheCurve() throws InterruptedException {
        // :: Setup
        seedMinutes(minute -> minute % 5 == 0);
        final String fiveMinute = gviLine();
        BgReading.deleteALL();
        seedMinutes(minute -> minute >= 720 || minute % 5 == 0);

        // :: Act
        final String changed = gviLine();

        // :: Verify
        assertThat(changed).isEqualTo(fiveMinute);
    }

    // ===== Helpers ===================================================================================================

    private static double curve(final int minute) {
        return 140 + 60 * Math.sin(2 * Math.PI * minute / 180) + 25 * Math.sin(2 * Math.PI * minute / 47);
    }

    private void seedMinutes(final IntPredicate present) {
        ActiveAndroid.beginTransaction();
        try {
            for (int minute = 0; minute < 24 * 60; minute++) {
                if (present.test(minute)) {
                    final BgReading reading = new BgReading();
                    reading.uuid = UUID.randomUUID().toString();
                    reading.calculated_value = curve(minute);
                    reading.raw_data = reading.calculated_value;
                    reading.timestamp = from + minute * MINUTE;
                    reading.save();
                }
            }
            ActiveAndroid.setTransactionSuccessful();
        } finally {
            ActiveAndroid.endTransaction();
        }
    }

    /** Shows the page and waits until the background threads have replaced the placeholder; returns the index. */
    private static String gviLine() throws InterruptedException {
        final AppCompatActivity host = Robolectric.buildActivity(FirstPageFragmentPreferencesTest.HostActivity.class).setup().get();
        final FirstPageFragment fragment = new FirstPageFragment();
        host.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
        final TextView view = fragment.getView().findViewById(R.id.textView_gvi);

        final long deadline = JoH.tsl() + TIMEOUT_MS;
        while (!view.getText().toString().startsWith("GVI:") && JoH.tsl() < deadline) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(50);
        }
        // the score that may follow is that of the share of readings in range, which differs a little
        return view.getText().toString().split("PGS")[0].trim();
    }
}
