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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.concurrent.atomic.AtomicLongFieldUpdater;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEM_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.LISTENER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * ONE VERSION, EVERY COMPONENT (Marko, 2026-12-25: "We should simply add a method to Components interface.
 * Component.version() ... This way it trickles down to all components nicely and we have one instruction we write in
 * mtron to check component versioning."): every component of a machine answers {@link Component#version()}, read in
 * mtron as {@code *~::<component>.version()}. It moves when something big happens to the component and never while the
 * component is only used. A pushed machine's instruction set, memory and network names move with its parent's and never
 * move them; its compiler and its processor are its own from the push.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ComponentVersionTest extends AbstractMetatronTest {

    /** a program the compile cache keeps for its text: it reads nothing and holds only ints */
    private static final String KEPT = "1.plus(2).mult(3)";

    private static Component component(final Machine machine, final String component) {
        return switch (component) {
            case INSTSET -> machine.instset();
            case MEM -> machine.memory();
            case NET -> machine.network();
            case COMPILER -> machine.compiler();
            case PROC -> machine.processor();
            default -> throw MTronException.of("a machine has no component %s", component);
        };
    }

    /**
     * the instruction answers the version the component holds, every component of the machine
     */
    @ParameterizedTest
    @CsvSource(value = {"instset", "mem", "net", "compiler", "proc"}, delimiter = '%')
    void everyComponentAnswersItsVersion(final String component) {
        checkEquality(LOG, Machine.evaluate("*~::" + component + ".version()"),
                      jnt(component(Machine.current(), component).version()), true);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // an instruction set and a memory were written at boot
            "*~::instset.version().gt(0)    % true",
            "*~::mem.version().gt(0)        % true",
            // what is not a machine's component has no version
            "[a=>1].version()               % <ERROR>",
            "5.version()                    % <ERROR>"
    }, delimiter = '%')
    void aVersionIsAComponentsInt(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A COMPONENT MOVES WHEN SOMETHING BIG HAPPENS TO IT, AND WHAT A FRAME HOLDS OF ITS PARENT'S MOVES WITH IT. The
     * program runs in one of two frames pushed below the class's machine, the parent or the child below it, after the
     * setup runs there: a use moves nothing; a change moves the component where it is made; a change in the parent's
     * instruction set, memory or network names moves the child's, never the other way; a frame's compiler and processor
     * are its own.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // used, a component keeps its version
            "instset  % parent % none % 1.plus(2).mult(3)                                                  % false % false",
            "mem      % parent % none % *~::mem/space                                                      % false % false",
            "net      % parent % none % *~::net/prefix                                                     % false % false",
            "compiler % parent % none % 1.plus(2).mult(3)                                                  % false % false",
            // ... and a processor's computers and fails are what it ran, not what it is
            "proc     % parent % none % ~::proc/fail -> noobj                                              % false % false",
            // an instruction set's access point written
            "instset  % parent % none % *~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float) % true  % true",
            "instset  % child  % none % *~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float) % true  % false",
            // a name bound to a set already mounted: a compile aligns its written forms through it (Marko, 2026-12-26)
            "instset  % parent % none % import(/m, vprobem)                                                % true  % true",
            "instset  % child  % none % import(/m, vprobem)                                                % true  % false",
            // ... and the same name bound again to the set it names moves nothing
            "instset  % parent % import(/m, vprobem) % import(/m, vprobem)                                 % false % false",
            // a space mounted, and one unmounted
            "mem      % parent % none % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe               % true  % true",
            "mem      % child  % none % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe               % true  % false",
            "mem      % parent % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe % ~::mem/space/vprobe -> noobj % true  % true",
            "mem      % child  % memspace::[pattern=></vprobe/#>]@~::mem/space/vprobe % ~::mem/space/vprobe -> noobj % true  % false",
            // a declaration where a space holds it, and its withdrawal
            "mem      % parent % memspace::[pattern=></vprobe/#>,q=>[typeq::[=>]]]@~::mem/space/vprobe % /vprobe/a?typeq -> int::T % true  % true",
            "mem      % child  % memspace::[pattern=></vprobe/#>,q=>[typeq::[=>]]]@~::mem/space/vprobe % /vprobe/a?typeq -> int::T % true  % false",
            "mem      % parent % memspace::[pattern=></vprobe/#>,q=>[typeq::[=>]]]@~::mem/space/vprobe ; /vprobe/a?typeq -> int::T % /vprobe/a?typeq -> noobj % true % true",
            // a service named: a child inherits its parent's prefix table
            "net      % parent % none % ~::net/prefix -> [//vprobe => <loop://vprobe>]                     % true  % true",
            "net      % child  % none % ~::net/prefix -> [//vprobe => <loop://vprobe>]                     % true  % false",
            // a typer check written: the child's compiler is its own
            "compiler % parent % none % ~::compiler/process/typer/check/inst_dom -> true                   % false % true",
            "compiler % child  % none % ~::compiler/process/typer/check/inst_dom -> true                   % true  % false",
            // a tracer point written: the child's processor is its own
            "proc     % parent % none % @~::proc/tracer/stack >>= [java_stack => false]                    % false % true",
            "proc     % child  % none % @~::proc/tracer/stack >>= [java_stack => false]                    % true  % false"
    }, delimiter = '%')
    void aComponentMovesWhenItChanges(final String component, final String where, final String setup,
                                      final String program, final boolean child, final boolean parent) {
        final Machine root = Machine.current();
        final Machine above = root.push(f("~::versioned::"));
        final Machine below = above.push(f("~::frame::"));
        try {
            Machine.current("parent".equals(where) ? above : below);
            if (!"none".equals(setup)) Machine.evaluate(setup);
            final long aboveBefore = component(above, component).version();
            final long belowBefore = component(below, component).version();
            checkEquality(LOG, bool(false), bool(Machine.evaluate(program).isFail()), true);
            checkEquality(LOG, bool(child), bool(belowBefore != component(below, component).version()), true);
            checkEquality(LOG, bool(parent), bool(aboveBefore != component(above, component).version()), true);
        } finally {
            Machine.current(below);
            below.pop();
            Machine.current(above);
            above.pop();
            Machine.current(root);
        }
    }

    /**
     * A DECLARATION MOVES THE MEMORY THAT HOLDS ITS SPACE, wherever it is made: one made from a child for a space its
     * parent mounted moves the parent, and the child with it, and one for a space the child mounted moves the child alone
     */
    @Test
    void aDeclarationMovesTheMemoryThatHoldsItsSpace() {
        final Machine root = Machine.current();
        final Machine above = root.push(f("~::declared::"));
        final Machine below = above.push(f("~::frame::"));
        try {
            Machine.current(above);
            Machine.evaluate("memspace::[pattern=></vabove/#>,q=>[typeq::[=>]]]@~::mem/space/vabove");
            Machine.current(below);
            Machine.evaluate("memspace::[pattern=></vbelow/#>,q=>[typeq::[=>]]]@~::mem/space/vbelow");
            final long aboveBefore = above.memory().version();
            final long belowBefore = below.memory().version();
            Machine.evaluate("/vabove/a?typeq -> int::T");
            checkEquality(LOG, bool(true), bool(aboveBefore != above.memory().version()), true);
            checkEquality(LOG, bool(true), bool(belowBefore != below.memory().version()), true);
            final long aboveAfter = above.memory().version();
            final long belowAfter = below.memory().version();
            Machine.evaluate("/vbelow/a?typeq -> int::T");
            checkEquality(LOG, jnt(aboveAfter), jnt(above.memory().version()), true);
            checkEquality(LOG, bool(true), bool(belowAfter != below.memory().version()), true);
        } finally {
            Machine.current(below);
            below.pop();
            Machine.current(above);
            above.pop();
            Machine.current(root);
        }
    }

    /**
     * A SPACE CLOSED IS UNMOUNTED FROM THE MEMORY THAT HELD IT, WHICH MOVES
     */
    @Test
    void aSpaceClosedMovesItsMemory() {
        final Machine root = Machine.current();
        final Machine frame = root.push(f("~::closed::"));
        try {
            final memSpace space = memSpace.of(
                    new MRec(mutableMap(uri(PATTERN), uri(f("/vclose/#"))), MEM_SPACE_TID, f("~::mem/space/vclose")),
                    f("~::mem/space/vclose"));
            final long mounted = frame.memory().version();
            space.close();
            checkEquality(LOG, bool(true), bool(mounted != frame.memory().version()), true);
        } finally {
            Machine.current(frame);
            frame.pop();
            Machine.current(root);
        }
    }

    /**
     * THE NETWORK MOVES WITH ITS TOPOLOGY, NOT WITH EVERY CONNECTION (Marko, 2026-12-25: "what's important in ::net is
     * peer-to-prefix"): a peer no name reaches joins and leaves and moves nothing, and once a prefix names its service,
     * its joining and its leaving each move the network
     */
    @Test
    void aNamedPeerMovesTheNetworkAndAnUnnamedOneDoesNot() {
        final Machine root = Machine.current();
        final Machine frame = root.push(f("~::linked::"));
        final Network network = frame.network();
        final fURI peer = f("loop://ginger:8555");
        try {
            final long unnamed = network.version();
            Network.Helper.connect(network, peer);
            network.drop(peer);
            checkEquality(LOG, jnt(unnamed), jnt(network.version()), true);
            network.registerPrefix(f("vlink"), peer);
            final long named = network.version();
            Network.Helper.connect(network, peer);
            final long joined = network.version();
            checkEquality(LOG, bool(true), bool(named != joined), true);
            network.drop(peer);
            checkEquality(LOG, bool(true), bool(joined != network.version()), true);
        } finally {
            network.drop(peer);
            Machine.current(frame);
            frame.pop();
            Machine.current(root);
        }
    }

    /**
     * A NAME UNBOUND MOVES THE INSTRUCTION SET, AS ONE BOUND DOES (Marko, 2026-12-26: the prefix table counts in the
     * version): after it the written form aligns to nothing, so a compile that aligned it holds no longer. A name the set never
     * bound unbinds nothing and moves nothing.
     */
    @Test
    void aNameUnboundMovesTheInstructionSet() {
        final Machine root = Machine.current();
        final Machine frame = root.push(f("~::unbound::"));
        final InstSet instset = frame.instset();
        try {
            instset.registerPrefix(f("vprobem"), f("/m"));
            final long bound = instset.version();
            instset.unregisterPrefix(f("vprobenever"));
            checkEquality(LOG, jnt(bound), jnt(instset.version()), true);
            instset.unregisterPrefix(f("vprobem"));
            checkEquality(LOG, bool(true), bool(bound != instset.version()), true);
        } finally {
            instset.unregisterPrefix(f("vprobem"));
            Machine.current(frame);
            frame.pop();
            Machine.current(root);
        }
    }

    /** a version field of its own, as a component's is */
    private static final class Held {
        private static final AtomicLongFieldUpdater<Held> VERSION_FIELD = AtomicLongFieldUpdater.newUpdater(Held.class, "version");
        private volatile long version = 0L;
    }

    /**
     * A COMPONENT'S VERSION ONLY GROWS (review, 2026-12-26): a change takes the next number into its version field, and
     * a field that holds a larger one, which a change racing it took later and stored first, keeps the larger, so the
     * largest of several components' versions never returns to a value a process kept
     */
    @Test
    void aVersionKeepsTheLargerOfTheNextAndWhatItHolds() {
        final Held held = new Held();
        final long next = Component.Helper.advance(held, Held.VERSION_FIELD);
        checkEquality(LOG, bool(true), bool(next > 0L && next == held.version), true);
        held.version = Long.MAX_VALUE - 1L;
        checkEquality(LOG, jnt(Long.MAX_VALUE - 1L), jnt(Component.Helper.advance(held, Held.VERSION_FIELD)), true);
        checkEquality(LOG, jnt(Long.MAX_VALUE - 1L), jnt(held.version), true);
    }

    /**
     * A CHECK POINT SET IS A STAGE WRITTEN (review, 2026-12-26): the console, the docs runner and the tests set a typer's
     * check points through Typer.Helper.set, which moves the compiler's version as the mtron write of the point does
     */
    @Test
    void aCheckPointSetMovesTheCompiler() {
        final Machine root = Machine.current();
        final Machine frame = root.push(f("~::checked::"));
        try {
            final long before = frame.compiler().version();
            Typer.Helper.set(Typer.INST_DOM, !Typer.Helper.instDom());
            final long set = frame.compiler().version();
            checkEquality(LOG, bool(true), bool(before != set), true);
            // ... and a point set to the value it holds changes nothing, so it moves nothing
            Typer.Helper.set(Typer.INST_DOM, Typer.Helper.instDom());
            checkEquality(LOG, jnt(set), jnt(frame.compiler().version()), true);
            // ... as a point its check rec names not holds the default its typer asserts it at (review, 2026-12-26)
            Machine.write(f("~::compiler/process/typer/check"), rec(uri(Typer.INST_DOM.name()), bool(Typer.Helper.instDom())));
            final long partial = frame.compiler().version();
            Typer.Helper.set(Typer.INST_RNG, Typer.Helper.instRng());
            checkEquality(LOG, jnt(partial), jnt(frame.compiler().version()), true);
        } finally {
            Machine.current(frame);
            frame.pop();
            Machine.current(root);
        }
    }

    /** a listener with no socket behind it */
    private static final class Quiet extends Listener {
        private Quiet(final fURI origin, final Network owner) {
            super(mutableMap(uri(ORIGIN), uri(origin)), LISTENER_TID, owner);
        }

        @Override
        public fURI protocol() {
            return f("test");
        }

        @Override
        protected void unbind() {
            // no socket to release
        }
    }

    /**
     * A LISTENER JOINING OR LEAVING MOVES THE NETWORK (review, 2026-12-26): what a machine serves on is part of its
     * topology, so mounting a listener on its network moves the network's version, and so does unlistening it
     */
    @Test
    void aListenerJoiningOrLeavingMovesTheNetwork() {
        final Machine root = Machine.current();
        final Machine frame = root.push(f("~::listening::"));
        final Network network = frame.network();
        final fURI socket = f("ws://0.0.0.0:28597");
        try {
            final long before = network.version();
            Network.Helper.listen(network, new Quiet(socket, network), MRec.rec());
            final long joined = network.version();
            checkEquality(LOG, bool(true), bool(before != joined), true);
            network.unlisten(socket);
            checkEquality(LOG, bool(true), bool(joined != network.version()), true);
        } finally {
            network.unlisten(socket);
            Machine.current(frame);
            frame.pop();
            Machine.current(root);
        }
    }

    /**
     * A FRAME'S CHANGE KEEPS ITS PARENT'S CODES (Marko, 2026-12-25: "the instruction set of the parent is inherited by
     * the child. So any mutations to the instruction set at the child could invalidate the cache without invaliadting
     * the parent's intsruction set cache."): a code a machine kept for its text is answered again after a frame below it
     * writes its instruction set, mounts a space and names a service, and is compiled again once the machine's own
     * instruction set changes.
     */
    @Test
    void aFramesChangeKeepsItsParentsCodes() {
        final Machine root = Machine.current();
        final Machine parent = root.push(f("~::kept::"));
        try {
            final ProcessCompiler process = parent.compiler().process();
            process.apply(str(KEPT));
            final Code kept = process.apply(str(KEPT));
            assertSame(kept, process.apply(str(KEPT)), KEPT + " is kept for its text");
            final Machine child = parent.push(f("~::below::"));
            try {
                Machine.evaluate("*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)");
                Machine.evaluate("memspace::[pattern=></kprobe/#>]@~::mem/space/kprobe");
                Machine.evaluate("~::net/prefix -> [//kprobe => <loop://kprobe>]");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(parent);
            }
            assertSame(kept, process.apply(str(KEPT)), "a frame's changes keep its parent's codes");
            Machine.evaluate("*~::instset/rewrite/filter_float.inactive().to(~::instset/rewrite/filter_float)");
            assertNotSame(kept, process.apply(str(KEPT)), "the machine's own instruction set changed, so it compiles again");
        } finally {
            Machine.current(parent);
            parent.pop();
            Machine.current(root);
        }
    }
}
