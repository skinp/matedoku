# Matedoku

A free, offline, ad-free placement puzzle for Android. Place one **Mate** in
every row, column, and colour region of the board — and no two Mates may
touch, not even diagonally. Every board has exactly one solution.

<p align="center"><img src="res/mipmap-xxxhdpi/ic_launcher.png" alt="Matedoku icon" width="128"></p>

No ads. No in-app purchases. No accounts. No network. The app requests
**zero Android permissions** and works entirely offline — your boards,
streaks, and stats never leave your phone.

## Features

- **Daily board** — one 7×7 board per day, the same for everyone, seeded
  deterministically from the date. The Daily is fixed at 7×7 every day,
  but its grade ramps through the week (from 2026-12-14): gentler
  Mon–Tue, harder Wed–Fri (Expert at most), and **Master only on
  Sat–Sun**, Sunday hardest. Once solved it locks for the day: view
  your result and share it, no replay.
- **Endless mode** — 5×5 to 9×9 boards generated on demand, with an
  optional difficulty preference.
- **Five difficulty grades** based on the hardest reasoning technique a
  board needs (see below), each with a **par time**.
- **3 hearts** — lost only to wrong placements (plus the opt-in
  "timeout costs a strike" timer mode, if you enable it). Lose all three
  and you retry the same board with hearts refilled; there is no fail-lock.
- **Hint ladder** — hints never cost hearts; they have their own budget
  of **3 ladders per board attempt** (badge shows credits left). One
  credit buys a whole ladder for one deduction: tap for a **nudge**
  (technique + highlighted row/column/colour, no answer), again for the
  forced **eliminations**, again to **reveal** the Mate. Escalating the
  same deduction is free; a new deduction costs a new credit.
- **Finish it** — when every remaining Mate is already forced (the only
  square left in its row, column, and colour given your marks), a Finish
  it button places them for you, no heart cost. The solve counts, but is
  marked **autofinished** (neutral badge; can still be clean). Settings toggle,
  on by default.
- **Zen mode** — no strike pressure, no timer pressure, unlimited hint
  ladders.
- **Draft mode** — sketch ghost placements with faint preview eliminations
  before committing, capped by board size (5×5: 1 ghost at once, 6×6/7×7:
  2, 8×8/9×9: 3; removing or clearing a ghost frees its slot). The Draft
  button badge and DRAFT chip show the live count/limit, tapping Draft
  again with ghosts showing clears them and stays in Draft (tap again
  with none to exit). Double-tapping anywhere in Draft exits Draft and
  clears every ghost — it never commits a ghost as a Mate and never
  costs a heart (Settings toggle, default on).
- **Auto-X** — cells eliminated by a placed Mate are marked automatically;
  manual X marks can be painted and erased by dragging.
- **Full-state restore** — Daily and Endless each keep their own saved
  board. Switch modes or quit and come back: your marks, hearts, drafts,
  timer, and undo history are exactly where you left them.
- **Stats** — solves, clean solves, streaks, mastery by grade, time vs par,
  and a per-board history, all stored on-device.
- **Personal bests** — your fastest solve for each board size × grade,
  Daily and Endless together, with **Normal and Zen records kept
  separate** (a board Zen touched at any point counts as Zen).
  Assisted and Finish-it solves count, badged assisted/autofinished;
  a record is badged clean only for a clean, never-restarted solve.
  Matching your best to the second ties it — the earlier record stands.
  The full grids live in Stats → Records.
- **Keep screen awake** — the screen won't dim while Matedoku is in front,
  however long you think (Settings → Keep screen awake, on by default;
  turn it off to use your normal system screen timeout). Implemented with
  the window flag `FLAG_KEEP_SCREEN_ON`, so it needs no `WAKE_LOCK` — or
  any other — permission, and it never holds the screen while the app is
  in the background.
- Catppuccin **Frappé** theme, board-first layout, works on phones,
  tablets, and foldables in portrait or landscape.
- Tiny and dependency-free: plain Java, no AndroidX, no Gradle. The whole
  app is a handful of source files you can read in an afternoon.

## How to play

1. Tap a cell to toggle an X (eliminated) mark. **Double-tap** (or
   long-press) a cell to place/remove a Mate. Drag across cells to paint
   X marks, or start a drag on an X to erase them.
2. Place exactly one Mate per **row**, per **column**, and per **colour
   region**.
3. No two Mates may **touch** — including diagonally.
4. A wrong Mate costs a heart and leaves a red X. Hints (the bulb) never
   cost hearts: you get 3 hint ladders per attempt — nudge, then forced
   eliminations, then reveal (unlimited in Zen, where wrong Mates are
   also free). If every remaining Mate becomes forced, Finish it can
   place them for you (marked autofinished; can still be clean).
5. Solve the board before par if you can; the timer only runs while you're
   actually looking at the board.

The full rules — hearts, hints, timer modes, draft mode, auto-X, daily
seeding, streaks, and stats definitions — are specified in
[DESIGN.md](DESIGN.md), the canonical design document (sufficient to
build the game on a new platform, e.g. iOS, from that file alone).

## Difficulty grades and par

Boards are graded by the hardest technique needed to solve them:

| Grade | Technique ceiling |
|---|---|
| **Easy** | Forced singles only |
| **Medium** | Pointing/locking (region↔line interactions) |
| **Hard** | Subsets / Hall sets — no lookahead, zero hypotheticals |
| **Expert** | Arc consistency / one-step lookahead |
| **Master** | Deep multi-step contradiction only |

Par time (seconds) by board size and grade:

| Size | Easy | Medium | Hard | Expert | Master |
|---|---|---|---|---|---|
| 5×5 | 90 | 105 | 120 | 150 | 180 |
| 6×6 | 120 | 150 | 180 | 225 | 270 |
| 7×7 | 180 | 225 | 270 | 330 | 405 |
| 8×8 | 240 | 300 | 375 | 465 | 570 |
| 9×9 | 300 | 390 | 480 | 600 | 825 |

Timer behaviour is configurable: soft par (overtime just noted), hard limit
(reaching par restarts the board), or timeout costs a strike (the one
opt-in exception to hearts being lost only to wrong Mates).

## Install (APK)

Download `matedoku-release.apk` (and its `.sha256` checksum) from the
[GitHub Releases](../../releases) page, verify the checksum if you like
(`sha256sum -c matedoku-release.apk.sha256`), then open the APK on your
phone to install it.

This is a sideload install, so Android will ask you to allow installs from
your browser/file manager ("unknown sources"), and Play Protect may warn
that the app is from an unknown developer. That is expected for an APK
distributed outside the Play Store. Matedoku requests no permissions at
all — you can confirm that on the install screen and in
**Settings → Apps → Matedoku → Permissions**.

Requires Android 7.0 (API 24) or newer.

> **Debug vs release signatures:** APKs built locally with `./build.sh`
> (debug) and official release APKs are signed with different keys. Android
> will not install one over the other — switching between a debug build and
> a release build (in either direction) requires uninstalling first, which
> deletes your saved boards and stats. Pick one and stick with it.

## Build from source

Requirements:

- **JDK 21** (developed and verified with Eclipse Temurin 21). Set
  `JAVA_HOME`, or have `java`/`javac`/`keytool` on your `PATH`.
- **Android SDK** with **platform android-34** and **build-tools 35.0.1**.
  Point `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) at the SDK. To install the
  pieces with the SDK command-line tools:

  ```sh
  sdkmanager "platforms;android-34" "build-tools;35.0.1"
  ```

  Different versions can be selected with `ANDROID_PLATFORM` /
  `ANDROID_BUILD_TOOLS_VERSION`, but android-34 + 35.0.1 is the verified
  combination.

Then:

```sh
export ANDROID_HOME=/path/to/android-sdk
./build.sh            # debug build  -> build/matedoku-debug.apk
./build.sh release    # release build -> build/matedoku-release.apk
```

The debug build signs with `$MATEDOKU_DEBUG_KEYSTORE`, else the pinned
workspace keystore `../matedoku-signing/debug.keystore`, else
`~/.android/debug.keystore` (generated on first use with the standard
debug passwords; never committed to the repo). The pinned keystore keeps
the signing certificate stable across VM replacement — a regenerated
`~/.android` keystore changes the cert, Android then refuses in-place
updates, and uninstalling wipes progress. Keep the pinned keystore
backed up; losing it means one uninstall/reinstall for existing installs.

The release build reads its signing material **only from environment
variables** — `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`,
`RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` — and refuses to fall back to
debug signing if any is missing. See [docs/RELEASING.md](docs/RELEASING.md)
for creating a release keystore and cutting a GitHub release.

There is no Gradle and there are no dependencies: `build.sh` runs
`aapt2`, `javac`, `d8`, `zipalign`, and `apksigner` directly, then verifies
the APK signature and prints its badging and (empty) permission list.

## Tests

```sh
./test.sh
```

Runs the JVM test harness (`test/TestHarness.java`) against the pure-Java
game logic — generation uniqueness and region contiguity, grading
invariants, par table, daily determinism and grade-ramp golden vectors,
hearts, hint-ladder budget/escalation and deduction soundness, Finish-it
forced-endgame detection and autofinished stats, personal-bests record
rules and backfill, drag paint/erase, double-tap draft exit-only, undo,
timer, stats, daily lock/streak rules, draft ghost limits and reclick
rule, keep-screen-awake decision, and full-state save/restore
(including legacy-save migration).
No Android SDK needed, just JDK 21. The full run takes a few minutes
(generation/grading sweeps).

CI (`.github/workflows/ci.yml`) runs the tests and a debug build on every
push and pull request; pushing a `v*` tag builds a signed release APK with
a SHA-256 checksum and publishes a GitHub Release
(`.github/workflows/release.yml`).

## Privacy

- **Zero permissions.** No `INTERNET`, no storage, no notifications, no
  `WAKE_LOCK` (keep-screen-awake is a window flag, not a permission) — the
  manifest declares none, and the build prints the (empty) permission list
  so you can check.
- **Fully offline.** No network calls, no analytics, no crash reporting,
  no ads, no in-app purchases, no accounts.
- All state (boards, streaks, stats, settings) lives in the app's private
  storage on your device. Uninstalling deletes it.

## Project layout

```
AndroidManifest.xml          package com.matedoku.app, minSdk 24, targetSdk 34
build.sh / test.sh           manual build + JVM test harness (no Gradle)
src/com/matedoku/app/         app source (plain Java)
  MainActivity.java          UI: board, sheets, icons (the big one)
  Puzzle.java                generation, grading, par, daily seeding + grade ramp
  GameState.java             dual-slot save/restore, daily lock + streaks
  Stats.java                 per-board log + aggregates
  PersonalBests.java         records: size × grade × Normal/Zen grids
  GameTimer.java             par timer (engagement-aware)
  Eliminations.java          auto-X derivation, cell states
  HintPolicy.java            hint budget decision rules (3 ladders/attempt)
  HintLadder.java            three-step hint deductions (nudge/elim/reveal)
  AutoFinish.java            Finish it forced-endgame detection
  AttemptTracker.java        attempt counters, clean/autofinished rules
  UndoStack.java             undo snapshots
  DragStroke.java            drag paint/erase strokes, double-tap draft exit
  DraftLimit.java            concurrent draft ghost cap + reclick rule
  ScreenAwake.java           keep-screen-awake decision (default on)
  UiSpec.java                responsive layout math
res/                         launcher icons + Mate piece artwork
test/TestHarness.java        JVM tests for the pure-Java logic
tools/IconGen.java           regenerates the launcher icons
tools/DailyVectors.java      prints daily golden vectors + ramp sweep
DESIGN.md                    canonical design document (rules, algorithms, UI)
DAILY-SPEC.md                portable daily-seeding spec + golden vectors
docs/SPEC.md                 earlier shared specification (superseded by DESIGN.md)
docs/RELEASING.md            release keystore + GitHub release process
docs/CODE-REVIEW-2026-12-11.md  summarized code-review notes (v1.11, v1.12 note)
.github/workflows/           CI (tests + debug APK) and tag releases
```

(Package renamed to `com.matedoku.app` in v1.55; that is a new
Android app identity, so export progress from the old install and
import it into the new one.)

## Contributing

Issues and pull requests are welcome. A few ground rules, all in service of
keeping the app tiny, offline, and trustworthy:

- **No new permissions, no network, no ads/IAP, no dependencies.** Plain
  Java, no AndroidX/Gradle — if it can't build with `build.sh`, it doesn't
  ship.
- Gameplay, grading, par, and daily-seeding changes go through
  [DESIGN.md](DESIGN.md) first: the daily board must stay identical
  for a given date unless a change is deliberate and versioned.
- Run `./test.sh` before submitting; add harness coverage for new pure
  logic. UI changes need a note on how they were checked on a device.
- Background on the current architecture and known tech debt is in
  [docs/CODE-REVIEW-2026-12-11.md](docs/CODE-REVIEW-2026-12-11.md).

## License

MIT — see [LICENSE](LICENSE). Copyright (c) 2026 Patrick Pelletier.

## Disclaimer

Matedoku is an original, independent implementation. It is **not
affiliated with, endorsed by, or connected to** Meowdoku,
LinkedIn Queens, or their respective owners. All code and artwork in
this project are original; any resemblance is limited to the shared
rules of the placement-puzzle genre (one piece per row, column, and
region, with no two pieces touching). All trademarks belong to their
respective owners.
