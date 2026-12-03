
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
    // Android 13 and later asks such an app for the notification permission when it creates its
    // first channel while a screen opened from the app list is showing, or later when it is opened
    // from the app list after creating one. So this runs when that screen opens: creating the
    // channel at process start, before any screen shows, leaves the first opening without the prompt.
    // Below target SDK 28, Android's notice that the app was built for an older version can still
    // come first and the question is lost; it then comes at the next opening from the app list.
    public static void createForPermissionPrompt(final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(WEAR_CHANNEL, "xDrip", NotificationManager.IMPORTANCE_HIGH));
    }
}



