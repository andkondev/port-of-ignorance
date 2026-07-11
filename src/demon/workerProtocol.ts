// SPDX-License-Identifier: GPL-3.0-or-later OR MIT

import type { DemonCommand, DemonResponse } from "./protocol";
import { isDemonResponse } from "./protocol";

export const DEMON_WORKER_PROTOCOL_VERSION = 1 as const;

export interface DemonWorkerRequestMessage {
  type: "demon:request";
  protocol: number;
  command: DemonCommand;
}

export interface DemonWorkerReadyMessage {
  type: "demon:ready";
  protocol: number;
}

export interface DemonWorkerResponseMessage {
  type: "demon:response";
  protocol: number;
  response: DemonResponse;
}

export interface DemonWorkerErrorMessage {
  type: "demon:error";
  protocol: number;
  message: string;
  code?: string;
}

export type DemonWorkerMessage =
  | DemonWorkerReadyMessage
  | DemonWorkerResponseMessage
  | DemonWorkerErrorMessage;

export function isDemonWorkerRequestMessage(value: unknown): value is DemonWorkerRequestMessage {
  if (!isRecord(value) || value.type !== "demon:request" || typeof value.protocol !== "number") {
    return false;
  }
  if (!isRecord(value.command) || typeof value.command.requestId !== "string") return false;
  return (
    value.command.type === "newGame" ||
    value.command.type === "start" ||
    value.command.type === "observe" ||
    value.command.type === "choose" ||
    value.command.type === "analyze" ||
    value.command.type === "quit"
  );
}

export function isDemonWorkerMessage(value: unknown): value is DemonWorkerMessage {
  if (!isRecord(value) || typeof value.type !== "string" || typeof value.protocol !== "number") {
    return false;
  }
  if (value.type === "demon:ready") return true;
  if (value.type === "demon:error") {
    return typeof value.message === "string" && (value.code === undefined || typeof value.code === "string");
  }
  return value.type === "demon:response" && isDemonResponse(value.response);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
