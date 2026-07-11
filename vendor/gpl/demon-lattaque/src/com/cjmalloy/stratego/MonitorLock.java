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
 * Minimal fail-fast exclusion primitive for the headless native host and
 * TeaVM's single-threaded Web Worker target.  Both transports serialize every
 * command and the search runs synchronously, so contention indicates a host
 * lifecycle bug rather than work that should block inside the engine.
 */
public final class MonitorLock
{
    private boolean locked;

    public synchronized void lock()
    {
        if (locked) throw new IllegalStateException("Concurrent or reentrant engine access");
        locked = true;
    }

    public synchronized void unlock()
    {
        if (!locked) throw new IllegalStateException("Engine lock is not held");
        locked = false;
    }
}
