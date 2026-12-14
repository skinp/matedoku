package com.matedoku.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Matedoku puzzle generation + solving. Pure Java, no Android deps,
 * so the same code runs in the JVM test harness.
 *
 * Rules: N x N grid, N coloured regions. Place exactly one cat per row,
 * per column and per region; no two cats touching, even diagonally.
 * Every generated board is verified to have exactly one solution.
 */
public final class Puzzle {
    public final int n;
    /** region[r][c] in 0..n-1 */
    public final int[][] region;
    /** solutionCol[r] = column of the cat in row r */
    public final int[] solutionCol;

    private Puzzle(int n, int[][] region, int[] solutionCol) {
        this.n = n;
        // Defensive copies: generation/repair mutate their arrays,
        // and a dealt board must never change under the player.
        this.region = new int[n][];
        for (int r = 0; r < n; r++) this.region[r] = region[r].clone();
        this.solutionCol = solutionCol.clone();
    }

    // ---- complexity grading -------------------------------------------------
    // Technique names/tiers live in the Technique taxonomy;
    // this grader loop is frozen with board generation (see
    // Technique javadoc) and shares only Candidates helpers
    // with the hint detectors.
    // Six technique-based grades: arc consistency / one-step
    // lookahead lives at Expert; one deep-contradiction stall is
    // Master; repeated stalls (>=2, longer chains) are Extreme
    // (v1.24). Easy..Hard need zero hypotheticals.
    public static final int GRADE_EASY = 1, GRADE_MEDIUM = 2, GRADE_HARD = 3,
            GRADE_EXPERT = 4, GRADE_MASTER = 5, GRADE_EXTREME = 6;
    /** Contradiction stalls at/above this grade Extreme. */
    public static final int EXTREME_MIN_STALLS = GameConfig.EXTREME_MIN_STALLS;
    private int grade = 0;          // cached, 0 = not graded yet
    public int gradeGuesses;        // contradiction stalls (Master only)
    public int gradeTier2Elims;     // cells eliminated by pointing/locking
    public int gradeTier3Elims;     // cells eliminated by subsets (Hard)
    public int gradeTier4Elims;     // cells eliminated by arc consistency (Expert)
    public int gradeMaxTier;        // highest direct-logic tier the solve needed
    public int gradeSingles;        // placements forced as a row/col/region single
    public double gradeScore;       // direct-logic density score (see grade())

    /** Short technique descriptor shown next to the grade label. */
    public static String gradeDescriptor(int g) {
        switch (g) {
            case GRADE_EASY: return "forced singles";
            case GRADE_MEDIUM: return "pointing/locking";
            case GRADE_HARD: return "subsets, no lookahead";
            case GRADE_EXPERT: return "arc lookahead";
            case GRADE_MASTER: return "deep contradiction";
            case GRADE_EXTREME: return "repeated contradiction";
            default: return "";
        }
    }

    public static String gradeName(int g) {
        switch (g) {
            case GRADE_EASY: return "Easy";
            case GRADE_MEDIUM: return "Medium";
            case GRADE_HARD: return "Hard";
            case GRADE_EXPERT: return "Expert";
            case GRADE_MASTER: return "Master";
            case GRADE_EXTREME: return "Extreme";
            default: return "?";
        }
    }

    /**
     * Grade by simulating a human solve with technique tiers:
     *  tier 1 — forced singles (row/col/region with one candidate) + cascades
     *  tier 2 — region pointing and row/col/region locking eliminations
     *  tier 3 — pair subsets ONLY (no arc, zero hypotheticals)
     *  tier 4 — arc consistency / one-step lookahead ("that square
     *           strangles the green region")
     * If every tier including arc stalls, the board needs deep
     * multi-step contradiction: one stall is Master, repeated
     * stalls (>= EXTREME_MIN_STALLS) are Extreme.
     * Otherwise the grade is the highest tier the solve required:
     * Easy = 1, Medium = 2, Hard = 3, Expert = 4.
     */
    // Daily boards cap at Master (v1.24): an Extreme-grade daily
    // candidate still deals/displays as Master, so Daily boards and
    // the weekend-Master ramp are unchanged by the Extreme tier.
    private int gradeCap = GRADE_EXTREME;

    public int grade() {
        if (grade != 0) return Math.min(grade, gradeCap);
        boolean[][] cand = new boolean[n][n];
        for (int r = 0; r < n; r++) java.util.Arrays.fill(cand[r], true);
        int[] placed = new int[n];
        java.util.Arrays.fill(placed, -1);
        gradeGuesses = 0; gradeTier2Elims = 0; gradeTier3Elims = 0; gradeTier4Elims = 0;
        gradeMaxTier = 1; gradeSingles = 0;

        while (true) {
            applyPlacedEliminations(cand, placed);
            int placedCount = 0;
            for (int p : placed) if (p >= 0) placedCount++;
            if (placedCount == n) break;

            int[] single = findSingle(cand, placed);
            if (single != null) {
                placed[single[0]] = single[1];
                gradeSingles++;
                continue;
            }
            int elims = pointingLockingEliminations(cand, placed);
            if (elims > 0) {
                gradeTier2Elims += elims;
                gradeMaxTier = Math.max(gradeMaxTier, 2);
                continue;
            }
            elims = subsetEliminations(cand, placed);
            if (elims > 0) {
                gradeTier3Elims += elims;
                gradeMaxTier = Math.max(gradeMaxTier, 3);
                continue;
            }
            elims = arcConsistency(cand, placed);
            if (elims > 0) {
                gradeTier4Elims += elims;
                gradeMaxTier = Math.max(gradeMaxTier, 4);
                continue;
            }

            // Even arc consistency stalled: deep multi-step
            // contradiction is required (Master, and only Master).
            gradeGuesses++;
            int bestRow = -1, bestCount = Integer.MAX_VALUE;
            for (int r = 0; r < n; r++) {
                if (placed[r] >= 0) continue;
                int cnt = 0;
                for (int c = 0; c < n; c++) if (cand[r][c]) cnt++;
                if (cnt < bestCount) { bestCount = cnt; bestRow = r; }
            }
            placed[bestRow] = solutionCol[bestRow]; // peek to continue grading
        }

        // Informational density score only; the grade itself is purely
        // the highest technique tier required (no density cut anymore).
        gradeScore = (gradeTier2Elims + 2.0 * gradeTier3Elims
                + 3.0 * gradeTier4Elims) / (n * n);
        if (gradeGuesses >= EXTREME_MIN_STALLS) grade = GRADE_EXTREME;
        else if (gradeGuesses >= 1) grade = GRADE_MASTER;
        else if (gradeMaxTier <= 1) grade = GRADE_EASY;
        else if (gradeMaxTier == 2) grade = GRADE_MEDIUM;
        else if (gradeMaxTier == 3) grade = GRADE_HARD;
        else grade = GRADE_EXPERT;
        return Math.min(grade, gradeCap);
    }

    private void applyPlacedEliminations(boolean[][] cand, int[] placed) {
        for (int r = 0; r < n; r++) {
            if (placed[r] < 0) continue;
            int c = placed[r], g = region[r][c];
            for (int rr = 0; rr < n; rr++)
                for (int cc = 0; cc < n; cc++) {
                    if (rr == r && cc == c) continue;
                    if (rr == r || cc == c || region[rr][cc] == g
                            || (Math.abs(rr - r) <= 1 && Math.abs(cc - c) <= 1))
                        cand[rr][cc] = false;
                }
            cand[r][c] = true;
        }
    }

    /** A row, column or region with exactly one candidate left. */
    private int[] findSingle(boolean[][] cand, int[] placed) {
        for (int r = 0; r < n; r++) {           // row single
            if (placed[r] >= 0) continue;
            int cnt = 0, last = -1;
            for (int c = 0; c < n; c++) if (cand[r][c]) { cnt++; last = c; }
            if (cnt == 1) return new int[]{r, last};
        }
        for (int c = 0; c < n; c++) {           // column single
            int cnt = 0, last = -1;
            for (int r = 0; r < n; r++)
                if (placed[r] < 0 && cand[r][c]) { cnt++; last = r; }
            if (cnt == 1) return new int[]{last, c};
        }
        for (int g = 0; g < n; g++) {           // region single
            int cnt = 0, lr = -1, lc = -1;
            for (int r = 0; r < n; r++) {
                if (placed[r] >= 0) continue;
                for (int c = 0; c < n; c++)
                    if (region[r][c] == g && cand[r][c]) { cnt++; lr = r; lc = c; }
            }
            if (cnt == 1) return new int[]{lr, lc};
        }
        return null;
    }

    /**
     * Tier-2 eliminations (returns cells eliminated):
     *  - region pointing: a region's candidates all lie in one row/col, so
     *    that line's Mate belongs to the region; clear the rest of the line.
     *  - locking: a row/col's candidates all lie in one region, so that
     *    region's Mate is in this line; clear the region elsewhere.
     */
    private int pointingLockingEliminations(boolean[][] cand, int[] placed) {
        int elims = 0;
        // region -> row / col pointing
        for (int g = 0; g < n; g++) {
            int rowMask = 0, colMask = 0;
            for (int r = 0; r < n; r++) {
                if (placed[r] >= 0) continue;
                for (int c = 0; c < n; c++)
                    if (region[r][c] == g && cand[r][c]) { rowMask |= 1 << r; colMask |= 1 << c; }
            }
            if (Integer.bitCount(rowMask) == 1) {
                int r = Integer.numberOfTrailingZeros(rowMask);
                for (int c = 0; c < n; c++)
                    if (region[r][c] != g && cand[r][c]) { cand[r][c] = false; elims++; }
            }
            if (Integer.bitCount(colMask) == 1) {
                int c = Integer.numberOfTrailingZeros(colMask);
                for (int r = 0; r < n; r++)
                    if (placed[r] < 0 && region[r][c] != g && cand[r][c]) { cand[r][c] = false; elims++; }
            }
        }
        // row -> region locking, col -> region locking
        for (int r = 0; r < n; r++) {
            if (placed[r] >= 0) continue;
            int gMask = 0;
            for (int c = 0; c < n; c++) if (cand[r][c]) gMask |= 1 << region[r][c];
            if (Integer.bitCount(gMask) == 1) {
                int g = Integer.numberOfTrailingZeros(gMask);
                for (int rr = 0; rr < n; rr++) {
                    if (rr == r || placed[rr] >= 0) continue;
                    for (int c = 0; c < n; c++)
                        if (region[rr][c] == g && cand[rr][c]) { cand[rr][c] = false; elims++; }
                }
            }
        }
        for (int c = 0; c < n; c++) {
            int gMask = 0;
            for (int r = 0; r < n; r++)
                if (placed[r] < 0 && cand[r][c]) gMask |= 1 << region[r][c];
            if (Integer.bitCount(gMask) == 1) {
                int g = Integer.numberOfTrailingZeros(gMask);
                for (int r = 0; r < n; r++) {
                    if (placed[r] >= 0) continue;
                    for (int cc = 0; cc < n; cc++)
                        if (cc != c && region[r][cc] == g && cand[r][cc]) { cand[r][cc] = false; elims++; }
                }
            }
        }
        return elims;
    }

    /**
     * Tier-3 subset eliminations: two regions whose candidates fit in the
     * same two rows (or cols) claim those lines; clear other regions there.
     */
    private int subsetEliminations(boolean[][] cand, int[] placed) {
        int elims = 0;
        int[] regRowMask = new int[n], regColMask = new int[n];
        for (int g = 0; g < n; g++) {
            regRowMask[g] = Candidates.regionRowMask(
                    region, cand, g, placed);
            regColMask[g] = Candidates.regionColMask(
                    region, cand, g, placed);
        }
        for (int g1 = 0; g1 < n; g1++)
            for (int g2 = g1 + 1; g2 < n; g2++) {
                int rows = regRowMask[g1] | regRowMask[g2];
                if (regRowMask[g1] != 0 && regRowMask[g2] != 0 && Integer.bitCount(rows) == 2) {
                    for (int r = 0; r < n; r++) {
                        if ((rows & (1 << r)) == 0 || placed[r] >= 0) continue;
                        for (int c = 0; c < n; c++)
                            if (region[r][c] != g1 && region[r][c] != g2 && cand[r][c]) {
                                cand[r][c] = false; elims++;
                            }
                    }
                }
                int cols = regColMask[g1] | regColMask[g2];
                if (regColMask[g1] != 0 && regColMask[g2] != 0 && Integer.bitCount(cols) == 2) {
                    for (int r = 0; r < n; r++) {
                        if (placed[r] >= 0) continue;
                        for (int c = 0; c < n; c++)
                            if ((cols & (1 << c)) != 0 && region[r][c] != g1
                                    && region[r][c] != g2 && cand[r][c]) {
                                cand[r][c] = false; elims++;
                            }
                    }
                }
            }
        return elims;
    }

    public static int sizeForLevel(int level) {
        int band = Math.max(0, (level - 1) / GameConfig.LEVELS_PER_SIZE);
        return Math.min(GameConfig.MAX_SIZE, GameConfig.MIN_SIZE + band);
    }

    /** Deterministic per level: retrying a level gives the same board. */
    public static Puzzle forLevel(int level) {
        int n = sizeForLevel(level);
        Random rng = new Random(GameConfig.LEVEL_SEED_TAG ^ (level * 0x2545F4914F6CDD1DL) ^ n);
        return generate(n, rng);
    }

    /**
     * Deterministic per (level, difficulty preference): candidate seeds are
     * derived from level+preference+attempt, so retrying the same level with
     * the same preference gives the same board. Changing preference deals a
     * different board for that level (documented in the UI help text).
     * pref: 0 = Any (identical to forLevel), else GRADE_EASY..GRADE_EXTREME.
     * Generate-and-test with an attempt cap; on cap, the closest grade wins.
     * Caps scale with grade rarity under the v1.4 recalibration
     * (Easy/Medium rare; Hard subsets-only; Expert arc; Master stall).
     */
    public static Puzzle forLevel(int level, int pref) {
        // Out-of-range preference means Any (same rule MainActivity
        // applies to the persisted diffPref on startup).
        if (pref < 0 || pref > GRADE_EXTREME) pref = 0;
        if (pref == 0) return forLevel(level);
        int n = sizeForLevel(level);
        // Measured v1.4 distribution (200/size, 120 at 9x9): Expert is
        // the majority grade (~45-65%), Master 20-37%, Hard subsets-only
        // is rare (~4-8%), Medium ~4-11%, Easy ~0-1.5%.
        // Extreme (>=2 stalls) measured v1.24: ~1% at 5x5 rising
        // to ~18% at 10x10, but 10x10 generation is ~0.8s/board,
        // so its cap is small; closest grade wins on cap.
        final int CAP = pref == GRADE_EASY ? GameConfig.GEN_CAP_EASY
                : pref == GRADE_MEDIUM ? GameConfig.GEN_CAP_MEDIUM
                : pref == GRADE_HARD ? GameConfig.GEN_CAP_HARD
                : pref == GRADE_EXTREME ? (n >= 10 ? GameConfig.GEN_CAP_EXTREME_10
                        : n >= 9 ? GameConfig.GEN_CAP_EXTREME_9
                        : GameConfig.GEN_CAP_EXTREME_SMALL)
                : GameConfig.GEN_CAP_DEFAULT;
        Puzzle best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int attempt = 0; attempt < CAP; attempt++) {
            long seed = GameConfig.LEVEL_SEED_TAG ^ (level * 0x2545F4914F6CDD1DL)
                    ^ (pref * 0x165667B19E3779F9L) ^ (attempt * 0x27D4EB2F165667C5L) ^ n;
            Puzzle p = generate(n, new Random(seed));
            int dist = Math.abs(p.grade() - pref);
            if (dist == 0) return p;
            if (dist < bestDist) { bestDist = dist; best = p; }
        }
        return best; // closest match; cap keeps worst case bounded
    }

    /** Board identity hash: regions + solution (colour labels matter). */
    public long boardHash() {
        long h = 0xcbf29ce484222325L ^ n;
        for (int r=0;r<n;r++){ for(int c=0;c<n;c++){h^=region[r][c]+1;h*=0x100000001b3L;} h^=solutionCol[r]+11;h*=0x100000001b3L; }
        return EndlessRng.splitmix64(h);
    }
    /** Random Endless board from a stream seed (v1.30), grade-filtered like forLevel. */
    public static Puzzle forSeed(int n, int pref, long seed) {
        if (pref<0||pref>6) pref=0;
        if (pref==0) return generate(n,new Random(seed));
        final int CAP = pref==GRADE_EASY?GameConfig.GEN_CAP_EASY:pref==GRADE_MEDIUM?GameConfig.GEN_CAP_MEDIUM:pref==GRADE_HARD?GameConfig.GEN_CAP_HARD:pref==GRADE_EXTREME?(n>=10?GameConfig.GEN_CAP_EXTREME_10:n>=9?GameConfig.GEN_CAP_EXTREME_9:GameConfig.GEN_CAP_EXTREME_SMALL):GameConfig.GEN_CAP_DEFAULT;
        Puzzle best=null;int bestDist=Integer.MAX_VALUE;
        for(int a=0;a<CAP;a++){Puzzle p=generate(n,new Random(EndlessRng.splitmix64(seed^GameConfig.ENDLESS_SEED_TAG^(a*0x27D4EB2F165667C5L)^(pref*0x165667B19E3779F9L))));int d=Math.abs(p.grade()-pref);if(d==0)return p;if(d<bestDist){bestDist=d;best=p;}}
        return best;
    }
    // Par table lives in GameConfig.PAR_SECONDS.

    /** Par time in seconds for a board of this size and grade. */
    public static int parSeconds(int n, int grade) {
        int i = Math.max(0, Math.min(GameConfig.MAX_SIZE - GameConfig.MIN_SIZE, n - GameConfig.MIN_SIZE));
        int j = Math.max(0, Math.min(5, grade - 1));
        return GameConfig.PAR_SECONDS[i][j];
    }

    // ---- daily board (7x7, deterministic per local date) --------
    //
    // PORTABLE SPEC (both apps implement identically; see also
    // DAILY-SPEC.md for test vectors):
    //
    //   dateInt = YYYY*10000 + MM*100 + DD (player's local date)
    //
    // Algorithm 0 (legacy, dates before DAILY_RAMP_START and
    // in-progress boards dealt by older versions):
    //   seed  = splitmix64(dateInt XOR 0x4D415445444F4B32)
    //           ("MATEDOK2" as ASCII bytes, seed epoch 2)
    //   board = generate(7, new java.util.Random(seed))
    //
    // Algorithm 1 (grade ramp, v1.18, dates >= 2026-12-14):
    //   Master is weekend-only. Target grade range by weekday
    //   (local date; Mon=1 .. Sun=7):
    //     Mon Easy-Medium   Tue Easy-Hard    Wed Medium-Expert
    //     Thu Hard-Expert   Fri Expert       Sat Expert-Master
    //     Sun Master
    //   Generate-and-test over a deterministic seed sequence:
    //     seed(k) = splitmix64((dateInt XOR 0x4D415445444F4B32)
    //                           + k * 0x9E3779B97F4A7C15)
    //   for k = 0, 1, 2, ...; board(k) = generate(7,
    //   new Random(seed(k))), graded with grade(). Note seed(0)
    //   is the legacy-algorithm seed under the same epoch-2 tag,
    //   so a date whose legacy board already fits its target
    //   range keeps that exact board.
    //   Acceptance, in order:
    //     phase A, k in [0,120):    grade in target range
    //     phase B, k in [120,240):  grade in widened range
    //       Mon Easy-Hard  Tue Easy-Expert  Wed Easy-Expert
    //       Thu Medium-Expert  Fri Hard-Expert
    //       Sat Hard-Master  Sun Expert-Master
    //     phase C, k in [240,600):  hard cap only
    //       (weekday grade <= Expert, weekend any grade)
    //   Fallback after 600 attempts: the earliest board seen
    //   that satisfies the hard cap (tracked throughout); if
    //   none was seen (probability < (1/3)^600 on a weekday),
    //   the last board generated. The hard cap therefore holds
    //   whenever any cap-satisfying board appeared at all.
    //   Weekday is computed from dateInt with the days-from-
    //   civil algorithm (no timezone/locale involvement; the
    //   caller supplies the local date).
    //
    // java.util.Random is the documented 48-bit LCG,
    // implementable in any language; generate()'s algorithm
    // (randomSolution -> growRegions -> repairToUnique, same
    // Random call order) and grade()'s technique tiers are the
    // other halves of the spec for bit-identical daily boards.
    // An in-progress daily dealt under algorithm 0 keeps that
    // board after upgrade: the app stores the algorithm in the
    // board snapshot (GameState.dailyAlgo) and regenerates with
    // it, so upgrading never changes today's board mid-day.
    // Seed-epoch rotation (v1.56, epoch 2) is the deliberate
    // exception: saved Daily/Campaign/Endless slots are dropped
    // on migration because their marks belong to old boards;
    // Campaign unlocks/stars and the Daily solved lock carry.

    /** First date (YYYYMMDD) dealt with the grade ramp. A
     *  Monday, so the first ramp week runs Mon..Sun intact;
     *  earlier dates keep their legacy boards exactly. */
    public static final int DAILY_RAMP_START = GameConfig.DAILY_RAMP_START;
    public static final int DAILY_ALGO_LEGACY = 0;
    public static final int DAILY_ALGO_RAMP = 1;
    /** Generate-and-test attempt budgets (see spec above). */
    public static final int DAILY_PHASE_A_ATTEMPTS = GameConfig.DAILY_PHASE_A_ATTEMPTS;
    public static final int DAILY_PHASE_B_ATTEMPTS = GameConfig.DAILY_PHASE_B_ATTEMPTS;
    public static final int DAILY_MAX_ATTEMPTS = GameConfig.DAILY_MAX_ATTEMPTS;

    // Target/widened ranges live in GameConfig.
    private static final int[][] DAILY_TARGET = GameConfig.DAILY_TARGET;
    private static final int[][] DAILY_WIDENED = GameConfig.DAILY_WIDENED;

    private static long splitmix64(long x) {
        long z = x + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Legacy daily seed; also seed(0) of the ramp sequence. */
    public static long dailySeed(int dateInt) {
        return dailySeed(dateInt, 0);
    }

    /** Ramp seed sequence: seed(k) for attempt k >= 0. */
    public static long dailySeed(int dateInt, int attempt) {
        return splitmix64((dateInt ^ GameConfig.DAILY_SEED_TAG)
                + attempt * 0x9E3779B97F4A7C15L);
    }

    /** Algorithm a fresh daily for this date is dealt with. */
    public static int dailyAlgoForDate(int dateInt) {
        return dateInt >= DAILY_RAMP_START
                ? DAILY_ALGO_RAMP : DAILY_ALGO_LEGACY;
    }

    /**
     * Weekday of a YYYYMMDD date: Mon=1 .. Sun=7, via
     * days-from-civil (Howard Hinnant's algorithm). Pure
     * arithmetic on the date integer; no timezone involved.
     */
    public static int dailyWeekday(int dateInt) {
        int y = dateInt / 10000, m = dateInt / 100 % 100, d = dateInt % 100;
        int yy = m <= 2 ? y - 1 : y;
        int era = Math.floorDiv(yy, 400);
        int yoe = yy - era * 400;                       // [0, 399]
        int mp = m > 2 ? m - 3 : m + 9;                // Mar=0..Feb=11
        int doy = (153 * mp + 2) / 5 + d - 1;
        int doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        long days = era * 146097L + doe - 719468;       // since 1970-01-01
        // 1970-01-01 was a Thursday (4 with Mon=1).
        return (int) Math.floorMod(days + 3, 7) + 1;
    }

    /** Target grade range {min, max} for a weekday (Mon=1..Sun=7). */
    public static int[] dailyTargetRange(int weekday) {
        return DAILY_TARGET[weekday].clone();
    }

    /** Hard cap: Master only on Sat/Sun; weekdays cap at Expert. */
    public static boolean dailyCapOk(int weekday, int grade) {
        return weekday >= 6 || grade <= GRADE_EXPERT;
    }

    /** A dealt daily plus how it was reached (tests / spec). */
    public static final class DailyBoard {
        public final Puzzle puzzle;
        public final int algo;      // DAILY_ALGO_*
        public final int weekday;   // Mon=1..Sun=7
        public final int attempts;  // boards generated (1 = seed 0 hit)
        public final int grade;
        DailyBoard(Puzzle p, int algo, int weekday, int attempts) {
            this.puzzle = p; this.algo = algo;
            this.weekday = weekday; this.attempts = attempts;
            this.grade = p.grade();
        }
    }

    /** The 7x7 daily board for a date, algorithm by cutoff. */
    public static Puzzle forDaily(int dateInt) {
        return forDaily(dateInt, dailyAlgoForDate(dateInt));
    }

    /** The 7x7 daily board under a specific algorithm (snapshot
     *  restore passes the algorithm the board was dealt with). */
    public static Puzzle forDaily(int dateInt, int algo) {
        return forDailyDetailed(dateInt, algo).puzzle;
    }

    public static DailyBoard forDailyDetailed(int dateInt, int algo) {
        int weekday = dailyWeekday(dateInt);
        if (algo != DAILY_ALGO_RAMP) {
            Puzzle p = generate(7, new Random(dailySeed(dateInt)));
            p.gradeCap = GRADE_MASTER;
            return new DailyBoard(p, DAILY_ALGO_LEGACY, weekday, 1);
        }
        int[] target = DAILY_TARGET[weekday];
        int[] widened = DAILY_WIDENED[weekday];
        Puzzle firstCapOk = null;
        Puzzle last = null;
        for (int k = 0; k < DAILY_MAX_ATTEMPTS; k++) {
            Puzzle p = generate(7, new Random(dailySeed(dateInt, k)));
            p.gradeCap = GRADE_MASTER; // Daily never Extreme (v1.24)
            last = p;
            int g = p.grade();
            if (firstCapOk == null && dailyCapOk(weekday, g))
                firstCapOk = p;
            boolean accept;
            if (k < DAILY_PHASE_A_ATTEMPTS)
                accept = g >= target[0] && g <= target[1];
            else if (k < DAILY_PHASE_B_ATTEMPTS)
                accept = g >= widened[0] && g <= widened[1];
            else
                accept = dailyCapOk(weekday, g);
            if (accept)
                return new DailyBoard(p, DAILY_ALGO_RAMP, weekday, k + 1);
        }
        Puzzle fallback = firstCapOk != null ? firstCapOk : last;
        return new DailyBoard(fallback, DAILY_ALGO_RAMP, weekday,
                DAILY_MAX_ATTEMPTS);
    }

    public static Puzzle generate(int n, Random rng) {
        while (true) {
            int[] sol = randomSolution(n, rng);
            for (int attempt = 0; attempt < 60; attempt++) {
                int[][] region = growRegions(n, sol, rng);
                if (repairToUnique(n, region, sol, rng)) {
                    return new Puzzle(n, region, sol);
                }
            }
            // unlucky solution placement; draw a fresh one
        }
    }

    /**
     * Hill-climb region borders until exactly one solution remains.
     * Moving a non-solution cell between regions never invalidates the
     * intended solution (each region keeps its solution cell), but can
     * break alternate solutions. Candidate moves come from cells where an
     * alternate solution places a cat the intended solution doesn't.
     */
    static boolean repairToUnique(int n, int[][] region, int[] sol, Random rng) {
        final int CAP = 16;
        int current = countSolutions(n, region, CAP, null);
        for (int iter = 0; iter < 300 && current > 1; iter++) {
            if (iter == 70 && current > 4) return false; // stuck; fresh regions are cheaper
            if (iter == 160 && current > 2) return false;
            List<int[]> alts = collectSolutions(n, region, 16);
            // candidate moves: {r, c, newRegion}
            List<int[]> moves = new ArrayList<>();
            boolean[][] seenCell = new boolean[n][n];
            for (int[] alt : alts) {
                for (int r = 0; r < n; r++) {
                    int c = alt[r];
                    if (c == sol[r] || seenCell[r][c]) continue;
                    seenCell[r][c] = true;
                    for (int[] nb : neighbours(n, r, c)) {
                        int g = region[nb[0]][nb[1]];
                        if (g != region[r][c]) moves.add(new int[]{r, c, g});
                    }
                }
            }
            if (moves.isEmpty()) return false;
            // pre-score: moves on cells used by many alternates break more of them
            final int[][] useCount = new int[n][n];
            for (int[] alt : alts) for (int r = 0; r < n; r++) useCount[r][alt[r]]++;
            Collections.shuffle(moves, rng);
            moves.sort((a, b) -> Integer.compare(useCount[b[0]][b[1]], useCount[a[0]][a[1]]));
            int[] bestMove = null;
            int bestCount = Integer.MAX_VALUE;
            int tried = 0;
            for (int[] m : moves) {
                if (tried++ >= 14) break;
                int r = m[0], c = m[1], old = region[r][c];
                region[r][c] = m[2];
                if (!regionConnected(n, region, old)) { region[r][c] = old; continue; }
                int cnt = countSolutions(n, region, CAP, null);
                region[r][c] = old;
                if (cnt < bestCount) { bestCount = cnt; bestMove = m; }
                if (cnt == 1) break;
            }
            if (bestMove == null) return false;
            if (bestCount < current || rng.nextDouble() < 0.25) {
                region[bestMove[0]][bestMove[1]] = bestMove[2];
                current = bestCount;
            } else {
                // sideways/random kick to escape local minimum
                int[] m = moves.get(rng.nextInt(moves.size()));
                int old = region[m[0]][m[1]];
                region[m[0]][m[1]] = m[2];
                if (!regionConnected(n, region, old)) region[m[0]][m[1]] = old;
                else current = countSolutions(n, region, CAP, null);
            }
        }
        return current == 1 && countSolutions(n, region, 2, null) == 1;
    }

    private static List<int[]> neighbours(int n, int r, int c) {
        List<int[]> out = new ArrayList<>();
        int[] dr = {-1, 1, 0, 0}, dc = {0, 0, -1, 1};
        for (int d = 0; d < 4; d++) {
            int nr = r + dr[d], nc = c + dc[d];
            if (nr >= 0 && nr < n && nc >= 0 && nc < n) out.add(new int[]{nr, nc});
        }
        return out;
    }

    private static boolean regionConnected(int n, int[][] region, int g) {
        int total = 0, sr = -1, sc = -1;
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                if (region[r][c] == g) { total++; sr = r; sc = c; }
        if (total == 0) return false;
        boolean[][] vis = new boolean[n][n];
        IntStack stack = new IntStack();
        stack.push(sr * n + sc); vis[sr][sc] = true;
        int seen = 0;
        while (!stack.isEmpty()) {
            int cur = stack.pop(); seen++;
            int r = cur / n, c = cur % n;
            for (int[] nb : neighbours(n, r, c))
                if (!vis[nb[0]][nb[1]] && region[nb[0]][nb[1]] == g) {
                    vis[nb[0]][nb[1]] = true;
                    stack.push(nb[0] * n + nb[1]);
                }
        }
        return seen == total;
    }

    /**
     * Arc consistency: a candidate is dead if some other row, or some other
     * region, has no candidate compatible with it (different column, region,
     * and not touching). This is the "that square strangles the green
     * region" style of reasoning, one step of lookahead.
     */
    private int arcConsistency(boolean[][] cand, int[] placed) {
        int elims = 0;
        for (int r = 0; r < n; r++) {
            if (placed[r] >= 0) continue;
            for (int c = 0; c < n; c++) {
                if (!cand[r][c]) continue;
                if (!hasSupport(cand, placed, r, c)) { cand[r][c] = false; elims++; }
            }
        }
        return elims;
    }

    private boolean compatible(int r1, int c1, int r2, int c2) {
        return c1 != c2 && region[r1][c1] != region[r2][c2]
                && !(Math.abs(r1 - r2) <= 1 && Math.abs(c1 - c2) <= 1);
    }

    private boolean hasSupport(boolean[][] cand, int[] placed, int r, int c) {
        for (int r2 = 0; r2 < n; r2++) {          // every other row needs a mate
            if (r2 == r || placed[r2] >= 0) continue;
            boolean ok = false;
            for (int c2 = 0; c2 < n && !ok; c2++)
                if (cand[r2][c2] && compatible(r, c, r2, c2)) ok = true;
            if (!ok) return false;
        }
        for (int g = 0; g < n; g++) {             // every other region needs a mate
            if (g == region[r][c]) continue;
            boolean regionPlaced = false, ok = false;
            for (int r2 = 0; r2 < n && !ok; r2++) {
                if (placed[r2] >= 0) {
                    if (region[r2][placed[r2]] == g) regionPlaced = true;
                    continue;
                }
                for (int c2 = 0; c2 < n; c2++)
                    if (region[r2][c2] == g && cand[r2][c2] && compatible(r, c, r2, c2)) ok = true;
            }
            if (!ok && !regionPlaced) return false;
        }
        return true;
    }

    // tiny int stack to avoid extra imports in the shared logic file
    private static final class IntStack {
        private int[] a = new int[128]; private int sp;
        void push(int v) { if (sp == a.length) a = java.util.Arrays.copyOf(a, a.length * 2); a[sp++] = v; }
        int pop() { return a[--sp]; }
        boolean isEmpty() { return sp == 0; }
    }

    /** Collect up to cap solutions (each as solutionCol layout). */
    static List<int[]> collectSolutions(int n, int[][] region, int cap) {
        List<int[]> out = new ArrayList<>();
        collectRec(n, region, 0, new int[n], new boolean[n], new boolean[n], cap, out);
        return out;
    }

    private static void collectRec(int n, int[][] region, int r, int[] col,
                                   boolean[] usedCol, boolean[] usedRegion,
                                   int cap, List<int[]> out) {
        if (out.size() >= cap) return;
        if (r == n) { out.add(col.clone()); return; }
        for (int c = 0; c < n; c++) {
            if (usedCol[c] || usedRegion[region[r][c]]) continue;
            if (r > 0 && Math.abs(c - col[r - 1]) < 2) continue;
            col[r] = c; usedCol[c] = true; usedRegion[region[r][c]] = true;
            collectRec(n, region, r + 1, col, usedCol, usedRegion, cap, out);
            usedCol[c] = false; usedRegion[region[r][c]] = false;
            if (out.size() >= cap) return;
        }
    }

    /** Random permutation, one per row/col, consecutive rows >=2 cols apart. */
    static int[] randomSolution(int n, Random rng) {
        int[] col = new int[n];
        boolean[] used = new boolean[n];
        if (!placeRow(n, 0, col, used, rng)) throw new IllegalStateException("no solution placement");
        return col;
    }

    private static boolean placeRow(int n, int r, int[] col, boolean[] used, Random rng) {
        if (r == n) return true;
        List<Integer> order = new ArrayList<>();
        for (int c = 0; c < n; c++) if (!used[c]) order.add(c);
        Collections.shuffle(order, rng);
        for (int c : order) {
            if (r > 0 && Math.abs(c - col[r - 1]) < 2) continue;
            col[r] = c; used[c] = true;
            if (placeRow(n, r + 1, col, used, rng)) return true;
            used[c] = false;
        }
        return false;
    }

    /**
     * Grow regions outward from each solution cell. Frontier cells join a
     * neighbouring region, biased toward smaller regions so sizes stay
     * balanced and regions stay compact (compact regions constrain best).
     */
    static int[][] growRegions(int n, int[] sol, Random rng) {
        int[][] region = new int[n][n];
        int[] size = new int[n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) region[r][c] = -1;
            region[r][sol[r]] = r;
            size[r] = 1;
        }
        int remaining = n * n - n;
        int[] dr = {-1, 1, 0, 0}, dc = {0, 0, -1, 1};
        List<int[]> frontier = new ArrayList<>();
        while (remaining > 0) {
            frontier.clear();
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++)
                    if (region[r][c] < 0) {
                        for (int d = 0; d < 4; d++) {
                            int nr = r + dr[d], nc = c + dc[d];
                            if (nr >= 0 && nr < n && nc >= 0 && nc < n && region[nr][nc] >= 0) {
                                frontier.add(new int[]{r, c});
                                break;
                            }
                        }
                    }
            int[] cell = frontier.get(rng.nextInt(frontier.size()));
            int r = cell[0], c = cell[1];
            // candidate neighbouring regions, weighted toward smaller ones
            List<Integer> cand = new ArrayList<>();
            for (int d = 0; d < 4; d++) {
                int nr = r + dr[d], nc = c + dc[d];
                if (nr >= 0 && nr < n && nc >= 0 && nc < n && region[nr][nc] >= 0
                        && !cand.contains(region[nr][nc])) cand.add(region[nr][nc]);
            }
            int pick = cand.get(0);
            double bestScore = Double.MAX_VALUE;
            for (int g : cand) {
                double score = size[g] + rng.nextDouble() * n * 0.45;
                if (score < bestScore) { bestScore = score; pick = g; }
            }
            region[r][c] = pick;
            size[pick]++;
            remaining--;
        }
        return region;
    }

    /**
     * Count solutions, stopping at cap. If firstSolution != null, the first
     * solution found is copied into it (solutionCol layout).
     */
    public static int countSolutions(int n, int[][] region, int cap, int[] firstSolution) {
        int[] col = new int[n];
        boolean[] usedCol = new boolean[n];
        boolean[] usedRegion = new boolean[n];
        int[] count = {0};
        countRec(n, region, 0, col, usedCol, usedRegion, cap, count, firstSolution);
        return count[0];
    }

    private static void countRec(int n, int[][] region, int r, int[] col,
                                 boolean[] usedCol, boolean[] usedRegion,
                                 int cap, int[] count, int[] firstSolution) {
        if (count[0] >= cap) return;
        if (r == n) {
            if (count[0] == 0 && firstSolution != null)
                System.arraycopy(col, 0, firstSolution, 0, n);
            count[0]++;
            return;
        }
        for (int c = 0; c < n; c++) {
            if (usedCol[c] || usedRegion[region[r][c]]) continue;
            if (r > 0 && Math.abs(c - col[r - 1]) < 2) continue;
            col[r] = c; usedCol[c] = true; usedRegion[region[r][c]] = true;
            countRec(n, region, r + 1, col, usedCol, usedRegion, cap, count, firstSolution);
            usedCol[c] = false; usedRegion[region[r][c]] = false;
            if (count[0] >= cap) return;
        }
    }

    /** Verify a placement satisfies every rule (used by tests). */
    public boolean solutionValid() {
        boolean[] cols = new boolean[n], regs = new boolean[n];
        for (int r = 0; r < n; r++) {
            int c = solutionCol[r];
            if (c < 0 || c >= n || cols[c] || regs[region[r][c]]) return false;
            if (r > 0 && Math.abs(c - solutionCol[r - 1]) < 2) return false;
            cols[c] = true; regs[region[r][c]] = true;
        }
        return true;
    }
}
