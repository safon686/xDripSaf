
// stub class just to satisfy unified source trees while wear is not on sdk 26+

package com.eveningoutpost.dexdrip.utilitymodels;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

public class NotificationChannels {

    public final static String LOW_TRANSMITTER_BATTERY_CHANNEL = "stub";

    private static final String WEAR_CHANNEL = "xdrip_wear";

    // The watch app targets an SDK below 26, so its notifications do not use channels yet.
    // Android 13 and later asks such an app for the notification permission only once it has
    // created a channel, the next time the app is opened from the app list.
    public static void createForPermissionPrompt(final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(WEAR_CHANNEL, "xDrip", NotificationManager.IMPORTANCE_HIGH));
    }
}



