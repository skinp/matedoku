package com.pawdoku.app;

import android.content.SharedPreferences;

/**
 * Persistence adapter: every SharedPreferences read/write for
 * settings, timer state, dual-slot game snapshots, legacy drafts,
 * stats aggregates and personal bests. Keys and encodings are
 * unchanged from pre-refactor builds, so upgrades keep progress.
 * Extracted from MainActivity (v1.22 refactor).
 */
final class GameStore {
    private final MainActivity host;
    GameStore(MainActivity host) { this.host = host; }

    java.util.Map<String, String> loadTimerStates() {
        return GameTimer.decodeStates(host.prefs.getString("timerStates", ""));
    }

void save() {
    host.prefs.edit().putInt("level", host.level).putBoolean("zen", host.zen)
            .putInt("completed", host.completed).putInt("diffPref", host.diffPref)
            .putInt("timerMode", host.timerMode)
            .putBoolean("draftEnabled", host.draftEnabled)
            .putBoolean("doubleTapDraftExit", host.doubleTapDraftExit)
            .putBoolean(ScreenAwake.PREF_KEY, host.keepScreenAwake)
            .putBoolean(AutoFinish.PREF_KEY, host.finishEnabled)
            .apply();
}
String timerKey() {
    return host.dailyMode ? "daily" + host.dailyDateInt : host.campaignMode ? "campaign"+host.campaignLevel : "e" + host.endlessSeed + ":" + host.diffPref;
}
void saveTimerState() {
    if (host.puzzle == null || host.boardDone) return;
    java.util.Map<String, String> map = loadTimerStates();
    map.put(timerKey(), host.timer.encodeState());
    host.prefs.edit().putString("timerStates",
            GameTimer.encodeStates(map)).apply();
}
void clearTimerState() {
    java.util.Map<String, String> map = loadTimerStates();
    if (map.remove(timerKey()) == null) return;
    host.prefs.edit().putString("timerStates",
            GameTimer.encodeStates(map)).apply();
}
void restoreTimerState() {
    long[] st = GameTimer.decodeState(loadTimerStates().get(timerKey()));
    if (st == null) return;
    long now = System.currentTimeMillis();
    host.timer.restore(host.timer.parMs, st[0], st[1], st[2] == 1, now);
    if (host.activityResumed && host.dialogDepth == 0 && !host.manualPaused) host.timer.resume(now);
}
String snapshotKey() {
    return host.dailyMode ? "savedDaily" : host.campaignMode ? "savedCampaign" : "savedEndless";
}
public void persistGameState() {
    if (host.puzzle == null || host.state == null) {
        host.prefs.edit().putString("lastMode",host.dailyMode?"daily":host.campaignMode?"campaign":"endless").apply();
        return;
    }
    GameState g = new GameState();
    g.dailyMode = host.dailyMode; g.campaignMode=host.campaignMode; g.campaignLevel=host.campaignLevel;
    g.level = host.level;
    g.diffPref = host.diffPref;
    g.dailyDateInt = host.dailyDateInt;
    g.n = host.puzzle.n;
    g.grade = host.puzzle.grade();
    g.state = host.state;
    g.hearts = host.hearts;
    g.hintR = host.hintR; g.hintC = host.hintC;
    g.hintStep = host.hintStep;
    g.hintTechnique = host.hintTechnique;
    g.hintTargetR = host.hintTargetR;
    g.hintTargetC = host.hintTargetC;
    g.hintKey = host.hintKey;
    g.hintHighlight = host.hintHighlight;
    g.hintStep2 = host.hintStep2;
    g.draftMode = host.draftMode;
    g.manualPaused = host.manualPaused;
    g.boardDone = host.boardDone;
    g.boardSolved = host.boardSolved;
    g.boardRestarts = host.boardRestarts;
    g.zen = host.zen;
    g.timerMode = host.timerMode;
    g.draftEnabled = host.draftEnabled;
    g.doubleTapDraftExit = host.doubleTapDraftExit;
    g.elapsedMs = host.timer.elapsedMs;
    g.remainingMs = host.timer.remainingMs;
    g.overtime = host.timer.overtime;
    g.parMs = host.timer.parMs;
    g.attempt.heartsLost = host.attempt.heartsLost;
    g.attempt.hints = host.attempt.hints;
    g.attempt.drafts = host.attempt.drafts;
    g.attempt.strikes = host.attempt.strikes;
    g.attempt.mistakes = host.attempt.mistakes;
    g.attempt.actions = host.attempt.actions;
    g.attempt.recorded = host.attempt.recorded;
    g.attempt.autofinished = host.attempt.autofinished;
    g.attempt.zenUsed = host.attempt.zenUsed;
    g.attempt.matePlaced = host.attempt.matePlaced;
    g.recordOutcome = host.recordOutcome == null
            ? null : host.recordOutcome.encode();
    g.dailyAlgo = host.dailyAlgo; g.boardSeed=host.endlessSeed; g.boardIndex=host.endlessIndex;
    g.undoEntries.addAll(host.undoStack.entriesOldestFirst());
    host.prefs.edit().putString(snapshotKey(), g.encode())
            .putString("lastMode",host.dailyMode?"daily":host.campaignMode?"campaign":"endless").apply();
}
GameState savedSnapshot(String key) {
    return GameState.decode(host.prefs.getString(key, null));
}
void recordAbandonedSnapshot(GameState g) {
    if (g.attempt.recorded || g.boardSolved) return;
    if (!g.attempt.started()) return;
    Stats.Record r = new Stats.Record(System.currentTimeMillis(),
            "endless", g.level, g.n, g.grade, Stats.RESULT_ABANDONED,
            g.elapsedMs, g.parMs, g.attempt.heartsLost, g.attempt.hints,
            g.attempt.drafts, g.attempt.strikes, g.boardRestarts,
            false, false, g.attempt.zenUsed);
    host.stats.add(r);
    String log = Stats.appendToLog(host.prefs.getString("statsLog", ""), r);
    host.prefs.edit().putString("statsLog", log).apply();
    persistStats();
}
void saveDrafts() {
    if (host.puzzle == null || host.state == null || host.dailyMode || host.campaignMode) return;
    StringBuilder sb = new StringBuilder();
    sb.append(host.endlessSeed).append(':').append(host.diffPref);
    for (int r = 0; r < host.puzzle.n; r++)
        for (int c = 0; c < host.puzzle.n; c++)
            if (host.state[r][c] == Eliminations.DRAFT) sb.append(':').append(r).append(',').append(c);
    host.prefs.edit().putString("drafts", sb.toString()).apply();
}
void saveDraftsCleared() {
    host.prefs.edit().remove("drafts").apply();
}
void restoreDrafts() {
    if (!host.draftEnabled) return;
    String saved = host.prefs.getString("drafts", null);
    if (saved == null) return;
    String[] parts = saved.split(":");
    try {
        if (parts.length < 3 || Long.parseLong(parts[0]) != host.endlessSeed
                || Integer.parseInt(parts[1]) != host.diffPref) return;
        for (int i = 2; i < parts.length; i++) {
            String[] rc = parts[i].split(",");
            int r = Integer.parseInt(rc[0]), c = Integer.parseInt(rc[1]);
            if (r >= 0 && r < host.puzzle.n && c >= 0 && c < host.puzzle.n
                    && host.state[r][c] == Eliminations.EMPTY
                    && DraftLimit.canPlace(host.puzzle.n, host.ghostCount()))
                host.state[r][c] = Eliminations.DRAFT;
        }
    } catch (Exception ignored) { }
}
void persistPersonalBests() {
    host.prefs.edit().putString(PersonalBests.PREF_KEY,
            host.personalBests.encode()).apply();
}
void persistEndlessRng(){host.prefs.edit().putLong("endlessMasterSeed",host.endlessRng.masterSeed).putLong("endlessNextIndex",host.endlessRng.nextIndex).putString("endlessSeen",host.endlessRng.encodeSeen()).apply();}
void persistCampaign(){host.prefs.edit().putInt("campaignLevel",host.campaignLevel).putInt("campaignUnlocked",host.campaignUnlocked).putString("campaignStars",Campaign.encodeStars(host.campaignStars)).apply();}
void persistStats() {
    host.prefs.edit().putString("statsAgg", host.stats.encode()).apply();
}
}
