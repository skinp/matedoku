package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Bottom-sheet builders: game menu, help and settings, plus the
 * shared sheet kit (headers, rows, choice chips, close footers)
 * other sheets reuse. Owns no game state; reads/writes through
 * the host activity. Extracted from MainActivity (v1.22 refactor).
 */
final class Sheets {
    private final MainActivity host;
    Sheets(MainActivity host) { this.host = host; }

    interface Choice { void onChoice(int pos); }

LinearLayout brandHeader(String subtitle) {
    LinearLayout col = new LinearLayout(host);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setGravity(Gravity.CENTER_HORIZONTAL);
    col.setPadding(0, host.dp(14), 0, host.dp(4));
    LogoView logo = new LogoView(host);
    col.addView(logo, new LinearLayout.LayoutParams(host.dp(72), host.dp(72)));
    TextView name = new TextView(host);
    name.setText("Matedoku");
    name.setTextSize(22);
    name.setTypeface(Typeface.DEFAULT_BOLD);
    name.setTextColor(INK);
    name.setGravity(Gravity.CENTER);
    col.addView(name);
    if (subtitle != null) {
        TextView sub = new TextView(host);
        sub.setText(subtitle);
        sub.setTextSize(13);
        sub.setTextColor(SUBTEXT);
        sub.setGravity(Gravity.CENTER);
        col.addView(sub);
    }
    return col;
}
TextView sectionLabel(String text) {
    TextView t = new TextView(host);
    t.setText(text);
    t.setTextSize(12);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(SUBTEXT);
    t.setPadding(host.dp(20), host.dp(16), host.dp(20), host.dp(6));
    return t;
}
TextView sheetText(String text) {
    TextView t = new TextView(host);
    t.setText(text);
    t.setTextSize(15);
    t.setTextColor(INK);
    t.setPadding(host.dp(20), host.dp(4), host.dp(20), host.dp(4));
    return t;
}
GradientDrawable rounded(int color, int radiusDp,
                                 int strokeColor) {
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(host.dp(radiusDp));
    bg.setColor(color);
    if (strokeColor != 0) bg.setStroke(host.dp(1), strokeColor);
    return bg;
}
StateListDrawable cardBg(int normal, int pressed,
                                 int radiusDp, int strokeColor) {
    StateListDrawable bg = new StateListDrawable();
    bg.addState(new int[]{android.R.attr.state_pressed},
            rounded(pressed, radiusDp, strokeColor));
    bg.addState(new int[]{}, rounded(normal, radiusDp, strokeColor));
    return bg;
}
LinearLayout actionRow(LinearLayout parent, int icon,
                               String title, String subtitle,
                               int titleColor,
                               View.OnClickListener listener) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(14), host.dp(10), host.dp(12), host.dp(10));
    row.setMinimumHeight(host.dp(56));
    row.setClickable(true);
    row.setFocusable(true);
    row.setBackground(cardBg(MANTLE, SURFACE0, 14, SURFACE0));
    row.setContentDescription(subtitle != null
            ? title + ". " + subtitle : title);
    row.setOnClickListener(listener);
    IconView iv = new IconView(host, icon, null);
    iv.scale = 0.92f;
    iv.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(iv, new LinearLayout.LayoutParams(host.dp(30), host.dp(30)));
    LinearLayout texts = new LinearLayout(host);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = new TextView(host);
    t.setText(title);
    t.setTextSize(16);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(titleColor);
    t.setSingleLine(true);
    texts.addView(t);
    if (subtitle != null) {
        TextView sub = new TextView(host);
        sub.setText(subtitle);
        sub.setTextSize(13);
        sub.setTextColor(SUBTEXT);
        sub.setSingleLine(true);
        texts.addView(sub);
    }
    LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    textLp.setMargins(host.dp(12), 0, 0, 0);
    row.addView(texts, textLp);
    TextView chev = new TextView(host);
    chev.setText("\u203A");
    chev.setTextSize(22);
    chev.setTextColor(SUBTEXT);
    chev.setPadding(host.dp(8), 0, host.dp(2), 0);
    chev.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(chev);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    parent.addView(row, lp);
    return row;
}
LinearLayout actionRow(LinearLayout parent, int icon,
                               String title, String subtitle,
                               View.OnClickListener listener) {
    return actionRow(parent, icon, title, subtitle, INK, listener);
}
void statusCard(LinearLayout parent, int icon,
                        String title, String subtitle) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
    row.setMinimumHeight(host.dp(56));
    row.setBackground(rounded(MANTLE, 14, TEAL));
    row.setContentDescription(title + ". " + subtitle);
    IconView iv = new IconView(host, icon, null);
    iv.scale = 0.92f;
    iv.tint = TEAL;
    iv.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(iv, new LinearLayout.LayoutParams(host.dp(30), host.dp(30)));
    LinearLayout texts = new LinearLayout(host);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = new TextView(host);
    t.setText(title);
    t.setTextSize(16);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(INK);
    t.setSingleLine(true);
    texts.addView(t);
    TextView sub = new TextView(host);
    sub.setText(subtitle);
    sub.setTextSize(13);
    sub.setTextColor(SUBTEXT);
    sub.setSingleLine(true);
    texts.addView(sub);
    LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    textLp.setMargins(host.dp(12), 0, 0, 0);
    row.addView(texts, textLp);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    parent.addView(row, lp);
}
void infoRow(LinearLayout parent, int icon, String title,
                     String subtitle) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
    row.setMinimumHeight(host.dp(56));
    row.setBackground(rounded(MANTLE, 14, SURFACE0));
    row.setContentDescription(title + ". " + subtitle);
    IconView iv = new IconView(host, icon, null);
    iv.scale = 0.92f;
    iv.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(iv, new LinearLayout.LayoutParams(host.dp(30), host.dp(30)));
    LinearLayout texts = new LinearLayout(host);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = new TextView(host);
    t.setText(title);
    t.setTextSize(16);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(INK);
    t.setSingleLine(true);
    texts.addView(t);
    TextView sub = new TextView(host);
    sub.setText(subtitle);
    sub.setTextSize(13);
    sub.setTextColor(SUBTEXT);
    sub.setLineSpacing(0, 1.15f);
    texts.addView(sub);
    LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    textLp.setMargins(host.dp(12), 0, 0, 0);
    row.addView(texts, textLp);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    parent.addView(row, lp);
}
void subLabel(LinearLayout parent, String text) {
    TextView t = new TextView(host);
    t.setText(text);
    t.setTextSize(14);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(INK);
    t.setPadding(host.dp(20), host.dp(10), host.dp(20), host.dp(2));
    parent.addView(t);
}
void helperText(LinearLayout parent, String text) {
    TextView t = new TextView(host);
    t.setText(text);
    t.setTextSize(13);
    t.setTextColor(SUBTEXT);
    t.setPadding(host.dp(20), host.dp(3), host.dp(20), host.dp(2));
    parent.addView(t);
}
/** Subtle version line at the bottom of Settings/Help. */
void versionFooter(LinearLayout parent) {
    String label;
    try {
        android.content.pm.PackageInfo info = host.getPackageManager()
                .getPackageInfo(host.getPackageName(), 0);
        long code = android.os.Build.VERSION.SDK_INT >= 28
                ? info.getLongVersionCode() : info.versionCode;
        label = AppVersion.label(info.versionName, code);
    } catch (Exception e) {
        label = AppVersion.label(null, 0);
    }
    TextView t = new TextView(host);
    t.setText(label);
    t.setTextSize(12);
    t.setTextColor(SUBTEXT);
    t.setGravity(Gravity.CENTER);
    t.setPadding(host.dp(20), host.dp(18), host.dp(20), host.dp(2));
    t.setContentDescription("App version " + label);
    parent.addView(t);
}
void closeFooter(LinearLayout parent,
                         final AlertDialog[] holder) {
    TextView close = new TextView(host);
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
            LinearLayout.LayoutParams.MATCH_PARENT, host.dp(50));
    lp.setMargins(host.dp(16), host.dp(18), host.dp(16), host.dp(4));
    parent.addView(close, lp);
}
void topCloseRow(LinearLayout parent,
                         final AlertDialog[] holder) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.END);
    row.setPadding(host.dp(8), host.dp(6), host.dp(8), 0);
    IconView x = new IconView(host, IconView.CLOSE, null);
    x.scale = 0.95f;
    x.setContentDescription("Close");
    x.setClickable(true);
    x.setFocusable(true);
    x.setBackgroundResource(
            android.R.drawable.list_selector_background);
    x.setOnClickListener(v -> {
        if (holder[0] != null) holder[0].dismiss();
    });
    row.addView(x, new LinearLayout.LayoutParams(host.dp(44), host.dp(44)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(0, 0, 0, host.dp(-20)); // overlap brand padding
    parent.addView(row, lp);
}
void choiceRow(LinearLayout parent, String[] labels,
                       int selected, final Choice choice) {
    int longest = 1;
    for (String label : labels)
        longest = Math.max(longest, label.length());
    float fontScale = host.getResources().getConfiguration().fontScale;
    if (fontScale <= 0) fontScale = 1f;
    // Conservative sheet width estimate (dialog margins +
    // row padding + chip margins), font-scale adjusted so
    // large system fonts wrap instead of squeezing.
    int sheetDp = Math.min(host.layout.widthDp - 32, 560);
    int avail = Math.round((sheetDp - 38) / fontScale);
    UiSpec.ChipLayout cl = UiSpec.chipLayout(avail, labels.length,
            longest);
    final TextView[] chips = new TextView[labels.length];
    for (int r = 0; r < cl.rows; r++) {
        LinearLayout row = new LinearLayout(host);
        row.setPadding(host.dp(16), r == 0 ? host.dp(2) : host.dp(6), host.dp(16), host.dp(2));
        for (int c = 0; c < cl.columns; c++) {
            final int pos = r * cl.columns + c;
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0,
                            host.dp(cl.chipHeightDp), 1f);
            lp.setMargins(host.dp(3), 0, host.dp(3), 0);
            if (pos >= labels.length) {
                // Spacer keeps last-row chips the same width
                // as the rows above (clean grid, no stretch).
                row.addView(new View(host), lp);
                continue;
            }
            TextView chip = new TextView(host);
            chip.setText(labels[pos]);
            chip.setTextSize(cl.textSp);
            chip.setSingleLine(true);
            chip.setEllipsize(null);
            chip.setIncludeFontPadding(false);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(host.dp(4), 0, host.dp(4), 0);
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
/** Mode selector: Daily | Campaign | + (Endless). */
void modeSelectorRow(LinearLayout parent, int selected,
                     final Choice choice) {
    String[] labels = {"Daily", "Campaign", "+"};
    String[] descs = {"Daily", "Campaign",
            "Endless, random grid, no stats"};
    LinearLayout row = new LinearLayout(host);
    // v1.38: baseline alignment shifted chips vertically
    // (15sp labels vs 22sp +), clipping bottoms. Equal
    // fixed heights, no baseline alignment, real padding.
    row.setBaselineAligned(false);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(16), host.dp(6), host.dp(16), host.dp(6));
    final TextView[] chips = new TextView[3];
    for (int pos = 0; pos < 3; pos++) {
        final int p = pos;
        TextView chip = new TextView(host);
        chip.setText(labels[pos]);
        chip.setTextSize(pos == 2 ? 22 : 15);
        chip.setSingleLine(true);
        chip.setIncludeFontPadding(false);
        chip.setGravity(Gravity.CENTER);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setContentDescription(descs[pos]
                + (pos == selected ? ", selected" : ""));
        boolean sel = pos == selected;
        chip.setBackground(sel
                ? cardBg(BLUE, 0xFFA6C0F5, 12, 0)
                : cardBg(SURFACE0, SURFACE1, 12, SURFACE1));
        chip.setTextColor(sel ? CRUST : INK);
        if (sel || pos == 2)
            chip.setTypeface(Typeface.DEFAULT_BOLD);
        chips[pos] = chip;
        chip.setOnClickListener(v -> choice.onChoice(p));
        chip.setMinHeight(host.dp(52));
        LinearLayout.LayoutParams lp = pos == 2
                ? new LinearLayout.LayoutParams(host.dp(56),
                        host.dp(52))
                : new LinearLayout.LayoutParams(0, host.dp(52),
                        pos == 1 ? 1.25f : 1f);
        lp.setMargins(host.dp(3), 0, host.dp(3), 0);
        row.addView(chip, lp);
    }
    parent.addView(row);
}
LinearLayout sheetColumn() {
    LinearLayout col = new LinearLayout(host);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setBackgroundColor(BG);
    col.setPadding(0, 0, 0, host.dp(14));
    return col;
}
ScrollView sheetScroll(LinearLayout col) {
    ScrollView scroll = new ScrollView(host);
    scroll.setBackgroundColor(BG);
    scroll.setClipToPadding(false);
    scroll.setFillViewport(true);
    scroll.addView(col);
    return scroll;
}
void showGameSheet() {
    if (host.finishing) return; // cascade lands first
    final LinearLayout col = sheetColumn();
    final AlertDialog[] holder = new AlertDialog[1];
    topCloseRow(col, holder);
    String head = host.dailyMode
            ? "Daily \u00B7 " + host.dailyDateInt / 10000 + "-"
              + String.format(java.util.Locale.US, "%02d-%02d",
                    host.dailyDateInt / 100 % 100, host.dailyDateInt % 100)
              + " \u00B7 streak " + host.effectiveDailyStreak()
: host.campaignMode ? "Campaign \u00B7 Level "+host.campaignLevel+" / "+Campaign.TOTAL_LEVELS+" \u00B7 "+Campaign.starsLabel(host.campaignStars[host.campaignLevel])
            : "Endless \u00B7 random, no stats";
    col.addView(brandHeader(head));

    col.addView(sectionLabel("MODE"));
    // Daily left, Campaign centre, Endless as a + button
    // right (v1.36): the two tracked modes front and centre,
    // Endless is just "deal me a random grid".
    modeSelectorRow(col,
            host.dailyMode ? 0 : host.campaignMode ? 1 : 2, pos -> {
                if (holder[0] != null) holder[0].dismiss();
                if (pos == 0 && !host.dailyMode) host.loadDaily(false);
                else if (pos == 1 && !host.campaignMode) host.loadCampaign(host.campaignLevel,false);
                else if (pos == 2 && (host.dailyMode||host.campaignMode)) host.loadLevel(host.level, false);
            });

    col.addView(sectionLabel("BOARD"));
    if (host.dailyMode && host.boardSolved) {
        statusCard(col, IconView.LOCK, "Daily solved \u2014 locked",
                "Final board until tomorrow \u00B7 streak "
                + host.effectiveDailyStreak());
    }
    if (!host.dailyMode) {
        if (GameState.manualRestartAvailable(host.dailyMode)) {
            actionRow(col, IconView.RESTART, "Restart this board",
                    "Same board \u00B7 hearts refilled", v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        host.restart();
                    });
        }
    }
    if (!host.boardDone) {
        actionRow(col,
                host.manualPaused ? IconView.PLAY : IconView.PAUSE,
                host.manualPaused ? "Resume" : "Pause",
                host.manualPaused ? "Back to the board"
                        : "Clock holds \u00B7 board hidden", v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    host.setManualPaused(!host.manualPaused);
                });
    }
    if (host.puzzle != null && host.boardSolved) {
        actionRow(col, IconView.STATS, "View result",
                "Time, hearts & streak", v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    host.statsSheets.showCompletion();
                });
        actionRow(col, IconView.SHARE, "Share result",
                "Copy or send your result", v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    host.statsSheets.shareResult(host.statsSheets.shareText(host.attempt.isClean()));
                });
    }

    if (!host.dailyMode && !host.campaignMode) {
        // New-grid staging (v1.20): chips only stage size +
        // difficulty; the current host.board is untouched until
        // Create applies both and deals. Closing the sheet
        // discards the staged selection.
        final int curSize = host.puzzle != null ? host.puzzle.n
                : Puzzle.sizeForLevel(host.level);
        final int curDiff = host.diffPref;
        final int[] staged = {curSize, curDiff};
        final String[] diffNames = {"Any", "Easy", "Medium",
                "Hard", "Expert", "Master", "Extreme"};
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
                        "8\u00D78", "9\u00D79", "10\u00D710"},
                curSize - 5, pos -> {
                    staged[0] = pos + 5;
                    refreshCreate.run();
                });
        col.addView(sectionLabel("NEW PUZZLE \u00B7 DIFFICULTY"));
        choiceRow(col,
                new String[]{"Any", "Easy", "Med", "Hard",
                        "Expert", "Master", "Extreme"},
                curDiff, pos -> {
                    staged[1] = pos;
                    refreshCreate.run();
                });
        helperText(col, "Pick size and difficulty, then Create. "
                + "Nothing changes until you do.");
        LinearLayout createRow = new LinearLayout(host);
        createRow.setPadding(host.dp(16), host.dp(6), host.dp(16), host.dp(2));
        createBtn[0] = host.statsSheets.completionButton("", true, v -> {
            if (holder[0] != null) holder[0].dismiss();
            int target = UiSpec.newGridTargetLevel(host.level,
                    curSize, staged[0], curDiff, staged[1]);
            host.loadLevel(target, true, staged[1]);
        });
        LinearLayout.LayoutParams createLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        host.dp(52));
        createBtn[0].setLayoutParams(createLp);
        createRow.addView(createBtn[0]);
        col.addView(createRow);
        refreshCreate.run();
    }
    if (host.campaignMode) {
        col.addView(sectionLabel("CAMPAIGN LEVEL"));
        helperText(col,"Level "+host.campaignLevel+" of "+Campaign.TOTAL_LEVELS+" \u00B7 unlocked to "+host.campaignUnlocked+" \u00B7 stars "+Campaign.starsLabel(host.campaignStars[host.campaignLevel])+" \u00B7 total "+Campaign.totalStars(host.campaignStars)+" / "+(3*Campaign.TOTAL_LEVELS)+" \u00B7 attempts "+host.campaignAttempts[host.campaignLevel]+(host.campaignBestMs[host.campaignLevel]>0?" \u00B7 best "+(host.campaignBestMs[host.campaignLevel]/1000)+"s":""));
        if (host.campaignStars[host.campaignLevel]>0) actionRow(col,IconView.RESTART,"Replay level","Best stars/time kept \u00B7 only improves",v->{if(holder[0]!=null)holder[0].dismiss();host.restart();});
        helperText(col,"Jump to an unlocked level:");
        campaignLevelGrid(col, holder);
    }
    closeFooter(col, holder);
    holder[0] = host.showPausedDialog(new AlertDialog.Builder(host)
            .setView(sheetScroll(col)));
}
void campaignLevelGrid(LinearLayout col, AlertDialog[] holder) {
    final int cols = 5;
    LinearLayout row = null;
    for (int lvl = 1; lvl <= host.campaignUnlocked; lvl++) {
        if ((lvl - 1) % cols == 0) {
            row = new LinearLayout(host);
            row.setPadding(host.dp(16), host.dp(3), host.dp(16), host.dp(3));
            col.addView(row);
        }
        final int target = lvl;
        boolean current = lvl == host.campaignLevel;
        TextView b = new TextView(host);
        b.setText(String.valueOf(lvl));
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(current ? CRUST : INK);
        b.setBackground(rounded(current ? BLUE : MANTLE, 10, SURFACE0));
        b.setClickable(true); b.setFocusable(true);
        b.setContentDescription("Campaign level " + lvl
                + (host.campaignStars[lvl] > 0 ? ", completed, "
                        + Campaign.starsLabel(host.campaignStars[lvl]) : "")
                + (current ? ", current" : ""));
        b.setOnClickListener(v -> jumpCampaign(target, holder));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, host.dp(44), 1f);
        lp.setMargins(host.dp(3), 0, host.dp(3), 0);
        row.addView(b, lp);
    }
}
void jumpCampaign(int target, AlertDialog[] holder) {
    if (target == host.campaignLevel) return;
    boolean unfinished = !host.boardDone && host.attempt.started();
    if (!unfinished) {
        if (holder[0] != null) holder[0].dismiss();
        host.loadCampaign(target, false);
        return;
    }
    host.showPausedDialog(new AlertDialog.Builder(host)
            .setTitle("Unfinished game")
            .setMessage("Jump to Level " + target + "? Progress on Level "
                    + host.campaignLevel + " will be lost.")
            .setNegativeButton("Stay", null)
            .setPositiveButton("Jump anyway", (d, w) -> {
                if (holder[0] != null) holder[0].dismiss();
                host.loadCampaign(target, true);
            }));
}

void showHelp() {
    if (host.finishing) return; // cascade lands first
    final LinearLayout col = sheetColumn();
    final AlertDialog[] holder = new AlertDialog[1];
    topCloseRow(col, holder);
    col.addView(brandHeader("How to play"));

    col.addView(sectionLabel("THE GOAL"));
    LinearLayout diagramCard = new LinearLayout(host);
    diagramCard.setOrientation(LinearLayout.VERTICAL);
    diagramCard.setGravity(Gravity.CENTER_HORIZONTAL);
    diagramCard.setPadding(host.dp(16), host.dp(14), host.dp(16), host.dp(10));
    diagramCard.setBackground(rounded(MANTLE, 14, SURFACE0));
    HelpDiagramView diagram = new HelpDiagramView(host);
    diagram.setContentDescription("Example board: one Mate placed, "
            + "faint X marks on its row, column, colour region and "
            + "touching squares, one bold manual X, one draft ghost");
    int diagramDp = Math.min(240, Math.max(180,
            host.layout.widthDp - 120));
    diagramCard.addView(diagram, new LinearLayout.LayoutParams(
            host.dp(diagramDp), host.dp(diagramDp)));
    TextView caption = new TextView(host);
    caption.setText("One Mate per row, column & colour. "
            + "Mates never touch \u2014 not even diagonally.");
    caption.setTextSize(14);
    caption.setTypeface(Typeface.DEFAULT_BOLD);
    caption.setTextColor(INK);
    caption.setGravity(Gravity.CENTER);
    caption.setPadding(0, host.dp(10), 0, host.dp(2));
    diagramCard.addView(caption);
    TextView legend = new TextView(host);
    legend.setText("Faint \u2715 = auto-eliminated by the Mate \u00B7 "
            + "bold \u2715 = your mark \u00B7 faded Mate = draft ghost");
    legend.setTextSize(12);
    legend.setTextColor(SUBTEXT);
    legend.setGravity(Gravity.CENTER);
    diagramCard.addView(legend);
    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    cardLp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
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
            "Flame shows current mode streak: Daily consecutive "
            + "days; Campaign and Endless any solve +1. Abandon "
            + "or restart after first Mate breaks that mode only.");

    col.addView(sectionLabel("RECORDS"));
    infoRow(col, IconView.STATS, "Personal bests",
            "Your fastest solve for each board size \u00D7 "
            + "grade, Daily and Campaign together \u2014 the "
            + "full grids live in Stats \u2192 Records. "
            + "Historical Zen records stay separate from Normal; "
            + "Zen is now Endless-only. Finish it solves count too, "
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
            + "\u00B7 8\u00D78: 3 \u00B7 9\u00D79: 3 \u00B7 10\u00D710: 3. The Draft "
            + "button badge and chip show count/limit (this board: "
            + host.draftCountLabel() + "). Removing or clearing a ghost "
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
            {"Extreme", "repeated contradiction, longer chains"},
    };
    for (int g = 1; g <= 6; g++) {
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(16), host.dp(3), host.dp(16), host.dp(3));
        TextView pill = new TextView(host);
        pill.setText(grades[g - 1][0]);
        pill.setTextSize(12);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setTextColor(CRUST);
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setBackground(rounded(gradeColor(g), 10, 0));
        row.addView(pill, new LinearLayout.LayoutParams(
                host.dp(76), host.dp(28)));
        TextView desc = new TextView(host);
        desc.setText(grades[g - 1][1]);
        desc.setTextSize(14);
        desc.setTextColor(INK);
        desc.setSingleLine(true);
        LinearLayout.LayoutParams descLp =
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        descLp.setMargins(host.dp(12), 0, 0, 0);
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
    versionFooter(col);
    closeFooter(col, holder);
    holder[0] = host.showPausedDialog(new AlertDialog.Builder(host)
            .setView(sheetScroll(col)));
}
void showSettings() {
    if (host.finishing) return; // cascade lands first
    final LinearLayout col = sheetColumn();
    final AlertDialog[] holder = new AlertDialog[1];
    Runnable[] fill = new Runnable[1];
    fill[0] = () -> {
        col.removeAllViews();
        col.addView(brandHeader("Settings"));

        col.addView(sectionLabel("ZEN MODE \u00B7 ENDLESS ONLY"));
        if (!ZenPolicy.allowed(host.dailyMode, host.campaignMode)) {
            helperText(col, "Zen is available in Endless only. "
                    + "Daily and Campaign always use hearts, "
                    + "the hint budget and timer pressure.");
        } else choiceRow(col, new String[]{"Off", "On"}, host.zen ? 1 : 0, pos -> {
            host.endlessZen = pos == 1;
            host.zen = host.endlessZen;
            // Zen touching this host.attempt makes its record a
            // Zen record, even if toggled back off (v1.17).
            if (host.zen && !host.boardDone) host.attempt.zenUsed = true;
            host.save();
            // Toggling Zen pauses/resumes the countdown in place;
            // elapsed and remaining are preserved, never reset.
            host.updateStatus();
            fill[0].run();
        });
        if (ZenPolicy.allowed(host.dailyMode, host.campaignMode))
            helperText(col, "Endless only: no hearts, unlimited hints, "
                    + "no timer pressure.");

        col.addView(sectionLabel("TIMER"));
        choiceRow(col, new String[]{"Soft par", "Hard limit", "Strike"},
                host.timerMode, pos -> {
                    if (pos == host.timerMode) return;
                    host.timerMode = pos;
                    host.save();
                    host.updateStatus(); // mode change preserves the clock
                    fill[0].run();
                });
        helperText(col, "Soft par just notes it \u00B7 Hard limit "
                + "restarts \u00B7 Strike costs a heart.");

        col.addView(sectionLabel("SCREEN"));
        subLabel(col, "Keep screen awake");
        choiceRow(col, new String[]{"Off", "On"},
                host.keepScreenAwake ? 1 : 0, pos -> {
                    host.keepScreenAwake = pos == 1;
                    host.save();
                    // Applies immediately, this sheet included:
                    // on stops the dimming now, off hands the
                    // screen back to the system timeout now.
                    host.applyKeepScreenAwake();
                    fill[0].run();
                });
        helperText(col, "On (default): the screen won't dim "
                + "while Matedoku is in front. Off: normal "
                + "system screen timeout.");

        col.addView(sectionLabel("FINISH IT"));
        subLabel(col, "Finish it button");
        choiceRow(col, new String[]{"Off", "On"},
                host.finishEnabled ? 1 : 0, pos -> {
                    host.finishEnabled = pos == 1;
                    host.save();
                    host.refreshFinishButton();
                    fill[0].run();
                });
        helperText(col, "On (default): when every remaining "
                + "Mate is a forced single, a Finish it button "
                + "places them for you \u2014 no heart cost, but "
                + "the solve is marked autofinished; clean "
                + "depends only on hearts and hints.");

        col.addView(sectionLabel("DRAFT"));
        subLabel(col, "Allow Draft");
        choiceRow(col, new String[]{"Off", "On"}, host.draftEnabled ? 1 : 0,
                pos -> {
                    host.draftEnabled = pos == 1;
                    host.save();
                    if (!host.draftEnabled) {
                        host.draftMode = false;
                        host.clearDrafts(false);
                    }
                    host.updateDraftUi();
                    host.persistGameState();
                    fill[0].run();
                });
        // Explanatory limit line: the full size table plus
        // this host.board's live count/limit. No mode selector —
        // the cap is concurrent only (see DraftLimit).
        helperText(col, "Ghost limit at once by board size: "
                + "5\u00D75: 1 \u00B7 6\u00D76: 2 \u00B7 7\u00D77: 2 "
                + "\u00B7 8\u00D78: 3 \u00B7 9\u00D79: 3 \u00B7 10\u00D710: 3. "
                + "This board: " + host.draftCountLabel() + " ghosts. "
                + "Removing or clearing a ghost frees its slot.");
        subLabel(col, "Double-tap exits Draft");
        choiceRow(col, new String[]{"Off", "On"},
                host.doubleTapDraftExit ? 1 : 0, pos -> {
                    host.doubleTapDraftExit = pos == 1;
                    host.save();
                    host.persistGameState();
                    fill[0].run();
                });
        helperText(col, "On (default): in Draft, double-tap "
                + "anywhere to leave Draft and clear every ghost "
                + "\u2014 no Mate is placed, no heart costs. Off: "
                + "double-taps just toggle ghosts and stay in "
                + "Draft. Tap Draft again with ghosts showing to "
                + "clear them and stay in Draft; tap again with "
                + "none to exit. Long-press Draft also clears.");

        col.addView(sectionLabel("PROGRESS BACKUP"));
        actionRow(col, IconView.SHARE, "Export progress\u2026",
                "Save a backup file \u00B7 restore after reinstall",
                v -> host.exportProgress());
        actionRow(col, IconView.SHARE, "Import progress\u2026",
                "Restore from a backup file \u00B7 replaces current",
                v -> host.importProgress());
        col.addView(sectionLabel("STATS"));
        actionRow(col, IconView.TRASH, "Reset stats\u2026",
                "Wipes stats only \u00B7 board & settings kept",
                0xFFFF8A8A, v -> host.statsSheets.confirmResetStats());
        versionFooter(col);
        closeFooter(col, holder);
    };
    fill[0].run();
    holder[0] = host.showPausedDialog(new AlertDialog.Builder(host)
            .setView(sheetScroll(col)));
}
}
