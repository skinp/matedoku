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
 * Detector order is declared once in PIPELINE below and
 * mirrors Technique.hintPipeline(): blocked unit -> singles ->
 * pointing -> locking -> subset (Hall) -> arc -> nudge.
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

    // Stable ids, defined once in the Technique taxonomy.
    public static final int BLOCKED = Technique.BLOCKED.id;
    public static final int SINGLE_ROW = Technique.SINGLE_ROW.id;
    public static final int SINGLE_COL = Technique.SINGLE_COL.id;
    public static final int SINGLE_REGION =
            Technique.SINGLE_REGION.id;
    public static final int POINTING = Technique.POINTING.id;
    public static final int LOCKING = Technique.LOCKING.id;
    public static final int SUBSET = Technique.SUBSET.id;
    public static final int ARC = Technique.ARC.id;
    public static final int NUDGE = Technique.NUDGE.id;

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

    /** Display name from the Technique taxonomy (blocked unit
     *  is named by the unit kind encoded in its key). */
    public static String nameFor(int technique, String key) {
        if (technique == BLOCKED && key != null) {
            if (key.startsWith("BLOCKED:region"))
                return "Blocked colour";
            if (key.startsWith("BLOCKED:col"))
                return "Blocked column";
            if (key.startsWith("BLOCKED:row"))
                return "Blocked row";
        }
        return Technique.byId(technique).displayName;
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
            switch (Technique.byId(technique)) {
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
                    return "💡 Chain · Subset — the highlighted "
                            + "lines and colours claim each other "
                            + "between them, so the ringed ✕ "
                            + "squares are out.";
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
        switch (Technique.byId(technique)) {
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
                return "💡 Nudge · Subset — count the "
                        + "highlighted lines against the colours "
                        + "that can still land in them. What "
                        + "does that force?";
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

    /** Everything a detector may read: board, solution (for
     *  soundness checks only), player marks, live candidates
     *  and which rows/regions already hold their Mate. */
    static final class Context {
        final int[][] region, state;
        final int[] sol;
        final boolean[][] cand;
        final boolean[] rowPlaced, regionPlaced;
        final int n;
        Context(int[][] region, int[] sol, int[][] state,
                boolean[][] cand, boolean[] rowPlaced,
                boolean[] regionPlaced) {
            this.region = region; this.sol = sol;
            this.state = state; this.cand = cand;
            this.rowPlaced = rowPlaced;
            this.regionPlaced = regionPlaced;
            this.n = region.length;
        }
    }

    private interface Detector {
        Deduction find(Context ctx);
    }

    /**
     * The detector pipeline, simplest technique first — the
     * single declared search order. It must stay in
     * Technique.hintPipeline() order (singles share one
     * detector; subset pair and Hall band share SUBSET);
     * TestHarness pins the correspondence.
     */
    private static final Detector[] PIPELINE = {
            HintLadder::blocked,
            HintLadder::single,
            HintLadder::pointing,
            HintLadder::locking,
            HintLadder::subset,
            HintLadder::hallSubset,
            HintLadder::arc,
            HintLadder::nudge,
    };

    /** Technique ids in pipeline order, for tests/docs. */
    public static int[] pipelineTechniques() {
        return new int[]{BLOCKED, SINGLE_ROW, POINTING, LOCKING,
                SUBSET, ARC, NUDGE};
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

        Context ctx = new Context(region, solutionCol, state,
                cand, rowPlaced, regionPlaced);
        for (Detector detector : PIPELINE) {
            Deduction d = detector.find(ctx);
            if (d != null) return d;
        }
        return null;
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

    private static Deduction blocked(Context ctx) {
        int[][] region = ctx.region, state = ctx.state;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] rowPlaced = ctx.rowPlaced;
        boolean[] regionPlaced = ctx.regionPlaced;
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

    private static Deduction single(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] rowPlaced = ctx.rowPlaced;
        boolean[] regionPlaced = ctx.regionPlaced;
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

    private static Deduction pointing(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] regionPlaced = ctx.regionPlaced;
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

    private static Deduction locking(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] rowPlaced = ctx.rowPlaced;
        boolean[] regionPlaced = ctx.regionPlaced;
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

    private static Deduction subset(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] regionPlaced = ctx.regionPlaced;
        int n = region.length;
        int[] regRowMask = new int[n], regColMask = new int[n];
        for (int g = 0; g < n; g++) {
            regRowMask[g] = Candidates.regionRowMask(region, cand, g);
            regColMask[g] = Candidates.regionColMask(region, cand, g);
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
                            "💡 Nudge · Subset — look at the "
                                    + colourName(g1) + " and "
                                    + colourName(g2)
                                    + " colours' remaining squares "
                                    + "(highlighted) and " + lineLabel
                                    + ".",
                            "💡 Chain · Subset — 1) The "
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

    // ---- general Hall subset -------------------------------------------
    //
    // A Hall subset is k lines whose live candidates cover
    // exactly k colours (band form: those colours' Mates all
    // land in the band), or k colours whose candidates fit in
    // exactly k lines (claim form: those lines are claimed).
    // Either way it is Hard-tier subset logic with zero
    // hypotheticals — e.g. four bottom rows covering only
    // mauve/blue/pink/lavender force blue to its one square
    // in the band, and a mauve square touching it is out.
    // The pair case above is the k=2 claim form; this detector
    // covers every other k and both band orientations, and
    // runs before arc so a subset is never mislabelled as a
    // deep chain / nudge fallback.

    private static String linesLabel(int mask, int axis, int n) {
        List<Integer> idx = Candidates.maskIndices(mask, n);
        String noun = axis == 0 ? "rows " : "columns ";
        if (idx.size() >= 3
                && idx.get(idx.size() - 1) - idx.get(0)
                        == idx.size() - 1)
            return noun + (idx.get(0) + 1) + "–"
                    + (idx.get(idx.size() - 1) + 1);
        StringBuilder sb = new StringBuilder(noun);
        for (int i = 0; i < idx.size(); i++) {
            if (i > 0)
                sb.append(i == idx.size() - 1 ? " and " : ", ");
            sb.append(idx.get(i) + 1);
        }
        return sb.toString();
    }

    private static String coloursLabel(int mask, int n) {
        List<Integer> idx = Candidates.maskIndices(mask, n);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < idx.size(); i++) {
            if (i > 0)
                sb.append(i == idx.size() - 1 ? " and " : ", ");
            sb.append(colourName(idx.get(i)));
        }
        return sb.toString();
    }

    private static boolean cellInLines(int r, int c, int axis,
                                       int lineMask) {
        return (lineMask & (1 << (axis == 0 ? r : c))) != 0;
    }

    private static Deduction hallSubset(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        int n = ctx.n;
        boolean[] colPlaced = new boolean[n];
        for (int r = 0; r < n; r++)
            if (ctx.rowPlaced[r]) colPlaced[sol[r]] = true;
        int unplacedRegions = 0;
        for (boolean p : ctx.regionPlaced) if (!p) unplacedRegions++;

        Deduction best = null;
        int bestK = Integer.MAX_VALUE, bestScore = -1;
        // k ascending: smallest (simplest) subset first. Within
        // a k, prefer a forced placement with a touching
        // elimination over a bare elimination set.
        for (int k = 2; k < n; k++) {
            for (int axis = 0; axis <= 1; axis++) { // rows, cols
                for (int form = 0; form <= 1; form++) {
                    boolean band = form == 0; // lines -> colours
                    int unplacedLines = 0;
                    for (int i = 0; i < n; i++)
                        if (!(axis == 0 ? ctx.rowPlaced[i]
                                : colPlaced[i])) unplacedLines++;
                    if (k >= (band ? unplacedLines
                            : unplacedRegions)) continue;
                    for (int mask = 1; mask < (1 << n); mask++) {
                        if (Integer.bitCount(mask) != k) continue;
                        Deduction d = hallCandidate(ctx, axis, band,
                                mask, k, colPlaced);
                        if (d == null) continue;
                        int score = hallScore(d);
                        if (k < bestK || (k == bestK
                                && score > bestScore)) {
                            best = d; bestK = k; bestScore = score;
                        }
                    }
                }
            }
            if (best != null) return best;
        }
        return best;
    }

    /** Forced+touching (key carries ":touch") beats forced
     *  beats bare eliminations, within the same k. */
    private static int hallScore(Deduction d) {
        if (d.key.contains(":touch")) return 2;
        if (d.key.contains(":forced")) return 1;
        return 0;
    }

    private static Deduction hallCandidate(Context ctx, int axis,
                                           boolean band, int mask,
                                           int k,
                                           boolean[] colPlaced) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        int n = ctx.n;
        int lineMask, regionMask;
        if (band) {
            // Band form is a contiguous run of lines (the
            // readable "bottom four rows" shape); arbitrary
            // line sets are still covered by the claim form.
            int lo = Integer.numberOfTrailingZeros(mask);
            if (mask != ((1 << k) - 1) << lo) return null;
            lineMask = mask;
            for (int i : Candidates.maskIndices(mask, n))
                if (axis == 0 ? ctx.rowPlaced[i] : colPlaced[i])
                    return null;
            regionMask = 0;
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++)
                    if (cand[r][c]
                            && cellInLines(r, c, axis, lineMask))
                        regionMask |= 1 << region[r][c];
            if (Integer.bitCount(regionMask) != k) return null;
        } else {
            regionMask = mask;
            for (int g : Candidates.maskIndices(mask, n))
                if (ctx.regionPlaced[g]) return null;
            lineMask = 0;
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++)
                    if (cand[r][c]
                            && (regionMask
                                    & (1 << region[r][c])) != 0)
                        lineMask |= 1 << (axis == 0 ? r : c);
            if (Integer.bitCount(lineMask) != k) return null;
        }
        // Claimed squares: claimed colours inside the lines.
        // Base eliminations: band form clears claimed colours
        // outside the band; claim form clears other colours
        // inside the claimed lines.
        List<int[]> claimed = new ArrayList<>();
        List<int[]> elims = new ArrayList<>();
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++) {
                if (!cand[r][c]) continue;
                boolean inLines = cellInLines(r, c, axis, lineMask);
                boolean inRegions = (regionMask
                        & (1 << region[r][c])) != 0;
                if (inLines && inRegions)
                    claimed.add(new int[]{r, c});
                else if (band ? (inRegions && !inLines)
                        : (inLines && !inRegions))
                    elims.add(new int[]{r, c});
            }
        // Every claimed colour needs a square in the lines,
        // and (band form) every band line needs a candidate.
        for (int g : Candidates.maskIndices(regionMask, n)) {
            boolean any = false;
            for (int[] cell : claimed)
                if (region[cell[0]][cell[1]] == g) any = true;
            if (!any) return null;
        }
        if (band)
            for (int i : Candidates.maskIndices(lineMask, n)) {
                boolean any = false;
                for (int[] cell : claimed)
                    if ((axis == 0 ? cell[0] : cell[1]) == i)
                        any = true;
                if (!any) return null;
            }
        // Forced placement: a claimed colour with exactly one
        // claimed square. Prefer one whose placement touches
        // another claimed colour's square (the readable chain:
        // forced Mate -> touching square out -> that colour's
        // remaining square).
        int[] forced = null;
        List<int[]> touching = new ArrayList<>();
        for (int g : Candidates.maskIndices(regionMask, n)) {
            List<int[]> mine = new ArrayList<>();
            for (int[] cell : claimed)
                if (region[cell[0]][cell[1]] == g) mine.add(cell);
            if (mine.size() != 1) continue;
            int[] f = mine.get(0);
            if (sol[f[0]] != f[1]) continue; // false marks: skip
            List<int[]> touch = new ArrayList<>();
            for (int[] cell : claimed)
                if (region[cell[0]][cell[1]] != g
                        && Math.abs(cell[0] - f[0]) <= 1
                        && Math.abs(cell[1] - f[1]) <= 1)
                    touch.add(cell);
            if (forced == null || (!touch.isEmpty()
                    && touching.isEmpty())) {
                forced = f;
                touching = touch;
            }
            if (!touching.isEmpty()) break;
        }
        if (forced != null) {
            // Ring the touching claimed squares the forced
            // Mate eliminates; its other conflicts become
            // auto-X once placed, so the chain stays focused.
            for (int[] t : touching) {
                boolean dup = false;
                for (int[] e : elims)
                    if (e[0] == t[0] && e[1] == t[1]) dup = true;
                if (!dup) elims.add(t);
            }
        }
        if (elims.isEmpty() || !soundElims(sol, elims)) return null;
        // Reveal target: the touched colour's solution when
        // the chain ends there, else the forced square, else
        // the first claimed colour's solution.
        int targetR, targetC;
        int touchRegion = touching.isEmpty() ? -1
                : region[touching.get(0)[0]][touching.get(0)[1]];
        if (touchRegion >= 0) {
            targetR = regionSolutionRow(region, sol, touchRegion);
            targetC = sol[targetR];
        } else if (forced != null) {
            targetR = forced[0]; targetC = forced[1];
        } else {
            int g0 = Candidates.maskIndices(regionMask, n).get(0);
            targetR = regionSolutionRow(region, sol, g0);
            targetC = sol[targetR];
        }
        if (targetR < 0) return null;
        List<int[]> hl = new ArrayList<>(claimed);
        hl.addAll(elims);
        String lines = linesLabel(lineMask, axis, n);
        String colours = coloursLabel(regionMask, n);
        String key = "SUBSET:HALL:" + (band ? "band" : "claim")
                + (axis == 0 ? "rows" : "cols") + lineMask
                + ":regions" + regionMask
                + (forced != null
                        ? (touching.isEmpty() ? ":forced" : ":touch")
                        : "");
        String lookAt = "💡 Nudge · Subset — look at " + lines
                + " (highlighted) and count the colours that can "
                + "still land there: " + colours + ".";
        StringBuilder chain = new StringBuilder(
                "💡 Chain · Subset — 1) ");
        if (band)
            chain.append(lines).append(" hold only ").append(colours)
                    .append(" squares: ").append(k).append(" ")
                    .append(axis == 0 ? "rows" : "columns")
                    .append(", ").append(k)
                    .append(" colours, so all ").append(k)
                    .append(" Mates land in ").append(lines)
                    .append(".");
        else
            chain.append("The ").append(colours)
                    .append(" squares fit only in ").append(lines)
                    .append(": ").append(k).append(" colours, ")
                    .append(k).append(" ")
                    .append(axis == 0 ? "rows" : "columns")
                    .append(", so ").append(lines)
                    .append(" are claimed between them.");
        if (forced != null) {
            int fg = region[forced[0]][forced[1]];
            chain.append(" 2) ").append(colourName(fg))
                    .append(" has only one square there, ")
                    .append(cellName(forced[0], forced[1]))
                    .append(" — forced.");
            if (!touching.isEmpty()) {
                int[] t = touching.get(0);
                chain.append(" 3) The ringed ")
                        .append(colourName(region[t[0]][t[1]]))
                        .append(" square ").append(cellName(t[0], t[1]))
                        .append(" touches it, so it is out.");
            } else {
                chain.append(" 3) Everything it eliminates "
                        + "(ringed) is out.");
            }
        } else {
            chain.append(" 2) The ringed squares are out.");
        }
        StringBuilder action = new StringBuilder("💡 Do this · X ")
                .append(cellsName(elims)).append(".");
        if (forced != null)
            action.append(" Place the ")
                    .append(colourName(
                            region[forced[0]][forced[1]]))
                    .append(" Mate at ")
                    .append(cellName(forced[0], forced[1]))
                    .append(".");
        if (!(forced != null && targetR == forced[0]
                && targetC == forced[1]))
            action.append(" The ")
                    .append(colourName(region[targetR][targetC]))
                    .append(" Mate belongs at ")
                    .append(cellName(targetR, targetC)).append(".");
        return new Deduction(SUBSET, nameFor(SUBSET, key), key,
                targetR, targetC, hl, elims,
                lookAt, chain.toString(), action.toString());
    }

    // ---- arc consistency: candidate strands a row/colour ----------------

    private static Deduction arc(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] rowPlaced = ctx.rowPlaced;
        boolean[] regionPlaced = ctx.regionPlaced;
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
                            if (Candidates.compatible(region, r, c, r2, c2))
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
                                if (Candidates.compatible(region, r, c, r2, c2))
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

    private static Deduction nudge(Context ctx) {
        int[][] region = ctx.region;
        int[] sol = ctx.sol;
        boolean[][] cand = ctx.cand;
        boolean[] regionPlaced = ctx.regionPlaced;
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
