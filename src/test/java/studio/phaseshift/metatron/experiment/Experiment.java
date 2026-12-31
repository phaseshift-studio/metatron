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

package studio.phaseshift.metatron.experiment;

import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static org.junit.jupiter.api.Assertions.fail;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;

/** Run an article's mtron expressions in the same machine, forcing each stream before timing the next. */
public abstract class Experiment extends AbstractMetatronTest {

    protected static void cluster() {
        InstSet.importInstSet(MATH_ISA_TID);
        run("fsspace::[pattern=>fs:#,q=>[mimeq::[=>],typeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
        run("import(/m/strct,strct);");
        run("import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr);");
        run("[//1,//2,//3].harvest(*clstr:topo/clique,*clstr:)");
        run("move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>millis::360000.0]");
        run("move(<//{1,2,3}>).import(/m/math,math);");
        run("move(<//{local,1,2,3}>)..memspace::[pattern=>/data/#,route=>[/data/g=>hash(<//{1,2,3}/data/g>)]]@::mem/space/data.apply()");
        run("move(<//{local,1,2,3}>)..fsspace::[pattern=>fs:#,q=>[partq::[=>],mimeq::[=>],typeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;");
    }

    protected static void run(final String source) {
        System.out.println("mtron> " + source);
        Machine.evaluate(source).stream().filter(Obj::isFail).findFirst().ifPresent(error -> fail(source + "\n" + error));
    }

    protected static long number(final String source) {
        System.out.println("mtron> " + source);
        final Obj result = Machine.evaluate(source);
        if (!result.isInt()) fail(source + " returned " + result);
        return result.intValue();
    }
}
