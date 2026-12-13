# Matedoku Daily — portable generation spec

Both apps (Android + web) implement this identically so the Daily
board is bit-identical everywhere. Daily is always 7×7, seeded from
the player's **local** date: `dateInt = YYYY*10000 + MM*100 + DD`.

## Algorithms

### Algorithm 0 — legacy (dates before 2026-12-14)

```
seed  = splitmix64(dateInt XOR 0x4D415445444F4B32)   # "MATEDOK2" ASCII, seed epoch 2
board = generate(7, Random(seed))
```

`splitmix64(x)`: `z = x + 0x9E3779B97F4A7C15; z = (z ^ (z>>>30)) *
0xBF58476D1CE4E5B9; z = (z ^ (z>>>27)) * 0x94D049BB133111EB; return
z ^ (z>>>31)` (all arithmetic unsigned 64-bit wraparound).

### Algorithm 1 — grade ramp (v1.18, dates ≥ 2026-12-14)

Master is **weekend-only**; weekday target grade ranges ramp up
through the week (weekday of the local date, Mon=1 … Sun=7):

| Weekday | Target grades |
|---|---|
| Mon | Easy–Medium |
| Tue | Easy–Hard |
| Wed | Medium–Expert |
| Thu | Hard–Expert |
| Fri | Expert |
| Sat | Expert–Master |
| Sun | Master |

Generate-and-test over a deterministic seed sequence:

```
seed(k) = splitmix64((dateInt XOR 0x4D415445444F4B32)
                     + k * 0x9E3779B97F4A7C15)     for k = 0, 1, 2, …
board(k) = generate(7, Random(seed(k))), graded by grade()
```

`seed(0)` is the legacy-algorithm seed under the same epoch-2
tag, so a date whose legacy board already fits its target range
keeps that exact board.

Acceptance, in order:

- **Phase A**, k ∈ [0, 120): grade in the target range.
- **Phase B**, k ∈ [120, 240): grade in the widened range —
  Mon Easy–Hard, Tue Easy–Expert, Wed Easy–Expert, Thu
  Medium–Expert, Fri Hard–Expert, Sat Hard–Master, Sun
  Expert–Master.
- **Phase C**, k ∈ [240, 600): hard cap only (weekday grade ≤
  Expert; weekend any grade).
- **Fallback** after 600 attempts: the earliest board seen that
  satisfies the hard cap (tracked throughout); if none was seen
  (probability < (1/3)^600 on a weekday), the last board generated.

The hard cap (no weekday Master) therefore holds whenever any
cap-satisfying board appeared at all.

Weekday is computed from `dateInt` with the days-from-civil
algorithm (Howard Hinnant) — pure arithmetic, no timezone/locale;
the caller supplies the local date.

`Random` is `java.util.Random`, the documented 48-bit LCG,
implementable in any language. `generate()` (randomSolution →
growRegions → repairToUnique, same Random call order) and
`grade()` (technique tiers: Easy singles, Medium pointing/locking,
Hard subsets, Expert arc consistency, Master deep contradiction)
are the other halves of the spec; their exact behaviour is defined
by `Puzzle.java`, which the web implementation must mirror.

## Upgrade / mid-day preservation

- Seed epoch 2 (v1.56) rotated the Daily tag to `MATEDOK2`:
  every date's board changed, legacy and ramp alike. Dates
  before **2026-12-14** still use algorithm 0, later dates the
  ramp, both under the epoch-2 tag.
- On epoch migration, saved Daily/Campaign/Endless slots are
  dropped (their marks belong to old boards); Campaign
  unlocks/stars and the Daily solved-today lock/streak carry.
- An in-progress or solved daily dealt under algorithm 0 keeps that
  board after upgrading, even on/after the cutoff: Android stores
  the algorithm in the board snapshot (`GameState.dailyAlgo`,
  snapshot v6; pre-v1.18 snapshots decode as legacy) and
  regenerates with it. The web app needs the equivalent marker in
  its saved daily state.
- A fresh daily (no saved board for that date) uses the algorithm
  for its date.

## Test vectors

`regionFnv` is FNV-1a 64 over region ids (+1) in row-major order,
hex. `attempts` counts boards generated (1 = seed 0 accepted).
Reproduce with `tools/DailyVectors.java`.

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

## Performance (desktop JVM, 52-week sweep from 2026-12-14)

Generation runs on a background thread in the app. Worst weekday is
Monday (Easy–Medium is the rarest target): max 35 attempts,
avg 34 ms, max 211 ms per daily over 52 Mondays. Sunday (Master
only): max 10 attempts, avg 16 ms, max 52 ms. All other weekdays
≤ 8 attempts, ≤ 40 ms max. Phase B/C fallbacks were never reached
in the sweep. Expect roughly 2–4× these times on a phone — worst
case about a second on a Monday, off the UI thread.
