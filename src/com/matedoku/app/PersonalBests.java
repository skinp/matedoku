package com.matedoku.app;

import java.util.List;

/**
 * Personal bests (v1.17): fastest eligible solve per board
 * size (5..10) x grade (1 Easy .. 6 Extreme) x mode (Normal /
 * Zen, kept as two separate grids, never mixed). Pure Java so
 * the JVM harness tests the record rules directly.
 *
 * Semantics (Captain's decision, documented in Help):
 *  - Daily and Campaign solves share a grid within their mode.
 *  - Normal mode counts everything, including "Finish it"
 *    (autofinished) solves. An autofinished record is badged
 *    "autofinished" (neutrally; it can also be clean, v1.21);
 *    it is not excluded and not a separate table.
 *  - Zen solves set Zen records only. A board Zen touched at
 *    any point during the attempt counts as Zen (see
 *    AttemptTracker.zenUsed), so toggling Zen off before the
 *    last Mate cannot move a solve into the Normal grid.
 *  - Assisted solves count: hints spent, hearts lost, mistakes
 *    and restarts of the same board do not disqualify a solve.
 *    The entry is badged "clean" only when the solve was clean
 *    (no hearts/hints/mistakes; autofinish is clean-neutral)
 *    AND the board was never restarted; otherwise "assisted".
 *    Autofinished is shown alongside, never instead of clean.
 *  - Comparison is by whole seconds, matching every displayed
 *    time: a solve in the same whole second as the standing
 *    best ties it and the earlier record stands (date and
 *    badge included).
 *  - First eligible solve in a cell sets the record and is
 *    reported as FIRST, distinct from beating a previous best.
 *
 * Persistence is separate from the capped history log, so a
 * record survives its history row ageing out. On upgrade the
 * grids are backfilled from the history log. Migration limit:
 * history rows written before v1.17 carry no Zen flag, so
 * those solves backfill into the Normal grid even if they were
 * played in Zen; rows from v1.17 on carry the flag and
 * backfill into their true grid. Pre-stats legacy solves have
 * no size/grade/time and cannot be backfilled at all.
 */
public final class PersonalBests {

    public static final String PREF_KEY = "personalBests";

    public static final int OUTCOME_NONE = 0;       // slower / ineligible
    public static final int OUTCOME_FIRST = 1;      // first recorded solve
    public static final int OUTCOME_NEW_RECORD = 2; // beat previous best
    public static final int OUTCOME_TIED = 3;       // same whole second

    public static String modeName(boolean zen) {
        return zen ? "Zen" : "Normal";
    }

    /** One cell's standing record. */
    public static final class Entry {
        public final int size, grade;
        public final boolean zen;
        public final long timeMs, timestamp;
        public final boolean clean;        // false = assisted
        public final boolean autofinished;
        public final int hints, heartsLost, restarts;

        public Entry(int size, int grade, boolean zen, long timeMs,
                     long timestamp, boolean clean,
                     boolean autofinished, int hints,
                     int heartsLost, int restarts) {
            this.size = size; this.grade = grade; this.zen = zen;
            this.timeMs = timeMs; this.timestamp = timestamp;
            this.clean = clean;
            this.autofinished = autofinished;
            this.hints = hints; this.heartsLost = heartsLost;
            this.restarts = restarts;
        }

        public long seconds() { return timeMs / 1000; }
        public String badge() {
            return clean && autofinished ? "clean · autofinished"
                    : autofinished ? "autofinished"
                    : clean ? "clean" : "assisted";
        }
        /** Grid-cell badge (full word is in the content description). */
        public String shortBadge() {
            return clean && autofinished ? "clean·auto"
                    : autofinished ? "autofin." : badge();
        }
    }

    /**
     * Result of offering one finished solve to its mode's grid.
     * Carries the standing best it was judged against
     * (previous*, 0/null when the cell was empty) so the
     * completion card can show previous vs new, and is persisted
     * with the solved board so reopening the result replays the
     * same badge.
     */
    public static final class Outcome {
        public final int kind, size, grade;
        public final boolean zen, autofinished;
        public final long timeMs, timestamp;
        public final boolean clean;
        public final long previousTimeMs, previousTimestamp;
        public final boolean previousClean, previousAutofinished;

        public Outcome(int kind, int size, int grade, boolean zen,
                       boolean autofinished, long timeMs,
                       long timestamp, boolean clean,
                       long previousTimeMs, long previousTimestamp,
                       boolean previousClean,
                       boolean previousAutofinished) {
            this.kind = kind; this.size = size; this.grade = grade;
            this.zen = zen; this.autofinished = autofinished;
            this.timeMs = timeMs; this.timestamp = timestamp;
            this.clean = clean;
            this.previousTimeMs = previousTimeMs;
            this.previousTimestamp = previousTimestamp;
            this.previousClean = previousClean;
            this.previousAutofinished = previousAutofinished;
        }

        public boolean isRecord() {
            return kind == OUTCOME_FIRST || kind == OUTCOME_NEW_RECORD;
        }
        public String badge() {
            return clean && autofinished ? "clean · autofinished"
                    : autofinished ? "autofinished"
                    : clean ? "clean" : "assisted";
        }
        public String previousBadge() {
            return previousClean && previousAutofinished
                    ? "clean · autofinished"
                    : previousAutofinished ? "autofinished"
                    : previousClean ? "clean" : "assisted";
        }

        public String encode() {
            return kind + "," + size + "," + grade + ","
                    + (zen ? 1 : 0) + "," + (autofinished ? 1 : 0)
                    + "," + timeMs + "," + timestamp + ","
                    + (clean ? 1 : 0) + "," + previousTimeMs + ","
                    + previousTimestamp + ","
                    + (previousClean ? 1 : 0) + ","
                    + (previousAutofinished ? 1 : 0);
        }

        public static Outcome decode(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                String[] f = s.split(",");
                if (f.length != 12) return null;
                Outcome o = new Outcome(
                        Integer.parseInt(f[0]), Integer.parseInt(f[1]),
                        Integer.parseInt(f[2]), "1".equals(f[3]),
                        "1".equals(f[4]), Long.parseLong(f[5]),
                        Long.parseLong(f[6]), "1".equals(f[7]),
                        Long.parseLong(f[8]), Long.parseLong(f[9]),
                        "1".equals(f[10]), "1".equals(f[11]));
                if (o.kind < 0 || o.kind > OUTCOME_TIED
                        || !validCell(o.size, o.grade)) return null;
                return o;
            } catch (Exception e) {
                return null;
            }
        }
    }

    // [zen ? 1 : 0][size-5][grade-1]; null = no solve recorded yet.
    private final Entry[][][] grid = new Entry[2][6][6];

    public static boolean validCell(int size, int grade) {
        return size >= 5 && size <= 10 && grade >= 1 && grade <= 6;
    }

    /**
     * Eligible to set a record at all (before comparing times).
     * Autofinished solves are eligible in both grids.
     */
    public static boolean eligible(int result, int size, int grade,
                                   long timeMs) {
        return result == Stats.RESULT_SOLVED
                && validCell(size, grade) && timeMs > 0;
    }

    /**
     * Clean badge for a record: a clean solve of a board that
     * was never restarted. Autofinish is clean-neutral (v1.21).
     * A restarted board's final attempt may be spotless, but
     * the player has seen the board, so it reads assisted.
     */
    public static boolean recordClean(boolean cleanSolve,
                                      boolean autofinished,
                                      int restarts) {
        return cleanSolve && restarts == 0;
    }

    public Entry get(int size, int grade, boolean zen) {
        return validCell(size, grade)
                ? grid[zen ? 1 : 0][size - 5][grade - 1] : null;
    }

    public int count() { return count(false) + count(true); }

    public int count(boolean zen) {
        int n = 0;
        for (Entry[] row : grid[zen ? 1 : 0])
            for (Entry e : row) if (e != null) n++;
        return n;
    }

    /** Fastest entry in one mode's grid, or null when empty. */
    public Entry fastestOverall(boolean zen) {
        Entry best = null;
        for (Entry[] row : grid[zen ? 1 : 0]) for (Entry e : row) {
            if (e == null) continue;
            if (best == null || e.seconds() < best.seconds()
                    || (e.seconds() == best.seconds()
                            && e.timestamp < best.timestamp))
                best = e;
        }
        return best;
    }

    public void reset() {
        for (int m = 0; m < 2; m++)
            for (int i = 0; i < 6; i++)
                for (int j = 0; j < 6; j++) grid[m][i][j] = null;
    }

    /**
     * Offer a just-finished solve to its mode's grid. Updates
     * the cell when it sets or beats the record; a tie leaves
     * the earlier entry standing.
     */
    public Outcome applySolve(int size, int grade, boolean zen,
                              long timeMs, long timestamp,
                              boolean cleanSolve, int hints,
                              int heartsLost, int restarts,
                              boolean autofinished) {
        boolean clean = recordClean(cleanSolve, autofinished, restarts);
        Entry prev = get(size, grade, zen);
        long prevMs = prev == null ? 0 : prev.timeMs;
        long prevTs = prev == null ? 0 : prev.timestamp;
        boolean prevClean = prev != null && prev.clean;
        boolean prevAuto = prev != null && prev.autofinished;
        if (!eligible(Stats.RESULT_SOLVED, size, grade, timeMs)) {
            return new Outcome(OUTCOME_NONE, size, grade, zen,
                    autofinished, timeMs, timestamp, clean,
                    prevMs, prevTs, prevClean, prevAuto);
        }
        long secs = timeMs / 1000;
        if (prev == null || secs < prev.seconds()) {
            grid[zen ? 1 : 0][size - 5][grade - 1] = new Entry(
                    size, grade, zen, timeMs, timestamp, clean,
                    autofinished, hints, heartsLost, restarts);
            return new Outcome(prev == null ? OUTCOME_FIRST
                            : OUTCOME_NEW_RECORD,
                    size, grade, zen, autofinished, timeMs, timestamp,
                    clean, prevMs, prevTs, prevClean, prevAuto);
        }
        int kind = secs == prev.seconds() ? OUTCOME_TIED : OUTCOME_NONE;
        return new Outcome(kind, size, grade, zen, autofinished,
                timeMs, timestamp, clean,
                prevMs, prevTs, prevClean, prevAuto);
    }

    /**
     * Backfill / heal from history records, each into its own
     * mode's grid (pre-v1.17 rows have no Zen flag and land in
     * Normal — see the migration limit above). Unsolved and
     * out-of-range rows are skipped; autofinished rows count.
     * A strictly faster row replaces the cell; an equal-second
     * row replaces it only when it is the earlier solve, so the
     * standing record keeps the first date it was set. Returns
     * how many cells changed.
     */
    public int mergeHistory(List<Stats.Record> log) {
        int changed = 0;
        if (log == null) return 0;
        for (Stats.Record r : log) {
            if (!eligible(r.result, r.size, r.grade, r.timeMs))
                continue;
            Entry prev = get(r.size, r.grade, r.zen);
            long secs = r.timeMs / 1000;
            boolean take = prev == null || secs < prev.seconds()
                    || (secs == prev.seconds()
                            && r.timestamp < prev.timestamp);
            if (!take) continue;
            grid[r.zen ? 1 : 0][r.size - 5][r.grade - 1] = new Entry(
                    r.size, r.grade, r.zen, r.timeMs, r.timestamp,
                    recordClean(r.clean, r.autofinished, r.restarts),
                    r.autofinished, r.hintsSpent, r.heartsLost,
                    r.restarts);
            changed++;
        }
        return changed;
    }

    /** Grids built purely from history (the upgrade backfill). */
    public static PersonalBests fromHistory(List<Stats.Record> log) {
        PersonalBests pb = new PersonalBests();
        pb.mergeHistory(log);
        return pb;
    }

    // Wire format: "1" then one ";"-separated entry per filled
    // cell: size,grade,zen,timeMs,timestamp,clean,autofinished,
    // hints,hearts,restarts.
    public String encode() {
        StringBuilder sb = new StringBuilder("1");
        for (int m = 0; m < 2; m++)
            for (Entry[] row : grid[m]) for (Entry e : row) {
                if (e == null) continue;
                sb.append(';').append(e.size).append(',')
                  .append(e.grade).append(',')
                  .append(e.zen ? 1 : 0).append(',')
                  .append(e.timeMs).append(',')
                  .append(e.timestamp).append(',')
                  .append(e.clean ? 1 : 0).append(',')
                  .append(e.autofinished ? 1 : 0).append(',')
                  .append(e.hints).append(',')
                  .append(e.heartsLost).append(',')
                  .append(e.restarts);
            }
        return sb.toString();
    }

    /** Corrupt input decodes to empty grids (caller backfills
     *  from history), never a half-populated mix. */
    public static PersonalBests decode(String s) {
        PersonalBests pb = new PersonalBests();
        if (s == null || s.isEmpty()) return pb;
        try {
            String[] parts = s.split(";", -1);
            if (!"1".equals(parts[0])) return new PersonalBests();
            for (int i = 1; i < parts.length; i++) {
                if (parts[i].isEmpty()) continue;
                String[] f = parts[i].split(",");
                if (f.length != 10) return new PersonalBests();
                boolean auto = "1".equals(f[6]);
                int hints = Integer.parseInt(f[7]);
                int hearts = Integer.parseInt(f[8]);
                int restarts = Integer.parseInt(f[9]);
                // Pre-v1.21 entries stored clean=0 whenever
                // autofinished; heal from hints/hearts/restarts.
                boolean clean = "1".equals(f[5])
                        || (auto && hints == 0 && hearts == 0
                                && restarts == 0);
                Entry e = new Entry(Integer.parseInt(f[0]),
                        Integer.parseInt(f[1]), "1".equals(f[2]),
                        Long.parseLong(f[3]), Long.parseLong(f[4]),
                        clean, auto, hints, hearts, restarts);
                if (!validCell(e.size, e.grade) || e.timeMs <= 0)
                    return new PersonalBests();
                pb.grid[e.zen ? 1 : 0][e.size - 5][e.grade - 1] = e;
            }
            return pb;
        } catch (Exception e) {
            return new PersonalBests();
        }
    }
}
