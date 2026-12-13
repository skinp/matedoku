package com.matedoku.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Full game-state snapshot: everything needed to quit and come back
 * to the exact same board. Pure Java so the JVM harness can test
 * the serialization round-trip (Captain's repro: endless board +
 * manual X marks + timer elapsed, restored identical).
 *
 * Board identity is by construction, not stored regions: endless
 * boards regenerate deterministically from (level, diffPref) and
 * daily boards from dailyDateInt (see Puzzle), so restoring those
 * keys plus this snapshot reproduces the identical puzzle.
 *
 * Persisted: mode, level, diffPref, daily date, size, grade, cell
 * state (manual X / Mates / red wrong X / drafts), hearts, active
 * hint target, hint-ladder state (step/technique/key/highlight
 * and step-2 masks; the hint budget itself is the attempt hint
 * counter), draft-mode toggle, manual pause, done/solved flags
 * (daily lock), board restarts, zen/timer-mode/draft settings
 * (allow-draft, double-tap-exits-draft), timer
 * elapsed/remaining/overtime/par, attempt counters + recorded
 * flag, and the full undo stack. The draft ghost cap itself is
 * derived from board size (see DraftLimit), so no draft count
 * needs persisting beyond the ghosts in the cell grid.
 * Not persisted (derived or transient, see CODE-REVIEW notes):
 * catsPlaced (recounted), timer engaged/last-tick (re-based on
 * resume), dialog depth, generating flag, gesture state, view state.
 *
 * Wire format v7, pipe-separated; cell grids are row-major digit
 * strings ('0'..'4', Eliminations constants). Corrupt input
 * decodes to null (caller deals a fresh board), never partial.
 * v1 saves (pre-v1.13) still decode: double-tap-exits-draft
 * defaults to on. v2 saves (pre-v1.15) still decode: the attempt
 * tuple has no autofinished flag, which defaults to false.
 * v3 saves (pre-v1.16) still decode: no hint-ladder field, so
 * the ladder defaults to none — the caller migrates a legacy
 * glowing hint (hintR/hintC set) to a revealed ladder and counts
 * already-used hints toward the v1.16 budget, hearts unchanged.
 * Legacy boards carrying more ghosts than the v1.13 size cap are
 * trimmed by the caller on restore. v4 saves (pre-v1.17) still
 * decode: no personal-best outcome field, so a reopened solved
 * board shows the standing best without claiming a new record.
 * v5 saves (pre-v1.18) still decode: no daily-algorithm field,
 * so an in-progress daily regenerates with the legacy
 * algorithm it was dealt under — upgrading never changes
 * today's board mid-day. v6 saves (pre-v1.19) still decode:
 * no matePlaced flag, derived from the grid/counters (a Mate
 * on the board, a heart lost, or a hint spent means the
 * attempt had started).
 */
public final class GameState {
    public boolean dailyMode;
    public int level, diffPref, dailyDateInt, n, grade;
    public int[][] state;
    public int hearts, hintR = -1, hintC = -1;
    // v1.16 hint ladder (step 0 = no ladder). Masks are n x n,
    // null when no ladder is active.
    public int hintStep, hintTechnique;
    public int hintTargetR = -1, hintTargetC = -1;
    public String hintKey;
    public boolean[][] hintHighlight, hintStep2;
    public boolean draftMode, manualPaused, boardDone, boardSolved;
    public int boardRestarts;
    public boolean zen, draftEnabled;
    public boolean doubleTapDraftExit = true;
    public int timerMode;
    public long elapsedMs, remainingMs, parMs;
    public boolean overtime;
    public final AttemptTracker attempt = new AttemptTracker();
    // v1.17 personal-best outcome for a solved board (encoded
    // PersonalBests.Outcome), null when none was recorded.
    public String recordOutcome;
    // v1.18 daily generation algorithm this board was dealt
    // under (Puzzle.DAILY_ALGO_*); legacy for pre-v1.18 saves.
    public int dailyAlgo;
    public boolean campaignMode; public int campaignLevel;
    public long boardSeed; public long boardIndex; // v8 endless stream identity
    public final List<UndoStack.Entry> undoEntries = new ArrayList<>();

    /** Daily is locked once solved today (stats reset clears it). */
    public static boolean dailyLocked(int lastDailyDone, int todayInt) {
        return lastDailyDone == todayInt;
    }

    /**
     * Launch routing (v1.33): every cold launch opens Daily,
     * unless today's Daily is already solved, in which case it
     * opens Campaign at the saved campaign level. The last-used
     * mode no longer decides the launch screen; each mode's
     * saved board slot is still restored exactly on switch.
     */
    public static String launchMode(int lastDailyDone, int todayInt) {
        return dailyLocked(lastDailyDone, todayInt) ? "campaign" : "daily";
    }

    /**
     * Daily flame streak: consecutive days solved. Alive while
     * yesterday or today is solved (today unsolved still shows the
     * count); a full missed day resets it to 0.
     */
    public static int effectiveDailyStreak(int storedStreak,
                                           int lastDailyDone,
                                           int todayInt, int yesterdayInt) {
        return (lastDailyDone == todayInt || lastDailyDone == yesterdayInt)
                ? storedStreak : 0;
    }

    /**
     * Sanitize a stored streak against actual Daily solve dates
     * (v1.45): a legacy aggregate once seeded dailyStreak=20 on a
     * game built today. The flame may never exceed the real
     * consecutive run ending today/yesterday in solve history;
     * with no history, a today/yesterday solve is worth 1.
     */
    public static int sanitizedDailyStreak(int storedStreak,
            int lastDailyDone, int todayInt, int yesterdayInt,
            java.util.Collection<Integer> solvedDateInts) {
        if (lastDailyDone != todayInt && lastDailyDone != yesterdayInt)
            return 0;
        java.util.Set<Integer> days = new java.util.HashSet<>();
        if (solvedDateInts != null) days.addAll(solvedDateInts);
        days.add(lastDailyDone);
        int run = 0;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(lastDailyDone / 10000, lastDailyDone / 100 % 100 - 1,
                lastDailyDone % 100);
        while (true) {
            int d = cal.get(java.util.Calendar.YEAR) * 10000
                    + (cal.get(java.util.Calendar.MONTH) + 1) * 100
                    + cal.get(java.util.Calendar.DAY_OF_MONTH);
            if (!days.contains(d)) break;
            run++;
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        return Math.min(Math.max(0, storedStreak), Math.max(1, run));
    }

    /** Streak after solving today (includes today). */
    public static int nextDailyStreak(int storedStreak, int lastDailyDone,
                                      int todayInt, int yesterdayInt) {
        if (lastDailyDone == todayInt) return Math.max(1, storedStreak);
        return lastDailyDone == yesterdayInt ? storedStreak + 1 : 1;
    }

    /**
     * Manual restart is Endless-only: Daily has no manual restart
     * at all (solved or not). Internal restarts (heart exhaustion,
     * hard timer) keep their existing behaviour.
     */
    public static boolean manualRestartAvailable(boolean dailyMode) {
        return !dailyMode;
    }

    /** Endless slot matches only its exact level+preference board;
     *  any Endless change (new/size/difficulty) discards the slot. */
    public boolean matchesEndless(int lvl, int pref) {
        return !dailyMode && level == lvl && diffPref == pref;
    }
    public boolean matchesEndlessSeed(long seed, int pref) {
        return !dailyMode && boardSeed == seed && diffPref == pref;
    }

    /** Daily slot matches only today's daily board. */
    public boolean matchesDaily(int todayInt) {
        return dailyMode && dailyDateInt == todayInt;
    }

    /** A saved daily from another day is stale: deal today's fresh. */
    public boolean isStaleDaily(int todayInt) {
        return dailyMode && dailyDateInt != todayInt;
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        sb.append(9)
          .append('|').append(dailyMode ? 1 : 0)
          .append('|').append(level)
          .append('|').append(diffPref)
          .append('|').append(dailyDateInt)
          .append('|').append(n)
          .append('|').append(grade)
          .append('|').append(hearts)
          .append('|').append(hintR)
          .append('|').append(hintC)
          .append('|').append(draftMode ? 1 : 0)
          .append('|').append(manualPaused ? 1 : 0)
          .append('|').append(boardDone ? 1 : 0)
          .append('|').append(boardSolved ? 1 : 0)
          .append('|').append(boardRestarts)
          .append('|').append(zen ? 1 : 0)
          .append('|').append(timerMode)
          .append('|').append(draftEnabled ? 1 : 0)
          .append('|').append(elapsedMs)
          .append('|').append(remainingMs)
          .append('|').append(overtime ? 1 : 0)
          .append('|').append(parMs)
          .append('|').append(attempt.heartsLost).append(',')
          .append(attempt.hints).append(',').append(attempt.drafts)
          .append(',').append(attempt.strikes).append(',')
          .append(attempt.mistakes).append(',').append(attempt.actions)
          .append(',').append(attempt.recorded ? 1 : 0)
          .append(',').append(attempt.autofinished ? 1 : 0)
          .append(',').append(attempt.zenUsed ? 1 : 0)
          .append(',').append(attempt.matePlaced ? 1 : 0)
          .append('|').append(doubleTapDraftExit ? 1 : 0)
          .append('|').append(encodeLadder())
          .append('|').append(recordOutcome == null
                  ? "" : recordOutcome)
          .append('|').append(dailyAlgo)
          .append('|').append(boardSeed).append(',').append(boardIndex).append(',').append(campaignMode?1:0).append(',').append(campaignLevel)
          .append('|').append(encodeGrid(state))
          .append('|').append(undoEntries.size());
        for (UndoStack.Entry e : undoEntries)
            sb.append('|').append(e.hearts).append(':')
              .append(encodeGrid(e.state));
        return sb.toString();
    }

    public static GameState decode(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            String[] f = s.split("\\|", -1);
            boolean v1 = "1".equals(f[0]);
            boolean v3 = "3".equals(f[0]);
            boolean v4 = "4".equals(f[0]);
            boolean v5 = "5".equals(f[0]);
            boolean v6 = "6".equals(f[0]);
            boolean v7 = "7".equals(f[0]);
            boolean v8 = "8".equals(f[0]); boolean v9="9".equals(f[0]);
            if (f.length < 25 || (!v1 && !"2".equals(f[0])
                    && !v3 && !v4 && !v5 && !v6 && !v7 && !v8 && !v9 && !v9))
                return null;
            // v2 inserts doubleTapDraftExit at 23, v4 inserts the
            // hint-ladder field at 24, v5 the personal-best
            // outcome at 25 and v6 the daily algorithm at 26,
            // shifting the grid/undo fields later than v1.
            int gridField = v1 ? 23 : (v8||v9) ? 28 : (v6 || v7) ? 27 : v5 ? 26 : v4 ? 25 : 24;
            GameState g = new GameState();
            g.dailyMode = parseBool(f[1]);
            g.level = Integer.parseInt(f[2]);
            g.diffPref = Integer.parseInt(f[3]);
            g.dailyDateInt = Integer.parseInt(f[4]);
            g.n = Integer.parseInt(f[5]);
            g.grade = Integer.parseInt(f[6]);
            g.hearts = Integer.parseInt(f[7]);
            g.hintR = Integer.parseInt(f[8]);
            g.hintC = Integer.parseInt(f[9]);
            g.draftMode = parseBool(f[10]);
            g.manualPaused = parseBool(f[11]);
            g.boardDone = parseBool(f[12]);
            g.boardSolved = parseBool(f[13]);
            g.boardRestarts = Integer.parseInt(f[14]);
            g.zen = parseBool(f[15]);
            g.timerMode = Integer.parseInt(f[16]);
            g.draftEnabled = parseBool(f[17]);
            g.elapsedMs = Long.parseLong(f[18]);
            g.remainingMs = Long.parseLong(f[19]);
            g.overtime = parseBool(f[20]);
            g.parMs = Long.parseLong(f[21]);
            String[] a = f[22].split(",");
            // v3+ attempt tuple adds autofinished as the 8th
            // value; v5 adds zenUsed as the 9th; v7 adds
            // matePlaced as the 10th.
            if (a.length != ((v7||v8||v9) ? 10 : v5 || v6 ? 9 : v3 || v4 ? 8 : 7))
                return null;
            g.attempt.heartsLost = Integer.parseInt(a[0]);
            g.attempt.hints = Integer.parseInt(a[1]);
            g.attempt.drafts = Integer.parseInt(a[2]);
            g.attempt.strikes = Integer.parseInt(a[3]);
            g.attempt.mistakes = Integer.parseInt(a[4]);
            g.attempt.actions = Integer.parseInt(a[5]);
            g.attempt.recorded = parseBool(a[6]);
            if (v3 || v4 || v5 || v6 || v7 || v8 || v9 || v9 || v9)
                g.attempt.autofinished = parseBool(a[7]);
            if (v5 || v6 || v7 || v8 || v9 || v9) g.attempt.zenUsed = parseBool(a[8]);
            if (v7 || v8) g.attempt.matePlaced = parseBool(a[9]);
            if (g.n < 5 || g.n > 10 || g.hearts < 0 || g.hearts > 3
                    || g.diffPref < 0 || g.diffPref > 6) return null;
            if (!v1) g.doubleTapDraftExit = parseBool(f[23]);
            if ((v4 || v5 || v6 || v7 || v8 || v9 || v9 || v9) && !decodeLadder(g, f[24]))
                return null;
            if ((v5 || v6 || v7 || v8 || v9 || v9) && !f[25].isEmpty()) {
                // Corrupt outcome drops the badge, not the board.
                if (PersonalBests.Outcome.decode(f[25]) != null)
                    g.recordOutcome = f[25];
            }
            if (v6 || v7 || v8 || v9) {
                g.dailyAlgo = Integer.parseInt(f[26]);
                if (g.dailyAlgo != Puzzle.DAILY_ALGO_LEGACY
                        && g.dailyAlgo != Puzzle.DAILY_ALGO_RAMP)
                    return null;
            }
            if (v8||v9) { String[] si=f[27].split(","); if(si.length!=(v9?4:2)) return null; g.boardSeed=Long.parseLong(si[0]); g.boardIndex=Long.parseLong(si[1]); if(v9){g.campaignMode=parseBool(si[2]);g.campaignLevel=Integer.parseInt(si[3]);} }
            g.state = decodeGrid(f[gridField], g.n);
            if (g.state == null) return null;
            if (!v7 && !v8 && !v9) {
                // Pre-v1.19 save: derive started-ness. A Mate
                // still on the board proves a placement; hearts/
                // hints are checked by started() itself. (A Mate
                // placed and removed pre-upgrade is unknowable;
                // that board discards unrecorded, the safe side.)
                for (int[] row : g.state)
                    for (int v : row)
                        if (v == Eliminations.MATE)
                            g.attempt.matePlaced = true;
            }
            if (v1) g.doubleTapDraftExit = true; // migration default
            int undoCount = Integer.parseInt(f[gridField + 1]);
            if (undoCount < 0 || undoCount > UndoStack.CAP
                    || f.length != gridField + 2 + undoCount) return null;
            for (int i = 0; i < undoCount; i++) {
                String[] e = f[gridField + 2 + i].split(":", -1);
                if (e.length != 2) return null;
                int[][] grid = decodeGrid(e[1], g.n);
                if (grid == null) return null;
                g.undoEntries.add(new UndoStack.Entry(grid,
                        Integer.parseInt(e[0])));
            }
            return g;
        } catch (Exception e) {
            return null;
        }
    }

    /** Ladder field: step;technique;targetR;targetC;key;hlMask;step2Mask. */
    private String encodeLadder() {
        return hintStep + ";" + hintTechnique + ";" + hintTargetR
                + ";" + hintTargetC + ";"
                + (hintKey == null ? "" : hintKey) + ";"
                + encodeMask(hintHighlight, n) + ";"
                + encodeMask(hintStep2, n);
    }

    private static String encodeMask(boolean[][] mask, int n) {
        if (mask == null || mask.length != n) return "";
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < n; r++) {
            if (mask[r] == null || mask[r].length != n) return "";
            for (int c = 0; c < n; c++) sb.append(mask[r][c] ? '1' : '0');
        }
        return sb.toString();
    }

    private static boolean decodeLadder(GameState g, String s) {
        String[] f = s.split(";", -1);
        if (f.length != 7) return false;
        g.hintStep = Integer.parseInt(f[0]);
        g.hintTechnique = Integer.parseInt(f[1]);
        g.hintTargetR = Integer.parseInt(f[2]);
        g.hintTargetC = Integer.parseInt(f[3]);
        g.hintKey = f[4].isEmpty() ? null : f[4];
        if (g.hintStep < 0 || g.hintStep > 3) return false;
        if (g.hintStep == 0) return true;
        g.hintHighlight = decodeMask(f[5], g.n);
        g.hintStep2 = decodeMask(f[6], g.n);
        return g.hintHighlight != null && g.hintStep2 != null
                && g.hintTargetR >= 0 && g.hintTargetR < g.n
                && g.hintTargetC >= 0 && g.hintTargetC < g.n;
    }

    private static boolean[][] decodeMask(String s, int n) {
        if (s.length() != n * n) return null;
        boolean[][] mask = new boolean[n][n];
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != '0' && ch != '1') return null;
            mask[i / n][i % n] = ch == '1';
        }
        return mask;
    }

    private static boolean parseBool(String s) {
        if ("1".equals(s)) return true;
        if ("0".equals(s)) return false;
        throw new IllegalArgumentException("bool: " + s);
    }

    private static String encodeGrid(int[][] grid) {
        StringBuilder sb = new StringBuilder();
        for (int[] row : grid) for (int v : row) sb.append((char) ('0' + v));
        return sb.toString();
    }

    private static int[][] decodeGrid(String s, int n) {
        if (s.length() != n * n) return null;
        int[][] grid = new int[n][n];
        for (int i = 0; i < s.length(); i++) {
            int v = s.charAt(i) - '0';
            if (v < Eliminations.EMPTY || v > Eliminations.DRAFT) return null;
            grid[i / n][i % n] = v;
        }
        return grid;
    }
}
