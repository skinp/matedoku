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
     * forced Mates were placed for them. The solve counts
     * everywhere and can still be clean (v1.21): autofinish
     * alone never disqualifies a clean solve.
     */
    public boolean autofinished;
    /**
     * v1.17: Zen mode was on at some point during this attempt.
     * The solve then sets a Zen personal best, never a Normal
     * one, even if Zen is toggled back off before the last Mate.
     */
    public boolean zenUsed;
    /**
     * v1.19: a Mate has been placed at least once this attempt
     * (correct placement; removing/undoing it does not un-start
     * the attempt). With heartsLost/hints this gates whether a
     * discard records at all — see started().
     */
    public boolean matePlaced;

    /** Fresh attempt: counters zeroed, not yet recorded. */
    public void reset() {
        heartsLost = hints = drafts = 0;
        strikes = mistakes = actions = 0;
        recorded = false;
        autofinished = false;
        zenUsed = false;
        matePlaced = false;
    }

    /**
     * Clean: no hearts lost, no hints, no mistakes (Zen included).
     * Autofinish does not affect clean (v1.21 owner decision):
     * Finish it only places Mates that were already forced.
     */
    public boolean isClean() {
        return heartsLost == 0 && hints == 0 && mistakes == 0;
    }

    /**
     * v1.19 started rule (owner decision 2026-12-11): an attempt
     * counts as started only once a Mate has been placed, a
     * heart lost, or a hint credit spent. X marks, draft ghosts,
     * timer elapsed, and menu browsing do not start it, so
     * changing grid size/difficulty (or New puzzle / Restart)
     * before that point records nothing — no abandoned or
     * restarted row, no streak reset.
     */
    public boolean started() {
        return matePlaced || heartsLost > 0 || hints > 0;
    }

    /**
     * Record each attempt once. Solved attempts always record;
     * abandoned/restarted attempts record only once started()
     * (see above), regardless of actions or elapsed time.
     */
    public boolean shouldRecord(int result, long elapsedMs) {
        if (recorded) return false;
        return result == Stats.RESULT_SOLVED || started();
    }
}
