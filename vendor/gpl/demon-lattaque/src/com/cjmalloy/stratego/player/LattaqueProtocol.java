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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/** Thin JSON-lines transport around the shared stateful session handler. */
public final class LattaqueProtocol
{
    private final BufferedReader input = new BufferedReader(
        new InputStreamReader(System.in, StandardCharsets.UTF_8));
    private final PrintWriter output = new PrintWriter(System.out, true);
    private final LattaqueSession session = new LattaqueSession();

    public static void main(String[] args)
    {
        new LattaqueProtocol().run();
    }

    public void run()
    {
        String line;
        try {
            while ((line = input.readLine()) != null) {
                if (line.trim().length() == 0) continue;
                output.println(session.handleLine(line));
                output.flush();
                if (session.isQuitRequested()) break;
            }
        } catch (Exception e) {
            e.printStackTrace(System.err);
        }
    }
}
