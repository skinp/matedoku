package com.matedoku.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Three-step hint ladder deductions, v1.16. Pure Java so the JVM
 * harness can test soundness directly; MainActivity is wiring.
 *
 * A deduction is found from the CURRENT candidate grid — EMPTY
 * or draft-ghost cells not eliminated by a placed Mate
 * (row/column/region/touching), with manual X and wrong red X
 * counting as eliminations (same candidate rule as AutoFinish).
 * Techniques, simplest first, mirroring the grader tiers in
 * Puzzle but computed on the player's marks, not a fresh board:
 *   blocked unit -> row/column/colour single -> pointing ->
 *   locking -> subset pair -> arc consistency -> nudge fallback.
 *
 * Soundness: every returned deduction's reveal target is a true
 * solution cell, and every step-2 elimination cell is verified
 * not to be a solution cell before the deduction is returned.
 * A deduction whose eliminations would include the solution
 * (only possible when a manual X contradicts the board) is
 * skipped, never shown. The fallback is labelled "Nudge", not a
 * technique: it highlights the colour with fewest candidates
 * and its one elimination is a verified non-solution square,
 * with no claim about how a player would derive it. Deep
 * multi-step contradiction (Master) is NOT searched; such
 * boards fall back to the nudge rather than faking a technique.
 *
 * Ladder steps for one deduction (owner-confirmed v1.25, every
 * technique class): 1 Nudge = look at these cells/regions/lines
 * (involved cells highlighted, technique named, no answer);
 * 2 = the rough chain you should think about, plain-language
 * reasoning with the involved cells; 3 = just do this: place
 * the Mate here / X these cells, explicit coordinates. Guards:
 * never hint a satisfied row/column/region, never ring an
 * already-X / auto-X / already-eliminated cell (blocked-unit
 * suspect marks excepted — they are the point), and every
 * deduction must advance the live board. The key
 * identifies the deduction across taps: marking an elimination
 * or an unrelated X keeps the same key (escalation stays on the
 * same ladder), while resolving it moves to a new deduction.
 */
public final class HintLadder {
    private HintLadder() { }

    public static final int BLOCKED = 1;
    public static final int SINGLE_ROW = 2;
    public static final int SINGLE_COL = 3;
    public static final int SINGLE_REGION = 4;
    public static final int POINTING = 5;
    public static final int LOCKING = 6;
    public static final int SUBSET = 7;
    public static final int ARC = 8;
    public static final int NUDGE = 9;

    public static final class Deduction {
        public final int technique;
        public final String name;
        public final String key;
        public final int targetR, targetC;
        /** Step-1 highlighted cells (unit / relevant candidates). */
        public final List<int[]> highlight;
        /** Step-2 ringed cells (forced X, or suspect marks if blocked). */
        public final List<int[]> step2Cells;
        /** Step 1: look at these cells/regions/lines. */
        public final String lookAt;
        /** Step 2: plain-language reasoning chain. */
        public final String chain;
        /** Step 3: explicit action (place Mate / X cells). */
        public final String action;

        public String explain(int step) {
            return step >= 3 ? action : step == 2 ? chain : lookAt;
        }

        Deduction(int technique, String name, String key,
                  int targetR, int targetC,
                  List<int[]> highlight, List<int[]> step2Cells,
                  String lookAt, String chain, String action) {
            this.technique = technique;
            this.name = name;
            this.key = key;
            this.targetR = targetR;
            this.targetC = targetC;
            this.highlight = highlight;
            this.step2Cells = step2Cells;
            this.lookAt = lookAt;
            this.chain = chain;
            this.action = action;
        }
    }

    /** Display name for a technique (blocked unit named by key). */
    public static String nameFor(int technique, String key) {
        switch (technique) {
            case BLOCKED:
                if (key != null && key.startsWith("BLOCKED:region"))
                    return "Blocked colour";
                if (key != null && key.startsWith("BLOCKED:col"))
                    return "Blocked column";
                return "Blocked row";
            case SINGLE_ROW: return "Row single";
            case SINGLE_COL: return "Column single";
            case SINGLE_REGION: return "Colour single";
            case POINTING: return "Pointing";
            case LOCKING: return "Locking";
            case SUBSET: return "Subset pair";
            case ARC: return "Arc consistency";
            default: return "Nudge";
        }
    }

    private static final String[] COLOUR_NAMES = {
            "red", "peach", "yellow", "green", "teal",
            "sky", "blue", "mauve", "pink", "lavender"};

    static String colourName(int g) {
        return COLOUR_NAMES[Math.abs(g) % COLOUR_NAMES.length];
    }

    static String cellName(int r, int c) {
        return "row " + (r + 1) + ", column " + (c + 1);
    }

    static String cellsName(List<int[]> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(i == cells.size() - 1 ? " and " : ", ");
            sb.append(cellName(cells.get(i)[0], cells.get(i)[1]));
        }
        return sb.toString();
    }

    private static String unitName(int kind, int idx) {
        return kind == 0 ? "row " + (idx + 1)
                : kind == 1 ? "column " + (idx + 1)
                : "the " + colourName(idx) + " colour";
    }

    /** Banner/toast text for a ladder step. Step 1 never names
     *  the answer cell; step 3 is the only reveal. */
    public static String explain(int technique, String key, int step) {
        String name = nameFor(technique, key);
        if (step >= 3)
            return "💡 Do this · Reveal · " + name
                    + " — a Mate belongs on the glowing square.";
        if (step == 2) {
            switch (technique) {
                case BLOCKED:
                    return "💡 Chain · " + name
                            + " — check the ringed ✕ marks: one of "
                            + "them is blocking this Mate. Remove "
                            + "the wrong mark, then tap Hint again.";
                case SINGLE_ROW:
                case SINGLE_COL:
                case SINGLE_REGION:
                    return "💡 Chain · " + name
                            + " — every other square in the "
                            + "highlighted unit is out (ringed ✕). "
                            + "One square remains.";
                case POINTING:
                    return "💡 Chain · Pointing — the ringed "
                            + "✕ squares can't hold a Mate: this "
                            + "colour's Mate must land in the "
                            + "highlighted line, so the rest of "
                            + "that line is out.";
                case LOCKING:
                    return "💡 Chain · Locking — the ringed "
                            + "✕ squares can't hold a Mate: this "
                            + "line's Mate claims the highlighted "
                            + "colour, so that colour is out "
                            + "elsewhere.";
                case SUBSET:
                    return "💡 Chain · Subset pair — two "
                            + "colours claim the highlighted lines "
                            + "between them, so the ringed ✕ "
                            + "squares of other colours there "
                            + "are out.";
                case ARC:
                    return "💡 Chain · Arc consistency — the "
                            + "ringed ✕ square is out: putting a "
                            + "Mate there would strand another "
                            + "row or colour with nowhere to go.";
                default:
                    return "💡 Chain · Nudge — the ringed ✕ "
                            + "square can't hold that colour's Mate.";
            }
        }
        switch (technique) {
            case BLOCKED:
                return "💡 Nudge · " + name + " — the highlighted "
                        + "unit has no square left for its Mate, so "
                        + "one of your ✕ marks there must be wrong.";
            case SINGLE_ROW:
                return "💡 Nudge · Row single — look at the "
                        + "highlighted row: only one square in it "
                        + "can still hold its Mate.";
            case SINGLE_COL:
                return "💡 Nudge · Column single — look at the "
                        + "highlighted column: only one square in "
                        + "it can still hold its Mate.";
            case SINGLE_REGION:
                return "💡 Nudge · Colour single — look at the "
                        + "highlighted colour: only one square of "
                        + "it can still hold its Mate.";
            case POINTING:
                return "💡 Nudge · Pointing — every remaining "
                        + "square of the highlighted colour lies "
                        + "in one line. What does that force in "
                        + "that line?";
            case LOCKING:
                return "💡 Nudge · Locking — every remaining "
                        + "square in the highlighted line is one "
                        + "colour. What does that force in that "
                        + "colour?";
            case SUBSET:
                return "💡 Nudge · Subset pair — two colours' "
                        + "remaining squares fit inside the same "
                        + "two lines. What does that force there?";
            case ARC:
                return "💡 Nudge · Arc consistency — one "
                        + "highlighted square would leave another "
                        + "row or colour with nowhere to put its "
                        + "Mate. Which one?";
            default:
                return "💡 Nudge — no single forced step stands "
                        + "out from your marks. Look at the "
                        + "highlighted colour and count its "
                        + "remaining squares.";
        }
    }

    /**
     * Next deduction for the current board, or null when every
     * Mate is placed (or input is malformed / a Mate is misplaced,
     * which normal play cannot produce).
     */
    public static Deduction find(int[][] region, int[] solutionCol,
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
        boolean[] rowPlaced = new boolean[n];
        boolean[] regionPlaced = new boolean[n];
        int placed = 0;
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                if (state[r][c] != Eliminations.MATE) continue;
                if (c != solutionCol[r] || rowPlaced[r]) return null;
                rowPlaced[r] = true;
                regionPlaced[region[r][c]] = true;
                placed++;
            }
        if (placed == n) return null;
        boolean[][] cand = new boolean[n][n];
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                cand[r][c] = AutoFinish.isCandidate(region, state, r, c);

        Deduction d;
        if ((d = blocked(region, solutionCol, state, cand,
                rowPlaced, regionPlaced)) != null) return d;
        if ((d = single(region, solutionCol, state, cand,
                rowPlaced, regionPlaced)) != null) return d;
        if ((d = pointing(region, solutionCol, cand,
                regionPlaced)) != null) return d;
        if ((d = locking(region, solutionCol, cand,
                rowPlaced, regionPlaced)) != null) return d;
        if ((d = subset(region, solutionCol, cand,
                regionPlaced)) != null) return d;
        if ((d = arc(region, solutionCol, cand,
                rowPlaced, regionPlaced)) != null) return d;
        return nudge(region, solutionCol, cand, regionPlaced);
    }

    // ---- helpers ----------------------------------------------------

    /** True if no elimination cell is a solution cell. */
    private static boolean soundElims(int[] solutionCol,
                                      List<int[]> elims) {
        for (int[] e : elims)
            if (solutionCol[e[0]] == e[1]) return false;
        return true;
    }

    private static int regionSolutionRow(int[][] region,
                                         int[] solutionCol, int g) {
        for (int r = 0; r < solutionCol.length; r++)
            if (region[r][solutionCol[r]] == g) return r;
        return -1;
    }

    private static List<int[]> unitCells(int[][] region, int kind,
                                         int idx) {
        // kind 0 row, 1 col, 2 region
        int n = region.length;
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                if ((kind == 0 && r == idx)
                        || (kind == 1 && c == idx)
                        || (kind == 2 && region[r][c] == idx))
                    out.add(new int[]{r, c});
        return out;
    }

    // ---- blocked unit: a manual X must be wrong ----------------------

    private static Deduction blocked(int[][] region, int[] sol,
                                     int[][] state, boolean[][] cand,
                                     boolean[] rowPlaced,
                                     boolean[] regionPlaced) {
        int n = region.length;
        for (int kind = 2; kind >= 0; kind--) { // colour, col, row
            for (int idx = 0; idx < n; idx++) {
                if (kind == 2 && regionPlaced[idx]) continue;
                if (kind == 0 && rowPlaced[idx]) continue;
                if (kind == 1) {
                    boolean colPlaced = false;
                    for (int r = 0; r < n; r++)
                        if (rowPlaced[r] && sol[r] == idx)
                            colPlaced = true;
                    if (colPlaced) continue;
                }
                List<int[]> unit = unitCells(region, kind, idx);
                int candidates = 0;
                for (int[] cell : unit)
                    if (cand[cell[0]][cell[1]]) candidates++;
                if (candidates != 0) continue;
                int targetR = kind == 0 ? idx
                        : kind == 2 ? regionSolutionRow(region, sol, idx)
                        : -1;
                if (kind == 1)
                    for (int r = 0; r < n; r++)
                        if (sol[r] == idx) targetR = r;
                if (targetR < 0) continue;
                List<int[]> suspects = new ArrayList<>();
                for (int[] cell : unit)
                    if (state[cell[0]][cell[1]]
                            == Eliminations.MANUAL_X)
                        suspects.add(cell);
                if (suspects.isEmpty()) suspects = unit;
                String kindName = kind == 2 ? "region"
                        : kind == 1 ? "col" : "row";
                String key = "BLOCKED:" + kindName + idx
                        + ":" + targetR + "," + sol[targetR];
                String unitLabel = unitName(kind, idx);
                return new Deduction(BLOCKED, nameFor(BLOCKED, key),
                        key, targetR, sol[targetR], unit, suspects,
                        "💡 Nudge · " + nameFor(BLOCKED, key)
                                + " — look at " + unitLabel
                                + " (highlighted) and your ✕ marks in it.",
                        "💡 Chain · " + nameFor(BLOCKED, key) + " — 1) "
                                + unitLabel + " still needs its Mate. "
                                + "2) Every square in it is eliminated. "
                                + "3) So one of your ✕ marks there ("
                                + cellsName(suspects)
                                + ") must be wrong.",
                        "💡 Do this · Remove the wrong ✕ among "
                                + cellsName(suspects)
                                + " — the Mate for " + unitLabel
                                + " belongs at "
                                + cellName(targetR, sol[targetR]) + ".");
            }
        }
        return null;
    }

    // ---- singles ------------------------------------------------------

    private static Deduction single(int[][] region, int[] sol,
                                    int[][] state, boolean[][] cand,
                                    boolean[] rowPlaced,
                                    boolean[] regionPlaced) {
        int n = region.length;
        // Row, then column, then colour singles.
        for (int kind = 0; kind <= 2; kind++) {
            for (int idx = 0; idx < n; idx++) {
                if (kind == 0 && rowPlaced[idx]) continue;
                if (kind == 2 && regionPlaced[idx]) continue;
                if (kind == 1) {
                    boolean colPlaced = false;
                    for (int r = 0; r < n; r++)
                        if (rowPlaced[r] && sol[r] == idx)
                            colPlaced = true;
                    if (colPlaced) continue;
                }
                List<int[]> unit = unitCells(region, kind, idx);
                List<int[]> cands = new ArrayList<>();
                for (int[] cell : unit)
                    if (cand[cell[0]][cell[1]]) cands.add(cell);
                if (cands.size() != 1) continue;
                int tr = cands.get(0)[0], tc = cands.get(0)[1];
                if (sol[tr] != tc) continue; // false marks: skip
                // Ring only live candidates: never already-X /
                // auto-X / eliminated cells (v1.25 guard).
                List<int[]> elims = new ArrayList<>();
                for (int[] cell : cands)
                    if (!(cell[0] == tr && cell[1] == tc))
                        elims.add(cell);
                int tech = kind == 0 ? SINGLE_ROW
                        : kind == 1 ? SINGLE_COL : SINGLE_REGION;
                String kindName = kind == 0 ? "row"
                        : kind == 1 ? "col" : "region";
                String key = nameFor(tech, null).replace(' ', '_')
                        .toUpperCase(java.util.Locale.US)
                        + ":" + kindName + idx + ":" + tr + "," + tc;
                String unitLabel = unitName(kind, idx);
                return new Deduction(tech, nameFor(tech, key), key,
                        tr, tc, unit, elims,
                        "💡 Nudge · " + nameFor(tech, key)
                                + " — look at " + unitLabel
                                + " (highlighted). Count the squares "
                                + "in it that can still hold a Mate.",
                        "💡 Chain · " + nameFor(tech, key) + " — 1) "
                                + unitLabel + " needs exactly one Mate. "
                                + "2) Placed Mates and your ✕ marks "
                                + "eliminate every square in it but one. "
                                + "3) That last square is forced.",
                        "💡 Do this · Place the Mate at "
                                + cellName(tr, tc) + ".");
            }
        }
        return null;
    }

    // ---- pointing: colour confined to one line ------------------------

    private static Deduction pointing(int[][] region, int[] sol,
                                      boolean[][] cand,
                                      boolean[] regionPlaced) {
        int n = region.length;
        for (int g = 0; g < n; g++) {
            if (regionPlaced[g]) continue;
            List<int[]> cands = new ArrayList<>();
            int rowMask = 0, colMask = 0;
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++)
                    if (region[r][c] == g && cand[r][c]) {
                        cands.add(new int[]{r, c});
                        rowMask |= 1 << r;
                        colMask |= 1 << c;
                    }
            if (cands.size() < 2) continue;
            int targetR = regionSolutionRow(region, sol, g);
            if (targetR < 0) continue;
            if (Integer.bitCount(rowMask) == 1) {
                int r = Integer.numberOfTrailingZeros(rowMask);
                List<int[]> elims = new ArrayList<>();
                for (int c = 0; c < n; c++)
                    if (region[r][c] != g && cand[r][c])
                        elims.add(new int[]{r, c});
                if (!elims.isEmpty() && soundElims(sol, elims)) {
                    List<int[]> hl = new ArrayList<>(cands);
                    hl.addAll(elims);
                    String key = "POINTING:region" + g + ":row" + r;
                    return new Deduction(POINTING,
                            nameFor(POINTING, key), key,
                            targetR, sol[targetR], hl, elims,
                            "💡 Nudge · Pointing — look at the "
                                    + colourName(g) + " colour's "
                                    + "remaining squares ("
                                    + cellsName(cands)
                                    + ") and row " + (r + 1) + ".",
                            "💡 Chain · Pointing — 1) Every square "
                                    + "left in the " + colourName(g)
                                    + " colour is in row " + (r + 1)
                                    + ". 2) So row " + (r + 1)
                                    + "'s Mate is the " + colourName(g)
                                    + " one. 3) Every other colour in "
                                    + "that row is out.",
                            "💡 Do this · X " + cellsName(elims)
                                    + ". The " + colourName(g)
                                    + " Mate belongs at "
                                    + cellName(targetR, sol[targetR])
                                    + ".");
                }
            }
            if (Integer.bitCount(colMask) == 1) {
                int c = Integer.numberOfTrailingZeros(colMask);
                List<int[]> elims = new ArrayList<>();
                for (int r = 0; r < n; r++)
                    if (region[r][c] != g && cand[r][c])
                        elims.add(new int[]{r, c});
                if (!elims.isEmpty() && soundElims(sol, elims)) {
                    List<int[]> hl = new ArrayList<>(cands);
                    hl.addAll(elims);
                    String key = "POINTING:region" + g + ":col" + c;
                    return new Deduction(POINTING,
                            nameFor(POINTING, key), key,
                            targetR, sol[targetR], hl, elims,
                            "💡 Nudge · Pointing — look at the "
                                    + colourName(g) + " colour's "
                                    + "remaining squares ("
                                    + cellsName(cands)
                                    + ") and column " + (c + 1) + ".",
                            "💡 Chain · Pointing — 1) Every square "
                                    + "left in the " + colourName(g)
                                    + " colour is in column " + (c + 1)
                                    + ". 2) So column " + (c + 1)
                                    + "'s Mate is the " + colourName(g)
                                    + " one. 3) Every other colour in "
                                    + "that column is out.",
                            "💡 Do this · X " + cellsName(elims)
                                    + ". The " + colourName(g)
                                    + " Mate belongs at "
                                    + cellName(targetR, sol[targetR])
                                    + ".");
                }
            }
        }
        return null;
    }

    // ---- locking: line confined to one colour --------------------------

    private static Deduction locking(int[][] region, int[] sol,
                                     boolean[][] cand,
                                     boolean[] rowPlaced,
                                     boolean[] regionPlaced) {
        int n = region.length;
        for (int kind = 0; kind <= 1; kind++) { // row, then col
            for (int idx = 0; idx < n; idx++) {
                if (kind == 0 && rowPlaced[idx]) continue;
                if (kind == 1) { // satisfied column: never hint it
                    boolean colPlaced = false;
                    for (int r = 0; r < n; r++)
                        if (rowPlaced[r] && sol[r] == idx)
                            colPlaced = true;
                    if (colPlaced) continue;
                }
                List<int[]> cands = new ArrayList<>();
                int gMask = 0;
                for (int i = 0; i < n; i++) {
                    int r = kind == 0 ? idx : i;
                    int c = kind == 0 ? i : idx;
                    if (cand[r][c]) {
                        cands.add(new int[]{r, c});
                        gMask |= 1 << region[r][c];
                    }
                }
                if (cands.size() < 2
                        || Integer.bitCount(gMask) != 1) continue;
                int g = Integer.numberOfTrailingZeros(gMask);
                if (regionPlaced[g]) continue;
                List<int[]> elims = new ArrayList<>();
                for (int r = 0; r < n; r++)
                    for (int c = 0; c < n; c++)
                        if (region[r][c] == g && cand[r][c]
                                && (kind == 0 ? r != idx : c != idx))
                            elims.add(new int[]{r, c});
                if (elims.isEmpty() || !soundElims(sol, elims))
                    continue;
                int targetR = kind == 0 ? idx
                        : regionSolutionRow(region, sol, g);
                if (targetR < 0) continue;
                List<int[]> hl = new ArrayList<>(cands);
                hl.addAll(elims);
                String key = "LOCKING:" + (kind == 0 ? "row" : "col")
                        + idx + ":region" + g;
                String lineLabel = (kind == 0 ? "row " : "column ")
                        + (idx + 1);
                return new Deduction(LOCKING, nameFor(LOCKING, key),
                        key, targetR, sol[targetR], hl, elims,
                        "💡 Nudge · Locking — look at " + lineLabel
                                + "'s remaining squares ("
                                + cellsName(cands) + ") and the "
                                + colourName(g) + " colour.",
                        "💡 Chain · Locking — 1) Every square left "
                                + "in " + lineLabel + " is "
                                + colourName(g) + ". 2) So the "
                                + colourName(g) + " Mate is in "
                                + lineLabel + ". 3) " + colourName(g)
                                + " squares outside " + lineLabel
                                + " are out.",
                        "💡 Do this · X " + cellsName(elims)
                                + ". The " + colourName(g)
                                + " Mate belongs at "
                                + cellName(targetR, sol[targetR])
                                + ".");
            }
        }
        return null;
    }

    // ---- subset pair: two colours, same two lines -----------------------

    private static Deduction subset(int[][] region, int[] sol,
                                    boolean[][] cand,
                                    boolean[] regionPlaced) {
        int n = region.length;
        int[] regRowMask = new int[n], regColMask = new int[n];
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                if (cand[r][c]) {
                    regRowMask[region[r][c]] |= 1 << r;
                    regColMask[region[r][c]] |= 1 << c;
                }
        for (int kind = 0; kind <= 1; kind++) { // rows, then cols
            for (int g1 = 0; g1 < n; g1++) {
                if (regionPlaced[g1]) continue;
                for (int g2 = g1 + 1; g2 < n; g2++) {
                    if (regionPlaced[g2]) continue;
                    int m1 = kind == 0 ? regRowMask[g1]
                            : regColMask[g1];
                    int m2 = kind == 0 ? regRowMask[g2]
                            : regColMask[g2];
                    int union = m1 | m2;
                    if (m1 == 0 || m2 == 0
                            || Integer.bitCount(union) != 2) continue;
                    List<int[]> elims = new ArrayList<>();
                    List<int[]> hl = new ArrayList<>();
                    for (int r = 0; r < n; r++)
                        for (int c = 0; c < n; c++) {
                            if (!cand[r][c]) continue;
                            int g = region[r][c];
                            if (g == g1 || g == g2)
                                hl.add(new int[]{r, c});
                            else if ((union & (1 << (kind == 0
                                    ? r : c))) != 0)
                                elims.add(new int[]{r, c});
                        }
                    if (elims.isEmpty() || !soundElims(sol, elims))
                        continue;
                    int targetR = regionSolutionRow(region, sol, g1);
                    if (targetR < 0) continue;
                    hl.addAll(elims);
                    String key = "SUBSET:region" + g1 + ",region" + g2
                            + ":" + (kind == 0 ? "rows" : "cols")
                            + union;
                    int[] lines = new int[2]; int li = 0;
                    for (int i = 0; i < n; i++)
                        if ((union & (1 << i)) != 0) lines[li++] = i;
                    String lineLabel = (kind == 0 ? "rows " : "columns ")
                            + (lines[0] + 1) + " and " + (lines[1] + 1);
                    return new Deduction(SUBSET,
                            nameFor(SUBSET, key), key,
                            targetR, sol[targetR], hl, elims,
                            "💡 Nudge · Subset pair — look at the "
                                    + colourName(g1) + " and "
                                    + colourName(g2)
                                    + " colours' remaining squares "
                                    + "(highlighted) and " + lineLabel
                                    + ".",
                            "💡 Chain · Subset pair — 1) The "
                                    + colourName(g1) + " and "
                                    + colourName(g2)
                                    + " Mates must both land in "
                                    + lineLabel + " — their squares "
                                    + "fit nowhere else. 2) Those two "
                                    + "lines are claimed between them. "
                                    + "3) Other colours in those lines "
                                    + "are out.",
                            "💡 Do this · X " + cellsName(elims)
                                    + ". The " + colourName(g1)
                                    + " Mate belongs at "
                                    + cellName(targetR, sol[targetR])
                                    + ".");
                }
            }
        }
        return null;
    }

    // ---- arc consistency: candidate strands a row/colour ----------------

    private static boolean compatible(int[][] region, int r1, int c1,
                                      int r2, int c2) {
        return c1 != c2 && region[r1][c1] != region[r2][c2]
                && !(Math.abs(r1 - r2) <= 1
                        && Math.abs(c1 - c2) <= 1);
    }

    private static Deduction arc(int[][] region, int[] sol,
                                 boolean[][] cand,
                                 boolean[] rowPlaced,
                                 boolean[] regionPlaced) {
        int n = region.length;
        for (int r = 0; r < n; r++) {
            if (rowPlaced[r]) continue;
            for (int c = 0; c < n; c++) {
                if (!cand[r][c] || sol[r] == c) continue;
                // Witness row with no compatible candidate.
                List<int[]> witness = null;
                String witnessKey = null;
                for (int r2 = 0; r2 < n && witness == null; r2++) {
                    if (r2 == r || rowPlaced[r2]) continue;
                    boolean ok = false;
                    List<int[]> rowCands = new ArrayList<>();
                    for (int c2 = 0; c2 < n; c2++)
                        if (cand[r2][c2]) {
                            rowCands.add(new int[]{r2, c2});
                            if (compatible(region, r, c, r2, c2))
                                ok = true;
                        }
                    if (!ok && !rowCands.isEmpty()) {
                        witness = rowCands;
                        witnessKey = "row" + r2;
                    }
                }
                // Witness colour with no compatible candidate.
                for (int g = 0; g < n && witness == null; g++) {
                    if (g == region[r][c] || regionPlaced[g])
                        continue;
                    boolean ok = false;
                    List<int[]> regCands = new ArrayList<>();
                    for (int r2 = 0; r2 < n; r2++)
                        for (int c2 = 0; c2 < n; c2++)
                            if (region[r2][c2] == g && cand[r2][c2]) {
                                regCands.add(new int[]{r2, c2});
                                if (compatible(region, r, c, r2, c2))
                                    ok = true;
                            }
                    if (!ok && !regCands.isEmpty()) {
                        witness = regCands;
                        witnessKey = "region" + g;
                    }
                }
                if (witness == null) continue;
                List<int[]> hl = new ArrayList<>();
                hl.add(new int[]{r, c});
                hl.addAll(witness);
                List<int[]> elims = new ArrayList<>();
                elims.add(new int[]{r, c});
                String key = "ARC:" + r + "," + c + ":" + witnessKey;
                String witnessLabel = witnessKey.startsWith("row")
                        ? "row " + (Integer.parseInt(
                                witnessKey.substring(3)) + 1)
                        : "the " + colourName(Integer.parseInt(
                                witnessKey.substring(6))) + " colour";
                return new Deduction(ARC, nameFor(ARC, key), key,
                        r, sol[r], hl, elims,
                        "💡 Nudge · Arc consistency — look at "
                                + cellName(r, c) + " (the "
                                + colourName(region[r][c])
                                + " colour) and " + witnessLabel
                                + "'s remaining squares ("
                                + cellsName(witness) + ").",
                        "💡 Chain · Arc consistency — 1) Suppose "
                                + "a Mate went at " + cellName(r, c)
                                + ". 2) It would eliminate every "
                                + "square left for " + witnessLabel
                                + " (" + cellsName(witness)
                                + ") by row/column/colour/touching. "
                                + "3) " + witnessLabel
                                + " would have nowhere to go — so "
                                + cellName(r, c) + " is out.",
                        "💡 Do this · X " + cellName(r, c)
                                + ". Row " + (r + 1)
                                + "'s Mate belongs at "
                                + cellName(r, sol[r]) + ".");
            }
        }
        return null;
    }

    // ---- fallback nudge: honest, no technique claimed -------------------

    private static Deduction nudge(int[][] region, int[] sol,
                                   boolean[][] cand,
                                   boolean[] regionPlaced) {
        int n = region.length;
        int bestG = -1, bestCount = Integer.MAX_VALUE;
        List<int[]> bestCands = null;
        for (int g = 0; g < n; g++) {
            if (regionPlaced[g]) continue;
            List<int[]> cands = new ArrayList<>();
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++)
                    if (region[r][c] == g && cand[r][c])
                        cands.add(new int[]{r, c});
            if (!cands.isEmpty() && cands.size() < bestCount) {
                bestCount = cands.size();
                bestG = g;
                bestCands = cands;
            }
        }
        if (bestG < 0) return null;
        int targetR = regionSolutionRow(region, sol, bestG);
        if (targetR < 0) return null;
        List<int[]> elims = new ArrayList<>();
        for (int[] cell : bestCands)
            if (sol[cell[0]] != cell[1]) {
                elims.add(cell); // one verified elimination only
                break;
            }
        String key = "NUDGE:region" + bestG;
        return new Deduction(NUDGE, nameFor(NUDGE, key), key,
                targetR, sol[targetR], bestCands, elims,
                "💡 Nudge — look at the " + colourName(bestG)
                        + " colour: only " + bestCount
                        + " squares left for its Mate ("
                        + cellsName(bestCands) + ").",
                "💡 Chain · Nudge — no single forced step stands "
                        + "out from your marks, so think about the "
                        + colourName(bestG) + " colour first: it "
                        + "has the fewest squares left (" + bestCount
                        + "). The ringed square is verified out by "
                        + "deeper checking — it is not that colour's "
                        + "Mate, even though the short chain isn't "
                        + "shown.",
                "💡 Do this · X " + cellsName(elims)
                        + ". The " + colourName(bestG)
                        + " Mate belongs at "
                        + cellName(targetR, sol[targetR]) + ".");
    }
}
