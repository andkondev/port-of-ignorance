# Demon L'Attaque port notes

Baseline: Demon of Ignorance `v0.13.4`, commit
`fd95e0c79c497521417918cc2dc77e661acfc37d`.

**Modified version notice:** Capture the Flag contributors modified this
version for the 9x10 L'Attaque rules, a headless protocol, and browser/TeaVM
execution. The relevant modification date is **2026-07-10**. The inventory
below identifies the changed and added files, and `SOURCE_IDENTITY.json`
records the corresponding source identity.

This directory is the isolated GPL-side fork. The browser build compiles its
headless session entry point to WasmGC and runs it in one dedicated Web Worker
per game; the native JSONL JAR remains the behavioral oracle. This inventory
is deliberately conservative and is not a legal conclusion about combination
or distribution boundaries.

## Browser Worker corresponding-source boundary

The published corresponding-source ZIP also contains the exact TypeScript
modules bundled into the production Worker:

- `src/demon/worker.ts` and `src/demon/assets.ts` under GPL-3.0-or-later;
- `src/demon/protocol.ts` and `src/demon/workerProtocol.ts` under
  GPL-3.0-or-later OR MIT; and
- `vendor/gpl/demon-worker-web/**`, a minimal GPL standalone host, exact npm
  lockfile, and cross-platform build script.

The dual-license option permits the separate main web game to use the small
shared message definitions under MIT. The source package deliberately excludes
the game's UI, other bots, and multiplayer server; none is needed by the
standalone Worker build. See `vendor/gpl/demon-worker-web/README.md` in the ZIP
for the `npm ci` and `npm run build` rebuild path.

## GPL-side files changed or created

Modified upstream files:

- `.gitignore`
- `src/com/cjmalloy/stratego/Board.java`
- `src/com/cjmalloy/stratego/Engine.java`
- `src/com/cjmalloy/stratego/Grid.java`
- `src/com/cjmalloy/stratego/Piece.java`
- `src/com/cjmalloy/stratego/Rank.java`
- `src/com/cjmalloy/stratego/Settings.java`
- `src/com/cjmalloy/stratego/player/AI.java`
- `src/com/cjmalloy/stratego/player/CompControls.java`
- `src/com/cjmalloy/stratego/player/StrategoDriver.java`
- `src/com/cjmalloy/stratego/player/TestingBoard.java`

New GPL-side source and support files:

- `src/com/cjmalloy/stratego/DemonRandom.java`
- `src/com/cjmalloy/stratego/Lattaque.java`
- `src/com/cjmalloy/stratego/MonitorLock.java`
- `src/com/cjmalloy/stratego/player/LattaqueEngine.java`
- `src/com/cjmalloy/stratego/player/LattaqueProtocol.java`
- `src/com/cjmalloy/stratego/player/LattaqueSession.java`
- `src/com/cjmalloy/stratego/player/LattaqueSelfTest.java`
- `src/com/cjmalloy/stratego/player/MiniJson.java`
- `src/teavm/java/com/cjmalloy/stratego/player/LattaqueWorkerEntry.java`
- `build-lattaque.ps1`
- `build.gradle`
- `settings.gradle`
- `gradle.properties`
- `gradle.lockfile`
- `gradle/wrapper/gradle-wrapper.jar`
- `gradle/wrapper/gradle-wrapper.properties`
- `gradle/verification-metadata.xml`
- `gradlew`
- `gradlew.bat`
- `TEAVM_BUILD.md`
- `COPYING`
- `GPL_PORT_NOTES.md`

Generated, untracked artifacts:

- `dist/demon-lattaque.jar`
- `build/libs/demon-lattaque-oracle.jar`
- `build/teavm/wasm-gc/demon-lattaque.wasm`
- `build/teavm/wasm-gc/demon-lattaque.wasm-runtime.js`

## Build and test

With a Java 17+ `JAVA_HOME`, build the reproducible native oracle and release
WasmGC output from this directory:

```powershell
.\gradlew.bat clean nativeOracleJar buildWasmGC
java -ea -cp build\libs\demon-lattaque-oracle.jar `
  com.cjmalloy.stratego.player.LattaqueSelfTest
```

`build-lattaque.ps1` remains available when Java 8 bytecode is specifically
needed for the native oracle. TeaVM is pinned to 0.15.0, the Gradle wrapper to
8.14.3 with its distribution checksum, and dependency locks/checksums are
checked in.

The self-test covers all 120 movable-attacker/defender rank combinations in
both the live `Board` and search `TestingBoard`, including exact after-states,
scout return/reveal behavior, mover-relative reveal scoring, search undo/value/
hash restoration, and mirrored left/right flag-fallback edges. It also checks
84-square geometry, the 36-piece inventory, long and short scout movement, and
the Two-Squares/More-Squares profile. Search regressions exercise a sole legal
NEG-filtered capture, an exact `-22222` floor move, prompt failure propagation,
failed-session poisoning, and clean recovery through a new engine session.
They also cover the external-referee immobility edge: when Demon's belief says
the opponent has no movable piece but the referee still requires one final
legal root move, terminal scoring is retained below the root while root move
generation avoids treating the `-1` terminal sentinel as a packed move. The
regression verifies both live-board and belief-state integrity after search.
Both deterministic orientations of the whole fortress template are checked for
rank counts and legal placement; production setup chooses one seeded
orientation for each new game. The portable RNG implements the JDK 48-bit
algorithm and has direct compatibility tests so native and TeaVM consume the
same random stream without changing search policy.

Run the process adapter with:

```powershell
java -jar build\libs\demon-lattaque-oracle.jar --jsonl
```

## JSONL protocol summary

One JVM owns one game. Every request and response is one JSON object per line.
The normal lifecycle is:

1. `newGame`: supply `requestId`, `botSide`, and `thinkMs`; receive the bot's
   stable piece ids, kinds and setup coordinates. Deterministic verification
   may also supply a numeric `seed` and explicit `setupMirror`.
2. `start`: supply `currentPlayer` and exactly 36 opponent `{id,x,y}` tokens.
   Opponent kinds or ranks are rejected as hidden information.
3. `choose`: optionally override `thinkMs` and supply the TypeScript referee's
   `legalMoves`. Demon returns a move without applying it. A move absent from
   `legalMoves` returns an error and is never silently replaced.
4. `observe`: report every resolved move with `attackerId`, nullable
   `defenderId`, coordinates, outcome, and kinds only when publicly revealed.
   Demon validates the public outcome and then advances its persistent model.
5. `setThinkMs` changes the default; `quit` returns `bye` and exits cleanly.

The verification-only `analyze` request disables the wall clock at a bounded
depth and reports canonical state/belief hashes, sorted legal roots, static and
accepted search evaluations, completed depth, selected move, searched nodes,
and a structured principal variation. Gameplay still uses the original timed
`choose` path.

The engine is always RED/top internally. The adapter flips external y
coordinates when the bot plays south, keeping all original evaluation and
search orientation assumptions intact.

The Worker export intentionally has no reset operation. Reset, retry, and a
second game terminate the Worker and create a fresh Wasm realm so upstream
static piece identities and belief state cannot leak between games.
