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

package studio.phaseshift.metatron.isa.m.mach.type.processor;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import studio.phaseshift.metatron.isa.m.space.SpaceCache;

import java.util.function.Supplier;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.HALT;
import static studio.phaseshift.metatron.Tokens.PROC;
import static studio.phaseshift.metatron.Tokens.TRACER;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_MILLIS_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.millis;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Tracer — the processor's diagnostics, in the form of the compiler's {@code Typer} (Marko, 2026-11-10: "We should make
 * Tracer like Typer ... they should have similar forms"): stack traces, computational tracing (in development), and
 * the control of a processor's stack.
 * <p>
 * THE STATE IS THE TRACER'S REC ({@code ~::proc/tracer}), not a registry: a {@code stack} field holds one flag
 * per trace point ({@link #MTRON_STACK}, {@link #JAVA_STACK}), a {@code bool::T} each, and grouping them under
 * {@code stack} leaves the tracer free to acquire more features beside it.
 * <pre>
 * tracer::[stack=>[mtron_stack=>bool::T, java_stack=>bool::T]]
 * </pre>
 * {@link Helper} reads the current machine's tracer live, as {@code Typer.Helper} reads its typer.
 */
public interface Tracer extends Component {

    // ======================== the tracer's state ========================

    /**
     * the state field: one flag per trace point.
     */
    fURI STACK = f("stack");

    /**
     * render the mtron stack trace of an uncaught {@code fail::T}.
     */
    fURI MTRON_STACK = f("mtron_stack");

    /**
     * render the java stack trace of an uncaught {@code fail::T}.
     */
    fURI JAVA_STACK = f("java_stack");

    /**
     * every trace point, in the order the boot profile and the console present them.
     */
    List<fURI> STACKS = List.of(MTRON_STACK, JAVA_STACK);

    /**
     * the fail settings: {@code halt}, how many fails a run counts before the processor halts it.
     */
    fURI FAIL = f("fail");

    /**
     * the boot default: every trace point off.
     */
    static boolean defaultsOn(final fURI flag) {
        return false;
    }

    /**
     * the boot default as a rec — LAZY, as {@code Typer.defaults()} is: building the flags mints bools, whose
     * construction runs a type check.
     */
    static Rec defaults() {
        return Defaults.STACK;
    }

    final class Defaults {
        private static final Rec STACK = rec(
                uri(MTRON_STACK), BOOL_FALSE,
                uri(JAVA_STACK), BOOL_FALSE);

        private Defaults() {
        }
    }

    /**
     * this tracer's state — its {@code stack} rec, the boot defaults when it declares none.
     */
    default Rec stack() {
        final Obj stack = this.at(uri(STACK));
        return stack.isNoObj() ? rec() : stack.asRec();
    }

    /**
     * is a trace point on IN THIS TRACER? A point the state does not name falls back to the boot default.
     */
    default boolean traces(final fURI flag) {
        final Obj on = this.stack().atDirect(uri(flag));
        return on.isNoObj() ? defaultsOn(flag) : on.boolValue();
    }

    /**
     * turn a trace point on or off IN THIS TRACER — the state is the tracer's own rec, so a machine, a pushed frame,
     * or a test boot can each set its own.
     */
    default Tracer traces(final fURI flag, final boolean value) {
        this.at(uri(STACK.name() + "/" + flag.name()), bool(value), MUTABLE);
        return this;
    }

    /**
     * HOW LONG A FUTURE MAY BE WAITED ON: {@code tracer/timeout/future}, 5 s by default, EXCEPT INSIDE A TIMEOUT'S CODE,
     * where it is the time left before the timeout's deadline ({@link Helper#DEADLINE}, Marko 2026-12-11: "have the cut
     * pass its deadline down to transport"; 2026-12-19: timeout() is the one timeout), longer or shorter than the
     * setting. Every transport's wait reads this (a ws round trip, an mqtt reply, a future resolved as an argument, a
     * lane's merge), so a {@code timeout(code, time)} governs them all. The setting is read in the unit it names
     * ({@code second::120.0} is 120000), computed and never converted through the type: that needs /m/math's types
     * mounted, which a harvested peer lacks, and saved the clone over the setting, so a peer's {@code second::120.0}
     * became {@code millis::120.0} on its first read (Marko, 2026-12-19).
     */
    default int futureTimeoutMillis() {
        if (Helper.DEADLINE.isBound())
            return (int) Math.clamp(Helper.DEADLINE.get() - System.currentTimeMillis(), 1L, Integer.MAX_VALUE);
        return this.configuredFutureTimeoutMillis();
    }

    /** The machine setting, independent of the deadline of a particular request. */
    default int configuredFutureTimeoutMillis() {
        return (int) Math.clamp((long) millis(Machine.current().processor().at(f(TRACER).extend(Helper.TIMEOUT_FUTURE))
                .orElse(real(5000.0, MATH_MILLIS_TID, null))), 1L, Integer.MAX_VALUE);
    }

    default void futureTimeoutMillis(final int timeout) {
        Machine.current().processor().at(f(TRACER).extend(Helper.TIMEOUT_FUTURE), real(Integer.valueOf(timeout).doubleValue(), MATH_MILLIS_TID, null), MUTABLE);
    }


    final class Helper {

        private Helper() {
        }


        public static final fURI TIMEOUT_FUTURE = f("timeout/future");

        public static final fURI FAIL_HALT = FAIL.extend(HALT);

        private static final fURI TRACER_FAIL_HALT = f(TRACER).extend(FAIL_HALT);

        private static final long FAIL_HALT_DEFAULT = 10L;

        private static final fURI HALT_ADDRESS = f("~::proc/tracer/fail/halt");
        private static final ScopedValue<HaltLimit> LIMIT = ScopedValue.newInstance();

        private static final class HaltLimit {
            final Machine machine = Machine.current();
            volatile Long value;
            boolean loading;

            synchronized long load() {
                if (value != null) return value;
                if (loading) return liveFailHalt();
                loading = true;
                try {
                    final Obj halt = new SpaceCache(HALT_ADDRESS, true).read(HALT_ADDRESS);
                    value = halt.isNoObj() ? FAIL_HALT_DEFAULT : halt.intValue();
                    return value;
                } finally {
                    loading = false;
                }
            }
        }

        static Obj withFailHalt(final Supplier<Obj> run) {
            if (!Machine.loaded() || LIMIT.isBound() && LIMIT.get().machine == Machine.current()) return run.get();
            return ScopedValue.where(LIMIT, new HaltLimit()).call(run::get);
        }

        /** Sample the current machine's halt limit on first use in a computer run. */
        public static long failHalt() {
            final HaltLimit limit = LIMIT.isBound() ? LIMIT.get() : null;
            if (limit == null || limit.machine != Machine.current()) return liveFailHalt();
            final Long value = limit.value;
            return value == null ? limit.load() : value;
        }

        private static long liveFailHalt() {
            final Obj halt = Machine.loaded() && Machine.current().atDirect(uri(PROC)) instanceof Processor processor ?
                    processor.<Obj>at(TRACER_FAIL_HALT) : noobj();
            return halt.isNoObj() ? FAIL_HALT_DEFAULT : halt.intValue();
        }

        /**
         * THE DEADLINE OF THE TIMEOUT WHOSE CODE THIS IS, in epoch millis: bound by {@code timeout(code, time)} around its
         * code ({@code mathInstSet}), and by a lane whose code states a timeout around the lane's thread
         * ({@code BranchInst.run}), and carried into every thread the code starts ({@code ThreadExecutor}), so a lane of
         * a branch, a partition or a sum inside the timeout keeps it. A nested timeout binds the earlier of its own and
         * this one.
         */
        public static final ScopedValue<Long> DEADLINE = ScopedValue.newInstance();

        /**
         * the current machine's tracer state, read LIVE (a write replaces the node it writes). Before the boot has a
         * machine to ask there is none, and the boot default answers.
         */
        private static Obj stack() {
            if (!Machine.loaded())
                return noobj();
            final Machine machine = Machine.current();
            if (null == machine)
                return noobj();
            final Obj processor = machine.atDirect(uri(PROC));
            final Obj tracer = processor.isRec() ? processor.asRec().atDirect(uri(TRACER)) : noobj();
            return tracer.isRec() ? tracer.asRec().atDirect(uri(STACK)) : noobj();
        }

        /**
         * is a trace point on in the current machine's tracer?
         */
        public static boolean traces(final fURI flag) {
            final Obj stack = stack();
            final Obj on = stack.isRec() ? stack.asRec().atDirect(uri(flag)) : noobj();
            return on.isNoObj() ? defaultsOn(flag) : on.boolValue();
        }

        public static boolean mtronStack() {
            return traces(MTRON_STACK);
        }

        public static boolean javaStack() {
            return traces(JAVA_STACK);
        }

        /**
         * turn a trace point on or off in the current machine's tracer — the ordinary nested write, whose mtron
         * written form is {@code @~::proc/tracer/stack >>= [java_stack => true]}.
         */
        public static void set(final fURI flag, final boolean value) {
            if (!Machine.loaded() || null == Machine.current())
                return;
            final Obj processor = Machine.current().atDirect(uri(PROC));
            final Obj tracer = processor.isRec() ? processor.asRec().atDirect(uri(TRACER)) : noobj();
            if (tracer.isRec())
                tracer.asRec().at(uri(STACK.name() + "/" + flag.name()), bool(value), MUTABLE);
        }

        /**
         * flip a trace point in the current machine's tracer; answers its new state.
         */
        public static boolean toggle(final fURI flag) {
            final boolean on = !traces(flag);
            set(flag, on);
            return on;
        }

        /**
         * the trace points currently on, in declaration order.
         */
        public static Set<fURI> enabled() {
            final Set<fURI> enabled = new LinkedHashSet<>();
            STACKS.stream().filter(Helper::traces).forEach(enabled::add);
            return enabled;
        }

        /**
         * the trace point named {@code name}, when it is one — by its name or its short form ({@code java} for
         * {@code java_stack}), as the console writes it.
         */
        public static Optional<fURI> flag(final String name) {
            return STACKS.stream()
                    .filter(flag -> flag.name().equalsIgnoreCase(name) || flag.name().equalsIgnoreCase(name + "_stack"))
                    .findFirst();
        }
    }
}
