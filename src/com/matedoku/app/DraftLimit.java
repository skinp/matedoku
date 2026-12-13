package com.matedoku.app;

/**
 * Draft (ghost Mate) limit rules, v1.13. Pure Java so the JVM
 * harness can test them directly; MainActivity is only wiring.
 *
 * Captain's final rule: drafting was abusive (the whole board
 * could be ghosted), so ghosts are capped CONCURRENTLY — at most
 * {@link #limitForSize} ghosts on the board at once, depending
 * on board size:
 *
 *   5x5 -> 1    6x6 -> 2    7x7 -> 2    8x8 -> 3    9x9 -> 3    10x10 -> 3
 *
 * Removing or clearing a ghost frees its slot immediately; there
 * is no per-game placement budget and no mode selector. A tap
 * that would exceed the limit places nothing and costs nothing
 * (no heart, no action, no undo entry) — the caller just gives
 * feedback showing count/limit, e.g. "2/3".
 *
 * Invariant: a board never carries more ghosts than its size
 * limit in v1.13. Legacy (v1.12) boards restored with more are
 * trimmed to the first limit-many ghosts (row-major) by
 * {@link #trimExcess}.
 */
public final class DraftLimit {
    private DraftLimit() { }

    // What tapping the Draft button does (v1.13 reclick rule).
    public static final int RECLICK_ENTER = 0;          // off -> on
    public static final int RECLICK_CLEAR_AND_STAY = 1; // on + ghosts
    public static final int RECLICK_EXIT = 2;           // on, no ghosts

    /** Concurrent ghost cap for an n x n board. */
    public static int limitForSize(int n) {
        int i = Math.max(0, Math.min(GameConfig.DRAFT_CAPS.length - 1,
                n - GameConfig.MIN_SIZE));
        return GameConfig.DRAFT_CAPS[i];
    }

    /** Live ghost Mates on the board. */
    public static int ghostCount(int[][] state) {
        if (state == null) return 0;
        int count = 0;
        for (int[] row : state)
            if (row != null)
                for (int v : row) if (v == Eliminations.DRAFT) count++;
        return count;
    }

    /** Ghost slots still free on an n x n board, 0..limit. */
    public static int remaining(int n, int ghosts) {
        return Math.max(0, Math.min(limitForSize(n),
                limitForSize(n) - ghosts));
    }

    /** May a new ghost be placed on an n x n board? */
    public static boolean canPlace(int n, int ghosts) {
        return ghosts < limitForSize(n);
    }

    /** "count/limit" label, e.g. "2/3" — badge, chip, feedback. */
    public static String countLabel(int n, int ghosts) {
        return Math.max(0, ghosts) + "/" + limitForSize(n);
    }

    /**
     * Draft button tap: entering Draft when off; while on, a
     * reclick with ghosts present clears them all automatically
     * and stays in Draft (tap again, now ghost-free, to exit);
     * a reclick with no ghosts exits Draft.
     */
    public static int reclickAction(boolean draftModeOn, int ghosts) {
        if (!draftModeOn) return RECLICK_ENTER;
        return ghosts > 0 ? RECLICK_CLEAR_AND_STAY : RECLICK_EXIT;
    }

    /**
     * Enforce the size cap on a restored/undone legacy board:
     * keep the first limit-many ghosts row-major, clear the rest.
     * Returns how many were removed.
     */
    public static int trimExcess(int[][] state) {
        if (state == null) return 0;
        int limit = limitForSize(state.length);
        int kept = 0, removed = 0;
        for (int r = 0; r < state.length; r++) {
            if (state[r] == null) continue;
            for (int c = 0; c < state[r].length; c++) {
                if (state[r][c] != Eliminations.DRAFT) continue;
                if (kept < limit) kept++;
                else { state[r][c] = Eliminations.EMPTY; removed++; }
            }
        }
        return removed;
    }
}
