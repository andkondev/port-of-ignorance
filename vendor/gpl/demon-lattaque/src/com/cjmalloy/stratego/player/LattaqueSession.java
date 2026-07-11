/*
    This file is part of Stratego.

    Stratego is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Stratego is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with Stratego.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.cjmalloy.stratego.player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.cjmalloy.stratego.Board;
import com.cjmalloy.stratego.DemonRandom;
import com.cjmalloy.stratego.Grid;
import com.cjmalloy.stratego.Lattaque;
import com.cjmalloy.stratego.Move;
import com.cjmalloy.stratego.Piece;
import com.cjmalloy.stratego.Rank;

/**
 * Transport-neutral stateful handler for one Demon game.  Native JSONL and
 * the TeaVM Worker both pass the same serialized requests through this class.
 */
final class LattaqueSession
{
    private final Map<String, Piece> piecesById = new HashMap<String, Piece>();
    private final Map<Piece, String> idsByPiece = new IdentityHashMap<Piece, String>();
    private final Set<Piece> publiclyRevealed = java.util.Collections.newSetFromMap(
        new IdentityHashMap<Piece, Boolean>());
    private LattaqueEngine engine;
    private String botSide;
    private int thinkMillis = 1000;
    private int gameSeed;
    private boolean created;
    private boolean started;
    private boolean quitRequested;
    private Map<String, Object> pendingResponse;

    String handleLine(String line)
    {
        pendingResponse = null;
        String requestId = null;
        try {
            Map<String, Object> request = object(MiniJson.parse(line), "request");
            requestId = optionalString(request, "requestId");
            handle(request, requestId);
        } catch (ProtocolException e) {
            send(error(requestId, e.code, e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace(System.err);
            send(error(requestId, "internal", e.getMessage() == null
                ? e.getClass().getSimpleName() : e.getMessage()));
        }
        if (pendingResponse == null)
            send(error(requestId, "internal", "Protocol handler produced no response"));
        return MiniJson.stringify(pendingResponse);
    }

    boolean isQuitRequested()
    {
        return quitRequested;
    }

    private void handle(Map<String, Object> request, String requestId) throws Exception
    {
        String type = string(request, "type");
        if ("newGame".equals(type)) {
            newGame(request, requestId);
        } else if ("start".equals(type)) {
            start(request, requestId);
        } else if ("observe".equals(type)) {
            observe(request, requestId);
        } else if ("choose".equals(type)) {
            choose(request, requestId);
        } else if ("analyze".equals(type)) {
            analyze(request, requestId);
        } else if ("setThinkMs".equals(type)) {
            requireCreated();
            thinkMillis = thinkMillis(request, "thinkMs", thinkMillis);
            Map<String, Object> response = response("thinkTime", requestId);
            response.put("thinkMs", Integer.valueOf(thinkMillis));
            send(response);
        } else if ("quit".equals(type)) {
            send(response("bye", requestId));
            quitRequested = true;
        } else {
            throw problem("bad_type", "Unknown request type: " + type);
        }
    }

    private void newGame(Map<String, Object> request, String requestId) throws Exception
    {
        if (created)
            throw problem("state", "This process already owns a game; start a fresh process for another game");
        botSide = string(request, "botSide");
        if (!"north".equals(botSide) && !"south".equals(botSide))
            throw problem("bad_side", "botSide must be north or south");
        thinkMillis = thinkMillis(request, "thinkMs", thinkMillis);
        gameSeed = request.containsKey("seed")
            ? integer(request, "seed")
            : (int)(System.currentTimeMillis() ^ 0x4C415454L);
        Boolean setupMirror = optionalBoolean(request, "setupMirror");
        DemonRandom.resetStreams(gameSeed);

        engine = new LattaqueEngine();
        if (setupMirror == null) engine.setup();
        else engine.setupWithMirrorForTest(setupMirror.booleanValue());
        piecesById.clear();
        idsByPiece.clear();
        publiclyRevealed.clear();

        List<Object> setup = new ArrayList<Object>();
        Map<String, Integer> ordinal = new HashMap<String, Integer>();
        for (int y = 0; y < Lattaque.SETUP_ROWS; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++) {
            Piece piece = engine.board().getPiece(x, y);
            String kind = Lattaque.kind(piece.getActualRank());
            int next = ordinal.containsKey(kind) ? ordinal.get(kind).intValue() + 1 : 1;
            ordinal.put(kind, Integer.valueOf(next));
            String id = "demon-" + piece.getID();
            piecesById.put(id, piece);
            idsByPiece.put(piece, id);

            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", id);
            item.put("kind", kind);
            item.put("ordinal", Integer.valueOf(next));
            item.put("x", Integer.valueOf(x));
            item.put("y", Integer.valueOf(externalY(y)));
            setup.add(item);
        }

        List<Object> blocked = new ArrayList<Object>();
        for (int y = 0; y < Lattaque.HEIGHT; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++)
            if (Lattaque.isBlocked(x, y))
                blocked.add(coordinate(x, externalY(y)));

        Map<String, Object> board = new LinkedHashMap<String, Object>();
        board.put("width", Integer.valueOf(Lattaque.WIDTH));
        board.put("height", Integer.valueOf(Lattaque.HEIGHT));
        board.put("blocked", blocked);

        Map<String, Object> response = response("setup", requestId);
        response.put("protocol", Integer.valueOf(1));
        response.put("botSide", botSide);
        response.put("thinkMs", Integer.valueOf(thinkMillis));
        response.put("seed", Integer.valueOf(gameSeed));
        if (setupMirror != null) response.put("setupMirror", setupMirror);
        response.put("board", board);
        response.put("pieces", setup);
        created = true;
        send(response);
    }

    private void start(Map<String, Object> request, String requestId)
    {
        requireCreated();
        if (started) throw problem("state", "Game has already started");
        List<Object> opponent = array(request.get("opponent"), "opponent");
        if (opponent.size() != Lattaque.PIECES_PER_PLAYER)
            throw problem("bad_setup", "Expected 36 public opponent tokens, got " + opponent.size());

        Set<Piece> mapped = new HashSet<Piece>();
        for (Object raw : opponent) {
            Map<String, Object> item = object(raw, "opponent token");
            for (String key : item.keySet())
                if (!"id".equals(key) && !"x".equals(key) && !"y".equals(key))
                    throw problem("hidden_information",
                        "Opponent setup may contain only id/x/y, not " + key);
            String id = string(item, "id");
            if (piecesById.containsKey(id))
                throw problem("duplicate_id", "Duplicate piece id " + id);
            int x = integer(item, "x");
            int y = internalY(integer(item, "y"));
            checkCoordinate(x, y);
            Piece piece = engine.board().getPiece(x, y);
            if (piece == null || piece.getColor() != Board.BLUE)
                throw problem("bad_setup", "No opponent token at " + x + "," + externalY(y));
            if (!mapped.add(piece))
                throw problem("bad_setup", "Two opponent ids map to one square");
            piecesById.put(id, piece);
            idsByPiece.put(piece, id);
        }

        String currentPlayer = string(request, "currentPlayer");
        engine.setCurrentTurn(colorForSide(currentPlayer));
        started = true;
        Map<String, Object> response = response("ready", requestId);
        response.put("currentPlayer", sideForColor(engine.currentTurn()));
        send(response);
    }

    private void observe(Map<String, Object> request, String requestId)
    {
        requireStarted();
        String player = string(request, "player");
        int color = colorForSide(player);
        if (color != engine.currentTurn())
            throw problem("turn", "Observed player " + player + " but expected " + sideForColor(engine.currentTurn()));

        String attackerId = string(request, "attackerId");
        String defenderId = nullableString(request, "defenderId");
        Map<String, Object> fromObject = object(request.get("from"), "from");
        Map<String, Object> toObject = object(request.get("to"), "to");
        int fromX = integer(fromObject, "x");
        int fromY = internalY(integer(fromObject, "y"));
        int toX = integer(toObject, "x");
        int toY = internalY(integer(toObject, "y"));
        checkCoordinate(fromX, fromY);
        checkCoordinate(toX, toY);

        Piece attacker = piece(attackerId);
        if (attacker != engine.board().getPiece(fromX, fromY))
            throw problem("state_mismatch", "attackerId is not on the reported from square");
        Piece defender = engine.board().getPiece(toX, toY);
        if (defender == null && defenderId != null)
            throw problem("state_mismatch", "defenderId supplied for an empty target");
        if (defender != null) {
            if (defenderId == null)
                throw problem("public_result", "Combat observation requires defenderId");
            if (piece(defenderId) != defender)
                throw problem("state_mismatch", "defenderId is not on the reported target square");
        }

        String attackerKind = nullableString(request, "attackerKind");
        String defenderKind = nullableString(request, "defenderKind");
        String outcome = string(request, "outcome");
        boolean far = Math.abs(fromX - toX) + Math.abs(fromY - toY) > 1;

        if (defender != null && (attackerKind == null || defenderKind == null))
            throw problem("public_result", "Combat must include both publicly revealed kinds");
        if (defender == null && far && !"scout".equals(attackerKind))
            throw problem("public_result", "A long quiet move must publicly reveal attackerKind scout");
        if (defender == null && defenderKind != null)
            throw problem("public_result", "defenderKind supplied without a defender");
        if (publiclyRevealed.contains(attacker) && attackerKind == null)
            throw problem("public_result", "A previously revealed attacker must include attackerKind");

        reveal(attacker, attackerKind, "attackerKind");
        if (defender != null) reveal(defender, defenderKind, "defenderKind");
        String expected = expectedOutcome(attackerKind, defenderKind, defender != null);
        if (!expected.equals(outcome))
            throw problem("outcome_mismatch", "Reported " + outcome + " but L'Attaque rules require " + expected);

        if (defender != null) {
            publiclyRevealed.add(attacker);
            publiclyRevealed.add(defender);
        } else if (far) {
            publiclyRevealed.add(attacker);
        }

        Move move = new Move(attacker, Grid.getIndex(fromX, fromY), Grid.getIndex(toX, toY));
        if (!engine.observe(move))
            throw problem("illegal_move", "Demon rejected observed move " + fromX + "," + externalY(fromY)
                + " -> " + toX + "," + externalY(toY));

        Map<String, Object> response = response("observed", requestId);
        response.put("currentPlayer", sideForColor(engine.currentTurn()));
        send(response);
    }

    private void choose(Map<String, Object> request, String requestId) throws Exception
    {
        requireStarted();
        if (engine.currentTurn() != Board.RED)
            throw problem("turn", "Demon cannot choose while " + sideForColor(engine.currentTurn()) + " is to move");
        int moveThinkMillis = thinkMillis(request, "thinkMs", thinkMillis);
        Set<Integer> authoritative = null;
        if (request.containsKey("legalMoves")) {
            authoritative = new HashSet<Integer>();
            for (Object raw : array(request.get("legalMoves"), "legalMoves")) {
                Map<String, Object> item = object(raw, "legal move");
                Map<String, Object> from = object(item.get("from"), "legal move from");
                Map<String, Object> to = object(item.get("to"), "legal move to");
                int fx = integer(from, "x");
                int fy = internalY(integer(from, "y"));
                int tx = integer(to, "x");
                int ty = internalY(integer(to, "y"));
                checkCoordinate(fx, fy);
                checkCoordinate(tx, ty);
                authoritative.add(Integer.valueOf(Move.packMove(Grid.getIndex(fx, fy), Grid.getIndex(tx, ty))));
            }
        }

        long start = System.currentTimeMillis();
        Move move = engine.choose(moveThinkMillis);
        long elapsed = System.currentTimeMillis() - start;
        if (move == null) {
            if (authoritative != null && !authoritative.isEmpty())
                throw problem("search_no_move",
                    "Demon returned no move although the TypeScript referee supplied legalMoves");
            Map<String, Object> noMove = response("noMove", requestId);
            noMove.put("elapsedMs", Long.valueOf(elapsed));
            noMove.put("depth", Integer.valueOf(engine.completedDepth()));
            send(noMove);
            return;
        }
        if (authoritative != null && !authoritative.contains(Integer.valueOf(move.getMove())))
            throw problem("not_authoritative_legal", "Demon chose a move absent from the TypeScript legalMoves list");

        String attackerId = idsByPiece.get(move.getPiece());
        if (attackerId == null)
            throw problem("state_mismatch", "Chosen piece has no protocol id");
        Map<String, Object> response = response("move", requestId);
        response.put("attackerId", attackerId);
        response.put("from", coordinate(move.getFromX(), externalY(move.getFromY())));
        response.put("to", coordinate(move.getToX(), externalY(move.getToY())));
        response.put("elapsedMs", Long.valueOf(elapsed));
        response.put("depth", Integer.valueOf(engine.completedDepth()));
        response.put("thinkMs", Integer.valueOf(moveThinkMillis));
        send(response);
    }

    /**
     * Deterministic fixed-depth oracle used only by native/TeaVM parity tests.
     * Gameplay continues to use the wall-clock bounded choose command above.
     */
    private void analyze(Map<String, Object> request, String requestId) throws Exception
    {
        requireStarted();
        if (engine.currentTurn() != Board.RED)
            throw problem("turn", "Demon cannot analyze while "
                + sideForColor(engine.currentTurn()) + " is to move");
        int maxDepth = integer(request, "maxDepth");
        if (maxDepth < 1 || maxDepth > 8)
            throw problem("bad_depth", "maxDepth must be between 1 and 8");

        String stateHashBefore = engine.stateHash();
        int[] legalRoots = engine.legalRootMoves();
        long start = System.currentTimeMillis();
        Move selected = engine.choose(thinkMillis, maxDepth);
        long elapsed = System.currentTimeMillis() - start;

        Map<String, Object> response = response("analysis", requestId);
        response.put("maxDepth", Integer.valueOf(maxDepth));
        response.put("stateHashBefore", stateHashBefore);
        response.put("stateHashAfter", engine.stateHash());
        response.put("beliefHashBefore", engine.beliefHashBefore());
        response.put("beliefHashAfter", engine.beliefHashAfter());
        response.put("legalRoots", encodedMoves(legalRoots));
        response.put("staticEvaluation", Integer.valueOf(engine.rootStaticEvaluation()));
        response.put("searchEvaluation", Integer.valueOf(engine.completedScore()));
        response.put("completedDepth", Integer.valueOf(engine.completedDepth()));
        response.put("selectedMove", selected == null ? null : encodedMove(selected.getMove()));
        response.put("principalVariation", encodedMoves(engine.completedPrincipalVariation()));
        response.put("searchedNodes", Long.toString(engine.searchedNodes()));
        response.put("elapsedMs", Long.valueOf(elapsed));
        send(response);
    }

    private List<Object> encodedMoves(int[] moves)
    {
        List<Object> result = new ArrayList<Object>();
        for (int move : moves)
            result.add(move == 0 ? null : encodedMove(move));
        return result;
    }

    private Map<String, Object> encodedMove(int move)
    {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("from", coordinate(Move.unpackFromX(move), externalY(Move.unpackFromY(move))));
        result.put("to", coordinate(Move.unpackToX(move), externalY(Move.unpackToY(move))));
        return result;
    }

    private String expectedOutcome(String attackerKind, String defenderKind, boolean combat)
    {
        if (!combat) return "move";
        Rank attacker = Lattaque.rank(attackerKind);
        Rank defender = Lattaque.rank(defenderKind);
        if (attacker == Rank.NINE && defender == Rank.NINE) return "scoutsRevealed";
        if (defender == Rank.FLAG) return "flagCaptured";
        if (defender == Rank.BOMB)
            return attacker == Rank.EIGHT ? "mineDefused" : "mineTriggered";
        if (attacker == Rank.SPY && defender == Rank.ONE) return "attackerWins";
        if (attacker == defender) return "bothRemoved";
        return attacker.ordinal() < defender.ordinal() ? "attackerWins" : "defenderWins";
    }

    private void reveal(Piece piece, String kind, String field)
    {
        if (kind == null) return;
        Rank rank = Lattaque.rank(kind);
        Rank actual = piece.getActualRank();
        if (actual != Rank.UNKNOWN && actual != rank)
            throw problem("rank_mismatch", field + " contradicts the known piece rank");
        piece.revealRank(rank);
    }

    private Piece piece(String id)
    {
        Piece piece = piecesById.get(id);
        if (piece == null) throw problem("unknown_piece", "Unknown piece id " + id);
        return piece;
    }

    private int colorForSide(String side)
    {
        if (!"north".equals(side) && !"south".equals(side))
            throw problem("bad_side", "Side must be north or south");
        return botSide.equals(side) ? Board.RED : Board.BLUE;
    }

    private String sideForColor(int color) { return color == Board.RED ? botSide : otherSide(); }
    private String otherSide() { return "north".equals(botSide) ? "south" : "north"; }
    private int internalY(int externalY) { return "north".equals(botSide) ? externalY : 9 - externalY; }
    private int externalY(int internalY) { return "north".equals(botSide) ? internalY : 9 - internalY; }

    private void checkCoordinate(int x, int y)
    {
        if (x < 0 || x >= Lattaque.WIDTH || y < 0 || y >= Lattaque.HEIGHT
            || Lattaque.isBlocked(x, y))
            throw problem("bad_coordinate", "Invalid playable coordinate " + x + "," + externalY(y));
    }

    private int thinkMillis(Map<String, Object> request, String key, int fallback)
    {
        if (!request.containsKey(key)) return fallback;
        int value = integer(request, key);
        if (value < 10 || value > 30_000)
            throw problem("bad_think_time", key + " must be between 10 and 30000 milliseconds");
        return value;
    }

    private void requireCreated() { if (!created) throw problem("state", "newGame is required first"); }
    private void requireStarted() { requireCreated(); if (!started) throw problem("state", "start is required first"); }

    private void send(Map<String, Object> message)
    {
        if (pendingResponse != null)
            throw new IllegalStateException("Protocol handler attempted to send two responses");
        pendingResponse = message;
    }

    private static Map<String, Object> response(String type, String requestId)
    {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("type", type);
        if (requestId != null) response.put("requestId", requestId);
        return response;
    }

    private static Map<String, Object> error(String requestId, String code, String message)
    {
        Map<String, Object> response = response("error", requestId);
        response.put("code", code);
        response.put("message", message == null ? code : message);
        return response;
    }

    private static Map<String, Object> coordinate(int x, int y)
    {
        Map<String, Object> coordinate = new LinkedHashMap<String, Object>();
        coordinate.put("x", Integer.valueOf(x));
        coordinate.put("y", Integer.valueOf(y));
        return coordinate;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value, String label)
    {
        if (!(value instanceof Map)) throw problem("bad_json", label + " must be an object");
        return (Map<String, Object>)value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> array(Object value, String label)
    {
        if (!(value instanceof List)) throw problem("bad_json", label + " must be an array");
        return (List<Object>)value;
    }

    private static String string(Map<String, Object> object, String key)
    {
        Object value = object.get(key);
        if (!(value instanceof String) || ((String)value).length() == 0)
            throw problem("bad_json", key + " must be a non-empty string");
        return (String)value;
    }

    private static String optionalString(Map<String, Object> object, String key)
    {
        Object value = object.get(key);
        if (value == null) return null;
        if (!(value instanceof String)) throw problem("bad_json", key + " must be a string");
        return (String)value;
    }

    private static String nullableString(Map<String, Object> object, String key)
    {
        return optionalString(object, key);
    }

    private static Boolean optionalBoolean(Map<String, Object> object, String key)
    {
        Object value = object.get(key);
        if (value == null) return null;
        if (!(value instanceof Boolean)) throw problem("bad_json", key + " must be a boolean");
        return (Boolean)value;
    }

    private static int integer(Map<String, Object> object, String key)
    {
        Object value = object.get(key);
        if (!(value instanceof Number)) throw problem("bad_json", key + " must be an integer");
        double numeric = ((Number)value).doubleValue();
        int result = ((Number)value).intValue();
        if (numeric != result) throw problem("bad_json", key + " must be an integer");
        return result;
    }

    private static ProtocolException problem(String code, String message)
    {
        return new ProtocolException(code, message);
    }

    private static final class ProtocolException extends RuntimeException
    {
        final String code;
        ProtocolException(String code, String message) { super(message); this.code = code; }
    }
}
