# Demon browser Worker corresponding source

This directory is the minimal, standalone browser build harness for the Demon
Worker. It is distributed with the complete Java/TeaVM engine source and the
exact TypeScript files included in the production Worker bundle. It does not
need the Capture the Flag user interface, other bots, multiplayer server, or
`src/main.ts` from the game.

From an extracted `demon-lattaque-source.zip`, build the Worker with Node.js
20+ and Java 17+:

```powershell
cd vendor\gpl\demon-worker-web
npm ci
npm run build
```

The build invokes the pinned Gradle wrapper in the sibling `demon-lattaque`
directory, stages its TeaVM runtime and Wasm under `src/generated`, then uses
the pinned Vite and TypeScript versions from this package's lockfile. The
result is written to this directory's `dist/`. `npm run build:web-only` skips
Gradle when the sibling TeaVM outputs already exist.

`src/main.ts` here is only a minimal build host that causes Vite to construct
the same dedicated Worker module graph. The production Worker source is:

- `../../../src/demon/worker.ts` - GPL-3.0-or-later
- `../../../src/demon/assets.ts` - GPL-3.0-or-later
- `../../../src/demon/protocol.ts` - GPL-3.0-or-later OR MIT
- `../../../src/demon/workerProtocol.ts` - GPL-3.0-or-later OR MIT

The dual-license option lets the independently distributed main game use the
small shared protocol definitions under MIT, while the Worker combination may
use them under GPL-3.0-or-later. The MIT terms are in `LICENSE-MIT`; the GPL
terms are in the sibling `demon-lattaque/COPYING` file.
