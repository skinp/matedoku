package com.matedoku.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Full stats tracking for Matedoku. Pure Java (no Android deps) so the
 * JVM harness can test the aggregation math directly.
 *
 * Every finished attempt is a Record. Records are kept in a capped log
 * (last {@link #LOG_CAP}); Aggregates are maintained separately and
 * persisted alongside, so capping the log never loses totals.
 *
 * Definitions:
 *  - clean solve: solved with no hearts lost, no hints, no mistakes
 *    (mistakes only differ from hearts lost in Zen mode).
 *    Autofinish (v1.15 "Finish it") does not affect clean
 *    (v1.21 owner decision): it only places forced Mates.
 *  - streaks per mode independent: Daily consecutive days,
 *    Campaign/Endless any solve +1, abandon/restart after
 *    first Mate breaks that mode only.
 *  - solve rate: solved / all recorded attempts in the bucket.
 *  - time-vs-par: mean of timeMs/parMs over solved attempts.
 */
public class Stats {

    public static final int LOG_CAP = GameConfig.STATS_LOG_CAP;

    /**
     * SharedPreferences keys wiped by Reset stats. Deliberately excludes
     * settings/preferences (zen, diffPref, timerMode, draftEnabled),
     * campaign progress, the current boards, drafts, and
     * per-board timer state. "completed" is included because it is the
     * legacy solved total that feeds stats; level itself is kept.
     */
    public static final String[] RESET_PREF_KEYS = {
            "statsAgg", "statsLog", "completed", PersonalBests.PREF_KEY,
            "dailyStreak", "dailyBestStreak", "lastDailyDone",
            ModeStreaks.CAMPAIGN, ModeStreaks.CAMPAIGN_BEST,
            ModeStreaks.ENDLESS, ModeStreaks.ENDLESS_BEST
    };

    public static final int RESULT_SOLVED = 0;
    public static final int RESULT_RESTARTED = 1;
    public static final int RESULT_ABANDONED = 2;

    public static String resultName(int r) {
        return r == RESULT_SOLVED ? "solved"
                : r == RESULT_RESTARTED ? "restarted" : "abandoned";
    }

    /** History-row label with icon (abandoned reads clearly). */
    public static String resultLabel(int r) {
        return r == RESULT_SOLVED ? "✓ Solved"
                : r == RESULT_RESTARTED ? "↻ Restarted" : "🏳 Abandoned";
    }

    /** History-row label for a record, marking autofinished solves. */
    public static String resultLabel(Record r) {
        return resultLabel(r.result)
                + (r.result == RESULT_SOLVED && r.autofinished
                        ? " · autofinished" : "")
                + (r.replay ? " · replay" : "");
    }

    public static class Record {
        public long timestamp;
        public String mode;       // "daily" / "campaign" (legacy "endless" rows filtered)
        public int level;
        public int size;          // board n
        public int grade;         // 1 Easy .. 5 Master
        public int result;        // RESULT_*
        public long timeMs;
        public long parMs;
        public int heartsLost;
        public int hintsSpent;
        public int draftsUsed;
        public int strikes;       // wrong placements + timeout strikes
        public int restarts;      // prior restarts of this same board
        public boolean clean;
        public boolean autofinished; // v1.15 Finish it; clean-neutral
        public boolean replay; // v1.44: Campaign replay of completed level
        public boolean zen; // v1.17: Zen touched this attempt;
                            // pre-v1.17 rows have no flag (Normal)

        public Record() { }

        public Record(long ts, String mode, int level, int size, int grade,
                      int result, long timeMs, long parMs, int heartsLost,
                      int hintsSpent, int draftsUsed, int strikes,
                      int restarts, boolean clean) {
            this(ts, mode, level, size, grade, result, timeMs, parMs,
                    heartsLost, hintsSpent, draftsUsed, strikes,
                    restarts, clean, false, false);
        }

        public Record(long ts, String mode, int level, int size, int grade,
                      int result, long timeMs, long parMs, int heartsLost,
                      int hintsSpent, int draftsUsed, int strikes,
                      int restarts, boolean clean, boolean autofinished) {
            this(ts, mode, level, size, grade, result, timeMs, parMs,
                    heartsLost, hintsSpent, draftsUsed, strikes,
                    restarts, clean, autofinished, false);
        }

        public Record(long ts, String mode, int level, int size, int grade,
                      int result, long timeMs, long parMs, int heartsLost,
                      int hintsSpent, int draftsUsed, int strikes,
                      int restarts, boolean clean, boolean autofinished,
                      boolean zen) {
            this.timestamp = ts; this.mode = mode; this.level = level;
            this.size = size; this.grade = grade; this.result = result;
            this.timeMs = timeMs; this.parMs = parMs;
            this.heartsLost = heartsLost; this.hintsSpent = hintsSpent;
            this.draftsUsed = draftsUsed; this.strikes = strikes;
            this.restarts = restarts;
            this.autofinished = autofinished;
            this.zen = zen;
            this.clean = clean;
        }

        String encode() {
            return timestamp + "," + mode + "," + level + "," + size + ","
                    + grade + "," + result + "," + timeMs + "," + parMs + ","
                    + heartsLost + "," + hintsSpent + "," + draftsUsed + ","
                    + strikes + "," + restarts + "," + (clean ? 1 : 0)
                    + "," + (autofinished ? 1 : 0)
                    + "," + (zen ? 1 : 0)
                    + "," + (replay ? 1 : 0);
        }

        static Record decode(String line) {
            try {
                String[] f = line.split(",");
                // 14 fields pre-v1.15 (autofinished defaults false),
                // 15 from v1.15, 16 from v1.17 (zen defaults
                // false = Normal for older rows).
                if (f.length < 14 || f.length > 17) return null;
                Record r = new Record();
                r.timestamp = Long.parseLong(f[0]);
                r.mode = f[1];
                r.level = Integer.parseInt(f[2]);
                r.size = Integer.parseInt(f[3]);
                r.grade = Integer.parseInt(f[4]);
                r.result = Integer.parseInt(f[5]);
                r.timeMs = Long.parseLong(f[6]);
                r.parMs = Long.parseLong(f[7]);
                r.heartsLost = Integer.parseInt(f[8]);
                r.hintsSpent = Integer.parseInt(f[9]);
                r.draftsUsed = Integer.parseInt(f[10]);
                r.strikes = Integer.parseInt(f[11]);
                r.restarts = Integer.parseInt(f[12]);
                r.autofinished = f.length >= 15 && "1".equals(f[14]);
                r.zen = f.length >= 16 && "1".equals(f[15]);
                r.replay = f.length == 17 && "1".equals(f[16]);
                // Pre-v1.21 rows stored clean=0 for every
                // autofinished solve; re-derive clean for those
                // from hearts/hints/strikes so history heals.
                r.clean = "1".equals(f[13])
                        || (r.autofinished && r.result == RESULT_SOLVED
                                && r.heartsLost == 0
                                && r.hintsSpent == 0
                                && r.strikes == 0);
                return r;
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** Per-bucket counters (one per grade, one per size, one overall). */
    public static class Bucket {
        public int attempts, solved, clean, restarted, abandoned;
        public int autofinished; // solved via Finish it (subset of solved)
        public int heartsLost, hints, drafts, strikes;
        public long totalTimeMs;        // solved attempts
        public double timeParRatioSum;  // solved attempts with par > 0
        public int timeParCount;

        void reset() {
            attempts = solved = clean = restarted = abandoned = 0;
            autofinished = 0;
            heartsLost = hints = drafts = strikes = 0;
            totalTimeMs = 0;
            timeParRatioSum = 0;
            timeParCount = 0;
        }

        void add(Record r) {
            attempts++;
            heartsLost += r.heartsLost;
            hints += r.hintsSpent;
            drafts += r.draftsUsed;
            strikes += r.strikes;
            if (r.result == RESULT_SOLVED) {
                solved++;
                if (r.autofinished) autofinished++;
                if (r.clean) clean++;
                totalTimeMs += r.timeMs;
                if (r.parMs > 0) {
                    timeParRatioSum += (double) r.timeMs / r.parMs;
                    timeParCount++;
                }
            } else if (r.result == RESULT_RESTARTED) restarted++;
            else abandoned++;
        }

        public double solveRate() {
            return attempts == 0 ? 0 : (double) solved / attempts;
        }
        public double cleanRate() {
            return solved == 0 ? 0 : (double) clean / solved;
        }
        /** Mean time/par over solves; 1.0 = exactly par, <1 = under par. */
        public double avgTimeVsPar() {
            return timeParCount == 0 ? 0 : timeParRatioSum / timeParCount;
        }
        public long avgSolveMs() {
            return solved == 0 ? 0 : totalTimeMs / solved;
        }

        String encode() {
            return attempts + "," + solved + "," + clean + "," + restarted
                    + "," + abandoned + "," + heartsLost + "," + hints + ","
                    + drafts + "," + strikes + "," + totalTimeMs + ","
                    + timeParRatioSum + "," + timeParCount
                    + "," + autofinished;
        }

        static Bucket decode(String s) {
            Bucket b = new Bucket();
            try {
                String[] f = s.split(",");
                if (f.length < 12) return b; // corrupt: empty, not partial
                b.attempts = Integer.parseInt(f[0]);
                b.solved = Integer.parseInt(f[1]);
                b.clean = Integer.parseInt(f[2]);
                b.restarted = Integer.parseInt(f[3]);
                b.abandoned = Integer.parseInt(f[4]);
                b.heartsLost = Integer.parseInt(f[5]);
                b.hints = Integer.parseInt(f[6]);
                b.drafts = Integer.parseInt(f[7]);
                b.strikes = Integer.parseInt(f[8]);
                b.totalTimeMs = Long.parseLong(f[9]);
                b.timeParRatioSum = Double.parseDouble(f[10]);
                b.timeParCount = Integer.parseInt(f[11]);
                // 13th field from v1.15; older buckets default 0.
                if (f.length > 12) b.autofinished = Integer.parseInt(f[12]);
            } catch (Exception ignored) {
                return new Bucket(); // corrupt: empty, not partial
            }
            return b;
        }
    }

    public static class Aggregates {
        public final Bucket overall = new Bucket();
        public final Bucket[] byGrade = new Bucket[7]; // index 1..6
        public final Bucket[] bySize = new Bucket[6];  // index size-5
        public int legacySolved;          // pre-v1.4 solves (grade unknown)
        public long firstMasterClear;     // timestamp, 0 = not yet
        public long firstCleanMaster;
        public long firstCleanSolve;

        public Aggregates() {
            for (int i = 0; i < byGrade.length; i++) byGrade[i] = new Bucket();
            for (int i = 0; i < bySize.length; i++) bySize[i] = new Bucket();
        }

        /** Clear every aggregate, milestone, and legacy total. */
        public void reset() {
            overall.reset();
            for (Bucket b : byGrade) b.reset();
            for (Bucket b : bySize) b.reset();
            legacySolved = 0;
            firstMasterClear = firstCleanMaster = firstCleanSolve = 0;
        }

        public void add(Record r) {
            overall.add(r);
            if (r.grade >= 1 && r.grade <= 6) byGrade[r.grade].add(r);
            if (r.size >= 5 && r.size <= 10) bySize[r.size - 5].add(r);
            if (r.result == RESULT_SOLVED) {
                if (r.clean && firstCleanSolve == 0) firstCleanSolve = r.timestamp;
                if (r.grade == 5) {
                    if (firstMasterClear == 0) firstMasterClear = r.timestamp;
                    if (r.clean && firstCleanMaster == 0)
                        firstCleanMaster = r.timestamp;
                }
            }
        }

        public int totalSolved() { return overall.solved + legacySolved; }

        /**
         * Simple recommendation: if the highest grade with >=5 solves is
         * being cleaned >=60% of the time, suggest stepping up; if the
         * most-played grade's solve rate is under 40%, suggest easing off.
         * Returns null when there is nothing sensible to say yet.
         */
        public String recommendation() {
            for (int g = 6; g >= 1; g--) {
                Bucket b = byGrade[g];
                if (b.solved >= 5 && b.cleanRate() >= 0.6) {
                    if (g == 6) return "You're cleaning Extreme boards — "
                            + "nothing above you, Captain. 🏆";
                    return "You're cleaning " + Puzzle.gradeName(g)
                            + " boards (" + Math.round(b.cleanRate() * 100)
                            + "% clean). Try preferring "
                            + Puzzle.gradeName(g + 1) + ".";
                }
            }
            int most = 0;
            for (int g = 1; g <= 6; g++)
                if (byGrade[g].attempts > byGrade[most].attempts) most = g;
            if (most >= 2 && byGrade[most].attempts >= 8
                    && byGrade[most].solveRate() < 0.4) {
                return Puzzle.gradeName(most) + " is biting ("
                        + Math.round(byGrade[most].solveRate() * 100)
                        + "% solve rate). A spell at "
                        + Puzzle.gradeName(most - 1) + " or Zen mode "
                        + "might rebuild confidence.";
            }
            return null;
        }

        public String encode() {
            StringBuilder sb = new StringBuilder();
            // Fields 0-1 were the retired endless solve streak;
            // kept as 0 placeholders so old saves still decode.
            sb.append(0).append(';').append(0).append(';')
              .append(legacySolved).append(';').append(firstMasterClear)
              .append(';').append(firstCleanMaster).append(';')
              .append(firstCleanSolve).append(';').append(overall.encode());
            for (int g = 1; g <= 6; g++) sb.append(';').append(byGrade[g].encode());
            for (int i = 0; i < 6; i++) sb.append(';').append(bySize[i].encode());
            return sb.toString();
        }

        public static Aggregates decode(String s) {
            Aggregates a = new Aggregates();
            if (s == null || s.isEmpty()) return a;
            try {
                String[] f = s.split(";");
                // 6 header + overall + grade + size buckets.
                // v1.24: 6 grades + 6 sizes (19 fields); legacy
                // 5+5 (17 fields) still decodes, new buckets empty.
                if (f.length < 17) return a;
                // f[0]/f[1]: retired endless streak, ignored.
                a.legacySolved = Integer.parseInt(f[2]);
                a.firstMasterClear = Long.parseLong(f[3]);
                a.firstCleanMaster = Long.parseLong(f[4]);
                a.firstCleanSolve = Long.parseLong(f[5]);
                copyInto(Bucket.decode(f[6]), a.overall);
                if (f.length >= 19) {
                    for (int g = 1; g <= 6; g++) copyInto(Bucket.decode(f[6 + g]), a.byGrade[g]);
                    for (int i = 0; i < 6; i++) copyInto(Bucket.decode(f[13 + i]), a.bySize[i]);
                } else {
                    for (int g = 1; g <= 5; g++) copyInto(Bucket.decode(f[6 + g]), a.byGrade[g]);
                    for (int i = 0; i < 5; i++) copyInto(Bucket.decode(f[12 + i]), a.bySize[i]);
                }
            } catch (Exception ignored) {
                return new Aggregates();
            }
            return a;
        }

        private static void copyInto(Bucket src, Bucket dst) {
            dst.attempts = src.attempts; dst.solved = src.solved;
            dst.clean = src.clean; dst.restarted = src.restarted;
            dst.abandoned = src.abandoned; dst.heartsLost = src.heartsLost;
            dst.hints = src.hints; dst.drafts = src.drafts;
            dst.strikes = src.strikes; dst.autofinished = src.autofinished;
            dst.totalTimeMs = src.totalTimeMs;
            dst.timeParRatioSum = src.timeParRatioSum;
            dst.timeParCount = src.timeParCount;
        }
    }

    /** Append a record to the encoded log, capping at LOG_CAP entries. */
    public static String appendToLog(String log, Record r) {
        List<String> lines = new ArrayList<>();
        if (log != null && !log.isEmpty()) {
            for (String line : log.split("\n")) if (!line.isEmpty()) lines.add(line);
        }
        lines.add(r.encode());
        while (lines.size() > LOG_CAP) lines.remove(0);
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    /** Parse the encoded log, oldest first. Corrupt lines are skipped. */
    public static List<Record> parseLog(String log) {
        List<Record> out = new ArrayList<>();
        if (log == null || log.isEmpty()) return out;
        for (String line : log.split("\n")) {
            Record r = Record.decode(line.trim());
            if (r != null) out.add(r);
        }
        return out;
    }
}
