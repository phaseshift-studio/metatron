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

package studio.phaseshift.metatron.isa.m.mach.type.compiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.memory.BasicMemory;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.*;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.FirstFindSelector;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.GenericBinder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.ScoringResolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.SpecificitySelector;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmProcessor;
import studio.phaseshift.metatron.isa.m.mach.type.processor.RawComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.SingleComputer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.BasicDecider;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.TypeGraph;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import static studio.phaseshift.metatron.isa.m.mach.type.processor.monad.BasicStatefulMonad.statefulMonad;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.CACHE;
import static studio.phaseshift.metatron.Tokens.CODE_TID;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_TRUE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * EVERY MACHINE OWNS ITS COMPILER (Marko, 2026-11-10). push gives the child a deep clone of its parent's compiler,
 * stages and all: the child compiles as its parent did at the push, a write under the child's {@code ~::compiler}
 * stays the child's, and a write the parent makes after the push stays the parent's.
 */
public class CompilerTest extends AbstractMetatronTest {

    @Test
    void testExecutableListSlotsKeepTheirBoundFunctions() {
        final var compiler = Machine.current().compiler().process();
        final Code parsed = Machine.parse("-<[plus(1),mult(2)]").asCode();
        final Code rewritten = compiler.rewriter().apply(parsed);
        final Code compiled = compiler.typer().apply(compiler.resolver().apply(T(INT_TID), rewritten));
        final Inst split = compiled.insts().getFirst();
        assertEquals(List.of(true, true),
                split.arg(0).lstValue().stream().map(slot -> slot.asCall().isResolved(true)).toList());
        assertEquals(lst(jnt(4), jnt(6)), Machine.evaluate(jnt(3), compiled));
    }

    @Test
    void testExecutableRelationEndsKeepTheirBoundFunctions() {
        final var compiler = Machine.current().compiler().process();
        final Code parsed = Machine.parse("-<(>>0 => >>1)").asCode();
        final Code rewritten = compiler.rewriter().apply(parsed);
        final Code compiled = compiler.typer().apply(compiler.resolver().apply(T(LST_TID), rewritten));
        final var ends = compiled.insts().getFirst().arg(0).asRel();
        assertTrue(ends.firstDirect().isResolved(true));
        assertTrue(ends.secondDirect().isResolved(true));
        assertEquals(ObjmtronSerializer.parse("(2=>3)"), Machine.evaluate(lst(jnt(2), jnt(3)), compiled));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "-<[dom()] % [17]",
            "-<(dom()=>42) % (17=>42)"
    })
    void testExecutableSlotsCanUseReceiverInstructions(final String source, final String expected) {
        final var compiler = Machine.current().compiler().process();
        final Inst local = instC(DOM_INST_TID.dom(REL_TID).rng(INT_TID), lst(), (lhs, inst) -> jnt(17));
        final Obj input = rel(uri(DOM_INST_TID), auto_(local).tryToInst());
        final Code rewritten = compiler.rewriter().apply(Machine.parse(source).asCode());
        final Code compiled = compiler.typer().apply(compiler.resolver().apply(T(REL_TID), rewritten));
        checkEquality(LOG, ObjmtronSerializer.parse(expected), Machine.evaluate(input, compiled), true);
    }

    @Test
    void testPreparedBodyReadsTheCurrentBindingAndInput() {
        final Inst body = Machine.parse("inst(){ bodyCounter -> (*bodyCounter + 1)..*lhs }").asCall().insts().getFirst();
        Machine.write("bodyCounter", jnt(0));
        Processor.Helper.withPreparedArguments(() -> {
            final Obj first = rel(jnt(1), jnt(2));
            final Obj second = rel(jnt(3), jnt(4));
            checkEquality(LOG, first, body.apply(first), true);
            checkEquality(LOG, jnt(1), Machine.read("bodyCounter"), true);
            Machine.write("bodyCounter", jnt(41));
            checkEquality(LOG, second, body.apply(second), true);
            checkEquality(LOG, jnt(42), Machine.read("bodyCounter"), true);
            return noobj();
        });
    }

    @Test
    void testPreparedBodyAlternatesReceiverTypes() {
        final Inst body = Machine.parse("inst(){ plus(1).plus(2) }").asCall().insts().getFirst();
        final Obj stringResult = body.apply(str("a"));
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(5), body.apply(jnt(2)), true);
            checkEquality(LOG, stringResult, body.apply(str("a")), true);
            checkEquality(LOG, jnt(7), body.apply(jnt(4)), true);
            return noobj();
        });
    }

    @Test
    void testPreparedBodySurvivesABindingChangeDuringCompilation() {
        final fURI address = f("bodyChanging");
        final Inst body = Machine.parse("inst(){ *bodyChanging.plus(*bodyChanging) }").asCall().insts().getFirst();
        Machine.write(address, jnt(5));
        final Analyzer writer = new BasicAnalyzer() {
            private boolean written;

            @Override
            public Analyzer incr(final fURI probe, final long delta) {
                // Reproduce a root-frame write between checking eligibility and resolving the read.
                if (!this.written && probe.equals(f("process/rewrite/passes"))) {
                    this.written = true;
                    Machine.write(address, str("a"));
                }
                return super.incr(probe, delta);
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            final Obj first = ScopedValue.where(Rewriter.Helper.ANALYZER, writer).call(() -> body.apply(jnt(1)));
            checkEquality(LOG, str("aa"), first, true);
            Machine.write(address, jnt(6));
            checkEquality(LOG, jnt(12), body.apply(jnt(1)), true);
            return noobj();
        });
    }

    @Test
    void testPreparedBodyDispatchesOnWhatANameCurrentlyHolds() {
        final Inst body = Machine.parse("inst(){ *bodyValue.plus(*bodyValue) }").asCall().insts().getFirst();
        Processor.Helper.withPreparedArguments(() -> {
            Machine.write("bodyValue", jnt(5));
            checkEquality(LOG, jnt(10), body.apply(jnt(1)), true);
            Machine.write("bodyValue", str("a"));
            checkEquality(LOG, str("aa"), body.apply(jnt(1)), true);
            return noobj();
        });
    }

    @Test
    void testBodyUsesTheCurrentRewriter() {
        final Inst body = Machine.parse("inst(){ plus(1).mult(2) }").asCall().insts().getFirst();
        final ProcessCompiler compiler = Machine.current().compiler().process();
        final Rewriter original = compiler.rewriter();
        final Code constant = MCode.code(Machine.parse("start(17)").asCall());
        final Rewriter replacement = new FixPointRewriter() {
            @Override
            public Code apply(final Obj code) {
                return code.asCode().insts().size() == 3 ? constant : super.apply(code);
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(6), body.apply(jnt(2)), true);
            try {
                compiler.at("rewriter", replacement, Poly.MUTABLE);
                checkEquality(LOG, jnt(17), body.apply(jnt(2)), true);
            } finally {
                compiler.at("rewriter", original, Poly.MUTABLE);
            }
            return noobj();
        });
    }

    @Test
    void testAnOmittedComputedDefaultKeepsBodyCompilationLive() {
        final Inst candidate = instC(PLUS_INST_TID.dom(REL_TID).rng(INT_TID),
                lst(T(INT_TID), Machine.parse("*bodyDefault")), (lhs, inst) -> inst.arg(1));
        final Inst body = Machine.parse("inst(){ plus(1).mult(2) }").asCall().insts().getFirst();
        final InstSet instructions = Machine.current().instset();
        instructions.write(PLUS_INST_TID, candidate);
        try {
            assertTrue(Machine.read(PLUS_INST_TID).stream().anyMatch(obj -> obj.tid().equals(candidate.tid())));
            final Analyzer compiler = Machine.current().compiler().analyzer();
            Processor.Helper.withPreparedArguments(() -> {
                Machine.write("bodyDefault", jnt(7));
                checkEquality(LOG, jnt(7), candidate.arg(1).apply(jnt(0)), true);
                checkEquality(LOG, jnt(6), body.apply(jnt(2)), true);
                final long first = compiler.analysis().atDirect(ProcessCompiler.CODE_COUNT).intValue();
                Machine.write("bodyDefault", jnt(9));
                checkEquality(LOG, jnt(12), body.apply(jnt(5)), true);
                assertTrue(compiler.analysis().atDirect(ProcessCompiler.CODE_COUNT).intValue() > first);
                checkEquality(LOG, jnt(9), candidate.arg(1).apply(jnt(0)), true);
                return noobj();
            });
        } finally {
            instructions.write(candidate.tid(), noobj());
        }
    }

    @Test
    void testBodyUsesTheActiveMemory() {
        final Machine machine = Machine.current();
        final Memory original = machine.memory();
        final fURI name = f("bodySource");
        final Inst body = Machine.parse("inst(){ *bodySource.plus(*bodySource) }").asCall().insts().getFirst();
        Machine.write(name, jnt(5));
        final Memory replacement = new BasicMemory() {
            @Override
            public Obj read(final fURI address) {
                return name.equals(address) ? str("a") : original.read(address);
            }

            @Override
            public Rec stackBaseFrame() {
                return original.stackBaseFrame();
            }

            @Override
            public TypeGraph typeGraph() {
                return original.typeGraph();
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(10), body.apply(jnt(1)), true);
            try {
                machine.memory(replacement);
                checkEquality(LOG, str("aa"), body.apply(jnt(1)), true);
            } finally {
                machine.memory(original);
            }
            return noobj();
        });
    }

    /**
     * THE PLAN IS REUSED ON THE NEXT INPUT: the second row reads a bound name and the lhs through local steps
     * with no operator another instruction set overloads, so a later test's staged declarations (such as math's
     * plus contracts) cannot make the local plan decline it and mint a swarm computer on each application.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "inst(){ plus(1).mult(2) } % 6 % 12",
            "inst(){ bodyPrepared -> *bodyPrepared..*lhs } % 2 % 5"
    })
    void testBodyReusesItsPlan(final String source, final long first, final long second) {
        final Inst body = Machine.parse(source).asCall().insts().getFirst();
        Machine.write("bodyPrepared", jnt(0));
        final Analyzer rewrites = new BasicAnalyzer();
        final Analyzer compiler = Machine.current().compiler().analyzer();
        final fURI passes = f("process/rewrite/passes");
        ScopedValue.where(Rewriter.Helper.ANALYZER, rewrites).call(() -> Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(first), body.apply(jnt(2)), true);
            final long preparations = rewrites.analysis().atDirect(passes).intValue();
            final long compilations = compiler.analysis().atDirect(ProcessCompiler.CODE_COUNT).orElse(jnt(0)).intValue();
            assertTrue(preparations > 0);
            final Analyzer processor = Machine.current().processor().analyzer();
            final fURI swarm = f("computer/swarm_computer/count");
            final long minted = processor.analysis().at(swarm).orElse(jnt(0)).intValue();
            checkEquality(LOG, jnt(second), body.apply(jnt(5)), true);
            assertEquals(minted, processor.analysis().at(swarm).orElse(jnt(0)).intValue());
            assertEquals(preparations, rewrites.analysis().atDirect(passes).intValue());
            assertEquals(compilations, compiler.analysis().atDirect(ProcessCompiler.CODE_COUNT).orElse(jnt(0)).intValue());
            return noobj();
        }));
    }

    @Test
    void testPreparedArgumentsFollowSelectorReplacement() {
        final var resolver = Machine.current().compiler().process().resolver();
        final Selector original = resolver.selector();
        final Inst dom = Machine.parse("dom()").asCall().insts().getFirst();
        final Obj input = rel(jnt(2), jnt(3));
        final var replacement = new FirstFindSelector() {
            @Override
            public Inst apply(final Obj lhs, final Inst user, final Binder binder) {
                return instC(DOM_INST_TID.dom(REL_TID).rng(INT_TID), lst(), (value, inst) -> jnt(17));
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(2), Processor.Helper.applyArgumentElement(input, dom), true);
            try {
                resolver.at("selector", replacement, Poly.MUTABLE);
                checkEquality(LOG, jnt(17), Processor.Helper.applyArgumentElement(input, dom), true);
            } finally {
                resolver.at("selector", original, Poly.MUTABLE);
            }
            return noobj();
        });
    }

    @Test
    void testUnresolvedRelationEndReusesItsSelectionAcrossLists() {
        final Obj end = Machine.parse(">>1").asCall().insts().getFirst();
        final Analyzer profile = new BasicAnalyzer();
        final var selections = f("resolve/inst_resolve/count");
        Processor.Helper.withPreparedArguments(() -> {
            final Obj first;
            Analyzer.PROFILE.set(profile);
            try {
                first = Processor.Helper.applyArgumentElement(lst(jnt(2), jnt(3)), end);
            } finally {
                Analyzer.PROFILE.remove();
            }
            assertEquals(jnt(3), first);
            final long afterFirst = profile.analysis().at(selections).intValue();
            assertFalse(afterFirst == 0, "the first list selects the executable relation end");

            final Obj second;
            Analyzer.PROFILE.set(profile);
            try {
                second = Processor.Helper.applyArgumentElement(lst(jnt(5), jnt(7)), end);
            } finally {
                Analyzer.PROFILE.remove();
            }
            assertEquals(jnt(7), second);
            assertEquals(afterFirst, profile.analysis().at(selections).intValue(),
                    "a compatible list reuses the selection");
            return noobj();
        });
    }

    @Test
    void testUnresolvedCallReusesItsSelectionForInputsOfOneType() {
        final Inst split = Machine.parse("split()").asCall().insts().getFirst();
        final List<Obj> inputs = List.of(rel(jnt(1), jnt(2)), uri("a"), rel(str("a"), str("b")), uri("b"));
        final List<Obj> fresh = inputs.stream().map(input -> Processor.Helper.apply(input, split)).toList();
        final Analyzer profile = new BasicAnalyzer();
        final var selections = f("resolve/inst_resolve/count");
        Processor.Helper.withPreparedArguments(() -> {
            final List<Long> counts = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                final Obj answer;
                Analyzer.PROFILE.set(profile);
                try {
                    answer = Processor.Helper.apply(inputs.get(i), split);
                } finally {
                    Analyzer.PROFILE.remove();
                }
                checkEquality(LOG, fresh.get(i), answer, true);
                counts.add(profile.analysis().at(selections).intValue());
            }
            assertNotEquals(0L, counts.get(0), "a relation selects split: " + counts);
            assertNotEquals(counts.get(0), counts.get(1), "a uri selects split again: " + counts);
            assertEquals(counts.get(1), counts.get(3), "later inputs of either type reuse its selection: " + counts);
            return noobj();
        });
    }

    @Test
    void testCallWithAStructuralCandidateSelectsForEachInput() {
        final Inst merge = Machine.parse("merge([=>])").asCall().insts().getFirst();
        final List<Obj> inputs = List.of(rel(jnt(1), jnt(2)), rel(jnt(3), jnt(4)), rel(jnt(5), jnt(6)));
        final List<Obj> fresh = inputs.stream().map(input -> Processor.Helper.apply(input, merge)).toList();
        final Analyzer profile = new BasicAnalyzer();
        final var selections = f("resolve/inst_resolve/count");
        Processor.Helper.withPreparedArguments(() -> {
            final List<Long> counts = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                final Obj answer;
                Analyzer.PROFILE.set(profile);
                try {
                    answer = Processor.Helper.apply(inputs.get(i), merge);
                } finally {
                    Analyzer.PROFILE.remove();
                }
                checkEquality(LOG, fresh.get(i), answer, true);
                counts.add(profile.analysis().at(selections).intValue());
            }
            assertNotEquals(counts.get(1), counts.get(2), "merge's lst[A] domain keeps selecting per input: " + counts);
            return noobj();
        });
    }

    @Test
    void testReusedSelectionLeavesReceiverInstructionsToTheReceiver() {
        final Inst dom = Machine.parse("dom()").asCall().insts().getFirst();
        final Inst local = instC(DOM_INST_TID.dom(REL_TID).rng(INT_TID), lst(), (lhs, inst) -> jnt(17));
        final Obj receiver = rel(uri(DOM_INST_TID), auto_(local).tryToInst());
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(2), Processor.Helper.apply(rel(jnt(2), jnt(3)), dom), true);
            checkEquality(LOG, jnt(17), Processor.Helper.apply(receiver, dom), true);
            return noobj();
        });
    }

    private static <O extends Obj> O markLookupKey(final List<String> reads, final Obj key, final O value) {
        reads.add(key.uriValue().toString());
        assertNull(key.vid(), "a later lookup must receive a fresh, unaddressed key");
        key.selfVID(f("/test/read_key"));
        return value;
    }

    @Test
    void testCompilerFieldKeysArePrivateToEachRead() {
        final List<String> reads = new ArrayList<>();
        final var compiler = new BasicCompiler() {
            @Override
            public <O extends Obj> O atDirect(final Obj key) {
                return markLookupKey(reads, key, super.atDirect(key));
            }
        };
        final var process = new BasicProcessCompiler() {
            @Override
            public <O extends Obj> O atDirect(final Obj key) {
                return markLookupKey(reads, key, super.atDirect(key));
            }
        };
        final var resolver = new ScoringResolver() {
            @Override
            public <O extends Obj> O at(final Obj key) {
                return markLookupKey(reads, key, super.at(key));
            }
        };
        reads.clear(); // Only the accessor calls below are measured.
        assertSame(compiler.process(), compiler.process());
        assertSame(process.resolver(), process.resolver());
        assertSame(process.rewriter(), process.rewriter());
        assertSame(process.typer(), process.typer());
        assertSame(resolver.selector(), resolver.selector());
        assertSame(resolver.binder(), resolver.binder());
        assertEquals(List.of("process", "process", "resolver", "resolver", "rewriter", "rewriter",
                "typer", "typer", "selector", "selector", "binder", "binder"), reads);
    }

    @Test
    void testReusedSelectionFollowsBinderReplacement() {
        final var resolver = Machine.current().compiler().process().resolver();
        final Binder original = resolver.binder();
        final Inst plus = Machine.parse("plus(1)").asCall().insts().getFirst();
        final AtomicInteger bindings = new AtomicInteger();
        final Binder replacement = new GenericBinder() {
            @Override
            public List<Inst> apply(final Obj lhs, final List<Inst> users, final List<Inst> candidates) {
                bindings.incrementAndGet();
                return super.apply(lhs, users, candidates);
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(3), plus.apply(jnt(2)), true);
            try {
                resolver.at("binder", replacement, Poly.MUTABLE);
                final int before = bindings.get();
                checkEquality(LOG, jnt(4), plus.apply(jnt(3)), true);
                assertTrue(bindings.get() > before, "the next input must use the replacement binder");
            } finally {
                resolver.at("binder", original, Poly.MUTABLE);
            }
            return noobj();
        });
    }

    @Test
    void testReusedSelectionFollowsSelectorReplacement() {
        final var resolver = Machine.current().compiler().process().resolver();
        final Selector original = resolver.selector();
        final Inst dom = Machine.parse("dom()").asCall().insts().getFirst();
        final Obj input = rel(jnt(2), jnt(3));
        final var replacement = new FirstFindSelector() {
            @Override
            public Inst apply(final Obj lhs, final Inst user, final Binder binder) {
                return instC(DOM_INST_TID.dom(REL_TID).rng(INT_TID), lst(), (value, inst) -> jnt(17));
            }
        };
        Processor.Helper.withPreparedArguments(() -> {
            checkEquality(LOG, jnt(2), Processor.Helper.apply(input, dom), true);
            try {
                resolver.at("selector", replacement, Poly.MUTABLE);
                checkEquality(LOG, jnt(17), Processor.Helper.apply(input, dom), true);
            } finally {
                resolver.at("selector", original, Poly.MUTABLE);
            }
            return noobj();
        });
    }

    /**
     * A STREAM OF MONOS A CONTRACT'S RANGE TYPES BINDS THE STEP AFTER IT (Marko, 2026-12-28: "it needs to compile to a
     * set instruction"): each >> after a uri's >> meets the uris it returns, uri{*}, and binds uri's own rshift while it
     * compiles, so no step selects a contract per uri when it runs. A step after a read, typed by what the read holds now
     * or by nothing, is still left to run time.
     */
    @Test
    void testAStreamOfMonosARangeTypesBindsTheStepAfterIt() {
        final List<Inst> shifts = Machine.compile("start(/a).rshift().rshift().rshift()").asCode().insts();
        assertEquals(4, shifts.size(), () -> "start and three steps: " + shifts);
        for (final Inst step : shifts.subList(1, 4)) {
            assertTrue(step.hasf(), () -> "each >> is bound: " + shifts);
            assertEquals(URI_TID, step.tid().dom(), () -> "each >> is uri's own: " + shifts);
        }
        final List<Inst> read = Machine.compile("*compiler_test_unwritten.rshift().rshift()").asCode().insts();
        assertFalse(read.get(1).hasf(), () -> "a step after an unread stream waits for its objs: " + read);
        // a read typed by the data it holds now (uris) is no declared range, nor is the range of a step that hands on the
        // type it met (dedup's A{*}), so the step after either waits for its objs
        Machine.evaluate("/compiler_test_uris -> {<a/b>,<c/d>}");
        final List<Inst> uris = Machine.compile("*/compiler_test_uris.rshift()").asCode().insts();
        assertFalse(uris.get(1).hasf(), () -> "a step after a read of uris waits for its objs: " + uris);
        final List<Inst> handed = Machine.compile("*/compiler_test_uris.dedup().rshift()").asCode().insts();
        assertFalse(handed.get(2).hasf(), () -> "a step after a step that hands the read's type on waits too: " + handed);
    }

    /**
     * ... AND A READ PAST A DECLARED RANGE IS NONE EITHER (review, 2026-12-28): the >> before the read is bound, as its
     * range is uri's own, and the step after the uris the address holds now waits for its objs. Each row: a read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"from", "at"})
    void testAReadPastADeclaredRangeIsNoDeclaredRange(final String reading) {
        Machine.evaluate("/compiler_test_uris -> {<a/b>,<c/d>}");
        final List<Inst> past = Machine.compile("start(/a).rshift()." + reading + "(/compiler_test_uris).rshift()").asCode().insts();
        assertTrue(past.get(1).hasf(), () -> "the >> before the read is bound: " + past);
        assertFalse(past.get(3).hasf(), () -> "a step after a read past a declared range waits for its objs: " + past);
    }

    /**
     * A STEP IS LEFT FOR RUN TIME ONCE (review, 2026-12-28): a backward run is typed by what the step's converse returns
     * (Resolver.Helper.resolveCode), and a failure there, past the step's binding, left the bound step in the code and
     * added it again as written, two instructions at one position, where Code.nextInst finds an instruction by its
     * number. Here the selector binds int plus's converse, minus, to a read of a machine no peer is connected to, which
     * Network.Helper.atPeer refuses as it binds it.
     */
    @Test
    void testAStepWhoseConverseIsRefusedIsLeftForRunTimeOnce() {
        final var resolver = Machine.current().compiler().process().resolver();
        final Selector original = resolver.selector();
        final var refusing = new FirstFindSelector() {
            @Override
            public Inst apply(final Obj lhs, final Inst user, final Binder binder) {
                return MINUS_INST_TID.equals(user.tid().basePath())
                        ? instC(FROM_INST_TID, lst(uri("//nopeer/x")), (value, inst) -> noobj())
                        : original.apply(lhs, user, binder);
            }
        };
        try {
            resolver.at("selector", refusing, Poly.MUTABLE);
            final Code compiled = resolver.apply(noobj(), ObjmtronSerializer.parse("5.{-1}plus(2)").asCode());
            checkEquality(LOG, jnt(2), jnt(compiled.insts().size()), true);
            checkEquality(LOG, bool(true), bool(Resolver.Helper.isNumbered(compiled)), true);
        } finally {
            resolver.at("selector", original, Poly.MUTABLE);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[(1=>2),('a'=>'b'),(3=>4)]>-.-<[dom(),rng()]   % {[1,2],['a','b'],[3,4]}",
            "[(1=>2),<a>,(3=>4),<b>]>-.split()                % {(1=>2),<a>,(3=>4),<b>}"
    })
    void testStreamOfUntypedInputsSelectsPerType(final String source, final String expected) {
        checkCodeParseApply(LOG, source, expected);
    }

    @Test
    void testUnresolvedExecutableSlotStillUsesItsCurrentInput() {
        final Obj slot = Machine.parse("dom()").asCall().insts().getFirst();
        final Analyzer profile = new BasicAnalyzer();
        final Obj first = ObjmtronSerializer.parse("(1=>2)");
        final Obj second = ObjmtronSerializer.parse("(3=>4)");
        final Obj record = ObjmtronSerializer.parse("[name=>5]");
        final Obj recordAnswer = slot.apply(record);
        final var selections = f("resolve/inst_resolve/count");
        Processor.Helper.withPreparedArguments(() -> {
            Obj firstAnswer;
            Analyzer.PROFILE.set(profile);
            try {
                firstAnswer = Processor.Helper.applyArgumentElement(first, slot);
            } finally {
                Analyzer.PROFILE.remove();
            }
            assertEquals(jnt(1), firstAnswer);
            final long afterFirst = profile.analysis().at(selections).intValue();
            assertFalse(afterFirst == 0, "the first relation selects an instruction");

            Obj secondAnswer;
            Analyzer.PROFILE.set(profile);
            try {
                secondAnswer = Processor.Helper.applyArgumentElement(second, slot);
            } finally {
                Analyzer.PROFILE.remove();
            }
            assertEquals(jnt(3), secondAnswer);
            assertEquals(afterFirst, profile.analysis().at(selections).intValue(),
                    "a compatible relation reuses the selection");
            assertEquals(recordAnswer, Processor.Helper.applyArgumentElement(record, slot));
            return noobj();
        });
    }

    @ParameterizedTest
    @CsvSource(value = {
            "100 % 30  % single_owner",
            "100 % 100 % local",
            "100 % -1  % local",
            "-1  % 30  % local"
    }, delimiter = '%')
    void testSumLatencySelection(final long local, final long remote, final String expected) {
        final Code sum = Parser.Helper.toCode(Machine.parse("sum()"));
        final Rec home = rec("mode", uri("local"), "code", sum, "lanes", lst(), "remote_lanes", jnt(0),
                             "cost", local < 0 ? rec() : rec("latency_ns", jnt(local)));
        final Rec peer = rec("mode", uri("single_owner"), "code", sum, "lanes", lst(), "remote_lanes", jnt(1),
                             "cost", remote < 0 ? rec() : rec("latency_ns", jnt(remote)));
        final Report report = new Report().workload(rec("sum", jnt(1))).objective(rec("min", uri("latency_ns")))
                .candidates(rec("local", home, "east", peer));
        final BasicDecider decider = new BasicDecider();
        checkEquality(LOG, decider.policy(uri("distributed")).apply(report).atDirect("selection/mode"), uri("single_owner"), true);
        final Rec decision = decider.policy(noobj()).apply(report);
        checkEquality(LOG, decision.atDirect("selection/mode"), uri(expected), true);
        checkEquality(LOG, decision.atDirect("selection/code"), sum, true);
        checkEquality(LOG, report.selection(), rec(), true);
    }

    @Test
    void testMonadCodeBeforeAndAfterAttach() {
        final var monad = statefulMonad(jnt(4));
        assertEquals(List.of(noobj()), monad.code().insts());
        final Code attached = MCode.code("plus(2).mult(3)");
        monad.attach(attached);
        assertSame(attached, monad.code());
    }

    @Test
    void testRawComputerRunsOnTheCallingThreadAndCanRunAsync() throws Exception {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Code code = compiler.apply(str("start(2).plus(3).mult(4)"));
        final ComputerPlan plan = compiler.plan(code);
        assertEquals(ComputerPlan.RAW, plan);
        final var inline = assertInstanceOf(RawComputer.class, machine.processor().apply(code, plan));
        checkEquality(LOG, jnt(20), inline.apply(noobj()), true);
        checkEquality(LOG, jnt(20), inline.await(0), true);
        assertNull(inline.javaThread());
        final var async = assertInstanceOf(RawComputer.class, machine.processor().apply(code, plan));
        checkEquality(LOG, jnt(20), async.applyAsync(noobj()).get(), true);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"RAW % false", "RAW % true", "SINGLE % true"})
    void testComputersContinueFromCodeResults(final ComputerPlan plan, final boolean continueChain) {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Code cast = compiler.typer().apply(compiler.resolver().apply(T(LST_TID), Parser.Helper.toCode(Machine.parse("as(code::T)"))));
        final Code add = compiler.typer().apply(compiler.resolver().apply(T(INT_TID), Parser.Helper.toCode(Machine.parse("plus(1)"))));
        final Code chain = continueChain
                ? MCode.code(List.of(cast.insts().getFirst(), add.insts().getFirst().selfVID(f(1)).asInst()))
                : cast;
        final Obj input = lst(jnt(42));
        final Obj swarm = machine.processor().apply(chain).apply(input);
        checkEquality(LOG, jnt(continueChain ? 43 : 42), swarm, true);
        checkEquality(LOG, swarm, machine.processor().apply(chain, plan).apply(input), true);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"{2,7} % {3,8}", "{2}7 % {2}8"})
    void testRawComputerContinuesFromMultipleValues(final String output, final String expected) {
        final Obj values = Machine.parse(output);
        final AtomicInteger calls = new AtomicInteger();
        final Inst emit = instC(f("emit").dom(INT_TID).rng(INT_TID.maybeSome()), lst(), (lhs, inst) -> {
            calls.incrementAndGet();
            return values;
        }).selfVID(f(0)).asInst();
        final var compiler = Machine.current().compiler().process();
        final Code add = compiler.prepareArgument(Parser.Helper.toCode(Machine.parse("plus(1)")), jnt(0));
        final Code code = MCode.code(List.of(emit, add.insts().getFirst().clone().selfVID(f(1)).asInst()));
        checkEquality(LOG, Machine.parse(expected), RawComputer.applyLocal(code, jnt(1)), true);
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void testRawBodyHonorsSwarmStopAndFailHalt(final boolean stop) {
        final Machine machine = Machine.current().push(f("~::continuation::"));
        try {
            final AtomicInteger emitted = new AtomicInteger();
            final AtomicInteger visited = new AtomicInteger();
            final Obj values = Machine.parse("{1,2,3}");
            final Obj failed = Machine.parse("fail::['failed']");
            final Inst emit = instC(f("emit").dom(INT_TID).rng(INT_TID.maybeSome()), lst(), (lhs, inst) -> {
                emitted.incrementAndGet();
                return values;
            }).selfVID(f(1)).asInst();
            final AtomicReference<BasicSwarmComputer> running = new AtomicReference<>();
            final Processor original = machine.processor();
            machine.processor(new BasicSwarmProcessor(mutableMap(), original.tid(), original.vid()) {
                @Override
                public BasicSwarmComputer apply(final Code code) {
                    final BasicSwarmComputer computer = super.apply(code);
                    if (code.insts().contains(emit)) running.set(computer);
                    return computer;
                }
            });
            machine.processor().at(f("tracer/fail/halt"), jnt(0), Poly.MUTABLE);
            final Inst visit = instC(f("visit").dom(INT_TID).rng(INT_TID), lst(), (lhs, inst) -> {
                visited.incrementAndGet();
                if (stop) running.get().stop();
                return stop ? lhs : failed;
            }).selfVID(f(2)).asInst();
            final Code body = MCode.code(List.of(emit, visit));
            final Obj ordinary = machine.processor().apply(body).apply(jnt(1));
            assertEquals(1, visited.get());
            emitted.set(0);
            visited.set(0);
            final Obj result = RawComputer.applyLocal(body, jnt(1));
            if (stop) {
                for (final Obj answer : List.of(ordinary, result)) {
                    assertTrue(answer.isFail());
                    assertTrue(answer.toString().toLowerCase(java.util.Locale.ROOT).contains("machine interrupted"));
                }
            } else {
                checkEquality(LOG, ordinary, result, true);
                assertTrue(result.toString().contains("fail count forcing machine halt"));
            }
            assertEquals(1, emitted.get());
            assertEquals(1, visited.get());
        } finally {
            machine.pop();
        }
    }

    @Test
    void testSingleComputerPassesMonadStateAndSwarmKeepsBarriers() {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Code resolved = compiler.typer().apply(compiler.resolver().apply(jnt(9).type(), MCode.code("loop().plus(3)")));
        final ComputerPlan single = compiler.plan(resolved);
        assertEquals(ComputerPlan.SINGLE, single);
        final var computer = assertInstanceOf(SingleComputer.class, machine.processor().apply(resolved, single));
        final var start = statefulMonad(jnt(9), resolved.codeValue().getFirst(), rec("loop", lst(jnt(4))), resolved);
        checkEquality(LOG, jnt(7), computer.apply(start), true);

        final Code gathered = compiler.apply(str("{1,2,3}.count()"));
        final ComputerPlan swarm = compiler.plan(gathered);
        assertEquals(ComputerPlan.SWARM, swarm);
        assertInstanceOf(BasicSwarmComputer.class, machine.processor().apply(gathered, swarm));
        checkEquality(LOG, jnt(3), Machine.evaluate("{1,2,3}.count()"), true);
    }

    /**
     * WHAT A FILTER BY A TYPE PASSES IS OF THAT TYPE (Marko, 2026-12-26: "isa(T) forces isa's rng to be T{?}"): the step
     * after ?T resolves against the meet of what came in and T (Type.Helper.meet), so of a rec's overload and a pet's, the
     * call after a filter by pet is the pet's. It was the rec's, the filter's own range, which the pet passes at run time.
     * The step is bound when the code compiles and not dispatched again at run time, so what it is bound to holds every
     * value the filter passes: a filter by a union passes what came in as it came, as a value passes it as whichever
     * member's predicates it satisfies.
     */
    @ParameterizedTest
    @TestData(value = {
            "pet -> rec::T[?[name=>str::T]]@pet",
            "car -> rec::T[?[make=>str::T]]@car",
            "puppy -> pet::T[?[age=>int::T]]@puppy",
            "animal -> #::T[union(pet::T,car::T)]@animal",
            "ride -> #::T[union(puppy::T,car::T)]@ride",
            "describe?dom=rec -> |inst?str<=rec(){ 'a rec' }",
            "describe?dom=pet -> |inst?str<=pet(){ 'a pet' }",
            "describe?dom=puppy -> |inst?str<=puppy(){ 'a puppy' }"})
    @CsvSource(delimiter = '%', value = {
            // the code % its answer
            "[name=>'rex'].describe()                          % \"a rec\"",   // a rec is described as a rec ...
            "[name=>'rex'].?pet::T.describe()                  % \"a pet\"",   // ... and a rec filtered by pet as a pet
            "pet::[name=>'rex'].?pet::T.describe()             % \"a pet\"",   // a pet filtered by pet stays a pet
            "pet::[name=>'rex'].?rec::T.describe()             % \"a pet\"",   // ... and so does a pet filtered by rec
            "[name=>'rex'].{2}isa(pet::T).describe()           % \"a pet\"",   // each run of a spanned filter is a pet's
            "{[name=>'rex'],[make=>'vw']}.?pet::T.describe()   % \"a pet\"",   // the member that is no pet is filtered out
            "[name=>'rex'].?animal::T.describe()               % \"a rec\"",   // a filter by a union passes what came in ...
            "pet::[name=>'rex',make=>'vw'].?ride::T.describe() % \"a pet\""})  // ... a pet passes ride as a car, no puppy
    void testTheStepAfterAFilterByATypeIsBoundToThatType(final String code, final String answer) {
        checkEquality(LOG, bool(true), bool(Machine.current().compiler().process().apply(str(code)).isResolved(true)), true);
        checkCodeParseApply(LOG, code, answer);
    }

    /**
     * A CALL ON A SUM OF TYPES BINDS AT THEIR LCD WHERE EVERY MEMBER RESOLVES IT ALIKE (Marko, 2026-12-26: rule (i)
     * guards the lcd): a stream of a pet and a car is typed by the sum of their types, as a read under a union's
     * declaration is, and a call taken an obj at a time meets their lcd, rec. Where a member resolves it to an overload
     * of its own, the call is left for run time, where each obj takes its own: rec's overload, or the one of any obj,
     * never stands in for the pet's, nor after a filter every member passes (Type.Helper.meet keeps the sum), while a
     * filter one member passes alone narrows the stream to it. A gather (count) takes the stream whole and binds against
     * the sum.
     */
    @ParameterizedTest
    @TestData(value = {
            "pet -> rec::T[?[name=>str::T]]@pet",
            "car -> rec::T[?[make=>str::T]]@car",
            "describe?dom=# -> |inst?str<=#(){ 'an obj' }",
            "describe?dom=rec -> |inst?str<=rec(){ 'a rec' }",
            "describe?dom=pet -> |inst?str<=pet(){ 'a pet' }"})
    @CsvSource(delimiter = '%', value = {
            // the code % its answer % whether every step is bound when the code compiles
            "{pet::[name=>'rex'],car::[make=>'vw']}.describe() % {\"a pet\",\"a rec\"} % false", // pet's own, the rec one
            "{car::[make=>'vw'],[name=>'rex']}.describe()      % {2}\"a rec\"          % true",  // the rec one for both
            "{pet::[name=>'rex'],car::[make=>'vw']}.count()    % 2                    % true",   // one count for both
            "{pet::[name=>'rex'],car::[make=>'vw']}.?rec::T.describe() % {\"a pet\",\"a rec\"} % false", // filtered, each still
            "{pet::[name=>'rex'],car::[make=>'vw']}.?pet::T.describe() % \"a pet\"          % true"})  // the pet alone passes
    void testACallOnASumOfTypesBindsWhereEveryMemberBindsItAlike(final String code, final String answer, final boolean bound) {
        checkEquality(LOG, bool(bound), bool(Machine.current().compiler().process().apply(str(code)).isResolved(true)), true);
        checkCodeParseApply(LOG, code, answer);
    }

    @Test
    void testScatterUsesSingleComputerWithoutAGather() {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Obj input = lst(jnt(1), jnt(2), jnt(3));
        final Code code = compiler.typer().apply(compiler.resolver().apply(input.type(), MCode.code("rshift().is(eq(2))")));
        assertTrue(code.codeValue().getFirst().isScatter());
        final ComputerPlan plan = compiler.plan(code);
        assertEquals(ComputerPlan.SINGLE, plan, () -> code.codeValue().stream()
                .map(step -> step.tid() + " " + step.form() + " " + step.isPure() + " " + step.hasf()).toList().toString());
        final var computer = assertInstanceOf(SingleComputer.class, machine.processor().apply(code, plan));
        checkEquality(LOG, jnt(2), computer.apply(input), true);
        checkEquality(LOG, jnt(2), machine.processor().apply(code).apply(input), true);

        final Code gathered = compiler.typer().apply(compiler.resolver().apply(input.type(), MCode.code("rshift().count()")));
        assertTrue(gathered.codeValue().getLast().isGather());
        assertEquals(ComputerPlan.SWARM, compiler.plan(gathered));
    }

    @Test
    void testResolvedScalarArgumentUsesTheRawComputerLoop() {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Code parent = compiler.apply(str("start(2).is(plus(1).eq(3))"));
        final Analyzer processor = machine.processor().analyzer();
        final long before = processor.analysis().atDirect(Processor.EVAL_PROBE).orElse(jnt(0)).intValue();
        checkEquality(LOG, jnt(2), machine.processor().apply(parent, compiler.plan(parent)).apply(noobj()), true);
        assertEquals(1L, processor.analysis().atDirect(Processor.EVAL_PROBE).intValue() - before);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "start(2).plus(3) % raw_computer % 5",
            "start(2).loop().plus(3) % single_computer % 3",
            "{1,2,3}.count() % swarm_computer % 3"
    })
    void testComputerMintCountByTid(final String source, final String tidName, final long expected) {
        final Machine machine = Machine.current();
        final var compiler = machine.compiler().process();
        final Code code = compiler.apply(str(source));
        final Analyzer analyzer = machine.processor().analyzer();
        final String probe = "computer/" + tidName + "/count";
        final long before = analyzer.analysis().at(probe).orElse(jnt(0)).intValue();
        final var computer = machine.processor().apply(code, compiler.plan(code));
        assertEquals(tidName, computer.tid().name());
        assertEquals(tidName, Machine.read(f("~::proc/comp").extend(computer.vid().name())).tid().name());
        assertEquals(before + 1L, analyzer.analysis().at(probe).intValue());
        checkEquality(LOG, jnt(expected), computer.apply(noobj()), true);
        assertEquals(before + 1L, analyzer.analysis().at(probe).intValue());
    }

    @Test
    void testIntegerPairPredicateRunsInline() {
        final String mount = "~::mem/space/compiler_predicate";
        Machine.evaluate("memspace::[pattern=></compiler_predicate/#>]@" + mount);
        try {
            Machine.write("/compiler_predicate/p0", Machine.evaluate("[[0,1],[1,4],[0,2],[2,4],[0,3]]"));
            final Analyzer analyzer = Machine.current().compiler().analyzer();
            final fURI counter = ProcessCompiler.CODE_COUNT;
            final long before = analyzer.analysis().atDirect(counter).intValue();
            final Analyzer processor = Machine.current().processor().analyzer();
            final long runs = processor.analysis().atDirect(Processor.EVAL_PROBE).intValue();
            final Obj result = Machine.evaluate("from(</compiler_predicate/+>)>-.is(rshift(0).eq(0)).rshift(1).merge?hop=0([,])");
            final long compilations = analyzer.analysis().atDirect(counter).intValue() - before;
            checkEquality(LOG, lst(jnt(1), jnt(2), jnt(3)), result, true);
            assertEquals(1L, compilations, "compiler calls for the outer expression");
            assertEquals(1L, processor.analysis().atDirect(Processor.EVAL_PROBE).intValue() - runs,
                    "processor runs for the outer expression");
        } finally {
            Machine.write(mount, noobj());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"review/unrelated", "decider/sum/bG9jYWw", "decider/sum/+/bG9jYWw", "decider/sum/YQ/Y"})
    void testUnrelatedProbeDoesNotMeasureExecution(final String key) {
        final Machine machine = Machine.current();
        final Analyzer analyzer = machine.compiler().analyzer();
        final Code code = machine.compiler().apply(Machine.parse("start(2).plus(3)"));
        final Code tagged = code.tid(code.tid().q("latency_probe", key));
        final long before = analyzer.analysis().atDirect(ProcessCompiler.CODE_COUNT).intValue();
        checkEquality(LOG, Machine.evaluate(tagged), jnt(5), true);
        assertEquals(before + 1, analyzer.analysis().atDirect(ProcessCompiler.CODE_COUNT).intValue());
        checkEquality(LOG, machine.processor().apply(tagged).apply(noobj()), jnt(5), true);
        checkEquality(LOG, analyzer.analysis().atDirect(f(key)), noobj(), true);
    }

    @Test
    void testReusedReportRecordsEachSumChoiceWithoutNestingTheReport() {
        final BasicDecider abstains = new BasicDecider(mutableMap(uri("apply"), instLambda((lhs, inst) -> rec())), null);
        final BasicCompiler compiler = new BasicCompiler(mutableMap(uri("decider"), abstains), null);
        final Report report = new Report();
        for (final String read : List.of("/g/a", "/g/b", "/g/c")) {
            compiler.apply(Machine.parse("from(<" + read + ">).sum()"), report);
            checkEquality(LOG, report.reads().jvm().getFirst(), uri(read), true);
            checkEquality(LOG, report.selection().atDirect("choice"), uri("local"), true);
            final Rec answer = report.process().atDirect("decision").asRec().jvm().get(uri(read)).asRec();
            checkEquality(LOG, answer.atDirect("observations"), noobj(), true);
            checkEquality(LOG, answer.atDirect("lanes").lstValue().getFirst().asRec().atDirect("ref"),
                          auto_from_(f(read)).tryToInst(), true);
        }
    }

    @Test
    void testReportPropagatesAcrossReusableStages() {
        final Report report = new Report();
        final StructureCompiler structure = Machine.current().compiler().structure();
        final Obj read = uri("/g/{a,b}");
        final Rewriter rewriter = new FixPointRewriter() {
            @Override
            public Code apply(final Obj source) {
                Report.current().process(rec("run", source));
                structure.apply(read);
                return source.asCode();
            }
        };
        final BasicCompiler compiler = new BasicCompiler(mutableMap(uri("process"),
                new BasicProcessCompiler(mutableMap(uri("rewriter"), rewriter), null)), null);
        final Obj source = ObjmtronSerializer.parse("plus(1)");
        compiler.apply(source, report);
        checkEquality(LOG, report.structure().atDirect("partitioner").asRec().jvm().get(read).asRec().atDirect("parts"),
                      structure.partitioner().apply(read).atDirect("parts"), true);
        checkEquality(LOG, report.process().atDirect("run"), Parser.Helper.toCode(source), true);
        final Report noop = Report.NoopReport.INSTANCE;
        assertSame(noop, Report.current());
        compiler.apply(source);
        checkEquality(LOG, noop.process(), rec(), true);
        checkEquality(LOG, noop.structure(), rec(), true);
        checkEquality(LOG, noop.reads(lst(read)).reads(), lst(), true);
        report.within(() -> {
            assertThrows(IllegalStateException.class, () -> new Report().within(() -> {
                throw new IllegalStateException("leave nested scope");
            }));
            assertSame(report, Report.current());
            return null;
        });
        assertSame(noop, Report.current());
    }

    @Test
    void testRepeatedStageObservationsRetainLazyPartReferences() {
        final Report report = new Report();
        final StructureCompiler structure = Machine.current().compiler().structure();
        final Obj read = uri("/g/{a,b}");
        structure.apply(read, report);
        structure.partitioner().apply(read, report);
        final List<Rec> partitions = report.observations().jvm().stream().map(Obj::asRec)
                .filter(event -> uri("partitioner").equals(event.atDirect("stage"))).toList();
        assertEquals(2, partitions.size());
        for (final Rec event : partitions) {
            checkEquality(LOG, event.atDirect("source"), read, true);
            checkEquality(LOG, event.atDirect("data/part_count"), jnt(2), true);
            final List<Obj> terms = event.atDirect("result/parts").lstValue();
            final List<Obj> refs = event.atDirect("data/references").lstValue();
            for (int i = 0; i < terms.size(); i++) {
                assertTrue(refs.get(i).asInst().isAutoFrom());
                checkEquality(LOG, refs.get(i).asInst().arg(0), terms.get(i), true);
            }
        }
        final Report copy = new Report(report.jvm(), null);
        final int visits = copy.observations().jvm().size();
        structure.partitioner().apply(read, report);
        assertEquals(visits, copy.observations().jvm().size());
        assertEquals(visits + 1, report.observations().jvm().size());
    }

    @Test
    void testOverlappingDecompositionsKeepBothReferencesForEachSharedMember() {
        final Rec groups = rec();
        final Obj left = uri("/left");
        final Obj right = uri("/right");
        final Obj leftRef = auto_from_(left.uriValue()).tryToInst();
        final Obj rightRef = auto_from_(right.uriValue()).tryToInst();
        Report.Decomposition.add(groups, left, leftRef, uri("a"), leftRef);
        Report.Decomposition.add(groups, left, leftRef, uri("b"), leftRef);
        Report.Decomposition.add(groups, right, rightRef, uri("b"), rightRef);
        Report.Decomposition.add(groups, right, rightRef, uri("b"), rightRef);
        Report.Decomposition.add(groups, right, rightRef, uri("c"), rightRef);
        final Rec shared = Report.Decomposition.sharedMembers(groups.jvm().get(left).asRec(), groups.jvm().get(right).asRec());
        checkEquality(LOG, shared, rec("b", rec("left", lst(leftRef), "right", lst(rightRef, rightRef))), true);
    }

    @Test
    void testPartitionCutsPreserveTheWholeDataset() {
        final PartitionReport root = new PartitionReport(f("/data")).category("by_location").coverage("logical_keys", true);
        final PartitionReport left = new PartitionReport(f("//0/data")).category("by_key").coverage("logical_keys", true);
        final PartitionReport right = new PartitionReport(f("//1/data"));
        final PartitionReport a = new PartitionReport(f("//0/data/a"));
        final PartitionReport b = new PartitionReport(f("//0/data/b"));
        root.add(uri("left"), left).add(uri("right"), right);
        left.add(uri("a"), a).add(uri("b"), b);
        checkEquality(LOG, root.cut(1), lst(root), true);
        checkEquality(LOG, root.cut(2), lst(left, right), true);
        checkEquality(LOG, root.cut(3), lst(a, b, right), true);
        checkEquality(LOG, Machine.evaluate(root, Parser.Helper.toCode(Machine.parse("partition_cut(2)"))), lst(left, right), true);
        checkEquality(LOG, root.cut(4), lst(), true);
        left.coverage("logical_keys", false);
        checkEquality(LOG, root.cut(3), lst(), true);
        checkEquality(LOG, root.cut(2).jvm().getFirst().asRec().atDirect("ref"), auto_from_(f("//0/data")).tryToInst(), true);
    }

    @Test
    void testOwnerCutNeedsDistinctPlaces() {
        final PartitionReport root = new PartitionReport(f("/g")).category("by_owner").coverage("placed_terms", true);
        final Obj east = uri("//east");
        for (final String name : List.of("a", "b")) {
            final PartitionReport part = new PartitionReport(null);
            part.add(uri(name), new PartitionReport(f("//east/g/" + name)));
            root.add(east, part.atOwner(east));
        }
        checkEquality(LOG, root.cut(2, uri("by_owner")), lst(), true);
    }

    @Test
    void testDeciderReport() {
        final Rec facts = rec("owners", jnt(2));
        final Rec validation = rec("traversals", lst(uri("a")), "mismatches", rec());
        final Rec candidate = rec("structure", rec(), "code", Parser.Helper.toCode(Machine.parse("start(1).plus(1)")),
                                  "analysis", new BasicAnalyzer().analysis(), "validation", validation,
                                  "cost", rec("setup", rec(), "per_operation", rec("scan", rec("requests", jnt(1)))));
        final Obj pointer = auto_from_(f("/g/shared")).tryToInst();
        candidate.jvm().put(uri("references"), rec("a", pointer, "b", pointer));
        final Report report = new Report().reads(lst(uri("a"))).process(rec("cut", uri("sum")))
                .structure(facts).resources(rec("wire_bytes", jnt(8))).workload(rec("scan", jnt(1)))
                .objective(rec("min", uri("requests"))).candidates(rec("local", candidate, "tied", candidate));
        checkEquality(LOG, report.reads(), report.atDirect("reads"), true);
        checkEquality(LOG, report.process().atDirect("cut"), uri("sum"), true);
        checkEquality(LOG, report.structure(), facts, true);
        checkEquality(LOG, report.resources().atDirect("wire_bytes"), jnt(8), true);
        final Rec decision = new BasicDecider().apply(report);
        checkEquality(LOG, decision.at("selection/choice"), uri("local"), true);
        final Rec selected = decision.atDirect("selection/references");
        checkEquality(LOG, selected.atDirect("a"), pointer, true);
        checkEquality(LOG, selected.atDirect("b"), pointer, true);
        checkEquality(LOG, report.selection(), rec(), true);
        report.selection(decision.atDirect("selection")).objective(rec("min", uri("wire_bytes")));
        checkEquality(LOG, new BasicDecider().apply(report).atDirect("selection"), noobj(), true);
        checkEquality(LOG, report.selection().atDirect("choice"), uri("local"), true);
    }

    @Test
    void testMtronSelectorReadsItsActiveReport() {
        final Report report = new Report().candidates(rec("local", rec()));
        report.record("structure", "assigner", uri("a"), uri("//0/a"));
        final Obj selector = Machine.evaluate("|inst?<=rec(){ plus(-<[selection=>-<[choice=>rshift(candidates).dom(),reason=>'only candidate']]) }");
        final BasicDecider decider = new BasicDecider(mutableMap(uri("apply"), selector), null);
        report.within(() -> {
            final Rec decision = decider.apply(report);
            checkEquality(LOG, uri("local"), decision.at("selection/choice"), true);
            assertEquals(1, report.observations().jvm().size());
            assertSame(report, Report.current());
            return decision;
        });
    }

    @Test
    void testSelectorCanObserveASeparateReport() {
        final Report enclosing = new Report();
        final Report input = new Report();
        final BasicDecider decider = new BasicDecider(mutableMap(uri("apply"), instLambda((lhs, inst) -> {
            assertSame(enclosing, Report.current());
            return lhs;
        })), null);
        assertSame(input, enclosing.within(() -> decider.apply(input)));
    }

    @Test
    void testStructureSubmitsItsReportToItsOwningDecider() {
        final AtomicInteger calls = new AtomicInteger();
        final BasicDecider replacement = new BasicDecider(mutableMap(uri("apply"), instLambda((lhs, inst) -> {
            calls.incrementAndGet();
            return lhs;
        })), null);
        final BasicCompiler compiler = new BasicCompiler(mutableMap(uri("decider"), replacement), null);
        assertSame(compiler.analyzer(), compiler.decider().analyzer());
        final Rec decision = compiler.structure().decide(rec(), lst(uri("a")), rec());
        assertEquals(1, calls.get());
        checkEquality(LOG, decision.atDirect("reads"), lst(uri("a")), true);
        checkEquality(LOG, decision.atDirect("selection"), noobj(), true);
        final BasicCompiler copy = compiler.clone();
        assertNotSame(compiler.decider(), copy.decider());
        final Analyzer installed = new BasicAnalyzer();
        copy.decider().analyzer(installed);
        assertSame(installed, copy.structure().analyzer());
        assertNotSame(installed, compiler.decider().analyzer());
    }

    @Test
    void testProcessAnalysisCountsChangedRewrites() {
        final Code replacement = ObjmtronSerializer.parse("start(1).plus(1)");
        final Inst replace = InstSet.Helper.rewriter(f("/test/rewrite/replace"), code ->
                code.insts().size() == 2 ? replacement : code);
        final Inst identity = InstSet.Helper.rewriter(f("/test/rewrite/passes"), code -> code);
        final Rewriter rewriter = fixpointOver(identity, replace);
        final ProcessCompiler process = new BasicProcessCompiler(mutableMap(uri("rewriter"), rewriter), null);
        final Analyzer analyzer = new BasicAnalyzer();
        final Code unchanged = Parser.Helper.toCode(ObjmtronSerializer.parse("plus(1)"));
        final Code changed = ObjmtronSerializer.parse("start(1).plus(0)");
        final int instructions = unchanged.insts().size() + changed.insts().size();
        process.analyzer(analyzer);
        process.apply(unchanged);
        process.apply(changed);
        final Analysis analysis = analyzer.analysis();
        assertEquals(2L, analysis.at("process/code/count").intValue());
        assertEquals((long) instructions, analysis.at("process/inst/count").intValue());
        assertEquals(instructions / 2.0, analysis.at("process/inst_per_code").realValue());
        assertEquals(1L, analysis.at("process/rewrite/rules/replace/count").intValue());
        assertTrue(analysis.at("process/rewrite/rules/passes/count").isNoObj());
        assertEquals(1L, analysis.at("process/rewriter/fixpoint_rewriter/count").intValue());
        assertTrue(analysis.at("process/rewrite/passes").intValue() >= 2L);
        assertEquals(analysis.at("process/rewrite/rules/passes/in").intValue(), analysis.at("process/rewrite/rules/passes/out").intValue());
        assertTrue(analysis.at("process/rewrite/rules/passes/time/count").intValue() > 0L);
        process.analyzer(null);
        process.apply(unchanged);
        assertEquals(2L, analyzer.analysis().at("process/code/count").intValue());
        // A BRANCH'S MEMBER CHANGES BY VALUE, NEVER BY IDENTITY (FixPointRewriter.descend), so an equal copy ends the
        // fixpoint on its first pass. A rule that answers a member's lone instruction as it stands, as an update (>>=)
        // that matched nothing does, gets back the copy apply wraps it in (Call.insts() clones a lone instruction),
        // and a rule may answer an equal code. Counted by identity, either copy changed the member on every pass and
        // the rewrite never ended (InstSetTest$ModuleRuntime.buildsFromAPeerSpace); each rule answers anew only up to
        // its bound, so that fails here
        final int bound = 50;
        final AtomicInteger loneAnswers = new AtomicInteger();
        final Inst asItStands = instC(f("/test/rewrite/as_it_stands").dom(CODE_TID).rng(CODE_TID.maybe()), lst(), lhs ->
                branched(lhs) || bound <= loneAnswers.incrementAndGet() ? lhs : lhs.asCode().tryToInst());
        fixpointOver(asItStands).apply(ObjmtronSerializer.parse("start(1).branch(plus(1))"));
        final AtomicInteger codeAnswers = new AtomicInteger();
        final Inst equalCode = InstSet.Helper.rewriter(f("/test/rewrite/equal_code"), code ->
                branched(code) || bound <= codeAnswers.incrementAndGet() ? code
                        : MCode.of(new ArrayList<>(code.codeValue()), code.tid(), code.vid()));
        fixpointOver(equalCode).apply(ObjmtronSerializer.parse("start(1).branch(plus(1).mult(2))"));
        // A MEMBER A RULE REWROTE IN PLACE IS A CHANGED MEMBER: selfJVM swaps its instructions and keeps the code, and
        // the next pass runs over the member it became, mult(3) where it saw mult(2)
        final List<Obj> seen = new ArrayList<>();
        final Inst look = InstSet.Helper.rewriter(f("/test/rewrite/look"), code -> {
            code.codeValue().stream().filter(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()))
                    .forEach(branch -> seen.add(branch.arg(0).asCode().codeValue().getLast().arg(0)));
            return code;
        });
        final Inst swap = InstSet.Helper.rewriter(f("/test/rewrite/swap"), code -> {
            if (branched(code) || !jnt(2).equals(code.codeValue().getLast().arg(0)))
                return code;
            final Inst mult = code.codeValue().getLast();
            return code.selfJVM(new ArrayList<>(List.of(code.codeValue().getFirst(), mult.args(lst(jnt(3)))))).asCode();
        });
        fixpointOver(look, swap).apply(ObjmtronSerializer.parse("start(1).branch(plus(1).mult(2))"));
        // AN EQUAL SWAP IN PLACE IS NO CHANGE: a rule that swaps a member's instructions for equal clones leaves the
        // member as it was, so the fixpoint ends on that pass
        final AtomicInteger cloneAnswers = new AtomicInteger();
        final Inst clones = InstSet.Helper.rewriter(f("/test/rewrite/clones"), code -> {
            if (branched(code) || bound <= cloneAnswers.incrementAndGet())
                return code;
            final List<Inst> clone = code.codeValue().stream().map(inst -> (Inst) inst.clone()).toList();
            return code.selfJVM(new ArrayList<>(clone)).asCode();
        });
        fixpointOver(clones).apply(ObjmtronSerializer.parse("start(1).branch(plus(1).mult(2))"));
        assertAll(() -> assertEquals(1, loneAnswers.get(), "a lone instruction answered as it stands"),
                  () -> assertEquals(1, codeAnswers.get(), "an equal code answered"),
                  () -> assertEquals(List.of(jnt(2), jnt(3)), seen, "a member swapped in place"),
                  () -> assertEquals(1, cloneAnswers.get(), "a member swapped in place for equal clones"));
    }

    private static FixPointRewriter fixpointOver(final Inst... rules) {
        return new FixPointRewriter() {
            @Override
            public Set<Inst> rewrites() {
                return Set.of(rules);
            }
        };
    }

    private static boolean branched(final Obj code) {
        return code.asCode().codeValue().stream().anyMatch(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()));
    }

    @Test
    void testStructureAnalysisAtItsMachineAddress() {
        final Machine frame = Machine.current().push(f("~::compiler_metrics::"));
        try {
            final fURI address = f("~::compiler/analyzer");
            assertSame(frame.compiler().analyzer(), frame.compiler().process().analyzer());
            assertSame(frame.compiler().analyzer(), frame.compiler().structure().analyzer());
            final StructureCompiler structure = frame.compiler().structure();
            structure.apply(uri("/g/{a,b}"));
            assertEquals(2L, Machine.read(address.extend("analysis/structure/partition/keys")).intValue());
            assertEquals(2.0, Machine.read(address.extend("analysis/structure/partition/parts")).realValue());
            assertEquals(1.0, Machine.read(address.extend("analysis/structure/placement/owners")).realValue());
            final Analyzer installed = structure.analyzer();
            final BasicAnalyzer settings = new BasicAnalyzer();
            settings.active(false);
            Machine.write(address, settings);
            assertFalse(installed.active());
            assertTrue(Machine.evaluate("[sample=>3,state=>unknown].to(~::compiler/analyzer)").isFail());
            assertTrue(installed.at("sample").isNoObj());
            assertFalse(installed.active());
            structure.apply(uri("/g/paused"));
            assertEquals(2L, installed.analysis().at("structure/partition/keys").intValue());
            Machine.write(address, rec("state", uri("active")));
            assertSame(installed, structure.analyzer());
            assertTrue(installed.active());
            final Obj payload = ObjmtronSerializer.parse("[name=>'café']");
            final fURI target = f("/g/payload");
            structure.lower(payload.clone().selfVID(target), noobj());
            assertEquals(1L, Machine.read(address.extend("analysis/structure/lower/keys")).intValue());
            assertEquals((long) ObjmtronSerializer.single().outputBytes(payload).remaining(),
                         Machine.read(address.extend("analysis/structure/lower/payload_bytes")).intValue());
            final Code substitute = ObjmtronSerializer.parse("start('café au lait').to(</g/elsewhere>)");
            final var replacement = new AddressReferencer(rec("rewrite", studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda((lhs, inst) -> substitute)), null);
            Machine.write(f("~::compiler/structure/referencer"), replacement);
            assertSame(installed, structure.analyzer());
            final Report report = new Report();
            report.within(() -> frame.compiler().structure().lower(payload.clone().selfVID(target), noobj()));
            final Rec lower = report.observations().jvm().getLast().asRec();
            final Rec measured = lower.atDirect("data/writes").lstValue().getFirst().asRec();
            checkEquality(LOG, measured.atDirect("payload_bytes"), jnt(ObjmtronSerializer.single().outputBytes(substitute.insts().getFirst().arg(0)).remaining()), true);
            final PartitionReport written = measured.atDirect("partition");
            checkEquality(LOG, written.ref(), measured.atDirect("target"), true);
            checkEquality(LOG, written.size().atDirect("payload_bytes"), measured.atDirect("payload_bytes"), true);
            assertTrue(measured.atDirect("target").asInst().isAutoFrom());
            checkEquality(LOG, measured.atDirect("target").asInst().arg(0), uri("/g/elsewhere"), true);
            assertEquals((long) ObjmtronSerializer.single().outputBytes(payload).remaining()
                                 + ObjmtronSerializer.single().outputBytes(substitute.insts().getFirst().arg(0)).remaining(),
                         Machine.read(address.extend("analysis/structure/lower/payload_bytes")).intValue());
            final String table = Machine.read(address.extend("format")).strValue();
            assertTrue(table.contains("structure/lower/payload_bytes"), table);
            assertTrue(table.contains("structure/partition/parts"), table);
            assertTrue(table.contains("total ns"), table);
            assertTrue(Machine.read(target).isNoObj());
            final Machine child = frame.push(f("~::child_metrics::"));
            try {
                assertTrue(child.compiler().structure().analyzer().analysis().at("structure/partition/keys").isNoObj());
                child.compiler().structure().apply(uri("/g/a"));
                assertEquals(1L, Machine.read(address.extend("analysis/structure/partition/keys")).intValue());
            } finally {
                child.pop();
            }
            assertEquals(2L, Machine.read(address.extend("analysis/structure/partition/keys")).intValue());
            Machine.write(address, noobj());
            assertNull(structure.analyzer());
        } finally {
            frame.pop();
        }
    }

    @Test
    public void testAPushedMachineOwnsItsCompiler() {
        // a parent of the test's own: the methods of a class share its root, and a root whose typer this test turned
        // off would type every later test's code too
        final Machine parent = Machine.current().push(f("~::own_parent::"));
        try {
            final Selector selector = parent.compiler().process().resolver().selector();
            // a check point the parent turns off before the push, which the child's clone carries
            parent.compiler().process().typer().at("check/inst_dom", BOOL_FALSE, Poly.MUTABLE);
            final Machine child = parent.push(f("~::own_compiler::"));
            try {
                final ProcessCompiler own = child.compiler().process();
                assertNotSame(parent.compiler().process().resolver(), own.resolver(), "the child's resolver is its own");
                assertNotSame(parent.compiler().process().typer(), own.typer(), "and so is its typer");
                assertFalse(Typer.Helper.instDom(), "both start as the parent's were at the push");

                // the typer first: a first-find selector, once in force, checks every later compiler write first-match
                Machine.write(f("~::compiler/process/typer/check/inst_dom"), BOOL_TRUE);
                Machine.write(f("~::compiler/process/resolver/selector"), new FirstFindSelector());
                assertInstanceOf(
                        FirstFindSelector.class,
                        child.compiler().process().resolver().selector(),
                        "the child's write is the child's");
                assertTrue(Typer.Helper.instDom(), "its typer's included");
                assertSame(selector, parent.compiler().process().resolver().selector(), "the parent keeps its selector");
                assertEquals(BOOL_FALSE, parent.compiler().process().typer().at("check/inst_dom"), "and its check point");

                parent.compiler().process().typer().at("check/type_pred", BOOL_FALSE, Poly.MUTABLE);
                assertTrue(Typer.Helper.typePred(), "a write the parent makes after the push never reaches the child");
            } finally {
                child.pop();
            }
        } finally {
            parent.pop();
        }
    }

    /**
     * ONE CODE, TWO MACHINES, TWO RESOLUTIONS: the resolve cache keys a code by the selector and binder that resolve it,
     * so a child whose selector differs resolves a code its parent already resolved, never reading the parent's back.
     */
    @Test
    public void testACodeIsResolvedByTheMachineThatResolvesIt() {
        final AtomicInteger asked = new AtomicInteger();
        final Code code = ObjmtronSerializer.parse("start(1).plus(2)");
        final Machine parent = Machine.current();
        final Code byParent = parent.compiler().process().resolver().apply(code);
        assertTrue(Resolver.Helper.RESOLVE_CACHE.containsValue(byParent), "the parent's resolution is cached");
        final Machine child = parent.push(f("~::own_resolution::"));
        try {
            Machine.write(f("~::compiler/process/resolver/selector"), new SpecificitySelector() {
                @Override
                public Inst apply(final Obj lhs, final Inst userInst, final Binder binder) {
                    asked.incrementAndGet();
                    return super.apply(lhs, userInst, binder);
                }
            });
            final Code byChild = child.compiler().process().resolver().apply(code);
            assertNotSame(byParent, byChild, "the child resolves the code itself");
            assertTrue(0 < asked.get(), "through its own selector");
            assertEquals(byParent, byChild, "to the same contracts, its selector being specificity's");
        } finally {
            child.pop();
        }
    }

    /**
     * THE RESOLVER KEEPS A RESOLUTION BY THE INSTRUCTIONS IT RESOLVED (Marko, 2026-12-24): a code of the same instructions,
     * as the rewriter's typing probe resolves a chain the compile resolves after it, is answered the same resolution, and
     * a code a rewrite changed in place ({@code selfJVM}: the same object, new instructions) is resolved again, so a
     * native plan written over a probed chain runs.
     */
    @Test
    public void testTheResolverKeepsAResolutionByTheInstructionsItResolved() {
        final Code code = ObjmtronSerializer.parse("start(1).plus(2)");
        final Resolver resolver = Machine.current().compiler().process().resolver();
        final Code resolved = resolver.apply(code);
        assertSame(resolved, resolver.apply(MCode.of(code.insts(), code.tid(), code.vid())), "a code of the same instructions");
        code.selfJVM(ObjmtronSerializer.parse("start(1).plus(3)").asCode().codeValue());
        final Code again = resolver.apply(code);
        assertNotSame(resolved, again, "the code changed in place is resolved again");
        assertEquals(jnt(3), again.insts().getLast().arg(0), "as the instructions it holds now");
    }

    /**
     * A BRANCH'S OWN MEMBERS COMPILE WITH IT (Marko, 2026-11-25): the resolver holds a positional member of a branch
     * that is no layout resolved and numbered in the branch's args, and route runs it as compiled.
     */
    @Test
    public void testABranchsMembersCompileWithIt() {
        final Inst branch = Machine.current()
                .compiler()
                .apply(ObjmtronSerializer.parse("5.branch(plus(1).mult(2),plus(3).mult(4),neg())"))
                .asCall()
                .insts()
                .stream()
                .filter(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()))
                .findFirst()
                .orElseThrow();
        final List<Obj> members = branch.args().lstValue();
        assertEquals(3, members.size(), "the branch keeps its three members");
        for (final Obj member : members.subList(0, 2)) {
            assertTrue(member.asCode().isResolved(true), "a chain member is held resolved: " + member);
            assertTrue(Resolver.Helper.isNumbered(member.asCode()), "and numbered: " + member);
        }
    }

    /**
     * A member whose carrier is not the type of each obj it is fed is held as written, and compiles per obj as before: a
     * stream of two types, a carrier read at run time, a member that reads its traversed path, a batching branch's bag, and
     * a spanned branch's later runs, which it feeds its own output.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "{2,'ab'}.branch(plus(_).plus(_),plus(_))",
                    "*quarry.branch(plus(_).plus(_),plus(_))",
                    "1.branch(plus(2).path(),mult(3).path())",
                    "{3,2}.branch?<=int{*}(plus(1).mult(2),count().plus(1))",
                    "5.{2}{as(str::T).plus(_),plus(_).plus(_)}",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testAMemberItsCarrierDoesNotFitIsAsWritten(final String code) {
        final Inst branch = Machine.current().compiler().process().apply(ObjmtronSerializer.parse(code)).insts().stream()
                .filter(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()))
                .findFirst()
                .orElseThrow();
        for (final Obj member : branch.args().lstValue())
            assertFalse(member.isCode() && Resolver.Helper.isNumbered(member.asCode()), "held as written: " + member);
    }

    /**
     * ONE COMPILE, HOWEVER MANY OBJS: route runs a held member as compiled, so no obj that reaches the branch has the
     * member wrapped in a start(lhs) and compiled again. A stream four times as long asks the selector for start no more
     * often (Code.apply asked once per obj and member).
     */
    @Test
    public void testAHeldMemberIsNotCompiledAgainPerObj() {
        final AtomicInteger starts = new AtomicInteger();
        final Machine child = Machine.current().push(f("~::held_members::"));
        try {
            Machine.write(f("~::compiler/process/resolver/selector"), new SpecificitySelector() {
                @Override
                public Inst apply(final Obj lhs, final Inst userInst, final Binder binder) {
                    if (START_INST_TID.equals(userInst.tid().basePath())) starts.incrementAndGet();
                    return super.apply(lhs, userInst, binder);
                }
            });
            final List<Integer> asked = new ArrayList<>();
            for (final String stream : List.of("{1,2,3,4,5}", "{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20}")) {
                starts.set(0);
                assertTrue(
                        0
                                < ObjmtronSerializer.parse(stream + ".branch(plus(1).mult(2),plus(3).mult(4))")
                                .apply()
                                .stream()
                                .count(),
                        "the branch answers");
                asked.add(starts.get());
            }
            assertEquals(asked.get(0), asked.get(1), "start is asked for as often over 20 objs as over 5: " + asked);
        } finally {
            child.pop();
        }
    }

    /**
     * A compiled member answers what the member compiled for each obj answered: the carrier it is resolved against is
     * the one flowing into the branch, a carrier read at run time leaves it to compile per obj, the coefficient of the
     * obj it runs on multiplies its answer once, a filter in it drops the obj alone, a reducer in it still reads one obj
     * at a time, a member that is a branch compiles its own members in turn, and the members a carrier does not fit (a
     * batching branch's, a spanned branch's, one that reads its path) answer as Code.apply made them.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "5.branch(plus(1).mult(2),plus(3).mult(4))                               % {12,32}",
                    "{1,2,3}.branch(plus(1).mult(2),plus(3).mult(4))                         % {4,16,6,20,8,24}",
                    "5.plus(1).branch(plus(1).mult(2),mult(3)).plus(1)                       % {15,19}",
                    "'meta'.branch(plus('tr').plus('on'),plus('l'))                          % {'metatron','metal'}",
                    "5.as(str::T).branch(plus('a').plus('b'),plus('c'))                      % {'5ab','5c'}",
                    // a branch fed by a branch of two types: each obj runs the member as its own type would
                    "5.branch(plus(1),'a').branch(plus(_).plus(_),plus(_))                   % {24,12,'aaaa','aa'}",
                    "ingot -> 'ab'; *ingot.branch(plus(_).plus(_),plus(_))                   % {'abababab','abab'}",
                    "flint -> 'ab'; 5.map(*flint).branch(plus(_).plus(_),plus(_))            % {'abababab','abab'}",
                    "int{2}::5.branch(plus(1).mult(2),plus(3).mult(4))                       % {int{2}::12,int{2}::32}",
                    "{1,6}.branch(is(gt(3)).plus(1),mult(2).plus(1))                         % {3,7,13}",
                    "{1,2}.branch(plus(1).count(),plus(2).count())                           % {4}1",
                    "5.branch(plus(1).branch(mult(2).plus(1),mult(3).plus(1)),plus(2).mult(2)) % {13,19,14}",
                    "{3,2}.branch?<=int{*}(plus(1).mult(2),count().plus(1))                  % {8,6,3}",
                    "5.{2}{as(str::T).plus(_),plus(_).plus(_)}                               % {'5555','55555555','2020',80}",
                    "1.branch(plus(2).path()>>.count(),mult(3).path()>>.count())             % {2}4",
            },
            delimiter = '%',
            quoteCharacter = '~')
    public void testACompiledMemberAnswersAsItsChain(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * NO TWO SHARE A NUMBER: {@code Code.nextInst} finds an instruction by its vid, so a chain that repeats one, as a
     * rewrite that splices a compiled member into its branch's chain does ({@code start(1)@<0>.plus(1)@<0>.mult{3}(3)@<1>}
     * from {@code branch_collapse}), is not compile-once, and the resolver numbers it again.
     */
    @Test
    public void testAChainThatRepeatsANumberIsNumberedAgain() {
        final Resolver resolver = Machine.current().compiler().process().resolver();
        final Code compiled = resolver.apply(ObjmtronSerializer.parse("start(1).plus(1).mult(3)"));
        assertTrue(Resolver.Helper.isNumbered(compiled), "a compiled chain is numbered");
        final List<Inst> spliced = new ArrayList<>(compiled.insts());
        spliced.set(1, spliced.get(1).clone().selfVID(spliced.get(0).vid()).as());
        assertFalse(Resolver.Helper.isNumbered(MCode.of(spliced)), "a repeated number is no numbering");
        final Code renumbered = resolver.apply(MCode.of(spliced));
        assertTrue(Resolver.Helper.isNumbered(renumbered), "the resolver numbers it again");
        checkEquality(LOG, jnt(6), renumbered.apply(noobj()), true);
    }

    /**
     * A PLACED READ IS TYPED BY READING IT WHERE ITS PLACE ANSWERS, AND A PLACE THAT DOES NOT IS NO TYPE (Marko,
     * 2026-12-04: "re-connect the from fast-path, but wrap it such that if it exceptions, then don't throw, the fast path
     * just didn't work"). A planner needs the type of a placed read: whether its parts join at home, what reduces them.
     * A frame compiling before its own statements connect the places (grph_build.mtron's @setup, a hash(<//{0,1}/data/+>)
     * route) is refused by the read, and the read is then typed #{*}, as an unread one is, without failing the compile.
     * A READ IS TYPED BY WHAT ITS ADDRESS DECLARES, NOTHING READ (Marko, 2026-12-24: "from() typing without access"):
     * where the space's ?typeq declares one type at /qc/a, at the address or a level below /qc, one copy of it types the
     * read, with no value there, a span declared over the address dropped, and the typer counts the ask known. A type
     * kept in an instruction set types it by its name (/m/math/nat), and any other name by its tid: a type named by the
     * address it is declared at, and one a relative name holds (qcnat, a refinement of int), whose name a value does not
     * carry. ~/qc/a is /qc/a at the root, placed or not as /qc/a is. Where it declares several (a union), or holds only
     * below the address read (/qc's own read under {2}, a rec of its children), the read is read: a store may hold what
     * the sum of the declared names does not (review, 2026-12-26);
     * and a read through a q-proc, of a branch, of a sum of addresses or a named path, or one its route places elsewhere
     * (typed where its place answers, though a declaration above it holds at home), is read without asking the typer.
     * Each row: the route of /qc/+ (none: unrouted) % connect the loop peer? % write 5 to /qc/a? % the statements that set
     * the space's ?typeq up, ;-separated (none: no ?typeq) % the address read % the type its read resolves to % what the
     * typer counts % whether its compile is kept for its text (nothing read).
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                    "none                            % false % true  % none % /qc/a % int{*} % unknown % false",
                    "<loop://ginger:8555/qc/a>       % true  % true  % none % /qc/a % int{*} % none % false",
                    "hash(<loop://ginger:8555/qc/+>) % true  % true  % none % /qc/a % int{*} % none % false",
                    "<loop://ginger:8555/qc/a>       % false % false % none % /qc/a % #{*}   % none % false",
                    "hash(<//{7,8}/qc/+>)            % false % false % none % /qc/a % #{*}   % none % false",
                    "<loop://ginger:8555/qc/a>       % false % false % /qc?typeq -> {2}int{*}::T % /qc/a % #{*} % none % false",
                    "none % false % false % /qc/a?typeq -> int::T                                    % /qc/a       % int{*} % known % true",
                    "none % false % false % /qc?typeq -> {2}int{*}::T                                % /qc/a       % int{*} % known % true",
                    "none % false % true  % /qc/#?typeq -> int::T                                    % /qc/a       % int{*} % known % true",
                    "none % false % false % /qc?typeq -> {2}int{*}::T@/qc                            % /qc/a       % int{*} % known % true",
                    "none % false % true  % qcnat -> int::T[?>0] ; /qc/a?typeq -> qcnat::T           % /qc/a       % int{*} % known % true",
                    "none % false % true  % /qc/a?typeq -> */m/math/nat                              % /qc/a       % /m/math/nat % known % true",
                    "none % false % false % /qc?typeq -> {2}int{*}::T                                % ~/qc/a      % int{*} % known % true",
                    "hash(<//{7,8}/qc/+>) % false % false % /qc?typeq -> {2}int{*}::T                % ~/qc/a      % #{*}   % none % false",
                    "none % false % true  % /qc?typeq -> {2}#{*}::T[union(int::T,str::T)]@int_or_str % /qc/a       % int{*} % known % false",
                    "none % false % true  % /qc?typeq -> {2}int{*}::T                                % /qc         % rec{*} % known % false",
                    "none % false % true  % /qc/a?typeq -> int::T                                    % /qc/a?subq  % #{*}   % none % false",
                    "none % false % false % /qc?typeq -> {1,2}int{*}::T                              % /qc/        % #{*}   % none % false",
                    "none % false % true  % /qc?typeq -> {2}int{*}::T                                % </qc/a:A>   % rel{*} % none % false",
                    "none % false % true  % /qc?typeq -> {2}int{*}::T ; /qc/b?typeq -> str::T ; /qc/b -> 'x' % </qc/{a,b}> % /m/{int,str}{*} % none % false",
            },
            delimiter = '%')
    void testAPlacedReadIsTypedWhereItsPlaceAnswers(final String route, final boolean connect, final boolean write,
                                                    final String setup, final String read, final String typed,
                                                    final String asks, final boolean kept) {
        final fURI peer = f("loop://ginger:8555");
        if (connect) Network.Helper.connect(Machine.current().network(), peer);
        final memSpace space = memSpace.of(
                new MRec(
                        mutableMap(
                                uri(PATTERN),
                                uri(f("/qc/#")),
                                uri(ROUTE),
                                "none".equals(route) ? rec0() : rec(uri(f("/qc/+")), Machine.parse(route))),
                        MEM_SPACE_TID,
                        f("::mem/space/qc")),
                f("::mem/space/qc"));
        try {
            if (!"none".equals(setup)) {
                space.addQ(QCollection.typeQ());
                for (final String statement : setup.split(";")) {
                    final Obj answer = Machine.parse(statement.trim()).apply();
                    assertFalse(answer.isFail(), () -> statement + " => " + answer);
                }
            }
            if (write) {
                Machine.write(f("/qc/a"), jnt(5));
                checkEquality(LOG, jnt(5), Space.Helper.detach(Machine.read(f("/qc/a"))), true);
            }
            final Analyzer typer = Machine.current().compiler().process().typer().analyzer();
            final long known = asked(typer, Typer.TYPE_KNOWN_PROBE);
            final long unknown = asked(typer, Typer.TYPE_UNKNOWN_PROBE);
            checkEquality(
                    LOG,
                    T(f(typed)),
                    T(Parser.Helper.toCode(Machine.parse("*" + read))
                              .resolve(noobj())
                              .insts()
                              .getFirst()
                              .rng()
                              .typeId()),
                    true);
            checkEquality(LOG, jnt("known".equals(asks) ? 1 : 0), jnt(asked(typer, Typer.TYPE_KNOWN_PROBE) - known), true);
            checkEquality(LOG, jnt("unknown".equals(asks) ? 1 : 0), jnt(asked(typer, Typer.TYPE_UNKNOWN_PROBE) - unknown), true);
            // A READ COMPILED WITH NOTHING READ IS COMPILED ONCE (Cache): its text compiled again is the
            // code it compiled to, run as it was kept, and a pushed machine answers it from its warm copy; a read that
            // read data is compiled each time
            // ... a peer an earlier row dropped hangs up on its own thread, and its retraction may move the network's
            // version (Component#version) between two compiles, so the last two of three are the pair compared
            final ProcessCompiler process = Machine.current().compiler().process();
            process.apply(str("*" + read));
            final Code first = process.apply(str("*" + read));
            final String text = first.toString();
            final Code again = process.apply(str("*" + read));
            if (kept) {
                assertSame(first, again, "*" + read + " is compiled once");
                checkEquality(LOG, write ? jnt(5) : noobj(), Space.Helper.detach(Machine.evaluate("*" + read)), true);
                checkEquality(LOG, str(text), str(first.toString()), true);
                final Machine frame = Machine.current().push(f("~::cache_frame::"));
                try {
                    final ProcessCompiler framed = frame.compiler().process();
                    // A PUSHED MACHINE'S CACHE STARTS WARM (Marko, 2026-12-25): it answers its parent's codes, all but
                    // a read typed where its parent stands (~), which it compiles for itself
                    final Code warm = framed.<Cache>atDirect(CACHE).get("*" + read, Cache.Version.of(framed));
                    if (read.startsWith("~")) assertNull(warm, "*" + read + " is typed where its parent stands");
                    else assertSame(first, warm, "a pushed machine answers its parent's codes");
                } finally {
                    frame.pop();
                }
                // WHAT IT WAS COMPILED FROM CHANGED: a typer check turned, a space mounted over its address
                final boolean checked = Typer.Helper.instDom();
                Typer.Helper.set(Typer.INST_DOM, !checked);
                try {
                    assertNotSame(first, process.apply(str("*" + read)), "a typer check turned compiles it again");
                } finally {
                    Typer.Helper.set(Typer.INST_DOM, checked);
                }
                final memSpace shadow = memSpace.of(
                        new MRec(mutableMap(uri(PATTERN), uri(f("/qc/a"))), MEM_SPACE_TID, f("::mem/space/qc_shadow")),
                        f("::mem/space/qc_shadow"));
                try {
                    assertNotSame(first, process.apply(str("*" + read)), "a space mounted over its address compiles it again");
                } finally {
                    shadow.close();
                }
            } else {
                assertNotSame(first, again, "*" + read + " read data, so it is compiled each time");
                // ... on a thread an observation started too (Analyzer.OBSERVING, which a delivery's threads carry)
                Analyzer.OBSERVING.set(true);
                try {
                    assertNotSame(process.apply(str("*" + read)), process.apply(str("*" + read)),
                                  "*" + read + " read data under an observation too");
                } finally {
                    Analyzer.OBSERVING.set(false);
                }
            }
        } finally {
            space.close();
            if (setup.contains("qcnat")) Machine.write(f("qcnat"), noobj());
            if (connect) Machine.current().network().drop(peer);
        }
    }

    /** how often the typer has been asked, at one of its probes */
    private static long asked(final Analyzer typer, final fURI probe) {
        return Analyzer.Helper.analysis(typer).at(uri(probe)).orElse(jnt(0)).intValue();
    }
}
