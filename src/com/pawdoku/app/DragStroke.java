package com.pawdoku.app;

/**
 * Drag-paint / drag-erase X strokes, extracted from BoardView so
 * the rules are unit-testable.
 *
 * Validation of the pre-fix behaviour (v1.10): paintX only painted
 * EMPTY cells, so swiping across manual X marks did nothing —
 * Captain's report was correct, drag-remove did not work.
 *
 * Rules: the stroke mode is fixed by the starting cell. Starting
 * on a manual X erases manual X across every swiped cell; starting
 * on an empty (non-auto-X) cell paints X. Starting anywhere else
 * (Mate, red wrong X, draft ghost, derived auto-X) is no stroke
 * at all. Within a stroke, auto-X cells are skipped (derived, not
 * manual state) and Mate/red-X/draft cells are never touched.
 * The caller pushes one undo snapshot per stroke.
 */
public final class DragStroke {
    private DragStroke() { }

    public static final int NONE = 0;
    public static final int PAINT = 1;
    public static final int ERASE = 2;

    // Double-tap in Draft mode (v1.12, setting default ON).
    public static final int DT_NORMAL = 0;       // not intercepted
    public static final int DT_EXIT_ONLY = 1;    // leave Draft, no mark
    public static final int DT_COMMIT_GHOST = 2; // ghost -> real Mate

    /**
     * What a double-tap does. Only intercepted while Draft mode is
     * active AND the "Double-tap exits Draft" setting is on;
     * otherwise the normal double-tap-to-place-Mate gesture runs.
     * cellState is the cell's state BEFORE the double-tap sequence
     * (the first tap's ghost toggle is reverted by the caller, so
     * double-tapping a ghost commits it instead of removing it).
     * A ghost commits as a real Mate attempt (normal heart/win
     * rules, drafts cleared); no ghost just exits Draft.
     */
    public static int doubleTapAction(boolean draftMode,
                                      boolean settingOn, int cellState) {
        if (!draftMode || !settingOn) return DT_NORMAL;
        return cellState == Eliminations.DRAFT
                ? DT_COMMIT_GHOST : DT_EXIT_ONLY;
    }

    /** Stroke mode decided by the cell the drag starts on. */
    public static int modeFor(int startState, boolean startAutoX) {
        if (startState == Eliminations.MANUAL_X) return ERASE;
        if (startState == Eliminations.EMPTY && !startAutoX) return PAINT;
        return NONE;
    }

    /** Apply the stroke to one cell; true if the cell changed. */
    public static boolean apply(int[][] region, int[][] state,
                                int r, int c, int mode) {
        if (mode == NONE || state == null
                || r < 0 || r >= state.length
                || c < 0 || c >= state[r].length) return false;
        if (mode == PAINT) {
            if (state[r][c] != Eliminations.EMPTY
                    || Eliminations.isAutoX(region, state, r, c)) return false;
            state[r][c] = Eliminations.MANUAL_X;
            return true;
        }
        // ERASE: manual X only; derived auto-X has no manual mark
        // underneath to remove, and other states keep their own.
        if (state[r][c] != Eliminations.MANUAL_X) return false;
        state[r][c] = Eliminations.EMPTY;
        return true;
    }
}
