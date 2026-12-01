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

package studio.phaseshift.metatron.isa.m.db.tble;

import studio.phaseshift.metatron.isa.m.mach.AbstractMultiServerSingleSpaceTest;

import java.util.List;

/**
 * One MariaDB (TestContainers) and three forked satellites, each binding its own tbleSpace to it from the workload it
 * is sent.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MariaDBMultiServerSingleSpaceTest extends AbstractMultiServerSingleSpaceTest {

    private final MariaDBDatabaseConfig database = new MariaDBDatabaseConfig();

    @Override
    protected void startBackend() throws Exception {
        this.database.setup();
    }

    @Override
    protected void stopBackend() throws Exception {
        this.database.teardown();
    }

    @Override
    protected String spaceSource() {
        return "tblespace::[pattern=></usr/data/#>"
                + ",host=><" + this.database.getJdbcHost() + ">"
                + ",driver=><" + this.database.getDriverClass() + ">"
                + ",route=>[</usr/data>=><>]]";
    }

    @Override
    protected List<String> spaceImports() {
        return List.of("import(/m/db/tble)", "import(/m/math)");
    }
}
