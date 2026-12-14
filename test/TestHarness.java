import com.matedoku.app.ModeStreaks;
import com.matedoku.app.ZenPolicy;
import com.matedoku.app.Puzzle;
import com.matedoku.app.Stats;
import com.matedoku.app.GameTimer;
import com.matedoku.app.UiSpec;
import com.matedoku.app.Eliminations;
import com.matedoku.app.HintPolicy;
import com.matedoku.app.UndoStack;
import com.matedoku.app.AttemptTracker;
import com.matedoku.app.GameState;
import com.matedoku.app.EndlessRng;
import com.matedoku.app.Campaign;
import com.matedoku.app.DragStroke;
import com.matedoku.app.DraftLimit;
import com.matedoku.app.ScreenAwake;
import com.matedoku.app.AutoFinish;
import com.matedoku.app.HintLadder;
import com.matedoku.app.Technique;
import com.matedoku.app.PersonalBests;
import com.matedoku.app.OverlayPolicy;
import com.matedoku.app.GameConfig;
import com.matedoku.app.AppVersion;
import java.util.Arrays;
import java.util.Random;

public class TestHarness {
    public static void main(String[] args) {
        int failures = 0;
        for (int n = 5; n <= 9; n++) {
            int trials = (n == 9) ? 300 : 200;
            long[] times = new long[trials];
            for (int i = 0; i < trials; i++) {
                Random rng = new Random(1234567L + n * 100000L + i);
                long t0 = System.nanoTime();
                Puzzle p = Puzzle.generate(n, rng);
                times[i] = System.nanoTime() - t0;
                // exactly one solution, and it is the intended one
                int[] found = new int[n];
                int count = Puzzle.countSolutions(n, p.region, 2, found);
                if (count != 1) { System.out.println("FAIL n=" + n + " seed=" + i + " count=" + count); failures++; }
                if (!Arrays.equals(found, p.solutionCol)) { System.out.println("FAIL n=" + n + " seed=" + i + " solution mismatch"); failures++; }
                if (!p.solutionValid()) { System.out.println("FAIL n=" + n + " seed=" + i + " invalid solution"); failures++; }
                // every region non-empty, all cells assigned
                boolean[] seen = new boolean[n];
                for (int r = 0; r < n; r++) for (int c = 0; c < n; c++) {
                    if (p.region[r][c] < 0 || p.region[r][c] >= n) { System.out.println("FAIL unassigned cell"); failures++; }
                    else seen[p.region[r][c]] = true;
                }
                for (boolean s : seen) if (!s) { System.out.println("FAIL empty region n=" + n); failures++; }
                // every region is one contiguous edge-connected group
                for (int g = 0; g < n; g++) {
                    int total = 0, sr = -1, sc = -1;
                    for (int r = 0; r < n; r++) for (int c = 0; c < n; c++)
                        if (p.region[r][c] == g) { total++; sr = r; sc = c; }
                    boolean[][] vis = new boolean[n][n];
                    java.util.ArrayDeque<int[]> stack = new java.util.ArrayDeque<>();
                    stack.push(new int[]{sr, sc}); vis[sr][sc] = true;
                    int reached = 0;
                    while (!stack.isEmpty()) {
                        int[] cur = stack.pop(); reached++;
                        int[][] nb = {{cur[0]-1,cur[1]},{cur[0]+1,cur[1]},{cur[0],cur[1]-1},{cur[0],cur[1]+1}};
                        for (int[] q : nb)
                            if (q[0] >= 0 && q[0] < n && q[1] >= 0 && q[1] < n
                                    && !vis[q[0]][q[1]] && p.region[q[0]][q[1]] == g) {
                                vis[q[0]][q[1]] = true; stack.push(q);
                            }
                    }
                    if (reached != total) {
                        System.out.println("FAIL region not contiguous n=" + n + " g=" + g);
                        failures++;
                    }
                }
            }
            Arrays.sort(times);
            System.out.printf("n=%d trials=%d gen ms: median=%.2f p95=%.2f max=%.2f%n",
                    n, trials, times[trials/2]/1e6, times[(int)(trials*0.95)]/1e6, times[trials-1]/1e6);
        }
        // level determinism + progression
        for (int level : new int[]{1, 20, 21, 40, 41, 60, 61, 80, 81, 500}) {
            Puzzle a = Puzzle.forLevel(level), b = Puzzle.forLevel(level);
            if (!Arrays.deepEquals(a.region, b.region) || !Arrays.equals(a.solutionCol, b.solutionCol)) {
                System.out.println("FAIL determinism level " + level); failures++;
            }
            System.out.println("level " + level + " -> " + a.n + "x" + a.n);
        }
        // five-grade distribution + recalibrated technique invariants:
        // Easy = tier 1 only; Medium = tier 2 max; Hard = tier 3 subsets
        // ONLY (no arc, zero hypotheticals); Expert = tier 4 arc required,
        // no deep contradiction; Master = deep contradiction (stall).
        for (int n = 5; n <= 9; n++) {
            int trials = 120;
            int[] g = new int[7];
            for (int i = 0; i < trials; i++) {
                Puzzle p = Puzzle.generate(n, new Random(777000L + n * 10000L + i));
                int gr = p.grade();
                g[gr]++;
                if (gr < Puzzle.GRADE_MASTER && p.gradeGuesses != 0) {
                    System.out.println("FAIL contradiction below Master n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_MASTER && p.gradeGuesses != 1) {
                    System.out.println("FAIL Master guesses!=1 n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_EXTREME && p.gradeGuesses < 2) {
                    System.out.println("FAIL Extreme guesses<2 n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_EASY && p.gradeMaxTier != 1) {
                    System.out.println("FAIL Easy used tier>1 n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_MEDIUM && p.gradeMaxTier != 2) {
                    System.out.println("FAIL Medium maxTier!=2 n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_HARD && (p.gradeMaxTier != 3
                        || p.gradeTier4Elims != 0 || p.gradeGuesses != 0)) {
                    System.out.println("FAIL Hard used arc/hypothetical n=" + n); failures++;
                }
                if (gr == Puzzle.GRADE_EXPERT && (p.gradeMaxTier != 4
                        || p.gradeTier4Elims == 0 || p.gradeGuesses != 0)) {
                    System.out.println("FAIL Expert not arc-only n=" + n); failures++;
                }
                if (gr <= Puzzle.GRADE_HARD && p.gradeTier4Elims != 0) {
                    System.out.println("FAIL arc below Expert n=" + n); failures++;
                }
            }
            System.out.printf("grade dist n=%d: Easy=%d Medium=%d Hard=%d Expert=%d Master=%d Extreme=%d (of %d)%n",
                    n, g[1], g[2], g[3], g[4], g[5], g[6], trials);
            // Easy/Medium naturally rare; Expert and Master must occur at
            // every size (Hard subsets-only may be rare at some sizes).
            if (g[4] == 0 || g[5] + g[6] == 0) {
                System.out.println("FAIL common grade missing at n=" + n); failures++;
            }
        }
        // difficulty targeting: accuracy + timing, incl. worst case Hard 9x9
        // (level 81+ is 9x9; level 41 is 7x7; level 1 is 5x5)
        int[][] targetCases = {{1, 1}, {1, 5}, {41, 2}, {41, 4}, {41, 5},
                {81, 3}, {81, 4}, {81, 5}, {90, 5}, {101, 6}};
        for (int[] tc : targetCases) {
            int level = tc[0], pref = tc[1], reps = 5, hits = 0;
            long[] times = new long[reps];
            for (int i = 0; i < reps; i++) {
                long t0 = System.nanoTime();
                Puzzle p = Puzzle.forLevel(level + i * 1000, pref);
                times[i] = System.nanoTime() - t0;
                if (p.grade() == pref) hits++;
                if (Puzzle.countSolutions(p.n, p.region, 2, null) != 1) {
                    System.out.println("FAIL targeted board not unique"); failures++;
                }
            }
            Arrays.sort(times);
            System.out.printf("target level=%d pref=%s hits=%d/%d gen+grade ms: median=%.0f max=%.0f%n",
                    level, Puzzle.gradeName(pref), hits, reps,
                    times[reps / 2] / 1e6, times[reps - 1] / 1e6);
        }
        // determinism per (level, preference); Any == legacy forLevel
        for (int pref = 0; pref <= 6; pref++) {
            Puzzle a = Puzzle.forLevel(41, pref), b = Puzzle.forLevel(41, pref);
            if (!Arrays.deepEquals(a.region, b.region)) {
                System.out.println("FAIL pref determinism pref=" + pref); failures++;
            }
        }
        if (!Arrays.deepEquals(Puzzle.forLevel(41, 0).region, Puzzle.forLevel(41).region)) {
            System.out.println("FAIL Any != legacy board"); failures++;
        }
        // par table sanity: monotone in size and grade, endpoints as specified
        if (Puzzle.parSeconds(5, 1) != 90 || Puzzle.parSeconds(9, 5) != 825
                || Puzzle.parSeconds(7, 2) != 225 || Puzzle.parSeconds(9, 3) != 480) {
            System.out.println("FAIL par endpoints"); failures++;
        }
        for (int n = 5; n <= 10; n++)
            for (int g = 1; g < 6; g++)
                if (Puzzle.parSeconds(n, g) >= Puzzle.parSeconds(n, g + 1)) {
                    System.out.println("FAIL par not monotone in grade"); failures++;
                }
        for (int g = 1; g <= 6; g++)
            for (int n = 5; n < 10; n++)
                if (Puzzle.parSeconds(n, g) >= Puzzle.parSeconds(n + 1, g)) {
                    System.out.println("FAIL par not monotone in size"); failures++;
                }

        // ---- stats aggregation: synthetic records ----
        {
            Stats.Aggregates agg = new Stats.Aggregates();
            agg.legacySolved = 7;
            long t = 1_700_000_000_000L;
            // Master clean solve at half par, then Master solve w/ hint at par,
            // a restarted attempt, an Easy clean solve,
            // an abandoned board, then two Hard solves.
            agg.add(new Stats.Record(t, "endless", 81, 9, 5, Stats.RESULT_SOLVED,
                    300_000, 600_000, 0, 0, 4, 0, 0, true));
            agg.add(new Stats.Record(t + 1, "endless", 82, 9, 5, Stats.RESULT_SOLVED,
                    600_000, 600_000, 1, 1, 2, 1, 0, false));
            agg.add(new Stats.Record(t + 2, "endless", 83, 9, 5, Stats.RESULT_RESTARTED,
                    120_000, 600_000, 3, 0, 0, 3, 0, false));
            agg.add(new Stats.Record(t + 3, "endless", 3, 5, 1, Stats.RESULT_SOLVED,
                    45_000, 90_000, 0, 0, 0, 0, 0, true));
            agg.add(new Stats.Record(t + 4, "endless", 84, 9, 4, Stats.RESULT_ABANDONED,
                    60_000, 540_000, 0, 0, 1, 0, 0, false));
            agg.add(new Stats.Record(t + 5, "endless", 50, 7, 3, Stats.RESULT_SOLVED,
                    450_000, 300_000, 2, 0, 0, 2, 1, false));
            agg.add(new Stats.Record(t + 6, "endless", 51, 7, 3, Stats.RESULT_SOLVED,
                    150_000, 300_000, 0, 0, 0, 0, 0, true));

            if (agg.totalSolved() != 5 + 7) { System.out.println("FAIL totalSolved"); failures++; }
            if (agg.overall.attempts != 7 || agg.overall.solved != 5
                    || agg.overall.clean != 3 || agg.overall.restarted != 1
                    || agg.overall.abandoned != 1) {
                System.out.println("FAIL overall bucket"); failures++;
            }
            Stats.Bucket master = agg.byGrade[5];
            if (master.solved != 2 || master.clean != 1
                    || Math.abs(master.cleanRate() - 0.5) > 1e-9
                    || Math.abs(master.solveRate() - 2.0 / 3) > 1e-9
                    || Math.abs(master.avgTimeVsPar() - 0.75) > 1e-9) {
                System.out.println("FAIL master bucket cleanRate=" + master.cleanRate()
                        + " solveRate=" + master.solveRate()
                        + " vsPar=" + master.avgTimeVsPar()); failures++;
            }
            Stats.Bucket hard = agg.byGrade[3];
            if (Math.abs(hard.avgTimeVsPar() - 1.0) > 1e-9
                    || hard.avgSolveMs() != 300_000) {
                System.out.println("FAIL hard vsPar/avg"); failures++;
            }
            if (agg.bySize[9 - 5].attempts != 4 || agg.bySize[5 - 5].solved != 1
                    || agg.bySize[7 - 5].solved != 2) {
                System.out.println("FAIL bySize buckets"); failures++;
            }
            if (agg.firstMasterClear != t || agg.firstCleanMaster != t
                    || agg.firstCleanSolve != t) {
                System.out.println("FAIL milestones"); failures++;
            }
            // encode/decode round-trip preserves everything
            Stats.Aggregates back = Stats.Aggregates.decode(agg.encode());
            if (back.overall.attempts != 7 || back.byGrade[5].solved != 2
                    || back.legacySolved != 7
                    || back.firstCleanMaster != t
                    || Math.abs(back.byGrade[5].avgTimeVsPar() - 0.75) > 1e-9) {
                System.out.println("FAIL aggregates round-trip"); failures++;
            }
            // recommendation: 5 clean-ish Master solves -> top-of-ladder note
            Stats.Aggregates rec = new Stats.Aggregates();
            for (int i = 0; i < 5; i++)
                rec.add(new Stats.Record(t + i, "endless", 90, 9, 5,
                        Stats.RESULT_SOLVED, 1000, 1000, 0, 0, 0, 0, 0, true));
            if (rec.recommendation() == null
                    || !rec.recommendation().contains("Master")) {
                System.out.println("FAIL recommendation"); failures++;
            }
            // log append/parse + cap
            String log = "";
            for (int i = 0; i < Stats.LOG_CAP + 25; i++)
                log = Stats.appendToLog(log, new Stats.Record(t + i, "endless",
                        i, 7, 3, Stats.RESULT_SOLVED, 1000, 2000, 0, 0, 0, 0, 0, true));
            java.util.List<Stats.Record> parsed = Stats.parseLog(log);
            if (parsed.size() != Stats.LOG_CAP
                    || parsed.get(0).level != 25
                    || parsed.get(parsed.size() - 1).level != Stats.LOG_CAP + 24) {
                System.out.println("FAIL log cap size=" + parsed.size()); failures++;
            }
            if (Stats.parseLog("garbage\n\n1,2,3").size() != 0) {
                System.out.println("FAIL corrupt log lines not skipped"); failures++;
            }
            System.out.println("stats tests done");
        }

        // ---- stats reset: aggregates/records/streaks cleared,
        // settings + level preserved ----
        {
            long t = 1_700_000_000_000L;
            Stats.Aggregates agg = new Stats.Aggregates();
            agg.legacySolved = 11;
            String log = "";
            Stats.Record[] seed = {
                    new Stats.Record(t, "daily", 20261211, 7, 4,
                            Stats.RESULT_SOLVED, 240_000, 330_000,
                            0, 0, 2, 0, 0, true),
                    new Stats.Record(t + 1, "endless", 81, 9, 5,
                            Stats.RESULT_SOLVED, 500_000, 825_000,
                            1, 1, 3, 1, 0, false),
                    new Stats.Record(t + 2, "endless", 82, 9, 5,
                            Stats.RESULT_ABANDONED, 60_000, 825_000,
                            2, 0, 0, 2, 1, false),
            };
            for (Stats.Record r : seed) {
                agg.add(r);
                log = Stats.appendToLog(log, r);
            }
            if (agg.overall.attempts != 3
                    || Stats.parseLog(log).size() != 3) {
                System.out.println("FAIL reset seed"); failures++;
            }

            // Simulate the SharedPreferences map MainActivity edits:
            // remove exactly Stats.RESET_PREF_KEYS, then store the empty
            // aggregate + completed=0. Everything else must survive.
            java.util.Map<String, Object> prefs =
                    new java.util.HashMap<>();
            prefs.put("level", 83);
            prefs.put("zen", true);
            prefs.put("diffPref", 4);
            prefs.put("timerMode", 2);
            prefs.put("draftEnabled", false);
            prefs.put("statsAgg", agg.encode());
            prefs.put("statsLog", log);
            prefs.put("completed", 13);
            prefs.put("dailyStreak", 6);
            prefs.put("dailyBestStreak", 9);
            prefs.put("lastDailyDone", 20261211);

            agg.reset();
            for (String key : Stats.RESET_PREF_KEYS) prefs.remove(key);
            prefs.put("statsAgg", agg.encode());
            prefs.put("completed", 0);
            log = ""; // statsLog key removed above

            if (agg.overall.attempts != 0 || agg.overall.solved != 0
                    || agg.overall.clean != 0 || agg.totalSolved() != 0
                    || agg.legacySolved != 0
                    || agg.firstCleanSolve != 0
                    || agg.firstMasterClear != 0
                    || agg.firstCleanMaster != 0
                    || agg.recommendation() != null) {
                System.out.println("FAIL reset aggregates"); failures++;
            }
            for (int g = 1; g <= 5; g++) {
                Stats.Bucket b = agg.byGrade[g];
                if (b.attempts != 0 || b.solved != 0 || b.clean != 0
                        || b.heartsLost != 0 || b.hints != 0
                        || b.solveRate() != 0 || b.cleanRate() != 0
                        || b.avgTimeVsPar() != 0) {
                    System.out.println("FAIL reset grade bucket " + g);
                    failures++;
                }
            }
            for (Stats.Bucket b : agg.bySize) {
                if (b.attempts != 0 || b.solved != 0) {
                    System.out.println("FAIL reset size bucket"); failures++;
                }
            }
            Stats.Aggregates decoded =
                    Stats.Aggregates.decode((String) prefs.get("statsAgg"));
            if (decoded.overall.attempts != 0 || decoded.totalSolved() != 0
                    || Stats.parseLog(log).size() != 0
                    || prefs.containsKey("statsLog")
                    || prefs.containsKey("dailyStreak")
                    || prefs.containsKey("dailyBestStreak")
                    || prefs.containsKey("lastDailyDone")
                    || !Integer.valueOf(0).equals(prefs.get("completed"))) {
                System.out.println("FAIL reset persisted state"); failures++;
            }
            if (!Integer.valueOf(83).equals(prefs.get("level"))
                    || !Boolean.TRUE.equals(prefs.get("zen"))
                    || !Integer.valueOf(4).equals(prefs.get("diffPref"))
                    || !Integer.valueOf(2).equals(prefs.get("timerMode"))
                    || !Boolean.FALSE.equals(prefs.get("draftEnabled"))) {
                System.out.println("FAIL reset preserved settings/level");
                failures++;
            }
            System.out.println("stats reset tests done");
        }

        // ---- timer engagement: only runs while actively engaged ----
        {
            GameTimer gt = new GameTimer();
            long now = 1_000_000L;
            gt.reset(60_000, now);
            gt.resume(now);
            // 30s active play
            if (gt.tick(now + 30_000, false, 1) != GameTimer.EVENT_NONE
                    || gt.remainingMs != 30_000 || gt.elapsedMs != 30_000) {
                System.out.println("FAIL timer active tick"); failures++;
            }
            // backgrounded for 10 minutes: paused, no advance, no expiry
            gt.pause(now + 30_000);
            if (gt.tick(now + 630_000, false, 1) != GameTimer.EVENT_NONE
                    || gt.remainingMs != 30_000 || gt.elapsedMs != 30_000) {
                System.out.println("FAIL timer advanced while paused"); failures++;
            }
            // resume: paused interval never counts; hard expiry only on
            // an active tick past par, and fires exactly once
            gt.resume(now + 630_000);
            if (gt.tick(now + 659_000, false, 1) != GameTimer.EVENT_NONE
                    || gt.remainingMs != 1_000) {
                System.out.println("FAIL timer resume re-base"); failures++;
            }
            if (gt.tick(now + 661_000, false, 1) != GameTimer.EVENT_HARD_EXPIRY
                    || gt.tick(now + 662_000, false, 1) != GameTimer.EVENT_NONE) {
                System.out.println("FAIL hard expiry once"); failures++;
            }
            // soft par: overtime event once, remaining goes negative
            gt.reset(10_000, now); gt.resume(now);
            if (gt.tick(now + 15_000, false, 0) != GameTimer.EVENT_SOFT_EXPIRY
                    || !gt.overtime || gt.remainingMs != -5_000
                    || gt.tick(now + 20_000, false, 0) != GameTimer.EVENT_NONE
                    || gt.remainingMs != -10_000) {
                System.out.println("FAIL soft overtime"); failures++;
            }
            // strike mode: event, refill, event again next window
            gt.reset(10_000, now); gt.resume(now);
            if (gt.tick(now + 11_000, false, 2) != GameTimer.EVENT_STRIKE_EXPIRY) {
                System.out.println("FAIL strike expiry"); failures++;
            }
            gt.refill(now + 11_000);
            if (gt.remainingMs != 10_000 || gt.overtime
                    || gt.tick(now + 22_000, false, 2) != GameTimer.EVENT_STRIKE_EXPIRY) {
                System.out.println("FAIL strike refill"); failures++;
            }
            // zen: elapsed accrues, countdown never moves, never expires
            gt.reset(10_000, now); gt.resume(now);
            if (gt.tick(now + 999_000, true, 1) != GameTimer.EVENT_NONE
                    || gt.remainingMs != 10_000 || gt.elapsedMs != 999_000) {
                System.out.println("FAIL zen timer"); failures++;
            }
            // per-board preservation round-trip (switch away and back)
            gt.reset(600_000, now); gt.resume(now);
            gt.tick(now + 123_000, false, 0);
            long[] st = GameTimer.decodeState(gt.encodeState());
            GameTimer back = new GameTimer();
            back.restore(600_000, st[0], st[1], st[2] == 1, now + 5_000_000);
            back.resume(now + 5_000_000);
            if (back.elapsedMs != 123_000 || back.remainingMs != 477_000
                    || back.tick(now + 5_001_000, false, 0) != GameTimer.EVENT_NONE
                    || back.elapsedMs != 124_000) {
                System.out.println("FAIL timer state preservation"); failures++;
            }
            if (GameTimer.decodeState("junk") != null) {
                System.out.println("FAIL timer decode junk"); failures++;
            }
            System.out.println("timer tests done");
        }

        // ---- daily board: deterministic per date, 7x7, unique solution ----
        {
            Puzzle d1 = Puzzle.forDaily(20261211), d2 = Puzzle.forDaily(20261211);
            Puzzle d3 = Puzzle.forDaily(20261212);
            if (d1.n != 7 || !Arrays.deepEquals(d1.region, d2.region)
                    || !Arrays.equals(d1.solutionCol, d2.solutionCol)) {
                System.out.println("FAIL daily determinism"); failures++;
            }
            if (Arrays.deepEquals(d1.region, d3.region)) {
                System.out.println("FAIL daily same board two days"); failures++;
            }
            if (Puzzle.countSolutions(7, d1.region, 2, null) != 1) {
                System.out.println("FAIL daily not unique"); failures++;
            }
            if (Puzzle.dailySeed(20261211) == Puzzle.dailySeed(20261212)) {
                System.out.println("FAIL daily seed collision"); failures++;
            }
            System.out.println("daily tests done, 2026-12-11 grade="
                    + Puzzle.gradeName(d1.grade()));
        }

        // ---- daily grade ramp (v1.18): Master weekends only,
        // weekday targets, cutoff, vectors, determinism ----
        {
            // Weekday arithmetic (Mon=1..Sun=7), incl. leap day.
            if (Puzzle.dailyWeekday(20261214) != 1
                    || Puzzle.dailyWeekday(20261220) != 7
                    || Puzzle.dailyWeekday(20261211) != 5
                    || Puzzle.dailyWeekday(20240229) != 4
                    || Puzzle.dailyWeekday(19700101) != 4
                    || Puzzle.dailyWeekday(20270101) != 5) {
                System.out.println("FAIL daily weekday"); failures++;
            }
            // Cutoff: before 2026-12-14 legacy, from then ramp.
            // Today at release (2026-12-11) keeps its legacy board.
            if (Puzzle.dailyAlgoForDate(20261213)
                        != Puzzle.DAILY_ALGO_LEGACY
                    || Puzzle.dailyAlgoForDate(20261214)
                        != Puzzle.DAILY_ALGO_RAMP
                    || !Arrays.deepEquals(
                            Puzzle.forDaily(20261211).region,
                            Puzzle.forDaily(20261211,
                                    Puzzle.DAILY_ALGO_LEGACY).region)) {
                System.out.println("FAIL daily cutoff"); failures++;
            }
            // Test vectors (DAILY-SPEC.md): first ramp week.
            Object[][] vectors = {
                {20261214, 1, Puzzle.GRADE_EASY, 11,
                        new int[]{4,2,5,1,3,0,6}, "0f661d26d76ac08b"},
                {20261215, 2, Puzzle.GRADE_MEDIUM, 17,
                        new int[]{1,6,3,0,4,2,5}, "aa96a431aa20172b"},
                {20261216, 3, Puzzle.GRADE_EXPERT, 2,
                        new int[]{1,3,6,4,0,2,5}, "fa563848449eaf24"},
                {20261217, 4, Puzzle.GRADE_EXPERT, 1,
                        new int[]{1,6,4,0,2,5,3}, "fe8df97d6775ea39"},
                {20261218, 5, Puzzle.GRADE_EXPERT, 4,
                        new int[]{4,6,3,1,5,2,0}, "6c8afd3d1edb15f5"},
                {20261219, 6, Puzzle.GRADE_EXPERT, 1,
                        new int[]{3,5,0,2,4,6,1}, "d0ca15a9f95b311c"},
                {20261220, 7, Puzzle.GRADE_MASTER, 2,
                        new int[]{0,2,5,1,4,6,3}, "bed9c8f2b8ef568c"},
            };
            for (Object[] v : vectors) {
                Puzzle.DailyBoard b = Puzzle.forDailyDetailed(
                        (Integer) v[0], Puzzle.DAILY_ALGO_RAMP);
                long h = 0xcbf29ce484222325L;
                for (int r = 0; r < 7; r++)
                    for (int c = 0; c < 7; c++) {
                        h ^= b.puzzle.region[r][c] + 1;
                        h *= 0x100000001b3L;
                    }
                if (b.weekday != (Integer) v[1]
                        || b.grade != (Integer) v[2]
                        || b.attempts != (Integer) v[3]
                        || !Arrays.equals(b.puzzle.solutionCol,
                                (int[]) v[4])
                        || !String.format("%016x", h).equals(v[5])
                        || b.puzzle.n != 7) {
                    System.out.println("FAIL daily vector " + v[0]);
                    failures++;
                }
            }
            // Determinism: same date, same board/attempts twice.
            Puzzle.DailyBoard m1 = Puzzle.forDailyDetailed(20261214,
                    Puzzle.DAILY_ALGO_RAMP);
            Puzzle.DailyBoard m2 = Puzzle.forDailyDetailed(20261214,
                    Puzzle.DAILY_ALGO_RAMP);
            if (!Arrays.deepEquals(m1.puzzle.region, m2.puzzle.region)
                    || m1.attempts != m2.attempts
                    || m1.grade != m2.grade) {
                System.out.println("FAIL daily ramp determinism");
                failures++;
            }
            // 26-week sweep: hard cap always (no weekday Master),
            // grade inside the weekday target range (phase A),
            // attempts bounded well under the phase budget.
            int date = 20261214, maxAttempts = 0, masters = 0;
            for (int i = 0; i < 182; i++) {
                Puzzle.DailyBoard b = Puzzle.forDailyDetailed(date,
                        Puzzle.DAILY_ALGO_RAMP);
                int[] target = Puzzle.dailyTargetRange(b.weekday);
                if (!Puzzle.dailyCapOk(b.weekday, b.grade)
                        || (b.weekday < 6
                                && b.grade == Puzzle.GRADE_MASTER)
                        || b.grade < target[0] || b.grade > target[1]
                        || b.attempts > Puzzle.DAILY_PHASE_A_ATTEMPTS
                        || Puzzle.countSolutions(7, b.puzzle.region,
                                2, null) != 1) {
                    System.out.println("FAIL daily ramp sweep " + date
                            + " grade=" + b.grade
                            + " attempts=" + b.attempts);
                    failures++;
                    break;
                }
                maxAttempts = Math.max(maxAttempts, b.attempts);
                if (b.grade == Puzzle.GRADE_MASTER) masters++;
                java.util.Calendar cal =
                        java.util.Calendar.getInstance();
                cal.set(date / 10000, date / 100 % 100 - 1, date % 100);
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
                date = cal.get(java.util.Calendar.YEAR) * 10000
                        + (cal.get(java.util.Calendar.MONTH) + 1) * 100
                        + cal.get(java.util.Calendar.DAY_OF_MONTH);
            }
            System.out.println("daily ramp tests done, maxAttempts="
                    + maxAttempts + " masters=" + masters + "/182");
            // Snapshot v6 carries the daily algorithm; legacy v5
            // decodes as legacy (in-progress daily preserved).
            GameState dg = new GameState();
            dg.dailyMode = true; dg.dailyDateInt = 20261214;
            dg.n = 7; dg.grade = 1; dg.hearts = 3;
            dg.state = new int[7][7];
            dg.dailyAlgo = Puzzle.DAILY_ALGO_RAMP;
            GameState dgBack = GameState.decode(dg.encode());
            String legacyV5 = "5|1|41|0|20261211|7|4|3|-1|-1|0|0|0|0|0"
                    + "|0|0|1|60000|210000|0|330000|0,0,0,0,0,3,0,0,0|1"
                    + "|0;-1;-1;-1;;;|" + "|" + "0".repeat(49) + "|0";
            GameState legacy5 = GameState.decode(legacyV5);
            if (dgBack == null
                    || dgBack.dailyAlgo != Puzzle.DAILY_ALGO_RAMP
                    || legacy5 == null
                    || legacy5.dailyAlgo != Puzzle.DAILY_ALGO_LEGACY
                    || !legacy5.dailyMode) {
                System.out.println("FAIL daily algo snapshot");
                failures++;
            }
            // Snapshot v7 carries matePlaced; legacy v6 derives it
            // from a Mate on the grid (X-only board stays unstarted).
            String legacyV6Mate = "6|0|41|0|0|7|4|3|-1|-1|0|0|0|0|0"
                    + "|0|0|1|60000|210000|0|330000|0,0,0,0,0,3,0,0,0|1"
                    + "|0;-1;-1;-1;;;||0|"
                    + "2" + "0".repeat(48) + "|0";
            String legacyV6X = "6|0|41|0|0|7|4|3|-1|-1|0|0|0|0|0"
                    + "|0|0|1|60000|210000|0|330000|0,0,0,0,0,3,0,0,0|1"
                    + "|0;-1;-1;-1;;;||0|"
                    + "1" + "0".repeat(48) + "|0";
            GameState lv6m = GameState.decode(legacyV6Mate);
            GameState lv6x = GameState.decode(legacyV6X);
            if (lv6m == null || !lv6m.attempt.matePlaced
                    || !lv6m.attempt.started()
                    || lv6x == null || lv6x.attempt.matePlaced
                    || lv6x.attempt.started()) {
                System.out.println("FAIL legacy v6 matePlaced derive");
                failures++;
            }
        }
        // ---- v1.8 hybrid B+C board-first UI spec ----
        {
            // Representative devices: small 16:9, tall 20:9, very tall
            // ~3:1, tablet portrait, landscape phone, small landscape,
            // foldable-ish square. Layout must fit without overlap,
            // touch targets >= 48dp, board as large as geometry allows.
            int[][] sizes = {{360, 640}, {412, 915}, {412, 1236},
                    {800, 1280}, {915, 412}, {640, 360}, {700, 700},
                    {320, 568}};
            for (int[] wh : sizes) {
                UiSpec.Layout l = UiSpec.layout(wh[0], wh[1]);
                System.out.printf(
                        "layout %dx%d %s unit=%.2f icon=%d top=%d "
                        + "info=%d strip=%d+%d bottom=%d pad=%d rail=%d "
                        + "board=%d gaps=%d/%d/%d (%.0f%% w, %.0f%% h)%n",
                        wh[0], wh[1], l.landscape ? "land" : "port",
                        l.unit, l.iconButtonDp, l.topBarDp, l.statusRowDp,
                        l.boardStripDp, l.stripBoardGapDp,
                        l.bottomBarDp, l.sidePaddingDp, l.railDp,
                        l.boardSideDp, l.topGapDp, l.statusBoardGapDp,
                        l.boardBottomGapDp, l.boardWidthFraction() * 100,
                        l.boardHeightFraction() * 100);
                if (l.iconButtonDp < 52 || l.bottomBarDp < 52) {
                    System.out.println("FAIL touch target " + wh[0]);
                    failures++;
                }
                if (l.boardSideDp <= 0 || l.boardSideDp > UiSpec.MAX_BOARD_DP) {
                    System.out.println("FAIL board size " + wh[0]);
                    failures++;
                }
                if (!l.landscape) {
                    if (l.boardSideDp + 2 * l.sidePaddingDp > wh[0]
                            || l.boardSideDp + l.chromeHeightDp() > wh[1]) {
                        System.out.println("FAIL portrait overflow " + wh[0]);
                        failures++;
                    }
                    // board eased off the edges, ~92-94% of width
                    // on phones (not the old edge-hugging ~96%)
                    if (wh[0] <= 500 && (l.boardWidthFraction() < 0.90
                            || l.boardWidthFraction() > 0.95)) {
                        System.out.println("FAIL board width " + wh[0]);
                        failures++;
                    }
                    // v1.8: top gap present but modest (12-20dp,
                    // never giant), strip attached tight to board,
                    // breathing room info->strip and board->actions
                    // (largest gap board->actions on tall screens),
                    // whole column exactly accounts for the height
                    if (l.sectionGapDp < 14
                            || l.topGapDp < 12 || l.topGapDp > 20
                            || l.boardStripDp < 28
                            || l.stripBoardGapDp < 5
                            || l.stripBoardGapDp > 9
                            || l.statusBoardGapDp < l.sectionGapDp
                            || l.boardBottomGapDp < l.sectionGapDp) {
                        System.out.println("FAIL gaps " + wh[0]);
                        failures++;
                    }
                    int accounted = l.topBarDp + l.topGapDp
                            + l.statusRowDp + l.statusBoardGapDp
                            + l.boardStripDp + l.stripBoardGapDp
                            + l.boardSideDp + l.boardBottomGapDp
                            + l.bottomBarDp + 12;
                    if (accounted != wh[1]) {
                        System.out.println("FAIL column accounting "
                                + wh[0] + "x" + wh[1] + " = " + accounted);
                        failures++;
                    }
                    if (wh[1] >= 800
                            && l.boardBottomGapDp <= l.statusBoardGapDp) {
                        System.out.println("FAIL actions not anchored "
                                + wh[0]);
                        failures++;
                    }
                } else {
                    // strip + tight gap + board fit the height
                    if (l.boardSideDp + l.boardStripDp
                                    + l.stripBoardGapDp
                                    + 2 * l.sidePaddingDp > wh[1]
                            || l.railDp + l.boardSideDp
                                    + 2 * l.sidePaddingDp > wh[0] + 8) {
                        System.out.println("FAIL landscape overflow " + wh[0]);
                        failures++;
                    }
                    // landscape board+strip fills the height
                    if ((double) (l.boardSideDp + l.boardStripDp)
                            / wh[1] < 0.90) {
                        System.out.println("FAIL landscape board height");
                        failures++;
                    }
                }
                if (l.bottomButtonWidthDp(4) < 64) {
                    System.out.println("FAIL bottom button width " + wh[0]);
                    failures++;
                }
            }
            // exact reference-phone numbers (v1.8): modest top gap,
            // info bar, strip attached to board, breathing below
            UiSpec.Layout ref = UiSpec.layout(412, 915);
            if (ref.boardSideDp != 384 || ref.chromeHeightDp() != 256
                    || ref.iconButtonDp != 56 || ref.sidePaddingDp != 14
                    || ref.topGapDp != 14 || ref.statusRowDp != 38
                    || ref.boardStripDp != 30 || ref.stripBoardGapDp != 6
                    || ref.statusBoardGapDp != 142
                    || ref.boardBottomGapDp != 169) {
                System.out.println("FAIL reference layout board="
                        + ref.boardSideDp + " chrome=" + ref.chromeHeightDp()
                        + " icon=" + ref.iconButtonDp + " pad="
                        + ref.sidePaddingDp + " gaps=" + ref.topGapDp
                        + "/" + ref.statusBoardGapDp + "/"
                        + ref.boardBottomGapDp);
                failures++;
            }
            // scaling is monotonic in device size (clamped)
            if (!(UiSpec.layout(320, 568).unit
                    < UiSpec.layout(412, 915).unit
                    && UiSpec.layout(412, 915).unit
                    < UiSpec.layout(800, 1280).unit
                    && UiSpec.layout(1200, 1600).unit <= 1.30f)) {
                System.out.println("FAIL unit scaling");
                failures++;
            }
            // grade pill labels
            String[] want = {"EASY", "MED", "HARD", "EXPERT", "MASTER"};
            for (int g = 1; g <= 5; g++)
                if (!want[g - 1].equals(UiSpec.gradeShort(g))) {
                    System.out.println("FAIL gradeShort " + g);
                    failures++;
                }
            // size selector jumps to first level of each size band, and
            // that level really deals that size (existing semantics)
            for (int size = 5; size <= 9; size++) {
                int lvl = UiSpec.firstLevelForSize(size);
                if (Puzzle.sizeForLevel(lvl) != size
                        || (lvl > 1 && Puzzle.sizeForLevel(lvl - 1) == size)) {
                    System.out.println("FAIL firstLevelForSize " + size);
                    failures++;
                }
            }
            // hearts/bubbles clamping
            if (UiSpec.filledHearts(-1) != 0 || UiSpec.filledHearts(2) != 2
                    || UiSpec.filledHearts(9) != 3
                    || UiSpec.filledBubbles(-1, 7) != 0
                    || UiSpec.filledBubbles(3, 7) != 3
                    || UiSpec.filledBubbles(9, 7) != 7) {
                System.out.println("FAIL hearts/bubbles clamp");
                failures++;
            }
            // v1.12 chip rows: no mid-word breaks, equal heights.
            // Difficulty (6 chips, longest "Expert"/"Master" = 6)
            // wraps 3+3 at phone sheet widths, one row when wide;
            // size (5 chips, "7x7" = 3) and mode (2, "Endless" = 7)
            // stay one row; settings timer (3, "Hard limit" = 10)
            // wraps on narrow sheets. At every width the chip must
            // be at least as wide as its longest label needs at the
            // chosen text size, text never below 12sp, height fixed.
            int[][] chipCases = { // avail, count, longest
                    {200, 6, 6}, {260, 6, 6}, {300, 6, 6}, {332, 6, 6},
                    {420, 6, 6}, {528, 6, 6}, {200, 5, 3}, {300, 5, 3},
                    {200, 2, 7}, {300, 2, 7}, {190, 3, 10}, {300, 3, 10},
                    {240, 3, 3}, {160, 6, 6}, {120, 2, 7}};
            for (int[] cc : chipCases) {
                UiSpec.ChipLayout cl = UiSpec.chipLayout(cc[0], cc[1], cc[2]);
                System.out.printf("chips avail=%d n=%d longest=%d -> "
                        + "%dx%d sp=%d chip=%dx%d%n", cc[0], cc[1], cc[2],
                        cl.columns, cl.rows, cl.textSp,
                        cl.chipWidthDp, cl.chipHeightDp);
                if (cl.chipHeightDp != 44 || cl.textSp < 12
                        || cl.columns * cl.rows < cc[1]
                        || cl.chipWidthDp
                                < UiSpec.chipMinWidthDp(cc[2], cl.textSp)
                        || cl.columns * cl.chipWidthDp
                                + (cl.columns - 1) * 6 > cc[0] + cl.columns) {
                    System.out.println("FAIL chipLayout avail=" + cc[0]
                            + " n=" + cc[1] + " longest=" + cc[2]);
                    failures++;
                }
            }
            // Captain's phone: difficulty wraps 3+3, never 6 squeezed
            UiSpec.ChipLayout diff = UiSpec.chipLayout(332, 6, 6);
            if (diff.columns != 3 || diff.rows != 2) {
                System.out.println("FAIL difficulty chips not 3+3");
                failures++;
            }
            // wide sheet (tablet/landscape): single row again
            if (UiSpec.chipLayout(528, 6, 6).rows != 1
                    || UiSpec.chipLayout(300, 5, 3).rows != 1
                    || UiSpec.chipLayout(300, 2, 7).rows != 1) {
                System.out.println("FAIL wide chips should be one row");
                failures++;
            }
        }

        // ---- auto-X: derived eliminations from placed Mates ----
        {
            // Hand-built regions isolate each elimination kind around
            // a Mate at (2,2) in region 0.
            int[][] region = {
                    {0, 1, 2, 3, 4},
                    {1, 1, 2, 3, 4},
                    {1, 2, 0, 3, 4},
                    {1, 2, 3, 3, 4},
                    {1, 2, 3, 4, 4},
            };
            int[][] state = new int[5][5];
            state[2][2] = 2; // placed Mate
            boolean[][] ax = Eliminations.autoX(region, state);
            // same row / same column / same region (remote) /
            // diagonal neighbour / orthogonal neighbour
            if (!ax[2][0] || !ax[0][2] || !ax[0][0]
                    || !ax[1][1] || !ax[3][2] || !ax[1][3]) {
                System.out.println("FAIL auto-X elimination set");
                failures++;
            }
            // Mate itself and unrelated cells stay clear
            if (ax[2][2] || ax[0][4] || ax[4][0] || ax[4][4]) {
                System.out.println("FAIL auto-X overreach");
                failures++;
            }
            // Non-empty cells are never auto-X: manual X, wrong red X
            // and draft ghosts keep their own state/rendering.
            state[2][0] = 1; // manual X in Mate's row
            state[0][2] = 3; // wrong-guess red X in Mate's column
            state[1][1] = 4; // draft ghost diagonally touching
            ax = Eliminations.autoX(region, state);
            if (ax[2][0] || ax[0][2] || ax[1][1] || !ax[2][4]) {
                System.out.println("FAIL auto-X non-empty handling");
                failures++;
            }
            // Removal: derived marks vanish, manual X is preserved.
            state[2][2] = 0;
            ax = Eliminations.autoX(region, state);
            boolean anyAuto = false;
            for (boolean[] row : ax) for (boolean v : row) anyAuto |= v;
            if (anyAuto || state[2][0] != 1 || state[0][2] != 3
                    || state[1][1] != 4) {
                System.out.println("FAIL auto-X removal/manual preservation");
                failures++;
            }
            // Undo semantics: restoring the pre-placement snapshot
            // (what MainActivity.undo does) removes derived marks;
            // restoring the placed snapshot brings them back, with
            // the manual X intact either way.
            int[][] before = new int[5][5];
            before[4][4] = 1; // pre-existing manual X, unrelated cell
            int[][] placed = new int[5][5];
            for (int i = 0; i < 5; i++) placed[i] = before[i].clone();
            placed[2][2] = 2;
            if (!Eliminations.isAutoX(region, placed, 2, 0)
                    || Eliminations.isAutoX(region, before, 2, 0)
                    || before[4][4] != 1 || placed[4][4] != 1) {
                System.out.println("FAIL auto-X undo snapshot semantics");
                failures++;
            }
            // Two Mates: union of eliminations; removing one keeps
            // marks still forced by the other.
            int[][] two = new int[5][5];
            two[0][4] = 2; two[4][0] = 2;
            if (!Eliminations.isAutoX(region, two, 0, 0)
                    || !Eliminations.isAutoX(region, two, 4, 4)) {
                System.out.println("FAIL auto-X union");
                failures++;
            }
            two[0][4] = 0;
            if (Eliminations.isAutoX(region, two, 0, 3)
                    || !Eliminations.isAutoX(region, two, 4, 4)) {
                System.out.println("FAIL auto-X partial removal");
                failures++;
            }
            System.out.println("auto-X tests done");
        }


        // ---- code-review additions (v1.11) ----
        {
            // grader: cached grade is stable, descriptor/name cover all tiers
            Puzzle p = Puzzle.forDaily(20261211);
            int g1 = p.grade(), guesses = p.gradeGuesses, maxTier = p.gradeMaxTier;
            if (p.grade() != g1 || p.gradeGuesses != guesses
                    || p.gradeMaxTier != maxTier) {
                System.out.println("FAIL grade cache not stable"); failures++;
            }
            for (int g = 1; g <= 5; g++)
                if (Puzzle.gradeName(g).equals("?")
                        || Puzzle.gradeDescriptor(g).isEmpty()) {
                    System.out.println("FAIL grade label " + g); failures++;
                }
            // size bands + par clamping + invalid preference = Any
            if (Puzzle.sizeForLevel(0) != 5 || Puzzle.sizeForLevel(20) != 5
                    || Puzzle.sizeForLevel(21) != 6 || Puzzle.sizeForLevel(81) != 9
                    || Puzzle.sizeForLevel(10000) != 10
                    || Puzzle.parSeconds(1, 0) != Puzzle.parSeconds(5, 1)
                    || Puzzle.parSeconds(99, 99) != Puzzle.parSeconds(10, 6)) {
                System.out.println("FAIL size/par clamping"); failures++;
            }
            if (!Arrays.deepEquals(Puzzle.forLevel(41, 99).region,
                    Puzzle.forLevel(41).region)
                    || !Arrays.deepEquals(Puzzle.forLevel(41, -1).region,
                    Puzzle.forLevel(41).region)) {
                System.out.println("FAIL invalid pref != Any"); failures++;
            }
            // daily: a month of boards, all unique 7x7, seeds distinct
            java.util.Set<Long> seeds = new java.util.HashSet<>();
            for (int d = 1; d <= 28; d++) {
                int dateInt = 20260200 + d;
                Puzzle daily = Puzzle.forDaily(dateInt);
                if (daily.n != 7
                        || Puzzle.countSolutions(7, daily.region, 2, null) != 1
                        || !seeds.add(Puzzle.dailySeed(dateInt))) {
                    System.out.println("FAIL daily sweep " + dateInt); failures++;
                }
            }
            System.out.println("grader/daily sweep tests done");
        }
        {
            // v1.16 hint budget decision table (order is the spec):
            // 3 ladders/attempt, one credit per ladder, escalation
            // free, Zen unlimited, hearts never involved.
            Object[][] cases = {
                // hasDeduction, same, step, zen, hintsUsed, expected
                {false, false, 0, false, 0, HintPolicy.NO_TARGET},
                {false, true,  3, true,  0, HintPolicy.NO_TARGET},
                {true,  true,  1, false, 1, HintPolicy.ESCALATE_FREE},
                {true,  true,  2, false, 3, HintPolicy.ESCALATE_FREE}, // paid ladder, budget empty
                {true,  true,  3, false, 3, HintPolicy.ALREADY_REVEALED},
                {true,  true,  3, true,  9, HintPolicy.ALREADY_REVEALED}, // no double count in Zen
                {true,  false, 0, true,  0, HintPolicy.FREE_ZEN},
                {true,  false, 0, true,  99, HintPolicy.FREE_ZEN}, // Zen unlimited
                {true,  false, 0, false, 0, HintPolicy.USE_CREDIT},
                {true,  false, 0, false, 2, HintPolicy.USE_CREDIT},
                {true,  false, 0, false, 3, HintPolicy.BUDGET_EXHAUSTED},
                {true,  false, 0, false, 7, HintPolicy.BUDGET_EXHAUSTED}, // legacy over-budget
                {true,  false, 3, false, 1, HintPolicy.USE_CREDIT}, // new deduction after reveal
            };
            for (Object[] c : cases) {
                int got = HintPolicy.decide((Boolean) c[0], (Boolean) c[1],
                        (Integer) c[2], (Boolean) c[3], (Integer) c[4]);
                if (got != (Integer) c[5]) {
                    System.out.println("FAIL hint policy " + Arrays.toString(c)
                            + " got " + got); failures++;
                }
            }
            if (HintPolicy.BUDGET != 3
                    || HintPolicy.hintsLeft(0) != 3
                    || HintPolicy.hintsLeft(2) != 1
                    || HintPolicy.hintsLeft(3) != 0
                    || HintPolicy.hintsLeft(7) != 0) { // migration clamp
                System.out.println("FAIL hint budget left");
                failures++;
            }
            // attempt tracker: clean + record-or-skip rules
            AttemptTracker at = new AttemptTracker();
            if (at.shouldRecord(Stats.RESULT_SOLVED, 999_000)) {
                System.out.println("FAIL recorded-by-default attempt"); failures++;
            }
            at.reset();
            // v1.19 started rule: X marks/actions/timer alone never
            // record an abandon/restart; Mate/heart/hint does.
            at.actions = 9; // X marks, drafts, menu browsing
            if (!at.isClean() || at.started()
                    || at.shouldRecord(Stats.RESULT_ABANDONED, 999_000)
                    || at.shouldRecord(Stats.RESULT_RESTARTED, 999_000)
                    || !at.shouldRecord(Stats.RESULT_SOLVED, 0)) {
                System.out.println("FAIL unstarted attempt record rules");
                failures++;
            }
            at.matePlaced = true;
            if (!at.started()
                    || !at.shouldRecord(Stats.RESULT_ABANDONED, 0)
                    || !at.shouldRecord(Stats.RESULT_RESTARTED, 0)) {
                System.out.println("FAIL mate-started attempt not recorded");
                failures++;
            }
            at.reset(); at.heartsLost = 1;
            if (!at.shouldRecord(Stats.RESULT_ABANDONED, 0)) {
                System.out.println("FAIL heart-started attempt not recorded");
                failures++;
            }
            at.reset(); at.hints = 1;
            if (!at.shouldRecord(Stats.RESULT_RESTARTED, 0)) {
                System.out.println("FAIL hint-started attempt not recorded");
                failures++;
            }
            at.reset();
            at.hints = 1;
            if (at.isClean()) { System.out.println("FAIL hinted clean"); failures++; }
            at.reset();
            at.mistakes = 1; // Zen mistake: no heart lost, still not clean
            if (at.isClean() || at.heartsLost != 0) {
                System.out.println("FAIL zen mistake clean"); failures++;
            }
            System.out.println("hint/attempt tests done");
        }
        {
            // undo stack: deep-copy snapshots, hearts travel with state,
            // cap evicts eldest
            UndoStack undo = new UndoStack();
            int[][] board = new int[5][5];
            board[0][0] = Eliminations.MANUAL_X;
            undo.push(board, 3);
            board[0][0] = Eliminations.MATE; // mutating live board...
            undo.push(board, 2);
            UndoStack.Entry top = undo.pop();
            if (top.state[0][0] != Eliminations.MATE || top.hearts != 2) {
                System.out.println("FAIL undo top entry"); failures++;
            }
            undo.capHearts(1); // hint spent after the snapshot
            UndoStack.Entry first = undo.pop();
            if (first.state[0][0] != Eliminations.MANUAL_X || first.hearts != 1
                    || !undo.isEmpty()) {
                System.out.println("FAIL undo snapshot/cap hearts=" + first.hearts);
                failures++;
            }
            for (int i = 0; i < UndoStack.CAP + 5; i++) undo.push(board, i);
            if (undo.size() != UndoStack.CAP || undo.pop().hearts != UndoStack.CAP + 4) {
                System.out.println("FAIL undo cap"); failures++;
            }
            undo.clear();
            if (!undo.isEmpty()) { System.out.println("FAIL undo clear"); failures++; }
            // failed-hit barrier: prior moves unreachable, later
            // moves undoable only back to the barrier
            undo.push(board, 3); undo.push(board, 3);
            undo.barrier();
            if (!undo.isEmpty()) { System.out.println("FAIL undo barrier"); failures++; }
            undo.push(board, 2);
            if (undo.pop().hearts != 2 || !undo.isEmpty()) {
                System.out.println("FAIL undo after barrier"); failures++;
            }
            System.out.println("undo tests done");
        }
        {
            // timer: reset/restore start disengaged; state-map codec
            GameTimer gt = new GameTimer();
            gt.reset(60_000, 0); gt.resume(0);
            gt.tick(10_000, false, 0);
            gt.reset(60_000, 20_000); // fresh board behind a dialog
            if (gt.isEngaged()
                    || gt.tick(999_000, false, 1) != GameTimer.EVENT_NONE
                    || gt.elapsedMs != 0 || gt.remainingMs != 60_000) {
                System.out.println("FAIL timer reset engaged"); failures++;
            }
            gt.restore(60_000, 5_000, 55_000, false, 1_000_000);
            if (gt.isEngaged() || gt.elapsedMs != 5_000) {
                System.out.println("FAIL timer restore engaged"); failures++;
            }
            gt.clearElapsed();
            if (gt.elapsedMs != 0 || gt.remainingMs != 55_000) {
                System.out.println("FAIL clearElapsed"); failures++;
            }
            java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
            map.put("41:0", "1000:2000:0");
            map.put("daily20261211", "3000:4000:1");
            String encoded = GameTimer.encodeStates(map);
            if (!encoded.equals("41:0=1000:2000:0;daily20261211=3000:4000:1")
                    || !GameTimer.decodeStates(encoded).equals(map)
                    || !GameTimer.decodeStates(null).isEmpty()
                    || !GameTimer.decodeStates("junk;=x;;a=b").equals(
                            java.util.Collections.singletonMap("a", "b"))) {
                System.out.println("FAIL timer states codec: " + encoded); failures++;
            }
            java.util.Map<String, String> many = new java.util.LinkedHashMap<>();
            for (int i = 0; i < GameTimer.MAX_SAVED_STATES + 3; i++)
                many.put("k" + i, "v" + i);
            GameTimer.encodeStates(many);
            if (many.size() != GameTimer.MAX_SAVED_STATES
                    || many.containsKey("k0") || !many.containsKey("k22")) {
                System.out.println("FAIL timer states cap"); failures++;
            }
            System.out.println("timer codec tests done");
        }
        {
            // stats decode: corrupt input is empty, never half-populated
            Stats.Aggregates corrupt = Stats.Aggregates.decode("5;5;5");
            if (corrupt.legacySolved != 0
                    || corrupt.overall.attempts != 0) {
                System.out.println("FAIL corrupt aggregates partial"); failures++;
            }
            StringBuilder badBucket = new StringBuilder("1;2;3;4;5;6;");
            badBucket.append("9,9,9"); // short overall bucket
            for (int i = 0; i < 10; i++) badBucket.append(";0,0,0,0,0,0,0,0,0,0,0.0,0");
            Stats.Aggregates bb = Stats.Aggregates.decode(badBucket.toString());
            if (bb.overall.attempts != 0) {
                System.out.println("FAIL corrupt bucket partial"); failures++;
            }
            if (Stats.Aggregates.decode("not;numbers;at;all;really;here;x;x;x;x;x;x;x;x;x;x;x")
                    .overall.attempts != 0) {
                System.out.println("FAIL garbage aggregates"); failures++;
            }
            // record round-trip via log, daily mode preserved
            String log = Stats.appendToLog("", new Stats.Record(
                    1_700_000_000_000L, "daily", 20261211, 7, 4,
                    Stats.RESULT_SOLVED, 123_000, 330_000, 1, 1, 2, 1, 0, false));
            java.util.List<Stats.Record> back = Stats.parseLog(log);
            if (back.size() != 1 || !"daily".equals(back.get(0).mode)
                    || back.get(0).level != 20261211 || back.get(0).clean) {
                System.out.println("FAIL record round-trip"); failures++;
            }
            System.out.println("stats corrupt-decode tests done");
        }
        {
            // draft preview: ghost eliminations minus real auto-X,
            // non-empty cells untouched, bounds/null safe
            int[][] region = {
                    {0, 1, 2, 3, 4},
                    {1, 1, 2, 3, 4},
                    {1, 2, 0, 3, 4},
                    {1, 2, 3, 3, 4},
                    {1, 2, 3, 4, 4},
            };
            int[][] state = new int[5][5];
            state[4][4] = Eliminations.DRAFT;
            boolean[][] preview = Eliminations.draftPreview(region, state);
            if (!preview[4][0] || !preview[0][4] || !preview[3][3]
                    || preview[4][4] || preview[0][0]) {
                System.out.println("FAIL draft preview set"); failures++;
            }
            state[0][0] = Eliminations.MATE; // auto-X now covers row 0
            preview = Eliminations.draftPreview(region, state);
            if (preview[0][4] || !preview[4][1]) {
                System.out.println("FAIL draft preview vs auto-X"); failures++;
            }
            state[4][1] = Eliminations.MANUAL_X;
            if (Eliminations.draftPreview(region, state)[4][1]
                    || Eliminations.isAutoX(region, state, -1, 0)
                    || Eliminations.isAutoX(region, state, 0, 99)
                    || Eliminations.isAutoX(null, state, 0, 1)
                    || Eliminations.autoX(region, null).length != 0) {
                System.out.println("FAIL eliminations guards"); failures++;
            }
            System.out.println("draft preview tests done");
        }
        {
            // UiSpec extremes: degenerate and huge sizes stay sane
            UiSpec.Layout tiny = UiSpec.layout(1, 1);
            UiSpec.Layout huge = UiSpec.layout(4000, 3000);
            if (tiny.boardSideDp < 0 || huge.boardSideDp != UiSpec.MAX_BOARD_DP
                    || huge.iconButtonDp < UiSpec.MIN_TOUCH_DP
                    || UiSpec.gradeShort(0).equals("EASY")
                    || UiSpec.firstLevelForSize(99) != 1
                    || UiSpec.layout(412, 915).bottomButtonWidthDp(1)
                            < UiSpec.layout(412, 915).bottomButtonWidthDp(4)) {
                System.out.println("FAIL UiSpec extremes"); failures++;
            }
            System.out.println("UiSpec extreme tests done");
        }
        {
            // v1.20 new-grid staging: chips stage, Create deals.
            // No change -> next board; difficulty-only -> redeal
            // current level; size (with or without difficulty)
            // -> first board of the staged size band.
            if (UiSpec.newGridTargetLevel(45, 7, 7, 0, 0) != 46
                    || UiSpec.newGridTargetLevel(45, 7, 7, 0, 4) != 45
                    || UiSpec.newGridTargetLevel(45, 7, 9, 0, 0) != 81
                    || UiSpec.newGridTargetLevel(45, 7, 5, 0, 5) != 1
                    || UiSpec.newGridTargetLevel(1, 5, 6, 3, 3) != 21) {
                System.out.println("FAIL newGridTargetLevel");
                failures++;
            }
            System.out.println("new-grid staging tests done");
        }


        // ---- Captain fixes v1.11: drag erase, daily lock, full restore ----
        {
            // Validation of pre-fix behaviour: v1.10 paintX only
            // painted EMPTY cells, so drag-remove did nothing.
            // New DragStroke: start on manual X erases across cells.
            int[][] region = {
                    {0, 1, 2, 3, 4}, {1, 1, 2, 3, 4}, {1, 2, 0, 3, 4},
                    {1, 2, 3, 3, 4}, {1, 2, 3, 4, 4}};
            int[][] state = new int[5][5];
            // paint stroke from empty
            int mode = DragStroke.modeFor(state[0][0], false);
            if (mode != DragStroke.PAINT
                    || !DragStroke.apply(region, state, 0, 0, mode)
                    || !DragStroke.apply(region, state, 0, 1, mode)
                    || DragStroke.apply(region, state, 0, 1, mode)) {
                System.out.println("FAIL drag paint"); failures++;
            }
            // erase stroke from manual X removes swiped manual X only
            state[0][2] = Eliminations.MATE;
            state[0][3] = Eliminations.WRONG_X;
            state[0][4] = Eliminations.DRAFT;
            mode = DragStroke.modeFor(state[0][0], false);
            if (mode != DragStroke.ERASE
                    || !DragStroke.apply(region, state, 0, 0, mode)
                    || !DragStroke.apply(region, state, 0, 1, mode)
                    || DragStroke.apply(region, state, 0, 2, mode)
                    || DragStroke.apply(region, state, 0, 3, mode)
                    || DragStroke.apply(region, state, 0, 4, mode)
                    || state[0][0] != Eliminations.EMPTY
                    || state[0][1] != Eliminations.EMPTY
                    || state[0][2] != Eliminations.MATE
                    || state[0][3] != Eliminations.WRONG_X
                    || state[0][4] != Eliminations.DRAFT) {
                System.out.println("FAIL drag erase"); failures++;
            }
            // auto-X: no stroke from it, paint skips it, erase leaves it
            int[][] axState = new int[5][5];
            axState[2][2] = Eliminations.MATE;
            if (DragStroke.modeFor(Eliminations.EMPTY, true) != DragStroke.NONE
                    || DragStroke.modeFor(Eliminations.MATE, false) != DragStroke.NONE
                    || DragStroke.modeFor(Eliminations.WRONG_X, false) != DragStroke.NONE
                    || DragStroke.modeFor(Eliminations.DRAFT, false) != DragStroke.NONE
                    || DragStroke.apply(region, axState, 2, 0, DragStroke.PAINT)
                    || axState[2][0] != Eliminations.EMPTY
                    || !Eliminations.isAutoX(region, axState, 2, 0)) {
                System.out.println("FAIL drag auto-X handling"); failures++;
            }
            // one undo snapshot restores the whole stroke
            UndoStack undo = new UndoStack();
            int[][] stroke = new int[5][5];
            stroke[1][0] = stroke[1][1] = stroke[1][2] = Eliminations.MANUAL_X;
            undo.push(stroke, 3);
            int erase = DragStroke.modeFor(stroke[1][0], false);
            for (int c = 0; c < 3; c++) DragStroke.apply(region, stroke, 1, c, erase);
            int[][] restored = undo.pop().state;
            if (stroke[1][0] != Eliminations.EMPTY
                    || restored[1][0] != Eliminations.MANUAL_X
                    || restored[1][2] != Eliminations.MANUAL_X) {
                System.out.println("FAIL drag stroke undo"); failures++;
            }
            // Double-tap in Draft (v1.18 Captain's call): exit
            // only, ghosts clear, NEVER commit a ghost as a Mate
            // — on a ghost or any other cell. Setting off or not
            // in Draft: not intercepted.
            if (DragStroke.doubleTapAction(true, true,
                        Eliminations.DRAFT) != DragStroke.DT_EXIT_ONLY
                    || DragStroke.doubleTapAction(true, true,
                        Eliminations.EMPTY) != DragStroke.DT_EXIT_ONLY
                    || DragStroke.doubleTapAction(true, true,
                        Eliminations.MANUAL_X) != DragStroke.DT_EXIT_ONLY
                    || DragStroke.doubleTapAction(true, true,
                        Eliminations.MATE) != DragStroke.DT_EXIT_ONLY
                    || DragStroke.doubleTapAction(true, true,
                        Eliminations.WRONG_X) != DragStroke.DT_EXIT_ONLY
                    || DragStroke.doubleTapAction(true, false,
                        Eliminations.DRAFT) != DragStroke.DT_NORMAL
                    || DragStroke.doubleTapAction(false, true,
                        Eliminations.DRAFT) != DragStroke.DT_NORMAL
                    || DragStroke.doubleTapAction(false, false,
                        Eliminations.EMPTY) != DragStroke.DT_NORMAL) {
                System.out.println("FAIL doubleTapAction exit-only");
                failures++;
            }
            System.out.println("double-tap draft-exit tests done");
            // v1.13 draft limit: concurrent cap by board size only
            // (5x5:1, 6x6:2, 7x7:2, 8x8:3, 9x9:3), no selector.
            int[] expectLimit = {0, 0, 0, 0, 0, 1, 2, 2, 3, 3};
            for (int n = 5; n <= 9; n++) {
                int lim = expectLimit[n];
                if (DraftLimit.limitForSize(n) != lim
                        || !DraftLimit.canPlace(n, 0)
                        || !DraftLimit.canPlace(n, lim - 1)
                        || DraftLimit.canPlace(n, lim)
                        || DraftLimit.canPlace(n, lim + 2)
                        || DraftLimit.remaining(n, 0) != lim
                        || DraftLimit.remaining(n, lim) != 0
                        || DraftLimit.remaining(n, lim + 5) != 0
                        || !(lim + "/" + lim).equals(
                                DraftLimit.countLabel(n, lim))) {
                    System.out.println("FAIL draft limit table n=" + n);
                    failures++;
                }
            }
            if (!"2/3".equals(DraftLimit.countLabel(9, 2))
                    || !"0/1".equals(DraftLimit.countLabel(5, 0))
                    || !"1/2".equals(DraftLimit.countLabel(7, 1))) {
                System.out.println("FAIL draft count label"); failures++;
            }
            // Concurrent semantics: fill to cap, next blocked;
            // removing/clearing frees slots immediately (no budget).
            {
                int[][] b = new int[7][7]; // cap 2
                b[0][0] = Eliminations.DRAFT;
                if (!DraftLimit.canPlace(7, DraftLimit.ghostCount(b))) {
                    System.out.println("FAIL draft under cap"); failures++;
                }
                b[1][1] = Eliminations.DRAFT;
                if (DraftLimit.ghostCount(b) != 2
                        || DraftLimit.canPlace(7, DraftLimit.ghostCount(b))) {
                    System.out.println("FAIL draft at cap blocks");
                    failures++;
                }
                b[0][0] = Eliminations.EMPTY; // removal frees a slot
                if (!DraftLimit.canPlace(7, DraftLimit.ghostCount(b))) {
                    System.out.println("FAIL draft removal frees slot");
                    failures++;
                }
                b[1][1] = Eliminations.EMPTY; // clear frees all
                if (DraftLimit.remaining(7, DraftLimit.ghostCount(b)) != 2) {
                    System.out.println("FAIL draft clear frees slots");
                    failures++;
                }
            }
            // Reclick rule: off -> enter; on+ghosts -> clear & stay;
            // on+none -> exit.
            if (DraftLimit.reclickAction(false, 0) != DraftLimit.RECLICK_ENTER
                    || DraftLimit.reclickAction(false, 2) != DraftLimit.RECLICK_ENTER
                    || DraftLimit.reclickAction(true, 1) != DraftLimit.RECLICK_CLEAR_AND_STAY
                    || DraftLimit.reclickAction(true, 3) != DraftLimit.RECLICK_CLEAR_AND_STAY
                    || DraftLimit.reclickAction(true, 0) != DraftLimit.RECLICK_EXIT) {
                System.out.println("FAIL draft reclick rule"); failures++;
            }
            // Legacy over-cap boards trim to first limit-many ghosts.
            {
                int[][] legacy = new int[5][5]; // cap 1
                legacy[0][1] = legacy[2][2] = legacy[4][4]
                        = Eliminations.DRAFT;
                legacy[1][1] = Eliminations.MANUAL_X;
                int removed = DraftLimit.trimExcess(legacy);
                if (removed != 2 || DraftLimit.ghostCount(legacy) != 1
                        || legacy[0][1] != Eliminations.DRAFT
                        || legacy[2][2] != Eliminations.EMPTY
                        || legacy[1][1] != Eliminations.MANUAL_X
                        || DraftLimit.trimExcess(legacy) != 0
                        || DraftLimit.trimExcess(null) != 0) {
                    System.out.println("FAIL draft trim excess");
                    failures++;
                }
                int[][] big = new int[9][9]; // cap 3
                for (int i = 0; i < 6; i++) big[i][i] = Eliminations.DRAFT;
                if (DraftLimit.trimExcess(big) != 3
                        || DraftLimit.ghostCount(big) != 3) {
                    System.out.println("FAIL draft trim 9x9"); failures++;
                }
            }
            System.out.println("draft limit tests done");
            // v1.14 keep screen awake: default ON, persisted under
            // its pref key; flag only while setting on AND activity
            // resumed (foreground play). Paused/backgrounded always
            // clears, off always clears.
            if (!ScreenAwake.DEFAULT_ENABLED
                    || !"keepScreenAwake".equals(ScreenAwake.PREF_KEY)
                    || !ScreenAwake.shouldKeepScreenOn(true, true)
                    || ScreenAwake.shouldKeepScreenOn(true, false)
                    || ScreenAwake.shouldKeepScreenOn(false, true)
                    || ScreenAwake.shouldKeepScreenOn(false, false)) {
                System.out.println("FAIL keep screen awake decision");
                failures++;
            }
            System.out.println("keep screen awake tests done");
            System.out.println("drag erase tests done (pre-fix paintX "
                    + "validated: empty-only, drag-remove was broken)");
        }
        {
            // Daily lock + rollover rules
            if (!GameState.dailyLocked(20261211, 20261211)
                    || GameState.dailyLocked(20261210, 20261211)
                    || GameState.dailyLocked(0, 20261211)) {
                System.out.println("FAIL daily lock rule"); failures++;
            }
            // Launch routing v1.33: Daily unless solved today.
            if (!"daily".equals(GameState.launchMode(0, 20261211))
                    || !"daily".equals(GameState.launchMode(20261210, 20261211))
                    || !"campaign".equals(GameState.launchMode(20261211, 20261211))) {
                System.out.println("FAIL launch mode routing"); failures++;
            }
            GameState yesterday = new GameState();
            yesterday.dailyMode = true;
            yesterday.dailyDateInt = 20261210;
            yesterday.boardSolved = true;
            GameState endless = new GameState();
            if (!yesterday.isStaleDaily(20261211)
                    || yesterday.isStaleDaily(20261210)
                    || endless.isStaleDaily(20261211)) {
                System.out.println("FAIL daily rollover stale check"); failures++;
            }
            System.out.println("daily lock/rollover tests done");
        }
        {
            // Captain repro: endless game, couple of X marks, leave,
            // come back — same board, X marks, timer elapsed, mode.
            // Extended to full state: Mates, red X, hearts, hints +
            // active hint, drafts, counters, undo, paused, settings.
            Puzzle board = Puzzle.forLevel(41, 0); // endless 7x7
            GameState g = new GameState();
            g.dailyMode = false;
            g.level = 41; g.diffPref = 0; g.n = board.n;
            g.grade = board.grade();
            g.state = new int[board.n][board.n];
            int x1 = (board.solutionCol[0] + 1) % board.n;
            int x2 = (board.solutionCol[1] + 2) % board.n;
            g.state[0][x1] = Eliminations.MANUAL_X;  // the couple of X's
            g.state[1][x2] = Eliminations.MANUAL_X;
            g.state[0][board.solutionCol[0]] = Eliminations.MATE;
            g.state[2][(board.solutionCol[2] + 1) % board.n] = Eliminations.WRONG_X;
            g.state[3][3] = Eliminations.DRAFT;
            g.hearts = 2;
            g.hintR = 1; g.hintC = board.solutionCol[1];
            g.draftMode = true; g.manualPaused = true;
            g.boardDone = false; g.boardSolved = false; g.boardRestarts = 1;
            g.zen = false; g.timerMode = 2; g.draftEnabled = true;
            g.doubleTapDraftExit = false;
            g.elapsedMs = 123_456; g.parMs = 270_000;
            g.remainingMs = g.parMs - g.elapsedMs; g.overtime = false;
            g.attempt.heartsLost = 1; g.attempt.hints = 1;
            g.attempt.drafts = 1; g.attempt.strikes = 1;
            g.attempt.mistakes = 1; g.attempt.actions = 6;
            g.attempt.recorded = false; g.attempt.matePlaced = true;
            int[][] undoGrid = new int[board.n][board.n];
            undoGrid[0][0] = Eliminations.MANUAL_X;
            g.undoEntries.add(new UndoStack.Entry(undoGrid, 3));
            g.undoEntries.add(new UndoStack.Entry(
                    new int[board.n][board.n], 2));

            String saved = g.encode();
            // "relaunch": regenerate board from identity, decode fresh
            Puzzle regen = Puzzle.forLevel(41, 0);
            GameState back = GameState.decode(saved);
            if (back == null || back.dailyMode || back.level != 41
                    || back.n != regen.n || back.grade != regen.grade()
                    || !Arrays.deepEquals(regen.region, board.region)
                    || !Arrays.equals(regen.solutionCol, board.solutionCol)
                    || !Arrays.deepEquals(back.state, g.state)
                    || back.state[0][x1] != Eliminations.MANUAL_X
                    || back.state[1][x2] != Eliminations.MANUAL_X
                    || back.elapsedMs != 123_456
                    || back.remainingMs != 270_000 - 123_456
                    || back.hearts != 2 || back.hintR != 1
                    || back.hintC != board.solutionCol[1]
                    || !back.draftMode || !back.manualPaused
                    || back.timerMode != 2 || !back.draftEnabled
                    || back.doubleTapDraftExit
                    || back.boardRestarts != 1
                    || back.attempt.heartsLost != 1 || back.attempt.hints != 1
                    || back.attempt.drafts != 1 || back.attempt.strikes != 1
                    || back.attempt.mistakes != 1 || back.attempt.actions != 6
                    || back.attempt.recorded || !back.attempt.matePlaced
                    || back.undoEntries.size() != 2
                    || back.undoEntries.get(0).hearts != 3
                    || back.undoEntries.get(0).state[0][0] != Eliminations.MANUAL_X
                    || back.undoEntries.get(1).hearts != 2) {
                System.out.println("FAIL full state restore repro"); failures++;
            }
            // solved daily snapshot round-trips its lock flags
            GameState daily = new GameState();
            daily.dailyMode = true; daily.dailyDateInt = 20261211;
            daily.n = 7; daily.grade = 4; daily.hearts = 3;
            daily.state = new int[7][7];
            daily.boardDone = true; daily.boardSolved = true;
            daily.attempt.recorded = true;
            GameState dailyBack = GameState.decode(daily.encode());
            if (dailyBack == null || !dailyBack.boardSolved
                    || !dailyBack.boardDone || !dailyBack.attempt.recorded
                    || dailyBack.isStaleDaily(20261211)
                    || !dailyBack.isStaleDaily(20261212)) {
                System.out.println("FAIL daily lock snapshot"); failures++;
            }
            // corrupt snapshots decode to null, never partial
            if (GameState.decode(null) != null
                    || GameState.decode("garbage") != null
                    || GameState.decode(saved.substring(0, saved.length() / 2)) != null
                    || GameState.decode(saved.replaceFirst("7", "99")) != null) {
                System.out.println("FAIL corrupt game state"); failures++;
            }
            // Legacy v1 save (pre-v1.13 wire format) still decodes:
            // double-tap-exits-draft defaults on, ghosts intact
            // (caller trims over-cap legacy ghosts on restore).
            String legacyV1 = "1|0|41|0|0|7|3|2|-1|-1|1|0|0|0|0|0|0|1"
                    + "|60000|210000|0|270000|0,0,4,0,0,4,0"
                    + "|0000000000000000400000000000004000000000000000000"
                    + "|0";
            GameState legacy = GameState.decode(legacyV1);
            if (legacy == null || !legacy.doubleTapDraftExit
                    || !legacy.draftMode || !legacy.draftEnabled
                    || legacy.attempt.drafts != 4
                    || DraftLimit.ghostCount(legacy.state) != 2
                    || DraftLimit.trimExcess(legacy.state) != 0) {
                System.out.println("FAIL legacy v1 game state migration");
                failures++;
            }
            System.out.println("full save/restore tests done");
        }


        {
            // Daily flame streak: alive yesterday->today pending,
            // includes today once solved, missed full day = 0.
            int today = 20261211, yesterday = 20261210;
            if (GameState.effectiveDailyStreak(5, yesterday, today, yesterday) != 5
                    || GameState.effectiveDailyStreak(6, today, today, yesterday) != 6
                    || GameState.effectiveDailyStreak(5, 20261209, today, yesterday) != 0
                    || GameState.effectiveDailyStreak(5, 0, today, yesterday) != 0
                    || GameState.nextDailyStreak(5, yesterday, today, yesterday) != 6
                    || GameState.nextDailyStreak(5, 20261209, today, yesterday) != 1
                    || GameState.nextDailyStreak(0, 0, today, yesterday) != 1
                    || GameState.nextDailyStreak(6, today, today, yesterday) != 6) {
                System.out.println("FAIL daily streak rules"); failures++;
            }
            if (ModeStreaks.afterSolve(0)!=1||ModeStreaks.afterSolve(4)!=5
                    ||ModeStreaks.afterBreak(4,true)!=0||ModeStreaks.afterBreak(4,false)!=4
                    ||!"Campaign streak".equals(ModeStreaks.label(false,true))) {
                System.out.println("FAIL per-mode streak rules"); failures++; }
            // Daily manual restart unavailable; Endless allowed.
            // (Heart-exhaustion internal restart keeps existing
            // behaviour: recorded restarted, hearts refilled,
            // counters/clock reset — covered by stats semantics.)
            if (GameState.manualRestartAvailable(true)
                    || !GameState.manualRestartAvailable(false)) {
                System.out.println("FAIL manual restart availability"); failures++;
            }
            // Endless streak semantics (explicit, unchanged): solve
            // increments, abandoned resets, restarted (incl. losing
            // all hearts then restarting) leaves it unchanged.
            Stats.Aggregates agg = new Stats.Aggregates();
            long t = 1_700_000_000_000L;
            agg.add(new Stats.Record(t, "endless", 1, 5, 1,
                    Stats.RESULT_SOLVED, 1000, 1000, 0, 0, 0, 0, 0, true));
            agg.add(new Stats.Record(t + 1, "endless", 2, 5, 1,
                    Stats.RESULT_RESTARTED, 1000, 1000, 3, 0, 0, 3, 0, false));
            agg.add(new Stats.Record(t + 2, "endless", 2, 5, 1,
                    Stats.RESULT_ABANDONED, 1000, 1000, 0, 0, 0, 0, 0, false));
            if (!agg.encode().startsWith("0;0;")) { System.out.println("FAIL retired streak placeholders"); failures++; }
            System.out.println("restart semantics tests done");
        }


        {
            // Both slots tracked simultaneously: mutate Daily and
            // Endless, switch/relaunch-restore both exact; an
            // Endless change discards the old endless slot.
            java.util.Map<String, String> slots =
                    new java.util.HashMap<>(); // SharedPreferences stand-in
            GameState dailySlot = new GameState();
            dailySlot.dailyMode = true; dailySlot.dailyDateInt = 20261211;
            dailySlot.n = 7; dailySlot.grade = 4; dailySlot.hearts = 2;
            dailySlot.state = new int[7][7];
            dailySlot.state[0][1] = Eliminations.MANUAL_X;
            dailySlot.state[1][2] = Eliminations.DRAFT;
            dailySlot.elapsedMs = 60_000; dailySlot.parMs = 330_000;
            dailySlot.remainingMs = 270_000;
            dailySlot.attempt.hints = 1; dailySlot.hintR = 2; dailySlot.hintC = 3;
            GameState endlessSlot = new GameState();
            endlessSlot.dailyMode = false; endlessSlot.level = 41;
            endlessSlot.diffPref = 0; endlessSlot.n = 7;
            endlessSlot.grade = 3; endlessSlot.hearts = 3;
            endlessSlot.state = new int[7][7];
            endlessSlot.state[4][4] = Eliminations.MANUAL_X;
            endlessSlot.state[0][0] = Eliminations.MATE;
            endlessSlot.elapsedMs = 30_000; endlessSlot.parMs = 270_000;
            endlessSlot.remainingMs = 240_000;
            slots.put("savedDaily", dailySlot.encode());
            slots.put("savedEndless", endlessSlot.encode());
            slots.put("lastModeDaily", "1");
            // switch to Endless, mutate it, switch back, relaunch:
            GameState endlessBack = GameState.decode(slots.get("savedEndless"));
            endlessBack.state[5][5] = Eliminations.MANUAL_X;
            endlessBack.elapsedMs = 45_000;
            slots.put("savedEndless", endlessBack.encode());
            slots.put("lastModeDaily", "0");
            GameState dailyBack = GameState.decode(slots.get("savedDaily"));
            GameState endlessBack2 = GameState.decode(slots.get("savedEndless"));
            if (dailyBack == null || endlessBack2 == null
                    || !dailyBack.matchesDaily(20261211)
                    || dailyBack.state[0][1] != Eliminations.MANUAL_X
                    || dailyBack.state[1][2] != Eliminations.DRAFT
                    || dailyBack.hearts != 2 || dailyBack.attempt.hints != 1
                    || dailyBack.hintR != 2 || dailyBack.elapsedMs != 60_000
                    || !endlessBack2.matchesEndless(41, 0)
                    || endlessBack2.state[4][4] != Eliminations.MANUAL_X
                    || endlessBack2.state[5][5] != Eliminations.MANUAL_X
                    || endlessBack2.state[0][0] != Eliminations.MATE
                    || endlessBack2.elapsedMs != 45_000
                    || !"0".equals(slots.get("lastModeDaily"))) {
                System.out.println("FAIL dual-slot switch/restore"); failures++;
            }
            // Endless change (new level / size / difficulty) discards
            if (endlessBack2.matchesEndless(42, 0)
                    || endlessBack2.matchesEndless(41, 4)
                    || endlessBack2.matchesEndless(61, 0)
                    || dailyBack.matchesDaily(20261212)) {
                System.out.println("FAIL endless change discard rule"); failures++;
            }
            if (!Stats.resultLabel(Stats.RESULT_ABANDONED).contains("Abandoned")
                    || !Stats.resultLabel(Stats.RESULT_SOLVED).contains("Solved")
                    || !Stats.resultLabel(Stats.RESULT_RESTARTED).contains("Restarted")) {
                System.out.println("FAIL result labels"); failures++;
            }
            System.out.println("dual-slot daily/endless tests done");
        }


        {
            // v1.15 Finish it: simultaneous forced singles only.
            // Synthetic 5x5: region = row, solution 0,2,4,1,3.
            int[][] reg = new int[5][5];
            for (int r = 0; r < 5; r++) Arrays.fill(reg[r], r);
            int[] sol = {0, 2, 4, 1, 3};
            int[][] st = new int[5][5];
            // Midgame: nothing placed, real deduction remains.
            if (AutoFinish.remainingCells(reg, sol, st) != null) {
                System.out.println("FAIL finish midgame triggers");
                failures++;
            }
            // Place rows 0-2. Row 3 is then a single (col 1), but
            // row 4 still has cols 1 and 3: cascade-only, no button.
            st[0][0] = st[1][2] = st[2][4] = Eliminations.MATE;
            if (AutoFinish.remainingCells(reg, sol, st) != null) {
                System.out.println("FAIL finish cascade-only triggers");
                failures++;
            }
            // Manual X on row4 col1 makes both remaining rows
            // simultaneous singles: triggers, row order.
            st[4][1] = Eliminations.MANUAL_X;
            java.util.List<int[]> rem =
                    AutoFinish.remainingCells(reg, sol, st);
            if (rem == null || rem.size() != 2
                    || rem.get(0)[0] != 3 || rem.get(0)[1] != 1
                    || rem.get(1)[0] != 4 || rem.get(1)[1] != 3) {
                System.out.println("FAIL finish forced endgame");
                failures++;
            }
            // Wrong red X is a sound elimination: still triggers.
            st[4][1] = Eliminations.WRONG_X;
            if (AutoFinish.remainingCells(reg, sol, st) == null) {
                System.out.println("FAIL finish wrong-X blocks");
                failures++;
            }
            // Draft ghost eliminates nothing: on a candidate it
            // keeps the row unforced; on the solution it is fine.
            st[4][1] = Eliminations.DRAFT;
            if (AutoFinish.remainingCells(reg, sol, st) != null) {
                System.out.println("FAIL finish draft eliminates");
                failures++;
            }
            st[4][1] = Eliminations.MANUAL_X;
            st[4][3] = Eliminations.DRAFT;
            if (AutoFinish.remainingCells(reg, sol, st) == null) {
                System.out.println("FAIL finish draft on solution");
                failures++;
            }
            st[4][3] = Eliminations.EMPTY;
            // Manual X contradicting the solution hides the button.
            st[3][1] = Eliminations.MANUAL_X;
            if (AutoFinish.remainingCells(reg, sol, st) != null) {
                System.out.println("FAIL finish manual-X contradiction");
                failures++;
            }
            st[3][1] = Eliminations.EMPTY;
            // Misplaced Mate / solved board / malformed: no button.
            int[][] bad = new int[5][5];
            bad[0][1] = Eliminations.MATE;
            int[][] done = new int[5][5];
            for (int r = 0; r < 5; r++) done[r][sol[r]] = Eliminations.MATE;
            if (AutoFinish.remainingCells(reg, sol, bad) != null
                    || AutoFinish.remainingCells(reg, sol, done) != null
                    || AutoFinish.remainingCells(null, sol, st) != null
                    || AutoFinish.remainingCells(reg, null, st) != null
                    || AutoFinish.remainingCells(reg, sol, null) != null) {
                System.out.println("FAIL finish invalid/solved");
                failures++;
            }
            // Visibility: setting, Draft, done/locked, paused,
            // generating and remaining count all gate the pill.
            if (!AutoFinish.DEFAULT_ENABLED
                    || !"finishItEnabled".equals(AutoFinish.PREF_KEY)
                    || !AutoFinish.shouldShow(true, false, false,
                            false, false, 2)
                    || AutoFinish.shouldShow(false, false, false,
                            false, false, 2)
                    || AutoFinish.shouldShow(true, true, false,
                            false, false, 2)
                    || AutoFinish.shouldShow(true, false, true,
                            false, false, 2)
                    || AutoFinish.shouldShow(true, false, false,
                            true, false, 2)
                    || AutoFinish.shouldShow(true, false, false,
                            false, true, 2)
                    || AutoFinish.shouldShow(true, false, false,
                            false, false, 0)) {
                System.out.println("FAIL finish visibility");
                failures++;
            }
            // Real generated board: all but last Mate placed is a
            // forced single; empty board is not.
            Puzzle fp = Puzzle.forLevel(41, 0);
            int[][] fst = new int[fp.n][fp.n];
            if (AutoFinish.remainingCells(fp.region, fp.solutionCol,
                    fst) != null) {
                System.out.println("FAIL finish fresh board triggers");
                failures++;
            }
            for (int r = 0; r < fp.n - 1; r++)
                fst[r][fp.solutionCol[r]] = Eliminations.MATE;
            // The last row may still have stray candidates; X them
            // (as a player's marks would) except the solution.
            for (int c = 0; c < fp.n; c++)
                if (c != fp.solutionCol[fp.n - 1]
                        && fst[fp.n - 1][c] == Eliminations.EMPTY)
                    fst[fp.n - 1][c] = Eliminations.MANUAL_X;
            rem = AutoFinish.remainingCells(fp.region, fp.solutionCol,
                    fst);
            if (rem == null || rem.size() != 1
                    || rem.get(0)[0] != fp.n - 1) {
                System.out.println("FAIL finish generated endgame");
                failures++;
            }
            // Stats: autofinished solves count as solved and can
            // be clean (v1.21), surviving record/aggregate trips.
            AttemptTracker fat = new AttemptTracker();
            fat.reset();
            if (!fat.isClean()) {
                System.out.println("FAIL finish attempt clean pre");
                failures++;
            }
            fat.autofinished = true;
            if (!fat.isClean()) {
                System.out.println("FAIL autofinished can be clean");
                failures++;
            }
            fat.hints = 1;
            if (fat.isClean()) {
                System.out.println("FAIL hinted autofinish clean");
                failures++;
            }
            fat.hints = 0; fat.heartsLost = 1;
            if (fat.isClean()) {
                System.out.println("FAIL heart-lost autofinish clean");
                failures++;
            }
            fat.reset();
            if (fat.autofinished || !fat.isClean()) {
                System.out.println("FAIL autofinished reset");
                failures++;
            }
            Stats.Aggregates fagg = new Stats.Aggregates();
            Stats.Record frec = new Stats.Record(1_700_000_000_000L,
                    "endless", 41, 7, 3, Stats.RESULT_SOLVED,
                    100_000, 270_000, 0, 0, 0, 0, 0, true, true);
            if (!frec.clean || !frec.autofinished
                    || !Stats.resultLabel(frec).contains("autofinished")) {
                System.out.println("FAIL autofinished record clean");
                failures++;
            }
            fagg.add(frec);
            if (fagg.overall.solved != 1 || fagg.overall.clean != 1
                    || fagg.overall.autofinished != 1
                    || fagg.firstCleanSolve != 1_700_000_000_000L) {
                System.out.println("FAIL autofinished aggregates");
                failures++;
            }
            Stats.Aggregates fback =
                    Stats.Aggregates.decode(fagg.encode());
            String flog = Stats.appendToLog("", frec);
            java.util.List<Stats.Record> fparsed = Stats.parseLog(flog);
            if (fback.overall.autofinished != 1
                    || fparsed.size() != 1
                    || !fparsed.get(0).autofinished
                    || !fparsed.get(0).clean) {
                System.out.println("FAIL autofinished round-trip");
                failures++;
            }
            // Pre-v1.21 autofinished row stored clean=0; decode
            // heals it when hearts/hints/strikes are all zero,
            // and leaves hinted autofinished rows unclean.
            String oldAuto = "1700000000000,endless,41,7,3,0,"
                    + "100000,270000,0,0,0,0,0,0,1,0";
            String oldAutoHinted = "1700000000000,endless,41,7,3,0,"
                    + "100000,270000,0,1,0,0,0,0,1,0";
            java.util.List<Stats.Record> aParsed =
                    Stats.parseLog(oldAuto + "\n" + oldAutoHinted);
            if (aParsed.size() != 2 || !aParsed.get(0).clean
                    || aParsed.get(1).clean) {
                System.out.println("FAIL autofinished clean heal");
                failures++;
            }
            // Legacy 14-field record + 12-field bucket still decode.
            String legacyRec = "1700000000000,endless,41,7,3,0,"
                    + "100000,270000,0,0,0,0,0,1";
            java.util.List<Stats.Record> lparsed =
                    Stats.parseLog(legacyRec);
            if (lparsed.size() != 1 || lparsed.get(0).autofinished
                    || !lparsed.get(0).clean) {
                System.out.println("FAIL legacy record decode");
                failures++;
            }
            // GameState v3 round-trips the autofinished flag.
            GameState fg = new GameState();
            fg.level = 41; fg.n = 7; fg.grade = 3; fg.hearts = 3;
            fg.state = new int[7][7];
            fg.attempt.autofinished = true;
            GameState fgBack = GameState.decode(fg.encode());
            if (fgBack == null || !fgBack.attempt.autofinished) {
                System.out.println("FAIL autofinished snapshot");
                failures++;
            }
            System.out.println("finish-it tests done");
        }


        {
            // Technique taxonomy: one table, pipeline order and
            // grade tiers pinned (subset = Hard, arc = Expert).
            {
                Technique[] pipe = Technique.hintPipeline();
                int[] declared = HintLadder.pipelineTechniques();
                boolean ok = pipe.length == 9
                        && Technique.SUBSET.grade == Puzzle.GRADE_HARD
                        && Technique.ARC.grade == Puzzle.GRADE_EXPERT
                        && Technique.SINGLE_ROW.grade
                                == Puzzle.GRADE_EASY
                        && "Subset".equals(Technique.SUBSET.displayName)
                        && !Technique.DEEP_CONTRADICTION.hintDetector;
                // Declared detectors follow taxonomy order
                // (singles collapse to one detector entry).
                int prev = -1;
                for (int id : declared) {
                    int ord = Technique.byId(id).pipelineOrder;
                    if (ord <= prev) ok = false;
                    prev = ord;
                }
                if (!ok) {
                    System.out.println("FAIL technique taxonomy");
                    failures++;
                }
            }
            // v1.16 hint ladder: deduction soundness + progression.
            int[][] reg = new int[5][5];
            for (int r = 0; r < 5; r++) Arrays.fill(reg[r], r);
            int[] sol = {0, 2, 4, 1, 3};
            int[][] st = new int[5][5];
            st[0][0] = st[1][2] = st[2][4] = Eliminations.MATE;
            st[4][1] = Eliminations.MANUAL_X;
            HintLadder.Deduction d =
                    HintLadder.find(reg, sol, st);
            if (d == null || d.technique != HintLadder.SINGLE_ROW
                    || d.targetR != 3 || d.targetC != 1
                    || d.highlight.size() != 5
                    || !d.step2Cells.isEmpty()) { // live-candidate rings only
                System.out.println("FAIL ladder row single");
                failures++;
            }
            // Step texts: nudge names technique, reveal only at 3.
            String e1 = d.explain(1);
            String e2 = d.explain(2);
            String e3 = d.explain(3);
            if (!e1.contains("Nudge") || !e1.contains("Row single")
                    || e1.contains("Do this")
                    || !e2.contains("Chain")
                    || !e3.contains("Do this")
                    || !e3.contains("Place the Mate at row 4, column 2")) {
                System.out.println("FAIL ladder step texts");
                failures++;
            }
            // Same deduction after an unrelated mark: same key, so
            // escalation stays free on the paid ladder.
            st[4][0] = Eliminations.MANUAL_X;
            HintLadder.Deduction dSame =
                    HintLadder.find(reg, sol, st);
            if (dSame == null || !dSame.key.equals(d.key)) {
                System.out.println("FAIL ladder same key");
                failures++;
            }
            // Progression + charging simulation (MainActivity flow):
            // credit once at step 1, free steps 2/3, already at 3,
            // budget of 3 ladders then exhausted, Zen unlimited.
            int hintsUsed = 0, step = 0;
            String key = null;
            for (int tap = 1; tap <= 4; tap++) {
                boolean same = key != null && key.equals(d.key);
                int dec = HintPolicy.decide(true, same, step,
                        false, hintsUsed);
                if (tap == 1 && dec != HintPolicy.USE_CREDIT) failures++;
                if ((tap == 2 || tap == 3)
                        && dec != HintPolicy.ESCALATE_FREE) failures++;
                if (tap == 4 && dec != HintPolicy.ALREADY_REVEALED)
                    failures++;
                if (dec == HintPolicy.USE_CREDIT) {
                    hintsUsed++; step = 1; key = d.key;
                } else if (dec == HintPolicy.ESCALATE_FREE) step++;
            }
            if (hintsUsed != 1 || step != 3) {
                System.out.println("FAIL ladder charging sim hints="
                        + hintsUsed + " step=" + step);
                failures++;
            }
            // Two more ladders fit, the fourth new one is refused.
            if (HintPolicy.decide(true, false, 0, false, 2)
                    != HintPolicy.USE_CREDIT
                    || HintPolicy.decide(true, false, 0, false, 3)
                    != HintPolicy.BUDGET_EXHAUSTED
                    || HintPolicy.decide(true, false, 0, true, 3)
                    != HintPolicy.FREE_ZEN) {
                System.out.println("FAIL ladder budget sim");
                failures++;
            }
            // Pointing synthetic: colour 3 confined to row 3.
            int[][] preg = new int[5][5];
            for (int r = 0; r < 5; r++) Arrays.fill(preg[r], r);
            preg[3][0] = 0; preg[3][2] = 1; preg[3][4] = 2;
            HintLadder.Deduction pd = HintLadder.find(preg, sol,
                    new int[5][5]);
            if (pd == null || pd.technique != HintLadder.POINTING
                    || pd.targetR != 3 || pd.targetC != 1
                    || pd.step2Cells.size() != 3) {
                System.out.println("FAIL ladder pointing "
                        + (pd == null ? "null" : pd.name));
                failures++;
            }
            // Blocked colour: manual X on the solution cell.
            int[][] bst = new int[5][5];
            bst[3][1] = Eliminations.MANUAL_X;
            for (int c = 0; c < 5; c++)
                if (c != 1) bst[3][c] = Eliminations.MANUAL_X;
            HintLadder.Deduction bd = HintLadder.find(reg, sol, bst);
            if (bd == null || bd.technique != HintLadder.BLOCKED
                    || bd.targetR != 3 || bd.targetC != 1) {
                System.out.println("FAIL ladder blocked");
                failures++;
            }
            // Hall band subset (Lv190 shape): bottom 3 rows hold
            // only green/teal/sky candidates, teal has one square
            // in the band (row 5, column 4, forced), and sky
            // squares touching it are out. Must be labelled
            // Subset (Hard), never Chain/Nudge fallback.
            {
                int[][] hreg = new int[6][6];
                int[][] hst = new int[6][6];
                int[] hsol = {0, 2, 4, 1, 3, 5};
                int[][] cand = {
                    {1,1,0},{1,2,2},{1,3,4},{1,4,4},{1,6,2},
                    {2,1,0},{2,3,1},{2,5,2},{2,6,3},
                    {3,1,1},{3,2,0},{3,4,1},{3,5,2},
                    {4,1,3},{4,2,3},{4,3,5},{4,6,5},
                    {5,1,3},{5,4,4},{5,6,5},
                    {6,2,3},{6,3,3},{6,5,5},{6,6,5}};
                for (int r = 0; r < 6; r++)
                    Arrays.fill(hst[r], Eliminations.MANUAL_X);
                for (int[] x : cand) {
                    hreg[x[0]-1][x[1]-1] = x[2];
                    hst[x[0]-1][x[1]-1] = 0;
                }
                HintLadder.Deduction hd =
                        HintLadder.find(hreg, hsol, hst);
                boolean touchRinged = false;
                if (hd != null)
                    for (int[] e : hd.step2Cells)
                        if (e[0] == 5 && e[1] == 4) touchRinged = true;
                if (hd == null || hd.technique != HintLadder.SUBSET
                        || !"Subset".equals(hd.name)
                        || !hd.key.contains("HALL:bandrows")
                        || !hd.chain.contains("rows 4")
                        || !hd.chain.contains("3 rows, 3 colours")
                        || !hd.chain.contains("row 5, column 4")
                        || !hd.action.contains("Place the teal Mate")
                        || hd.targetR != 5 || hd.targetC != 5
                        || !touchRinged) {
                    System.out.println("FAIL ladder hall band subset "
                            + (hd == null ? "null"
                                    : hd.name + " " + hd.key));
                    failures++;
                }
            }
            // Nudge fallback: regions = columns, nothing forced;
            // labelled Nudge, one verified elimination, no fake
            // technique name.
            int[][] nreg = new int[5][5];
            for (int r = 0; r < 5; r++)
                for (int c = 0; c < 5; c++) nreg[r][c] = c;
            HintLadder.Deduction nd = HintLadder.find(nreg, sol,
                    new int[5][5]);
            if (nd == null || nd.technique != HintLadder.NUDGE
                    || !"Nudge".equals(nd.name)
                    || nd.step2Cells.size() != 1
                    || sol[nd.step2Cells.get(0)[0]]
                            == nd.step2Cells.get(0)[1]
                    || sol[nd.targetR] != nd.targetC) {
                System.out.println("FAIL ladder nudge fallback");
                failures++;
            }
            // Solved board: no deduction.
            int[][] doneSt = new int[5][5];
            for (int r = 0; r < 5; r++)
                doneSt[r][sol[r]] = Eliminations.MATE;
            if (HintLadder.find(reg, sol, doneSt) != null) {
                System.out.println("FAIL ladder solved board");
                failures++;
            }
            // Generated boards: every technique occurs, every
            // deduction sound (target is solution, step-2 cells
            // never solution cells outside blocked suspects).
            int[] techCount = new int[10];
            for (int n = 5; n <= 9; n++)
                for (int i = 0; i < 60; i++) {
                    Puzzle hp = Puzzle.generate(n,
                            new Random(4242L + n * 10000 + i));
                    for (int variant = 0; variant < 2; variant++) {
                        int[][] hst = new int[n][n];
                        if (variant == 1)
                            for (int r = 0; r < n; r += 2)
                                hst[r][hp.solutionCol[r]]
                                        = Eliminations.MATE;
                        HintLadder.Deduction hd = HintLadder.find(
                                hp.region, hp.solutionCol, hst);
                        if (hd == null) {
                            System.out.println("FAIL ladder null n="
                                    + n);
                            failures++;
                            continue;
                        }
                        techCount[hd.technique]++;
                        if (hp.solutionCol[hd.targetR] != hd.targetC
                                || hd.highlight.isEmpty()) {
                            System.out.println("FAIL ladder unsound "
                                    + hd.name);
                            failures++;
                        }
                        // v1.25 ladder texts + guards, every class
                        if (hd.lookAt == null || !hd.lookAt.contains("Nudge")
                                || hd.chain == null || !hd.chain.contains("Chain")
                                || hd.action == null || !hd.action.contains("Do this")
                                || hd.lookAt.contains("Do this")) {
                            System.out.println("FAIL ladder texts " + hd.name);
                            failures++;
                        }
                        if (hst[hd.targetR][hd.targetC] == Eliminations.MATE) {
                            System.out.println("FAIL ladder satisfied target");
                            failures++;
                        }
                        if (hd.technique != HintLadder.BLOCKED)
                            for (int[] e : hd.step2Cells) {
                                int sv = hst[e[0]][e[1]];
                                if (sv == Eliminations.MANUAL_X
                                        || sv == Eliminations.WRONG_X
                                        || sv == Eliminations.MATE
                                        || Eliminations.isAutoX(
                                                hp.region, hst, e[0], e[1])) {
                                    System.out.println(
                                            "FAIL ladder rings dead cell "
                                            + hd.name);
                                    failures++;
                                }
                                if (hp.solutionCol[e[0]] == e[1]) {
                                    System.out.println(
                                            "FAIL ladder elim is "
                                            + "solution " + hd.name);
                                    failures++;
                                }
                            }
                    }
                }
            for (int tech : new int[]{HintLadder.SINGLE_ROW,
                    HintLadder.SINGLE_COL, HintLadder.SINGLE_REGION,
                    HintLadder.POINTING, HintLadder.LOCKING,
                    HintLadder.SUBSET, HintLadder.ARC}) {
                if (techCount[tech] == 0) {
                    System.out.println("FAIL ladder technique missing "
                            + HintLadder.nameFor(tech, null));
                    failures++;
                }
            }
            System.out.printf("ladder techniques: row=%d col=%d "
                    + "colour=%d pointing=%d locking=%d subset=%d "
                    + "arc=%d nudge=%d%n",
                    techCount[HintLadder.SINGLE_ROW],
                    techCount[HintLadder.SINGLE_COL],
                    techCount[HintLadder.SINGLE_REGION],
                    techCount[HintLadder.POINTING],
                    techCount[HintLadder.LOCKING],
                    techCount[HintLadder.SUBSET],
                    techCount[HintLadder.ARC],
                    techCount[HintLadder.NUDGE]);
            // GameState v4 round-trips ladder + budget counter.
            GameState hg = new GameState();
            hg.level = 41; hg.n = 7; hg.grade = 3; hg.hearts = 2;
            hg.state = new int[7][7];
            hg.attempt.hints = 2;
            hg.hintStep = 2;
            hg.hintTechnique = HintLadder.POINTING;
            hg.hintTargetR = 3; hg.hintTargetC = 1;
            hg.hintKey = "POINTING:region3:row3";
            hg.hintHighlight = new boolean[7][7];
            hg.hintHighlight[3][1] = hg.hintHighlight[3][3] = true;
            hg.hintStep2 = new boolean[7][7];
            hg.hintStep2[3][0] = true;
            GameState hgBack = GameState.decode(hg.encode());
            if (hgBack == null || hgBack.hintStep != 2
                    || hgBack.hintTechnique != HintLadder.POINTING
                    || hgBack.hintTargetR != 3
                    || !"POINTING:region3:row3".equals(hgBack.hintKey)
                    || !hgBack.hintHighlight[3][3]
                    || !hgBack.hintStep2[3][0]
                    || hgBack.attempt.hints != 2
                    || hgBack.hearts != 2
                    || HintPolicy.hintsLeft(hgBack.attempt.hints)
                            != 1) {
                System.out.println("FAIL ladder snapshot round-trip");
                failures++;
            }
            // Legacy v3 save (pre-ladder): hints count toward the
            // budget, hearts unchanged, ladder defaults to none
            // (caller migrates the glowing hint to revealed).
            String legacyV3 = "3|0|41|0|0|7|3|1|2|4|0|0|0|0|0|0|0|1"
                    + "|60000|210000|0|270000|2,5,0,2,2,9,0,0|1"
                    + "|" + "0".repeat(49) + "|0";
            GameState legacy = GameState.decode(legacyV3);
            if (legacy == null || legacy.hintStep != 0
                    || legacy.hintR != 2 || legacy.hintC != 4
                    || legacy.attempt.hints != 5
                    || legacy.hearts != 1
                    || HintPolicy.hintsLeft(legacy.attempt.hints)
                            != 0) {
                System.out.println("FAIL legacy v3 hint migration");
                failures++;
            }
            System.out.println("hint ladder tests done");
        }


        // ---- personal bests (v1.17): Normal (autofinished
        // counts, badged, can be clean v1.21) vs Zen grids;
        // record detection, tie, assisted badge, backfill ----
        {
            long t = 1_700_000_000_000L;
            PersonalBests pb = new PersonalBests();
            // First recorded Normal solve in a cell sets the record.
            PersonalBests.Outcome o1 = pb.applySolve(7, 4, false,
                    272_400, t, true, 0, 0, 0, false);
            if (o1.kind != PersonalBests.OUTCOME_FIRST || !o1.isRecord()
                    || o1.previousTimeMs != 0 || !o1.clean || o1.zen
                    || pb.get(7, 4, false) == null
                    || pb.get(7, 4, false).timeMs != 272_400
                    || !pb.get(7, 4, false).clean
                    || pb.get(7, 4, true) != null) {
                System.out.println("FAIL pb first recorded"); failures++;
            }
            // Slower solve: no record, standing best reported.
            PersonalBests.Outcome o2 = pb.applySolve(7, 4, false,
                    301_000, t + 1000, true, 0, 0, 0, false);
            if (o2.kind != PersonalBests.OUTCOME_NONE || o2.isRecord()
                    || o2.previousTimeMs != 272_400
                    || pb.get(7, 4, false).timeMs != 272_400) {
                System.out.println("FAIL pb slower no-record"); failures++;
            }
            // Same whole second ties (even fewer ms): earlier
            // record, its date and badge stand.
            PersonalBests.Outcome o3 = pb.applySolve(7, 4, false,
                    272_100, t + 2000, false, 2, 1, 0, false);
            if (o3.kind != PersonalBests.OUTCOME_TIED || o3.isRecord()
                    || pb.get(7, 4, false).timeMs != 272_400
                    || pb.get(7, 4, false).timestamp != t
                    || !pb.get(7, 4, false).clean) {
                System.out.println("FAIL pb tie keeps earlier"); failures++;
            }
            // Faster whole second beats it; assisted (hints/hearts)
            // still counts and is badged assisted.
            PersonalBests.Outcome o4 = pb.applySolve(7, 4, false,
                    271_900, t + 3000, false, 1, 1, 0, false);
            if (o4.kind != PersonalBests.OUTCOME_NEW_RECORD
                    || !o4.isRecord() || o4.clean
                    || o4.previousTimeMs != 272_400
                    || !o4.previousClean
                    || pb.get(7, 4, false).timeMs != 271_900
                    || pb.get(7, 4, false).clean
                    || !"assisted".equals(pb.get(7, 4, false).badge())
                    || pb.get(7, 4, false).hints != 1
                    || pb.get(7, 4, false).heartsLost != 1) {
                System.out.println("FAIL pb new assisted record"); failures++;
            }
            // Autofinished COUNTS in Normal (Captain's call): a
            // faster Finish-it solve takes the record. Clean is
            // decided by hearts/hints only (v1.21): o5's caller
            // says unclean, o6 is clean + autofinished.
            PersonalBests.Outcome o5 = pb.applySolve(7, 4, false,
                    240_000, t + 4000, false, 0, 0, 0, true);
            PersonalBests.Outcome o6 = pb.applySolve(9, 5, false,
                    600_000, t + 4000, true, 0, 0, 0, true);
            if (o5.kind != PersonalBests.OUTCOME_NEW_RECORD
                    || !o5.isRecord() || !o5.autofinished || o5.clean
                    || !"autofinished".equals(o5.badge())
                    || pb.get(7, 4, false).timeMs != 240_000
                    || !pb.get(7, 4, false).autofinished
                    || pb.get(7, 4, false).clean
                    || o6.kind != PersonalBests.OUTCOME_FIRST
                    || !o6.clean
                    || !"clean · autofinished".equals(o6.badge())
                    || pb.get(9, 5, false) == null
                    || !pb.get(9, 5, false).autofinished
                    || !pb.get(9, 5, false).clean
                    || !"clean·auto".equals(
                            pb.get(9, 5, false).shortBadge())) {
                System.out.println("FAIL pb autofinished counts"); failures++;
            }
            // Zen is a separate grid: same cell, independent
            // record; a slow Zen solve never touches Normal and
            // a fast Zen solve does not beat the Normal best.
            PersonalBests.Outcome z1 = pb.applySolve(7, 4, true,
                    500_000, t + 5000, true, 0, 0, 0, false);
            PersonalBests.Outcome z2 = pb.applySolve(7, 4, true,
                    100_000, t + 6000, false, 9, 0, 0, true);
            if (z1.kind != PersonalBests.OUTCOME_FIRST || !z1.zen
                    || z2.kind != PersonalBests.OUTCOME_NEW_RECORD
                    || pb.get(7, 4, true).timeMs != 100_000
                    || !pb.get(7, 4, true).autofinished
                    || pb.get(7, 4, false).timeMs != 240_000
                    || pb.count(false) != 2 || pb.count(true) != 1
                    || pb.fastestOverall(false).timeMs != 240_000
                    || pb.fastestOverall(true).timeMs != 100_000) {
                System.out.println("FAIL pb zen separate"); failures++;
            }
            // Clean final attempt after a restart reads assisted.
            PersonalBests.Outcome o7 = pb.applySolve(5, 1, false,
                    42_000, t + 7000, true, 0, 0, 2, false);
            if (o7.kind != PersonalBests.OUTCOME_FIRST || o7.clean
                    || pb.get(5, 1, false).clean
                    || pb.get(5, 1, false).restarts != 2
                    || pb.fastestOverall(false).size != 5) {
                System.out.println("FAIL pb restarted assisted"); failures++;
            }
            // Encode/decode round-trip (both grids) + corrupt empty.
            PersonalBests pbBack = PersonalBests.decode(pb.encode());
            if (pbBack.count() != pb.count()
                    || pbBack.get(7, 4, false).timeMs != 240_000
                    || !pbBack.get(7, 4, false).autofinished
                    || pbBack.get(7, 4, true).timeMs != 100_000
                    || pbBack.get(5, 1, false).restarts != 2
                    || PersonalBests.decode("garbage").count() != 0
                    || PersonalBests.decode("1;7,4,0,abc,1,1,0,0,0,0")
                            .count() != 0
                    || PersonalBests.decode(null).count() != 0
                    || PersonalBests.decode("").count() != 0) {
                System.out.println("FAIL pb encode/decode"); failures++;
            }
            // Outcome encode/decode (snapshot replay) + corrupt.
            PersonalBests.Outcome oBack =
                    PersonalBests.Outcome.decode(z2.encode());
            if (oBack == null
                    || oBack.kind != PersonalBests.OUTCOME_NEW_RECORD
                    || !oBack.zen || !oBack.autofinished || oBack.clean
                    || oBack.previousTimeMs != 500_000
                    || PersonalBests.Outcome.decode("x") != null
                    || PersonalBests.Outcome.decode("") != null
                    || PersonalBests.Outcome.decode(null) != null) {
                System.out.println("FAIL pb outcome round-trip"); failures++;
            }
            // Backfill from history: fastest per cell per mode;
            // autofinished rows count; abandoned/restarted rows
            // excluded; equal-second keeps earliest date;
            // restarted solve badged assisted. Rows with the
            // v1.17 zen flag land in Zen; legacy rows (no flag,
            // zen=false) land in Normal even if played in Zen —
            // the documented migration limit.
            java.util.List<Stats.Record> hist = new java.util.ArrayList<>();
            hist.add(new Stats.Record(t, "endless", 1, 7, 4,
                    Stats.RESULT_SOLVED, 300_000, 330_000,
                    0, 0, 0, 0, 0, true)); // legacy: Normal
            hist.add(new Stats.Record(t + 10_000, "daily", 20261210,
                    7, 4, Stats.RESULT_SOLVED, 280_500, 330_000,
                    1, 1, 0, 1, 0, false));
            hist.add(new Stats.Record(t + 20_000, "endless", 2, 7, 4,
                    Stats.RESULT_SOLVED, 280_900, 330_000,
                    0, 0, 0, 0, 0, true)); // tie sec, later: loses
            hist.add(new Stats.Record(t + 30_000, "endless", 3, 7, 4,
                    Stats.RESULT_SOLVED, 260_000, 330_000,
                    0, 0, 0, 0, 0, true, true)); // autofinished clean
            hist.add(new Stats.Record(t + 40_000, "endless", 4, 7, 4,
                    Stats.RESULT_ABANDONED, 10_000, 330_000,
                    0, 0, 0, 0, 0, false));
            hist.add(new Stats.Record(t + 50_000, "endless", 5, 9, 5,
                    Stats.RESULT_SOLVED, 600_000, 825_000,
                    0, 0, 0, 0, 1, true)); // restarted: assisted
            hist.add(new Stats.Record(t + 60_000, "endless", 6, 9, 5,
                    Stats.RESULT_RESTARTED, 10_000, 825_000,
                    3, 0, 0, 3, 0, false));
            hist.add(new Stats.Record(t + 70_000, "endless", 7, 7, 4,
                    Stats.RESULT_SOLVED, 150_000, 330_000,
                    0, 5, 0, 0, 0, false, false, true)); // Zen row
            PersonalBests filled = PersonalBests.fromHistory(hist);
            if (filled.count(false) != 2 || filled.count(true) != 1
                    || filled.get(7, 4, false).timeMs != 260_000
                    || !filled.get(7, 4, false).autofinished
                    || !filled.get(7, 4, false).clean
                    || filled.get(7, 4, true).timeMs != 150_000
                    || filled.get(9, 5, false).timeMs != 600_000
                    || filled.get(9, 5, false).clean
                    || filled.get(9, 5, true) != null) {
                System.out.println("FAIL pb backfill"); failures++;
            }
            // Merging the same history again changes nothing
            // (idempotent migration / heal on every launch), and
            // a faster live record is never clobbered by backfill.
            PersonalBests live = new PersonalBests();
            live.applySolve(7, 4, false, 200_000, t + 99_000,
                    true, 0, 0, 0, false);
            if (filled.mergeHistory(hist) != 0
                    || live.mergeHistory(hist) != 2 // 9x5 + Zen 7x4 fill
                    || live.get(7, 4, false).timeMs != 200_000) {
                System.out.println("FAIL pb backfill idempotent"); failures++;
            }
            // Pre-v1.21 PB entry stored clean=0 + autofinished;
            // decode heals it when hints/hearts/restarts are 0.
            PersonalBests healed = PersonalBests.decode(
                    "1;7,4,0,240000," + t + ",0,1,0,0,0");
            if (healed.get(7, 4, false) == null
                    || !healed.get(7, 4, false).clean
                    || !healed.get(7, 4, false).autofinished) {
                System.out.println("FAIL pb clean heal"); failures++;
            }
            // History zen flag round-trips; legacy 15-field rows
            // decode as Normal.
            Stats.Record zenRec = new Stats.Record(t, "endless", 1,
                    7, 4, Stats.RESULT_SOLVED, 100_000, 330_000,
                    0, 0, 0, 0, 0, false, false, true);
            java.util.List<Stats.Record> zenBack = Stats.parseLog(
                    Stats.appendToLog("", zenRec));
            String legacy15 = t + ",endless,1,7,4,0,100000,330000"
                    + ",0,0,0,0,0,1,0";
            java.util.List<Stats.Record> legacyBack =
                    Stats.parseLog(legacy15);
            if (zenBack.size() != 1 || !zenBack.get(0).zen
                    || legacyBack.size() != 1 || legacyBack.get(0).zen
                    || !legacyBack.get(0).clean) {
                System.out.println("FAIL pb history zen flag"); failures++;
            }
            // zenUsed sticks on the attempt and survives the
            // snapshot; reset clears it.
            AttemptTracker zat = new AttemptTracker();
            zat.reset();
            zat.zenUsed = true;
            if (!zat.zenUsed) {
                System.out.println("FAIL pb zenUsed"); failures++;
            }
            zat.reset();
            if (zat.zenUsed) {
                System.out.println("FAIL pb zenUsed reset"); failures++;
            }
            // Reset wipes both grids; pref key is in the wipe list.
            boolean keyListed = false;
            for (String k : Stats.RESET_PREF_KEYS)
                if (PersonalBests.PREF_KEY.equals(k)) keyListed = true;
            filled.reset();
            if (!keyListed || filled.count() != 0
                    || filled.fastestOverall(false) != null
                    || filled.fastestOverall(true) != null) {
                System.out.println("FAIL pb reset"); failures++;
            }
            // GameState v5 round-trips outcome + zenUsed; legacy
            // v4 save (no outcome/zenUsed) still decodes.
            GameState pg = new GameState();
            pg.level = 41; pg.n = 7; pg.grade = 4; pg.hearts = 3;
            pg.state = new int[7][7];
            pg.boardDone = pg.boardSolved = true;
            pg.attempt.recorded = true;
            pg.attempt.zenUsed = true;
            pg.recordOutcome = z2.encode();
            GameState pgBack = GameState.decode(pg.encode());
            if (pgBack == null || !z2.encode().equals(pgBack.recordOutcome)
                    || !pgBack.attempt.zenUsed || !pgBack.boardSolved) {
                System.out.println("FAIL pb snapshot v5"); failures++;
            }
            String legacyV4 = "4|0|41|0|0|7|4|3|-1|-1|0|0|1|1|0|0|0|1"
                    + "|271900|58100|0|330000|1,1,0,1,1,9,1,0|1"
                    + "|0;-1;-1;-1;;;" + "|" + "0".repeat(49) + "|0";
            GameState legacy4 = GameState.decode(legacyV4);
            if (legacy4 == null || legacy4.recordOutcome != null
                    || legacy4.attempt.zenUsed || !legacy4.boardSolved) {
                System.out.println("FAIL pb legacy v4 snapshot"); failures++;
            }
            System.out.println("personal bests tests done");
        }

        // Overlay policy (v1.23 transient hint/draft)
        {
            if (OverlayPolicy.HINT_AUTO_DISMISS) { System.out.println("FAIL hint must not time out"); failures++; }
            if (!OverlayPolicy.dismissHintOnBoardInteraction(true)
                    || OverlayPolicy.dismissHintOnBoardInteraction(false)) { System.out.println("FAIL overlay dismiss"); failures++; }
            if (!OverlayPolicy.clearHintOnEnterDraft(true)
                    || OverlayPolicy.clearHintOnEnterDraft(false)) { System.out.println("FAIL overlay enter draft"); failures++; }
            if (!OverlayPolicy.clearDraftOnHint(true, 0)
                    || !OverlayPolicy.clearDraftOnHint(false, 2)
                    || OverlayPolicy.clearDraftOnHint(false, 0)) { System.out.println("FAIL overlay hint draft"); failures++; }
            if (!OverlayPolicy.bannerTapClearsAll(true, true, 0)
                    || !OverlayPolicy.bannerTapClearsAll(true, false, 1)
                    || OverlayPolicy.bannerTapClearsAll(true, false, 0)
                    || OverlayPolicy.bannerTapClearsAll(false, true, 1)) { System.out.println("FAIL overlay banner tap"); failures++; }
            // Bubble swipe (v1.54): left=next, right=prev, clamp
            // 1..3 no wrap, mostly-horizontal past threshold only.
            if (HintPolicy.swipeDirection(-80, 5, 48) != 1
                    || HintPolicy.swipeDirection(80, -5, 48) != -1
                    || HintPolicy.swipeDirection(-30, 0, 48) != 0
                    || HintPolicy.swipeDirection(-80, 80, 48) != 0
                    || HintPolicy.swipeDirection(0, -90, 48) != 0) {
                System.out.println("FAIL hint swipe direction"); failures++;
            }
            if (HintPolicy.clampStep(0) != 1 || HintPolicy.clampStep(1) != 1
                    || HintPolicy.clampStep(2) != 2 || HintPolicy.clampStep(3) != 3
                    || HintPolicy.clampStep(4) != 3) {
                System.out.println("FAIL hint swipe clamp"); failures++;
            }
            System.out.println("overlay policy tests done");
        }

        // 10x10 + Extreme (v1.24)
        {
            if (Puzzle.sizeForLevel(100) != 9 || Puzzle.sizeForLevel(101) != 10
                    || UiSpec.firstLevelForSize(10) != 101) { System.out.println("FAIL 10x10 band"); failures++; }
            if (DraftLimit.limitForSize(10) != 3) { System.out.println("FAIL draft cap 10"); failures++; }
            if (Puzzle.parSeconds(10, Puzzle.GRADE_EXTREME) != 1200
                    || Puzzle.parSeconds(5, Puzzle.GRADE_EXTREME) != 225
                    || Puzzle.parSeconds(10, Puzzle.GRADE_EASY) != 375) { System.out.println("FAIL par extreme"); failures++; }
            if (!"Extreme".equals(Puzzle.gradeName(6))
                    || !"EXTREME".equals(UiSpec.gradeShort(6))) { System.out.println("FAIL extreme name"); failures++; }
            // threshold: guesses>=2 Extreme, ==1 Master (sample 8x8)
            boolean sawMaster = false, sawExtreme = false;
            for (int i = 0; i < 120 && !(sawMaster && sawExtreme); i++) {
                Puzzle p = Puzzle.generate(8, new Random(424242L + i));
                int g = p.grade();
                if (p.gradeGuesses >= 2 && g != Puzzle.GRADE_EXTREME) { System.out.println("FAIL extreme threshold"); failures++; }
                if (p.gradeGuesses == 1 && g != Puzzle.GRADE_MASTER) { System.out.println("FAIL master threshold"); failures++; }
                if (g == Puzzle.GRADE_MASTER) sawMaster = true;
                if (g == Puzzle.GRADE_EXTREME) sawExtreme = true;
            }
            if (!sawExtreme) { System.out.println("FAIL no extreme sampled"); failures++; }
            // 10x10 board valid + unique
            Puzzle big = Puzzle.generate(10, new Random(777L));
            int[] found = new int[10];
            if (Puzzle.countSolutions(10, big.region, 2, found) != 1
                    || !big.solutionValid()) { System.out.println("FAIL 10x10 board"); failures++; }
            // records/stats include 10x10 Extreme; legacy stats decode
            PersonalBests pb = new PersonalBests();
            PersonalBests.Outcome o = pb.applySolve(10, 6, false, 600000, 1000, true, 0, 0, 0, false);
            if (!o.isRecord() || pb.get(10, 6, false) == null
                    || PersonalBests.decode(pb.encode()).get(10, 6, false) == null) { System.out.println("FAIL pb 10 extreme"); failures++; }
            Stats.Aggregates agg = new Stats.Aggregates();
            String legacy = agg.encode();
            // rebuild a legacy 17-field encoding from a fresh aggregate
            String[] parts = legacy.split(";");
            StringBuilder lb = new StringBuilder();
            for (int i = 0; i < 12; i++) { if (i > 0) lb.append(';'); lb.append(parts[i]); } // 0..11 = header+overall+grades1-5
            for (int i = 13; i < 18; i++) lb.append(';').append(parts[i]);
            // parts: 0-5 header, 6 overall, 7-12 grades, 13-18 sizes;
            // legacy = header+overall+grades1-5+sizes5 (17 fields)
            if (Stats.Aggregates.decode(lb.toString()) == null
                    || Stats.Aggregates.decode(legacy).byGrade.length != 7
                    || Stats.Aggregates.decode(legacy).bySize.length != 6) { System.out.println("FAIL stats legacy decode"); failures++; }
            // daily never Extreme
            Puzzle daily = Puzzle.forDaily(20261220, Puzzle.DAILY_ALGO_RAMP);
            if (daily.n != 7 || daily.grade() > Puzzle.GRADE_MASTER) { System.out.println("FAIL daily cap"); failures++; }
            System.out.println("10x10/extreme tests done");
        }

        // GameConfig centralization (v1.27): delegates agree,
        // tables shaped/monotone, caps match shipped values.
        {
            if (GameConfig.PAR_SECONDS.length != 6
                    || GameConfig.DRAFT_CAPS.length != 6
                    || GameConfig.HEARTS_PER_ATTEMPT != 3
                    || HintPolicy.BUDGET != GameConfig.HINT_BUDGET
                                        || UndoStack.CAP != GameConfig.UNDO_CAP
                    || Stats.LOG_CAP != GameConfig.STATS_LOG_CAP
                    || Puzzle.sizeForLevel(1) != 5
                    || Puzzle.sizeForLevel(20) != 5
                    || Puzzle.sizeForLevel(21) != 6
                    || Puzzle.sizeForLevel(100) != 9
                    || Puzzle.sizeForLevel(101) != 10
                    || Puzzle.sizeForLevel(9999) != 10
                    || DraftLimit.limitForSize(5) != 1
                    || DraftLimit.limitForSize(7) != 2
                    || DraftLimit.limitForSize(10) != 3) {
                System.out.println("FAIL gameconfig"); failures++;
            }
            System.out.println("gameconfig tests done");
            if (!AppVersion.label("1.28", 29).equals("Matedoku 1.28 (29)")
                    || !AppVersion.label(null, 0).equals("Matedoku")
                    || !AppVersion.label("", 29).equals("Matedoku (29)")
                    || !AppVersion.label("1.28", 0).equals("Matedoku 1.28")) {
                System.out.println("FAIL appversion"); failures++;
            }
        }

        { // EndlessRng v1.30
            EndlessRng r=new EndlessRng(42,0,""); long i0=r.drawIndex(),i1=r.drawIndex();
            Puzzle a=Puzzle.forSeed(7,0,r.seedFor(i0)), b=Puzzle.forSeed(7,0,r.seedFor(i0));
            if(i0!=0||i1!=1||a.boardHash()!=b.boardHash()){System.out.println("FAIL endless seed");failures++;}
            r.markSeen(a.boardHash()); EndlessRng r2=new EndlessRng(42,r.nextIndex,r.encodeSeen());
            if(!r2.isSeen(a.boardHash())||r2.nextIndex!=2){System.out.println("FAIL endless seen");failures++;}
            r2.reset(99); if(r2.nextIndex!=0||r2.isSeen(a.boardHash())){System.out.println("FAIL endless reset");failures++;}
            GameState g=new GameState();g.n=7;g.state=new int[7][7];g.boardSeed=123456789L;g.boardIndex=77;
            GameState back=GameState.decode(g.encode());
            if(back==null||back.boardSeed!=123456789L||back.boardIndex!=77){System.out.println("FAIL gamestate v8");failures++;}
            if(GameConfig.SEED_EPOCH!=2
                    ||GameConfig.DAILY_SEED_TAG!=0x4D415445444F4B32L
                    ||GameConfig.CAMPAIGN_SEED_TAG!=0x43414D5041494732L
                    ||GameConfig.ENDLESS_SEED_TAG!=0x454E444C45535332L
                    ||GameConfig.LEVEL_SEED_TAG!=0x4C4556454C4D4432L
                    ||new EndlessRng(42,0,"").seedFor(0)
                        !=EndlessRng.splitmix64(42L^GameConfig.ENDLESS_SEED_TAG)){
                System.out.println("FAIL seed epoch");failures++;}
            System.out.println("endless rng tests done");
        }
        { // Campaign v1.32: 200-level ladder
            int chapterSum=0;for(int c:GameConfig.CAMPAIGN_CHAPTER_LEVELS)chapterSum+=c;
            if(Campaign.TOTAL_LEVELS!=200||chapterSum!=200){System.out.println("FAIL campaign total");failures++;}
            int[][] bounds={{1,5},{28,5},{29,6},{58,6},{59,7},{90,7},{91,8},{124,8},{125,9},{160,9},{161,10},{200,10}};
            for(int[] bd:bounds)if(Campaign.sizeFor(bd[0])!=bd[1]){System.out.println("FAIL campaign size "+bd[0]);failures++;}
            if(Campaign.gradePrefFor(1)!=1||Campaign.gradePrefFor(200)!=6){System.out.println("FAIL campaign grade ends");failures++;}
            for(int l=2;l<=200;l++)if(Campaign.chapterFor(l)==Campaign.chapterFor(l-1)&&Campaign.gradePrefFor(l)<Campaign.gradePrefFor(l-1)){System.out.println("FAIL campaign grade dip "+l);failures++;}
            Puzzle a=Campaign.boardFor(41),b=Campaign.boardFor(41);
            if(a.boardHash()!=b.boardHash()){System.out.println("FAIL campaign deterministic");failures++;}
            Puzzle fin=Campaign.boardFor(200);
            if(fin.n!=10||fin.grade()!=Puzzle.GRADE_EXTREME){System.out.println("FAIL campaign finale n="+fin.n+" grade="+fin.grade());failures++;}
            int[] st=new int[Campaign.TOTAL_LEVELS+1];st[3]=3;st[120]=1;st[200]=2;
            int[] back=Campaign.decodeStars(Campaign.encodeStars(st));
            if(back[3]!=3||back[120]!=1||back[200]!=2||Campaign.totalStars(back)!=6||Campaign.starsFor(true,0,0)!=3){System.out.println("FAIL campaign stars");failures++;}
            // v1.31 120-digit star string carries over, new levels zero.
            StringBuilder old=new StringBuilder();for(int i=0;i<120;i++)old.append(i==2?'3':'0');
            int[] migrated=Campaign.decodeStars(old.toString());
            if(migrated[3]!=3||migrated[121]!=0||migrated[200]!=0){System.out.println("FAIL campaign stars migration");failures++;}
            // Info-bar label v1.34: level shown only in Campaign.
            if(!"7\u00D77 \u00B7 Lv 42/200".equals(UiSpec.infoSizeLabel(7,true,42,200))
                    ||!"7\u00D77".equals(UiSpec.infoSizeLabel(7,false,42,200))){System.out.println("FAIL info size label");failures++;}
            GameState g=new GameState();g.n=7;g.state=new int[7][7];g.campaignMode=true;g.campaignLevel=42;
            GameState gb=GameState.decode(g.encode());
            if(gb==null||!gb.campaignMode||gb.campaignLevel!=42){System.out.println("FAIL gamestate v9");failures++;}
            int[] att=new int[Campaign.TOTAL_LEVELS+1];att[5]=7;
            if(Campaign.decodeInts(Campaign.encodeInts(att))[5]!=7){System.out.println("FAIL campaign attempts codec");failures++;}
            if(Campaign.improveBestMs(0,90000)!=90000||Campaign.improveBestMs(90000,120000)!=90000||Campaign.improveBestMs(90000,60000)!=60000){System.out.println("FAIL campaign best improve-only");failures++;}
            if(GameState.sanitizedDailyStreak(20,20261211,20261211,20261210,java.util.Arrays.asList(20261211))!=1){System.out.println("FAIL streak sanitize legacy20");failures++;}
            if(GameState.sanitizedDailyStreak(3,20261211,20261211,20261210,java.util.Arrays.asList(20261209,20261210,20261211))!=3){System.out.println("FAIL streak sanitize real3");failures++;}
            if(GameState.sanitizedDailyStreak(5,20261201,20261211,20261210,java.util.Arrays.asList(20261201))!=0){System.out.println("FAIL streak sanitize stale");failures++;}
            System.out.println("campaign tests done");
        }
        { // Zen Endless-only v1.52 + legacy pref migration semantics
            if(!ZenPolicy.allowed(false,false)||ZenPolicy.allowed(true,false)||ZenPolicy.allowed(false,true)){System.out.println("FAIL zen allowed");failures++;}
            if(!ZenPolicy.effective(true,false,false)||ZenPolicy.effective(true,true,false)||ZenPolicy.effective(true,false,true)||ZenPolicy.effective(false,false,false)){System.out.println("FAIL zen effective");failures++;}
            System.out.println("zen policy tests done");
        }
        System.out.println(failures == 0 ? "ALL TESTS PASSED" : failures + " FAILURES");
        if (failures > 0) System.exit(1);
    }
}
