package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.DashPathEffect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Matedoku — offline logic puzzle. Place one Mate per row, column and
 * colour region; no two Mates touch. Catppuccin Frappé theme,
 * board-first UI (v1.12 game-menu redesign). Draft ghosts are
 * capped concurrently by board size (v1.13, see DraftLimit).
 * Screen stays awake while playing (v1.14, see ScreenAwake):
 * FLAG_KEEP_SCREEN_ON, Settings toggle default on, no permission.
 * "Finish it" (v1.15, see AutoFinish): when every remaining Mate
 * is a forced single, a pill above the action bar places them in
 * a cascade — no heart cost, and clean-neutral (v1.21).
 * Hint ladder (v1.16, see HintLadder/HintPolicy): 3 ladders per
 * attempt from a separate hint budget (Zen unlimited), one credit
 * per nudge -> elimination -> reveal ladder; hints never cost a
 * heart. Hearts are for wrong Mates (plus the opt-in timer
 * strike) only.
 * Personal bests (v1.17, see PersonalBests): fastest eligible
 * solve per size x grade x mode — Normal (Finish it counts,
 * badged autofinished, can be clean) and Zen in separate grids;
 * Daily + Campaign together within a mode.
 * Daily grade ramp (v1.18, see Puzzle/DAILY-SPEC.md): Master
 * weekends only, weekday target ranges Mon..Fri, from
 * 2026-12-14; earlier/in-progress dailies keep legacy boards.
 * Double-tap in Draft exits + clears ghosts, never commits
 * (v1.18).
 * No internet permission, no account.
 */
public class MainActivity extends Activity implements BoardView.Host {

    SharedPreferences prefs;
    final Sheets sheets = new Sheets(this);
    final StatsSheets statsSheets = new StatsSheets(this);
    final GameStore store = new GameStore(this);
    final Chrome chrome = new Chrome(this);
    final GameController controller = new GameController(this);
    final TimerDialogs timerDialogs = new TimerDialogs(this);
    BoardView board;
    TextView timerView, gradePill, sizeView, streakView, draftChip;
    LinearLayout streakBox;
    IconView flameView;
    IconView gameButton;
    HeartsView heartsView;
    BubblesView bubblesView;
    IconView hintButton, draftButton, clearDraftsButton, undoButton;
    // v1.15 Finish it pill, overlaid above the action bar (see
    // buildUi) so appearing/disappearing never shifts the board
    // or the bottom controls.
    TextView finishButton;
    int insetLeft, insetBottom; // for overlay margins
    boolean finishEnabled = AutoFinish.DEFAULT_ENABLED;
    boolean finishing;      // cascade in progress: input locked
    int finishToken; // invalidates a superseded cascade
    // v1.16 hint ladder state (persisted in GameState). hintR/C
    // remain the step-3 reveal glow only.
    LinearLayout hintBanner;
    TextView hintBannerText;
    TextView hintBannerDots; // stage indicator ‹ ● ○ ○ ›
    int hintStep, hintTechnique;
    int hintTargetR = -1, hintTargetC = -1;
    String hintKey;
    String[] hintTexts; // lookAt/chain/action for current ladder
    boolean[][] hintHighlight, hintStep2;
    int dialogDepth; // >0 while any sheet/dialog is open (timer paused)
    boolean manualPaused;
    UiSpec.Layout layout;
    final ExecutorService genPool = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());

    int level;
    boolean zen; // effective current-board Zen (Endless only)
    boolean endlessZen; // persisted Zen preference, applied in Endless
    int completed;
    int diffPref;    // 0 Any, 1 Easy .. 5 Master, 6 Extreme
    boolean draftEnabled;  // Settings switch: Draft mode available at all
    boolean doubleTapDraftExit = true; // Settings, default ON (v1.12)
    // Settings, default ON (v1.14): FLAG_KEEP_SCREEN_ON while resumed.
    boolean keepScreenAwake = ScreenAwake.DEFAULT_ENABLED;
    // Open sheets are separate windows, so each needs the flag too;
    // tracked here so toggling/pausing updates every live window.
    final java.util.Set<AlertDialog> openDialogs =
            java.util.Collections.newSetFromMap(
                    new java.util.WeakHashMap<AlertDialog, Boolean>());
    // Draft ghosts are capped concurrently by board size (v1.13,
    // see DraftLimit): 5x5:1, 6x6/7x7:2, 8x8/9x9:3. No selector.
    boolean dailyMode;
    boolean campaignMode; int campaignLevel=1; int campaignUnlocked=1; int[] campaignStars=new int[Campaign.TOTAL_LEVELS+1]; int[] campaignAttempts=new int[Campaign.TOTAL_LEVELS+1]; int[] campaignBestMs=new int[Campaign.TOTAL_LEVELS+1]; boolean campaignReplay;
    EndlessRng endlessRng; long endlessSeed; long endlessIndex;     // Daily 7x7 (date-seeded) vs Endless levels
    int dailyDateInt;      // YYYYMMDD of the loaded daily board
    int dailyAlgo;         // Puzzle.DAILY_ALGO_* the daily was dealt under
    boolean draftMode;     // in-board toggle: taps place ghost Mates
    int timerMode;   // 0 soft par, 1 hard limit, 2 timeout costs a strike
    // Timer: only advances while actively engaged with this board
    // (see GameTimer). Paused when backgrounded, when a dialog is open,
    // while generating, and after the board is done; no timeout
    // strike/restart can fire while inactive.
    final GameTimer timer = new GameTimer();
    boolean timerRunning, boardDone, activityResumed;
    boolean boardSolved; // solved (vs lost): locks the daily board
    final Handler timerHandler = new Handler(Looper.getMainLooper());
    final Runnable timerTick = new Runnable() {
        @Override public void run() {
            if (!timerRunning) return;
            long now = System.currentTimeMillis();
            if (puzzle != null && !boardDone && !generating && !manualPaused) {
                int event = timer.tick(now, zen, timerMode);
                if (event != GameTimer.EVENT_NONE) onTimerExpiry(event);
                updateStatus();
            } else {
                timer.pause(now); // hold: generating / done / paused
                if (activityResumed && dialogDepth == 0 && !manualPaused)
                    timer.resume(now);
            }
            timerHandler.postDelayed(this, GameConfig.TIMER_TICK_MS);
        }
    };
    Puzzle puzzle;
    // Cell states are Eliminations.EMPTY/MANUAL_X/MATE/WRONG_X/DRAFT.
    // Auto-X is derived from placed Mates, never stored here.
    int[][] state;
    int hearts;
    int catsPlaced;
    int hintR = -1, hintC = -1;
    boolean generating;
    // ---- stats: current-attempt tracking (see Stats.java) ----
    Stats.Aggregates stats;
    // v1.17 personal bests + this solved board's record outcome
    // (persisted in the board snapshot so View result replays it).
    PersonalBests personalBests = new PersonalBests();
    PersonalBests.Outcome recordOutcome;
    final AttemptTracker attempt = new AttemptTracker();
    int boardRestarts;
    final UndoStack undoStack = new UndoStack();
    // Monotonic token: only the latest load may deal its board, so a
    // superseded generation (same level, changed preference, rapid
    // mode switches) can never overwrite the current one.
    int loadGeneration;



    void showGameSheet() { sheets.showGameSheet(); }
    void showHelp() { sheets.showHelp(); }
    void showSettings() { sheets.showSettings(); }


    void showCompletion() { statsSheets.showCompletion(); }
    void showStats() { statsSheets.showStats(); }


    void save() { store.save(); }
    public void persistGameState() { store.persistGameState(); }
    void persistStats() { store.persistStats(); }
    void persistPersonalBests() { store.persistPersonalBests(); }
    void saveDrafts() { store.saveDrafts(); }
    void restoreDrafts() { store.restoreDrafts(); }


    void buildUi() { chrome.buildUi(); }
    void updateFinishMargins() { chrome.updateFinishMargins(); }
    void updateStatus() { chrome.updateStatus(); }
    void refreshFinishButton() { chrome.refreshFinishButton(); }
    void updateDraftUi() { chrome.updateDraftUi(); }
    void refreshDraftAllowance() { chrome.refreshDraftAllowance(); }
    void refreshClearDrafts() { chrome.refreshClearDrafts(); }


    void loadLevel(int lvl) { controller.loadLevel(lvl); }
    void loadLevel(int lvl, boolean a) { controller.loadLevel(lvl, a); }
    void loadLevel(int lvl, boolean a, int d) { controller.loadLevel(lvl, a, d); }
    void lose() { controller.lose(); }
    void loadDaily() { controller.loadDaily(); }
    void loadDaily(boolean a) { controller.loadDaily(a); }
    void loadCampaign(int l,boolean a){controller.loadCampaign(l,a);}
    void restart() { controller.restart(); }
    public void pushUndo() { controller.pushUndo(); }
    public void undo() { controller.undo(); }
    void hint() { controller.hint(); }
    void onDraftButton() { controller.onDraftButton(); }
    public void draftTap(int r, int c) { controller.draftTap(r, c); }
    void clearDrafts(boolean t) { controller.clearDrafts(t); }
    void finishIt() { controller.finishIt(); }
    public boolean isAutoX(int r, int c) { return controller.isAutoX(r, c); }
    public void toggleCat(int r, int c) { controller.toggleCat(r, c); }
    public void toggleX(int r, int c) { controller.toggleX(r, c); }
    public void dragApply(int r, int c, int m) { controller.dragApply(r, c, m); }
    int ghostCount() { return controller.ghostCount(); }
    int draftLimit() { return controller.draftLimit(); }
    String draftCountLabel() { return controller.draftCountLabel(); }
    boolean hasDrafts() { return controller.hasDrafts(); }
    int effectiveDailyStreak() { return controller.effectiveDailyStreak(); }
    int modeStreak(){return controller.modeStreak();} int modeBestStreak(){return controller.modeBestStreak();}
    static int todayInt() { return GameController.todayInt(); }
    static int dateInt(java.util.Calendar cal) { return GameController.dateInt(cal); }


    public void setManualPaused(boolean p) { timerDialogs.setManualPaused(p); }
    void resetTimer() { timerDialogs.resetTimer(); }
    void onTimerExpiry(int e) { timerDialogs.onTimerExpiry(e); }
    String timerText() { return timerDialogs.timerText(); }
    void applyKeepScreenAwake() { timerDialogs.applyKeepScreenAwake(); }
    AlertDialog showPausedDialog(AlertDialog.Builder b) { return timerDialogs.showPausedDialog(b); }

    // ---- BoardView.Host ----
    public Puzzle puzzle() { return puzzle; }
    public int[][] state() { return state; }
    public boolean draftMode() { return draftMode; }
    public boolean draftEnabled() { return draftEnabled; }
    public boolean manualPaused() { return manualPaused; }
    public boolean boardDone() { return boardDone; }
    public boolean finishing() { return finishing; }
    public int hintStep() { return hintStep; }
    public int hintR() { return hintR; }
    public int hintC() { return hintC; }
    public boolean[][] hintHighlight() { return hintHighlight; }
    public boolean[][] hintStep2() { return hintStep2; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("matedoku", MODE_PRIVATE);
        level = prefs.getInt("level", 1);
        // Migration: legacy global Zen pref becomes Endless-only.
        endlessZen = prefs.getBoolean("zen", GameConfig.DEFAULT_ZEN);
        zen = false;
        completed = prefs.getInt("completed", 0);
        diffPref = prefs.getInt("diffPref", GameConfig.DEFAULT_DIFF_PREF);
        // Old values 1..3 meant Easy/Medium/Hard and keep that meaning in
        // the five-grade scale; anything out of range resets to Any.
        if (diffPref < 0 || diffPref > 6) diffPref = 0;
        timerMode = prefs.getInt("timerMode", GameConfig.DEFAULT_TIMER_MODE);
        draftEnabled = prefs.getBoolean("draftEnabled", GameConfig.DEFAULT_DRAFT_ENABLED);
        doubleTapDraftExit = prefs.getBoolean("doubleTapDraftExit", GameConfig.DEFAULT_DOUBLE_TAP_DRAFT_EXIT);
        keepScreenAwake = prefs.getBoolean(ScreenAwake.PREF_KEY,
                ScreenAwake.DEFAULT_ENABLED);
        finishEnabled = prefs.getBoolean(AutoFinish.PREF_KEY,
                AutoFinish.DEFAULT_ENABLED);
        // Seed epoch 2 (v1.56): rotate every board seed. Saved
        // slots hold marks for old-epoch boards, so drop them;
        // Campaign unlocks/stars/bests and lastDailyDone (the
        // solved-today lock + streak) carry over untouched.
        // Endless gets a fresh master seed, index and seen set.
        // Runs on first launch, upgrade, and old-backup import
        // (import recreates the activity; old backups have no
        // seedEpoch key, so they migrate here too).
        if (prefs.getInt("seedEpoch", 1) < GameConfig.SEED_EPOCH) {
            prefs.edit()
                .remove("savedDaily").remove("savedCampaign")
                .remove("savedEndless").remove("drafts")
                .remove("timerStates")
                .putLong("endlessMasterSeed",
                        new java.security.SecureRandom().nextLong())
                .putLong("endlessNextIndex", 0)
                .putString("endlessSeen", "")
                .putInt("seedEpoch", GameConfig.SEED_EPOCH)
                .apply();
        }
        if (!prefs.contains("endlessMasterSeed")) prefs.edit().putLong("endlessMasterSeed", new java.security.SecureRandom().nextLong()).apply();
        endlessRng = new EndlessRng(prefs.getLong("endlessMasterSeed",0), prefs.getLong("endlessNextIndex",0), prefs.getString("endlessSeen",""));
        campaignLevel=Campaign.clampLevel(prefs.getInt("campaignLevel",1)); campaignUnlocked=Math.max(1,Math.min(Campaign.TOTAL_LEVELS,prefs.getInt("campaignUnlocked",1))); campaignStars=Campaign.decodeStars(prefs.getString("campaignStars","")); campaignAttempts=Campaign.decodeInts(prefs.getString("campaignAttempts","")); campaignBestMs=Campaign.decodeInts(prefs.getString("campaignBestMs",""));
        stats = Stats.Aggregates.decode(prefs.getString("statsAgg", null));
        // Personal bests: load the grids, then backfill/heal
        // them from the history log (pre-v1.17 rows carry no Zen
        // flag and land in Normal — see PersonalBests). Persist
        // when the key is new or the backfill changed a cell, so
        // records outlive their capped history rows.
        personalBests = PersonalBests.decode(
                prefs.getString(PersonalBests.PREF_KEY, null));
        int backfilled = personalBests.mergeHistory(
                Stats.parseLog(prefs.getString("statsLog", "")));
        if (backfilled > 0 || !prefs.contains(PersonalBests.PREF_KEY))
            persistPersonalBests();
        if (!prefs.contains("statsAgg") && completed > 0) {
            // Pre-v1.4 solves: grade/time unknown, kept as a legacy total
            // so progression isn't lost in the upgrade.
            stats.legacySolved = completed;
            persistStats();
        }
        // Edge-to-edge; root padding comes from window insets (status/
        // nav bars + display cutout) in buildUi, so nothing hides
        // under a bar or notch on any device.
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        buildUi();
        // Launch routing (v1.33): Daily by default; Campaign
        // when today's Daily is already solved. Each mode's
        // saved slot still restores exactly (see GameState).
        String launchMode = GameState.launchMode(
                prefs.getInt("lastDailyDone", 0), todayInt());
        if ("campaign".equals(launchMode)) loadCampaign(campaignLevel, false);
        else loadDaily(false);
    }



    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    static final int REQ_EXPORT = 41, REQ_IMPORT = 42;
    void exportProgress() {
        persistGameState();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, "matedoku-progress.txt");
        startActivityForResult(i, REQ_EXPORT);
    }
    void importProgress() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }
    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_EXPORT) {
                java.io.OutputStream os = getContentResolver()
                    .openOutputStream(data.getData());
                os.write(ProgressBackup.encode(prefs.getAll())
                    .getBytes("UTF-8"));
                os.close();
                Toast.makeText(this, "Progress exported", Toast.LENGTH_SHORT).show();
            } else if (req == REQ_IMPORT) {
                java.io.InputStream is = getContentResolver()
                    .openInputStream(data.getData());
                java.io.ByteArrayOutputStream buf =
                    new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = is.read(b)) > 0) buf.write(b, 0, n);
                is.close();
                java.util.Map<String, Object> map = ProgressBackup.decode(
                    new String(buf.toByteArray(), "UTF-8"));
                SharedPreferences.Editor e = prefs.edit().clear();
                for (java.util.Map.Entry<String, Object> en : map.entrySet()) {
                    Object v = en.getValue();
                    if (v instanceof Integer) e.putInt(en.getKey(), (Integer) v);
                    else if (v instanceof Long) e.putLong(en.getKey(), (Long) v);
                    else if (v instanceof Boolean) e.putBoolean(en.getKey(), (Boolean) v);
                    else if (v instanceof Float) e.putFloat(en.getKey(), (Float) v);
                    else e.putString(en.getKey(), String.valueOf(v));
                }
                e.commit();
                Toast.makeText(this, "Progress imported", Toast.LENGTH_SHORT).show();
                recreate();
            }
        } catch (Exception ex) {
            Toast.makeText(this, "Backup failed: " + ex.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Board-first, fully responsive layout (hybrid B+C).
     * Top icon bar (game pill shows Daily/Campaign/+), modest gap,
     * B-style info bar (timer, grade pill, size, flame+streak right),
     * breathing room, then C-style strip attached above the grid
     * (hit bubbles left, hearts right, aligned to board edges),
     * board ~93% width, actions anchored near the bottom.
     * Landscape: info in left rail, strip stays attached above
     * the board. Rebuilt on rotation/resize, state untouched.
     */


    /** Root padding = side pad + system-bar/cutout insets. */


    /**
     * Finish pill sits just above the action bar, inset-aware;
     * the hint banner sits above it when both are visible.
     */


    /** Show the current ladder step's explanation banner. */
    void showHintBanner() {
        if (hintBanner == null || hintStep <= 0) return;
        String text = hintTexts != null
                && hintStep >= 1 && hintStep <= 3
                ? hintTexts[hintStep - 1]
                : HintLadder.explain(hintTechnique, hintKey,
                        hintStep);
        if (hintStep < 3)
            text += "  Swipe left on this bubble for the next"
                    + " stage (free), or tap Hint.";
        if (hintStep > 1)
            text += "  Swipe right to go back.";
        hintBannerText.setText(text);
        if (hintBannerDots != null) {
            StringBuilder dots = new StringBuilder();
            dots.append(hintStep > 1 ? "\u2039  " : "    ");
            for (int i = 1; i <= 3; i++)
                dots.append(i == hintStep ? "\u25CF " : "\u25CB ");
            dots.append(hintStep < 3 ? " \u203A" : "");
            hintBannerDots.setText(dots.toString().trim());
        }
        hintBanner.setContentDescription(text + " Hint stage "
                + hintStep + " of 3. Swipe left or right on the"
                + " bubble to change stage.");
        hintBanner.setVisibility(View.VISIBLE);
        updateFinishMargins();
        // No timeout (v1.29): stays until X / board tap / explicit
        // dismissal, however long the deduction takes to read.
    }

    /**
     * Bubble swipe (v1.54): move within the paid ladder only.
     * Board visuals follow the stage (highlight steps 1-2,
     * rings step 2, glow step 3); clamped, no wrap, no charge,
     * never dismisses. Masks for both stages are retained by
     * applyHintStep/applySnapshot so swiping back is exact.
     */
    void swipeHintStage(int dir) {
        if (hintStep <= 0 || boardDone) return;
        int next = HintPolicy.clampStep(hintStep + dir);
        if (next == hintStep) return; // at a bound: stay put
        hintStep = next;
        hintR = hintStep >= 3 ? hintTargetR : -1;
        hintC = hintStep >= 3 ? hintTargetC : -1;
        showHintBanner();
        if (board != null) {
            board.invalidate();
            board.announceForAccessibility(
                    "Hint stage " + hintStep + " of 3");
        }
        persistGameState();
    }

    boolean hintOverlayVisible() {
        return hintHighlight != null || hintStep2 != null || hintR >= 0
                || (hintBanner != null
                        && hintBanner.getVisibility() == View.VISIBLE);
    }

    /** Dismiss hint highlight/banner, keep paid ladder identity. */
    public void dismissHintOverlay() {
        if (!hintOverlayVisible()) return;
        clearHintVisuals();
        if (board != null) board.invalidate();
        persistGameState();
    }

    /** One obvious tap (hint banner): clear hint + draft overlays. */
    void clearAllOverlays() {
        boolean hadDraft = draftMode || controller.ghostCount() > 0;
        dismissHintOverlay();
        if (OverlayPolicy.bannerTapClearsAll(true, draftMode,
                controller.ghostCount()) || hadDraft) {
            controller.clearDrafts(false);
            draftMode = false;
            updateDraftUi();
            if (board != null) board.invalidate();
            persistGameState();
        }
    }

    void hideHintBanner() {
        if (hintBanner != null
                && hintBanner.getVisibility() == View.VISIBLE) {
            hintBanner.setVisibility(View.GONE);
            updateFinishMargins();
        }
    }

    /** Drop ladder visuals/banner, keep the paid ladder identity
     *  so the next Hint tap on the same deduction escalates free. */
    void clearHintVisuals() {
        hintHighlight = null;
        hintStep2 = null;
        hintR = hintC = -1; // step-3 glow
        hideHintBanner();
    }

    /** Forget the ladder entirely (new board/attempt, solved). */
    void clearHintLadder() {
        hintStep = 0;
        hintTechnique = 0;
        hintTargetR = hintTargetC = -1;
        hintKey = null;
        hintTexts = null;
        hintHighlight = null;
        hintStep2 = null;
        hintR = hintC = -1;
        hideHintBanner();
    }

    /** Weighted vertical spacer; weight carries the intended dp gap. */


    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation / resize / multi-window: rebuild chrome at the new
        // size. Puzzle, marks, hearts, timer and stats are activity
        // state and carry over untouched.
        buildUi();
        if (board != null) board.invalidate();
    }







    /**
     * Info bar (proposal B, no card/divider): timer, difficulty
     * pill, grid size separate from the pill, flame + streak number far right.
     * No Daily text (top game pill carries it), no hearts/bubbles
     * (they live on the board-attached strip).
     */


    /** Landscape rail info: same B content, stacked. */


    /**
     * Board-attached strip (proposal C): directly above the grid,
     * caller sizes it to board width so edges align. Placed-Mate
     * hit bubbles left, hearts right. No card/header chrome.
     */








    // ---- sheets -------------------------------------------------------------
    // All sheets go through showPausedDialog: the timer pauses while any
    // sheet is open and resumes only when the last one closes.

    /** Brand lockup for sheet headers: block mark + name under it. */






    /** Rounded Frappé surface, optional 1dp border. */


    /** Card surface with a pressed state (ripple-style feedback
     *  without leaving the Frappé palette). */


    /**
     * Designed sheet action: subtle mantle card + border, drawn
     * icon, title + one-line subtitle, chevron. Clearly tappable,
     * same language as the top icon buttons and chips (v1.12;
     * replaces the bare text rows in Captain's screenshots).
     */




    /** Non-tappable status card (e.g. locked daily): teal border
     *  and icon, no chevron, so it never reads as a button. */


    /** Non-tappable info row for Help/Stats: icon + title + short
     *  wrapping explanation, same card language as actions. */


    /** Bold sub-label inside a Settings section (e.g. DRAFT). */


    /** One short helper line under a selector (no paragraphs). */


    /**
     * In-sheet Close button (Frappé surface, full width). Replaces
     * the AlertDialog button bar, whose default theme strip read
     * as an odd brown/grey bar in Captain's screenshots. Tap
     * outside / Back still dismiss too.
     */


    /** Top-right X for the game menu (footer Close is below). */


    /**
     * Segmented choice chips (v1.12): single-line labels, one
     * fixed height, balanced wrap rows when the sheet is too
     * narrow (UiSpec.chipLayout) — "Expert"/"Master" can no
     * longer break mid-word or stretch their row. Tapping a chip
     * restyles the row in place and reports via the callback;
     * whether that applies immediately or only stages a selection
     * (Endless new-grid, v1.20) is the caller's call.
     */






    /**
     * Game menu (v1.12 redesign from Captain's screenshots).
     * Daily: mode + board actions only — no Restart (daily has no
     * manual restart, solved or not; solved shows the locked
     * final-state card) and no grid-size/difficulty sections at
     * all (Endless-only, hidden rather than disabled so nothing
     * can disturb the daily slot). Endless: Restart / Pause action
     * cards, then a NEW PUZZLE section where size + difficulty
     * chips only stage a selection (v1.20) — nothing deals until
     * the explicit Create button applies both at once.
     * No player-facing level numbers outside Campaign (internal
     * progression still drives size/difficulty bands + stats).
     */


    /**
     * Help sheet (v1.12 redesign): structured, scannable, visual —
     * mini-board diagram, gesture/hearts/tools icon rows and grade
     * pills instead of the old wall of text. Short copy only;
     * every row references the actual in-app element it explains.
     */


    /** Settings: zen, timer, screen, finish-it, draft, reset stats. */


    /** Manual pause: clock holds, board hides behind a paused veil. */



    // ---- timer --------------------------------------------------------------


    /** Only ever called from a tick during active play. */




    /**
     * v1.14 keep-screen-awake (see ScreenAwake): set/clear
     * FLAG_KEEP_SCREEN_ON on the activity window and every open
     * sheet window to match (setting on && activity resumed).
     * Called on resume, on pause (clears), and on Settings toggle
     * (immediate, sheet included). The flag is window-scoped and
     * needs no permission; clearing on pause is belt-and-braces so
     * a paused/backgrounded window never holds the screen.
     */




    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        applyKeepScreenAwake();
        // Background interval never counts: re-base the clock.
        if (dialogDepth == 0 && !manualPaused) timer.resume(System.currentTimeMillis());
        if (!timerRunning) {
            timerRunning = true;
            timerHandler.postDelayed(timerTick, GameConfig.TIMER_TICK_MS);
        }
    }

    @Override protected void onPause() {
        super.onPause();
        activityResumed = false;
        applyKeepScreenAwake(); // clears the flag: background never holds
        timer.pause(System.currentTimeMillis());
        store.saveTimerState(); // elapsed/remaining preserved across switches
        persistGameState(); // full state: quit and come back to this board
        save();
        timerRunning = false;
        timerHandler.removeCallbacks(timerTick);
    }

    @Override protected void onDestroy() {
        activityResumed = false;
        applyKeepScreenAwake();
        timerHandler.removeCallbacks(timerTick);
        genPool.shutdownNow();
        super.onDestroy();
    }

    /**
     * Pause the clock while any dialog/sheet is open; resume only when
     * the last one closes (sheets can stack, e.g. reset-stats confirm
     * over Settings) and the player hasn't manually paused.
     */


    // Per-board timer preservation: elapsed/remaining/overtime keyed by
    // level+difficulty, so switching away and back (or process death)
    // resumes the same clock. Solved/restarted boards clear their entry.









    // ---- full game-state persistence (see GameState) -------------------
    // One snapshot slot per mode, so Daily <-> Endless switches and
    // relaunch both restore the exact board. Written on every
    // mutation and onPause; process-death safe via SharedPreferences.







    /** Apply a snapshot onto a freshly regenerated identical puzzle. */




    /** Locked daily with no snapshot (e.g. solved before v1.11). */


    /** Endless is stat-free: discarding a board records nothing. */






    /**
     * Deal an Endless board, optionally applying a staged
     * difficulty preference (v1.20 new-grid Create). The outgoing
     * board is persisted/recorded under the OLD preference first;
     * the new preference applies only to the board being dealt.
     * Abandonment gate lives in recordAttempt (v1.19): discarding
     * an unstarted board records nothing.
     */






    /** Daily streak as displayed: missed full day = 0, yesterday
     *  solved + today pending = still alive. */






    /** Daily mode: deterministic 7x7 from the local date (see Puzzle).
     *  Grade ramp from 2026-12-14 (Master weekends only); an
     *  in-progress daily keeps the algorithm it was dealt under
     *  (snapshot marker), so upgrading never changes today's
     *  board mid-day. Once solved, today's daily is locked: no
     *  replay/restart until tomorrow (stats reset reopens it).
     *  Mid-attempt restarts after losing hearts stay allowed
     *  until solved. */


    /**
     * Internal restart: Endless manual restart, heart exhaustion,
     * hard timer expiry. Daily manual restart is
     * unavailable in the menu (see GameState.manualRestartAvailable)
     * and a solved daily never restarts. Attempt recorded as
     * restarted only if it had started (v1.19; heart-exhaustion
     * restarts always qualify via hearts lost), hearts refilled,
     * counters and clock reset.
     */








    /**
     * Hint ladder (v1.16): one credit from the separate hint
     * budget (3 ladders per attempt, Zen unlimited) buys a whole
     * ladder for one deduction — step 1 nudge (technique +
     * highlighted unit, no answer), step 2 elimination (ringed
     * forced X squares), step 3 reveal (glowing Mate). Repeated
     * taps escalate only while the same deduction is current,
     * and escalation is always free. Hints never cost a heart
     * and can never fail or restart the board; there is no
     * last-heart hint flow any more. A new deduction (the old
     * one resolved or superseded) starts a new ladder and costs
     * a new credit; with none left, the tap is refused and
     * hearts/board are untouched.
     */


    /** Store a ladder step's visuals and show its banner. */




    // ---- draft mode ---------------------------------------------------------
    /** Ghosts on the board right now. */


    /** Board size for the draft cap (daily is 7x7). */


    /** Concurrent ghost cap for the current board. */


    /** "count/limit" ghost label, e.g. "2/3". */


    /**
     * Draft button (v1.13 reclick rule, see DraftLimit): off -> on;
     * on with ghosts -> clear them all automatically and STAY in
     * Draft; on with no ghosts -> off. So exiting with ghosts
     * present is two taps: clear, then exit. Long-press and the
     * Clear button clear in place without toggling Draft.
     */


    /**
     * Badge/chip allowance: Draft button always carries a
     * count/limit badge (e.g. "2/3", red at the cap); the info-bar
     * chip shows "DRAFT 2/3" while Draft is on. Called from
     * updateStatus too, so any board change (Mate overwriting a
     * ghost, undo, restore) keeps the count honest.
     */






    /** Clear-drafts control is contextual: only while ghosts exist. */


    /**
     * Tap in Draft mode: place/remove a ghost Mate. Free, never
     * checked, but capped concurrently by board size (DraftLimit:
     * 5x5:1, 6x6/7x7:2, 8x8/9x9:3). An over-limit tap places
     * nothing and costs nothing — no heart, no action, no undo
     * entry — just toast + shake feedback with count/limit.
     * Removing a ghost is always allowed and frees its slot.
     * Returns true if the cell changed.
     */


    /** Over-limit feedback: toast + Draft button/chip shake. */




    // Double-tap-exits-Draft sequence state (v1.12; exit-only
    // since v1.18). The first tap toggles the ghost immediately
    // (no latency); if a second tap on the same cell lands
    // inside the window, the first toggle is reverted exactly
    // (cell, undo entry, counters), Draft exits and every ghost
    // clears — no Mate is placed and no heart can cost, whether
    // the double-tap landed on a ghost or anywhere else.
    int lastDraftTapR = -1, lastDraftTapC = -1;
    int lastDraftPreState, lastDraftCounters;
    boolean lastDraftChanged;
    long lastDraftTapTime;







    /** Drafts persist across app restart for the same level+preference board. */






    /**
     * Two sections: info bar (timer, grade pill, size, streak)
     * and board strip (bubbles left, hearts right). Mode text
     * lives in the top game pill. Rest lives in the sheets.
     */


    /**
     * Finish it pill visibility (see AutoFinish for the soundness
     * rules). Recomputed on every status refresh — board moves,
     * Draft/pause toggles, loads — so it can never linger on a
     * board that stopped being trivial, and fades/slides in only
     * on the transition to visible.
     */


    /**
     * Tap Finish it: place every remaining forced Mate in a
     * short cascade, then win as usual. No heart cost, ever.
     * The attempt is marked autofinished before the first Mate
     * lands (and persisted), so process death mid-cascade still
     * records honestly; on relaunch the button reappears if the
     * endgame is still forced. Draft ghosts are cleared — they
     * were hypotheses, and the solved board should not keep them.
     * Input is locked for the cascade's ~0.2s per Mate.
     */




    /** Derived auto-X: empty cell eliminated by a placed Mate. */


    /** Place/remove a Mate. Wrong cell costs a heart (unless zen). */


    /** Mate placement/removal with the undo snapshot already
     *  pushed by the caller. */




    /** One cell of a drag stroke (paint or erase, see DragStroke). */








    /**
     * Designed completion sheet (all modes): brand,
     * headline, grade pill, time-vs-par bar, hearts/hints/clean,
     * flame streak, stats rows, Share + Done/Next actions.
     * Also reopenable for a locked daily via the game menu.
     */


    // ---- stats recording ----------------------------------------------------




    /**
     * Record the current attempt once. Solved attempts always
     * record; abandoned/restarted only once the attempt has
     * started (Mate placed / heart lost / hint spent, v1.19),
     * so New puzzle / Restart / size / difficulty changes on
     * an unstarted board record nothing.
     */




    /**
     * Settings → Reset stats. Local-only (Android is fully offline).
     * Design choice: campaign progress, the current boards, and all
     * settings/preferences are kept; only stats are wiped. The legacy
     * "completed" solved total is wiped too, since it feeds stats.
     */








    /** Short record date for a grid cell: "Dec 11" (year added
     *  when it is not the current year; full date is in the
     *  cell's content description). */


    /**
     * Personal-best strip on the completion card (v1.17): new /
     * first-recorded badge with previous vs new, tie, or the
     * standing best to beat, labelled Normal or Zen. Uses the
     * outcome judged when the solve was recorded; a solved board
     * from before v1.17 (no stored outcome) shows the standing
     * best without claiming a new record.
     */


    /**
     * Stats \u2192 Records (v1.17): Normal and Zen personal-best
     * grids, shown as two clearly labelled sets and never
     * mixed. Each cell: best time, date, clean / assisted /
     * autofinished badge; empty cells muted. Normal includes
     * Finish it solves (badged autofinished, can be clean).
     */




    /** Headline stat card: icon, big value, label, small sub. */






    /** Label pill + proportional bar + right-hand figure. */


    /**
     * Stats dashboard (v1.12 genuine redesign): headline stat
     * cards, native mastery / time-vs-par / size bars, daily
     * calendar grid and history cards with result icons — no
     * text dump, no canvas chart wall. Scrollable, Frappé,
     * empty states throughout.
     */


    /**
     * Wordle-style shareable result (Android's offline answer to the
     * web leaderboard — share sheet/clipboard only, no network).
     * Fields match the in-app leaderboard: date, grade, time, hearts,
     * hints (ladders used), clean/autofinished. E.g.:
     * ⚓ Matedoku Daily Dec 11 · Expert · 4:32 · ❤️❤️🖤 · Hints 0 · Clean ✨
     */







    // ---- drawn chrome: icons, hearts, bubbles, logo ------------------------
    // No emoji in the chrome: every control is a small vector-style
    // drawing in the Frappé palette, with a content description.




    /** Block-grid logo mark: 3x3 coloured blocks, Mate centre. */







    /** Three hearts, nothing else. Zen shows an infinity mark. */







}
