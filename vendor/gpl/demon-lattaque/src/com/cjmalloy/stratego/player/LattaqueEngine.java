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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;

import com.cjmalloy.stratego.Board;
import com.cjmalloy.stratego.Engine;
import com.cjmalloy.stratego.Lattaque;
import com.cjmalloy.stratego.Move;
import com.cjmalloy.stratego.Piece;
import com.cjmalloy.stratego.Rank;
import com.cjmalloy.stratego.Settings;
import com.cjmalloy.stratego.Spot;

/** Stateful, UI-free host for Demon's unmodified search controller. */
final class LattaqueEngine extends Engine implements CompControls
{
    private AI ai;
    private volatile Move proposedMove;
    private volatile Throwable proposalError;
    private volatile Throwable searchFailure;

    LattaqueEngine()
    {
        Settings.lattaque = true;
        Settings.topColor = Board.RED;
        Settings.bottomColor = Board.BLUE;
        Settings.twoSquares = true;
        board = new Board();
        ai = new AI(board, this);
    }

    void setup() throws IOException
    {
        setup(null);
    }

    void setupWithMirrorForTest(boolean mirrored) throws IOException
    {
        setup(Boolean.valueOf(mirrored));
    }

    private void setup(Boolean mirroredForTest) throws IOException
    {
        AI.aiLock.lock();
        try {
            newGame();
            ai = new AI(board, this);
            if (mirroredForTest != null)
                ai.setLattaqueSetupMirrorForTest(mirroredForTest.booleanValue());
            ai.getLattaqueBoardSetup();
            if (board.getTraySize() != 0)
                throw new IllegalStateException("Demon setup left " + board.getTraySize() + " pieces in tray");

            // Engine's Swing path sleeps for a one-second reveal animation when
            // an unshown top piece attacks.  There is no display in this process;
            // SHOWN is not KNOWN and is excluded from the search hash.
            for (int y = 0; y < Lattaque.SETUP_ROWS; y++)
            for (int x = 0; x < Lattaque.WIDTH; x++)
                board.getPiece(x, y).setShown(true);

            // Remove every accidental placeholder identity.  These pieces model
            // public opponent tokens and gain an actual rank only after a reveal.
            for (int y = Lattaque.HEIGHT - Lattaque.SETUP_ROWS; y < Lattaque.HEIGHT; y++)
            for (int x = 0; x < Lattaque.WIDTH; x++) {
                Piece p = board.getPiece(x, y);
                if (p == null) throw new IllegalStateException("Missing opponent token at " + x + "," + y);
                p.setRank(Rank.UNKNOWN);
                p.saveActualRank();
                p.setShown(false);
            }

            proposedMove = null;
            proposalError = null;
            searchFailure = null;
            status = com.cjmalloy.stratego.Status.PLAYING;
            setCurrentTurn(Board.RED);
        } finally {
            AI.aiLock.unlock();
        }
    }

    Board board() { return board; }
    int currentTurn() { return turn; }
    int completedDepth() { return ai.completedDepth; }
    int completedScore() { return ai.completedScore(); }
    int rootStaticEvaluation() { return ai.rootStaticEvaluation(); }
    long searchedNodes() { return ai.searchedNodes(); }
    String beliefHashBefore() { return ai.beliefHashBefore(); }
    String beliefHashAfter() { return ai.beliefHashAfter(); }
    int[] completedPrincipalVariation() { return ai.completedPrincipalVariation(); }
    String stateHash() { return board.diagnosticStateHash(turn); }

    int[] legalRootMoves()
    {
        ArrayList<Integer> legal = new ArrayList<Integer>();
        for (int from = 12; from <= 120; from++) {
            if (!com.cjmalloy.stratego.Grid.isValid(from)) continue;
            Piece piece = board.getPiece(from);
            if (piece == null || piece.getColor() != turn) continue;
            for (int to = 12; to <= 120; to++) {
                if (!com.cjmalloy.stratego.Grid.isValid(to) || from == to) continue;
                Piece target = board.getPiece(to);
                if (target != null && target.getColor() == turn) continue;
                int move = Move.packMove(from, to);
                if (board.validMove(move)) legal.add(Integer.valueOf(move));
            }
        }
        Collections.sort(legal);
        int[] result = new int[legal.size()];
        for (int i = 0; i < legal.size(); i++) result[i] = legal.get(i).intValue();
        return result;
    }

    void failNextSearchForTest(RuntimeException failure)
    {
        ai.failNextSearchForTest(failure);
    }

    void setCurrentTurn(int color)
    {
        if (color != Board.RED && color != Board.BLUE)
            throw new IllegalArgumentException("Invalid turn color " + color);
        turn = color;
        Board.bturn = color;
    }

    Move choose(int thinkMillis) throws InterruptedException
    {
        return choose(thinkMillis, 0);
    }

    Move choose(int thinkMillis, int fixedDepth) throws InterruptedException
    {
        if (turn != Board.RED)
            throw new IllegalStateException("Demon was asked to move when it is not its turn");
        if (searchFailure != null)
            throw new IllegalStateException(
                "Demon search session is failed; start a new game", searchFailure);

        Settings.aiThinkMillis = thinkMillis;
        proposedMove = null;
        proposalError = null;
        ai.setFixedDepthLimit(fixedDepth);
        try {
            ai.getMoveSynchronously();
        } finally {
            ai.setFixedDepthLimit(0);
        }

        Throwable failure = proposalError;
        proposalError = null;
        if (failure != null) {
            searchFailure = failure;
            throw new IllegalStateException("Demon search failed", failure);
        }
        return proposedMove;
    }

    boolean observe(Move move)
    {
        boolean ok = requestMove(move, true);
        if (ok && proposedMove != null
            && proposedMove.getMove() == move.getMove())
            proposedMove = null;
        return ok;
    }

    @Override
    public void aiReturnMove(Move move)
    {
        proposedMove = move;
    }

    @Override
    public void aiReturnError(Throwable error)
    {
        proposalError = error;
    }

    @Override
    public void aiReturnPlace(Piece piece, Spot spot)
    {
        if (!setupPlacePiece(piece, spot))
            throw new IllegalStateException("Demon proposed illegal setup square "
                + spot.getX() + "," + spot.getY());
    }

    @Override
    protected void gameOver(int winner) {}

    @Override
    protected void update() {}
}
