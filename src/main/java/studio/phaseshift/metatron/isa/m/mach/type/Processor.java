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

package studio.phaseshift.metatron.isa.m.mach.type;

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet;
import studio.phaseshift.metatron.isa.m.db.grph.grphInstSet;
import studio.phaseshift.metatron.isa.m.db.tble.tbleInstSet;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.web.webInstSet;
import studio.phaseshift.metatron.isa.m.web.parser.jsonldInstSet;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Binder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ComputerPlan;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Resolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Selector;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.parser.mtronParser;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.GenericBinder;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.ScoringResolver;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter.FixPointRewriter;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.resolver.SpecificitySelector;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.memory.BasicMemory;
import studio.phaseshift.metatron.isa.m.mach.type.processor.BasicSwarmProcessor;
import studio.phaseshift.metatron.isa.m.mach.type.processor.RawComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.SingleComputer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.sys.type.ExecutionStack;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple.Triplet;

import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.type.impl.MLst;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.transientFail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * processor::T — the architecture: a machine component (never a thread). It is the schema of computation, one per
 * machine, and a computation's state is its computer's, not its own: it only indexes the computers it mints
 * ({@code ~::proc/comp/<n>}) and holds the machine's fail stack ({@code ~::proc/fail}).
 * {@link #apply(Code)} instantiates a {@link Computer} — the instance that runs the code. The per-instruction runtime
 * lives in {@link Helper} (resolve-one → guards → function application → coefficient), inherited by every call path.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Processor extends Component {

    /**
     * THE MACHINE'S EVALUATIONS, in its processor's analyzer ({@code ~::proc/analyzer/analysis}), on by default and
     * kept by the processor, so they outlive the computers that ran them: {@code eval} counts each run as it starts,
     * {@code time} times it to its end, and {@code fail} counts each uncaught fail a run halts with — as {@code eval}
     * counts a nested run, a fail a nested evaluation raised counts again in each evaluation it fails.
     */
    fURI EVAL_PROBE = f("eval");
    fURI TIME_PROBE = f(TIME);
    fURI FAIL_PROBE = f("fail");

    /** The number of computers minted with this runtime type. */
    static fURI computerCountProbe(final fURI tid) {
        return f(COMPUTER).extend(tid.name()).extend(COUNT);
    }

    /**
     * A PROFILED RUN'S STEPS, recorded by every computer into the run's profile ({@link Analyzer#PROFILE}) under the
     * same probes, so a profile keeps a computer's plan (Marko, 2026-12-20): the stages ({@code apply/apply} each step's
     * apply, {@code apply/next} a monad's move to its next instruction), the flow ({@code flow/monads} each propagation,
     * {@code flow/c_sum} the coefficient magnitude it carried) and each instruction's flow, keyed by the resolved inst's
     * vid (its index in the code): {@code per_inst/<vid>/monad_in}, {@code c_in}, {@code monad_out}, {@code c_out} and
     * {@code time}. Held as paths so a step builds none.
     */
    fURI APPLY_APPLY_PROBE = f(APPLY).extend(APPLY);
    fURI APPLY_NEXT_PROBE = f(APPLY).extend(NEXT);
    fURI FLOW_MONADS_PROBE = f(FLOW).extend(MONADS);
    fURI FLOW_C_SUM_PROBE = f(FLOW).extend(C_SUM);
    fURI PER_INST_PROBE = f(PER_INST);

    /**
     * INSTANTIATE — apply this architecture to {@code code} and mint a computing instance. The returned computer is
     * dormant until {@code apply}/{@code applyAsync} (inherited from {@code mThread}) starts it.
     */
    Computer apply(Code code);

    /** Instantiate using the process compiler's execution plan. */
    default Computer apply(final Code code, final ComputerPlan plan) {
        return this.apply(code);
    }

    /**
     * @return the computers this architecture has minted — its index, a Rec field keyed by each computer's number
     * ({@code ~::proc/comp/<n>}).
     */
    Rec computers();

    /**
     * REAP every computer this architecture indexes — the dual of {@link #apply(Code)}, the same structure as
     * {@code index}/{@code drop}.
     */
    void close();

    /**
     * @return the tracer ({@code tracer::T}) — the rec entry, which CARRIES THE STATE ({@code ~::proc/tracer/stack}),
     * as the compiler's typer carries its check points
     */
    default Tracer tracer() {
        return this.at(TRACER).orThrow("processor has no tracer: %s", this);
    }

    // ======================== runtime (computeArgs + apply) ========================

    /** Observe local instruction applications only for the dynamic extent of a test case. */
    interface Observation {
        void applying(Obj lhs, Inst inst);

        void value(Obj value);
    }

    class Helper {
        private static final ScopedValue<Observation> OBSERVATION = ScopedValue.newInstance();

        /**
         * How many more objs can this firing consume before its lhs may halt? A finite domain alone pages
         * repeatedly. Only a contract declaring {@link Law#once} can close its input after the first page.
         * A null result leaves the lhs open. Zero ends demand for this input, subject to upstream effects.
         */
        public static cInt remainingLHS(final Inst inst, final cInt gathered) {
            if (null == gathered.max()) return null;
            final Long bound = inst.dom().c().max();
            // A literal take(0) keeps its gather domain. A domain of {0} would make it an initial.
            final Long limit = null == bound ? Obj.ObjType.takeLimit(inst) : bound;
            return null == limit || !Law.Helper.firesOnce(inst) ? null : cInt.of(Math.max(0L, limit - gathered.max()));
        }

        /**
         * A forward window inherits demand from its right. A skip adds its offset to positive demand,
         * a take caps it, and a range does both. Zero needs no input, even after a large skip.
         * Signed bounds, other bodies and repeated instructions end the run of forward windows.
         */
        public static cInt remainingLHS(final Code code, final Inst inst, final cInt gathered) {
            if (null == gathered.max()) return null;
            if (!forwardWindow(inst)) return remainingLHS(inst, gathered);
            final List<Inst> steps = code.jvm();
            int start = 0;
            while (start < steps.size() && steps.get(start) != inst
                    && (null == inst.vid() || !inst.vid().equals(steps.get(start).vid()))) start++;
            if (start == steps.size()) return remainingLHS(inst, gathered);
            int end = start + 1;
            while (end < steps.size() && forwardWindow(steps.get(end))) end++;
            Long demand = null;
            for (int i = end - 1; i >= start; i--) {
                final Inst step = steps.get(i);
                final boolean range = RANGE_INST_TID.equals(step.tid().basePath());
                if (range || TAKE_INST_TID.equals(step.tid().basePath())) {
                    final long limit = step.arg(range ? 1 : 0).intValue();
                    demand = null == demand ? limit : Math.min(limit, demand);
                }
                if (null != demand && 0 == demand) return cInt.ZERO();
                if (null != demand && (range || SKIP_INST_TID.equals(step.tid().basePath()))) {
                    final long offset = step.arg(0).intValue();
                    demand = offset > Long.MAX_VALUE - demand ? null : Long.valueOf(offset + demand);
                }
            }
            return null == demand ? null : cInt.of(Math.max(0L, demand - gathered.max()));
        }

        private static boolean forwardWindow(final Inst step) {
            if (!step.hasf() || !step.tid().s().isOne() || !step.tid().p().isOne()) return false;
            final fURI op = step.tid().basePath();
            // An exact page needs its whole domain. A repeating page starts the window anew each time.
            final cInt domain = step.dom().c();
            if (null == domain.min() || domain.min() != 0L) return false;
            if (null != domain.max() && !TAKE_INST_TID.equals(op)) return false;
            final boolean range = RANGE_INST_TID.equals(op) && step.f().func() == Obj.ObjType.RANGE;
            if (!range && !(SKIP_INST_TID.equals(op) && step.f().func() == Obj.ObjType.SKIP)
                    && !(TAKE_INST_TID.equals(op) && step.f().func() == Obj.ObjType.TAKE && Law.Helper.firesOnce(step))) return false;
            final int arity = range ? 2 : 1;
            if (!step.args().isLst() || step.args().count() != arity) return false;
            for (int i = 0; i < arity; i++) {
                final Obj arg = step.arg(i);
                if (!arg.isInt() || arg.isType() || !arg.c().isOne() || arg.intValue() < 0) return false;
            }
            return null == domain.max() || domain.max().equals(step.arg(0).intValue());
        }

        /**
         * Whether the gathered lhs satisfies a single firing. Reaching the same bound on a repeating
         * page starts another page. A computer may close a satisfied input immediately, but must still
         * run any upstream effects and leave other consumers of the input alone.
         */
        public static boolean haltLHS(final Inst inst, final Obj lhs) {
            final cInt remaining = remainingLHS(inst, lhs.c());
            return null != remaining && remaining.isZero();
        }

        public static Obj observe(final Observation observation, final Supplier<Obj> run) {
            return ScopedValue.where(OBSERVATION, observation).call(run::get);
        }

        // ======================== a profiled step (the probes above, into a non-null profile) ========================

        /**
         * the coefficient magnitude of an obj — its exact multiplicity when it has one, else 1 (the bulk it carries as a
         * single monad)
         */
        private static long coeffMagnitude(final Obj obj) {
            final cInt c = obj.c();
            return null != c.min() && c.min().equals(c.max()) ? c.min() : 1L;
        }

        /** one more propagation, carrying {@code obj}'s coefficient magnitude */
        public static void countPropagation(final Analyzer profile, final Obj obj) {
            profile.incr(FLOW_MONADS_PROBE, 1L);
            profile.incr(FLOW_C_SUM_PROBE, coeffMagnitude(obj));
        }

        /** a step's apply, {@code nanos} long: the stage, and the instruction's time when it has a vid */
        public static void timeApply(final Analyzer profile, final Inst inst, final long nanos) {
            profile.record(APPLY_APPLY_PROBE, nanos);
            if (null != inst.vid())
                profile.record(PER_INST_PROBE.extend(inst.vid().extend(TIME)), nanos);
        }

        /** {@code obj} leaving {@code inst}: its out-flow when it has a vid */
        public static void flowOut(final Analyzer profile, final Inst inst, final Obj obj) {
            if (null == inst.vid()) return;
            profile.incr(PER_INST_PROBE.extend(inst.vid().extend(MONAD_OUT)), 1L);
            profile.incr(PER_INST_PROBE.extend(inst.vid().extend(C_OUT)), coeffMagnitude(obj));
        }

        /** {@code obj} entering {@code inst}: its in-flow when it has a vid */
        public static void flowIn(final Analyzer profile, final Inst inst, final Obj obj) {
            if (null == inst.vid()) return;
            profile.incr(PER_INST_PROBE.extend(inst.vid().extend(MONAD_IN)), 1L);
            profile.incr(PER_INST_PROBE.extend(inst.vid().extend(C_IN)), coeffMagnitude(obj));
        }

        private record PreparedArgument(Call call, ComputerPlan plan) {
            Obj apply(final Obj lhs) {
                if (this.call instanceof Inst inst) return inst.apply(lhs);
                final Code code = this.call.asCode();
                // The swarm resolves deferred steps again and numbers them from the start of its code.
                if (this.plan == ComputerPlan.SWARM)
                    return Machine.current().processor().apply(Code.wrapStart(lhs, code), this.plan).apply(noobj());
                return this.plan == ComputerPlan.RAW ? RawComputer.apply(code, lhs) : SingleComputer.apply(code, lhs);
            }
        }

        /** A read can resolve with the range of its current binding (SpecificitySelector). */
        private record PreparedBody(Function<Obj, Obj> program, Map<fURI, fURI> reads) {
            boolean acceptsBindings() {
                return this.reads.entrySet().stream().allMatch(entry -> {
                    final Obj bound = Memory.argStack().binding(entry.getKey());
                    return usesGlobalDispatch(bound) && bound.tid().equals(entry.getValue());
                });
            }
        }

        private record ArgumentKey(Call call, fURI input, long isaVersion, long typeGeneration) { }

        private static final class PreparedArguments {
            private final Selector selector;
            private final Binder binder;
            private final Rewriter rewriter;
            private final Typer typer;
            private final boolean codeResolve;
            private final Map<ArgumentKey, Optional<PreparedArgument>> calls = new HashMap<>();
            private final Map<ArgumentKey, Optional<PreparedBody>> bodies = new HashMap<>();
            private final Map<ArgumentKey, Optional<Inst>> selections = new HashMap<>();
            private final Set<Inst> selectsPerInput = Collections.newSetFromMap(new IdentityHashMap<>());

            private PreparedArguments(final Selector selector, final Binder binder, final Rewriter rewriter,
                    final Typer typer, final boolean codeResolve) {
                this.selector = selector;
                this.binder = binder;
                this.rewriter = rewriter;
                this.typer = typer;
                this.codeResolve = codeResolve;
            }
        }

        private static final ScopedValue<Map<Machine, PreparedArguments>> PREPARED_ARGUMENTS = ScopedValue.newInstance();

        private static PreparedArguments preparedArguments(final Machine machine) {
            final ProcessCompiler compiler = machine.compiler().process();
            final Resolver resolver = compiler.resolver();
            final Selector selector = resolver.selector();
            final Binder binder = resolver.binder();
            final Rewriter rewriter = compiler.rewriter();
            final Typer typer = compiler.typer();
            final boolean codeResolve = Typer.Helper.codeResolve();
            final var machines = PREPARED_ARGUMENTS.get();
            PreparedArguments prepared = machines.get(machine);
            if (null == prepared || prepared.selector != selector || prepared.binder != binder
                    || prepared.rewriter != rewriter || prepared.typer != typer || prepared.codeResolve != codeResolve) {
                prepared = new PreparedArguments(selector, binder, rewriter, typer, codeResolve);
                machines.put(machine, prepared);
            }
            return prepared;
        }

        /** Share prepared arguments among the inputs of one evaluation. */
        public static Obj withPreparedArguments(final Supplier<Obj> run) {
            return PREPARED_ARGUMENTS.isBound() ? run.get() : ScopedValue.where(PREPARED_ARGUMENTS, new IdentityHashMap<>()).call(run::get);
        }

        private Helper() {
            // do nothing
        }

        /**
         * computeArgs — compute the inst's arguments against the runtime lhs. Blocking insts
         * return their args raw (thunks applied lazily by the inst's function), a keyed call's KEYS
         * too: a partition gathers its whole lhs and applies each key to each member itself, so a key
         * applied here, to the gathered lhs, was no member's key (mod(2) on {1,2,3,4}). Every other
         * arg is applied to the lhs.
         */
        public static Inst applyArgs(final Obj lhs, final Inst inst) {
            final boolean blocking = inst.isBlocking();
            // A BARE TYPE IN A SIGNATURE WRITTEN IN MTRON IS A CONTRACT (Marko, 2026-12-03): applied to an lhs it does not
            // hold, it is a type error, where ?T filters to nothing (Inst.Helper.contract fills an empty slot with it)
            final boolean contract = inst.hasf() && !inst.f().isLambda();
            // AN ALIGNED CONTRACT'S OPERANDS ARE TAKEN INTO THE LHS'S TYPE AS THEY ARE BOUND (Law.align, Marko,
            // 2026-12-31), so its body computes on them as they come
            final Inst.Alignment alignment = blocking || !inst.hasf() ? null : inst.f().alignment();
            final Poly<?, ?> args = inst.args();
            final Poly<?, ?> computedArgs;
            if (args.isLst()) {
                final List<Obj> supplied = args.lstValue();
                final boolean plain = args.getClass() == MLst.class && LST_TID.equals(args.tid()) && !args.hasVID();
                if (plain && supplied.isEmpty()) return inst;
                if (plain && supplied.size() == 1) {
                    final Obj arg = FutureObj.resolveFuture(supplied.getFirst());
                    final Obj computed = blocking ? arg : computeListArg(lhs, inst, arg, contract);
                    final Obj value = null == alignment || !alignment.aligns(0) ? computed : alignment.align(lhs, computed);
                    // an order relation of operands that never meet returns false
                    if (null == value) return inst.f(APART);
                    if (java.util.Objects.equals(supplied.getFirst(), value)) return inst;
                    computedArgs = lst(Collections.singletonList(value));
                } else {
                    final List<Obj> values = new ArrayList<>(supplied.size());
                    for (int i = 0; i < supplied.size(); i++) {
                        final Obj arg = FutureObj.resolveFuture(supplied.get(i));
                        final Obj computed = blocking ? arg : computeListArg(lhs, inst, arg, contract);
                        final Obj value = null == alignment || !alignment.aligns(i) ? computed : alignment.align(lhs, computed);
                        if (null == value) return inst.f(APART);
                        values.add(value);
                    }
                    if (plain && supplied.equals(values)) return inst;
                    computedArgs = lst(values);
                }
            } else {
                computedArgs = rec(args.recValue().entrySet()
                                .stream()
                                .map(kv -> {
                                    if (blocking)
                                        return rel(kv.getKey(), kv.getValue());
                                    final Obj value = applyArg(lhs, inst, kv.getValue());
                                    if (contract && kv.getValue().isType() && value.isNoObj() && !kv.getKey().c().isZeroable())
                                        throw MTronException.of("%s is not a %s (%s)", lhs, kv.getValue(), kv.getKey());
                                    return rel(kv.getKey().apply(lhs), value);
                                }));
            }
            if (args.equals(computedArgs)) return inst;
            // Keep the call's vid visible to its body. Binding arguments is local to this invocation.
            final Inst bound = inst.clone().asInst();
            bound.self(Triplet.with(computedArgs, inst.f(), inst.seed()), inst.tid(), inst.vid());
            Obj.Helper.objTypeCheck(bound);
            return bound;
        }

        /**
         * THE RESULT OF AN ORDER RELATION WHOSE OPERANDS NEVER MEET ({@link Inst.Alignment.Apart#FALSE}): an hour is
         * neither more nor less than a meter.
         */
        private static final Inst.f APART = Inst.f.of((lhs, inst) -> bool(false));

        private static Obj computeListArg(final Obj lhs, final Inst inst, final Obj arg, final boolean contract) {
            final Obj r = Objs.trySingleton(applyArg(lhs, inst, arg));
            // an argument that computes to itself is itself: either answer below is this very obj,
            // and testing it against itself traversed every entry of a rec (a rewrite's rules, each pass)
            if (null == r || r == arg)
                return r;
            // Allow template expansion: if arg is Uri or Str with templates, always return expanded result
            final boolean isTemplateExpansion = (arg.isUri() && arg.asUri().hasTemplates()) ||
                    (arg.isStr() && arg.asStr().hasTemplates());
            // A TYPE THAT DOES NOT HOLD THE LHS IS THE ARGUMENT ITSELF: a type applied answers
            // nothing for a non-member (Type.apply), and nothing tests as a type that admits
            // zero, so many -> int{*}::T@many wrote nothing
            if (!arg.isObjCall() && !isTemplateExpansion &&
                    ((arg.isType() && r.isNoObj()) || !r.test(arg))) {
                if (contract && arg.isType() && !arg.c().isZeroable())
                    throw MTronException.of("%s is not a %s", lhs, arg);
                return arg;
            }
            return r;
        }

        /** A gather computes a closed argument once for the entire lhs. Templates still read their input. */
        private static Obj applyArg(final Obj lhs, final Inst inst, final Obj arg) {
            if (inst.isGather() && arg.isObjCall() && !arg.asCall().insts().isEmpty()) {
                if (Inst.Helper.isClosed(arg))
                    return arg.apply();
                final fURI op = arg.asCall().insts().getFirst().tid().basePath();
                if (!START_INST_TID.equals(op) && !MAP_INST_TID.equals(op) && !FROM_INST_TID.equals(op))
                    return arg.apply(lhs);
            }
            // A reference computes its assigned value on the address it writes.
            if (lhs.isUri() && arg.isCode() && REF_INST_TID.equals(inst.tid().basePath()))
                return applyBody(lhs, arg);
            if (PREPARED_ARGUMENTS.isBound() && null == Analyzer.PROFILE.get() && arg.isCode() && lhs.c().isOne()) {
                final Code code = arg.asCode();
                final boolean list = LST_TID.equals(lhs.tid());
                final boolean knownInput = list || INT_TID.equals(lhs.tid()) || STR_TID.equals(lhs.tid())
                        || BOOL_TID.equals(lhs.tid()) || REAL_TID.equals(lhs.tid());
                if (knownInput && code.c().isOne() && code.codeValue().size() > 1
                        && code.tid().qMap().keySet().stream().allMatch(key -> DOM.equals(key) || RNG.equals(key))) {
                    final Machine machine = Machine.current();
                    final var arguments = preparedArguments(machine).calls;
                    final var key = new ArgumentKey(code, lhs.tid(), AbstractInstSet.isaVersion(), machine.memory().typeGraph().generation());
                    Optional<PreparedArgument> prepared = arguments.get(key);
                    if (null == prepared) {
                        arguments.put(key, Optional.empty());
                        prepared = prepareArgument(machine, code, lhs);
                        arguments.put(key, prepared);
                    }
                    if (prepared.isPresent()) return prepared.get().apply(lhs);
                }
            }
            return arg.apply(lhs);
        }

        /** Run an open instruction body with this invocation's argument frames still in scope. */
        private static Obj applyBody(final Obj lhs, final Obj body) {
            if (!body.isCode() || !PREPARED_ARGUMENTS.isBound() || null != Analyzer.PROFILE.get()
                    || !usesGlobalDispatch(lhs) || Report.current() != Report.NoopReport.INSTANCE)
                return body.apply(lhs);
            final Code code = body.asCode();
            if (code.insts().size() < 2 || !code.c().isOne() || code.tid().hasNonDomRngQ())
                return body.apply(lhs);
            final Machine machine = Machine.current();
            final var compiler = machine.compiler().process();
            if (machine.memory().getClass() != BasicMemory.class || compiler.getClass() != BasicProcessCompiler.class || compiler.parser().getClass() != mtronParser.class
                    || compiler.resolver().getClass() != ScoringResolver.class || machine.processor().getClass() != BasicSwarmProcessor.class)
                return body.apply(lhs);
            final PreparedArguments preparedArguments = preparedArguments(machine);
            if (preparedArguments.codeResolve || preparedArguments.selector.getClass() != SpecificitySelector.class
                    || preparedArguments.binder.getClass() != GenericBinder.class || preparedArguments.rewriter.getClass() != FixPointRewriter.class
                    || preparedArguments.typer.getClass() != BasicTyper.class)
                return body.apply(lhs);
            final var bodies = preparedArguments.bodies;
            final ArgumentKey key = new ArgumentKey(code, lhs.tid(), AbstractInstSet.isaVersion(), machine.memory().typeGraph().generation());
            Optional<PreparedBody> prepared = bodies.get(key);
            if (null == prepared) {
                bodies.put(key, Optional.empty());
                prepared = prepareBody(compiler, code, lhs);
                bodies.put(key, prepared);
            }
            return prepared.isPresent() && prepared.get().acceptsBindings() ? prepared.get().program().apply(lhs) : body.apply(lhs);
        }

        private static Optional<PreparedBody> prepareBody(final ProcessCompiler compiler, final Code code, final Obj lhs) {
            final Map<fURI, Obj> reads = new HashMap<>();
            if (!code.insts().stream().allMatch(step -> bodyStep(step, reads)) || !usesBodyRewrites(compiler)) return Optional.empty();
            // Resolve local reads against the same bindings whose types guard reuse. A concurrent root
            // write during rewriting must not pair the new plan with the previous binding's type.
            final Map<fURI, fURI> types = new HashMap<>();
            final Code typed;
            if (reads.isEmpty()) {
                typed = compiler.prepareArgument(code, lhs);
            } else {
                final Map<Obj, Obj> frame = mutableMap();
                reads.forEach((name, bound) -> {
                    types.put(name, bound.tid());
                    frame.put(uri(name), bound);
                });
                final var stack = Memory.argStack();
                stack.push(rec(frame));
                try {
                    typed = compiler.prepareArgument(code, lhs);
                } finally {
                    stack.pop();
                }
            }
            if (typed.insts().isEmpty() || !Resolver.Helper.isNumbered(typed) || Code.Helper.computesPath(typed)
                    || typed.insts().stream().anyMatch(step -> step.isInitial() || step.isBatching() || step.tid().hasQ(MONAD_IN)
                    || step.tid().hasQ(MONAD_OUT))) return Optional.empty();
            // Ordinary body evaluation prepends start(lhs) at position zero. Keep its instruction
            // positions in diagnostics even though the prepared program receives lhs directly.
            final List<Inst> steps = typed.insts();
            final Code program = typed.jvm(IntStream.range(0, steps.size())
                    .mapToObj(i -> steps.get(i).clone().selfVID(f(i + 1)).asInst()).toList());
            final ComputerPlan plan = compiler.plan(program);
            if (plan == ComputerPlan.SWARM) {
                final Optional<Code> local = prepareLocalSteps(program, reads);
                if (local.isPresent())
                    return Optional.of(new PreparedBody(input -> RawComputer.applyLocal(local.get(), input), Map.copyOf(types)));
            }
            return Optional.of(new PreparedBody(new PreparedArgument(program, plan)::apply, Map.copyOf(types)));
        }

        /** A guarded local read supplies the receiver type of its successor. Each step runs on one input. */
        private static Optional<Code> prepareLocalSteps(final Code program, final Map<fURI, Obj> reads) {
            final List<Inst> steps = new ArrayList<>();
            Obj bound = null;
            for (final Inst written : program.insts()) {
                final fURI op = written.tid().basePath();
                Inst step = written;
                if (!step.hasf()) {
                    if (null == bound || !step.args().isLst() || !step.args().lstValue().stream().allMatch(Helper::plainLiteral)
                            || !selectsByTypeId(step, bound.type().baseTypeID())) return Optional.empty();
                    step = step.resolve(bound.type()).clone().selfVID(written.vid()).asInst();
                }
                if (!step.hasf() || !step.f().isLambda() || step.isBatching() || step.isInitial() || step.isBranching()
                        || step.isJoining() || step.isCatch() || Inst.Form.isMonadInspecting(step)
                        || !step.tid().s().isOne() || !step.tid().p().isOne()
                        || !(step.dom().c().isOne() || step.dom().c().isMaybe())) return Optional.empty();
                // Only the prepared body's local operations may use their per-input implementation for a broad range.
                if (!localOperation(op)) return Optional.empty();
                steps.add(step);
                bound = op.equals(FROM_INST_TID) && step.arg(0).isUri() ? reads.get(step.arg(0).uriValue()) : null;
            }
            return Optional.of(program.jvm(steps));
        }

        // The database pushdowns require a database traversal. A bodyStep's reads and writes name only local bindings.
        private static final Set<Class<?>> BODY_REWRITE_PROVIDERS = Set.of(
                mInstSet.class, machInstSet.class, tbleInstSet.class, grphInstSet.class, dcmntInstSet.class,
                webInstSet.class, jsonldInstSet.class);

        /** An installed rewrite may match start(value) or inspect the current bindings on every compilation. */
        private static boolean usesBodyRewrites(final ProcessCompiler compiler) {
            final Set<Inst> declared = Collections.newSetFromMap(new IdentityHashMap<>());
            for (final InstSet member : Machine.current().instset().members()) {
                if (BODY_REWRITE_PROVIDERS.contains(member.getClass())) {
                    final Obj rules = member.jvm().get(uri(REWRITE));
                    if (null != rules && rules.isLst())
                        rules.lstValue().forEach(rule -> declared.add(rule.asInst()));
                }
            }
            return declared.containsAll(compiler.rewriter().rewrites());
        }

        /** A linear body over scalar values and relative names. Reads and writes execute on each invocation. */
        private static boolean bodyStep(final Inst step, final Map<fURI, Obj> reads) {
            final fURI op = step.tid().basePath();
            if (!step.tid().s().isOne() || !step.tid().p().isOne() || !step.args().isLst()
                    || step.tid().qMap().keySet().stream().anyMatch(key -> !ARGS.equals(key))
                    || !localOperation(op))
                return false;
            // Binding a declaration can execute a missing argument's default against the current frame.
            if (Machine.read(op).stream().filter(Obj::isObjInst).map(Obj::asInst)
                    .anyMatch(candidate -> hasComputedDefault(candidate.args(), step.args().count()))) return false;
            if (op.equals(FROM_INST_TID) || op.equals(TO_INST_TID)) {
                if (step.args().count() != 1 || !step.arg(0).isUri() || !bodyArgument(step.arg(0), reads)) return false;
                if (op.equals(FROM_INST_TID)) {
                    final fURI address = step.arg(0).uriValue();
                    final Obj bound = Memory.argStack().binding(address);
                    if (!usesGlobalDispatch(bound)) return false;
                    reads.put(address, bound);
                }
                return true;
            }
            return step.args().lstValue().stream().allMatch(arg -> bodyArgument(arg, reads));
        }

        private static boolean localOperation(final fURI op) {
            return op.equals(FROM_INST_TID) || op.equals(TO_INST_TID) || op.equals(REF_INST_TID) || op.equals(MAP_INST_TID)
                    || op.equals(PLUS_INST_TID) || op.equals(MINUS_INST_TID) || op.equals(MULT_INST_TID);
        }

        private static boolean hasComputedDefault(final Poly<?, ?> declaration, final long supplied) {
            if (declaration.isRec()) return declaration.recValue().values().stream().anyMatch(Obj::isObjCall);
            return declaration.lstValue().stream().skip(supplied).anyMatch(Obj::isObjCall);
        }

        private static boolean bodyArgument(final Obj arg, final Map<fURI, Obj> reads) {
            if (arg.isObjCall())
                return (!arg.isCode() || arg.c().isOne() && !arg.tid().hasNonDomRngQ())
                        && arg.asCall().insts().stream().allMatch(step -> bodyStep(step, reads));
            if (!arg.isUri()) return plainLiteral(arg);
            final fURI address = arg.uriValue();
            return !arg.hasVID() && address.isLocal() && address.isRelative() && address.segmentLength() == 1
                    && !address.hasPattern() && !address.hasTemplates() && !address.hasDotSegments()
                    && address.toString().equals(address.name());
        }

        /** Apply an argument element against the instruction's lhs. */
        public static Obj applyArgumentElement(final Obj lhs, final Obj element) {
            if (!PREPARED_ARGUMENTS.isBound() || !element.isObjInst() || element.asInst().hasf()
                    || !element.tid().s().isOne() || !lhs.c().isOne() || !BASE_TYPES.contains(lhs.tid()))
                return element.apply(lhs);

            final Inst call = element.asInst();
            final boolean list = LST_TID.equals(lhs.tid());
            if (list) {
                // Plain scalar slots cannot supply their own instruction to the selector. Literal arguments do
                // not need lhs-dependent binding before the call runs.
                if (call.hasDom() || !lhs.lstValue().stream().allMatch(Obj::isMono) || !call.args().isLst()
                        || !call.args().lstValue().stream().allMatch(Helper::plainLiteral))
                    return call.apply(lhs);
            } else if (!call.args().isEmpty()
                    || !(lhs.isMono() || lhs.isRel() && lhs.asRel().firstDirect().isMono()
                            && lhs.asRel().secondDirect().isMono())) {
                return call.apply(lhs);
            }

            final Machine machine = Machine.current();
            final var arguments = preparedArguments(machine).calls;
            final var key = new ArgumentKey(call, lhs.tid(), AbstractInstSet.isaVersion(), machine.memory().typeGraph().generation());
            Optional<PreparedArgument> prepared = arguments.get(key);
            if (null == prepared) {
                arguments.put(key, Optional.empty());
                prepared = prepareArgumentElement(machine, lhs, call, list);
                arguments.put(key, prepared);
            }
            return prepared.isPresent() ? prepared.get().apply(lhs) : call.apply(lhs);
        }

        private static boolean plainLiteral(final Obj arg) {
            // An address can affect resolution through the object it currently reads.
            return arg.isMono() && BASE_TYPES.contains(arg.tid()) && !arg.hasVID() && !arg.isUri()
                    && !(arg.isStr() && arg.asStr().hasTemplates());
        }

        private static Optional<PreparedArgument> prepareArgumentElement(final Machine machine, final Obj lhs, final Inst call,
                final boolean list) {
            final var resolver = machine.compiler().process().resolver();
            if (Typer.Helper.codeResolve() || resolver.selector().getClass() != SpecificitySelector.class
                    || resolver.binder().getClass() != GenericBinder.class)
                return Optional.empty();
            // This cache is for nominal dispatch on a unit value. A refinement, a structural
            // domain, or a call supplied by an input object still selects against the value. Only the candidates a
            // value of its base type can meet are asked (candidates)
            final List<Inst> family = candidates(call.tid().basePath(), lhs.tid());
            if (family.isEmpty() || family.stream().anyMatch(candidate -> {
                final Type dom = candidate.dom();
                if ((!dom.isBaseType() && !(list && dom.isGeneric())) || dom.isRootType()
                        || dom.hasPredicate() || dom.hasConstructor() || dom.typeId().hasPoly())
                    return true;
                return list && (!candidate.args().isLst() || candidate.args().count() != call.args().count()
                        || candidate.args().lstValue().stream().anyMatch(arg -> !arg.isType()
                                || arg.asType().hasPredicate() || arg.asType().hasConstructor()));
            })) return Optional.empty();
            final Inst resolved = Selector.Helper.resolve(lhs, call);
            return resolved.hasf() ? Optional.of(new PreparedArgument(resolved, ComputerPlan.SINGLE)) : Optional.empty();
        }

        private static Optional<PreparedArgument> prepareArgument(final Machine machine, final Code code, final Obj input) {
            final var compiler = machine.compiler().process();
            final Code typed = compiler.prepareArgument(code, input);
            final ComputerPlan plan = compiler.plan(typed);
            return plan == ComputerPlan.SWARM || typed.codeValue().getFirst().isInitial()
                    ? Optional.empty() : Optional.of(new PreparedArgument(typed, plan));
        }

        /**
         * The machine's single entry for applying one step against a runtime lhs: let the {@link Selector} say which
         * instruction the call refers to ({@link Selector.Helper#resolve}) and run it (guards, computeArgs,
         * f().apply, checks, coefficient). A spanned instruction never arrives here whole: {@link Inst#apply} traversals
         * its runs ({@link Inst.Helper#runs}), and each step of them is received here.
         */
        public static Obj apply(final Obj lhs, final Inst inst) {
            // A ZERO POINT ANNIHILATES (0a = 0, Marko 2026-11-10): the inst's output, times zero, is nothing for any
            // lhs, so the inst is neither resolved nor run
            if (inst.isNoObj())
                return noobj();
            // A ONE-MEMBER STREAM IS ITS MEMBER. `objs()` collapses a single element everywhere else, but a BARRIER
            // (a reducer/gather) accumulates its input into a stream, so a single upstream value arrives wrapped in a
            // one-member objs. Unwrap it, so the call is resolved against the value the reducer gathered rather than
            // against the wrapper. One copy is read as a member holds it: an arrow's point (Marko, 2026-12-09), as the
            // count of a wrapped converse arrow is -1, span times point
            final Obj subject = lhs.isObjs() && 1L == lhs.objsValue().spliterator().getExactSizeIfKnown()
                    && Obj.Helper.copies(lhs.objsValue().iterator().next()).isOne()
                    ? lhs.objsValue().iterator().next()
                    : lhs;
            return invoke(subject, select(subject, inst), inst);
        }

        /**
         * The instruction a call refers to on {@code lhs} ({@link Selector.Helper#resolve}). A call the compiler left
         * unresolved selects again for every input. Within one evaluation, an input of a type already seen reuses that
         * selection when its type id alone decides it: the receiver cannot supply its own instruction and every
         * candidate is told apart by type id.
         */
        private static Inst select(final Obj lhs, final Inst inst) {
            if (inst.hasf() || !PREPARED_ARGUMENTS.isBound() || !usesGlobalDispatch(lhs))
                return Selector.Helper.resolve(lhs, inst);
            final Machine machine = Machine.current();
            final PreparedArguments known = PREPARED_ARGUMENTS.get().get(machine);
            if (null != known && known.selectsPerInput.contains(inst))
                return Selector.Helper.resolve(lhs, inst);
            final PreparedArguments prepared = preparedArguments(machine);
            final var key = new ArgumentKey(inst, lhs.tid(), AbstractInstSet.isaVersion(), machine.memory().typeGraph().generation());
            final Optional<Inst> reused = prepared.selections.get(key);
            if (null != reused) return reused.isPresent() ? reused.get() : Selector.Helper.resolve(lhs, inst);
            prepared.selections.put(key, Optional.empty());
            final Inst selected = Selector.Helper.resolve(lhs, inst);
            if (prepared.selector.getClass() != SpecificitySelector.class || prepared.binder.getClass() != GenericBinder.class
                    || !selectsByTypeId(inst, lhs.tid()))
                prepared.selectsPerInput.add(inst);
            else if (selected.hasf())
                prepared.selections.put(key, Optional.of(selected));
            return selected;
        }

        /** A unit value of a base type that cannot supply its own instruction: a mono, or a rel of two monos. */
        private static boolean usesGlobalDispatch(final Obj lhs) {
            return lhs.c().isOne() && BASE_TYPES.contains(lhs.tid()) && (lhs.isMono() || lhs.isRel()
                    && lhs.asRel().firstDirect().isMono() && lhs.asRel().secondDirect().isMono());
        }

        /**
         * THE CANDIDATES A VALUE OF ONE BASE TYPE CAN MEET (2026-12-27): an operation's definitions but the refinements of
         * another base type, which never take such a value. Asked of every candidate, datetime's rshift, a refinement of
         * uri with a predicate, stopped a list's >>1 from reusing its selection. A base type's, a generic's and a
         * structural domain stay whatever their base, as do one over a sum or the root, where one of its terms may take
         * the value.
         */
        private static List<Inst> candidates(final fURI operation, final fURI base) {
            return Machine.read(operation).stream().filter(Obj::isObjInst).map(Obj::asInst).filter(candidate -> {
                final Type dom = candidate.dom();
                final fURI kind = dom.baseTypeID().polyLess().basePath();
                return dom.isBaseType() || dom.isGeneric() || dom.typeId().hasPoly()
                        || ALL.basePath().equals(kind) || kind.equals(base.polyLess().basePath());
            }).toList();
        }

        /**
         * Whether a call's selection depends on an input of {@code base} only through the input's type id: every
         * candidate such an input can meet ({@link #candidates}) has a base type or a generic domain, without a predicate,
         * constructor or structural id, and no candidate resolves a default argument against the input. A call argument
         * is resolved against the same input, so it meets the same test. Reads and writes also consult stored data or the
         * network when they bind.
         */
        private static boolean selectsByTypeId(final Inst call, final fURI base) {
            if (call.hasf()) return true;
            final fURI operation = call.tid().basePath();
            if (FROM_INST_TID.equals(operation) || AT_INST_TID.equals(operation)
                    || TO_INST_TID.equals(operation) || EVAL_INST_TID.equals(operation))
                return false;
            final List<Inst> family = candidates(operation, base);
            return !family.isEmpty() && family.stream().allMatch(candidate -> {
                final Type dom = candidate.dom();
                return (dom.isBaseType() || dom.isGeneric()) && !dom.hasPredicate() && !dom.hasConstructor()
                        && !dom.typeId().hasPoly()
                        && (!candidate.args().isLst() || candidate.args().lstValue().stream().noneMatch(Obj::isObjCall));
            }) && call.args().elements().filter(Obj::isObjInst).allMatch(arg -> selectsByTypeId(arg.asInst(), base));
        }

        /**
         * The processor's full per-instruction runtime: the resolved inst's noobj/domain guards,
         * domain check (coefficient compression), computeArgs, function application, range check,
         * fail propagation, and coefficient policy.
         */
        public static Obj invoke(final Obj lhs, Inst cinst, final Inst original) {
            final boolean isMonadicInst = original.tid().hasQ(MONAD_IN) || original.tid().hasQ(MONAD_OUT);
            if (cinst.isNoObj())
                return unresolved(lhs, original);
            if (lhs.isNoObj() && !cinst.dom().c().isZeroable())
                return noobj();
            Obj clhs = lhs;
            boolean modulateC = false;
            final boolean domCheck = Typer.Helper.instDom();
            if (domCheck && !isMonadicInst && !lhs.isFail() && !lhs.isCaughtFail()
                    && !Typer.Helper.domRngMatch(clhs, cinst.dom()) && clhs.unique()) {
                clhs = Obj.Helper.oneCopy(clhs);
                // bindQ is applied by the compiler (ScoringResolver.resolveInst); the resolved
                // inst already carries ?block, so no second bindQ is needed at apply time.
                cinst = Selector.Helper.resolve(clhs, original);
                modulateC = true;
                if (cinst.isNoObj())
                    return unresolved(lhs, original);
                if (!Typer.Helper.domRngMatch(clhs, cinst.dom()))
                    return transientFail(MTronException.of("lhs range does not match inst domain: %s => %s [%s]", clhs.rng(), cinst.dom(), cinst));
            } else if (!domCheck && !Obj.Helper.copies(clhs).isOne() && !isMonadicInst && !lhs.isFail() && !lhs.isCaughtFail()
                    && !Obj.Helper.copies(clhs).within(cinst.dom().c()) && cInt.ONE().within(cinst.dom().c()) && clhs.unique()) {
                // THE COUNT IS THE PROCESSOR'S, CHECK OR NO CHECK (Marko, 2026-11-13): the dom check decides whether a lhs
                // the dom does not take fails, never what an answer counts. With it off, a lhs of copies whose count the
                // dom does not take (a dom of one, never {0}) still runs as one copy and its count goes back on the
                // answer below, so an inst's body never sees a count it was not built for: >> answers the field as
                // stored, and {2}[name=>5]>>name was 5, where the check on makes it {2}5
                clhs = Obj.Helper.oneCopy(clhs);
                modulateC = true;
            }
            final cInt cc = cinst.c();
            final Obj rhs;
            if (modulateC && null != clhs.vid()) {
                final Obj receiver = clhs;
                final Inst resolved = cinst;
                // jvm() saves the result before invoke returns. Restore the same copies on both paths.
                rhs = ScopedValue.where(Obj.Helper.COUNTED_RECEIVER,
                                new Obj.Helper.CountedReceiver(receiver, value -> restoreCopies(lhs, value, cc)))
                        .call(() -> applyFunction(receiver, resolved, original, isMonadicInst));
            } else
                rhs = applyFunction(clhs, cinst, original, isMonadicInst);
            if (!modulateC && rhs instanceof LazyObjs && cc.isOne()) return rhs;
            if (!modulateC)
                return rhs.c(c -> c.mult(cc));
            return restoreCopies(lhs, rhs, cc);
        }

        private static Obj restoreCopies(final Obj lhs, final Obj rhs, final cInt cc) {
            // THE LHS'S MULTIPLICITY GOES BACK ON THE ANSWER AS THE LHS HELD IT (Marko, 2026-11-11: a value is
            // {point}value{span}, its span curled up). The lhs was compressed to one copy, so its point multiplies the
            // answer's, with the inst's, and a value's span multiplies the answer's span: {3}5{3}.plus(1) is {3}6{3}, as it
            // is with the typer's dom check off. c(lhs.c()) wrote span x point into the point alone, so it answered {9}6.
            // An answer that is no mono value (a stream, a poly, a fail) takes the whole count: a lst's span is its slots.
            // An arrow's copies are its point and its span its type's power, no layout (Marko, 2026-12-09), so a converse
            // neither negates the answer nor lays it
            final cInt span = lhs.isRel() ? cInt.ONE() : lhs.tid().s();
            return span.isOne() || !rhs.isMono()
                    ? rhs.c(c -> c.mult(Obj.Helper.copies(lhs)).mult(cc))
                    : rhs.tid(rhs.tid().s(rhs.tid().s().mult(span))).p(rhs.tid().p().mult(lhs.tid().p()).mult(cc));
        }

        /**
         * The answer to an inst that cannot be resolved against the lhs. The uncaught fails the lhs carries (the lhs
         * itself, or members of the stream a gather collected) pass it, as they pass an inst that resolves
         * ({@link #applyFunction}), coefficient included: "unable to locate inst-f fail::T" in their place would bury
         * the upstream cause. With none, the miss is the failure. A catch is never missed for a fail: its domain is any
         * obj, so it resolves against the fail and reaches {@link #applyFunction}.
         */
        private static Obj unresolved(final Obj lhs, final Inst original) {
            final List<Obj> failed = lhs.stream().filter(Obj::isUncaughtFail).toList();
            return failed.isEmpty() ?
                    transientFail(MTronException.of("unable to locate inst-f %s::T => %s", Obj.Helper.specificTypeId(lhs).name(), original)) :
                    objs(failed).c(c -> c.mult(original.c()));
        }

        /**
         * The first computed argument that is an uncaught fail, if any: positional args in order, then named values.
         */
        private static Optional<Obj> failedArg(final Poly<?, ?> args) {
            final Stream<Obj> values = args.isLst() ? args.lstValue().stream() : args.recValue().values().stream();
            return values.filter(Obj::isUncaughtFail).findFirst();
        }

        /**
         * Whether {@code inst} reads its uri argument: from, at and pure_from, the instructions a read's homogeneity
         * applies to ({@link #read}).
         */
        private static boolean isRead(final Inst inst) {
            final fURI base = inst.tid().basePath();
            return (FROM_INST_TID.equals(base) || AT_INST_TID.equals(base) || PURE_FROM_INST_TID.equals(base))
                    && 1 == inst.args().count()
                    && inst.arg(0).isUri();
        }

        /**
         * A READ IS HOMOGENEOUS IN ITS URI, as every instruction is in its lhs ({@link #invoke}): {@code *(c·u) = c·*u}.
         * The uri's copies, and each term's exact point, come off before the body runs and go back on what it answers,
         * whatever body is bound: the native one, a peer's ({@code Network.Helper.AtPeer}), a lane's. A sum none of
         * whose terms counts is read whole (one read, one request to a peer); a named read's traversals carry their arms'
         * points themselves ({@code Space.Helper.readPaths}); and nothing counted, a zero, reads nothing.
         */
        private static Obj read(final Obj lhs, final Inst inst) {
            final Obj arg = inst.arg(0);
            // copies count as a term's point does: exactly, and a ranged count ({?}) is read as written
            final cInt copies = Helper.counts(arg.c()) ? arg.c() : cInt.ONE();
            if (copies.isZero()) return noobj();
            final fURI uri = arg.uriValue();
            final List<fURI> terms = uri.hasBranches() ? uri.branches().toList() : List.of(uri);
            final boolean pointed = terms.stream().noneMatch(term -> null != term.firstTag())
                    && terms.stream().anyMatch(term -> Helper.counts(term.p()));
            if (copies.isOne() && !pointed) return inst.f().apply(lhs, inst);
            final Obj read = !pointed
                    ? inst.f().apply(lhs, inst.args(lst(arg.c(cInt.ONE()))))
                    : objs(terms.stream().flatMap(term -> !Helper.counts(term.p())
                    ? inst.f().apply(lhs, inst.args(lst(uri(term)))).stream()
                    : term.p().isZero()
                    ? Stream.<Obj>empty()
                    : Inst.Helper.pointed(inst.f().apply(lhs, inst.args(lst(uri(term.p(cInt.ONE()))))), term.p())
                    .stream()));
            return Inst.Helper.pointed(read, copies);
        }

        /**
         * Whether a point counts what its term reads ({@link #read}): an exact, stated count other than one. A ranged
         * point ({?}) is a quantifier, and its term is read as written.
         */
        public static boolean counts(final cInt point) {
            return !point.isOne() && point.isExact() && null != point.min() && !point.isVariable();
        }

        /**
         * The function application itself (ensure-f, applyArgs, f().apply, error funnel, range check, fail
         * propagation), which {@link #invoke(Obj, Inst, Inst)} hands off to once its guards have passed.
         * <p>
         * Private with a single caller, so it is a readability split rather than an override boundary — the old
         * name {@code invokeCore} suggested otherwise.
         */
        private static Obj applyFunction(final Obj clhs, Inst cinst, final Inst original, final boolean isMonadicInst) {
            Obj rhs;
            if (!clhs.isFail() || cinst.isCatch()) {
                try {
                    if (null == cinst.f()) {
                        if (cinst.tid().basePath().equals(AS_INST_TID)) {
                            cinst = cinst.f(Inst.f.of((x, y) -> x.tid(y.arg(0).vid())));
                        } else
                            throw MTronException.of("unable to determine inst function:" +
                                                            "\n\t%-10s  => %s   | [inst]" +
                                                            "\n\t%-10s  => %s   |  \\_dom" +
                                                            "\n\t%-10s %s=> %s   |  \\_args", clhs.toCleanString(), cinst, clhs.type(), cinst.dom(), clhs.type(), cinst.args().elements().allMatch(clhs::test) ? "=" : "X", cinst.args());
                    }
                    final Inst cin1 = cinst;
                    final Obj clhs1 = clhs;
                    // THE GATHER-ARGS RULE, STILL PARKED (Marko, 2026-12-01). It would compute a gather's arguments against
                    // one copy of a lone counted lhs. rel's bag sum needs none of it: a closed argument (*x) computes once
                    // without the lhs (applyArg), and one that reads the lhs reads the polynomial the lhs is, c·x, as a
                    // coefficient distributes across the monomials (Marko, 2026-12-18): {2}(a=>b).plus(conv()) is
                    // 2(a=>b) + 2(b=>a). Applied to every gather it read one copy for windows too: {3}5.take(count()) took 5
                    // final Obj argLhs = !clhs1.c().isOne() && cin1.isGather() ? clhs1.c(cInt.ONE()) : clhs1;
                    // the arguments read whole: a stream the processor asks a from() for is its own read's
                    // (Space.Helper.streamed), never its argument's
                    cinst = ExecutionStack.frame(ExecutionStack.ExState.resolve_inst_args, cin1.tid(), () -> Space.Helper.whole(() -> applyArgs(clhs1, cin1)));
                    // an argument that failed to compute fails the inst, as a failed lhs already does: bound into an
                    // argument, the fail would be read as a plain value (false, nothing) and vanish
                    if (!cinst.isCatch() && !cinst.isBlocking()) {
                        final Optional<Obj> failed = Helper.failedArg(cinst.args());
                        if (failed.isPresent())
                            return failed.get();
                    }
                    // A BODY WRITTEN IN MTRON READS ITS CALL THROUGH TWO FRAMES (Marko, 2026-12-03): the args as computed
                    // (a lst stays a lst, a keyed call a rec) and above them lhs and args, so *lhs is the lhs, *args the
                    // args frame, and *x falls through to it. A call that names every argument keys the args frame by those
                    // names (Marko, 2026-11-08): the body reads (plus(2)@a) as *a, as it reads (a=>plus(2)). A java body
                    // reads its args from the inst, so it pushes nothing
                    final Inst computed = cinst;
                    final boolean framed = !computed.f().isLambda();
                    if (framed) {
                        final List<fURI> names = Inst.Helper.slotNames(cin1.args());
                        final Poly<?, ?> args = null == names || names.size() != computed.args().count() ? computed.args() :
                                rec(IntStream.range(0, names.size()).mapToObj(i -> rel(uri(names.get(i)), computed.arg(i))));
                        Memory.argStack().pushCall(clhs, args);
                    }
                    try {
                        if (OBSERVATION.isBound()) OBSERVATION.get().applying(clhs, cinst);
                        final Inst cin2 = cinst;
                        final Obj clhs2 = clhs;
                        rhs = ExecutionStack.frame(ExecutionStack.ExState.apply_inst, cin2.tid(), () -> {
                            final Obj result;
                            if (Helper.isRead(cin2)) result = Helper.read(clhs2, cin2);
                            else if (framed && !clhs2.isFail()) result = Helper.applyBody(clhs2, cin2.getMtronFunctionObj());
                            else result = cin2.f().apply(clhs2, cin2);
                            return Objs.trySingleton(FutureObj.resolveFuture(result));
                        });
                        rhs = null == rhs ? noobj() : rhs;
                        if (OBSERVATION.isBound()) OBSERVATION.get().value(rhs);
                        if (rhs.isUncaughtFail())
                            return rhs;
                    } catch (final Exception e) {
                        // AN ARGUMENT MISMATCH IS THE CONTRACT'S TO CLAIM, AND THE BODY'S EXCEPTION IS ALWAYS KEPT. The
                        // computed args are held to the types the contract DECLARES (Inst.Helper.admitsArgs), never to
                        // the args as written, which a computed one (a block, a deref, a nested chain) never matches: a
                        // write refused inside ref read "args do not match inst args", and the refusal was dropped
                        if (!Inst.Helper.admitsArgs(cinst, cinst)) {
                            // the computed args against the declared types, drawn as a type mismatch is (Obj.as): what
                            // was given, X=>, what is declared, a rule, and the diff under it
                            final Lst declared = lst(cinst.tid().args().stream().map(type -> (Obj) T(type)).toList());
                            final String given = ObjmtronUISerializer.diagnostic().write(cinst.args());
                            final String wanted = ObjmtronUISerializer.diagnostic().write(declared);
                            // a diff that throws is drawn as failed, so the mismatch and the body's exception both survive
                            final String diff = Obj.Helper.diffText(() -> Poly.Helper.diffObjRecursion(computed.args(), declared));
                            final int width = Math.max(Math.max(CommonUtil.width(given), CommonUtil.width(wanted)), CommonUtil.width(diff));
                            throw MTronException.of(e, "args do not match %s's args\n%s\n%s\n%s\n%s\n%s",
                                                    cinst.tid().basePath().name(),
                                                    CommonUtil.indent("[" + given, 2),
                                                    CommonUtil.indent("X=>", 6),
                                                    CommonUtil.indent(wanted, 2),
                                                    CommonUtil.indent("─".repeat(width), 2),
                                                    CommonUtil.indent(diff + "]", 2));
                        }
                        throw MTronException.funnel(e, Inst.Helper.instContext(cinst));
                    } finally {
                        if (framed) {
                            Memory.argStack().popCall();
                        }
                    }
                } catch (final Exception e) {
                    rhs = transientFail(MTronException.of(e));
                }
                if (Typer.Helper.instRng() && !isMonadicInst && (!rhs.isType() || TYPE_TID.equals(cinst.rng().tid().basePath()))
                        && !rhs.isFail() && !clhs.isCaughtFail()
                        && !Typer.Helper.domRngMatch(rhs, cinst.rng())) {
                    final Fail child = Poly.Helper.failChild(rhs);
                    final String text = String.format("%s rhs does not match inst range: %s : %s", cinst.tid().name(), Poly.Helper.mismatchText(cinst.rng(), rhs), cinst);
                    rhs = null == child ? transientFail(MTronException.of(text)) : transientFail(MTronException.of(child.jvm(), text));
                }
            } else {
                rhs = clhs; // propagate fail through inst unless it's a catch inst
            }
            return rhs;
        }
    }
}
