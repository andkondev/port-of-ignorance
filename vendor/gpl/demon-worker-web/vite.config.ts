// SPDX-License-Identifier: GPL-3.0-or-later

import { defineConfig } from "vite";

export default defineConfig({
  base: "./",
  build: {
    emptyOutDir: true,
    outDir: "dist",
    target: "es2022"
  }
});
