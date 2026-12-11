package com.pawdoku.app;

import static com.pawdoku.app.Theme.*;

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
 * Daily + Endless together within a mode.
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
    TextView hintBanner;
    int hintStep, hintTechnique;
    int hintTargetR = -1, hintTargetC = -1;
    String hintKey;
    boolean[][] hintHighlight, hintStep2;
    int dialogDepth; // >0 while any sheet/dialog is open (timer paused)
    boolean manualPaused;
    UiSpec.Layout layout;
    final ExecutorService genPool = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());

    int level;
    boolean zen;
    int completed;
    int diffPref;    // 0 Any, 1 Easy, 2 Medium, 3 Hard, 4 Expert, 5 Master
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
    boolean dailyMode;     // Daily 7x7 (date-seeded) vs Endless levels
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
            timerHandler.postDelayed(this, 250);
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
        prefs = getSharedPreferences("pawdoku", MODE_PRIVATE);
        level = prefs.getInt("level", 1);
        zen = prefs.getBoolean("zen", false);
        completed = prefs.getInt("completed", 0);
        diffPref = prefs.getInt("diffPref", 0);
        // Old values 1..3 meant Easy/Medium/Hard and keep that meaning in
        // the five-grade scale; anything out of range resets to Any.
        if (diffPref < 0 || diffPref > 5) diffPref = 0;
        timerMode = prefs.getInt("timerMode", 0);
        draftEnabled = prefs.getBoolean("draftEnabled", true);
        doubleTapDraftExit = prefs.getBoolean("doubleTapDraftExit", true);
        keepScreenAwake = prefs.getBoolean(ScreenAwake.PREF_KEY,
                ScreenAwake.DEFAULT_ENABLED);
        finishEnabled = prefs.getBoolean(AutoFinish.PREF_KEY,
                AutoFinish.DEFAULT_ENABLED);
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
        // Restore the last screen: Daily vs Endless, with the full
        // saved game state for that mode (see GameState). Existing
        // saves without a snapshot default to Endless, as before.
        if (prefs.getBoolean("lastModeDaily", false)) loadDaily(false);
        else loadLevel(level, false);
    }

    void save() {
        prefs.edit().putInt("level", level).putBoolean("zen", zen)
                .putInt("completed", completed).putInt("diffPref", diffPref)
                .putInt("timerMode", timerMode)
                .putBoolean("draftEnabled", draftEnabled)
                .putBoolean("doubleTapDraftExit", doubleTapDraftExit)
                .putBoolean(ScreenAwake.PREF_KEY, keepScreenAwake)
                .putBoolean(AutoFinish.PREF_KEY, finishEnabled)
                .apply();
    }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /**
     * Board-first, fully responsive layout (hybrid B+C).
     * Top icon bar (game pill shows Daily/Endless), modest gap,
     * B-style info bar (timer, grade pill, size, flame+streak right),
     * breathing room, then C-style strip attached above the grid
     * (hit bubbles left, hearts right, aligned to board edges),
     * board ~93% width, actions anchored near the bottom.
     * Landscape: info in left rail, strip stays attached above
     * the board. Rebuilt on rotation/resize, state untouched.
     */
    void buildUi() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int wDp = Math.round(dm.widthPixels / dm.density);
        int hDp = Math.round(dm.heightPixels / dm.density);
        layout = UiSpec.layout(wDp, hDp);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(layout.landscape
                ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        applyInsets(root);

        if (layout.landscape) {
            LinearLayout rail = new LinearLayout(this);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.addView(makeTopBar());
            // Breathing room, weighted like portrait: less above the
            // status block, more below it, actions at the rail foot.
            View flex1 = new View(this);
            rail.addView(flex1, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.6f));
            rail.addView(makeInfoColumn());
            View flex2 = new View(this);
            rail.addView(flex2, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.4f));
            rail.addView(makeBottomBar());
            root.addView(rail, new LinearLayout.LayoutParams(
                    dp(layout.railDp), LinearLayout.LayoutParams.MATCH_PARENT));
            board = new BoardView(this, this);
            board.setContentDescription("Matedoku board");
            // Strip stays attached above the grid in landscape too.
            LinearLayout boardWrap = new LinearLayout(this);
            boardWrap.setOrientation(LinearLayout.VERTICAL);
            boardWrap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams stripLp =
                    new LinearLayout.LayoutParams(dp(layout.boardSideDp),
                            dp(layout.boardStripDp));
            stripLp.gravity = Gravity.CENTER_HORIZONTAL;
            boardWrap.addView(makeBoardStrip(), stripLp);
            View stripGap = new View(this);
            boardWrap.addView(stripGap, new LinearLayout.LayoutParams(
                    dp(layout.boardSideDp), dp(layout.stripBoardGapDp)));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    dp(layout.boardSideDp), dp(layout.boardSideDp));
            bp.gravity = Gravity.CENTER_HORIZONTAL;
            boardWrap.addView(board, bp);
            root.addView(boardWrap, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        } else {
            root.addView(makeTopBar(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(layout.topBarDp)));
            // Breathing gaps as weighted spacers (weights = the dp
            // gaps UiSpec computed): sections space out over the
            // full height and the action row anchors near the
            // bottom, above the nav inset in root padding. Insets
            // shrink the spacers proportionally; nothing clips.
            // Modest fixed gap under top buttons (not giant).
            root.addView(spacer(layout.topGapDp));
            root.addView(makeInfoBar(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(layout.statusRowDp)));
            root.addView(spacer(layout.statusBoardGapDp));
            // Board-attached strip: same width as board, edges
            // aligned, tight gap down to the grid.
            LinearLayout.LayoutParams stripLp =
                    new LinearLayout.LayoutParams(dp(layout.boardSideDp),
                            dp(layout.boardStripDp));
            stripLp.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(makeBoardStrip(), stripLp);
            View stripGap = new View(this);
            LinearLayout.LayoutParams gapLp =
                    new LinearLayout.LayoutParams(dp(layout.boardSideDp),
                            dp(layout.stripBoardGapDp));
            gapLp.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(stripGap, gapLp);
            board = new BoardView(this, this);
            board.setContentDescription("Matedoku board");
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    dp(layout.boardSideDp), dp(layout.boardSideDp));
            bp.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(board, bp);
            root.addView(spacer(layout.boardBottomGapDp));
            root.addView(makeBottomBar(), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(layout.bottomBarDp)));
        }
        // Overlay frame: the Finish it pill floats above the
        // action bar (portrait: centred in the breathing gap;
        // landscape: over the rail foot) instead of joining the
        // bottom row, so its appearance shifts nothing.
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(BG);
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        finishButton = new TextView(this);
        finishButton.setText("\u2713  Finish it");
        finishButton.setTextSize(16);
        finishButton.setTypeface(Typeface.DEFAULT_BOLD);
        finishButton.setTextColor(CRUST);
        finishButton.setGravity(Gravity.CENTER);
        finishButton.setSingleLine(true);
        finishButton.setPadding(dp(22), 0, dp(22), 0);
        finishButton.setBackground(sheets.cardBg(BLUE, 0xFFA6C0F5, 26, 0));
        finishButton.setClickable(true);
        finishButton.setFocusable(true);
        finishButton.setElevation(dp(6));
        finishButton.setVisibility(View.GONE);
        finishButton.setOnClickListener(v -> finishIt());
        FrameLayout.LayoutParams finishLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(52));
        finishLp.gravity = layout.landscape
                ? Gravity.BOTTOM | Gravity.LEFT
                : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        frame.addView(finishButton, finishLp);
        // Hint ladder banner: explanation card above the action
        // bar (above the Finish pill when both show), so the
        // step text persists while the highlight is studied.
        hintBanner = new TextView(this);
        hintBanner.setTextSize(14);
        hintBanner.setTextColor(INK);
        hintBanner.setPadding(dp(14), dp(10), dp(14), dp(10));
        hintBanner.setBackground(sheets.rounded(MANTLE, 14, SURFACE1));
        hintBanner.setElevation(dp(6));
        hintBanner.setMaxLines(4);
        hintBanner.setVisibility(View.GONE);
        FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        bannerLp.gravity = layout.landscape
                ? Gravity.BOTTOM | Gravity.LEFT
                : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        frame.addView(hintBanner, bannerLp);
        if (hintStep > 0 && !boardDone && !manualPaused)
            showHintBanner();
        updateFinishMargins();
        setContentView(frame);
        frame.requestApplyInsets();
        updateDraftUi();
        updateStatus();
    }

    /** Root padding = side pad + system-bar/cutout insets. */
    void applyInsets(final LinearLayout root) {
        final int pad = dp(layout.sidePaddingDp);
        root.setPadding(pad, dp(6), pad, dp(6));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l = insets.getSystemWindowInsetLeft();
            int t = insets.getSystemWindowInsetTop();
            int r = insets.getSystemWindowInsetRight();
            int b = insets.getSystemWindowInsetBottom();
            if (Build.VERSION.SDK_INT >= 28
                    && insets.getDisplayCutout() != null) {
                android.view.DisplayCutout cut = insets.getDisplayCutout();
                l = Math.max(l, cut.getSafeInsetLeft());
                t = Math.max(t, cut.getSafeInsetTop());
                r = Math.max(r, cut.getSafeInsetRight());
                b = Math.max(b, cut.getSafeInsetBottom());
            }
            v.setPadding(l + pad, t + dp(6), r + pad, b + dp(6));
            insetLeft = l;
            insetBottom = b;
            updateFinishMargins();
            return insets;
        });
    }

    /**
     * Finish pill sits just above the action bar, inset-aware;
     * the hint banner sits above it when both are visible.
     */
    void updateFinishMargins() {
        if (layout == null) return;
        int base = dp(layout.bottomBarDp + 16) + insetBottom;
        boolean finishVisible = finishButton != null
                && finishButton.getVisibility() == View.VISIBLE;
        if (finishButton != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)
                    finishButton.getLayoutParams();
            if (lp != null) {
                lp.bottomMargin = base;
                if (layout.landscape) {
                    lp.leftMargin = dp(layout.sidePaddingDp + 8)
                            + insetLeft;
                    lp.width = dp(Math.max(120, layout.railDp
                            - 2 * layout.sidePaddingDp - 16));
                } else {
                    lp.leftMargin = 0;
                    lp.width = FrameLayout.LayoutParams.WRAP_CONTENT;
                }
                finishButton.setLayoutParams(lp);
            }
        }
        if (hintBanner != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)
                    hintBanner.getLayoutParams();
            if (lp != null) {
                lp.bottomMargin = base + (finishVisible ? dp(64) : 0);
                if (layout.landscape) {
                    lp.leftMargin = dp(layout.sidePaddingDp + 8)
                            + insetLeft;
                    lp.width = dp(Math.max(120, layout.railDp
                            - 2 * layout.sidePaddingDp - 16));
                } else {
                    lp.leftMargin = dp(12);
                    lp.rightMargin = dp(12);
                    lp.width = dp(layout.boardSideDp);
                }
                hintBanner.setLayoutParams(lp);
            }
        }
    }

    /** Show the current ladder step's explanation banner. */
    void showHintBanner() {
        if (hintBanner == null || hintStep <= 0) return;
        String text = HintLadder.explain(hintTechnique, hintKey,
                hintStep);
        if (!zen && hintStep < 3)
            text += "  Tap Hint again to escalate (free).";
        hintBanner.setText(text);
        hintBanner.setContentDescription(text);
        hintBanner.setVisibility(View.VISIBLE);
        updateFinishMargins();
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
        if (hintStep < 3) hintR = hintC = -1;
        hideHintBanner();
    }

    /** Forget the ladder entirely (new board/attempt, solved). */
    void clearHintLadder() {
        hintStep = 0;
        hintTechnique = 0;
        hintTargetR = hintTargetC = -1;
        hintKey = null;
        hintHighlight = null;
        hintStep2 = null;
        hintR = hintC = -1;
        hideHintBanner();
    }

    /** Weighted vertical spacer; weight carries the intended dp gap. */
    View spacer(int gapDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0,
                Math.max(1, gapDp)));
        return v;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation / resize / multi-window: rebuild chrome at the new
        // size. Puzzle, marks, hearts, timer and stats are activity
        // state and carry over untouched.
        buildUi();
        if (board != null) board.invalidate();
    }

    LinearLayout makeTopBar() {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        gameButton = iconButton(IconView.GAME, "Game menu",
                v -> showGameSheet());
        gameButton.setLayoutParams(new LinearLayout.LayoutParams(
                dp(Math.round(126 * layout.unit)),
                dp(layout.iconButtonDp)));
        top.addView(gameButton);
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        top.addView(iconButton(IconView.HELP, "How to play",
                v -> showHelp()));
        top.addView(iconButton(IconView.STATS, "Stats", v -> showStats()));
        top.addView(iconButton(IconView.SETTINGS, "Settings",
                v -> showSettings()));
        return top;
    }

    void makeInfoViews() {
        timerView = new TextView(this);
        timerView.setTextSize(layout.timerTextSp);
        timerView.setTypeface(Typeface.DEFAULT_BOLD);
        timerView.setTextColor(INK);
        timerView.setContentDescription("Timer. Tap to pause or resume.");
        timerView.setOnClickListener(v -> setManualPaused(!manualPaused));
        gradePill = new TextView(this);
        gradePill.setTextSize(layout.gradeTextSp);
        gradePill.setTypeface(Typeface.DEFAULT_BOLD);
        gradePill.setTextColor(CRUST);
        gradePill.setPadding(dp(8), dp(3), dp(8), dp(3));
        sizeView = new TextView(this);
        sizeView.setTextSize(layout.modeTextSp);
        sizeView.setTextColor(SUBTEXT);
        // DRAFT chip (v1.12): unmissable Draft signalling in the
        // info bar, shown only while Draft mode is active.
        draftChip = new TextView(this);
        draftChip.setText("DRAFT 0/2");
        draftChip.setTextSize(11);
        draftChip.setTypeface(Typeface.DEFAULT_BOLD);
        draftChip.setTextColor(CRUST);
        draftChip.setPadding(dp(8), dp(3), dp(8), dp(3));
        draftChip.setBackground(sheets.rounded(0xFFCA9EE6, 9, 0));
        draftChip.setContentDescription("Draft mode is on");
        draftChip.setVisibility(View.GONE);
        streakView = new TextView(this);
        streakView.setTextSize(layout.modeTextSp);
        streakView.setTypeface(Typeface.DEFAULT_BOLD);
        streakView.setTextColor(INK);
        streakView.setGravity(Gravity.CENTER_VERTICAL);
        flameView = new IconView(this, IconView.FLAME, null);
        flameView.scale = layout.unit * 0.92f;
        flameView.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        streakBox = new LinearLayout(this);
        streakBox.setGravity(Gravity.CENTER_VERTICAL);
        streakBox.addView(flameView, new LinearLayout.LayoutParams(
                dp(Math.round(24 * layout.unit)),
                dp(Math.round(30 * layout.unit))));
        LinearLayout.LayoutParams streakNumLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        streakNumLp.setMargins(dp(2), 0, 0, 0);
        streakBox.addView(streakView, streakNumLp);
    }

    void makeStripViews() {
        heartsView = new HeartsView(this);
        heartsView.scale = layout.unit;
        bubblesView = new BubblesView(this);
        bubblesView.scale = layout.unit;
    }

    /**
     * Info bar (proposal B, no card/divider): timer, difficulty
     * pill, grid size separate from the pill, flame + streak number far right.
     * No Daily text (top game pill carries it), no hearts/bubbles
     * (they live on the board-attached strip).
     */
    LinearLayout makeInfoBar() {
        makeInfoViews();
        LinearLayout info = new LinearLayout(this);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(4), 0, dp(4), 0);
        info.addView(timerView);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pillLp.setMargins(dp(16), 0, dp(14), 0);
        info.addView(gradePill, pillLp);
        info.addView(sizeView);
        LinearLayout.LayoutParams draftLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        draftLp.setMargins(dp(10), 0, 0, 0);
        info.addView(draftChip, draftLp);
        View spacer = new View(this);
        info.addView(spacer, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        info.addView(streakBox);
        return info;
    }

    /** Landscape rail info: same B content, stacked. */
    LinearLayout makeInfoColumn() {
        makeInfoViews();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), 0, dp(8), 0);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(timerView);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pillLp.setMargins(dp(14), 0, dp(12), 0);
        row.addView(gradePill, pillLp);
        row.addView(sizeView);
        LinearLayout.LayoutParams draftLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        draftLp.setMargins(dp(10), 0, 0, 0);
        row.addView(draftChip, draftLp);
        col.addView(row);
        LinearLayout.LayoutParams streakLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        streakLp.setMargins(0, dp(6), 0, 0);
        col.addView(streakBox, streakLp);
        return col;
    }

    /**
     * Board-attached strip (proposal C): directly above the grid,
     * caller sizes it to board width so edges align. Placed-Mate
     * hit bubbles left, hearts right. No card/header chrome.
     */
    LinearLayout makeBoardStrip() {
        makeStripViews();
        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.addView(bubblesView, new LinearLayout.LayoutParams(
                dp(layout.bubblesWidthDp),
                LinearLayout.LayoutParams.MATCH_PARENT));
        View spacer = new View(this);
        strip.addView(spacer, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        strip.addView(heartsView, new LinearLayout.LayoutParams(
                dp(layout.heartsWidthDp),
                LinearLayout.LayoutParams.MATCH_PARENT));
        return strip;
    }

    LinearLayout makeBottomBar() {
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        undoButton = bottomButton(IconView.UNDO, "Undo", "Undo",
                v -> undo());
        bottom.addView(undoButton);
        hintButton = bottomButton(IconView.HINT, "Hint",
                "Hint ladder: nudge, elimination, reveal. "
                        + "3 credits per board, hearts untouched",
                v -> hint());
        hintButton.setOnLongClickListener(v -> {
            Toast.makeText(this, zen
                    ? "Hints are unlimited in Zen mode"
                    : "Hint credits: "
                            + HintPolicy.hintsLeft(attempt.hints)
                            + " of " + HintPolicy.BUDGET
                            + " left this board (hearts untouched)",
                    Toast.LENGTH_SHORT).show();
            return true;
        });
        bottom.addView(hintButton);
        draftButton = bottomButton(IconView.DRAFT, "Draft",
                "Draft mode: ghost Mates, free and unchecked, capped by board size",
                v -> onDraftButton());
        // Long-press clears ghosts in place (stays in/out of Draft),
        // same clear as a reclick while Draft is on.
        draftButton.setOnLongClickListener(v -> {
            clearDrafts(true);
            return true;
        });
        bottom.addView(draftButton);
        clearDraftsButton = bottomButton(IconView.CLEAR, "Clear",
                "Clear all draft ghosts", v -> clearDrafts(true));
        clearDraftsButton.setVisibility(View.GONE); // only when drafts exist
        bottom.addView(clearDraftsButton);
        if (layout.landscape)
            bottom.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(layout.bottomBarDp)));
        return bottom;
    }

    IconView iconButton(int type, String description,
                                View.OnClickListener listener) {
        IconView b = new IconView(this, type, null);
        b.scale = layout.unit * 1.22f; // v1.7: top glyphs read at a glance
        b.setContentDescription(description);
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackgroundResource(android.R.drawable.list_selector_background);
        b.setOnClickListener(listener);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                dp(layout.iconButtonDp), dp(layout.iconButtonDp)));
        return b;
    }

    IconView bottomButton(int type, String label, String description,
                                  View.OnClickListener listener) {
        IconView b = new IconView(this, type, label);
        b.scale = layout.unit * 1.12f;
        b.setContentDescription(description);
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackgroundResource(android.R.drawable.list_selector_background);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(layout.bottomButtonWidthDp(4)),
                LinearLayout.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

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
     * No player-facing level numbers anywhere (internal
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
    public void setManualPaused(boolean paused) {
        if (finishing && paused) return; // let the cascade land
        if (puzzle == null || boardDone) paused = false;
        manualPaused = paused;
        // Banner would leak the hint over the paused veil.
        if (manualPaused) hideHintBanner();
        else if (hintStep > 0 && !boardDone) showHintBanner();
        long now = System.currentTimeMillis();
        if (manualPaused) timer.pause(now);
        else if (activityResumed && dialogDepth == 0) timer.resume(now);
        updateStatus();
        if (board != null) board.invalidate();
        persistGameState();
    }


    // ---- timer --------------------------------------------------------------
    void resetTimer() {
        long now = System.currentTimeMillis();
        if (puzzle == null) { timer.reset(0, now); return; }
        timer.reset(Puzzle.parSeconds(puzzle.n, puzzle.grade()) * 1000L, now);
        boardDone = false;
        boardSolved = false;
        if (activityResumed && dialogDepth == 0 && !manualPaused) timer.resume(now);
    }

    /** Only ever called from a tick during active play. */
    void onTimerExpiry(int event) {
        if (finishing) return; // cascade solves within a second
        if (event == GameTimer.EVENT_SOFT_EXPIRY) {
            Toast.makeText(this, "⏰ Par time passed — keep going, Captain",
                    Toast.LENGTH_SHORT).show();
        } else if (event == GameTimer.EVENT_HARD_EXPIRY) {
            Toast.makeText(this, "⏰ Time! Board restarts", Toast.LENGTH_SHORT).show();
            restart();
        } else if (event == GameTimer.EVENT_STRIKE_EXPIRY) {
            hearts--;
            attempt.heartsLost++; attempt.strikes++;
            if (hearts <= 0) { boardDone = true; lose(); }
            else {
                Toast.makeText(this, "⏰ Time! " + hearts + " ❤️ left, clock reset",
                        Toast.LENGTH_SHORT).show();
                timer.refill(System.currentTimeMillis());
            }
        }
        updateStatus();
        board.invalidate();
    }

    String timerText() {
        if (puzzle == null) return generating ? "···" : "0:00";
        if (zen) return "∞";
        long ms = Math.abs(timer.remainingMs);
        long sec = (ms + 999) / 1000;
        if (timer.overtime) sec = ms / 1000;
        return String.format(java.util.Locale.US, "%s%d:%02d%s",
                timer.overtime ? "+" : "", sec / 60, sec % 60,
                manualPaused ? " ❚❚" : "");
    }

    /**
     * v1.14 keep-screen-awake (see ScreenAwake): set/clear
     * FLAG_KEEP_SCREEN_ON on the activity window and every open
     * sheet window to match (setting on && activity resumed).
     * Called on resume, on pause (clears), and on Settings toggle
     * (immediate, sheet included). The flag is window-scoped and
     * needs no permission; clearing on pause is belt-and-braces so
     * a paused/backgrounded window never holds the screen.
     */
    void applyKeepScreenAwake() {
        boolean keep = ScreenAwake.shouldKeepScreenOn(
                keepScreenAwake, activityResumed);
        applyKeepScreenAwake(getWindow(), keep);
        for (AlertDialog dialog : openDialogs)
            applyKeepScreenAwake(dialog.getWindow(), keep);
    }

    static void applyKeepScreenAwake(Window window, boolean keep) {
        if (window == null) return;
        if (keep) window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        applyKeepScreenAwake();
        // Background interval never counts: re-base the clock.
        if (dialogDepth == 0 && !manualPaused) timer.resume(System.currentTimeMillis());
        if (!timerRunning) {
            timerRunning = true;
            timerHandler.postDelayed(timerTick, 250);
        }
    }

    @Override protected void onPause() {
        super.onPause();
        activityResumed = false;
        applyKeepScreenAwake(); // clears the flag: background never holds
        timer.pause(System.currentTimeMillis());
        saveTimerState(); // elapsed/remaining preserved across switches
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
    AlertDialog showPausedDialog(AlertDialog.Builder builder) {
        dialogDepth++;
        timer.pause(System.currentTimeMillis());
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(sheets.rounded(BG, 18, 0));
        // Sheets are separate windows: without the flag on the
        // sheet itself, reading Help/Settings could still dim.
        openDialogs.add(dialog);
        applyKeepScreenAwake(dialog.getWindow(),
                ScreenAwake.shouldKeepScreenOn(
                        keepScreenAwake, activityResumed));
        dialog.setOnDismissListener(d -> {
            openDialogs.remove(dialog);
            dialogDepth = Math.max(0, dialogDepth - 1);
            if (dialogDepth == 0 && activityResumed && !boardDone && !manualPaused)
                timer.resume(System.currentTimeMillis());
        });
        dialog.show();
        // Confirm dialogs keep their buttons, in palette colours.
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE,
                AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = dialog.getButton(which);
            if (b != null) b.setTextColor(BLUE);
        }
        return dialog;
    }

    // Per-board timer preservation: elapsed/remaining/overtime keyed by
    // level+difficulty, so switching away and back (or process death)
    // resumes the same clock. Solved/restarted boards clear their entry.
    String timerKey() {
        return dailyMode ? "daily" + dailyDateInt : level + ":" + diffPref;
    }

    void saveTimerState() {
        if (puzzle == null || boardDone) return;
        java.util.Map<String, String> map = loadTimerStates();
        map.put(timerKey(), timer.encodeState());
        prefs.edit().putString("timerStates",
                GameTimer.encodeStates(map)).apply();
    }

    java.util.Map<String, String> loadTimerStates() {
        return GameTimer.decodeStates(prefs.getString("timerStates", ""));
    }

    void clearTimerState() {
        java.util.Map<String, String> map = loadTimerStates();
        if (map.remove(timerKey()) == null) return;
        prefs.edit().putString("timerStates",
                GameTimer.encodeStates(map)).apply();
    }

    void restoreTimerState() {
        long[] st = GameTimer.decodeState(loadTimerStates().get(timerKey()));
        if (st == null) return;
        long now = System.currentTimeMillis();
        timer.restore(timer.parMs, st[0], st[1], st[2] == 1, now);
        if (activityResumed && dialogDepth == 0 && !manualPaused) timer.resume(now);
    }

    // ---- full game-state persistence (see GameState) -------------------
    // One snapshot slot per mode, so Daily <-> Endless switches and
    // relaunch both restore the exact board. Written on every
    // mutation and onPause; process-death safe via SharedPreferences.

    String snapshotKey() {
        return dailyMode ? "savedDaily" : "savedEndless";
    }

    public void persistGameState() {
        if (puzzle == null || state == null) {
            prefs.edit().putBoolean("lastModeDaily", dailyMode).apply();
            return;
        }
        GameState g = new GameState();
        g.dailyMode = dailyMode;
        g.level = level;
        g.diffPref = diffPref;
        g.dailyDateInt = dailyDateInt;
        g.n = puzzle.n;
        g.grade = puzzle.grade();
        g.state = state;
        g.hearts = hearts;
        g.hintR = hintR; g.hintC = hintC;
        g.hintStep = hintStep;
        g.hintTechnique = hintTechnique;
        g.hintTargetR = hintTargetR;
        g.hintTargetC = hintTargetC;
        g.hintKey = hintKey;
        g.hintHighlight = hintHighlight;
        g.hintStep2 = hintStep2;
        g.draftMode = draftMode;
        g.manualPaused = manualPaused;
        g.boardDone = boardDone;
        g.boardSolved = boardSolved;
        g.boardRestarts = boardRestarts;
        g.zen = zen;
        g.timerMode = timerMode;
        g.draftEnabled = draftEnabled;
        g.doubleTapDraftExit = doubleTapDraftExit;
        g.elapsedMs = timer.elapsedMs;
        g.remainingMs = timer.remainingMs;
        g.overtime = timer.overtime;
        g.parMs = timer.parMs;
        g.attempt.heartsLost = attempt.heartsLost;
        g.attempt.hints = attempt.hints;
        g.attempt.drafts = attempt.drafts;
        g.attempt.strikes = attempt.strikes;
        g.attempt.mistakes = attempt.mistakes;
        g.attempt.actions = attempt.actions;
        g.attempt.recorded = attempt.recorded;
        g.attempt.autofinished = attempt.autofinished;
        g.attempt.zenUsed = attempt.zenUsed;
        g.attempt.matePlaced = attempt.matePlaced;
        g.recordOutcome = recordOutcome == null
                ? null : recordOutcome.encode();
        g.dailyAlgo = dailyAlgo;
        g.undoEntries.addAll(undoStack.entriesOldestFirst());
        prefs.edit().putString(snapshotKey(), g.encode())
                .putBoolean("lastModeDaily", dailyMode).apply();
    }

    GameState savedSnapshot(String key) {
        return GameState.decode(prefs.getString(key, null));
    }

    /** Apply a snapshot onto a freshly regenerated identical puzzle. */
    void applySnapshot(GameState g) {
        state = g.state;
        // v1.13 cap: a legacy board may carry more ghosts than its
        // size allows; keep the first limit-many. A finished
        // (locked daily) board is final and left exactly as saved.
        if (!g.boardDone) DraftLimit.trimExcess(state);
        hearts = g.hearts;
        hintR = g.hintR; hintC = g.hintC;
        hintStep = g.hintStep;
        hintTechnique = g.hintTechnique;
        hintTargetR = g.hintTargetR;
        hintTargetC = g.hintTargetC;
        hintKey = g.hintKey;
        hintHighlight = g.hintHighlight;
        hintStep2 = g.hintStep2;
        // Pre-v1.16 migration: a legacy glowing hint was a paid
        // reveal. Keep it revealed (re-taps free via the target
        // match in hint()), count already-used hints toward the
        // new budget via attempt.hints below, hearts unchanged.
        if (hintStep == 0 && hintR >= 0 && !g.boardDone) {
            hintStep = 3;
            hintTechnique = HintLadder.NUDGE;
            hintTargetR = hintR;
            hintTargetC = hintC;
            hintKey = "LEGACY:" + hintR + "," + hintC;
            hintHighlight = new boolean[puzzle.n][puzzle.n];
            hintHighlight[hintR][hintC] = true;
            hintStep2 = new boolean[puzzle.n][puzzle.n];
        }
        if (hintStep > 0 && !g.boardDone) showHintBanner();
        else hideHintBanner();
        // Settings (zen/timerMode/draft) are global prefs and
        // win over the snapshot copy; only per-board toggles restore.
        draftMode = g.draftMode && draftEnabled;
        manualPaused = g.manualPaused && !g.boardDone;
        boardDone = g.boardDone;
        boardSolved = g.boardSolved;
        boardRestarts = g.boardRestarts;
        attempt.heartsLost = g.attempt.heartsLost;
        attempt.hints = g.attempt.hints;
        attempt.drafts = g.attempt.drafts;
        attempt.strikes = g.attempt.strikes;
        attempt.mistakes = g.attempt.mistakes;
        attempt.actions = g.attempt.actions;
        attempt.recorded = g.attempt.recorded;
        attempt.autofinished = g.attempt.autofinished;
        attempt.zenUsed = g.attempt.zenUsed;
        attempt.matePlaced = g.attempt.matePlaced;
        recordOutcome = PersonalBests.Outcome.decode(g.recordOutcome);
        dailyAlgo = g.dailyAlgo;
        // Playing on in Zen makes this a Zen attempt; a legacy
        // solved board (no stored outcome) takes its mode from
        // the snapshot's Zen flag as the best available guess.
        if (zen && !boardDone) attempt.zenUsed = true;
        if (boardSolved && g.zen && recordOutcome == null)
            attempt.zenUsed = true;
        undoStack.restoreAll(g.undoEntries);
        recountCats();
        long par = Puzzle.parSeconds(puzzle.n, puzzle.grade()) * 1000L;
        long now = System.currentTimeMillis();
        timer.restore(par, g.elapsedMs, g.remainingMs, g.overtime, now);
        if (activityResumed && dialogDepth == 0 && !manualPaused && !boardDone)
            timer.resume(now);
        save();
    }

    void dealFresh(Puzzle p) {
        clearHintLadder(); // fresh attempt, fresh hint budget
        state = new int[p.n][p.n];
        if (!dailyMode) restoreDrafts(); // legacy endless drafts
        DraftLimit.trimExcess(state); // v1.13 size cap on legacy ghosts
        hearts = 3;
        catsPlaced = 0;
        boardSolved = false;
        resetTimer();
        resetAttempt();
        // Restored legacy ghosts were real draft placements; keep
        // the stats draft count at least that honest.
        attempt.drafts = Math.max(attempt.drafts, ghostCount());
        restoreTimerState(); // legacy per-board clock, if any
    }

    /** Locked daily with no snapshot (e.g. solved before v1.11). */
    void dealLockedDaily(Puzzle p) {
        clearHintLadder();
        state = new int[p.n][p.n];
        for (int r = 0; r < p.n; r++)
            state[r][p.solutionCol[r]] = Eliminations.MATE;
        catsPlaced = p.n;
        hearts = 3;
        draftMode = false;
        manualPaused = false;
        boardDone = true;
        boardSolved = true;
        resetAttempt();
        attempt.recorded = true;
        long par = Puzzle.parSeconds(p.n, p.grade()) * 1000L;
        long elapsed = 0;
        // Recover the result from the stats log if it is there.
        java.util.List<Stats.Record> log =
                Stats.parseLog(prefs.getString("statsLog", ""));
        for (int i = log.size() - 1; i >= 0; i--) {
            Stats.Record r = log.get(i);
            if ("daily".equals(r.mode) && r.level == dailyDateInt
                    && r.result == Stats.RESULT_SOLVED) {
                elapsed = r.timeMs;
                hearts = Math.max(0, 3 - r.heartsLost);
                attempt.heartsLost = r.heartsLost;
                attempt.hints = r.hintsSpent;
                attempt.drafts = r.draftsUsed;
                attempt.strikes = r.strikes;
                attempt.autofinished = r.autofinished;
                attempt.zenUsed = r.zen;
                boardRestarts = r.restarts;
                break;
            }
        }
        long now = System.currentTimeMillis();
        timer.restore(par, elapsed, par - elapsed, elapsed > par, now);
    }

    /** Record a discarded saved Endless board as abandoned (once;
     *  v1.19: only if the attempt had started — a Mate placed,
     *  a heart lost, or a hint spent. X marks/timer don't count,
     *  so size/difficulty changes on an unstarted board record
     *  nothing). */
    void recordAbandonedSnapshot(GameState g) {
        if (g.attempt.recorded || g.boardSolved) return;
        if (!g.attempt.started()) return;
        Stats.Record r = new Stats.Record(System.currentTimeMillis(),
                "endless", g.level, g.n, g.grade, Stats.RESULT_ABANDONED,
                g.elapsedMs, g.parMs, g.attempt.heartsLost, g.attempt.hints,
                g.attempt.drafts, g.attempt.strikes, g.boardRestarts,
                false, false, g.attempt.zenUsed);
        stats.add(r);
        String log = Stats.appendToLog(prefs.getString("statsLog", ""), r);
        prefs.edit().putString("statsLog", log).apply();
        persistStats();
    }

    void loadLevel(final int lvl) { loadLevel(lvl, true); }

    void loadLevel(final int lvl, boolean abandonCurrent) {
        loadLevel(lvl, abandonCurrent, diffPref);
    }

    /**
     * Deal an Endless board, optionally applying a staged
     * difficulty preference (v1.20 new-grid Create). The outgoing
     * board is persisted/recorded under the OLD preference first;
     * the new preference applies only to the board being dealt.
     * Abandonment gate lives in recordAttempt (v1.19): discarding
     * an unstarted board records nothing.
     */
    void loadLevel(final int lvl, boolean abandonCurrent,
                   int newDiffPref) {
        if (finishing) return; // cascade first (under ~2s)
        final int generation = ++loadGeneration;
        final boolean wasDaily = dailyMode;
        persistGameState(); // outgoing board, under its own mode key
        // Only same-mode board replacement abandons the attempt;
        // Daily <-> Endless switches pause it (snapshot restores it).
        if (abandonCurrent && !dailyMode) recordAttempt(Stats.RESULT_ABANDONED);
        diffPref = newDiffPref;
        dailyMode = false;
        manualPaused = false;
        boardDone = false;
        boardSolved = false;
        boardRestarts = 0;
        level = lvl;
        generating = true;
        puzzle = null;
        clearHintLadder(); // outgoing snapshot already persisted
        undoStack.clear();
        prefs.edit().putBoolean("lastModeDaily", false).apply();
        updateStatus();
        board.invalidate();
        final GameState snapshot = savedSnapshot("savedEndless");
        if (snapshot != null && !snapshot.matchesEndless(lvl, diffPref)) {
            // Explicit Endless discard (new/size/difficulty): record
            // abandoned once, slot not kept for replay. When the
            // discarded board is the current one, recordAttempt
            // above already did it; from Daily, record the slot.
            if (wasDaily) recordAbandonedSnapshot(snapshot);
            prefs.edit().remove("savedEndless").apply();
        }
        genPool.execute(() -> {
            final Puzzle p = Puzzle.forLevel(lvl, diffPref);
            ui.post(() -> {
                if (generation != loadGeneration) return; // superseded
                puzzle = p;
                generating = false;
                if (snapshot != null && snapshot.matchesEndless(lvl, diffPref)
                        && snapshot.n == p.n) {
                    applySnapshot(snapshot);
                } else {
                    dealFresh(p);
                }
                save();
                persistGameState();
                updateStatus();
                updateDraftUi();
                board.invalidate();
                if (boardDone && !boardSolved) lose();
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

    /** Daily streak as displayed: missed full day = 0, yesterday
     *  solved + today pending = still alive. */
    int effectiveDailyStreak() {
        return GameState.effectiveDailyStreak(
                prefs.getInt("dailyStreak", 0),
                prefs.getInt("lastDailyDone", 0),
                todayInt(), yesterdayInt());
    }

    static int yesterdayInt() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
        return dateInt(cal);
    }

    void loadDaily() { loadDaily(true); }

    /** Daily mode: deterministic 7x7 from the local date (see Puzzle).
     *  Grade ramp from 2026-12-14 (Master weekends only); an
     *  in-progress daily keeps the algorithm it was dealt under
     *  (snapshot marker), so upgrading never changes today's
     *  board mid-day. Once solved, today's daily is locked: no
     *  replay/restart until tomorrow (stats reset reopens it).
     *  Mid-attempt restarts after losing hearts stay allowed
     *  until solved. */
    void loadDaily(boolean abandonCurrent) {
        if (finishing) return; // cascade first (under ~2s)
        final int generation = ++loadGeneration;
        persistGameState();
        if (abandonCurrent && dailyMode) recordAttempt(Stats.RESULT_ABANDONED);
        boardRestarts = 0;
        dailyMode = true;
        manualPaused = false;
        boardDone = false;
        boardSolved = false;
        dailyDateInt = todayInt();
        generating = true;
        puzzle = null;
        clearHintLadder(); // outgoing snapshot already persisted
        undoStack.clear();
        prefs.edit().putBoolean("lastModeDaily", true).apply();
        updateStatus();
        board.invalidate();
        final int dateInt = dailyDateInt;
        final GameState snapshot = savedSnapshot("savedDaily");
        // In-progress/solved daily: regenerate with the algorithm
        // it was dealt under. Fresh daily: algorithm by date cutoff.
        dailyAlgo = snapshot != null && snapshot.matchesDaily(dateInt)
                ? snapshot.dailyAlgo
                : Puzzle.dailyAlgoForDate(dateInt);
        final int algo = dailyAlgo;
        final boolean locked = GameState.dailyLocked(
                prefs.getInt("lastDailyDone", 0), dateInt);
        if (effectiveDailyStreak() == 0
                && prefs.getInt("dailyStreak", 0) != 0)
            prefs.edit().putInt("dailyStreak", 0).apply();
        genPool.execute(() -> {
            final Puzzle p = Puzzle.forDaily(dateInt, algo);
            ui.post(() -> {
                if (generation != loadGeneration) return; // superseded
                puzzle = p;
                generating = false;
                if (snapshot != null && snapshot.matchesDaily(dateInt)
                        && snapshot.n == p.n
                        && (!locked || snapshot.boardSolved)) {
                    applySnapshot(snapshot);
                } else if (locked) {
                    dealLockedDaily(p);
                } else {
                    dealFresh(p);
                }
                persistGameState();
                updateStatus();
                updateDraftUi();
                board.invalidate();
                if (boardDone && !boardSolved) {
                    lose();
                }
            });
        });
    }

    /**
     * Internal restart: Endless manual restart, heart exhaustion,
     * hard timer expiry. Daily manual restart is
     * unavailable in the menu (see GameState.manualRestartAvailable)
     * and a solved daily never restarts. Attempt recorded as
     * restarted only if it had started (v1.19; heart-exhaustion
     * restarts always qualify via hearts lost), hearts refilled,
     * counters and clock reset, solve streak unchanged.
     */
    void restart() {
        if (puzzle == null || finishing) return;
        if (dailyMode && boardSolved) return; // daily locked once solved
        manualPaused = false;
        // v1.19: an unstarted restart records nothing and does
        // not count toward the board's restart tally either.
        if (attempt.started()) boardRestarts++;
        recordAttempt(Stats.RESULT_RESTARTED);
        pushUndo();
        saveDraftsCleared();
        state = new int[puzzle.n][puzzle.n];
        hearts = 3;
        catsPlaced = 0;
        clearHintLadder(); // new attempt, hint budget refilled
        resetTimer();
        resetAttempt();
        updateStatus();
        board.invalidate();
        persistGameState();
    }

    public void pushUndo() {
        if (state == null) return;
        undoStack.push(state, hearts);
    }

    public void undo() {
        if (finishing || undoStack.isEmpty() || puzzle == null
                || boardDone) return;
        UndoStack.Entry entry = undoStack.pop();
        state = entry.state;
        DraftLimit.trimExcess(state); // legacy snapshots obey the cap
        hearts = entry.hearts;
        recountCats();
        clearHintVisuals(); // credit not refunded; ladder kept
        updateStatus(); // also refreshes the draft badge/chip
        board.invalidate();
        persistGameState();
    }

    void recountCats() {
        catsPlaced = 0;
        for (int[] row : state) for (int v : row) if (v == Eliminations.MATE) catsPlaced++;
    }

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
    void hint() {
        if (puzzle == null || generating || boardDone || finishing)
            return;
        if (manualPaused) {
            Toast.makeText(this,
                    "Resume the board first, Captain ⚓",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        HintLadder.Deduction d = HintLadder.find(puzzle.region,
                puzzle.solutionCol, state);
        boolean same = d != null && hintStep > 0 && hintKey != null
                && (hintKey.equals(d.key)
                        || (hintStep >= 3
                                && hintTargetR == d.targetR
                                && hintTargetC == d.targetC));
        int decision = HintPolicy.decide(d != null, same, hintStep,
                zen, attempt.hints);
        if (decision == HintPolicy.NO_TARGET) {
            Toast.makeText(this, "Every Mate is placed ⚓",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (decision == HintPolicy.ALREADY_REVEALED) {
            applyHintStep(d, 3); // restore glow/banner, no charge
            Toast.makeText(this,
                    "That Mate is already glowing — no extra charge ⚓",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (decision == HintPolicy.BUDGET_EXHAUSTED) {
            String msg = "No hint credits left this board ("
                    + HintPolicy.BUDGET + " ladders used) — "
                    + "hearts untouched ⚓";
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            if (board != null) board.announceForAccessibility(msg);
            return;
        }
        attempt.actions++;
        if (decision == HintPolicy.ESCALATE_FREE) {
            applyHintStep(d, Math.min(3, hintStep + 1));
        } else { // USE_CREDIT or FREE_ZEN: new ladder, step 1
            attempt.hints++; // one credit per ladder, Zen included
            applyHintStep(d, 1);
        }
        String text = HintLadder.explain(hintTechnique, hintKey,
                hintStep);
        if (board != null) board.announceForAccessibility(text
                + (zen ? " Unlimited hints in Zen mode."
                        : " " + HintPolicy.hintsLeft(attempt.hints)
                                + " hint credits left."));
        updateStatus();
        board.invalidate();
        persistGameState();
    }

    /** Store a ladder step's visuals and show its banner. */
    void applyHintStep(HintLadder.Deduction d, int step) {
        hintStep = step;
        hintTechnique = d.technique;
        hintKey = d.key;
        hintTargetR = d.targetR;
        hintTargetC = d.targetC;
        hintHighlight = maskOf(d.highlight);
        hintStep2 = step >= 2 ? maskOf(d.step2Cells) : null;
        hintR = step >= 3 ? d.targetR : -1;
        hintC = step >= 3 ? d.targetC : -1;
        showHintBanner();
    }

    boolean[][] maskOf(java.util.List<int[]> cells) {
        boolean[][] mask = new boolean[puzzle.n][puzzle.n];
        for (int[] cell : cells) mask[cell[0]][cell[1]] = true;
        return mask;
    }

    // ---- draft mode ---------------------------------------------------------
    /** Ghosts on the board right now. */
    int ghostCount() { return DraftLimit.ghostCount(state); }

    /** Board size for the draft cap (daily is 7x7). */
    int boardSize() {
        return puzzle != null ? puzzle.n
                : dailyMode ? 7 : Puzzle.sizeForLevel(level);
    }

    /** Concurrent ghost cap for the current board. */
    int draftLimit() {
        return DraftLimit.limitForSize(boardSize());
    }

    /** "count/limit" ghost label, e.g. "2/3". */
    String draftCountLabel() {
        return DraftLimit.countLabel(boardSize(), ghostCount());
    }

    /**
     * Draft button (v1.13 reclick rule, see DraftLimit): off -> on;
     * on with ghosts -> clear them all automatically and STAY in
     * Draft; on with no ghosts -> off. So exiting with ghosts
     * present is two taps: clear, then exit. Long-press and the
     * Clear button clear in place without toggling Draft.
     */
    void onDraftButton() {
        if (boardDone || finishing) return; // final / cascade
        resetDraftTapSequence();
        int action = DraftLimit.reclickAction(draftMode, ghostCount());
        if (action == DraftLimit.RECLICK_CLEAR_AND_STAY) {
            clearDrafts(false); // undoable; frees the ghost slots
            updateDraftUi();
            persistGameState();
            Toast.makeText(this, "Drafts cleared \u2014 still in Draft, "
                    + draftCountLabel() + " ghosts"
                    + ". Tap Draft again to exit.",
                    Toast.LENGTH_SHORT).show();
            if (board != null) board.announceForAccessibility(
                    "Drafts cleared, still in Draft mode, "
                    + draftCountLabel() + " ghosts");
            return;
        }
        draftMode = action == DraftLimit.RECLICK_ENTER;
        updateDraftUi();
        if (board != null) board.announceForAccessibility(draftMode
                ? "Draft mode on, " + draftCountLabel() + " ghosts"
                : "Draft mode off");
        persistGameState();
        Toast.makeText(this, draftMode
                ? "Draft: tap cells to place ghost Mates \u00B7 "
                        + draftCountLabel() + " ghosts"
                : "Draft off \u00B7 " + draftCountLabel() + " ghosts",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Badge/chip allowance: Draft button always carries a
     * count/limit badge (e.g. "2/3", red at the cap); the info-bar
     * chip shows "DRAFT 2/3" while Draft is on. Called from
     * updateStatus too, so any board change (Mate overwriting a
     * ghost, undo, restore) keeps the count honest.
     */
    void refreshDraftAllowance() {
        int ghosts = ghostCount();
        boolean atCap = ghosts >= draftLimit();
        if (draftButton != null) {
            draftButton.badge = draftEnabled ? draftCountLabel() : null;
            draftButton.badgeColor = atCap ? 0xFFE78284 : 0xFFCA9EE6;
            draftButton.setContentDescription(!draftMode
                    ? "Draft mode off, " + draftCountLabel() + " ghosts. "
                            + "Tap to turn Draft on: ghost Mates, free "
                            + "and unchecked, at most " + draftLimit()
                            + " at once on this board."
                    : ghosts > 0
                    ? "Draft mode on, " + draftCountLabel() + " ghosts. "
                            + "Tap to clear all ghosts and stay in Draft. "
                            + "Long-press also clears."
                    : "Draft mode on, " + draftCountLabel() + " ghosts. "
                            + "Tap to turn Draft off.");
            draftButton.invalidate();
        }
        if (draftChip != null) {
            draftChip.setText("DRAFT " + draftCountLabel());
            draftChip.setContentDescription("Draft mode is on, "
                    + draftCountLabel() + " ghosts, limit "
                    + draftLimit() + " at once");
            draftChip.setVisibility(draftMode && draftEnabled
                    ? View.VISIBLE : View.GONE);
        }
        if (board != null)
            board.setContentDescription(draftMode && draftEnabled
                    ? "Matedoku board, Draft mode on, "
                            + draftCountLabel() + " ghosts"
                    : "Matedoku board");
        refreshClearDrafts();
    }

    void updateDraftUi() {
        if (draftButton != null) {
            draftButton.setVisibility(draftEnabled ? View.VISIBLE : View.GONE);
            draftButton.active = draftMode;
        }
        refreshDraftAllowance();
        updateStatus();
        if (board != null) board.invalidate();
    }

    boolean hasDrafts() {
        if (state == null) return false;
        for (int[] row : state)
            for (int v : row) if (v == Eliminations.DRAFT) return true;
        return false;
    }

    /** Clear-drafts control is contextual: only while ghosts exist. */
    void refreshClearDrafts() {
        if (clearDraftsButton == null) return;
        clearDraftsButton.setVisibility(
                draftEnabled && hasDrafts() ? View.VISIBLE : View.GONE);
    }

    /**
     * Tap in Draft mode: place/remove a ghost Mate. Free, never
     * checked, but capped concurrently by board size (DraftLimit:
     * 5x5:1, 6x6/7x7:2, 8x8/9x9:3). An over-limit tap places
     * nothing and costs nothing — no heart, no action, no undo
     * entry — just toast + shake feedback with count/limit.
     * Removing a ghost is always allowed and frees its slot.
     * Returns true if the cell changed.
     */
    boolean toggleDraft(int r, int c) {
        if (puzzle == null || !draftEnabled || boardDone || finishing)
            return false;
        if (isAutoX(r, c)) return false; // eliminated by a placed Mate
        if (state[r][c] == Eliminations.DRAFT) {
            pushUndo(); state[r][c] = Eliminations.EMPTY;
        } else if (state[r][c] == Eliminations.EMPTY) {
            if (!DraftLimit.canPlace(puzzle.n, ghostCount())) {
                onDraftLimitHit();
                return false;
            }
            pushUndo(); state[r][c] = Eliminations.DRAFT;
            attempt.drafts++; attempt.actions++;
        } else return false; // real Mate / X marks are not draftable
        saveDrafts();
        hideHintBanner();
        refreshDraftAllowance();
        board.invalidate();
        persistGameState();
        return true;
    }

    /** Over-limit feedback: toast + Draft button/chip shake. */
    void onDraftLimitHit() {
        String msg = "Draft limit " + draftCountLabel()
                + " \u2014 remove or clear a ghost first";
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        if (board != null) board.announceForAccessibility(msg);
        shake(draftButton);
        shake(draftChip);
        refreshDraftAllowance();
    }

    void shake(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return;
        v.animate().cancel();
        v.setTranslationX(0f);
        v.animate().translationX(dp(5)).setDuration(45)
                .withEndAction(() -> v.animate().translationX(dp(-5))
                        .setDuration(70)
                        .withEndAction(() -> v.animate()
                                .translationX(0f).setDuration(55)
                                .start())
                        .start())
                .start();
    }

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

    void resetDraftTapSequence() {
        lastDraftTapR = lastDraftTapC = -1;
        lastDraftChanged = false;
    }

    public void draftTap(int r, int c) {
        if (puzzle == null || !draftEnabled || boardDone || finishing)
            return;
        long now = System.currentTimeMillis();
        boolean secondTap = doubleTapDraftExit
                && r == lastDraftTapR && c == lastDraftTapC
                && now - lastDraftTapTime < 350;
        if (!secondTap) {
            lastDraftTapR = r; lastDraftTapC = c;
            lastDraftTapTime = now;
            lastDraftPreState = state[r][c];
            lastDraftCounters = attempt.drafts;
            lastDraftChanged = toggleDraft(r, c);
            return;
        }
        int preState = lastDraftPreState;
        if (lastDraftChanged) {
            if (!undoStack.isEmpty()) undoStack.pop();
            state[r][c] = preState;
            if (attempt.drafts > lastDraftCounters) {
                attempt.drafts--; attempt.actions--;
            }
        }
        resetDraftTapSequence();
        // Exit only (v1.18): leave Draft, clear every ghost, place
        // nothing. One undo snapshot restores the ghost board.
        draftMode = false;
        boolean hadGhosts = hasDrafts();
        if (hadGhosts) {
            pushUndo();
            for (int i = 0; i < state.length; i++)
                for (int j = 0; j < state[i].length; j++)
                    if (state[i][j] == Eliminations.DRAFT)
                        state[i][j] = Eliminations.EMPTY;
        }
        saveDraftsCleared();
        refreshClearDrafts();
        updateDraftUi();
        board.invalidate();
        persistGameState();
        String msg = hadGhosts ? "Draft off \u00B7 ghosts cleared"
                : "Draft off";
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        if (board != null) board.announceForAccessibility(msg);
    }

    void clearDrafts(boolean toast) {
        if (boardDone || finishing) return; // final board / cascade
        if (state == null) { saveDraftsCleared(); return; }
        boolean any = hasDrafts();
        if (any) {
            pushUndo();
            for (int r = 0; r < state.length; r++)
                for (int c = 0; c < state.length; c++)
                    if (state[r][c] == Eliminations.DRAFT) state[r][c] = Eliminations.EMPTY;
        }
        saveDraftsCleared();
        refreshDraftAllowance();
        if (board != null) board.invalidate();
        persistGameState();
        if (toast) Toast.makeText(this, any
                ? "Drafts cleared \u00B7 " + draftCountLabel() + " ghosts"
                : "No drafts to clear \u00B7 " + draftCountLabel()
                        + " ghosts",
                Toast.LENGTH_SHORT).show();
    }

    /** Drafts persist across app restart for the same level+preference board. */
    void saveDrafts() {
        if (puzzle == null || state == null || dailyMode) return;
        StringBuilder sb = new StringBuilder();
        sb.append(level).append(':').append(diffPref);
        for (int r = 0; r < puzzle.n; r++)
            for (int c = 0; c < puzzle.n; c++)
                if (state[r][c] == Eliminations.DRAFT) sb.append(':').append(r).append(',').append(c);
        prefs.edit().putString("drafts", sb.toString()).apply();
    }

    void saveDraftsCleared() {
        prefs.edit().remove("drafts").apply();
    }

    void restoreDrafts() {
        if (!draftEnabled) return;
        String saved = prefs.getString("drafts", null);
        if (saved == null) return;
        String[] parts = saved.split(":");
        try {
            if (parts.length < 3 || Integer.parseInt(parts[0]) != level
                    || Integer.parseInt(parts[1]) != diffPref) return;
            for (int i = 2; i < parts.length; i++) {
                String[] rc = parts[i].split(",");
                int r = Integer.parseInt(rc[0]), c = Integer.parseInt(rc[1]);
                if (r >= 0 && r < puzzle.n && c >= 0 && c < puzzle.n
                        && state[r][c] == Eliminations.EMPTY
                        && DraftLimit.canPlace(puzzle.n, ghostCount()))
                    state[r][c] = Eliminations.DRAFT;
            }
        } catch (Exception ignored) { }
    }

    /**
     * Two sections: info bar (timer, grade pill, size, streak)
     * and board strip (bubbles left, hearts right). Mode text
     * lives in the top game pill. Rest lives in the sheets.
     */
    void updateStatus() {
        if (timerView == null) return;
        timerView.setText(timerText());
        timerView.setContentDescription(zen
                ? "Timer off in Zen mode. Tap to pause or resume."
                : timer.overtime
                        ? statsSheets.fmtTime(timer.elapsedMs - timer.parMs)
                                + " over par. Tap to pause or resume."
                        : statsSheets.fmtTime(Math.max(0, timer.remainingMs))
                                + " left to par. Tap to pause or resume.");
        boolean low = !zen && puzzle != null && !manualPaused
                && (timer.overtime || timer.remainingMs < 30000);
        timerView.setTextColor(low ? 0xFFE78284 : INK); // Frappé red when low

        int grade = puzzle != null ? puzzle.grade() : 0;
        gradePill.setText(UiSpec.gradeShort(grade));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(9));
        pillBg.setColor(gradeColor(grade));
        gradePill.setBackground(pillBg);
        gradePill.setTextColor(grade == 0 ? SUBTEXT : CRUST);
        gradePill.setContentDescription(puzzle != null
                ? "Difficulty " + Puzzle.gradeName(grade) + ", "
                  + Puzzle.gradeDescriptor(grade) : "Difficulty");

        int size = puzzle != null ? puzzle.n : Puzzle.sizeForLevel(level);
        sizeView.setText(size + "×" + size);
        sizeView.setContentDescription(size + " by " + size + " grid");
        int streak = dailyMode ? effectiveDailyStreak()
                : (stats != null ? stats.currentStreak : 0);
        streakView.setText(String.valueOf(streak));
        String streakDesc = dailyMode
                ? "Daily streak " + streak
                : "Solve streak " + streak;
        streakView.setContentDescription(streakDesc);
        if (streakBox != null) streakBox.setContentDescription(streakDesc);
        if (gameButton != null) {
            gameButton.modeText = dailyMode ? "Daily" : "Endless";
            gameButton.setContentDescription(dailyMode
                    ? "Game menu, daily puzzle"
                    : "Game menu, endless puzzle");
            gameButton.invalidate();
        }

        heartsView.zen = zen;
        heartsView.hearts = hearts;
        heartsView.setContentDescription(zen ? "Zen mode, no hearts"
                : hearts + " of 3 hearts left");
        heartsView.invalidate();

        bubblesView.total = size;
        bubblesView.filled = catsPlaced;
        bubblesView.setContentDescription(catsPlaced + " of " + size
                + " Mates placed");
        bubblesView.invalidate();

        if (hintButton != null) {
            // Tiny badge: hint credits left this attempt (v1.16
            // separate budget; Zen unlimited). Hearts untouched.
            int left = HintPolicy.hintsLeft(attempt.hints);
            hintButton.badge = zen ? "∞" : String.valueOf(left);
            hintButton.badgeColor = !zen && left == 0
                    ? 0xFFE78284 : 0xFFE5C890;
            hintButton.setContentDescription(zen
                    ? "Hint ladder, unlimited in Zen mode. Tap for "
                            + "a nudge, tap again to escalate."
                    : "Hint ladder, " + left + " of "
                            + HintPolicy.BUDGET + " credits left "
                            + "this board. Tap for a nudge, tap "
                            + "again to escalate for free. "
                            + "Hearts are never spent on hints.");
            hintButton.invalidate();
        }
        if (undoButton != null) {
            undoButton.dimmed = undoStack.isEmpty();
            undoButton.invalidate();
        }
        refreshDraftAllowance();
        refreshFinishButton();
    }

    /**
     * Finish it pill visibility (see AutoFinish for the soundness
     * rules). Recomputed on every status refresh — board moves,
     * Draft/pause toggles, loads — so it can never linger on a
     * board that stopped being trivial, and fades/slides in only
     * on the transition to visible.
     */
    void refreshFinishButton() {
        if (finishButton == null) return;
        java.util.List<int[]> cells = (!finishing && puzzle != null
                && state != null)
                ? AutoFinish.remainingCells(puzzle.region,
                        puzzle.solutionCol, state)
                : null;
        boolean show = !finishing && AutoFinish.shouldShow(
                finishEnabled, draftMode, boardDone, manualPaused,
                generating, cells == null ? 0 : cells.size());
        boolean wasVisible = finishButton.getVisibility()
                == View.VISIBLE;
        if (show) {
            int n = cells.size();
            finishButton.setContentDescription("Finish it: place the "
                    + "last " + n + " forced Mate" + (n == 1 ? "" : "s")
                    + ". No heart cost; the solve will be marked "
                    + "autofinished.");
            if (finishButton.getVisibility() != View.VISIBLE) {
                finishButton.setAlpha(0f);
                finishButton.setTranslationY(dp(12));
                finishButton.setVisibility(View.VISIBLE);
                finishButton.animate().alpha(1f).translationY(0f)
                        .setDuration(220).start();
                if (board != null) board.announceForAccessibility(
                        "Finish it available: every remaining Mate "
                                + "is forced");
            }
        } else if (finishButton.getVisibility() == View.VISIBLE) {
            finishButton.animate().cancel();
            finishButton.setVisibility(View.GONE);
        }
        // Restack the banner only on visibility transitions;
        // this runs on every timer tick.
        if (show != wasVisible) updateFinishMargins();
    }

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
    void finishIt() {
        if (finishing || puzzle == null || state == null || boardDone
                || draftMode || manualPaused || generating) return;
        final java.util.List<int[]> cells = AutoFinish.remainingCells(
                puzzle.region, puzzle.solutionCol, state);
        if (cells == null) { // stale tap: board stopped qualifying
            refreshFinishButton();
            return;
        }
        finishing = true;
        attempt.autofinished = true;
        attempt.actions++;
        clearHintLadder();
        for (int r = 0; r < puzzle.n; r++)
            for (int c = 0; c < puzzle.n; c++)
                if (state[r][c] == Eliminations.DRAFT)
                    state[r][c] = Eliminations.EMPTY;
        saveDraftsCleared();
        refreshFinishButton();
        updateStatus();
        board.invalidate();
        persistGameState();
        if (board != null) board.announceForAccessibility(
                "Finishing: placing the last " + cells.size()
                        + " forced Mates");
        final int token = ++finishToken;
        final int[] idx = {0};
        final Runnable[] step = new Runnable[1];
        step[0] = () -> {
            if (token != finishToken) { finishing = false; return; }
            if (!activityResumed) { // wait out backgrounding
                ui.postDelayed(step[0], 250);
                return;
            }
            if (idx[0] < cells.size()) {
                int[] cell = cells.get(idx[0]++);
                if (state[cell[0]][cell[1]] != Eliminations.MATE) {
                    state[cell[0]][cell[1]] = Eliminations.MATE;
                    catsPlaced++;
                    attempt.matePlaced = true;
                }
                board.invalidate();
                updateStatus();
                persistGameState();
                ui.postDelayed(step[0], 180);
                return;
            }
            finishing = false;
            recountCats();
            if (catsPlaced == puzzle.n) win();
            else { // unreachable if detection held; stay honest
                updateStatus();
                board.invalidate();
                persistGameState();
            }
        };
        ui.postDelayed(step[0], 120);
    }



    /** Derived auto-X: empty cell eliminated by a placed Mate. */
    public boolean isAutoX(int r, int c) {
        return puzzle != null && state != null
                && Eliminations.isAutoX(puzzle.region, state, r, c);
    }

    /** Place/remove a Mate. Wrong cell costs a heart (unless zen). */
    public void toggleCat(int r, int c) {
        if (puzzle == null || boardDone || finishing) return;
        // Auto-X cells are logically eliminated by a correct Mate:
        // ignore placement attempts there instead of costing a heart
        // for an accidental double-tap/long-press.
        if (isAutoX(r, c)) return;
        if (state[r][c] == Eliminations.WRONG_X) return;
        pushUndo();
        applyMateToggle(r, c);
    }

    /** Mate placement/removal with the undo snapshot already
     *  pushed by the caller. */
    void applyMateToggle(int r, int c) {
        if (state[r][c] == Eliminations.MATE) {
            state[r][c] = Eliminations.EMPTY;
            catsPlaced--;
            clearHintVisuals();
        } else if (state[r][c] == Eliminations.WRONG_X) {
            return; // permanent red X this attempt
        } else {
            if (puzzle.solutionCol[r] == c) {
                state[r][c] = Eliminations.MATE;
                catsPlaced++;
                attempt.matePlaced = true; // attempt has started
                attempt.actions++;
                if (hintTargetR == r && hintTargetC == c)
                    clearHintLadder(); // deduction resolved
                else clearHintVisuals();
                if (catsPlaced == puzzle.n) { win(); }
            } else {
                state[r][c] = Eliminations.WRONG_X;
                attempt.mistakes++; attempt.strikes++; attempt.actions++;
                clearHintVisuals(); // board changed under the ladder
                if (!zen) {
                    hearts--;
                    attempt.heartsLost++;
                    if (hearts <= 0) { lose(); }
                    else Toast.makeText(this, "No Mate there! " + hearts
                            + " \u2764\uFE0F left",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "No Mate there \u2693",
                            Toast.LENGTH_SHORT).show();
                }
            }
        }
        updateStatus();
        board.invalidate();
        persistGameState();
    }

    public void toggleX(int r, int c) {
        if (puzzle == null || boardDone || finishing) return;
        // Tapping an auto-X is a no-op: it is derived, not manual
        // state, so there is nothing to toggle and no action counts.
        // (A manual X underneath an elimination can still be tapped
        // off; the derived auto-X then simply remains visible.)
        if (isAutoX(r, c)) return;
        if (state[r][c] == Eliminations.EMPTY) { pushUndo(); state[r][c] = Eliminations.MANUAL_X; attempt.actions++; }
        else if (state[r][c] == Eliminations.MANUAL_X) { pushUndo(); state[r][c] = Eliminations.EMPTY; }
        else return;
        hideHintBanner(); // marks changed; ladder identity kept
        updateStatus();
        board.invalidate();
        persistGameState();
    }

    /** One cell of a drag stroke (paint or erase, see DragStroke). */
    public void dragApply(int r, int c, int mode) {
        if (puzzle == null || boardDone || finishing) return;
        if (DragStroke.apply(puzzle.region, state, r, c, mode)) {
            hideHintBanner();
            board.invalidate();
        }
    }

    void win() {
        clearHintLadder();
        boardDone = true;
        boardSolved = true;
        if (!dailyMode) completed++;
        else if (prefs.getInt("lastDailyDone", 0) != dailyDateInt) {
            int streak = GameState.nextDailyStreak(
                    prefs.getInt("dailyStreak", 0),
                    prefs.getInt("lastDailyDone", 0),
                    dailyDateInt, yesterdayInt());
            prefs.edit().putInt("lastDailyDone", dailyDateInt)
                    .putInt("dailyStreak", streak)
                    .putInt("dailyBestStreak", Math.max(streak,
                            prefs.getInt("dailyBestStreak", 0)))
                    .apply();
        }
        save();
        recordAttempt(Stats.RESULT_SOLVED);
        persistGameState(); // solved board + daily lock survive relaunch
        showCompletion();
    }





    /**
     * Designed completion sheet (daily + endless parity): brand,
     * headline, grade pill, time-vs-par bar, hearts/hints/clean,
     * flame streak, stats rows, Share + Done/Next actions.
     * Also reopenable for a locked daily via the game menu.
     */


    // ---- stats recording ----------------------------------------------------
    void resetAttempt() {
        timer.clearElapsed(); // fresh attempt
        attempt.reset();
        attempt.zenUsed = zen; // dealt/restarted in Zen = Zen board
        recordOutcome = null; // no record judged for this board yet
    }

    void persistPersonalBests() {
        prefs.edit().putString(PersonalBests.PREF_KEY,
                personalBests.encode()).apply();
    }

    /**
     * Record the current attempt once. Solved attempts always
     * record; abandoned/restarted only once the attempt has
     * started (Mate placed / heart lost / hint spent, v1.19),
     * so New puzzle / Restart / size / difficulty changes on
     * an unstarted board record nothing.
     */
    void recordAttempt(int result) {
        if (puzzle == null || !attempt.shouldRecord(result, timer.elapsedMs))
            return;
        boolean clean = result == Stats.RESULT_SOLVED && attempt.isClean();
        long now = System.currentTimeMillis();
        Stats.Record r = new Stats.Record(now,
                dailyMode ? "daily" : "endless",
                dailyMode ? dailyDateInt : level,
                puzzle.n, puzzle.grade(), result,
                timer.elapsedMs, timer.parMs, attempt.heartsLost, attempt.hints,
                attempt.drafts, attempt.strikes, boardRestarts, clean,
                attempt.autofinished
                        && result == Stats.RESULT_SOLVED,
                attempt.zenUsed);
        stats.add(r);
        if (result == Stats.RESULT_SOLVED) {
            // Judge the personal best once, here, and keep the
            // outcome with the board (snapshot) so reopening the
            // result replays the same badge instead of re-judging
            // against the record this solve may have just set.
            recordOutcome = personalBests.applySolve(puzzle.n,
                    puzzle.grade(), attempt.zenUsed,
                    timer.elapsedMs, now, clean,
                    attempt.hints, attempt.heartsLost, boardRestarts,
                    attempt.autofinished);
            persistPersonalBests();
        }
        String log = Stats.appendToLog(prefs.getString("statsLog", ""), r);
        prefs.edit().putString("statsLog", log).apply();
        persistStats();
        if (result != Stats.RESULT_ABANDONED) clearTimerState();
        attempt.recorded = true;
    }

    void persistStats() {
        prefs.edit().putString("statsAgg", stats.encode()).apply();
    }

    /**
     * Settings → Reset stats. Local-only (Android is fully offline).
     * Design choice: endless level progress, the current board, and all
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




    void lose() {
        hideHintBanner();
        boardDone = true;
        refreshFinishButton();
        persistGameState();
        showPausedDialog(new AlertDialog.Builder(this)
                .setTitle("Out of hearts")
                .setMessage("No penalty — just try the same board again, "
                        + "or switch on Zen mode for unlimited mistakes "
                        + "and unlimited hints.")
                .setCancelable(false)
                .setPositiveButton("Try again", (d, w) -> restart())
                .setNeutralButton("Zen mode", (d, w) -> {
                    zen = true; save(); restart();
                }));
    }


    // ---- drawn chrome: icons, hearts, bubbles, logo ------------------------
    // No emoji in the chrome: every control is a small vector-style
    // drawing in the Frappé palette, with a content description.




    /** Block-grid logo mark: 3x3 coloured blocks, Mate centre. */







    /** Three hearts, nothing else. Zen shows an infinity mark. */







}
