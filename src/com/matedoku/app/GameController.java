package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.app.AlertDialog;
import android.view.View;
import android.widget.Toast;

/**
 * Game controller: board loading/dealing (Daily/Campaign/Endless),
 * restart, undo, hint ladder driving, draft ghosts, Finish-it
 * cascade, Mate/X/drag input semantics, win/lose and attempt
 * recording. State fields live on the host activity (shared with
 * Chrome/Sheets/GameStore); rules themselves live in the pure
 * classes (Puzzle, Eliminations, HintLadder, DraftLimit...).
 * Extracted from MainActivity (v1.22 refactor).
 */
final class GameController {
    private final MainActivity host;
    GameController(MainActivity host) { this.host = host; }

void applySnapshot(GameState g) {
    host.state = g.state;
    // v1.13 cap: a legacy host.board may carry more ghosts than its
    // size allows; keep the first limit-many. A finished
    // (locked daily) host.board is final and left exactly as saved.
    if (!g.boardDone) DraftLimit.trimExcess(host.state);
    host.hearts = g.hearts;
    host.hintR = g.hintR; host.hintC = g.hintC;
    host.hintStep = g.hintStep;
    host.hintTechnique = g.hintTechnique;
    host.hintTargetR = g.hintTargetR;
    host.hintTargetC = g.hintTargetC;
    host.hintKey = g.hintKey;
    host.hintHighlight = g.hintHighlight;
    host.hintStep2 = g.hintStep2;
    // Pre-v1.16 migration: a legacy glowing hint was a paid
    // reveal. Keep it revealed (re-taps free via the target
    // match in hint()), count already-used hints toward the
    // new budget via host.attempt.hints below, host.hearts unchanged.
    if (host.hintStep == 0 && host.hintR >= 0 && !g.boardDone) {
        host.hintStep = 3;
        host.hintTechnique = HintLadder.NUDGE;
        host.hintTargetR = host.hintR;
        host.hintTargetC = host.hintC;
        host.hintKey = "LEGACY:" + host.hintR + "," + host.hintC;
        host.hintHighlight = new boolean[host.puzzle.n][host.puzzle.n];
        host.hintHighlight[host.hintR][host.hintC] = true;
        host.hintStep2 = new boolean[host.puzzle.n][host.puzzle.n];
    }
    if (host.hintStep > 0 && !g.boardDone) {
        // Recompute ladder texts for the restored deduction.
        HintLadder.Deduction d = HintLadder.find(host.puzzle.region,
                host.puzzle.solutionCol, host.state);
        if (d != null && d.key.equals(host.hintKey)) {
            host.hintTexts = new String[]{d.lookAt, d.chain, d.action};
            // Refresh both stage masks for bubble swipe; glow
            // follows the restored stage.
            host.hintHighlight = maskOf(d.highlight);
            host.hintStep2 = maskOf(d.step2Cells);
            host.hintR = host.hintStep >= 3 ? host.hintTargetR : -1;
            host.hintC = host.hintStep >= 3 ? host.hintTargetC : -1;
        }
        host.showHintBanner();
    }
    else host.hideHintBanner();
    // Settings (host.zen/host.timerMode/draft) are global host.prefs and
    // win over the snapshot copy; only per-host.board toggles restore.
    host.draftMode = g.draftMode && host.draftEnabled;
    host.manualPaused = g.manualPaused && !g.boardDone;
    host.boardDone = g.boardDone;
    host.boardSolved = g.boardSolved;
    host.boardRestarts = g.boardRestarts;
    host.attempt.heartsLost = g.attempt.heartsLost;
    host.attempt.hints = g.attempt.hints;
    host.attempt.drafts = g.attempt.drafts;
    host.attempt.strikes = g.attempt.strikes;
    host.attempt.mistakes = g.attempt.mistakes;
    host.attempt.actions = g.attempt.actions;
    host.attempt.recorded = g.attempt.recorded;
    host.attempt.autofinished = g.attempt.autofinished;
    host.attempt.zenUsed = g.attempt.zenUsed;
    host.attempt.matePlaced = g.attempt.matePlaced;
    host.recordOutcome = PersonalBests.Outcome.decode(g.recordOutcome);
    host.dailyAlgo = g.dailyAlgo;
    // Playing on in Zen makes this a Zen host.attempt; a legacy
    // solved host.board (no stored outcome) takes its mode from
    // the snapshot's Zen flag as the best available guess.
    if (host.zen && !host.boardDone) host.attempt.zenUsed = true;
    if (host.boardSolved && g.zen && host.recordOutcome == null)
        host.attempt.zenUsed = true;
    host.undoStack.restoreAll(g.undoEntries);
    recountCats();
    long par = Puzzle.parSeconds(host.puzzle.n, host.puzzle.grade()) * 1000L;
    long now = System.currentTimeMillis();
    host.timer.restore(par, g.elapsedMs, g.remainingMs, g.overtime, now);
    if (host.activityResumed && host.dialogDepth == 0 && !host.manualPaused && !host.boardDone)
        host.timer.resume(now);
    host.save();
}
void dealFresh(Puzzle p) {
    host.clearHintLadder(); // fresh host.attempt, fresh hint budget
    host.state = new int[p.n][p.n];
    if (!host.dailyMode && !host.campaignMode) host.restoreDrafts(); // legacy endless drafts
    DraftLimit.trimExcess(host.state); // v1.13 size cap on legacy ghosts
    host.hearts = GameConfig.HEARTS_PER_ATTEMPT;
    host.catsPlaced = 0;
    host.boardSolved = false;
    host.resetTimer();
    resetAttempt();
    // Restored legacy ghosts were real draft placements; keep
    // the host.stats draft count at least that honest.
    host.attempt.drafts = Math.max(host.attempt.drafts, ghostCount());
    host.store.restoreTimerState(); // legacy per-host.board clock, if any
}
void dealLockedDaily(Puzzle p) {
    host.clearHintLadder();
    host.state = new int[p.n][p.n];
    for (int r = 0; r < p.n; r++)
        host.state[r][p.solutionCol[r]] = Eliminations.MATE;
    host.catsPlaced = p.n;
    host.hearts = GameConfig.HEARTS_PER_ATTEMPT;
    host.draftMode = false;
    host.manualPaused = false;
    host.boardDone = true;
    host.boardSolved = true;
    resetAttempt();
    host.attempt.recorded = true;
    long par = Puzzle.parSeconds(p.n, p.grade()) * 1000L;
    long elapsed = 0;
    // Recover the result from the host.stats log if it is there.
    java.util.List<Stats.Record> log =
            Stats.parseLog(host.prefs.getString("statsLog", ""));
    for (int i = log.size() - 1; i >= 0; i--) {
        Stats.Record r = log.get(i);
        if ("daily".equals(r.mode) && r.level == host.dailyDateInt
                && r.result == Stats.RESULT_SOLVED) {
            elapsed = r.timeMs;
            host.hearts = Math.max(0, 3 - r.heartsLost);
            host.attempt.heartsLost = r.heartsLost;
            host.attempt.hints = r.hintsSpent;
            host.attempt.drafts = r.draftsUsed;
            host.attempt.strikes = r.strikes;
            host.attempt.autofinished = r.autofinished;
            host.attempt.zenUsed = r.zen;
            host.boardRestarts = r.restarts;
            break;
        }
    }
    long now = System.currentTimeMillis();
    host.timer.restore(par, elapsed, par - elapsed, elapsed > par, now);
}
/** Completed campaign level revisited (v1.48): show the solved
 *  board, never a blank reset. Replay is manual opt-in only
 *  (game-menu Replay level / Restart). Solution display is
 *  reconstructed deterministically; best time shown. */
void dealCompletedCampaign(Puzzle p, int level) {
    host.clearHintLadder();
    host.state = new int[p.n][p.n];
    for (int r = 0; r < p.n; r++)
        host.state[r][p.solutionCol[r]] = Eliminations.MATE;
    host.catsPlaced = p.n;
    host.hearts = GameConfig.HEARTS_PER_ATTEMPT;
    host.draftMode = false;
    host.manualPaused = false;
    host.boardDone = true;
    host.boardSolved = true;
    resetAttempt();
    host.attempt.recorded = true;
    long par = Puzzle.parSeconds(p.n, p.grade()) * 1000L;
    long elapsed = host.campaignBestMs[level];
    host.timer.restore(par, elapsed, par - elapsed, elapsed > par,
            System.currentTimeMillis());
}
void loadLevel(final int lvl) { loadLevel(lvl, true); }
void loadLevel(final int lvl, boolean abandonCurrent) {
    loadLevel(lvl, abandonCurrent, host.diffPref);
}
void loadLevel(final int lvl, boolean abandonCurrent,
               int newDiffPref) {
    if (host.finishing) return; // cascade first (under ~2s)
    final int generation = ++host.loadGeneration;
    host.persistGameState(); // outgoing host.board, under its own mode key
    // Only same-mode host.board replacement abandons the host.attempt;
    // Daily <-> Endless switches pause it (snapshot restores it).
    if (abandonCurrent && !host.dailyMode) recordAttempt(Stats.RESULT_ABANDONED);
    host.diffPref = newDiffPref;
    host.dailyMode = false; host.campaignMode=false;
    host.zen = ZenPolicy.effective(host.endlessZen, false, false);
    host.manualPaused = false;
    host.boardDone = false;
    host.boardSolved = false;
    host.boardRestarts = 0;
    host.level = lvl;
    host.generating = true;
    host.puzzle = null;
    host.clearHintLadder(); // outgoing snapshot already persisted
    host.undoStack.clear();
    host.prefs.edit().putString("lastMode","endless").apply();
    host.updateStatus();
    host.board.invalidate();
    final GameState snapshot = host.store.savedSnapshot("savedEndless");
    final boolean resume = !abandonCurrent && snapshot != null && !snapshot.dailyMode;
    if (snapshot != null && !resume) {
        host.prefs.edit().remove("savedEndless").apply();
    }
    final int size = resume ? snapshot.n : Puzzle.sizeForLevel(lvl);
    final int pref = host.diffPref;
    host.genPool.execute(() -> {
        Puzzle p; long seed; long index;
        if (resume) {
            seed = snapshot.boardSeed; index = snapshot.boardIndex;
            p = seed != 0 ? Puzzle.forSeed(snapshot.n, snapshot.diffPref, seed)
                          : Puzzle.forLevel(snapshot.level, snapshot.diffPref);
        } else {
            // Draw from master stream until unseen board (never repeat).
            while (true) {
                index = host.endlessRng.drawIndex();
                seed = host.endlessRng.seedFor(index);
                p = Puzzle.forSeed(size, pref, seed);
                if (!host.endlessRng.isSeen(p.boardHash())) break;
            }
            host.endlessRng.markSeen(p.boardHash());
        }
        final Puzzle fp=p; final long fseed=seed; final long findex=index;
        host.ui.post(() -> {
            if (generation != host.loadGeneration) return;
            host.puzzle = fp; host.generating = false;
            host.endlessSeed = fseed; host.endlessIndex = findex;
            host.endlessRng.markSeen(fp.boardHash());
            host.store.persistEndlessRng();
            if (resume && snapshot.n == fp.n) applySnapshot(snapshot);
            else dealFresh(fp);
            host.save(); host.persistGameState(); host.updateStatus();
            host.updateDraftUi(); host.board.invalidate();
            if (host.boardDone && !host.boardSolved) lose();
        });
    });
}
static int dateInt(java.util.Calendar cal) {
    return cal.get(java.util.Calendar.YEAR) * 10000
            + (cal.get(java.util.Calendar.MONTH) + 1) * 100
            + cal.get(java.util.Calendar.DAY_OF_MONTH);
}
static int todayInt() {
    return dateInt(java.util.Calendar.getInstance());
}
int modeStreak(){ return host.dailyMode?effectiveDailyStreak():host.prefs.getInt(host.campaignMode?ModeStreaks.CAMPAIGN:ModeStreaks.ENDLESS,0); }
int modeBestStreak(){ return host.prefs.getInt(host.dailyMode?"dailyBestStreak":host.campaignMode?ModeStreaks.CAMPAIGN_BEST:ModeStreaks.ENDLESS_BEST,0); }
void bumpModeStreak(){ if(host.dailyMode)return; String k=host.campaignMode?ModeStreaks.CAMPAIGN:ModeStreaks.ENDLESS,b=host.campaignMode?ModeStreaks.CAMPAIGN_BEST:ModeStreaks.ENDLESS_BEST; int v=ModeStreaks.afterSolve(host.prefs.getInt(k,0)); host.prefs.edit().putInt(k,v).putInt(b,Math.max(v,host.prefs.getInt(b,0))).apply(); }
void breakModeStreak(){ if(host.dailyMode||!host.attempt.matePlaced)return; String k=host.campaignMode?ModeStreaks.CAMPAIGN:ModeStreaks.ENDLESS; host.prefs.edit().putInt(k,ModeStreaks.afterBreak(host.prefs.getInt(k,0),true)).apply(); }
int effectiveDailyStreak() {
    java.util.List<Integer> solved = new java.util.ArrayList<>();
    for (Stats.Record r : Stats.parseLog(
            host.prefs.getString("statsLog", ""))) {
        if ("daily".equals(r.mode) && r.result == Stats.RESULT_SOLVED)
            solved.add(r.level); // daily level field = dateInt
    }
    int stored = host.prefs.getInt("dailyStreak", 0);
    int clean = GameState.sanitizedDailyStreak(stored,
            host.prefs.getInt("lastDailyDone", 0),
            todayInt(), yesterdayInt(), solved);
    if (clean != stored) { // impossible legacy value: reset it
        host.prefs.edit().putInt("dailyStreak", clean)
                .putInt("dailyBestStreak", Math.min(clean,
                        host.prefs.getInt("dailyBestStreak", 0)))
                .apply();
    }
    return clean;
}
static int yesterdayInt() {
    java.util.Calendar cal = java.util.Calendar.getInstance();
    cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
    return dateInt(cal);
}
void loadCampaign(int lvl, boolean abandonCurrent) {
    if (host.finishing) return;
    final int generation=++host.loadGeneration;
    host.persistGameState();
    if (abandonCurrent && host.campaignMode && lvl!=host.campaignLevel) recordAttempt(Stats.RESULT_ABANDONED);
    host.campaignLevel=Campaign.clampLevel(Math.min(lvl,host.campaignUnlocked));
    host.dailyMode=false; host.campaignMode=true; host.zen=false; host.manualPaused=false; host.campaignReplay=host.campaignStars[host.campaignLevel]>0;
    host.boardDone=false; host.boardSolved=false; host.boardRestarts=0;
    host.generating=true; host.puzzle=null; host.clearHintLadder(); host.undoStack.clear();
    host.prefs.edit().putString("lastMode","campaign").apply(); host.store.persistCampaign();
    host.updateStatus(); host.board.invalidate();
    GameState snapshot=host.store.savedSnapshot("savedCampaign");
    final GameState snap=snapshot; final boolean resume=snap!=null&&snap.campaignMode&&snap.campaignLevel==host.campaignLevel;
    final int level=host.campaignLevel;
    host.genPool.execute(() -> { final Puzzle p=Campaign.boardFor(level);
        host.ui.post(() -> { if(generation!=host.loadGeneration)return; host.puzzle=p;host.generating=false;
            if(resume&&snap.n==p.n&&!snap.boardDone)applySnapshot(snap);
            else if(host.campaignStars[level]>0)dealCompletedCampaign(p,level);
            else dealFresh(p);
            host.save();host.persistGameState();host.updateStatus();host.updateDraftUi();host.board.invalidate();
            if(host.boardDone&&!host.boardSolved)lose(); }); });
}
void loadDaily() { loadDaily(true); }
void loadDaily(boolean abandonCurrent) {
    if (host.finishing) return; // cascade first (under ~2s)
    final int generation = ++host.loadGeneration;
    host.persistGameState();
    if (abandonCurrent && host.dailyMode) recordAttempt(Stats.RESULT_ABANDONED);
    host.boardRestarts = 0;
    host.dailyMode = true; host.campaignMode=false; host.zen=false;
    host.manualPaused = false;
    host.boardDone = false;
    host.boardSolved = false;
    host.dailyDateInt = todayInt();
    host.generating = true;
    host.puzzle = null;
    host.clearHintLadder(); // outgoing snapshot already persisted
    host.undoStack.clear();
    host.prefs.edit().putString("lastMode","daily").apply();
    host.updateStatus();
    host.board.invalidate();
    final int dateInt = host.dailyDateInt;
    final GameState snapshot = host.store.savedSnapshot("savedDaily");
    // In-progress/solved daily: regenerate with the algorithm
    // it was dealt under. Fresh daily: algorithm by date cutoff.
    host.dailyAlgo = snapshot != null && snapshot.matchesDaily(dateInt)
            ? snapshot.dailyAlgo
            : Puzzle.dailyAlgoForDate(dateInt);
    final int algo = host.dailyAlgo;
    final boolean locked = GameState.dailyLocked(
            host.prefs.getInt("lastDailyDone", 0), dateInt);
    if (effectiveDailyStreak() == 0
            && host.prefs.getInt("dailyStreak", 0) != 0)
        host.prefs.edit().putInt("dailyStreak", 0).apply();
    host.genPool.execute(() -> {
        final Puzzle p = Puzzle.forDaily(dateInt, algo);
        host.ui.post(() -> {
            if (generation != host.loadGeneration) return; // superseded
            host.puzzle = p;
            host.generating = false;
            if (snapshot != null && snapshot.matchesDaily(dateInt)
                    && snapshot.n == p.n
                    && (!locked || snapshot.boardSolved)) {
                applySnapshot(snapshot);
            } else if (locked) {
                dealLockedDaily(p);
            } else {
                dealFresh(p);
            }
            host.persistGameState();
            host.updateStatus();
            host.updateDraftUi();
            host.board.invalidate();
            if (host.boardDone && !host.boardSolved) {
                lose();
            }
        });
    });
}
void restart() {
    if (host.puzzle == null || host.finishing) return;
    if (host.dailyMode && host.boardSolved) return; // daily locked once solved
    if (host.campaignMode && host.campaignStars[host.campaignLevel] > 0)
        host.campaignReplay = true; // replaying a completed level
    host.boardDone = false; host.boardSolved = false;
    host.manualPaused = false;
    // v1.19: an unstarted restart records nothing and does
    // not count toward the host.board's restart tally either.
    if (host.attempt.started()) host.boardRestarts++;
    recordAttempt(Stats.RESULT_RESTARTED);
    pushUndo();
    host.store.saveDraftsCleared();
    host.state = new int[host.puzzle.n][host.puzzle.n];
    host.hearts = GameConfig.HEARTS_PER_ATTEMPT;
    host.catsPlaced = 0;
    host.clearHintLadder(); // new host.attempt, hint budget refilled
    host.resetTimer();
    resetAttempt();
    host.updateStatus();
    host.board.invalidate();
    host.persistGameState();
}
public void pushUndo() {
    if (host.state == null) return;
    host.undoStack.push(host.state, host.hearts);
}
public void undo() {
    if (host.finishing || host.undoStack.isEmpty() || host.puzzle == null
            || host.boardDone) return;
    UndoStack.Entry entry = host.undoStack.pop();
    host.state = entry.state;
    DraftLimit.trimExcess(host.state); // legacy snapshots obey the cap
    host.hearts = entry.hearts;
    recountCats();
    host.clearHintVisuals(); // credit not refunded; ladder kept
    host.updateStatus(); // also refreshes the draft badge/chip
    host.board.invalidate();
    host.persistGameState();
}
void recountCats() {
    host.catsPlaced = 0;
    for (int[] row : host.state) for (int v : row) if (v == Eliminations.MATE) host.catsPlaced++;
}
void hint() {
    if (host.puzzle == null || host.generating || host.boardDone || host.finishing)
        return;
    if (host.manualPaused) {
        Toast.makeText(host,
                "Resume the board first, Captain ⚓",
                Toast.LENGTH_SHORT).show();
        return;
    }
    if (OverlayPolicy.clearDraftOnHint(host.draftMode, ghostCount())) {
        clearDrafts(false);
        host.draftMode = false;
        host.updateDraftUi();
        if (host.board != null) host.board.announceForAccessibility(
                "Draft cleared for hint");
    }
    HintLadder.Deduction d = HintLadder.find(host.puzzle.region,
            host.puzzle.solutionCol, host.state);
    boolean same = d != null && host.hintStep > 0 && host.hintKey != null
            && (host.hintKey.equals(d.key)
                    || (host.hintStep >= 3
                            && host.hintTargetR == d.targetR
                            && host.hintTargetC == d.targetC));
    int decision = HintPolicy.decide(d != null, same, host.hintStep,
            host.zen, host.attempt.hints);
    if (decision == HintPolicy.NO_TARGET) {
        Toast.makeText(host, "Every Mate is placed ⚓",
                Toast.LENGTH_SHORT).show();
        return;
    }
    if (decision == HintPolicy.ALREADY_REVEALED) {
        applyHintStep(d, 3); // restore glow/banner, no charge
        Toast.makeText(host,
                "That Mate is already glowing — no extra charge ⚓",
                Toast.LENGTH_SHORT).show();
        return;
    }
    if (decision == HintPolicy.BUDGET_EXHAUSTED) {
        String msg = "No hint credits left this board ("
                + HintPolicy.BUDGET + " ladders used) — "
                + "hearts untouched ⚓";
        Toast.makeText(host, msg, Toast.LENGTH_LONG).show();
        if (host.board != null) host.board.announceForAccessibility(msg);
        return;
    }
    host.attempt.actions++;
    if (decision == HintPolicy.ESCALATE_FREE) {
        applyHintStep(d, Math.min(3, host.hintStep + 1));
    } else { // USE_CREDIT or FREE_ZEN: new ladder, step 1
        host.attempt.hints++; // one credit per ladder, Zen included
        applyHintStep(d, 1);
    }
    String text = d.explain(host.hintStep);
    if (host.board != null) host.board.announceForAccessibility(text
            + (host.zen ? " Unlimited hints in Zen mode."
                    : " " + HintPolicy.hintsLeft(host.attempt.hints)
                            + " hint credits left."));
    host.updateStatus();
    host.board.invalidate();
    host.persistGameState();
}
void applyHintStep(HintLadder.Deduction d, int step) {
    host.hintStep = step;
    host.hintTechnique = d.technique;
    host.hintKey = d.key;
    host.hintTargetR = d.targetR;
    host.hintTargetC = d.targetC;
    host.hintHighlight = maskOf(d.highlight);
    // Always retain the step-2 mask (BoardView only draws it at
    // step 2) so bubble swipe can move 1->2->3 and back, and so
    // the persisted ladder always carries both masks.
    host.hintStep2 = maskOf(d.step2Cells);
    host.hintR = step >= 3 ? d.targetR : -1;
    host.hintC = step >= 3 ? d.targetC : -1;
    host.hintTexts = new String[]{d.lookAt, d.chain, d.action};
    host.showHintBanner();
}
boolean[][] maskOf(java.util.List<int[]> cells) {
    boolean[][] mask = new boolean[host.puzzle.n][host.puzzle.n];
    for (int[] cell : cells) mask[cell[0]][cell[1]] = true;
    return mask;
}
int ghostCount() { return DraftLimit.ghostCount(host.state); }
int boardSize() {
    return host.puzzle != null ? host.puzzle.n
            : host.dailyMode ? 7 : Puzzle.sizeForLevel(host.level);
}
int draftLimit() {
    return DraftLimit.limitForSize(boardSize());
}
String draftCountLabel() {
    return DraftLimit.countLabel(boardSize(), ghostCount());
}
void onDraftButton() {
    if (host.boardDone || host.finishing) return; // final / cascade
    resetDraftTapSequence();
    int action = DraftLimit.reclickAction(host.draftMode, ghostCount());
    if (action == DraftLimit.RECLICK_CLEAR_AND_STAY) {
        clearDrafts(false); // undoable; frees the ghost slots
        host.updateDraftUi();
        host.persistGameState();
        if (host.board != null) host.board.announceForAccessibility(
                "Drafts cleared, still in Draft mode, "
                + draftCountLabel() + " ghosts");
        return;
    }
    host.draftMode = action == DraftLimit.RECLICK_ENTER;
    if (OverlayPolicy.clearHintOnEnterDraft(host.draftMode))
        host.dismissHintOverlay();
    host.updateDraftUi();
    if (host.board != null) host.board.announceForAccessibility(host.draftMode
            ? "Draft mode on, " + draftCountLabel() + " ghosts"
            : "Draft mode off");
    host.persistGameState();
}
boolean hasDrafts() {
    if (host.state == null) return false;
    for (int[] row : host.state)
        for (int v : row) if (v == Eliminations.DRAFT) return true;
    return false;
}
boolean toggleDraft(int r, int c) {
    if (host.puzzle == null || !host.draftEnabled || host.boardDone || host.finishing)
        return false;
    if (isAutoX(r, c)) return false; // eliminated by a placed Mate
    if (host.state[r][c] == Eliminations.DRAFT) {
        pushUndo(); host.state[r][c] = Eliminations.EMPTY;
    } else if (host.state[r][c] == Eliminations.EMPTY) {
        if (!DraftLimit.canPlace(host.puzzle.n, ghostCount())) {
            onDraftLimitHit();
            return false;
        }
        pushUndo(); host.state[r][c] = Eliminations.DRAFT;
        host.attempt.drafts++; host.attempt.actions++;
    } else return false; // real Mate / X marks are not draftable
    host.saveDrafts();
    host.hideHintBanner();
    host.refreshDraftAllowance();
    host.board.invalidate();
    host.persistGameState();
    return true;
}
void onDraftLimitHit() {
    String msg = "Draft limit " + draftCountLabel()
            + " \u2014 remove or clear a ghost first";
    Toast.makeText(host, msg, Toast.LENGTH_SHORT).show();
    if (host.board != null) host.board.announceForAccessibility(msg);
    shake(host.draftButton);
    shake(host.draftChip);
    host.refreshDraftAllowance();
}
void shake(View v) {
    if (v == null || v.getVisibility() != View.VISIBLE) return;
    v.animate().cancel();
    v.setTranslationX(0f);
    v.animate().translationX(host.dp(5)).setDuration(45)
            .withEndAction(() -> v.animate().translationX(host.dp(-5))
                    .setDuration(70)
                    .withEndAction(() -> v.animate()
                            .translationX(0f).setDuration(55)
                            .start())
                    .start())
            .start();
}
void resetDraftTapSequence() {
    host.lastDraftTapR = host.lastDraftTapC = -1;
    host.lastDraftChanged = false;
}
public void draftTap(int r, int c) {
    if (host.puzzle == null || !host.draftEnabled || host.boardDone || host.finishing)
        return;
    long now = System.currentTimeMillis();
    boolean secondTap = host.doubleTapDraftExit
            && r == host.lastDraftTapR && c == host.lastDraftTapC
            && now - host.lastDraftTapTime < 350;
    if (!secondTap) {
        host.lastDraftTapR = r; host.lastDraftTapC = c;
        host.lastDraftTapTime = now;
        host.lastDraftPreState = host.state[r][c];
        host.lastDraftCounters = host.attempt.drafts;
        host.lastDraftChanged = toggleDraft(r, c);
        return;
    }
    int preState = host.lastDraftPreState;
    if (host.lastDraftChanged) {
        if (!host.undoStack.isEmpty()) host.undoStack.pop();
        host.state[r][c] = preState;
        if (host.attempt.drafts > host.lastDraftCounters) {
            host.attempt.drafts--; host.attempt.actions--;
        }
    }
    resetDraftTapSequence();
    // Exit only (v1.18): leave Draft, clear every ghost, place
    // nothing. One undo snapshot restores the ghost host.board.
    host.draftMode = false;
    boolean hadGhosts = hasDrafts();
    if (hadGhosts) {
        pushUndo();
        for (int i = 0; i < host.state.length; i++)
            for (int j = 0; j < host.state[i].length; j++)
                if (host.state[i][j] == Eliminations.DRAFT)
                    host.state[i][j] = Eliminations.EMPTY;
    }
    host.store.saveDraftsCleared();
    host.refreshClearDrafts();
    host.updateDraftUi();
    host.board.invalidate();
    host.persistGameState();
    String msg = hadGhosts ? "Draft off \u00B7 ghosts cleared"
            : "Draft off";
    Toast.makeText(host, msg, Toast.LENGTH_SHORT).show();
    if (host.board != null) host.board.announceForAccessibility(msg);
}
void clearDrafts(boolean toast) {
    if (host.boardDone || host.finishing) return; // final host.board / cascade
    if (host.state == null) { host.store.saveDraftsCleared(); return; }
    boolean any = hasDrafts();
    if (any) {
        pushUndo();
        for (int r = 0; r < host.state.length; r++)
            for (int c = 0; c < host.state.length; c++)
                if (host.state[r][c] == Eliminations.DRAFT) host.state[r][c] = Eliminations.EMPTY;
    }
    host.store.saveDraftsCleared();
    host.refreshDraftAllowance();
    if (host.board != null) host.board.invalidate();
    host.persistGameState();
    if (toast) Toast.makeText(host, any
            ? "Drafts cleared \u00B7 " + draftCountLabel() + " ghosts"
            : "No drafts to clear \u00B7 " + draftCountLabel()
                    + " ghosts",
            Toast.LENGTH_SHORT).show();
}
void finishIt() {
    if (host.finishing || host.puzzle == null || host.state == null || host.boardDone
            || host.draftMode || host.manualPaused || host.generating) return;
    final java.util.List<int[]> cells = AutoFinish.remainingCells(
            host.puzzle.region, host.puzzle.solutionCol, host.state);
    if (cells == null) { // stale tap: host.board stopped qualifying
        host.refreshFinishButton();
        return;
    }
    host.finishing = true;
    host.attempt.autofinished = true;
    host.attempt.actions++;
    host.clearHintLadder();
    for (int r = 0; r < host.puzzle.n; r++)
        for (int c = 0; c < host.puzzle.n; c++)
            if (host.state[r][c] == Eliminations.DRAFT)
                host.state[r][c] = Eliminations.EMPTY;
    host.store.saveDraftsCleared();
    host.refreshFinishButton();
    host.updateStatus();
    host.board.invalidate();
    host.persistGameState();
    if (host.board != null) host.board.announceForAccessibility(
            "Finishing: placing the last " + cells.size()
                    + " forced Mates");
    final int token = ++host.finishToken;
    final int[] idx = {0};
    final Runnable[] step = new Runnable[1];
    step[0] = () -> {
        if (token != host.finishToken) { host.finishing = false; return; }
        if (!host.activityResumed) { // wait out backgrounding
            host.ui.postDelayed(step[0], 250);
            return;
        }
        if (idx[0] < cells.size()) {
            int[] cell = cells.get(idx[0]++);
            if (host.state[cell[0]][cell[1]] != Eliminations.MATE) {
                host.state[cell[0]][cell[1]] = Eliminations.MATE;
                host.catsPlaced++;
                host.attempt.matePlaced = true;
            }
            host.board.invalidate();
            host.updateStatus();
            host.persistGameState();
            host.ui.postDelayed(step[0], 180);
            return;
        }
        host.finishing = false;
        recountCats();
        if (host.catsPlaced == host.puzzle.n) win();
        else { // unreachable if detection held; stay honest
            host.updateStatus();
            host.board.invalidate();
            host.persistGameState();
        }
    };
    host.ui.postDelayed(step[0], 120);
}
public boolean isAutoX(int r, int c) {
    return host.puzzle != null && host.state != null
            && Eliminations.isAutoX(host.puzzle.region, host.state, r, c);
}
public void toggleCat(int r, int c) {
    if (host.puzzle == null || host.boardDone || host.finishing) return;
    // Auto-X cells are logically eliminated by a correct Mate:
    // ignore placement attempts there instead of costing a heart
    // for an accidental double-tap/long-press.
    if (isAutoX(r, c)) return;
    if (host.state[r][c] == Eliminations.WRONG_X) return;
    pushUndo();
    applyMateToggle(r, c);
}
void applyMateToggle(int r, int c) {
    if (host.state[r][c] == Eliminations.MATE) {
        host.state[r][c] = Eliminations.EMPTY;
        host.catsPlaced--;
        host.clearHintVisuals();
    } else if (host.state[r][c] == Eliminations.WRONG_X) {
        return; // permanent red X this host.attempt
    } else {
        if (host.puzzle.solutionCol[r] == c) {
            host.state[r][c] = Eliminations.MATE;
            host.catsPlaced++;
            host.attempt.matePlaced = true; // host.attempt has started
            host.attempt.actions++;
            if (host.hintTargetR == r && host.hintTargetC == c)
                host.clearHintLadder(); // deduction resolved
            else host.clearHintVisuals();
            if (host.catsPlaced == host.puzzle.n) { win(); }
        } else {
            host.state[r][c] = Eliminations.WRONG_X;
            host.undoStack.barrier(); // failed hit is never undoable
            host.attempt.mistakes++; host.attempt.strikes++; host.attempt.actions++;
            host.clearHintVisuals(); // host.board changed under the ladder
            if (!host.zen) {
                host.hearts--;
                host.attempt.heartsLost++;
                if (host.hearts <= 0) { lose(); }
                else Toast.makeText(host, "No Mate there! " + host.hearts
                        + " \u2764\uFE0F left",
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(host, "No Mate there \u2693",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }
    host.updateStatus();
    host.board.invalidate();
    host.persistGameState();
}
public void toggleX(int r, int c) {
    if (host.puzzle == null || host.boardDone || host.finishing) return;
    // Tapping an auto-X is a no-op: it is derived, not manual
    // host.state, so there is nothing to toggle and no action counts.
    // (A manual X underneath an elimination can still be tapped
    // off; the derived auto-X then simply remains visible.)
    if (isAutoX(r, c)) return;
    if (host.state[r][c] == Eliminations.EMPTY) { pushUndo(); host.state[r][c] = Eliminations.MANUAL_X; host.attempt.actions++; }
    else if (host.state[r][c] == Eliminations.MANUAL_X) { pushUndo(); host.state[r][c] = Eliminations.EMPTY; }
    else return;
    host.clearHintVisuals(); // marks changed; ladder identity kept
    host.updateStatus();
    host.board.invalidate();
    host.persistGameState();
}
public void dragApply(int r, int c, int mode) {
    if (host.puzzle == null || host.boardDone || host.finishing) return;
    if (DragStroke.apply(host.puzzle.region, host.state, r, c, mode)) {
        host.clearHintVisuals();
        host.board.invalidate();
    }
}
void win() {
    host.clearHintLadder();
    host.boardDone = true;
    host.boardSolved = true;
    if (host.campaignMode) { int stars=Campaign.starsFor(host.attempt.isClean(),host.attempt.hints,host.attempt.heartsLost);
        host.campaignStars[host.campaignLevel]=Math.max(host.campaignStars[host.campaignLevel],stars); host.campaignBestMs[host.campaignLevel]=Campaign.improveBestMs(host.campaignBestMs[host.campaignLevel],host.timer.elapsedMs);
        host.campaignUnlocked=Math.max(host.campaignUnlocked,Math.min(Campaign.TOTAL_LEVELS,host.campaignLevel+1));
        host.completed++; host.store.persistCampaign(); bumpModeStreak(); }
    else if (host.dailyMode && host.prefs.getInt("lastDailyDone", 0) != host.dailyDateInt) {
        int streak = GameState.nextDailyStreak(
                effectiveDailyStreak(),
                host.prefs.getInt("lastDailyDone", 0),
                host.dailyDateInt, yesterdayInt());
        host.prefs.edit().putInt("lastDailyDone", host.dailyDateInt)
                .putInt("dailyStreak", streak)
                .putInt("dailyBestStreak", Math.max(streak,
                        host.prefs.getInt("dailyBestStreak", 0)))
                .apply();
    }
    if(!host.dailyMode && !host.campaignMode) bumpModeStreak();
    host.save();
    recordAttempt(Stats.RESULT_SOLVED);
    host.persistGameState(); // solved host.board + daily lock survive relaunch
    host.showCompletion();
}
void resetAttempt() {
    host.timer.clearElapsed(); // fresh host.attempt
    host.attempt.reset();
    host.attempt.zenUsed = host.zen; // dealt/restarted in Zen = Zen host.board
    host.recordOutcome = null; // no record judged for this host.board yet
}
void recordAttempt(int result) {
    if(result==Stats.RESULT_ABANDONED||result==Stats.RESULT_RESTARTED) breakModeStreak();
    if (!host.dailyMode && !host.campaignMode) { host.attempt.recorded = true; return; } // Endless stat-free
    if (host.puzzle == null || !host.attempt.shouldRecord(result, host.timer.elapsedMs))
        return;
    boolean clean = result == Stats.RESULT_SOLVED && host.attempt.isClean();
    long now = System.currentTimeMillis();
    Stats.Record r = new Stats.Record(now,
            host.dailyMode ? "daily" : host.campaignMode ? "campaign" : "endless",
            host.dailyMode ? host.dailyDateInt : host.campaignMode ? host.campaignLevel : (int) Math.min(Integer.MAX_VALUE, host.endlessIndex),
            host.puzzle.n, host.puzzle.grade(), result,
            host.timer.elapsedMs, host.timer.parMs, host.attempt.heartsLost, host.attempt.hints,
            host.attempt.drafts, host.attempt.strikes, host.boardRestarts, clean,
            host.attempt.autofinished
                    && result == Stats.RESULT_SOLVED,
            host.attempt.zenUsed);
    r.replay = host.campaignMode && host.campaignReplay;
    if (host.campaignMode) {
        host.campaignAttempts[host.campaignLevel]++;
        host.store.persistCampaign();
    }
    host.stats.add(r);
    if (result == Stats.RESULT_SOLVED) {
        // Judge the personal best once, here, and keep the
        // outcome with the host.board (snapshot) so reopening the
        // result replays the same badge instead of re-judging
        // against the record this solve may have just set.
        host.recordOutcome = host.personalBests.applySolve(host.puzzle.n,
                host.puzzle.grade(), host.attempt.zenUsed,
                host.timer.elapsedMs, now, clean,
                host.attempt.hints, host.attempt.heartsLost, host.boardRestarts,
                host.attempt.autofinished);
        host.persistPersonalBests();
    }
    String log = Stats.appendToLog(host.prefs.getString("statsLog", ""), r);
    host.prefs.edit().putString("statsLog", log).apply();
    host.persistStats();
    if (result != Stats.RESULT_ABANDONED) host.store.clearTimerState();
    host.attempt.recorded = true;
}
void lose() {
    host.hideHintBanner();
    host.boardDone = true;
    host.refreshFinishButton();
    host.persistGameState();
    AlertDialog.Builder b = new AlertDialog.Builder(host)
            .setTitle("Out of hearts")
            .setMessage(ZenPolicy.allowed(host.dailyMode, host.campaignMode)
                    ? "No penalty — just try the same board again, "
                    + "or switch on Zen mode for unlimited mistakes "
                    + "and unlimited hints."
                    : "No penalty — just try the same board again.")
            .setCancelable(false)
            .setPositiveButton("Try again", (d, w) -> restart());
    if (ZenPolicy.allowed(host.dailyMode, host.campaignMode))
        b.setNeutralButton("Zen mode", (d, w) -> {
            host.endlessZen = true; host.zen = true; host.save(); restart();
        });
    host.showPausedDialog(b);
}
}
