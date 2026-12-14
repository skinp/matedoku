# Matedoku — Design Document

**Status:** Canonical design, 2026-12-11. This document supersedes
`docs/SPEC.md` as the single source of truth for game rules, algorithms,
UI, persistence, and platform behaviour. Where this document and any
other document disagree, this document wins; fix the other document.
**Audience:** Anyone implementing Matedoku on a new platform — in
particular the iOS app, which must be buildable from this file alone,
without reading the Android or web source.
**Reference implementation:** Android, **v1.26** (versionCode 27) in
this repo's `src/` tree — including personal bests (v1.17, §11.3),
the daily grade ramp / draft double-tap exit-only (v1.18, §§4.2, 6.3,
13.3), the started-attempt abandonment rule (v1.19, §11.4), and staged
new-grid selection (v1.20, §4.3), and clean-neutral autofinish
(v1.21, §§6.4, 11.2). The tables and algorithms below are transcribed from that
source and are **exact, not provisional**. `DAILY-SPEC.md` carries the
portable daily-seeding spec and golden vectors (§13.5) alongside this
document.

The key words **must**, **must not**, **should**, and **may** are
normative. Anything not listed as a platform allowance (§17.3) must
behave identically on Android, web, and iOS.

---

## 1. Overview and principles

Matedoku is a free, offline, ad-free placement puzzle. The placed piece
is a **Mate** (the Mate avatar head; an anchor ⚓ is the fallback glyph
where the artwork is unavailable).

Product principles, in priority order:

1. **Free forever.** No ads, no in-app purchases, no pay-to-continue,
   no accounts, no subscriptions. This is the point of the app.
2. **Offline and private.** The native apps make **zero network calls**
   and request **zero permissions** (iOS: no permission prompts of any
   kind for core play). Boards, streaks, stats, and records never leave
   the device. The only sanctioned exception is the web app's opt-in
   leaderboard (§15), which receives aggregates only.
3. **One puzzle, everywhere.** The Daily board for a given local date
   is bit-identical on every platform (§13). Grades, par times, hearts,
   hints, and stats definitions are shared and must not drift.
4. **Board-first.** The main screen is the board. Selectors, help, and
   explanatory copy live in sheets/menus, never on the main screen
   (§10).
5. **Honest difficulty.** Grades name the hardest reasoning technique a
   board actually requires (§8). Hints never fake a technique (§6.2).
   A board is labelled with its actual grade, never a requested one.
6. **No fail-lock, no punishment economy.** Losing all hearts retries
   the same board for free. Hearts are lost only to wrong Mate
   placements, plus one explicitly opt-in timer mode (§5).
7. **Tiny and dependency-free.** The Android app is plain Java with no
   AndroidX/Gradle. The iOS app should be plain Swift/SwiftUI with no
   third-party dependencies (§16). If it needs a framework download to
   build, it doesn't ship.
8. **Original code and art.** Matedoku is an original implementation
   inspired by a puzzle genre; see the disclaimer in §20.

Non-goals: multiplayer, accounts, cloud sync, social feeds, purchasable
content, notifications as an engagement mechanic, analytics, crash
reporting SDKs.

---

## 2. The game

- The board is an N×N grid divided into exactly **N colour regions**.
- Every region is a single **contiguous, edge-connected** group of
  cells (4-connectivity; diagonal-only contact does not connect).
- The player must place **exactly one Mate per row, per column, and
  per region** — N Mates total.
- **No two Mates may touch**, including diagonally: all 8 neighbouring
  cells of a Mate are forbidden for other Mates. (Equivalently, Mates
  in consecutive rows must be ≥2 columns apart; the row/column rules
  cover the rest.)
- Every generated board has a **unique solution**. A board with zero or
  multiple solutions must never be presented (§12 guarantees this).
- Board sizes: **5×5 through 10×10** in Endless; the **Daily is always
  7×7** (§4.2).

A board is won when all N Mates are placed on the solution cells.
Correctly placed Mates count toward the win; draft ghosts never do
(§6.3). Because placement is checked against the solution (§5), a
placed Mate is always a correct Mate.

### 2.1 Cell states

Each cell is in exactly one **stored** state:

| Value | Name | Meaning |
|---|---|---|
| 0 | `EMPTY` | nothing marked |
| 1 | `MANUAL_X` | player's own elimination mark |
| 2 | `MATE` | correctly placed Mate |
| 3 | `WRONG_X` | permanent red X from a wrong placement, this attempt |
| 4 | `DRAFT` | draft ghost Mate (hypothesis, unchecked) |

Two further marks are **derived, never stored**: **auto-X** (§7) and
**draft preview eliminations** (§6.3). They are recomputed from the
stored grid whenever needed, so they can never drift out of sync.

---

## 3. Modes at a glance

| | Daily | Endless |
|---|---|---|
| Size | always 7×7 | 5×5–10×10 |
| Source | deterministic from local date (§13) | deterministic from internal level + difficulty preference (§4.3) |
| Grade | weekday ramp, Master weekends only (§4.2) | whatever generates, or generate-and-test toward a preference (§4.3) |
| Restart | **no manual restart, ever** | manual Restart available |
| Once solved | **locks for the rest of the local day** | Next puzzle deals the next board |
| Streak | per-mode independent (flame = current mode) | Campaign/Endless any solve +1 |
| Records | shares the size×grade grids with Campaign (§11.3) | none (stat-free) |

**Zen** is an Endless-only modifier (§4.5), toggled in Settings
while in Endless. Daily and Campaign never use Zen.

---

## 4. Modes in detail

### 4.1 Shared attempt lifecycle

An **attempt** is one play-through of one board. It starts fresh
(hearts 3, hint budget 3, counters zeroed, clock at par) when a board
is dealt or restarted, and ends when the board is solved, restarted,
or abandoned. Every ended attempt is recorded in stats exactly once,
subject to the started-attempt rule (§11.1).

### 4.2 Daily

- One 7×7 board per **local calendar date**, deterministically seeded
  (§13) so every player on every platform gets the same board for the
  same local date. Timezone changes simply change which local date —
  and therefore which board — is "today"; there is no server clock.
- **Grade ramp (owner decision, 2026-12-11; Android v1.18).** The
  Daily is fixed at 7×7 every day — size never ramps — but its
  **target grade ramps through the week**: gentler Monday/Tuesday,
  harder Wednesday–Friday, hardest at the weekend. **Master is
  weekend-only; weekdays are hard-capped at Expert.** Exact target
  ranges (transcribed from the v1.18 source, `Puzzle.DAILY_TARGET`;
  weekday of the local date, Mon=1 … Sun=7):

  | Weekday | Target grades | Widened range (phase B, §13.3) |
  |---|---|---|
  | Mon | Easy–Medium | Easy–Hard |
  | Tue | Easy–Hard | Easy–Expert |
  | Wed | Medium–Expert | Easy–Expert |
  | Thu | Hard–Expert | Medium–Expert |
  | Fri | Expert | Hard–Expert |
  | Sat | Expert–Master | Hard–Master |
  | Sun | Master | Expert–Master |

  The ramp takes effect for dates **≥ 2026-12-14** (a Monday, so the
  first ramp week runs Mon–Sun intact). Earlier dates keep their
  legacy boards exactly (§13.2). This decision **supersedes** the
  earlier same-day "no weekly ramp of any kind" decision recorded in
  `docs/SPEC.md` Drafts 0.4–0.6; the size half of that decision
  (always 7×7) stands, the grade half does not. See the decisions
  log (§18).
- **Daily lock.** Once solved, the daily locks for the rest of that
  local day: the final board is shown locked (taps, hint, draft, and
  undo blocked), the completion sheet can be reopened (game menu →
  "View result"), and sharing stays available — but there is **no
  replay and no manual restart of the Daily, solved or not**. The
  game menu does not offer Restart in Daily mode, and hides the
  grid-size/difficulty sections entirely (hidden, not disabled —
  Endless-only controls must not be able to disturb the daily slot).
  A solved daily shows a locked final-state card with View result /
  Share (§10.6).
- The one exception to the lock is a player-initiated stats reset
  (§11.5), which clears the solved-daily record and reopens today.
- Mid-attempt restarts forced by the game (heart exhaustion §5,
  hard-limit timer §6.1) remain available in Daily until solved.
- A new local day always deals a brand-new daily, finished or not. A
  stale unfinished daily is discarded by rollover and is **not**
  recorded as abandoned (§11.4).
- An in-progress or solved daily dealt under the legacy algorithm
  keeps that exact board after an app upgrade, even on/after the ramp
  cutoff: the dealt-under algorithm is stored in the board snapshot
  (§14.2) and regeneration uses it. Upgrading must never change
  today's board mid-day.

### 4.3 Endless

- Boards of 5×5–10×10, generated on demand, with an optional difficulty
  (grade) preference: **Any, Easy, Medium, Hard, Expert, Master, Extreme**
  (internal values 0–5; default Any).
- Progression is driven by an internal **level** counter. Level
  determines size in bands of 20: levels 1–20 → 5×5, 21–40 → 6×6,
  41–60 → 7×7, 61–80 → 8×8, 81–100 → 9×9, 101+ → 10×10 (`sizeForLevel`). The grid-size
  selector jumps to the first level of that size's band (5×5→1,
  6×6→21, 7×7→41, 8×8→61, 9×9→81, 10×10→101). Size and difficulty are
  chosen together in the game menu's NEW PUZZLE section: chips only
  **stage** a selection and the current board is untouched until
  the explicit **Create** button applies both and deals (v1.20).
  Create with no change deals level+1; difficulty-only redeals the
  current level at the new preference; a size change (with or
  without difficulty) jumps to that band's first level. Closing
  the menu discards the staged selection.
  Solving increments an internal completed count but does not itself
  advance the level; the completion sheet's "New puzzle" does.
- **Level numbers are internal only and must never be shown to the
  player** — not in the menu, completion, stats, or share text.
  Progression drives size bands and stats records, nothing
  player-facing.
- Endless boards are random and never repeat (v1.30): a master RNG
  seed is generated at first launch and persisted for the app
  lifecycle; each new board draws the next global board index from
  the stream, and seen board hashes (regions+solution) are rejected.
  Current board seed/index persist for exact restore. Clearing stats
  resets master seed/index/seen — the only repeat path. Seed
  epoch 2 (v1.56) also forced a fresh master seed/index/seen.
  Endless
  tracks NO stats/records/streaks/history: one-and-done random grids
  (seen hashes only prevent repeats). Daily stays
  deterministic. With a grade preference set, generation is
  generate-and-test toward that grade with a rarity-scaled attempt
  cap; on cap, the closest grade wins and the board is labelled with
  its **actual** grade (§12.5).
- The current Endless board persists across mode switches and
  relaunches (§14) until the player explicitly discards it (New
  puzzle / size / difficulty change). A discarded board is not
  replayable, and discarding records the attempt as abandoned
  only if it had started (§11.4). Restart keeps the same board (§5).

### 4.4 Campaign

200 deterministic levels (v1.32, expanded from 120): six size
chapters — 5x5 levels 1-28, 6x6 29-58, 7x7 59-90, 8x8 91-124,
9x9 125-160, 10x10 161-200 — target grade preference rising
within/across chapters (Easy at level 1 to Extreme at the
level-200 10x10 finale; a chapter may start one grade below the
previous chapter's end because the size step is the difficulty
step). Chapter counts and grade endpoints live in GameConfig
(CAMPAIGN_CHAPTER_LEVELS / CAMPAIGN_GRADE_START / _END); each
level's board is a pure function of its level number (own
epoch-2 seed domain `CAMPAIG2`, §13.3), so retries/relaunches
deal the identical grid; epoch migration keeps unlocks/stars
while boards change. Level
numbers shown in Campaign only, solving unlocks next, stars per
level (clean=3, 600 max, total shown in the game menu with
previous/next/latest-unlocked navigation), retry same board,
separate saved slot, stats tracked. Stars persist as one digit
per level; a 120-digit string from v1.31 decodes with levels
121-200 at zero, so progress carries over. Clearing stats wipes
campaign progress/unlocked/stars. Completed levels can be
replayed anytime (v1.44): best stars/time per level only
improve, attempts per level counted, history labelled
replay, records update only when faster. Menu mode selector:
Daily / Endless / Campaign.

### 4.5 Zen

Zen is an Endless-only modifier toggled in Settings while in
Endless (default **off**; v1.52). Daily/Campaign force Zen off and
hide the toggle; the legacy global preference migrates to the
Endless preference. In Zen:

- **No strike pressure:** wrong placements cost no hearts (they still
  leave a red X and count as mistakes/strikes in stats).
- **No timer pressure:** the clock accrues elapsed time for stats
  only; the board timer displays `∞` and no timeout consequence of
  any kind can fire (§6.1).
- **Unlimited hint ladders** (no hint budget, §6.2); hints still
  count, so a Zen solve using hints is not clean.
- **Historical records:** pre-v1.52 Zen attempts/records keep their
  Zen flag; Endless itself is stat-free, so no new Zen records are
  created. Toggling Zen preserves elapsed/remaining clock state.
- Hearts display shows the Zen state ("Zen mode, no hearts") rather
  than filled hearts.


---

## 5. Hearts and strikes

- The player starts each attempt with **3 hearts**.
- Placing a Mate on a **wrong** cell costs **one heart** (a strike)
  and leaves a **permanent red X** (`WRONG_X`) on that cell for the
  rest of the attempt. The red X cannot be removed by tapping, undo,
  or clearing drafts; it is cleared only when the attempt restarts.
  Tapping a red X is a no-op.
- **Hearts are lost only to wrong Mate placements** — with exactly one
  opt-in exception: a timeout in "timeout costs a strike" timer mode
  (§6.1), which the player must explicitly enable. In particular,
  **hints never cost hearts** (§6.2), drafts never cost hearts
  (§6.3), Finish it never costs hearts (§6.4), and there is no
  last-heart hint flow: a hint can never fail or restart the board.
- Removing a correctly placed Mate is free and unlimited.
- **Heart exhaustion** (third strike, Daily or Endless): a lose dialog
  ("Out of hearts") offers **Try again** or **Zen mode**. Either
  choice **restarts the same board** — placements and red X marks
  cleared, hearts refilled to 3, attempt counters and clock reset,
  hint budget refilled — and the exhausted attempt is recorded in
  stats as **restarted** (§11). Choosing Zen also switches Zen on.
  There is **no fail-lock**: retries are free and unlimited, and the
  player keeps retrying the identical puzzle until it is solved (at
  which point a Daily locks, §4.2).
- The same restart-and-record rule applies to a manual Restart in
  Endless (unavailable in Daily) and to hard-limit timer restarts
  (§6.1). Restart pushes an undo snapshot of the pre-restart board,
  increments the board's restart count, and clears drafts.
- Restarting after strikes does **not** break the daily streak: it
  counts solving on the day regardless of attempts. Streaks are
  Per-mode independent streaks (v1.46).
- **Undo cannot undo a failed hit.** A wrong Mate placement (or
  timeout strike) is an undo barrier: it clears the undo stack, so
  neither the red X / lost heart nor any earlier move can be undone.
  Moves made after the strike remain undoable back to the barrier.
  Hearts never increase via undo; red X persists for the attempt.
- **Zen:** no hearts are ever lost and there is no strike restart.

---

## 6. Tools: timer, hints, draft, Finish it, undo, pause

### 6.1 Timer and par

Each board has a **par time** by size × grade (§9). Timer behaviour is
a player setting with three modes (default **Soft par**):

1. **Soft par** — passing par is only noted (overtime shown, one
   toast); play continues with no penalty.
2. **Hard limit** — reaching par **restarts the board** (same puzzle,
   fresh attempt, recorded as restarted).
3. **Timeout costs a strike** ("Strike") — reaching par costs **one
   heart** (subject to the third-strike restart rule, §5; hearts
   lost/strikes counters increment) and a fresh par window begins.
   Elapsed time keeps accruing across windows.

Timer invariants, all modes:

- The timer runs **only while the player is actively engaged with
  that board**: app foregrounded, no sheet/dialog open, not manually
  paused, not generating, board not done, and that mode's board on
  screen. It pauses on backgrounding, sheet open, manual pause, and
  mode/board switch, and resume re-bases the clock so the paused
  interval never counts.
- **No timeout consequence on an inactive board:** time away must
  never cause a strike, restart, or lost hearts on return. Expiry
  events fire only from a tick during active play, exactly once per
  par window.
- Elapsed time accrues for stats even in Zen, but Zen has no timeout
  consequence and the countdown does not run.
- Changing timer mode or toggling Zen preserves elapsed/remaining;
  neither resets the clock.
- **Display is countdown-to-par:** the board clock shows time *left
  to par* while under par and `+` over-par time past it, labelled as
  such in help text and the accessibility description, so the number
  is never mistaken for elapsed time. It turns Frappé red when
  overtime or under 30 s remain. In Zen it shows `∞`. Completion
  deltas use the same wording ("left under par" / "over par").
  Tapping the timer pauses/resumes (manual pause, §6.6).
- Reference tick cadence is 250 ms; display granularity is whole
  seconds (`m:ss`, `+m:ss` overtime). Personal-best comparison is by
  whole seconds (§11.3).

### 6.2 Hints — the three-step ladder and hint budget

Hints are a **ladder**, not a one-tap reveal, on their own budget,
**separate from hearts**.

- **Budget:** each attempt gets **3 hint ladders**. The Hint button
  badge shows credits left (red at 0; `∞` in Zen). In **Zen ladders
  are unlimited** but still count as hints. The budget refills with
  each fresh attempt (restart, heart-exhaustion retry, new board).
- **One credit buys a whole ladder** for one deduction, in three
  steps:
  1. **Nudge** — "look at these cells/regions/lines": technique
     name plus every involved cell/region/line highlighted
     (yellow wash + outline), named in plain language with
     coordinates/colour names. No answer, no conclusion.
  2. **Chain** — the rough reasoning chain you should think
     about, plain-language numbered steps naming the involved
     cells/regions/lines and why they force the outcome; forced-X
     squares ringed (peach ring + X).
  3. **Do this** — explicit action: "Place the Mate at row R,
     column C" and/or "X these cells: …"; the Mate's square glows.
  This shape applies to **every** technique class (blocked,
  singles, pointing, locking, subset, arc, nudge fallback —
  fallback chain is honest that no short forced chain was found).
  Guards: never hint a satisfied row/column/region, never ring an
  already-X/auto-X/already-eliminated cell (blocked suspect marks
  excepted), every deduction advances the live board. Region
  boundaries render darker/thicker than same-region lines so
  similar hues (teal/sky, mauve/lavender) stay readable.
  A banner names the step and technique with a one-line explanation
  (exact copy in §6.2.2). Escalating the **same** deduction is
  **always free**, even with the budget exhausted; re-tapping an
  already-revealed ladder is free and counts nothing again. A **new**
  deduction (previous one resolved or superseded) starts a new ladder
  and costs a new credit. With no credits left, a new-ladder tap is
  **refused** — hearts and board untouched, explanatory toast +
  accessibility announcement. Marking an elimination or an unrelated
  X keeps the same deduction current, so escalation stays on the
  paid ladder. Placing the hinted Mate resolves and clears the
  ladder; other Mate placements / wrong guesses clear the ladder
  visuals (the paid identity is retained where the deduction is
  still current); undo clears visuals but never refunds the credit.
- **Hints never cost hearts** and can never fail or restart the board.
- **Hint overlay has no timeout** (v1.29; auto-fade removed
  after hints expired unread): it stays until the banner's
  explicit ✕ close button, the next board interaction
  (tap/drag/draft toggle — the tap still counts as the player's
  move), or another explicit dismissal. The ✕ clears hint
  **and** draft overlays together. Entering Draft clears the
  hint highlight; asking for a hint while drafting clears
  ghosts and exits Draft first, so the overlays never stack.
  Dismissal keeps the paid ladder identity, so re-tapping Hint
  escalates free.
- **Hint bubble** (v1.54): tall, roomy card — generous vertical
  padding, 15sp text at 1.3 line spacing, up to 6 lines, min
  height, no clipping. **Swipe left/right on the bubble only**
  moves between the three ladder stages (left = next, right =
  previous), clamped at stages 1 and 3 with no wrap; a dot
  indicator (`‹ ● ○ ○ ›`, arrows absent at bounds) shows the
  stage. Board visuals follow the displayed stage (highlight
  steps 1–2, rings step 2, glow step 3), so both stage masks
  are retained for the ladder's life and persisted. Swiping is
  free within the paid ladder (one credit bought all stages),
  needs a mostly-horizontal gesture past ~48dp, and can never
  dismiss the hint or reach the board as a move. Tapping Hint
  still escalates the same ladder free.
- Hint usage (ladders used) is recorded in stats; a solve using
  **any** hint step is not a clean solve (§11.2).
- Hint is unavailable while generating, on a done/locked board, or
  during the Finish-it cascade; while manually paused it prompts to
  resume first. If every Mate is placed, it reports so and charges
  nothing.
- **Migration:** attempts saved before the budget existed counted hint
  taps in the same counter; those hints count toward the budget as-is
  (credits left clamp at 0 if already over) and hearts already spent
  on old hints are not refunded (§14.3).

#### 6.2.1 Deduction search (exact)

Deductions are computed from the player's **current marks**, simplest
technique first, mirroring the grader tiers (§8) on the current
candidate grid. A **candidate** cell is `EMPTY` or `DRAFT` and not
eliminated by a placed Mate (row/column/region/touching, §7); manual
X and wrong-guess red X count as eliminations; draft ghosts never
eliminate anything. If any placed Mate is not on its row's solution
cell (unreachable in normal play) or all Mates are placed, there is
no deduction.

Search order — first hit wins; within each technique, scan in the
stated order:

1. **Blocked unit** (a manual X must be wrong): scan unit kinds
   colour, then column, then row; indices ascending; skip units
   whose Mate is already placed. A unit with **zero candidates** is
   blocked. Highlight = the whole unit; step-2 cells = the manual X
   marks in it (the suspects; if none, the whole unit); reveal
   target = that unit's solution cell. Names: "Blocked colour" /
   "Blocked column" / "Blocked row". Key:
   `BLOCKED:{region|col|row}{idx}:{targetR},{targetC}`.
2. **Singles**: row singles, then column, then colour; indices
   ascending; skip placed units. A unit with exactly one candidate
   whose cell **is** the solution cell (a singleton elsewhere means
   false marks — skip it). Highlight = the unit; step-2 = every
   other non-Mate cell of the unit. Names: "Row single" / "Column
   single" / "Colour single". Key:
   `{ROW_SINGLE|COLUMN_SINGLE|COLOUR_SINGLE}:{row|col|region}{idx}:{r},{c}`.
3. **Pointing**: regions ascending, skipping placed regions, needing
   ≥2 candidates. If the region's candidates all lie in one row
   (checked first) or one column, the eliminations are the candidate
   cells of that line outside the region. Requires ≥1 elimination,
   all sound (below). Highlight = region candidates + eliminations;
   reveal target = the region's solution cell. Key:
   `POINTING:region{g}:{row|col}{idx}`.
4. **Locking**: rows then columns, indices ascending (skip placed
   rows; a column whose Mate is placed has no candidates and cannot
   qualify). If a line's ≥2 candidates all lie in one unplaced
   region, eliminations are that region's candidate cells outside
   the line. Requires ≥1 sound elimination. Highlight = line
   candidates + eliminations; target = the line's (row) or region's
   (column) solution cell. Key: `LOCKING:{row|col}{idx}:region{g}`.
5. **Subset** (Hall): first the pair form — region pairs
   (g1<g2) ascending whose candidate rows (or columns) union
   to exactly 2 lines, eliminating other regions there; then
   the general Hall detector, k ascending from 2: a contiguous
   band of k rows/columns whose live candidates cover exactly
   k colours (those colours' Mates all land in the band), or
   k colours whose candidates fit in exactly k lines (those
   lines are claimed). Eliminations are the claimed colours
   outside the band / other colours inside the claimed lines,
   plus claimed squares touching a forced Mate (a claimed
   colour with one square in the band/lines). Within a k, a
   forced placement with a touching elimination is preferred.
   Example: bottom four rows covering only
   mauve/blue/pink/lavender force blue to its one band square;
   the mauve square touching it is out. Labelled **Subset**
   (Hard), never Chain/Nudge. Keys:
   `SUBSET:region{g1},region{g2}:{rows|cols}{unionMask}` and
   `SUBSET:HALL:{band|claim}{rows|cols}{lineMask}:regions{regionMask}[:forced|:touch]`.
6. **Arc consistency**: cells row-major, unplaced rows, candidate
   cells that are not the solution cell. A cell is arc-dead if some
   other unplaced row, or some other unplaced region, has **no
   candidate compatible with it** (different column, different
   region, not touching). Witness search: rows ascending first, then
   regions ascending (region witness must have ≥1 candidate).
   Highlight = the dead cell + witness unit's candidates; step-2 =
   the dead cell alone; target = the solution cell of the dead
   cell's row. Key: `ARC:{r},{c}:{row|region}{idx}`.
7. **Nudge fallback** (honestly labelled, no technique claimed): the
   unplaced region with fewest candidates (ties: lowest region id;
   must have ≥1 candidate). Highlight = its candidates; step-2 = the
   first candidate (row-major) that is not the solution cell, if
   any — one verified elimination only; target = the region's
   solution cell. Key: `NUDGE:region{g}`. Deep multi-step
   contradiction (Master) is **not** searched; such boards fall back
   here rather than faking a technique.

**Soundness (must):** every deduction's reveal target is a true
solution cell, and every step-2 elimination cell is verified **not**
to be a solution cell before the deduction is shown (blocked-unit
suspects excepted — they are the player's own marks). A deduction
whose eliminations would include the solution — only possible when a
manual X contradicts the board — is skipped, never shown.

**Ladder identity:** two deductions are "the same" if their keys are
equal, or (at step 3) their reveal targets are equal. The budget
decision order is: no deduction → already-revealed (free) →
escalate-same-ladder (free) → Zen (free, counts a hint) → budget
exhausted (refuse) → spend one credit, start at step 1.

#### 6.2.2 Hint banner copy

Banner text is `💡 {Step} · {Technique} — {explanation}`. Step names:
Nudge / Elimination / Reveal. Reveal (all techniques): "a Mate
belongs on the glowing square." Explanations:

| Technique | Step 1 (Nudge) | Step 2 (Elimination) |
|---|---|---|
| Blocked *unit* | "the highlighted unit has no square left for its Mate, so one of your ✕ marks there must be wrong." | "check the ringed ✕ marks: one of them is blocking this Mate. Remove the wrong mark, then tap Hint again." |
| Row/Column/Colour single | "look at the highlighted row/column/colour: only one square in it can still hold its Mate." (unit word varies) | "every other square in the highlighted unit is out (ringed ✕). One square remains." |
| Pointing | "every remaining square of the highlighted colour lies in one line. What does that force in that line?" | "the ringed ✕ squares can't hold a Mate: this colour's Mate must land in the highlighted line, so the rest of that line is out." |
| Locking | "every remaining square in the highlighted line is one colour. What does that force in that colour?" | "the ringed ✕ squares can't hold a Mate: this line's Mate claims the highlighted colour, so that colour is out elsewhere." |
| Subset | "count the highlighted lines against the colours that can still land in them. What does that force?" | "the highlighted lines and colours claim each other between them, so the ringed ✕ squares are out." (deduction text names the band, colours, forced Mate and touching square) |
| Arc consistency | "one highlighted square would leave another row or colour with nowhere to put its Mate. Which one?" | "the ringed ✕ square is out: putting a Mate there would strand another row or colour with nowhere to go." |
| Nudge | "no single forced step stands out from your marks. Look at the highlighted colour and count its remaining squares." (technique name omitted: `💡 Nudge — …`) | "the ringed ✕ square can't hold that colour's Mate." |

### 6.3 Draft mode

**No pop-up/banner on entering or leaving Draft** (v1.23, owner
decision): signalling is the lavender frame + DRAFT chip + button
badge only; Help explains Draft fully. (Draft-limit refusal still
toasts + shakes, as error feedback.)

Draft mode sketches hypothetical placements before committing.

- Draft placements are **ghosts**: translucent Mate artwork (≈45%
  opacity) with a dashed lavender ring, visually distinct from real
  Mates. Each ghost shows **faint preview eliminations**: empty cells
  it would eliminate (row/column/region/touching) get a faint crust
  dim plus a small translucent lavender X — clearly distinct from
  real auto-X, and suppressed where real auto-X already applies.
- **Concurrent ghost cap by board size:** at most **1 ghost on 5×5,
  2 on 6×6, 2 on 7×7, 3 on 8×8, 3 on 9×9, 3 on 10×10** at once. Ghosts within the
  cap may still mutually conflict — drafts are a thinking tool, not a
  partial solution — but the whole board must never be ghostable.
  The cap is **concurrent only**: no per-game placement budget, no
  cap/mode selector in Settings. Removing a ghost, clearing all
  ghosts, or undoing a ghost placement frees its slot immediately.
- A tap that would exceed the cap **places nothing and costs
  nothing** (no heart, no recorded action, no undo entry); feedback
  shows the live **count/limit** (e.g. `2/3`) — toast plus a shake of
  the Draft button/chip, and an accessibility announcement. A board
  must never carry more ghosts than its cap; a restored/undone legacy
  board over the cap is trimmed to the first limit-many ghosts in
  row-major order.
- Ghosts can only be placed on `EMPTY` non-auto-X cells; tapping a
  ghost removes it. Real Mates and X marks are not draftable.
  Placing a ghost counts as a draft + action in stats; removing one
  does not decrement the drafts-used counter.
- Drafts **never cost hearts**, are **never checked against the
  solution**, and **never count toward the win**, the placed-Mate
  progress bubbles, or auto-X derivation. A real Mate placement may
  overwrite a ghost cell under the normal placement rules.
- **Draft button reclick rule:** tapping Draft while off enters
  Draft; tapping it again **with ghosts showing clears them all
  (undoable) and stays in Draft**; tapping it again **with no ghosts
  exits Draft**. Long-pressing Draft also clears ghosts in place
  without toggling. A contextual Clear button (dashed-circle-X)
  appears in the action row only while ghosts exist and clears them
  the same way. Exiting Draft via the button does not clear ghosts
  (they persist on the board); see double-tap below for the
  clearing exit.
- **Double-tap exits Draft and clears ghosts — it never commits**
  (owner decision, 2026-12-11; Android v1.18, superseding the v1.12
  commit-a-ghost behaviour). Controlled by Settings → "Double-tap
  exits Draft", **default on**. While Draft is active and the setting
  is on, double-tapping **anywhere** — on a ghost or elsewhere —
  exits Draft and clears every ghost (one undo snapshot restores the
  ghost board); no Mate is placed and no heart can cost. The first
  tap toggles its ghost immediately (no input latency); if a second
  tap on the same cell lands within **350 ms**, the first toggle is
  reverted exactly (cell, undo entry, counters) before the exit.
  With the setting off, double-taps behave as two ordinary draft
  taps (toggle, toggle back) and Draft stays on.
- Draft mode is controlled by Settings → **Allow Draft**, **default
  on**, in a dedicated Settings Draft section that also shows the
  ghost-limit table with the current board's live count/limit and
  the double-tap toggle. Turning Allow Draft off exits Draft, clears
  ghosts, and hides the Draft control; no new ghosts can be placed.
- **Draft signalling must be unmissable:** while Draft is active the
  board carries a mauve dashed frame (§10.4) and a **DRAFT chip** in
  the info bar, in addition to ghost rendering, so a draft tap can
  never be mistaken for a real placement. The allowance is always
  visible: the **Draft button carries a `count/limit` badge** (mauve,
  red at the cap) whether Draft is on or off, and the info-bar chip
  reads **`DRAFT count/limit`** while Draft is on. Screen-reader
  labels announce mode, count, and limit.

### 6.4 Finish it — forced endgame

When the endgame is already trivial, the player may let the app place
the last Mates.

- A **Finish it** pill appears (floating above the action bar, so the
  board and controls never shift) only when **at least one Mate
  remains** and **every** remaining Mate is a forced single **right
  now, simultaneously**: each remaining row's candidate set (candidate
  as defined in §6.2.1) is exactly its solution cell — which also
  makes it the sole candidate of its column and region.
- This is **not a singles cascade**: if placing one forced Mate would
  only then force the next, real (if easy) deduction remains and the
  pill stays hidden. A manual X on a solution cell contradicts the
  board and hides the pill until the mark is removed. A ghost on a
  non-solution candidate keeps that cell a candidate and can keep
  the pill hidden; a ghost on the solution cell is overwritten.
- Tapping Finish it marks the attempt **autofinished** first (and
  persists, so process death mid-cascade still records honestly),
  clears draft ghosts, locks input, and places every remaining
  forced Mate in a short cascade (~180 ms per Mate after a ~120 ms
  lead-in; pauses while backgrounded). **No heart cost.** The solve
  counts normally — daily lock, streaks, totals, and personal bests
  (§11.3) included — and is recorded as autofinished. Autofinish is
  **clean-neutral** (v1.21): it can still be a clean solve (§11.2).
  Completion, share text, stats, records, and history mark
  autofinished solves neutrally, alongside Clean when earned.
- The pill is hidden in Draft mode, while manually paused, while
  generating, during the cascade, and on a solved/locked board. It
  is controlled by Settings → Finish it, **default on**. Help
  explains it. Its appearance is announced to screen readers.

### 6.5 Undo

- Undo steps back **one move**: a tap, a whole drag stroke (§7), a
  draft toggle/clear, a double-tap draft exit, or a restart. Stack
  cap **200** snapshots (oldest evicted); each snapshot is the full
  cell grid plus hearts (barrier per §5). Undo is unavailable on a
  done/locked board and during the Finish-it cascade; the button
  dims when the stack is empty.
- Undo never refunds hint credits or hearts, and does not rewind
  attempt counters, the clock, or recorded stats. The full undo
  stack persists in the board snapshot (§14).

### 6.6 Pause

Manual pause (game menu, or tapping the timer) freezes the clock and
hides the board behind a mostly-opaque veil ("Paused — tap to
resume"; pause glyph) so the position cannot be studied off-clock.
Tapping the board resumes; the resume tap never marks a cell. The
hint banner hides while paused. Pause state persists in the snapshot.
Sheets/dialogs also pause the clock (§6.1) but do not veil the board.
Pause is unavailable on a done board and during the Finish-it
cascade.


---

## 7. Auto-X, manual X, and gestures

### 7.1 Auto-X and manual X

- **Auto-X** is derived: an otherwise-`EMPTY` cell is auto-X when a
  placed Mate eliminates it — same **row**, same **column**, same
  **region**, or **touching** the Mate (including diagonally).
- Removing a Mate, or undoing its placement, clears exactly those
  derived marks no longer forced by any remaining placed Mate.
  Auto-X is recomputed from the current board; it is never stored.
- **Manual X** marks are player state, preserved across Mate
  placement/removal and undo of Mate placements; auto-X derivation
  must never overwrite or erase a manual X. (Rendering: manual X and
  auto-X share the crust X glyph; red X is deep red; draft preview is
  faint lavender — §10.4.)
- **Tapping an auto-X cell is a safe no-op** for both X-toggle and
  Mate placement: it must not place a Mate, cost a heart, or convert
  the mark into a manual X by accident. A manual X underneath an
  elimination can still be tapped off, after which the derived auto-X
  simply remains.
- Wrong-guess red X and draft ghosts/previews keep their own
  rendering and are never treated as auto-X. Placing/removing a draft
  never changes real auto-X marks.

### 7.2 Gestures (exact)

Outside Draft mode:

- **Tap** a cell: toggle manual X (`EMPTY`→`MANUAL_X` counts an
  action; `MANUAL_X`→`EMPTY` does not). No-op on auto-X, Mate, red X,
  and ghost cells.
- **Double-tap** a cell (second tap on the same cell within
  **350 ms**): place/remove a Mate. The first tap's X toggle is
  undone first, then the Mate toggle applies under normal rules
  (wrong cell = strike + red X; correct = placed; tapping a placed
  Mate removes it). No-op on auto-X and red X cells.
- **Long-press** a cell (platform long-press timeout; ~500 ms):
  place/remove a Mate, same rules as double-tap. Dragging cancels
  the pending long-press.
- **Drag paint / drag erase:** dragging across cells paints or erases
  manual X marks, mode fixed by the **starting cell** for the whole
  stroke: starting on a manual X **erases**; starting on an empty
  non-auto-X cell **paints**; starting on a Mate, red X, draft ghost,
  or auto-X cell starts **no stroke**. The stroke applies to the
  starting cell once movement to a different cell begins, then to
  each cell entered. A stroke never bakes auto-X into manual state
  (auto-X cells crossed stay derived), never touches Mates/red
  X/ghosts, and is **one undo step** for the whole stroke.

In Draft mode, taps toggle ghosts (§6.3); drags and long-presses on
the board do nothing; double-tap follows §6.3. While manually paused,
any board tap only resumes (§6.6). On a done/locked board or during
generation/cascade, board input is ignored.

---

## 8. Difficulty grades

Boards are graded by the hardest reasoning technique a solver needs.
The six grades, in order, are **Easy (1), Medium (2), Hard (3),
Expert (4), Master (5), Extreme (6)** (v1.24). The taxonomy is cumulative — each grade may
use the techniques below it — and the boundaries are normative:

| Grade | Pill | Descriptor | Required technique ceiling |
|---|---|---|---|
| Easy | `EASY` | forced singles | Forced singles only |
| Medium | `MED` | pointing/locking | Pointing/locking (region↔line) |
| Hard | `HARD` | subsets, no lookahead | Subsets / Hall sets / pigeonhole. **No arc consistency, zero hypotheticals** |
| Expert | `EXPERT` | arc lookahead | Arc consistency / one-step lookahead |
| Master | `MASTER` | deep contradiction | Exactly one deep-contradiction stall |
| Extreme | `EXTREME` | repeated contradiction | ≥2 contradiction stalls, longer chains |

Technique taxonomy (single source: `Technique.java` on
Android, mirrored on web) — id, display name, grade tier and
hint-pipeline order are defined there, not scattered as
constants/switches:

| Technique | Grade tier | Hint detector | Grader tier |
|---|---|---|---|
| Blocked unit | — (guard) | 1st | — |
| Row/Column/Colour single | Easy | 2nd | tier 1 |
| Pointing, Locking | Medium | 3rd | tier 2 |
| Subset (pair + general Hall) | Hard | 4th | tier 3 (pair form only, see below) |
| Arc consistency | Expert | 5th | tier 4 |
| Nudge fallback | — (no claim) | last | — |
| Deep contradiction | Master/Extreme | none (never faked) | stall count |

**Known duplication / divergence (honest):** the grader
(`Puzzle.grade`) and hint detectors (`HintLadder`) share the
taxonomy and `Candidates` mask/compatibility helpers, but not
detector bodies. The grader is frozen with board generation —
its tier-3 subset step recognises only region pairs claiming
two lines, and widening it would re-grade and re-deal
Daily/Campaign boards. Hint detectors run on the player's
marks and recognise strictly more (general Hall bands), so a
Master/Extreme board can still yield a Hard-tier Subset hint
for a particular step. Unifying the two is a breaking spec
change (§18), not a refactor.

- **Arc consistency belongs to Expert, not Hard.** A board needing
  arc consistency or any lookahead must not be labelled Hard.
- **Master is reserved** for boards where deep multi-step
  contradiction is genuinely required; a board solvable by one-step
  lookahead is Expert. **Extreme** (v1.24) is ≥2 contradiction
  stalls in the grader simulation — repeated/longer chains, not a
  density score. Measured stall distribution: Extreme ~1% at 5×5
  rising to ~18% at 10×10, so Endless Extreme preference caps are
  80 attempts (24 at 9×9, 16 at 10×10 where generation is ~0.8 s/board),
  closest grade on cap. **Daily is unchanged:** 7×7, Master weekends
  only, and a daily candidate grading Extreme deals/displays as
  Master (grade capped), so daily boards do not move.
- Easy–Hard must be solvable with **zero hypotheticals**.
- Grade is a property of the generated board, computed by the grader
  (§12.4), shown to the player (difficulty pill). The same board must
  grade identically on every platform; grader changes are breaking
  spec changes (§18) because the Daily ramp (§13) depends on grades.
- Grade *distribution* is a generator property, but large differences
  between platforms are a convergence defect: Android's measured
  distribution is Expert-majority (~45–65%), Master ~20–37%, Hard
  ~4–8%, Medium ~4–11%, Easy ~0–1.5% (200 boards/size, 120 at 9×9).
  This rarity profile is why Easy/Medium daily targets need the
  attempt budgets in §13.3 and why Endless preference caps scale as
  they do (§12.5).

---

## 9. Par table

Par time in **seconds** by size (rows) and grade (columns). Monotone
in both. This table is normative; computing par by formula is
non-conformant.

| Size | Easy | Medium | Hard | Expert | Master | Extreme |
|---|---|---|---|---|---|---|
| 5×5 | 90 | 105 | 120 | 150 | 180 | 225 |
| 6×6 | 120 | 150 | 180 | 225 | 270 | 330 |
| 7×7 | 180 | 225 | 270 | 330 | 405 | 495 |
| 8×8 | 240 | 300 | 375 | 465 | 570 | 690 |
| 9×9 | 300 | 390 | 480 | 600 | 825 | 990 |
| 10×10 | 375 | 480 | 600 | 750 | 990 | 1200 |

Daily (7×7) pars: 3:00 / 3:45 / 4:30 / **5:30** (Expert) / 6:45.
Out-of-range size/grade inputs clamp to the table edge. Par feeds the
timer (§6.1), time-vs-par stats (§11), and the completion bar (§10.7).

---

## 10. User interface

Both apps share a **board-first** layout (the "B+C hybrid": B-style
info bar + C-style board-attached strip). Visual richness may differ
slightly per platform; structure, proportions, palette, and
iconography must not.

### 10.1 Palette — Catppuccin Frappé (exact hex)

| Role | Hex |
|---|---|
| Base (background) | `#303446` |
| Mantle | `#292C3C` |
| Crust (dark ink on pastel, X glyphs) | `#232634` |
| Surface0 | `#414559` |
| Surface1 | `#51576D` |
| Text (ink) | `#C6D0F5` |
| Subtext0 | `#A5ADCE` |
| Lavender (draft signalling, active icons) | `#BABBF1` |
| Blue (primary actions) | `#8CAAEE` (pressed/gradient partner `#A6C0F5`) |
| Teal | `#81C8BE` |
| Yellow (hint) | `#E5C890` |
| Peach | `#EF9F76` |
| Red (hearts, warnings, at-cap badges) | `#E78284` |
| Deep red (wrong-guess X on pastel) | `#9E2B25` |
| Mauve (draft) | `#CA9EE6` (draft-on button tint `#6E5A8E`) |
| Green (success/under par) | `#A6D189` |
| Destructive text | `#FF8A8A` |

Region colours, by region id 0–8 (ids ≥9 never occur; index modulo 9
defensively): `#E78284` red, `#EF9F76` peach, `#E5C890` yellow,
`#A6D189` green, `#81C8BE` teal, `#99D1DB` sky, `#8CAAEE` blue,
`#CA9EE6` mauve, `#F4B8E4` pink.

Grade pill colours: Easy green `#A6D189`, Medium teal `#81C8BE`, Hard
yellow `#E5C890`, Expert peach `#EF9F76`, Master red `#E78284`, with
crust text. The theme is always Frappé (dark); there is no light
theme. Status/navigation bars match Base.

### 10.2 Typography

System sans throughout (Android: platform default; iOS: SF). Bold for
timer, grade pill, size, streak, sheet headlines, card values, and
primary buttons. Reference sizes (sp/pt, before unit scaling §10.5):
timer 17 bold, grade pill 11 bold, mode text 12, labels 11, sheet
body 14, completion headline 26 bold, completion big time 44 bold,
stat-card value 23 bold / label 11 / sub 11, history title 15 bold /
detail 12. Text must respect platform font scaling; chip rows wrap
rather than squeeze (§10.6).

### 10.3 Icons and logo

- One consistent **Lucide-style outline icon set**, one colour (ink;
  lavender when active, subtext for labels, Surface0 when dimmed).
  Icons are drawn vector-style in-app; no emoji in the chrome (emoji
  appear only in toasts/share text/banner copy as specified). The
  **trophy is not gold/yellow** — it matches the other icons. The
  hint bulb must read as a bulb (round glass, filament, screw base).
- Icon inventory: game pill (3×3 blocks + mode text + chevron),
  circle-help (?), trophy (stats), cog (settings), undo-2, light
  bulb (hint), pencil (draft), flame (streak), plus-in-circle (new
  puzzle), rotate-ccw (restart), pause bars, play triangle, share-2,
  padlock, x (close), trash-2, tap target, move arrows (drag), heart
  outline, clock, check-in-circle, flag (abandoned), target,
  dashed-circle-x (clear drafts). Bottom buttons show icon + 11pt
  label under it, plus badges where specified (hint credits, draft
  count/limit) as small pills at the icon's upper right.
- **Flame:** Lucide flame outline + number, ink like other icons, at
  the far right of the info bar. No "Streak" word (it reads like
  "strikes" next to hearts); screen readers announce "Daily streak N"
  showing current mode streak, labelled.
- **Logo:** coloured irregular region blocks in a **3×3 block motif**
  with a tiny Mate on the centre block, "Matedoku" under/beside it —
  not an avatar-only logo. Exact block map (region-colour indices):
  row 0: `0 0 5`; row 1: `3 7 5`; row 2: `3 2 2`. Any preview/mock
  board in branding or help must be a valid board (real contiguous
  regions, §2) — never ship a preview with an invalid board.

### 10.4 Main screen (B+C hybrid)

Top to bottom, portrait:

1. **Top icon bar:** game pill (mode selector showing Daily/Campaign/+,
   opens game menu), **?** (help), **trophy** (stats), **gear**
   (settings). Icon buttons are finger-sized (≥48pt-equivalent).
2. **Modest gap** under the top bar — present but minimal
   (`clamp(14u, 12, 20)`), not a giant void; it does not share
   leftover height.
3. **Info bar:** `timer · difficulty pill · size · [DRAFT chip] ·
   flame + number`, in that order. Difficulty pill and grid size
   (e.g. `7×7`) are **separate** elements. In Campaign the size
   label appends the ladder position (v1.34, e.g. `7×7 · Lv 42/200`)
   so the level is visible without opening the game menu;
   Daily/Endless show the plain size. No repeated "Daily" text
   (the game pill carries it), no hearts or hit bubbles here. The
   DRAFT chip (`DRAFT count/limit`, mauve) appears only in Draft
   mode.
4. **Board-attached strip** directly above the grid, aligned to the
   board's width/edges with a tight gap (`clamp(6u, 5, 9)`) to the
   board: **placed-Mate hit bubbles on the left** (N bubbles, filled
   = Mates placed), **hearts on the right** (3 hearts, filled =
   remaining; Zen shows its state instead).
5. **Board:** front and centre at near-full width, square, capped at
   **660pt** so tablets/desktop don't balloon it. Region fills are
   flat Frappé pastels; grid lines are subtle crust tints only — thin
   (`0.7pt`, 20% crust) inside a region, slightly deeper (`1.1pt`,
   ~53% crust) on region boundaries and the outer edge. **No bold
   black region bars**; regions read by colour. Marks per §§6–7:
   Mate artwork inset 4% of cell (⚓ fallback at 72% of cell, crust);
   ghost at 45% opacity inset 8% + dashed lavender ring (radius 44%
   of cell); manual/auto X crust, stroke 2.5pt, arm 22% of cell;
   wrong X deep red; draft preview dim (18% crust) + lavender X
   (80% opacity, arm 13%); hint highlight yellow wash (25%) + 2pt
   yellow outline; step-2 peach ring (radius 40%) + X (arm 20%);
   reveal glow yellow wash (40%) + 3pt outline. Draft mode adds a
   mauve dashed frame (3.5pt, dash 12/8, inset 2.5pt, radius 10pt)
   around the whole board. Manual pause veils the board (§6.6).
   While generating, the board area shows "Generating…".
6. **Hint banner** (when a ladder step is showing; tall bubble
   with stage dots, swipe left/right on it to change stage,
   §6.2) and the **Finish it pill** (when available) float above
   the action bar — appearing/disappearing must never shift the
   board or controls.
7. **Bottom action row near the bottom:** **Undo / Hint / Draft**
   only (plus the contextual Clear button while ghosts exist).
   Leftover height splits 45/55 between info→strip and
   board→actions gaps, anchoring actions low above the safe-area
   inset.

### 10.5 Responsive layout (exact formulas)

Reference unit `u = clamp(min(w,h)/412, 0.85, 1.30)` (412pt reference
phone; w/h in pt/dp inside safe areas):

- icon button = `clamp(56u, 52, 72)`; top bar = icon button height
- info bar = `clamp(38u, 36, 52)`; board strip = `clamp(30u, 28, 40)`
- strip→board gap = `clamp(6u, 5, 9)`; bottom bar = `clamp(64u, 60, 84)`
- side padding = `clamp(3.5% of min(w,h), 10, 28)`
- section gap = `clamp(18u, 14, 26)` (minimum info→strip and
  board→actions separation); top gap = `clamp(14u, 12, 20)` portrait,
  0 landscape
- text: timer `clamp(17u, 15, 22)`, grade `clamp(11u, 10, 14)`, mode
  `clamp(12u, 11, 15)`, label `clamp(11u, 10, 14)`
- hearts width `66u`, bubbles width `104u`
- portrait board side = `min(w − 2·pad, h − chrome, 660)`, where
  chrome = top bar + top gap + info bar + strip + strip gap + bottom
  bar + 2·section gap + 12. Leftover beyond chrome+board splits 45%
  info→strip / 55% board→actions (on top of section-gap minimums),
  applied as weighted spacers so insets shrink gaps proportionally
  instead of clipping. Reference 412×915: board 384 (93% of width).
- landscape: chrome moves to a **side rail** =
  `clamp(30% of w, 208, 320)`; board side =
  `min(h − 2·pad − strip − strip gap, w − rail − 2·pad, 660)`.
- bottom button width: available = rail−16 (landscape) or
  w−2·pad (portrait); each = `clamp(avail/count − 12, 64, 120u)`.
- Layout adapts across aspect ratios (~2:1 to ~3:1 phones,
  tablets/foldables, landscape, desktop) with safe-area insets
  (status/nav bars, cutout). Desktop browser may expand only on
  clearly non-mobile viewports. Rotation/resize recomputes layout
  without disturbing game state.

### 10.6 Sheets: game menu, help, settings

All sheets are Frappé-styled, scrollable, responsive, with a brand
header (logo + title) and a close footer. Opening any sheet pauses
the timer. Choice chips are **single-line labels at equal height
(44pt)** — never wrapped mid-word or squeezed: chip layout prefers
one row shrinking text 14→12pt before wrapping, then wraps into
balanced rows at 13pt (12pt floor; 6 difficulty chips → 3+3 on
phones), accounting for font scaling. Chip text model: longest label
× 0.60em × text size + 12pt padding.

- **Game menu:** brand header (Daily: date `MM-DD · streak N`;
  Endless: `Endless · random, no stats` — no level numbers). MODE section:
  Daily left, Campaign centre, Endless as + right (switching pauses/restores each of the three slots, §14). Campaign: no swipe/chevrons; one active board (single savedCampaign slot, no per-level snapshots); level jump via game-menu unlocked-level grid, warning if unfinished started board would lose progress; completed levels show solved board, Replay manual.
  BOARD section: Daily solved → locked status card ("Daily solved —
  locked", streak) and **no** Restart/size/difficulty (hidden);
  Endless → icon action cards Restart this board / Pause-or-Resume;
  solved board (either mode) → View result / Share result. Endless
  only: NEW PUZZLE section — GRID SIZE chips (5×5…10×10) and
  DIFFICULTY chips (Any/Easy/Medium/Hard/Expert/Master/Extreme) stage a
  selection without dealing; a primary **Create N×N · Difficulty**
  button applies both and deals the fresh board (§4.3). Helper:
  "Pick size and difficulty, then Create. Nothing changes until
  you do."
- **Help ("How to play"):** structured and visual, short copy
  referencing the actual in-app elements: THE GOAL (valid mini-board
  diagram + "One Mate per row, column & colour. No two Mates touch —
  not even diagonally." + auto-X legend); GESTURES (tap ✕,
  double-tap/long-press Mate, drag paint/erase); HEARTS & THE DAILY
  (three hearts, daily lock + grade ramp summary, streaks); RECORDS
  (personal bests rules, §11.3); TOOLS (hint ladder 3 credits, draft
  ghosts + cap + reclick + double-tap exit, undo, Finish it);
  GRADES (pill + descriptor per grade); THE CLOCK (counts down to
  par, timer modes); SCREEN (keep screen awake).
- **Settings:** sections in order — ZEN MODE (Off/On + helper);
  TIMER (Soft par / Hard limit / Strike + helper); SCREEN (Keep
  screen awake Off/On + helper); FINISH IT (button Off/On + helper);
  DRAFT (Allow Draft Off/On, ghost-limit table + live count/limit,
  Double-tap exits Draft Off/On + helpers); STATS (Reset stats…,
  destructive). Changes apply immediately and persist (§14.1).
  Defaults summary in §14.1.

### 10.7 Completion sheet

Same design for Daily and Endless; reopenable for a locked Daily;
not dismissible by outside tap (explicit Done/next action). Contents:
brand/logo, headline ("Daily solved!" / "Solved!"), grade pill with
technique descriptor, big elapsed time, under/over-par delta text
(green under, peach over), **time-vs-par bar** (elapsed vs par,
labelled), personal-best outcome card when applicable (§11.3: first
record / new record with previous time / tied / standing best),
headline stat cards (hearts remaining or Zen, hints used, flame
streak, solved total), logbook summary rows, and actions: **Share**
plus **Endless/Done** after a Daily (Done primary) or **Done/New
puzzle** after Endless (New puzzle primary). Autofinished solves are
labelled as such (neutrally); clean solves are marked clean, and
both labels can appear together. Frappé palette, §10.3 icons, scrollable, responsive — not a
title-plus-message text dump.

### 10.8 Stats sheet

Brand header; headline stat cards (solved total, clean solves,
current/best streaks, solve rate, hearts/hints totals — including
abandoned and restarted counts); "Mate's advice" recommendation when
one applies (§11.2); **RECORDS — PERSONAL BESTS** grids (§11.3);
MASTERY BY GRADE rows (per-grade solved/clean, clean %, solve %,
time-vs-par bars); TIME VS PAR; BY BOARD SIZE rows; DAILY CALENDAR
(month view from the history log, solved days marked); MILESTONES
(first clean solve, first Master clear, first clean Master, with
dates); RECENT BOARDS history rows — result label/icon (✓ Solved /
↻ Restarted / 🏳 Abandoned, abandoned visually distinct, plus
"· autofinished" where applicable), mode/date (no level numbers),
grade, size, time vs par, hearts lost, hints, drafts. Structured
rows, never a monospace text dump. Empty states are explicit ("No
boards yet").


---

## 11. Stats, streaks, and personal bests

Both platforms track the same model; presentation may differ, data
and definitions must not.

### 11.1 Per-board log

One record per ended attempt (subject to the skip rule below),
capturing: timestamp (ms), mode (`"daily"` / `"endless"`), internal
level, size, grade, result (0 solved / 1 restarted / 2 abandoned),
time ms, par ms, hearts lost, hints spent (ladders used), drafts
used, strikes (wrong placements + timeout strikes), restarts (prior
restarts of this same board), clean flag, autofinished flag, zen flag
(Zen touched this attempt). The log is capped at the **last 1000
records** on-device; aggregates (§11.2) and personal bests (§11.3)
are maintained independently so capping never loses totals or
records. Corrupt log lines are skipped, never fatal.

**Record-or-skip rule (owner decision, 2026-12-11; Android
v1.19):** each attempt records **once** (a recorded flag prevents
double-recording, including solved boards). Solved attempts always
record. An unsolved attempt records (abandoned/restarted) **only
once it has started**: a Mate has been placed at least once
(removing/undoing it does not un-start the attempt), a heart has
been lost, or a hint credit has been spent. X marks, draft ghosts,
timer elapsed, and menu browsing do **not** start an attempt — so
New puzzle / Restart / grid-size / difficulty changes before that
point record **nothing**: no history row, no streak reset, no
restart tally. No recording happens on relaunch or on
Daily↔Endless mode switch (the attempt is paused and restored,
§14).

### 11.2 Aggregates and clean solves

- **Clean solve:** solved with no hearts lost, no hints, no mistakes
  (Zen included — mistakes can occur without hearts lost there).
  **Autofinish does not affect clean** (owner decision, v1.21):
  Finish it only places already-forced Mates. Pre-v1.21 rows that
  stored clean=false solely for autofinish heal on decode when
  hearts/hints/strikes are all zero.
- **Buckets:** overall, per grade (1–5), per size (5–9). Each bucket:
  attempts, solved, clean, restarted, abandoned, autofinished
  (subset of solved), hearts/hints/drafts/strikes totals, total
  solved time, and **time-vs-par** (mean of time/par over solved
  attempts with par > 0; 1.00× = exactly par). Derived: solve rate =
  solved/attempts, clean rate = clean/solved, average solve time.
- **Streaks per mode** (v1.46): Daily consecutive days; Campaign/Endless any solve +1, abandon/restart after first Mate breaks that mode. Daily: consecutive days solving the
  Daily, shown by the flame in every mode. The legacy endless solve
  streak was removed from aggregates/stats; its two encode fields
  remain 0 placeholders so old saves decode. Endless is stat-free:
  no records, streaks, or history.
- **Milestones:** first clean solve, first Master clear, first clean
  Master (timestamps; 0 = not yet). Legacy pre-stats solves are kept
  as a legacy solved total (grade/time unknown) so progression isn't
  lost on upgrade; total solved = aggregate solved + legacy.
- **Recommendation ("Mate's advice"):** if the highest grade with ≥5
  solves is being cleaned ≥60% of the time, suggest preferring the
  next grade (or celebrate at Master); else if the most-played grade
  has ≥8 attempts and <40% solve rate, suggest easing off a grade or
  Zen. Otherwise none. Exact copy is in the reference `Stats`
  implementation; behaviour, not wording, is normative here.
- Corrupt aggregate data decodes to empty aggregates, never a
  half-populated mix.

### 11.3 Personal bests (records)

Fastest eligible solve per **size (5–9) × grade (1–5) × mode
(Normal / Zen)** — two separate 5×5 grids, never mixed (owner
decision, 2026-12-11; Android v1.17).

- **Daily and Campaign solves share a grid** within their mode.
- **Normal counts everything**, including Finish-it (autofinished)
  solves. An autofinished record is badged "autofinished" (grid
  short badge "autofin."), or "clean · autofinished" ("clean·auto")
  when also clean; not excluded, not a separate table.
- **Zen solves set Zen records only.** A board Zen touched at any
  point during the attempt counts as Zen (`zenUsed`, §4.4), so
  toggling Zen off before the last Mate cannot move a solve into
  Normal.
- **Assisted solves count:** hints, hearts lost, mistakes, and
  restarts do not disqualify. The entry is badged **"clean"** only
  for a clean solve (§11.2) of a board **never restarted**;
  otherwise **"assisted"**. Autofinished shows alongside, never
  instead of clean.
- **Comparison is by whole seconds** (`timeMs / 1000`), matching
  every displayed time: matching the standing best to the second
  **ties** it and the earlier record stands (date and badge
  included). Strictly faster replaces it. First eligible solve in a
  cell sets the record, reported as **FIRST**, distinct from beating
  a previous best (**NEW_RECORD**); outcomes also include TIED and
  NONE (slower/ineligible). Eligibility: result solved, valid
  size/grade, time > 0.
- Each entry stores: size, grade, zen, time ms, timestamp, clean
  badge flag, autofinished, hints, hearts lost, restarts. The
  completion outcome (kind, cell, mode, time, badge, previous best's
  time/timestamp/badge) is persisted with the solved board snapshot
  so View result replays the same badge (§14.2).
- **Persistence is separate from the capped history log**, so a
  record survives its history row ageing out. On upgrade/first run,
  grids are **backfilled/healed from the history log**: each solved
  row merges into its mode's grid (strictly faster replaces; equal
  second replaces only if earlier, keeping the first date set).
  Migration limit: history rows written before the zen flag existed
  land in Normal even if played in Zen; pre-stats legacy solves have
  no size/grade/time and cannot be backfilled. Corrupt record data
  decodes to empty grids, then backfills from history.
- **UI:** Stats → Records shows both grids (⚓ NORMAL RECORDS /
  🧘 ZEN RECORDS) with per-cell time + badge (empty cells blank),
  filled-cell counts, and fastest-overall per mode. Completion sheet
  shows the outcome card; share text appends the record clause
  (§15). Help explains the rules (§10.6).

### 11.4 Streaks and abandoned recording

- **Daily streak:** current and best. Solving the daily after any
  number of restarts counts. **Alive/missed rule:** if yesterday's
  daily was solved and today's is still pending, the streak is alive
  and displays its full count; solving today increments it (today
  included; first solve after a gap = 1). If a full local day passes
  unsolved, the current streak displays **0** — never the stale count
  — and the stored value is normalised to 0. Best streak is
  unaffected.
- **Abandoned recording:** Endless is stat-free — discarding an
  Endless board records nothing (legacy endless history rows are
  filtered from display). Discarding a started Campaign board
  records **abandoned** once (§11.1: Mate placed, heart lost, or
  hint spent); unstarted discards record nothing. Restart records
  **restarted** under the same started rule (heart-exhaustion
  restarts always qualify via hearts lost) and increments the
  board restart tally only for started attempts. A Daily attempt
  discarded by day rollover is **not** recorded. Mode switches
  never record.

### 11.5 Personal reset

Settings → Reset stats (with confirmation) clears stats aggregates,
history log, personal bests, legacy solved total, and daily streak
state — but **keeps settings/preferences, any in-progress board
(both slots), and endless level progress**. One deliberate exception:
reset clears the solved-daily record (and any solved saved Daily
slot), so **today's daily reopens** even if it was locked (§4.2).
There is no admin UI in the native apps; the web owner-only wipe is
a platform allowance (§17.3).

---

## 12. Generation and grading algorithms (exact)

This section is normative down to RNG call order: the Daily board
(§13) is bit-identical only if every platform consumes the same RNG
stream in the same order. All iteration is row-major / ascending
index unless stated. "Shuffle" is the JDK `Collections.shuffle`
algorithm (§13.4). Sorts are **stable** (Java `List.sort` / TimSort;
Swift `sorted(by:)` is also stable).

### 12.1 `generate(n, rng)`

```
while true:
    sol = randomSolution(n, rng)
    repeat up to 60 times:
        region = growRegions(n, sol, rng)
        if repairToUnique(n, region, sol, rng):
            return Puzzle(n, region, sol)   // defensive copies
    // unlucky solution; draw a fresh one
```

### 12.2 `randomSolution(n, rng)`

Random permutation, one Mate per row/column, consecutive rows ≥2
columns apart (the no-touch rule reduced to adjacent rows), by
backtracking:

```
placeRow(r):
    if r == n: return true
    order = [c in 0..<n where column c unused], shuffled with rng
    for c in order:
        if r > 0 and |c - col[r-1]| < 2: continue
        col[r] = c; mark used
        if placeRow(r+1): return true
        unmark
    return false
```

Note the shuffle happens at **every** recursion entry, including
backtrack re-entries — RNG consumption depends on it.

### 12.3 `growRegions(n, sol, rng)`

Grow regions outward from each solution cell (region id = its row),
biased toward smaller regions so sizes stay balanced and regions
compact:

```
region[r][sol[r]] = r, size[r] = 1; all other cells unassigned (-1)
remaining = n*n - n
while remaining > 0:
    frontier = unassigned cells with ≥1 assigned 4-neighbour,
               collected row-major, each cell once
    cell = frontier[rng.nextInt(frontier.size)]
    cand = distinct assigned neighbouring region ids of cell,
           in neighbour order up, down, left, right
           (dr = [-1,1,0,0], dc = [0,0,-1,1]), first occurrence kept
    pick = argmin over g in cand of (size[g] + rng.nextDouble() * n * 0.45)
           // one nextDouble per candidate, in cand order;
           // strict < comparison, so ties keep the earliest candidate
    region[cell] = pick; size[pick]++; remaining--
```

Regions are contiguous by construction (growth by adjacency).

### 12.4 Solution counting and `repairToUnique`

`countSolutions(n, region, cap)` / `collectSolutions(n, region, cap)`
backtrack rows top-to-bottom, columns left-to-right, skipping used
columns, used regions, and `|c − col[r−1]| < 2`; stop at `cap`
solutions. Solutions are `solutionCol` arrays (column per row).

`repairToUnique(n, region, sol, rng)` hill-climbs region borders
until exactly one solution remains. Moving a non-solution cell
between regions never invalidates the intended solution (each region
keeps its solution cell) but can break alternates:

```
CAP = 16
current = countSolutions(n, region, CAP)
for iter in 0..<300 while current > 1:
    if iter == 70 and current > 4: return false   // stuck; regrow cheaper
    if iter == 160 and current > 2: return false
    alts = collectSolutions(n, region, 16)
    moves = []        // {r, c, newRegion}
    seenCell = false grid
    for alt in alts:
        for r in 0..<n:
            c = alt[r]
            if c == sol[r] or seenCell[r][c]: continue
            seenCell[r][c] = true
            for nb in neighbours(r, c)   // up, down, left, right
                g = region[nb]
                if g != region[r][c]: moves.append({r, c, g})
    if moves empty: return false
    useCount[r][c] = number of alts placing a Mate at (r, c)
    shuffle(moves, rng)
    stable-sort moves by useCount descending
    bestMove = none; bestCount = ∞; tried = 0
    for m in moves:
        if tried++ >= 14: break
        old = region[m.r][m.c]; region[m.r][m.c] = m.newRegion
        if old region no longer 4-connected:
            region[m.r][m.c] = old; continue
        cnt = countSolutions(n, region, CAP)
        region[m.r][m.c] = old
        if cnt < bestCount: bestCount = cnt; bestMove = m
        if cnt == 1: break
    if bestMove is none: return false
    if bestCount < current or rng.nextDouble() < 0.25:
        apply bestMove; current = bestCount
    else:
        // sideways/random kick to escape a local minimum
        m = moves[rng.nextInt(moves.size)]
        old = region[m.r][m.c]; region[m.r][m.c] = m.newRegion
        if old region no longer connected: region[m.r][m.c] = old
        else current = countSolutions(n, region, CAP)
return current == 1 and countSolutions(n, region, 2) == 1
```

Region connectivity is a 4-neighbour flood fill; an emptied region
(size 0) is disconnected. Note the RNG calls: one shuffle per
iteration, then either one `nextDouble` (acceptance test — evaluated
only when `bestCount >= current`, due to short-circuit `or`… in the
reference, `bestCount < current || rng.nextDouble() < 0.25`, so the
`nextDouble` is consumed **only** when the best move does not
improve) or, in the kick branch, one `nextInt`. Replicating this
short-circuit exactly is required for Daily parity.

### 12.5 Endless board derivation

```
sizeForLevel(level): 1-20→5, 21-40→6, 41-60→7, 61-80→8, 81+→9

forLevel(level):                       // preference Any
    n = sizeForLevel(level)
    rng = Random(0x4C4556454C4D4432 XOR (level * 0x2545F4914F6CDD1D) XOR n)  // "LEVELMD2"
    return generate(n, rng)            // 64-bit wraparound arithmetic

forLevel(level, pref):                 // pref 1..5; out-of-range → Any
    if pref == 0: return forLevel(level)
    n = sizeForLevel(level)
    CAP = pref==Easy ? 150 : pref==Medium ? 80 : pref==Hard ? 100 : 40
    best = none; bestDist = ∞
    for attempt in 0..<CAP:
        seed = 0x4C4556454C4D4432 XOR (level * 0x2545F4914F6CDD1D)
               XOR (pref * 0x165667B19E3779F9)
               XOR (attempt * 0x27D4EB2F165667C5) XOR n
        p = generate(n, Random(seed))
        dist = |grade(p) - pref|
        if dist == 0: return p
        if dist < bestDist: bestDist = dist; best = p   // earliest wins ties
    return best                        // closest grade, labelled honestly
```

### 12.6 Grader (exact)

`grade()` simulates a human solve over a candidate grid (initially
all true; `placed[r]` = column or −1). Loop until all rows placed:

1. **Placed eliminations:** for each placed Mate, clear every other
   cell in its row, column, region, or 8-neighbourhood; the Mate
   cell itself stays candidate.
2. If all placed, stop.
3. **Tier 1 — single:** first row single (unplaced rows ascending:
   exactly one candidate), else first column single (columns
   ascending, candidates in unplaced rows), else first region single
   (regions ascending, candidates in unplaced rows). Place it;
   restart loop. (One placement per iteration.)
4. **Tier 2 — pointing/locking** (one full pass, mutations apply
   within the pass; count eliminations): for each region ascending,
   compute candidate row/col masks over unplaced rows; if candidates
   lie in one row, clear that row's candidate cells outside the
   region; if in one column, clear that column's candidate cells
   (unplaced rows) outside the region. Then row→region locking
   (unplaced rows ascending: candidates in one region → clear that
   region's candidates in other unplaced rows), then column→region
   locking (columns ascending). If eliminations > 0, record tier 2
   used; restart loop.
5. **Tier 3 — subset pairs** (one pass): region candidate row/col
   masks over unplaced rows; for each region pair g1<g2 ascending,
   if both have row candidates and their row masks union to exactly
   2 rows, clear candidate cells of other regions in those rows
   (unplaced rows); likewise for columns. If eliminations > 0,
   record tier 3; restart loop. (Pairs only — no triples, no arc.)
6. **Tier 4 — arc consistency** (one pass, row-major over unplaced
   rows' candidate cells): a candidate is dead if it has no support
   — some other unplaced row has no candidate compatible with it
   (different column, different region, not touching), or some other
   region (neither its own nor already placed) has no compatible
   candidate in unplaced rows. Clear dead candidates (mutations
   apply within the pass). If eliminations > 0, record tier 4;
   restart loop.
7. **Stall:** even arc consistency made no progress → deep
   contradiction is required. Count a "guess", place the solution
   Mate in the unplaced row with fewest candidates (ties: lowest
   row; peek at the solution to continue grading), restart loop.

Final grade: guesses ≥2 → **Extreme**, guesses =1 → **Master**
(Daily candidates cap at Master, §8); else highest tier used
1/2/3/4 → **Easy/Medium/Hard/Expert**. A density score
`(tier2Elims + 2·tier3Elims + 3·tier4Elims) / n²` is computed for
information only and never affects the grade.


---

## 13. Daily seeding (exact)

The Daily board must be **bit-identical** on every platform for the
same local date. `dateInt = YYYY*10000 + MM*100 + DD` from the
player's local calendar date.

### 13.1 `splitmix64`

All arithmetic is unsigned 64-bit wraparound; `>>>` is a logical
shift. Note the initial golden-gamma add inside the function:

```
splitmix64(x):
    z = x + 0x9E3779B97F4A7C15
    z = (z XOR (z >>> 30)) * 0xBF58476D1CE4E5B9
    z = (z XOR (z >>> 27)) * 0x94D049BB133111EB
    return z XOR (z >>> 31)
```

### 13.2 Algorithm 0 — legacy (dates before 2026-12-14)

```
seed  = splitmix64(dateInt XOR 0x4D415445444F4B32)  // "MATEDOK2" ASCII, seed epoch 2
board = generate(7, Random(seed))
```

### 13.3 Algorithm 1 — grade ramp (v1.18, dates ≥ 2026-12-14)

Generate-and-test over a deterministic seed sequence, graded with
§12.6:

```
seed(k) = splitmix64((dateInt XOR 0x4D415445444F4B32)
                     + k * 0x9E3779B97F4A7C15)     for k = 0, 1, 2, …
board(k) = generate(7, Random(seed(k)))
```

`seed(0)` is the legacy-algorithm seed under the same epoch-2
tag, so a date whose legacy board already fits its target range
keeps that exact board. Acceptance, in order
(target/widened ranges in §4.2; hard cap = weekday grade ≤ Expert,
weekend any grade):

- **Phase A**, k ∈ [0, 120): grade in the target range.
- **Phase B**, k ∈ [120, 240): grade in the widened range.
- **Phase C**, k ∈ [240, 600): hard cap only.
- **Fallback** after 600 attempts: the earliest board seen that
  satisfies the hard cap (tracked throughout); if none was seen
  (probability < (1/3)^600 on a weekday), the last board generated.
  The hard cap therefore holds whenever any cap-satisfying board
  appeared at all.

Weekday (Mon=1 … Sun=7) is computed from `dateInt` by pure
arithmetic — Howard Hinnant's days-from-civil — with no
timezone/locale involvement (the caller supplies the local date):

```
y = dateInt/10000; m = (dateInt/100)%100; d = dateInt%100
yy = m <= 2 ? y-1 : y
era = floorDiv(yy, 400); yoe = yy - era*400          // [0,399]
mp = m > 2 ? m-3 : m+9                               // Mar=0..Feb=11
doy = (153*mp + 2)/5 + d - 1
doe = yoe*365 + yoe/4 - yoe/100 + doy
days = era*146097 + doe - 719468                     // since 1970-01-01
weekday = floorMod(days + 3, 7) + 1                  // 1970-01-01 = Thu
```

(Integers divisions truncate toward zero; all operands here are
non-negative except `yy`/`era`, hence `floorDiv`/`floorMod`.)

**Upgrade preservation:** a fresh daily uses the algorithm for its
date; an in-progress/solved daily regenerates with the algorithm
stored in its snapshot (§14.2; pre-ramp snapshots decode as legacy),
so upgrading never changes today's board mid-day. **Seed epoch 2
(v1.56)** is the deliberate exception: tags are Daily `MATEDOK2`
(`0x4D415445444F4B32`), Campaign `CAMPAIG2`
(`0x43414D5041494732`, seed =
`splitmix64(tag XOR level*goldenGamma)`), Endless `ENDLESS2`
(`0x454E444C45535332`, stream seed =
`splitmix64(masterSeed XOR tag XOR index*goldenGamma)`, plus the
same tag in grade-preference attempt derivation), and level
boards `LEVELMD2` (`0x4C4556454C4D4432`). Migration
(`seedEpoch` pref < 2, incl. old-backup import) drops saved
Daily/Campaign/Endless slots + drafts + timer states,
regenerates the Endless master seed with index/seen reset, and
keeps Campaign unlocks/stars/bests, stats, and `lastDailyDone`
(solved-today lock + streak) untouched.

**Performance** (desktop JVM, 52-week sweep from 2026-12-14):
Monday (Easy–Medium, rarest target) max 35 attempts, avg 34 ms, max
211 ms; Sunday (Master) max 10 attempts, avg 16 ms, max 52 ms; all
other weekdays ≤20 attempts, ≤186 ms max; phase B/C never reached.
Expect ~2–4× on a phone — worst case ~1 s on a Monday, always off
the UI thread (§17.1).

### 13.4 Replicating `java.util.Random`

Every platform must replicate `java.util.Random` **exactly** — the
documented 48-bit LCG and its derived-value algorithms:

- **Seeding:** `state = (seed XOR 0x5DEECE66D) AND ((1<<48) − 1)`.
- **`next(bits)`:** `state = (state * 0x5DEECE66D + 0xB) AND
  ((1<<48) − 1)`; return the top `bits` bits of the new state
  (`state >>> (48 − bits)`).
- **`nextInt(bound)`** (bound > 0): if bound is a power of two,
  `(bound * next(31)) >> 31` (64-bit product); otherwise rejection
  sampling — `bits = next(31); val = bits % bound;` repeat while
  `bits − val + (bound − 1) < 0` in **signed 32-bit overflow**
  arithmetic. A naive `next(31) % bound` is not equivalent.
- **`nextDouble()`:** `((next(26) << 27) + next(27)) / 2^53`.
- **`shuffle(list)`:** for `i = size` down to `2`, swap element
  `i−1` with element `nextInt(i)`.

The generator's RNG surface is exactly `nextInt(bound)`,
`nextDouble()`, and shuffle. In Swift, use `UInt64` wrapping
operators (`&+`, `&*`) for seed mixing and the LCG; in JavaScript,
`BigInt` or careful 48-bit-safe decomposition — plain `Number`
arithmetic silently loses low bits and will diverge.

### 13.5 Golden test vectors

`regionFnv` is FNV-1a 64 over region ids (+1) in row-major order,
hex. `attempts` counts boards generated (1 = seed 0 accepted).
Every platform's test suite must assert these vectors; a daily-board
change that is not an intentional, versioned spec change (§18) must
fail CI.

| dateInt | weekday | algo | grade | attempts | solutionCol | regionFnv |
|---|---|---|---|---|---|---|
| 20261211 | Fri | 0 | Medium | 1 | [5,2,6,1,4,0,3] | 3b1c38aafe06dfba |
| 20261212 | Sat | 0 | Expert | 1 | [2,6,4,1,3,5,0] | 9ed2d196cdbd8fa6 |
| 20261213 | Sun | 0 | Master | 1 | [4,0,6,1,3,5,2] | bf3330281cc40c6b |
| 20261214 | Mon | 1 | Easy | 11 | [4,2,5,1,3,0,6] | 0f661d26d76ac08b |
| 20261215 | Tue | 1 | Medium | 17 | [1,6,3,0,4,2,5] | aa96a431aa20172b |
| 20261216 | Wed | 1 | Expert | 2 | [1,3,6,4,0,2,5] | fa563848449eaf24 |
| 20261217 | Thu | 1 | Expert | 1 | [1,6,4,0,2,5,3] | fe8df97d6775ea39 |
| 20261218 | Fri | 1 | Expert | 4 | [4,6,3,1,5,2,0] | 6c8afd3d1edb15f5 |
| 20261219 | Sat | 1 | Expert | 1 | [3,5,0,2,4,6,1] | d0ca15a9f95b311c |
| 20261220 | Sun | 1 | Master | 2 | [0,2,5,1,4,6,3] | bed9c8f2b8ef568c |

Also required in tests: RNG unit vectors (seed → first outputs of
`nextInt(bound)` for several bounds incl. a power of two,
`nextDouble()`, a shuffle of a known list), par-table assertions, a
shared grading corpus (generated boards graded identically), and
generation invariants (unique solution, region contiguity) across
sizes.

---

## 14. Persistence

### 14.1 Settings and global state

Persisted settings, with defaults for fresh installs and upgrades:

| Setting | Default |
|---|---|
| Zen mode | off |
| Timer mode | Soft par |
| Keep screen awake | **on** |
| Finish it button | **on** |
| Allow Draft | **on** |
| Double-tap exits Draft | **on** |
| Difficulty preference (Endless) | Any |
| Endless level | 1 |
| Launch mode | Daily; Campaign when today's Daily is solved (v1.33) |

Also persisted: completed count, stats aggregates + history log
(§11), personal bests (§11.3), daily streak / best streak /
last-daily-done date, and the three board snapshots (§14.2). Storage
is app-private on-device storage only (Android `SharedPreferences`
file `matedoku`; iOS `UserDefaults`/app container equivalent).
Android package is `com.matedoku.app` (v1.55). The package rename
created a new Android app identity that installs beside the old
app; progress migrates by Settings export in the old install and
import in the new one. Uninstalling deletes everything. **Global settings win over snapshot
copies on restore:** a setting changed in one mode must not revert
when switching back.

### 14.2 Per-mode full-state snapshots

Daily, Endless and Campaign each own an independent **full-state
snapshot slot**. Switching modes restores each mode's **exact**
board and state. Cold launch routing (v1.33): open Daily, unless
today's Daily is already solved, in which case open Campaign at
the saved campaign level; the last-used mode no longer decides
the launch screen. Board identity is by deterministic regeneration
(level + difficulty preference, or daily date + dealt-under
algorithm), so regions/solution are identical after restore and are
not stored.

A slot persists: mode, level, difficulty preference, daily date,
daily algorithm (legacy/ramp), size, grade, the full cell grid
(manual X, Mates, red X, ghosts), hearts, legacy hint target,
hint-ladder state (step, technique, key, target, highlight and
step-2 masks; the hint budget itself is the attempt hint counter),
draft-mode toggle, manual-pause flag, done/solved flags, board
restart count, settings copies (zen, timer mode, allow-draft,
double-tap-exits-draft), timer elapsed/remaining/overtime/par,
attempt counters (hearts lost, hints, drafts, strikes, mistakes,
actions, recorded, autofinished, zen-used, mate-placed), personal-best outcome
for a solved board, and the **full undo stack** (grid + hearts per
entry, oldest-first).

**Excluded** (derived/transient, never persisted): placed-Mate count
(recounted), auto-X/draft previews (derived), timer engagement
timestamps (re-based on resume so background time never counts),
dialog state, generation state, gesture/view state.

Behaviour rules:

- Snapshots are written on every mutation and on
  pause/backgrounding; process death must lose nothing.
- A **corrupt snapshot falls back to a fresh board** — never a
  partial restore, never a crash. Validation includes size 5–9,
  hearts 0–3, difficulty preference 0–5, grid dimensions/values,
  undo count ≤ cap, ladder step 0–3 with valid target/masks, daily
  algorithm ∈ {legacy, ramp}. A corrupt personal-best outcome drops
  the badge, not the board.
- An Endless slot matches only its exact (seed, preference) board;
  any Endless change discards it (stat-free, §11.4). A
  Daily slot matches only today's date; a stale daily deals fresh.
  A solved Daily slot restores as the locked final board; pre-
  snapshot solves reconstruct the locked board (all solution Mates
  placed), recovering time/hearts/hints from the stats log when
  present.
- Only the latest load may deal its board: a superseded generation
  (rapid mode switches, preference change) must never overwrite the
  current board (monotonic load token). Generation runs off the UI
  thread; the Finish-it cascade and lose dialog must survive
  backgrounding/rotation coherently.
- Legacy draft storage (pre-snapshot drafts keyed by
  level+preference) migrates in place on the fresh deal; stats are
  untouched by snapshot migration.

### 14.3 Wire-format versioning

The snapshot format is versioned; a future bump must keep decoding
the previous version or record the migration here. Android history
(the semantic migrations every platform must honour if it ever reads
older data): v1 → double-tap-exits-draft defaults on; v2 adds that
setting; v3 adds attempt autofinished (defaults false); v4 adds
hint-ladder state (legacy glowing hint migrates to a revealed
ladder; used hints count toward the §6.2 budget, clamped; no heart
refund); v5 adds attempt zen-used + personal-best outcome (absent =
standing best shown without claiming a record); v6 adds daily
algorithm (absent = legacy); v7 adds attempt mate-placed (absent =
derived from a Mate on the grid; hearts/hints already imply
started). Over-cap legacy ghosts trim on restore
(§6.3). Stats records similarly version by field count: 14 fields
pre-autofinished, 15 with autofinished, 16 with zen (absent flags
default false). Personal-bests wire format is versioned (`1` +
per-cell entries); corrupt input decodes empty and backfills (§11.3).


---

## 15. Sharing and leaderboard

### 15.1 Share text (all platforms)

Wordle-style one-line result, via the platform share sheet and
clipboard only — no network. Format:

```
⚓ Matedoku Daily Dec 11 · Expert · 4:32 · ❤️❤️🖤 · Hints 0 · Clean ✨
⚓ Matedoku Endless · 7×7 · Master · 6:45 · 🧘 · Hints 2 · Autofinished
```

- Head: `⚓ Matedoku Daily {MMM d}` (US month abbreviation, local
  daily date) or `⚓ Matedoku Endless · {n}×{n}`.
- Then ` · {GradeName} · {elapsed m:ss} · {hearts} · Hints {ladders}`.
- Hearts: `🧘` in Zen, else three symbols — `❤️` per heart remaining
  (3 − hearts lost), `🖤` per heart lost.
- Suffix: ` · Clean ✨ · Autofinished` if both, else
  ` · Autofinished` if autofinished, else ` · Clean ✨` if clean,
  else nothing.
- Record clause, only when this solve set a personal best (FIRST or
  NEW_RECORD, matching size/grade/time): ` · 🏆 First recorded
  {n}×{n} {Grade} · {Normal|Zen} personal best ({badge})` or
  ` · 🏆 New personal best {n}×{n} {Grade} · {Normal|Zen} (was
  {previous m:ss}, {badge})`.
- No level numbers, ever (§4.3).

### 15.2 Leaderboard (web only)

The web app may offer an **opt-in** leaderboard. Only **aggregates**
leave the device — never the per-board log. Fields align with share
text (date, grade, time, hearts, hints, clean/autofinished). Native
apps have no leaderboard and stay fully offline; adding one to a
native app would break §1 principles 1–2 and requires an owner
decision recorded in §18. The web owner-only admin stats wipe is
likewise web-only (§17.3).

---

## 16. iOS implementation notes

These notes guide the iOS build; §§2–15 remain normative.

- **Stack:** Swift + SwiftUI, no third-party dependencies, no
  CocoaPods/SPM packages. Minimum deployment target is the
  implementer's choice (suggest iOS 16+ for stable SwiftUI sheets/
  gestures); record the choice in the iOS repo README. Pure game
  logic (generation, grading, hints, timer, stats, records,
  snapshots) in platform-independent Swift types with unit tests,
  mirroring the Android pure-logic split; UI is a thin shell over it.
- **RNG/algorithms:** `UInt64` wrapping arithmetic for splitmix64,
  the Java `Random` port (§13.4), and seed derivation (§12.5).
  Assert the §13.5 golden vectors in XCTest before any UI work —
  Daily parity is the riskiest port.
- **Board rendering:** a single custom-drawn view (SwiftUI `Canvas`
  or `UIView`/`CALayer`) for the grid, marks, and overlays (§10.4),
  with one gesture recogniser implementing §7.2 timing exactly
  (350 ms double-tap window, drag-stroke mode from start cell,
  long-press). Do not build the board from 81 buttons; hit-testing
  is arithmetic. Mate artwork: ship the same Mate piece image as an
  asset (original art, §20); ⚓ fallback if missing.
- **Sheets:** SwiftUI `.sheet` for game menu / help / settings /
  stats / completion, styled per §10.6–10.8 (Frappé backgrounds,
  brand header, close footer). Opening a sheet pauses the timer.
- **Keep screen awake:** `UIApplication.shared.isIdleTimerDisabled`
  while foregrounded and the setting is on (default on); clear it on
  backgrounding and when the setting turns off. No permission
  involved — the iOS analogue of Android's `FLAG_KEEP_SCREEN_ON`.
- **Haptics (optional, tasteful):** light impact on Mate placement,
  error notification on a strike, success on solve, selection tick
  on draft toggle. Respect the system haptics setting; never gate
  gameplay on them. Android parity does not require haptics.
- **Share:** `ShareLink` / `UIActivityViewController` with the §15.1
  text, plus copy-to-pasteboard.
- **Persistence:** `UserDefaults` or a Codable file in the app
  container for settings/snapshots/stats/records (§14). Version the
  snapshot Codable schema from day one.
- **Privacy manifest / App Store:** no data collected, no tracking,
  no network. Privacy label: "Data Not Collected". No permission
  usage strings should be needed; if one appears, something has
  drifted from this design.
- **Optional, not required** (owner decision needed before adding;
  none may compromise offline/zero-permission core play):
  - *Widgets* (WidgetKit): daily streak / today's grade at a glance.
    Read-only, from an app-group container; must not reveal the
    solution.
  - *Game Center:* leaderboards/achievements would require accounts
    and network — **not** part of this design; personal bests (§11.3)
    are the records system. Do not add without an §18 decision.
  - *iCloud sync:* likewise out of scope; state is on-device only.
  - *Notifications:* no daily-reminder nagging by default (§1).

### 16.1 Android code architecture (v1.22 refactor)

Behaviour-preserving split of the former 5,022-line
`MainActivity` god class (now ~934 lines: fields, lifecycle,
delegates). Each extraction was an isolated commit; pure-logic
classes stay Android-free and JVM-tested (`test.sh` compiles
every src file that does not import `android.*`).

| Class | Responsibility |
|---|---|
| `MainActivity` | Activity lifecycle, shared state fields, wiring/delegates |
| `GameController` | Load/deal Daily/Campaign/Endless, restart, undo, hint driving, draft, Finish cascade, Mate/X/drag semantics, win/lose, attempt recording |
| `Chrome` | Main-screen layout construction + status rendering |
| `Sheets` | Game menu / help / settings + shared sheet kit |
| `StatsSheets` | Completion, stats dashboard, records, share, reset |
| `GameStore` | All SharedPreferences persistence (keys unchanged) |
| `TimerDialogs` | Timer driving, manual pause, keep-awake, paused dialogs |
| `BoardView` (+ `Host` interface) | Board rendering + touch gestures; no game rules |
| `IconView`, `LogoView`, `HelpDiagramView`, `HeartsView`, `BubblesView` | Drawn chrome views |
| `Theme`, `Assets` | Frappé tokens/grade colours; Mate artwork loading |
| Pure logic | `Puzzle`, `HintLadder`, `Technique`, `Candidates`, `HintPolicy`, `Eliminations`, `AutoFinish`, `DraftLimit`, `DragStroke`, `UndoStack`, `AttemptTracker`, `GameTimer`, `GameState`, `Stats`, `PersonalBests`, `UiSpec`, `ScreenAwake` |

### 16.2 Configuration (`GameConfig`, v1.27)

All designer tunables live in one compile-time file,
`GameConfig.java`, grouped by area: board sizes, grade
thresholds, par table + timer defaults, daily ramp budgets/
ranges, generation caps, hearts/hint budget/draft
caps, settings defaults, storage caps, UI sizing. Changing a
value requires a rebuild (same as res/values XML; chosen over
XML because the values are consumed by pure-Java logic classes
the JVM harness tests without Android resources). Existing
public constants (`Puzzle.parSeconds`, `HintPolicy.BUDGET`,
`DraftLimit.limitForSize`, ...)
delegate to `GameConfig`, so call sites keep their names.
Not in GameConfig: enum-like codes (owning class), colours
(`Theme.java` is the single palette), persisted-format keys/
versions (migration, not tuning).

Version display: Settings and Help sheets end with a subtle
muted `Matedoku <versionName> (<versionCode>)` line read from
the installed package (manifest is the single source); never
on the main screen.

State fields remain on the activity and are shared with the
collaborators above (package-private); a future step could move
them into an explicit `GameSession` object, but that is a
behaviour-risking change and was deliberately not bundled into
the mechanical refactor.

---

## 17. Accessibility and non-functional requirements

### 17.1 Performance

- Generation/grading always off the UI thread, with a "Generating…"
  state and stale-load guard (§14.2). Daily worst case ~1 s on a
  phone (Monday ramp, §13.3); Endless preference caps bound the
  worst case similarly (Easy 150 attempts is the long pole).
- Board interaction at 60 fps; drag strokes and cascades must not
  jank. Timer tick 250 ms is display-only work.
- App size tiny, cold start instant, no splash-screen delay. Works
  fully in airplane mode, forever.

### 17.2 Accessibility

- Icon-only controls carry screen-reader labels (VoiceOver/TalkBack)
  naming the control and its state: game menu mode, hint credits
  left (or unlimited in Zen), draft mode + count/limit, undo,
  settings/help/stats.
- Icon+number visuals announce meaningfully: flame = "Daily streak
  N" in every mode; hearts = "N of 3 hearts left" / "Zen mode,
  no hearts"; bubbles = "N of M Mates placed"; timer = "m:ss left to
  par. Tap to pause or resume." / "m:ss over par…" / Zen variant;
  grade pill = "Difficulty {Grade}, {descriptor}"; size = "N by N
  grid"; board = "Matedoku board" (+ draft state/count in Draft).
- State changes announce: draft on/off/cleared, draft-limit refusal,
  hint banner text + credits left, budget-exhausted refusal, Finish
  it availability, finishing cascade, streak/record outcomes.
- Touch targets ≥48pt-equivalent; board cells are as large as the
  layout allows (§10.5). Support platform font scaling (chips wrap,
  §10.6); do not clip labels. Colour is never the only signal:
  grades have text pills, draft has frame + chip + badge, hearts/
  bubbles have counts, wrong X differs in glyph context and label.
  Region colours are pastel-distinct; a colour-blind-safe region
  pattern overlay is a possible future enhancement (§19), not
  currently specified.
- Reduce-motion: shake/cascade/fade animations should respect the
  platform reduce-motion setting where the platform exposes it.

### 17.3 Platform allowances (intentional divergences)

- **Web leaderboard + admin wipe:** §15.2. Native apps: neither.
- **Native fully offline:** zero permissions/prompts, no network.
  No spec feature may require connectivity natively.
- **Keep screen awake:** native window/idle-timer flag, default on,
  cleared on background (§§14.1, 16). Web equivalent is the Screen
  Wake Lock API where available; absence on web is an allowance,
  not a gameplay divergence.
- **Web is the more evolved surface** (richer visuals, leaderboard);
  native is the lightweight offline build — but core gameplay,
  grades, par, daily board, records, and stats definitions are
  shared. Layout structure and iconography follow §10 everywhere.
- **Haptics** are iOS-optional (§16); absence elsewhere is fine.

### 17.4 Privacy and safety

No accounts, analytics, crash reporting, ads, IAP, tracking, or
network natively. All state on-device; uninstall deletes it. Share
text contains only the result line the player chose to share. The
web leaderboard is opt-in, aggregates only.

---

## 18. Decisions log and change process

### 18.1 Decisions (2026-12-11 unless noted)

| # | Decision | Supersedes |
|---|---|---|
| D1 | Daily fixed 7×7, no size ramp, ever without a breaking change | — |
| D2 | Daily **grade ramp**: Mon Easy–Medium, Tue Easy–Hard, Wed Medium–Expert, Thu Hard–Expert, Fri Expert, Sat Expert–Master, Sun Master; Master weekends only, weekday cap Expert; from 2026-12-14, legacy boards preserved before/in-progress | Earlier same-day "no weekly ramp / no grade targeting" (SPEC Drafts 0.4–0.6) |
| D3 | Hearts lost only to wrong Mates (+ opt-in timer strike). Hints never cost hearts | Pre-v1.16 hint-costs-a-heart |
| D4 | Hint ladder: 3 steps, separate budget 3/attempt, Zen unlimited, escalation free | One-tap hint reveal |
| D5 | Finish it: simultaneous forced singles only; autofinished badge neutral, counts everywhere incl. records | — |
| D18 | Autofinish can still be clean: clean = no hearts lost + no hints (Zen mistakes disqualify); autofinish clean-neutral (§§6.4, 11.2) | D5's never-clean rule (v1.15–v1.20) |
| D6 | Draft concurrent caps 5:1, 6:2, 7:2, 8:3, 9:3; reclick clears-and-stays, then exits; long-press/Clear clear in place | Unlimited ghosts |
| D7 | Draft double-tap **exits + clears ghosts, never commits** (setting default on) | v1.12 double-tap commits ghost |
| D8 | Personal bests size×grade, Normal (incl. autofinished) and Zen separate grids, Daily+Endless together, whole-second ties keep earlier, clean badge needs clean + never-restarted | — |
| D9 | Daily locks once solved; no manual Daily restart; stats reset reopens today | Replayable daily |
| D10 | Per-mode full-state persistence; launch Daily unless solved today, then Campaign (v1.33) | Single saved board; relaunch to last-used mode (pre-v1.33) |
| D11 | Board-first B+C hybrid UI, Frappé, Lucide-style icons, 3×3 block logo, flame+number, no player-facing level numbers | Dashboard/avatar-logo layouts |
| D12 | Keep screen awake default on, zero-permission mechanism | System timeout dimming |
| D13 | Grades: arc consistency = Expert, Master = deep contradiction only; par table §9 | Earlier grade calibration |
| D14 | Free/offline/no-ads/no-accounts/zero-permission as product principles (§1) | — |
| D15 | MIT licence, copyright Patrick Pelletier; non-affiliation disclaimer (§20) | Placeholder licence holder |
| D17 | Endless size/difficulty chips stage only; explicit Create applies both and deals; current board untouched until then (§4.3) | Chips deal immediately |
| D16 | Abandoned/restarted records only after attempt starts (first Mate, heart, or hint); unstarted discards record nothing (§11.1/§11.4) | "No actions + under 5 s" skip rule |

### 18.2 Change process

- This document is versioned by date + decisions log. Every
  behaviour change updates this document **first** (or in the same
  change), then code follows on all platforms. Code must not
  silently drift ahead of the design; if implementation and document
  disagree, one is a bug — fix the wrong one and log it.
- **Breaking changes** — anything changing the Daily board for a
  date (seeding, RNG, generation/grading order, ramp), redefining a
  grade boundary, changing par values, or changing hearts/hint/
  timer/record rules — require: (1) explicit owner sign-off recorded
  in §18.1, (2) updated golden vectors (§13.5) in the same change,
  (3) all platforms updated together, or the divergence recorded in
  §19 with a TODO until they are.
- Platform allowances (§17.3) are the only sanctioned divergences.
  Adding one is a design change; an unlisted divergence is a defect.
- Test obligations for changes touching §§8–13: golden daily
  vectors, shared grading corpus, par-table assertions, on every
  platform.

---

## 19. Open issues and known divergences

Tracked convergence work. Target behaviour is always this document.

1. **Web Daily board differs.** Web seeds the daily with
   `hashSeed('matedoku-daily-YYYY-MM-DD')` + mulberry32, producing a
   different board from Android/iOS for the same date. Converge web
   to §13 (splitmix64 + exact Java `Random` port + identical
   generation/grading order + ramp + dealt-under marker), gated by
   §13.5 vectors.
2. **Web par differs.** Web computes par by formula
   (`round15(base[size] * mult[grade])`, base 5:90, 6:135, 7:180,
   8:250, 9:330; multipliers 1 / 1.3 / 1.65 / 2.05 / 2.5 — e.g.
   7×7 Expert 6:15 vs spec 5:30). Replace with the §9 table.
3. **Web grade distribution differs** (Master rarer). Reconcile
   grader/generator (§12) so the same board grades the same;
   verify with a shared corpus.
4. **Web hearts/hints/Finish-it/records parity.** Web must converge
   to §§5–6, 11.3: hints never cost hearts, 3-ladder budget (Zen
   unlimited), Finish it with clean-neutral autofinish, personal
   bests grids, draft caps + reclick + double-tap exit-only.
5. **Web stats parity audit.** Confirm web records the full §11.1
   field set (incl. drafts/strikes/restarts/clean/autofinished/zen)
   and that personal reset preserves settings, in-progress board,
   and level progress exactly as §11.5 requires.
6. **Golden vectors in CI (other platforms).** §13.5 vectors are
   checked in (`DAILY-SPEC.md`) and asserted by the Android harness;
   assert them in every other platform's test suite too.
7. **Colour-blind region distinction** (§17.2) — unspecified;
   consider pattern/letter overlay as a future accessibility
   enhancement. Needs an owner decision; must not alter board
   identity or Daily parity.
8. **iOS app not yet built.** This document is its specification;
    §16 choices (deployment target, widget scope) to be recorded
    when built. Game Center/iCloud remain out of scope (§16).

---

## 20. Licence and disclaimer

Matedoku is released under the **MIT License**, copyright
**Patrick Pelletier**. See [LICENSE](LICENSE).

> Matedoku is an original, independent implementation. It is **not
> affiliated with, endorsed by, or connected to** Meowdoku,
> LinkedIn Queens, or their respective owners. All code and artwork
> in this project are original; any resemblance is limited to the
> shared rules of the placement-puzzle genre (one piece per row,
> column, and region, with no two pieces touching). All trademarks
> belong to their respective owners.
