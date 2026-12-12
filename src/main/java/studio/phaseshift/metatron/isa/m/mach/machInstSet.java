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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjFactory.M_FACTORY_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.Sugar;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.MachinePerspective;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.Rewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.parser.mtronParser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.resolver.*;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.rewriter.IdentityRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.assigner.RouteAssigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.partitioner.AddressPartitioner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.referencer.AddressReferencer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.validator.AddressValidator;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.mach.type.machine.BasicMachine;
import studio.phaseshift.metatron.isa.m.mach.type.memory.BasicMemory;
import studio.phaseshift.metatron.isa.m.mach.type.network.BasicNetwork;
import studio.phaseshift.metatron.isa.m.mach.type.network.NetworkSupervisor;
import studio.phaseshift.metatron.isa.m.mach.type.network.RemotePeerNode;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmProcessor;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.tracer.BasicTracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.CoreThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@InstSet.JREService(vid = "/m/mach")
public class machInstSet extends AbstractInstSet {
    public static final fURI MACH_MACHINE_TID = MACH_ISA_TID.extend("machine");
    public static final fURI ROOT_MACHINE_VID = f("::");
    public static final fURI MACH_MONAD_TID = MACH_ISA_TID.extend("monad");
    public static final fURI MACH_INST_TID = MACH_ISA_TID.extend("inst");
    /**
     * The frame inst — {@code push(<uri>)}. push mints a MACHINE, which is a frame: it has its own vid and its own
     * space, so a relative uri descends within this JVM. A uri carrying a HOST names a PEER — a network member with
     * its own identity and lifetime, dialed rather than descended — so {@link Machine#push(fURI)} refuses it, and code
     * reaches another instance by being shipped there in a plan ({@code law_shard}).
     */
    public static final fURI PUSH_INST_TID = MACH_INST_TID.extend("push");

    /**
     * The other two frame-choosing instructions: {@code pop()} leaves the frame it is handed, {@code move(<uri>)}
     * chooses the frame the NEXT code runs in.
     * <p>
     * All three SPEAK ONE ADDRESS DIALECT, and it is the {@code ..} motif: {@code ~} is the frame you stand in,
     * {@code ~/a} (or plain {@code a}) is its child, {@code ..} is its parent, {@code ../b} is the sibling
     * {@code b}, and {@code ../../..} walks as far up as asked. The arithmetic lives in ONE place —
     * {@link Machine.Helper#machineAddress} — so the three cannot drift; they differ only in what they DO with the
     * address they are handed. {@code push} MINTS the address, {@code move} WALKS to it without closing anything,
     * {@code pop} DISCARDS it.
     * <p>
     * MINTS the address, and that is license to cross as well as descend: {@code push(<t>)} resolves {@code t} and
     * mints its LEAF from the frame at {@code t}'s PARENT — so {@code push(<~::..::b::>) == move(<~::..>).push(<~::b::>)}, and a
     * sibling is minted from the shared parent rather than from beside it. An address that names a PROCESS
     * boundary is not split that way: its authority IS its identity, so it is handed to {@code push} whole, which
     * refuses it (see {@link Machine#push(fURI)}).
     */
    public static final fURI POP_INST_TID = MACH_INST_TID.extend("pop");

    public static final fURI MOVE_INST_TID = MACH_INST_TID.extend("move");
    public static final fURI STAY_INST_TID = MACH_INST_TID.extend("stay");
    public static final fURI BACK_INST_TID = MACH_INST_TID.extend("back");
    public static final fURI CUT_INST_TID = MACH_INST_TID.extend("cut");
    public static final fURI SPAWN_INST_TID = MACH_INST_TID.extend("spawn");
    private static final fURI CLIQUE_INST_TID = MACH_INST_TID.extend("clique");
    private static final fURI CLUSTER_INST_TID = MACH_INST_TID.extend("cluster");
    private static final fURI TOPOLOGY_INST_TID = MACH_INST_TID.extend(TOPOLOGY);
    private static final fURI TOPOLOGY_PEERS_INST_TID = MACH_INST_TID.extend("topology_peers");

    /**
     * The round-trip reply — {@code reply(<payload>, <tag>)}: evaluate a shipped payload and address its
     * answer by the trip the answer belongs to. It is the ROOT inst of a shipped frame, never a tail inst, because
     * a {@code noobj} kills the monad at the next inst whose domain does not admit zero ({@code SwarmProcessor}),
     * so anything appended after the payload's producer would never run. As the frame's root the reply is always
     * applied, and the payload is evaluated inside its body — where an absent answer is an ordinary return value
     * the reply can address.
     * <p>
     * The tag is an ordinary value argument (not the vid of anything), so what it addresses is the ANSWER: a value
     * leaves with the tag on it, a bag with the tag on each member (a bag holds no vid on the wire), and nothing
     * leaves as {@link #NOOBJ_SENTINEL} — the mark that says "the answer was empty, and this is the trip it belonged
     * to".
     */
    public static final fURI REPLY_INST_TID = MACH_INST_TID.extend("reply");

    /**
     * THE MARK AN ABSENT ANSWER TRAVELS UNDER. {@code noobj} cannot be given a vid: it is the coefficient-zero
     * singleton, so {@code Obj.isNoObj()} is true for it and the serializer's root writer flattens every such obj to
     * the literal {@code noobj} before a vid could be rendered ({@code ObjSerializer.write}). A round trip whose
     * answer is nothing therefore has nothing that can carry its correlation tag, and the waiting slot is filled by
     * arrival order when it is lucky and by a deadline when it is not.
     * <p>
     * The sentinel is the smallest value that says the same thing AND can carry the tag: a uri at coefficient one,
     * which the writer renders with its vid, and whose spelling is a reserved path so no keyword, coefficient or vid
     * postfix can be mistaken for part of it. {@link #REPLY_INST_TID} mints it on the far side; the socket's
     * round-trip router ({@code WebSocketObj.router}) is the only reader, and it fills the waiting slot with
     * {@code noobj}. The spelling is reserved on the wire, so a program that deliberately answers this uri is read
     * as nothing.
     */
    public static final fURI NOOBJ_SENTINEL = f("/wire/noobj");

    /**
     * Whether an inbound obj is the absent-answer mark (see {@link #NOOBJ_SENTINEL}).
     */
    public static boolean isNoobjSentinel(final Obj obj) {
        return obj.isUri() && obj.uriValue().equals(NOOBJ_SENTINEL);
    }

    /**
     * The one spelling of "up", so {@code move()} and {@code move(<~::..>)} cannot come to mean different things.
     */
    private static final fURI UP = f("~::..");

    /**
     * the current machine, as a frame instruction addresses it: a cut to {@code ~} stays where it is
     */
    private static final fURI HERE = f("~");

    public static final fURI MACH_THREAD_TID = MACH_ISA_TID.extend("thread");
    public static final fURI MACH_VIRTUAL_THREAD_TID = MACH_THREAD_TID.extend("virtual");
    public static final fURI MACH_CORE_THREAD_TID = MACH_THREAD_TID.extend("core");
    public static final fURI FACTORY_TID = MACH_ISA_TID.extend("factory");
    public static final fURI THREAD_EXECUTOR_TID = MACH_ISA_TID.extend("thread_executor");
    /// /// PEERS AND THE NETWORK /// ///
    /**
     * THE URI REFINEMENTS the peer and listener types are built from. They refine {@code uri::T}, so their tids extend
     * URI_TID (a type NAME), never MACH_ISA_TID: the machine ISA owns them because only its component types use them,
     * not because they are machine TYPES.
     */
    public static final fURI AUTHORITY_TID = URI_TID.extend("authority");

    public static final fURI ORIGIN_TID = URI_TID.extend("origin");
    public static final fURI PATH_ENCODING_TID = URI_TID.extend("path_encoding");
    public static Type AUTHORITY_TYPE;
    public static Type ORIGIN_TYPE;
    public static Type PATH_ENCODING_TYPE;
    public static final fURI PEER_TID = MACH_ISA_TID.extend("peer");

    public static Type PEER_TYPE;
    public static final fURI LISTENER_TID = MACH_ISA_TID.extend(LISTENER);
    public static Type LISTENER_TYPE;
    public static final fURI NETWORK_SUPERVISOR_TID = MACH_ISA_TID.extend("network_supervisor");
    public static Type NETWORK_SUPERVISOR_TYPE;
    public static final fURI ID_CLIENT_TID = MACH_ISA_TID.extend("id_client");
    public static Type ID_CLIENT_TYPE;

    public static final Type FACTORY_TYPE =
            TypeBuilder.build().tid(REC_TID).vid(FACTORY_TID).create();

    /// //////////////////////////////////////////////////////////////////////
    public static Type THREAD_EXECUTOR_TYPE;
    public static final Type MACH_MONAD_TYPE =
            TypeBuilder.build().tid(LST_TID).vid(MACH_MONAD_TID).create();
    public static Type MACH_VIRTUAL_THREAD_TYPE;
    // Common thread predicate shared by core and virtual, and refined by computer::T: DATA ONLY (Marko, 2026-12-09).
    // What a thread does is asked of it by instruction (stop, pause, resume, yield) and read off it by instruction
    // (state, runtime, await), never written into it
    public static final Type MACH_THREAD_TYPE = TypeBuilder.build()
            .tid(REC_TID)
            .vid(MACH_THREAD_TID)
            .isaPredicate(
                    rec(
                            uri(CODE),
                            T(ALL),
                            uri(SOURCE).maybe(),
                            URI_TYPE,
                            uri(TIME).maybe(),
                            DATETIME_TYPE,
                            uri(LOOP).maybe(),
                            TIME_TYPE,
                            uri(RHS).maybe(),
                            T(ALL.maybeSome())),
                    Map.of(
                            uri(CODE), "the thread's executing code",
                            uri(TIME).maybe(), "the datetime::T when the thread was started",
                            uri(LOOP).maybe(), "delay to repeat code evaluation (default is evaluate once)",
                            uri(RHS).maybe(), "the right-hand side: the last result the thread produced, projected as thread>>rhs"))
            .desc("the thread base type")
            .create();
    public static Type MACH_CORE_THREAD_TYPE;
    public static Type MACH_MACHINE_TYPE;

    public static final fURI MACH_MACHINE_COMPONENT_TID = MACH_ISA_TID.extend(COMPONENT);
    // the processor family — the architecture contract (apply(code)->computer) and the concrete swarm strategy
    public static final fURI MACH_PROCESSOR_TID = MACH_MACHINE_COMPONENT_TID.extend(PROCESSOR);
    public static final fURI MACH_SWARM_PROCESSOR_TID = MACH_PROCESSOR_TID.extend("swarm_processor");
    public static Type MACH_PROCESSOR_TYPE;
    public static Type MACH_SWARM_PROCESSOR_TYPE;
    // the computer family — the computing instance the architecture mints (a watchdog thread + workers + a cache)
    public static final fURI MACH_COMPUTER_TID = MACH_PROCESSOR_TID.extend(COMPUTER);
    public static final fURI MACH_SWARM_COMPUTER_TID = MACH_COMPUTER_TID.extend("swarm_computer");
    public static Type MACH_COMPUTER_TYPE;
    public static Type MACH_SWARM_COMPUTER_TYPE;
    // the tracer — the processor's diagnostics: stack traces, computational tracing, control of its stack
    public static final fURI MACH_TRACER_TID = MACH_PROCESSOR_TID.extend(TRACER);
    public static Type MACH_TRACER_TYPE;
    // the analyzer — any component's statistics: the analysis it has measured, and the settings it publishes it by
    public static final fURI MACH_ANALYZER_TID = MACH_MACHINE_COMPONENT_TID.extend(ANALYZER);
    public static Type MACH_ANALYZER_TYPE;
    public static Type MACH_ANALYSIS_TYPE;
    public static Type MACH_COUNTER_TYPE;
    public static Type MACH_GAUGE_TYPE;
    public static Type MACH_TIMER_TYPE;
    // the compiler family — structural apply(source)->code contract, then the four stage families it composes
    public static final fURI MACH_COMPILER_TID = MACH_MACHINE_COMPONENT_TID.extend(COMPILER);
    public static Type MACH_COMPILER_TYPE;
    public static final fURI MACH_DECISION_TID = MACH_COMPILER_TID.extend("decision");

    // the structure branch and its stage contracts, each with a concrete default
    public static final fURI MACH_STRUCTURE_TID = MACH_MACHINE_COMPONENT_TID.extend(STRUCTURE);
    public static final fURI MACH_STRUCT_TID = MACH_ISA_TID.extend("struct");
    public static final fURI MACH_STRUCT_PARTITION_TID = MACH_STRUCT_TID.extend("partition");
    public static final fURI MACH_STRUCT_PLACEMENT_TID = MACH_STRUCT_TID.extend(PLACEMENT);
    public static final fURI MACH_STRUCT_OWNER_TID = MACH_STRUCT_TID.extend(OWNER);
    public static final fURI MACH_STRUCT_LANE_TID = MACH_STRUCT_TID.extend("lane");
    public static final fURI MACH_STRUCTURE_LOWER_INST_TID = MACH_INST_TID.extend(LOWER);
    public static final fURI MACH_STRUCTURE_OWNERS_INST_TID = MACH_INST_TID.extend(OWNERS);
    public static final fURI MACH_PARTITIONER_TID = MACH_STRUCTURE_TID.extend(PARTITIONER);
    public static final fURI MACH_ADDRESS_PARTITIONER_TID = MACH_PARTITIONER_TID.extend("address_partitioner");
    public static final fURI MACH_ASSIGNER_TID = MACH_STRUCTURE_TID.extend(ASSIGNER);
    public static final fURI MACH_ROUTE_ASSIGNER_TID = MACH_ASSIGNER_TID.extend("route_assigner");
    public static final fURI MACH_REFERENCER_TID = MACH_STRUCTURE_TID.extend(REFERENCER);
    public static final fURI MACH_ADDRESS_REFERENCER_TID = MACH_REFERENCER_TID.extend("address_referencer");
    public static final fURI MACH_VALIDATOR_TID = MACH_STRUCTURE_TID.extend(VALIDATOR);
    public static final fURI MACH_ADDRESS_VALIDATOR_TID = MACH_VALIDATOR_TID.extend("address_validator");
    public static Type MACH_STRUCTURE_TYPE;
    public static Type MACH_PARTITIONER_TYPE;
    public static Type MACH_ADDRESS_PARTITIONER_TYPE;
    public static Type MACH_ASSIGNER_TYPE;
    public static Type MACH_ROUTE_ASSIGNER_TYPE;
    public static Type MACH_REFERENCER_TYPE;
    public static Type MACH_ADDRESS_REFERENCER_TYPE;
    public static Type MACH_VALIDATOR_TYPE;
    public static Type MACH_ADDRESS_VALIDATOR_TYPE;
    // the parser family — structural parse(source)->obj contract, the first stage and the one that
    // runs before there is any code: it is what source text has instead of a type
    public static final fURI MACH_PARSER_TID = MACH_MACHINE_COMPONENT_TID.extend(PARSER);
    public static final fURI MACH_MTRON_PARSER_TID = MACH_PARSER_TID.extend("mtron_parser");
    public static Type MACH_PARSER_TYPE;
    public static Type MACH_MTRON_PARSER_TYPE;
    // the rewriter family — structural rewrite(code)->code contract, concrete fixpoint strategy
    public static final fURI MACH_REWRITER_TID = MACH_MACHINE_COMPONENT_TID.extend(REWRITER);
    public static final fURI MACH_FIXPOINT_REWRITER_TID = MACH_REWRITER_TID.extend("fixpoint_rewriter");
    public static final fURI MACH_IDENTITY_REWRITER_TID = MACH_REWRITER_TID.extend("identity_rewriter");
    public static Type MACH_REWRITER_TYPE;
    public static Type MACH_FIXPOINT_REWRITER_TYPE;
    public static Type MACH_IDENTITY_REWRITER_TYPE;
    // a rewrite rule as a first-class value, the morphism path → path: a path::T out-edge, or law_shard's plan
    public static final fURI MACH_PLAN_TID = MACH_ISA_TID.extend("plan");
    public static Type MACH_PLAN_TYPE;
    // the resolver family — structural resolve(code)->code contract, concrete scoring + firstfind strategies
    public static final fURI MACH_RESOLVER_TID = MACH_MACHINE_COMPONENT_TID.extend(RESOLVER);
    public static final fURI MACH_IDENTITY_RESOLVER_TID = MACH_RESOLVER_TID.extend("identity_resolver");
    public static final fURI MACH_SCORING_RESOLVER_TID = MACH_RESOLVER_TID.extend("scoring_resolver");
    public static final fURI MACH_FIRSTFIND_RESOLVER_TID = MACH_RESOLVER_TID.extend("firstfind_resolver");
    public static Type MACH_RESOLVER_TYPE;
    public static Type MACH_IDENTITY_RESOLVER_TYPE;
    public static Type MACH_SCORING_RESOLVER_TYPE;
    public static Type MACH_FIRSTFIND_RESOLVER_TYPE;
    // the selector + binder families — the resolver's two collaborators: pick the candidates, then
    // make one of them concrete. Both are strategies the resolver composes, not stages of their own.
    public static final fURI MACH_SELECTOR_TID = MACH_MACHINE_COMPONENT_TID.extend(SELECTOR);
    public static final fURI MACH_SPECIFICITY_SELECTOR_TID = MACH_SELECTOR_TID.extend("specificity_selector");
    public static final fURI MACH_FIRSTFIND_SELECTOR_TID = MACH_SELECTOR_TID.extend("firstfind_selector");
    public static final fURI MACH_BINDER_TID = MACH_MACHINE_COMPONENT_TID.extend(BINDER);
    public static final fURI MACH_GENERIC_BINDER_TID = MACH_BINDER_TID.extend("generic_binder");
    public static Type MACH_SELECTOR_TYPE;
    public static Type MACH_SPECIFICITY_SELECTOR_TYPE;
    public static Type MACH_FIRSTFIND_SELECTOR_TYPE;
    public static Type MACH_BINDER_TYPE;
    public static Type MACH_GENERIC_BINDER_TYPE;
    // the typer family — structural typer
    public static final fURI MACH_TYPER_TID = MACH_MACHINE_COMPONENT_TID.extend(TYPER);
    public static Type MACH_TYPER_TYPE;
    // memory — the machine's address space: relative bindings plus the index of absolute spaces
    public static final fURI MACH_MEMORY_TID = MACH_MACHINE_COMPONENT_TID.extend(MEMORY);
    public static Type MACH_MEMORY_TYPE;
    // network — the machines a machine knows (the roster's addresses) and the peers it has dialed (their clients)
    public static final fURI MACH_NETWORK_TID = MACH_MACHINE_COMPONENT_TID.extend(NETWORK);
    public static Type MACH_NETWORK_TYPE;
    public static Type MACH_MACHINE_COMPONENT_TYPE;
    public static final fURI MACH_DISCOVERY_TID = MACH_NETWORK_TID.extend(DISCOVERY);
    public static Type MACH_DISCOVERY_TYPE;

    public machInstSet() {
        super(mutableMap(uri(PATTERN), uri(MACH_ISA_TID.extend(ALL))), INSTSET_TID, MACH_ISA_TID);
    }

    // A record pattern with a type as its key asks for one matching entry.
    // A decision holds every named candidate, operation estimate and mismatch to its declared shape.
    private static Type decisionEntries(final Rec shape) {
        return T(REC_TID, null, instLambda(lst(shape), (lhs, inst) ->
                lhs.isRec() && lhs.asRec().elements().allMatch(entry ->
                        entry.first().isUri() && entry.second().isRec() && entry.second().test(inst.arg(0)))
                        ? lhs : noobj()), null);
    }

    private static Type decisionType() {
        final Rec cost = rec(
                uri("requests").maybe().asUri(), INT_TYPE,
                uri("wire_bytes").maybe(), INT_TYPE,
                uri("storage_bytes").maybe(), INT_TYPE,
                uri("latency_ns").maybe(), INT_TYPE);
        final Rec candidate = rec(
                uri(STRUCTURE), REC_TYPE,
                uri(CODE), CODE_TYPE,
                uri(ANALYSIS), MACH_ANALYSIS_TYPE,
                uri("validation"), rec(
                        uri("walks"), T(MACH_STRUCT_PARTITION_TID),
                        uri("errors").maybe(), REC_TYPE,
                        uri("mismatches"), decisionEntries(rec(
                                uri("expected"), T(ALL_STAR), uri("actual"), T(ALL_STAR)))),
                uri(COST), rec(uri("setup"), cost, uri("per_operation"), decisionEntries(cost)));
        return TypeBuilder.build().tid(REC_TID)
                .vid(MACH_DECISION_TID, "a compiler decision comparing arrangements and their process code")
                .isaPredicate(
                        TypeBuilder.DocArg.of(uri("reads"), T(MACH_STRUCT_PARTITION_TID),
                                "the required logical reads, including walks that recover keys and relationships"),
                        TypeBuilder.DocArg.of(uri("workload"), REC_TYPE, "the mix and frequencies of operations"),
                        TypeBuilder.DocArg.of(uri("resources"), REC_TYPE, "the resource measurements for this workload"),
                        TypeBuilder.DocArg.of(uri("objective"), REC_TYPE, "the criteria used to compare costs"),
                        TypeBuilder.DocArg.of(uri("candidates"), decisionEntries(candidate),
                                "each candidate name maps to its layout, process code, merged analysis, sampled walks and mismatches by read, one-time setup and movement cost, and cost per operation"),
                        TypeBuilder.DocArg.of(uri("selection").maybe(), rec(uri("choice"), URI_TYPE, uri(REASON), STR_TYPE),
                                "the chosen candidate name and reason, supplied after selection"))
                .create();
    }

    @Override
    public void setup() {
        // Publish these types at their full addresses through the instruction set's pending writes.
        // The structure vocabulary can acquire its public short names independently.
        TypeBuilder.build().tid(LST_TID)
                .vid(MACH_STRUCT_PARTITION_TID, "ordered logical read addresses")
                .predicate(instLambda(lst(), (lhs, inst) ->
                        lhs.isLst() && lhs.lstValue().stream().allMatch(Obj::isUri) ? lhs : noobj()))
                .create();
        TypeBuilder.build().tid(LST_TID)
                .vid(MACH_STRUCT_PLACEMENT_TID, "ordered relations from a place to a target read address")
                .predicate(instLambda(lst(), (lhs, inst) -> Assigner.Helper.isPlacement(lhs) ? lhs : noobj()))
                .create();
        TypeBuilder.build().tid(LST_TID)
                .vid(MACH_STRUCT_OWNER_TID, "ordered relations from a resolved owner to its local read address")
                .predicate(instLambda(lst(), (lhs, inst) -> Assigner.Helper.isPlacement(lhs) ? lhs : noobj()))
                .create();
        TypeBuilder.build().tid(REC_TID)
                .vid(MACH_STRUCT_LANE_TID, "one execution lane of an arranged run")
                .isaPredicate(
                        TypeBuilder.DocArg.of(uri(PLACE), URI_TYPE, "the execution place"),
                        TypeBuilder.DocArg.of(uri(KEY), URI_TYPE, "the key used to assign input"),
                        TypeBuilder.DocArg.of(uri(FROM).maybe().asUri(), URI_TYPE, "the owner's local read address"),
                        TypeBuilder.DocArg.of(uri(START).maybe().asUri(), T(ALL_STAR), "the literal seed of the lane"),
                        TypeBuilder.DocArg.of(uri(SPAN).maybe().asUri(), LST_TYPE, "the inclusive bounds of the lane's index range"))
                .create();
        this.jvm()
                .putAll(
                        mutableMap(
                                uri(PATTERN), uri(MACH_ISA_TID.extend(ALL)),
                                uri(TYPE),
                                        lst(
                                                SPACE_TYPE,
                                                FACTORY_TYPE,
                                                M_FACTORY_TYPE,
                                                /////////////////////////
                                                MACH_MACHINE_COMPONENT_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(MACH_MACHINE_COMPONENT_TID)
                                                        .isaPredicate(rec(
                                                                uri(MACHINE)
                                                                        .maybe()
                                                                        .asUri(),
                                                                T(MACH_MACHINE_TID)))
                                                        .create(),
                                                // machine::T — the container: an ISA + a compiler + a processor
                                                // the processor family — structural apply(code)->obj contract, nominal
                                                // monad marker, concrete swarm strategy
                                                MACH_PROCESSOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_PROCESSOR_TID,
                                                                "the processor contract of machine::T — a machine's execution axis and the sibling of its compiler: the compiler decides what a program means, the processor runs the code::T the compiler produced. Each evaluation runs in a computer the processor mints, and the processor files every fail no evaluation caught. A pushed machine gets a fresh processor of its parent's architecture, so its computers and fail stacks are its own.")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(TRACER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_TRACER_TID),
                                                                        uri(ANALYZER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_ANALYZER_TID)),
                                                                Map.of(
                                                                        uri(TRACER)
                                                                                        .maybe(),
                                                                                "the processor's diagnostics (tracer::T), as the compiler's typer is its type checking: a pushed machine's processor carries a copy of its parent's",
                                                                        uri(ANALYZER)
                                                                                        .maybe(),
                                                                                "the processor's statistics (analyzer::T), the machine's evaluations at ~::proc/analyzer/analysis: eval counts each run as it starts, time times it to its end, fail counts each fail filed. With profile=>true each evaluation is profiled into an analyzer of its own, held by its computer at ~::proc/comp/<n>/analyzer (apply, flow, per_inst, resolve, rewrite, repeat, cache). Written noobj, it is switched off"))
                                                        .slots(
                                                                mutableMap(
                                                                        uri(COMP),
                                                                        "the computers this processor minted, one per evaluation, by number: comp/<n>, every running one and the newest "
                                                                                + BasicSwarmProcessor.HISTORY
                                                                                + " of the rest; an evaluation's uncaught fails are filed in its computer's stack, comp/<n>/fail, and a profiled evaluation's statistics are its computer's analyzer, comp/<n>/analyzer",
                                                                        uri("fail"),
                                                                        "the machine's fail stack: an uncaught fail raised outside any evaluation, keyed by ?incrq; read with @ to keep each fail's address, so that catching it removes it"))
                                                        .create(),
                                                MACH_SWARM_PROCESSOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_PROCESSOR_TID)
                                                        .vid(MACH_SWARM_PROCESSOR_TID)
                                                        .constructor(machine -> BasicSwarmProcessor.processor(
                                                                machine.jvm(), machine.tid(), machine.vid()))
                                                        .desc(
                                                                "the swarm architecture: mints a swarm computer per apply(code), which schedules independently executing monads across the code inst chain; barriers synchronize them, and the objects of the halted monads are the result")
                                                        .create(),
                                                // the computer family — the computing instance the architecture mints
                                                MACH_COMPUTER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_THREAD_TID)
                                                        .vid(
                                                                MACH_COMPUTER_TID,
                                                                "the computing instance a processor mints for one evaluation: a thread::T (Marko, 2026-12-09: a computer lines up with a thread, and anything else is its extension) whose one cycle is a run of its code and whose cache is the state of the run; the computer that ran answers with its rhs (the address ~::proc/comp/<n> holds the re-coded copy a run files as it starts). It pauses between monad steps, and it runs once: loop is refused")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(CODE),
                                                                        ALL_TYPE,
                                                                        uri(CACHE)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        REC_TYPE,
                                                                        uri(ANALYZER)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        T(MACH_ANALYZER_TID)),
                                                                Map.of(
                                                                        uri(CODE), "the code::T the computer runs",
                                                                        uri(CACHE)
                                                                                        .maybe(),
                                                                                "the state of the run",
                                                                        uri(ANALYZER)
                                                                                        .maybe(),
                                                                                "the evaluation's profile (analyzer::T), when it was profiled: by a processor whose analyzer has profile=>true, or by a profile() it ran -- the first computer minted under a profile holds it"))
                                                        .create(),
                                                MACH_SWARM_COMPUTER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_COMPUTER_TID)
                                                        .vid(
                                                                MACH_SWARM_COMPUTER_TID,
                                                                "the swarm processor's computer: monads move along the instruction chain independently, a barrier gathers them, and the halted monads are the result")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(CACHE)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        rec(
                                                                                uri(HALTED)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(ALL.maybeSome()),
                                                                                uri(RUN).maybe(),
                                                                                T(ALL.maybeSome()),
                                                                                uri(BARRIER)
                                                                                        .maybe(),
                                                                                LST_TYPE)),
                                                                Map.of(
                                                                        uri(CACHE)
                                                                                        .maybe(),
                                                                                "the three monad streams that are the state of the computation",
                                                                        uri(f(CACHE).extend(RUN))
                                                                                        .maybe(),
                                                                                "the monads still computing (inst x obj)",
                                                                        uri(f(CACHE).extend(HALTED))
                                                                                        .maybe(),
                                                                                "the monads that halted, the result (inst0 x obj)",
                                                                        uri(f(CACHE).extend(BARRIER))
                                                                                        .maybe(),
                                                                                "the ordered barriers of the code, a lst[monad]"))
                                                        .constructor(arg -> new BasicSwarmComputer(
                                                                arg.asRec().jvm(), MACH_SWARM_COMPUTER_TID, arg.vid()))
                                                        .create(),
                                                // the tracer — the processor's diagnostics, in the typer's form: its
                                                // state is its stack field
                                                MACH_TRACER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_TRACER_TID,
                                                                "the processor's diagnostics, in the form of the compiler's typer: stack traces on an uncaught fail::T (mtron's and java's), computational tracing (in development), and control of the processor's stack. Its stages surface the java state an mtron instruction triggers but cannot introspect. The state is its stack field, at ~::proc/tracer/stack, and the boot default is every point off.")
                                                        // every slot is optional: a BasicTracer is checked against this
                                                        // type while its rec is
                                                        // still empty (MObj's constructor), and an absent point reads
                                                        // the boot default
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(Tracer.STACK)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        rec(
                                                                                uri(Tracer.MTRON_STACK.name())
                                                                                                .maybe()
                                                                                                .asUri(),
                                                                                        BOOL_TYPE,
                                                                                uri(Tracer.JAVA_STACK.name())
                                                                                                .maybe(),
                                                                                        BOOL_TYPE),
                                                                        T(f(TIMEOUT)
                                                                                .maybe()),
                                                                        rec(
                                                                                uri("future")
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                TIME_TYPE)),
                                                                Map.of(
                                                                        uri("timeout")
                                                                                .maybe(),
                                                                        "various processor timeout checkpoints",
                                                                        uri(Tracer.STACK)
                                                                                .maybe(),
                                                                        "the trace points: mtron_stack (render mtron stack traces on an uncaught fail::T), java_stack (render java stack traces on an uncaught fail::T)"))
                                                        // the tracer fills in its rec, so it gets a copy, never the
                                                        // caller's
                                                        .constructor(arg -> new BasicTracer(
                                                                mutableMap(arg.asRec()
                                                                        .jvm()),
                                                                MACH_TRACER_TID,
                                                                arg.vid()))
                                                        .create(),
                                                // the analysis a component measures, and the three meters it is made
                                                // of: a meter's tid IS its kind
                                                MACH_ANALYSIS_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(
                                                                Analysis.ANALYSIS_TID,
                                                                "what a component has measured: a rec whose paths are probes and whose leaves are meters (counter::T, gauge::T, timer::T). Derived values -- rates, means, ratios -- are computed from it, never stored in it, so two analyses merge: counters add, timers combine, a gauge keeps the later reading.")
                                                        .example(
                                                                "*~::net/analyzer/analysis/wire   [-- the frames that crossed this machine's sockets, each way --]")
                                                        .create(),
                                                decisionType(),
                                                MACH_COUNTER_TYPE = TypeBuilder.build()
                                                        .tid(NAT_TID)
                                                        .vid(
                                                                Analysis.COUNTER_TID,
                                                                "a monotonic count: how many times something happened since the meter was born")
                                                        .create(),
                                                MACH_GAUGE_TYPE = TypeBuilder.build()
                                                        .tid(REAL_TID)
                                                        .vid(
                                                                Analysis.GAUGE_TID,
                                                                "a point-in-time value, read as it stands: the one meter that is no monoid")
                                                        .create(),
                                                MACH_TIMER_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(
                                                                Analysis.TIMER_TID,
                                                                "a distribution of durations, in nanoseconds: how many were observed and their total, least and greatest")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(COUNT),
                                                                        INT_TYPE,
                                                                        uri(TOTAL),
                                                                        INT_TYPE,
                                                                        uri(MIN),
                                                                        INT_TYPE,
                                                                        uri(MAX),
                                                                        INT_TYPE),
                                                                Map.of(
                                                                        uri(COUNT), "how many durations were observed",
                                                                        uri(TOTAL),
                                                                                "their sum, in nanoseconds (total/count is the mean)",
                                                                        uri(MIN), "the shortest, in nanoseconds",
                                                                        uri(MAX), "the longest, in nanoseconds"))
                                                        .create(),
                                                // the analyzer — any component's statistics, in the typer's and the
                                                // tracer's form: its state is its
                                                // analysis, derived as it is read, and its settings sit beside it
                                                MACH_ANALYZER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_ANALYZER_TID,
                                                                "a component's statistics, at ~::<component>/analyzer: its analysis (what it has measured, derived as it is read), the step it publishes that analysis at to ~::+/analyzer/analysis?subq subscribers, and whether the component's costly instrumentation is on. The producer records in java, where the thing it counts happens, and never through a write. Off is noobj: written at the analyzer, it removes it (a rec written later installs a new one); written at analysis/<probe>, it mutes that probe and its subtree, and any other value written there lifts the mute.")
                                                        // every slot is optional: a BasicAnalyzer is checked against
                                                        // this type while its rec is
                                                        // still empty (MObj's constructor)
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(ANALYSIS)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                ALL_TYPE,
                                                                        uri(STEP)
                                                                                        .maybe(),
                                                                                INT_TYPE,
                                                                        uri(PROFILE)
                                                                                        .maybe(),
                                                                                BOOL_TYPE,
                                                                        uri("mute")
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                ALL_TYPE,
                                                                        uri("cap")
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                ALL_TYPE,
                                                                        uri("request")
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                ALL_TYPE),
                                                                Map.of(
                                                                        uri(ANALYSIS)
                                                                                        .maybe(),
                                                                                "the analysis::T the component has measured, built from its meters each time it is read",
                                                                        uri("mute")
                                                                                        .maybe(),
                                                                                "the probes muted (written noobj at analysis/<probe>), a lst of uris read as they stand; an analyzer built from another's rec, as a pushed machine's is, starts with its mutes",
                                                                        uri("cap")
                                                                                        .maybe(),
                                                                                "an analq's analyzer only: the cap its space declared, analq::[event=>meter::T, max=>int::T], the widest request an address may make",
                                                                        uri("request")
                                                                                        .maybe(),
                                                                                "an analq's analyzer only: the addresses that asked to be measured, each => the analysis::[event=>meter::T] it asked for; their readings are under analysis/addr/<labels>/<path>",
                                                                        uri(STEP)
                                                                                        .maybe(),
                                                                                "the milliseconds a publication waits to gather the changes behind it (default 250): a subscriber hears at most one analysis per step",
                                                                        uri(PROFILE)
                                                                                        .maybe(),
                                                                                "whether the component's costly instrumentation is on (default false): the processor's per-monad timings"))
                                                        .example(
                                                                "*~::proc/analyzer/analysis   [-- the machine's evaluations: eval, time, fail --]",
                                                                "~::proc/analyzer/analysis/time -> noobj   [-- stop timing evaluations --]",
                                                                "~::net/analyzer/analysis?subq -> sub::[code=>>>1.to(/usr/wire)]   [-- each published analysis lands at /usr/wire --]")
                                                        .constructor(arg -> new BasicAnalyzer(
                                                                mutableMap(arg.asRec()
                                                                        .jvm()),
                                                                MACH_ANALYZER_TID,
                                                                arg.vid()))
                                                        .create(),
                                                MACH_PARTITIONER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_PARTITIONER_TID, "the compiler stage that decomposes a source into logical parts in read order")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(APPLY).maybe().asUri(), INST_TYPE, "the instruction that produces the record of logical parts"),
                                                                TypeBuilder.DocArg.of(uri(PROJECTION).maybe().asUri(), INST_TYPE, "maps an object to the key of its part, defaulting to the last segment of its vid"))
                                                        .constructor(arg -> new AddressPartitioner(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_ADDRESS_PARTITIONER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_PARTITIONER_TID)
                                                        .vid(MACH_ADDRESS_PARTITIONER_TID, "the default partitioner, which splits a literal uri into aligned terms and keeps tagged projections together")
                                                        .constructor(arg -> new AddressPartitioner(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_ASSIGNER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_ASSIGNER_TID, "the compiler stage that assigns logical parts to places")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(APPLY).maybe().asUri(), INST_TYPE, "the instruction from logical parts to place and address pairs"),
                                                                TypeBuilder.DocArg.of(uri(ROUTER).maybe().asUri(), INST_TYPE, "maps a key anchored at its logical write address to a target prefix or address, defaulting to the space route"))
                                                        .constructor(arg -> new RouteAssigner(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_ROUTE_ASSIGNER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_ASSIGNER_TID)
                                                        .vid(MACH_ROUTE_ASSIGNER_TID, "the default assigner, which obtains placement from space routes")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(PLACER).maybe().asUri(), INST_TYPE, "places one literal part"),
                                                                TypeBuilder.DocArg.of(uri(PLACEMENT).maybe().asUri(), INST_TYPE, "returns the route, the ordered target addresses, and any known hash weights"),
                                                                TypeBuilder.DocArg.of(uri(SAME_PLACEMENT).maybe().asUri(), INST_TYPE, "compares two known hash placements by destination and weight"))
                                                        .constructor(arg -> new RouteAssigner(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_REFERENCER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_REFERENCER_TID, "the compiler stage that rewrites the references of a read arrangement")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(APPLY).maybe().asUri(), INST_TYPE, "the instruction from one arrangement to another"),
                                                                TypeBuilder.DocArg.of(uri(REWRITE).maybe().asUri(), INST_TYPE, "lowers a placed part to write code, defaulting to a write of its payload at the target"))
                                                        .constructor(arg -> new AddressReferencer(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_ADDRESS_REFERENCER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_REFERENCER_TID)
                                                        .vid(MACH_ADDRESS_REFERENCER_TID, "the default referencer, which derives owner-local references")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(FROM).maybe().asUri(), INST_TYPE, "localizes the address of an owner read and preserves its routing budget"),
                                                                TypeBuilder.DocArg.of(uri(TO).maybe().asUri(), INST_TYPE, "marks a write whose placement has already been established"))
                                                        .constructor(arg -> new AddressReferencer(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_VALIDATOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_VALIDATOR_TID, "the compiler stage that checks a read arrangement")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(APPLY).maybe().asUri(), INST_TYPE, "the instruction from an arrangement to its validity as a bool"),
                                                                TypeBuilder.DocArg.of(uri("sample").maybe(), INST_TYPE, "compares logical walks through the reference and candidate views and returns their mismatches"))
                                                        .constructor(arg -> new AddressValidator(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_ADDRESS_VALIDATOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_VALIDATOR_TID)
                                                        .vid(MACH_ADDRESS_VALIDATOR_TID, "the default validator, which checks that each read part has a place and an address")
                                                        .constructor(arg -> new AddressValidator(arg.asRec(), arg.vid()))
                                                        .create(),
                                                MACH_STRUCTURE_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_STRUCTURE_TID, "the structure branch of compiler::T, with stages for read arrangement and write lowering")
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(uri(PARTITIONER).maybe().asUri(), T(MACH_PARTITIONER_TID), "decomposes the logical read, defaults to address_partitioner::T"),
                                                                TypeBuilder.DocArg.of(uri(ASSIGNER).maybe().asUri(), T(MACH_ASSIGNER_TID), "places the parts, defaults to route_assigner::T"),
                                                                TypeBuilder.DocArg.of(uri(REFERENCER).maybe().asUri(), T(MACH_REFERENCER_TID), "derives the references for the arrangement, defaults to address_referencer::T"),
                                                                TypeBuilder.DocArg.of(uri(VALIDATOR).maybe().asUri(), T(MACH_VALIDATOR_TID), "checks the arrangement, defaults to address_validator::T"))
                                                        .constructor(arg -> new StructureCompiler(arg.asRec(), arg.vid()))
                                                        .inst(
                                                                MACH_STRUCTURE_LOWER_INST_TID.dom(MACH_STRUCTURE_TID).rng(REC_TID),
                                                                lst(ALL_TYPE, T(URI_TID.maybe())),
                                                                (lhs, inst) -> rec(CODE, lhs.<StructureCompiler>as().lower(inst.arg(0), inst.arg(1))),
                                                                "return one value's write program in a code field, optionally appending its key to a supplied destination root")
                                                        .inst(
                                                                MACH_INST_TID.extend("decide").dom(MACH_STRUCTURE_TID).rng(MACH_DECISION_TID),
                                                                lst(REC_TYPE, LST_TYPE, REC_TYPE),
                                                                (lhs, inst) -> lhs.<StructureCompiler>as().decide(inst.arg(0).asRec(), inst.arg(1).asLst(), inst.arg(2).asRec()),
                                                                "compare named layouts mapping logical keys to subtree addresses for one scan; sample the relative reads against the reference record and select the admissible layout with the fewest subtree reads")
                                                        .inst(
                                                                MACH_STRUCTURE_OWNERS_INST_TID.dom(MACH_STRUCTURE_TID).rng(REC_TID),
                                                                lst(URI_TYPE),
                                                                (lhs, inst) -> lhs.<StructureCompiler>as().owners(inst.arg(0)),
                                                                "group owner-local read addresses by their owner, combining each owner's URI terms")
                                                        .example(
                                                                "structure::[=>]",
                                                                "~::compiler/structure/create([=>]) [-- fresh stages with default write hooks --]",
                                                                "structure::[assigner=>route_assigner::[=>]]")
                                                        .create(),
                                                // the compiler family — structural apply(source)->code contract holding
                                                // its four stages
                                                MACH_COMPILER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_COMPILER_TID,
                                                                "the compiler contract of machine::T — a machine's lowering axis, source to code::T, composed of four atomic overridable stages: the stages are the vocabulary and these rec entries are the wiring, all optional and each defaulting when absent, so a compiler is its composition rather than an algorithm. compiler.apply runs the default schedule — parse → rewrite → resolve → type — each stage handed the whole of what the last produced and returning the same, and the processor is the sibling that then runs what the compiler produced. Only the parse stage accepts anything but code — source text, or an already-parsed obj it lifts as it stands instead of re-reading; every stage returns code::T. A compiler is constructed from its stages, and a bare compiler::[=>] is the default compiler.")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(PARSER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_PARSER_TID),
                                                                        uri(REWRITER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_REWRITER_TID),
                                                                        uri(RESOLVER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_RESOLVER_TID),
                                                                        uri(TYPER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_TYPER_TID),
                                                                        uri(STRUCTURE).maybe().asUri(),
                                                                                T(MACH_STRUCTURE_TID)),
                                                                Map.of(
                                                                        uri(PARSER)
                                                                                        .maybe(),
                                                                                "the first stage — source text to obj, and the identity for anything that is not a str, so a compiler accepts a program's text or its parsed obj alike: mtron_parser::T by default",
                                                                        uri(REWRITER)
                                                                                        .maybe(),
                                                                                "the second stage — the code::T to code::T lowering that runs before any type is resolved: fixpoint_rewriter::T by default (every registered rewrite rule to a stable fixpoint), identity_rewriter::T for a compiler that wants no rewrites",
                                                                        uri(RESOLVER)
                                                                                        .maybe(),
                                                                                "the third stage — the walk that threads each inst's range into the next inst's domain, delegating per inst to a selector (which candidates) and a binder (make one concrete): scoring_resolver::T by default",
                                                                        uri(TYPER)
                                                                                        .maybe(),
                                                                                "the fourth stage — the per-machine runtime type assertions (inst_dom, inst_rng, type_pred), carried in the machine's {@code ::compiler/typer/check}, not a global registry",
                                                                        uri(STRUCTURE).maybe(),
                                                                                "the structure branch, whose stages describe and place reads"))
                                                        .constructor(arg -> new BasicCompiler(
                                                                BasicCompiler.stages(arg.asRec()
                                                                        .jvm()),
                                                                MACH_COMPILER_TID,
                                                                arg.vid()))
                                                        .example(
                                                                "compiler::[rewriter=>fixpoint_rewriter::[max=>3],resolver=>scoring_resolver::[=>]]   [-- wire the stages that matter; parser and typer default --]",
                                                                "compiler::[parser=>mtron_parser::[=>]]   [-- name the read stage explicitly --]",
                                                                "compiler::[=>]   [-- the default compiler: mtron parse, fixpoint, scoring, typer --]")
                                                        .create(),
                                                // the parser family — structural contract, one concrete language (mtron
                                                // itself)
                                                MACH_PARSER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_PARSER_TID,
                                                                "the parse contract of compiler::T — the first stage, the only one that runs before there is any code, and the seam where a language is hosted: any language can be parsed as long as it generates code::T. Because the type system supports both object-oriented and functional designs and the language is Turing-complete, most languages can map onto mtron code::T.")
                                                        .create(),
                                                MACH_MTRON_PARSER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_PARSER_TID)
                                                        .vid(
                                                                MACH_MTRON_PARSER_TID,
                                                                "at the parse stage of compiler::T, mtron_parser::T reads metatron's own language through the mtron serializer, so what it accepts is exactly what a console line, a source file and a test row accept — the one parser metatron ships, and the compiler's default")
                                                        .constructor(arg -> new mtronParser(
                                                                arg.asRec().jvm(), MACH_MTRON_PARSER_TID, arg.vid()))
                                                        .example(
                                                                "mtron_parser::[=>]   [-- the default parse stage of compiler::T --]")
                                                        .create(),
                                                // the rewriter family — structural contract, concrete fixpoint strategy
                                                MACH_REWRITER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_REWRITER_TID,
                                                                "the rewrite contract of compiler::T — a lowering from code::T to code::T that runs before any type is resolved, so it decides what the instruction chain is: rules see generic dom/rng, and a rule-driven collapse, a native pushdown, or a distributed reduce's gather point all enter the compiled form here.")
                                                        .create(),
                                                MACH_IDENTITY_REWRITER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_REWRITER_TID)
                                                        .vid(
                                                                MACH_IDENTITY_REWRITER_TID,
                                                                "at the rewrite stage of compiler::T, identity_rewriter::T is the no-op rewriter: it returns the code unchanged — for a compiler that wants no rewrites at all, since fixpoint_rewriter::T is the default")
                                                        .constructor(arg -> IdentityRewriter.single())
                                                        .example(
                                                                "identity_rewriter::[=>]   [-- the compiler's default rewrite stage --]")
                                                        .create(),
                                                MACH_FIXPOINT_REWRITER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_REWRITER_TID)
                                                        .vid(
                                                                MACH_FIXPOINT_REWRITER_TID,
                                                                "at the rewrite stage of compiler::T, fixpoint_rewriter::T applies every rewrite rule registered by every instset, in turn, over the whole code, and repeats the pass until the code hash is unchanged for max consecutive passes, so a rule re-runs on every pass and must be idempotent")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(MAX).maybe()
                                                                                .asUri(),
                                                                        isa_(INT_TYPE)
                                                                                .else_(jnt(2))),
                                                                Map.of(
                                                                        uri(MAX).maybe(),
                                                                        "the convergence window: the number of consecutive stable passes the code must show before the fixpoint is accepted (default 2)"))
                                                        .constructor(arg -> new FixPointRewriter(
                                                                arg.asRec().jvm(),
                                                                MACH_FIXPOINT_REWRITER_TID,
                                                                arg.vid()))
                                                        .example(
                                                                "fixpoint_rewriter::[max=>3]   [-- accept the fixpoint after three stable passes --]")
                                                        .create(),
                                                // a rewrite rule as a first-class value
                                                MACH_PLAN_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(
                                                                MACH_PLAN_TID,
                                                                "a rewrite rule as a first-class plan — the morphism of the rewrite category (path → path)")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(NAME),
                                                                        URI_TYPE,
                                                                        uri(RESULT)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        ALL_TYPE, // for lambda based rewrites
                                                                        uri(CUT).maybe()
                                                                                .asUri(),
                                                                        rec(
                                                                                uri(FORM)
                                                                                                .maybe()
                                                                                                .asUri(),
                                                                                        URI_TYPE,
                                                                                uri(LAW).maybe()
                                                                                                .asUri(),
                                                                                        lst(mInstSet.LAW_TYPE),
                                                                                uri(ROLE)
                                                                                                .maybe()
                                                                                                .asUri(),
                                                                                        URI_TYPE),
                                                                        uri(WHERE)
                                                                                .maybe(),
                                                                        lst(rec(
                                                                                        // the derived token is OPTIONAL
                                                                                        // now: a rec stated in the axes
                                                                                        // alone is
                                                                                        // a plan::T (C9), and the
                                                                                        // legacy encoding is still read
                                                                                        // for one cycle
                                                                                        uri(SHAPE)
                                                                                                        .maybe()
                                                                                                        .asUri(),
                                                                                                URI_TYPE,
                                                                                        uri(TARGET)
                                                                                                        .maybe(),
                                                                                                ALL_TYPE,
                                                                                        // the decision's three axes (§1
                                                                                        // of the qparam plan): the
                                                                                        // place set
                                                                                        // (a uri, a lst of designators,
                                                                                        // or a weighted rec), the depth
                                                                                        // (a counted
                                                                                        // int, or [height, arity] for
                                                                                        // the arities a coefficient
                                                                                        // cannot spell), and
                                                                                        // the partition (a counted
                                                                                        // uri). ALL_TYPE because each
                                                                                        // axis decides its
                                                                                        // value's shape; the
                                                                                        // coefficient is ANY because a
                                                                                        // COUNTED object fails a
                                                                                        // plain <#> — the coefficient
                                                                                        // IS the axis' value (arity,
                                                                                        // part count) and
                                                                                        // the type's own coefficient is
                                                                                        // what a counted obj is tested
                                                                                        // against.
                                                                                        // Pinned by
                                                                                        // DecisionModelTest.testTheAxesArePlanT.
                                                                                        uri(PLACE)
                                                                                                        .maybe(),
                                                                                                ALL_TYPE.c(cInt.ANY()),
                                                                                        uri(HOP).maybe(),
                                                                                                ALL_TYPE.c(cInt.ANY()),
                                                                                        uri(SPLIT)
                                                                                                        .maybe(),
                                                                                                ALL_TYPE.c(cInt.ANY()),
                                                                                        uri(INST)
                                                                                                        .maybe(),
                                                                                                lst(URI_TYPE),
                                                                                        uri(SPAN),
                                                                                                lst(
                                                                                                        rec(
                                                                                                                uri(
                                                                                                                        SPAN),
                                                                                                                URI_TYPE,
                                                                                                                uri(FLAGS)
                                                                                                                        .maybe(),
                                                                                                                lst(
                                                                                                                        URI_TYPE)))))
                                                                                .maybe()),
                                                                Map.of(
                                                                        uri(NAME),
                                                                                "the plan's name — the rewrite rule it embodies",
                                                                        uri(CUT).maybe(),
                                                                                "the cut selector: the morphism classes (form + laws + theory) the plan anchors on",
                                                                        uri(WHERE)
                                                                                        .maybe(),
                                                                                "the distribution: target + span regions the plan ships, and the instructions its target must serve (inst, as a client's inst names them)",
                                                                        uri(RESULT)
                                                                                        .maybe(),
                                                                                "only for a rewrite with no declarative plan: the lambda that applies the rewrite to yield the rewritten path::T"))
                                                        .constructor(arg -> {
                                                            final Rec plan = arg.isRec()
                                                                            && arg.asRec()
                                                                                    .has(uri(NAME))
                                                                    ? arg.asRec()
                                                                    : rec(uri(NAME), arg);
                                                            return plan.selfTID(MACH_PLAN_TID);
                                                        })
                                                        .create(),
                                                // the resolver family — structural contract, concrete scoring +
                                                // firstfind strategies (empty config)
                                                MACH_RESOLVER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_RESOLVER_TID,
                                                                "the resolution contract of compiler::T — the stage that turns a generic instruction chain into a typed one, and the compiler's widest-reaching stage: it threads each inst's range into the next inst's domain and, per inst, delegates to a selector (fetch and order the candidates) and a binder (make the chosen candidate concrete, or reject it), so which concrete inst a call becomes — and with it whether the inst is a filter, a gather/barrier, or an initial — is settled here, per element type. What it settles is what the processor then runs (a filter's {0,1} wing dropped for compile-time typing, an initial inst seeding the element type from its own argument, a cast's range rebound to the named type), and an inst it cannot resolve is left in place for runtime resolution — a semi-resolved code, not a failed one. Structural, not nominal: its two collaborators are rec fields, both optional and both defaulting, so a resolver is its walk plus whichever strategies it names. Its members are scoring_resolver::T (the default pair), firstfind_resolver::T (first match, no scoring) and identity_resolver::T (the no-op)")
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(SELECTOR)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_SELECTOR_TID),
                                                                        uri(BINDER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_BINDER_TID)),
                                                                Map.of(
                                                                        uri(SELECTOR)
                                                                                        .maybe(),
                                                                                "the strategy that decides which candidates a call may resolve to, and in what order — absent, the walk uses specificity_selector::T (score by signature specificity, take the first the binder can bind)",
                                                                        uri(BINDER)
                                                                                        .maybe(),
                                                                                "the strategy each candidate is handed to — absent, the walk uses generic_binder::T (bind generics to the lhs, gate on the lhs domain, resolve the call's arguments)"))
                                                        .example(
                                                                "scoring_resolver::[selector=>firstfind_selector::[=>]]   [-- a resolver::T: the same walk, first-match selection --]",
                                                                "scoring_resolver::[=>]   [-- a resolver::T: both strategies default --]")
                                                        .create(),
                                                MACH_IDENTITY_RESOLVER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_RESOLVER_TID)
                                                        .vid(
                                                                MACH_IDENTITY_RESOLVER_TID,
                                                                "at the resolution stage of compiler::T, identity_resolver::T is the no-op resolver: it threads no type and resolves no instruction — it returns the code unchanged — for a compiler whose resolve stage is done elsewhere")
                                                        .constructor(arg -> IdentityResolver.single())
                                                        .example(
                                                                "identity_resolver::[=>]   [-- a resolve stage that does nothing --]")
                                                        .create(),
                                                MACH_SCORING_RESOLVER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_RESOLVER_TID)
                                                        .vid(
                                                                MACH_SCORING_RESOLVER_TID,
                                                                "at the resolution stage of compiler::T, scoring_resolver::T is the walk plus the default pair of collaborators: it threads each inst's range into the next inst's domain and, per inst, hands the call to its selector (specificity_selector::T by default) with its binder (generic_binder::T by default) — so which concrete inst a call becomes is settled here, per element type; wire a selector or binder entry to compose a different resolution")
                                                        .constructor(arg -> new ScoringResolver(
                                                                arg.asRec().jvm(),
                                                                MACH_SCORING_RESOLVER_TID,
                                                                arg.vid()))
                                                        .example(
                                                                "scoring_resolver::[=>]   [-- the default resolution stage of compiler::T --]")
                                                        .create(),
                                                MACH_FIRSTFIND_RESOLVER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_RESOLVER_TID)
                                                        .vid(
                                                                MACH_FIRSTFIND_RESOLVER_TID,
                                                                "at the resolution stage of compiler::T, firstfind_resolver::T is the same walk wired to firstfind_selector::T — a call resolves to the first viable candidate in read order, with no specificity scoring; the pre-scoring behavior, kept as the A/B counterpart of scoring_resolver::T")
                                                        .constructor(arg -> {
                                                            final Map<Obj, Obj> stages = mutableMap(
                                                                    uri(SELECTOR),
                                                                    FirstFindSelector.single(),
                                                                    uri(BINDER),
                                                                    GenericBinder.single());
                                                            stages.putAll(
                                                                    arg.asRec().jvm());
                                                            return new ScoringResolver(
                                                                    stages, MACH_FIRSTFIND_RESOLVER_TID, arg.vid());
                                                        })
                                                        .example(
                                                                "firstfind_resolver::[=>]   [-- first match wins, no scoring --]")
                                                        .create(),
                                                // the binder family — the resolver's "make this candidate concrete"
                                                // strategy
                                                MACH_BINDER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_BINDER_TID,
                                                                "the binding contract of resolver::T — the collaborator that turns one selected candidate into the instruction a call becomes, or rejects it: it binds the candidate's generics to the lhs, gates it on the lhs domain, and resolves its arguments (compiling nested code args), returning null when the candidate cannot be made concrete; because a candidate that fails to bind must not be selectable, binding gates selection rather than following it, which is why a binder is a strategy inside the resolve stage and never a stage of its own. The candidate arrives already shaped with the call's dom/rng hints — that shaping is the selector's rule.")
                                                        .create(),
                                                MACH_GENERIC_BINDER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_BINDER_TID)
                                                        .vid(
                                                                MACH_GENERIC_BINDER_TID,
                                                                "at the resolution stage of compiler::T, generic_binder::T is the binding algorithm: it binds the candidate's generics to the lhs, gates on the lhs domain, resolves the call's arguments, seeds an initial inst's range from its own argument, and copies the user's query maps — returning null at any step that rejects the candidate; the call's dom/rng hints (including a cast's named type) are applied by the selector before the candidate reaches it")
                                                        .constructor(arg -> new GenericBinder(
                                                                arg.asRec().jvm(), MACH_GENERIC_BINDER_TID, arg.vid()))
                                                        .example("generic_binder::[=>]   [-- the default binder::T --]")
                                                        .create(),
                                                // the selector family — the resolver's "which candidate" strategy
                                                MACH_SELECTOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_SELECTOR_TID,
                                                                "the candidate contract of resolver::T — the collaborator that fetches the instructions a call may resolve to, orders them by its own rule, shapes each one with the call's dom/rng hints, and returns the first its binder can make concrete: the ordering rule is the whole strategy, and it is where resolution strategy varies — specificity_selector::T scores by signature specificity, firstfind_selector::T takes the first viable candidate in read order; a selector that cannot resolve an instruction returns null and leaves it for runtime resolution rather than failing the code")
                                                        .create(),
                                                MACH_SPECIFICITY_SELECTOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_SELECTOR_TID)
                                                        .vid(
                                                                MACH_SPECIFICITY_SELECTOR_TID,
                                                                "at the resolution stage of compiler::T, specificity_selector::T orders a call's candidates by how specific their signatures are and takes the first its binder can bind: a concrete domain, an exact domain base-path match, a non-base dom/rng, matching arguments, and the large bonus that makes an as() candidate whose range names the requested type win; the from/at and as() shortcuts live here, since they return a finished contract rather than a candidate and so bypass the binder. Two legacy hint forms are preserved here and named: a single candidate replaces the dom outright, while a scored field keeps the API's declared dom and takes the call's coefficient")
                                                        .constructor(arg -> new SpecificitySelector(
                                                                arg.asRec().jvm(),
                                                                MACH_SPECIFICITY_SELECTOR_TID,
                                                                arg.vid()))
                                                        .example(
                                                                "specificity_selector::[=>]   [-- the default selector::T --]")
                                                        .create(),
                                                MACH_FIRSTFIND_SELECTOR_TYPE = TypeBuilder.build()
                                                        .tid(MACH_SELECTOR_TID)
                                                        .vid(
                                                                MACH_FIRSTFIND_SELECTOR_TID,
                                                                "at the resolution stage of compiler::T, firstfind_selector::T takes the first viable candidate in read order, with no specificity scoring, so selection is order-dependent — the pre-scoring strategy, kept as the A/B counterpart of specificity_selector::T")
                                                        .constructor(arg -> new FirstFindSelector(
                                                                arg.asRec().jvm(),
                                                                MACH_FIRSTFIND_SELECTOR_TID,
                                                                arg.vid()))
                                                        .example(
                                                                "firstfind_selector::[=>]   [-- first match wins, no scoring --]")
                                                        .create(),
                                                // the typer family — structural contract, runtime type assertions
                                                // (identity for now)
                                                /**
                                                 * {@code typer::T}'s state: a {@code check} field holding one bool flag per type-check point. Grouping the points
                                                 * under {@code check} leaves the typer free to grow more orthogonal features beside it, and keeping each flag a
                                                 * {@code bool::T} leaves room for a finer realization (a level, a predicate) at the same key.
                                                 */
                                                MACH_TYPER_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_TYPER_TID, """
                                        the check points where the type checker should be applied.
                                        the more stages that are active, the slower instructions evaluate.
                                        however, more active stages reduces potential for data corruption.
                                        typically use many stages when designing code and once stable,
                                        remove stages accordingly for increased performance.
                                        beside them, the unfold bounds: how many copies a span may unfold into.
                                        and two questions about a type's algebra: verify(T,[laws]) judges the laws
                                        T claims, and audit(T) reports where T's algebra comes from.
                                        """)
                                                        // every slot is optional: a BasicTyper is checked against this
                                                        // type while its rec is
                                                        // still empty (MObj's constructor), and an absent point reads
                                                        // the boot default
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(Typer.CHECK)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        rec(
                                                                                uri(Typer.INST_DOM.name())
                                                                                                .maybe()
                                                                                                .asUri(),
                                                                                        BOOL_TYPE,
                                                                                uri(Typer.INST_RNG.name())
                                                                                                .maybe(),
                                                                                        BOOL_TYPE,
                                                                                uri(Typer.TYPE_PRED.name())
                                                                                                .maybe(),
                                                                                        BOOL_TYPE,
                                                                                uri(Typer.CODE_RESOLVE.name())
                                                                                                .maybe(),
                                                                                        BOOL_TYPE,
                                                                                uri(Typer.OBJ_WRITE.name())
                                                                                                .maybe(),
                                                                                        BOOL_TYPE),
                                                                        uri(Typer.UNFOLD)
                                                                                .maybe(),
                                                                        rec(
                                                                                uri(Typer.UNFOLD_URI.name())
                                                                                                .maybe()
                                                                                                .asUri(),
                                                                                        INT_TYPE,
                                                                                uri(Typer.UNFOLD_LST.name())
                                                                                                .maybe(),
                                                                                        INT_TYPE,
                                                                                uri(Typer.UNFOLD_REC.name())
                                                                                                .maybe(),
                                                                                        INT_TYPE)),
                                                                mutableMap(
                                                                        uri(Typer.CHECK),
                                                                                "the type-check points: inst_dom (lhs matches the instruction domain), inst_rng (rhs matches its range), type_pred (a value matches its type predicate), obj_write (a value matches its type on a space write), code_resolve (only fully resolved code executes)",
                                                                        uri(Typer.UNFOLD),
                                                                                "the most copies a span unfolds into, 100 each by default, and a span past its bound fails: uri (a uri's path: <a>{n}, pow(n), a span a uri takes from its lhs), lst (the copies laid along a lst axis: [5{n}], an argument list, a lst's power: [1,2]{n}, pow(n), {n}[a].prod(), and the copies of a lst's own letters it holds that the words a sum or as(uri::T) expands it into come to, a range's powers together), rec (the powers a rec's span joins, and the copies of its walks a power, or a range's sum, holds: [a=>b]{n}, a range's powers, {+}'s closure)"))

                                                        // the typer fills in its rec (check, unfold, verify, audit), so
                                                        // it gets a copy, never the caller's
                                                        .constructor(arg -> new BasicTyper(
                                                                mutableMap(arg.asRec()
                                                                        .jvm()),
                                                                MACH_TYPER_TID,
                                                                arg.vid()))
                                                        .create(),
                                                // memory — a machine's address space: its relative bindings are the rec
                                                // itself, and its
                                                // absolute index is the `space` entry inside it, so both are reachable
                                                // from mtron
                                                MACH_MEMORY_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(
                                                                MACH_MEMORY_TID,
                                                                "the memory contract of machine::T — a machine's data memory, the address space of instances: its relative bindings are the rec itself, and its index of absolute spaces is its space entry. A pushed machine's memory is a level over its parent's: a read falls through to the enclosing level, a write lands in this one. A read asks the network, then memory, then the instruction set when memory misses; memory routes names to addresses, the instruction set answers addresses. Memory is a space whose addresses are its spaces: the q-procs it declares (q => [analq::[…]]) see every access it routes, at the address of the space that covers it, so ::mem/space/<s>?analq -> analysis::[…] measures that space.")
                                                        .slots(
                                                                mutableMap(
                                                                        uri(SPACE),
                                                                                "the absolute spaces mounted at this level, by vid; an instruction set handed to memory is referred into the instset instead",
                                                                        uri(REDIRECT),
                                                                                "the redirect table: a short name to its home path, resolved by the nearest declaration (memory's prefix table)"))
                                                        .constructor(arg -> new BasicMemory(
                                                                arg.asRec().jvm(), arg.vid()))
                                                        .create(),
                                                // THE IDENTITY CLIENT — the identity element of the protocol-client
                                                // family: its
                                                // constructor is the dial (as every client's is) and its eval override
                                                // evaluates the
                                                // shipped code against the LOCAL machine, so a read through a loop:
                                                // peer IS the
                                                // local read of the localized address. It lives HERE rather than /m/web
                                                // because the
                                                // identity client needs no wire — it is what makes the self-similarity
                                                // contract
                                                // executable without a socket, and what keeps Helper.dial free of
                                                // scheme branches:
                                                // loop:'s default dialer is this type, resolved through the one dial
                                                // path.
                                                ID_CLIENT_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(ID_CLIENT_TID, """
                                        the identity client — the identity element of the protocol-client family:
                                        dialing loop://<name> constructs one, and its eval override runs the shipped code
                                        in the receiver's perspective (Machine.Helper.evalAt at the root), so the caller is
                                        left where it stood -- the loop counterpart of the ws client's ship(). The
                                        executable form of the self-similarity contract: a read through a loop peer equals
                                        the local read.
                                        """)
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(HOST)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                URI_TYPE,
                                                                        uri(INST)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                REC_TYPE,
                                                                        // optional here, installed by the constructor
                                                                        // (mdns_discovery's rule)
                                                                        uri(STATUS)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                BOOL_TYPE,
                                                                        uri(CLOSE)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                INST_TYPE),
                                                                Map.of(
                                                                        uri(HOST),
                                                                        "the dialed uri (identity: the local machine answers)",
                                                                        uri(INST),
                                                                        "the identity mini-instset: { eval, from, to } — the instructions a wire client serves; eval runs the shipped program at the RECEIVER's root and leaves the caller where it stood, from/to answer as the local read/write",
                                                                        uri(STATUS),
                                                                        "true: the far side is this machine, live as long as the client exists",
                                                                        uri(CLOSE),
                                                                        "nothing to hang up"))
                                                        .constructor(arg -> {
                                                            // THE IDENTITY MINI-INSTSET — the ws client's instructions
                                                            // with "the far
                                                            // side" being this machine, each the native with the
                                                            // identity body:
                                                            //   code.eval(<uri>) runs the lhs code on the far side,
                                                            // which is HERE;
                                                            //   from(<uri>) is the local read of the localized address;
                                                            //   obj.to(<uri>) evaluates start(obj).to(</path>) here, so
                                                            // an unquoted
                                                            //   program shipped to a loop peer runs, exactly as on a
                                                            // wire peer.
                                                            // EVAL IS THE ONLY ONE THAT CAN MOVE THE CALLER, because it
                                                            // is the only one
                                                            // that runs arbitrary code (the tail may contain `move`).
                                                            // It answers where
                                                            // the ws client calls ship(): the program is run in the
                                                            // RECEIVER's
                                                            // perspective (Machine.Helper.evalAt at the root) and the
                                                            // caller is left where
                                                            // it stood -- the frame of reference is the far side's, and
                                                            // it goes back.
                                                            final Obj client = rec(
                                                                    uri(HOST),
                                                                            arg.asRec()
                                                                                    .at(uri(HOST)),
                                                                    uri(INST),
                                                                            rec(
                                                                                    uri(EVAL_INST_TID),
                                                                                            Network.Helper.override(
                                                                                                    EVAL_INST_TID,
                                                                                                    (lhs, inst) ->
                                                                                                            Network
                                                                                                                    .Helper
                                                                                                                    .boundary(
                                                                                                                            Machine
                                                                                                                                    .root(),
                                                                                                                            () ->
                                                                                                                                    lhs
                                                                                                                                            .apply(
                                                                                                                                                    noobj()))),
                                                                                    uri(FROM_INST_TID),
                                                                                            Network.Helper.override(
                                                                                                    FROM_INST_TID,
                                                                                                    (lhs, inst) ->
                                                                                                            Space.Helper
                                                                                                                    .detach(
                                                                                                                            Machine
                                                                                                                                    .read(
                                                                                                                                            inst.arg(
                                                                                                                                                            0)
                                                                                                                                                    .uriValue()
                                                                                                                                                    .localize()))),
                                                                                    uri(TO_INST_TID),
                                                                                            Network.Helper.override(
                                                                                                    TO_INST_TID,
                                                                                                    (lhs, inst) ->
                                                                                                            Network
                                                                                                                    .Helper
                                                                                                                    .written(
                                                                                                                            lhs,
                                                                                                                            inst.arg(
                                                                                                                                            0)
                                                                                                                                    .uriValue()
                                                                                                                                    .localize())
                                                                                                                    .apply(
                                                                                                                            noobj()))),
                                                                    // the far side is this machine, so it is live as
                                                                    // long as it exists
                                                                    uri(STATUS), Network.Helper.statusOf(() -> true),
                                                                    uri(CLOSE), instLambda((lhs, inst) -> noobj()));
                                                            // indexing is a BACKGROUND behavior upon successful
                                                            // construction:
                                                            // the client exists as an obj either way, the index merely
                                                            // observes
                                                            Network.Helper.index(client);
                                                            return client;
                                                        })
                                                        .example(
                                                                "id_client::[host=><loop://self>] [-- the identity peer: reads and writes answer locally --]")
                                                        .create(),
                                                // the URI refinements the network types stand on -- a name for a
                                                // service, a service, a key
                                                AUTHORITY_TYPE = TypeBuilder.build()
                                                        .tid(URI_TID)
                                                        .vid(
                                                                AUTHORITY_TID,
                                                                "a uri containing host:port components with port being optional — a NAME for a service rather than a service")
                                                        .predicate((_, inst) -> {
                                                            final fURI uri =
                                                                    inst.arg(0).uriValue();
                                                            return (!uri.hasScheme()
                                                                            && uri.hasHost()
                                                                            && uri.c()
                                                                                    .isOne()
                                                                            && !uri.hasPoly()
                                                                            && uri.pathLength() == 0
                                                                            && uri.qMap()
                                                                                    .isEmpty())
                                                                    ? inst.arg(0)
                                                                    : uri().c(cInt.ZERO());
                                                        })
                                                        .create(),
                                                ORIGIN_TYPE = TypeBuilder.build()
                                                        .tid(URI_TID)
                                                        .vid(
                                                                ORIGIN_TID,
                                                                "a uri containing scheme://host:port components with port being optional — a SERVICE")
                                                        .predicate((_, inst) -> {
                                                            final fURI uri =
                                                                    inst.arg(0).uriValue();
                                                            return (uri.hasScheme()
                                                                            && uri.hasHost()
                                                                            && uri.c()
                                                                                    .isOne()
                                                                            && !uri.hasPoly()
                                                                            && uri.pathLength() == 0
                                                                            && uri.qMap()
                                                                                    .isEmpty())
                                                                    ? inst.arg(0)
                                                                    : uri().c(cInt.ZERO());
                                                        })
                                                        .create(),
                                                PATH_ENCODING_TYPE = TypeBuilder.build()
                                                        .tid(URI_TID)
                                                        .vid(
                                                                PATH_ENCODING_TID,
                                                                "a uri containing a dial's path encoding: scheme, host labels, port and route as path segments, with no authority of its own — the KEY of a peer or a listener")
                                                        .predicate((_, inst) -> {
                                                            final fURI uri =
                                                                    inst.arg(0).uriValue();
                                                            return (!uri.hasScheme()
                                                                            && !uri.hasHost()
                                                                            && uri.c()
                                                                                    .isOne()
                                                                            && !uri.hasPoly()
                                                                            && uri.pathLength() > 0
                                                                            && uri.qMap()
                                                                                    .isEmpty())
                                                                    ? inst.arg(0)
                                                                    : uri().c(cInt.ZERO());
                                                        })
                                                        .create(),
                                                // network — a machine's OWN reachable peers: never inherited, never
                                                // shared with children
                                                PEER_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(PEER_TID, """
                                        one metatron machine as the network records it — the value of a network peer
                                        connection. Absent `host` and `handler` is not a broken peer: it is a peer
                                        reference that crossed a wire, known here and not reachable from here.
                                        """)
                                                        // ONE TYPE, TWO HONEST STATES — and the difference is which
                                                        // fields are
                                                        // filled, never which type it is. An authority alone is a peer
                                                        // we know
                                                        // of but cannot reach from here, which is what a peer reference
                                                        // looks
                                                        // like after it has crossed a wire; an authority with a client
                                                        // is a
                                                        // peer the current machine talks to — with the instructions
                                                        // that client
                                                        // declares (its `inst`), never through a field of the peer's
                                                        // own.
                                                        .isaPredicate(
                                                                rec(
                                                                        // THE ORIGIN, and the one field a peer cannot
                                                                        // do without: a
                                                                        // roster lookup matches on this same service
                                                                        // uri. The MAP KEY is
                                                                        // the dial's path encoding
                                                                        // (`ws/localhost/8555/mtron`), never this
                                                                        // field -- a peer is one SURFACE, its origin is
                                                                        // the service.
                                                                        uri(ORIGIN), ORIGIN_TYPE,
                                                                        // where to dial it from here, route included --
                                                                        // a place to reach,
                                                                        // not an authority: `ws://host:port/mtron`
                                                                        // carries a path. Absent
                                                                        // for a peer reference that crossed a wire:
                                                                        // known, not reachable.
                                                                        uri(HOST)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                URI_TYPE,
                                                                        // the protocol CLIENT the dial constructed (a
                                                                        // ws_client::T or kin,
                                                                        // typed ALL because this instruction set sits
                                                                        // below /m/web). It IS the
                                                                        // connection: its `inst` is what the peer is
                                                                        // talked to with, its
                                                                        // `status` whether it is live, and drop hangs
                                                                        // it up. absent only for
                                                                        // a peer reference that crossed a wire.
                                                                        uri(CLIENT)
                                                                                        .maybe(),
                                                                                T(ALL)),
                                                                Map.of(
                                                                        uri(ORIGIN),
                                                                        "the service this peer reaches, scheme://host:port — the map key is the dial's path encoding, this is the service, and the one field a peer cannot do without",
                                                                        uri(HOST),
                                                                        "where to dial it from here, route included: ws://host:port/mtron",
                                                                        uri(CLIENT),
                                                                        "the protocol client the dial constructed: its inst is what the peer is talked to with, its status whether it is live — held so drop can hang it up"))
                                                        .example(
                                                                "peer::[origin=><ws://192.168.1.42:8555>,host=><ws://192.168.1.42:8555/mtron>] [-- a peer the current machine can ship to --]",
                                                                "peer::[origin=><ws://192.168.1.42:8555>] [-- known, and not reachable from here --]")
                                                        .create(),
                                                // network — a machine's PRESENCE: the sockets it answers on. A port
                                                // binds once per physical
                                                // machine, so a socket is opened by one machine and inherited by every
                                                // machine below it; each
                                                // machine serving through it keeps its OWN routing table on it, in its
                                                // own level.
                                                LISTENER_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(LISTENER_TID, """
                                        a socket a machine answers on, with every sharing machine's routes on it. The machine that
                                        opens a socket owns it, and its pop releases the port. Every machine below it inherits the
                                        socket and serves through it by keeping its own routing table row here, which its own pop
                                        takes away. A connection is answered by the most specific route across every machine
                                        sharing the socket, and the peer it makes joins that machine's network.
                                        """)
                                                        .isaPredicate(
                                                                rec(
                                                                        // THE KEY: the socket's service uri,
                                                                        // scheme://host:port
                                                                        uri(ORIGIN), ORIGIN_TYPE,
                                                                        // EVERY sharing machine's routes on the socket,
                                                                        // in the map idiom: <level> => <path> => target.
                                                                        // The row is the level's own address (::net,
                                                                        // ::a::b::net); absent rather than empty while
                                                                        // the machine serves nothing through it.
                                                                        uri(ROUTE)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                rec(URI_TYPE, rec(URI_TYPE, T(ALL))),
                                                                        // live until the socket is released
                                                                        uri(STATUS).maybe().asUri(), BOOL_TYPE),
                                                                Map.of(
                                                                        uri(ORIGIN),
                                                                        "the socket's service uri as spelled, scheme://host:port — the map key is its path encoding (`ws/localhost/8555`): one socket per authority on a physical machine",
                                                                        uri(ROUTE),
                                                                        "every sharing machine's routing table on the socket, <level> => <path> => target; a connection is answered by the most specific route across every machine sharing the socket",
                                                                        uri(STATUS),
                                                                        "whether the socket is still served — live until it is released"))
                                                        .example(
                                                                "listener::[origin=><ws://0.0.0.0:8555>,route=>[::net=>[/mtron=>mtron_ws,/mcp=>mcp_mtron]]] [-- a machine's routes on its socket --]")
                                                        .create(),
                                                NETWORK_SUPERVISOR_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(NETWORK_SUPERVISOR_TID, """
                                        the per-level reconciler that keeps a network's index true: it supervises the
                                        machine's dialed peers (redials a down link on capped backoff, drops a hung-up one,
                                        reports a recovered one online). One per level, minted on the first link it indexes
                                        and closed with the level — construction is connection, destruction is disconnect.
                                        """)
                                                        // one observable field: the liveness marker, updated on close.
                                                        // the
                                                        // supervised network and the ticking thread are the engine, not
                                                        // rec state.
                                                        .isaPredicate(
                                                                rec(
                                                                        uri(STATUS),
                                                                        union_(uri("supervising"), uri("closed"))
                                                                                .tryToInst()),
                                                                Map.of(
                                                                        uri(STATUS),
                                                                        "supervising / closed — the liveness marker, updated on close"))
                                                        // construction is connection, destruction is disconnect:
                                                        // minting starts the
                                                        // supervisor (and files it in ~::net/supervisor); writing noobj
                                                        // there
                                                        // closes it.
                                                        .constructor(arg -> {
                                                            final Network network = Machine.current()
                                                                    .network();
                                                            NetworkSupervisor.watch(network);
                                                            return network.read(f(SUPERVISOR));
                                                        })
                                                        .example(
                                                                "network_supervisor::[=>] [-- start supervising the current machine's network --]")
                                                        .create(),
                                                MACH_DISCOVERY_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(MACH_DISCOVERY_TID, """
                                        a discovery protocol — a source of machine endpoints for the one roster/machine table. Existence is its interface: construction starts it, deletion stops it, and it publishes no verbs. It requires exactly one field, status, because liveness is the only thing a consumer cannot work out for itself. Where an endpoint was learned is irrelevant: every protocol writes into the shared table rather than exposing a listing of its own, so peers are generated from one consolidated index. Distinct from /m/web/discovery, which is the protocol surface it discovers over""")
                                                        // ONE REQUIREMENT, AND EXACTLY ONE. A protocol's product is
                                                        // ROWS in
                                                        // roster/machine rather than fields on itself, so nothing else
                                                        // need be
                                                        // readable off the protocol -- but liveness must be, or a dead
                                                        // protocol
                                                        // is indistinguishable from a quiet network and
                                                        // `discover/+.?[status=>false]` has nothing to ask.
                                                        //
                                                        // It is also what makes this type decide anything: an
                                                        // implementation's
                                                        // tid descends from its own protocol surface (/m/web/mdns),
                                                        // never from
                                                        // here, so a purely nominal discovery::T would admit nothing at
                                                        // all.
                                                        .isaPredicate(
                                                                rec(uri(STATUS), BOOL_TYPE),
                                                                Map.of(
                                                                        uri(STATUS),
                                                                        "the one field every discovery protocol must answer: true while it is live and finding machines. Derived on read, never stored — a responder whose interface went away does not announce itself"))
                                                        .create(),
                                                MACH_NETWORK_TYPE = TypeBuilder.build()
                                                        .tid(MACH_MACHINE_COMPONENT_TID)
                                                        .vid(MACH_NETWORK_TID, """
                                        a machine's network: the endpoints the system knows about, the peers the
                                        current machine has dialed, and the handlers that discover them. membership is
                                        declared, never emergent — a uri must not be able to make itself a peer merely
                                        by being addressed — and it is accumulating, so a child machine unions its own
                                        level over its parent's. the authorities this machine answers to are derived
                                        from its listeners — the sockets it opened and those it inherits, up to the root\from the host every listening space
                                        declares.
                                        """)
                                                        // EVERY COMPONENT PREDICATE FOLLOWS ONE CONVENTION — all keys
                                                        // OPTIONAL
                                                        // (see processor::T and compiler::T beside it) — so a slot's
                                                        // deferred
                                                        // default and a partially-filled level both pass: the predicate
                                                        // constrains what IS present and nothing more. A required-key
                                                        // or
                                                        // map-only predicate is a different test, and on a slot that
                                                        // still holds
                                                        // its default it fails machine construction outright. Measured.
                                                        //
                                                        // THE QUESTIONS, deliberately not one map: `roster` is what the
                                                        // system
                                                        // KNOWS (connectionless — a name and where it answers, at the
                                                        // ROOT so
                                                        // every machine reads the one listing), `peer` is what the
                                                        // CURRENT
                                                        // MACHINE has DIALED (at ~, so a child's reach is its own and a
                                                        // pop
                                                        // retracts exactly what that machine dialed), `listener` what
                                                        // it serves
                                                        // on and `prefix` what it calls a peer. Knowledge is inherited
                                                        // and reach
                                                        // is not, which is why the two are addressed at different
                                                        // scopes.
                                                        //
                                                        // A map is not a fixed-key rec, so the map idiom is the
                                                        // positional
                                                        // (keyType, valueType) pair — the same one a space's `route`
                                                        // uses. Every
                                                        // field is reached through Network at its own address: the
                                                        // roster at
                                                        // ::net/roster, where a filer adds its row with Rec.plus and
                                                        // takes it
                                                        // back with Rec.minus (rec plus with the coefficients
                                                        // inverted), so the
                                                        // roster keeps a count and a read nets the terms; the
                                                        // connections at the
                                                        // machine's own ~::net/peer.
                                                        //
                                                        // THE ROSTER'S TWO FIELDS. `discover` is where the discovery
                                                        // protocols
                                                        // are mounted (mdns_discovery::T, each a discovery::T
                                                        // publishing its status), so
                                                        // discover/+.?[status=>false] answers what is down, and
                                                        // deleting one at its
                                                        // own address turns it off (a delete of the bag rewrites the
                                                        // roster and closes
                                                        // nothing). `machine` is what they and every declaration file:
                                                        // <host> => [<protocol> => [<transport> => uri{+}]] — the wire
                                                        // dialect a
                                                        // machine answers in (mtron), the client that carries it there
                                                        // (ws, http,
                                                        // mcp), and every address it answers at by that pair. Reaching
                                                        // a machine
                                                        // is dialing one of them with the client its transport names,
                                                        // which brings
                                                        // its own instructions (its `inst`).
                                                        .isaPredicate(
                                                                rec(
                                                                        // the component is its own address space: the
                                                                        // branch it answers
                                                                        // for, <location>net/# once its machine mounts
                                                                        // it (~::net/# until)
                                                                        uri(PATTERN)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                URI_TYPE,
                                                                        uri(HOST)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                URI_TYPE,
                                                                        // discover => discovery::T{*}; machine =>
                                                                        // <host> => [<protocol> =>
                                                                        // [<transport> => uri{+}]], e.g. lab => [mtron
                                                                        // => [ws =>
                                                                        // <ws://lab:8555/mtron>, mcp =>
                                                                        // <ws://lab:8555/mcp>]]
                                                                        uri(ROSTER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                rec(
                                                                                        uri(DISCOVER)
                                                                                                        .maybe()
                                                                                                        .asUri(),
                                                                                                T(
                                                                                                        MACH_DISCOVERY_TID
                                                                                                                .maybeSome()),
                                                                                        uri(MACHINE)
                                                                                                        .maybe()
                                                                                                        .asUri(),
                                                                                                rec(
                                                                                                        URI_TYPE,
                                                                                                        rec(
                                                                                                                URI_TYPE,
                                                                                                                rec(
                                                                                                                        URI_TYPE,
                                                                                                                        T(
                                                                                                                                URI_TID
                                                                                                                                        .some()))))),
                                                                        uri(PEER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                rec(PATH_ENCODING_TYPE, T(PEER_TID)),
                                                                        // PRESENCE, the third question: the sockets
                                                                        // THIS machine serves
                                                                        // through, at ~ like peer -- its own and the
                                                                        // inherited ones it keeps
                                                                        // routes on, so a pop takes exactly this
                                                                        // machine's routes
                                                                        uri(LISTENER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                rec(
                                                                                        PATH_ENCODING_TYPE,
                                                                                        T(LISTENER_TID)),
                                                                        uri(SUPERVISOR)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(NETWORK_SUPERVISOR_TID),
                                                                        // THE FOURTH QUESTION, beside
                                                                        // known/reached/served: what you CALL a
                                                                        // peer. <label> => <full origin> -- a name is
                                                                        // denotation, so this is
                                                                        // the one field of the four whose key is a
                                                                        // LABEL rather than an
                                                                        // address, and it is read at the root for
                                                                        // exactly that reason.
                                                                        uri(PREFIX)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                rec(URI_TYPE, URI_TYPE)
                                                                                        .maybe(),
                                                                        // the AUTO STATUS INST BasicNetwork installs at
                                                                        // construction --
                                                                        // a method-shaped field, not a map: the
                                                                        // component rec is
                                                                        // re-typechecked on every peer write, so this
                                                                        // slot must say what
                                                                        // the component actually stores.
                                                                        uri(STATUS)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                INST_TYPE,
                                                                        uri(TOPOLOGY)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                INST_TYPE,
                                                                        // the WIRE'S METERS, kept in the rec rather
                                                                        // than the cache: the taps count into
                                                                        // them per frame, and the machine's space
                                                                        // answers ~::net/analyzer
                                                                        uri(ANALYZER)
                                                                                        .maybe()
                                                                                        .asUri(),
                                                                                T(MACH_ANALYZER_TID)),
                                                                Map.of(
                                                                        uri(PATTERN)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        "the branch this network answers as a space: <location>net/#, every field at its own address and every member at its key's path",
                                                                        uri(ANALYZER)
                                                                                .maybe(),
                                                                        "the network's statistics (analyzer::T): wire/sent and wire/recv count the frames each way on its sockets, and peer gauges the peers it holds, sampled when read",
                                                                        uri(ROSTER)
                                                                                .maybe(),
                                                                        "what the system knows, connectionless, one listing at the root: discover => where the discovery protocols that fill it are mounted (mdns_discovery::T, each a discovery::T with its status); machine => <host> => [<protocol> => [<transport> => uri{+}]], every address a machine answers at by the dialect it speaks (mtron) and the client that carries it (ws, http, mcp). knowledge, not reach — a machine is reached by dialing one of its addresses with the client its transport names",
                                                                        uri(PEER)
                                                                                .maybe(),
                                                                        "machine's own connections, one per surface: <dial as a path> => peer::T (ws/localhost/8555/mtron), each addressable at ~::net/peer/<key> and hung up by writing noobj there",
                                                                        uri(LISTENER)
                                                                                .maybe(),
                                                                        "the sockets this machine serves through, one per authority: <authority as a path> => listener::T (ws/localhost/8555) carrying this machine's own routes — a socket it opened, or one inherited from above",
                                                                        uri(STATUS)
                                                                                .maybe(),
                                                                        "the health method — an auto inst closing over this network, one peer::T report per declared peer",
                                                                        uri(TOPOLOGY)
                                                                                .maybe(),
                                                                        "the directed topology visible from this frame, read at ~::net/topology as one row for this frame and each live named peer observed on the same stack"))
                                                        .constructor(arg -> new BasicNetwork(
                                                                arg.asRec().jvm()))
                                                        .example(
                                                                "network::[roster=>[machine=>[lab=>[mtron=>[ws=><ws://192.168.1.42:8555/mtron>]]]]] [-- a network that knows a machine before dialing it --]",
                                                                "network::[peer=>[<ws/localhost/39111/worker>=>[origin=><ws://localhost:39111>]]] [-- a machine whose reach is the one node it holds --]")
                                                        .create(),
                                                MACH_MACHINE_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(MACH_MACHINE_TID, """
                                        a machine integrates language, structure, and process into one context for action
                                        within metatron. machines form a nested stack: a parent machine's state is reachable
                                        from its children, and a parent defines the scope of a child machine's access to
                                        resources. machines communicate laterally through the network component, where a
                                        peer group forms a shared computing workspace that is garbage collected when the
                                        machine is popped off the parent stack. the absolute root of the metatron graph
                                        (::) is the root machine.
                                        """)
                                                        .isaPredicate(
                                                                TypeBuilder.DocArg.of(
                                                                        uri(INSTSET)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        INSTSET_TYPE,
                                                                        "the machine's instruction set architecture"),
                                                                TypeBuilder.DocArg.of(
                                                                        uri(COMPILER)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        MACH_COMPILER_TYPE,
                                                                        "the lowering axis: parser, rewriter, resolver, and typer"),
                                                                TypeBuilder.DocArg.of(
                                                                        uri(MEM).maybe()
                                                                                .asUri(),
                                                                        MACH_MEMORY_TYPE,
                                                                        "the machine's address space, bounded by the parent machine"),
                                                                TypeBuilder.DocArg.of(
                                                                        uri(NET).maybe()
                                                                                .asUri(),
                                                                        MACH_NETWORK_TYPE,
                                                                        "the known machines and this machine's peers"),
                                                                TypeBuilder.DocArg.of(
                                                                        uri(PROC)
                                                                                .maybe()
                                                                                .asUri(),
                                                                        MACH_PROCESSOR_TYPE,
                                                                        "the execution axis: threads and computational state"))
                                                        .constructor(
                                                                arg -> BasicMachine.of(MACH_MACHINE_TID, arg.vid()))
                                                        .create(),
                                                /// /////////////////////
                                                THREAD_EXECUTOR_TYPE = TypeBuilder.build()
                                                        .tid(REC_TID)
                                                        .vid(
                                                                THREAD_EXECUTOR_TID,
                                                                "the gateway interface for all threads in metatron: run lists the running threads, and stop the newest "
                                                                        + ThreadExecutor.HISTORY
                                                                        + " ended threads whose vid was minted, and every named one; a minted thread dropped from stop is deleted at its vid, with its doc")
                                                        .isaPredicate(rec(uri(RUN), lst(), uri(STOP), lst()))
                                                        .create(),
                                                MACH_CORE_THREAD_TYPE = TypeBuilder.build()
                                                        .tid(MACH_THREAD_TID)
                                                        .vid(MACH_CORE_THREAD_TID, "run a concurrent core thread")
                                                        .constructor(cthread -> new CoreThread(
                                                                cthread.jvm(), MACH_CORE_THREAD_TID, cthread.vid()))
                                                        .example(
                                                                "core::[code=>ping(<phaseshift.studio:80>),loop=>second::1.0]@~/thread/ping")
                                                        .create(),
                                                MACH_VIRTUAL_THREAD_TYPE = TypeBuilder.build()
                                                        .tid(MACH_THREAD_TID)
                                                        .vid(MACH_VIRTUAL_THREAD_TID, "run a concurrent virtual thread")
                                                        .constructor(vthread -> new VirtualThread(
                                                                vthread.jvm(), MACH_VIRTUAL_THREAD_TID, vthread.vid()))
                                                        .example(
                                                                "virtual::[code=>ping(<phaseshift.studio:80>),loop=>second::1.5]@~/thread/ping")
                                                        .create()),
                                uri(INST),
                                        lst(Stream.concat(
                                                Stream.empty(),
                                                Stream.of(
                                                        InstBuilder.build()
                                                                .tid(SUM_INST_TID, "merge a stream of analyses")
                                                                .dom(Analysis.ANALYSIS_TID.maybeSome(), "zero or more analyses")
                                                                .rng(Analysis.ANALYSIS_TID, "the combined meters")
                                                                .argLst()
                                                                .seed(new BasicAnalysis())
                                                                .body((lhs, _) -> lhs.stream().map(Obj::asRec)
                                                                        .reduce(new BasicAnalysis(), BasicAnalysis::merge))
                                                                .law(Law.pure)
                                                                .create(),
                                                        // PUSH AT AN ADDRESS IS move-to-the-machine-above then push —
                                                        // the algebra Marko gave:
                                                        // push(~::..::b::) == move(~::..).push(~::b::). So the frame
                                                        // that HOLDS the new machine is the
                                                        // one a label above the location, and a sibling comes from the
                                                        // shared parent, never from beside
                                                        // it. Machine.push mints a child of the machine it is CALLED
                                                        // ON, so the memory and instset unions
                                                        // it builds come from that parent, which is exactly where the
                                                        // new frame belongs.
                                                        InstBuilder.build()
                                                                .tid(PUSH_INST_TID)
                                                                .dom(A.maybe(), "lhs is passed through")
                                                                .rng(A.maybeSome(), "the lhs side obj")
                                                                .argLst(
                                                                        T(URI_TID.maybe()),
                                                                        "the location of the machine to spawn, ::a::b:: or ~::b:: (ruling 10: a machine is named only by a location). if absent, a label of 8 hex characters is minted below here.")
                                                                .desc("""
                                        mint a machine at an address in the machine tree and make it current.
                                        constructive — it adds a machine, where move only chooses one.
                                        because the leaf is minted from the address's parent, push can cross a level as well as descend into one,
                                        and a sibling is therefore minted from the shared parent rather than from beside it.""")
                                                                .example(
                                                                        "push(~::xyz::)                         [-- mint the child xyz below here --]")
                                                                .example(
                                                                        "push(~::..::b::)                       [-- the sibling b, minted from the shared parent: = move(~::..).push(~::b::) --]")
                                                                .example(
                                                                        "push(::a::b::)                         [-- the machine b below ::a::, minted from the machine at ::a:: --]")
                                                                .example(
                                                                        "push()                                 [-- an anonymous child, ~::<8 hex>:: --]")
                                                                .example(
                                                                        "push(<ws://localhost:8555/worker>)     [-- refused: a peer, not a machine in this tree --]")
                                                                .example(
                                                                        "push(::a::proc)                        [-- refused: a part, not a machine (ruling 11) --]")
                                                                .law(Law.nomadic)
                                                                .body((lhs, inst) -> {
                                                                    final Machine here = Machine.current();
                                                                    final Machine pushed;
                                                                    if (inst.arg(0)
                                                                            .isNoObj()) pushed = here.push();
                                                                    else {
                                                                        final fURI target =
                                                                                Machine.Helper.machineAddress(
                                                                                        here,
                                                                                        inst.arg(0)
                                                                                                .uriValue());
                                                                        // a wire address names a PROCESS boundary, not
                                                                        // a place in this tree: it is not
                                                                        // split into container + leaf, because the
                                                                        // authority IS its identity -- it is
                                                                        // handed to Machine.push whole, which refuses
                                                                        // it
                                                                        if (target.hasHost() || target.hasScheme())
                                                                            pushed = here.push(target);
                                                                        else {
                                                                            // the container is the frame the target is
                                                                            // a CHILD of, a label above it
                                                                            final fURI containerAddress =
                                                                                    Machine.Helper.up(target);
                                                                            final Machine container =
                                                                                    containerAddress.equals(here.vid())
                                                                                            ? here // the common case: a
                                                                                            // plain child of
                                                                                            // where we already
                                                                                            // stand
                                                                                            : Helper.machineAt(
                                                                                                    here,
                                                                                                    containerAddress,
                                                                                                    "push");
                                                                            pushed = container.push(target);
                                                                        }
                                                                    }
                                                                    MachinePerspective.publish(pushed);
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        // POP NAMES THE FRAME YOU STAND IN. `pop()` and `pop(<~>)` are
                                                        // ONE instruction, and an
                                                        // addressed pop must still RESOLVE to where you stand: the
                                                        // motif is understood (`..`
                                                        // folds, `~` is the base) but a frame you can only reach by
                                                        // ADDRESS is not yours to
                                                        // discard from here — the stack discipline says a frame is
                                                        // discarded by the one that
                                                        // holds it, which is why `pop(<~::..>)` (the parent) is refused
                                                        // too, not just a sibling.
                                                        // Reaching a frame you OWN but have stepped out of needs the
                                                        // downward link the frame
                                                        // tree does not have yet (t-murdnd40-rpdahi), and closing an
                                                        // address-read handle would
                                                        // silently do nothing — so it is refused loudly rather than
                                                        // appearing to work.
                                                        InstBuilder.build()
                                                                .tid(POP_INST_TID)
                                                                .dom(
                                                                        A.maybe(),
                                                                        "the lhs is not consulted: pop acts on the machine the code is running in")
                                                                .rng(
                                                                        A.maybeSome(),
                                                                        "the machine that held the one discarded — \\(\\mathrm{pop}(f) \\mapsto \\mathrm{parent}(f)\\), so the current machine becomes \\(f\\)'s \\(..\\)")
                                                                .argLst(
                                                                        T(ALL.maybe()),
                                                                        "the machine to discard, which must resolve relative to the current machine: it is admitted only when \\(t \\sim \\mathrm{here}\\), so `pop(<~::..::b::>)` from \\(a\\) is refused. Absent, \\(t = \\mathrm{here}\\) — and `pop()` = `pop(<~>)` = `pop(_)`")
                                                                .desc("""
                                        destructive — the one machine instruction that closes what it leaves, where move leaves
                                        it standing and reachable by address. It discards the machine the code is running in
                                        and lands on that machine's \\(..\\). A machine is discarded by the one that holds it,
                                        so an address that does not resolve to the current machine is refused rather than
                                        silently ignored, and the root has no \\(..\\) to land on: it owns the address space,
                                        so closing it is the shutdown path and a reset is the honest instruction. Because
                                        \\(\\mathrm{move}\\) keeps no history and the containment link is what
                                        \\(\\mathrm{pop}\\) follows, a machine the code only moved into has nowhere to
                                        return to.""")
                                                                .example(
                                                                        "pop()               [-- discard the current machine, land on its .. --]")
                                                                .example(
                                                                        "pop(~)              [-- the same instruction: ~ is the current machine --]")
                                                                .example(
                                                                        "pop(_)              [-- and the same again with the lhs as the argument --]")
                                                                .example(
                                                                        "pop(~::..::b::)     [-- refused: b is not the current machine --]")
                                                                .example(
                                                                        "pop()               [-- at the root: refused, reset metatron instead --]")
                                                                .law(Law.nomadic)
                                                                .body((lhs, inst) -> {
                                                                    final Machine here = Machine.current();
                                                                    if (here == Machine.root())
                                                                        throw MTronException.of(
                                                                                "the root machine can not be closed via pop");
                                                                    final Machine landed;
                                                                    if (inst.arg(0)
                                                                            .isNoObj()) landed = here.pop();
                                                                    else {
                                                                        final Machine named = inst.arg(0)
                                                                                        .isMachine()
                                                                                ? inst.arg(0)
                                                                                        .asMachine()
                                                                                : Helper.machineAt(
                                                                                        here,
                                                                                        inst.arg(0)
                                                                                                .uriValue(),
                                                                                        "pop");
                                                                        if (!Helper.sameFrame(named, here))
                                                                            throw MTronException.of(
                                                                                    "pop(%s) is not the current machine (%s): a machine is discarded by the machine that holds it — discard the current machine with pop(), or move(<%s>) there first",
                                                                                    inst.arg(0),
                                                                                    here.vid(),
                                                                                    inst.arg(0));
                                                                        landed = here.pop();
                                                                    }
                                                                    MachinePerspective.publish(landed);
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        // move() is move(<~::..>): the NON-destructive way up, and the
                                                        // whole point of the motif —
                                                        // pop() destroys the frame it leaves, move() leaves it standing
                                                        // and reachable by address
                                                        InstBuilder.build()
                                                                .tid(MOVE_INST_TID)
                                                                .dom(
                                                                        A.maybe(),
                                                                        "the lhs flows through: move re-homes the machine the next code runs in, and the value continues untouched")
                                                                .rng(
                                                                        A.maybeSome(),
                                                                        "the value, unchanged — \\(\\mathrm{move}(t)\\colon x \\mapsto x\\) where the machine \\(t\\) addresses becomes current")
                                                                .argLst(
                                                                        T(URI_TID.maybe()),
                                                                        "\\(t\\), the location to stand in (ruling 10): `~` is the current machine, `~::a::` its child, `~::..` its parent, `~::..::b::` the sibling \\(b\\), `::a::b::` a machine from the root, and `~::..::..::..` walks up. Absent, \\(t = \\;\\sim::..\\) — bare `move()` is `move(~::..)`")
                                                                .desc("""
                                        choose where the next inst will evaluate, and close nothing. The address is folded
                                        against the current machine, and an address that walks past the root is the
                                        anti-machine, its span -n after n steps, which exists in theory but not in
                                        practice, so the move is refused (ruling 18). Followed by more of the chain, a move compiles to the
                                        cut that runs it there, which keeps the move's ?timeout=n and its target's ?hop
                                        budget. A computed destination is evaluated against each input, which then flows
                                        into the tail at that place. Heading a branch member, a move to a written place other than ~ is
                                        a lane, handed the whole lhs, and its point is copies of what the lane answers,
                                        never a share of the lhs. A place that spells a sum (`<//{0,1}>`) is a lane at each of
                                        its terms, all run at once, `move(<//0>) + move(<//1>)`, and the thread stays where
                                        it stands.""")
                                                                .example(
                                                                        "move(~::..)         [-- up: the parent machine, without closing this one --]")
                                                                .example(
                                                                        "move()              [-- the same instruction --]")
                                                                .example(
                                                                        "move(~::..::b::)    [-- across, to the sibling b --]")
                                                                .example(
                                                                        "move(~::a::c::)     [-- down two machines in one step --]")
                                                                .example(
                                                                        "move(::a::)         [-- the machine a below the root, from anywhere --]")
                                                                .example(
                                                                        "move(<//local::a::>) [-- the same machine, named from //local, the current authority --]")
                                                                .example(
                                                                        "move(~::..::..::..) [-- past the root: the anti-machine, refused --]")
                                                                .law(Law.nomadic)
                                                                .body((lhs, inst) -> {
                                                                    final fURI target = inst.arg(0)
                                                                                    .isNoObj()
                                                                            ? UP
                                                                            : inst.arg(0)
                                                                                    .uriValue();
                                                                    final Machine moved = Machine.current()
                                                                            .move(target);
                                                                    MachinePerspective.publish(moved);
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        // BACK() ENDS A MOVE'S CUT (Marko, 2026-12-04: "back() would
                                                        // stop the cut()"): it closes the
                                                        // nearest open move, so move(1)…back()…move(2)…back() runs 1,
                                                        // home, 2, home with no nested scope,
                                                        // and the nomadic extractor consumes it; one that runs was
                                                        // never paired with a move
                                                        InstBuilder.build()
                                                                .tid(BACK_INST_TID)
                                                                .dom(
                                                                        A.maybe(),
                                                                        "the answer of the stretch the move began, handed on where the move was made")
                                                                .rng(
                                                                        A.maybeSome(),
                                                                        "the value, unchanged — the machine the matching move left becomes current again")
                                                                .argLst()
                                                                .desc("""
                                        return from the move it closes: the chain between a move and its back() runs at the
                                        move's target, and what follows the back() runs where the move was made, handed
                                        that stretch's answer. Each back() closes the nearest open move, so the pairs nest
                                        like parentheses and the code reads as the path it walks; a move left open runs to
                                        the end of the chain. A back() with no open move is left in the chain and refused where it runs.""")
                                                                .example(
                                                                        "1.move(<//a>).plus(1).back().plus(2)                  [-- plus(1) runs at //a, plus(2) here: 4 --]")
                                                                .example(
                                                                        "1.move(<::a::>).plus(1).back().move(<::b::>).plus(2).back()   [-- a star: a, home, b, home --]")
                                                                .example(
                                                                        "1.move(<::a::>).move(<::a::b::>).back().move(<::a::c::>).back().back()   [-- a path: a, b, a, c, a, home --]")
                                                                .body((lhs, inst) -> {
                                                                    throw MTronException.of(
                                                                            "back() closes a move, and none is open in %s",
                                                                            inst);
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(STAY_INST_TID)
                                                                .dom(
                                                                        A.maybe(),
                                                                        "the lhs is not consulted: stay re-stands the machine the code already runs in")
                                                                .rng(
                                                                        A.maybeSome(),
                                                                        "the machine the code is running in, re-bound to itself — \\(\\mathrm{stay}() \\mapsto \\mathrm{here}\\)")
                                                                .argLst()
                                                                .desc("""
                                        stand in place: the identity of move, the machine pointer re-bound to itself. The
                                        mechanical behaviors fire — the re-binding and the perspective publish — but to the
                                        machine the code is already running in, so the operation is a fixed point rather
                                        than a noop. `stay()` is `move(<~>)`.""")
                                                                .example(
                                                                        "stay()              [-- stand in place: the machine pointer re-binds to itself --]")
                                                                .example(
                                                                        "stay() = move(<~>)  [-- the identity move: ~ is the current machine --]")
                                                                .body((lhs, inst) -> {
                                                                    final Machine moved =
                                                                            Machine.current(Machine.current());
                                                                    MachinePerspective.publish(moved);
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend(STOP))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the thread rec to stop: the lhs is the thread itself, never a value it carries")
                                                                .rng(
                                                                        MACH_THREAD_TID,
                                                                        "the same thread, asked to stop — its state() says `stop` once it has ended")
                                                                .argLst()
                                                                .desc("""
                                        ask a thread to stop, for good. Its carrier is interrupted and any waiter is woken:
                                        the thread ends at its next cycle boundary (at once, if it is paused), and only then
                                        does its `state()` say `stop` — stop asks, the thread answers. A stopped thread runs
                                        no further cycle, and `resume` refuses it — a stop ends a thread's life, where a
                                        pause holds it. The rec stays where it was, so `rhs` and `runtime()` remain readable
                                        from the address that held it. A stop ends what the thread does for its owner too: a
                                        console's render loop shuts its surface down (its widgets stop, and a console that
                                        paints its screen shows output at its next prompt), an mqtt session's reader closes
                                        the session, and a timeout's alarm runs the time out at once.""")
                                                                .example(
                                                                        "*<~/thread/ping>.stop()    [-- halt the loop at ping, keeping its rec --]")
                                                                .body((lhs, inst) -> {
                                                                    ((AbstractThread) lhs).stop();
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend(PAUSE))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the thread rec to hold: only a looping thread has a next cycle to hold before")
                                                                .rng(
                                                                        MACH_THREAD_TID,
                                                                        "the same thread, asked to pause — the lhs flows through")
                                                                .argLst()
                                                                .desc("""
                                        ask a looping thread to hold between cycles. It parks at its next cycle boundary, and
                                        only then does its `state()` say `pause`; it sleeps until `resume` wakes it, its rec
                                        and `rhs` untouched — a pause is a hold, where a stop is the end. A thread that does
                                        not loop, or that is stopped, is refused with a warning and left as it was: with no
                                        next cycle there is nothing to pause between. A computer pauses between its monad
                                        steps.""")
                                                                .example(
                                                                        "*<~/thread/ping>.pause()   [-- hold the loop between cycles, rhs intact --]")
                                                                .body((lhs, inst) -> {
                                                                    ((AbstractThread) lhs).pause();
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend("resume"))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the paused thread rec to wake — the lhs is the thread itself")
                                                                .rng(
                                                                        MACH_THREAD_TID,
                                                                        "the same thread, asked to run again — the lhs flows through")
                                                                .argLst()
                                                                .desc("""
                                        ask a paused thread to run again. It wakes, and only then does its `state()` say
                                        `run`, so the next cycle follows at once — the opposing edge of `pause`, and a no-op
                                        on a thread no pause holds. A stopped thread is refused with a warning: `stop` ends a
                                        thread, so there is nothing left for a resume to restart.""")
                                                                .example(
                                                                        "*<~/thread/ping>.resume()  [-- wake the loop: the next cycle follows --]")
                                                                .body((lhs, inst) -> {
                                                                    ((AbstractThread) lhs).resume();
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend(YIELD))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the looping thread that gives up its turn: it is asked to pause")
                                                                .rng(
                                                                        MACH_THREAD_TID,
                                                                        "the same thread, asked to pause — the lhs flows through")
                                                                .argLst(
                                                                        T(MACH_THREAD_TID.maybe()),
                                                                        "the thread that takes the turn: resumed once the lhs has paused (absent, no one takes it, and the yield is a pause)")
                                                                .desc("""
                                        hand the turn from one thread to another, a coroutine's step. The lhs is asked to
                                        pause, as `pause` asks, and the argument is resumed once the lhs has parked at its
                                        cycle boundary, not before (at once, when the lhs is paused already). Two looping
                                        threads that yield to each other take turns. A thread that does not loop, or that is
                                        stopped, is refused with a warning, and its partner is left as it was. A partner that
                                        does not exist (yet) is no one: the yield is then a pause.""")
                                                                .example(
                                                                        "*<~/thread/a>.yield(*<~/thread/b>)  [-- a pauses, and b runs once a has --]")
                                                                .body((lhs, inst) -> {
                                                                    // a partner that does not exist (yet) is no one: the yield is a pause
                                                                    if (inst.arg(0).isNoObj())
                                                                        ((AbstractThread) lhs).pause();
                                                                    else
                                                                        ((AbstractThread) lhs).yield((AbstractThread) inst.arg(0));
                                                                    return lhs;
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend(STATE))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the thread whose state is read")
                                                                .rng(
                                                                        URI_TID,
                                                                        "stop, run or pause")
                                                                .argLst()
                                                                .desc("""
                                        what a thread is doing, as the thread itself says: `run` once it is started, `pause`
                                        once it has parked at a cycle boundary, `run` again once it wakes, and `stop` once it
                                        has ended (and before it starts). `stop`, `pause`, `resume` and `yield` only ask, so
                                        a thread asked to pause says `run` until it has paused. No rec field holds the state:
                                        nothing written into a thread steers it.""")
                                                                .example(
                                                                        "*<~/thread/ping>.state()   [-- run, pause or stop --]")
                                                                .body((lhs, inst) -> ((AbstractThread) lhs).state())
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend(RUNTIME))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the thread whose running time is read")
                                                                .rng(
                                                                        MATH_TIME_TID,
                                                                        "the time::T it has run: to now while it runs, to its end once it has stopped")
                                                                .argLst()
                                                                .desc("""
                                        how long a thread has run: from its start (its `time`) to now, or to its end once it
                                        has stopped, so a stopped thread's runtime holds still. A thread never started has
                                        run for no time.""")
                                                                .example(
                                                                        "*<~/thread/ping>.runtime() [-- how long the loop at ping has run --]")
                                                                .body((lhs, inst) -> ((AbstractThread) lhs).runtime())
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(MACH_INST_TID.extend("await"))
                                                                .dom(
                                                                        MACH_THREAD_TID,
                                                                        "the thread to wait for")
                                                                .rng(
                                                                        ALL.maybeSome(),
                                                                        "the thread's rhs, once it has stopped")
                                                                .argLst(
                                                                        T(MATH_TIME_TID.maybe()),
                                                                        "the most time to wait: the machine's future timeout (its tracer's) when absent")
                                                                .desc("""
                                        wait for a thread to end, then answer its `rhs`: the join of a thread, and for a
                                        looping thread the rhs of its last cycle once it is stopped. A thread never started
                                        answers at once. When the time runs out first, `await` fails and the thread runs on
                                        (stop it if its answer no longer counts), and a thread that ended without answering,
                                        stopped mid-cycle, fails the await too.""")
                                                                .example(
                                                                        "*<~/thread/job>.await()           [-- the job's rhs, once it has ended --]")
                                                                .example(
                                                                        "*<~/thread/job>.await(second::5.0) [-- fails after five seconds, the job running on --]")
                                                                .body((lhs, inst) -> inst.arg(0).isNoObj()
                                                                        ? ((AbstractThread) lhs).await()
                                                                        : ((AbstractThread) lhs).await(inst.arg(0).as(MILLIS_TYPE).realValue().longValue()))
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(CUT_INST_TID)
                                                                .dom(
                                                                        ALL.maybeSome(),
                                                                        "the value the tail starts from: it is the lhs that the cut program was cut off of, gathered whole. A cut that replaces a move states the stream that flows into it where that is known (int for one int, int{4} for four)")
                                                                .rng(
                                                                        ALL.maybeSome(),
                                                                        "whatever the tail answers where it lands — at a peer, the one scattered lane, merged")
                                                                .argLst(
                                                                        URI_TYPE,
                                                                        "where the tail runs: a machine of this server's tree (`<::a::>`, `<~::..>`, `<~>`), or a peer and the machine in it to resume at (`<//worker::a::>`)",
                                                                        T(ALL_STAR),
                                                                        "the tail, as code: it picks up where the chain was cut, and is compiled where it lands. It is code, never one obj, so a tail of one instruction is any count of it, none included (from{2}(...), {?}plus(1)), as the tail of any longer chain is. An absent tail is noobj, the zero, so the cut answers nothing: x times 0 is 0")
                                                                .desc("""
                                        run the rest of a chain in another machine, compiled by that machine. The
                                        nomadic extractor cuts a chain at its first instruction that changes the
                                        current machine (Law.nomadic: move, push, pop, and a cut itself), and the tail
                                        is never compiled by the machine that cut it. A target in this server's machine
                                        tree switches the current machine there, as a move does, and that machine
                                        compiles and runs the tail: `5.move(<::a::>).plus(1)` becomes
                                        `5.cut?<=int(<::a::>, plus(1))`, the cut's dom the stream that flows into it
                                        where that is known, and `~` stays in the machine a push or a pop made
                                        current. A target that names a host ships the program to that server — the
                                        lhs and the cut to the tail's place in it, its root when the target names no
                                        machine past the surface the peer was dialed at — through its `eval`, gathered
                                        back as one lane, except a tail that is one read or one write (`from(</x>)`,
                                        `to(</x>)`) of one obj at the peer itself, which goes through the place's
                                        door, so a client that runs no program is a place too; a host with no peer
                                        dialed is a failure. A host that reaches this machine's own listener, as
                                        written, by a loopback alias (`localhost` for a `0.0.0.0` bind) or by this
                                        host's `::net/host` at the listener's port, is this machine, never its peer:
                                        the tail runs here, in the machine its machine part names. A
                                        target that spells a sum of places (`<//{0,1}>`, `<::a::{b,c}::>`) is a lane at each
                                        of its terms, as the cut distributes over the sum: `cut(<//{0,1}>, tail)` is
                                        `cut(<//0>, tail) + cut(<//1>, tail)`, every lane handed the whole lhs and run at
                                        once, their answers merged as a branch merges its lanes, a term's point copies of
                                        what its lane answers, and the thread left where it stands. The tail
                                        ends at `explain()` and `profile()`, the return home: they stay after the cut
                                        and analyze it where the expression began. A cut holds every timeout:
                                        cut?timeout=n waits n seconds for its run and fails when it runs longer, stopping
                                        the run's thread here (a shipped program's peer is not reached), and a move's or
                                        a branch's ?timeout compiles onto its cut. The target's ?hop is the budget of
                                        what the cut compiles or ships.""")
                                                                .law(Law.nomadic)
                                                                .example(
                                                                        "5.move(<::a::>).plus(1)       [-- compiles to 5.cut?<=int(<::a::>, plus(1)): ::a:: compiles plus(1) --]")
                                                                .example(
                                                                        "push(<~::b::>).plus(1)        [-- compiles to push(<~::b::>).cut(<~>, plus(1)): ~::b:: compiles plus(1) --]")
                                                                .example(
                                                                        "5.move(<//worker>).plus(1)    [-- compiles to 5.cut?<=int(<//worker>, plus(1)): the worker compiles it --]")
                                                                .example(
                                                                        "5.move(<//{0,1}>).plus(1)     [-- cut(<//0>, plus(1)) + cut(<//1>, plus(1)): both run at once, a 6 from each --]")
                                                                .example(
                                                                        "5.move(<::a::>).plus(1).explain() [-- compiles to 5.cut?<=int(<::a::>, plus(1)).explain(): explained here, nothing runs --]")
                                                                .body((lhs, inst) -> {
                                                                    // A CUT WITH AN ABSENT TAIL ANSWERS THE ZERO
                                                                    // (Marko, 2026-11-25): the tail arrives
                                                                    // as noobj, the ring's zero, so the cut is lhs
                                                                    // times 0, and nothing runs or ships,
                                                                    // before any ?timeout is read. A tail that may run
                                                                    // no times ({?}plus(1)) is no zero,
                                                                    // and the EMPTY tail, the code a move that ends a
                                                                    // chain gets, is the unit
                                                                    if (inst.arg(1)
                                                                            .isNoObj()) return noobj();
                                                                    final Obj placeArg = inst.arg(0);
                                                                    final String timeout = inst.tid()
                                                                            .q(TIMEOUT);
                                                                    // A CUT DISTRIBUTES OVER THE SUM ITS PLACE SPELLS
                                                                    // (Marko, 2026-12-10): cut(<//{0,1}>, tail) is
                                                                    // cut(<//0>, tail) + cut(<//1>, tail), as a branch
                                                                    // is the + of its members. Each term of the place,
                                                                    // aligned (a sum of names, //+ among them, aligns to
                                                                    // the sum of what each denotes), is a lane: its own
                                                                    // bare cut of the whole lhs, one step, started as a
                                                                    // branch starts a lane (BranchInst.run: submitted
                                                                    // before any is awaited, and waited on as long as
                                                                    // its cuts may run) and merged as a branch merges
                                                                    // them, a term's point copies of what its lane
                                                                    // answers. The cut is bare, keeping only ?timeout,
                                                                    // as the dom this one states counts the stream,
                                                                    // which the gathered lhs, handed whole, does not
                                                                    // resolve against ({1,2,3} is no int{3} there). A
                                                                    // term of point zero is neither run nor shipped.
                                                                    // The caller stays where it stands: a thread is in
                                                                    // one machine, never in a sum of them
                                                                    final fURI alignedPlace = placeArg.isUri()
                                                                            ? Machine.Helper.align(
                                                                                    Machine.current(), placeArg.uriValue())
                                                                            : null;
                                                                    if (null != alignedPlace && Helper.isSum(alignedPlace))
                                                                        return BranchInst.await(alignedPlace.branches()
                                                                                .filter(term -> !term.p()
                                                                                        .isZero())
                                                                                .map(term -> {
                                                                                    final Inst lane = instB(
                                                                                            null == timeout
                                                                                                    ? CUT_INST_TID
                                                                                                    : CUT_INST_TID.q(
                                                                                                            TIMEOUT,
                                                                                                            timeout),
                                                                                            lst(
                                                                                                    uri(term.p(
                                                                                                            cInt.ONE())),
                                                                                                    inst.arg(1)));
                                                                                    // the lane is compiled, as a tail is, so its
                                                                                    // cut binds the ?timeout it states
                                                                                    return BranchInst.run(
                                                                                            lane,
                                                                                            instLambda((l, i) -> {
                                                                                                final Machine here = Machine.current();
                                                                                                return Inst.Helper.pointed(
                                                                                                        here.processor()
                                                                                                                .apply(here.compiler()
                                                                                                                        .apply(Code.wrapStart(
                                                                                                                                lhs,
                                                                                                                                code(new ArrayList<>(
                                                                                                                                        List.of(lane)))))
                                                                                                                        .asCode())
                                                                                                                .apply(lhs.isMonad() ? lhs : noobj()),
                                                                                                        term.p());
                                                                                            }));
                                                                                })
                                                                                .toList());
                                                                    // A CUT TIMES ITS RUN (Marko, 2026-11-24: all
                                                                    // timeout logic lives in the cut, and a
                                                                    // move's ?timeout, as a branch's, compiles onto
                                                                    // it). The run goes on a virtual::T the cut
                                                                    // awaits at most ?timeout whole seconds, held
                                                                    // as the time it is (second::n), as
                                                                    // a q value cannot carry a typed time yet; a local
                                                                    // cut's landing is this thread's, so
                                                                    // it persists its move as an untimed cut does
                                                                    if (null != timeout) {
                                                                        final Obj seconds = Helper.seconds(timeout);
                                                                        // the bare cut, as a sum's lane is: the dom this one
                                                                        // states counts the stream, which the gathered lhs,
                                                                        // applied whole, does not resolve against ({1,2,3} is
                                                                        // no int{3} there), and its point and span are the
                                                                        // outer call's
                                                                        final Inst untimed = instB(CUT_INST_TID, inst.args());
                                                                        final long millis = seconds.as(MILLIS_TYPE)
                                                                                .realValue().longValue();
                                                                        // THE RUN KNOWS ITS DEADLINE (Marko, 2026-12-11:
                                                                        // "have the cut pass its deadline down to
                                                                        // transport"): every future its transport waits
                                                                        // on waits until then (Tracer.futureTimeoutMillis),
                                                                        // an enclosing cut's earlier deadline kept
                                                                        final long deadline = Math.min(
                                                                                System.currentTimeMillis() + millis,
                                                                                Tracer.Helper.DEADLINE.isBound()
                                                                                        ? Tracer.Helper.DEADLINE.get()
                                                                                        : Long.MAX_VALUE);
                                                                        final VirtualThread run = VirtualThread.virtual(
                                                                                instLambda((l, i) -> ScopedValue.where(
                                                                                                Tracer.Helper.DEADLINE, deadline)
                                                                                        .call(() -> untimed.apply(lhs))));
                                                                        run.apply(noobj());
                                                                        // A RUN THAT OUTLIVES ITS TIME IS STOPPED: the
                                                                        // caller is told it failed, so nothing
                                                                        // the run does after counts (a shipped
                                                                        // program's peer is not reached by the stop)
                                                                        final Obj answer;
                                                                        try {
                                                                            answer = run.await(millis);
                                                                        } catch (final RuntimeException e) {
                                                                            run.stop();
                                                                            throw e;
                                                                        }
                                                                        if (null != run.landedPerspective())
                                                                            Machine.current(run.landedPerspective());
                                                                        return answer;
                                                                    }
                                                                    // THE TARGET'S QUERY IS NOT THE PLACE: its ?hop is
                                                                    // the budget of what the cut compiles
                                                                    // or ships (Marko, 2026-11-24: law_shard states a
                                                                    // remote lane's on its move's target),
                                                                    // stated on the head, where the landing machine's
                                                                    // planner reads a budget
                                                                    // A MACHINE IS NEVER ITS OWN PEER
                                                                    // (Network.Helper.reachesSelf), at run time as the
                                                                    // planners read
                                                                    // it: a target whose origin is one of this
                                                                    // machine's own listen authorities, as written or
                                                                    // by a
                                                                    // loopback alias (ws://localhost:1111 against a
                                                                    // ws://0.0.0.0:1111 bind), names this machine, so
                                                                    // the
                                                                    // tail runs here, in the machine its machine part
                                                                    // names in this server's tree past the surface a
                                                                    // self-loop dial reached it at
                                                                    // (Network.Helper.placeIn: ws://h:p/mtron is the
                                                                    // machine itself), here
                                                                    // when it names none (a path past the surface is
                                                                    // data, refused by landing), and no dial back to
                                                                    // itself is asked for. Each hop of a route that
                                                                    // reaches this
                                                                    // machine is taken here in turn (//me//loopme is
                                                                    // this machine twice), and the first that names
                                                                    // another machine is the target, as spelled
                                                                    // (//me//1 cuts on to //1). Any other target keeps
                                                                    // its spelling
                                                                    if (!placeArg.isUri()
                                                                            || placeArg.uriValue()
                                                                                    .hasTemplates())
                                                                        return Helper.computedCut(
                                                                                lhs, placeArg, inst.arg(1));
                                                                    final fURI named = placeArg.uriValue()
                                                                            .qLess();
                                                                    // //LOCAL IS HERE (Network.alignPrefix): a target
                                                                    // whose authority aligns away is this server's,
                                                                    // so the cut lands in the machine it names in
                                                                    // this tree, here when it is bare
                                                                    fURI target = alignedPlace.isAddressed()
                                                                            ? named
                                                                            : alignedPlace.qLess();
                                                                    for (fURI aligned = alignedPlace.qLess();
                                                                            aligned.isAddressed()
                                                                                    && Network.Helper.reachesSelf(
                                                                                            aligned.origin(),
                                                                                            Network.Helper
                                                                                                    .authorities());
                                                                            aligned = target.isAddressed()
                                                                                    ? Machine.Helper.align(
                                                                                            Machine.current(), target)
                                                                                    : target) {
                                                                        final fURI rest = Network.Helper.placeIn(
                                                                                        Machine.current()
                                                                                                .network(),
                                                                                        aligned)
                                                                                .localize();
                                                                        target = rest.isAddressed()
                                                                                ? rest
                                                                                : Helper.landing(rest, HERE);
                                                                    }
                                                                    final String hop = placeArg.uriValue()
                                                                            .q(HOP);
                                                                    // A CUT INTO THIS SERVER'S MACHINE TREE: the
                                                                    // current machine moves there, as a move
                                                                    // does (it persists), and the tail is compiled and
                                                                    // run by THAT machine — its
                                                                    // compiler, its instruction set, its peers — never
                                                                    // by the one that cut it. `~`
                                                                    // stays where it is: the machine a push or a pop
                                                                    // just made current
                                                                    if (!target.isAddressed()) {
                                                                        if (!HERE.equals(target))
                                                                            MachinePerspective.publish(Machine.current()
                                                                                    .move(target));
                                                                        // ALL OF THE TAIL, by the compiler and the
                                                                        // processor of the machine it landed
                                                                        // in, as Machine.evaluate runs a chain: a tail
                                                                        // of one instruction too, which
                                                                        // Machine.evaluate would resolve and apply
                                                                        // without the rewrites (a lone move
                                                                        // to a host is the cut that reaches it). A
                                                                        // monad rides in unchanged
                                                                        final Machine landed = Machine.current();
                                                                        final List<Inst> program = Code.wrapStart(
                                                                                        lhs,
                                                                                        code(new ArrayList<>(inst.arg(1)
                                                                                                .asCall()
                                                                                                .insts())))
                                                                                .insts();
                                                                        // A BARE MOVE RUNS NOTHING: no lhs and no tail
                                                                        // is the start() a peer is shipped and
                                                                        // answers with nothing, and so does the machine
                                                                        // it lands in here
                                                                        if (program.isEmpty()) return noobj();
                                                                        final Code tail =
                                                                                code(Helper.budgeted(program, hop));
                                                                        return landed.processor()
                                                                                .apply(landed.compiler()
                                                                                        .apply(tail)
                                                                                        .asCode())
                                                                                .apply(lhs.isMonad() ? lhs : noobj());
                                                                    }
                                                                    // A CUT SHIPS TO A PEER, so the peer has to exist:
                                                                    // with none dialed at the authority, the
                                                                    // scatter's eval would resolve to the NATIVE eval —
                                                                    // which evaluates locally — and the
                                                                    // authority would vanish without a word
                                                                    // (`1.move(//abc)` answered 1). Answering the lhs
                                                                    // of a move is not a result: nothing was moved to
                                                                    // and nothing was computed.
                                                                    final fURI cutOrigin = target.origin();
                                                                    final fURI place = Network.Helper.placeIn(
                                                                            Machine.current()
                                                                                    .network(),
                                                                            target);
                                                                    // ONE READ OR ONE WRITE GOES THROUGH THE DOOR
                                                                    // (Marko, 2026-11-23: the remote branch
                                                                    // lane's door, which a keyed lane reaches as a
                                                                    // move): a tail that is one from(</path>)
                                                                    // or one to(</path>) of span one, at the peer
                                                                    // itself, is that read or write, through
                                                                    // the machine's own door (the client's from or to,
                                                                    // else its eval), so a client that
                                                                    // reads and writes but runs no program --
                                                                    // http_client::T, GET and POST -- is a place a
                                                                    // move reaches. A machine in the peer is no door:
                                                                    // its memory is its own, so a program
                                                                    // ships, whether the place names it by its machine
                                                                    // part or names data past the surface. The address
                                                                    // is the peer's own, a path and nothing more:
                                                                    // another authority (an
                                                                    // mqtt topic, a //name) is no address at this
                                                                    // place, and a template is expanded only
                                                                    // where a program runs. ONE OBJ IS ONE READ OR
                                                                    // WRITE, by the instruction's own rule as it runs
                                                                    // anywhere: {3}5.to(</x>) writes 5 and answers {3}5,
                                                                    // {3}5.to?{*}(</x>) writes {3}5, and nothing reads
                                                                    // once or writes nothing. Several
                                                                    // objs are a read or a write apiece, a
                                                                    // run, as any other span is ({2}from(</x>)
                                                                    // multiplies each step's answer by its lhs's
                                                                    // copies): those ship to the place's eval with
                                                                    // every other program
                                                                    final List<Inst> tail = inst.arg(1)
                                                                            .asCall()
                                                                            .insts();
                                                                    final Inst only =
                                                                            1 == tail.size() ? tail.getFirst() : null;
                                                                    final fURI written = null != only
                                                                                    && only.arg(0)
                                                                                            .isUri()
                                                                            ? only.arg(0)
                                                                                    .uriValue()
                                                                            : null;
                                                                    if (null != written
                                                                            && 0 == place.segmentLength()
                                                                            && !place.hasMachine()
                                                                            && only.tid()
                                                                                    .s()
                                                                                    .isOne()
                                                                            && written.isLocal()
                                                                            && written.isAbsolute()
                                                                            && !written.hasTemplates()
                                                                            && (FROM_INST_TID.equals(only.tid()
                                                                                            .basePath())
                                                                                    || TO_INST_TID.equals(only.tid()
                                                                                            .basePath()))
                                                                            && (lhs.isNoObj() || lhs.unique())
                                                                            && (Network.Helper.reachable(
                                                                                            Machine.current(),
                                                                                            cutOrigin)
                                                                                    || Network.Helper.reach(
                                                                                                    Machine.current(),
                                                                                                    cutOrigin,
                                                                                                    only.tid()
                                                                                                            .basePath())
                                                                                            .isObjInst())) {
                                                                        // the address homed at the place, its query
                                                                        // kept (from(</x?docq>)). THE CUT COUNTS
                                                                        // NOTHING (Marko, 2026-12-11: "don't mult. just
                                                                        // return what it has"): the one instruction,
                                                                        // re-addressed at the place, runs here through
                                                                        // the processor as it would run there, so its
                                                                        // point, its argument's count and its dom's rule
                                                                        // are the processor's (to?{*} writes the lhs
                                                                        // whole), and the door it reaches is the place's
                                                                        final fURI address = written.origin(target);
                                                                        return Inst.Helper.pointed(only.p(cInt.ONE())
                                                                                        .asInst()
                                                                                        .args(lst(uri(address).c(only.arg(0).c())))
                                                                                        .apply(lhs),
                                                                                null == only.tid().p() ? cInt.ONE() : only.tid().p());
                                                                    }
                                                                    // ONE DOOR, ONE REFUSAL: the same reachability
                                                                    // question atPeer asks, and a failure that
                                                                    // names where the dial does live when an ancestor
                                                                    // holds it (Network.Helper.unreachable).
                                                                    if (!Network.Helper.reachable(
                                                                            Machine.current(), cutOrigin))
                                                                        throw Network.Helper.unreachable(
                                                                                Machine.current(), target, cutOrigin);
                                                                    // THE PROGRAM SHIPS AS THE CUT ITS MOVE COMPILES TO
                                                                    // THERE, cut(</path>, tail), the
                                                                    // peer's root when the target names no machine in
                                                                    // it, so the tail lands where the move
                                                                    // names, whatever machine the peer's eval stands
                                                                    // in, and is that machine's whole: its
                                                                    // own profile() or explain() run there, where a
                                                                    // shipped move(</path>).tail would be cut
                                                                    // again by the peer, the stretch ending before
                                                                    // them. Nothing to start from is no start
                                                                    // (a seeded lane ships its own start(part), and the
                                                                    // hop budget stated on it, as
                                                                    // written), and nothing to run ships the lhs alone.
                                                                    // NOTHING AT ALL STILL SHIPS A
                                                                    // PROGRAM, start(), which the peer answers with
                                                                    // nothing: the program goes wrapped as
                                                                    // reply(program, tag), and an empty one was written
                                                                    // as nothing, reply(,<tag>), which
                                                                    // the peer could not parse (move(//0) at a
                                                                    // console). An empty code is written id()
                                                                    // now, the unit (Marko, 2026-11-24), which the peer
                                                                    // answers alike. THE BUDGET RIDES ON
                                                                    // THE SHIPPED CUT'S TARGET, which the peer's cut
                                                                    // hands on to the tail it compiles
                                                                    final List<Inst> insts = new ArrayList<>(
                                                                            !lhs.isNoObj()
                                                                                    ? start_(lhs)
                                                                                            .insts()
                                                                                    : tail.isEmpty()
                                                                                            ? List.of(instB(
                                                                                                    START_INST_TID,
                                                                                                    lst()))
                                                                                            : List.of());
                                                                    // the machine the place names, the peer's root when
                                                                    // it names none
                                                                    final fURI landing =
                                                                            Helper.landing(place, ROOT_MACHINE_VID);
                                                                    if (!tail.isEmpty())
                                                                        insts.add(instB(
                                                                                CUT_INST_TID,
                                                                                lst(
                                                                                        uri(
                                                                                                null == hop
                                                                                                        ? landing
                                                                                                        : landing.q(
                                                                                                                HOP,
                                                                                                                hop)),
                                                                                        code(new ArrayList<>(tail))
                                                                                                .tryToInst())));
                                                                    // THE CUT ANSWERS WHAT THE PEER ANSWERS, so the
                                                                    // scatter runs here. Handed back
                                                                    // unrun, the code ran only where a processor
                                                                    // iterated it (Code.iterator() applies);
                                                                    // a cut applied as an inst, alone in an ordered
                                                                    // branch's member, answered the
                                                                    // code itself, and the next inst failed to convert
                                                                    // a code::T
                                                                    return eval_(cutOrigin)
                                                                            .apply(code(insts));
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(SPAWN_INST_TID)
                                                                .dom(
                                                                        ALL.maybeSome(),
                                                                        "the lhs is not consulted: spawn declares a process and a name, it computes nothing from a value")
                                                                .rng(
                                                                        URI_TID,
                                                                        "the dial uri the peer answers at, `<origin>/mtron` — an address, so reaching it is still a dial")
                                                                .argLst(
                                                                        URI_TYPE,
                                                                        "the authority to serve, path included because the node's store mounts there: `<//localhost/worker>` names a node on this physical machine, so a JVM is forked to serve /worker, while an authority naming another host is only declared. A port that is not named is a free one",
                                                                        T(URI_TID.maybe()),
                                                                        "a name to call the spawned authority by this machine's network prefix, `//worker`. Absent, the peer is known by its address alone",
                                                                        T(URI_TID.maybe()),
                                                                        "a boot file the forked node evaluates before it mounts its store and serves — the instruction sets, spaces and processors the peer should own from the start (a category, an fsspace, a processor), named as a uri: `<boot/peer.mtron>`. A relative path resolves against this machine's working directory. Ignored for a remote authority (nothing is forked) and for an address already declared (one node per address)",
                                                                        T(REC_TID.maybe()),
                                                                        "boot args to use with the boot file")
                                                                .desc("""
                                        mint a peer process and declare it in the roster. When the authority is this physical
                                        machine a JVM is forked, its ready marker awaited, and the node retracted again when
                                        the machine holding it is popped. when declaring a remote authority, nothing is
                                        forked. Idempotent by address — asking for an authority already declared finds it
                                        rather than forking a twin — and a half-spawn that fails leaves neither an orphan
                                        process nor a roster row claiming an address nothing serves. The answer is where
                                        the node answers, and only a dial reaches it: membership is declared, never
                                        emergent. A boot file makes the forked node more than a bare node.""")
                                                                .example(
                                                                        "spawn(<//localhost/worker>)                                 [-- fork a node here serving /worker; endpoint ws://localhost:<port>/mtron --]")
                                                                .example(
                                                                        "spawn(<//localhost/worker>, <//worker>)                     [-- and call it //worker: move(<//worker>) now reaches that node --]")
                                                                .example(
                                                                        "spawn(<//localhost/worker>, <//worker>, <boot/peer.mtron>)  [-- fork it, but boot it with the specified boot file --]")
                                                                .example(
                                                                        "spawn(<ws://worker:8555/worker>)                            [-- a remote authority: declared in the roster, nothing forked --]")
                                                                .body((_, inst) -> {
                                                                    final fURI spawn = RemotePeerNode.spawn(
                                                                            inst.arg(0)
                                                                                    .uriValue(),
                                                                            inst.arg(2)
                                                                                            .isNoObj()
                                                                                    ? null
                                                                                    : inst.arg(2)
                                                                                            .uriValue(),
                                                                            inst.arg(3)
                                                                                    .orElse(Rec.rec_noobj()));
                                                                    if (!inst.arg(1)
                                                                            .isNoObj())
                                                                        Machine.current()
                                                                                .network()
                                                                                .registerPrefix(
                                                                                        inst.arg(1)
                                                                                                .uriValue(),
                                                                                        spawn.origin());
                                                                    return uri(spawn);
                                                                })
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(CLIQUE_INST_TID)
                                                                .dom(REC_TID, "network prefixes mapped to WebSocket mtron listener addresses")
                                                                .rng(REC_TID, "the published prefix bindings")
                                                                .argLst(BOOL_TYPE, "publish on every peer when true, or bind at the current frame when false")
                                                                .desc("Add bindings to the network prefix table. Sharing them dials each listener and publishes them there too.")
                                                                .body((lhs, inst) -> NetworkTopology.clique(lhs.asRec(), inst.arg(0).boolValue()))
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(CLUSTER_INST_TID)
                                                                .dom(INT_TID, "the input that starts cluster setup")
                                                                .rng(REC_TID, "the selected prefix bindings")
                                                                .argLst(
                                                                        T(URI_TID.some()), "the network prefixes to form the cluster from",
                                                                        URI_TYPE, "the common closed machine stack, such as ::a::b::")
                                                                .desc("Push missing frames on each peer and connect the networks of those frames.")
                                                                .body((_, inst) -> NetworkTopology.cluster(inst.arg(0), inst.arg(1).uriValue()))
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(TOPOLOGY_INST_TID)
                                                                .dom(INT_TID, "the input that starts the topology read")
                                                                .rng(REC_TID, "source prefix to its live outgoing peers on the selected stack")
                                                                .argLst(
                                                                        T(URI_TID.some()), "the network prefixes to inspect",
                                                                        URI_TYPE, "the common closed machine stack, such as ::a::b::")
                                                                .desc("Read a directed topology for the selected peers and machine stack. An empty list is a source with no live outgoing edges.")
                                                                .body((_, inst) -> NetworkTopology.topology(inst.arg(0), inst.arg(1).uriValue()))
                                                                .create(),
                                                        InstBuilder.build()
                                                                .tid(TOPOLOGY_PEERS_INST_TID)
                                                                .dom(INT_TID)
                                                                .rng(REC_TID, "effective network prefixes for live connections owned by this frame")
                                                                .argLst()
                                                                .desc("Project a frame's live outgoing connections onto its effective network prefixes.")
                                                                .body((_, _) -> Network.Helper.livePrefixes(Machine.current().network()))
                                                                .create(),
                                                        // THE ROUND-TRIP REPLY. A wire client appends nothing to the
                                                        // program it ships: it WRAPS it,
                                                        // because a noobj produced inside the program kills the monad
                                                        // at the next inst whose domain
                                                        // does not admit zero, so a trailing reply would never be
                                                        // reached. As the frame's root this
                                                        // inst always runs, and the payload is evaluated in its body —
                                                        // where "the answer is nothing"
                                                        // is an ordinary return value, not a dead monad.
                                                        // ITS RANGE IS ANY COEFFICIENT: the answer's count is part of
                                                        // the answer, and with a range of #{*}
                                                        // (zero to unbounded) a negative point was a range fail while
                                                        // inst_rng is checked
                                                        InstBuilder.build()
                                                                .tid(REPLY_INST_TID.addQ(BLOCK))
                                                                .dom(
                                                                        ALL.maybe(),
                                                                        "the frame the payload is evaluated against — a shipped program starts at noobj")
                                                                .rng(
                                                                        ANY_TID,
                                                                        "the payload's answer, addressed by the trip's tag; the absent-answer mark when the payload answers nothing")
                                                                .argLst(
                                                                        T(ALL.maybeSome()),
                                                                        "the payload to evaluate on this side",
                                                                        URI_TYPE,
                                                                        "the trip's correlation tag, a uri")
                                                                .desc("""
                                        evaluate a shipped payload and address the answer by the trip it belongs to. This is wire
                                        vocabulary, not a user instruction: a round-tripping client wraps the program it ships, so
                                        the frame's root is the reply and the payload is its (blocking) argument. Addressing the
                                        answer is what lets the client match a reply to its request without an envelope on the
                                        wire — the tag, a hex literal, rides the answer's vid as its last segment: an answer with no
                                        vid is addressed by the tag alone (4@0xa1f30b7c), and one with an address of its own keeps it
                                        (g:V/1/0xa1f30b7c). The client strips a hex last segment, so the tag never leaves the wire. An
                                        answer that is NOTHING has no address to ride (noobj is the zero-coefficient singleton, which
                                        no writer will render with a vid), so it travels as the absent-answer mark instead, and the
                                        client reads it as noobj.""")
                                                                .example(
                                                                        "reply(3.plus(1), <0xa1f30b7c>)       [-- the far side answers 4@0xa1f30b7c --]")
                                                                .example(
                                                                        "reply(noobj, <0xa1f30b7c>)           [-- the far side answers /wire/noobj@0xa1f30b7c: nothing, addressed --]")
                                                                .body((lhs, inst) -> {
                                                                    // the payload arrives RAW: the base path is
                                                                    // declared in Inst.isBlocking(), so
                                                                    // applyArgs neither evaluates nor type-binds it
                                                                    // before the reply can wrap it.
                                                                    // A CALL is evaluated; anything else IS the answer,
                                                                    // answered as it stands — a
                                                                    // value's coefficient is part of it, and applying a
                                                                    // value to the lhs would
                                                                    // compress that coefficient away ({3}34 came back
                                                                    // as 34 that way)
                                                                    Obj payload;
                                                                    try {
                                                                        payload = inst.arg(0)
                                                                                .apply(noobj());
                                                                    } catch (final Exception e) {
                                                                        payload = fail(e);
                                                                    }
                                                                    // final Obj answer = payload.isCall() ?
                                                                    // payload.apply(lhs) : payload;
                                                                    final fURI tag = inst.arg(1)
                                                                            .uriValue();
                                                                    // NOTHING CANNOT HOLD AN ADDRESS. noobj is the
                                                                    // coefficient-zero singleton and the
                                                                    // serializer's root writer flattens it, tag and
                                                                    // all, so the absent answer travels as
                                                                    // the mark instead — a value that says the same
                                                                    // thing and can be addressed (see
                                                                    // NOOBJ_SENTINEL). Everything else is tagged where
                                                                    // the wire keeps it (Helper.tagged)
                                                                    return Helper.tagged(
                                                                            payload.isNoObj()
                                                                                    ? uri(NOOBJ_SENTINEL)
                                                                                    : payload,
                                                                            tag);
                                                                })
                                                                .create()))),
                                uri(REWRITE),
                                        lst(
                                                docWrap(
                                                        InstSet.Helper.rewriter(
                                                                MACH_INST_TID
                                                                        .extend(REWRITE)
                                                                        .extend("nomadic_extract")
                                                                        .q(POST, List.of(M_ISA_TID)),
                                                                Helper::extractNomadic),
                                                        "the nomadic extractor: code is never compiled past an instruction that changes the current machine (Law.nomadic: move, push, pop, cut), so the chain is cut there and the tail is compiled where it lands — a().move(<t>).c().d() becomes a().cut(<t>, c().d()), push(~::b::).c() becomes push(~::b::).cut(<~>, c()) — ahead of every other instruction set's rules. explain() and profile() are the return home: the tail ends before them, so a().move(<t>).c().explain() becomes a().cut(<t>, c()).explain(). A back() ends the tail too: it closes the nearest open move, and what follows runs where that move was made, so a().move(<t>).c().back().d() becomes a().cut(<t>, c()).cut(<::>, d()) from the root. A route moves hop by hop: move(<//0::a:://1::b::>) is move(<//0::a::>).move(<//1::b::>). A keyed branch is sugar for its lanes, each lane whole at its place: branch(<p> => a, <q> => b) becomes branch(cut(<p>, a), cut(<q>, b)), and a branch's ?timeout goes onto each lane's cut"))));
        docWrap(
                this,
                "the machine instruction set for nesting machines and their components instset, compiler, memory, network, processor");
        super.setup();
    }

    @Override
    public Set<Sugar> sugars() {
        return new LinkedHashSet<>();
    }

    public static class Helper {
        private Helper() {
            // do nothing
        }

        /**
         * THE TRIP'S TAG, WHERE THE WIRE KEEPS IT. The tag is the vid's last segment, never a replacement for the vid: an
         * answer's own vid is its identity (a graph element's g:V/1), and a tag that replaced it detached every addressed
         * answer a lane shipped home. One with no vid is addressed by the tag alone, and a tag that is not a hex literal
         * comes from a client built before the hex segment: it replaces the vid, as that client's router expects.
         * clone().selfVID, never vid(): vid() clones AND WRITES the tagged obj at the address (Obj.Helper.objClone ->
         * objCheckAndSave -> Machine.write), so on the far side every trip would leave a bookkeeping entry on its
         * variableStack.
         * <p>
         * WHAT HOLDS NO ADDRESS ON THE WIRE PASSES THE TAG ON. A bag's vid (a barrier's, say, where to?T{*}<=T{*} wrote
         * it) stays on this machine, as the serializer writes only its members ({…}@x reads as at(x)), so each member
         * carries the tag, a clone of it (a bag's clone shares its members), and the socket reads the trip off the
         * first. A rel's vid is written on its last element, so that element carries the tag, and a bag there tags its
         * members: tagged whole, josh=>{ripple,lop} went out as josh=>{ripple,lop}@<0x…> and came home as the code
         * map(josh=>{ripple,lop}).at(<0x…>) (Marko, 2026-11-29: "if we see it here, then its a leak").
         */
        private static Obj tagged(final Obj answer, final fURI tag) {
            if (answer.isObjs())
                return objs(answer.stream().map(member -> tagged(member, tag)).toList());
            // A COUNTED ARROW KEEPS ITS COUNT ON THE ARROW (2026-12-01): first() and second() hand an end out scaled by
            // the arrow's count (Rel.firstDirect), so an arrow rebuilt from them and counted again counted its ends
            // too,
            // and {2}(marko=>ripple) came home as {2}({4}marko=>{4}ripple). It is rebuilt from its own ends
            if (answer.isRel())
                return rel(
                                answer.asRel().jvm().get0(),
                                tagged(answer.asRel().jvm().get1(), tag))
                        .c(answer.c());
            final Obj clone = answer.clone();
            return clone.selfVID(
                    null == clone.vid() || !studio.phaseshift.metatron.util.CommonUtil.isHex(tag.name())
                            ? tag
                            : clone.vid().extend(tag.toString()));
        }

        /** Gather values that chose the same machine so folds in its tail see the whole share. */
        private static Obj computedCut(final Obj lhs, final Obj target, final Obj tail) {
            final boolean qualified =
                    target.isInst() && MOVE_INST_TID.equals(target.tid().basePath());
            final Obj expression = qualified ? target.asInst().arg(0) : target;
            final fURI move = qualified ? target.tid() : MOVE_INST_TID;
            final Machine origin = Machine.current();
            final Map<fURI, List<Obj>> shares = new LinkedHashMap<>();
            for (final Obj input : lhs.isNoObj() ? List.of(lhs) : lhs.stream().toList()) {
                final Obj destination = expression.apply(input);
                if (destination.isFail()) return destination;
                if (!destination.isUri()
                        || !destination.unique()
                        || destination.uriValue().hasTemplates())
                    throw MTronException.of("move destination must evaluate to one concrete uri, got %s", destination);
                final fURI place = Machine.Helper.align(origin, destination.uriValue());
                shares.computeIfAbsent(place, ignored -> new ArrayList<>()).add(input);
            }
            return objs(shares.entrySet().stream().map(share -> {
                final List<Inst> steps = new ArrayList<>();
                steps.add(instB(move, lst(uri(share.getKey()))));
                steps.addAll(tail.asCall().insts());
                final Obj input = objs(share.getValue());
                final Code program = Code.wrapStart(input, code(steps));
                final Supplier<Obj> run = () -> origin.processor()
                        .apply(origin.compiler().apply(program).asCode())
                        .apply(input.isMonad() ? input : noobj());
                return shares.size() == 1 ? run.get() : Machine.Helper.evalAt(origin, run);
            }));
        }

        /**
         * THE NOMADIC EXTRACTOR (Marko, 2026-11-24): code is never compiled past an instruction that changes
         * {@code Machine.current()} ({@link Law#nomadic}: move, push, pop, cut). A metatron server runs a stack of
         * machines, each with its own compiler, spaces, instruction set and processor, so the rest of a chain after
         * such an instruction is cut off as written, and the machine it lands in compiles it.
         * <ul>
         *   <li>A MOVE IS THE CUT: {@code a().move(<target>).c().d()} becomes {@code a().cut(<target>, c().d())}. A
         *       target in this server's machine tree switches the current machine there, as a move does, and that
         *       machine compiles and runs the tail. A target that names a host ships the tail to that server, whose own
         *       extractor cuts the {@code move(</path>)} the program arrives with, so the receiving thread moves to the
         *       path and the tail is compiled there. A computed target stays in the cut until its input arrives.</li>
         *   <li>A SUM OF PLACES IS A LANE AT EACH (Marko, 2026-12-10): {@code a().move(<//{0,1}>).c()} becomes
         *       {@code a().cut(<//{0,1}>, c())} wherever the move stands, a bare move too, and the cut distributes over
         *       the sum, {@code cut(<//0>, c()) + cut(<//1>, c())}, its lanes run at once. The thread, in one machine at
         *       a time, follows none of them, so what follows the move's back() runs here, as after a host's cut.</li>
         *   <li>A PUSH OR A POP KEEPS ITS INSTRUCTION, which mints or discards the machine, and the tail follows as
         *       {@code cut(<~>, tail)}: compiled in whichever machine the push or the pop made current. So does a move
         *       to {@code ~} (it is {@code stay()}), and a cut written
         *       with more of the chain after it.</li>
         *   <li>A KEYED BRANCH IS SUGAR FOR ITS LANES (stage 3): {@code branch(<p> => a)} becomes
         *       {@code branch(cut(<p>, a))}, each lane whole at its place, its own {@code explain()} or {@code profile()}
         *       run there ({@link #desugared}); and a branch's {@code ?timeout} goes onto its lanes' cuts ({@link #timed}).
         *       Both happen to every branch before the first machine change, the one this machine compiles.</li>
         *   <li>THE TAIL ENDS AT HOME: {@code explain()} and {@code profile()} stay after the cut and analyze the chain
         *       where the expression began ({@link #isHome}), so {@code 1.move(<::a::>).plus(1).explain()} becomes
         *       {@code 1.cut?<=int(<a>, plus(1)).explain()}.</li>
         * </ul>
         * A nomadic instruction that ends the chain has no tail and is left as written, except a move to a host: the
         * move instruction re-homes a thread inside this server and never leaves it, so only a cut reaches a peer, and
         * that cut's tail is empty. An instruction is matched by its base path, because the chain may arrive resolved
         * and a resolved tid carries its range and domain. A BACK() CLOSES THE NEAREST OPEN MOVE: the stretch from a
         * move to its matching back() is the cut's tail, and what follows runs where the move was made (a host cut
         * comes home by itself; an in-tree one is followed by {@code cut(<origin>, rest)}, which ends before an
         * {@code explain()} or {@code profile()}); a move closed where it is made is dropped unless its span, point or
         * {@code ?timeout} is the move's to run, and a back() with no open move is refused where it runs. A ROUTE MOVES
         * HOP BY HOP everywhere in the chain: {@code move(<//0::a:://1::b::>)} is {@code move(<//0::a::>).move(<//1::b::>)}, its
         * names unaligned, so each machine on the route resolves its own hop. The extractor stops at the
         * first cut and returns the rest as written: the tail is a program, re-planned where it lands, so a nested move
         * keeps its spelling and is resolved by the destination's own tables (aligning it here would bake this
         * machine's denotation into a program meant to be re-homed). Only its types are this machine's: in a chain
         * grounded in its seed or read, each tail instruction states the dom and rng this machine's typing resolved it
         * to (Marko, 2026-12-02). It runs ahead of every other instruction set's rules ({@code ?post=[/m]}), so no rule
         * of this machine rewrites a tail it does not own.
         * <p>
         * A PREFIXED TARGET IS ALIGNED BEFORE THE CUT, and the aligned form is what the cut carries:
         * {@code move(<self:/a>)} denotes a real authority, and the far side has never heard of this machine's names.
         * The alignment goes through {@link Machine.Helper#align}, the door the runtime uses, so a spelling cannot
         * resolve one way at compile time and another when it runs.
         * <p>
         * THE STATE BOUNDARY IS HOST PRESENCE, as it always was: a target that names a host is the only cut whose tail
         * runs in the receiver's frame state ({@link Network.Helper} — {@code boundary} swaps the perspective, arg
         * frames and thread away and back), while a cut into this server's tree re-homes the running thread and
         * persists, as a move does. The COMPILATION boundary is every machine change.
         */
        static Code extractNomadic(final Code source) {
            final List<fURI> nomadic = Law.Helper.claimants(Law.nomadic).stream()
                    .map(term -> term.tid().basePath())
                    .toList();
            // A KEYED BRANCH IS SUGAR FOR ITS LANES (desugared), and A BRANCH'S TIMEOUT IS ITS LANES' (Marko,
            // 2026-11-24:
            // "branch?timeout compiles to branch(cut?timeout, cut?timeout)"): the branch states it for the writer's
            // convenience, and each lane's cut keeps it, so all of the timing is the cut's. Every branch before the
            // first
            // machine change is this machine's to compile
            // A ROUTE MOVES HOP BY HOP (Marko, 2026-12-04: "we already support //.// snaking", as *//0//1/data/g
            // reads):
            // move(<//0::a::b:://1::c::d::>) is move(<//0::a::b::>).move(<//1::c::d::>), so each machine on the route
            // resolves its own
            // hop with its own tables, and each hop is a move a back() closes
            final List<Inst> given = source.insts().stream()
                    .<Inst>mapMulti((inst, hops) -> {
                        final List<fURI> route = MOVE_INST_TID.equals(inst.tid().basePath())
                                        && inst.arg(0).isUri()
                                        && !inst.arg(0).uriValue().hasTemplates()
                                ? inst.arg(0).uriValue().splitByAuthority()
                                : List.of();
                        if (route.size() < 2) hops.accept(inst);
                        else
                            IntStream.range(0, route.size())
                                    .forEach(h -> hops.accept(
                                            instB(0 == h ? inst.tid() : MOVE_INST_TID, lst(uri(route.get(h))))));
                    })
                    .toList();
            final int departs = IntStream.range(0, given.size())
                    .filter(i -> nomadic.contains(given.get(i).tid().basePath()))
                    .findFirst()
                    .orElse(given.size());
            final List<Inst> insts = IntStream.range(0, given.size())
                    .mapToObj(i -> {
                        if (i >= departs
                                || !BRANCH_INST_TID.equals(given.get(i).tid().basePath())) return given.get(i);
                        final Inst branch = given.get(i).args().isRec() ? desugared(given.get(i)) : given.get(i);
                        return branch.tid().hasQ(TIMEOUT) && !branch.args().isRec() ? timed(branch) : branch;
                    })
                    .toList();
            final Code code = insts.equals(source.insts()) ? source : code(insts);
            for (int i = 0; i < insts.size(); i++) {
                final Inst inst = insts.get(i);
                if (!nomadic.contains(inst.tid().basePath())) continue;
                // THE STRETCH ENDS AT HOME: the remote part runs up to the first explain() or profile(), which stay
                // after the cut and run here, or up to the back() that closes this move, each move in the stretch
                // opening a pair a later back() closes (Marko, 2026-12-04: "back() would stop the cut()")
                final boolean moving = MOVE_INST_TID.equals(inst.tid().basePath());
                final boolean computedMove = moving
                        && !inst.arg(0).isNoObj()
                        && (!inst.arg(0).isUri() || inst.arg(0).uriValue().hasTemplates());
                // WHERE A WRITTEN MOVE LANDS, aligned here, and whether the thread follows it: never to a host, whose
                // tail runs in the peer's frame, and never to A SUM OF PLACES (<//{0,1}>, <::a::{b,c}::>), which the
                // cut runs as a lane at each of its terms (Marko, 2026-12-10), a thread standing in one machine at a
                // time. Such a move is cut wherever it stands in the chain, and what follows its back() runs here
                final fURI aligned = !moving || computedMove
                        ? null
                        : Machine.Helper.align(Machine.current(), inst.arg(0).isNoObj() ? UP : inst.arg(0).uriValue());
                final boolean leaves = null != aligned && (aligned.isAddressed() || Helper.isSum(aligned));
                int end = i + 1;
                int open = 0;
                while (end < insts.size() && !isHome(insts.get(end))) {
                    final fURI step = insts.get(end).tid().basePath();
                    if (moving && 0 == open && BACK_INST_TID.equals(step)) break;
                    if (MOVE_INST_TID.equals(step)) open++;
                    else if (BACK_INST_TID.equals(step)) open--;
                    end++;
                }
                final boolean closed = end < insts.size()
                        && BACK_INST_TID.equals(insts.get(end).tid().basePath());
                final List<Inst> home = insts.subList(closed ? end + 1 : end, insts.size());
                final boolean last = i + 1 == end;
                // an instruction already followed by its cut was extracted on an earlier pass: the stretch is the
                // cut's,
                // or a move that stays a move is followed by the cut to ~ it was given and the return its back() made
                if (i + 1 < insts.size()
                        && CUT_INST_TID.equals(insts.get(i + 1).tid().basePath())
                        && !computedMove
                        && !leaves
                        && (i + 2 == end
                                || (moving
                                        && i + 3 == end
                                        && insts.get(i + 1).arg(0).isUri()
                                        && HERE.equals(insts.get(i + 1).arg(0).uriValue())
                                        && (CUT_INST_TID.equals(
                                                        insts.get(i + 2).tid().basePath())
                                                || MOVE_INST_TID.equals(
                                                        insts.get(i + 2).tid().basePath()))))) return code;
                // A BACK() INTO THIS SERVER'S TREE RETURNS THE THREAD: a cut to a host runs its tail in the receiver's
                // frame and comes back, but a cut in this server's tree re-homes the thread, so what follows the back()
                // is cut to the machine the move was made in, where it is compiled, its own moves cut in turn. The
                // return ends at home too: an explain() or profile() after the back() stays after the return, and
                // analyzes the whole chain with nothing run
                final fURI origin = null == Machine.current().vid()
                        ? ROOT_MACHINE_VID
                        : Machine.current().vid();
                final int away = IntStream.range(0, home.size())
                        .filter(k -> isHome(home.get(k)))
                        .findFirst()
                        .orElse(home.size());
                final List<Inst> returned = !closed
                        ? home
                        : Stream.concat(
                                        Stream.of(
                                                0 == away
                                                        ? instB(MOVE_INST_TID, lst(uri(origin)))
                                                        : instB(
                                                                CUT_INST_TID,
                                                                lst(
                                                                        uri(origin),
                                                                        code(new ArrayList<>(home.subList(0, away)))
                                                                                .tryToInst()))),
                                        home.subList(away, home.size()).stream())
                                .toList();
                final List<Inst> cut = new ArrayList<>(insts.subList(0, i));
                // THE TAIL SHIPS TYPED, NEVER REWRITTEN (Marko, 2026-12-02: "type the post-parse code::T instructions,
                // just don't rewrite them"): in a chain grounded in its own seed or read, each instruction of the tail
                // states the dom and rng this machine's typing resolved it to (Rewriter.Helper.typed), so the machine
                // it
                // lands on compiles it from the type of what the move hands it, an empty stream included. A chain with
                // no seed (a branch member, compiled without its lhs) only guesses its types, and ships as written.
                // A tail of one instruction is that instruction, as the parser reads cut(<a>, plus(1)); a move that
                // ends the chain has the EMPTY tail, the unit, which the cut ships as nothing to run (never the absent
                // tail, noobj, the zero, which answers nothing)
                final fURI head = insts.getFirst().tid().basePath();
                final List<Inst> typing = last || !(START_INST_TID.equals(head) || FROM_INST_TID.equals(head))
                        ? null
                        : Rewriter.Helper.contracts(code);
                final Obj tail = last
                        ? code(new ArrayList<>())
                        : code(new ArrayList<>(IntStream.range(i + 1, end)
                                        .mapToObj(k -> null == typing
                                                ? insts.get(k)
                                                : instB(
                                                        Rewriter.Helper.typed(
                                                                insts.get(k).tid(), typing.get(k)),
                                                        insts.get(k).args()))
                                        .toList()))
                                .tryToInst();
                if (computedMove) {
                    // Each input chooses where its own tail runs. Preserve the expression until that input arrives.
                    // A qualified move carries its walk and point into the concrete program.
                    final Obj target = inst.tid().s().isOne()
                                    && inst.tid().p().isOne()
                                    && !(inst.arg(0).isInst()
                                            && MOVE_INST_TID.equals(
                                                    inst.arg(0).tid().basePath()))
                            ? inst.arg(0)
                            : instB(MOVE_INST_TID.s(inst.tid().s()).p(inst.tid().p()), inst.args());
                    cut.add(instB(
                            inst.tid().hasQ(TIMEOUT)
                                    ? CUT_INST_TID.q(TIMEOUT, inst.tid().q(TIMEOUT))
                                    : CUT_INST_TID,
                            lst(target, tail)));
                    cut.addAll(returned);
                    return code(cut);
                }
                if (moving) {
                    final fURI written =
                            inst.arg(0).isNoObj() ? UP : inst.arg(0).uriValue();
                    // A SPAN WALKS AND A POINT MULTIPLIES (Marko, 2026-11-24: {3}move(<..>) walks up a tree of
                    // machines). A move in this server's tree that carries either stays a move, which runs its own
                    // span, each step from where the last one landed, and its own point; the tail follows it as a
                    // push's
                    // does. A host target is absolute, so a span on it is idempotent and the one cut is the walk
                    final boolean walks =
                            !inst.tid().s().isOne() || !inst.tid().p().isOne();
                    if (leaves || (!last && !HERE.equals(aligned) && !walks)) {
                        final Obj where = !inst.arg(0).isNoObj() && aligned.equals(written) ? inst.arg(0) : uri(aligned);
                        // the value passes through a move unchanged, so a host move's point is the lhs's: it rides on
                        // the instruction before the move, and the tail's folds count it (5.move{3}(<//h>).count() is
                        // 3).
                        // WITH NOTHING BEFORE IT the point stays on the cut, a branch member's head, where it is copies
                        // of what the lane answers (Marko, 2026-11-24: "cut{2}() will duplicate data"); and the move's
                        // ?timeout is its cut's to keep.
                        // THE CUT'S DOM IS THE STREAM THAT FLOWS INTO THE MOVE (Marko, 2026-11-25: "the rng of the
                        // previous
                        // inst should be the dom of the next"). This rewrite mints the cut, so the resolver would bind
                        // it to
                        // the cut's own #{*}. In a chain that starts from its own seed, where the instruction before
                        // the
                        // move runs once (a span of one: a range span sums its runs into a stream) and answers the
                        // whole
                        // stream at once (the seed, or a gather: isBatching would admit a pager, whose rng is one
                        // page's),
                        // its resolved rng times its point and the move's is the cut's dom: 1.move(<//h>) cuts an int,
                        // {1,2,3,4}.move(<//h>) an int{4}, and {1,2,3,4}.count{2}().move(<//h>) an int{2}. Anywhere
                        // else
                        // the count is not known here, so the cut keeps #{*} and gathers: after an instruction that
                        // answers per obj, a dom of one would run the cut, and every fold in its tail, once per answer;
                        // a chain with no seed (a branch member, compiled without its lhs) only guesses its types; a
                        // dom
                        // that may hold nothing (a sup, a ;'s empty seed, a move{0}) would never run the cut, or seed
                        // it;
                        // and a count known only as a range (a move{2,3}, a count{2,3}()) pages its stream, which a
                        // split of a range never ends. Only the chain before the move is resolved here
                        final Inst flowing = cut.isEmpty()
                                        || !START_INST_TID.equals(
                                                cut.getFirst().tid().basePath())
                                ? null
                                : Rewriter.Helper.contracts(code(new ArrayList<>(cut)))
                                        .getLast();
                        final fURI flows = null == flowing
                                        || !flowing.tid().hasRng()
                                        || !flowing.tid().s().isOne()
                                        || !(flowing.isInitial() || flowing.isGather())
                                ? null
                                : flowing.tid()
                                        .rng()
                                        .c(c -> c.mult(flowing.tid().p())
                                                .mult(inst.tid().p()));
                        final fURI dom = null == flows
                                        || flows.isZeroable()
                                        || !flows.c().isExact()
                                ? null
                                : flows;
                        final fURI timed = inst.tid().hasQ(TIMEOUT)
                                ? CUT_INST_TID.q(TIMEOUT, inst.tid().q(TIMEOUT))
                                : CUT_INST_TID;
                        final Inst moved = instB(null == dom ? timed : timed.dom(dom), lst(where, tail));
                        if (!inst.tid().p().isOne() && !cut.isEmpty()) {
                            final Inst before = cut.getLast();
                            cut.set(
                                    cut.size() - 1,
                                    before.p(before.tid().p().mult(inst.tid().p()))
                                            .asInst());
                        }
                        cut.add(
                                inst.tid().p().isOne() || !cut.isEmpty()
                                        ? moved
                                        : moved.p(inst.tid().p()).asInst());
                        cut.addAll(leaves ? home : returned);
                        return code(cut);
                    }
                }
                // a move closed where it is made goes nowhere: the pair is dropped, unless the move walks, counts or
                // times, whose span, point and ?timeout are the move's to run, so it stays a move and its back()
                // returns
                if (last
                        && !(closed
                                && moving
                                && !(inst.tid().s().isOne()
                                        && inst.tid().p().isOne()
                                        && !inst.tid().hasQ(TIMEOUT))))
                    return closed
                            ? code(new ArrayList<>(
                                    Stream.concat(cut.stream(), home.stream()).toList()))
                            : code;
                // a move that stays a move hands its ?timeout to the cut after it, which times the tail
                cut.add(inst.tid().hasQ(TIMEOUT) ? instB(inst.tid().removeQ(TIMEOUT), inst.args()) : inst);
                cut.add(instB(
                        inst.tid().hasQ(TIMEOUT)
                                ? CUT_INST_TID.q(TIMEOUT, inst.tid().q(TIMEOUT))
                                : CUT_INST_TID,
                        lst(uri(HERE), tail)));
                cut.addAll(moving ? returned : home);
                return code(cut);
            }
            return code;
        }

        /**
         * A KEYED BRANCH IS SUGAR (Law.nomadic, stage 3; Marko, 2026-11-24: "whole lane at p straight to cut"): each key
         * {@code <p> => program} is the lane {@code cut(<p>, program)}, whole at p (its own explain() or profile() run
         * there), the key's {@code ?timeout} the cut's and its {@code ?hop} the target's, and the home key
         * ({@code <~>}) is its program, in a cut that stays when it states a timeout or when the program's head names
         * another place, which would otherwise read as a lane there ({@link BranchInst#lanes}). Every lane is handed the
         * whole lhs, keyed or not. A branch its lanes refuse (a {@code ?split}, retired: a deal is a partition's) stays
         * keyed here and is refused where it runs ({@link BranchInst#lanes}), and so does a key that is a designator
         * itself ({@code peer}, {@code #}), which names its places only then.
         */
        private static Inst desugared(final Inst branch) {
            if (BranchInst.designated(branch)) return branch;
            // a branch its lanes refuse (a ?split) stays keyed: it refuses where it runs, and only there, where a throw
            // here would leave the whole chain as written, every later move uncut
            final List<BranchInst.Lane> lanes;
            try {
                lanes = BranchInst.lanes(branch);
            } catch (final MTronException e) {
                return branch;
            }
            return instB(
                    branch.tid().removeQ(TIMEOUT),
                    lst(lanes.stream().map(BranchInst.Lane::member).toList()));
        }

        /**
         * A branch whose {@code ?timeout} its lanes carry, the branch stating none: a member headed by a move or a cut
         * that states no {@code ?timeout} of its own takes the branch's, and a home member, which has no move, is
         * timed by a cut that stays, {@code cut?timeout=n(<~>, member)}, as every timeout is a cut's.
         */
        private static Inst timed(final Inst branch) {
            final String timeout = branch.tid().q(TIMEOUT);
            return instB(
                    branch.tid().removeQ(TIMEOUT),
                    lst(branch.args()
                            .<Obj>elements()
                            .map(member -> {
                                final List<Inst> insts = BranchInst.program(member);
                                final Inst head = insts.isEmpty() ? null : insts.getFirst();
                                if (null == head || head.tid().hasQ(TIMEOUT)) return member;
                                if (!CUT_INST_TID.equals(head.tid().basePath())
                                        && !MOVE_INST_TID.equals(head.tid().basePath()))
                                    return (Obj) instB(
                                            CUT_INST_TID.q(TIMEOUT, timeout),
                                            lst(uri(HERE), code(insts).tryToInst()));
                                final List<Inst> lane = new ArrayList<>(insts);
                                lane.set(0, instB(head.tid().q(TIMEOUT, timeout), head.args()));
                                return member.isInst() ? (Obj) lane.getFirst() : code(lane);
                            })
                            .toList()));
        }

        /**
         * Whether a place SPELLS A SUM, which a cut distributes over (Marko, 2026-12-10): a branch, as {@code <//{0,1}>}
         * and {@code <::a::{b,c}::>} do, or a point of its own, as two names for one place sum to it
         * ({@code <loop://self>{2}}). The cut runs a lane at each of its terms ({@link fURI#branches}), and a move to one
         * is cut wherever it stands, as a thread stands in one machine at a time.
         */
        public static boolean isSum(final fURI place) {
            return place.hasBranches() || !place.p().isOne();
        }

        /**
         * A {@code ?timeout} as the time it is, {@code second::n}: whole seconds, as a q value cannot carry a typed time
         * yet (Marko, 2026-11-05). Anything else is refused before anything runs.
         */
        public static Obj seconds(final String timeout) {
            final Obj seconds = ObjmtronSerializer.parse(timeout);
            if (!seconds.isInt()) throw MTronException.of("?%s=%s is not a whole number of seconds", TIMEOUT, timeout);
            return real(seconds.intValue().doubleValue(), MATH_SECOND_TID, null);
        }

        /**
         * A CUT'S BUDGET ON THE HEAD of the program it compiles or ships: {@code ?hop} stated on the first instruction,
         * where a planner reads a run's budget ({@code Shard.hopAxis}: the earliest wins), as law_shard states a home
         * lane's. No budget, or no instruction, leaves the program as it is.
         */
        public static List<Inst> budgeted(final List<Inst> insts, final String hop) {
            if (null == hop || insts.isEmpty()) return insts;
            final List<Inst> budgeted = new ArrayList<>(insts);
            budgeted.set(
                    0,
                    instB(insts.getFirst().tid().q(HOP, hop), insts.getFirst().args()));
            return budgeted;
        }

        /**
         * THE RETURN HOME (Marko, 2026-11-24): {@code explain()} and {@code profile()}, and the bare
         * {@code profile_collate()} a distribution plan ends a profiled run with, analyze the chain before them where
         * the expression began. A remote stretch ends at them: {@code 1.move(<::a::>).plus(1).explain()} is
         * {@code 1.cut?<=int(<a>, plus(1)).explain()}, which explains the cut here and runs nothing, and a profile times
         * the cut here, each run starting from home.
         */
        private static boolean isHome(final Inst inst) {
            final fURI base = inst.tid().basePath();
            return EXPLAIN_INST_TID.equals(base)
                    || PROFILE_INST_TID.equals(base)
                    || (PROFILE_COLLATE_TID.equals(base) && inst.args().isEmpty());
        }

        /**
         * The frame a frame instruction ADDRESSES: the {@code ..} arithmetic first (one definition, shared with
         * push), then a read. The address is resolved before it is read — never matched — because these instructions
         * name a PLACE, and a place with a {@code ..} in it is an expression rather than a key.
         * <p>
         * The root is answered directly: {@code ::} is its one spelling once resolved (a {@code ..} past it is refused,
         * ruling 18), so the equality check catches it. Anything that resolves to something other than a frame is refused BY
         * ADDRESS, so the message names what was asked for rather than what was found.
         */
        public static Machine machineAt(final Machine here, final fURI target, final String instruction) {
            final fURI address = Machine.Helper.machineAddress(here, target);
            if (null == address || address.isEmpty() || address.equals(ROOT_MACHINE_VID)) return Machine.root();
            final Obj found = Machine.read(address);
            if (!found.isMachine())
                throw MTronException.of(
                        "%s(%s) found no machine: resolved %s is %s",
                        instruction, target, address, found.isNoObj() ? "empty" : "a " + found.tid());
            return found.asMachine();
        }

        /**
         * THE MACHINE A PLACE NAMES in a server's tree, as a cut lands there: its machine part, or {@code otherwise} when it
         * names none, a peer's root for a peer's cut and here for a self-loop's. A place's path is data (rulings 6 and 10),
         * so a cut never lands at it: the legacy route reading, {@code //0/a//1/b}, that took its segments for a machine's
         * labels is retired (phase 3 (b)), and a place that names data is refused rather than landed somewhere else. A
         * place whose hops lead on past its machine is a route, never data, and a cut lands in one machine: it is refused
         * as a route, where a move takes one hop by hop (the nomadic extractor splits it).
         */
        public static fURI landing(final fURI place, final fURI otherwise) {
            if (1 < place.splitByAuthority().size())
                throw MTronException.of(
                        "a cut lands in one machine, and %s routes on past it: a route is moved hop by hop, move(<//0::a::>).move(<//1::b::>)",
                        place);
            if (0 < place.segmentLength())
                throw MTronException.of(
                        "a cut lands in a machine, and %s names data there: a machine is spelled with its labels (//0::a::)",
                        place);
            return place.hasMachine() ? fURI.Singleton.empty().machine(place.machine()) : otherwise;
        }

        /**
         * Whether two handles name the SAME frame. A machine's identity is its ADDRESS, not its object identity: a
         * read that answers with a machine can hand back an equal-but-distinct instance (verified — a read of a
         * frame's address is {@code .eq} to the machine {@code push(a)} returned while {@code ==} is false), so
         * comparing references makes {@code pop(<~>)} silently do nothing instead of popping.
         */
        public static boolean sameFrame(final Machine one, final Machine two) {
            if (one == two) return true;
            final fURI oneVID = one.vid();
            final fURI twoVID = two.vid();
            return null != oneVID && oneVID.equals(twoVID);
        }
    }
}
