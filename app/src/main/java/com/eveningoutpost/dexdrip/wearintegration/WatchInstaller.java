package com.eveningoutpost.dexdrip.wearintegration;

import android.content.Context;

import androidx.annotation.NonNull;

import com.eveningoutpost.dexdrip.BuildConfig;
import com.eveningoutpost.dexdrip.models.UserError;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import io.github.muntashirakon.adb.AdbStream;

// Installs the watch app this phone app carries onto a watch over the watch's adb: wireless
// debugging (Wear OS 3 and later, paired once with a code) or adb over Wi-Fi (Wear OS 2, port
// 5555, confirmed on the watch). Every call blocks, so run it off the main thread.
public class WatchInstaller {

    private static final String TAG = WatchInstaller.class.getSimpleName();
    // The watch app's launcher activity. Opening it the way a launcher does makes Android 13 and
    // later ask for the notification permission, which the watch app needs for its alerts.
    private static final String WATCH_LAUNCHER_ACTIVITY = "com.eveningoutpost.dexdrip.NWPreferences";
    // Pairing takes a few seconds; one still waiting after this is stuck.
    static final long PAIRING_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(15);

    public static final class Address {
        public final String host;
        public final int port;

        Address(String host, int port) {
            this.host = host;
            this.port = port;
        }
    }

    // Reads "host:port" as the watch shows it, e.g. "192.168.1.20:37155" or "[fe80::1]:5555".
    @NonNull
    public static Address parseAddress(String text) {
        final String value = text == null ? "" : text.trim();
        final int colon = value.lastIndexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            throw new IllegalArgumentException("Expected an address like 192.168.1.20:37155");
        }
        String host = value.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        final int port;
        try {
            port = Integer.parseInt(value.substring(colon + 1));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The port after ':' must be a number");
        }
        if (host.isEmpty() || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Expected an address like 192.168.1.20:37155");
        }
        return new Address(host, port);
    }

    // Throws TimeoutException when the watch does not finish the pairing within PAIRING_TIMEOUT_MS.
    // The watch can accept the pairing and still leave the phone waiting, so a timeout does not
    // mean that the pairing failed.
    public static void pair(@NonNull Context context, @NonNull Address address, @NonNull String code) throws Exception {
        // Made here, before the wait starts, so the key is complete on disk when the user taps Install.
        final WatchAdbConnectionManager manager = new WatchAdbConnectionManager(context);
        callWithin(PAIRING_TIMEOUT_MS, () -> {
            // The task closes the manager, so a pairing left behind by a timeout still has its key.
            try (WatchAdbConnectionManager owned = manager) {
                if (!owned.pair(address.host, address.port, code.trim())) {
                    throw new IOException("Pairing was refused");
                }
            }
            return null;
        });
    }

    // libadb-android 3.1.1 gives pairing no time limit and does not hand out its socket: setTimeout()
    // is not applied to pair(), and the socket is a local of PairingConnectionCtx, so a call to
    // pair() can be neither limited nor cancelled. Instead, it runs on a daemon thread of its own.
    // After the limit this throws TimeoutException and the thread is left to end when the call
    // does, without holding the process or touching the screen.
    static void callWithin(long timeoutMillis, @NonNull Callable<?> task) throws Exception {
        final FutureTask<Object> future = new FutureTask<>(task::call);
        final Thread thread = new Thread(future, TAG + "-call");
        thread.setDaemon(true);
        thread.start();
        try {
            future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            final Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw e;
        } catch (TimeoutException e) {
            future.cancel(true);
            throw e;
        }
    }

    // Returns what the watch said when it opened the app.
    @NonNull
    public static String install(@NonNull Context context, @NonNull Address address, @NonNull byte[] apk) throws Exception {
        try (WatchAdbConnectionManager manager = new WatchAdbConnectionManager(context)) {
            if (!manager.connect(address.host, address.port)) {
                throw new IOException("Could not connect to " + address.host + ":" + address.port);
            }
            UserError.Log.d(TAG, "Connected, sending " + apk.length + " bytes");
            final String installed;
            try (AdbStream stream = manager.openStream("exec:cmd package install -r -S " + apk.length)) {
                final OutputStream out = stream.openOutputStream();
                out.write(apk);
                out.flush();
                installed = readAll(stream.openInputStream());
            }
            if (!isInstallSuccess(installed)) {
                throw new IOException("The watch did not install the app: " + installed.trim());
            }
            UserError.Log.ueh(TAG, "Watch app installed over adb");
            try (AdbStream stream = manager.openStream("exec:am start -a android.intent.action.MAIN"
                    + " -c android.intent.category.LAUNCHER -n "
                    + BuildConfig.APPLICATION_ID + "/" + WATCH_LAUNCHER_ACTIVITY)) {
                return readAll(stream.openInputStream()).trim();
            }
        }
    }

    // "cmd package install" ends its output with "Success" or with "Failure [REASON]".
    static boolean isInstallSuccess(String output) {
        return output != null && output.trim().endsWith("Success");
    }

    // Reads until the watch closes the stream. libadb-android may report the close as an
    // IOException once the data is consumed, which ends the output too.
    private static String readAll(InputStream in) {
        final ByteArrayOutputStream result = new ByteArrayOutputStream();
        final byte[] buffer = new byte[4096];
        try {
            int count;
            while ((count = in.read(buffer)) > 0) {
                result.write(buffer, 0, count);
            }
        } catch (IOException e) {
            UserError.Log.d(TAG, "Stream ended: " + e.getMessage());
        }
        return result.toString();
    }
}
