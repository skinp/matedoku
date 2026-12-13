package com.matedoku.app;

/**
 * Derived auto-X eliminations from correctly placed Mates.
 *
 * Auto-X is a view of the current board, not player state: it is
 * recomputed from MATE cells whenever needed and is never written
 * into the state grid. Removing a Mate (or undoing its placement)
 * therefore removes exactly the derived marks that are no longer
 * forced, while manual X marks survive untouched.
 *
 * A cell is auto-X only when it is otherwise empty and a placed
 * Mate shares its row, column or colour region, or touches it
 * orthogonally or diagonally. Manual X, wrong-guess red X and draft
 * ghosts keep their own rendering and are never reported as auto-X.
 * Draft preview eliminations (from ghost Mates) share the same
 * predicate; see {@link #draftPreview}.
 */
public final class Eliminations {
    private Eliminations() {}

    // Cell states stored in MainActivity's state grid. Auto-X and
    // draft preview are derived, never stored.
    public static final int EMPTY = 0;
    public static final int MANUAL_X = 1;
    public static final int MATE = 2;
    public static final int WRONG_X = 3;  // permanent red X, this attempt
    public static final int DRAFT = 4;    // ghost Mate, free/unchecked

    /** True if (r,c) is an empty cell eliminated by a placed Mate. */
    public static boolean isAutoX(int[][] region, int[][] state, int r, int c) {
        return isEliminatedBy(region, state, r, c, MATE);
    }

    /** Whole-board derived auto-X grid for rendering. */
    public static boolean[][] autoX(int[][] region, int[][] state) {
        return eliminatedGrid(region, state, MATE);
    }

    /**
     * Whole-board draft preview: empty cells a ghost Mate would
     * eliminate, excluding cells already auto-X from a real Mate
     * (those render as the stronger derived mark).
     */
    public static boolean[][] draftPreview(int[][] region, int[][] state) {
        boolean[][] preview = eliminatedGrid(region, state, DRAFT);
        boolean[][] auto = autoX(region, state);
        for (int r = 0; r < preview.length; r++)
            for (int c = 0; c < preview[r].length; c++)
                if (auto[r][c]) preview[r][c] = false;
        return preview;
    }

    private static boolean[][] eliminatedGrid(int[][] region, int[][] state,
                                              int pieceState) {
        if (state == null) return new boolean[0][0];
        int n = state.length;
        boolean[][] out = new boolean[n][n];
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                out[r][c] = isEliminatedBy(region, state, r, c, pieceState);
        return out;
    }

    private static boolean isEliminatedBy(int[][] region, int[][] state,
                                          int r, int c, int pieceState) {
        if (region == null || state == null
                || r < 0 || r >= state.length
                || c < 0 || c >= state[r].length
                || r >= region.length || c >= region[r].length
                || state[r][c] != EMPTY) return false;
        int n = state.length;
        if (region.length != n) return false;
        for (int mr = 0; mr < n; mr++)
            for (int mc = 0; mc < n; mc++) {
                if (mc >= region[mr].length
                        || state[mr][mc] != pieceState) continue;
                if (mr == r || mc == c
                        || region[mr][mc] == region[r][c]
                        || (Math.abs(mr - r) <= 1 && Math.abs(mc - c) <= 1))
                    return true;
            }
        return false;
    }
}
