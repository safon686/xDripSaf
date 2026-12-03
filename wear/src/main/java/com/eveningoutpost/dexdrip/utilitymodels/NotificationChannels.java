package com.eveningoutpost.dexdrip.utilitymodels;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

import com.eveningoutpost.dexdrip.R;

import java.util.Arrays;

// The watch app's notification channels. From target SDK 26 a notification shows only on a channel,
// and the channel, not the notification, decides sound and vibration. A channel's settings cannot
// change once it exists, so each behaviour has a channel of its own, matching what the notifications
// asked for before.
public class NotificationChannels {

    // Glucose alerts the watch raises itself (collector on the watch): alert vibration, no sound.
    public static final String BG_ALERT_CHANNEL = "wear_bg_alerts";
    // Other alerts, calibration requests and sensor messages: alert vibration and the default sound.
    public static final String OTHER_ALERTS_CHANNEL = "wear_other_alerts";
    // Everything else, e.g. "update ready": vibration, no sound.
    public static final String GENERAL_CHANNEL = "wear_general";
    // Named by code shared with the phone app; on the watch it is one of the other alerts.
    public static final String LOW_TRANSMITTER_BATTERY_CHANNEL = OTHER_ALERTS_CHANNEL;

    // The only channel of earlier versions, created just for the notification permission prompt.
    private static final String LEGACY_CHANNEL = "xdrip_wear";

    // Creates the channels; safe to call before every notification. Android 13 and later ask an app
    // that targets SDK 32 or lower for the notification permission when it creates its first channel
    // while a screen opened from the app list is showing, or when it is opened from the app list
    // after creating one; so the main screen calls this when it gets focus.
    public static void createAll(final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        final NotificationChannel bgAlerts = new NotificationChannel(BG_ALERT_CHANNEL,
                context.getString(R.string.glucose_level_notifications), NotificationManager.IMPORTANCE_HIGH);
        bgAlerts.setSound(null, null);
        bgAlerts.enableVibration(true);
        bgAlerts.setVibrationPattern(Notifications.vibratePattern);

        final NotificationChannel otherAlerts = new NotificationChannel(OTHER_ALERTS_CHANNEL,
                context.getString(R.string.other_alert_notifications), NotificationManager.IMPORTANCE_HIGH);
        otherAlerts.enableVibration(true);
        otherAlerts.setVibrationPattern(Notifications.vibratePattern);
        otherAlerts.enableLights(true);
        otherAlerts.setLightColor(0xff00ff00);

        final NotificationChannel general = new NotificationChannel(GENERAL_CHANNEL,
                context.getString(R.string.general_notifications), NotificationManager.IMPORTANCE_DEFAULT);
        general.setSound(null, null);
        general.enableVibration(true);

        manager.createNotificationChannels(Arrays.asList(bgAlerts, otherAlerts, general));
        manager.deleteNotificationChannel(LEGACY_CHANNEL);
    }
}
