package com.eveningoutpost.dexdrip.utils;

import static com.eveningoutpost.dexdrip.utilitymodels.Constants.MINUTE_IN_MS;
import static com.eveningoutpost.dexdrip.utilitymodels.Constants.SECOND_IN_MS;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Works out from the readings a Libre source sends whether it delivers a new value every minute or only every five
 * minutes, for the automatic Libre sample interval.
 * <p>
 * The spacing of the readings is not enough: some sources send a reading every minute but repeat each value for five
 * minutes, so the readings are one minute apart and the data is five. The spacing is therefore checked together with
 * how the values change. A source whose value changes at almost every reading is taken as one-minute data, one whose
 * value changes only every five minutes as five-minute data, and anything else, such as a flat stretch, leaves the
 * period as it is.
 * <p>
 * Only live readings count: one that reaches the phone long after its own time, as the backlog a source sends in a
 * burst after a reconnection does, says nothing about the rate. A pause between readings starts the evidence again
 * and leaves the period as it is. The period changes only when the evidence has held for several readings in a row
 * and a minimum time has passed since the last change, so a flat stretch or a jittery clock does not make it flap.
 * <p>
 * It starts at five minutes, the safe side: the five-minute handling works on any source, while the one-minute
 * handling of a five-minute source would store each value five times. For the same reason a new sensor, which may be
 * of the other kind, puts the period back to five minutes at once and starts the evidence again. A reading with no
 * serial number is taken as the sensor before it, and the first serial number seen is not a new sensor.
 * <p>
 * Pure Java: the caller gives the times, keeps one instance and calls it from one thread at a time.
 * <p>
 * Every threshold below is a first estimate. Tune them with captures from real sources, not by reasoning.
 */
public final class LibreSamplePeriodDetector {

    public static final long ONE_MINUTE_MS = MINUTE_IN_MS;
    public static final long FIVE_MINUTES_MS = 5 * MINUTE_IN_MS;

    // ---- which readings count ----

    /** A reading is live when it reaches the phone no later than this after its own time. */
    static final long LIVE_MAX_AGE_MS = 120 * SECOND_IN_MS;
    /** ... and no earlier than this before it, as the clock of the sender may run a little ahead of the phone's. */
    static final long LIVE_MAX_AHEAD_MS = 30 * SECOND_IN_MS;
    /** A pause this long between live readings starts the evidence again. */
    static final long GAP_MS = 15 * MINUTE_IN_MS;

    // ---- the spacing of the readings ----

    /** How many of the latest spacings are looked at, and the fewest that make a decision possible. */
    static final int CADENCE_INTERVALS = 8;
    /** A median spacing up to this is one reading a minute. */
    static final long ONE_MINUTE_MEDIAN_MAX_MS = 75 * SECOND_IN_MS;
    /** A median spacing from this is one reading in five minutes. Between the two the period stays as it is. */
    static final long FIVE_MINUTE_MEDIAN_MIN_MS = 150 * SECOND_IN_MS;

    // ---- how the values change, for readings a minute apart ----

    /** Two values closer than this are the same value. */
    static final double CHANGE_TOLERANCE_MGDL = 0.05;
    /**
     * Real one-minute data: the latest changes of value, this many, each come at most this long after the one before.
     */
    static final int REAL_CHANGES = 3;
    static final long REAL_MAX_BETWEEN_CHANGES_MS = 3 * MINUTE_IN_MS;
    /**
     * Five-minute data repeated every minute: the latest changes of value, this many, each come this long after the one
     * before, give or take. It takes more than for real data because real data that is rounded, to 0.1 mmol/L or to
     * whole mg/dL, on a slow trend changes about every five minutes too: three changes in a row that far apart happen
     * by chance, five in a row are rare.
     */
    static final int STAIR_CHANGES = 5;
    static final long STAIR_MIN_BETWEEN_CHANGES_MS = 270 * SECOND_IN_MS;
    static final long STAIR_MAX_BETWEEN_CHANGES_MS = 330 * SECOND_IN_MS;

    /**
     * How many of the latest live readings are kept: the changes of value that five-minute data needs, five readings
     * apart at one reading a minute, and the spacings the cadence check looks at.
     */
    static final int RING_SIZE = STAIR_CHANGES * 5 + CADENCE_INTERVALS;

    // ---- changing the period ----

    /** How many readings in a row must point to the other period before it is taken. */
    static final int CONFIRMATIONS = 3;
    /** The least time between two changes of the period. */
    static final long MIN_DWELL_MS = 10 * MINUTE_IN_MS;

    /** What the changes of value say about the source. */
    private enum Repeat {
        /** The value changes at almost every reading. */
        REAL,
        /** The value changes only every five minutes. */
        STAIR,
        /** Neither, or too few changes to tell. */
        UNKNOWN
    }

    private static final class Sample {
        final long timestampMs;
        final double mgdl;

        Sample(final long timestampMs, final double mgdl) {
            this.timestampMs = timestampMs;
            this.mgdl = mgdl;
        }
    }

    /** The latest live readings of one sensor, the newest last. */
    private final ArrayList<Sample> ring = new ArrayList<>(RING_SIZE + 1);
    private String serial;
    private long periodMs;
    private long decidedAtMs;
    private int confirmations;

    /**
     * @param periodMs    the period decided before, or anything else (for example 0, when none was saved) to start
     *                    at five minutes
     * @param decidedAtMs when that period was decided, for the minimum time between two changes
     */
    public LibreSamplePeriodDetector(final long periodMs, final long decidedAtMs) {
        this.periodMs = periodMs == ONE_MINUTE_MS ? ONE_MINUTE_MS : FIVE_MINUTES_MS;
        this.decidedAtMs = decidedAtMs;
    }

    /** @return {@link #ONE_MINUTE_MS} or {@link #FIVE_MINUTES_MS} */
    public long periodMs() {
        return periodMs;
    }

    /** @return when the period was last decided, as given to the constructor or to {@link #onSample} */
    public long decidedAtMs() {
        return decidedAtMs;
    }

    /**
     * Takes one reading from the source.
     *
     * @param serial       the sensor's serial number; none, null or empty, is taken as the sensor before
     * @param timestampMs  the time the sender gives the reading
     * @param mgdl         the value in mg/dL
     * @param receivedAtMs the time the reading reached the phone
     * @return true when this reading changed the period, which another sensor's first reading does when it was one
     * minute
     */
    public boolean onSample(final String serial, final long timestampMs, final double mgdl, final long receivedAtMs) {
        if (Double.isNaN(mgdl) || Double.isInfinite(mgdl)) {
            return false;
        }
        final long age = receivedAtMs - timestampMs;
        if (age > LIVE_MAX_AGE_MS || age < -LIVE_MAX_AHEAD_MS) {
            return false; // not live: a backlog, or a clock far from the phone's, says nothing about the rate
        }
        boolean backToFive = false;
        if (rememberSerial(serial)) {
            // the readings of another sensor are no evidence for this one, which may be of the other kind
            forgetReadings();
            backToFive = periodMs != FIVE_MINUTES_MS;
            if (backToFive) {
                periodMs = FIVE_MINUTES_MS;
                decidedAtMs = receivedAtMs;
            }
        } else if (!ring.isEmpty()) {
            final long step = timestampMs - ring.get(ring.size() - 1).timestampMs;
            if (step <= 0) {
                return false; // a repeat of a reading, or one older than the newest
            }
            if (step > GAP_MS) {
                forgetReadings();
            }
        }
        ring.add(new Sample(timestampMs, mgdl));
        if (ring.size() > RING_SIZE) {
            ring.remove(0);
        }
        return decide(receivedAtMs) || backToFive;
    }

    /**
     * Remembers the serial number of a reading.
     *
     * @return true when it is another sensor's than the one before. A reading with no serial number is taken as the
     * sensor before it, and the first serial number seen is not another sensor's: there is nothing to compare it with.
     */
    private boolean rememberSerial(final String serial) {
        if (serial == null || serial.isEmpty()) {
            return false;
        }
        final boolean other = this.serial != null && !serial.equals(this.serial);
        this.serial = serial;
        return other;
    }

    private void forgetReadings() {
        ring.clear();
        confirmations = 0;
    }

    private boolean decide(final long nowMs) {
        if (ring.size() - 1 < CADENCE_INTERVALS) {
            confirmations = 0;
            return false;
        }
        final long median = medianOfLatestIntervals();
        final boolean oneMinuteSpacing = median <= ONE_MINUTE_MEDIAN_MAX_MS;
        final boolean fiveMinuteSpacing = median >= FIVE_MINUTE_MEDIAN_MIN_MS;
        final Repeat repeat = oneMinuteSpacing ? repeatOfLatestChanges() : Repeat.UNKNOWN;
        final boolean pointsToOther = periodMs == FIVE_MINUTES_MS
                ? oneMinuteSpacing && repeat == Repeat.REAL
                : fiveMinuteSpacing || repeat == Repeat.STAIR;
        confirmations = pointsToOther ? confirmations + 1 : 0;
        if (confirmations < CONFIRMATIONS) {
            return false;
        }
        final long sinceDecided = nowMs - decidedAtMs;
        if (sinceDecided >= 0 && sinceDecided < MIN_DWELL_MS) {
            return false; // a clock set back is not a reason to wait
        }
        periodMs = periodMs == FIVE_MINUTES_MS ? ONE_MINUTE_MS : FIVE_MINUTES_MS;
        decidedAtMs = nowMs;
        confirmations = 0;
        return true;
    }

    /** The median of the spacings between the latest readings; only called when there are enough of them. */
    private long medianOfLatestIntervals() {
        final long[] intervals = new long[CADENCE_INTERVALS];
        final int newest = ring.size() - 1;
        for (int i = 0; i < CADENCE_INTERVALS; i++) {
            intervals[i] = ring.get(newest - i).timestampMs - ring.get(newest - i - 1).timestampMs;
        }
        Arrays.sort(intervals);
        return (intervals[CADENCE_INTERVALS / 2 - 1] + intervals[CADENCE_INTERVALS / 2]) / 2;
    }

    /**
     * Compares the times of the latest changes of value, which are what tell real minutes from repeated ones: the
     * latest {@link #REAL_CHANGES} close together are real minutes, the latest {@link #STAIR_CHANGES} five minutes
     * apart are repeated five-minute values.
     */
    private Repeat repeatOfLatestChanges() {
        final long[] changedAt = new long[STAIR_CHANGES]; // newest first
        int found = 0;
        for (int i = ring.size() - 1; i > 0 && found < STAIR_CHANGES; i--) {
            if (Math.abs(ring.get(i).mgdl - ring.get(i - 1).mgdl) > CHANGE_TOLERANCE_MGDL) {
                changedAt[found++] = ring.get(i).timestampMs;
            }
        }
        if (found >= REAL_CHANGES && spacedBetween(changedAt, REAL_CHANGES, 0, REAL_MAX_BETWEEN_CHANGES_MS)) {
            return Repeat.REAL;
        }
        if (found >= STAIR_CHANGES && spacedBetween(changedAt, STAIR_CHANGES, STAIR_MIN_BETWEEN_CHANGES_MS,
                STAIR_MAX_BETWEEN_CHANGES_MS)) {
            return Repeat.STAIR;
        }
        return Repeat.UNKNOWN;
    }

    /** Whether each of the newest count changes, newest first, came between min and max after the one before it. */
    private static boolean spacedBetween(final long[] changedAt, final int count, final long minMs, final long maxMs) {
        for (int i = 1; i < count; i++) {
            final long between = changedAt[i - 1] - changedAt[i];
            if (between < minMs || between > maxMs) {
                return false;
            }
        }
        return true;
    }
}
