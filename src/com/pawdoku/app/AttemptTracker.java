package com.pawdoku.app;

/**
 * Counters for the current attempt, extracted from MainActivity so
 * the clean-solve and record-or-skip rules are unit-testable.
 * Board-level state (hearts, restarts of the same board) stays with
 * the activity; this owns only per-attempt accounting.
 */
public final class AttemptTracker {
    public int heartsLost, hints, drafts, strikes, mistakes, actions;
    public boolean recorded = true;

    /** Fresh attempt: counters zeroed, not yet recorded. */
    public void reset() {
        heartsLost = hints = drafts = 0;
        strikes = mistakes = actions = 0;
        recorded = false;
    }

    /** Clean: no hearts lost, no hints, no mistakes (Zen included). */
    public boolean isClean() {
        return heartsLost == 0 && hints == 0 && mistakes == 0;
    }

    /**
     * Record each attempt once. Untouched boards (no actions and
     * under 5s) aren't recorded, so restart/difficulty spam stays
     * clean; solved attempts always record.
     */
    public boolean shouldRecord(int result, long elapsedMs) {
        if (recorded) return false;
        return result == Stats.RESULT_SOLVED
                || actions != 0 || elapsedMs >= 5000;
    }
}
