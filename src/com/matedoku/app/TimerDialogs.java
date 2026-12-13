package com.matedoku.app;

import android.app.AlertDialog;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

import static com.matedoku.app.Theme.*;

/**
 * Timer driving (reset/expiry/text), manual pause, keep-screen-
 * awake window flags and the paused-dialog wrapper that pauses
 * the clock while any sheet is open. Extracted from MainActivity
 * (v1.22 refactor).
 */
final class TimerDialogs {
    private final MainActivity host;
    TimerDialogs(MainActivity host) { this.host = host; }

public void setManualPaused(boolean paused) {
    if (host.finishing && paused) return; // let the cascade land
    if (host.puzzle == null || host.boardDone) paused = false;
    host.manualPaused = paused;
    // Banner would leak the host.hint over the paused veil.
    if (host.manualPaused) host.hideHintBanner();
    else if (host.hintStep > 0 && !host.boardDone) host.showHintBanner();
    long now = System.currentTimeMillis();
    if (host.manualPaused) host.timer.pause(now);
    else if (host.activityResumed && host.dialogDepth == 0) host.timer.resume(now);
    host.updateStatus();
    if (host.board != null) host.board.invalidate();
    host.persistGameState();
}
void resetTimer() {
    long now = System.currentTimeMillis();
    if (host.puzzle == null) { host.timer.reset(0, now); return; }
    host.timer.reset(Puzzle.parSeconds(host.puzzle.n, host.puzzle.grade()) * 1000L, now);
    host.boardDone = false;
    host.boardSolved = false;
    if (host.activityResumed && host.dialogDepth == 0 && !host.manualPaused) host.timer.resume(now);
}
void onTimerExpiry(int event) {
    if (host.finishing) return; // cascade solves within a second
    if (event == GameTimer.EVENT_SOFT_EXPIRY) {
        Toast.makeText(host, "⏰ Par time passed — keep going, Captain",
                Toast.LENGTH_SHORT).show();
    } else if (event == GameTimer.EVENT_HARD_EXPIRY) {
        Toast.makeText(host, "⏰ Time! Board restarts", Toast.LENGTH_SHORT).show();
        host.restart();
    } else if (event == GameTimer.EVENT_STRIKE_EXPIRY) {
        host.hearts--;
        host.undoStack.barrier(); // timeout strike is never undoable
        host.attempt.heartsLost++; host.attempt.strikes++;
        if (host.hearts <= 0) { host.boardDone = true; host.lose(); }
        else {
            Toast.makeText(host, "⏰ Time! " + host.hearts + " ❤️ left, clock reset",
                    Toast.LENGTH_SHORT).show();
            host.timer.refill(System.currentTimeMillis());
        }
    }
    host.updateStatus();
    host.board.invalidate();
}
String timerText() {
    if (host.puzzle == null) return host.generating ? "···" : "0:00";
    if (host.zen) return "∞";
    long ms = Math.abs(host.timer.remainingMs);
    long sec = (ms + 999) / 1000;
    if (host.timer.overtime) sec = ms / 1000;
    return String.format(java.util.Locale.US, "%s%d:%02d%s",
            host.timer.overtime ? "+" : "", sec / 60, sec % 60,
            host.manualPaused ? " ❚❚" : "");
}
void applyKeepScreenAwake() {
    boolean keep = ScreenAwake.shouldKeepScreenOn(
            host.keepScreenAwake, host.activityResumed);
    applyKeepScreenAwake(host.getWindow(), keep);
    for (AlertDialog dialog : host.openDialogs)
        applyKeepScreenAwake(dialog.getWindow(), keep);
}
static void applyKeepScreenAwake(Window window, boolean keep) {
    if (window == null) return;
    if (keep) window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    else window.clearFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
}
AlertDialog showPausedDialog(AlertDialog.Builder builder) {
    host.dialogDepth++;
    host.timer.pause(System.currentTimeMillis());
    AlertDialog dialog = builder.create();
    if (dialog.getWindow() != null)
        dialog.getWindow().setBackgroundDrawable(host.sheets.rounded(BG, 18, 0));
    // Sheets are separate windows: without the flag on the
    // sheet itself, reading Help/Settings could still dim.
    host.openDialogs.add(dialog);
    applyKeepScreenAwake(dialog.getWindow(),
            ScreenAwake.shouldKeepScreenOn(
                    host.keepScreenAwake, host.activityResumed));
    dialog.setOnDismissListener(d -> {
        host.openDialogs.remove(dialog);
        host.dialogDepth = Math.max(0, host.dialogDepth - 1);
        if (host.dialogDepth == 0 && host.activityResumed && !host.boardDone && !host.manualPaused)
            host.timer.resume(System.currentTimeMillis());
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
}
