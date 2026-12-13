package com.matedoku.app;

/**
 * Central tunables for Matedoku — the one file to edit when a
 * gameplay number changes. Compile-time constants only (plain
 * Java, no dependencies, no runtime config file to parse or
 * corrupt); changing a value here requires a rebuild, same as
 * Android res/values XML would.
 *
 * Scope: numbers a designer might tune. NOT here:
 *  - enum-like codes (grade ids, result codes, hint technique
 *    ids, cell states) — they live with their owning class;
 *  - colours — Theme.java is already the single palette file;
 *  - persisted-format details (pref keys, codec versions) —
 *    changing those is a migration, not a tune.
 *
 * Existing public constants elsewhere (Puzzle.parSeconds,
 * HintPolicy.BUDGET, ...) delegate
 * to this file so call sites and tests keep their names.
 */
public final class GameConfig {
    private GameConfig() { }

    // ---- board sizes ------------------------------------------------
    /** Smallest / largest Endless board (n x n). */
    public static final int MIN_SIZE = 5;
    public static final int MAX_SIZE = 10;
    /** Daily is always this size. */
    public static final int DAILY_SIZE = 7;
    /** Endless levels per size band (levels 1-20 = 5x5, ...). */
    public static final int LEVELS_PER_SIZE = 20;

    // ---- campaign ---------------------------------------------------
    /** Deterministic Campaign ladder length (v1.32). */
    public static final int CAMPAIGN_TOTAL_LEVELS = 200;
    // Chapters by board size 5x5..10x10. Counts sum to
    // CAMPAIGN_TOTAL_LEVELS; later chapters are longer because
    // the larger boards carry the late-campaign grind.
    public static final int[] CAMPAIGN_CHAPTER_LEVELS =
            {28, 30, 32, 34, 36, 40};
    // Target grade preference at each chapter's first / last
    // level (Easy=1 .. Extreme=6), interpolated within the
    // chapter. A chapter may start one grade below the previous
    // chapter's end: the size step up is the difficulty step.
    public static final int[] CAMPAIGN_GRADE_START =
            {1, 2, 3, 3, 4, 5};
    public static final int[] CAMPAIGN_GRADE_END =
            {2, 3, 4, 5, 5, 6};

    // ---- grades -----------------------------------------------------
    /** Contradiction stalls at/above this grade Extreme. */
    public static final int EXTREME_MIN_STALLS = 2;

    // ---- par clock --------------------------------------------------
    // Seconds, rows n=5..10, cols Easy/Medium/Hard/Expert/
    // Master/Extreme; monotone in both size and grade.
    public static final int[][] PAR_SECONDS = {
            {90, 105, 120, 150, 180, 225},
            {120, 150, 180, 225, 270, 330},
            {180, 225, 270, 330, 405, 495},
            {240, 300, 375, 465, 570, 690},
            {300, 390, 480, 600, 825, 990},
            {375, 480, 600, 750, 990, 1200},
    };
    /** Timer mode default: 0 soft par, 1 hard limit, 2 strike. */
    public static final int DEFAULT_TIMER_MODE = 0;
    /** UI clock tick interval while playing. */
    public static final long TIMER_TICK_MS = 250;
    /** Remaining time below this reads as "low" in the chrome. */
    public static final long TIMER_LOW_MS = 30000;

    // ---- seed epoch -------------------------------------------------
    /** Board-seed epoch (v1.56): bump rotates every deterministic
     *  board (Daily, Campaign, level boards) and forces a fresh
     *  Endless master seed / seen set on migration. */
    public static final int SEED_EPOCH = 2;
    /** "MATEDOK2" ASCII: Daily seed domain tag, epoch 2. */
    public static final long DAILY_SEED_TAG = 0x4D415445444F4B32L;
    /** "CAMPAIG2" ASCII: Campaign seed domain tag, epoch 2. */
    public static final long CAMPAIGN_SEED_TAG = 0x43414D5041494732L;
    /** "ENDLESS2" ASCII: Endless stream domain tag, epoch 2. */
    public static final long ENDLESS_SEED_TAG = 0x454E444C45535332L;
    /** "LEVELMD2" ASCII: deterministic level-board tag, epoch 2. */
    public static final long LEVEL_SEED_TAG = 0x4C4556454C4D4432L;

    // ---- daily ------------------------------------------------------
    /** First date (YYYYMMDD) dealt with the grade ramp. */
    public static final int DAILY_RAMP_START = 20261214;
    /** Generate-and-test attempt budgets (see DAILY-SPEC.md). */
    public static final int DAILY_PHASE_A_ATTEMPTS = 120;
    public static final int DAILY_PHASE_B_ATTEMPTS = 240;
    public static final int DAILY_MAX_ATTEMPTS = 600;
    // Target / widened grade ranges by weekday, index
    // Mon=1..Sun=7 (index 0 unused): {minGrade, maxGrade}.
    public static final int[][] DAILY_TARGET = {
            null, {1, 2}, {1, 3}, {2, 4}, {3, 4}, {4, 4}, {4, 5}, {5, 5}};
    public static final int[][] DAILY_WIDENED = {
            null, {1, 3}, {1, 4}, {1, 4}, {2, 4}, {3, 4}, {3, 5}, {4, 5}};

    // ---- generation -------------------------------------------------
    // Generate-and-test caps by difficulty preference; on cap
    // the closest grade wins. Caps scale with grade rarity.
    public static final int GEN_CAP_EASY = 150;
    public static final int GEN_CAP_MEDIUM = 80;
    public static final int GEN_CAP_HARD = 100;
    public static final int GEN_CAP_DEFAULT = 40; // Expert/Master
    public static final int GEN_CAP_EXTREME_SMALL = 80; // n <= 8
    public static final int GEN_CAP_EXTREME_9 = 24;
    public static final int GEN_CAP_EXTREME_10 = 16;

    // ---- hearts / hints / draft ------------------------------------
    /** Hearts per attempt; third wrong Mate restarts the board. */
    public static final int HEARTS_PER_ATTEMPT = 3;
    /** Hint ladders per attempt (Zen unlimited). */
    public static final int HINT_BUDGET = 3;
    // Hint overlay has NO timeout (v1.29): it stays until the
    // banner X, a board tap, or another explicit dismissal.
    /** Concurrent draft ghosts by board size, index n-5. */
    public static final int[] DRAFT_CAPS = {1, 2, 2, 3, 3, 3};

    // ---- settings defaults -----------------------------------------
    public static final boolean DEFAULT_ZEN = false;
    public static final boolean DEFAULT_DRAFT_ENABLED = true;
    public static final boolean DEFAULT_DOUBLE_TAP_DRAFT_EXIT = true;
    public static final boolean DEFAULT_KEEP_SCREEN_AWAKE = true;
    public static final boolean DEFAULT_FINISH_ENABLED = true;
    /** Difficulty preference default: 0 = Any. */
    public static final int DEFAULT_DIFF_PREF = 0;

    // ---- storage caps ----------------------------------------------
    /** Undo snapshots kept per board. */
    public static final int UNDO_CAP = 200;
    /** History log rows kept. */
    public static final int STATS_LOG_CAP = 1000;
    /** Per-board saved timer states kept. */
    public static final int MAX_SAVED_TIMER_STATES = 20;

    // ---- UI sizing --------------------------------------------------
    /** Board never exceeds this on large screens (dp). */
    public static final int MAX_BOARD_DP = 660;
    /** Minimum touch target (dp). */
    public static final int MIN_TOUCH_DP = 48;
}
