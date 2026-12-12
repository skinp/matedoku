package com.pawdoku.app;

import static com.pawdoku.app.Theme.*;

import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.drawable.GradientDrawable;

/**
 * Main-screen chrome: board-first layout construction (top bar,
 * info bar, board strip, bottom actions, Finish pill, hint
 * banner slot) and status rendering (timer/grade/size/streak,
 * hearts/bubbles, draft badge, Finish visibility). View fields
 * live on the host; this class builds and refreshes them.
 * Extracted from MainActivity (v1.22 refactor).
 */
final class Chrome {
    private final MainActivity host;
    Chrome(MainActivity host) { this.host = host; }

void buildUi() {
    android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
    int wDp = Math.round(dm.widthPixels / dm.density);
    int hDp = Math.round(dm.heightPixels / dm.density);
    host.layout = UiSpec.layout(wDp, hDp);

    LinearLayout root = new LinearLayout(host);
    root.setOrientation(host.layout.landscape
            ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    root.setBackgroundColor(BG);
    attachCampaignSwipe(root);
    applyInsets(root);

    if (host.layout.landscape) {
        LinearLayout rail = new LinearLayout(host);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.addView(makeTopBar());
        // Breathing room, weighted like portrait: less above the
        // status block, more below it, actions at the rail foot.
        View flex1 = new View(host);
        rail.addView(flex1, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.6f));
        rail.addView(makeInfoColumn());
        View flex2 = new View(host);
        rail.addView(flex2, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.4f));
        rail.addView(makeBottomBar());
        root.addView(rail, new LinearLayout.LayoutParams(
                host.dp(host.layout.railDp), LinearLayout.LayoutParams.MATCH_PARENT));
        host.board = new BoardView(host, host);
        host.board.setContentDescription("Matedoku board");
        // Strip stays attached above the grid in landscape too.
        LinearLayout boardWrap = new LinearLayout(host);
        boardWrap.setOrientation(LinearLayout.VERTICAL);
        boardWrap.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stripLp =
                new LinearLayout.LayoutParams(host.dp(host.layout.boardSideDp),
                        host.dp(host.layout.boardStripDp));
        stripLp.gravity = Gravity.CENTER_HORIZONTAL;
        boardWrap.addView(makeBoardStrip(), stripLp);
        View stripGap = new View(host);
        boardWrap.addView(stripGap, new LinearLayout.LayoutParams(
                host.dp(host.layout.boardSideDp), host.dp(host.layout.stripBoardGapDp)));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                host.dp(host.layout.boardSideDp), host.dp(host.layout.boardSideDp));
        bp.gravity = Gravity.CENTER_HORIZONTAL;
        boardWrap.addView(host.board, bp);
        root.addView(boardWrap, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
    } else {
        root.addView(makeTopBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, host.dp(host.layout.topBarDp)));
        // Breathing gaps as weighted spacers (weights = the host.dp
        // gaps UiSpec computed): sections space out over the
        // full height and the action row anchors near the
        // bottom, above the nav inset in root padding. Insets
        // shrink the spacers proportionally; nothing clips.
        // Modest fixed gap under top buttons (not giant).
        root.addView(spacer(host.layout.topGapDp));
        root.addView(makeInfoBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                host.dp(host.layout.statusRowDp)));
        root.addView(spacer(host.layout.statusBoardGapDp));
        // Board-attached strip: same width as host.board, edges
        // aligned, tight gap down to the grid.
        LinearLayout.LayoutParams stripLp =
                new LinearLayout.LayoutParams(host.dp(host.layout.boardSideDp),
                        host.dp(host.layout.boardStripDp));
        stripLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(makeBoardStrip(), stripLp);
        View stripGap = new View(host);
        LinearLayout.LayoutParams gapLp =
                new LinearLayout.LayoutParams(host.dp(host.layout.boardSideDp),
                        host.dp(host.layout.stripBoardGapDp));
        gapLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(stripGap, gapLp);
        host.board = new BoardView(host, host);
        host.board.setContentDescription("Matedoku board");
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                host.dp(host.layout.boardSideDp), host.dp(host.layout.boardSideDp));
        bp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(host.board, bp);
        root.addView(spacer(host.layout.boardBottomGapDp));
        root.addView(makeBottomBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                host.dp(host.layout.bottomBarDp)));
    }
    // Overlay frame: the Finish it pill floats above the
    // action bar (portrait: centred in the breathing gap;
    // landscape: over the rail foot) instead of joining the
    // bottom row, so its appearance shifts nothing.
    FrameLayout frame = new FrameLayout(host);
    frame.setBackgroundColor(BG);
    frame.addView(root, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
    host.finishButton = new TextView(host);
    host.finishButton.setText("\u2713  Finish it");
    host.finishButton.setTextSize(16);
    host.finishButton.setTypeface(Typeface.DEFAULT_BOLD);
    host.finishButton.setTextColor(CRUST);
    host.finishButton.setGravity(Gravity.CENTER);
    host.finishButton.setSingleLine(true);
    host.finishButton.setPadding(host.dp(22), 0, host.dp(22), 0);
    host.finishButton.setBackground(host.sheets.cardBg(BLUE, 0xFFA6C0F5, 26, 0));
    host.finishButton.setClickable(true);
    host.finishButton.setFocusable(true);
    host.finishButton.setElevation(host.dp(6));
    host.finishButton.setVisibility(View.GONE);
    host.finishButton.setOnClickListener(v -> host.finishIt());
    FrameLayout.LayoutParams finishLp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, host.dp(52));
    finishLp.gravity = host.layout.landscape
            ? Gravity.BOTTOM | Gravity.LEFT
            : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    frame.addView(host.finishButton, finishLp);
    // Hint ladder banner: explanation card above the action
    // bar (above the Finish pill when both show), so the
    // step text persists while the highlight is studied.
    host.hintBanner = new LinearLayout(host);
    host.hintBanner.setOrientation(LinearLayout.HORIZONTAL);
    host.hintBanner.setGravity(Gravity.CENTER_VERTICAL);
    host.hintBanner.setPadding(host.dp(14), host.dp(6), host.dp(6), host.dp(6));
    host.hintBanner.setBackground(host.sheets.rounded(MANTLE, 14, SURFACE1));
    host.hintBanner.setElevation(host.dp(6));
    host.hintBanner.setVisibility(View.GONE);
    host.hintBannerText = new TextView(host);
    host.hintBannerText.setTextSize(14);
    host.hintBannerText.setTextColor(INK);
    host.hintBannerText.setMaxLines(4);
    host.hintBanner.addView(host.hintBannerText,
            new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    TextView hintClose = new TextView(host);
    hintClose.setText("\u2715");
    hintClose.setTextSize(18);
    hintClose.setTextColor(SUBTEXT);
    hintClose.setGravity(Gravity.CENTER);
    hintClose.setContentDescription("Dismiss hint");
    hintClose.setClickable(true);
    hintClose.setFocusable(true);
    hintClose.setOnClickListener(v -> host.clearAllOverlays());
    host.hintBanner.addView(hintClose,
            new LinearLayout.LayoutParams(host.dp(44), host.dp(44)));
    FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT);
    bannerLp.gravity = host.layout.landscape
            ? Gravity.BOTTOM | Gravity.LEFT
            : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    frame.addView(host.hintBanner, bannerLp);
    if (host.hintStep > 0 && !host.boardDone && !host.manualPaused)
        host.showHintBanner();
    updateFinishMargins();
    host.setContentView(frame);
    frame.requestApplyInsets();
    updateDraftUi();
    updateStatus();
}
void applyInsets(final LinearLayout root) {
    final int pad = host.dp(host.layout.sidePaddingDp);
    root.setPadding(pad, host.dp(6), pad, host.dp(6));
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
        v.setPadding(l + pad, t + host.dp(6), r + pad, b + host.dp(6));
        host.insetLeft = l;
        host.insetBottom = b;
        updateFinishMargins();
        return insets;
    });
}
void updateFinishMargins() {
    if (host.layout == null) return;
    int base = host.dp(host.layout.bottomBarDp + 16) + host.insetBottom;
    boolean finishVisible = host.finishButton != null
            && host.finishButton.getVisibility() == View.VISIBLE;
    if (host.finishButton != null) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)
                host.finishButton.getLayoutParams();
        if (lp != null) {
            lp.bottomMargin = base;
            if (host.layout.landscape) {
                lp.leftMargin = host.dp(host.layout.sidePaddingDp + 8)
                        + host.insetLeft;
                lp.width = host.dp(Math.max(120, host.layout.railDp
                        - 2 * host.layout.sidePaddingDp - 16));
            } else {
                lp.leftMargin = 0;
                lp.width = FrameLayout.LayoutParams.WRAP_CONTENT;
            }
            host.finishButton.setLayoutParams(lp);
        }
    }
    if (host.hintBanner != null) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams)
                host.hintBanner.getLayoutParams();
        if (lp != null) {
            lp.bottomMargin = base + (finishVisible ? host.dp(64) : 0);
            if (host.layout.landscape) {
                lp.leftMargin = host.dp(host.layout.sidePaddingDp + 8)
                        + host.insetLeft;
                lp.width = host.dp(Math.max(120, host.layout.railDp
                        - 2 * host.layout.sidePaddingDp - 16));
            } else {
                lp.leftMargin = host.dp(12);
                lp.rightMargin = host.dp(12);
                lp.width = host.dp(host.layout.boardSideDp);
            }
            host.hintBanner.setLayoutParams(lp);
        }
    }
}
View spacer(int gapDp) {
    View v = new View(host);
    attachCampaignSwipe(v);
    v.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0,
            Math.max(1, gapDp)));
    return v;
}
LinearLayout makeTopBar() {
    LinearLayout top = new LinearLayout(host);
    top.setGravity(Gravity.CENTER_VERTICAL);
    host.gameButton = iconButton(IconView.GAME, "Game menu",
            v -> host.showGameSheet());
    host.gameButton.setLayoutParams(new LinearLayout.LayoutParams(
            host.dp(Math.round(152 * host.layout.unit)),
            host.dp(host.layout.iconButtonDp)));
    top.addView(host.gameButton);
    View spacer = new View(host);
    top.addView(spacer, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f));
    top.addView(iconButton(IconView.HELP, "How to play",
            v -> host.showHelp()));
    top.addView(iconButton(IconView.STATS, "Stats", v -> host.showStats()));
    top.addView(iconButton(IconView.SETTINGS, "Settings",
            v -> host.showSettings()));
    attachCampaignSwipe(top);
    return top;
}
void makeInfoViews() {
    host.timerView = new TextView(host);
    host.timerView.setTextSize(host.layout.timerTextSp);
    host.timerView.setTypeface(Typeface.DEFAULT_BOLD);
    host.timerView.setTextColor(INK);
    host.timerView.setContentDescription("Timer. Tap to pause or resume.");
    host.timerView.setOnClickListener(v -> host.setManualPaused(!host.manualPaused));
    host.gradePill = new TextView(host);
    host.gradePill.setTextSize(host.layout.gradeTextSp);
    host.gradePill.setTypeface(Typeface.DEFAULT_BOLD);
    host.gradePill.setTextColor(CRUST);
    host.gradePill.setPadding(host.dp(8), host.dp(3), host.dp(8), host.dp(3));
    host.sizeView = new TextView(host);
    host.sizeView.setTextSize(host.layout.modeTextSp);
    host.sizeView.setTextColor(SUBTEXT);
    host.campaignPrev = campaignChevron("\u2039", "Previous campaign level", -1);
    host.campaignNext = campaignChevron("\u203A", "Next campaign level", 1);
    // DRAFT chip (v1.12): unmissable Draft signalling in the
    // info bar, shown only while Draft mode is active.
    host.draftChip = new TextView(host);
    host.draftChip.setText("DRAFT 0/2");
    host.draftChip.setTextSize(11);
    host.draftChip.setTypeface(Typeface.DEFAULT_BOLD);
    host.draftChip.setTextColor(CRUST);
    host.draftChip.setPadding(host.dp(8), host.dp(3), host.dp(8), host.dp(3));
    host.draftChip.setBackground(host.sheets.rounded(0xFFCA9EE6, 9, 0));
    host.draftChip.setContentDescription("Draft mode is on");
    host.draftChip.setVisibility(View.GONE);
    host.streakView = new TextView(host);
    host.streakView.setTextSize(host.layout.modeTextSp);
    host.streakView.setTypeface(Typeface.DEFAULT_BOLD);
    host.streakView.setTextColor(INK);
    host.streakView.setGravity(Gravity.CENTER_VERTICAL);
    host.flameView = new IconView(host, IconView.FLAME, null);
    host.flameView.scale = host.layout.unit * 0.92f;
    host.flameView.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    host.streakBox = new LinearLayout(host);
    host.streakBox.setGravity(Gravity.CENTER_VERTICAL);
    host.streakBox.addView(host.flameView, new LinearLayout.LayoutParams(
            host.dp(Math.round(24 * host.layout.unit)),
            host.dp(Math.round(30 * host.layout.unit))));
    LinearLayout.LayoutParams streakNumLp =
            new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
    streakNumLp.setMargins(host.dp(2), 0, 0, 0);
    host.streakBox.addView(host.streakView, streakNumLp);
}
void makeStripViews() {
    host.heartsView = new HeartsView(host);
    host.heartsView.scale = host.layout.unit;
    host.bubblesView = new BubblesView(host);
    host.bubblesView.scale = host.layout.unit;
}
private TextView campaignChevron(String glyph, String desc, int dir) {
    TextView t = new TextView(host);
    t.setText(glyph);
    t.setTextSize(22);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(SUBTEXT);
    t.setGravity(Gravity.CENTER);
    t.setContentDescription(desc);
    t.setClickable(true);
    t.setFocusable(true);
    t.setVisibility(View.GONE);
    t.setOnClickListener(v -> {
        int target = host.campaignLevel + dir;
        if (host.campaignMode && target >= 1
                && target <= host.campaignUnlocked)
            host.loadCampaign(target, false);
    });
    t.setLayoutParams(new LinearLayout.LayoutParams(
            host.dp(28), host.dp(36)));
    return t;
}
private void attachCampaignSwipe(View v) {
    final float[] down = new float[2];
    v.setOnTouchListener((view, e) -> {
        if (!host.campaignMode) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            down[0] = e.getRawX(); down[1] = e.getRawY();
            // Must consume DOWN or Android never delivers UP to a
            // non-clickable container (the v1.43-46 swipe bug).
            // Board/buttons/timer are children and consume their
            // own touches first, so they are unaffected.
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float density = host.getResources().getDisplayMetrics().density;
            int target = UiSpec.campaignSwipeTarget(host.campaignLevel,
                    host.campaignUnlocked,
                    (e.getRawX() - down[0]) / density,
                    (e.getRawY() - down[1]) / density);
            if (target > 0) {
                host.loadCampaign(target, false);
                return true;
            }
        }
        return false;
    });
}
LinearLayout makeInfoBar() {
    makeInfoViews();
    LinearLayout info = new LinearLayout(host);
    info.setGravity(Gravity.CENTER_VERTICAL);
    info.setPadding(host.dp(4), 0, host.dp(4), 0);
    info.addView(host.timerView);
    LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    pillLp.setMargins(host.dp(16), 0, host.dp(14), 0);
    info.addView(host.gradePill, pillLp);
    info.addView(host.campaignPrev);
    info.addView(host.sizeView);
    info.addView(host.campaignNext);
    LinearLayout.LayoutParams draftLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    draftLp.setMargins(host.dp(10), 0, 0, 0);
    info.addView(host.draftChip, draftLp);
    View spacer = new View(host);
    info.addView(spacer, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f));
    info.addView(host.streakBox);
    attachCampaignSwipe(info);
    return info;
}
LinearLayout makeInfoColumn() {
    makeInfoViews();
    LinearLayout col = new LinearLayout(host);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(host.dp(8), 0, host.dp(8), 0);
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(host.timerView);
    LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    pillLp.setMargins(host.dp(14), 0, host.dp(12), 0);
    row.addView(host.gradePill, pillLp);
    row.addView(host.campaignPrev);
    row.addView(host.sizeView);
    row.addView(host.campaignNext);
    LinearLayout.LayoutParams draftLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    draftLp.setMargins(host.dp(10), 0, 0, 0);
    row.addView(host.draftChip, draftLp);
    col.addView(row);
    LinearLayout.LayoutParams streakLp =
            new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
    streakLp.setMargins(0, host.dp(6), 0, 0);
    col.addView(host.streakBox, streakLp);
    attachCampaignSwipe(col);
    return col;
}
LinearLayout makeBoardStrip() {
    makeStripViews();
    LinearLayout strip = new LinearLayout(host);
    strip.setGravity(Gravity.CENTER_VERTICAL);
    strip.addView(host.bubblesView, new LinearLayout.LayoutParams(
            host.dp(host.layout.bubblesWidthDp),
            LinearLayout.LayoutParams.MATCH_PARENT));
    View spacer = new View(host);
    strip.addView(spacer, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f));
    strip.addView(host.heartsView, new LinearLayout.LayoutParams(
            host.dp(host.layout.heartsWidthDp),
            LinearLayout.LayoutParams.MATCH_PARENT));
    attachCampaignSwipe(strip);
    return strip;
}
LinearLayout makeBottomBar() {
    LinearLayout bottom = new LinearLayout(host);
    bottom.setGravity(Gravity.CENTER);
    host.undoButton = bottomButton(IconView.UNDO, "Undo", "Undo",
            v -> host.undo());
    bottom.addView(host.undoButton);
    host.hintButton = bottomButton(IconView.HINT, "Hint",
            "Hint ladder: nudge, elimination, reveal. "
                    + "3 credits per board, hearts untouched",
            v -> host.hint());
    host.hintButton.setOnLongClickListener(v -> {
        Toast.makeText(host, host.zen
                ? "Hints are unlimited in Zen mode"
                : "Hint credits: "
                        + HintPolicy.hintsLeft(host.attempt.hints)
                        + " of " + HintPolicy.BUDGET
                        + " left this board (hearts untouched)",
                Toast.LENGTH_SHORT).show();
        return true;
    });
    bottom.addView(host.hintButton);
    host.draftButton = bottomButton(IconView.DRAFT, "Draft",
            "Draft mode: ghost Mates, free and unchecked, capped by board size",
            v -> host.onDraftButton());
    // Long-press clears ghosts in place (stays in/out of Draft),
    // same clear as a reclick while Draft is on.
    host.draftButton.setOnLongClickListener(v -> {
        host.clearDrafts(true);
        return true;
    });
    bottom.addView(host.draftButton);
    host.clearDraftsButton = bottomButton(IconView.CLEAR, "Clear",
            "Clear all draft ghosts", v -> host.clearDrafts(true));
    host.clearDraftsButton.setVisibility(View.GONE); // only when drafts exist
    bottom.addView(host.clearDraftsButton);
    if (host.layout.landscape)
        bottom.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                host.dp(host.layout.bottomBarDp)));
    attachCampaignSwipe(bottom);
    return bottom;
}
IconView iconButton(int type, String description,
                            View.OnClickListener listener) {
    IconView b = new IconView(host, type, null);
    b.scale = host.layout.unit * 1.22f; // v1.7: top glyphs read at a glance
    b.setContentDescription(description);
    b.setClickable(true);
    b.setFocusable(true);
    b.setBackgroundResource(android.R.drawable.list_selector_background);
    b.setOnClickListener(listener);
    b.setLayoutParams(new LinearLayout.LayoutParams(
            host.dp(host.layout.iconButtonDp), host.dp(host.layout.iconButtonDp)));
    return b;
}
IconView bottomButton(int type, String label, String description,
                              View.OnClickListener listener) {
    IconView b = new IconView(host, type, label);
    b.scale = host.layout.unit * 1.12f;
    b.setContentDescription(description);
    b.setClickable(true);
    b.setFocusable(true);
    b.setBackgroundResource(android.R.drawable.list_selector_background);
    b.setOnClickListener(listener);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            host.dp(host.layout.bottomButtonWidthDp(4)),
            LinearLayout.LayoutParams.MATCH_PARENT);
    lp.setMargins(host.dp(4), 0, host.dp(4), 0);
    b.setLayoutParams(lp);
    return b;
}
void updateStatus() {
    if (host.timerView == null) return;
    host.timerView.setText(host.timerText());
    host.timerView.setContentDescription(host.zen
            ? "Timer off in Zen mode. Tap to pause or resume."
            : host.timer.overtime
                    ? host.statsSheets.fmtTime(host.timer.elapsedMs - host.timer.parMs)
                            + " over par. Tap to pause or resume."
                    : host.statsSheets.fmtTime(Math.max(0, host.timer.remainingMs))
                            + " left to par. Tap to pause or resume.");
    boolean low = !host.zen && host.puzzle != null && !host.manualPaused
            && (host.timer.overtime || host.timer.remainingMs < GameConfig.TIMER_LOW_MS);
    host.timerView.setTextColor(low ? 0xFFE78284 : INK); // Frappé red when low

    int grade = host.puzzle != null ? host.puzzle.grade() : 0;
    host.gradePill.setText(UiSpec.gradeShort(grade));
    GradientDrawable pillBg = new GradientDrawable();
    pillBg.setCornerRadius(host.dp(9));
    pillBg.setColor(gradeColor(grade));
    host.gradePill.setBackground(pillBg);
    host.gradePill.setTextColor(grade == 0 ? SUBTEXT : CRUST);
    host.gradePill.setContentDescription(host.puzzle != null
            ? "Difficulty " + Puzzle.gradeName(grade) + ", "
              + Puzzle.gradeDescriptor(grade) : "Difficulty");

    int size = host.puzzle != null ? host.puzzle.n
            : host.campaignMode ? Campaign.sizeFor(host.campaignLevel)
            : Puzzle.sizeForLevel(host.level);
    host.sizeView.setText(UiSpec.infoSizeLabel(size, host.campaignMode,
            host.campaignLevel, Campaign.TOTAL_LEVELS));
    host.sizeView.setContentDescription(size + " by " + size + " grid"
            + (host.campaignMode ? ", Campaign level " + host.campaignLevel
                    + " of " + Campaign.TOTAL_LEVELS : ""));
    if (host.campaignPrev != null) {
        boolean show = host.campaignMode;
        host.campaignPrev.setVisibility(show ? View.VISIBLE : View.GONE);
        host.campaignNext.setVisibility(show ? View.VISIBLE : View.GONE);
        host.campaignPrev.setAlpha(host.campaignLevel > 1 ? 1f : 0.25f);
        host.campaignNext.setAlpha(
                host.campaignLevel < host.campaignUnlocked ? 1f : 0.25f);
    }
    int streak = host.modeStreak();
    host.streakView.setText(String.valueOf(streak));
    String streakDesc = ModeStreaks.label(host.dailyMode,host.campaignMode) + " " + streak;
    host.streakView.setContentDescription(streakDesc);
    if (host.streakBox != null) host.streakBox.setContentDescription(streakDesc);
    if (host.gameButton != null) {
        host.gameButton.modeText = host.dailyMode ? "Daily" : host.campaignMode ? "Campaign" : "Endless";
host.gameButton.setContentDescription("Game menu");
        host.gameButton.invalidate();
    }

    host.heartsView.zen = host.zen;
    host.heartsView.hearts = host.hearts;
    host.heartsView.setContentDescription(host.zen ? "Zen mode, no hearts"
            : host.hearts + " of 3 hearts left");
    host.heartsView.invalidate();

    host.bubblesView.total = size;
    host.bubblesView.filled = host.catsPlaced;
    host.bubblesView.setContentDescription(host.catsPlaced + " of " + size
            + " Mates placed");
    host.bubblesView.invalidate();

    if (host.hintButton != null) {
        // Tiny badge: host.hint credits left this host.attempt (v1.16
        // separate budget; Zen unlimited). Hearts untouched.
        int left = HintPolicy.hintsLeft(host.attempt.hints);
        host.hintButton.badge = host.zen ? "∞" : String.valueOf(left);
        host.hintButton.badgeColor = !host.zen && left == 0
                ? 0xFFE78284 : 0xFFE5C890;
        host.hintButton.setContentDescription(host.zen
                ? "Hint ladder, unlimited in Zen mode. Tap for "
                        + "a nudge, tap again to escalate."
                : "Hint ladder, " + left + " of "
                        + HintPolicy.BUDGET + " credits left "
                        + "this board. Tap for a nudge, tap "
                        + "again to escalate for free. "
                        + "Hearts are never spent on hints.");
        host.hintButton.invalidate();
    }
    if (host.undoButton != null) {
        host.undoButton.dimmed = host.undoStack.isEmpty();
        host.undoButton.invalidate();
    }
    refreshDraftAllowance();
    refreshFinishButton();
}
void refreshFinishButton() {
    if (host.finishButton == null) return;
    java.util.List<int[]> cells = (!host.finishing && host.puzzle != null
            && host.state != null)
            ? AutoFinish.remainingCells(host.puzzle.region,
                    host.puzzle.solutionCol, host.state)
            : null;
    boolean show = !host.finishing && AutoFinish.shouldShow(
            host.finishEnabled, host.draftMode, host.boardDone, host.manualPaused,
            host.generating, cells == null ? 0 : cells.size());
    boolean wasVisible = host.finishButton.getVisibility()
            == View.VISIBLE;
    if (show) {
        int n = cells.size();
        host.finishButton.setContentDescription("Finish it: place the "
                + "last " + n + " forced Mate" + (n == 1 ? "" : "s")
                + ". No heart cost; the solve will be marked "
                + "autofinished.");
        if (host.finishButton.getVisibility() != View.VISIBLE) {
            host.finishButton.setAlpha(0f);
            host.finishButton.setTranslationY(host.dp(12));
            host.finishButton.setVisibility(View.VISIBLE);
            host.finishButton.animate().alpha(1f).translationY(0f)
                    .setDuration(220).start();
            if (host.board != null) host.board.announceForAccessibility(
                    "Finish it available: every remaining Mate "
                            + "is forced");
        }
    } else if (host.finishButton.getVisibility() == View.VISIBLE) {
        host.finishButton.animate().cancel();
        host.finishButton.setVisibility(View.GONE);
    }
    // Restack the banner only on visibility transitions;
    // this runs on every host.timer tick.
    if (show != wasVisible) updateFinishMargins();
}
void updateDraftUi() {
    if (host.draftButton != null) {
        host.draftButton.setVisibility(host.draftEnabled ? View.VISIBLE : View.GONE);
        host.draftButton.active = host.draftMode;
    }
    refreshDraftAllowance();
    updateStatus();
    if (host.board != null) host.board.invalidate();
}
void refreshDraftAllowance() {
    int ghosts = host.ghostCount();
    boolean atCap = ghosts >= host.draftLimit();
    if (host.draftButton != null) {
        host.draftButton.badge = host.draftEnabled ? host.draftCountLabel() : null;
        host.draftButton.badgeColor = atCap ? 0xFFE78284 : 0xFFCA9EE6;
        host.draftButton.setContentDescription(!host.draftMode
                ? "Draft mode off, " + host.draftCountLabel() + " ghosts. "
                        + "Tap to turn Draft on: ghost Mates, free "
                        + "and unchecked, at most " + host.draftLimit()
                        + " at once on this board."
                : ghosts > 0
                ? "Draft mode on, " + host.draftCountLabel() + " ghosts. "
                        + "Tap to clear all ghosts and stay in Draft. "
                        + "Long-press also clears."
                : "Draft mode on, " + host.draftCountLabel() + " ghosts. "
                        + "Tap to turn Draft off.");
        host.draftButton.invalidate();
    }
    if (host.draftChip != null) {
        host.draftChip.setText("DRAFT " + host.draftCountLabel());
        host.draftChip.setContentDescription("Draft mode is on, "
                + host.draftCountLabel() + " ghosts, limit "
                + host.draftLimit() + " at once");
        host.draftChip.setVisibility(host.draftMode && host.draftEnabled
                ? View.VISIBLE : View.GONE);
    }
    if (host.board != null)
        host.board.setContentDescription(host.draftMode && host.draftEnabled
                ? "Matedoku board, Draft mode on, "
                        + host.draftCountLabel() + " ghosts"
                : "Matedoku board");
    refreshClearDrafts();
}
void refreshClearDrafts() {
    if (host.clearDraftsButton == null) return;
    host.clearDraftsButton.setVisibility(
            host.draftEnabled && host.hasDrafts() ? View.VISIBLE : View.GONE);
}
}
