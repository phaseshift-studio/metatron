/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.type;

import studio.phaseshift.metatron.algebra.AbstractAlgebraTest;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;

/**
 * THE URI RING OVER A ROUTE (Marko, 2026-11-28): uri::T's declared algebra, the one {@link UriTest} checks on a path,
 * checked on a sample that switches machines, {@code //0/a//1/b}, so every law the declarations entail holds of hops
 * too: a route's product is a word's, and only {@code <>} is its unit.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class UriRouteTest extends AbstractAlgebraTest {

    @Override
    protected Type carrier() {
        return URI_TYPE;
    }

    @Override
    protected Obj sample() {
        return UriTest.idem(f("//0/a//1/b"));
    }
}
