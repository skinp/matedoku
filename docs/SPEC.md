# Matedoku — Shared Specification

> **Superseded — historical draft, do not implement from this file:**
> [DESIGN.md](../DESIGN.md) is the canonical design document and single
> source of truth (2026-12-11), and this repo's code is at **v1.18**.
> This draft encodes the v1.16 semantics and does not reflect the later
> same-day owner decisions now in DESIGN.md and the code — notably the
> Daily grade ramp (Master weekends only, weekday cap Expert, from
> 2026-12-14; §§1, 2, 10 below are stale on this), personal bests
> (§11), and draft double-tap exit-only (§6, corrected below). Where
> this document and DESIGN.md disagree, DESIGN.md wins. This file is
> kept for history until it is retired or regenerated from DESIGN.md.

**Status:** Draft 0.6 — historical (2026-12-11, updated for Android v1.16; superseded by DESIGN.md, repo code now v1.18)
**Scope:** Game rules, grading, par times, daily seeding, stats, and UI parity
for the Matedoku Android app and the Matedoku web app (in-app Space).
**Reference implementation:** Android (`src/com/pawdoku/app/` in this repo,
notably `Puzzle.java`, `GameTimer.java`, `Eliminations.java`, `Stats.java`,
`GameState.java`, `DraftLimit.java`, `ScreenAwake.java`, `AutoFinish.java`,
`HintLadder.java`, `HintPolicy.java`, `UiSpec.java`) where this document says "Android reference". The web app is
reviewed separately; known web divergences are listed in §12 as convergence
TODOs, not as spec.

The key words **must**, **must not**, **should**, and **may** are normative.
Anything not marked as a platform allowance (§12.2) is intended to behave
identically on both platforms. Where the two apps currently differ, this
document states the converged target, and §12 tracks the work to get there.

---

## 1. The game

Matedoku is a Pawdoku/Meowdoku-style placement puzzle. The placed piece is a
**Mate** (the Mate avatar head).

- The board is an N×N grid divided into exactly **N colour regions**.
- Every region is a single **contiguous, edge-connected** group of cells
  (4-connectivity; diagonal-only contact does not connect a region).
- The player must place **exactly one Mate per row, per column, and per
  region** — N Mates total.
- **No two Mates may touch**, including diagonally (all 8 neighbouring cells
  of a Mate are forbidden for other Mates).
- Every generated board has a **unique solution**. A board with zero or
  multiple solutions must never be presented.
- Board sizes: **5×5 through 9×9** in endless play; the **daily board is
  always 7×7** (§10) — fixed every day of the week, with **no weekly
  size or difficulty ramp** (owner decision, 2026-12-11; §§2, 10).

A board is won when all N Mates are placed on the solution cells. Correctly
placed Mates count toward the win; draft ghosts never do (§6).

## 2. Modes

- **Daily:** one 7×7 board per local calendar date, deterministically seeded
  (§10) so every player on every platform gets the same board for the same
  local date. The Daily is **fixed at 7×7 every day**: there is no weekly
  ramp (no larger/harder boards later in the week) and no day-of-week
  size or grade targeting — the board's grade is whatever the seeded
  7×7 generates as. This is a deliberate owner decision (2026-12-11),
  not an omission; adding a ramp would be a breaking spec change (§14). **Once solved, the daily locks for the rest of that local
  day**: the final board is shown locked (taps, hint, draft, and undo are
  blocked), the completion/result sheet can be reopened (e.g. via the game
  menu's "View result"), and sharing the result stays available — but
  there is **no replay and no manual restart of the Daily, solved or not**
  (the game menu does not offer Restart in Daily mode). In the game menu,
  Daily **hides** Restart and the grid-size/difficulty sections entirely
  (hidden, not disabled — Endless-only controls must not be able to disturb
  the daily slot); a solved daily shows a locked final-state card with
  View result / Share. The one exception
  is a player-initiated stats reset (§11), which clears the solved-daily
  record and reopens today. A new local day always deals a brand-new daily,
  whether yesterday's was finished or not; a stale unfinished daily is
  discarded by rollover (and, per §11, not recorded as abandoned).
- **Endless:** boards of 5×5–9×9, generated on demand, with an optional
  difficulty (grade) preference (§8). Endless level/size progression is
  platform state; the rules, grades, and par times are shared. **Level
  numbers are internal only and must not be shown to the player** (menu,
  completion, stats, share text): progression drives size/difficulty
  bands and stats records, nothing player-facing. The current
  Endless board persists across mode switches and relaunches (§11.1) until
  the player explicitly discards it (New puzzle / Restart / size /
  difficulty change); a discarded board is not replayable, and discarding
  records the attempt (§11).
- **Zen:** a modifier, not a separate board type. In Zen there is **no
  strike pressure and no timer pressure**: wrong placements cost no
  hearts, hint ladders are **unlimited** (no hint budget, §4), and the
  timer accrues elapsed time for stats only, with no timeout consequence
  (§§3–5).

## 3. Hearts and strikes

- The player starts each attempt with **3 hearts**.
- Placing a Mate on a **wrong** cell costs **one heart** (a strike) and
  leaves a **permanent red X** on that cell for the rest of the attempt.
  The red X cannot be removed by tapping, undo, or clearing drafts; it is
  cleared only when the attempt restarts.
- **Heart exhaustion** (third strike, in Daily or Endless): a lose dialog
  offers **Try again** or **Zen**. Either choice **restarts the same
  board** — placements and red X marks cleared, hearts refilled to 3,
  attempt counters and clock reset — and the exhausted attempt is recorded
  in stats as **restarted** (§11). Choosing Zen restarts the board in Zen
  mode. There is **no fail-lock**: retries are free and unlimited, and the
  player keeps retrying the identical puzzle until it is solved (at which
  point a Daily board locks, §2). Heart exhaustion does not change either
  streak (§11): the daily streak is unaffected, and a restart leaves the
  endless solve streak unchanged. The same restart-and-record rule applies
  to a manual Restart in Endless (manual Restart is unavailable in Daily,
  §2) and to hard-limit timer restarts (§5).
- Restarting after strikes does **not** break the daily streak: eventually
  solving the daily board counts for the streak regardless of how many
  attempts it took.
- **Hints never cost hearts** (§4). Hearts are lost **only** to wrong
  Mate placements — with one opt-in exception: a timeout in "timeout
  costs a strike" timer mode (§5), which the player must explicitly
  enable, costs one heart and follows the same third-strike restart
  rule. There is no last-heart hint flow: a hint can never fail or
  restart the board.
- **Zen:** no hearts are ever lost — wrong placements are free, hint
  ladders are unlimited (§4), and there is no strike restart. (Mistakes
  and hints may still be recorded in stats; see §11 on clean solves.)

## 4. Hints — the three-step ladder and hint budget

Hints are a **ladder**, not a one-tap reveal, and they run on their own
budget, **separate from hearts** (Android reference: `HintLadder.java`,
`HintPolicy.java`).

- **Budget:** each board attempt gets **3 hint ladders**
  (`HintPolicy.BUDGET`); the Hint button badge shows credits left. In
  **Zen mode ladders are unlimited** (but still count as hints, so a Zen
  solve with hints is not clean). The budget refills with each fresh
  attempt (restart, heart-exhaustion retry, new board).
- **One credit buys a whole ladder** for one deduction, in three steps:
  1. **Nudge** — the technique name plus the highlighted row / column /
     colour (unit and relevant candidates). No answer cell is named.
  2. **Elimination** — the forced-X squares are ringed.
  3. **Reveal** — the Mate's square glows.
  Escalating the **same** deduction to the next step is **always free**,
  even with the budget exhausted; re-tapping an already-revealed ladder
  is free and counts nothing again. A **new** deduction (the previous one
  resolved or superseded) starts a new ladder and costs a new credit.
  With no credits left, a new-ladder tap is **refused** — hearts and
  board untouched. Marking an elimination or an unrelated X keeps the
  same deduction current, so escalation stays on the paid ladder.
- **Hints never cost hearts** and can never fail or restart the board
  (§3). There is no last-heart hint confirmation.
- **Deductions are computed from the player's current marks**, simplest
  technique first, mirroring the grader tiers (§8) on the current
  candidate grid (empty or draft-ghost cells not eliminated by a placed
  Mate; manual X and wrong-guess red X count as eliminations): blocked
  unit → row/column/colour single → pointing → locking → subset pair →
  arc consistency. Deep multi-step contradiction (Master) is **not**
  searched; such boards fall back to an honestly-labelled **Nudge**
  (the colour with fewest candidates, one verified elimination) rather
  than a faked technique.
- **Soundness:** every deduction's reveal target must be a true solution
  cell, and every step-2 elimination cell must be verified **not** to be
  a solution cell before the deduction is shown. A deduction whose
  eliminations would include the solution (only possible when a manual X
  contradicts the board) must be skipped, never shown; the blocked-unit
  deduction instead rings the suspect marks blocking the Mate.
- Hint usage (ladders used) is recorded in stats (§11); a solve using
  **any** hint step is not a clean solve.
- **Migration:** attempts saved before the budget existed counted hint
  taps in the same counter; those hints count toward the budget as-is
  (credits left clamp at 0 if already over) and hearts already spent on
  old hints are not refunded (§11.1).

## 4.1 Finish it — forced endgame

When the endgame is already trivial, the player may let the app place the
last Mates (Android reference: `AutoFinish.java`).

- A **Finish it** control appears only when **at least one Mate remains**
  and **every** remaining Mate is a forced single **right now,
  simultaneously**: each remaining row's candidate set is exactly its
  solution cell (which also makes it the sole candidate of its column and
  region). Candidates are empty or draft-ghost cells not eliminated by a
  placed Mate (row/column/region/touching, §7); **manual X and
  wrong-guess red X count as eliminations**, draft ghosts never eliminate
  anything (a ghost on a non-solution candidate can keep the control
  hidden; a ghost on the solution cell is overwritten).
- This is **not a singles cascade**: if placing one forced Mate would
  only then force the next, real (if easy) deduction remains and the
  control must stay hidden. A manual X on a solution cell contradicts the
  board and hides the control until the mark is removed.
- Tapping Finish it places every remaining forced Mate (short cascade,
  input locked, draft ghosts cleared) with **no heart cost**. The solve
  counts normally — daily lock and streaks included — but the attempt is
  recorded as **autofinished** and is **never a clean solve** (§11),
  whatever else the attempt looked like. Completion, share text, stats,
  and history must mark autofinished solves as such.
- The control is hidden in Draft mode, while manually paused, while
  generating, and on a solved/locked board. It is controlled by a
  **Settings toggle, default on**; Help explains it.

## 5. Timer and par

Each board has a **par time** determined by size and grade (§9). Timer
behaviour is configurable, with three modes:

1. **Soft par** — passing par is only noted (overtime is shown); play
   continues with no penalty.
2. **Hard limit** — reaching par **restarts the board** (same puzzle, fresh
   attempt).
3. **Timeout costs a strike** — reaching par costs **one heart** (subject to
   the third-strike restart rule, §3) and a fresh par window begins.

Timer invariants, all modes:

- The timer runs **only while the player is actively engaged with that
  board**. It pauses when the app/page is backgrounded or hidden, while a
  dialog/sheet is open, and on mode/board switch.
- There is **no timeout consequence on an inactive board**: time away from a
  board must never cause a strike, a restart, or lost hearts on return.
- Elapsed time accrues for stats even in Zen mode, but Zen has no timeout
  consequence of any kind.
- Par is a property of the board (size × grade, §9), identical on both
  platforms; the chosen timer mode is a player setting.
- **Display is countdown-to-par:** the board clock shows time *left to
  par* while under par and `+` over-par time past it, and is labelled as
  such (help text and accessibility description), so the number is never
  mistaken for elapsed time. Completion deltas use the same wording
  ("left under par" / "over par").

## 6. Draft mode

Draft mode lets the player sketch hypothetical placements before committing.

- Draft placements are **ghosts**: visually distinct from real Mates
  (translucent/ghosted rendering).
- **Concurrent ghost cap by board size** (Android reference:
  `DraftLimit.java`): at most **1 ghost on 5×5, 2 on 6×6, 2 on 7×7,
  3 on 8×8, 3 on 9×9** may be on the board **at once**. Ghosts within the
  cap may still mutually conflict — drafts are a thinking tool, not a
  partial solution — but the whole board must never be ghostable. The
  cap is **concurrent only**: there is no per-game placement budget and
  no cap/mode selector in Settings. Removing a ghost, clearing all
  ghosts, or undoing a ghost placement frees its slot immediately.
- A tap that would exceed the cap **places nothing and costs nothing**
  (no heart, no recorded action, no undo entry); the app gives feedback
  showing the live **count/limit** (e.g. `2/3`) — Android: toast plus a
  shake of the Draft button/chip. A board must never carry more ghosts
  than its size cap; a restored/undone legacy board (pre-cap) over the
  cap is trimmed to the first limit-many ghosts in row-major order.
- Each draft ghost shows **faint preview eliminations**: the cells it would
  eliminate (row/column/region/touching, §7) are previewed in a style that is
  **fainter and/or dashed**, clearly distinct from real auto-X marks.
- A **clear-drafts** action removes all ghosts (and their previews) at once
  and frees every slot. **Draft button reclick rule:** tapping Draft while
  off enters Draft; tapping it again **with ghosts showing clears them
  all (undoable) and stays in Draft**; tapping it again **with no ghosts
  exits Draft**. Long-pressing Draft also clears ghosts in place without
  toggling the mode.
- Drafts **never cost hearts**, are **never checked against the solution**,
  and **never count toward the win**, the placed-Mate progress bubbles, or
  auto-X derivation.
- Draft mode is controlled by a **Settings toggle (enable/disable), default
  on**, in a dedicated **Settings Draft section** that also shows the
  ghost-limit table with the current board's live count/limit and the
  double-tap toggle below. When disabled, the Draft control is
  unavailable/hidden and no new ghosts can be placed.
- **Draft signalling must be unmissable:** while Draft is active the board
  carries a lavender dashed frame and a **DRAFT chip** in the info bar, in
  addition to ghost rendering, so a draft tap can never be mistaken for a
  real placement. The allowance is always visible: the **Draft button
  carries a `count/limit` badge** (e.g. `2/3`, turning red at the cap)
  whether Draft is on or off, and the info-bar chip reads **`DRAFT
  count/limit`** while Draft is on. Screen-reader labels announce the
  count and limit.
- **Double-tap exits Draft and clears ghosts — it never commits**
  (Android v1.18, superseding this draft's original commit-a-ghost
  rule), controlled by a separate Settings toggle ("Double-tap exits
  Draft"), **default on**. Double-tapping anywhere in Draft — on a
  ghost or elsewhere — exits Draft and clears every ghost; no Mate is
  placed and no heart can cost. With the toggle off, double-taps behave
  as two ordinary draft taps.

## 7. Auto-X and manual X

- **Auto-X** marks are **derived**, not player state: an otherwise-empty cell
  is auto-X when a correctly placed Mate eliminates it — same **row**, same
  **column**, same **region**, or **touching** the Mate (including
  diagonally).
- Removing a Mate, or undoing its placement, **clears exactly those derived
  marks no longer forced** by any remaining placed Mate. Auto-X is recomputed
  from the current board; it is never stored as independent state.
- **Manual X** marks placed by the player are player state and are
  **preserved** across Mate placement/removal and undo of Mate placements;
  auto-X derivation must never overwrite or erase a manual X.
- **Tapping an auto-X cell is a safe no-op**: it must not place a Mate, cost
  a heart, or convert the mark into a manual X by accident. (Deliberate
  manual-X placement follows the normal cell-tap cycle on non-auto-X cells.)
- Wrong-guess **red X** marks (§3) and **draft ghosts/previews** (§6) keep
  their own rendering and are never reported or treated as auto-X.
- Draft preview eliminations are fainter/dashed and distinct from auto-X
  (§6); placing/removing a draft never changes real auto-X marks.
- **Drag paint / drag erase:** dragging across cells paints or erases
  manual X marks, with the stroke mode fixed by the **starting cell** for
  the whole stroke: starting on a manual X **erases** manual X marks on
  swiped cells; starting on an empty cell **paints** manual X marks;
  starting on a Mate, red X, draft ghost, or auto-X cell starts **no
  stroke**. A stroke never bakes auto-X into manual state (auto-X cells
  crossed by a paint stroke stay derived, §7 above), never removes Mates,
  red X, or drafts, and is **one undo step** for the whole stroke.

## 8. Difficulty grades

Boards are graded by the hardest reasoning technique a solver needs. The
five grades, in order, are **Easy, Medium, Hard, Expert, Master**. The
taxonomy is cumulative — each grade may use the techniques of the grades
below it — and the boundaries are normative:

| Grade | Required technique ceiling |
|---|---|
| **Easy** | Forced singles only (a row/column/region with one candidate cell left). |
| **Medium** | Pointing/locking (region↔line interactions). |
| **Hard** | Subsets / Hall sets / pigeonhole reasoning. **No arc consistency, zero hypotheticals.** |
| **Expert** | Arc consistency / one-step lookahead. |
| **Master** | Deep multi-step contradiction only — no lesser technique suffices. |

Notes:

- **Arc consistency belongs to Expert, not Hard.** A board that needs arc
  consistency or any lookahead must not be labelled Hard.
- **Master is reserved** for boards where deep multi-step contradiction is
  genuinely required; a board solvable by one-step lookahead is Expert.
- Easy–Hard must be solvable with **zero hypotheticals** (no guessing, no
  trial placements).
- Grade is a property of the generated board, computed by the grader, and
  shown to the player (difficulty pill, §11/§13). The same board must grade
  identically on both platforms; grader changes are spec changes (§14).
- When the player sets a grade preference in endless play, generation is
  generate-and-test toward that grade; if the attempt cap is hit, the
  closest grade wins and the board is labelled with its **actual** grade,
  never the requested one.
- Grade *distribution* is a generator property, not a rule, but large
  distribution differences between platforms are a convergence defect (§12):
  e.g. Android's measured v1.4 distribution is Expert-majority (~45–65%),
  Master ~20–37%, Hard ~4–8%, Medium ~4–11%, Easy ~0–1.5% (200 boards/size,
  120 at 9×9). A platform where Master is far rarer is grading or generating
  differently and must be reconciled.

## 9. Par table

Par time in **seconds** by board size (rows) and grade (columns). This table
is the converged target (Android reference, `Puzzle.parSeconds`); it is
monotone in both size and grade.

| Size | Easy | Medium | Hard | Expert | Master |
|---|---|---|---|---|---|
| 5×5 | 90 | 105 | 120 | 150 | 180 |
| 6×6 | 120 | 150 | 180 | 225 | 270 |
| 7×7 | 180 | 225 | 270 | 330 | 405 |
| 8×8 | 240 | 300 | 375 | 465 | 570 |
| 9×9 | 300 | 390 | 480 | 600 | 825 |

For reference, the daily board (7×7) pars are 3:00 / 3:45 / 4:30 / **5:30**
(Expert) / 6:45. Par values feed the timer (§5) and time-vs-par stats
(§11); a platform computing par by formula instead of this table is
non-conformant (§12).

## 10. Daily board seeding

The Daily board is **fixed at 7×7 for every date** — no weekly ramp, no
weekday-dependent size, and no weekday grade targeting (owner decision,
2026-12-11; §2). The `generate(7, …)` below is therefore unconditional:
the size must not become a function of the day of week without a breaking
spec change (§14).

The daily board must be **bit-identical** on Android and web for the same
local date. The Android reference algorithm is the spec:

```
dateInt = YYYY*10000 + MM*100 + DD        // player's local date
seed    = splitmix64(dateInt XOR 0x4D415445444F4B55)
                                          // 0x4D415445444F4B55 = "MATEDOKU" ASCII
board   = generate(7, java.util.Random(seed))
```

`splitmix64` here is exactly the Android `Puzzle.dailySeed` function,
including its initial golden-gamma add (all arithmetic is unsigned 64-bit
wraparound; `>>>` is a logical shift):

```
z = (dateInt XOR 0x4D415445444F4B55) + 0x9E3779B97F4A7C15
z = (z XOR (z >>> 30)) * 0xBF58476D1CE4E5B9
z = (z XOR (z >>> 27)) * 0x94D049BB133111EB
seed = z XOR (z >>> 31)
```

Generation order inside `generate(n, rng)` is part of the spec:

```
generate:  repeat { sol = randomSolution(n, rng)
                    up to 60 attempts { region = growRegions(n, sol, rng)
                                        if repairToUnique(n, region, sol, rng)
                                            return board } }
```

i.e. **randomSolution → growRegions → repairToUnique**, with the same RNG
call order, iteration order, and tie-breaking as the Android reference.
Changing any of these changes the daily board and is a breaking spec change
(§14).

### 10.1 Replicating `java.util.Random` on the web

The web implementation must replicate `java.util.Random` **exactly** — the
documented 48-bit LCG and its derived-value algorithms — not approximate it
with a different PRNG:

- **Seeding:** `state = (seed XOR 0x5DEECE66D) AND ((1<<48) − 1)`.
- **`next(bits)`:** `state = (state * 0x5DEECE66D + 0xB) AND ((1<<48) − 1)`;
  return the top `bits` bits of the new state.
- **`nextInt(bound)`:** for power-of-two bounds,
  `(bound * next(31)) >> 31`; otherwise the rejection-sampling loop over
  `next(31)` exactly as specified by the JDK (including its overflow-based
  rejection condition). A naive `next(31) % bound` is **not** equivalent.
- **`nextDouble()`:** `((next(26) << 27) + next(27)) / 2^53`.
- **`Collections.shuffle(list, rng)`** (used by the generator): for
  `i = size` down to `2`, swap element `i−1` with element `rng.nextInt(i)`.
- 64-bit arithmetic (seed mixing, LCG state) must be exact — in JavaScript
  this means `BigInt` or careful 48-bit-safe decomposition; plain `Number`
  arithmetic silently loses low bits and will diverge.

The generator's RNG surface is `nextInt(bound)`, `nextDouble()`, and
shuffle; all three must match the JDK bit-for-bit, and the ported
`randomSolution` / `growRegions` / `repairToUnique` must consume them in the
identical order (including stable-sort behaviour where the reference relies
on it).

### 10.2 Golden test vectors (TODO)

- [ ] Record **golden vectors** from the Android reference for a set of
      sample dates (spanning month/year boundaries and a leap day): for each
      date, the `dateInt`, the 64-bit `seed`, the full 7×7 **region map**,
      and the **solution** (column per row).
- [ ] Check the vectors into the repo (e.g. `docs/test-vectors/daily.json`)
      and assert them in both platforms' test suites. A daily-board change
      that is not an intentional, versioned spec change (§14) must fail CI.
- [ ] Add unit vectors for the RNG port itself (seed → first N outputs of
      `nextInt(bound)` for several bounds, `nextDouble()`, and a shuffle of
      a known list), so RNG divergence is caught before board divergence.

## 11. Stats

Both platforms track the same stats model; presentation may differ, the data
and definitions must not.

- **Per-board log:** one record per finished/abandoned attempt capturing at
  least: timestamp, mode (daily/endless, level where applicable), size,
  grade, result (solved / restarted / abandoned), time, par, hearts lost,
  hints spent (ladders used, §4), drafts used, strikes, restarts, whether
  the solve was **clean**, and whether it was **autofinished** (§4.1).
  Pre-autofinished records (14 fields) still decode, defaulting
  autofinished to false.
- **Clean solve:** solved with no hearts lost, no hints, no mistakes, and
  **not autofinished** — Finish it places Mates for the player, so an
  autofinished solve is never clean, and recording must force
  clean=false for autofinished records whatever the caller said. (In Zen,
  mistakes and hints can occur without hearts lost, so clean must check
  them explicitly, not just hearts.)
- **Autofinished aggregate:** solved-via-Finish-it is counted as a subset
  of solved, alongside the clean count, and history rows label such
  solves (e.g. "Solved · autofinished").
- **Aggregates:** attempts, solves, clean solves, restarts, abandonments,
  hearts/hints/drafts/strikes totals, total time, and **time-vs-par** (mean
  of time/par over solved attempts; 1.00× = exactly par).
- **Daily streak:** current and best. Solving the daily after any number
  of heart-exhaustion/manual restarts counts (§3); the streak is about
  solving on the day, not about solving first try. **Alive/missed rule:**
  if yesterday's daily was solved and today's is still pending, the streak
  is **alive** and displays its full count; solving today increments it
  (today included). If a full local day passes with the daily unsolved,
  the current streak is **0** — displays must normalize to 0 after a
  missed day, never keep showing the stale count until the next solve.
- **Endless solve streak:** solving an Endless board increments it by 1;
  **abandoning** an Endless board (below) **resets it to 0**; a restart
  (manual, heart-exhaustion, or hard-limit timer) leaves it **unchanged**.
- **Abandoned recording:** explicitly discarding an Endless board — New
  puzzle, size change, or difficulty change, including discarding the
  saved Endless slot from the Daily screen — records the attempt once as
  **abandoned** only if the attempt had started (Mate placed, heart
  lost, or hint spent — DESIGN.md §11.1/§11.4, canonical; an
  unstarted discard records nothing, the
  existing rule) and resets the endless streak. Restart records
  **restarted** (same-board retry). **No recording** happens on relaunch,
  on Daily↔Endless mode switch (the attempt is paused and restored,
  §11.1), or for a solved board (never double-recorded). A Daily attempt
  discarded by day rollover is **not** recorded (existing semantics);
  only explicit Endless discards record abandoned.
- **Mastery by grade:** per-grade solved/clean counts, clean %, solve %,
  and time-vs-par.
- **By-size breakdown:** per-size solved, solve %, average time, time-vs-par.
- **History:** the per-board log is retained (capped on-device is acceptable)
  and drives history/calendar views; aggregates are maintained independently
  so capping the log does not lose totals.
- **Personal reset:** a player-initiated "reset stats" clears stats, log,
  and streaks but **keeps settings/preferences, any in-progress board, and
  endless level progress** (Android reference behaviour). It must not delete
  the current game or the player's place in endless mode. One deliberate
  exception: reset clears the solved-daily record (and any solved saved
  Daily slot), so **today's daily reopens** even if it was locked (§2).

### 11.1 Persistence: dual-slot full-state restore

Daily and Endless each own an independent **full-state snapshot slot**
(Android reference: `savedDaily` / `savedEndless` preferences plus a
`lastModeDaily` flag; the storage keys are platform detail, the behaviour
is spec):

- Switching Daily↔Endless — in-session or across relaunch — restores each
  mode's **exact** board and state; relaunch returns to the **last-used
  mode**. Quitting and returning to Endless shows the same board until an
  explicit New puzzle / Restart / size / difficulty change discards it.
- A slot persists: mode/level/difficulty preference/daily date, size and
  grade, the full cell grid (manual X, Mates, red wrong-X, drafts),
  hearts, active hint target and hint-ladder state (step, technique, key,
  highlight and step-2 masks; the hint budget itself is the attempt hint
  counter), draft-mode toggle, manual-pause and
  done/solved flags, board restart count, timer elapsed/remaining/
  overtime/par, attempt counters (hearts lost, hints, drafts, strikes,
  mistakes, actions, autofinished flag) with a recorded flag, and the
  **full undo stack**.
  Board identity is by deterministic regeneration (level + difficulty, or
  daily date), so regions/solution are identical after restore. A solved
  Daily slot restores as the locked final board (§2); pre-snapshot solves
  reconstruct the locked board, recovering time/hearts/hints from the
  stats log when present.
- **Excluded** (derived or lifecycle, never persisted): placed-Mate count
  (recounted from the grid), timer engagement timestamps (re-based on
  resume so background time never counts, §5), dialog state, generation
  state, and view/gesture state.
- Snapshot wire format is **versioned** (Android reference:
  `GameState.encode/decode`). **v2** (Android v1.13) adds the
  double-tap-exits-draft setting; **v3** (Android v1.15) adds the attempt
  autofinished flag; **v4** (Android v1.16) adds the hint-ladder state.
  **Older saves still decode**: v1 defaults double-tap-exits-draft on,
  pre-v3 defaults autofinished false, and pre-v4 has no ladder — a legacy
  glowing hint migrates to a revealed ladder, already-used hints count
  toward the §4 budget (clamped at 0 left), and hearts are unchanged
  (no refund for hearts spent on old hints). Over-cap legacy ghosts are
  trimmed on restore (§6). The draft ghost cap is derived from board
  size, so no draft count is persisted beyond the ghosts in the cell
  grid. A future format bump must keep decoding the previous version or
  record the migration here.
- Snapshots are written on every mutation and on pause/backgrounding. A
  **corrupt snapshot falls back to a fresh board** — never a partial
  restore, never a crash. **Global settings win** over snapshot copies on
  restore: a setting changed in one mode must not revert when switching
  back. Saves predating snapshots migrate in place (Endless as before,
  legacy drafts/timer restored on the fresh deal, stats untouched).
- **Leaderboard (web only, §12.2):** opt-in only, and only **aggregates**
  leave the device — never the per-board log. Android has no leaderboard
  and stays fully offline.

## 12. Known divergences and convergence TODOs

### 12.1 Defects to converge (target = this spec)

- [ ] **Daily board differs.** Web currently seeds the daily with
      `hashSeed('matedoku-daily-YYYY-MM-DD')` + mulberry32, producing a
      different board from Android for the same date. Converge web to §10
      (splitmix64 + exact `java.util.Random` port + identical generation
      order), gated by the golden vectors in §10.2.
- [ ] **Par differs.** Web currently computes par by formula,
      `round15(base[size] * mult[grade])` with base 5:90, 6:135, 7:180,
      8:250, 9:330 and multipliers 1 / 1.3 / 1.65 / 2.05 / 2.5 — e.g. 7×7
      Expert is 6:15 on web vs the spec/Android **5:30**. Replace the
      formula with the §9 table on web.
- [ ] **Grade distributions differ.** Web Master is rarer than Android's
      measured distribution (§8). Reconcile grader/generator so the same
      board grades the same and distributions are comparable; verify with a
      shared corpus of generated boards graded by both implementations.
- [ ] **Golden vectors missing.** Neither platform yet asserts §10.2 vectors;
      add them before/with the web daily-seeding change so convergence is
      provable, not eyeballed.
- [ ] **Hearts/hints/Finish-it parity.** Web must converge to Draft 0.6:
      hints never cost hearts, 3-ladder budget (Zen unlimited) with the
      three-step ladder, hearts lost only to wrong Mates (plus opt-in
      timer strike), and Finish it with autofinished-never-clean stats.
- [ ] **Stats parity audit.** Confirm web records the full §11 per-board
      field set (including drafts/strikes/restarts/clean) and that personal
      reset on web preserves settings, in-progress board, and level
      progress exactly as §11 requires.

### 12.2 Intentional platform allowances (not defects)

- **Web leaderboard + admin wipe:** web may offer an opt-in leaderboard
  (aggregates only, §11) and an owner-only admin stats wipe. Android has
  neither.
- **Android fully offline:** the Android app requests **zero permissions**
  and makes no network calls; it must stay that way. No spec feature may
  require connectivity on Android.
- **Keep screen awake (Android v1.14):** while the app is in the
  foreground (board and open sheets alike), the screen must not dim or
  sleep on the system timeout — the player may think over a board
  untouched for minutes. Android implements this with the window flag
  `FLAG_KEEP_SCREEN_ON` (activity window plus each sheet/dialog window),
  which needs **no `WAKE_LOCK` or any other permission**, keeping the
  zero-permissions rule above. The flag must be cleared when the activity
  pauses, so a backgrounded app never holds the screen. It is controlled
  by **Settings → Keep screen awake**, **default on** (including on
  upgrade); turning it off restores the normal system screen timeout and
  applies immediately. Help explains it in a SCREEN section. Decision
  logic: `ScreenAwake.java` (flag only while setting on **and** activity
  resumed), covered by the JVM harness. Web equivalent is the Screen
  Wake Lock API where available; absence on web is a platform allowance,
  not a gameplay divergence.
- **Web is the more evolved surface** (richer visuals, leaderboard) and
  Android is the lightweight offline build — but core gameplay, grades, par,
  daily board, and stats definitions are shared and must not drift. Visual
  richness may differ; layout structure and iconography follow §13 on both.

## 13. UI parity

Both apps share a **board-first** layout. Selectors, help text, and
marketing copy live in sheets/menus, not on the main screen.

- **Top icon bar:** game pill (mode selector, e.g. Daily/Endless), **?**
  (help), **trophy** (stats/leaderboard), **gear** (settings) — one
  consistent Lucide-style outline icon set, one colour. The **trophy is not
  gold/yellow**; it matches the other icons. The hint bulb must read as a
  bulb (round glass, filament, screw base).
- **Modest gap** under the top bar — present but minimal, not a giant void;
  leftover height goes to breathing room around the board cluster, with the
  action row anchored near the bottom.
- **Info bar:** `timer · difficulty pill · size · flame + number`, in that
  order. Difficulty pill and grid size (e.g. `7×7`) are **separate**
  elements; the streak is a **flame icon + number** at the far right with no
  "Streak" word (it reads like "strikes" next to hearts; screen-reader
  labels still announce the daily streak). No repeated "Daily" text here
  (the game pill carries it), no hearts or hit bubbles in the info bar.
- **Board-attached strip** directly above the grid, aligned to the board's
  width/edges with a tight gap to the board: **placed-Mate hit bubbles on
  the left, hearts on the right**.
- **Board:** front and centre at near-full width (capped on large screens so
  tablets/desktop don't balloon it; desktop browser may expand only on
  clearly non-mobile viewports).
- **Bottom action row:** **Undo / Hint / Draft** only, near the bottom,
  finger-sized targets (≥48dp-equivalent). The Hint button carries a
  **credits-left badge** for the §4 hint budget (unlimited in Zen), and
  ladder steps show a banner naming the step (nudge / elimination /
  reveal) and technique. The **Finish it** pill (§4.1), when it appears,
  floats above the action bar so the board and controls never shift. The
  Draft button carries the
  `count/limit` ghost badge and the info-bar DRAFT chip shows
  `DRAFT count/limit` while Draft is on (§6); Settings has a dedicated
  Draft section (allow toggle, limit table + live count, double-tap
  toggle).
- **Responsive/fluid:** layout adapts across aspect ratios (~2:1 to ~3:1
  phones, tablets/foldables, landscape, desktop) with safe-area insets;
  landscape may move chrome to a side rail. The Android reference formulas
  are in `UiSpec.java` (unit-scaled chrome, 660dp board cap, 45/55 leftover
  split); web should match the structure and proportions.
- **Theme:** Catppuccin **Frappé** palette on both platforms.
- **Logo:** coloured irregular region blocks (3×3 block motif) with a tiny
  Mate on one block, "Matedoku" under/beside it — not an avatar-only logo.
  Any preview/mock board in branding or help must be a valid board (real
  contiguous regions, §1).
- **Game menu sheet:** Frappé sheet; Daily hides Restart + size/difficulty
  and shows a locked card once solved (§2); Endless shows icon action
  cards (New puzzle / Restart / Pause) above size + difficulty chips.
  Choice chips are single-line labels at equal height — never wrapped or
  squeezed. No player-facing level numbers anywhere (§2).
- **Help sheet:** structured and visual — mini-board diagram (valid board,
  §1), gesture/hearts/tools icon rows, grade pills; short copy that
  references the actual in-app elements, not a wall of text.
- Accessibility: icon-only controls carry screen-reader labels; streak,
  hearts, and timer state are announced meaningfully even where the visual
  label is icon+number only.
- **Completion sheet** (same design for Daily and Endless, reopenable for
  a locked Daily): brand/logo, headline, grade pill with its technique
  descriptor (§8), a **time-vs-par bar** with the under/over delta,
  hearts + hints + clean-solve indication (autofinished solves labelled
  as such, never clean, §4.1), flame streak, logbook summary
  rows, and **Share** plus the mode's next action (Endless/Done after a
  Daily; Done/Next puzzle after Endless). Frappé palette, the §13 icon set,
  scrollable and responsive — not a title-plus-message text dump.
- **Stats sheet:** brand header, progression rows (including abandoned
  and restarted counts), streak rows, charts (grade mastery, time-vs-par,
  daily calendar), mastery-by-grade and by-size rows, a recommendation,
  and **recent-board history rows** showing result label/icon (Solved /
  Restarted / Abandoned, abandoned visually distinct), mode/date (no level numbers, §2),
  grade, size, time vs par, hearts lost, hints, drafts, and an
  autofinished marker where applicable — structured
  rows, never a monospace text dump. The §11 data definitions are shared
  even where presentation richness differs (§12.2).

## 14. Versioning and spec change process

- This document is versioned (`Draft 0.1`, then `1.0` at first converged
  release). Every change bumps the version and adds a changelog entry below
  with date, author, and rationale.
- **Breaking changes** — anything that changes the daily board for a given
  date (seeding, RNG, generation order), redefines a grade boundary, changes
  par values, or changes hearts/hint/timer rules — require: (1) explicit
  sign-off from the project owner, (2) updated golden vectors (§10.2) in the
  same change, and (3) both platforms updated together, or the divergence
  recorded in §12.1 with a TODO until they are.
- **Non-breaking changes** (clarifications, new optional stats fields, UI
  polish within §13) still go through this document first: spec change
  lands, then code follows on both platforms. Code must not silently drift
  ahead of the spec; if implementation reality and this document disagree,
  one of them is a bug — fix the wrong one and note it in the changelog.
- Platform allowances (§12.2) are the only sanctioned divergences. Adding a
  new allowance is a spec change; an unlisted divergence is a defect.
- Test obligations: golden daily vectors (§10.2), a shared grading corpus
  (§12.1), and par-table assertions on both platforms are part of "done" for
  any change touching §§8–10.

### Changelog

- **Draft 0.6 (2026-12-11):** Encodes the Android v1.15/v1.16 semantics —
  a **breaking hearts/hint rule change** (§14), owner-directed: **Finish
  it** forced-endgame placement when every remaining Mate is a
  simultaneous forced single, autofinished solves never clean (§§4.1,
  11); hints become a **three-step ladder** (nudge → elimination →
  reveal) on a **separate budget of 3 ladders per attempt, Zen
  unlimited**, and **hints never cost hearts** — hearts are lost only to
  wrong Mates plus the opt-in timer strike (§§2–4). Snapshot codec v3
  (autofinished) and v4 (hint ladder) with legacy migration (§11.1);
  stats records/aggregates gain autofinished (§11). No change to grades,
  par, or daily seeding. Web must converge to §§3–4.1 (recorded here as
  the target; §12.1 audit applies).
- **Draft 0.5 (2026-12-11):** Encodes the Android v1.14 keep-screen-awake
  behaviour (§12.2): `FLAG_KEEP_SCREEN_ON` on the activity and sheet
  windows while foregrounded, cleared on pause, Settings → Keep screen
  awake default on, Help SCREEN section, still zero permissions (no
  `WAKE_LOCK`). No change to grades, par, or daily seeding.
- **Draft 0.4 (2026-12-11):** Encodes the Android v1.13 semantics:
  concurrent draft ghost cap by board size (5×5:1, 6×6:2, 7×7:2, 8×8:3,
  9×9:3), no placement budget or selector, over-limit tap is a free no-op
  with count/limit feedback, legacy over-cap ghosts trimmed on
  restore/undo (§6); Draft button `count/limit` badge + `DRAFT
  count/limit` chip (§§6, 13); Draft reclick rule — clear-and-stay with
  ghosts, exit with none — plus long-press clear (§6); Settings Draft
  section (§§6, 13); snapshot codec v2 with v1 migration (§11.1). Records
  the owner decision that the Daily is **fixed 7×7 with no weekly ramp**
  (§§1, 2, 10). No change to grades, par, or daily seeding.
- **Draft 0.3 (2026-12-11):** Encodes the Android v1.12 semantics: game
  menu hides Restart + size/difficulty in Daily with a solved-daily locked
  card, Endless icon action cards, Frappé sheets, single-line equal-height
  chips (§§2, 13); no player-facing level numbers (§2); Help redesign with
  mini-board diagram (§13); stats dashboard and completion-sheet redesign
  with "left under par" labelling (§13); countdown-to-par timer display
  (§5); Draft signalling (lavender dashed frame + DRAFT chip) and
  double-tap-exits-Draft setting, default on (§6). No change to grades,
  par, or daily seeding.
- **Draft 0.2 (2026-12-11):** Encodes the Android v1.11 semantics: daily
  locks once solved with no manual Daily restart (§2); heart-exhaustion
  Try again/Zen restart recorded as restarted, no fail-lock (§3); drag
  paint/erase strokes (§7); abandoned recording, endless-streak reset on
  abandon, and daily-streak alive/missed-day rules (§11); dual-slot
  full-state persistence (§11.1); completion-sheet and stats-sheet design
  (§13). No change to grades, par, or daily seeding.
- **Draft 0.1 (2026-12-11):** Initial shared spec. Encodes Android-reference
  rules, grades, par table, and daily seeding; lists known web divergences
  (daily seeding/PRNG, par formula, grade distribution) as convergence
  TODOs. Web review runs separately.
