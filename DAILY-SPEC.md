# Matedoku Daily — portable generation spec

Both apps (Android + web) implement this identically so the Daily
board is bit-identical everywhere. Daily is always 7×7, seeded from
the player's **local** date: `dateInt = YYYY*10000 + MM*100 + DD`.

## Algorithms

### Algorithm 0 — legacy (dates before 2026-12-14)

```
seed  = splitmix64(dateInt XOR 0x4D415445444F4B55)   # "MATEDOKU" ASCII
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
seed(k) = splitmix64((dateInt XOR 0x4D415445444F4B55)
                     + k * 0x9E3779B97F4A7C15)     for k = 0, 1, 2, …
board(k) = generate(7, Random(seed(k))), graded by grade()
```

`seed(0)` is the legacy seed, so a date whose legacy board already
fits its target range keeps that exact board.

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

- Dates before **2026-12-14** (a Monday, so the first ramp week
  runs Mon–Sun intact) keep legacy boards exactly — including
  today at v1.18 release (2026-12-11, Expert).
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
| 20261211 | Fri | 0 | Expert | 1 | [3,6,4,2,0,5,1] | 2b91f8643557dc60 |
| 20261212 | Sat | 0 | Expert | 1 | [2,0,6,3,5,1,4] | 0c785fdb006436e8 |
| 20261213 | Sun | 0 | Master | 1 | [5,3,1,6,2,4,0] | a5d604ecc3c81a96 |
| 20261214 | Mon | 1 | Easy | 6 | [3,5,1,6,0,4,2] | f17b92a9ddc67f75 |
| 20261215 | Tue | 1 | Hard | 4 | [3,1,6,4,0,2,5] | 647ab854f1b3bc6a |
| 20261216 | Wed | 1 | Expert | 1 | [6,0,4,1,3,5,2] | bcf4e741de614ee9 |
| 20261217 | Thu | 1 | Expert | 1 | [2,0,3,6,4,1,5] | bdbf55d8ee9a1782 |
| 20261218 | Fri | 1 | Expert | 1 | [6,2,0,5,3,1,4] | f5e052e6a7c24dc2 |
| 20261219 | Sat | 1 | Master | 1 | [0,5,1,3,6,2,4] | a0eba422c3906c3f |
| 20261220 | Sun | 1 | Master | 6 | [3,5,2,0,4,6,1] | 108abd13ba41c156 |

## Performance (desktop JVM, 52-week sweep from 2026-12-14)

Generation runs on a background thread in the app. Worst weekday is
Monday (Easy–Medium is the rarest target): max 60 attempts,
avg 51 ms, max 249 ms per daily over 52 Mondays. Sunday (Master
only): max 16 attempts, avg 25 ms, max 167 ms. All other weekdays
≤ 8 attempts, ≤ 40 ms max. Phase B/C fallbacks were never reached
in the sweep. Expect roughly 2–4× these times on a phone — worst
case about a second on a Monday, off the UI thread.
