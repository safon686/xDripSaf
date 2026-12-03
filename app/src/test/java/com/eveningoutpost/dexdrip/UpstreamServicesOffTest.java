package com.eveningoutpost.dexdrip;

import androidx.preference.PreferenceManager;

import com.eveningoutpost.dexdrip.cloud.backup.DriveManager;
import com.eveningoutpost.dexdrip.cloud.jamcm.Pusher;
import com.eveningoutpost.dexdrip.services.PlusSyncService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assume.assumeFalse;

/**
 * A build with an application id other than upstream's keeps upstream's online services off
 * ({@link BuildConfig#UPSTREAM_SERVICES} is false). These tests run only in such a build; a build with
 * upstream's id skips them and runs upstream's own tests of the same services instead.
 */
public class UpstreamServicesOffTest extends RobolectricTestWithConfig {

    private boolean createdBefore;
    private boolean ceaseBefore;

    // ===== Setup =====================================================================================================

    @Before
    @Override
    public void setUp() {
        assumeFalse("upstream's online services are on in this build", BuildConfig.UPSTREAM_SERVICES);
        super.setUp();
        xdrip.setContextAlways(RuntimeEnvironment.application); // force re-bind to current Robolectric app
        createdBefore = PlusSyncService.created;
        ceaseBefore = GcmActivity.cease_all_activity;
        PlusSyncService.created = false;
        GcmActivity.cease_all_activity = false;
        PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext()).edit().clear().commit();
    }

    /** Runs after a skipped setUp as well, so it only restores what setUp saved. */
    @After
    public void tearDown() {
        if (BuildConfig.UPSTREAM_SERVICES) return;
        PlusSyncService.created = createdBefore;
        GcmActivity.cease_all_activity = ceaseBefore;
    }

    // ===== Upstream's services stay off ==============================================================================

    /** Sync over Firebase messaging does not start although the user has not switched sync off. */
    @Test
    public void syncServiceDoesNotStartWithSyncEnabled() {
        // :: Setup
        final RefusingContext context = new RefusingContext(RuntimeEnvironment.application);

        // :: Act
        PlusSyncService.startSyncService(context, "UpstreamServicesOffTest");

        // :: Verify
        assertWithMessage("attempted starts").that(context.attempted()).isEmpty();
        assertWithMessage("all sync activity ceased").that(GcmActivity.cease_all_activity).isTrue();
    }

    /** The opt-in cloud sync relay reports itself off whatever the setting says. */
    @Test
    public void cloudSyncRelayStaysOffWhenSwitchedOn() {
        // :: Setup
        PreferenceManager.getDefaultSharedPreferences(xdrip.getAppContext())
                .edit().putBoolean("use_xdrip_cloud_sync", true).commit();

        // :: Verify
        assertWithMessage("cloud sync relay enabled").that(Pusher.enabled()).isFalse();
    }

    /** Automatic Google Drive backup gets no Drive connection. */
    @Test
    public void driveBackupHasNoDriveConnection() {
        assertWithMessage("Drive manager").that(DriveManager.getInstance()).isNull();
    }
}
