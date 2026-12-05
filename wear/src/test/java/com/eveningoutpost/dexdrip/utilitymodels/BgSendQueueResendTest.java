package com.eveningoutpost.dexdrip.utilitymodels;

import static com.google.common.truth.Truth.assertThat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.activeandroid.query.Delete;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.Sensor;
import com.google.android.gms.wearable.DataMap;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/**
 * How many readings the watch hands its own faces when they ask for the data again
 * ({@link BgSendQueue#resendData}): the last 5 hours, which the faces keep, whatever the spacing of the
 * readings, and at most the newest 240, as the phone's resend. It used to be the newest 60 readings, so
 * 1 hour of readings a minute apart.
 */
public class BgSendQueueResendTest extends RobolectricTestWithConfig {

    private static final long MINUTE = 60_000L;

    private Sensor sensor;
    private final List<Intent> sent = new ArrayList<>();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            sent.add(intent);
        }
    };

    @Before
    public void listenForTheFaces() {
        sensor = new Sensor();
        sensor.started_at = System.currentTimeMillis() - 24 * 60 * MINUTE;
        sensor.uuid = "sensor-uuid";
        sensor.save();
        LocalBroadcastManager.getInstance(RuntimeEnvironment.getApplication())
                .registerReceiver(receiver, new IntentFilter(Intent.ACTION_SEND));
    }

    @After
    public void emptyTables() {
        LocalBroadcastManager.getInstance(RuntimeEnvironment.getApplication()).unregisterReceiver(receiver);
        new Delete().from(BgReading.class).execute();
        new Delete().from(Sensor.class).execute();
    }

    /** Stores readings {@code spacing} apart, the newest one a minute ago, back for {@code hours}. */
    private void store(final long spacing, final int hours) {
        final long newest = System.currentTimeMillis() - MINUTE;
        for (long age = 0; age <= hours * 60 * MINUTE; age += spacing) {
            final BgReading reading = new BgReading();
            reading.uuid = "uuid-" + age;
            reading.timestamp = newest - age;
            reading.calculated_value = 100;
            reading.raw_data = 100;
            reading.sensor = sensor;
            reading.sensor_uuid = sensor.uuid;
            reading.save();
        }
    }

    private int resentCount() {
        BgSendQueue.resendData(RuntimeEnvironment.getApplication(), 80);
        ShadowLooper.idleMainLooper(); // a local broadcast is delivered from the main thread
        assertThat(sent).hasSize(1);
        final DataMap data = DataMap.fromBundle(sent.get(0).getBundleExtra("data"));
        return data.getDataMapArrayList("entries").size();
    }

    @Test
    public void oneMinuteReadingsAreResentUpToTheNewestFourHours() {
        store(MINUTE, 8);

        // readings 1 to 300 minutes old are in the 5 hours; the newest 240 of them are resent
        assertThat(resentCount()).isEqualTo(BgSendQueue.RESEND_MAX_READINGS);
        assertThat(BgSendQueue.RESEND_MAX_READINGS).isEqualTo(240);
    }

    @Test
    public void fiveHoursOfFiveMinuteReadingsAreResentAsBefore() {
        store(5 * MINUTE, 8);

        // the newest is a minute old, so the ones 1, 6, ... 296 minutes old are within the 5 hours: 60 of them
        assertThat(resentCount()).isEqualTo(60);
    }
}
