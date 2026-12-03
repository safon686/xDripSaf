package com.eveningoutpost.dexdrip;

import android.app.Activity;
import android.os.Bundle;

import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.utils.VersionFixer;

// jamorham

public class UpdateActivity extends Activity {

    @Override
    protected void onResume() {
        super.onResume();
    }

    // TODO i18n

    // No adb check first: without system rights VersionFixer installs through the platform
    // installer, which asks the user to confirm.
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        new Thread(() -> {
            if (!VersionFixer.isWearAutoUpdateEnabled()) {
                JoH.static_toast_long("Wear update temporarily disabled");
                return;
            }

            if (JoH.pratelimit("forced update request", 60)) {
                JoH.static_toast_long("Asking for update file");
                VersionFixer.downloadApk();
            } else {
                JoH.static_toast_long("Please wait at least 1 minute between requests");
            }
        }).start();
        finish();
    }

}
