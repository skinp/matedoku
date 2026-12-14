# Changelog

## 1.57 (versionCode 58) — 2026-12-13

- Hint classification: general Hall subset detector. A band
  of k rows/columns whose live squares cover exactly k
  colours (or k colours fitting in k lines) is now labelled
  Subset (Hard) with the concrete chain — band, colours,
  forced Mate, touching square out — instead of falling
  through to the Chain/Nudge fallback. Runs before arc.
- Readability refactor: central Technique taxonomy
  (id/name/grade tier/pipeline order/description in
  Technique.java), declared detector pipeline in HintLadder,
  shared Candidates helpers. Grader behaviour and boards
  unchanged (see DESIGN §6.2.1/§8 divergence note).

## 1.56 (versionCode 57) — 2026-12-13

- Seed epoch 2: every board seed rotated. Daily tag
  `MATEDOK2`, Campaign tag `CAMPAIG2`, Endless stream tag
  `ENDLESS2`, level-board tag `LEVELMD2` — all Daily and
  Campaign boards are new. Migration drops saved
  Daily/Campaign/Endless slots (marks belong to old boards),
  regenerates the Endless master seed with index/seen reset,
  and keeps Campaign unlocks/stars/bests, stats, and the Daily
  solved-today lock/streak. Old progress backups migrate the
  same way on import.

## 1.55 (versionCode 56) — 2026-12-13

- Android package renamed to `com.matedoku.app`; source tree is
  now `src/com/matedoku/app/` and the SharedPreferences file is
  `matedoku`. This is a new Android app identity: it installs
  beside the old app and progress does not carry automatically —
  export progress in the old install, import it in the new one,
  then uninstall the old app.

## 1.54 (versionCode 55) — 2026-12-13

- Hint bubble taller: more vertical padding, 15sp text at 1.3
  line spacing, up to 6 lines, min height — chain text reads
  without crowding or clipping.
- Swipe left/right on the hint bubble only to move between the
  three ladder stages (Nudge / Chain / Do this), clamped at the
  ends with dot + arrow indicator; board visuals follow the
  stage. Free within the paid ladder; ✕ close, board-tap
  dismissal and no-timeout unchanged.

## 1.53 (versionCode 54) — 2026-12-12

- Portrait-only: MainActivity locked to portrait orientation;
  the game no longer rotates to landscape.

## 1.52 (versionCode 53) — 2026-12-12

- Zen mode is Endless-only: Daily and Campaign always use hearts,
  hint budget and timer pressure; Settings toggle removed there and
  the out-of-hearts Zen shortcut only appears in Endless. Legacy
  global Zen preference migrates to the Endless preference and is
  restored when returning to Endless; historical Zen records and
  in-progress attempt flags are preserved.

## 1.51 (versionCode 52) — 2026-12-12

- Undo barrier on failed hit: a wrong Mate placement (or timeout
  strike) clears the undo stack, so the red X and lost heart can
  never be undone, nor can any earlier move. Later moves remain
  undoable back to the barrier.

## 1.50 (versionCode 51) — 2026-12-11

- Campaign simplified: swipe/chevrons and per-level snapshots removed; one active board. Level jump is intentional via game-menu unlocked-level grid, with warning when an unfinished started board would lose progress. Completed levels show solved board; Replay manual.

## 1.49 (versionCode 50) — 2026-12-11

- Campaign state persisted per level: swipe away and back restores in-progress/completed board exactly; navigation no longer abandons. Board page-swipe removed (board drag paints X only); swipe outside board + chevrons navigate.

## 1.48 (versionCode 49) — 2026-12-11

- Campaign: revisiting a completed level (swipe/menu) shows the solved board, not a blank reset. Replay/Restart is manual opt-in only.

## 1.47 (versionCode 48) — 2026-12-11

Campaign swipe fixed and widened: the touch listener now
consumes ACTION_DOWN (returning false meant Android never
delivered ACTION_UP to the non-clickable info bar, so swipe
never fired). Swipe works on header/info/empty areas outside
the board (root, top bar, spacers, strip, bottom bar), left
= next unlocked, right = previous, 48dp mostly-horizontal.
Chevron hints flank the level label in Campaign (dimmed at
boundaries, tappable). Board page-swipe: fast (>=0.35dp/ms),
long (>=96dp), mostly-horizontal (|dx|>=3|dy|, <=600ms) flick
on the board pages prev/next unlocked and rolls back any X
paint from that stroke; slow/short drags still paint X.

## 1.46 (versionCode 47) — 2026-12-11

Per-mode independent streaks: Daily consecutive days, Campaign/Endless any solve +1 (replay counts), abandon/restart after first Mate breaks that mode only. Flame shows current mode streak labelled; stats cards for each. Fixed Endless win touching Daily streak.

## 1.45 (versionCode 46) — 2026-12-11

Flame streak sanitize: stored dailyStreak is bounded by the
actual consecutive Daily solve run in history (legacy
aggregate seeded an impossible 20); impossible values reset
in prefs, best streak bounded likewise. Flame is Daily-only.

## 1.44 (versionCode 45) — 2026-12-11

Campaign replay: completed levels can be replayed anytime
(game menu Replay level / Restart / swipe back). Best stars
and best time per level are kept and only improve; attempts
per level counted and shown; history rows labelled replay;
personal-best records update only on a faster solve.

## 1.43 (versionCode 44) — 2026-12-11

Campaign swipe: horizontal swipe on the info bar goes to
previous (right) / next unlocked (left) level. Board drag
unchanged (still paints X); swipe needs 64dp, mostly
horizontal, and stops at unlocked boundary.

## 1.42 (versionCode 43) — 2026-12-11

Streak is Daily-only: removed legacy Endless/solve streak
from stats, completion and info bar (flame always shows
daily streak); stats card now Campaign stars. Aggregate
streak fields retired (0 placeholders, old saves decode);
legacy endless abandoned-record path removed.

## 1.41 (versionCode 42) — 2026-12-11

Settings export/import progress via system file picker
(no permissions): full backup file restores campaign,
stats, settings and saved boards after a reinstall.

## 1.40 (versionCode 41) — 2026-12-11

Android Auto Backup rules: matedoku SharedPreferences
included in cloud backup and device transfer, so a
reinstall on the same Google account can restore progress.

## 1.39 (versionCode 40) — 2026-12-11

Stable debug signing: build.sh prefers the pinned
workspace keystore (../matedoku-signing/debug.keystore)
over ~/.android, which is regenerated on VM replacement
and broke in-place updates (signature mismatch forced
uninstall, wiping progress). Cert fingerprint unchanged
from v1.25–v1.38, so this installs over them. If an
older build with a different cert is installed, one last
uninstall is needed; after that updates preserve progress.

## 1.38 (versionCode 39) — 2026-12-11

Mode selector row aligned: baseline alignment off
(15sp labels vs 22sp + shifted chips and clipped
bottoms), all three buttons equal 52dp height with
vertical padding. Daily / Campaign / + sit flush.

## 1.37 (versionCode 38) — 2026-12-11

Game pill chevron spacing fixed: width budget covers the
real text start plus a 12dp gap before the chevron, and
the top-bar game button is wider so the pill is not
capped. "Campaign" no longer touches the chevron.

## 1.36 (versionCode 37) — 2026-12-11

Game selector: Daily left, Campaign centre, Endless as
a + button on the right (random grid, no stats).

## 1.35 (versionCode 36) — 2026-12-11

Game pill sizes to its text; Campaign pill no longer
collides with the chevron or spills the level digit
(level stays in the info bar as Lv N/200).

## 1.34 (versionCode 35) — 2026-12-11

Campaign level shown in the info bar next to the grid
size (e.g. "7x7 · Lv 42/200"); Daily/Endless unchanged.

## 1.33 (versionCode 34) — 2026-12-11

Launch opens Daily by default; when today's Daily is
already solved, launch opens Campaign at the saved level
instead. Last-used mode no longer decides the launch
screen; all three saved board slots still restore exactly.

## 1.32 (versionCode 33) — 2026-12-11

Campaign expanded 120 → 200 levels: six size chapters
(5x5 x28, 6x6 x30, 7x7 x32, 8x8 x34, 9x9 x36, 10x10 x40),
target grade rising within/across chapters to an Extreme
10x10 finale at level 200. Stars/unlock carry over from the
120-level ladder; menu shows total stars (max 600) and a
Latest unlocked jump. Chapter shape lives in GameConfig.

## 1.31 (versionCode 32) — 2026-12-11

Campaign mode: 120 deterministic levels, small/easy to
large/hard ramp, level numbers shown in Campaign only,
unlock next, stars/clean per level, retry same board,
separate campaign slot, stats tracked. Menu Daily/Endless/
Campaign. Clear stats wipes campaign progress.

## 1.30 (versionCode 31) — 2026-12-11

Endless is random and never repeats: master RNG seed at first
launch persisted for app lifecycle, global board index, seen
board hashes rejected, current seed persisted for exact restore.
Clearing stats resets seed/seen (only repeat path). Daily
unchanged deterministic. Endless tracks no
stats/records/streaks/history.

## 1.29 (versionCode 30) — 2026-12-11

Hint overlay timeout removed entirely: no auto-fade, no
countdown. The hint stays until the banner's explicit ✕
close button, a board tap (still counts as your move), or
another explicit dismissal. Hints were expiring unread.

## 1.28 (versionCode 29) — 2026-12-11

App version (versionName + versionCode, read from the
installed package/manifest) shown in subtle muted text at
the bottom of the Settings and Help sheets. Not on the
main screen.

## 1.27 (versionCode 28) — 2026-12-11

Centralized tunables: new `GameConfig.java` is the single
file for board sizes, par table, daily ramp budgets/ranges,
generation caps, hearts, hint budget/fade, draft caps,
settings defaults, storage caps and UI sizing. No behaviour
change; existing constants delegate to it. Colours stay in
`Theme.java`; enum-like codes stay with their classes.

## 1.26 (versionCode 27) — 2026-12-11

Hint overlay fade 6 s → 15 s (owner feedback: 6 s too short to
study a deduction; board-tap dismissal remains the primary exit,
timer is a backstop). Matches the web build. No other change.

## 1.25 (versionCode 26) — 2026-12-11

Hint ladder clarity (owner-confirmed design, every technique).

- Step 1 Nudge = look at these cells/regions/lines (involved
  cells highlighted, technique + coordinates/colour names, no
  answer). Step 2 = plain-language reasoning chain. Step 3 =
  explicit "place Mate at row R, column C / X these cells".
  Applies to blocked, singles, pointing, locking, subset, arc
  and the honest nudge fallback.
- Guards: never hint a satisfied row/column/region; never ring
  already-X/auto-X/eliminated cells (blocked suspects excepted);
  locking now skips satisfied columns; singles ring live
  candidates only.
- Region boundaries darker/thicker for similar-hue readability.

## 1.24 (versionCode 25) — 2026-12-11

10x10 + Extreme tier (owner request). Daily unchanged: 7x7,
Master weekends only, Extreme-grading daily candidates cap at
Master so daily boards do not move.

- **10x10 Endless size:** level band 101+, menu chip, draft cap 3,
  10th region colour (Frappé lavender), records/stats grids gain
  the 10x10 row.
- **Extreme grade (6)** above Master: grader needs >=2 deep-
  contradiction stalls (Master = exactly 1). Menu chip, Help grade
  list, mauve pill, generation filtering with size-scaled caps
  (80 / 24 at 9x9 / 16 at 10x10, closest on cap).
- Par table extended: Extreme column + 10x10 row (DESIGN §9).
- Stats aggregates + personal bests grids extended to 6x6;
  legacy 5x5 aggregate encoding still decodes.
- Records grid Normal/Zen parameter fix (both grids showed the
  current mode).

## 1.23 (versionCode 24) — 2026-12-11

Transient-overlay fix (owner feedback). No grade/par/daily change.

- **Hint highlight never permanent:** auto-fades after ~6 s,
  dismisses on next board interaction without consuming it,
  banner tap ("✕ tap to dismiss") clears hint + draft overlays in
  one tap. Step-3 glow clears too. Entering Draft clears the hint
  highlight; hint while drafting clears ghosts and exits Draft.
- **Draft pop-up removed entirely:** no toast/banner on entering,
  leaving, or clearing Draft — frame/chip/badge signalling only.
- `OverlayPolicy` pure class + harness coverage.

## 1.22 (versionCode 23) — 2026-12-11

Refactor release, no behaviour change. Grades, par times, daily
seeding, persistence keys/encodings and zero permissions unchanged.

- **MainActivity god-class split** (5,022 → ~934 lines): Theme,
  Assets, Logo/Help/Hearts/Bubbles views, IconView, BoardView
  (behind a Host interface), Sheets, StatsSheets, GameStore
  persistence adapter, Chrome layout/status, GameController,
  TimerDialogs — each extraction an isolated commit, compile-
  checked; full harness green. Class map in DESIGN.md §16.1.
- `test.sh` now compiles every pure-Java src file (skips files
  importing `android.*`) instead of excluding MainActivity by name.

## 1.21 (versionCode 22) — 2026-12-11

Clean-solve semantics release. Grades, par times, and daily seeding
unchanged; still zero permissions.

- **Autofinish can still be clean** (owner decision): clean solve =
  no hearts lost + no hints used (Zen mistakes still disqualify);
  Finish it no longer disqualifies. The Autofinished badge stays as
  a neutral label and can appear alongside Clean in completion,
  stats, records ("clean · autofinished"), history, and share text.
  No "not a clean solve" wording is caused by autofinish.
- Pre-v1.21 history rows and personal-best entries that stored
  clean=false solely because of autofinish heal on decode when
  hearts/hints (and strikes/restarts where stored) are all zero.
- Harness coverage for clean autofinish, hinted/heart-lost
  autofinish staying unclean, and legacy clean healing.


All notable changes to Matedoku. Versions before 1.11 were local builds;
1.11 is the first version prepared for public release.

## 1.20 (versionCode 21) — 2026-12-11

New-grid flow release. Grades, par times, and daily seeding
unchanged; still zero permissions.

- **Staged Endless new-grid selection** (owner request): grid-size
  and difficulty chips in the game menu no longer deal a board the
  moment one is tapped. Both stage a selection in the NEW PUZZLE
  section; the current board is untouched until the explicit
  **Create N×N · Difficulty** button applies both at once. Create
  with no change deals the next board, difficulty-only redeals the
  current level at the new preference, and a size change jumps to
  that size band's first board. Closing the menu discards the
  staged selection. The discard on Create still passes through
  the v1.19 abandonment gate (unstarted boards record nothing).
- Choice chips restyle in place when tapped, so staged selections
  are visible without closing the sheet.
- Harness coverage for the staged target-level rules.

## 1.19 (versionCode 20) — 2026-12-11

Abandonment-semantics release. Grades, par times, and daily seeding
unchanged; still zero permissions.

- **Abandoned only after the first Mate** (owner decision): an
  attempt counts as started only once a Mate has been placed, a
  heart lost, or a hint credit spent. Discarding an Endless board
  before that — New puzzle, Restart, grid-size or difficulty
  change, including discarding the saved slot from the Daily
  screen — records **nothing**: no abandoned/restarted row, no
  endless-streak reset, no restart tally. X marks, draft ghosts,
  timer elapsed, and menu browsing do not start an attempt, so
  changing size/difficulty is free until the first Mate. This
  replaces the old "no actions and under 5 s" skip rule.
  Heart-exhaustion restarts still record (hearts lost qualify).
- Snapshot codec **v7** persists the mate-placed flag; v6 and
  earlier saves derive it from a Mate on the grid (a Mate placed
  and removed before upgrading discards unrecorded — the safe
  side).
- Harness coverage for the started rule (unstarted X/timer spam,
  Mate/heart/hint starts) and v7/legacy-v6 snapshot behaviour.

## 1.18 (versionCode 19) — 2026-12-11

Daily grade-ramp + draft double-tap release. Par times unchanged; the
Daily board changes deliberately and versioned (algorithm 1, below);
still zero permissions.

- **Daily grade ramp — Master is weekend-only** (from **2026-12-14**, a
  Monday, so the first ramp week runs Mon–Sun intact). The Daily stays
  7×7 every day, but the target grade now ramps through the week:
  Mon Easy–Medium, Tue Easy–Hard, Wed Medium–Expert, Thu Hard–Expert,
  Fri Expert, Sat Expert–Master, Sun Master. Weekdays are hard-capped
  at Expert — no weekday Master, ever. Implementation is a
  deterministic generate-and-test over a seed sequence
  (`seed(k) = splitmix64((dateInt XOR "MATEDOKU") + k·goldenGamma)`):
  phase A accepts the target range, phase B a widened range, phase C
  the hard cap only, with the earliest cap-satisfying board as fallback
  (`Puzzle.forDailyDetailed`; full portable spec + golden test vectors
  in [DAILY-SPEC.md](DAILY-SPEC.md), reproducible with
  `tools/DailyVectors.java`). `seed(0)` is the legacy seed, so a date
  whose legacy board already fits its target keeps that exact board.
- **No mid-day board changes:** dates before 2026-12-14 keep their
  legacy boards exactly, and an in-progress or solved daily dealt under
  the legacy algorithm keeps that board after upgrading. **Snapshot
  codec v6** stores the algorithm the board was dealt under
  (`GameState.dailyAlgo`); v5 and earlier saves decode as legacy.
- **Draft double-tap is exit-only — it never commits.** Double-tapping
  anywhere in Draft (on a ghost or elsewhere) now exits Draft and
  clears every ghost; no Mate is placed and no heart can cost. This
  supersedes the v1.12 behaviour where double-tapping a ghost committed
  it as a real Mate. The "Double-tap exits Draft" Settings toggle
  (default on) still controls it: with the toggle off, double-taps just
  toggle ghosts and Draft stays on. `DragStroke.DT_COMMIT_GHOST` is
  removed; one undo snapshot restores the ghost board.
- Harness coverage for the ramp (weekday math, cutoff, golden vectors,
  determinism, cap sweep), the v6 snapshot marker / v5 legacy decode,
  and exit-only double-tap on every cell state.

## 1.17 (versionCode 18) — 2026-12-11

Personal-bests release. Grades, par times, and daily seeding unchanged;
still zero permissions.

- **Personal bests / records** (new pure-logic `PersonalBests.java`):
  fastest eligible solve per board size (5×5–9×9) × grade (Easy–Master)
  × mode, with **Normal and Zen in separate grids, never mixed**; Daily
  and Endless solves share a grid within their mode. Grids live in
  Stats → Records, and the completion card / share text badge a first
  record, a new record, or a tie.
- **What counts:** assisted solves count — hints spent, hearts lost,
  mistakes, and restarts of the same board do not disqualify a solve.
  Finish-it (autofinished) solves count in Normal, badged
  **autofinished** and never clean. A record is badged **clean** only
  for a clean, never-restarted solve, otherwise **assisted**. A board
  Zen touched at any point during the attempt counts as Zen, even if
  Zen is toggled back off before the last Mate
  (`AttemptTracker.zenUsed`). Comparison is by whole seconds: matching
  the standing best ties it and the earlier record (date and badge)
  stands.
- **Persistence + backfill:** records are stored separately from the
  capped history log, so a record survives its history row ageing out,
  and the grids are backfilled/healed from the history log on upgrade.
  Migration limit: history rows written before 1.17 carry no Zen flag,
  so those solves backfill into Normal even if played in Zen; rows from
  1.17 on carry the flag (`Stats.Record.zen`, 16-field log rows) and
  backfill into their true grid. Stats reset clears the records too.
- **Snapshot codec v5** persists the attempt's Zen-touched flag and the
  solved board's record outcome, so reopening a locked Daily result
  replays the same record badge. v4 and earlier saves still decode: a
  reopened solved board shows the standing best without claiming a new
  record.
- Harness coverage for first/record/tie detection, assisted and
  autofinished badges, Normal/Zen separation, backfill (including
  legacy no-Zen-flag rows), encode/decode round-trips, and v4-save
  migration.

## 1.16 (versionCode 17) — 2026-12-11

Hint-ladder release. Grades, par times, and daily seeding unchanged;
still zero permissions.

- **Hints no longer cost hearts.** Hearts are lost only to wrong Mate
  placements — plus the opt-in "timeout costs a strike" timer mode, if
  the player enabled it. A hint can never fail or restart the board, and
  the old last-heart hint confirmation is gone.
- **Separate hint budget: 3 ladders per board attempt** (new
  `HintPolicy.BUDGET`), shown as a credits-left badge on the Hint button.
  **Zen mode has unlimited ladders** (they still count as hints, so a Zen
  solve with hints is not clean). With no credits left, a new-ladder tap
  is refused and hearts/board are untouched. The budget refills with each
  fresh attempt.
- **Three-step hint ladder** (new pure-logic `HintLadder.java`). One
  credit buys a whole ladder for one deduction: step 1 **nudge**
  (technique name + highlighted row/column/colour, no answer), step 2
  **elimination** (ringed forced-X squares), step 3 **reveal** (the Mate
  glows). Escalating the same deduction is always free — even with the
  budget exhausted; a new deduction costs a new credit. Deductions are
  computed from the player's current marks, simplest technique first
  (blocked unit → singles → pointing → locking → subset pair → arc
  consistency), with an honestly-labelled **Nudge** fallback (fewest-
  candidate colour, one verified elimination) instead of a faked
  technique; deep Master contradiction is not searched. Every reveal
  target and elimination is verified against the solution before it is
  shown. A solve using any hint step is not a clean solve.
- **Snapshot codec v4** persists the ladder state (step, technique, key,
  highlight/step-2 masks); the budget itself is the attempt hint counter.
  v3 and earlier saves still decode: a legacy glowing hint migrates to a
  revealed ladder, already-used hints count toward the new budget
  (clamped at 0 left if already over), and hearts already spent on old
  hints are not refunded.
- Harness coverage for the budget/escalation/Zen accounting, ladder
  soundness (targets and eliminations verified, manual-X contradictions
  handled), and v3-save migration.

## 1.15 (versionCode 16) — 2026-12-11

"Finish it" release. Grades, par times, and daily seeding unchanged;
still zero permissions.

- **Finish it — forced endgame** (new pure-logic `AutoFinish.java`).
  When at least one Mate remains and **every** remaining Mate is already
  a forced single **simultaneously** — each remaining row's candidate set
  is exactly its solution cell given the player's marks (manual X and
  wrong-guess red X count as eliminations; draft ghosts never eliminate)
  — a **Finish it** pill appears above the action bar. This is not a
  singles cascade: if placing one forced Mate would only then force the
  next, real deduction remains and the button stays hidden. A manual X
  on a solution cell also hides it until the mark is removed.
- Tapping it places all remaining forced Mates in a short cascade (input
  locked, draft ghosts cleared), with **no heart cost**. The solve counts
  normally — streak and daily lock included — but is recorded as
  **autofinished** and is **never a clean solve**, whatever else the
  attempt looked like. Completion sheet, share text, stats aggregates,
  and history rows all mark autofinished solves.
- Hidden in Draft mode, while paused, while generating, and on a
  solved/locked board. **Settings → Finish it** toggle, default **on**
  (including on upgrade); Help gains a Finish it row.
- **Stats format:** per-board records gain an autofinished field (15
  fields; pre-1.15 14-field records still decode, defaulting false) and
  aggregates gain an autofinished count. **Snapshot codec v3** adds the
  attempt autofinished flag; v2 and earlier saves still decode.
- Harness coverage for simultaneous-vs-cascade detection, manual/red-X
  and ghost candidate rules, visibility gating, and legacy stats/save
  migration.

## 1.14 (versionCode 15) — 2026-12-11

Keep-screen-awake release. Gameplay rules, grades, par times, daily
seeding, and stats format unchanged; still zero permissions.

- **Screen stays awake while playing.** The activity window (and each
  open sheet/dialog window, which are separate windows) now carries
  `FLAG_KEEP_SCREEN_ON` while the app is in the foreground, so the screen
  no longer dims or sleeps while you're thinking over a board. The flag
  is cleared explicitly on pause, so a backgrounded app never holds the
  screen. It needs no `WAKE_LOCK` — or any other — permission; the
  manifest still declares none.
- **Settings → Keep screen awake**, default **on** (including on upgrade
  from earlier versions). Turning it off restores the normal system
  screen timeout; the change applies immediately, Settings sheet
  included. The decision logic is the new pure-Java `ScreenAwake.java`,
  with harness coverage for the default, the preference key, and the
  on/off × foreground/background matrix.
- **Help** gains a SCREEN section explaining the setting.

## 1.13 (versionCode 14) — 2026-12-11

Draft-limit release. Grades, par times, and daily seeding unchanged; the
Daily board stays a fixed 7×7 every day — no weekly size/difficulty ramp
(see `docs/SPEC.md` §§2, 10).

- **Concurrent draft ghost cap by board size.** Ghost Mates are now capped
  by how many may be on the board *at once*: 5×5 → 1, 6×6 → 2, 7×7 → 2,
  8×8 → 3, 9×9 → 3 (new pure-logic `DraftLimit.java`). There is no
  per-game placement budget and no mode selector: removing or clearing a
  ghost frees its slot immediately. A tap that would exceed the cap places
  nothing and costs nothing (no heart, no action, no undo entry) — it just
  gives feedback (toast + shake) showing count/limit. Boards restored or
  undone from before 1.13 with more ghosts than the cap are trimmed to the
  first limit-many ghosts (row-major).
- **Count/limit badge + chip.** The Draft button always carries a
  `count/limit` badge (e.g. `2/3`, red at the cap) and the info-bar chip
  reads `DRAFT 2/3` while Draft is on, so the allowance is visible before
  tapping. Accessibility labels announce the count and limit.
- **Draft button reclick rule.** Tapping Draft while off enters Draft;
  tapping it again with ghosts showing clears them all (undoable) and
  *stays* in Draft; tapping again with no ghosts exits. Long-pressing
  Draft also clears ghosts in place.
- **Settings Draft section.** Settings gains a dedicated DRAFT section:
  Allow Draft, the ghost-limit table with this board's live count/limit,
  and Double-tap exits Draft (default on).
- **Snapshot codec v2.** Saved-game snapshots move to wire format v2,
  adding the double-tap-exits-draft setting. v1 saves (pre-1.13) still
  decode, with double-tap-exits-draft defaulting on and over-cap legacy
  ghosts trimmed on restore. The ghost cap itself is derived from board
  size, so no draft count is persisted beyond the ghosts in the grid.
- Harness coverage for the cap table, concurrent slot freeing, the
  reclick rule, legacy-ghost trimming, and v1-save migration.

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

- Hints cost a heart (with last-heart confirmation; superseded in 1.16
  by the separate hint budget); five technique
  grades (Easy/Medium/Hard/Expert/Master, arc consistency = Expert);
  draft mode with ghost placements and preview eliminations.

## 1.2 (versionCode 3)

- Difficulty/complexity grading and par timer (soft par / hard limit /
  timeout-strike modes; timer runs only while engaged).

## 1.1 (versionCode 2)

- **Matedoku** name and Catppuccin Frappé theme.

## 1.0 (versionCode 1)

- Initial release: daily + endless placement puzzle, 3 hearts,
  Zen mode, fully offline with zero permissions.
