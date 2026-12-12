package com.pawdoku.app;

import java.util.ArrayList;
import java.util.List;

/**
 * "Finish it" detection, v1.15. Pure Java so the JVM harness can
 * test the soundness rules directly; MainActivity is only wiring.
 *
 * The button appears only when the endgame is already trivial:
 * at least one Mate remains, and EVERY remaining Mate is a forced
 * single right now — the candidate set of each remaining row is
 * exactly its solution cell (which also makes it the sole
 * candidate of its column and region). This is simultaneous, not
 * a singles cascade: if placing one forced Mate would only then
 * force the next, real (if easy) deduction remains and the
 * button stays hidden.
 *
 * Candidates are cells that could still hold a Mate given the
 * current marks: EMPTY or DRAFT cells not eliminated by a placed
 * Mate (row / column / region / touching — the auto-X rule).
 *  - Manual X counts as an elimination (it is the player's own
 *    deduction), but a manual X on a solution cell contradicts
 *    the board: that row's candidate set no longer contains its
 *    Mate, so detection fails and the button hides until the
 *    mark is removed.
 *  - Wrong-guess red X also counts: the game itself confirmed
 *    that cell holds no Mate, so it is a sound elimination and
 *    never blocks the button by itself.
 *  - Draft ghosts never eliminate anything (they are unchecked
 *    hypotheses): a ghost on a non-solution candidate keeps that
 *    cell a candidate and can keep the button hidden; a ghost
 *    sitting on the solution cell is fine and is overwritten by
 *    the cascade.
 *  - A placed Mate that is not on its row's solution cell (not
 *    reachable in normal play) fails detection outright.
 *
 * Setting defaults ON; the player can turn it off in Settings.
 */
public final class AutoFinish {
    private AutoFinish() { }

    /** SharedPreferences key (same "pawdoku" prefs file as always). */
    public static final String PREF_KEY = "finishItEnabled";

    /** Default for a fresh install / pre-v1.15 upgrade: on. */
    public static final boolean DEFAULT_ENABLED = GameConfig.DEFAULT_FINISH_ENABLED;

    /**
     * Should the button show right now? Only when the setting is
     * on, the board is live (not solved/locked/lost, not still
     * generating), the player is not in Draft mode or paused
     * behind the veil, and detection found remaining forced
     * Mates. Draft mode hides it even if the board qualifies:
     * ghosts are hypotheses, and finishing from inside Draft
     * would blur what was committed.
     */
    public static boolean shouldShow(boolean enabled, boolean draftMode,
                                     boolean boardDone,
                                     boolean manualPaused,
                                     boolean generating,
                                     int remainingCount) {
        return enabled && !draftMode && !boardDone && !manualPaused
                && !generating && remainingCount > 0;
    }

    /**
     * Remaining forced Mate cells in row order, or null when the
     * endgame is not (yet) trivially forced. Null covers: no
     * Mates remaining (already solved), any remaining row with
     * zero or 2+ candidates, a candidate set that is a singleton
     * but not the solution cell, a manual/wrong X on a solution
     * cell, a misplaced Mate, and malformed input.
     */
    public static List<int[]> remainingCells(int[][] region,
                                             int[] solutionCol,
                                             int[][] state) {
        if (region == null || solutionCol == null || state == null)
            return null;
        int n = state.length;
        if (n == 0 || region.length != n || solutionCol.length != n)
            return null;
        for (int r = 0; r < n; r++)
            if (region[r] == null || state[r] == null
                    || region[r].length != n || state[r].length != n
                    || solutionCol[r] < 0 || solutionCol[r] >= n)
                return null;
        // The solution itself must be a legal placement, otherwise
        // "forced" has no meaning (defensive; generated boards are).
        boolean[] usedCol = new boolean[n], usedRegion = new boolean[n];
        for (int r = 0; r < n; r++) {
            int c = solutionCol[r], g = region[r][c];
            if (g < 0 || g >= n || usedCol[c] || usedRegion[g])
                return null;
            if (r > 0 && Math.abs(c - solutionCol[r - 1]) < 2)
                return null;
            usedCol[c] = true;
            usedRegion[g] = true;
        }
        // Every placed Mate must be a solution Mate, at most one
        // per row (the game enforces this; verify anyway).
        boolean[] rowPlaced = new boolean[n];
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                if (state[r][c] != Eliminations.MATE) continue;
                if (c != solutionCol[r] || rowPlaced[r]) return null;
                rowPlaced[r] = true;
            }
        List<int[]> remaining = new ArrayList<>();
        for (int r = 0; r < n; r++) {
            if (rowPlaced[r]) continue;
            int candidates = 0, candidateCol = -1;
            for (int c = 0; c < n; c++) {
                if (!isCandidate(region, state, r, c)) continue;
                candidates++;
                candidateCol = c;
            }
            // Forced single AND it is the solution cell. A manual
            // X on the solution cell lands here as 0 candidates
            // (or a wrong singleton): not forced, button hidden.
            if (candidates != 1 || candidateCol != solutionCol[r])
                return null;
            remaining.add(new int[]{r, candidateCol});
        }
        return remaining.isEmpty() ? null : remaining;
    }

    /**
     * Candidate = could still hold this row's Mate: EMPTY or a
     * draft ghost (ghosts eliminate nothing, including themselves),
     * not auto-eliminated by a placed Mate. Manual X and wrong
     * red X are eliminations, never candidates.
     */
    static boolean isCandidate(int[][] region, int[][] state,
                               int r, int c) {
        int s = state[r][c];
        if (s != Eliminations.EMPTY && s != Eliminations.DRAFT)
            return false;
        int n = state.length;
        for (int mr = 0; mr < n; mr++)
            for (int mc = 0; mc < n; mc++) {
                if (state[mr][mc] != Eliminations.MATE) continue;
                if (mr == r || mc == c
                        || region[mr][mc] == region[r][c]
                        || (Math.abs(mr - r) <= 1
                                && Math.abs(mc - c) <= 1))
                    return false;
            }
        return true;
    }
}
