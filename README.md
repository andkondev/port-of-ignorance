# Port of Ignorance

Port of Ignorance is a browser build of the **Demon of Ignorance** Stratego
computer player, modified for a 9x10 L'Attaque board and a stateful Web Worker
protocol. The player-visible name is different; the original project name is
retained here for accurate attribution and source history.

This repository is the complete corresponding source for the GPL browser
engine. It deliberately excludes the separate game user interface,
multiplayer server, and unrelated computer players because none of them is
needed to build this Worker.

## Build

Requirements:

- Java 17 or newer
- Node.js 20 or newer

From a clean checkout:

```powershell
cd vendor\gpl\demon-worker-web
npm ci
npm run build
```

The locked build compiles the Java engine with TeaVM, stages the generated
runtime and Wasm, and bundles the dedicated Worker. Output is written to
`vendor/gpl/demon-worker-web/dist/`.

## Source layout

- `vendor/gpl/demon-lattaque/` contains the complete modified Java engine,
  AI resources, Gradle wrapper, locks, verification metadata, provenance, and
  port notes.
- `vendor/gpl/demon-worker-web/` is the minimal standalone TypeScript/Vite
  build harness.
- `src/demon/` contains the exact Worker, asset loader, and shared protocol
  modules used by that harness.
- `releases/` records immutable build manifests for published versions.

The unusual AI setup data is intentional: `bombed.stg` and `notbombed.stg`
contain most of the source-data bytes, while the other `.stg` files are small
80-byte setup templates.

## Provenance

The baseline is Demon of Ignorance `v0.13.4`, upstream commit
`fd95e0c79c497521417918cc2dc77e661acfc37d` from
<https://github.com/braathwaate/stratego>. `SOURCE_IDENTITY.json` and
`vendor/gpl/demon-lattaque/GPL_PORT_NOTES.md` describe the modified version,
the L'Attaque adaptation, and the exact source boundary.

## License and notices

The combined browser engine is licensed under GNU GPL version 3 or later; see
`LICENSE`. Two small protocol modules also offer an MIT option as stated in
their file headers. TeaVM and the Gradle wrapper are covered by Apache License
2.0; see `APACHE-2.0.txt`, `TEAVM-NOTICE.txt`, and
`THIRD_PARTY_NOTICES.txt`.

GitHub's source archive for a release tag contains the complete buildable
source, so no separately maintained source ZIP is required.
