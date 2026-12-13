# Code review summary — v1.11 (2026-12-11)

Summarized from the full internal review notes of the same date. Scope:
plain Java, no Gradle/AndroidX/dependencies, manual
aapt2+javac+d8+zipalign+apksigner build, package `com.matedoku.app`,
minSdk 24, zero permissions, fully offline. The review took the app from
v1.10 (versionCode 11) to **v1.11 (versionCode 12)**. Gameplay, grades,
par, daily seeding, stats format, preference keys, and UI layout were
unchanged except for the behaviour fixes listed below.

Baseline before changes: full JVM harness passed (~3 min). Board
generation medians ranged from ~0.3 ms (5×5) to ~127 ms (9×9), p95
~812 ms at 9×9; targeting a rare grade (Easy) could take far longer
(see F3).

## Findings, ranked by severity

### High

- **F1. No full-state persistence.** Only endless drafts and per-board
  timer survived a relaunch; marks/hearts/hint/attempt state were
  memory-only, and relaunch always landed on Endless. **Fixed:**
  dual-slot full-state snapshots (below).
- **F2. Daily was replayable after solving.** **Fixed:** the daily locks
  once solved; no replay, no manual restart.
- **F3. Generation worst case is long.** Generate-and-test toward a rare
  grade preference can take many seconds (Easy targeting measured up to
  ~19 s on the review machine). It runs on a background thread with a
  "Generating…" board, so no ANR, but it can feel hung. **Not changed** —
  any cap/algorithm change alters dealt boards and daily parity. Flagged
  as a product decision (progress UI, preference caps, pre-generation).
- **F4. Superseded load could deal the wrong board.** The stale-load
  guard compared level only. **Fixed** with a monotonic load-generation
  token.

### Medium

- **F5. `MainActivity` god class** (~2,900 lines: UI, sheets, game logic,
  persistence, stats, share, six inner View classes). Mitigated by
  extracting pure logic into its own classes; a full split of the inner
  views is flagged as risky churn to do with device testing available.
- **F6. Drag-erase did not work** (painting only touched empty cells).
  **Fixed** via `DragStroke`: stroke mode is set by the starting cell.
- **F7. Daily streak display went stale after a missed day.** **Fixed:**
  effective-streak computation (yesterday-solved/today-pending stays
  alive; a fully missed day reads 0).
- **F8. Mode switch recorded the wrong attempt** (leaving Daily recorded
  an endless abandonment). **Fixed:** only same-mode board replacement
  records abandoned; Daily↔Endless switches pause and restore.
- **F9. Parallel undo deques** maintained by hand. **Fixed:** single
  `UndoStack` of snapshot+hearts entries.
- **F10. Corrupt stats decode was partial** (half-populated aggregates).
  **Fixed:** length-validated, corrupt input decodes to empty.
- **F11. Timer could stay engaged across reset/restore.** **Fixed:**
  reset/restore start disengaged; callers resume only when playing.
- **F12. Executor/callbacks never released.** **Fixed** (`onDestroy`
  cleanup).
- **F13. Completion and stats were text dumps.** **Redesigned** (below).

### Low

Magic cell-state ints (now named constants), several duplicated codecs /
helpers (deduplicated), dead code (removed), public mutable grader
diagnostics (defensive copies added; full encapsulation flagged),
bounds/null guards in elimination logic, out-of-range difficulty
preference normalized to Any, static par table.

## Behaviour changes in v1.11

1. **Daily not replayable once solved.** Solved daily shows the final
   board locked (taps/hint/draft/undo blocked), result sheet reopenable
   from the game menu, Share available, no restart/replay; manual
   Restart is unavailable for Daily at all. Stats reset is the exception:
   it reopens today. **Heart exhaustion (existing behaviour, kept):**
   lose dialog → Try again / Zen → same board restarts, hearts refilled,
   attempt recorded as *restarted*, counters/clock reset, streak
   unchanged. No fail-lock.
2. **Drag erase.** Stroke mode fixed by starting cell: manual X → erase,
   empty → paint, Mate/red-X/draft/auto-X start → no stroke. Auto-X is
   never baked into manual state; one undo snapshot per stroke.
3. **Completion sheet** (Daily/Endless parity): brand, headline, grade
   pill with descriptor, time-vs-par bar with under/over delta,
   hearts/hints/clean, flame streak, logbook rows, Share + next action.
4. **Stats sheet redesign:** progression and streak rows, charts (grade
   mastery, time-vs-par, daily calendar), mastery/size rows,
   recommendation, and recent-board history rows with result labels
   (Solved / Restarted / Abandoned). No text dump.
5. **Full-state restore, dual slots.** Independent saved-Daily and
   saved-Endless slots plus last-used mode. Switching modes or
   relaunching restores each board exactly. Explicit Endless changes
   (New puzzle / Restart / size / difficulty) discard the old slot;
   a new day deals a fresh daily and discards the stale slot.
6. **Abandoned recording.** Explicit Endless discard records *abandoned*
   once (untouched <5 s attempts skip); Restart records *restarted*. No
   recording on relaunch or mode switch; solved boards never
   double-record. Endless solve streak: solve +1, abandoned resets to 0,
   restarted unchanged.

Persisted per slot: mode/level/difficulty/date, size/grade, full cell
grid, hearts, hint target, draft toggle, pause/done flags, restarts,
settings copies, timer state, attempt counters, and the full undo stack.
Board identity is by deterministic regeneration. Excluded (derived or
lifecycle): placed-Mate count, timer engagement timestamps, dialog depth,
generation state, view/gesture state. Corrupt snapshots fall back to a
fresh board, never a partial restore or crash. Global settings win over
snapshot copies on restore.

## Test coverage

`./test.sh` (pure JVM, ~3 min) covers: generation uniqueness, solution
validity, region contiguity, level/daily determinism, five-grade
technique invariants and distribution, difficulty targeting, par
monotonicity, stats aggregation/reset/log cap and corrupt-decode
atomicity, timer engagement and state codec, UiSpec layouts, auto-X and
draft preview, hint/heart decision table, undo stack, drag paint/erase,
daily lock/rollover/streak rules, abandoned/restarted recording and
endless-streak semantics, and full dual-slot save/restore round-trips.

Not covered (no emulator/device in the review environment): Android UI
rendering/touch, dialog flows, on-device SharedPreferences, process
death. Those paths compile against android-34 and reuse the tested pure
logic, but need a device pass.

## Remaining tech debt

- Split `MainActivity` inner views into their own files (F5) — do with
  device testing available.
- Generation worst-case latency (F3) — needs a product call; algorithm
  changes break board/daily parity.
- Encapsulate `Puzzle` grader diagnostics / region arrays.
- Legacy draft/timer preference keys are now redundant with snapshots;
  kept for migration, removable in a later version.
- Endless slot is single-board by design; a daily attempt abandoned by
  day rollover is not recorded (existing semantics).

## v1.12 follow-up note (2026-12-11)

v1.12 (versionCode 13) is a UI redesign on top of the reviewed v1.11
codebase: game-menu redesign (Daily hides Restart + size/difficulty,
solved-daily locked card, Endless icon action cards, Frappé sheets,
single-line equal-height chips), no player-facing level numbers, Help
redesign with mini-board diagram, stats dashboard and completion-sheet
redesign, countdown-to-par timer labelling, and Draft signalling
(lavender dashed frame + DRAFT chip) with a double-tap-exits-Draft
setting (default on, decision logic in `DragStroke.doubleTapAction`).

One real bug was found and fixed in the process:
`MainActivity.effectiveDailyStreak()` recursed into itself instead of
passing the stored streak to `GameState.effectiveDailyStreak(...)` — a
latent stack-overflow on the streak display path. The pure-logic harness
gained coverage for the double-tap decision table and chip-layout rules.
Gameplay, grades, par, daily seeding, and stats format are unchanged;
the remaining tech debt above (notably splitting `MainActivity`, F5)
still stands, and the sheet redesigns make that split more valuable,
not less.
