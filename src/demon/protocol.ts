// SPDX-License-Identifier: GPL-3.0-or-later OR MIT

export type DemonPlayerId = "north" | "south";

export type DemonPieceKind =
  | "commanderInChief"
  | "general"
  | "colonel"
  | "commandant"
  | "captain"
  | "lieutenant"
  | "sergeant"
  | "sapper"
  | "scout"
  | "spy"
  | "mine"
  | "flag";

export type DemonAttackOutcome =
  | "attackerWins"
  | "defenderWins"
  | "bothRemoved"
  | "scoutsRevealed"
  | "flagCaptured"
  | "mineDefused"
  | "mineTriggered"
  | "mineExploded";

export const DEMON_PROTOCOL_VERSION = 1 as const;

export interface DemonCoordinate {
  x: number;
  y: number;
}

export interface DemonLegalMove {
  from: DemonCoordinate;
  to: DemonCoordinate;
}

export interface DemonSetupPiece extends DemonCoordinate {
  id: string;
  kind: DemonPieceKind;
}

export interface DemonOpponentPiece extends DemonCoordinate {
  id: string;
}

export type DemonObservedOutcome = "move" | DemonAttackOutcome;

export interface DemonNewGameCommand {
  type: "newGame";
  requestId: string;
  botSide: DemonPlayerId;
  thinkMs: number;
  seed?: number;
  setupMirror?: boolean;
}

export interface DemonStartCommand {
  type: "start";
  requestId: string;
  currentPlayer: DemonPlayerId;
  opponent: DemonOpponentPiece[];
}

export interface DemonObserveCommand {
  type: "observe";
  requestId: string;
  player: DemonPlayerId;
  attackerId: string;
  defenderId: string | null;
  from: DemonCoordinate;
  to: DemonCoordinate;
  outcome: DemonObservedOutcome;
  attackerKind: DemonPieceKind | null;
  defenderKind: DemonPieceKind | null;
}

export interface DemonChooseCommand {
  type: "choose";
  requestId: string;
  thinkMs: number;
  legalMoves: DemonLegalMove[];
}

export interface DemonAnalyzeCommand {
  type: "analyze";
  requestId: string;
  maxDepth: number;
}

export interface DemonQuitCommand {
  type: "quit";
  requestId: string;
}

export type DemonCommand =
  | DemonNewGameCommand
  | DemonStartCommand
  | DemonObserveCommand
  | DemonChooseCommand
  | DemonAnalyzeCommand
  | DemonQuitCommand;

export interface DemonSetupResponse {
  type: "setup";
  requestId: string;
  protocol: number;
  seed?: number;
  setupMirror?: boolean;
  board: {
    width: number;
    height: number;
    blocked: DemonCoordinate[];
  };
  pieces: DemonSetupPiece[];
}

export interface DemonAnalysisResponse {
  type: "analysis";
  requestId: string;
  maxDepth: number;
  stateHashBefore: string;
  stateHashAfter: string;
  beliefHashBefore: string;
  beliefHashAfter: string;
  legalRoots: DemonLegalMove[];
  staticEvaluation: number;
  searchEvaluation: number;
  completedDepth: number;
  selectedMove: DemonLegalMove | null;
  principalVariation: Array<DemonLegalMove | null>;
  searchedNodes: string;
  elapsedMs: number;
}

export interface DemonReadyResponse {
  type: "ready";
  requestId: string;
}

export interface DemonObservedResponse {
  type: "observed";
  requestId: string;
}

export interface DemonMoveResponse {
  type: "move";
  requestId: string;
  from: DemonCoordinate;
  to: DemonCoordinate;
  elapsedMs: number;
  depth?: number;
  nodes?: number;
}

export interface DemonByeResponse {
  type: "bye";
  requestId: string;
}

export interface DemonErrorResponse {
  type: "error";
  requestId?: string;
  code?: string;
  message: string;
  fatal?: boolean;
}

export type DemonResponse =
  | DemonSetupResponse
  | DemonReadyResponse
  | DemonObservedResponse
  | DemonMoveResponse
  | DemonAnalysisResponse
  | DemonByeResponse
  | DemonErrorResponse;

export function isDemonResponse(value: unknown): value is DemonResponse {
  if (!isRecord(value) || typeof value.type !== "string") return false;
  if (value.type === "error") return typeof value.message === "string";
  if (typeof value.requestId !== "string") return false;

  if (value.type === "ready" || value.type === "observed" || value.type === "bye") return true;
  if (value.type === "move") {
    return isCoordinate(value.from) && isCoordinate(value.to) && typeof value.elapsedMs === "number";
  }
  if (value.type === "analysis") {
    return (
      Number.isInteger(value.maxDepth) &&
      typeof value.stateHashBefore === "string" &&
      typeof value.stateHashAfter === "string" &&
      typeof value.beliefHashBefore === "string" &&
      typeof value.beliefHashAfter === "string" &&
      Array.isArray(value.legalRoots) &&
      value.legalRoots.every(isLegalMove) &&
      typeof value.staticEvaluation === "number" &&
      typeof value.searchEvaluation === "number" &&
      Number.isInteger(value.completedDepth) &&
      (value.selectedMove === null || isLegalMove(value.selectedMove)) &&
      Array.isArray(value.principalVariation) &&
      value.principalVariation.every((move) => move === null || isLegalMove(move)) &&
      typeof value.searchedNodes === "string" &&
      typeof value.elapsedMs === "number"
    );
  }
  if (value.type === "setup") {
    return (
      typeof value.protocol === "number" &&
      isRecord(value.board) &&
      typeof value.board.width === "number" &&
      typeof value.board.height === "number" &&
      Array.isArray(value.board.blocked) &&
      value.board.blocked.every(isCoordinate) &&
      Array.isArray(value.pieces) &&
      value.pieces.every(isSetupPiece)
    );
  }

  return false;
}

function isSetupPiece(value: unknown): value is DemonSetupPiece {
  return (
    isRecord(value) &&
    Number.isInteger(value.x) &&
    Number.isInteger(value.y) &&
    typeof value.id === "string" &&
    typeof value.kind === "string"
  );
}

function isCoordinate(value: unknown): value is DemonCoordinate {
  return isRecord(value) && Number.isInteger(value.x) && Number.isInteger(value.y);
}

function isLegalMove(value: unknown): value is DemonLegalMove {
  return isRecord(value) && isCoordinate(value.from) && isCoordinate(value.to);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
