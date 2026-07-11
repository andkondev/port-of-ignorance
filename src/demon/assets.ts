// SPDX-License-Identifier: GPL-3.0-or-later

export interface DemonTeaVMAssetManifest {
  runtimeUrl: string;
  wasmUrl: string;
}

const generatedAssetUrls = import.meta.glob("../generated/demon-lattaque*", {
  eager: true,
  import: "default",
  query: "?url"
}) as Record<string, string>;

const RUNTIME_PATH = "../generated/demon-lattaque-runtime.js";
const WASM_PATH = "../generated/demon-lattaque.wasm";

/**
 * The release build stages the TeaVM outputs under src/generated. Keeping that
 * boundary behind a manifest lets normal TypeScript builds succeed before the
 * generated GPL artifacts are present, while Vite fingerprints them once they
 * are staged.
 */
export function resolveDemonTeaVMAssets(): DemonTeaVMAssetManifest {
  const runtimeUrl = generatedAssetUrls[RUNTIME_PATH];
  const wasmUrl = generatedAssetUrls[WASM_PATH];
  if (!runtimeUrl || !wasmUrl) {
    throw new Error(
      "Demon engine assets are not included in this build. Rebuild with the TeaVM GPL package staged."
    );
  }
  return { runtimeUrl, wasmUrl };
}
