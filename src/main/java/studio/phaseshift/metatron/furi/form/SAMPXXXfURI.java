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

package studio.phaseshift.metatron.furi.form;

import java.util.List;

/*
 * A scheme, an authority, a machine part and a path: {@code //0::a/x}, {@code ws://h:8555::a::b/x}. The machine part
 * is the authority's sub-authority, a machine on that host ({@link XXMPXXXfURI} spells its labels).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class SAMPXXXfURI extends SAXPXXXfURI {

    protected final List<String> machine;

    public SAMPXXXfURI(final String scheme, final String host, final int port, final List<String> machine, final List<String> path) {
        super(scheme, host, port, path);
        this.machine = machine;
    }

    @Override
    public List<String> machine() {
        return this.machine;
    }

    @Override
    public boolean hasMachine() {
        return !this.machine.isEmpty();
    }
}
