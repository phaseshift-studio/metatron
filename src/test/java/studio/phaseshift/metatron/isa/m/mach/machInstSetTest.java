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
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.BasicStructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_ADDRESS_PARTITIONER_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MACHINE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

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
            "(*::compiler/decider).type() % /m/mach/component/decider::T",
            "(*::compiler/decider).decide(/m/mach/component/compiler/decision::[reads=>[a],workload=>[scan=>1],resources=>[=>],objective=>[min=>requests],candidates=>[=>]])>>candidates % [=>]",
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

    private static final String DECISION_INPUTS =
            "reads=>[</weather/+/{name:A,temp:B}>],workload=>[scan=>4],resources=>[capacity_bytes=>3600],objective=>[min=>wire_bytes]";
    private static final String CANDIDATE =
            "[structure=>[parts=>[]],code=>start(1).plus(1),analysis=>analysis::[wire=>[message=>[sent=>counter::2]]],"
                    + "validation=>[traversals=>[taos],mismatches=>[taos=>[expected=>[taos=>23],actual=>[taos=>15]]]],"
                    + "cost=>[setup=>[wire_bytes=>80],per_operation=>[scan=>[requests=>1,wire_bytes=>8]]]]";
    private static final String CANDIDATES = "candidates=>[local=>" + CANDIDATE + "]";

    @ParameterizedTest
    @CsvSource(value = {
            "/m/mach/component/compiler/decision::[" + DECISION_INPUTS + "," + CANDIDATES
                    + "]>>candidates>>local>>cost>>setup>>wire_bytes % 80",
            "/m/mach/component/compiler/decision::[" + DECISION_INPUTS + "," + CANDIDATES
                    + ",selection=>[choice=>local,reason=>'fewest requests']]>>selection>>choice % local",
            "[" + DECISION_INPUTS + ",candidates=>[local=>" + CANDIDATE + ",remote=>" + CANDIDATE + "]]"
                    + ".isa(/m/mach/component/compiler/decision::T)>>candidates>>remote>>validation"
                    + ">>mismatches>>taos>>actual % [taos=>15]",
            "[" + DECISION_INPUTS + "," + CANDIDATES + "].isa(/m/mach/component/compiler/decision::T)"
                    + ">>candidates>>local>>analysis>>wire>>message>>sent.type() % counter::T",
            "[" + DECISION_INPUTS + "," + CANDIDATES
                    + ",selection=>[choice=>local]].isa(/m/mach/component/compiler/decision::T) % noobj",
            "[" + DECISION_INPUTS + ",candidates=>[local=>" + CANDIDATE + ",remote=>[structure=>[=>]]]]"
                    + ".isa(/m/mach/component/compiler/decision::T) % noobj",
            "[" + DECISION_INPUTS + "," + CANDIDATES + "].isa(/m/mach/component/compiler/decision::T)"
                    + ">>candidates>>local>>cost>>per_operation>>scan>>wire_bytes % 8",
            "[" + DECISION_INPUTS + ",candidates=>[local=>[structure=>[=>]]]]"
                    + ".isa(/m/mach/component/compiler/decision::T) % noobj",
    }, delimiter = '%')
    void testCompilerDecision(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @TestData({"""
            memspace::[pattern=>/placement/#,route=>[
                /placement/left=>hash(<//{0,1}/placement/left>),
                /placement/right=>hash(<//{0,1}/placement/right>),
                /placement/weighted=>hash([{2}<//0/placement/weighted>,<//1/placement/weighted>]),
                /placement/duplicate=>hash([<//0/placement/first>,<//0/placement/second>,<//1/placement/third>]),
                /placement/copy=><//{0,1}/placement/copy>,
                /placement/composed=>hash(<//{0,1}>) * /placement/composed,
                /placement/impure=>hash(<//{0,1}/placement/impure>).to(</placement/log>)
            ]]@::mem/space/placement
            """, "memspace::[pattern=><structscheme:#>]@::mem/space/structscheme"})
    @ParameterizedTest
    @CsvSource(value = {
            "~::compiler/structure/assigner/placement(</placement/left>)>>parts.merge().count() % 2",
            "~::compiler/structure/assigner/placement(</placement/weighted>)>>weights % [//0=>2,//1=>1]",
            "~::compiler/structure/assigner/same_placement(</placement/left>,</placement/right>) % true",
            "~::compiler/structure/assigner/same_placement(</placement/left>,</placement/weighted>) % false",
            "~::compiler/structure/assigner/same_placement(</placement/duplicate>,</placement/weighted>) % false",
            "(*::compiler/structure).owners(<structscheme:entry>) % [<~>=><structscheme:entry>]",
            "~::compiler/structure/assigner/same_placement(</placement/copy>,</placement/copy>) % false",
            "~::compiler/structure/referencer/from(<//0/placement/left>) % </placement/left?hop=0>",
            "~::compiler/structure/referencer/from(<//0/placement/left?hop=2>) % </placement/left?hop=2>",
            "~::compiler/structure/referencer/from(<//0/elsewhere>) % </elsewhere>",
            "~::compiler/structure/referencer/to(</placement/right?mimeq=text/plain>) % </placement/right?mimeq=text/plain&hop=0>",
            "(*::compiler/structure).owners(</g/{b,c}>) % [<~>=></g/{b,c}>]",
            "(*::compiler/structure).owners(<ws://unconnected.invalid:9777/g/{b,c}>) % [<ws://unconnected.invalid:9777>=></g/{b,c}>]",
            "(*::compiler/structure).owners(</placement/left>) % [//0=></placement/left?hop=0>,//1=></placement/left?hop=0>]",
            // a pure route is run for its parts as the read runs it (Marko, 2026-12-17), and co-placed only by a bare
            // hash's places; a route that writes is run by the read alone, so it is planned whole and writes nothing here
            "~::compiler/structure/assigner/placement(</placement/composed>)>>parts.merge().count() % 2",
            "(*::compiler/structure).owners(</placement/composed>) % [//0=></placement/composed?hop=0>,//1=></placement/composed?hop=0>]",
            "~::compiler/structure/assigner/same_placement(</placement/left>,</placement/composed>) % false",
            "~::compiler/structure/assigner/placement(</placement/impure>)>>parts.merge().count() % 0",
            "~::compiler/structure/assigner/placement(</placement/impure>).map(*/placement/log) % noobj",
    }, delimiter = '%')
    void testStructureCompilerRoutesAndReferences(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void testStructureCompilerInvokesConfiguredStages() {
        Machine.Helper.evalAt(Machine.current(), () -> {
            final Rec partitioner = rec(mutableMap(uri(APPLY),
                                                   instLambda((lhs, inst) -> rec(PARTS, lst(uri("/g/first"))))),
                                        MACH_ADDRESS_PARTITIONER_TID, null);
            final BasicStructureCompiler structure = new BasicStructureCompiler(rec(PARTITIONER, partitioner).jvm(), null);
            checkEquality(LOG, rec(uri("~"), uri("/g/first")), structure.owners(uri("/g/original")), true);
            partitioner.jvm().put(uri(APPLY), instLambda((lhs, inst) -> rec(PARTS, lst(uri("/g/second")))));
            checkEquality(LOG, rec(uri("~"), uri("/g/second")), structure.owners(uri("/g/original")), true);
            return noobj();
        });
    }

    @Test
    void testStructureCompilerInspectsOnlyKnownRouteFunctions() {
        Machine.Helper.evalAt(Machine.current(), () -> {
            final AtomicInteger visits = new AtomicInteger();
            final Obj targets = uri("//{0,1}/inspect_placement/hash");
            final Obj hash = instB(HASH_INST_TID, lst(targets));
            final Obj transformed = code(List.of(instB(MAP_INST_TID, lst(uri("fixed"))),
                                                 instB(HASH_INST_TID, lst(uri("//{0,1}/inspect_placement/transformed")))));
            final Obj effect = instLambda(lst(uri("//0/inspect_placement/effect")), (lhs, inst) -> {
                visits.incrementAndGet();
                return inst.arg(0);
            });
            final memSpace space = memSpace.of(rec(PATTERN, uri("/inspect_placement/#"), ROUTE, rec(
                    uri("/inspect_placement/hash"), hash,
                    uri("/inspect_placement/transformed"), transformed,
                    uri("/inspect_placement/effect"), effect)), f("::mem/space/inspect_placement"));
            try {
                final StructureCompiler structure = Machine.current().compiler().structure();
                final Assigner assigner = structure.assigner();
                checkEquality(LOG, bool(false), bool(Assigner.Helper.samePlacement(
                        assigner.placement(f("/inspect_placement/hash")),
                        assigner.placement(f("/inspect_placement/transformed")))), true);
                final Rec inspection = assigner.placement(f("/inspect_placement/effect/item"));
                checkEquality(LOG, effect, inspection.atDirect(ROUTE), true);
                checkEquality(LOG, lst(), inspection.atDirect(PARTS), true);
                checkEquality(LOG, rec(uri("~"), uri("/inspect_placement/effect/item")),
                              structure.owners(uri("/inspect_placement/effect/item")), true);
                checkEquality(LOG, jnt(0), jnt(visits.get()), true);
            } finally {
                space.close();
            }
            return noobj();
        });
    }

    @TestData("memspace::[pattern=>/struct_lower/#]@::mem/space/struct_lower")
    @ParameterizedTest
    @CsvSource(value = {
            "structure::[=>].type() % structure::T",
            "*~::compiler/structure/create % noobj",
            "structure::[=>].lower([name=>marko]) % <ERROR>",
    }, delimiter = '%')
    void testStructureWriteConstruction(final String expression, final String expected) {
        checkCodeParseApply(LOG, expression, expected);
    }

    @TestData("memspace::[pattern=>/struct_lower/#]@::mem/space/struct_lower")
    @Test
    void testStructureLowersFromMtron() {
        Machine.Helper.evalAt(Machine.current(), () -> {
            final Obj planned = Machine.evaluate(Machine.parse("""
                                                                       structure::[=>].lower([name=>marko]@/struct_lower/marko)
                                                                       """).asCode());
            checkEquality(LOG, bool(true), bool(planned.isRec()), true);
            checkEquality(LOG, uri("/struct_lower/marko"), planned.asRec().atDirect(CODE).asCode().insts().getLast().arg(0), true);
            final Obj custom = Machine.evaluate(Machine.parse("""
                                                                      structure::[partitioner=>address_partitioner::[projection=>map(7)],assigner=>route_assigner::[router=>hash(<//0>)]].lower([name=>marko],</struct_lower>)
                                                                      """).asCode());
            checkEquality(LOG, bool(true), bool(custom.isRec()), true);
            checkEquality(LOG, uri("//0/struct_lower/7"), custom.asRec().atDirect(CODE).asCode().insts().getLast().arg(0), true);
            return noobj();
        });
    }

    @Test
    void testStructureWriteHooksUseFreshStagesAndKeepTheSourceAddress() {
        Machine.Helper.evalAt(Machine.current(), () -> {
            final BasicStructureCompiler structure = new BasicStructureCompiler(rec(
                    PARTITIONER, new AddressPartitioner(rec(PROJECTION, instLambda((lhs, inst) -> jnt(7))), null),
                    ASSIGNER, new RouteAssigner(rec(ROUTER, instLambda((lhs, inst) -> {
                        checkEquality(LOG, uri("7"), lhs.vid(null), true);
                        checkEquality(LOG, uri("g:V/7"), uri(lhs.vid()), true);
                        return uri("//0");
                    })), null),
                    REFERENCER, new AddressReferencer(rec(REWRITE, instLambda((lhs, inst) -> {
                        final Rec part = lhs.asRec();
                        checkEquality(LOG, uri("g:V/1"), part.atDirect(SOURCE), true);
                        checkEquality(LOG, uri("//0:::g:V/7"), part.atDirect(TARGET), true);
                        checkEquality(LOG, uri("7"), part.atDirect(KEY), true);
                        return code(List.of(instB(START_INST_TID, lst(part.<Obj>atDirect(OBJ)))));
                    })), null)).jvm(), null);
            final Rec value = rec("name", uri("marko"));
            final Obj source = value.clone().selfVID(f("g:V/1"));
            final Code program = structure.lower(source, noobj());
            checkEquality(LOG, value, program.insts().getFirst().arg(0), true);
            checkEquality(LOG, noobj(), program.insts().getFirst().arg(0).hasVID()
                    ? uri(program.insts().getFirst().arg(0).vid()) : noobj(), true);
            checkEquality(LOG, uri("g:V/1"), uri(source.vid()), true);
            final BasicStructureCompiler other = new BasicStructureCompiler();
            checkEquality(LOG, uri("1"), other.atDirect(PARTITIONER).asRec()
                    .atDirect(PROJECTION).asInst().apply(source), true);
            return noobj();
        });
    }

    @Test
    void testStructureWriteLowersThroughTheMountedRoute() {
        Machine.Helper.evalAt(Machine.current(), () -> {
            final memSpace space = memSpace.of(rec(PATTERN, uri("/struct_stage/#"), ROUTE, rec(
                                                       uri("/struct_stage/remote"), instB(HASH_INST_TID, lst(uri("//0/struct_stage/remote"))))),
                                               f("::mem/space/struct_stage"));
            try {
                final BasicStructureCompiler structure = new BasicStructureCompiler();
                final Obj value = rec("name", uri("marko"));
                final Code remote = structure.lower(value.clone().selfVID(f("/struct_stage/remote/marko")), noobj());
                checkEquality(LOG, uri("//0/struct_stage/remote/marko?hop=0"),
                              remote.insts().getLast().arg(0), true);
                final Obj local = value.clone().selfVID(f("/struct_stage/local/marko"));
                final Code write = structure.lower(local, noobj());
                checkEquality(LOG, noobj(), Machine.read(local.vid()), true);
                Machine.evaluate(write);
                checkEquality(LOG, local, Machine.read(local.vid()), true);
            } finally {
                space.close();
            }
            return noobj();
        });
    }

    /**
     * A MOVE TO AN UNREACHABLE AUTHORITY IS AN ERROR, NOT A NO-OP. {@code move(<~::authority::>)} is a scatter: the
     * compiler cuts it into {@code cut(<~::authority::>, |tail|)}, which ships the tail through {@code eval(<origin>)}.
     * With no peer connected there, the eval bound to nothing, the NATIVE eval ran the shipped program locally, and the
     * authority disappeared — {@code 1.move(//abc)} answered {@code 1}, exactly as if it had moved. Both the cut and
     * the binding now refuse: a machine is a place you reach, and "not reachable" is a failure with a name, not a
     * silent local answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.move(//abc)                                 % <ERROR>",
            // the authority is dropped and the PATH is shipped, so with no peer this used to run locally: the
            // pathless form was received at the local root and answered the lhs, this one looked like `move(/a)` at home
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
