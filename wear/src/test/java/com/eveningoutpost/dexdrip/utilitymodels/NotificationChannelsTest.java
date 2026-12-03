package com.eveningoutpost.dexdrip.utilitymodels;

import static com.google.common.truth.Truth.assertThat;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;

import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

// The channel, not the notification, decides sound and vibration, so each channel has to carry what
// its notifications asked for before the watch app moved to target SDK 28.
public class NotificationChannelsTest extends RobolectricTestWithConfig {

    @Test
    public void channelsCarryTheSoundAndVibrationOfTheirNotifications() {
        final Context context = RuntimeEnvironment.getApplication();
        final NotificationManager manager = context.getSystemService(NotificationManager.class);

        NotificationChannels.createAll(context);

        final NotificationChannel bgAlerts = manager.getNotificationChannel(NotificationChannels.BG_ALERT_CHANNEL);
        assertThat(bgAlerts.getImportance()).isEqualTo(NotificationManager.IMPORTANCE_HIGH);
        assertThat(bgAlerts.getSound()).isNull();
        assertThat(bgAlerts.shouldVibrate()).isTrue();
        assertThat(bgAlerts.getVibrationPattern()).isEqualTo(Notifications.vibratePattern);

        final NotificationChannel otherAlerts = manager.getNotificationChannel(NotificationChannels.OTHER_ALERTS_CHANNEL);
        assertThat(otherAlerts.getImportance()).isEqualTo(NotificationManager.IMPORTANCE_HIGH);
        assertThat(otherAlerts.getSound()).isNotNull();
        assertThat(otherAlerts.getVibrationPattern()).isEqualTo(Notifications.vibratePattern);

        final NotificationChannel general = manager.getNotificationChannel(NotificationChannels.GENERAL_CHANNEL);
        assertThat(general.getImportance()).isEqualTo(NotificationManager.IMPORTANCE_DEFAULT);
        assertThat(general.getSound()).isNull();
        assertThat(general.shouldVibrate()).isTrue();
    }

    @Test
    public void theChannelOfEarlierVersionsIsRemoved() {
        final Context context = RuntimeEnvironment.getApplication();
        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("xdrip_wear", "xDrip", NotificationManager.IMPORTANCE_HIGH));

        NotificationChannels.createAll(context);
        NotificationChannels.createAll(context);

        assertThat(manager.getNotificationChannel("xdrip_wear")).isNull();
        assertThat(manager.getNotificationChannels()).hasSize(3);
    }
}
