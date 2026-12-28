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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.stream.Stream;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

/**
 * ONE OF THE THINGS A MACHINE IS MADE OF — memory, network, instset, compiler, processor (and the vocabulary a
 * component may add, such as a resolver) — and the two questions every component answers about itself: WHICH MACHINE
 * it belongs to, and WHICH VERSION of it the machine holds.
 * <p>
 * It is its own file because it is the shared root of the component family — {@code Memory}, {@code Network},
 * {@code InstSet}, {@code Compiler} and {@code Processor} all extend it, and {@link Component.Prefix} refines it with
 * the parental name traversal. Nested in {@link Machine} it made every one of them read {@code Component}.
 */
public interface Component extends Analyzer.Aggregator {

    /** The owning machine, or the zero machine until this component is installed. */
    Machine machine();

    /** Bind this component to its owning machine. */
    void machine(Machine machine);

    /**
     * THE COMPONENT'S VERSION (Marko, 2026-12-25: "when those change 'something big happened' that certain processes
     * may need to act on"): a number that moves whenever this component changes what it is to its machine (an
     * instruction declared, a space mounted, a stage written, a named peer joining) and never while it is only used. A
     * component that holds an enclosing machine's (a frame's instruction set over its parent's, a memory union, the
     * network's inherited prefix table) answers the larger of its own and the one it holds, so it moves with its
     * parent and never moves its parent. Each change takes the next number of one counter, kept only when it is larger
     * ({@link Helper#advance}), so a component's version only grows and the larger of two versions moves whenever either
     * does. A version is compared for EQUALITY, never for order: a
     * process that kept the version it read acts again when the number it reads is not the one it kept. A component
     * that never changes answers 0 forever.
     */
    long version();

    /**
     * SAY THAT SOMETHING BIG HAPPENED TO THIS COMPONENT, after the change is made: its version takes the next number
     * ({@link #version()}). The single bump, so a version never moves without a caller saying why.
     */
    void changed();

    /** Base for components that store their configuration in a rec. */
    abstract class Base extends MRec implements Component {
        private static final AtomicLongFieldUpdater<Base> VERSION_FIELD = AtomicLongFieldUpdater.newUpdater(Base.class, "version");
        private Machine machine;
        private volatile long version = 0L;

        protected Base(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
            super(jvm, tid, vid);
        }

        @Override
        public Machine machine() {
            return null == this.machine ? Machine.mach0() : this.machine;
        }

        @Override
        public void machine(final Machine machine) {
            this.machine = machine;
        }

        @Override
        public long version() {
            return this.version;
        }

        @Override
        public void changed() {
            Component.Helper.advance(this, VERSION_FIELD);
        }
    }

    /**
     * THE SHARED COMPONENT ALGORITHM: a component's configuration is a rec, so its own defaults merge
     * under whatever slots its caller supplies before it is installed.
     */
    final class Helper {

        /** the last version a component took: every component's, as every instruction set's changes are counted */
        private static final AtomicLong VERSION = new AtomicLong();

        private Helper() {
            // static only
        }

        /**
         * THE VERSION A COMPONENT THAT CHANGED TAKES: one more than any a component took before. Taken after the change
         * is made, so a version read covers every change that took a smaller one, on every component, and the larger
         * of two components' versions moves whenever either does ({@link Component#version()}).
         */
        public static long next() {
            return VERSION.incrementAndGet();
        }

        /**
         * A CHANGED COMPONENT'S VERSION ONLY GROWS (review, 2026-12-26): the next version goes into the component's
         * version field as the larger of it and what the field holds, in one step. Two changes racing on one component
         * each take a number, and the field ends on the larger whichever is stored last, so the largest of several
         * components' versions never returns to a value a process kept ({@link Component#version()}). The field stays a
         * long of the component's own, so a clone of the component holds its own version, not its original's.
         *
         * @return the version the field holds after the change
         */
        public static <C> long advance(final C component, final AtomicLongFieldUpdater<C> version) {
            return version.accumulateAndGet(component, next(), Math::max);
        }

        /**
         * Merge a component's supplied slots over its defaults before the component is installed.
         */
        public static Map<Obj, Obj> configured(final Map<Obj, Obj> defaults, final Map<Obj, Obj> overrides) {
            defaults.putAll(overrides);
            return defaults;
        }

        /**
         * Merge a component's supplied slots, written as a rec, over its defaults.
         */
        public static Map<Obj, Obj> configured(final Map<Obj, Obj> defaults, final Rec overrides) {
            return configured(defaults, overrides.jvm());
        }
    }

    /**
     * A COMPONENT THAT SPEAKS A NAMED VOCABULARY WITH PARENTAL SHADOWING — the algorithm behind peer names and ISA
     * scheme aliases. Resolution traversals the machine levels nearest first. A frame declares its own rows, inherits the
     * names it leaves open, and shadows the names it declares.
     * <p>
     * WHAT DIFFERS between components is only the SLOT a name occupies and therefore its value — a network name is an
     * authority ({@code //ginger} => a full origin), an ISA name a scheme alias ({@code math} => a vid) — never the
     * traversal. Implementing the four hooks inherits the view, and
     * {@code AbstractMetatronTest#testParentalChildPrefix(Component)} runs the contract against any
     * implementation: a new prefixed component joins by implementing this interface and adding one test line.
     */
    interface Prefix extends Component {

        /**
         * THIS LEVEL's own rows — storage, the thing registration rewrites.
         */
        Rec prefixes();

        /**
         * THE LEVEL ABOVE this one, same kind of component, or null at the top (where the traversal stops).
         */
        Prefix previousLevel();

        /**
         * The SAME KIND of component on another machine — how a tool (or the contract test) looks a level in or out.
         */
        Prefix on(Machine machine);

        /**
         * DECLARE a row HERE, under this component's own policy: the ISA refuses a same-level retarget (an import that
         * silently moved would re-mean every existing written form), while the network permits one (a denotation restated).
         * The policy is the component's; the act is the same.
         */
        Obj registerPrefix(fURI name, fURI value);

        /**
         * WITHDRAW a row HERE — the deletion side of {@link #registerPrefix(fURI, fURI)}.
         */
        Obj unregisterPrefix(fURI name);

        /**
         * RESOLVE a written form against this component's names — {@code //ginger/a} to the service's address,
         * {@code math:cos} to a vid — the nearest declaration winning, exactly as {@link #prefixes()} is traversed for a
         * lookup. A written form this component does not speak is answered unchanged (as its coefficient-one form), so a
         * caller may align unconditionally. This is the one call every hosted or aliased address is aligned through
         * ({@link Machine.Helper#align}), which is why the contract owns it rather than each level.
         */
        fURI alignPrefix(fURI id);

        /**
         * THE ALGORITHM — the parental traversal, one implementation for every prefixed component. Deliberately NOT on the
         * interface: a user declares, withdraws and lists; the traversal is a question ABOUT a component, not a capability
         * of it, so it lives here (the same reason every interface has its {@code X.Helper}).
         */
        final class Helper {

            private Helper() {
                // static only
            }

            /**
             * THE VIEW: every row this level SEES, the nearest declaration winning — the table an access point shows and a
             * reader enumerates, never the storage. A SNAPSHOT, not atomic across levels (registration is serialized
             * per level); a write of it back must drop the rows it merely inherits or it would copy them in.
             */
            public static Rec effectivePrefixes(final Prefix of) {
                final Map<Obj, Obj> merged = new LinkedHashMap<>();
                levels(of).forEach(rows -> rows.jvm().forEach(merged::putIfAbsent));
                return rec(merged);
            }

            /**
             * THE LOOKUP: the nearest declaration of {@code label}, else noobj. ALLOCATION-FREE, because every hosted
             * or aliased read and write is aligned through it.
             */
            public static Obj effectivePrefix(final Prefix of, final fURI label) {
                return levels(of)
                        .map(rows -> (Obj) rows.at(label))
                        .filter(Obj::isUri)
                        .findFirst()
                        .orElse(noobj());
            }

            /**
             * WHAT {@code label} MEANS <b>ABOVE THIS LEVEL</b> — the question a table WRITE asks ("is this row
             * redundant?") and a read never does.
             */
            public static Obj inheritedPrefix(final Prefix of, final fURI label) {
                final Prefix above = of.previousLevel();
                return null == above ? noobj() : effectivePrefix(above, label);
            }

            /**
             * THE ONE ACCESS POINT: a WRITTEN FORM to the ADDRESS it denotes. Two phases, one function:
             * <ol>
             *   <li>GLOBAL MAP — each prefixed component replaces the key at ITS slot with its effective table's
             *       value: the ISA owns the SCHEME ({@code math:cos}), the network owns the HOSTED AUTHORITY
             *       ({@code //ginger/a}). The slots are disjoint, so the order cannot matter and a second pass is
             *       the identity — which is what lets any boundary align defensively.</li>
             *   <li>COMPONENT-LOCAL PLACEMENT — the matched component settles what the mapped root leaves open
             *       (the ISA asks memory's redirects where a short name lives under its root; the network has
             *       none).</li>
             * </ol>
             * A relative name (no scheme and no host) is NOT this access point's: "in the machine" is memory's contract.
             */
            public static fURI align(final Machine machine, final fURI vid) {
                if (null == machine || null == vid || (!vid.hasScheme() && !vid.hasHost()))
                    return vid;
                fURI name = vid;
                // isPrefixed() IS the scheme slot's predicate: a scheme with NO host names a vocabulary (math:cos),
                // while a scheme WITH a host already names a transport (loop://self) and can never be a prefix.
                if (vid.isPrefixed()) {
                    final fURI aligned = machine.instset().alignPrefix(vid);
                    // alignPrefix answers the coefficient-one form for an UNPREFIXED written form too; the original must
                    // be kept then, so a caller's coefficient survives an alignment that had nothing to align
                    if (!aligned.equals(vid.one()))
                        name = aligned;
                }
                // ... AND THE AUTHORITY SLOT. Disjoint from the scheme slot (one needs a scheme and no host, the
                // other a host and no port), so the order above is unobservable and there is no precedence to get
                // wrong — which is what keeps this a canonicalization rather than a ladder.
                return name.hasHost() ? machine.network().alignPrefix(name) : name;
            }

            /**
             * THE REPLACEMENT — the table's value with the written form's TAIL and everything that qualifies it (poly,
             * coefficient, query) carried over. One rule for both slots: the network's tail is the path after the
             * authority, the ISA's the text after the scheme. A substitution that silently dropped the coefficient
             * or the query would make {@code //ginger/a{2}?depth=3} mean something else.
             *
             * @param value       the table's value (an origin for the network, a root path for the ISA)
             * @param writtenForm the address as written — the qualifiers come from here
             * @param remainder   the tail after the key, or empty/ null when the value already names the whole address
             */
            public static fURI substitute(final fURI value, final fURI writtenForm, final String remainder) {
                final fURI extended = null == remainder || remainder.isEmpty() ? value : value.extend(remainder);
                final fURI polyphonic = writtenForm.hasPoly() ? extended.poly(writtenForm.poly()) : extended;
                return polyphonic.p(writtenForm.p()).q(writtenForm.qMap());
            }

            /**
             * This level and every level above it, nearest first.
             */
            private static Stream<Rec> levels(final Prefix of) {
                return Stream.<Prefix>iterate(of, Prefix::previousLevel)
                        .takeWhile(Objects::nonNull)
                        .map(Prefix::prefixes);
            }
        }
    }
}
