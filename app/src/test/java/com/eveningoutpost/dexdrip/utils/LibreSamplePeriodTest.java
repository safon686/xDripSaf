package com.eveningoutpost.dexdrip.utils;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.content.SharedPreferences;
import android.content.res.Resources;

import androidx.preference.PreferenceManager;

import com.eveningoutpost.dexdrip.R;
import com.eveningoutpost.dexdrip.RobolectricTestWithConfig;
import com.eveningoutpost.dexdrip.utilitymodels.PersistentStore;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests for {@link LibreSamplePeriod}: which period the Libre receiver and Li3 work to for each value of the Libre
 * sample interval setting and for what the detector decided, what the old one-minute checkbox still decides, that a
 * change of the setting is seen at once, without a restart, and the texts of the setting.
 */
public class LibreSamplePeriodTest extends RobolectricTestWithConfig {

    private static final String LEGACY_ONE_MINUTE = "libre_one_minute";
    private static final long ONE_MINUTE = 60_000L;
    private static final long FIVE_MINUTES = 300_000L;

    @Before
    @Override
    public void setUp() {
        super.setUp();
        forgetDecision();
    }

    @After
    public void tearDown() {
        forgetDecision();
    }

    /** As on a first start: nothing kept, and five minutes in use. */
    private static void forgetDecision() {
        PersistentStore.removeItem(LibreSamplePeriod.STORE_DETECTED_PERIOD);
        PersistentStore.removeItem(LibreSamplePeriod.STORE_DETECTED_AT);
        LibreSamplePeriod.restoreDetected();
    }

    // ===================================================== mode ======================================================

    /** With nothing set the mode is automatic. */
    @Test
    public void mode_nothingSet_automatic() {
        // :: Act
        final LibreSamplePeriod.Mode mode = LibreSamplePeriod.mode();

        // :: Verify
        assertThat(mode).isEqualTo(LibreSamplePeriod.Mode.AUTO);
    }

    /** Each value of the setting is its mode. */
    @Test
    public void mode_settingGiven_isThatMode() {
        for (final LibreSamplePeriod.Mode expected : LibreSamplePeriod.Mode.values()) {
            // :: Setup
            Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, expected.value);

            // :: Act
            final LibreSamplePeriod.Mode mode = LibreSamplePeriod.mode();

            // :: Verify
            assertWithMessage(expected.value).that(mode).isEqualTo(expected);
        }
    }

    /** The stored values are the ones the setting's list gives. */
    @Test
    public void mode_values_areAutoSixtyAndThreeHundred() {
        // :: Verify
        assertThat(LibreSamplePeriod.Mode.AUTO.value).isEqualTo("auto");
        assertThat(LibreSamplePeriod.Mode.ONE_MINUTE.value).isEqualTo("60");
        assertThat(LibreSamplePeriod.Mode.FIVE_MINUTES.value).isEqualTo("300");
    }

    /** Where the setting has no value, a ticked old checkbox means one minute. */
    @Test
    public void mode_noSetting_checkboxTicked_oneMinute() {
        // :: Setup
        Pref.setBoolean(LEGACY_ONE_MINUTE, true);

        // :: Act
        final LibreSamplePeriod.Mode mode = LibreSamplePeriod.mode();

        // :: Verify
        assertThat(mode).isEqualTo(LibreSamplePeriod.Mode.ONE_MINUTE);
    }

    /** Where the setting has no value, an old checkbox that is not ticked leaves it automatic. */
    @Test
    public void mode_noSetting_checkboxNotTicked_automatic() {
        // :: Setup
        Pref.setBoolean(LEGACY_ONE_MINUTE, false);

        // :: Act
        final LibreSamplePeriod.Mode mode = LibreSamplePeriod.mode();

        // :: Verify
        assertThat(mode).isEqualTo(LibreSamplePeriod.Mode.AUTO);
    }

    /** Once the setting has a value, the old checkbox no longer counts, ticked or not. */
    @Test
    public void mode_settingGiven_winsOverCheckbox() {
        // :: Setup
        Pref.setBoolean(LEGACY_ONE_MINUTE, true);
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");

        // :: Act
        final LibreSamplePeriod.Mode five = LibreSamplePeriod.mode();
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "auto");
        final LibreSamplePeriod.Mode auto = LibreSamplePeriod.mode();

        // :: Verify
        assertThat(five).isEqualTo(LibreSamplePeriod.Mode.FIVE_MINUTES);
        assertThat(auto).isEqualTo(LibreSamplePeriod.Mode.AUTO);
    }

    /** A value that is none of the three, as a settings file from elsewhere might carry, is automatic. */
    @Test
    public void mode_unknownValue_automatic() {
        // :: Setup
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "120");

        // :: Act
        final LibreSamplePeriod.Mode mode = LibreSamplePeriod.mode();

        // :: Verify
        assertThat(mode).isEqualTo(LibreSamplePeriod.Mode.AUTO);
    }

    // =================================================== periodMs ====================================================

    /** Always one minute is a minute for both collectors. */
    @Test
    public void periodMs_alwaysOneMinute_bothCollectors() {
        // :: Setup
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");

        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(ONE_MINUTE);
    }

    /** Always five minutes is five minutes for both collectors, whatever the old checkbox says. */
    @Test
    public void periodMs_alwaysFiveMinutes_bothCollectors() {
        // :: Setup
        Pref.setBoolean(LEGACY_ONE_MINUTE, true);
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");

        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(FIVE_MINUTES);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(FIVE_MINUTES);
    }

    /** Automatic is five minutes for Li3, which has no detection of its own. */
    @Test
    public void periodMs_automatic_li3_fiveMinutes() {
        // :: Setup
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "auto");

        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(FIVE_MINUTES);
    }

    /** With nothing set both collectors work to five minutes, as before the setting existed. */
    @Test
    public void periodMs_nothingSet_fiveMinutes() {
        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(FIVE_MINUTES);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(FIVE_MINUTES);
    }

    /** The old checkbox alone, as on an install not yet migrated, still gives one minute to both collectors. */
    @Test
    public void periodMs_noSetting_checkboxTicked_oneMinute() {
        // :: Setup
        Pref.setBoolean(LEGACY_ONE_MINUTE, true);

        // :: Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(ONE_MINUTE);
    }

    // ============================================== seen at once =====================================================

    /** A change of the setting is seen by the very next read, with no restart, in both directions. */
    @Test
    public void periodMs_settingChanged_seenAtOnce() {
        // :: Act & Verify
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(FIVE_MINUTES);

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);
    }

    /** What is derived from the sample period of the selected collector follows the change too. */
    @Test
    public void currentValues_settingChanged_followAtOnce() {
        // :: Setup
        DexCollectionType.setDexCollectionType(DexCollectionType.LibreReceiver);

        // :: Act & Verify
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");
        assertThat(DexCollectionType.getCurrentSamplePeriod()).isEqualTo(ONE_MINUTE);
        assertThat(DexCollectionType.getCurrentDeduplicationPeriod()).isEqualTo(50_000L);
        assertThat(DexCollectionType.getCurrentSamplePeriodScale()).isEqualTo(0.2);

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");
        assertThat(DexCollectionType.getCurrentSamplePeriod()).isEqualTo(FIVE_MINUTES);
        assertThat(DexCollectionType.getCurrentDeduplicationPeriod()).isEqualTo(250_000L);
        assertThat(DexCollectionType.getCurrentSamplePeriodScale()).isEqualTo(1.0);
    }

    // ============================================== automatic and the detector =======================================

    /** Automatic is what the detector decided for the Libre receiver, in both directions and at once. */
    @Test
    public void periodMs_automatic_libreReceiver_isTheDetectedPeriod() {
        // :: Act & Verify
        LibreSamplePeriod.setDetected(ONE_MINUTE, 1_000L);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);

        LibreSamplePeriod.setDetected(FIVE_MINUTES, 2_000L);
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(FIVE_MINUTES);
    }

    /** What the detector decided reaches neither Li3, which has no detection, nor a mode set by hand. */
    @Test
    public void periodMs_detectedOneMinute_li3AndModesSetByHandUnaffected() {
        // :: Setup
        LibreSamplePeriod.setDetected(ONE_MINUTE, 1_000L);

        // :: Act & Verify
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.Li3)).isEqualTo(FIVE_MINUTES);

        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "300");
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(FIVE_MINUTES);

        LibreSamplePeriod.setDetected(FIVE_MINUTES, 2_000L);
        Pref.setString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "60");
        assertThat(DexCollectionType.getCollectorSamplePeriod(DexCollectionType.LibreReceiver)).isEqualTo(ONE_MINUTE);
    }

    // ================================================= the decision kept =============================================

    /** A decision is in use at once, and kept with the time it was made. */
    @Test
    public void setDetected_inUseAtOnceAndKept() {
        // :: Act
        LibreSamplePeriod.setDetected(ONE_MINUTE, 123_456L);

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(ONE_MINUTE);
        assertThat(LibreSamplePeriod.detectedAtMs()).isEqualTo(123_456L);
        assertThat(PersistentStore.getLong(LibreSamplePeriod.STORE_DETECTED_PERIOD)).isEqualTo(ONE_MINUTE);
        assertThat(PersistentStore.getLong(LibreSamplePeriod.STORE_DETECTED_AT)).isEqualTo(123_456L);
    }

    /** At the next start the decision that was kept is taken back, with its time. */
    @Test
    public void restoreDetected_takesBackWhatWasKept() {
        // :: Setup
        PersistentStore.setLong(LibreSamplePeriod.STORE_DETECTED_PERIOD, ONE_MINUTE);
        PersistentStore.setLong(LibreSamplePeriod.STORE_DETECTED_AT, 654_321L);

        // :: Act
        LibreSamplePeriod.restoreDetected();

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(ONE_MINUTE);
        assertThat(LibreSamplePeriod.detectedAtMs()).isEqualTo(654_321L);
    }

    /** Where nothing was kept, a first start, the period is five minutes and no time. */
    @Test
    public void restoreDetected_nothingKept_fiveMinutes() {
        // :: Setup
        LibreSamplePeriod.setDetected(ONE_MINUTE, 1_000L);
        PersistentStore.removeItem(LibreSamplePeriod.STORE_DETECTED_PERIOD);
        PersistentStore.removeItem(LibreSamplePeriod.STORE_DETECTED_AT);

        // :: Act
        LibreSamplePeriod.restoreDetected();

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(FIVE_MINUTES);
        assertThat(LibreSamplePeriod.detectedAtMs()).isEqualTo(0L);
    }

    /** Something kept that is neither period is not taken as one. */
    @Test
    public void restoreDetected_nonsense_fiveMinutes() {
        // :: Setup
        PersistentStore.setLong(LibreSamplePeriod.STORE_DETECTED_PERIOD, 123_456L);

        // :: Act
        LibreSamplePeriod.restoreDetected();

        // :: Verify
        assertThat(LibreSamplePeriod.detectedPeriodMs()).isEqualTo(FIVE_MINUTES);
    }

    // ================================================ the old checkbox ===============================================

    /** A ticked old checkbox becomes always one minute when the setting has no value. */
    @Test
    public void migrateLegacyOneMinute_boxTicked_settingBecomesSixty() {
        // :: Setup
        final SharedPreferences prefs = freshPrefs();
        prefs.edit().putBoolean(LEGACY_ONE_MINUTE, true).commit();

        // :: Act
        LibreSamplePeriod.migrateLegacyOneMinute(prefs);

        // :: Verify
        assertThat(prefs.getString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, null)).isEqualTo("60");
    }

    /** With no box, or a box that is not ticked, nothing is written: the default is what such a user gets. */
    @Test
    public void migrateLegacyOneMinute_boxAbsentOrNotTicked_writesNothing() {
        // :: Setup
        final SharedPreferences prefs = freshPrefs();

        // :: Act
        LibreSamplePeriod.migrateLegacyOneMinute(prefs);
        prefs.edit().putBoolean(LEGACY_ONE_MINUTE, false).commit();
        LibreSamplePeriod.migrateLegacyOneMinute(prefs);

        // :: Verify
        assertThat(prefs.contains(LibreSamplePeriod.PREF_SAMPLE_INTERVAL)).isFalse();
    }

    /** A setting that has a value is left as it is, and so is the box. */
    @Test
    public void migrateLegacyOneMinute_settingGiven_leftAlone() {
        // :: Setup
        final SharedPreferences prefs = freshPrefs();
        prefs.edit().putBoolean(LEGACY_ONE_MINUTE, true).putString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, "auto")
                .commit();

        // :: Act
        LibreSamplePeriod.migrateLegacyOneMinute(prefs);

        // :: Verify
        assertThat(prefs.getString(LibreSamplePeriod.PREF_SAMPLE_INTERVAL, null)).isEqualTo("auto");
        assertThat(prefs.getBoolean(LEGACY_ONE_MINUTE, false)).isTrue();
    }

    private static SharedPreferences freshPrefs() {
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication());
        prefs.edit().clear().commit();
        return prefs;
    }

    // =============================================== the setting's texts =============================================

    /** The list gives the stored values the modes are read from, in the same order, and a label for each. */
    @Test
    public void settingList_valuesAreTheModes_eachWithALabel() {
        // :: Setup
        final Resources resources = RuntimeEnvironment.getApplication().getResources();

        // :: Act
        final String[] values = resources.getStringArray(R.array.LibreSampleIntervalValues);
        final String[] entries = resources.getStringArray(R.array.LibreSampleIntervalEntries);

        // :: Verify
        final List<String> modes = new ArrayList<>();
        for (final LibreSamplePeriod.Mode mode : LibreSamplePeriod.Mode.values()) {
            modes.add(mode.value);
        }
        assertThat(Arrays.asList(values)).containsExactlyElementsIn(modes).inOrder();
        assertThat(entries).hasLength(values.length);
    }

    /** The labels and the status texts of the setting, as the user reads them in English. */
    @Test
    public void settingTexts_english() {
        // :: Setup
        final Resources resources = RuntimeEnvironment.getApplication().getResources();

        // :: Verify
        assertThat(resources.getString(R.string.libre_sample_interval_title)).isEqualTo("Libre sample interval");
        assertThat(resources.getStringArray(R.array.LibreSampleIntervalEntries)).asList().containsExactly(
                "Automatic (follow the source)", "Always 1 minute", "Always 5 minutes").inOrder();
        assertThat(resources.getString(R.string.libre_sample_interval_detected_one_minute))
                .isEqualTo("Automatic, 1 minute detected");
        assertThat(resources.getString(R.string.libre_sample_interval_detected_five_minutes))
                .isEqualTo("Automatic, 5 minutes detected");
        assertThat(resources.getString(R.string.libre_sample_interval_summary))
                .contains("Automatic follows what the source delivers");
        assertThat(resources.getString(R.string.libre_sample_interval_summary)).contains("Always 1 minute");
    }

    /** Every text of the setting has a Russian text of its own, and the summary names the Russian label it refers to. */
    @Config(qualifiers = "ru")
    @Test
    public void settingTexts_russian_everyTextTranslated() {
        // :: Setup
        final Resources resources = RuntimeEnvironment.getApplication().getResources();
        final int[] texts = {
                R.string.libre_sample_interval_title,
                R.string.libre_sample_interval_summary,
                R.string.libre_sample_interval_auto,
                R.string.libre_sample_interval_one_minute,
                R.string.libre_sample_interval_five_minutes,
                R.string.libre_sample_interval_detected_one_minute,
                R.string.libre_sample_interval_detected_five_minutes};

        // :: Verify
        for (final int text : texts) {
            assertWithMessage(resources.getResourceEntryName(text)).that(resources.getString(text))
                    .containsMatch("\\p{IsCyrillic}");
        }
        assertThat(resources.getString(R.string.libre_sample_interval_summary))
                .contains("«" + resources.getString(R.string.libre_sample_interval_one_minute) + "»");
    }
}
