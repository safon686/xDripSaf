package com.eveningoutpost.dexdrip;

import static com.google.common.truth.Truth.assertThat;

import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;

/**
 * Tests for the move of the old "Libre 1-minute" checkbox to the Libre sample interval setting, which the app does
 * as it loads the default settings: a user who had the box ticked keeps one-minute readings, and nobody else is
 * moved from the default.
 */
public class LibreSampleIntervalMigrationTest extends RobolectricTestWithConfig {

    private static final String SETTING = "libre_sample_interval";
    private static final String OLD_BOX = "libre_one_minute";

    private SharedPreferences prefs;

    @Before
    @Override
    public void setUp() {
        super.setUp();
        prefs = PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication());
        prefs.edit().clear().commit();
    }

    /** A ticked box becomes always one minute, and the defaults that load after it do not turn that into automatic. */
    @Test
    public void loadDefaultPreferences_boxTicked_settingIsSixty() {
        // :: Setup
        prefs.edit().putBoolean(OLD_BOX, true).commit();

        // :: Act
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());

        // :: Verify
        assertThat(prefs.getString(SETTING, null)).isEqualTo("60");
    }

    /** A box that is not ticked leaves the setting at its default, automatic. */
    @Test
    public void loadDefaultPreferences_boxNotTicked_settingIsAutomatic() {
        // :: Setup
        prefs.edit().putBoolean(OLD_BOX, false).commit();

        // :: Act
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());

        // :: Verify
        assertThat(prefs.getString(SETTING, null)).isEqualTo("auto");
    }

    /** A new install, with no box stored, gets automatic. */
    @Test
    public void loadDefaultPreferences_nothingStored_settingIsAutomatic() {
        // :: Act
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());

        // :: Verify
        assertThat(prefs.getString(SETTING, null)).isEqualTo("auto");
    }

    /** A setting that already has a value is not touched, whatever the old box says. */
    @Test
    public void loadDefaultPreferences_settingAlreadyGiven_notChanged() {
        // :: Setup
        prefs.edit().putBoolean(OLD_BOX, true).putString(SETTING, "300").commit();

        // :: Act
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());

        // :: Verify
        assertThat(prefs.getString(SETTING, null)).isEqualTo("300");
    }

    /** At the next start the old box is still there, but the user's later choice is kept. */
    @Test
    public void loadDefaultPreferences_runAgainAfterTheUserChangedIt_choiceKept() {
        // :: Setup
        prefs.edit().putBoolean(OLD_BOX, true).commit();
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());
        prefs.edit().putString(SETTING, "auto").commit();

        // :: Act
        xdrip.loadDefaultPreferences(RuntimeEnvironment.getApplication());

        // :: Verify
        assertThat(prefs.getString(SETTING, null)).isEqualTo("auto");
        assertThat(prefs.getBoolean(OLD_BOX, false)).isTrue();
    }
}
