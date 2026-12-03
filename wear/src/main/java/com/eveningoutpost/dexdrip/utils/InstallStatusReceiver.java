package com.eveningoutpost.dexdrip.utils;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.UserError;

/**
 * Receives the result of a package install session started by {@link VersionFixer}.
 * <p>
 * Without system rights the platform installer asks the user to confirm the update. The confirmation
 * is offered as a notification and also opened directly, since starting an activity from the
 * background can be refused.
 */
public class InstallStatusReceiver extends BroadcastReceiver {

    private static final String TAG = "InstallStatusReceiver";
    private static final int NOTIFICATION_ID = 4710;

    @Override
    public void onReceive(final Context context, final Intent intent) {
        final int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                final Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) {
                    UserError.Log.e(TAG, "Installer asked for confirmation without an intent");
                    return;
                }
                UserError.Log.uel(TAG, "Wear app update is waiting for confirmation");
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                final int flags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
                final PendingIntent tap = PendingIntent.getActivity(context, NOTIFICATION_ID, confirm, flags);
                JoH.showNotification("xDrip update ready", "Tap to install the new watch app", tap, NOTIFICATION_ID, false, true, true);
                try {
                    context.startActivity(confirm);
                } catch (Exception e) {
                    UserError.Log.d(TAG, "Could not open the installer directly, the notification stays: " + e);
                }
                break;
            case PackageInstaller.STATUS_SUCCESS:
                JoH.cancelNotification(NOTIFICATION_ID);
                UserError.Log.uel(TAG, "Wear app update installed");
                break;
            default:
                JoH.cancelNotification(NOTIFICATION_ID);
                UserError.Log.e(TAG, "Wear app update failed, status " + status + ": "
                        + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }
}
