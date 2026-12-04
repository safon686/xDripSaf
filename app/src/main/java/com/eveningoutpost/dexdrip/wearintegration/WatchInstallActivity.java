package com.eveningoutpost.dexdrip.wearintegration;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.eveningoutpost.dexdrip.BaseAppCompatActivity;
import com.eveningoutpost.dexdrip.R;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.UserError;
import com.eveningoutpost.dexdrip.utils.GetWearApk;

import java.util.concurrent.TimeoutException;

// Installs the watch app from this phone: pairs with the watch's wireless debugging once, then
// sends the watch app this phone app carries and opens it on the watch.
public class WatchInstallActivity extends BaseAppCompatActivity {

    private static final String TAG = WatchInstallActivity.class.getSimpleName();

    private EditText pairingAddress;
    private EditText pairingCode;
    private EditText address;
    private Button pairButton;
    private Button installButton;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_watch_install);
        pairingAddress = findViewById(R.id.watch_install_pairing_address);
        pairingCode = findViewById(R.id.watch_install_pairing_code);
        address = findViewById(R.id.watch_install_address);
        pairButton = findViewById(R.id.watch_install_pair);
        installButton = findViewById(R.id.watch_install_install);
        status = findViewById(R.id.watch_install_status);
        pairButton.setOnClickListener(v -> pair());
        installButton.setOnClickListener(v -> install());
    }

    private void pair() {
        final WatchInstaller.Address target;
        try {
            target = WatchInstaller.parseAddress(pairingAddress.getText().toString());
        } catch (IllegalArgumentException e) {
            showFailure(e);
            return;
        }
        final String code = pairingCode.getText().toString();
        run(getString(R.string.watch_install_pairing), () -> {
            // The watch can accept the pairing and still leave the phone waiting, so neither a
            // timeout nor an error is reported as a failure: Install shows whether it took effect.
            try {
                WatchInstaller.pair(getApplicationContext(), target, code);
            } catch (TimeoutException e) {
                UserError.Log.e(TAG, "Pairing did not finish in time");
                return getString(R.string.watch_install_pair_timeout);
            } catch (Exception e) {
                UserError.Log.e(TAG, "Pairing ended with an error: " + e);
                return getString(R.string.watch_install_pair_error, reason(e));
            }
            return getString(R.string.watch_install_paired);
        });
    }

    private void install() {
        final WatchInstaller.Address target;
        try {
            target = WatchInstaller.parseAddress(address.getText().toString());
        } catch (IllegalArgumentException e) {
            showFailure(e);
            return;
        }
        run(getString(R.string.watch_install_installing), () -> {
            final byte[] apk = GetWearApk.getBytes();
            if (apk == null) {
                return getString(R.string.watch_install_no_watch_app);
            }
            final String opened = WatchInstaller.install(getApplicationContext(), target, apk);
            UserError.Log.d(TAG, "Watch app opened: " + opened);
            return getString(R.string.watch_install_installed);
        });
    }

    private interface Step {
        String run() throws Exception;
    }

    // Runs one step off the main thread, with both buttons off until it ends.
    private void run(String progress, Step step) {
        setBusy(true);
        status.setText(progress);
        new Thread(() -> {
            String message;
            try {
                message = step.run();
            } catch (Exception e) {
                message = failure(e);
                UserError.Log.e(TAG, "Watch install step failed: " + e + " - " + message);
            }
            final String result = message;
            JoH.runOnUiThread(() -> {
                if (isDestroyed()) return;
                status.setText(result);
                setBusy(false);
            });
        }).start();
    }

    private void setBusy(boolean busy) {
        pairButton.setEnabled(!busy);
        installButton.setEnabled(!busy);
    }

    private void showFailure(Exception e) {
        status.setText(failure(e));
    }

    private String failure(Exception e) {
        return getString(R.string.watch_install_failed, reason(e));
    }

    // libadb-android reports a failed connection as an IOException without a message; its cause
    // says what happened, e.g. that the watch refused the connection.
    private static String reason(Throwable e) {
        Throwable shown = e;
        while (shown.getMessage() == null && shown.getCause() != null) {
            shown = shown.getCause();
        }
        return shown.getMessage() != null ? shown.getMessage() : shown.toString();
    }
}
