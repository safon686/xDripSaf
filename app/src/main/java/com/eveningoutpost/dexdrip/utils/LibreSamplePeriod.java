package com.eveningoutpost.dexdrip.utils;

import static com.eveningoutpost.dexdrip.utils.LibreSamplePeriodDetector.FIVE_MINUTES_MS;
import static com.eveningoutpost.dexdrip.utils.LibreSamplePeriodDetector.ONE_MINUTE_MS;

import android.content.SharedPreferences;

import com.eveningoutpost.dexdrip.utilitymodels.PersistentStore;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;

/**
 * The sample period of the Libre collectors, the Libre receiver and Li3, as the "Libre sample interval" setting gives
 * it. It is read each time it is asked for, so that a change of the setting takes effect at once and not at the next
 * start.
 * <p>
 * Automatic follows the source for the Libre receiver, through the decision of {@link LibreSamplePeriodDetector}. Li3
 * has no detection, so for it automatic is five minutes and only always one minute gives one.
 */
public final class LibreSamplePeriod {

    public static final String PREF_SAMPLE_INTERVAL = "libre_sample_interval";
    /** The checkbox that setting replaced: where the setting has no value, a ticked box still means one minute. */
    static final String PREF_LEGACY_ONE_MINUTE = "libre_one_minute";

    /** Where the decision of the detector, and when it was made, are kept for the next start. */
    static final String STORE_DETECTED_PERIOD = "libre-detected-sample-period";
    static final String STORE_DETECTED_AT = "libre-detected-sample-period-at";

    /** What the setting asks for. */
    public enum Mode {
        /** Follow what the source delivers. */
        AUTO("auto"),
        ONE_MINUTE("60"),
        FIVE_MINUTES("300");

        /** As stored in the setting. */
        public final String value;

        Mode(final String value) {
            this.value = value;
        }
    }

    /** Kept, as the period is asked for often and values() makes a copy each time. */
    private static final Mode[] MODES = Mode.values();

    /**
     * What the detector decided for the Libre receiver, and when: five minutes and no time until it has decided
     * something. Written by the receiver with its lock held, read from any thread.
     */
    private static volatile long detectedPeriodMs = FIVE_MINUTES_MS;
    private static volatile long detectedAtMs;

    private LibreSamplePeriod() {
    }

    /**
     * @return the mode the setting gives; where it has no value the old checkbox decides, and a value that is none of
     * the three is {@link Mode#AUTO}
     */
    public static Mode mode() {
        final String stored = Pref.getString(PREF_SAMPLE_INTERVAL, null);
        if (stored == null) {
            return Pref.getBooleanDefaultFalse(PREF_LEGACY_ONE_MINUTE) ? Mode.ONE_MINUTE : Mode.AUTO;
        }
        for (final Mode mode : MODES) {
            if (mode.value.equals(stored)) {
                return mode;
            }
        }
        return Mode.AUTO;
    }

    /**
     * @param type the Libre receiver or Li3
     * @return the sample period in milliseconds, for the mode now set
     */
    public static long periodMs(final DexCollectionType type) {
        switch (mode()) {
            case ONE_MINUTE:
                return ONE_MINUTE_MS;
            case FIVE_MINUTES:
                return FIVE_MINUTES_MS;
            default:
                return type == DexCollectionType.LibreReceiver ? detectedPeriodMs : FIVE_MINUTES_MS;
        }
    }

    /** @return the period the detector decided for the Libre receiver, whatever the mode is; five minutes at first */
    public static long detectedPeriodMs() {
        return detectedPeriodMs;
    }

    /** @return when the detector decided it, or 0 when it has decided nothing */
    public static long detectedAtMs() {
        return detectedAtMs;
    }

    /**
     * Takes a decision of the detector: it is in use at once, and kept for the next start. The receiver calls it with
     * its lock held, and only when the decision changes.
     */
    public static void setDetected(final long periodMs, final long decidedAtMs) {
        detectedPeriodMs = periodMs;
        detectedAtMs = decidedAtMs;
        PersistentStore.setLong(STORE_DETECTED_PERIOD, periodMs);
        PersistentStore.setLong(STORE_DETECTED_AT, decidedAtMs);
    }

    /** Takes back the decision that was kept, as the app starts. Where none was kept it is five minutes. */
    public static void restoreDetected() {
        final long period = PersistentStore.getLong(STORE_DETECTED_PERIOD);
        detectedPeriodMs = period == ONE_MINUTE_MS ? ONE_MINUTE_MS : FIVE_MINUTES_MS;
        detectedAtMs = PersistentStore.getLong(STORE_DETECTED_AT);
    }

    /**
     * Moves a ticked old checkbox to the setting that replaced it, so that a user who had one-minute readings keeps
     * them. It has to run before the defaults are loaded, which would give the setting a value of its own, and it does
     * nothing once the setting has one, so it may run at every start.
     */
    public static void migrateLegacyOneMinute(final SharedPreferences prefs) {
        if (!prefs.contains(PREF_SAMPLE_INTERVAL) && prefs.getBoolean(PREF_LEGACY_ONE_MINUTE, false)) {
            prefs.edit().putString(PREF_SAMPLE_INTERVAL, Mode.ONE_MINUTE.value).apply();
        }
    }
}
