package com.eveningoutpost.dexdrip.utils;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;

import com.eveningoutpost.dexdrip.BuildConfig;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.xdrip;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowPausedAsyncTask;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assume.assumeFalse;
import static org.robolectric.Shadows.shadowOf;

/**
 * With upstream's online services off ({@link BuildConfig#UPSTREAM_SERVICES} is false), a settings wizard
 * QR code from another phone does not fetch settings from upstream's server. A build with upstream's id
 * skips these tests; {@code PreferencesQrImportTest} covers the wizard there.
 */
public class PreferencesQrImportUpstreamServicesOffTest extends RobolectricTestWithConfig {

    private final List<Runnable> startedTasks = new ArrayList<>();

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        assumeFalse("upstream's online services are on in this build", BuildConfig.UPSTREAM_SERVICES);
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext()).edit().clear().commit();
        ShadowAlertDialog.reset();
        ShadowPausedAsyncTask.overrideExecutor(startedTasks::add);
    }

    @After
    public void tearDown() {
        ShadowPausedAsyncTask.overrideExecutor(null);
    }

    // ===== Settings wizard code ======================================================================================

    /** A settings wizard code says the exchange is not available and neither asks nor fetches. */
    @Test
    public void wizardCodeFetchesNothing() {
        // :: Setup
        final Preferences activity = Robolectric.buildActivity(Preferences.class).setup().get();

        // :: Act
        scan(activity, wizardSettings());

        // :: Verify
        assertWithMessage("confirmation dialog").that(ShadowAlertDialog.getLatestAlertDialog()).isNull();
        assertWithMessage("started fetches").that(startedTasks).isEmpty();
        assertWithMessage("message shown").that(ShadowToast.getTextOfLatestToast())
                .isEqualTo("Settings exchange through the server is not available in this build");
    }

    // =================================================================================================================

    /** Hands the activity a camera scan of a settings QR code carrying these settings, as the scanner app does. */
    private static void scan(final Preferences activity, final Map<String, String> settings) {
        final String contents = QRcodeUtils.qrmarker + JoH.compressString(new JSONObject(settings).toString());
        final Intent result = new Intent()
                .putExtra("SCAN_RESULT", contents)
                .putExtra("SCAN_RESULT_FORMAT", "QR_CODE");
        activity.onActivityResult(Constants.ZXING_CAM_REQ_CODE, Activity.RESULT_OK, result);
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** What the other phone's settings wizard puts in its QR code: the marker, the upload id and the key. */
    private static Map<String, String> wizardSettings() {
        final Map<String, String> settings = new HashMap<>();
        settings.put("all_settings_wizard", "t");
        settings.put("wizard_uuid", "0123456789abcdef0123456789abcdef");
        settings.put("wizard_key", "00112233445566778899aabbccddeeff");
        return settings;
    }
}
