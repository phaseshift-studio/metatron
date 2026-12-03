/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest.Outcome;
import studio.phaseshift.metatron.furi.fURI;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * THE SWEEP OF A SPACE UNDER TEST (Marko, 2026-12-02): a space's test implements this to have the {@link SpaceSweeper}
 * pointed at it, below its {@link #sweepBase()}, and the table written to target/space-sweep/&lt;its test&gt;.md (a
 * remote build syncs it back as .docker-target/space-sweep/). A hang fails it, and a space that {@link #conforms()} is
 * held to {@link SpaceSweeper#SPEC}, memspace's table, cell for cell.
 */
public interface SweepTest {

    /**
     * the expression with {@code $$} replaced by the space's base address
     */
    String make(final String expression);

    /**
     * the milliseconds a read waits after a write, the space's own rows' pause (AbstractSpaceTest's field)
     */
    int sleepBetweenReads();

    /**
     * the address the sweep is made below: the one {@code $$} names, unless that is another space's (dckr's {@code $$}
     * is a memspace's /t), one the space keeps nothing at (a graph keeps values on its vertices and edges, not at /g),
     * or one inside a poly (see {@link SpaceSweeper})
     */
    default fURI sweepBase() {
        return f(this.make("$$"));
    }

    /**
     * whether the space answers every cell as memspace does; a space that does not says why where it answers false
     */
    default boolean conforms() {
        return true;
    }

    @Test
    default void testTheSweepOfThisSpace() throws IOException {
        final List<SpaceSweeper.Cell> cells = SpaceSweeper.sweep(this.sweepBase(), SpaceSweeper.SHAPES, this.sleepBetweenReads());
        final String table = SpaceSweeper.table(cells);
        final List<SpaceSweeper.Cell> off = this.conforms() ? SpaceSweeper.offSpec(cells) : List.of();
        final List<Outcome> cleanup = SpaceSweeper.clean(cells);
        final Path file = Path.of("target", "space-sweep", this.getClass().getSimpleName() + ".md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, table);
        assertFalse(table.contains("<hang>"), table);
        assertTrue(cleanup.stream().noneMatch(outcome -> "hang".equals(outcome.failure())), "a delete after the sweep hung");
        assertTrue(off.isEmpty(), () -> "cells off the spec:\n" + String.join("\n", off.stream().map(SpaceSweeper.Cell::toString).toList()) + "\n" + table);
    }
}
