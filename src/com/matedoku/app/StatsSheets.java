package com.matedoku.app;

import static com.matedoku.app.Theme.*;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;
import android.content.SharedPreferences;

/**
 * Completion sheet, stats dashboard (records grids, mastery bars,
 * history), share text and stats reset. Reads/writes through the
 * host activity; sheet kit via host.sheets. Extracted from
 * MainActivity (v1.22 refactor).
 */
final class StatsSheets {
    private final MainActivity host;
    StatsSheets(MainActivity host) { this.host = host; }

LinearLayout resultRow(String label, String value) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(20), host.dp(7), host.dp(20), host.dp(7));
    TextView l = new TextView(host);
    l.setText(label);
    l.setTextSize(14);
    l.setTextColor(SUBTEXT);
    row.addView(l, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    TextView v = new TextView(host);
    v.setText(value);
    v.setTextSize(15);
    v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setTextColor(INK);
    row.addView(v);
    return row;
}
TextView completionButton(String label, boolean primary,
                                  View.OnClickListener listener) {
    TextView b = new TextView(host);
    b.setText(label);
    b.setTextSize(15);
    b.setGravity(Gravity.CENTER);
    b.setSingleLine(true);
    b.setIncludeFontPadding(false);
    b.setPadding(host.dp(6), 0, host.dp(6), 0);
    b.setClickable(true);
    b.setFocusable(true);
    b.setContentDescription(label);
    b.setBackground(primary
            ? host.sheets.cardBg(BLUE, 0xFFA6C0F5, 14, 0)
            : host.sheets.cardBg(SURFACE0, SURFACE1, 14, SURFACE1));
    b.setTextColor(primary ? CRUST : INK);
    if (primary) b.setTypeface(Typeface.DEFAULT_BOLD);
    b.setOnClickListener(listener);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, host.dp(52), 1f);
    lp.setMargins(host.dp(4), 0, host.dp(4), 0);
    b.setLayoutParams(lp);
    return b;
}
void showCompletion() {
    if (host.puzzle == null) return;
    boolean clean = host.attempt.isClean();
    int grade = host.puzzle.grade();
    LinearLayout col = host.sheets.sheetColumn();
    String head = host.dailyMode
            ? "Daily · " + host.dailyDateInt / 10000 + "-"
              + String.format(java.util.Locale.US, "%02d-%02d",
                    host.dailyDateInt / 100 % 100, host.dailyDateInt % 100)
            : "Endless · "
              + host.puzzle.n + "×" + host.puzzle.n;
    col.addView(host.sheets.brandHeader(head));

    TextView headline = new TextView(host);
    headline.setText(host.dailyMode ? "Daily solved!" : host.campaignMode ? "Level "+host.campaignLevel+" solved! "+Campaign.starsLabel(host.campaignStars[host.campaignLevel]) : "Solved!");
    headline.setTextSize(26);
    headline.setTypeface(Typeface.DEFAULT_BOLD);
    headline.setTextColor(INK);
    headline.setGravity(Gravity.CENTER);
    headline.setPadding(0, host.dp(8), 0, host.dp(2));
    col.addView(headline);
    TextView sub = host.sheets.sheetText(clean && host.attempt.autofinished
            ? "✨ Clean solve — no hearts, no hints! "
                    + "⚓ Autofinished the forced endgame."
            : host.attempt.autofinished
            ? "⚓ Autofinished — the last forced Mates were "
                    + "placed for you."
            : clean
            ? "✨ Clean solve — no hearts, no hints!"
            : "Every Mate found his spot. Nicely done, Captain.");
    sub.setGravity(Gravity.CENTER);
    col.addView(sub);

    // grade pill + size, centred
    LinearLayout pillRow = new LinearLayout(host);
    pillRow.setGravity(Gravity.CENTER);
    pillRow.setPadding(0, host.dp(10), 0, host.dp(4));
    TextView pill = new TextView(host);
    pill.setText(UiSpec.gradeShort(grade) + " · "
            + Puzzle.gradeDescriptor(grade));
    pill.setTextSize(12);
    pill.setTypeface(Typeface.DEFAULT_BOLD);
    pill.setTextColor(CRUST);
    pill.setPadding(host.dp(12), host.dp(5), host.dp(12), host.dp(5));
    GradientDrawable pillBg = new GradientDrawable();
    pillBg.setCornerRadius(host.dp(12));
    pillBg.setColor(gradeColor(grade));
    pill.setBackground(pillBg);
    pillRow.addView(pill);
    col.addView(pillRow);

    // Big elapsed time. The info-bar clock counts DOWN to par,
    // so spell out both numbers here: elapsed 1:48 with par
    // 5:30 is the same host.state as 3:42 left on the host.board clock.
    long elapsed = host.timer.elapsedMs, par = Math.max(1, host.timer.parMs);
    TextView bigTime = new TextView(host);
    bigTime.setText(fmtTime(elapsed));
    bigTime.setTextSize(44);
    bigTime.setTypeface(Typeface.DEFAULT_BOLD);
    bigTime.setTextColor(INK);
    bigTime.setGravity(Gravity.CENTER);
    bigTime.setIncludeFontPadding(false);
    bigTime.setPadding(0, host.dp(10), 0, 0);
    col.addView(bigTime);
    TextView deltaText = new TextView(host);
    deltaText.setText(elapsed <= par
            ? fmtTime(par - elapsed) + " left under par \u00B7 par "
                    + fmtTime(par)
            : fmtTime(elapsed - par) + " over par \u00B7 par "
                    + fmtTime(par));
    deltaText.setTextSize(14);
    deltaText.setTextColor(elapsed <= par ? 0xFFA6D189 : 0xFFEF9F76);
    deltaText.setGravity(Gravity.CENTER);
    deltaText.setPadding(0, host.dp(2), 0, host.dp(4));
    col.addView(deltaText);
    addRecordStrip(col, grade, elapsed);

    // time vs par bar
    col.addView(host.sheets.sectionLabel("TIME VS PAR"));
    LinearLayout bar = new LinearLayout(host);
    GradientDrawable barBg = new GradientDrawable();
    barBg.setCornerRadius(host.dp(7));
    barBg.setColor(SURFACE0);
    bar.setBackground(barBg);
    float frac = Math.min(1f, (float) elapsed / Math.max(elapsed, par));
    View fill = new View(host);
    GradientDrawable fillBg = new GradientDrawable();
    fillBg.setCornerRadius(host.dp(7));
    fillBg.setColor(elapsed <= par ? 0xFFA6D189 : 0xFFEF9F76);
    fill.setBackground(fillBg);
    bar.addView(fill, new LinearLayout.LayoutParams(0, host.dp(14),
            Math.max(0.02f, frac)));
    bar.addView(new View(host), new LinearLayout.LayoutParams(0, host.dp(14),
            Math.max(0.001f, 1f - frac)));
    LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    barLp.setMargins(host.dp(20), host.dp(2), host.dp(20), host.dp(4));
    col.addView(bar, barLp);
    col.addView(resultRow("Elapsed " + fmtTime(elapsed),
            "par " + fmtTime(par)));

    // headline cards: host.hearts / hints / streak / solved total
    int streak = host.modeStreak();
    statCardRow(col,
            statCard(IconView.HEART, 0xFFE78284,
                    host.zen ? "\u221E" : host.hearts + "/3", "HEARTS LEFT",
                    host.attempt.heartsLost + " lost"),
            statCard(IconView.HINT, YELLOW,
                    String.valueOf(host.attempt.hints), "HINTS",
                    clean && host.attempt.autofinished
                            ? "clean · autofinished"
                            : host.attempt.autofinished ? "autofinished"
                            : clean ? "clean solve \u2728"
                            : "this board"));
    statCardRow(col,
            statCard(IconView.FLAME, 0xFFEF9F76,
                    String.valueOf(streak),
                    ModeStreaks.label(host.dailyMode,host.campaignMode).toUpperCase(),
                    "best " + host.modeBestStreak()),
            statCard(IconView.STATS, 0,
                    String.valueOf(host.stats.totalSolved()),
                    "SOLVED TOTAL",
                    host.dailyMode ? "next daily tomorrow"
                            : "keep going, Captain"));

    final AlertDialog[] holder = new AlertDialog[1];
    LinearLayout actions = new LinearLayout(host);
    actions.setPadding(host.dp(16), host.dp(16), host.dp(16), host.dp(6));
    final String share = shareText(clean);
    actions.addView(completionButton("Share", false, v -> {
        if (holder[0] != null) holder[0].dismiss();
        shareResult(share);
    }));
    if (host.dailyMode) {
        actions.addView(completionButton("Endless", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
            host.loadLevel(host.level, false);
        }));
        actions.addView(completionButton("Done", true, v -> {
            if (holder[0] != null) holder[0].dismiss();
        }));
    } else {
        actions.addView(completionButton("Done", false, v -> {
            if (holder[0] != null) holder[0].dismiss();
        }));
        actions.addView(completionButton(host.campaignMode?"Next level":"New puzzle", true, v -> {
            if (holder[0] != null) holder[0].dismiss();
            if(host.campaignMode)host.loadCampaign(Math.min(Campaign.TOTAL_LEVELS,host.campaignLevel+1),false);
            else host.loadLevel(host.level + 1);
        }));
    }
    col.addView(actions);
    holder[0] = host.showPausedDialog(new AlertDialog.Builder(host)
            .setView(host.sheets.sheetScroll(col))
            .setCancelable(false));
}
void confirmResetStats() {
    AlertDialog dialog = host.showPausedDialog(new AlertDialog.Builder(host)
            .setTitle("Reset stats?")
            .setMessage("This permanently wipes your local Matedoku stats:\n"
                    + "• Board records, personal bests and history\n"
                    + "• Aggregates, mastery, and time-vs-par\n"
                    + "• Solve and daily streaks\n"
                    + "• Milestones and solved totals\n\n"
                    + "Kept: current board and settings. Campaign progress wiped.\n\n"
                    + "This cannot be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset stats", (d, w) -> resetStats()));
    Button destructive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    if (destructive != null) destructive.setTextColor(0xFFFF8A8A);
    Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
    if (cancel != null) cancel.requestFocus(); // safe default
}
void resetStats() {
    host.stats.reset();
    host.personalBests.reset();
    host.recordOutcome = null;
    host.completed = 0;
    host.endlessRng.reset(new java.security.SecureRandom().nextLong()); host.store.persistEndlessRng();
    host.campaignLevel=1;host.campaignUnlocked=1;host.campaignStars=new int[Campaign.TOTAL_LEVELS+1];host.store.persistCampaign();{android.content.SharedPreferences.Editor e=host.prefs.edit().remove("savedCampaign"); for(String k:new java.util.ArrayList<>(host.prefs.getAll().keySet())) if(k.startsWith("savedCampaign_")) e.remove(k); e.apply();}
    SharedPreferences.Editor editor = host.prefs.edit();
    for (String key : Stats.RESET_PREF_KEYS) editor.remove(key);
    // Store an explicit empty aggregate (rather than leaving the key
    // absent) so the pre-v1.4 legacy migration can never re-seed it.
    editor.putString("statsAgg", host.stats.encode())
            .putString(PersonalBests.PREF_KEY,
                    host.personalBests.encode())
            .putInt("completed", 0);
    editor.commit();

    // The current host.board stays playable. If its host.attempt has not been
    // recorded yet, start its host.stats accounting from the reset point
    // so pre-reset host.hearts/hints/time do not resurrect in new host.stats.
    if (!host.attempt.recorded) {
        host.attempt.reset(); // host.hint budget refills with the host.attempt
        host.clearHintLadder();
        host.boardRestarts = 0;
        host.timer.clearElapsed();
    }
    // Stats reset is the one exception to the daily lock: a
    // solved daily (current or saved) reopens for a fresh host.attempt.
    GameState savedDaily = host.store.savedSnapshot("savedDaily");
    if (savedDaily != null && savedDaily.boardSolved)
        host.prefs.edit().remove("savedDaily").apply();
    host.updateStatus();
    host.board.invalidate();
    Toast.makeText(host, "📊 Stats reset — fresh logbook, Captain",
            Toast.LENGTH_SHORT).show();
    if (host.dailyMode && host.boardSolved) host.loadDaily(false);
    else host.persistGameState();
}
static String fmtTime(long ms) {
    long sec = ms / 1000;
    return String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60);
}
static String fmtDate(long ts) {
    return ts == 0 ? "—" : new java.text.SimpleDateFormat("yyyy-MM-dd",
            java.util.Locale.US).format(new java.util.Date(ts));
}
static String fmtShortDate(long ts) {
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
void addRecordStrip(LinearLayout col, int grade,
                            long elapsed) {
    PersonalBests.Outcome o = host.recordOutcome;
    if (o == null || o.size != host.puzzle.n || o.grade != grade
            || o.timeMs / 1000 != elapsed / 1000) {
        PersonalBests.Entry best = host.personalBests.get(
                host.puzzle.n, grade, host.attempt.zenUsed);
        o = new PersonalBests.Outcome(
                PersonalBests.OUTCOME_NONE,
                host.puzzle.n, grade, host.attempt.zenUsed,
                host.attempt.autofinished, elapsed, 0,
                host.attempt.isClean() && host.boardRestarts == 0,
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
    LinearLayout card = new LinearLayout(host);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setGravity(Gravity.CENTER_HORIZONTAL);
    card.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
    card.setBackground(host.sheets.rounded(MANTLE, 14, stroke));
    card.setContentDescription(title + ". " + detail);
    TextView t = new TextView(host);
    t.setText(title);
    t.setTextSize(15);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setTextColor(INK);
    t.setGravity(Gravity.CENTER);
    card.addView(t);
    TextView d = new TextView(host);
    d.setText(detail);
    d.setTextSize(13);
    d.setTextColor(SUBTEXT);
    d.setGravity(Gravity.CENTER);
    d.setPadding(0, host.dp(2), 0, 0);
    card.addView(d);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    lp.setMargins(host.dp(16), host.dp(8), host.dp(16), host.dp(4));
    col.addView(card, lp);
}
void addRecordsSection(LinearLayout col) {
    col.addView(host.sheets.sectionLabel("RECORDS \u2014 PERSONAL BESTS"));
    host.sheets.helperText(col, "Fastest solve per size \u00D7 grade \u00B7 "
            + "Daily + Campaign \u00B7 Normal and Zen separate.");
    addRecordsGrid(col, false);
    addRecordsGrid(col, true);
}
void addRecordsGrid(LinearLayout col, boolean zen) {
    String mode = PersonalBests.modeName(zen);
    TextView head = new TextView(host);
    head.setText(zen ? "\uD83E\uDDD8 ZEN RECORDS" : "\u2693 NORMAL RECORDS");
    head.setTextSize(14);
    head.setTypeface(Typeface.DEFAULT_BOLD);
    head.setTextColor(INK);
    head.setPadding(host.dp(20), host.dp(12), host.dp(20), host.dp(2));
    col.addView(head);
    PersonalBests.Entry overall =
            host.personalBests.fastestOverall(zen);
    host.sheets.helperText(col, zen
            ? "Boards Zen touched at any point land here."
            : "Finish it counts here, badged autofinished.");
    host.sheets.helperText(col, overall == null
            ? "No " + mode + " records yet \u2014 solve a board "
                    + "and its cell fills in, Captain."
            : "Fastest " + mode + " overall: "
                    + fmtTime(overall.timeMs) + " \u00B7 "
                    + overall.size + "\u00D7" + overall.size + " "
                    + Puzzle.gradeName(overall.grade) + " \u00B7 "
                    + overall.badge() + " \u00B7 set "
                    + fmtDate(overall.timestamp));
    LinearLayout gridCard = new LinearLayout(host);
    gridCard.setOrientation(LinearLayout.VERTICAL);
    gridCard.setPadding(host.dp(8), host.dp(8), host.dp(8), host.dp(8));
    gridCard.setBackground(host.sheets.rounded(MANTLE, 14, SURFACE0));
    gridCard.setContentDescription(mode + " personal bests grid");
    String[] gradeShort = {"Easy", "Med", "Hard", "Expert",
            "Master", "Extreme"};
    LinearLayout headRow = new LinearLayout(host);
    TextView corner = new TextView(host);
    corner.setText("");
    headRow.addView(corner, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.62f));
    for (int g = 1; g <= 6; g++) {
        TextView h = new TextView(host);
        h.setText(gradeShort[g - 1]);
        h.setTextSize(11);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(CRUST);
        h.setGravity(Gravity.CENTER);
        h.setSingleLine(true);
        h.setPadding(0, host.dp(4), 0, host.dp(4));
        h.setBackground(host.sheets.rounded(gradeColor(g), 8, 0));
        h.setContentDescription(Puzzle.gradeName(g));
        LinearLayout.LayoutParams hLp =
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hLp.setMargins(host.dp(2), host.dp(2), host.dp(2), host.dp(2));
        headRow.addView(h, hLp);
    }
    gridCard.addView(headRow);
    for (int n = 5; n <= 10; n++) {
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView sizeLabel = new TextView(host);
        sizeLabel.setText(n + "\u00D7" + n);
        sizeLabel.setTextSize(12);
        sizeLabel.setTypeface(Typeface.DEFAULT_BOLD);
        sizeLabel.setTextColor(INK);
        sizeLabel.setGravity(Gravity.CENTER);
        sizeLabel.setSingleLine(true);
        sizeLabel.setPadding(0, host.dp(6), 0, host.dp(6));
        sizeLabel.setBackground(host.sheets.rounded(SURFACE0, 8, 0));
        LinearLayout.LayoutParams sLp =
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        0.62f);
        sLp.setMargins(host.dp(2), host.dp(2), host.dp(2), host.dp(2));
        row.addView(sizeLabel, sLp);
        for (int g = 1; g <= 6; g++) {
            PersonalBests.Entry e = host.personalBests.get(n, g, zen);
            LinearLayout cellView = new LinearLayout(host);
            cellView.setOrientation(LinearLayout.VERTICAL);
            cellView.setGravity(Gravity.CENTER);
            cellView.setPadding(host.dp(2), host.dp(5), host.dp(2), host.dp(5));
            cellView.setMinimumHeight(host.dp(54));
            if (e == null) {
                cellView.setBackground(host.sheets.rounded(SURFACE0, 8, 0));
                TextView empty = new TextView(host);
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
                cellView.setBackground(host.sheets.rounded(SURFACE0, 8,
                        gradeColor(g)));
                TextView time = new TextView(host);
                time.setText(fmtTime(e.timeMs));
                time.setTextSize(15);
                time.setTypeface(Typeface.DEFAULT_BOLD);
                time.setTextColor(INK);
                time.setGravity(Gravity.CENTER);
                time.setSingleLine(true);
                time.setIncludeFontPadding(false);
                cellView.addView(time);
                TextView date = new TextView(host);
                date.setText(fmtShortDate(e.timestamp));
                date.setTextSize(10);
                date.setTextColor(SUBTEXT);
                date.setGravity(Gravity.CENTER);
                date.setSingleLine(true);
                date.setIncludeFontPadding(false);
                cellView.addView(date);
                TextView badge = new TextView(host);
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
            cLp.setMargins(host.dp(2), host.dp(2), host.dp(2), host.dp(2));
            row.addView(cellView, cLp);
        }
        gridCard.addView(row);
    }
    LinearLayout.LayoutParams gridLp =
            new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
    gridLp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    col.addView(gridCard, gridLp);
}
LinearLayout statCard(int icon, int tint, String value,
                              String label, String sub) {
    LinearLayout card = new LinearLayout(host);
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(10));
    card.setMinimumHeight(host.dp(76));
    card.setBackground(host.sheets.rounded(MANTLE, 14, SURFACE0));
    card.setContentDescription(label + ": " + value + ", " + sub);
    IconView iv = new IconView(host, icon, null);
    iv.scale = 0.95f;
    if (tint != 0) iv.tint = tint;
    iv.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    card.addView(iv, new LinearLayout.LayoutParams(host.dp(30), host.dp(30)));
    LinearLayout texts = new LinearLayout(host);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView v = new TextView(host);
    v.setText(value);
    v.setTextSize(23);
    v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setTextColor(INK);
    v.setSingleLine(true);
    v.setIncludeFontPadding(false);
    texts.addView(v);
    TextView l = new TextView(host);
    l.setText(label);
    l.setTextSize(11);
    l.setTypeface(Typeface.DEFAULT_BOLD);
    l.setTextColor(SUBTEXT);
    l.setSingleLine(true);
    texts.addView(l);
    TextView sb = new TextView(host);
    sb.setText(sub);
    sb.setTextSize(11);
    sb.setTextColor(SUBTEXT);
    sb.setSingleLine(true);
    texts.addView(sb);
    LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    textLp.setMargins(host.dp(10), 0, 0, 0);
    card.addView(texts, textLp);
    return card;
}
void statCardRow(LinearLayout parent, LinearLayout a,
                         LinearLayout b) {
    LinearLayout row = new LinearLayout(host);
    row.setPadding(host.dp(13), host.dp(3), host.dp(13), host.dp(3));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    lp.setMargins(host.dp(3), 0, host.dp(3), 0);
    row.addView(a, lp);
    LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    lp2.setMargins(host.dp(3), 0, host.dp(3), 0);
    row.addView(b, lp2);
    parent.addView(row);
}
TextView pillView(String text, int color) {
    TextView pill = new TextView(host);
    pill.setText(text);
    pill.setTextSize(12);
    pill.setTypeface(Typeface.DEFAULT_BOLD);
    pill.setTextColor(CRUST);
    pill.setGravity(Gravity.CENTER);
    pill.setSingleLine(true);
    pill.setBackground(host.sheets.rounded(color, 10, 0));
    return pill;
}
void barRow(LinearLayout parent, String pillText,
                    int pillColor, double frac, int fillColor,
                    String right) {
    LinearLayout row = new LinearLayout(host);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    row.setContentDescription(pillText + ": " + right);
    row.addView(pillView(pillText, pillColor),
            new LinearLayout.LayoutParams(host.dp(76), host.dp(28)));
    LinearLayout track = new LinearLayout(host);
    track.setBackground(host.sheets.rounded(SURFACE0, 7, 0));
    float f = (float) Math.max(0.0, Math.min(1.0, frac));
    View fill = new View(host);
    fill.setBackground(host.sheets.rounded(fillColor, 7, 0));
    track.addView(fill, new LinearLayout.LayoutParams(
            0, host.dp(14), Math.max(0.001f, f)));
    track.addView(new View(host), new LinearLayout.LayoutParams(
            0, host.dp(14), Math.max(0.001f, 1f - f)));
    LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    trackLp.setMargins(host.dp(12), 0, host.dp(10), 0);
    row.addView(track, trackLp);
    TextView r = new TextView(host);
    r.setText(right);
    r.setTextSize(12);
    r.setTextColor(SUBTEXT);
    r.setGravity(Gravity.END);
    r.setSingleLine(true);
    row.addView(r, new LinearLayout.LayoutParams(
            host.dp(116), LinearLayout.LayoutParams.WRAP_CONTENT));
    parent.addView(row);
}
void showStats() {
    if (host.finishing) return; // cascade lands first
    Stats.Bucket o = host.stats.overall;
    java.util.List<Stats.Record> log =
            Stats.parseLog(host.prefs.getString("statsLog", ""));
    final LinearLayout col = host.sheets.sheetColumn();
    final AlertDialog[] holder = new AlertDialog[1];
    host.sheets.topCloseRow(col, holder);
    col.addView(host.sheets.brandHeader("Captain's logbook"));

    if (o.attempts == 0 && host.stats.totalSolved() == 0)
        host.sheets.infoRow(col, IconView.STATS, "No boards yet",
                "Solve one and it lands here, Captain \u2014 "
                + "streaks, mastery and history included.");

    // ---- headline cards ----
    statCardRow(col,
            statCard(IconView.STATS, 0,
                    String.valueOf(host.stats.totalSolved()), "SOLVED",
                    o.attempts + " attempts"
                    + (host.stats.legacySolved > 0
                            ? " \u00B7 incl. " + host.stats.legacySolved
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
                    String.valueOf(host.effectiveDailyStreak()),
                    "DAILY STREAK",
                    "best " + host.prefs.getInt("dailyBestStreak", 0)
                    + " \u00B7 last "
                    + (host.prefs.getInt("lastDailyDone", 0) == 0
                            ? "\u2014" : String.valueOf(
                                    host.prefs.getInt("lastDailyDone", 0)))),
            statCard(IconView.GAME, 0,
                    Campaign.totalStars(host.campaignStars) + " / "
                            + (3 * Campaign.TOTAL_LEVELS),
                    "CAMPAIGN STARS",
                    "unlocked to level " + host.campaignUnlocked));
    statCardRow(col,
            statCard(IconView.FLAME, 0xFFEF9F76,
                    String.valueOf(host.prefs.getInt(ModeStreaks.CAMPAIGN,0)),
                    "CAMPAIGN STREAK",
                    "best " + host.prefs.getInt(ModeStreaks.CAMPAIGN_BEST,0)),
            statCard(IconView.FLAME, 0xFFEF9F76,
                    String.valueOf(host.prefs.getInt(ModeStreaks.ENDLESS,0)),
                    "ENDLESS STREAK",
                    "best " + host.prefs.getInt(ModeStreaks.ENDLESS_BEST,0)));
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

    String rec = host.stats.recommendation();
    if (rec != null)
        host.sheets.infoRow(col, IconView.HINT, "Mate's advice", rec);

    addRecordsSection(col);

    // ---- mastery by grade: bar = clean rate ----
    col.addView(host.sheets.sectionLabel("MASTERY BY GRADE"));
    host.sheets.helperText(col, "Bar = clean solves (no hearts lost, "
            + "no hints, no Finish it).");
    for (int g = 1; g <= 6; g++) {
        Stats.Bucket b = host.stats.byGrade[g];
        barRow(col, Puzzle.gradeName(g), gradeColor(g),
                b.cleanRate(), gradeColor(g),
                b.solved == 0 ? "no solves yet"
                        : b.solved + " solved \u00B7 "
                                + Math.round(b.cleanRate() * 100)
                                + "% clean");
    }

    // ---- time vs par: half-full bar = exactly par ----
    col.addView(host.sheets.sectionLabel("TIME VS PAR"));
    host.sheets.helperText(col, "Half-full bar = par. Shorter is faster.");
    for (int g = 1; g <= 6; g++) {
        Stats.Bucket b = host.stats.byGrade[g];
        double ratio = b.avgTimeVsPar();
        barRow(col, Puzzle.gradeName(g), gradeColor(g),
                Math.min(ratio, 2.0) / 2.0,
                ratio <= 1.0 ? 0xFFA6D189 : 0xFFEF9F76,
                b.timeParCount == 0 ? "no timed solves"
                        : String.format(java.util.Locale.US,
                                "%.2f\u00D7 par \u00B7 %s avg",
                                ratio, fmtTime(b.avgSolveMs())));
    }

    // ---- by host.board size: bar = solve rate ----
    col.addView(host.sheets.sectionLabel("BY BOARD SIZE"));
    for (int n = 5; n <= 10; n++) {
        Stats.Bucket b = host.stats.bySize[n - 5];
        barRow(col, n + "\u00D7" + n, BLUE, b.solveRate(), BLUE,
                b.attempts == 0 ? "not played yet"
                        : b.solved + " solved \u00B7 "
                                + Math.round(b.solveRate() * 100)
                                + "%");
    }

    // ---- daily calendar: last 28 days ----
    col.addView(host.sheets.sectionLabel("DAILY CALENDAR"));
    host.sheets.helperText(col, "Last 28 days \u00B7 green = daily solved.");
    java.util.Set<Integer> solvedDays = new java.util.HashSet<>();
    for (Stats.Record r : log)
        if ("daily".equals(r.mode)
                && r.result == Stats.RESULT_SOLVED)
            solvedDays.add(r.level);
    LinearLayout calCard = new LinearLayout(host);
    calCard.setOrientation(LinearLayout.VERTICAL);
    calCard.setPadding(host.dp(10), host.dp(10), host.dp(10), host.dp(10));
    calCard.setBackground(host.sheets.rounded(MANTLE, 14, SURFACE0));
    java.util.Calendar cal = java.util.Calendar.getInstance();
    cal.add(java.util.Calendar.DAY_OF_YEAR, -27);
    String[] weekday = {"S", "M", "T", "W", "T", "F", "S"};
    LinearLayout headRow = new LinearLayout(host);
    for (int i = 0; i < 7; i++) {
        java.util.Calendar d = (java.util.Calendar) cal.clone();
        d.add(java.util.Calendar.DAY_OF_YEAR, i);
        TextView h = new TextView(host);
        h.setText(weekday[d.get(java.util.Calendar.DAY_OF_WEEK) - 1]);
        h.setTextSize(11);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(SUBTEXT);
        h.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hLp.setMargins(host.dp(3), 0, host.dp(3), host.dp(4));
        headRow.addView(h, hLp);
    }
    calCard.addView(headRow);
    int today = host.todayInt();
    for (int week = 0; week < 4; week++) {
        LinearLayout row = new LinearLayout(host);
        for (int i = 0; i < 7; i++) {
            int date = host.dateInt(cal);
            boolean solved = solvedDays.contains(date);
            boolean isToday = date == today;
            TextView cell = new TextView(host);
            cell.setText(String.valueOf(
                    cal.get(java.util.Calendar.DAY_OF_MONTH)));
            cell.setTextSize(13);
            cell.setGravity(Gravity.CENTER);
            cell.setSingleLine(true);
            if (solved) {
                cell.setTypeface(Typeface.DEFAULT_BOLD);
                cell.setTextColor(CRUST);
                cell.setBackground(host.sheets.rounded(0xFFA6D189, 9, 0));
            } else if (isToday) {
                cell.setTypeface(Typeface.DEFAULT_BOLD);
                cell.setTextColor(INK);
                cell.setBackground(host.sheets.rounded(SURFACE0, 9, BLUE));
            } else {
                cell.setTextColor(SUBTEXT);
                cell.setBackground(host.sheets.rounded(SURFACE0, 9, 0));
            }
            cell.setContentDescription(date + (solved
                    ? ", daily solved" : isToday
                            ? ", today, not solved yet"
                            : ", daily not solved"));
            LinearLayout.LayoutParams cLp =
                    new LinearLayout.LayoutParams(0, host.dp(40), 1f);
            cLp.setMargins(host.dp(3), host.dp(3), host.dp(3), host.dp(3));
            row.addView(cell, cLp);
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        calCard.addView(row);
    }
    LinearLayout.LayoutParams calLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    calLp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
    col.addView(calCard, calLp);

    // ---- milestones ----
    col.addView(host.sheets.sectionLabel("MILESTONES"));
    host.sheets.infoRow(col, IconView.CHECK, "First clean solve",
            host.stats.firstCleanSolve == 0
                    ? "Not yet \u2014 no hearts, no hints."
                    : fmtDate(host.stats.firstCleanSolve));
    host.sheets.infoRow(col, IconView.STATS, "First Master clear",
            host.stats.firstMasterClear == 0
                    ? "Not yet \u2014 Master awaits, Captain."
                    : fmtDate(host.stats.firstMasterClear));
    host.sheets.infoRow(col, IconView.FLAME, "First clean Master",
            host.stats.firstCleanMaster == 0
                    ? "Not yet \u2014 the big one."
                    : fmtDate(host.stats.firstCleanMaster));

    // ---- recent boards ----
    col.addView(host.sheets.sectionLabel("RECENT BOARDS"));
    if (log.isEmpty())
        host.sheets.infoRow(col, IconView.STATS, "No boards recorded yet",
                "Go solve one, Captain.");
    java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(
            "yyyy-MM-dd HH:mm", java.util.Locale.US);
    for (int i = log.size() - 1, shown = 0;
            i >= 0 && shown < 30; i--) {
        Stats.Record r = log.get(i);
        if ("endless".equals(r.mode)) continue; // legacy, stat-free now
        shown++;
        int icon = r.result == Stats.RESULT_SOLVED ? IconView.CHECK
                : r.result == Stats.RESULT_RESTARTED
                        ? IconView.RESTART : IconView.FLAG;
        int tint = r.result == Stats.RESULT_SOLVED ? 0xFFA6D189
                : r.result == Stats.RESULT_RESTARTED ? BLUE
                        : 0xFFEF9F76;
        String title = Stats.resultLabel(r)
                + (r.clean ? " \u2728" : "")
                + " \u00B7 " + ("daily".equals(r.mode)
                        ? "Daily " + r.level
                        : "Campaign Lv " + r.level)
                + " \u00B7 " + Puzzle.gradeName(r.grade)
                + " " + r.size + "\u00D7" + r.size
                + (r.zen ? " \u00B7 Zen" : "");
        String detail = df.format(new java.util.Date(r.timestamp))
                + " \u00B7 " + fmtTime(r.timeMs)
                + " (par " + fmtTime(r.parMs) + ")"
                + " \u00B7 hearts -" + r.heartsLost
                + " \u00B7 hints " + r.hintsSpent
                + " \u00B7 drafts " + r.draftsUsed;
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
        row.setMinimumHeight(host.dp(56));
        row.setBackground(host.sheets.rounded(MANTLE, 14, SURFACE0));
        row.setContentDescription(title + ". " + detail);
        IconView iv = new IconView(host, icon, null);
        iv.scale = 0.92f;
        iv.tint = tint;
        iv.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(iv, new LinearLayout.LayoutParams(
                host.dp(30), host.dp(30)));
        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(host);
        t.setText(title);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(INK);
        t.setSingleLine(true);
        texts.addView(t);
        TextView d = new TextView(host);
        d.setText(detail);
        d.setTextSize(12);
        d.setTextColor(SUBTEXT);
        d.setSingleLine(true);
        texts.addView(d);
        LinearLayout.LayoutParams textLp =
                new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMargins(host.dp(12), 0, 0, 0);
        row.addView(texts, textLp);
        LinearLayout.LayoutParams rowLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(host.dp(16), host.dp(4), host.dp(16), host.dp(4));
        col.addView(row, rowLp);
    }
    host.sheets.closeFooter(col, holder);
    holder[0] = host.showPausedDialog(new AlertDialog.Builder(host)
            .setView(host.sheets.sheetScroll(col)));
}
String shareText(boolean clean) {
    StringBuilder heartsStr = new StringBuilder();
    if (host.zen) heartsStr.append("🧘");
    else for (int i = 0; i < 3; i++)
        heartsStr.append(i < 3 - host.attempt.heartsLost ? "❤️" : "🖤");
    String head;
    if (host.dailyMode) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(host.dailyDateInt / 10000, host.dailyDateInt / 100 % 100 - 1,
                host.dailyDateInt % 100);
        head = "⚓ Matedoku Daily " + new java.text.SimpleDateFormat(
                "MMM d", java.util.Locale.US).format(cal.getTime());
    } else {
        head = "⚓ Matedoku Endless · "
                + host.puzzle.n + "×" + host.puzzle.n;
    }
    String record = "";
    PersonalBests.Outcome o = host.recordOutcome;
    if (o != null && o.isRecord()
            && o.size == host.puzzle.n && o.grade == host.puzzle.grade()
            && o.timeMs / 1000 == host.timer.elapsedMs / 1000) {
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
    return head + " · " + Puzzle.gradeName(host.puzzle.grade())
            + " · " + fmtTime(host.timer.elapsedMs)
            + " · " + heartsStr
            + " · Hints " + host.attempt.hints
            + (clean && host.attempt.autofinished
                    ? " · Clean ✨ · Autofinished"
                    : host.attempt.autofinished ? " · Autofinished"
                    : clean ? " · Clean ✨" : "")
            + record;
}
void shareResult(String text) {
    ClipboardManager clipboard = (ClipboardManager)
            host.getSystemService(Context.CLIPBOARD_SERVICE);
    if (clipboard != null)
        clipboard.setPrimaryClip(ClipData.newPlainText("Matedoku result", text));
    Intent send = new Intent(Intent.ACTION_SEND);
    send.setType("text/plain");
    send.putExtra(Intent.EXTRA_TEXT, text);
    try {
        host.startActivity(Intent.createChooser(send, "Share your Matedoku result"));
    } catch (Exception e) {
        Toast.makeText(host, "Copied: " + text, Toast.LENGTH_LONG).show();
    }
}
}
