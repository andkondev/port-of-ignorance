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
 * The java.util.Random 48-bit algorithm expressed only in integer operations
 * whose behavior is identical on the JVM and TeaVM.  Demon uses random values
 * for arbitrary hash tables and a few stochastic evaluation ties; sharing the
 * algorithm makes an explicit game seed portable without tuning those choices.
 */
public final class DemonRandom
{
    private static final long MULTIPLIER = 0x5DEECE66DL;
    private static final long ADDEND = 0xBL;
    private static final long MASK = (1L << 48) - 1;
    private static final long STREAM_INCREMENT = 0x9E3779B97F4A7C15L;
    private static long streamState = 0x4C41545441515545L;

    private long seed;

    public DemonRandom()
    {
        this(nextStreamSeed());
    }

    public DemonRandom(long seed)
    {
        setSeed(seed);
    }

    public static void resetStreams(long seed)
    {
        streamState = seed ^ 0x44454D4F4E4C4154L;
    }

    private static long nextStreamSeed()
    {
        long z = (streamState += STREAM_INCREMENT);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public void setSeed(long seed)
    {
        this.seed = (seed ^ MULTIPLIER) & MASK;
    }

    private int next(int bits)
    {
        seed = (seed * MULTIPLIER + ADDEND) & MASK;
        return (int)(seed >>> (48 - bits));
    }

    public int nextInt(int bound)
    {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive");
        if ((bound & -bound) == bound)
            return (int)((bound * (long)next(31)) >> 31);
        int bits;
        int value;
        do {
            bits = next(31);
            value = bits % bound;
        } while (bits - value + (bound - 1) < 0);
        return value;
    }

    public long nextLong()
    {
        return ((long)next(32) << 32) + next(32);
    }

    public boolean nextBoolean()
    {
        return next(1) != 0;
    }
}
