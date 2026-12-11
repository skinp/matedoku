# Changelog

All notable changes to Matedoku. Versions before 1.11 were local builds;
1.11 is the first version prepared for public release.

## 1.12 (versionCode 13) — 2026-12-11

UI redesign release; gameplay rules, grades, par times, daily seeding, and
stats format unchanged.

- **Game menu redesign.** Daily shows mode + board actions only: Restart
  and the grid-size/difficulty sections are hidden in Daily (not merely
  disabled), and a solved daily shows a locked final-state card with
  View result / Share. Endless gets icon action cards (New puzzle /
  Restart / Pause) above the size and difficulty chips. Sheets use the
  Frappé styling throughout, and choice chips are single-line with equal
  height (no wrapped or squeezed labels).
- **No player-facing level numbers.** Endless progression still drives
  size/difficulty bands and stats internally, but level numbers no longer
  appear in the menu, completion, or stats UI.
- **Help redesign.** Structured sheet with a mini-board diagram and
  icon rows for gestures, hearts, and tools, plus grade pills, replacing
  the wall of text.
- **Stats dashboard + completion sheet redesign.** Headline stats,
  streak/mastery/time-vs-par presentation, and a clearer completion
  sheet; the time delta is labelled "left under par" / "over par".
- **Timer display.** The board clock counts down to par (time left to
  par, then `+` over par) and is labelled as such in Help and its
  accessibility description.
- **Draft signalling + double-tap exit.** Draft mode now shows a lavender
  dashed board frame and a DRAFT chip in the info bar so it cannot be
  mistaken for real placement. Double-tapping while in Draft exits Draft
  (committing a ghost under the double-tap commits it first, per the
  tested `DragStroke.doubleTapAction` rules); controlled by the
  "Double-tap exits Draft" Settings toggle, default on.
- **Bug fix:** `effectiveDailyStreak()` in `MainActivity` recursed into
  itself instead of passing the stored streak to
  `GameState.effectiveDailyStreak(...)`; fixed, with harness coverage.

## 1.11 (versionCode 12) — 2026-12-11

Code review + refactor release, plus requested behaviour fixes. Gameplay
rules, grades, par times, daily seeding, and stats format unchanged except
as noted. See `docs/CODE-REVIEW-2026-12-11.md` for the summarized review.

- **Dual-slot full-state restore.** Daily and Endless each persist their own
  complete board state (marks, Mates, red X, drafts, hearts, hint target,
  timer, counters, undo stack). Switching modes or relaunching restores each
  board exactly; relaunch returns to the last-used mode.
- **Daily locks once solved.** The solved daily shows the final board
  locked, with the result sheet and Share available — no replay and no
  manual restart for Daily. Heart exhaustion still offers Try again / Zen
  and restarts the same board with hearts refilled (attempt recorded as
  restarted, streak unchanged); there is no fail-lock.
- **Drag erase.** A drag starting on a manual X erases X marks across the
  swipe; starting on an empty cell paints. One undo step per stroke.
- **Completion + stats redesign.** Completion sheet with grade, time-vs-par
  bar, hearts/hints/clean, streak, and share; stats sheet with progression,
  streaks, charts, mastery/size breakdowns, and per-board history rows.
- **Abandoned records + streak semantics.** Explicitly discarding an
  Endless board (New puzzle / size / difficulty) records it as abandoned
  and resets the endless solve streak; restarts leave the streak unchanged.
  Daily streak: alive while today is pending after a yesterday solve, 0
  after a fully missed day.
- Internal: pure-logic classes extracted (`GameState`, `HintPolicy`,
  `AttemptTracker`, `UndoStack`, `DragStroke`), stale-generation guard,
  corrupt-save/stats hardening, expanded JVM test harness (`test.sh`).

## 1.10 (versionCode 11)

- Auto-X: cells eliminated by a placed Mate (row/column/region/touching)
  are marked automatically and recomputed on removal/undo.
- 3×3 region-block launcher icon with the Mate on the centre block.

## 1.9 (versionCode 10)

- Daily streak shown as flame icon + number in the info bar.

## 1.8 (versionCode 9)

- Board-first "B+C hybrid" layout: slim icon top bar, info bar, board-
  attached hit-bubbles/hearts strip, Undo/Hint/Draft near the bottom.
- One consistent Lucide-style outline icon set.

## 1.7 (versionCode 8)

- Icon and spacing polish.

## 1.6 (versionCode 7)

- Board-first responsive layout across aspect ratios, tablets/foldables,
  and landscape; region-block logo with tiny Mate.

## 1.5 (versionCode 6)

- Personal stats reset (keeps settings, in-progress board, and endless
  progress).

## 1.4 (versionCode 5)

- Full stats: per-board log, aggregates, streaks, mastery by grade,
  by-size breakdown, time-vs-par, history.

## 1.3 (versionCode 4)

- Hints cost a heart (with last-heart confirmation); five technique
  grades (Easy/Medium/Hard/Expert/Master, arc consistency = Expert);
  draft mode with ghost placements and preview eliminations.

## 1.2 (versionCode 3)

- Difficulty/complexity grading and par timer (soft par / hard limit /
  timeout-strike modes; timer runs only while engaged).

## 1.1 (versionCode 2)

- Renamed Pawdoku → **Matedoku**; Catppuccin Frappé theme.

## 1.0 (versionCode 1)

- Initial release as Pawdoku: daily + endless placement puzzle, 3 hearts,
  Zen mode, fully offline with zero permissions.
