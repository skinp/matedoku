package com.matedoku.app;

/**
 * Deterministic Campaign ladder (v1.32): 200 levels in six
 * size chapters, 5x5 to 10x10, with the target grade rising
 * within and across chapters to an Extreme finale at level 200.
 * Chapter shapes live in GameConfig; every level's board is a
 * pure function of its level number, so retries and relaunches
 * always deal the identical grid.
 */
public final class Campaign {
    public static final int TOTAL_LEVELS =
            GameConfig.CAMPAIGN_TOTAL_LEVELS;

    private Campaign() { }

    public static int clampLevel(int level) {
        return Math.max(1, Math.min(TOTAL_LEVELS, level));
    }

    /** Chapter index 0..5 (board size 5+index) for a level. */
    public static int chapterFor(int level) {
        int remaining = clampLevel(level);
        for (int i = 0; i < GameConfig.CAMPAIGN_CHAPTER_LEVELS.length; i++) {
            if (remaining <= GameConfig.CAMPAIGN_CHAPTER_LEVELS[i]) return i;
            remaining -= GameConfig.CAMPAIGN_CHAPTER_LEVELS[i];
        }
        return GameConfig.CAMPAIGN_CHAPTER_LEVELS.length - 1;
    }

    /** First level number of a chapter. */
    public static int chapterStart(int chapter) {
        int start = 1;
        for (int i = 0; i < chapter; i++) {
            start += GameConfig.CAMPAIGN_CHAPTER_LEVELS[i];
        }
        return start;
    }

    public static int sizeFor(int level) {
        return GameConfig.MIN_SIZE + chapterFor(level);
    }

    /**
     * Target grade preference (Easy=1 .. Extreme=6), linearly
     * interpolated across the level's chapter from its start
     * grade to its end grade. Level 200 targets Extreme.
     */
    public static int gradePrefFor(int level) {
        level = clampLevel(level);
        int chapter = chapterFor(level);
        int count = GameConfig.CAMPAIGN_CHAPTER_LEVELS[chapter];
        int within = level - chapterStart(chapter); // 0-based
        int from = GameConfig.CAMPAIGN_GRADE_START[chapter];
        int to = GameConfig.CAMPAIGN_GRADE_END[chapter];
        if (count <= 1) return to;
        return from + Math.round((to - from) * (float) within / (count - 1));
    }

    /**
     * The level's deterministic board. Campaign seeds live in
     * their own epoch-2 domain ("CAMPAIG2" tag) so ladder boards
     * never alias Endless stream boards or Daily boards.
     */
    public static Puzzle boardFor(int level) {
        level = clampLevel(level);
        long seed = EndlessRng.splitmix64(
                GameConfig.CAMPAIGN_SEED_TAG // "CAMPAIG2"
                        ^ (level * 0x9E3779B97F4A7C15L));
        return Puzzle.forSeed(sizeFor(level), gradePrefFor(level), seed);
    }

    public static int starsFor(boolean clean, int hints, int heartsLost) {
        return clean ? 3
                : (hints == 0 && heartsLost == 0) ? 3
                : (hints <= 1 && heartsLost == 0) ? 2 : 1;
    }

    public static String starsLabel(int n) {
        return n >= 3 ? "\u2605\u2605\u2605"
                : n == 2 ? "\u2605\u2605\u2606"
                : n == 1 ? "\u2605\u2606\u2606" : "\u2606\u2606\u2606";
    }

    /** Total stars earned across the ladder (max 3 per level). */
    public static int totalStars(int[] stars) {
        int total = 0;
        if (stars != null) {
            for (int i = 1; i < stars.length && i <= TOTAL_LEVELS; i++) {
                total += Math.max(0, Math.min(3, stars[i]));
            }
        }
        return total;
    }

    /**
     * Stars persist as one digit per level. Shorter strings
     * from the 120-level ladder (v1.31) decode with the new
     * levels at zero stars; progress carries over untouched.
     */
    public static int[] decodeStars(String s) {
        int[] a = new int[TOTAL_LEVELS + 1];
        if (s != null) {
            for (int i = 0; i < Math.min(s.length(), TOTAL_LEVELS); i++) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '3') a[i + 1] = c - '0';
            }
        }
        return a;
    }

    public static int[] decodeInts(String s) {
        int[] a = new int[TOTAL_LEVELS + 1];
        if (s != null && !s.isEmpty()) {
            String[] f = s.split(",");
            for (int i = 0; i < Math.min(f.length, TOTAL_LEVELS); i++) {
                try { a[i + 1] = Math.max(0, Integer.parseInt(f[i])); }
                catch (Exception e) { a[i + 1] = 0; }
            }
        }
        return a;
    }

    public static String encodeInts(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= TOTAL_LEVELS; i++) {
            if (i > 1) sb.append(',');
            sb.append(a != null && i < a.length ? Math.max(0, a[i]) : 0);
        }
        return sb.toString();
    }

    /** Replay only improves: returns new best time (0 = none). */
    public static int improveBestMs(int previousMs, long candidateMs) {
        int c = (int) Math.max(0, Math.min(Integer.MAX_VALUE, candidateMs));
        return previousMs <= 0 ? c : Math.min(previousMs, c);
    }

    public static String encodeStars(int[] a) {
        StringBuilder sb = new StringBuilder(TOTAL_LEVELS);
        for (int i = 1; i <= TOTAL_LEVELS; i++) {
            int v = (a != null && i < a.length) ? a[i] : 0;
            sb.append((char) ('0' + Math.max(0, Math.min(3, v))));
        }
        return sb.toString();
    }
}
