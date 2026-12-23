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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;

/**
 * Loads an edge list into a cluster of four local peers. Each pattern is one mtron script, written as a user writes
 * it, so the script is the experience under test. A script runs at the root machine, where a console stands, so an
 * address it writes from {@code ::} names the machine it runs in. The class is isolated, so the VM it boots is its own:
 * closed when the class ends, with the peers it spawned and everything the script mounted and set.
 */
@Isolated("Spawns four local peers on ports 1111 to 1114")
public class BulkLoadingTest extends AbstractMetatronTest {

    @BeforeAll
    public static void importMath() {
        // a server boots with /m/math; a script is read whole before it runs, so its second::120.0 names seconds
        // only when /m/math was imported before the script, and otherwise is read as 120 ms
        InstSet.importInstSet(MATH_ISA_TID);
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    public void bulkLoad() {
        final String code = """
                [== a server boots with fs: and the clstr module, which a test VM lacks ==]
                fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;
                import(/m/struct,struct);
                import(<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr);
                @::proc/tracer/timeout >>= [future=>second::120.0];
                [== four local peers that boot the clstr module ==]
                {0,1,2,3}.-<[<//${_}> => <//localhost:${_ + 1111}/${_}>].sum?rec<=rec{*}().
                  spawn(-<[boot=>*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,reuse=>true]).side(split().rng().-<[host=>_].as(ws_client::T).barrier());
                [== a peer boots as a test VM does: it names seconds once it imports /m/math, and waits as long as home ==]
                1.cut(<//{0,1,2,3}>,import(/m/math,math));
                <//{0,1,2,3}::proc/tracer/timeout/future> -> second::120.0;
                [== then a mesh: each peer names all four ==]
                <//{0,1,2,3}>./phaseshift/clstr/inst/spread(|/phaseshift/clstr/inst/prefix());
                [//0,//1,//2,//3]./phaseshift/clstr/topo/clique()./phaseshift/clstr/inst/spread(inst(dst=>uri::T){
                  *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host
                })./phaseshift/clstr/inst/spread();
                [== every node reads the checkout and holds /data, its /data/g hashed over the four ==]
                move(<//{local,0,1,2,3}>)..fsspace::[pattern=>fs:#,q=>[partq::[=>],mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs;
                move(<//{local,0,1,2,3}>)..memspace::[pattern=>/data/#,route=>[/data/g=>hash(<//{0,1,2,3}/data/g>)]]@::mem/space/data;
                *<//{local,0,1,2,3}::mem/space/fs/pattern>.print(_);
                *<//{local,0,1,2,3}::mem/space/data/pattern>.print(_);
                [== profile every evaluation at every node into one analyzer each, kept at /data/results/run_1 ==]
                <//{local,0,1,2,3}::proc/analyzer/profile> -> /data/results/run_1;
                [== each node reads its quarter of the edge list, folds it into an adjacency list and writes it through its route ==]
                *<fs:src/test/resources/output.mtron?partq=4>.-<.
                  partition(<//${dom()-1}> => {_ => timeout(second::600.0).rng().apply().sum().to(/data/g/).count()}).print(_);
                <//{local,0,1,2,3}::proc/analyzer/profile> -> noobj;
                [== the peers' analyses, collated at this machine's under the names it gives them, printed as one table ==]
                *::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
                */data/results/run_1/format.print(_);
                [== the edges stored ==]
                */data/g/+.count().print(_)
                """;
        final Obj stored = Machine.evaluate(code);
        assertFalse(stored.isNoObj() || stored.stream().anyMatch(Obj::isFail),
                    () -> "the script runs to its end: " + stored);
        // the collation holds a column a machine: home's, one for each peer it names, and the total
        final String header = Machine.read(f("/data/results/run_1/format")).strValue().lines()
                .filter(line -> !line.isBlank()).findFirst().orElse("");
        for (final String column : List.of("//local", "//0", "//1", "//2", "//3", "total"))
            assertTrue(header.contains(column), () -> "the format collates " + column + ": " + header);
    }
}
