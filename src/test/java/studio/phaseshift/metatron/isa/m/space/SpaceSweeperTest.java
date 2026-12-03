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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.SpaceSweeper;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * THE SPACE SWEEPER POINTED AT MEMSPACE, held to {@link SpaceSweeper#SPEC} cell for cell: memspace's table is the spec
 * every other space is read beside (see SweepTest). Its table is logged and written to target/space-sweep/memspace.md,
 * which a remote build syncs back as .docker-target/space-sweep/memspace.md.
 */
public class SpaceSweeperTest extends AbstractMetatronTest {

    @Test
    void testTheSweepOfMemspace() throws IOException {
        Machine.evaluate("memspace::[pattern=>/sweep/#]@/memory/space/sweep");
        try {
            final List<SpaceSweeper.Cell> cells = SpaceSweeper.sweep(f("/sweep"), SpaceSweeper.SHAPES, 0);
            final String table = SpaceSweeper.table(cells);
            final List<SpaceSweeper.Cell> off = SpaceSweeper.offSpec(cells);
            SpaceSweeper.clean(cells);
            LOG.info("the sweep of memspace:\n%s", table);
            final Path file = Path.of("target", "space-sweep", "memspace.md");
            Files.createDirectories(file.getParent());
            Files.writeString(file, table);
            assertTrue(off.isEmpty(), () -> "cells off the spec:\n" + String.join("\n", off.stream().map(SpaceSweeper.Cell::toString).toList()) + "\n" + table);
        } finally {
            Machine.current().memory().removeSpace(f("/memory/space/sweep"));
        }
    }
}
