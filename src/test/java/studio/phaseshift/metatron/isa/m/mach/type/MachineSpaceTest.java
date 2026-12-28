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

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.mult_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.machine.AbstractMachine;
import studio.phaseshift.metatron.isa.m.mach.type.machine.MachineSpace;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Fail;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.util.MTronException;

/**
 * THE MACHINE'S OWN SPACE (Marko, 2026-10-25), routed through memory (2026-11-05: "necessary and sufficient"). Each
 * machine's {@link MachineSpace} answers its LOCATION (docs/design/furi-location-data.md, rulings 11 to 19): the machine
 * itself and its components live, its route table (its children), and its data ({@code ~/sys} among it, ruling 12) in
 * its own store. A more specific space still wins its own addresses. A child's addresses are its own space's, reached
 * through its parent's route (ruling 15), and an address carrying a scheme or a host is no machine's part.
 */
// @Isolated
// @Execution(ExecutionMode.SAME_THREAD)
public class MachineSpaceTest extends AbstractMetatronTest {

    @AfterEach
    public void cleanup() {
        this.resetToRoot();
    }

    /**
     * a machine's own space: the root's in its memory's index, any other's through its parent's route table
     */
    private static MachineSpace spaceOf(final Machine machine) {
        return Machine.Helper.space(machine);
    }

    @Test
    public void testTheRootsSpaceIsTheRootAndItsComponents() {
        final Machine root = Machine.root();
        final MachineSpace space = spaceOf(root);
        assertNotNull(space, "every machine with a vid mounts its own space");
        assertTrue(space.covers(f("::")), "the machine itself");
        assertTrue(space.covers(f("::net/roster")), "a component");
        assertFalse(space.covers(f("/sys/log")), "its system information is plain machine data (ruling 12)");
        assertFalse(space.covers(f("/scratch/x")), "the machine's data is not one of its parts");
        assertSame(space, root.memory().findSpace(f("::net")), "memory routes a component to the machine's space");
        assertSame(space, root.memory().findSpace(f("/scratch/x")), "and the machine's data");
        assertSame(root, Machine.read(f("::")), ":: is the root machine, answered by its space");
        assertSame(root.memory(), root.memory().read(f("::mem")), "memory alone answers a component, live");
        assertSame(root.network(), Machine.read(f("::net")), "the network reads as itself");
    }

    @Test
    public void testAChildsSpaceIsItsOwnAndTheRootsIsReachedByTraversingUp() {
        final Machine parent = Machine.current();
        final Machine child = parent.push(f("~::space_child::"));
        try {
            assertNotSame(spaceOf(parent), spaceOf(child), "a pushed frame mounts a space of its own");
            assertSame(child.memory(), Machine.read(f("~::mem")), "~ is the child's own space");
            assertSame(child.network(), Machine.read(f("~::net")));
            // an address the child's space does not cover is an enclosing level's: memory traversals up to the root
            assertSame(
                    Machine.root().network(),
                    Machine.read(f("::net")),
                    "the root's components stay reachable from a child");
            assertSame(spaceOf(child), child.memory().findSpace(Machine.Helper.part(child.vid(), NET)));
            assertSame(spaceOf(Machine.root()), child.memory().findSpace(f("::net")));
        } finally {
            child.pop();
        }
    }

    @Test
    public void testASiblingsComponentsAreNoPartOfMine() {
        final Machine parent = Machine.current();
        final Machine sibling = parent.push(f("~::space_sibling::"));
        final fURI siblingNetwork = Machine.Helper.part(sibling.vid(), NET);
        sibling.pop();
        final Machine child = parent.push(f("~::space_child::"));
        try {
            assertFalse(spaceOf(child).covers(siblingNetwork), "a sibling's components are not my parts");
            assertFalse(spaceOf(Machine.root()).covers(siblingNetwork), "nor the root's");
        } finally {
            child.pop();
        }
    }

    @Test
    public void testTheMachinesDataIsInItsSpace() {
        final Machine child = Machine.current().push(f("~::space_data::"));
        try {
            Machine.write(f("~/scratch/x"), jnt(7));
            checkEquality(LOG, jnt(7), Space.Helper.detach(Machine.read(f("~/scratch/x"))), true);
            // data under the vid is no part of the machine, so the space keeps it in its own store
            final fURI at = child.vid().resolve().extend("scratch").extend("x");
            assertFalse(spaceOf(child).covers(at), "data under the vid is not one of the machine's parts");
            assertSame(spaceOf(child), child.memory().findSpace(at), "memory routes it to the machine's space");
            checkEquality(LOG, jnt(7), Space.Helper.detach(spaceOf(child).read(at)), true);
        } finally {
            child.pop();
        }
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                "::                                 % true",
                "/                                  % false",
                "::a                                % true",
                "::a::                              % false",
                "::a::net                           % false",
                "::net/roster                    % true",
                "::proc/fail/_?incrq            % true",
                "::proc/comp/7/fail/1       % true",
                "::mem?docq                       % true",
                "/scratch/x                         % false",
                "ws://10.0.0.9:8555/                % false",
                "ws://10.0.0.9:8555::net/roster       % false",
                "ws://10.0.0.9:8555/sys/log         % false",
                "ide:command                        % false"
            })
    public void testTheRootsSpaceCoversOnlyItsOwnParts(final String address, final boolean covered) {
        // a scheme or a host is refused on its own: a peer's ::net or /sys is the peer's, never one of this machine's
        // parts; and a child's location is its own space's, while a bare label (::a) is written as a part of the root
        assertEquals(covered, spaceOf(Machine.root()).covers(f(address)), address);
    }

    @Test
    public void testSysIsInTheMachinesSpace() {
        final Machine machine = Machine.current();
        // "I would have sys/# simply go into MachineSpace" (Marko, 2026-10-25): the log sink is in the space's store,
        // and
        // memory reaches it there as it reaches every address the space covers
        final fURI log = machine.vid().resolve().extend("sys").extend("log");
        assertSame(spaceOf(machine), machine.memory().findSpace(log), "memory routes ~/sys to the machine's space");
        assertFalse(spaceOf(machine).read(log).isNoObj(), "the log sink is in the space's own store");
        final fURI tally = machine.vid().resolve().extend("sys").extend("tally");
        try {
            Machine.write(f("~/sys/tally"), jnt(3));
            checkEquality(LOG, jnt(3), Space.Helper.detach(spaceOf(machine).read(tally)), true);
            checkEquality(LOG, jnt(3), Space.Helper.detach(Machine.read(f("~/sys/tally"))), true);
        } finally {
            Machine.write(f("~/sys/tally"), noobj());
        }
        assertTrue(spaceOf(machine).read(tally).isNoObj(), "and a noobj write is its deletion");
    }

    @Test
    public void testASpaceBeneathSysStillGainsItsAddresses() {
        // a space mounted beneath ~/sys claims its addresses more specifically than the machine's space does, so it
        // answers them
        final fURI vid = f("::mem/space/beneath/space");
        final memSpace beneath = memSpace.of(f("::mem/space/beneath/#"), vid);
        try {
            Machine.write(f("::mem/space/beneath/tally"), jnt(4));
            assertSame(
                    beneath,
                    Machine.root().memory().findSpace(f("::mem/space/beneath/tally")),
                    "the more specific space gains it");
            checkEquality(LOG, jnt(4), Space.Helper.detach(beneath.read(f("::mem/space/beneath/tally"))), true);
            assertTrue(
                    spaceOf(Machine.root()).read(f("::mem/space/beneath/tally")).isNoObj(),
                    "the machine's space holds no copy");
            checkEquality(LOG, jnt(4), Space.Helper.detach(Machine.read(f("::mem/space/beneath/tally"))), true);
            // the rest of ~/sys is still the machine's space's
            assertSame(spaceOf(Machine.root()), Machine.root().memory().findSpace(f("/sys/tally")));
        } finally {
            Machine.root().memory().removeSpace(vid);
        }
    }

    @Test
    public void testAFailIsMintedInTheMachinesSpace() {
        final Machine machine = Machine.current();
        // a fail mints its own key under ~::proc/fail through the space's ?incrq
        final Fail minted = MFail.fail("a fail the space keeps for its machine");
        assertNotNull(minted.vid(), "the fail was written, and carries the key it was minted at");
        try {
            assertTrue(spaceOf(machine).covers(minted.vid()), "its key is in the machine's ~::proc");
            assertSame(
                    spaceOf(machine),
                    machine.memory().findSpace(minted.vid()),
                    "memory routes it to the machine's space");
            assertFalse(Machine.read(minted.vid()).isNoObj(), "it reads back");
            assertFalse(
                    machine.processor()
                            .at(uri(f("fail").extend(minted.vid().name())))
                            .isNoObj(),
                    "it lives in the machine's processor");
        } finally {
            Machine.write(minted.vid(), noobj());
        }
    }

    /**
     * A PUSHED MACHINE'S PROCESSOR IS NEW (Marko, 2026-11-13): constructed from a shallow copy of its parent's, never
     * cloned, and the constructor makes what it is handed its own. A shared fail stack or computer index would be a
     * nested rec that every write rewrites in place, so the parent would file the child's fails and index its
     * computers. The stacks are compared by size, not by key: each counts its own keys from one.
     */
    @Test
    public void testAPushedMachinesProcessorIsNew() {
        final Machine parent = Machine.current().push(f("~::processor_parent::"));
        try {
            MFail.fail("filed by the parent, before the push");
            final int parentFails =
                    parent.processor().at(uri("fail")).asRec().jvm().size();
            final Machine child = parent.push(f("~::kid::"));
            try {
                assertNotSame(parent.processor(), child.processor(), "the child's processor is its own");
                assertTrue(child.processor().at(uri("fail")).isNoObj(), "it holds none of the parent's fails");
                assertTrue(child.processor().computers().isEmpty(), "and has minted no computer");
                final int parentComputers = parent.processor().computers().jvm().size();
                MFail.fail("filed by the child");
                Machine.parse("1.plus(2)").apply(noobj());
                assertEquals(
                        1, child.processor().at(uri("fail")).asRec().jvm().size(), "the child files its own fails");
                assertFalse(child.processor().computers().isEmpty(), "and indexes its own computers");
                assertEquals(
                        parentFails,
                        parent.processor().at(uri("fail")).asRec().jvm().size(),
                        "neither reaches the parent: its fails");
                assertEquals(
                        parentComputers, parent.processor().computers().jvm().size(), "nor its computers");
            } finally {
                child.pop();
            }
        } finally {
            parent.pop();
        }
    }

    @Test
    public void testAWriteUnderAComponentThatIsNoPartOfItReadsBack() {
        // ~::mem/note is no field of the memory: the write is received in the space's store, and the read finds it there
        // once the component has no answer
        final fURI note = Machine.Helper.part(Machine.root().vid(), MEM).extend("note");
        try {
            Machine.write(f("~::mem/note"), jnt(11));
            checkEquality(LOG, jnt(11), Space.Helper.detach(Machine.read(f("~::mem/note"))), true);
            checkEquality(
                    LOG, jnt(11), Space.Helper.detach(spaceOf(Machine.root()).read(note)), true);
        } finally {
            Machine.write(f("~::mem/note"), noobj());
        }
        assertTrue(Machine.read(note).isNoObj(), "and a noobj write is its deletion");
    }

    /**
     * A PART'S BRANCH READ IS KEYED BELOW ITS HEAD (Marko, 2026-12-05), as a space's is: ~::mem/space/+/ traversals into
     * the memory and keys each space by its name, its u/ reads as its u/+/, and what the memory takes below itself
     * (~::mem/bnote) is keyed below the head too. A key sliced before its machine part is cleared is a variable hanging
     * from a part, which a fURI refuses: the docs' read of a table space's schema (~::mem/space/<s>/instset/+/) failed
     * so.
     */
    @Test
    public void testAPartsBranchReadIsKeyedBelowItsHead() {
        try {
            Machine.evaluate("memspace::[pattern=>/bmach/#]@~::mem/space/bmach");
            final List<fURI> keys = Machine.read(f("~::mem/space/+/")).stream()
                    .map(rel -> rel.asRel().first().uriValue())
                    .toList();
            assertTrue(keys.contains(f("bmach")), () -> "the space is keyed by its name: " + keys);
            assertEquals(
                    List.of(),
                    keys.stream()
                            .filter(key -> !key.isRelative() || key.hasMachine() || 1 != key.segmentLength())
                            .toList(),
                    "every space is keyed by one bare segment below the head");
            assertEquals(
                    keys,
                    Machine.read(f("~::mem/space/")).stream()
                            .map(rel -> rel.asRel().first().uriValue())
                            .toList(),
                    "a part's u/ reads as its u/+/");
            Machine.write(f("~::mem/bnote/a"), jnt(1));
            Machine.write(f("~::mem/bnote/b"), jnt(2));
            checkCodeParseApply(LOG, "*~::mem/bnote/+/", "{a=>1,b=>2}");
            checkCodeParseApply(LOG, "*~::mem/bnote/", "{a=>1,b=>2}");
            checkCodeParseApply(LOG, "*~::mem/bnote/a/", "noobj");
        } finally {
            Machine.write(f("~::mem/bnote/a"), noobj());
            Machine.write(f("~::mem/bnote/b"), noobj());
            Machine.write(f("~::mem/space/bmach"), noobj());
        }
    }

    @Test
    public void testAQueryOnAComponentIsTheSpacesQProcs() {
        final MachineSpace space = spaceOf(Machine.root());
        // the q-processors that answer a ?docq are the space's: the component is not its own documentation
        assertSame(Machine.root().memory(), space.read(f("::mem")), "the component reads live");
        final Obj doc = space.read(f("::mem?docq"));
        assertFalse(doc.isNoObj(), "a query on it is answered by the space's q-processors");
        assertNotSame(Machine.root().memory(), doc, "not by the component");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*::parent?docq % the process id of the JVM that spawned this peer",
            "*::compiler/process/typer/refuse_redefinition?docq % by default, warn and keep an existing type",
            "*::compiler/process/typer/check?docq % the type-check points"
    })
    public void testMachineFieldDocumentation(final String expression, final String description) {
        final Obj doc = Machine.evaluate(expression);
        assertTrue(doc.asRec().at(DESC).strValue().startsWith(description), doc::toString);
    }

    @Test
    public void testOnlyTheSpawnedMachineHoldsTheReadOnlyParentPid() {
        final Machine peer = Machine.current().push(f("~::peer_pid::"));
        try {
            peer.jvm().put(uri(PARENT), jnt(42));
            for (final String address : List.of("~::parent", "~::parent/x")) {
                final Obj refused = Machine.write(f(address), jnt(7));
                assertTrue(refused.isFail() && refused.toString().contains("read-only"), refused::toString);
            }
            Machine.write(f("~::/parent"), jnt(7));
            checkEquality(LOG, jnt(7), Space.Helper.detach(Machine.read(f("~::/parent"))), true);
            final Machine child = peer.push(f("~::kid::"));
            try {
                checkEquality(LOG, noobj(), Machine.read(f("~::parent")), true);
                checkEquality(LOG, jnt(42), Machine.read(f("::peer_pid::parent")), true);
            } finally {
                child.pop();
            }
            checkEquality(LOG, jnt(42), Machine.read(f("~::parent")), true);
        } finally {
            peer.pop();
        }
    }

    @Test
    public void testParentDocumentationMatchesMachineDeclaration() {
        final Obj fields = Machine.evaluate("*machine?docq").asRec().at(ARGS);
        final Obj parent = fields.asRec().atDirect(uri(PARENT).maybe().asUri());
        assertTrue(parent.isStr(), fields::toString);
        assertEquals(parent, Machine.evaluate("*::parent?docq").asRec().at(DESC));
    }

    @Test
    public void testACopyOfAMachineReachesItsSpace() {
        final Machine child = Machine.current().push(f("~::space_copy::"));
        try {
            Machine.write(f("~/sys/tally"), jnt(9));
            // a copy is the same machine — what move reads back at its address, or a pop is received at — so it reaches the
            // same space through the memory it shares; only a pushed child mounts a space of its own
            final Machine copy = ((AbstractMachine) child).clone(null, child.tid(), child.vid());
            assertSame(spaceOf(child), spaceOf(copy), "a copy reaches the machine's space");
            checkEquality(
                    LOG,
                    jnt(9),
                    Space.Helper.detach(copy.memory()
                            .read(child.vid().resolve().extend("sys").extend("tally"))),
                    true);
        } finally {
            child.pop();
        }
    }

    @Test
    public void testAChildsSysIsItsOwnAndLeavesWithIt() {
        final Machine child = Machine.current().push(f("~::space_sys::"));
        final fURI tally = child.vid().resolve().extend("sys").extend("tally");
        try {
            Machine.write(f("~/sys/tally"), jnt(5));
            checkEquality(LOG, jnt(5), Space.Helper.detach(spaceOf(child).read(tally)), true);
            assertTrue(spaceOf(Machine.root()).read(f("/sys/tally")).isNoObj(), "the root's ~/sys is untouched");
        } finally {
            child.pop();
        }
        // from the root, the popped frame's ~/sys left with the frame's space
        assertTrue(Machine.read(tally).isNoObj(), "a frame's ~/sys leaves with the frame");
    }
    /**
     * A PARENT ROUTES EACH CHILD (ruling 15, Marko 2026-12-05: "::'s space has a ::+ route table with a direct Java
     * pointer to the MachineSpace of ::a::"): push writes the child's route into the parent's space, an opaque pointer
     * keyed by the child's location, and pop deletes it. The child's location answers through its parent's route from
     * any machine, the route table is a part of the parent, the bare label names no part, and only the root's space is
     * in memory's index.
     */
    @Test
    public void testAParentRoutesItsChild() {
        final Machine parent = Machine.current().push(f("~::space_parent::"));
        try {
            final Machine child = parent.push(f("~::kid::"));
            try {
                assertEquals(f("::space_parent::kid::"), child.vid(), "a child is one label below its parent");
                assertSame(child, Machine.read(child.vid()), "the parent's route reaches the live child");
                assertSame(
                        spaceOf(child),
                        Machine.current().memory().findSpace(Machine.Helper.part(child.vid(), PROC)),
                        "memory follows the routes to it");
                assertEquals(
                        Set.of(uri(child.vid())),
                        Machine.read(Machine.Helper.part(parent.vid(), ROUTE))
                                .asRec()
                                .<Map<Obj, Obj>>jvm()
                                .keySet(),
                        "the route table is a part of the parent, keyed by the child's location");
                assertTrue(
                        Machine.read(Machine.Helper.part(child.vid(), PROC)) instanceof Processor,
                        "and so do its parts");
                assertTrue(
                        Machine.read(Machine.Helper.part(parent.vid(), "kid")).isNoObj(),
                        "the bare label names no part of the parent");
                assertNull(
                        Machine.root().memory().spaces().jvm().get(uri(child.vid())),
                        "only the root's space is in memory's index");
            } finally {
                child.pop();
            }
            assertNull(spaceOf(parent).child(f("::space_parent::kid::")), "pop deletes the route");
            assertTrue(Machine.read(f("::space_parent::kid::")).isNoObj(), "so the location answers nothing");
        } finally {
            parent.pop();
        }
    }

    /**
     * WHERE NO MACHINE STANDS, NOTHING IS WRITTEN: a write below a location no route reaches is refused with a fail filed
     * nowhere, and no store keeps it (the root's would, were the refusal gone, and the read routing would hide it). A
     * thread standing in a popped frame is the case the unfiled fail is for: its fails go to that frame's stack, whose
     * route is gone, so filing one would come straight back. Nor is a child pushed from such a frame.
     */
    @Test
    public void testNoMachineStandsWhereNoRouteReaches() {
        final Obj written = Machine.write(f("::space_ghost::/x"), jnt(5));
        assertTrue(written.isFail(), "a write where no machine stands is refused: " + written);
        checkEquality(LOG, noobj(), Machine.read(f("::space_ghost::/x")), true);
        assertFalse(
                spaceOf(Machine.root())
                        .directReader()
                        .apply(f("::space_ghost::/x"))
                        .hasNext(),
                "and the root's store keeps nothing");
        final Machine parent = Machine.current();
        final Machine popped = parent.push(f("~::space_popped::"));
        popped.pop();
        Machine.current(popped);
        try {
            final Obj stranded = Machine.write(f("~/x"), jnt(5));
            assertTrue(stranded.isFail(), "a popped frame's write is refused, its fail filed nowhere: " + stranded);
            assertThrows(MTronException.class, () -> popped.push(f("~::orphan::")), "and no child is pushed from it");
            assertSame(popped, Machine.current(), "and the thread stays in the frame it stood in");
        } finally {
            Machine.current(parent);
        }
    }

    /**
     * A FRAME BELOW A POPPED ONE IS ROUTED NOWHERE TOO: frames move across threads, so an ancestor may be popped while
     * its descendants still stand. A push from one is refused, not a NullPointerException through the missing route,
     * and leaves the thread where it stood; a pop below it is received at its parent with no route left to delete.
     */
    @Test
    public void testAFrameBelowAPoppedOneIsRoutedNowhere() {
        final Machine here = Machine.current();
        final Machine top = here.push(f("~::space_top::"));
        final Machine mid = top.push(f("~::mid::"));
        final Machine low = mid.push(f("~::low::"));
        Machine.current(top);
        top.pop();
        try {
            Machine.current(mid);
            assertThrows(
                    MTronException.class, () -> mid.push(f("~::lost::")), "a frame below a popped one routes no child");
            assertSame(mid, Machine.current(), "and the thread stays where it stood");
            Machine.current(low);
            assertSame(mid, low.pop(), "a pop below a popped frame is received at its parent");
            checkEquality(LOG, noobj(), Machine.read(mid.vid()), true);
        } finally {
            Machine.current(mid);
            mid.pop();
            Machine.current(here);
        }
    }

    /**
     * A NAME IS WHATEVER MACHINE STANDS THERE NOW (ruling 4): a location pushed again routes the newer machine, and the
     * older one's pop leaves that route alone, so the newer machine still answers at the location.
     */
    @Test
    public void testAPopLeavesTheRouteOfAMachinePushedOverIt() {
        final Machine here = Machine.current();
        final Machine older = here.push(f("~::space_twice::"));
        Machine.current(here);
        final Machine newer = here.push(f("~::space_twice::"));
        try {
            assertSame(newer, Machine.read(f("::space_twice::")), "the location routes the newer machine");
            Machine.current(older);
            older.pop();
            assertSame(newer, Machine.read(f("::space_twice::")), "and the older one's pop leaves its route");
        } finally {
            Machine.current(newer);
            newer.pop();
            Machine.current(here);
        }
        checkEquality(LOG, noobj(), Machine.read(f("::space_twice::")), true);
    }

    /**
     * CONCURRENT PUSHES INTO ONE PARENT EACH KEEP THEIR ROUTE: the parent's route table is made with its space, so threads
     * pushing different children at once never each make a table of their own and lose the others' routes.
     */
    @Test
    public void testConcurrentPushesIntoOneParentEachKeepTheirRoute() throws Exception {
        final Machine here = Machine.current();
        final Machine parent = here.push(f("~::space_busy::"));
        Machine.current(here);
        final int width = 24;
        final CountDownLatch start = new CountDownLatch(1);
        final List<Future<Machine>> pushes = new ArrayList<>();
        final List<Machine> children = new ArrayList<>();
        try (final ExecutorService pool = Executors.newFixedThreadPool(width)) {
            for (int i = 0; i < width; i++) {
                final fURI location = f("::space_busy::k" + i + "::");
                pushes.add(pool.submit(() -> {
                    start.await();
                    return parent.push(location);
                }));
            }
            start.countDown();
            for (final Future<Machine> push : pushes) children.add(push.get(60, TimeUnit.SECONDS));
            assertEquals(
                    width,
                    Machine.read(Machine.Helper.part(parent.vid(), ROUTE))
                            .asRec()
                            .<Map<Obj, Obj>>jvm()
                            .size(),
                    "every push kept its route");
            for (final Machine child : children)
                assertSame(child, Machine.read(child.vid()), "and every child answers at its location");
        } finally {
            for (final Machine child : children) {
                Machine.current(child);
                child.pop();
            }
            Machine.current(parent);
            parent.pop();
            Machine.current(here);
        }
    }

    /**
     * THE ANTI-MACHINE EXISTS IN THEORY, NOT IN PRACTICE (ruling 18 as Marko refined it, 2026-12-05: "the furi level
     * should return the negatively spanned uri", and the component using it fails): a traversal past the root is a location
     * with its span -n after n steps, and a push, a move, a read or a write that needs a machine there refuses it,
     * naming the location as it is. The thread stays where it stood.
     */
    @Test
    public void testTheAntiMachineIsRefusedWhereAMachineIsNeeded() {
        final Machine here = Machine.current();
        final MTronException pushed = assertThrows(MTronException.class, () -> here.push(f("::..::anti::")));
        assertEquals(
                "{-1}::anti:: refers to the anti-machine which exists in theory, but in practice does not.",
                pushed.getMessage());
        final MTronException moved = assertThrows(MTronException.class, () -> here.move(f("~::..")));
        assertEquals(
                "{-1}:: refers to the anti-machine which exists in theory, but in practice does not.",
                moved.getMessage());
        assertSame(here, Machine.current(), "and the thread stays where it stood");
        final MTronException read = assertThrows(MTronException.class, () -> Machine.read(f("::..::/x")));
        assertTrue(
                read.getMessage()
                        .endsWith(" refers to the anti-machine which exists in theory, but in practice does not."),
                "a read there has no machine to answer: " + read.getMessage());
        final Obj written = Machine.write(f("::..::/x"), jnt(5));
        assertTrue(
                written.isFail() && written.toString().contains("refers to the anti-machine"),
                "nor a write a machine to take it: " + written);
        // a peer's anti-machine is refused before its wire address is taken as written
        final MTronException hosted = assertThrows(MTronException.class, () -> here.move(f("//peer::..")));
        assertEquals(
                "{-1}//peer refers to the anti-machine which exists in theory, but in practice does not.",
                hosted.getMessage());
        // a negative POINT is a count, not the anti-machine, and a frame is one machine
        final MTronException counted = assertThrows(MTronException.class, () -> here.push(f("::less::{-1}")));
        assertEquals("::less::{-1} is a location counted -1, and a frame is one machine", counted.getMessage());
        assertSame(here, Machine.current());
    }

    /**
     * THE INSTSET IS WRITTEN AT ITS DECLARATION TABLES (BasicInstSet, Marko 2026-11-10: {@code ~::instset/<table>/<name>}): the
     * instset takes every write below {@code ::instset} and refuses one at any other name, as it would file it as a
     * declaration (a const answering every bare name of its written form) that no access point reads back and no noobj removes.
     * Nothing of it is received anywhere: not in the instset, not under its bare name, not in the machine's store. What the
     * instset's rec does not hold, its own read answers (ruling 17), so {@code ::instset/plus} reads the plus vocabulary.
     */
    @Test
    public void testTheInstSetIsWrittenAtItsDeclarationTables() {
        final MTronException refused =
                assertThrows(MTronException.class, () -> Machine.write(f("::instset/space_stray"), jnt(5)));
        assertTrue(
                refused.getMessage().contains("instset mutation via rewrite, inst, type or const declaration"),
                "an instset mutation outside its declaration tables is refused: " + refused);
        checkEquality(LOG, noobj(), Machine.read(f("::instset/space_stray")), true);
        checkEquality(LOG, noobj(), Machine.read(f("space_stray")), true);
        assertTrue(
                spaceOf(Machine.root()).sjvm().entrySet().stream()
                        .noneMatch(entry -> entry.getKey().toString().contains("space_stray")),
                "the machine's store holds none of it");
        assertFalse(
                Machine.read(f("::instset/plus")).isNoObj(),
                "below ::instset is the instset's own read: its plus vocabulary");
    }

    /**
     * A PART IS A MOUNT (Marko, 2026-12-05: the machine component of a fURI "represents a resource (much like the
     * authority aspect of a fURI). If that resource doesn't exist, then fail."): a write below a part where nothing is
     * mounted fails, naming the machine and the part, and a read there answers nothing. A write at the part mounts its
     * obj in the machine's space (ruling 17), never in its rec, a write below it goes into what is mounted, and noobj
     * unmounts it. A child mounts its own parts, so it sees none of its parent's at its own address. The machine mounts
     * its components itself, so a write at one is refused. The machine's store holds its data alone, keyed by its labels
     * and then its data.
     */
    @Test
    public void testAPartIsAMount() {
        final Machine here = Machine.current();
        final Machine kid = here.push(f("~::space_mounts::"));
        try {
            final Obj refused = Machine.write(f("~::random/x"), jnt(2));
            assertTrue(
                    refused.isFail()
                            && refused.toString()
                                    .contains("machine ::space_mounts:: has nothing mounted at ::space_mounts::random"),
                    "nothing is mounted at ::random: " + refused);
            checkEquality(LOG, noobj(), Machine.read(f("~::random/x")), true);
            Machine.write(f("~::random"), rec(uri("x"), jnt(1)));
            Machine.write(f("~::random/x"), jnt(2));
            checkEquality(LOG, jnt(2), Machine.read(f("~::random")).asRec().atDirect(uri("x")), true);
            checkEquality(LOG, jnt(2), Machine.read(f("~::random/x")), true);
            assertFalse(kid.jvm().containsKey(uri("random")), "a mount is no key of the machine's rec");
            final Machine grandkid = kid.push(f("~::below::"));
            checkEquality(LOG, noobj(), Machine.read(f("~::random")), true);
            Machine.current(grandkid);
            grandkid.pop();
            assertSame(kid, Machine.current());
            Machine.write(f("~::random"), noobj());
            checkEquality(LOG, noobj(), Machine.read(f("~::random")), true);
            final Obj component = Machine.write(f("~::mem"), jnt(3));
            assertTrue(component.isFail(), "a component is the machine's own mount: " + component);
            Machine.write(f("~/x"), jnt(4));
            assertEquals(
                    List.of("/::/space_mounts/::/x"),
                    spaceOf(kid).sjvm().entrySet().stream()
                            .map(entry -> entry.getKey().toString())
                            .filter(key -> key.endsWith("/x"))
                            .toList(),
                    "the data keyed by the location's labels and then the data");
            checkEquality(LOG, jnt(4), Space.Helper.detach(Machine.read(f("~/x"))), true);
        } finally {
            Machine.current(kid);
            kid.pop();
            Machine.current(here);
        }
    }

    /**
     * BELOW A LABEL IS THE MOUNT'S OWN (ruling 17: once a / happens, it is "under the control of the last reference ::obj
     * to handle it"): a rec takes a path, and a rec written at a branch below the label merges into it, as it does into
     * data (the label's own branch is the label: fURI drops a / that follows a label, so {@code ~::notes/} mounts); a
     * lst takes its cells and refuses a name no index writes; a mono holds nothing below it, and neither does the
     * pattern, which the machine mounts itself. A traversal lists a mount's members at their addresses, and a traversal of a
     * child's data reads each key back at the child's location. A query on a label reads the mount, never the datum of
     * its written form, and a lock on a label guards its mount. A label a child is routed under mounts nothing, and a label
     * that holds a mount names no child. A pattern over the labels is received at every mount it matches, never on a
     * component.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
        "[STATE] *~.push(~::space_below::)",
        "[STATE] ~::notes -> [topic=>'rings',meta=>[year=>1859]]",
        "[STATE] ~::notes/meta/ -> [month=>11]",
        "*~::notes/meta                     % [year=>1859,month=>11]",
        "~::notes/topic -> 'orbits'         % 'orbits'",
        "*~::notes                          % [topic=>'orbits',meta=>[year=>1859,month=>11]]",
        "<::space_below::notes>.>>.count()  % 2",
        "[STATE] ~/notes/year -> 1066",
        "*~/notes                           % [year=>1066]",
        "<::space_below::/notes>.>>         % <::space_below::/notes/year>",
        "*<~::notes?hop=0>                  % *~::notes                      % true",
        "*<~::notes?hop=0>                  % *~/notes                       % false",
        "*<~::proc?hop=0>                   % noobj                          % false",
        "~::nothing/x?hop=0 -> 5            % <ERROR>",
        "[STATE] ~::row -> [1,2,3]",
        "~::row/1 -> 9                      % 9",
        "*~::row                            % [1,9,3]",
        "~::row/x -> 9                      % <ERROR>",
        "[STATE] ~::count -> 5",
        "~::count/x -> 6                    % <ERROR>",
        "~::pattern/x -> 6                  % <ERROR>",
        "[STATE] ~::count?lockq -> [usr=>/usr/space_ada]",
        "~::count -> 7                      % <ERROR>",
        "[STATE] ~::count?lockq -> noobj",
        "~::count -> 7                      % 7",
        "[STATE] *~.push(~::kid::)",
        "[STATE] move(::space_below::)",
        "~::kid -> 3                        % <ERROR>",
        "*~.push(~::notes::)                % <ERROR>",
        "[STATE] ~::notes/+ -> 0",
        "*~::notes                          % [topic=>0,meta=>0]",
        "[STATE] ~::+ -> noobj",
        "*~::notes                          % noobj",
        "*~::row                            % noobj",
        "*~::count                          % noobj",
        "*~::proc                           % noobj                          % false",
        "[STATE] *~.pop(_)"
    })
    void testBelowALabelIsTheMountsOwn() {}

    /**
     * a live obj a test can watch close: it counts its closes
     */
    private static final class Held extends MStr implements AutoCloseable {
        private final AtomicInteger closes = new AtomicInteger();

        private Held(final String value) {
            super(value);
        }

        @Override
        public void close() {
            this.closes.incrementAndGet();
        }
    }

    /**
     * WHAT A LABEL MOUNTS IS ITS OWN, AND NO NAME: a space mounted at a label is read, written and traversed below it
     * through itself, at the path past the label, and what it returns is anchored where asked, so an anchor taken
     * there writes back into the space, which answers a query below the label itself; a mounted lst refuses a name no
     * index writes; push refuses a mount's label as a part's; noobj unmounts what was mounted and closes it, as a
     * store's delete does, but never a machine, which its own holder closes; and a mount is no key of the machine's
     * rec, so a bare name of its written form never reads it (the root's rec is memory's last answer for a bare name,
     * Memory.readAbsolute, in every child too).
     */
    @Test
    public void testAMountIsItsOwnAndNoName() {
        final Machine here = Machine.current();
        final Machine kid = here.push(f("~::space_owned::"));
        final memSpace scratch = memSpace.unregistered(f("/scratch/#"), null);
        final Held lamp = new Held("lamp");
        try {
            Machine.write(f("~::db"), scratch);
            Machine.write(f("~::db/scratch/x"), jnt(5));
            checkEquality(LOG, jnt(5), Space.Helper.detach(Machine.read(f("~::db/scratch/x"))), true);
            checkEquality(LOG, jnt(5), Space.Helper.detach(scratch.read(f("/scratch/x"))), true);
            assertEquals(
                    f("::space_owned::db/scratch/x"),
                    Machine.read(f("~::db/scratch/x")).vid(),
                    "what the space returns is anchored where it was asked, so an anchor writes back into the mount");
            assertEquals(
                    List.of(f("::space_owned::db/scratch")),
                    Space.Helper.addresses(spaceOf(kid), f("::space_owned::db/+")),
                    "a traversal below the label is the space's own listing, at the label");
            checkCodeParseApply(LOG, "@~::db/scratch/x.plus(1); *~::db/scratch/x", "6");
            checkEquality(LOG, jnt(6), Space.Helper.detach(scratch.read(f("/scratch/x"))), true);
            assertThrows(
                    MTronException.class,
                    () -> Machine.write(f("~::db/scratch/x?lockq"), rec(uri(USR), uri("/usr/space_ada"))),
                    "below the label the mounted space answers a query itself, and it declares no lockq, as this machine's space does");
            Machine.write(f("~::row"), lst(jnt(1), jnt(2), jnt(3)));
            final Obj noCell = Machine.write(f("~::row/x"), jnt(9));
            assertTrue(
                    noCell.isFail() && noCell.toString().contains("which holds nothing at"),
                    "a name no index writes is no cell of a mounted lst: " + noCell);
            Machine.write(f("~::lamp"), lamp);
            Machine.write(f("~::lamp"), noobj());
            assertEquals(1, lamp.closes.get(), "an unmount closes what was mounted");
            checkEquality(LOG, noobj(), Machine.read(f("~::lamp")), true);
            Machine.write(f("~::boss"), Machine.root());
            Machine.write(f("~::boss"), noobj());
            assertNotNull(spaceOf(Machine.root()), "an unmount closes no machine: the root keeps its space");
            Machine.write(f("~::post"), jnt(1));
            final MTronException named = assertThrows(MTronException.class, () -> kid.push(f("~::post::")));
            assertTrue(
                    named.getMessage().contains("post is a part of ::space_owned::"),
                    "push refuses a mount's label before it mints anything: " + named.getMessage());
            assertSame(kid, Machine.current(), "and the thread stays where it stood");
        } finally {
            Machine.current(kid);
            kid.pop();
            Machine.current(here);
        }
        try {
            Machine.write(f("::space_bare"), jnt(5));
            checkEquality(LOG, jnt(5), Machine.read(f("::space_bare")), true);
            checkEquality(LOG, noobj(), Machine.read(f("space_bare")), true);
            assertFalse(Machine.root().jvm().containsKey(uri("space_bare")), "a mount is no key of the root's rec");
        } finally {
            Machine.write(f("::space_bare"), noobj());
        }
    }

    /**
     * A CHILD'S DATUM READS BACK AT ITS LOCATION, AT ITS BARE NAME (Space.Helper.directReaderWrapper, Space.Helper.key;
     * Marko, 2026-12-21: "twice?rng=int&dom=int -> 1 ... that should delete twice?rng=int&dom=int and then write 1 to
     * twice"): a value written at a signature deletes the instruction the signature names and is stored at the bare
     * name, so the raw reader lists twice with the value, and the signature no more.
     */
    @Test
    public void testAChildsDatumReadsBackAtItsBareName() {
        final Machine here = Machine.current();
        final Machine kid = here.push(f("~::space_typed::"));
        try {
            Machine.write(f("~/twice?rng=int&dom=int"), mult_(jnt(2)).tryToInst());
            Machine.write(f("~/twice?rng=int&dom=int"), jnt(5));
            final Map<fURI, Obj> listed = new LinkedHashMap<>();
            spaceOf(kid).directReader().apply(f("::space_typed::/+")).forEachRemaining(id -> listed.put(id.furi(), id.obj()));
            assertFalse(listed.containsKey(f("::space_typed::/twice?rng=int&dom=int")),
                    "the instruction the signature named is deleted: " + listed);
            assertEquals(jnt(5), listed.get(f("::space_typed::/twice")), "the datum reads back at its bare name: " + listed);
        } finally {
            Machine.current(kid);
            kid.pop();
            Machine.current(here);
        }
    }

    /**
     * A CHILD IS ONE LABEL BELOW ITS PARENT AND NAMES NO PART OF IT (rulings 15 and 17): the parent routes the child by
     * its location, and its parts (a component, its pattern, its route table) are read at the child's bare label, so a
     * label naming one would be no child's. Each row: the location pushed % why it is refused.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "~::proc::      % a component's name is no child's",
                "~::route::     % nor is its space's route table",
                "~::pattern::   % nor its pattern",
                "~::deep::er::  % a child is one label below its parent",
                "~::many::{2}   % a location counted twice names no single frame",
                "~::less::{-1}  % nor does one counted minus once (a negative point, not the anti-machine's span)",
                "{2}::twice::   % nor one with a span past one",
                "~::proc        % a part is no machine (ruling 11)",
                "lost           % a path is no machine (ruling 10)",
                "foo:bar        % nor is a wire address",
            },
            delimiter = '%')
    void testAChildIsOneLabelBelowAndNamesNoPart(final String location, final String why) {
        final Machine here = Machine.current();
        assertThrows(MTronException.class, () -> here.push(f(location.trim())), why.trim());
        assertSame(here, Machine.current(), "and nothing was pushed");
    }
}
