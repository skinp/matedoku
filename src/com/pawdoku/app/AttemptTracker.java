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
    /**
     * v1.15: the player tapped "Finish it" and the remaining
     * forced Mates were placed for them. The solve still counts
     * (streak, daily lock, totals) but is never a clean solve.
     */
    public boolean autofinished;
    /**
     * v1.17: Zen mode was on at some point during this attempt.
     * The solve then sets a Zen personal best, never a Normal
     * one, even if Zen is toggled back off before the last Mate.
     */
    public boolean zenUsed;

    /** Fresh attempt: counters zeroed, not yet recorded. */
    public void reset() {
        heartsLost = hints = drafts = 0;
        strikes = mistakes = actions = 0;
        recorded = false;
        autofinished = false;
        zenUsed = false;
    }

    /**
     * Clean: no hearts lost, no hints, no mistakes (Zen included),
     * and not autofinished — Finish it places Mates for the
     * player, however forced they were.
     */
    public boolean isClean() {
        return heartsLost == 0 && hints == 0 && mistakes == 0
                && !autofinished;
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
