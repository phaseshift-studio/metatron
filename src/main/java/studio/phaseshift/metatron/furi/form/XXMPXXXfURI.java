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
 * A machine part and a path: {@code ::a::b/x}, {@code ~::c}, {@code ::a:c}. The machine part is a location's
 * sub-authority (docs/design/furi-location-data.md): its labels after the anchor they hang from, the root's {@code ""}
 * ({@code ::a::b} is {@code ["", "a", "b"]}) or here's {@code "~"} ({@code ~::c} is {@code ["~", "c"]}).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class XXMPXXXfURI extends XXXPXXXfURI {

    protected final List<String> machine;

    public XXMPXXXfURI(final List<String> machine, final List<String> path) {
        super(path);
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
