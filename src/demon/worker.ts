// SPDX-License-Identifier: GPL-3.0-or-later

import { resolveDemonTeaVMAssets } from "./assets";
import type { DemonCommand, DemonErrorResponse, DemonResponse } from "./protocol";
import { isDemonResponse } from "./protocol";
import {
  DEMON_WORKER_PROTOCOL_VERSION,
  isDemonWorkerRequestMessage,
  type DemonWorkerErrorMessage,
  type DemonWorkerMessage,
  type DemonWorkerResponseMessage
} from "./workerProtocol";

interface TeaVMExports {
  main(args: string[]): unknown;
  request(commandJson: string): unknown;
}

interface TeaVMInstance {
  exports: Partial<TeaVMExports>;
}

interface TeaVMRuntimeModule {
  load(
    wasmUrl: string,
    options?: { stackDeobfuscator?: { enabled: boolean } }
  ): Promise<TeaVMInstance>;
}

interface DemonWorkerScope {
  addEventListener(type: "message", listener: (event: MessageEvent<unknown>) => void): void;
  postMessage(message: DemonWorkerMessage): void;
}

const workerScope = globalThis as unknown as DemonWorkerScope;
let requestQueue = Promise.resolve();
let terminal = false;
let sessionCreated = false;

const runtimePromise = loadRuntime();
void runtimePromise
  .then(() => {
    post({ type: "demon:ready", protocol: DEMON_WORKER_PROTOCOL_VERSION });
  })
  .catch((error: unknown) => {
    terminal = true;
    postWorkerError(error, "demon-worker-init");
  });

workerScope.addEventListener("message", (event) => {
  const message = event.data;
  if (!isDemonWorkerRequestMessage(message)) {
    terminal = true;
    postWorkerError(new Error("Demon Worker received an invalid request envelope."), "demon-worker-protocol");
    return;
  }
  if (message.protocol !== DEMON_WORKER_PROTOCOL_VERSION) {
    terminal = true;
    postWorkerError(
      new Error(
        `Demon Worker protocol ${message.protocol} is not supported; expected ${DEMON_WORKER_PROTOCOL_VERSION}.`
      ),
      "demon-worker-version"
    );
    return;
  }
  if (terminal) return;

  requestQueue = requestQueue.then(() => dispatch(message.command));
});

async function loadRuntime(): Promise<TeaVMExports> {
  const assets = resolveDemonTeaVMAssets();
  const imported = (await import(/* @vite-ignore */ assets.runtimeUrl)) as TeaVMRuntimeModule;
  if (typeof imported.load !== "function") {
    throw new Error("The Demon TeaVM runtime does not export load().");
  }

  const teaVM = await imported.load(assets.wasmUrl, {
    stackDeobfuscator: { enabled: false }
  });
  if (typeof teaVM.exports.main !== "function" || typeof teaVM.exports.request !== "function") {
    throw new Error("The Demon TeaVM module is missing its main() or request() export.");
  }
  teaVM.exports.main([]);
  return teaVM.exports as TeaVMExports;
}

async function dispatch(command: DemonCommand): Promise<void> {
  if (terminal) return;
  try {
    if (command.type === "newGame") {
      if (sessionCreated) {
        throw new Error("A Demon Worker cannot host more than one game.");
      }
      sessionCreated = true;
    }
    const runtime = await runtimePromise;
    const rawResponse = runtime.request(JSON.stringify(command));
    if (typeof rawResponse !== "string") {
      throw new Error("The Demon TeaVM module returned a non-string response.");
    }

    const parsed = parseResponse(rawResponse);
    if (parsed.type !== "error" && parsed.requestId !== command.requestId) {
      throw new Error(
        `The Demon TeaVM module returned request ${parsed.requestId}; expected ${command.requestId}.`
      );
    }

    const message: DemonWorkerResponseMessage = {
      type: "demon:response",
      protocol: DEMON_WORKER_PROTOCOL_VERSION,
      response: parsed
    };
    post(message);
    if (parsed.type === "error" && parsed.fatal) terminal = true;
  } catch (error) {
    terminal = true;
    const response: DemonErrorResponse = {
      type: "error",
      requestId: command.requestId,
      code: "demon-worker-command",
      message: errorMessage(error),
      fatal: true
    };
    post({
      type: "demon:response",
      protocol: DEMON_WORKER_PROTOCOL_VERSION,
      response
    });
  }
}

function parseResponse(rawResponse: string): DemonResponse {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawResponse);
  } catch {
    throw new Error("The Demon TeaVM module returned malformed JSON.");
  }
  if (!isDemonResponse(parsed)) {
    throw new Error("The Demon TeaVM module returned an invalid response.");
  }
  return parsed;
}

function postWorkerError(error: unknown, code: string): void {
  const message: DemonWorkerErrorMessage = {
    type: "demon:error",
    protocol: DEMON_WORKER_PROTOCOL_VERSION,
    code,
    message: errorMessage(error)
  };
  post(message);
}

function post(message: DemonWorkerMessage): void {
  workerScope.postMessage(message);
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
