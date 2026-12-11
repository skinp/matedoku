package com.pawdoku.app;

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
public class MainActivity extends Activity {

    // Catppuccin Frappé palette.
    static final int[] REGION_COLORS = {
            0xFFE78284, // red
            0xFFEF9F76, // peach
            0xFFE5C890, // yellow
            0xFFA6D189, // green
            0xFF81C8BE, // teal
            0xFF99D1DB, // sky
            0xFF8CAAEE, // blue
            0xFFCA9EE6, // mauve
            0xFFF4B8E4, // pink
    };
    static final int BG = 0xFF303446;       // base
    static final int MANTLE = 0xFF292C3C;
    static final int CRUST = 0xFF232634;
    static final int SURFACE0 = 0xFF414559;
    static final int SURFACE1 = 0xFF51576D;
    static final int BLUE = 0xFF8CAAEE;
    static final int TEAL = 0xFF81C8BE;
    static final int INK = 0xFFC6D0F5;      // text
    static final int SUBTEXT = 0xFFA5ADCE;  // subtext0
    static final int YELLOW = 0xFFE5C890;
    static final int WRONG_X = 0xFF9E2B25;  // deep red, reads on pastel accents

    private SharedPreferences prefs;
    private BoardView board;
    private TextView timerView, gradePill, sizeView, streakView, draftChip;
    private LinearLayout streakBox;
    private IconView flameView;
    private IconView gameButton;
    private HeartsView heartsView;
    private BubblesView bubblesView;
    private IconView hintButton, draftButton, clearDraftsButton, undoButton;
    // v1.15 Finish it pill, overlaid above the action bar (see
    // buildUi) so appearing/disappearing never shifts the board
    // or the bottom controls.
    private TextView finishButton;
    private int insetLeft, insetBottom; // for overlay margins
    boolean finishEnabled = AutoFinish.DEFAULT_ENABLED;
    boolean finishing;      // cascade in progress: input locked
    private int finishToken; // invalidates a superseded cascade
    // v1.16 hint ladder state (persisted in GameState). hintR/C
    // remain the step-3 reveal glow only.
    private TextView hintBanner;
    int hintStep, hintTechnique;
    int hintTargetR = -1, hintTargetC = -1;
    String hintKey;
    boolean[][] hintHighlight, hintStep2;
    int dialogDepth; // >0 while any sheet/dialog is open (timer paused)
    boolean manualPaused;
    UiSpec.Layout layout;
    private final ExecutorService genPool = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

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
    private final java.util.Set<AlertDialog> openDialogs =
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
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final Runnable timerTick = new Runnable() {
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
    private final UndoStack undoStack = new UndoStack();
    // Monotonic token: only the latest load may deal its board, so a
    // superseded generation (same level, changed preference, rapid
    // mode switches) can never overwrite the current one.
    private int loadGeneration;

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

    private void save() {
        prefs.edit().putInt("level", level).putBoolean("zen", zen)
                .putInt("completed", completed).putInt("diffPref", diffPref)
                .putInt("timerMode", timerMode)
                .putBoolean("draftEnabled", draftEnabled)
                .putBoolean("doubleTapDraftExit", doubleTapDraftExit)
                .putBoolean(ScreenAwake.PREF_KEY, keepScreenAwake)
                .putBoolean(AutoFinish.PREF_KEY, finishEnabled)
                .apply();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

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
    private void buildUi() {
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
            board = new BoardView(this);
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
            board = new BoardView(this);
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
        finishButton.setBackground(cardBg(BLUE, 0xFFA6C0F5, 26, 0));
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
        hintBanner.setBackground(rounded(MANTLE, 14, SURFACE1));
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
    private void applyInsets(final LinearLayout root) {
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
    private void updateFinishMargins() {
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
    private void showHintBanner() {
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

    private void hideHintBanner() {
        if (hintBanner != null
                && hintBanner.getVisibility() == View.VISIBLE) {
            hintBanner.setVisibility(View.GONE);
            updateFinishMargins();
        }
    }

    /** Drop ladder visuals/banner, keep the paid ladder identity
     *  so the next Hint tap on the same deduction escalates free. */
    private void clearHintVisuals() {
        hintHighlight = null;
        hintStep2 = null;
        if (hintStep < 3) hintR = hintC = -1;
        hideHintBanner();
    }

    /** Forget the ladder entirely (new board/attempt, solved). */
    private void clearHintLadder() {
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
    private View spacer(int gapDp) {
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

    private LinearLayout makeTopBar() {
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

    private void makeInfoViews() {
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
        draftChip.setBackground(rounded(0xFFCA9EE6, 9, 0));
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

    private void makeStripViews() {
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
    private LinearLayout makeInfoBar() {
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
    private LinearLayout makeInfoColumn() {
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
    private LinearLayout makeBoardStrip() {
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

    private LinearLayout makeBottomBar() {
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

    private IconView iconButton(int type, String description,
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

    private IconView bottomButton(int type, String label, String description,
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
    private LinearLayout brandHeader(String subtitle) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, dp(14), 0, dp(4));
        LogoView logo = new LogoView(this);
        col.addView(logo, new LinearLayout.LayoutParams(dp(72), dp(72)));
        TextView name = new TextView(this);
        name.setText("Matedoku");
        name.setTextSize(22);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextColor(INK);
        name.setGravity(Gravity.CENTER);
        col.addView(name);
        if (subtitle != null) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextSize(13);
            sub.setTextColor(SUBTEXT);
            sub.setGravity(Gravity.CENTER);
            col.addView(sub);
        }
        return col;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(SUBTEXT);
        t.setPadding(dp(20), dp(16), dp(20), dp(6));
        return t;
    }

    private TextView sheetText(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(INK);
        t.setPadding(dp(20), dp(4), dp(20), dp(4));
        return t;
    }

    /** Rounded Frappé surface, optional 1dp border. */
    private GradientDrawable rounded(int color, int radiusDp,
                                     int strokeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radiusDp));
        bg.setColor(color);
        if (strokeColor != 0) bg.setStroke(dp(1), strokeColor);
        return bg;
    }

    /** Card surface with a pressed state (ripple-style feedback
     *  without leaving the Frappé palette). */
    private StateListDrawable cardBg(int normal, int pressed,
                                     int radiusDp, int strokeColor) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},
                rounded(pressed, radiusDp, strokeColor));
        bg.addState(new int[]{}, rounded(normal, radiusDp, strokeColor));
        return bg;
    }

    /**
     * Designed sheet action: subtle mantle card + border, drawn
     * icon, title + one-line subtitle, chevron. Clearly tappable,
     * same language as the top icon buttons and chips (v1.12;
     * replaces the bare text rows in Captain's screenshots).
     */
    private LinearLayout actionRow(LinearLayout parent, int icon,
                                   String title, String subtitle,
                                   int titleColor,
                                   View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(12), dp(10));
        row.setMinimumHeight(dp(56));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(cardBg(MANTLE, SURFACE0, 14, SURFACE0));
        row.setContentDescription(subtitle != null
                ? title + ". " + subtitle : title);
        row.setOnClickListener(listener);
        IconView iv = new IconView(this, icon, null);
        iv.scale = 0.92f;
        iv.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(titleColor);
        t.setSingleLine(true);
        texts.addView(t);
        if (subtitle != null) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextSize(13);
            sub.setTextColor(SUBTEXT);
            sub.setSingleLine(true);
            texts.addView(sub);
        }
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMargins(dp(12), 0, 0, 0);
        row.addView(texts, textLp);
        TextView chev = new TextView(this);
        chev.setText("\u203A");
        chev.setTextSize(22);
        chev.setTextColor(SUBTEXT);
        chev.setPadding(dp(8), 0, dp(2), 0);
        chev.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chev);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), dp(4), dp(16), dp(4));
        parent.addView(row, lp);
        return row;
    }

    private LinearLayout actionRow(LinearLayout parent, int icon,
                                   String title, String subtitle,
                                   View.OnClickListener listener) {
        return actionRow(parent, icon, title, subtitle, INK, listener);
    }

    /** Non-tappable status card (e.g. locked daily): teal border
     *  and icon, no chevron, so it never reads as a button. */
    private void statusCard(LinearLayout parent, int icon,
                            String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setMinimumHeight(dp(56));
        row.setBackground(rounded(MANTLE, 14, TEAL));
        row.setContentDescription(title + ". " + subtitle);
        IconView iv = new IconView(this, icon, null);
        iv.scale = 0.92f;
        iv.tint = TEAL;
        iv.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(INK);
        t.setSingleLine(true);
        texts.addView(t);
        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextSize(13);
        sub.setTextColor(SUBTEXT);
        sub.setSingleLine(true);
        texts.addView(sub);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMargins(dp(12), 0, 0, 0);
        row.addView(texts, textLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), dp(4), dp(16), dp(4));
        parent.addView(row, lp);
    }

    /** Non-tappable info row for Help/Stats: icon + title + short
     *  wrapping explanation, same card language as actions. */
    private void infoRow(LinearLayout parent, int icon, String title,
                         String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setMinimumHeight(dp(56));
        row.setBackground(rounded(MANTLE, 14, SURFACE0));
        row.setContentDescription(title + ". " + subtitle);
        IconView iv = new IconView(this, icon, null);
        iv.scale = 0.92f;
        iv.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(INK);
        t.setSingleLine(true);
        texts.addView(t);
        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextSize(13);
        sub.setTextColor(SUBTEXT);
        sub.setLineSpacing(0, 1.15f);
        texts.addView(sub);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMargins(dp(12), 0, 0, 0);
        row.addView(texts, textLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), dp(4), dp(16), dp(4));
        parent.addView(row, lp);
    }

    /** Bold sub-label inside a Settings section (e.g. DRAFT). */
    private void subLabel(LinearLayout parent, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(INK);
        t.setPadding(dp(20), dp(10), dp(20), dp(2));
        parent.addView(t);
    }

    /** One short helper line under a selector (no paragraphs). */
    private void helperText(LinearLayout parent, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(SUBTEXT);
        t.setPadding(dp(20), dp(3), dp(20), dp(2));
        parent.addView(t);
    }

    /**
     * In-sheet Close button (Frappé surface, full width). Replaces
     * the AlertDialog button bar, whose default theme strip read
     * as an odd brown/grey bar in Captain's screenshots. Tap
     * outside / Back still dismiss too.
     */
    private void closeFooter(LinearLayout parent,
                             final AlertDialog[] holder) {
        TextView close = new TextView(this);
        close.setText("Close");
        close.setTextSize(16);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setTextColor(INK);
        close.setGravity(Gravity.CENTER);
        close.setSingleLine(true);
        close.setClickable(true);
        close.setFocusable(true);
        close.setContentDescription("Close");
        close.setBackground(cardBg(SURFACE0, SURFACE1, 14, SURFACE1));
        close.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        lp.setMargins(dp(16), dp(18), dp(16), dp(4));
        parent.addView(close, lp);
    }

    /** Top-right X for the game menu (footer Close is below). */
    private void topCloseRow(LinearLayout parent,
                             final AlertDialog[] holder) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.setPadding(dp(8), dp(6), dp(8), 0);
        IconView x = new IconView(this, IconView.CLOSE, null);
        x.scale = 0.95f;
        x.setContentDescription("Close");
        x.setClickable(true);
        x.setFocusable(true);
        x.setBackgroundResource(
                android.R.drawable.list_selector_background);
        x.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        row.addView(x, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(-20)); // overlap brand padding
        parent.addView(row, lp);
    }

    /**
     * Segmented choice chips (v1.12): single-line labels, one
     * fixed height, balanced wrap rows when the sheet is too
     * narrow (UiSpec.chipLayout) — "Expert"/"Master" can no
     * longer break mid-word or stretch their row. Tapping a chip
     * restyles the row in place and reports via the callback;
     * whether that applies immediately or only stages a selection
     * (Endless new-grid, v1.20) is the caller's call.
     */
    private void choiceRow(LinearLayout parent, String[] labels,
                           int selected, final Choice choice) {
        int longest = 1;
        for (String label : labels)
            longest = Math.max(longest, label.length());
        float fontScale = getResources().getConfiguration().fontScale;
        if (fontScale <= 0) fontScale = 1f;
        // Conservative sheet width estimate (dialog margins +
        // row padding + chip margins), font-scale adjusted so
        // large system fonts wrap instead of squeezing.
        int sheetDp = Math.min(layout.widthDp - 32, 560);
        int avail = Math.round((sheetDp - 38) / fontScale);
        UiSpec.ChipLayout cl = UiSpec.chipLayout(avail, labels.length,
                longest);
        final TextView[] chips = new TextView[labels.length];
        for (int r = 0; r < cl.rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(dp(16), r == 0 ? dp(2) : dp(6), dp(16), dp(2));
            for (int c = 0; c < cl.columns; c++) {
                final int pos = r * cl.columns + c;
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(0,
                                dp(cl.chipHeightDp), 1f);
                lp.setMargins(dp(3), 0, dp(3), 0);
                if (pos >= labels.length) {
                    // Spacer keeps last-row chips the same width
                    // as the rows above (clean grid, no stretch).
                    row.addView(new View(this), lp);
                    continue;
                }
                TextView chip = new TextView(this);
                chip.setText(labels[pos]);
                chip.setTextSize(cl.textSp);
                chip.setSingleLine(true);
                chip.setEllipsize(null);
                chip.setIncludeFontPadding(false);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(4), 0, dp(4), 0);
                chip.setClickable(true);
                chip.setFocusable(true);
                chip.setContentDescription(labels[pos]
                        + (pos == selected ? ", selected" : ""));
                chip.setBackground(pos == selected
                        ? cardBg(BLUE, 0xFFA6C0F5, 12, 0)
                        : cardBg(SURFACE0, SURFACE1, 12, SURFACE1));
                chip.setTextColor(pos == selected ? CRUST : INK);
                if (pos == selected)
                    chip.setTypeface(Typeface.DEFAULT_BOLD);
                chips[pos] = chip;
                chip.setOnClickListener(v -> {
                    for (int i = 0; i < chips.length; i++) {
                        if (chips[i] == null) continue;
                        boolean sel = i == pos;
                        chips[i].setBackground(sel
                                ? cardBg(BLUE, 0xFFA6C0F5, 12, 0)
                                : cardBg(SURFACE0, SURFACE1, 12, SURFACE1));
                        chips[i].setTextColor(sel ? CRUST : INK);
                        chips[i].setTypeface(sel
                                ? Typeface.DEFAULT_BOLD
                                : Typeface.DEFAULT);
                        chips[i].setContentDescription(labels[i]
                                + (sel ? ", selected" : ""));
                    }
                    choice.onChoice(pos);
                });
                row.addView(chip, lp);
            }
            parent.addView(row);
        }
    }

    private LinearLayout sheetColumn() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(BG);
        col.setPadding(0, 0, 0, dp(14));
        return col;
    }

    private ScrollView sheetScroll(LinearLayout col) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        scroll.addView(col);
        return scroll;
    }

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
    private void showGameSheet() {
        if (finishing) return; // cascade lands first
        final LinearLayout col = sheetColumn();
        final AlertDialog[] holder = new AlertDialog[1];
        topCloseRow(col, holder);
        String head = dailyMode
                ? "Daily \u00B7 " + dailyDateInt / 10000 + "-"
                  + String.format(java.util.Locale.US, "%02d-%02d",
                        dailyDateInt / 100 % 100, dailyDateInt % 100)
                  + " \u00B7 streak " + effectiveDailyStreak()
                : "Endless \u00B7 solved " + completed;
        col.addView(brandHeader(head));

        col.addView(sectionLabel("MODE"));
        choiceRow(col, new String[]{"Daily", "Endless"},
                dailyMode ? 0 : 1, pos -> {
                    if (pos == 0 && !dailyMode) {
                        if (holder[0] != null) holder[0].dismiss();
                        loadDaily(false);
                    } else if (pos == 1 && dailyMode) {
                        if (holder[0] != null) holder[0].dismiss();
                        loadLevel(level, false);
                    }
                });

        col.addView(sectionLabel("BOARD"));
        if (dailyMode && boardSolved) {
            statusCard(col, IconView.LOCK, "Daily solved \u2014 locked",
                    "Final board until tomorrow \u00B7 streak "
                    + effectiveDailyStreak());
        }
        if (!dailyMode) {
            if (GameState.manualRestartAvailable(dailyMode)) {
                actionRow(col, IconView.RESTART, "Restart this board",
                        "Same board \u00B7 hearts refilled", v -> {
                            if (holder[0] != null) holder[0].dismiss();
                            restart();
                        });
            }
        }
        if (!boardDone) {
            actionRow(col,
                    manualPaused ? IconView.PLAY : IconView.PAUSE,
                    manualPaused ? "Resume" : "Pause",
                    manualPaused ? "Back to the board"
                            : "Clock holds \u00B7 board hidden", v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        setManualPaused(!manualPaused);
                    });
        }
        if (puzzle != null && boardSolved) {
            actionRow(col, IconView.STATS, "View result",
                    "Time, hearts & streak", v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        showCompletion();
                    });
            actionRow(col, IconView.SHARE, "Share result",
                    "Copy or send your result", v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        shareResult(shareText(attempt.isClean()));
                    });
        }

        if (!dailyMode) {
            // New-grid staging (v1.20): chips only stage size +
            // difficulty; the current board is untouched until
            // Create applies both and deals. Closing the sheet
            // discards the staged selection.
            final int curSize = puzzle != null ? puzzle.n
                    : Puzzle.sizeForLevel(level);
            final int curDiff = diffPref;
            final int[] staged = {curSize, curDiff};
            final String[] diffNames = {"Any", "Easy", "Medium",
                    "Hard", "Expert", "Master"};
            final TextView[] createBtn = new TextView[1];
            Runnable refreshCreate = () -> {
                String label = "Create " + staged[0] + "\u00D7"
                        + staged[0] + " \u00B7 " + diffNames[staged[1]];
                createBtn[0].setText(label);
                createBtn[0].setContentDescription(label
                        + " puzzle. Deals a fresh board; current "
                        + "board is discarded.");
            };
            col.addView(sectionLabel("NEW PUZZLE \u00B7 GRID SIZE"));
            choiceRow(col,
                    new String[]{"5\u00D75", "6\u00D76", "7\u00D77",
                            "8\u00D78", "9\u00D79"},
                    curSize - 5, pos -> {
                        staged[0] = pos + 5;
                        refreshCreate.run();
                    });
            col.addView(sectionLabel("NEW PUZZLE \u00B7 DIFFICULTY"));
            choiceRow(col,
                    new String[]{"Any", "Easy", "Med", "Hard",
                            "Expert", "Master"},
                    curDiff, pos -> {
                        staged[1] = pos;
                        refreshCreate.run();
                    });
            helperText(col, "Pick size and difficulty, then Create. "
                    + "Nothing changes until you do.");
            LinearLayout createRow = new LinearLayout(this);
            createRow.setPadding(dp(16), dp(6), dp(16), dp(2));
            createBtn[0] = completionButton("", true, v -> {
                if (holder[0] != null) holder[0].dismiss();
                int target = UiSpec.newGridTargetLevel(level,
                        curSize, staged[0], curDiff, staged[1]);
                loadLevel(target, true, staged[1]);
            });
            LinearLayout.LayoutParams createLp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(52));
            createBtn[0].setLayoutParams(createLp);
            createRow.addView(createBtn[0]);
            col.addView(createRow);
            refreshCreate.run();
        }
        closeFooter(col, holder);
        holder[0] = showPausedDialog(new AlertDialog.Builder(this)
                .setView(sheetScroll(col)));
    }

    /**
     * Help sheet (v1.12 redesign): structured, scannable, visual —
     * mini-board diagram, gesture/hearts/tools icon rows and grade
     * pills instead of the old wall of text. Short copy only;
     * every row references the actual in-app element it explains.
     */
    private void showHelp() {
        if (finishing) return; // cascade lands first
        final LinearLayout col = sheetColumn();
        final AlertDialog[] holder = new AlertDialog[1];
        topCloseRow(col, holder);
        col.addView(brandHeader("How to play"));

        col.addView(sectionLabel("THE GOAL"));
        LinearLayout diagramCard = new LinearLayout(this);
        diagramCard.setOrientation(LinearLayout.VERTICAL);
        diagramCard.setGravity(Gravity.CENTER_HORIZONTAL);
        diagramCard.setPadding(dp(16), dp(14), dp(16), dp(10));
        diagramCard.setBackground(rounded(MANTLE, 14, SURFACE0));
        HelpDiagramView diagram = new HelpDiagramView(this);
        diagram.setContentDescription("Example board: one Mate placed, "
                + "faint X marks on its row, column, colour region and "
                + "touching squares, one bold manual X, one draft ghost");
        int diagramDp = Math.min(240, Math.max(180,
                layout.widthDp - 120));
        diagramCard.addView(diagram, new LinearLayout.LayoutParams(
                dp(diagramDp), dp(diagramDp)));
        TextView caption = new TextView(this);
        caption.setText("One Mate per row, column & colour. "
                + "Mates never touch \u2014 not even diagonally.");
        caption.setTextSize(14);
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        caption.setTextColor(INK);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(10), 0, dp(2));
        diagramCard.addView(caption);
        TextView legend = new TextView(this);
        legend.setText("Faint \u2715 = auto-eliminated by the Mate \u00B7 "
                + "bold \u2715 = your mark \u00B7 faded Mate = draft ghost");
        legend.setTextSize(12);
        legend.setTextColor(SUBTEXT);
        legend.setGravity(Gravity.CENTER);
        diagramCard.addView(legend);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(dp(16), dp(4), dp(16), dp(4));
        col.addView(diagramCard, cardLp);

        col.addView(sectionLabel("GESTURES"));
        infoRow(col, IconView.TAP, "Tap \u2014 \u2715 mark",
                "Tap again to clear it. Your marks stay until you "
                + "remove them.");
        infoRow(col, IconView.CHECK, "Double-tap / long-press \u2014 Mate",
                "Place a Mate. Its row, column, colour and touching "
                + "squares auto-\u2715; removing it clears those.");
        infoRow(col, IconView.DRAG, "Drag \u2014 paint / erase \u2715",
                "Drag paints \u2715 marks. Start the drag on an \u2715 "
                + "to erase instead.");

        col.addView(sectionLabel("HEARTS & THE DAILY"));
        infoRow(col, IconView.HEART, "Three hearts",
                "Only a wrong Mate costs one (plus the opt-in timer "
                + "strike in Settings) \u2014 hints never do. Lose all "
                + "three and the board restarts, hearts refilled "
                + "\u2014 your streak survives.");
        infoRow(col, IconView.LOCK, "Daily locks once solved",
                "The solved daily is final until tomorrow: no restart, "
                + "no replay. View or share the result from the menu. "
                + "Daily grades ramp through the week: gentler "
                + "Mon\u2013Tue, harder Wed\u2013Fri (Expert at most), "
                + "Master only on Sat\u2013Sun, Sunday hardest.");
        infoRow(col, IconView.FLAME, "Streaks",
                "Flame by the board: daily streak in Daily, solve "
                + "streak in Endless.");

        col.addView(sectionLabel("RECORDS"));
        infoRow(col, IconView.STATS, "Personal bests",
                "Your fastest solve for each board size \u00D7 "
                + "grade, Daily and Endless together \u2014 the "
                + "full grids live in Stats \u2192 Records. "
                + "Normal and Zen keep separate records, never "
                + "mixed: a board Zen touched at any point counts "
                + "as Zen. In Normal, Finish it solves count too, "
                + "badged autofinished. Hints, "
                + "hearts lost and restarts still count; a record "
                + "is badged clean only for a clean, "
                + "never-restarted solve, otherwise assisted. "
                + "Matching your best to the second ties it "
                + "\u2014 the earlier record stands.");

        col.addView(sectionLabel("TOOLS"));
        infoRow(col, IconView.HINT, "Hint ladder \u2014 3 credits",
                "Hints have their own budget: 3 ladders per board "
                + "attempt (badge = credits left; unlimited in Zen), "
                + "never a heart. One credit buys a whole ladder "
                + "for one deduction: tap for a nudge (technique + "
                + "highlighted row/column/colour, no answer), tap "
                + "again for the forced \u2715 eliminations, tap "
                + "again to reveal the Mate. Escalating the same "
                + "deduction is free; a new deduction costs a new "
                + "credit. A solve with any hint or heart lost "
                + "is not a clean solve; Finish it alone is.");
        infoRow(col, IconView.DRAFT, "Draft \u2014 ghost Mates",
                "Lavender frame + DRAFT chip mean Draft is on. Ghosts "
                + "are free, never checked, never count toward "
                + "winning, but capped at once by board size: "
                + "5\u00D75: 1 \u00B7 6\u00D76: 2 \u00B7 7\u00D77: 2 "
                + "\u00B7 8\u00D78: 3 \u00B7 9\u00D79: 3. The Draft "
                + "button badge and chip show count/limit (this board: "
                + draftCountLabel() + "). Removing or clearing a ghost "
                + "frees its slot. Tap Draft again with ghosts showing "
                + "to clear them and stay in Draft; tap again with none "
                + "to exit. Long-press Draft also clears. Double-tap "
                + "anywhere in Draft to leave Draft and clear every "
                + "ghost (Settings toggle, default on) \u2014 it never "
                + "commits a ghost as a Mate and never costs a heart.");
        infoRow(col, IconView.UNDO, "Undo",
                "Steps back one move, hearts included.");
        infoRow(col, IconView.CHECK, "Finish it \u2014 forced endgame",
                "When every remaining Mate is forced \u2014 the only "
                + "square left in its row, column and colour given "
                + "your marks \u2014 a Finish it button appears above "
                + "the tools. Tap it and the last Mates place "
                + "themselves, no heart cost. The solve still counts "
                + "(streak and daily included), marked "
                + "autofinished, and can still be a clean solve; it "
                + "still counts for Normal personal bests, badged "
                + "autofinished. Hidden in "
                + "Draft mode; turn it off in Settings \u2192 Finish it.");

        col.addView(sectionLabel("GRADES"));
        helperText(col, "The hardest technique the board needs:");
        String[][] grades = {
                {"Easy", "forced singles"},
                {"Medium", "+ pointing / locking"},
                {"Hard", "+ subsets, no lookahead"},
                {"Expert", "arc consistency / one-step lookahead"},
                {"Master", "deep multi-step contradiction"},
        };
        for (int g = 1; g <= 5; g++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(3), dp(16), dp(3));
            TextView pill = new TextView(this);
            pill.setText(grades[g - 1][0]);
            pill.setTextSize(12);
            pill.setTypeface(Typeface.DEFAULT_BOLD);
            pill.setTextColor(CRUST);
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setBackground(rounded(gradeColor(g), 10, 0));
            row.addView(pill, new LinearLayout.LayoutParams(
                    dp(76), dp(28)));
            TextView desc = new TextView(this);
            desc.setText(grades[g - 1][1]);
            desc.setTextSize(14);
            desc.setTextColor(INK);
            desc.setSingleLine(true);
            LinearLayout.LayoutParams descLp =
                    new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            descLp.setMargins(dp(12), 0, 0, 0);
            row.addView(desc, descLp);
            col.addView(row);
        }

        col.addView(sectionLabel("THE CLOCK"));
        infoRow(col, IconView.CLOCK, "Counts down to par",
                "The clock shows time left to par (then + over par); "
                + "the result sheet shows your elapsed time. Pauses "
                + "for sheets, dialogs and backgrounding. Tap the "
                + "timer to pause; behaviour (soft par / hard limit / "
                + "strike) lives in Settings. Leaving the app keeps "
                + "your exact board, marks, hearts and clock.");

        col.addView(sectionLabel("SCREEN"));
        infoRow(col, IconView.SETTINGS, "Keep screen awake",
                "On by default (Settings \u2192 Keep screen awake): "
                + "the screen won't dim while Matedoku is in front, "
                + "however long you think. Turn it off there to use "
                + "your normal system screen timeout.");
        closeFooter(col, holder);
        holder[0] = showPausedDialog(new AlertDialog.Builder(this)
                .setView(sheetScroll(col)));
    }

    /** Settings: zen, timer, screen, finish-it, draft, reset stats. */
    private void showSettings() {
        if (finishing) return; // cascade lands first
        final LinearLayout col = sheetColumn();
        final AlertDialog[] holder = new AlertDialog[1];
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            col.removeAllViews();
            col.addView(brandHeader("Settings"));

            col.addView(sectionLabel("ZEN MODE"));
            choiceRow(col, new String[]{"Off", "On"}, zen ? 1 : 0, pos -> {
                zen = pos == 1;
                // Zen touching this attempt makes its record a
                // Zen record, even if toggled back off (v1.17).
                if (zen && !boardDone) attempt.zenUsed = true;
                save();
                // Toggling Zen pauses/resumes the countdown in place;
                // elapsed and remaining are preserved, never reset.
                updateStatus();
                fill[0].run();
            });
            helperText(col, "No hearts, unlimited hints, "
                    + "no timer pressure. Boards Zen touches set "
                    + "Zen records, separate from Normal.");

            col.addView(sectionLabel("TIMER"));
            choiceRow(col, new String[]{"Soft par", "Hard limit", "Strike"},
                    timerMode, pos -> {
                        if (pos == timerMode) return;
                        timerMode = pos;
                        save();
                        updateStatus(); // mode change preserves the clock
                        fill[0].run();
                    });
            helperText(col, "Soft par just notes it \u00B7 Hard limit "
                    + "restarts \u00B7 Strike costs a heart.");

            col.addView(sectionLabel("SCREEN"));
            subLabel(col, "Keep screen awake");
            choiceRow(col, new String[]{"Off", "On"},
                    keepScreenAwake ? 1 : 0, pos -> {
                        keepScreenAwake = pos == 1;
                        save();
                        // Applies immediately, this sheet included:
                        // on stops the dimming now, off hands the
                        // screen back to the system timeout now.
                        applyKeepScreenAwake();
                        fill[0].run();
                    });
            helperText(col, "On (default): the screen won't dim "
                    + "while Matedoku is in front. Off: normal "
                    + "system screen timeout.");

            col.addView(sectionLabel("FINISH IT"));
            subLabel(col, "Finish it button");
            choiceRow(col, new String[]{"Off", "On"},
                    finishEnabled ? 1 : 0, pos -> {
                        finishEnabled = pos == 1;
                        save();
                        refreshFinishButton();
                        fill[0].run();
                    });
            helperText(col, "On (default): when every remaining "
                    + "Mate is a forced single, a Finish it button "
                    + "places them for you \u2014 no heart cost, but "
                    + "the solve is marked autofinished; clean "
                    + "depends only on hearts and hints.");

            col.addView(sectionLabel("DRAFT"));
            subLabel(col, "Allow Draft");
            choiceRow(col, new String[]{"Off", "On"}, draftEnabled ? 1 : 0,
                    pos -> {
                        draftEnabled = pos == 1;
                        save();
                        if (!draftEnabled) {
                            draftMode = false;
                            clearDrafts(false);
                        }
                        updateDraftUi();
                        persistGameState();
                        fill[0].run();
                    });
            // Explanatory limit line: the full size table plus
            // this board's live count/limit. No mode selector —
            // the cap is concurrent only (see DraftLimit).
            helperText(col, "Ghost limit at once by board size: "
                    + "5\u00D75: 1 \u00B7 6\u00D76: 2 \u00B7 7\u00D77: 2 "
                    + "\u00B7 8\u00D78: 3 \u00B7 9\u00D79: 3. "
                    + "This board: " + draftCountLabel() + " ghosts. "
                    + "Removing or clearing a ghost frees its slot.");
            subLabel(col, "Double-tap exits Draft");
            choiceRow(col, new String[]{"Off", "On"},
                    doubleTapDraftExit ? 1 : 0, pos -> {
                        doubleTapDraftExit = pos == 1;
                        save();
                        persistGameState();
                        fill[0].run();
                    });
            helperText(col, "On (default): in Draft, double-tap "
                    + "anywhere to leave Draft and clear every ghost "
                    + "\u2014 no Mate is placed, no heart costs. Off: "
                    + "double-taps just toggle ghosts and stay in "
                    + "Draft. Tap Draft again with ghosts showing to "
                    + "clear them and stay in Draft; tap again with "
                    + "none to exit. Long-press Draft also clears.");

            col.addView(sectionLabel("STATS"));
            actionRow(col, IconView.TRASH, "Reset stats\u2026",
                    "Wipes stats only \u00B7 board & settings kept",
                    0xFFFF8A8A, v -> confirmResetStats());
            closeFooter(col, holder);
        };
        fill[0].run();
        holder[0] = showPausedDialog(new AlertDialog.Builder(this)
                .setView(sheetScroll(col)));
    }

    /** Manual pause: clock holds, board hides behind a paused veil. */
    void setManualPaused(boolean paused) {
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

    private interface Choice { void onChoice(int pos); }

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
    private void onTimerExpiry(int event) {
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

    private String timerText() {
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
    private void applyKeepScreenAwake() {
        boolean keep = ScreenAwake.shouldKeepScreenOn(
                keepScreenAwake, activityResumed);
        applyKeepScreenAwake(getWindow(), keep);
        for (AlertDialog dialog : openDialogs)
            applyKeepScreenAwake(dialog.getWindow(), keep);
    }

    private static void applyKeepScreenAwake(Window window, boolean keep) {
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
    private AlertDialog showPausedDialog(AlertDialog.Builder builder) {
        dialogDepth++;
        timer.pause(System.currentTimeMillis());
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(rounded(BG, 18, 0));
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
    private String timerKey() {
        return dailyMode ? "daily" + dailyDateInt : level + ":" + diffPref;
    }

    private void saveTimerState() {
        if (puzzle == null || boardDone) return;
        java.util.Map<String, String> map = loadTimerStates();
        map.put(timerKey(), timer.encodeState());
        prefs.edit().putString("timerStates",
                GameTimer.encodeStates(map)).apply();
    }

    private java.util.Map<String, String> loadTimerStates() {
        return GameTimer.decodeStates(prefs.getString("timerStates", ""));
    }

    private void clearTimerState() {
        java.util.Map<String, String> map = loadTimerStates();
        if (map.remove(timerKey()) == null) return;
        prefs.edit().putString("timerStates",
                GameTimer.encodeStates(map)).apply();
    }

    private void restoreTimerState() {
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

    private String snapshotKey() {
        return dailyMode ? "savedDaily" : "savedEndless";
    }

    void persistGameState() {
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

    private GameState savedSnapshot(String key) {
        return GameState.decode(prefs.getString(key, null));
    }

    /** Apply a snapshot onto a freshly regenerated identical puzzle. */
    private void applySnapshot(GameState g) {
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

    private void dealFresh(Puzzle p) {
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
    private void dealLockedDaily(Puzzle p) {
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
    private void recordAbandonedSnapshot(GameState g) {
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
    private int effectiveDailyStreak() {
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
    private void restart() {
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

    private void pushUndo() {
        if (state == null) return;
        undoStack.push(state, hearts);
    }

    private void undo() {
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

    private void recountCats() {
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
    private void hint() {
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
    private void applyHintStep(HintLadder.Deduction d, int step) {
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

    private boolean[][] maskOf(java.util.List<int[]> cells) {
        boolean[][] mask = new boolean[puzzle.n][puzzle.n];
        for (int[] cell : cells) mask[cell[0]][cell[1]] = true;
        return mask;
    }

    // ---- draft mode ---------------------------------------------------------
    /** Ghosts on the board right now. */
    private int ghostCount() { return DraftLimit.ghostCount(state); }

    /** Board size for the draft cap (daily is 7x7). */
    private int boardSize() {
        return puzzle != null ? puzzle.n
                : dailyMode ? 7 : Puzzle.sizeForLevel(level);
    }

    /** Concurrent ghost cap for the current board. */
    private int draftLimit() {
        return DraftLimit.limitForSize(boardSize());
    }

    /** "count/limit" ghost label, e.g. "2/3". */
    private String draftCountLabel() {
        return DraftLimit.countLabel(boardSize(), ghostCount());
    }

    /**
     * Draft button (v1.13 reclick rule, see DraftLimit): off -> on;
     * on with ghosts -> clear them all automatically and STAY in
     * Draft; on with no ghosts -> off. So exiting with ghosts
     * present is two taps: clear, then exit. Long-press and the
     * Clear button clear in place without toggling Draft.
     */
    private void onDraftButton() {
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
    private void refreshDraftAllowance() {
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

    private void updateDraftUi() {
        if (draftButton != null) {
            draftButton.setVisibility(draftEnabled ? View.VISIBLE : View.GONE);
            draftButton.active = draftMode;
        }
        refreshDraftAllowance();
        updateStatus();
        if (board != null) board.invalidate();
    }

    private boolean hasDrafts() {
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
    private void onDraftLimitHit() {
        String msg = "Draft limit " + draftCountLabel()
                + " \u2014 remove or clear a ghost first";
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        if (board != null) board.announceForAccessibility(msg);
        shake(draftButton);
        shake(draftChip);
        refreshDraftAllowance();
    }

    private void shake(View v) {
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
    private int lastDraftTapR = -1, lastDraftTapC = -1;
    private int lastDraftPreState, lastDraftCounters;
    private boolean lastDraftChanged;
    private long lastDraftTapTime;

    private void resetDraftTapSequence() {
        lastDraftTapR = lastDraftTapC = -1;
        lastDraftChanged = false;
    }

    void draftTap(int r, int c) {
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

    private void clearDrafts(boolean toast) {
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
    private void saveDrafts() {
        if (puzzle == null || state == null || dailyMode) return;
        StringBuilder sb = new StringBuilder();
        sb.append(level).append(':').append(diffPref);
        for (int r = 0; r < puzzle.n; r++)
            for (int c = 0; c < puzzle.n; c++)
                if (state[r][c] == Eliminations.DRAFT) sb.append(':').append(r).append(',').append(c);
        prefs.edit().putString("drafts", sb.toString()).apply();
    }

    private void saveDraftsCleared() {
        prefs.edit().remove("drafts").apply();
    }

    private void restoreDrafts() {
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
                        ? fmtTime(timer.elapsedMs - timer.parMs)
                                + " over par. Tap to pause or resume."
                        : fmtTime(Math.max(0, timer.remainingMs))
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
    private void finishIt() {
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

    /** Grade colours, gentle -> alarming: green/teal/yellow/peach/red. */
    static int gradeColor(int grade) {
        int[] colors = {SURFACE0, 0xFFA6D189, 0xFF81C8BE,
                0xFFE5C890, 0xFFEF9F76, 0xFFE78284};
        return colors[Math.max(0, Math.min(5, grade))];
    }

    /** Derived auto-X: empty cell eliminated by a placed Mate. */
    private boolean isAutoX(int r, int c) {
        return puzzle != null && state != null
                && Eliminations.isAutoX(puzzle.region, state, r, c);
    }

    /** Place/remove a Mate. Wrong cell costs a heart (unless zen). */
    void toggleCat(int r, int c) {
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
    private void applyMateToggle(int r, int c) {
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

    void toggleX(int r, int c) {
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
    void dragApply(int r, int c, int mode) {
        if (puzzle == null || boardDone || finishing) return;
        if (DragStroke.apply(puzzle.region, state, r, c, mode)) {
            hideHintBanner();
            board.invalidate();
        }
    }

    private void win() {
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

    private LinearLayout resultRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(7), dp(20), dp(7));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(14);
        l.setTextColor(SUBTEXT);
        row.addView(l, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextColor(INK);
        row.addView(v);
        return row;
    }

    private TextView completionButton(String label, boolean primary,
                                      View.OnClickListener listener) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setIncludeFontPadding(false);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(label);
        b.setBackground(primary
                ? cardBg(BLUE, 0xFFA6C0F5, 14, 0)
                : cardBg(SURFACE0, SURFACE1, 14, SURFACE1));
        b.setTextColor(primary ? CRUST : INK);
        if (primary) b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(52), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * Designed completion sheet (daily + endless parity): brand,
     * headline, grade pill, time-vs-par bar, hearts/hints/clean,
     * flame streak, stats rows, Share + Done/Next actions.
     * Also reopenable for a locked daily via the game menu.
     */
    private void showCompletion() {
        if (puzzle == null) return;
        boolean clean = attempt.isClean();
        int grade = puzzle.grade();
        LinearLayout col = sheetColumn();
        String head = dailyMode
                ? "Daily · " + dailyDateInt / 10000 + "-"
                  + String.format(java.util.Locale.US, "%02d-%02d",
                        dailyDateInt / 100 % 100, dailyDateInt % 100)
                : "Endless · "
                  + puzzle.n + "×" + puzzle.n;
        col.addView(brandHeader(head));

        TextView headline = new TextView(this);
        headline.setText(dailyMode ? "Daily solved!" : "Solved!");
        headline.setTextSize(26);
        headline.setTypeface(Typeface.DEFAULT_BOLD);
        headline.setTextColor(INK);
        headline.setGravity(Gravity.CENTER);
        headline.setPadding(0, dp(8), 0, dp(2));
        col.addView(headline);
        TextView sub = sheetText(clean && attempt.autofinished
                ? "✨ Clean solve — no hearts, no hints! "
                        + "⚓ Autofinished the forced endgame."
                : attempt.autofinished
                ? "⚓ Autofinished — the last forced Mates were "
                        + "placed for you."
                : clean
                ? "✨ Clean solve — no hearts, no hints!"
                : "Every Mate found his spot. Nicely done, Captain.");
        sub.setGravity(Gravity.CENTER);
        col.addView(sub);

        // grade pill + size, centred
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setGravity(Gravity.CENTER);
        pillRow.setPadding(0, dp(10), 0, dp(4));
        TextView pill = new TextView(this);
        pill.setText(UiSpec.gradeShort(grade) + " · "
                + Puzzle.gradeDescriptor(grade));
        pill.setTextSize(12);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setTextColor(CRUST);
        pill.setPadding(dp(12), dp(5), dp(12), dp(5));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(12));
        pillBg.setColor(gradeColor(grade));
        pill.setBackground(pillBg);
        pillRow.addView(pill);
        col.addView(pillRow);

        // Big elapsed time. The info-bar clock counts DOWN to par,
        // so spell out both numbers here: elapsed 1:48 with par
        // 5:30 is the same state as 3:42 left on the board clock.
        long elapsed = timer.elapsedMs, par = Math.max(1, timer.parMs);
        TextView bigTime = new TextView(this);
        bigTime.setText(fmtTime(elapsed));
        bigTime.setTextSize(44);
        bigTime.setTypeface(Typeface.DEFAULT_BOLD);
        bigTime.setTextColor(INK);
        bigTime.setGravity(Gravity.CENTER);
        bigTime.setIncludeFontPadding(false);
        bigTime.setPadding(0, dp(10), 0, 0);
        col.addView(bigTime);
        TextView deltaText = new TextView(this);
        deltaText.setText(elapsed <= par
                ? fmtTime(par - elapsed) + " left under par \u00B7 par "
                        + fmtTime(par)
                : fmtTime(elapsed - par) + " over par \u00B7 par "
                        + fmtTime(par));
        deltaText.setTextSize(14);
        deltaText.setTextColor(elapsed <= par ? 0xFFA6D189 : 0xFFEF9F76);
        deltaText.setGravity(Gravity.CENTER);
        deltaText.setPadding(0, dp(2), 0, dp(4));
        col.addView(deltaText);
        addRecordStrip(col, grade, elapsed);

        // time vs par bar
        col.addView(sectionLabel("TIME VS PAR"));
        LinearLayout bar = new LinearLayout(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setCornerRadius(dp(7));
        barBg.setColor(SURFACE0);
        bar.setBackground(barBg);
        float frac = Math.min(1f, (float) elapsed / Math.max(elapsed, par));
        View fill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(7));
        fillBg.setColor(elapsed <= par ? 0xFFA6D189 : 0xFFEF9F76);
        fill.setBackground(fillBg);
        bar.addView(fill, new LinearLayout.LayoutParams(0, dp(14),
                Math.max(0.02f, frac)));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, dp(14),
                Math.max(0.001f, 1f - frac)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        barLp.setMargins(dp(20), dp(2), dp(20), dp(4));
        col.addView(bar, barLp);
        col.addView(resultRow("Elapsed " + fmtTime(elapsed),
                "par " + fmtTime(par)));

        // headline cards: hearts / hints / streak / solved total
        int streak = dailyMode ? effectiveDailyStreak()
                : stats.currentStreak;
        statCardRow(col,
                statCard(IconView.HEART, 0xFFE78284,
                        zen ? "\u221E" : hearts + "/3", "HEARTS LEFT",
                        attempt.heartsLost + " lost"),
                statCard(IconView.HINT, YELLOW,
                        String.valueOf(attempt.hints), "HINTS",
                        clean && attempt.autofinished
                                ? "clean · autofinished"
                                : attempt.autofinished ? "autofinished"
                                : clean ? "clean solve \u2728"
                                : "this board"));
        statCardRow(col,
                statCard(IconView.FLAME, 0xFFEF9F76,
                        String.valueOf(streak),
                        dailyMode ? "DAILY STREAK" : "SOLVE STREAK",
                        "best " + (dailyMode
                                ? prefs.getInt("dailyBestStreak", 0)
                                : stats.bestStreak)),
                statCard(IconView.STATS, 0,
                        String.valueOf(stats.totalSolved()),
                        "SOLVED TOTAL",
                        dailyMode ? "next daily tomorrow"
                                : "keep going, Captain"));

        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(dp(16), dp(16), dp(16), dp(6));
        final String share = shareText(clean);
        actions.addView(completionButton("Share", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            shareResult(share);
        }));
        if (dailyMode) {
            actions.addView(completionButton("Endless", false, v -> {
                if (holder[0] != null) holder[0].dismiss();
                loadLevel(level, false);
            }));
            actions.addView(completionButton("Done", true, v -> {
                if (holder[0] != null) holder[0].dismiss();
            }));
        } else {
            actions.addView(completionButton("Done", false, v -> {
                if (holder[0] != null) holder[0].dismiss();
            }));
            actions.addView(completionButton("New puzzle", true, v -> {
                if (holder[0] != null) holder[0].dismiss();
                loadLevel(level + 1);
            }));
        }
        col.addView(actions);
        holder[0] = showPausedDialog(new AlertDialog.Builder(this)
                .setView(sheetScroll(col))
                .setCancelable(false));
    }

    // ---- stats recording ----------------------------------------------------
    private void resetAttempt() {
        timer.clearElapsed(); // fresh attempt
        attempt.reset();
        attempt.zenUsed = zen; // dealt/restarted in Zen = Zen board
        recordOutcome = null; // no record judged for this board yet
    }

    private void persistPersonalBests() {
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
    private void recordAttempt(int result) {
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

    private void persistStats() {
        prefs.edit().putString("statsAgg", stats.encode()).apply();
    }

    /**
     * Settings → Reset stats. Local-only (Android is fully offline).
     * Design choice: endless level progress, the current board, and all
     * settings/preferences are kept; only stats are wiped. The legacy
     * "completed" solved total is wiped too, since it feeds stats.
     */
    private void confirmResetStats() {
        AlertDialog dialog = showPausedDialog(new AlertDialog.Builder(this)
                .setTitle("Reset stats?")
                .setMessage("This permanently wipes your local Matedoku stats:\n"
                        + "• Board records, personal bests and history\n"
                        + "• Aggregates, mastery, and time-vs-par\n"
                        + "• Solve and daily streaks\n"
                        + "• Milestones and solved totals\n\n"
                        + "Kept: the current board, your progress, "
                        + "and all settings/preferences.\n\n"
                        + "This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset stats", (d, w) -> resetStats()));
        Button destructive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (destructive != null) destructive.setTextColor(0xFFFF8A8A);
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (cancel != null) cancel.requestFocus(); // safe default
    }

    private void resetStats() {
        stats.reset();
        personalBests.reset();
        recordOutcome = null;
        completed = 0;
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : Stats.RESET_PREF_KEYS) editor.remove(key);
        // Store an explicit empty aggregate (rather than leaving the key
        // absent) so the pre-v1.4 legacy migration can never re-seed it.
        editor.putString("statsAgg", stats.encode())
                .putString(PersonalBests.PREF_KEY,
                        personalBests.encode())
                .putInt("completed", 0);
        editor.commit();

        // The current board stays playable. If its attempt has not been
        // recorded yet, start its stats accounting from the reset point
        // so pre-reset hearts/hints/time do not resurrect in new stats.
        if (!attempt.recorded) {
            attempt.reset(); // hint budget refills with the attempt
            clearHintLadder();
            boardRestarts = 0;
            timer.clearElapsed();
        }
        // Stats reset is the one exception to the daily lock: a
        // solved daily (current or saved) reopens for a fresh attempt.
        GameState savedDaily = savedSnapshot("savedDaily");
        if (savedDaily != null && savedDaily.boardSolved)
            prefs.edit().remove("savedDaily").apply();
        updateStatus();
        board.invalidate();
        Toast.makeText(this, "📊 Stats reset — fresh logbook, Captain",
                Toast.LENGTH_SHORT).show();
        if (dailyMode && boardSolved) loadDaily(false);
        else persistGameState();
    }

    private static String fmtTime(long ms) {
        long sec = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private static String fmtDate(long ts) {
        return ts == 0 ? "—" : new java.text.SimpleDateFormat("yyyy-MM-dd",
                java.util.Locale.US).format(new java.util.Date(ts));
    }

    /** Short record date for a grid cell: "Dec 11" (year added
     *  when it is not the current year; full date is in the
     *  cell's content description). */
    private static String fmtShortDate(long ts) {
        if (ts == 0) return "\u2014";
        java.util.Calendar then = java.util.Calendar.getInstance();
        then.setTimeInMillis(ts);
        int year = then.get(java.util.Calendar.YEAR);
        int thisYear = java.util.Calendar.getInstance()
                .get(java.util.Calendar.YEAR);
        return new java.text.SimpleDateFormat(
                year == thisYear ? "MMM d" : "MMM d, yy",
                java.util.Locale.US).format(new java.util.Date(ts));
    }

    /**
     * Personal-best strip on the completion card (v1.17): new /
     * first-recorded badge with previous vs new, tie, or the
     * standing best to beat, labelled Normal or Zen. Uses the
     * outcome judged when the solve was recorded; a solved board
     * from before v1.17 (no stored outcome) shows the standing
     * best without claiming a new record.
     */
    private void addRecordStrip(LinearLayout col, int grade,
                                long elapsed) {
        PersonalBests.Outcome o = recordOutcome;
        if (o == null || o.size != puzzle.n || o.grade != grade
                || o.timeMs / 1000 != elapsed / 1000) {
            PersonalBests.Entry best = personalBests.get(
                    puzzle.n, grade, attempt.zenUsed);
            o = new PersonalBests.Outcome(
                    PersonalBests.OUTCOME_NONE,
                    puzzle.n, grade, attempt.zenUsed,
                    attempt.autofinished, elapsed, 0,
                    attempt.isClean() && boardRestarts == 0,
                    best == null ? 0 : best.timeMs,
                    best == null ? 0 : best.timestamp,
                    best != null && best.clean,
                    best != null && best.autofinished);
        }
        String cell = o.size + "\u00D7" + o.size + " "
                + Puzzle.gradeName(o.grade) + " \u00B7 "
                + PersonalBests.modeName(o.zen);
        String title, detail;
        int stroke;
        switch (o.kind) {
            case PersonalBests.OUTCOME_FIRST:
                title = "\uD83C\uDFC6 First recorded " + cell + " solve";
                detail = "Personal best set: " + fmtTime(o.timeMs)
                        + " \u00B7 " + o.badge()
                        + (o.clean || o.autofinished ? ""
                                : " (hints/hearts still count)");
                stroke = 0xFFA6D189;
                break;
            case PersonalBests.OUTCOME_NEW_RECORD:
                title = "\uD83C\uDFC6 New personal best \u2014 " + cell;
                detail = fmtTime(o.timeMs) + " beats "
                        + fmtTime(o.previousTimeMs) + " by "
                        + fmtTime((o.previousTimeMs / 1000
                                - o.timeMs / 1000) * 1000)
                        + " \u00B7 " + o.badge();
                stroke = 0xFFA6D189;
                break;
            case PersonalBests.OUTCOME_TIED:
                title = "\uD83E\uDD1D Tied your personal best \u2014 "
                        + cell;
                detail = fmtTime(o.timeMs) + " matches the standing "
                        + "best \u00B7 " + o.badge()
                        + " solve \u00B7 earlier record stands";
                stroke = BLUE;
                break;
            default:
                title = "Personal best \u2014 " + cell;
                if (o.previousTimeMs == 0) {
                    detail = "No eligible personal best recorded "
                            + "for this cell yet.";
                } else if (elapsed / 1000
                        == o.previousTimeMs / 1000) {
                    detail = "Standing best: "
                            + fmtTime(o.previousTimeMs) + " \u00B7 "
                            + o.previousBadge()
                            + " \u00B7 set "
                            + fmtDate(o.previousTimestamp);
                } else {
                    detail = "Best remains "
                            + fmtTime(o.previousTimeMs) + " \u00B7 "
                            + o.previousBadge()
                            + " \u00B7 "
                            + fmtTime((elapsed / 1000
                                    - o.previousTimeMs / 1000) * 1000)
                            + " to beat";
                }
                stroke = SURFACE0;
                break;
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        card.setBackground(rounded(MANTLE, 14, stroke));
        card.setContentDescription(title + ". " + detail);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(INK);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
        TextView d = new TextView(this);
        d.setText(detail);
        d.setTextSize(13);
        d.setTextColor(SUBTEXT);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, dp(2), 0, 0);
        card.addView(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(16), dp(8), dp(16), dp(4));
        col.addView(card, lp);
    }

    /**
     * Stats \u2192 Records (v1.17): Normal and Zen personal-best
     * grids, shown as two clearly labelled sets and never
     * mixed. Each cell: best time, date, clean / assisted /
     * autofinished badge; empty cells muted. Normal includes
     * Finish it solves (badged autofinished, can be clean).
     */
    private void addRecordsSection(LinearLayout col) {
        col.addView(sectionLabel("RECORDS \u2014 PERSONAL BESTS"));
        helperText(col, "Fastest solve per size \u00D7 grade \u00B7 "
                + "Daily + Endless \u00B7 Normal and Zen separate.");
        addRecordsGrid(col, false);
        addRecordsGrid(col, true);
    }

    private void addRecordsGrid(LinearLayout col, boolean zen) {
        String mode = PersonalBests.modeName(zen);
        TextView head = new TextView(this);
        head.setText(zen ? "\uD83E\uDDD8 ZEN RECORDS" : "\u2693 NORMAL RECORDS");
        head.setTextSize(14);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setTextColor(INK);
        head.setPadding(dp(20), dp(12), dp(20), dp(2));
        col.addView(head);
        PersonalBests.Entry overall =
                personalBests.fastestOverall(zen);
        helperText(col, zen
                ? "Boards Zen touched at any point land here."
                : "Finish it counts here, badged autofinished.");
        helperText(col, overall == null
                ? "No " + mode + " records yet \u2014 solve a board "
                        + "and its cell fills in, Captain."
                : "Fastest " + mode + " overall: "
                        + fmtTime(overall.timeMs) + " \u00B7 "
                        + overall.size + "\u00D7" + overall.size + " "
                        + Puzzle.gradeName(overall.grade) + " \u00B7 "
                        + overall.badge() + " \u00B7 set "
                        + fmtDate(overall.timestamp));
        LinearLayout gridCard = new LinearLayout(this);
        gridCard.setOrientation(LinearLayout.VERTICAL);
        gridCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        gridCard.setBackground(rounded(MANTLE, 14, SURFACE0));
        gridCard.setContentDescription(mode + " personal bests grid");
        String[] gradeShort = {"Easy", "Med", "Hard", "Expert",
                "Master"};
        LinearLayout headRow = new LinearLayout(this);
        TextView corner = new TextView(this);
        corner.setText("");
        headRow.addView(corner, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.62f));
        for (int g = 1; g <= 5; g++) {
            TextView h = new TextView(this);
            h.setText(gradeShort[g - 1]);
            h.setTextSize(11);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setTextColor(CRUST);
            h.setGravity(Gravity.CENTER);
            h.setSingleLine(true);
            h.setPadding(0, dp(4), 0, dp(4));
            h.setBackground(rounded(gradeColor(g), 8, 0));
            h.setContentDescription(Puzzle.gradeName(g));
            LinearLayout.LayoutParams hLp =
                    new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            hLp.setMargins(dp(2), dp(2), dp(2), dp(2));
            headRow.addView(h, hLp);
        }
        gridCard.addView(headRow);
        for (int n = 5; n <= 9; n++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView sizeLabel = new TextView(this);
            sizeLabel.setText(n + "\u00D7" + n);
            sizeLabel.setTextSize(12);
            sizeLabel.setTypeface(Typeface.DEFAULT_BOLD);
            sizeLabel.setTextColor(INK);
            sizeLabel.setGravity(Gravity.CENTER);
            sizeLabel.setSingleLine(true);
            sizeLabel.setPadding(0, dp(6), 0, dp(6));
            sizeLabel.setBackground(rounded(SURFACE0, 8, 0));
            LinearLayout.LayoutParams sLp =
                    new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            0.62f);
            sLp.setMargins(dp(2), dp(2), dp(2), dp(2));
            row.addView(sizeLabel, sLp);
            for (int g = 1; g <= 5; g++) {
                PersonalBests.Entry e = personalBests.get(n, g, zen);
                LinearLayout cellView = new LinearLayout(this);
                cellView.setOrientation(LinearLayout.VERTICAL);
                cellView.setGravity(Gravity.CENTER);
                cellView.setPadding(dp(2), dp(5), dp(2), dp(5));
                cellView.setMinimumHeight(dp(54));
                if (e == null) {
                    cellView.setBackground(rounded(SURFACE0, 8, 0));
                    TextView empty = new TextView(this);
                    empty.setText("\u2014");
                    empty.setTextSize(15);
                    empty.setTextColor(SUBTEXT);
                    empty.setGravity(Gravity.CENTER);
                    cellView.addView(empty);
                    cellView.setContentDescription(mode + ", " + n
                            + " by " + n + " "
                            + Puzzle.gradeName(g)
                            + ", no record yet");
                } else {
                    cellView.setBackground(rounded(SURFACE0, 8,
                            gradeColor(g)));
                    TextView time = new TextView(this);
                    time.setText(fmtTime(e.timeMs));
                    time.setTextSize(15);
                    time.setTypeface(Typeface.DEFAULT_BOLD);
                    time.setTextColor(INK);
                    time.setGravity(Gravity.CENTER);
                    time.setSingleLine(true);
                    time.setIncludeFontPadding(false);
                    cellView.addView(time);
                    TextView date = new TextView(this);
                    date.setText(fmtShortDate(e.timestamp));
                    date.setTextSize(10);
                    date.setTextColor(SUBTEXT);
                    date.setGravity(Gravity.CENTER);
                    date.setSingleLine(true);
                    date.setIncludeFontPadding(false);
                    cellView.addView(date);
                    TextView badge = new TextView(this);
                    badge.setText(e.shortBadge());
                    badge.setTextSize(10);
                    badge.setTypeface(Typeface.DEFAULT_BOLD);
                    badge.setTextColor(e.clean ? 0xFFA6D189
                            : e.autofinished ? BLUE : 0xFFEF9F76);
                    // clean+autofinished reads green (clean) with
                    // the neutral autofinished label alongside.
                    badge.setGravity(Gravity.CENTER);
                    badge.setSingleLine(true);
                    badge.setIncludeFontPadding(false);
                    cellView.addView(badge);
                    cellView.setContentDescription(mode + ", " + n
                            + " by " + n + " "
                            + Puzzle.gradeName(g)
                            + " personal best "
                            + fmtTime(e.timeMs) + ", " + e.badge()
                            + ", set " + fmtDate(e.timestamp)
                            + ", hints " + e.hints
                            + ", hearts lost " + e.heartsLost
                            + (e.restarts > 0
                                    ? ", restarts " + e.restarts
                                    : ""));
                }
                LinearLayout.LayoutParams cLp =
                        new LinearLayout.LayoutParams(0,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                1f);
                cLp.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(cellView, cLp);
            }
            gridCard.addView(row);
        }
        LinearLayout.LayoutParams gridLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        gridLp.setMargins(dp(16), dp(4), dp(16), dp(4));
        col.addView(gridCard, gridLp);
    }

    /** Headline stat card: icon, big value, label, small sub. */
    private LinearLayout statCard(int icon, int tint, String value,
                                  String label, String sub) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setMinimumHeight(dp(76));
        card.setBackground(rounded(MANTLE, 14, SURFACE0));
        card.setContentDescription(label + ": " + value + ", " + sub);
        IconView iv = new IconView(this, icon, null);
        iv.scale = 0.95f;
        if (tint != 0) iv.tint = tint;
        iv.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(23);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextColor(INK);
        v.setSingleLine(true);
        v.setIncludeFontPadding(false);
        texts.addView(v);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(11);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        l.setTextColor(SUBTEXT);
        l.setSingleLine(true);
        texts.addView(l);
        TextView sb = new TextView(this);
        sb.setText(sub);
        sb.setTextSize(11);
        sb.setTextColor(SUBTEXT);
        sb.setSingleLine(true);
        texts.addView(sb);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMargins(dp(10), 0, 0, 0);
        card.addView(texts, textLp);
        return card;
    }

    private void statCardRow(LinearLayout parent, LinearLayout a,
                             LinearLayout b) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(13), dp(3), dp(13), dp(3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(a, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, lp2);
        parent.addView(row);
    }

    private TextView pillView(String text, int color) {
        TextView pill = new TextView(this);
        pill.setText(text);
        pill.setTextSize(12);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setTextColor(CRUST);
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setBackground(rounded(color, 10, 0));
        return pill;
    }

    /** Label pill + proportional bar + right-hand figure. */
    private void barRow(LinearLayout parent, String pillText,
                        int pillColor, double frac, int fillColor,
                        String right) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(4), dp(16), dp(4));
        row.setContentDescription(pillText + ": " + right);
        row.addView(pillView(pillText, pillColor),
                new LinearLayout.LayoutParams(dp(76), dp(28)));
        LinearLayout track = new LinearLayout(this);
        track.setBackground(rounded(SURFACE0, 7, 0));
        float f = (float) Math.max(0.0, Math.min(1.0, frac));
        View fill = new View(this);
        fill.setBackground(rounded(fillColor, 7, 0));
        track.addView(fill, new LinearLayout.LayoutParams(
                0, dp(14), Math.max(0.001f, f)));
        track.addView(new View(this), new LinearLayout.LayoutParams(
                0, dp(14), Math.max(0.001f, 1f - f)));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        trackLp.setMargins(dp(12), 0, dp(10), 0);
        row.addView(track, trackLp);
        TextView r = new TextView(this);
        r.setText(right);
        r.setTextSize(12);
        r.setTextColor(SUBTEXT);
        r.setGravity(Gravity.END);
        r.setSingleLine(true);
        row.addView(r, new LinearLayout.LayoutParams(
                dp(116), LinearLayout.LayoutParams.WRAP_CONTENT));
        parent.addView(row);
    }

    /**
     * Stats dashboard (v1.12 genuine redesign): headline stat
     * cards, native mastery / time-vs-par / size bars, daily
     * calendar grid and history cards with result icons — no
     * text dump, no canvas chart wall. Scrollable, Frappé,
     * empty states throughout.
     */
    private void showStats() {
        if (finishing) return; // cascade lands first
        Stats.Bucket o = stats.overall;
        java.util.List<Stats.Record> log =
                Stats.parseLog(prefs.getString("statsLog", ""));
        final LinearLayout col = sheetColumn();
        final AlertDialog[] holder = new AlertDialog[1];
        topCloseRow(col, holder);
        col.addView(brandHeader("Captain's logbook"));

        if (o.attempts == 0 && stats.totalSolved() == 0)
            infoRow(col, IconView.STATS, "No boards yet",
                    "Solve one and it lands here, Captain \u2014 "
                    + "streaks, mastery and history included.");

        // ---- headline cards ----
        statCardRow(col,
                statCard(IconView.STATS, 0,
                        String.valueOf(stats.totalSolved()), "SOLVED",
                        o.attempts + " attempts"
                        + (stats.legacySolved > 0
                                ? " \u00B7 incl. " + stats.legacySolved
                                        + " early" : "")),
                statCard(IconView.CHECK, 0xFFA6D189,
                        String.valueOf(o.clean), "CLEAN SOLVES",
                        o.solved == 0 ? "no solves yet"
                                : Math.round(o.cleanRate() * 100)
                                        + "% of solves"
                                        + (o.autofinished > 0
                                                ? " \u00B7 "
                                                        + o.autofinished
                                                        + " autofinished"
                                                : "")));
        statCardRow(col,
                statCard(IconView.FLAME, 0xFFEF9F76,
                        String.valueOf(effectiveDailyStreak()),
                        "DAILY STREAK",
                        "best " + prefs.getInt("dailyBestStreak", 0)
                        + " \u00B7 last "
                        + (prefs.getInt("lastDailyDone", 0) == 0
                                ? "\u2014" : String.valueOf(
                                        prefs.getInt("lastDailyDone", 0)))),
                statCard(IconView.FLAME, 0,
                        String.valueOf(stats.currentStreak),
                        "ENDLESS STREAK",
                        "best " + stats.bestStreak));
        statCardRow(col,
                statCard(IconView.TARGET, TEAL,
                        o.attempts == 0 ? "\u2014"
                                : Math.round(o.solveRate() * 100) + "%",
                        "SOLVE RATE",
                        o.solved + " solved \u00B7 " + o.abandoned
                        + " abandoned \u00B7 " + o.restarted
                        + " restarted"),
                statCard(IconView.HEART, 0xFFE78284,
                        String.valueOf(o.heartsLost), "HEARTS LOST",
                        o.hints + " hints \u00B7 " + o.drafts
                        + " drafts"));

        String rec = stats.recommendation();
        if (rec != null)
            infoRow(col, IconView.HINT, "Mate's advice", rec);

        addRecordsSection(col);

        // ---- mastery by grade: bar = clean rate ----
        col.addView(sectionLabel("MASTERY BY GRADE"));
        helperText(col, "Bar = clean solves (no hearts lost, "
                + "no hints, no Finish it).");
        for (int g = 1; g <= 5; g++) {
            Stats.Bucket b = stats.byGrade[g];
            barRow(col, Puzzle.gradeName(g), gradeColor(g),
                    b.cleanRate(), gradeColor(g),
                    b.solved == 0 ? "no solves yet"
                            : b.solved + " solved \u00B7 "
                                    + Math.round(b.cleanRate() * 100)
                                    + "% clean");
        }

        // ---- time vs par: half-full bar = exactly par ----
        col.addView(sectionLabel("TIME VS PAR"));
        helperText(col, "Half-full bar = par. Shorter is faster.");
        for (int g = 1; g <= 5; g++) {
            Stats.Bucket b = stats.byGrade[g];
            double ratio = b.avgTimeVsPar();
            barRow(col, Puzzle.gradeName(g), gradeColor(g),
                    Math.min(ratio, 2.0) / 2.0,
                    ratio <= 1.0 ? 0xFFA6D189 : 0xFFEF9F76,
                    b.timeParCount == 0 ? "no timed solves"
                            : String.format(java.util.Locale.US,
                                    "%.2f\u00D7 par \u00B7 %s avg",
                                    ratio, fmtTime(b.avgSolveMs())));
        }

        // ---- by board size: bar = solve rate ----
        col.addView(sectionLabel("BY BOARD SIZE"));
        for (int n = 5; n <= 9; n++) {
            Stats.Bucket b = stats.bySize[n - 5];
            barRow(col, n + "\u00D7" + n, BLUE, b.solveRate(), BLUE,
                    b.attempts == 0 ? "not played yet"
                            : b.solved + " solved \u00B7 "
                                    + Math.round(b.solveRate() * 100)
                                    + "%");
        }

        // ---- daily calendar: last 28 days ----
        col.addView(sectionLabel("DAILY CALENDAR"));
        helperText(col, "Last 28 days \u00B7 green = daily solved.");
        java.util.Set<Integer> solvedDays = new java.util.HashSet<>();
        for (Stats.Record r : log)
            if ("daily".equals(r.mode)
                    && r.result == Stats.RESULT_SOLVED)
                solvedDays.add(r.level);
        LinearLayout calCard = new LinearLayout(this);
        calCard.setOrientation(LinearLayout.VERTICAL);
        calCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        calCard.setBackground(rounded(MANTLE, 14, SURFACE0));
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, -27);
        String[] weekday = {"S", "M", "T", "W", "T", "F", "S"};
        LinearLayout headRow = new LinearLayout(this);
        for (int i = 0; i < 7; i++) {
            java.util.Calendar d = (java.util.Calendar) cal.clone();
            d.add(java.util.Calendar.DAY_OF_YEAR, i);
            TextView h = new TextView(this);
            h.setText(weekday[d.get(java.util.Calendar.DAY_OF_WEEK) - 1]);
            h.setTextSize(11);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setTextColor(SUBTEXT);
            h.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            hLp.setMargins(dp(3), 0, dp(3), dp(4));
            headRow.addView(h, hLp);
        }
        calCard.addView(headRow);
        int today = todayInt();
        for (int week = 0; week < 4; week++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 7; i++) {
                int date = dateInt(cal);
                boolean solved = solvedDays.contains(date);
                boolean isToday = date == today;
                TextView cell = new TextView(this);
                cell.setText(String.valueOf(
                        cal.get(java.util.Calendar.DAY_OF_MONTH)));
                cell.setTextSize(13);
                cell.setGravity(Gravity.CENTER);
                cell.setSingleLine(true);
                if (solved) {
                    cell.setTypeface(Typeface.DEFAULT_BOLD);
                    cell.setTextColor(CRUST);
                    cell.setBackground(rounded(0xFFA6D189, 9, 0));
                } else if (isToday) {
                    cell.setTypeface(Typeface.DEFAULT_BOLD);
                    cell.setTextColor(INK);
                    cell.setBackground(rounded(SURFACE0, 9, BLUE));
                } else {
                    cell.setTextColor(SUBTEXT);
                    cell.setBackground(rounded(SURFACE0, 9, 0));
                }
                cell.setContentDescription(date + (solved
                        ? ", daily solved" : isToday
                                ? ", today, not solved yet"
                                : ", daily not solved"));
                LinearLayout.LayoutParams cLp =
                        new LinearLayout.LayoutParams(0, dp(40), 1f);
                cLp.setMargins(dp(3), dp(3), dp(3), dp(3));
                row.addView(cell, cLp);
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
            }
            calCard.addView(row);
        }
        LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        calLp.setMargins(dp(16), dp(4), dp(16), dp(4));
        col.addView(calCard, calLp);

        // ---- milestones ----
        col.addView(sectionLabel("MILESTONES"));
        infoRow(col, IconView.CHECK, "First clean solve",
                stats.firstCleanSolve == 0
                        ? "Not yet \u2014 no hearts, no hints."
                        : fmtDate(stats.firstCleanSolve));
        infoRow(col, IconView.STATS, "First Master clear",
                stats.firstMasterClear == 0
                        ? "Not yet \u2014 Master awaits, Captain."
                        : fmtDate(stats.firstMasterClear));
        infoRow(col, IconView.FLAME, "First clean Master",
                stats.firstCleanMaster == 0
                        ? "Not yet \u2014 the big one."
                        : fmtDate(stats.firstCleanMaster));

        // ---- recent boards ----
        col.addView(sectionLabel("RECENT BOARDS"));
        if (log.isEmpty())
            infoRow(col, IconView.STATS, "No boards recorded yet",
                    "Go solve one, Captain.");
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm", java.util.Locale.US);
        for (int i = log.size() - 1, shown = 0;
                i >= 0 && shown < 30; i--, shown++) {
            Stats.Record r = log.get(i);
            int icon = r.result == Stats.RESULT_SOLVED ? IconView.CHECK
                    : r.result == Stats.RESULT_RESTARTED
                            ? IconView.RESTART : IconView.FLAG;
            int tint = r.result == Stats.RESULT_SOLVED ? 0xFFA6D189
                    : r.result == Stats.RESULT_RESTARTED ? BLUE
                            : 0xFFEF9F76;
            String title = Stats.resultLabel(r)
                    + (r.clean ? " \u2728" : "")
                    + " \u00B7 " + ("daily".equals(r.mode)
                            ? "Daily " + r.level : "Endless")
                    + " \u00B7 " + Puzzle.gradeName(r.grade)
                    + " " + r.size + "\u00D7" + r.size
                    + (r.zen ? " \u00B7 Zen" : "");
            String detail = df.format(new java.util.Date(r.timestamp))
                    + " \u00B7 " + fmtTime(r.timeMs)
                    + " (par " + fmtTime(r.parMs) + ")"
                    + " \u00B7 hearts -" + r.heartsLost
                    + " \u00B7 hints " + r.hintsSpent
                    + " \u00B7 drafts " + r.draftsUsed;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setMinimumHeight(dp(56));
            row.setBackground(rounded(MANTLE, 14, SURFACE0));
            row.setContentDescription(title + ". " + detail);
            IconView iv = new IconView(this, icon, null);
            iv.scale = 0.92f;
            iv.tint = tint;
            iv.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(iv, new LinearLayout.LayoutParams(
                    dp(30), dp(30)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(title);
            t.setTextSize(15);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextColor(INK);
            t.setSingleLine(true);
            texts.addView(t);
            TextView d = new TextView(this);
            d.setText(detail);
            d.setTextSize(12);
            d.setTextColor(SUBTEXT);
            d.setSingleLine(true);
            texts.addView(d);
            LinearLayout.LayoutParams textLp =
                    new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textLp.setMargins(dp(12), 0, 0, 0);
            row.addView(texts, textLp);
            LinearLayout.LayoutParams rowLp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(dp(16), dp(4), dp(16), dp(4));
            col.addView(row, rowLp);
        }
        closeFooter(col, holder);
        holder[0] = showPausedDialog(new AlertDialog.Builder(this)
                .setView(sheetScroll(col)));
    }

    /**
     * Wordle-style shareable result (Android's offline answer to the
     * web leaderboard — share sheet/clipboard only, no network).
     * Fields match the in-app leaderboard: date, grade, time, hearts,
     * hints (ladders used), clean/autofinished. E.g.:
     * ⚓ Matedoku Daily Dec 11 · Expert · 4:32 · ❤️❤️🖤 · Hints 0 · Clean ✨
     */
    private String shareText(boolean clean) {
        StringBuilder heartsStr = new StringBuilder();
        if (zen) heartsStr.append("🧘");
        else for (int i = 0; i < 3; i++)
            heartsStr.append(i < 3 - attempt.heartsLost ? "❤️" : "🖤");
        String head;
        if (dailyMode) {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.set(dailyDateInt / 10000, dailyDateInt / 100 % 100 - 1,
                    dailyDateInt % 100);
            head = "⚓ Matedoku Daily " + new java.text.SimpleDateFormat(
                    "MMM d", java.util.Locale.US).format(cal.getTime());
        } else {
            head = "⚓ Matedoku Endless · "
                    + puzzle.n + "×" + puzzle.n;
        }
        String record = "";
        PersonalBests.Outcome o = recordOutcome;
        if (o != null && o.isRecord()
                && o.size == puzzle.n && o.grade == puzzle.grade()
                && o.timeMs / 1000 == timer.elapsedMs / 1000) {
            String cell = o.size + "\u00D7" + o.size + " "
                    + Puzzle.gradeName(o.grade) + " \u00B7 "
                    + PersonalBests.modeName(o.zen);
            record = o.kind == PersonalBests.OUTCOME_FIRST
                    ? " \u00B7 \uD83C\uDFC6 First recorded " + cell
                            + " personal best (" + o.badge() + ")"
                    : " \u00B7 \uD83C\uDFC6 New personal best "
                            + cell + " (was "
                            + fmtTime(o.previousTimeMs) + ", "
                            + o.badge() + ")";
        }
        return head + " · " + Puzzle.gradeName(puzzle.grade())
                + " · " + fmtTime(timer.elapsedMs)
                + " · " + heartsStr
                + " · Hints " + attempt.hints
                + (clean && attempt.autofinished
                        ? " · Clean ✨ · Autofinished"
                        : attempt.autofinished ? " · Autofinished"
                        : clean ? " · Clean ✨" : "")
                + record;
    }

    private void shareResult(String text) {
        ClipboardManager clipboard = (ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null)
            clipboard.setPrimaryClip(ClipData.newPlainText("Matedoku result", text));
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, "Share your Matedoku result"));
        } catch (Exception e) {
            Toast.makeText(this, "Copied: " + text, Toast.LENGTH_LONG).show();
        }
    }

    private void lose() {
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

    /** Logo: centred 3x3 colour blocks, Mate on the centre block.
     *  Matches the launcher icon (tools/IconGen.java); the old 5x5
     *  mark cropped badly under Pixel adaptive-icon masks. */
    static final int[][] LOGO_REGIONS = {
            {0, 0, 5},
            {3, 7, 5},
            {3, 2, 2},
    };

    private Bitmap loadMatePiece() {
        try {
            int id = getResources().getIdentifier(
                    "mate_piece", "drawable", getPackageName());
            if (id != 0)
                return BitmapFactory.decodeResource(getResources(), id);
        } catch (Exception ignored) { }
        return null;
    }

    /** Block-grid logo mark: 3x3 coloured blocks, Mate centre. */
    class LogoView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Bitmap mate = loadMatePiece();
        LogoView(android.content.Context ctx) { super(ctx); }
        @Override protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - size) / 2f, oy = (getHeight() - size) / 2f;
            drawLogo(canvas, paint, mate, ox, oy, size);
        }
    }

    static void drawLogo(Canvas canvas, Paint paint, Bitmap mate,
                         float ox, float oy, float size) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CRUST);
        RectF bounds = new RectF(ox, oy, ox + size, oy + size);
        canvas.drawRoundRect(bounds, size * 0.16f, size * 0.16f, paint);
        // 3x3 grid centred with generous padding, as on the launcher
        float grid = size * 0.72f;
        float gx = ox + (size - grid) / 2f, gy = oy + (size - grid) / 2f;
        float cell = grid / 3f;
        float gap = Math.max(1f, grid * 0.018f);
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(REGION_COLORS[LOGO_REGIONS[r][c]]);
                float x = gx + c * cell + gap, y = gy + r * cell + gap;
                canvas.drawRoundRect(new RectF(x, y, x + cell - 2 * gap,
                        y + cell - 2 * gap), cell * 0.16f, cell * 0.16f,
                        paint);
            }
        // subtle X marks, like a game in progress
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.5f, grid * 0.016f));
        paint.setColor(0xB3232634);
        int[][] xs = {{0, 2}, {2, 0}};
        for (int[] rc : xs) {
            float cx = gx + (rc[1] + 0.5f) * cell;
            float cy = gy + (rc[0] + 0.5f) * cell;
            float m = cell * 0.17f;
            canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
            canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
        }
        // Mate on the centre block, large enough to read small
        if (mate != null) {
            float inset = cell * 0.07f;
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                    | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(mate, null, new RectF(
                    gx + cell + inset, gy + cell + inset,
                    gx + 2 * cell - inset, gy + 2 * cell - inset), bp);
        }
    }


    /**
     * Help mini-board diagram (v1.12): a real contiguous-region
     * 5x5 with one Mate placed, so the faint auto-X marks show
     * exactly what a Mate eliminates — its row, column, colour
     * region and touching squares. One bold manual X and one
     * translucent draft ghost complete the legend in situ.
     */
    class HelpDiagramView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Bitmap mate = loadMatePiece();
        private final int[][] region = {
                {0, 1, 2, 3, 4},
                {1, 1, 2, 3, 4},
                {1, 2, 0, 3, 4},
                {1, 2, 3, 3, 4},
                {1, 2, 3, 4, 4},
        };
        HelpDiagramView(android.content.Context ctx) { super(ctx); }
        @Override protected void onDraw(Canvas canvas) {
            int n = 5, mateR = 2, mateC = 2;
            float size = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - size) / 2f;
            float oy = (getHeight() - size) / 2f;
            float cell = size / n;
            float gap = Math.max(1.5f, cell * 0.045f);
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(REGION_COLORS[region[r][c]]);
                    float x = ox + c * cell + gap;
                    float y = oy + r * cell + gap;
                    canvas.drawRoundRect(new RectF(x, y,
                            x + cell - 2 * gap, y + cell - 2 * gap),
                            cell * 0.18f, cell * 0.18f, paint);
                }
            // faint auto-X: row + column + region + touching squares
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    if (r == mateR && c == mateC) continue;
                    boolean auto = r == mateR || c == mateC
                            || region[r][c] == region[mateR][mateC]
                            || (Math.abs(r - mateR) <= 1
                                    && Math.abs(c - mateC) <= 1);
                    if (!auto) continue;
                    float cx = ox + (c + 0.5f) * cell;
                    float cy = oy + (r + 0.5f) * cell;
                    float m = cell * 0.16f;
                    paint.setStrokeWidth(Math.max(1.5f, cell * 0.045f));
                    paint.setColor(0x80232634);
                    canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                }
            // bold manual X (bottom-left, not auto-eliminated)
            {
                float cx = ox + 0.5f * cell, cy = oy + 4.5f * cell;
                float m = cell * 0.20f;
                paint.setStrokeWidth(Math.max(2f, cell * 0.07f));
                paint.setColor(0xE6232634);
                canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
            }
            // draft ghost (bottom-right): translucent Mate
            if (mate != null) {
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG
                        | Paint.FILTER_BITMAP_FLAG);
                bp.setAlpha(110);
                float inset = cell * 0.10f;
                canvas.drawBitmap(mate, null, new RectF(
                        ox + 4 * cell + inset, oy + 4 * cell + inset,
                        ox + 5 * cell - inset, oy + 5 * cell - inset), bp);
                bp.setAlpha(255);
                canvas.drawBitmap(mate, null, new RectF(
                        ox + mateC * cell + inset,
                        oy + mateR * cell + inset,
                        ox + (mateC + 1) * cell - inset,
                        oy + (mateR + 1) * cell - inset), bp);
            }
        }
    }

    /** Three hearts, nothing else. Zen shows an infinity mark. */
    class HeartsView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int hearts = 3;
        boolean zen;
        float scale = 1f;
        private float sdp(float v) { return dp(v * scale); }
        HeartsView(android.content.Context ctx) { super(ctx); }
        @Override protected void onDraw(Canvas canvas) {
            float cy = getHeight() / 2f;
            if (zen) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(SUBTEXT);
                paint.setTextSize(sdp(18));
                paint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText("∞", getWidth(), cy + sdp(6), paint);
                return;
            }
            int filled = UiSpec.filledHearts(hearts);
            // Right-aligned: last heart flush with board right edge.
            float slot = sdp(22);
            float x0 = getWidth() - slot * 3;
            for (int i = 0; i < 3; i++) {
                float cx = x0 + slot * (i + 0.5f);
                Path heart = heartPath(cx, cy, sdp(8));
                if (i < filled) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFE78284); // Frappé red
                    canvas.drawPath(heart, paint);
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(sdp(1.6f));
                    paint.setColor(SURFACE0);
                    canvas.drawPath(heart, paint);
                }
            }
        }
        private Path heartPath(float cx, float cy, float r) {
            Path p = new Path();
            p.moveTo(cx, cy + r * 0.95f);
            p.cubicTo(cx - r * 1.5f, cy - r * 0.1f, cx - r * 0.85f,
                    cy - r * 1.15f, cx, cy - r * 0.35f);
            p.cubicTo(cx + r * 0.85f, cy - r * 1.15f, cx + r * 1.5f,
                    cy - r * 0.1f, cx, cy + r * 0.95f);
            p.close();
            return p;
        }
    }

    /** Placed-Mate progress bubbles: filled = placed, hollow = to go. */
    class BubblesView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int total = 7, filled = 0;
        float scale = 1f;
        private float sdp(float v) { return dp(v * scale); }
        BubblesView(android.content.Context ctx) { super(ctx); }
        @Override protected void onDraw(Canvas canvas) {
            if (total <= 0) return;
            // Left-aligned: first bubble flush with board left edge.
            float slot = Math.min((float) getWidth() / total, sdp(15));
            float r = Math.min(sdp(4.5f), slot * 0.36f);
            float cy = getHeight() / 2f;
            int done = UiSpec.filledBubbles(filled, total);
            for (int i = 0; i < total; i++) {
                float cx = r + 1 + slot * i;
                if (i < done) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFCA9EE6); // mauve
                    canvas.drawCircle(cx, cy, r, paint);
                } else {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(sdp(1.4f));
                    paint.setColor(SURFACE0);
                    canvas.drawCircle(cx, cy, r, paint);
                }
            }
        }
    }

    /**
     * Drawn icon button, one consistent Lucide-style outline set
     * (24-unit grid, same stroke weight and ink colour family;
     * only game-pill blocks, hint badge and hearts carry colour).
     * Trophy is ink, never gold. Bulb has round glass, filament
     * and screw base so it reads at small size.
     */
    class IconView extends View {
        static final int GAME = 0, HELP = 1, STATS = 2, SETTINGS = 3,
                UNDO = 4, HINT = 5, DRAFT = 6, CLEAR = 7, FLAME = 8,
                PLUS = 9, RESTART = 10, PAUSE = 11, PLAY = 12,
                SHARE = 13, LOCK = 14, CLOSE = 15, TRASH = 16,
                TAP = 17, DRAG = 18, HEART = 19, CLOCK = 20,
                CHECK = 21, FLAG = 22, TARGET = 23;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private final String label;
        float scale = 1f;
        private float sdp(float v) { return dp(v * scale); }
        boolean active;    // draft on: highlighted pill behind icon
        boolean dimmed;    // undo with empty stack
        int tint;          // 0 = default ink (status/history icons)
        String badge;      // hint: credits left; draft: "count/limit"
        int badgeColor = 0xFFE78284; // hint red; draft mauve/red-at-cap
        String modeText;   // game pill: Daily / Endless
        IconView(android.content.Context ctx, int type, String label) {
            super(ctx);
            this.type = type;
            this.label = label;
        }
        // Lucide 24-grid -> view coords around (cx, cy).
        private float gx(float cx, float v) { return cx + (v - 12) * sdp(1.18f); }
        private float gy(float cy, float v) { return cy + (v - 12) * sdp(1.18f); }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f;
            float cy = label == null ? h / 2f : h * 0.40f;
            int ink = tint != 0 ? tint : active ? 0xFFF4B8E4 : INK;
            if (dimmed) ink = SURFACE0;
            if (active) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF6E5A8E); // mauve-tinted, Draft-on
                canvas.drawRoundRect(new RectF(cx - sdp(26), cy - sdp(17),
                        cx + sdp(26), cy + sdp(17)), sdp(12), sdp(12), paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(sdp(1.9f));
            paint.setColor(ink);
            switch (type) {
                case GAME: { // pill: blocks + mode text + chevron
                    canvas.drawRoundRect(new RectF(cx - sdp(46), cy - sdp(15),
                            cx + sdp(46), cy + sdp(15)), sdp(11), sdp(11), paint);
                    float cell = sdp(9);
                    float x0 = cx - sdp(40), y0 = cy - cell;
                    int[] cols = {0, 5, 3, 7};
                    paint.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 4; i++) {
                        paint.setColor(dimmed ? SURFACE0
                                : REGION_COLORS[cols[i]]);
                        float x = x0 + (i % 2) * cell;
                        float y = y0 + (i / 2) * cell;
                        canvas.drawRoundRect(new RectF(x + sdp(0.8f),
                                y + sdp(0.8f), x + cell - sdp(0.8f),
                                y + cell - sdp(0.8f)), sdp(2), sdp(2), paint);
                    }
                    paint.setColor(ink);
                    paint.setTextSize(sdp(13));
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setTextAlign(Paint.Align.LEFT);
                    canvas.drawText(modeText != null ? modeText : "Daily",
                            cx - sdp(16), cy + sdp(4.5f), paint);
                    paint.setTypeface(Typeface.DEFAULT);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(sdp(2.2f));
                    Path chev = new Path();
                    chev.moveTo(cx + sdp(34), cy - sdp(5));
                    chev.lineTo(cx + sdp(39), cy);
                    chev.lineTo(cx + sdp(34), cy + sdp(5));
                    canvas.drawPath(chev, paint);
                    break;
                }
                case HELP: { // circle-help
                    canvas.drawCircle(cx, cy, sdp(13.5f), paint);
                    Path q = new Path();
                    q.moveTo(gx(cx, 9.1f), gy(cy, 9));
                    q.arcTo(new RectF(gx(cx, 9), gy(cy, 5.8f),
                            gx(cx, 15), gy(cy, 11.8f)), 180, 190, false);
                    q.cubicTo(gx(cx, 14), gy(cy, 12.6f), gx(cx, 12),
                            gy(cy, 13), gx(cx, 12), gy(cy, 15));
                    canvas.drawPath(q, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(gx(cx, 12), gy(cy, 17.2f),
                            sdp(1.5f), paint);
                    break;
                }
                case STATS: { // trophy, outline, ink (never gold)
                    Path cup = new Path();
                    cup.moveTo(gx(cx, 6), gy(cy, 3));
                    cup.lineTo(gx(cx, 18), gy(cy, 3));
                    cup.lineTo(gx(cx, 18), gy(cy, 9));
                    cup.arcTo(new RectF(gx(cx, 6), gy(cy, 3),
                            gx(cx, 18), gy(cy, 15)), 0, 180, false);
                    cup.close();
                    canvas.drawPath(cup, paint);
                    // handles
                    Path lh = new Path();
                    lh.moveTo(gx(cx, 6), gy(cy, 5));
                    lh.lineTo(gx(cx, 4.5f), gy(cy, 5));
                    lh.arcTo(new RectF(gx(cx, 2), gy(cy, 5),
                            gx(cx, 7), gy(cy, 10)), -90, -180, false);
                    lh.lineTo(gx(cx, 6.4f), gy(cy, 10));
                    canvas.drawPath(lh, paint);
                    Path rh = new Path();
                    rh.moveTo(gx(cx, 18), gy(cy, 5));
                    rh.lineTo(gx(cx, 19.5f), gy(cy, 5));
                    rh.arcTo(new RectF(gx(cx, 17), gy(cy, 5),
                            gx(cx, 22), gy(cy, 10)), -90, 180, false);
                    rh.lineTo(gx(cx, 17.6f), gy(cy, 10));
                    canvas.drawPath(rh, paint);
                    // stem flaring to base + base line
                    Path stem = new Path();
                    stem.moveTo(gx(cx, 10.2f), gy(cy, 14.4f));
                    stem.lineTo(gx(cx, 10.2f), gy(cy, 17));
                    stem.cubicTo(gx(cx, 10.2f), gy(cy, 18.4f),
                            gx(cx, 8.2f), gy(cy, 19.4f),
                            gx(cx, 8), gy(cy, 21));
                    stem.moveTo(gx(cx, 13.8f), gy(cy, 14.4f));
                    stem.lineTo(gx(cx, 13.8f), gy(cy, 17));
                    stem.cubicTo(gx(cx, 13.8f), gy(cy, 18.4f),
                            gx(cx, 15.8f), gy(cy, 19.4f),
                            gx(cx, 16), gy(cy, 21));
                    canvas.drawPath(stem, paint);
                    canvas.drawLine(gx(cx, 5), gy(cy, 21),
                            gx(cx, 19), gy(cy, 21), paint);
                    break;
                }
                case SETTINGS: { // cog outline + centre circle
                    Path gear = new Path();
                    int teeth = 8;
                    float rOut = sdp(13.5f), rIn = sdp(10.2f);
                    for (int i = 0; i < teeth; i++) {
                        double a = i * 2 * Math.PI / teeth - Math.PI / 2;
                        double step = 2 * Math.PI / teeth;
                        double[] angs = {a, a + step * 0.22,
                                a + step * 0.48, a + step * 0.70};
                        float[] rads = {rIn, rOut, rOut, rIn};
                        for (int k = 0; k < 4; k++) {
                            float x = cx + (float) Math.cos(angs[k]) * rads[k];
                            float y = cy + (float) Math.sin(angs[k]) * rads[k];
                            if (i == 0 && k == 0) gear.moveTo(x, y);
                            else gear.lineTo(x, y);
                        }
                    }
                    gear.close();
                    canvas.drawPath(gear, paint);
                    canvas.drawCircle(cx, cy, sdp(4.6f), paint);
                    break;
                }
                case UNDO: { // undo-2 bent arrow
                    Path head = new Path();
                    head.moveTo(gx(cx, 9), gy(cy, 14));
                    head.lineTo(gx(cx, 4), gy(cy, 9));
                    head.lineTo(gx(cx, 9), gy(cy, 4));
                    canvas.drawPath(head, paint);
                    Path shaft = new Path();
                    shaft.moveTo(gx(cx, 4), gy(cy, 9));
                    shaft.lineTo(gx(cx, 14.5f), gy(cy, 9));
                    shaft.arcTo(new RectF(gx(cx, 9), gy(cy, 9),
                            gx(cx, 20), gy(cy, 20)), -90, 180, false);
                    shaft.lineTo(gx(cx, 14.5f), gy(cy, 20));
                    canvas.drawPath(shaft, paint);
                    break;
                }
                case HINT: { // light bulb: glass, filament, base
                    Path glass = new Path();
                    glass.moveTo(gx(cx, 9), gy(cy, 17.5f));
                    glass.cubicTo(gx(cx, 9.2f), gy(cy, 16),
                            gx(cx, 8), gy(cy, 15.2f),
                            gx(cx, 7.4f), gy(cy, 14));
                    glass.cubicTo(gx(cx, 6.4f), gy(cy, 12.6f),
                            gx(cx, 6), gy(cy, 10.6f),
                            gx(cx, 6), gy(cy, 9));
                    glass.arcTo(new RectF(gx(cx, 6), gy(cy, 3),
                            gx(cx, 18), gy(cy, 15)), 180, 180, false);
                    glass.cubicTo(gx(cx, 18), gy(cy, 10.6f),
                            gx(cx, 17.6f), gy(cy, 12.6f),
                            gx(cx, 16.6f), gy(cy, 14));
                    glass.cubicTo(gx(cx, 16), gy(cy, 15.2f),
                            gx(cx, 14.8f), gy(cy, 16),
                            gx(cx, 15), gy(cy, 17.5f));
                    canvas.drawPath(glass, paint);
                    // filament: posts + W, visible inside glass
                    paint.setStrokeWidth(sdp(1.6f));
                    Path fil = new Path();
                    fil.moveTo(gx(cx, 10), gy(cy, 17.5f));
                    fil.lineTo(gx(cx, 10), gy(cy, 13));
                    fil.lineTo(gx(cx, 11), gy(cy, 11));
                    fil.lineTo(gx(cx, 12), gy(cy, 13));
                    fil.lineTo(gx(cx, 13), gy(cy, 11));
                    fil.lineTo(gx(cx, 14), gy(cy, 13));
                    fil.lineTo(gx(cx, 14), gy(cy, 17.5f));
                    canvas.drawPath(fil, paint);
                    // screw base: two ridges + contact
                    paint.setStrokeWidth(sdp(1.9f));
                    canvas.drawLine(gx(cx, 9.5f), gy(cy, 19.5f),
                            gx(cx, 14.5f), gy(cy, 19.5f), paint);
                    canvas.drawLine(gx(cx, 10.2f), gy(cy, 21.8f),
                            gx(cx, 13.8f), gy(cy, 21.8f), paint);
                    break;
                }
                case DRAFT: { // pencil
                    Path pencil = new Path();
                    pencil.moveTo(gx(cx, 16.5f), gy(cy, 3.5f));
                    pencil.lineTo(gx(cx, 20.5f), gy(cy, 7.5f));
                    pencil.lineTo(gx(cx, 8), gy(cy, 20));
                    pencil.lineTo(gx(cx, 3.5f), gy(cy, 21));
                    pencil.lineTo(gx(cx, 4.5f), gy(cy, 16.5f));
                    pencil.close();
                    canvas.drawPath(pencil, paint);
                    canvas.drawLine(gx(cx, 14.5f), gy(cy, 5.5f),
                            gx(cx, 18.5f), gy(cy, 9.5f), paint);
                    canvas.drawLine(gx(cx, 4.5f), gy(cy, 16.5f),
                            gx(cx, 8), gy(cy, 20), paint);
                    break;
                }
                case FLAME: { // Lucide flame outline, ink like other icons
                    Path flame = new Path();
                    flame.moveTo(gx(cx, 8.5f), gy(cy, 14.5f));
                    flame.arcTo(new RectF(gx(cx, 6), gy(cy, 9.5f),
                            gx(cx, 11), gy(cy, 14.5f)), 90, -90, false);
                    flame.cubicTo(gx(cx, 11), gy(cy, 10.62f),
                            gx(cx, 10.5f), gy(cy, 10),
                            gx(cx, 10), gy(cy, 9));
                    flame.cubicTo(gx(cx, 8.93f), gy(cy, 6.86f),
                            gx(cx, 9.78f), gy(cy, 4.95f),
                            gx(cx, 12), gy(cy, 3));
                    flame.cubicTo(gx(cx, 12.5f), gy(cy, 5.5f),
                            gx(cx, 14), gy(cy, 7.9f),
                            gx(cx, 16), gy(cy, 9.5f));
                    flame.cubicTo(gx(cx, 18), gy(cy, 11.1f),
                            gx(cx, 19), gy(cy, 13),
                            gx(cx, 19), gy(cy, 15));
                    flame.arcTo(new RectF(gx(cx, 5), gy(cy, 8),
                            gx(cx, 19), gy(cy, 22)), 0, 180, false);
                    flame.cubicTo(gx(cx, 5), gy(cy, 13.85f),
                            gx(cx, 5.43f), gy(cy, 12.71f),
                            gx(cx, 6), gy(cy, 12));
                    flame.arcTo(new RectF(gx(cx, 3.5f), gy(cy, 12),
                            gx(cx, 8.5f), gy(cy, 17)), -90, 90, false);
                    flame.close();
                    canvas.drawPath(flame, paint);
                    break;
                }
                case PLUS: { // plus in a circle: new puzzle
                    canvas.drawCircle(cx, cy, sdp(12), paint);
                    canvas.drawLine(cx - sdp(6), cy, cx + sdp(6), cy, paint);
                    canvas.drawLine(cx, cy - sdp(6), cx, cy + sdp(6), paint);
                    break;
                }
                case RESTART: { // rotate-ccw
                    Path arc = new Path();
                    arc.arcTo(new RectF(gx(cx, 4), gy(cy, 4),
                            gx(cx, 20), gy(cy, 20)), -60, -300, false);
                    canvas.drawPath(arc, paint);
                    Path head = new Path();
                    head.moveTo(gx(cx, 3), gy(cy, 4));
                    head.lineTo(gx(cx, 3), gy(cy, 9));
                    head.lineTo(gx(cx, 8), gy(cy, 9));
                    canvas.drawPath(head, paint);
                    break;
                }
                case PAUSE: { // two bars
                    paint.setStrokeWidth(sdp(3.4f));
                    canvas.drawLine(gx(cx, 9), gy(cy, 5),
                            gx(cx, 9), gy(cy, 19), paint);
                    canvas.drawLine(gx(cx, 15), gy(cy, 5),
                            gx(cx, 15), gy(cy, 19), paint);
                    break;
                }
                case PLAY: { // triangle
                    Path tri = new Path();
                    tri.moveTo(gx(cx, 7), gy(cy, 4));
                    tri.lineTo(gx(cx, 19), gy(cy, 12));
                    tri.lineTo(gx(cx, 7), gy(cy, 20));
                    tri.close();
                    canvas.drawPath(tri, paint);
                    break;
                }
                case SHARE: { // share-2: nodes + links
                    canvas.drawLine(gx(cx, 8.6f), gy(cy, 10.8f),
                            gx(cx, 15.4f), gy(cy, 6.2f), paint);
                    canvas.drawLine(gx(cx, 8.6f), gy(cy, 13.2f),
                            gx(cx, 15.4f), gy(cy, 17.8f), paint);
                    canvas.drawCircle(gx(cx, 6), gy(cy, 12), sdp(3.4f), paint);
                    canvas.drawCircle(gx(cx, 18), gy(cy, 5), sdp(3.4f), paint);
                    canvas.drawCircle(gx(cx, 18), gy(cy, 19), sdp(3.4f), paint);
                    break;
                }
                case LOCK: { // padlock
                    canvas.drawRoundRect(new RectF(gx(cx, 5), gy(cy, 11),
                            gx(cx, 19), gy(cy, 21)), sdp(2.5f), sdp(2.5f),
                            paint);
                    Path shackle = new Path();
                    shackle.arcTo(new RectF(gx(cx, 8), gy(cy, 3),
                            gx(cx, 16), gy(cy, 13)), 180, 180, false);
                    canvas.drawPath(shackle, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, gy(cy, 16), sdp(1.8f), paint);
                    break;
                }
                case CLOSE: { // x
                    float m = sdp(7);
                    canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                    break;
                }
                case TRASH: { // trash-2
                    canvas.drawLine(gx(cx, 4), gy(cy, 6),
                            gx(cx, 20), gy(cy, 6), paint);
                    Path can = new Path();
                    can.moveTo(gx(cx, 6), gy(cy, 6));
                    can.lineTo(gx(cx, 7), gy(cy, 20));
                    can.lineTo(gx(cx, 17), gy(cy, 20));
                    can.lineTo(gx(cx, 18), gy(cy, 6));
                    canvas.drawPath(can, paint);
                    canvas.drawLine(gx(cx, 9.5f), gy(cy, 6),
                            gx(cx, 9.5f), gy(cy, 3.5f), paint);
                    canvas.drawLine(gx(cx, 9.5f), gy(cy, 3.5f),
                            gx(cx, 14.5f), gy(cy, 3.5f), paint);
                    canvas.drawLine(gx(cx, 14.5f), gy(cy, 3.5f),
                            gx(cx, 14.5f), gy(cy, 6), paint);
                    canvas.drawLine(gx(cx, 10), gy(cy, 10),
                            gx(cx, 10), gy(cy, 16), paint);
                    canvas.drawLine(gx(cx, 14), gy(cy, 10),
                            gx(cx, 14), gy(cy, 16), paint);
                    break;
                }
                case TAP: { // tap target: rings + dot
                    canvas.drawCircle(cx, cy, sdp(11), paint);
                    canvas.drawCircle(cx, cy, sdp(6), paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, sdp(2.2f), paint);
                    break;
                }
                case DRAG: { // move arrows
                    canvas.drawLine(gx(cx, 12), gy(cy, 3),
                            gx(cx, 12), gy(cy, 21), paint);
                    canvas.drawLine(gx(cx, 3), gy(cy, 12),
                            gx(cx, 21), gy(cy, 12), paint);
                    Path heads = new Path();
                    heads.moveTo(gx(cx, 8), gy(cy, 6.5f));
                    heads.lineTo(gx(cx, 12), gy(cy, 3));
                    heads.lineTo(gx(cx, 16), gy(cy, 6.5f));
                    heads.moveTo(gx(cx, 8), gy(cy, 17.5f));
                    heads.lineTo(gx(cx, 12), gy(cy, 21));
                    heads.lineTo(gx(cx, 16), gy(cy, 17.5f));
                    heads.moveTo(gx(cx, 6.5f), gy(cy, 8));
                    heads.lineTo(gx(cx, 3), gy(cy, 12));
                    heads.lineTo(gx(cx, 6.5f), gy(cy, 16));
                    heads.moveTo(gx(cx, 17.5f), gy(cy, 8));
                    heads.lineTo(gx(cx, 21), gy(cy, 12));
                    heads.lineTo(gx(cx, 17.5f), gy(cy, 16));
                    canvas.drawPath(heads, paint);
                    break;
                }
                case HEART: { // heart outline
                    Path heart = new Path();
                    heart.moveTo(cx, gy(cy, 20));
                    heart.cubicTo(gx(cx, 5), gy(cy, 15),
                            gx(cx, 3.5f), gy(cy, 11),
                            gx(cx, 3.5f), gy(cy, 8));
                    heart.arcTo(new RectF(gx(cx, 3.5f), gy(cy, 4.5f),
                            gx(cx, 12), gy(cy, 12)), 180, 180, false);
                    heart.arcTo(new RectF(gx(cx, 12), gy(cy, 4.5f),
                            gx(cx, 20.5f), gy(cy, 12)), 180, 180, false);
                    heart.cubicTo(gx(cx, 20.5f), gy(cy, 11),
                            gx(cx, 19), gy(cy, 15), cx, gy(cy, 20));
                    canvas.drawPath(heart, paint);
                    break;
                }
                case CLOCK: { // clock
                    canvas.drawCircle(cx, cy, sdp(12), paint);
                    canvas.drawLine(cx, cy, cx, gy(cy, 6), paint);
                    canvas.drawLine(cx, cy, gx(cx, 16), gy(cy, 14), paint);
                    break;
                }
                case CHECK: { // check in a circle
                    canvas.drawCircle(cx, cy, sdp(12), paint);
                    Path tick = new Path();
                    tick.moveTo(gx(cx, 7.5f), gy(cy, 12.5f));
                    tick.lineTo(gx(cx, 10.5f), gy(cy, 15.5f));
                    tick.lineTo(gx(cx, 16.5f), gy(cy, 8.5f));
                    canvas.drawPath(tick, paint);
                    break;
                }
                case FLAG: { // flag: abandoned
                    canvas.drawLine(gx(cx, 5), gy(cy, 21),
                            gx(cx, 5), gy(cy, 3), paint);
                    Path flag = new Path();
                    flag.moveTo(gx(cx, 5), gy(cy, 4));
                    flag.lineTo(gx(cx, 19), gy(cy, 7.5f));
                    flag.lineTo(gx(cx, 5), gy(cy, 12));
                    canvas.drawPath(flag, paint);
                    break;
                }
                case TARGET: { // accuracy target
                    canvas.drawCircle(cx, cy, sdp(12), paint);
                    canvas.drawCircle(cx, cy, sdp(7), paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, sdp(2.4f), paint);
                    break;
                }
                case CLEAR: { // dashed circle + x
                    paint.setPathEffect(new DashPathEffect(
                            new float[]{sdp(4), sdp(3)}, 0));
                    canvas.drawCircle(cx, cy, sdp(11.5f), paint);
                    paint.setPathEffect(null);
                    float m = sdp(4.5f);
                    canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                    break;
                }
            }
            if (badge != null) {
                // Pill sized to the text: "3" (hint) stays a circle,
                // "2/3" (draft count/limit) gets room to read.
                paint.setTextSize(sdp(11));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                float tw = paint.measureText(badge);
                float bw = Math.max(sdp(16), tw + sdp(9));
                float bx = cx + sdp(14), by = cy - sdp(13);
                // Keep a wide "2/3" pill inside narrow buttons.
                bx = Math.max(bw / 2f + 2,
                        Math.min(bx, w - bw / 2f - 2));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(badgeColor);
                canvas.drawRoundRect(new RectF(bx - bw / 2f, by - sdp(8),
                        bx + bw / 2f, by + sdp(8)), sdp(8), sdp(8), paint);
                paint.setColor(CRUST);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(badge, bx, by + sdp(4), paint);
                paint.setTypeface(Typeface.DEFAULT);
            }
            if (label != null) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(active ? 0xFFBABBF1 : SUBTEXT);
                if (dimmed) paint.setColor(SURFACE0);
                paint.setTextSize(sdp(11));
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(label, cx, h - sdp(7), paint);
            }
        }
    }

    class BoardView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cell, ox, oy;
        private long downTime, lastTapTime;
        private int downR = -1, downC = -1, lastTapR = -1, lastTapC = -1;
        private boolean longPressed, dragged;
        private int dragMode = DragStroke.NONE;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private Runnable longPressTask;
        private final Bitmap matePiece;
        private final RectF pieceRect = new RectF();
        private final Paint piecePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        BoardView(android.content.Context ctx) {
            super(ctx);
            matePiece = loadMatePiece(); // null -> ⚓ fallback in onDraw
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            int side = h > 0 ? Math.min(w, h) : w;
            setMeasuredDimension(w, side); // square, as large as fits
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (puzzle == null) {
                paint.setColor(INK);
                paint.setTextSize(dp(18));
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("Generating…", getWidth() / 2f, getHeight() / 2f, paint);
                return;
            }
            int n = puzzle.n;
            float size = Math.min(getWidth(), getHeight());
            cell = size / n;
            ox = (getWidth() - size) / 2f;
            oy = (getHeight() - size) / 2f;

            // region fills
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(REGION_COLORS[puzzle.region[r][c] % REGION_COLORS.length]);
                    canvas.drawRect(ox + c * cell, oy + r * cell,
                            ox + (c + 1) * cell, oy + (r + 1) * cell, paint);
                }

            // hint ladder step 1/2: highlighted unit/cells, then
            // step-2 ringed forced-X squares (step 3 glow below)
            if (hintStep >= 1 && hintStep <= 2
                    && hintHighlight != null
                    && hintHighlight.length == n) {
                for (int r = 0; r < n; r++)
                    for (int c = 0; c < n; c++) {
                        if (!hintHighlight[r][c]) continue;
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(0x40E5C890);
                        canvas.drawRect(ox + c * cell, oy + r * cell,
                                ox + (c + 1) * cell,
                                oy + (r + 1) * cell, paint);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(dp(2));
                        paint.setColor(YELLOW);
                        canvas.drawRect(ox + c * cell + 1.5f,
                                oy + r * cell + 1.5f,
                                ox + (c + 1) * cell - 1.5f,
                                oy + (r + 1) * cell - 1.5f, paint);
                    }
            }
            if (hintStep == 2 && hintStep2 != null
                    && hintStep2.length == n) {
                for (int r = 0; r < n; r++)
                    for (int c = 0; c < n; c++) {
                        if (!hintStep2[r][c]) continue;
                        float cx = ox + (c + 0.5f) * cell;
                        float cy = oy + (r + 0.5f) * cell;
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeCap(Paint.Cap.ROUND);
                        paint.setStrokeWidth(dp(2.6f));
                        paint.setColor(0xFFEF9F76); // peach ring + X
                        canvas.drawCircle(cx, cy, cell * 0.40f, paint);
                        float m = cell * 0.20f;
                        canvas.drawLine(cx - m, cy - m, cx + m,
                                cy + m, paint);
                        canvas.drawLine(cx - m, cy + m, cx + m,
                                cy - m, paint);
                    }
            }

            // hint glow (ladder step 3 reveal)
            if (hintR >= 0) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x66E5C890); // yellow glow
                canvas.drawRect(ox + hintC * cell, oy + hintR * cell,
                        ox + (hintC + 1) * cell, oy + (hintR + 1) * cell, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(3));
                paint.setColor(YELLOW);
                canvas.drawRect(ox + hintC * cell + 2, oy + hintR * cell + 2,
                        ox + (hintC + 1) * cell - 2, oy + (hintR + 1) * cell - 2, paint);
            }

            // derived auto-X from placed Mates (row/col/region/touching);
            // recomputed every draw, never stored in state
            boolean[][] autoX = Eliminations.autoX(puzzle.region, state);

            // draft preview eliminations: faint dim + small lavender draft-X
            // on empty cells a ghost Mate would eliminate (row/col/region/
            // touching). Distinct from real X marks; vanishes with drafts.
            boolean[][] draftPreview =
                    Eliminations.draftPreview(puzzle.region, state);
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    if (!draftPreview[r][c]) continue;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0x2E232634);
                    canvas.drawRect(ox + c * cell, oy + r * cell,
                            ox + (c + 1) * cell, oy + (r + 1) * cell, paint);
                    float cx = ox + (c + 0.5f) * cell, cy = oy + (r + 0.5f) * cell;
                    float m = cell * 0.13f;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(dp(1.6f));
                    paint.setColor(0xCCBABBF1); // Frappé lavender, translucent
                    canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                    canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                }

            // marks
            paint.setTextAlign(Paint.Align.CENTER);
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) {
                    float cx = ox + (c + 0.5f) * cell, cy = oy + (r + 0.5f) * cell;
                    int s = state[r][c];
                    if (s == Eliminations.MATE) {
                        if (matePiece != null) {
                            float inset = cell * 0.04f;
                            pieceRect.set(ox + c * cell + inset, oy + r * cell + inset,
                                    ox + (c + 1) * cell - inset, oy + (r + 1) * cell - inset);
                            canvas.drawBitmap(matePiece, null, pieceRect, piecePaint);
                        } else {
                            paint.setStyle(Paint.Style.FILL);
                            paint.setColor(CRUST);
                            paint.setTextSize(cell * 0.72f);
                            canvas.drawText("⚓", cx, cy + cell * 0.26f, paint);
                        }
                    } else if (s == Eliminations.DRAFT) {
                        // draft ghost: translucent avatar + dashed lavender ring
                        if (matePiece != null) {
                            float inset = cell * 0.08f;
                            pieceRect.set(ox + c * cell + inset, oy + r * cell + inset,
                                    ox + (c + 1) * cell - inset, oy + (r + 1) * cell - inset);
                            piecePaint.setAlpha(115);
                            canvas.drawBitmap(matePiece, null, pieceRect, piecePaint);
                            piecePaint.setAlpha(255);
                        } else {
                            paint.setStyle(Paint.Style.FILL);
                            paint.setColor(0x8C232634);
                            paint.setTextSize(cell * 0.66f);
                            canvas.drawText("⚓", cx, cy + cell * 0.24f, paint);
                        }
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(dp(2.2f));
                        paint.setColor(0xFFBABBF1); // Frappé lavender
                        paint.setPathEffect(new DashPathEffect(
                                new float[]{dp(5), dp(4)}, 0));
                        canvas.drawCircle(cx, cy, cell * 0.44f, paint);
                        paint.setPathEffect(null);
                    } else if (s == Eliminations.MANUAL_X || s == Eliminations.WRONG_X || autoX[r][c]) {
                        // manual X and derived auto-X share the clear
                        // crust X; wrong guesses stay red. Draft
                        // preview above remains faint lavender.
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeCap(Paint.Cap.ROUND);
                        paint.setStrokeWidth(dp(2.5f));
                        paint.setColor(s == Eliminations.WRONG_X ? WRONG_X : CRUST);
                        float m = cell * 0.22f;
                        canvas.drawLine(cx - m, cy - m, cx + m, cy + m, paint);
                        canvas.drawLine(cx - m, cy + m, cx + m, cy - m, paint);
                    }
                }

            // grid: thin subtle lines only — no bold black region bars;
            // regions read by colour, boundary gets a slightly deeper tint
            for (int r = 0; r <= n; r++)
                for (int c = 0; c < n; c++) {
                    boolean border = r == 0 || r == n
                            || puzzle.region[r - 1][c] != puzzle.region[r][c];
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(border ? 0x88232634 : 0x33232634);
                    paint.setStrokeWidth(border ? dp(1.1f) : dp(0.7f));
                    canvas.drawLine(ox + c * cell, oy + r * cell,
                            ox + (c + 1) * cell, oy + r * cell, paint);
                }
            for (int c = 0; c <= n; c++)
                for (int r = 0; r < n; r++) {
                    boolean border = c == 0 || c == n
                            || puzzle.region[r][c - 1] != puzzle.region[r][c];
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(border ? 0x88232634 : 0x33232634);
                    paint.setStrokeWidth(border ? dp(1.1f) : dp(0.7f));
                    canvas.drawLine(ox + c * cell, oy + r * cell,
                            ox + c * cell, oy + (r + 1) * cell, paint);
                }
            // Draft signalling (v1.12): lavender dashed frame around
            // the whole board while Draft is on — obvious at a
            // glance, colours underneath untouched.
            if (draftMode && draftEnabled && !manualPaused) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(3.5f));
                paint.setColor(0xFFCA9EE6); // Frappé mauve
                paint.setPathEffect(new DashPathEffect(
                        new float[]{dp(12), dp(8)}, 0));
                float inset = dp(2.5f);
                canvas.drawRoundRect(new RectF(ox + inset, oy + inset,
                        ox + size - inset, oy + size - inset),
                        dp(10), dp(10), paint);
                paint.setPathEffect(null);
            }
            if (manualPaused) drawPausedVeil(canvas);
        }

        private void drawPausedVeil(Canvas canvas) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xD9232634); // crust, mostly opaque: no peeking
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(INK);
            canvas.drawRect(cx - dp(16), cy - dp(34), cx - dp(5),
                    cy + dp(2), paint);
            canvas.drawRect(cx + dp(5), cy - dp(34), cx + dp(16),
                    cy + dp(2), paint);
            paint.setTextSize(dp(17));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Paused — tap to resume", cx, cy + dp(34), paint);
        }

        private int[] cellAt(float x, float y) {
            if (puzzle == null || cell == 0) return null;
            int c = (int) ((x - ox) / cell), r = (int) ((y - oy) / cell);
            if (r < 0 || c < 0 || r >= puzzle.n || c >= puzzle.n) return null;
            return new int[]{r, c};
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (manualPaused) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP)
                    setManualPaused(false);
                return true; // tap only resumes; never marks a cell
            }
            if (puzzle == null || boardDone || finishing) return true;
            int[] rc = cellAt(e.getX(), e.getY());
            if (draftMode && draftEnabled) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP && rc != null)
                    draftTap(rc[0], rc[1]);
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    if (rc == null) return true;
                    downR = rc[0]; downC = rc[1];
                    downTime = System.currentTimeMillis();
                    longPressed = false; dragged = false;
                    // Stroke mode fixed by the starting cell: manual
                    // X erases, empty paints, anything else no stroke.
                    dragMode = DragStroke.modeFor(state[downR][downC],
                            isAutoX(downR, downC));
                    final int r = downR, c = downC;
                    longPressTask = () -> {
                        longPressed = true;
                        toggleCat(r, c);
                    };
                    handler.postDelayed(longPressTask,
                            ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (rc == null || longPressed) return true;
                    if (rc[0] != downR || rc[1] != downC) {
                        if (!dragged) {
                            dragged = true;
                            handler.removeCallbacks(longPressTask);
                            // One undo snapshot for the whole stroke.
                            if (dragMode != DragStroke.NONE) {
                                pushUndo();
                                dragApply(downR, downC, dragMode);
                            }
                        }
                        dragApply(rc[0], rc[1], dragMode);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(longPressTask);
                    if (dragged && dragMode != DragStroke.NONE)
                        persistGameState();
                    if (longPressed || dragged || rc == null) return true;
                    long now = System.currentTimeMillis();
                    boolean doubleTap = rc[0] == lastTapR && rc[1] == lastTapC
                            && now - lastTapTime < 350;
                    if (doubleTap) {
                        // first tap already toggled an X; undo that, place cat
                        undo();
                        toggleCat(rc[0], rc[1]);
                        lastTapR = lastTapC = -1;
                    } else {
                        toggleX(rc[0], rc[1]);
                        lastTapR = rc[0]; lastTapC = rc[1]; lastTapTime = now;
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPressTask);
                    if (dragged && dragMode != DragStroke.NONE)
                        persistGameState();
                    return true;
            }
            return true;
        }
    }
}
