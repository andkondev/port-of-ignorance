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

package com.cjmalloy.stratego;

/**
 * Capture the Flag's L'Attaque rules profile.
 *
 * The engine deliberately retains Demon's eleven-cell sentinel stride.  The
 * unused tenth logical column is water, which lets the original bit grids,
 * packed moves, hashes and search code operate without translation.
 */
public final class Lattaque
{
    public static final int WIDTH = 9;
    public static final int HEIGHT = 10;
    public static final int PIECES_PER_PLAYER = 36;
    public static final int SETUP_ROWS = 4;
    public static final int PASSAGE_COUNT = 4;

    private static final int[] RANK_COUNTS = {
        0, // water
        1, // commander-in-chief / marshal
        1, // general
        2, // colonel
        2, // commandant / major
        4, // captain
        4, // lieutenant
        4, // sergeant
        4, // sapper / miner
        8, // scout
        1, // spy
        4, // mine / bomb
        1  // flag
    };

    // Rows are external north-facing rows, in A..I order.  This is the
    // established Capture the Flag fortress-wing deployment.
    public static final Rank[] SETUP = {
        Rank.FIVE, Rank.BOMB, Rank.FLAG, Rank.BOMB, Rank.NINE,
        Rank.TWO, Rank.THREE, Rank.BOMB, Rank.FIVE,
        Rank.SIX, Rank.THREE, Rank.BOMB, Rank.ONE, Rank.SPY,
        Rank.NINE, Rank.FOUR, Rank.SEVEN, Rank.NINE,
        Rank.EIGHT, Rank.EIGHT, Rank.FOUR, Rank.FIVE, Rank.SIX,
        Rank.EIGHT, Rank.NINE, Rank.FIVE, Rank.EIGHT,
        Rank.NINE, Rank.SEVEN, Rank.NINE, Rank.SIX, Rank.NINE,
        Rank.SIX, Rank.NINE, Rank.SEVEN, Rank.SEVEN
    };

    private Lattaque() {}

    public static int count(Rank rank)
    {
        int ordinal = rank.ordinal();
        return ordinal >= 0 && ordinal < RANK_COUNTS.length
            ? RANK_COUNTS[ordinal] : 0;
    }

    /** Returns one square of the fortress deployment, optionally mirrored A-I. */
    public static Rank setupRank(int index, boolean mirrored)
    {
        if (index < 0 || index >= SETUP.length)
            throw new IndexOutOfBoundsException("L'Attaque setup index " + index);
        int row = index / WIDTH;
        int x = index % WIDTH;
        int sourceX = mirrored ? WIDTH - 1 - x : x;
        return SETUP[row * WIDTH + sourceX];
    }

    public static boolean isBlocked(int x, int y)
    {
        return (y == 4 || y == 5) && (x == 2 || x == 4 || x == 6);
    }

    public static String kind(Rank rank)
    {
        switch (rank) {
        case ONE: return "commanderInChief";
        case TWO: return "general";
        case THREE: return "colonel";
        case FOUR: return "commandant";
        case FIVE: return "captain";
        case SIX: return "lieutenant";
        case SEVEN: return "sergeant";
        case EIGHT: return "sapper";
        case NINE: return "scout";
        case SPY: return "spy";
        case BOMB: return "mine";
        case FLAG: return "flag";
        default: return null;
        }
    }

    public static Rank rank(String kind)
    {
        if ("commanderInChief".equals(kind)) return Rank.ONE;
        if ("general".equals(kind)) return Rank.TWO;
        if ("colonel".equals(kind)) return Rank.THREE;
        if ("commandant".equals(kind)) return Rank.FOUR;
        if ("captain".equals(kind)) return Rank.FIVE;
        if ("lieutenant".equals(kind)) return Rank.SIX;
        if ("sergeant".equals(kind)) return Rank.SEVEN;
        if ("sapper".equals(kind)) return Rank.EIGHT;
        if ("scout".equals(kind)) return Rank.NINE;
        if ("spy".equals(kind)) return Rank.SPY;
        if ("mine".equals(kind)) return Rank.BOMB;
        if ("flag".equals(kind)) return Rank.FLAG;
        throw new IllegalArgumentException("Unknown L'Attaque piece kind: " + kind);
    }
}
