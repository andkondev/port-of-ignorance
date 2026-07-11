// SPDX-License-Identifier: GPL-3.0-or-later

import { spawnSync } from "node:child_process";
import {
  copyFileSync,
  existsSync,
  mkdirSync,
  readdirSync,
  statSync
} from "node:fs";
import { fileURLToPath } from "node:url";
import path from "node:path";

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const PACKAGE_ROOT = path.resolve(SCRIPT_DIR, "..");
const REPOSITORY_ROOT = path.resolve(PACKAGE_ROOT, "../../..");
const ENGINE_ROOT = path.resolve(PACKAGE_ROOT, "../demon-lattaque");
const GENERATED_ROOT = path.join(REPOSITORY_ROOT, "src", "generated");
const SOURCE_DATE_EPOCH = "1783641600"; // 2026-07-10T00:00:00Z
const WEB_ONLY = process.argv.slice(2).includes("--web-only");

function fail(message) {
  throw new Error(`[demon-worker-source] ${message}`);
}

function run(command, args, cwd, env = process.env) {
  const result = spawnSync(command, args, {
    cwd,
    env,
    stdio: "inherit",
    windowsHide: true
  });
  if (result.error) fail(`Could not run ${command}: ${result.error.message}`);
  if (result.status !== 0) {
    fail(`Command failed (${result.status}): ${command} ${args.join(" ")}`);
  }
}

function quoteWindowsArgument(value) {
  return /[\s"&()<>^|]/.test(value) ? `"${value.replaceAll('"', '""')}"` : value;
}

function runGradle() {
  const wrapper = path.join(ENGINE_ROOT, process.platform === "win32" ? "gradlew.bat" : "gradlew");
  const args = [
    "--no-daemon",
    "--console=plain",
    "--dependency-verification=strict",
    "clean",
    "buildWasmGC",
    "-PdemonTeaVmDebug=false"
  ];
  const env = { ...process.env, SOURCE_DATE_EPOCH };
  if (process.platform === "win32") {
    const commandLine = ["call", quoteWindowsArgument(wrapper), ...args.map(quoteWindowsArgument)].join(" ");
    run(process.env.ComSpec || "cmd.exe", ["/d", "/s", "/c", commandLine], ENGINE_ROOT, env);
  } else {
    run("sh", [wrapper, ...args], ENGINE_ROOT, env);
  }
}

function stageEngine() {
  const outputRoot = path.join(ENGINE_ROOT, "build", "teavm", "wasm-gc");
  const files = [
    ["demon-lattaque.wasm-runtime.js", "demon-lattaque-runtime.js"],
    ["demon-lattaque.wasm", "demon-lattaque.wasm"]
  ];
  mkdirSync(GENERATED_ROOT, { recursive: true });
  for (const [sourceName, destinationName] of files) {
    const source = path.join(outputRoot, sourceName);
    if (!existsSync(source) || !statSync(source).isFile()) {
      fail(`Missing TeaVM output ${source}. Run the full build instead of --web-only.`);
    }
    copyFileSync(source, path.join(GENERATED_ROOT, destinationName));
  }
}

function findFiles(directory) {
  const files = [];
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    const absolute = path.join(directory, entry.name);
    if (entry.isDirectory()) files.push(...findFiles(absolute));
    else if (entry.isFile()) files.push(path.relative(directory, absolute).replaceAll("\\", "/"));
  }
  return files;
}

function verifyOutput() {
  const dist = path.join(PACKAGE_ROOT, "dist");
  if (!existsSync(dist)) fail("Vite did not create dist/.");
  const files = findFiles(dist);
  const required = [
    [/^worker-[A-Za-z0-9_-]+\.js$/, "Worker JavaScript"],
    [/^demon-lattaque-runtime-[A-Za-z0-9_-]+\.js$/, "TeaVM runtime"],
    [/^demon-lattaque-[A-Za-z0-9_-]+\.wasm$/, "Demon Wasm"]
  ];
  for (const [pattern, label] of required) {
    const matches = files.filter((file) => pattern.test(path.basename(file)));
    if (matches.length !== 1) fail(`Expected exactly one ${label}; found ${matches.length}.`);
  }
  process.stdout.write(`[demon-worker-source] Standalone Worker build OK: ${files.sort().join(", ")}\n`);
}

if (!WEB_ONLY) runGradle();
stageEngine();
run(process.execPath, [path.join(PACKAGE_ROOT, "node_modules", "typescript", "bin", "tsc")], PACKAGE_ROOT);
run(process.execPath, [path.join(PACKAGE_ROOT, "node_modules", "vite", "bin", "vite.js"), "build"], PACKAGE_ROOT);
verifyOutput();
