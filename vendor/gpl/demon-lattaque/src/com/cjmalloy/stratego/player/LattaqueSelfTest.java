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

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import com.cjmalloy.stratego.Board;
import com.cjmalloy.stratego.DemonRandom;
import com.cjmalloy.stratego.Grid;
import com.cjmalloy.stratego.Lattaque;
import com.cjmalloy.stratego.Move;
import com.cjmalloy.stratego.Piece;
import com.cjmalloy.stratego.Rank;
import com.cjmalloy.stratego.Settings;
import com.cjmalloy.stratego.Spot;

/** Focused executable regression checks for the L'Attaque port. */
public final class LattaqueSelfTest
{
    private LattaqueSelfTest() {}

    public static void main(String[] args) throws Exception
    {
        Settings.lattaque = true;
        Settings.topColor = Board.RED;
        Settings.bottomColor = Board.BLUE;
        Settings.twoSquares = true;

        randomCompatibility();
        geometry();
        LattaqueEngine engine = new LattaqueEngine();
        Board board = engine.board();
        inventory(board);
        scoutRevealValueSymmetry(board);
        fullSetup(board);
        exhaustiveCombat(board);
        scoutMovement(board);
        twoSquares(board);
        moreSquares(board);
        flagFallbackEdges(board);
        forcedLegalEndgames(engine, board);
        immobileOpponentStillRequiresRootMove(engine, board);
        searchFailureLifecycle(engine, board);
        setupMirroring(engine);
        System.out.println("LattaqueSelfTest: OK");
    }

    private static void randomCompatibility()
    {
        long[] seeds = {0L, 1L, -1L, 0x4C41545441515545L};
        int[] bounds = {1, 2, 3, 7, 16, 31, 1000, Integer.MAX_VALUE};
        for (long seed : seeds) {
            Random expected = new Random(seed);
            DemonRandom actual = new DemonRandom(seed);
            for (int i = 0; i < 32; i++)
                check(actual.nextLong() == expected.nextLong(),
                    "portable RNG nextLong mismatch for seed " + seed + " at " + i);
            expected = new Random(seed);
            actual = new DemonRandom(seed);
            for (int bound : bounds)
            for (int i = 0; i < 32; i++)
                check(actual.nextInt(bound) == expected.nextInt(bound),
                    "portable RNG nextInt mismatch for seed " + seed + " bound " + bound);
        }
    }

    private static void geometry()
    {
        int playable = 0;
        for (int y = 0; y < Lattaque.HEIGHT; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++)
            if (Grid.isValid(Grid.getIndex(x, y))) playable++;
        check(playable == 84, "expected 84 playable squares, got " + playable);
        for (int y = 0; y < Lattaque.HEIGHT; y++)
            check(!Grid.isValid(Grid.getIndex(9, y)), "sentinel column J is playable");
        for (int y = 4; y <= 5; y++)
        for (int x : new int[] {2, 4, 6})
            check(!Grid.isValid(Grid.getIndex(x, y)), "blocked square is playable");
        for (int y = 4; y <= 5; y++)
        for (int x : new int[] {0, 1, 3, 5, 7, 8})
            check(Grid.isValid(Grid.getIndex(x, y)), "passage square is blocked");
    }

    private static void inventory(Board board)
    {
        check(board.getTraySize() == Lattaque.PIECES_PER_PLAYER * 2,
            "wrong total inventory " + board.getTraySize());
        Map<Rank, Integer> red = new EnumMap<Rank, Integer>(Rank.class);
        for (int i = 0; i < board.getTraySize(); i++) {
            Piece p = board.getTrayPiece(i);
            if (p.getColor() != Board.RED) continue;
            Rank rank = p.getActualRank();
            red.put(rank, Integer.valueOf(red.containsKey(rank) ? red.get(rank).intValue() + 1 : 1));
        }
        for (Rank rank : Rank.values()) {
            int expected = Lattaque.count(rank);
            if (expected == 0) continue;
            int actual = red.containsKey(rank) ? red.get(rank).intValue() : 0;
            check(actual == expected, "wrong " + rank + " count " + actual + " != " + expected);
        }
    }

    private static void fullSetup(Board board)
    {
        board.clear();
        for (int i = 0; i < Lattaque.SETUP.length; i++) {
            Piece piece = trayPiece(board, Board.RED, Lattaque.SETUP[i]);
            check(board.add(piece, new Spot(i % Lattaque.WIDTH, i / Lattaque.WIDTH)),
                "could not place top setup piece " + i);
        }
        for (int y = 6; y < 10; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++) {
            Piece piece = trayPiece(board, Board.BLUE, null);
            check(board.add(piece, new Spot(x, y)), "could not place bottom setup token");
            piece.setRank(Rank.UNKNOWN);
            piece.saveActualRank();
        }
        check(board.getTraySize() == 0, "full setup left pieces in tray");
    }

    private enum Result { ATTACKER, DEFENDER, BOTH, SCOUT_REVEAL }

    private static final class FlagProbeBoard extends Board
    {
        FlagProbeBoard(Board source) { super(source); }

        int detectBottomFlag()
        {
            flag[Board.BLUE] = 0;
            possibleFlag();
            return flag[Board.BLUE];
        }
    }

    private static final class PieceRankSnapshot
    {
        private final Piece[] pieces = new Piece[Lattaque.PIECES_PER_PLAYER * 2];
        private final Rank[] actual = new Rank[pieces.length];
        private final Rank[] current = new Rank[pieces.length];
        private final boolean[] known = new boolean[pieces.length];
        private int size;

        PieceRankSnapshot(Board board)
        {
            for (int y = 0; y < Lattaque.HEIGHT; y++)
            for (int x = 0; x < Lattaque.WIDTH; x++) {
                if (!Grid.isValid(Grid.getIndex(x, y))) continue;
                Piece piece = board.getPiece(x, y);
                if (piece == null) continue;
                pieces[size] = piece;
                actual[size] = piece.getActualRank();
                current[size] = piece.getRank();
                known[size] = piece.isKnown();
                size++;
            }
            check(size == pieces.length, "rank snapshot did not capture all 72 pieces");
        }

        void restore()
        {
            for (int i = 0; i < size; i++) {
                pieces[i].revealRank(actual[i]);
                pieces[i].setRank(current[i]);
                pieces[i].setKnown(known[i]);
            }
        }
    }

    private static final class ForcedFixture
    {
        final int move;
        final PieceRankSnapshot ranks;

        ForcedFixture(int move, PieceRankSnapshot ranks)
        {
            this.move = move;
            this.ranks = ranks;
        }
    }

    private static void scoutRevealValueSymmetry(Board board)
    {
        int redDelta = scoutRevealDelta(board, Board.RED);
        int blueDelta = scoutRevealDelta(board, Board.BLUE);
        // Magnitudes intentionally differ: hidden opponent information and
        // hidden AI information have different strategic values.  Both paths
        // nevertheless share TestingBoard's common attack-depth/sign epilogue.
        check(redDelta > 0,
            "red scout reveal was not credited to the red mover: " + redDelta);
        check(blueDelta < 0,
            "blue scout reveal was not debited from red's value: " + blueDelta);
        Board.bturn = Board.RED;
    }

    private static int scoutRevealDelta(Board board, int attackerColor)
    {
        symmetricKnownSetup(board);
        int redStart = Grid.getIndex(0, 3);
        int blueStart = Grid.getIndex(0, 6);
        int redSquare = Grid.getIndex(0, 4);
        int blueSquare = Grid.getIndex(0, 5);
        Piece redScout = board.getPiece(redStart);
        Piece blueScout = board.getPiece(blueStart);
        board.clearPiece(redStart);
        board.clearPiece(blueStart);
        board.setPiece(redScout, redSquare);
        board.setPiece(blueScout, blueSquare);

        Piece hiddenDefender = attackerColor == Board.RED ? blueScout : redScout;
        hiddenDefender.setKnown(false);
        Board.bturn = attackerColor;
        TestingBoard test = new TestingBoard(board);
        int from = attackerColor == Board.RED ? redSquare : blueSquare;
        int to = attackerColor == Board.RED ? blueSquare : redSquare;
        Piece testAttacker = test.getPiece(from);
        Piece testDefender = test.getPiece(to);
        int beforeValue = test.getValue();
        long beforeHash = test.getHash();

        test.move(Move.packMove(from, to), false);
        int delta = test.getValue() - beforeValue;
        check(test.getPiece(from) == testAttacker && test.getPiece(to) == testDefender,
            "search scout reveal did not retain both pieces for color " + attackerColor);
        check(testAttacker.isKnown() && testDefender.isKnown(),
            "search scout reveal did not reveal both pieces for color " + attackerColor);

        test.undo();
        check(test.getValue() == beforeValue,
            "search scout reveal undo value mismatch for color " + attackerColor);
        check(test.getHash() == beforeHash,
            "search scout reveal undo hash mismatch for color " + attackerColor);
        check(test.getPiece(from) == testAttacker && test.getPiece(to) == testDefender,
            "search scout reveal undo pieces mismatch for color " + attackerColor);
        check(testAttacker.isKnown() && !testDefender.isKnown(),
            "search scout reveal undo knowledge mismatch for color " + attackerColor);
        return delta;
    }

    private static void symmetricKnownSetup(Board board)
    {
        board.clear();
        for (int i = 0; i < Lattaque.SETUP.length; i++) {
            Rank wanted = Lattaque.SETUP[i];
            int x = i % Lattaque.WIDTH;
            int y = i / Lattaque.WIDTH;
            Piece red = trayPiece(board, Board.RED, wanted);
            check(board.add(red, new Spot(x, y)), "could not place symmetric red piece " + i);
            red.setRank(wanted);
            red.revealRank(wanted);
            red.makeKnown();

            Piece blue = trayPiece(board, Board.BLUE, wanted);
            check(board.add(blue, new Spot(x, Lattaque.HEIGHT - 1 - y)),
                "could not place symmetric blue piece " + i);
            blue.setRank(wanted);
            blue.revealRank(wanted);
            blue.makeKnown();
        }
        check(board.getTraySize() == 0, "symmetric setup left pieces in tray");
    }

    private static void exhaustiveCombat(Board board)
    {
        Rank[] attackers = { Rank.ONE, Rank.TWO, Rank.THREE, Rank.FOUR,
            Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT, Rank.NINE, Rank.SPY };
        Rank[] defenders = { Rank.ONE, Rank.TWO, Rank.THREE, Rank.FOUR,
            Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT, Rank.NINE, Rank.SPY,
            Rank.BOMB, Rank.FLAG };
        int from = Grid.getIndex(0, 3);
        int to = Grid.getIndex(0, 4);

        for (Rank attackerRank : attackers)
        for (Rank defenderRank : defenders) {
            fullSetup(board);
            Piece attacker = board.getPiece(0, 3);
            Piece defender = board.getPiece(0, 6);
            board.clearPiece(Grid.getIndex(0, 6));
            board.setPiece(defender, to);
            known(attacker, attackerRank);
            known(defender, defenderRank);
            Result expected = expected(attackerRank, defenderRank);

            TestingBoard test = new TestingBoard(board);
            Piece testAttacker = test.getPiece(from);
            Piece testDefender = test.getPiece(to);
            long before = test.getHash();
            test.move(Move.packMove(from, to), false);
            assertCombatState(test, from, to, testAttacker, testDefender,
                attackerRank, expected, "search " + attackerRank + "x" + defenderRank);
            test.undo();
            check(test.getHash() == before,
                "search undo hash mismatch for " + attackerRank + "x" + defenderRank);
            check(test.getPiece(from) == testAttacker && test.getPiece(to) == testDefender,
                "search undo pieces mismatch for " + attackerRank + "x" + defenderRank);

            check(board.attack(new Move(attacker, from, to)),
                "live attack rejected for " + attackerRank + "x" + defenderRank);
            assertCombatState(board, from, to, attacker, defender,
                attackerRank, expected, "live " + attackerRank + "x" + defenderRank);

            // Restore the two reusable inventory objects before fullSetup selects
            // the next canonical 36-piece army.
            known(attacker, Rank.NINE);
            defender.setRank(Rank.UNKNOWN);
            defender.saveActualRank();
        }
    }

    private static Result expected(Rank attacker, Rank defender)
    {
        if (attacker == Rank.NINE && defender == Rank.NINE) return Result.SCOUT_REVEAL;
        if (defender == Rank.FLAG) return Result.ATTACKER;
        if (defender == Rank.BOMB)
            return attacker == Rank.EIGHT ? Result.ATTACKER : Result.DEFENDER;
        if (attacker == Rank.SPY && defender == Rank.ONE) return Result.ATTACKER;
        if (attacker == defender) return Result.BOTH;
        return attacker.ordinal() < defender.ordinal() ? Result.ATTACKER : Result.DEFENDER;
    }

    private static void assertCombatState(Board board, int from, int to,
        Piece attacker, Piece defender, Rank attackerRank, Result expected, String label)
    {
        Piece atFrom = board.getPiece(from);
        Piece atTo = board.getPiece(to);
        if (expected == Result.SCOUT_REVEAL) {
            check(atFrom == attacker && atTo == defender, label + " did not retain both scouts");
        } else if (expected == Result.BOTH) {
            check(atFrom == null && atTo == null, label + " did not remove both pieces");
        } else if (expected == Result.DEFENDER) {
            check(atFrom == null && atTo == defender, label + " did not retain defender");
        } else if (attackerRank == Rank.NINE) {
            check(atFrom == attacker && atTo == null, label + " did not return winning scout");
        } else {
            check(atFrom == null && atTo == attacker, label + " did not advance winner");
        }
    }

    private static void scoutMovement(Board board)
    {
        fullSetup(board);
        Piece scout = board.getPiece(0, 3);
        check(!scout.isKnown(), "fresh scout unexpectedly known");
        check(board.move(new Move(scout, Grid.getIndex(0, 3), Grid.getIndex(0, 4))),
            "one-square scout move rejected");
        check(board.getPiece(0, 4) == scout && !scout.isKnown(),
            "one-square scout move revealed or misplaced scout");

        fullSetup(board);
        scout = board.getPiece(0, 3);
        check(board.move(new Move(scout, Grid.getIndex(0, 3), Grid.getIndex(0, 5))),
            "long scout move rejected");
        check(board.getPiece(0, 5) == scout && scout.isKnown() && scout.getRank() == Rank.NINE,
            "long scout move did not reveal or place scout");

        fullSetup(board);
        scout = board.getPiece(0, 3);
        int blocked = Move.packMove(Grid.getIndex(0, 3), Grid.getIndex(3, 3));
        check(!board.validMove(blocked), "scout jumped over occupied setup pieces");
    }

    private static void known(Piece piece, Rank rank)
    {
        piece.setRank(rank);
        piece.revealRank(rank);
        piece.makeKnown();
    }

    private static void moreSquares(Board board)
    {
        fullSetup(board);
        Piece red = board.getPiece(0, 3);
        Piece blue = board.getPiece(8, 6);

        // Open the two side squares while retaining a full material count.
        Piece redBlocker = board.getPiece(1, 3);
        board.clearPiece(Grid.getIndex(1, 3));
        board.setPiece(redBlocker, Grid.getIndex(3, 4));
        Piece blueBlocker = board.getPiece(7, 6);
        board.clearPiece(Grid.getIndex(7, 6));
        board.setPiece(blueBlocker, Grid.getIndex(5, 5));

        quiet(board, red, 0, 3, 0, 4);
        quiet(board, blue, 8, 6, 8, 5);
        quiet(board, red, 0, 4, 1, 4);
        quiet(board, blue, 8, 5, 7, 5);
        quiet(board, red, 1, 4, 1, 3);
        quiet(board, blue, 7, 5, 7, 6);
        quiet(board, red, 1, 3, 0, 3);
        quiet(board, blue, 7, 6, 8, 6);
        int repeated = Move.packMove(Grid.getIndex(0, 3), Grid.getIndex(0, 4));
        check(!board.validMove(repeated), "More-Squares repetition was accepted");
    }

    private static void twoSquares(Board board)
    {
        fullSetup(board);
        Piece red = board.getPiece(0, 3);
        Piece blue = board.getPiece(8, 6);
        Piece blueBlocker = board.getPiece(7, 6);
        board.clearPiece(Grid.getIndex(7, 6));
        board.setPiece(blueBlocker, Grid.getIndex(5, 5));

        quiet(board, red, 0, 3, 0, 4);
        quiet(board, blue, 8, 6, 8, 5);
        quiet(board, red, 0, 4, 0, 3);
        quiet(board, blue, 8, 5, 7, 5);
        quiet(board, red, 0, 3, 0, 4);
        quiet(board, blue, 7, 5, 7, 6);
        int repeated = Move.packMove(Grid.getIndex(0, 4), Grid.getIndex(0, 3));
        check(board.isTwoSquares(repeated), "Two-Squares sequence was not recognized");
        check(!board.validMove(repeated), "Two-Squares repetition was accepted");
    }

    private static void flagFallbackEdges(Board board)
    {
        flagFallbackEdge(board, 0, 1);
        flagFallbackEdge(board, Lattaque.WIDTH - 1, Lattaque.WIDTH - 2);
    }

    private static void flagFallbackEdge(Board board, int edgeX, int removedBombX)
    {
        fullSetup(board);
        FlagProbeBoard probe = new FlagProbeBoard(board);
        for (int y = Lattaque.HEIGHT - Lattaque.SETUP_ROWS; y < Lattaque.HEIGHT; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++) {
            Piece piece = probe.getPiece(x, y);
            piece.setRank(Rank.ONE);
            piece.makeKnown();
        }

        int targetIndex = Grid.getIndex(edgeX, Lattaque.HEIGHT - 1);
        Piece target = probe.getPiece(targetIndex);
        target.setRank(Rank.UNKNOWN);
        target.setKnown(false);

        int removedBombIndex = Grid.getIndex(removedBombX, Lattaque.HEIGHT - 2);
        Piece removedBomb = probe.getPiece(removedBombIndex);
        removedBomb.setRank(Rank.BOMB);
        removedBomb.makeKnown();
        probe.clearPiece(removedBombIndex);

        int selected = probe.detectBottomFlag();
        Piece selectedPiece = probe.getPiece(selected);
        check(selected == targetIndex,
            "flag fallback selected " + selected + " instead of edge " + targetIndex);
        check(Grid.isValid(selected), "flag fallback selected an unplayable square " + selected);
        check(selectedPiece != null && selectedPiece != Grid.water,
            "flag fallback selected water at edge x=" + edgeX);
        check(selectedPiece.getColor() == Board.BLUE,
            "flag fallback selected a non-opponent piece at edge x=" + edgeX);
    }

    private static void forcedLegalEndgames(LattaqueEngine engine, Board board) throws Exception
    {
        forcedLegalCapture(engine, board, Rank.ONE, "exact-floor equal capture");
        forcedLegalCapture(engine, board, Rank.EIGHT, "NEG-filtered losing capture");
    }

    private static void forcedLegalCapture(LattaqueEngine engine, Board board,
        Rank attackerRank, String label) throws Exception
    {
        ForcedFixture fixture = prepareForcedCapture(board, attackerRank);
        int expected = fixture.move;
        engine.setCurrentTurn(Board.RED);
        long start = System.currentTimeMillis();
        Move chosen = engine.choose(250);
        long elapsed = System.currentTimeMillis() - start;
        fixture.ranks.restore();
        check(elapsed < 10_000L, label + " search did not complete promptly: " + elapsed + "ms");
        check(chosen != null, label + " returned no move");
        check(chosen.getMove() == expected,
            label + " chose " + chosen.getMove() + " instead of sole legal move " + expected);
    }

    private static ForcedFixture prepareForcedCapture(Board board, Rank attackerRank)
    {
        fullSetup(board);
        PieceRankSnapshot snapshot = new PieceRankSnapshot(board);
        Piece attacker = board.getPiece(0, 3);
        Piece defender = board.getPiece(0, 6);
        known(attacker, attackerRank);
        known(defender, Rank.ONE);

        // Keep the complete setup and both flag metadata intact.  Every other
        // open red passage front, plus the piece directly behind A4, becomes
        // immobile; lake-front pieces are already boxed in.  Moving a known
        // blue One from A7 to A5 leaves A4xA5 as red's sole legal move.
        int[][] immobile = {
            {1, 3}, {3, 3}, {5, 3}, {7, 3}, {8, 3}, {0, 2}
        };
        for (int[] square : immobile) {
            Piece piece = board.getPiece(square[0], square[1]);
            known(piece, Rank.BOMB);
            board.grid.clearMovable(piece);
        }

        int from = Grid.getIndex(0, 3);
        int to = Grid.getIndex(0, 4);
        board.clearPiece(Grid.getIndex(0, 6));
        board.setPiece(defender, to);
        Board.bturn = Board.RED;
        int expected = Move.packMove(from, to);
        check(board.validMove(expected), "forced-capture fixture move is not legal");
        check(countLegalMoves(board, Board.RED) == 1,
            "forced-capture fixture does not have exactly one red legal move");
        return new ForcedFixture(expected, snapshot);
    }

    private static int countLegalMoves(Board board, int color)
    {
        Board.bturn = color;
        int count = 0;
        for (int fy = 0; fy < Lattaque.HEIGHT; fy++)
        for (int fx = 0; fx < Lattaque.WIDTH; fx++) {
            Piece piece = board.getPiece(fx, fy);
            if (piece == null || piece == Grid.water || piece.getColor() != color) continue;
            for (int ty = 0; ty < Lattaque.HEIGHT; ty++)
            for (int tx = 0; tx < Lattaque.WIDTH; tx++) {
                int to = Grid.getIndex(tx, ty);
                if (!Grid.isValid(to)) continue;
                Piece target = board.getPiece(to);
                if (target != null && target.getColor() == color) continue;
                if (board.validMove(Move.packMove(Grid.getIndex(fx, fy), to))) count++;
            }
        }
        return count;
    }

    private static void immobileOpponentStillRequiresRootMove(
        LattaqueEngine engine, Board board) throws Exception
    {
        fullSetup(board);
        for (int y = 0; y < Lattaque.HEIGHT; y++)
        for (int x = 0; x < Lattaque.WIDTH; x++) {
            Piece piece = board.getPiece(x, y);
            if (piece != null && piece != Grid.water && piece.getColor() == Board.BLUE)
                board.grid.clearMovable(piece);
        }

        engine.setCurrentTurn(Board.RED);
        check(board.grid.movablePieceCount(Board.RED) > 0,
            "immobile-opponent fixture left red immobile");
        check(board.grid.movablePieceCount(Board.BLUE) == 0,
            "immobile-opponent fixture left a movable blue piece");
        check(countLegalMoves(board, Board.RED) > 0,
            "immobile-opponent fixture left red without a legal move");

        String stateBefore = engine.stateHash();
        Move chosen = engine.choose(0, 2);
        check(chosen != null, "immobile opponent caused root search to return no move");
        check(board.getPiece(chosen.getFrom()) == chosen.getPiece(),
            "immobile-opponent search returned a stale source piece");
        check(board.validMove(chosen.getMove()),
            "immobile-opponent search returned an illegal move " + chosen.getMove());
        check(stateBefore.equals(engine.stateHash()),
            "immobile-opponent search changed the live board state");
        check(engine.beliefHashBefore().equals(engine.beliefHashAfter()),
            "immobile-opponent search changed the belief state");
    }

    private static void searchFailureLifecycle(LattaqueEngine engine, Board board) throws Exception
    {
        ForcedFixture fixture = prepareForcedCapture(board, Rank.ONE);
        int expected = fixture.move;
        engine.setCurrentTurn(Board.RED);
        engine.failNextSearchForTest(new RuntimeException("injected pre-search failure"));
        long start = System.currentTimeMillis();
        boolean failed = false;
        try {
            engine.choose(250);
        } catch (IllegalStateException e) {
            failed = e.getCause() != null
                && "injected pre-search failure".equals(e.getCause().getMessage());
        }
        long elapsed = System.currentTimeMillis() - start;
        check(failed, "injected search failure was not propagated explicitly");
        check(elapsed < 5_000L, "injected search failure stranded the chooser for " + elapsed + "ms");

        boolean poisoned = false;
        try {
            engine.choose(250);
        } catch (IllegalStateException e) {
            poisoned = e.getMessage().contains("start a new game");
        }
        check(poisoned, "failed search session allowed a potentially stale retry");

        fixture.ranks.restore();
        engine.setupWithMirrorForTest(false);
        fixture = prepareForcedCapture(board, Rank.ONE);
        expected = fixture.move;
        engine.setCurrentTurn(Board.RED);
        Move recovered = engine.choose(250);
        fixture.ranks.restore();
        check(recovered != null && recovered.getMove() == expected,
            "new engine session was not usable after a failed search");
    }

    private static void setupMirroring(LattaqueEngine engine) throws Exception
    {
        verifySetupOrientation(engine, false);
        verifySetupOrientation(engine, true);
    }

    private static void verifySetupOrientation(LattaqueEngine engine, boolean mirrored) throws Exception
    {
        engine.setupWithMirrorForTest(mirrored);
        Board board = engine.board();
        Map<Rank, Integer> counts = new EnumMap<Rank, Integer>(Rank.class);
        for (int i = 0; i < Lattaque.SETUP.length; i++) {
            int x = i % Lattaque.WIDTH;
            int y = i / Lattaque.WIDTH;
            Piece piece = board.getPiece(x, y);
            Rank expected = Lattaque.setupRank(i, mirrored);
            check(piece != null && piece.getColor() == Board.RED,
                "setup orientation left an empty/non-red square at " + x + "," + y);
            check(piece.getRank() == expected,
                "setup orientation mismatch at " + x + "," + y + ": "
                    + piece.getRank() + " != " + expected);
            counts.put(piece.getRank(), Integer.valueOf(counts.containsKey(piece.getRank())
                ? counts.get(piece.getRank()).intValue() + 1 : 1));
        }
        for (Rank rank : Rank.values()) {
            int expected = Lattaque.count(rank);
            if (expected == 0) continue;
            int actual = counts.containsKey(rank) ? counts.get(rank).intValue() : 0;
            check(actual == expected,
                "oriented setup has wrong " + rank + " count " + actual + " != " + expected);
        }
        int flagX = mirrored ? Lattaque.WIDTH - 1 - 2 : 2;
        check(board.getPiece(flagX, 0).getRank() == Rank.FLAG,
            "oriented setup did not move the whole-template flag to x=" + flagX);
        check(board.getTraySize() == 0, "oriented setup left pieces in tray");
    }

    private static void quiet(Board board, Piece piece, int fx, int fy, int tx, int ty)
    {
        check(board.move(new Move(piece, Grid.getIndex(fx, fy), Grid.getIndex(tx, ty))),
            "quiet fixture move rejected " + fx + "," + fy + " -> " + tx + "," + ty);
    }

    private static Piece trayPiece(Board board, int color, Rank rank)
    {
        for (int i = 0; i < board.getTraySize(); i++) {
            Piece piece = board.getTrayPiece(i);
            if (piece.getColor() == color && (rank == null || piece.getActualRank() == rank))
                return piece;
        }
        throw new AssertionError("No tray piece for color " + color + " rank " + rank);
    }

    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }
}
