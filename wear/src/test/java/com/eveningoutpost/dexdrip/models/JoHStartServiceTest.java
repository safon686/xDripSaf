package com.eveningoutpost.dexdrip.models;

import static com.google.common.truth.Truth.assertThat;

import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.utilitymodels.Notifications;

import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

// From target SDK 26 Android throws when an app in the background starts a service; the watch app
// must log that and carry on rather than crash.
public class JoHStartServiceTest extends RobolectricTestWithConfig {

    @Test
    public void aRefusedStartIsReportedNotThrown() {
        final Context refusing = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override
            public ComponentName startService(Intent service) {
                throw new IllegalStateException("Not allowed to start service: app is in background");
            }
        };

        assertThat(JoH.startService(refusing, new Intent(refusing, Notifications.class))).isFalse();
    }

    @Test
    public void anAllowedStartIsReported() {
        final Context context = RuntimeEnvironment.getApplication();

        assertThat(JoH.startService(context, new Intent(context, Notifications.class))).isTrue();
    }
}
