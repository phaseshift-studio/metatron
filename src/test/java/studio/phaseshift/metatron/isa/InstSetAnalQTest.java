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
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.AnalQTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE ANALQ CONTRACT ON AN INSTRUCTION SET (Marko, 2026-12-24): an instset declares no analq of its own, but one a user
 * attaches measures it as it measures any space, so a run's statistics show which of its instructions and types the run
 * looked up. Its analyzer is held below the machine's instset, at the set's path (Marko, 2026-12-25). The math set is the
 * fixture, and a value written below it is a const, read back as any space's value.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest({
        // every program reads the instruction set it compiles against, so the set's read meter is never empty: pulling
        // ?analq is no read, but the row's own program counts its lookups
        @SkipRegexTest.Skip(method = "testAnalQAnalysis", params = {"^\\*\\$\\$/a\\?analq; \\*\\$\\$/a\\?analq;"})
})
public class InstSetAnalQTest extends AbstractInstSetTest implements AnalQTest {

    public InstSetAnalQTest() {
        super(mathInstSet::new);
    }

    @Override
    public Space getSpace() {
        return this.space;
    }

    @Override
    public String make(final String expression) {
        return expression;
    }

    /**
     * a path below the set, where a write is a const
     */
    @Override
    public fURI analQBaseURI() {
        return MATH_ISA_TID.extend("analq");
    }

    /**
     * memory refers an instset into the machine's instset and never indexes it under ::mem/space, so its analyzer is held
     * below the instset component, at the set's path: ::instset/m/math
     */
    @Override
    public fURI analQSpaceURI() {
        return this.space.vid().machine(List.of("", INSTSET));
    }

    /** the reads of sqrt the set's analysis has counted */
    private static long sqrtReads() {
        return Machine.read(f("/m/math/inst/sqrt?analq")).asRec().at(uri("read")).intValue();
    }

    /**
     * A RUN'S LOOKUPS ARE COUNTED WHERE THEY ARE MADE: a request at the set's pattern measures each address of it a run
     * reads, so after {@code 4.0.sqrt()} the set's {@code sqrt} counts the reads that found it, and the set's own analysis
     * counts every read it answered. The request is taken before the run, whose lookups are made as it compiles. A lookup
     * that asks with a signature is measured at the path and that signature, apart from the path alone, and a wildcard in
     * a signature is a pattern over the forms.
     */
    @Test
    void testAnInstSetCountsWhatARunLooksUp() {
        this.analQSpace();
        Machine.evaluate("/m/math/#?analq -> analysis::[read=>counter::T]");
        Machine.evaluate("4.0.sqrt()");
        checkCodeParseApply(LOG, "*/m/math/inst/sqrt?analq.>>read.gt(0)", "true");
        // A LOOKUP THE INSTRUCTION MEMO ANSWERS IS COUNTED (Marko, 2026-12-25: "definitely count memo hits"): three
        // programs compiled while the process compiler's memo holds sqrt's read count as many reads of sqrt as three
        // compiled after its instruction set changed each time, which read sqrt afresh
        final long fresh = sqrtReads();
        for (final String program : List.of("9.0.sqrt()", "16.0.sqrt()", "25.0.sqrt()")) {
            Machine.current().instset().changed();
            Machine.evaluate(program);
        }
        final long memo = sqrtReads();
        for (final String program : List.of("36.0.sqrt()", "49.0.sqrt()", "64.0.sqrt()"))
            Machine.evaluate(program);
        checkEquality(LOG, jnt(memo - fresh), jnt(sqrtReads() - memo), true);
        // the collation holds sqrt's reading under its address, the one its own ?analq answers
        checkEquality(LOG, Machine.read(f("/m/math/inst/sqrt?analq")),
                Machine.read(f("/m/math/#?analq")).asRec().jvm().get(uri(f("/m/math/inst/sqrt"))), true);
        // and the set's own analysis counts the reads it answered, read where its analyzer is held
        checkCodeParseApply(LOG, "*::instset/m/math/analyzer/analysis.>>read/count.gt(0)", "true");
        // EACH FORM IS MEASURED APART (Marko, 2026-12-25): a form asks at its own address, for a kind of reading the set's
        // pattern does not ask, and a read that asks with its signature is measured there, one that asks with another
        // query besides at the same address, and neither at the bare path
        final Obj timed = ObjmtronSerializer.parse("analysis::[read=>timer::T]");
        checkEquality(LOG, timed, Machine.write(f("/m/math/inst/sqrt?rng=/m/real&analq"), timed), true);
        final Obj bare = Machine.read(f("/m/math/inst/sqrt?analq"));
        Machine.read(f("/m/math/inst/sqrt?rng=/m/real"));
        Machine.read(f("/m/math/inst/sqrt?rng=/m/real&k=v"));
        checkEquality(LOG, jnt(2),
                Machine.read(f("/m/math/inst/sqrt?rng=/m/real&analq")).asRec().at(uri("read")).asRec().at(uri("count")), true);
        checkEquality(LOG, bare, Machine.read(f("/m/math/inst/sqrt?analq")), true);
        // the set's pattern collates the form under its own address, beside sqrt's
        checkEquality(LOG, Machine.read(f("/m/math/inst/sqrt?rng=/m/real&analq")),
                Machine.read(f("/m/math/#?analq")).asRec().jvm().get(uri(f("/m/math/inst/sqrt?rng=/m/real"))), true);
        // A WILDCARD IN A SIGNATURE IS A PATTERN, as uri's test reads it: ?rng=+ governs every form that states a range, as
        // the more specific of the two patterns over /m/math/inst/sqrt?rng=/m/int, and collates them
        Machine.write(f("/m/math/inst/sqrt?rng=+&analq"), timed);
        Machine.read(f("/m/math/inst/sqrt?rng=/m/int"));
        checkEquality(LOG, jnt(1),
                Machine.read(f("/m/math/inst/sqrt?rng=/m/int&analq")).asRec().at(uri("read")).asRec().at(uri("count")), true);
        checkEquality(LOG, Machine.read(f("/m/math/inst/sqrt?rng=/m/int&analq")),
                Machine.read(f("/m/math/inst/sqrt?rng=+&analq")).asRec().jvm().get(uri(f("/m/math/inst/sqrt?rng=/m/int"))), true);
        // of two patterns over one path, the one that constrains a signature governs the forms it matches
        Machine.write(f("/m/math/inst/+?analq"), ObjmtronSerializer.parse("analysis::[read=>counter::T]"));
        Machine.write(f("/m/math/inst/+?rng=/m/int&analq"), timed);
        Machine.read(f("/m/math/inst/nope?rng=/m/int"));
        checkEquality(LOG, jnt(1),
                Machine.read(f("/m/math/inst/nope?rng=/m/int&analq")).asRec().at(uri("read")).asRec().at(uri("count")), true);
    }
}
