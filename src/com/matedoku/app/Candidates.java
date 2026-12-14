package com.matedoku.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared candidate-grid helpers for the hint detectors
 * (HintLadder, player's marks) and the grader (Puzzle, fresh
 * board). Pure functions over a boolean candidate grid; the
 * callers own how candidates are derived and what an
 * elimination means, so sharing these cannot change boards.
 */
public final class Candidates {
    private Candidates() { }

    /** Candidate cells of one region, row-major. */
    public static List<int[]> regionCells(int[][] region,
                                          boolean[][] cand, int g) {
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < region.length; r++)
            for (int c = 0; c < region.length; c++)
                if (region[r][c] == g && cand[r][c])
                    out.add(new int[]{r, c});
        return out;
    }

    /** Bitmask of rows containing a candidate of region g. */
    public static int regionRowMask(int[][] region,
                                    boolean[][] cand, int g) {
        int mask = 0;
        for (int r = 0; r < region.length; r++)
            for (int c = 0; c < region.length; c++)
                if (region[r][c] == g && cand[r][c]) mask |= 1 << r;
        return mask;
    }

    /** As above, ignoring rows in placed[] (>= 0): the grader
     *  keeps a placed Mate's own cell marked candidate. */
    public static int regionRowMask(int[][] region,
                                    boolean[][] cand, int g,
                                    int[] placed) {
        int mask = 0;
        for (int r = 0; r < region.length; r++) {
            if (placed != null && placed[r] >= 0) continue;
            for (int c = 0; c < region.length; c++)
                if (region[r][c] == g && cand[r][c]) mask |= 1 << r;
        }
        return mask;
    }

    public static int regionColMask(int[][] region,
                                    boolean[][] cand, int g,
                                    int[] placed) {
        int mask = 0;
        for (int r = 0; r < region.length; r++) {
            if (placed != null && placed[r] >= 0) continue;
            for (int c = 0; c < region.length; c++)
                if (region[r][c] == g && cand[r][c]) mask |= 1 << c;
        }
        return mask;
    }

    /** Bitmask of columns containing a candidate of region g. */
    public static int regionColMask(int[][] region,
                                    boolean[][] cand, int g) {
        int mask = 0;
        for (int r = 0; r < region.length; r++)
            for (int c = 0; c < region.length; c++)
                if (region[r][c] == g && cand[r][c]) mask |= 1 << c;
        return mask;
    }

    /** Bitmask of regions with a candidate in row r. */
    public static int rowRegionMask(int[][] region,
                                    boolean[][] cand, int r) {
        int mask = 0;
        for (int c = 0; c < region.length; c++)
            if (cand[r][c]) mask |= 1 << region[r][c];
        return mask;
    }

    /** Bitmask of regions with a candidate in column c. */
    public static int colRegionMask(int[][] region,
                                    boolean[][] cand, int c) {
        int mask = 0;
        for (int r = 0; r < region.length; r++)
            if (cand[r][c]) mask |= 1 << region[r][c];
        return mask;
    }

    /** Two Mate cells can coexist: different column and region,
     *  not touching (rows are the caller's concern). */
    public static boolean compatible(int[][] region,
                                     int r1, int c1, int r2, int c2) {
        return c1 != c2 && region[r1][c1] != region[r2][c2]
                && !(Math.abs(r1 - r2) <= 1
                        && Math.abs(c1 - c2) <= 1);
    }

    /** Indices set in a mask, ascending. */
    public static List<Integer> maskIndices(int mask, int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++)
            if ((mask & (1 << i)) != 0) out.add(i);
        return out;
    }
}
