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

package studio.phaseshift.metatron.isa.m.mach;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.algebra.AlgebraTester;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.space.memSpace;

import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.QPROC;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MACHINE_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class machInstSetTest extends AbstractInstSetTest {

    /**
     * THE SUITE SUPPLIES ITS BACKING. Memory here because it needs nothing installed; a space with an external
     * dependency supplies that instead, and this class names no space at all.
     */
    @BeforeAll
    public static void registerCompute() {
        AbstractMachineTest.registerComputeSpace(() -> memSpace.of(rec(
                uri(PATTERN), uri("/usr/compute/#"),
                uri(QPROC), lst(QCollection.subQ())), AbstractMachineTest.COMPUTE_VID));
    }

    /**
     * This class tests the ISA, not a machine, so it does not inherit AbstractMachineTest -- but the rewrite it is
     * asserting against mints into compute:, and SOMETHING has to cover that namespace. That is the point of
     * distributed state living in a user namespace rather than under /sys: a suite says where the state lives.
     */
    public machInstSetTest() {
        super(machInstSet::new);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "~::compiler/structure/partitioner/apply(</g/{b,c}>)>>parts.as(lst::T) % [/g/b,/g/c]",
            "~::compiler/structure/partitioner/apply(</g/{b,c}>)>>parts.type() % /m/mach/struct/partition::T",
            "~::compiler/structure/assigner/apply([parts=>[/g/b,/g/c]])>>parts.type() % /m/mach/struct/placement::T",
            "[/g/b,1].isa(/m/mach/struct/partition::T) % noobj",
            "[/g/b].isa(/m/mach/struct/owner::T) % noobj",
            "~::compiler/structure/partitioner/apply(</g/{name:A,temp:B}>)>>parts.count() % 1",
            "~::compiler/structure/assigner/placer(</g/b>).count() % 1",
            "~::compiler/structure/assigner/apply([parts=>[/g/b,/g/c]])>>parts.merge().count() % 2",
            "~::compiler/structure/referencer/apply([parts=>[/g/b]]) % [parts=>[/g/b]]",
            "~::compiler/structure/validator/apply([parts=>[]]) % true",
            "~::compiler/structure/validator/apply([parts=>[/g/b]]) % false",
    }, delimiter = '%')
    void testStructureCompilerStages(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "(*::compiler/structure)>>partitioner.type() % address_partitioner::T",
            "(*::compiler/structure)>>assigner.type() % route_assigner::T",
            "(*::compiler/structure)>>referencer.type() % address_referencer::T",
            "(*::compiler/structure)>>validator.type() % address_validator::T",
            "structure::[assigner=>route_assigner::[=>]]>>assigner.type() % route_assigner::T",
            "partitioner::[=>]>>apply.isa(inst::T).count() % 1",
            "[assigner=>1].isa(structure::T) % noobj",
            "[apply=>1].isa(assigner::T) % noobj",
    }, delimiter = '%')
    void testStructureCompilerTypes(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @TestData("""
            memspace::[pattern=>/placement/#,route=>[
                /placement/left=>hash(<//{0,1}/placement/left>),
                /placement/right=>hash(<//{0,1}/placement/right>),
                /placement/weighted=>hash([{2}<//0/placement/weighted>,<//1/placement/weighted>]),
                /placement/copy=><//{0,1}/placement/copy>
            ]]@::mem/space/placement
            """)
    @ParameterizedTest
    @CsvSource(value = {
            "~::compiler/structure/assigner/placement(</placement/left>)>>parts.merge().count() % 2",
            "~::compiler/structure/assigner/placement(</placement/weighted>)>>weights % [//0=>2,//1=>1]",
            "~::compiler/structure/assigner/same_placement(</placement/left>,</placement/right>) % true",
            "~::compiler/structure/assigner/same_placement(</placement/left>,</placement/weighted>) % false",
            "~::compiler/structure/assigner/same_placement(</placement/copy>,</placement/copy>) % false",
            "~::compiler/structure/referencer/from(<//0/placement/left>) % </placement/left?hop=0>",
            "~::compiler/structure/referencer/from(<//0/placement/left?hop=2>) % </placement/left?hop=2>",
            "~::compiler/structure/referencer/from(<//0/elsewhere>) % </elsewhere>",
            "~::compiler/structure/referencer/to(</placement/right?mimeq=text/plain>) % </placement/right?mimeq=text/plain&hop=0>",
            "(*::compiler/structure).owners(</g/{b,c}>) % [<~>=></g/{b,c}>]",
            "(*::compiler/structure).owners(<ws://undialed.invalid:9777/g/{b,c}>) % [<ws://undialed.invalid:9777>=></g/{b,c}>]",
            "(*::compiler/structure).owners(</placement/left>) % [//0=></placement/left?hop=0>,//1=></placement/left?hop=0>]",
    }, delimiter = '%')
    void testStructureCompilerRoutesAndReferences(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A MOVE TO AN UNREACHABLE AUTHORITY IS AN ERROR, NOT A NO-OP. {@code move(<~::authority::>)} is a scatter: the
     * compiler cuts it into {@code cut(<~::authority::>, |tail|)}, which ships the tail through {@code eval(<origin>)}.
     * With no peer dialed there, the eval bound to nothing, the NATIVE eval ran the shipped program locally, and the
     * authority disappeared — {@code 1.move(//abc)} answered {@code 1}, exactly as if it had moved. Both the cut and
     * the binding now refuse: a machine is a place you reach, and "not reachable" is a failure with a name, not a
     * silent local answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.move(//abc)                                 % <ERROR>",
            // the authority is dropped and the PATH is shipped, so with no peer this used to run locally: the
            // pathless form landed on the local root and answered the lhs, this one looked like `move(/a)` at home
            // ("move(/a) found no machine: resolved /a is empty")
            "1.move(//abc/a)                               % <ERROR>",
            "1.move(//nowhere.invalid/abc)                 % <ERROR>",
            "|start(1)|.eval(//abc)                        % <ERROR>",
    }, delimiter = '%')
    void testAnUnreachableAuthorityFails(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE MACHINE HOLDS THE ALGEBRA IT DECLARES: registered with two of its elements, the root and a frame pushed for
     * the test, the tester holds its roles to the instructions they name and runs the templates about it. Its
     * free_groupoid (mTypes) composes frames by uri's mult, and no operation over the machine's own path binds it, so
     * the claims its theories entail wait on that gap.
     */
    @Test
    void testTheTypesHoldTheirDeclaredAlgebras() {
        final Machine frame = Machine.current().push(f("~::groupoid::"));
        try {
            new AlgebraTester()
                    .register(T(MACH_MACHINE_TID), Machine.root(), frame,
                            "its free_groupoid binds mult over /m/uri, which the machine type's path never includes, so "
                                    + "the tool binds no operation and every claim comes back unchecked",
                            "\\?decq")
                    .verify();
        } finally {
            frame.pop();
        }
    }
}
