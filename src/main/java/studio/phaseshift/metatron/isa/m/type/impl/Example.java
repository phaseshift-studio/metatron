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

package studio.phaseshift.metatron.isa.m.type.impl;

import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import studio.phaseshift.metatron.isa.m.type.Rec;

/**
 * A worked example — the example text in mtron, the expected result (mtron text the checker
 * evaluates), and a description of what is happening. expected and desc may be null: an example
 * with no expected documents but is not checked.
 */
public record Example(String expr, String expected, String desc) {

    /**
     * The {@code example} slot's rec — {@code {expr, expected, desc}}, an absent part noobj.
     */
    public Rec toRec() {
        return rec(uri("expr"), str(expr),
                uri("expected"), null == expected ? noobj() : str(expected),
                uri("desc"), null == desc ? noobj() : str(desc));
    }
}
