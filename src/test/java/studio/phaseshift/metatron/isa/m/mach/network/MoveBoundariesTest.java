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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.util.MTronException;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import studio.phaseshift.metatron.isa.m.mach.type.Component;

/**
 * THE BOUNDARY MATRIX: every invariant that decides whether a {@code move} stays here, where the boundary is when it does
 * not, and what the boundary is made of. The FEATURE suites assert the mechanisms — {@link MoveRemoteTest} the rewrite and
 * its values, {@link NetworkPrefixTest} the name table's storage access point, {@code NetworkConnectTest} the client contract —
 * and this file asserts the BOUNDARIES BETWEEN them, one test per row, so a change to any one of the four can be read off the
 * table instead of rediscovered:
 *
 * <table border="1">
 *   <caption>the boundaries</caption>
 *   <tr><th>boundary</th><th>condition</th><th>what must be true</th><th>test</th></tr>
 *   <tr>
 *     <td rowspan="2">crossing</td>
 *     <td>target has <b>no host</b> ({@code a}, {@code ..}, {@code loop:a})</td>
 *     <td>cut here (Law.nomadic: the tail is compiled in the machine the move is received in), no shipped tail; a host-less
 *     move re-homes THIS thread and persists</td>
 *     <td>{@link #aSchemeWithNoHostIsCutHereAndFailsByAddress}, {@link #aHostlessMoveRehomesAndPersists}</td>
 *   </tr>
 *   <tr>
 *     <td>target has a <b>host</b> ({@code loop://…}, {@code //name}, {@code maria://h})</td>
 *     <td>cut + ship; the cut's target is the RESOLVED address</td>
 *     <td>{@link #aDialedOriginShips}, {@link MoveRemoteTest}</td>
 *   </tr>
 *   <tr>
 *     <td>refusal</td>
 *     <td>host target, nothing connected there — including a scheme that can never be connected</td>
 *     <td>fails loudly, names the origin; NEVER evaluates locally and calls it a shipment</td>
 *     <td>{@link #aCrossingMoveWithoutADialIsRefused}</td>
 *   </tr>
 *   <tr>
 *     <td rowspan="3">boundary</td>
 *     <td>perspective</td>
 *     <td>the caller is where it stood; a local move inside the tail stays inside</td>
 *     <td>{@link #aMoveDoesNotRehomeTheCaller}</td>
 *   </tr>
 *   <tr>
 *     <td>arg frames ({@code Memory.ARG_STACK})</td>
 *     <td>swapped for a fresh stack, no binding crosses either way, restored by reference</td>
 *     <td>{@link #aMoveDoesNotCarryTheCallersArgFrames}</td>
 *   </tr>
 *   <tr>
 *     <td>thread object</td>
 *     <td>the far side is inside no thread</td>
 *     <td>{@link #aMoveDoesNotCarryTheCallersThread}</td>
 *   </tr>
 *   <tr>
 *     <td rowspan="4">names</td>
 *     <td>child declares a label the root also declares</td>
 *     <td>the child shadows; the root's row is untouched (shadow, never overwrite)</td>
 *     <td>{@link #aChildsRowShadowsTheRoots}</td>
 *   </tr>
 *   <tr>
 *     <td>a frame below the declaring one</td>
 *     <td>inherits the nearest declaration on its ancestor chain</td>
 *     <td>{@link #aDescendantInheritsTheNearestRow}</td>
 *   </tr>
 *   <tr>
 *     <td>a sibling branch</td>
 *     <td>never sees the other branch's row; falls back to the common ancestor's</td>
 *     <td>{@link #aSiblingNeverSeesTheOtherBranchesRow}</td>
 *   </tr>
 *   <tr>
 *     <td>the shadowing row removed</td>
 *     <td>the parent's meaning comes back</td>
 *     <td>{@link #unshadowingGivesTheParentsMeaningBack}</td>
 *   </tr>
 *   <tr>
 *     <td rowspan="4">{@code evalAt}</td>
 *     <td>target names no machine</td>
 *     <td>throws, and the caller's perspective is still restored</td>
 *     <td>{@link #evalAtRestoresWhenTheTargetNamesNoMachine}</td>
 *   </tr>
 *   <tr>
 *     <td>relative target</td>
 *     <td>folds against the caller's machine, as {@code move} does</td>
 *     <td>{@link #evalAtFoldsARelativeTargetAgainstTheCaller}</td>
 *   </tr>
 *   <tr>
 *     <td>the body throws</td>
 *     <td>the caller's perspective is restored anyway</td>
 *     <td>{@link #evalAtRestoresWhenTheBodyThrows}</td>
 *   </tr>
 *   <tr>
 *     <td>nesting</td>
 *     <td>restores LIFO, one frame per scope</td>
 *     <td>{@link #nestedEvalAtRestoresInOrder}</td>
 *   </tr>
 * </table>
 *
 * <p>
 * TWO THINGS THE TABLE DELIBERATELY DOES NOT CLAIM. <b>Data is not isolated</b>: the loop peer is this VM, so the
 * shipped program shares the machine tree, its memory and its spaces — the boundary scopes THREAD state (perspective,
 * arg frames, thread object), never the data. And <b>diagnostics cross</b>: {@code ExecutionStack} is left alone so a
 * trace can span a move; only the semantic state is scoped. The wire half of the boundary (a move over a socket cannot re-home the
 * caller, because the far side is another VM) is asserted in the live-wire harness, not here.
 */
public class MoveBoundariesTest extends AbstractMetatronTest {

    /**
     * {@code timeout(code, time)} and the time it takes ({@code second::n}) are {@code /m/math}'s.
     */
    @BeforeAll
    public static void importMathInstSet() {
        InstSet.importInstSet(MATH_ISA_TID);
    }

    /**
     * The client half of the crossing rule needs a peer; the loops below connect the identity client at the root. Tests
     * that need the REFUSAL use origins this never connects.
     */
    @BeforeEach
    void connect() {
        Network.Helper.connect(Machine.current().network(), f("loop://self"));
    }

    @AfterEach
    void unconnect() {
        Machine.current().network().drop(f("loop://self"));
    }

    // ======================== the crossing rule ========================

    /**
     * NEGATIVE HALF: a target with a scheme but NO HOST names no service. It is still a machine change, so the nomadic
     * extractor cuts the chain there (Law.nomadic, Marko 2026-11-24: code is never compiled past one), but the cut is
     * HERE, never a shipment: its local path moves the thread, and the move dies by address, as the bare move did.
     */
    @Test
    void aSchemeWithNoHostIsCutHereAndFailsByAddress() {
        final Code parsed = ObjmtronSerializer.parse("5.move(<loop:a>).plus(1)");
        final var rewritten = parsed.rewrite().tryToInst();
        final Inst cut = rewritten.insts().getLast();
        assertEquals(CUT_INST_TID, cut.tid().basePath(), "a machine change is cut: " + rewritten);
        assertEquals(f("loop:a"), cut.arg(0).uriValue(), "the cut keeps the target: " + rewritten);
        final Obj answer = parsed.apply(noobj());
        assertTrue(answer.isFail(), "and it fails by address instead of shipping: " + answer);
    }

    /**
     * A HOST-LESS MOVE IS NOT A BOUNDARY: it re-homes THIS thread and it persists past the expression. That is the
     * state a boundary ISOLATES (where the other half keeps it), which is why the distinction is worth a test at all.
     * A move with a tail is the cut, which moves the thread as the move does and runs the tail where it was received; a
     * timeout's code runs on the caller's thread, so a move in it persists once the code answers in time. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.move(<~::persist::>)                                          % 5",
            "5.move(<~::persist::>).plus(1)                                  % 6",
            "5.move(<~::persist::>).plus(1).mult(2)                          % 12",
            "5.timeout(move(<~::persist::>).plus(1),second::2.0)             % 6",
            "5.timeout(move(<~::persist::>).plus(1).mult(2),second::2.0)     % 12",
    }, delimiter = '%')
    void aHostlessMoveRehomesAndPersists(final String mtron, final int answer) {
        final Machine before = Machine.current();
        Machine.current().push(f("~::persist::"));
        Machine.current(before);
        try {
            assertEquals(jnt(answer), Machine.evaluate(mtron.trim()));
            assertEquals(f("::persist::"), Machine.current().vid().resolve(),
                    "a host-less move leaves the calling thread re-homed");
        } finally {
            Machine.current().pop();
            Machine.current(before);
        }
    }

    /**
     * A MOVE'S TAIL SHIPS TYPED (Marko, 2026-12-02: "type the post-parse code::T instructions, just don't rewrite
     * them"). The machine a move is received at compiles the tail, and reads its lhs type off the objs it is handed, so a stream
     * the chain emptied before the move typed nothing there: a sum of reals or of recs folded the int overload's 0. The
     * tail of a chain grounded in its seed now states the types this machine resolved, and its sum folds its own seed,
     * at a machine of this server's tree and at a connected peer alike. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "{1.5,2.5}.move(<~::persist::>).sum()                        % 4.0",
            "{1.5,2.5}.is(gt(5.0)).move(<~::persist::>).sum()            % 0.0",
            "{1.5,2.5}.is(gt(2.0)).move(<~::persist::>).plus(1.0).sum()  % 3.5",
            "{[a=>1],[b=>2]}.is(false).move(<~::persist::>).sum()        % [=>]",
            "{1,2}.is(gt(5)).move(<~::persist::>).sum()                  % 0",
            "{1.5,2.5}.is(gt(5.0)).move(<loop://self>).sum()        % 0.0",
    }, delimiter = '%')
    void aMovesTailShipsTyped(final String mtron, final String answer) {
        final Machine before = Machine.current();
        Machine.current().push(f("~::persist::"));
        Machine.current(before);
        try {
            checkEquality(LOG, ObjmtronSerializer.parse(answer.trim()), Machine.evaluate(mtron.trim()), true);
        } finally {
            Machine.current(before);
            Machine.Helper.evalAt(f("::persist::"), () -> Machine.current().pop());
        }
    }

    /**
     * EXPLAIN AND PROFILE ARE THE RETURN HOME (Marko, 2026-11-24): the stretch a machine change cuts off ends before
     * them, so an explain runs nothing (no machine is pushed, no move is made) and a profile times each run from where
     * the expression began. Either way the caller ends where it stood. Each row: the expression.
     */
    @ParameterizedTest
    @CsvSource({
            "5.move(<~::persist::>).plus(1).explain()",
            "5.push(<~::rehome::>).plus(1).explain()",
            "5.move(<~::persist::>).plus(1).profile()",
    })
    void explainAndProfileAreTheReturnHome(final String mtron) {
        final Machine before = Machine.current();
        Machine.current().push(f("~::persist::"));
        Machine.current(before);
        try {
            final Obj answer = Machine.evaluate(mtron.trim());
            assertFalse(answer.isFail(), "analyzed at home: " + answer);
            assertEquals(before.vid().resolve(), Machine.current().vid().resolve(), "the caller ends where it stood");
        } finally {
            Machine.current(before);
            Machine.Helper.evalAt(f("::persist::"), () -> Machine.current().pop());
        }
    }

    /**
     * A SPAN WALKS UP A TREE OF MACHINES AND A POINT MULTIPLIES (Marko, 2026-11-24): from /traversal/up/top,
     * {@code {2}move(<~::..>)} is received two levels up, each step resolved from where the last one was received, and a point is
     * the value's, so a fold in the tail counts it. Each row: the expression % its answer % where the caller is received.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.{2}move(<~::..>).plus(1)     % 6    % <::traversal::>",
            "5.move{3}(<~::..>).plus(1)     % {3}6 % <::traversal::up::>",
            "5.move{3}(<~::..>).count()     % 3    % <::traversal::up::>",
            "5.{2}move{3}(<~::..>).plus(1)  % {3}6 % <::traversal::>",
    }, delimiter = '%')
    void aSpanTraversalsAndAPointMultiplies(final String mtron, final String answer, final String received) {
        final Machine before = Machine.current();
        Machine.current().push(f("~::traversal::"));
        Machine.current().push(f("~::up::"));
        Machine.current().push(f("~::top::"));
        try {
            assertEquals(ObjmtronSerializer.parse(answer.trim()), Machine.evaluate(mtron.trim()));
            assertEquals(f(received.trim()), Machine.current().vid().resolve(), "the traversal is received where its span says");
        } finally {
            Machine.current(before);
            for (final String frame : new String[]{"::traversal::up::top::", "::traversal::up::", "::traversal::"})
                Machine.Helper.evalAt(f(frame), () -> Machine.current().pop());
        }
    }

    /**
     * POSITIVE HALF, the control: with a peer connected at the origin, the same host-bearing move ships and answers.
     */
    @Test
    void aConnectedOriginShips() {
        assertEquals(jnt(6), Machine.evaluate("5.move(<loop://self>).plus(1)"));
    }

    // ======================== the refusal ========================

    /**
     * REFUSAL, for every structure that can cross: an unconnected origin, an unbound NAME (no scheme, so nothing is even
     * connectable), and space schemes ({@code maria:}, {@code docker:}). A space scheme has a host, so the
     * extractor cuts for it — and the point of the row is that the guard then refuses rather than letting the tail
     * evaluate locally and call it a shipment.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.move(<loop://nobody/a>).plus(1)   % loop://nobody",
            "5.move(<//nobody/a>).plus(1)        % //nobody",
            "1.move(<maria://h>).plus(1)         % maria://h",
            "1.move(<mqtt://h>).plus(1)          % mqtt://h",
            "1.move(<docker://h>).plus(1)        % docker://h",
    }, delimiter = '%')
    void aCrossingMoveWithoutAConnectIsRefused(final String code, final String origin) {
        final Obj answer = Machine.evaluate(code);
        assertTrue(answer.isFail(), "a crossing move with no peer must fail, never answer locally: " + answer);
        assertTrue(answer.asFail().message().contains("no peer is connected"),
                "the refusal says what is missing: " + answer.asFail().message());
        assertTrue(answer.asFail().message().contains(origin),
                "and it names the origin it could not reach: " + answer.asFail().message());
    }

    /**
     * THE REFUSAL NAMES WHERE THE DIAL LIVES. The root connected the peer; a frame that did not is refused — and the
     * message says so, because "not reachable from /a" alone cannot be told apart from "nobody connected it anywhere".
     * That ambiguity is what made the loop client's first live failure read like a network fault.
     */
    @Test
    void theRefusalNamesTheLevelThatHoldsTheConnect() {
        final Machine root = Machine.root();
        final Machine child = root.push(f("~::noreach::"));
        Machine.current(root);
        try {
            final Obj answer = Machine.Helper.evalAt(f("::noreach::"),
                    () -> Machine.evaluate("5.move(<loop://self>).plus(1)"));
            assertTrue(answer.isFail(), "a crossing move from a frame that connected nothing must fail: " + answer);
            final String message = answer.asFail().message();
            assertTrue(message.contains("no peer is connected"), "the refusal says what is missing: " + message);
            assertTrue(message.contains("connected at"), "and names the level that holds the connect: " + message);
        } finally {
            Machine.current(root);
            Machine.Helper.evalAt(f("::noreach::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    // ======================== the boundary ========================

    /**
     * PERSPECTIVE: the caller is not re-homed by a crossing move, however far the tail wanders. The arrival frame is
     * minted here so the assertion has teeth — move to the root and the caller looks right even when the boundary leaks,
     * because it was standing there already.
     */
    @Test
    void aMoveDoesNotRehomeTheCaller() {
        final Machine before = Machine.current();
        Machine.current().push(f("~::hopland::"));
        Machine.current(before);
        try {
            assertEquals(jnt(6), Machine.evaluate("5.move(<loop://self::hopland::>).plus(1)"));
            assertEquals(before.vid(), Machine.current().vid(), "the caller is where it stood");
        } finally {
            Machine.current().move(f("::hopland::")).pop();
            Machine.current(before);
        }
    }

    /**
     * ARG FRAMES: a binding pushed on the caller's {@code +/#} stack is invisible to the far side, and the far side's
     * stack is a DIFFERENT object (restored by reference), so nothing it binds can come back. This is the half a wire
     * peer gets for free and the loop peer has to scope by hand.
     */
    @Test
    void aMoveDoesNotCarryTheCallersArgFrames() {
        final var callerFrames = Memory.argStack();
        // TWO LAYERS, as a body written in mtron pushes them: its args, and its lhs and args above them. A read traversals
        // both, innermost first, so the binding below the top layer is found.
        Memory.argStack().push(rec(uri("hopvar"), jnt(11)));
        Memory.argStack().push(rec(uri("inflight"), jnt(1)));
        try {
            assertEquals(jnt(11), Memory.argStack().read(f("hopvar")), "the caller sees its own frame");
            final AtomicReference<Obj> seenFarSide = new AtomicReference<>();
            final AtomicReference<Object> framesFarSide = new AtomicReference<>();
            Network.Helper.boundary(Machine.root(), () -> {
                framesFarSide.set(Memory.argStack());
                seenFarSide.set(Memory.argStack().read(f("hopvar")));
                return noobj();
            });
            assertTrue(seenFarSide.get().isNoObj(), "the far side does not see the caller's arg frame: " + seenFarSide.get());
            assertFalse(callerFrames == framesFarSide.get(), "the far side runs on its own frames");
            assertEquals(jnt(11), Memory.argStack().read(f("hopvar")), "and the caller's frame is back, whole");
        } finally {
            Memory.argStack().pop();
            Memory.argStack().pop();
        }
    }

    /**
     * THREAD OBJECT: a far side with no process of its own still has no thread object — it is not "inside" whatever the
     * caller was executing.
     */
    @Test
    void aMoveDoesNotCarryTheCallersThread() {
        final AtomicReference<Object> farSide = new AtomicReference<>();
        Network.Helper.boundary(Machine.root(), () -> {
            farSide.set(BootLoader.CURRENT_THREAD.get());
            return noobj();
        });
        assertNull(farSide.get(), "the far side is inside no thread object");
    }

    /**
     * THE WIRE HALF. A move over a socket cannot re-home the caller for the plainest reason: the far side is another VM on another
     * thread, so nothing it does to ITS perspective is visible here. Proving it needs a socket, which is the live-wire
     * harness's job ({@code NetworkWireScriptTest}); it is registered here so the table is not silently missing a row.
     */
    @Test
    @Disabled("needs a live socket: belongs in the wire harness (NetworkWireScriptTest)")
    void aWireMoveDoesNotRehomeTheCaller() {
        assertEquals(jnt(6), Machine.evaluate("5.move(<ws://localhost:8555/mtron>).plus(1)"));
    }

    // ======================== the name table that decides ========================

    /** Every {@code label=>origin} row of a table, as bare labels. */
    private static Set<String> labels(final Rec rows) {
        return rows.jvm().keySet().stream()
                .filter(Obj::isUri)
                .map(key -> key.uriValue().toString())
                .collect(Collectors.toSet());
    }

    /**
     * A NAMED HOST KEEPS ITS MACHINE PART: the name is replaced by the origin it denotes and everything after it rides,
     * the machine part included, so {@code //mp::a::} names the machine {@code ::a::} at that origin, as the written-out
     * twin does. Each row: the written form % what it aligns to.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "//mp/x         % loop://named/x",
            "//mp::a::      % loop://named::a::",
            "//mp::a::/x    % loop://named::a::/x",
            "//mp::a::b::   % loop://named::a::b::",
    }, delimiter = '%')
    void testANamedHostKeepsItsMachinePart(final String writtenForm, final String aligned) {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("mp"), f("loop://named"));
        try {
            assertEquals(f(aligned.trim()), root.network().alignPrefix(f(writtenForm.trim())));
        } finally {
            root.network().unregisterPrefix(f("mp"));
        }
    }

    /**
     * SHADOW, NEVER OVERWRITE: the child's row wins where it stands, and the root's row is still the root's.
     */
    @Test
    void aChildsRowShadowsTheRoots() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("sh"), f("loop://rooted"));
        final Machine child = Machine.current().push(f("~::shadow::"));
        Machine.current(root);
        try {
            child.network().registerPrefix(f("sh"), f("loop://shadowed"));
            assertEquals("loop://rooted/sh", root.network().alignPrefix(f("//sh/sh")).toString());
            assertEquals("loop://shadowed/sh", child.network().alignPrefix(f("//sh/sh")).toString());
            assertTrue(labels(root.network().prefixes()).contains("sh"), "the root keeps its row: " + root.network().prefixes());
            assertTrue(labels(child.network().prefixes()).contains("sh"), "the child has its own: " + child.network().prefixes());
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("sh"));
        }
    }

    /**
     * THE CHAIN INHERITS: a frame below the declaring machine resolves the nearest row on its ancestor path.
     */
    @Test
    void aDescendantInheritsTheNearestRow() {
        final Machine root = Machine.root();
        final Machine child = Machine.current().push(f("~::chain::"));
        child.network().registerPrefix(f("na"), f("loop://chained"));
        Machine.current(root);
        try {
            final Machine leaf = Machine.Helper.evalAt(f("::chain::"), () -> Machine.current().push(f("~::deep::")));
            Machine.current(root);
            assertEquals("loop://chained/na", leaf.network().alignPrefix(f("//na/na")).toString());
        } finally {
            Machine.current(root);
            Machine.Helper.evalAt(f("::chain::deep::"), () -> Machine.current().pop());
            child.network().unregisterPrefix(f("na"));
            Machine.current(root);
        }
    }

    /**
     * SIBLINGS ARE ISOLATED: the traversal is upward, so a row declared in one branch is invisible to another, which falls
     * back to the nearest COMMON ancestor (here, the root).
     */
    @Test
    void aSiblingNeverSeesTheOtherBranchesRow() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("si"), f("loop://common"));
        final Machine left = Machine.current().push(f("~::left::"));
        left.network().registerPrefix(f("si"), f("loop://leftonly"));
        Machine.current(root);
        final Machine right = Machine.current().push(f("~::right::"));
        Machine.current(root);
        try {
            assertEquals("loop://leftonly/left", left.network().alignPrefix(f("//si/left")).toString());
            assertEquals("loop://common/right", right.network().alignPrefix(f("//si/right")).toString(),
                    "the sibling sees the common ancestor's row, never the other branch's");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("si"));
        }
    }

    /**
     * UNSHADOWING GIVES THE PARENT'S MEANING BACK — the deletion side is per-level, like the declaration.
     */
    @Test
    void unshadowingGivesTheParentsMeaningBack() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("un"), f("loop://parent"));
        final Machine child = Machine.current().push(f("~::unshadow::"));
        Machine.current(root);
        try {
            child.network().registerPrefix(f("un"), f("loop://childdo"));
            assertEquals("loop://childdo/un", child.network().alignPrefix(f("//un/un")).toString());
            child.network().unregisterPrefix(f("un"));
            assertEquals("loop://parent/un", child.network().alignPrefix(f("//un/un")).toString(),
                    "with its own row gone, the frame inherits again");
            assertEquals("loop://parent/un", root.network().alignPrefix(f("//un/un")).toString(),
                    "and the parent's row was never touched");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("un"));
        }
    }

    /**
     * THE VIEW, NOT THE STORAGE. A frame sees its own rows AND every ancestor's, nearest winning — the question the
     * console session asked, where {@code //ginger} resolved in a pushed frame while {@code *~::net/prefix} printed
     * nothing. {@code prefixes()} stays the frame's own rows; {@code Component.Prefix.Helper.effectivePrefixes} is the vocabulary it has.
     */
    @Test
    void theEffectiveViewMergesTheAncestorChain() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("ev"), f("loop://effectiveparent"));
        final Machine child = Machine.current().push(f("~::effectiveview::"));
        child.network().registerPrefix(f("cv"), f("loop://effectivechild"));
        Machine.current(root);
        try {
            assertEquals(Set.of("ev", "cv"), labels(Component.Prefix.Helper.effectivePrefixes(child.network())),
                    "the frame sees its own row and the ancestor's");
            assertEquals(Set.of("ev"), labels(Component.Prefix.Helper.effectivePrefixes(root.network())),
                    "the root sees only the row it declares");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("ev"));
            Machine.Helper.evalAt(f("::effectiveview::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * NEAREST WINS, in the view as in resolution: the same label shadowed by a frame means the frame's origin there.
     */
    @Test
    void theEffectiveViewShadowsNearestFirst() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("nv"), f("loop://viewparent"));
        final Machine child = Machine.current().push(f("~::viewshadow::"));
        child.network().registerPrefix(f("nv"), f("loop://viewchild"));
        Machine.current(root);
        try {
            assertEquals(f("loop://viewchild"), Component.Prefix.Helper.effectivePrefix(child.network(), f("nv")).uriValue(),
                    "the frame's own row is the meaning it sees");
            assertEquals(f("loop://viewparent"), Component.Prefix.Helper.effectivePrefix(root.network(), f("nv")).uriValue(),
                    "the root is untouched");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("nv"));
            Machine.Helper.evalAt(f("::viewshadow::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * The view follows an unshadowed row back to the parent's meaning — the view has no state of its own.
     */
    @Test
    void theEffectiveViewFollowsAnUnshadowedRow() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("uv"), f("loop://viewback"));
        final Machine child = Machine.current().push(f("~::viewunshadow::"));
        child.network().registerPrefix(f("uv"), f("loop://viewgone"));
        Machine.current(root);
        try {
            child.network().unregisterPrefix(f("uv"));
            assertEquals(f("loop://viewback"), Component.Prefix.Helper.effectivePrefix(child.network(), f("uv")).uriValue(),
                    "with its row gone the frame sees the ancestor's meaning again");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("uv"));
            Machine.Helper.evalAt(f("::viewunshadow::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * THE ANTI-DRIFT ROW: every row the view shows must be the origin resolution actually reaches for that label.
     * The view and the lookup traversal the same chain; this is what keeps them one traversal rather than two.
     */
    @Test
    void theEffectiveViewAgreesWithResolution() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("av"), f("loop://viewagrees"));
        final Machine child = Machine.current().push(f("~::viewagrees::"));
        child.network().registerPrefix(f("bv"), f("loop://viewals"));
        Machine.current(root);
        try {
            Component.Prefix.Helper.effectivePrefixes(child.network()).jvm().forEach((label, origin) -> {
                final String name = label.uriValue().toString();
                assertEquals(origin.uriValue().origin(),
                        child.network().alignPrefix(f("//" + name + "/p")).origin(),
                        "the view's row for " + name + " is the origin resolution reaches");
            });
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("av"));
            Machine.Helper.evalAt(f("::viewagrees::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * THE CONSOLE QUESTION, and the exact demo: the root declares a name, and a pushed frame reads
     * {@code *~::net/prefix} — the access point answers every row the frame SEES, shadowing included, even though the frame
     * itself declares nothing (the Java accessor {@code prefixes()} still answers its OWN rows).
     */
    @Test
    void theAccessPointShowsWhatAFrameSees() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("ginger"), f("loop://ginger.local:8555"));
        final Machine child = Machine.current().push(f("~::seesnames::"));
        Machine.current(root);
        try {
            final Obj seen = Machine.Helper.evalAt(f("::seesnames::"), () -> Machine.read(f("~::net/prefix")));
            assertTrue(seen.isRec(), "the access point answers the frame's vocabulary: " + seen);
            assertEquals(Set.of("//ginger"), labels(seen.asRec()), "the ancestor's row, marked for display: " + seen);
            assertTrue(child.network().prefixes().jvm().isEmpty(), "while the frame still DECLARES nothing");
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("ginger"));
            Machine.Helper.evalAt(f("::seesnames::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    /**
     * READ-THEN-WRITE IS A NO-OP. The access point shows the merged view, so a table written straight back carries the
     * ancestor's rows too — they are dropped, because keeping one would copy an ancestor's declaration into this level
     * and shadow it from then on. A row the frame genuinely declares survives the same round trip.
     */
    @Test
    void writingTheSeenTableBackCopiesNothing() {
        final Machine root = Machine.root();
        root.network().registerPrefix(f("rtg"), f("loop://roundtrip"));
        final Machine child = Machine.current().push(f("~::roundtrip::"));
        Machine.current(root);
        try {
            // 1. an untouched frame: writing back what it sees stores nothing
            final Obj seen = Machine.Helper.evalAt(f("::roundtrip::"), () -> Machine.read(f("~::net/prefix")));
            Machine.Helper.evalAt(f("::roundtrip::"), () -> Machine.write(f("~::net/prefix"), seen));
            assertTrue(child.network().prefixes().jvm().isEmpty(),
                    "the inherited row was not copied in: " + child.network().prefixes());
            // 2. after a declaration: the frame's own row survives, the inherited one still does not
            Machine.Helper.evalAt(f("::roundtrip::"),
                    () -> Machine.current().network().registerPrefix(f("new"), f("loop://fresh")));
            final Obj withNew = Machine.Helper.evalAt(f("::roundtrip::"), () -> Machine.read(f("~::net/prefix")));
            Machine.Helper.evalAt(f("::roundtrip::"), () -> Machine.write(f("~::net/prefix"), withNew));
            assertEquals(Set.of("new"), labels(child.network().prefixes()),
                    "the declared row is re-stored, the inherited one is not: " + child.network().prefixes());
        } finally {
            Machine.current(root);
            root.network().unregisterPrefix(f("rtg"));
            Machine.Helper.evalAt(f("::roundtrip::"), () -> Machine.current().pop());
            Machine.current(root);
        }
    }

    // ======================== evalAt, the scoped perspective ========================

    @Test
    void evalAtRestoresWhenTheTargetNamesNoMachine() {
        final Machine before = Machine.current();
        assertThrows(MTronException.class, () -> Machine.Helper.evalAt(f("::no::such::machine::"), () -> noobj()));
        assertEquals(before.vid(), Machine.current().vid(), "a failed resolution must not move the caller");
    }

    @Test
    void evalAtFoldsARelativeTargetAgainstTheCaller() {
        final Machine before = Machine.current();
        Machine.current().push(f("~::folded::"));
        Machine.current(before);
        try {
            final AtomicReference<fURI> inside = new AtomicReference<>();
            Machine.Helper.evalAt(f("~::folded::"), () -> {
                inside.set(Machine.current().vid().resolve());
                return noobj();
            });
            assertEquals(f("::folded::"), inside.get(), "a relative target folds against the caller, like move");
        } finally {
            Machine.Helper.evalAt(f("::folded::"), () -> Machine.current().pop());
            Machine.current(before);
        }
    }

    @Test
    void evalAtRestoresWhenTheBodyThrows() {
        final Machine before = Machine.current();
        Machine.current().push(f("~::throwing::"));
        Machine.current(before);
        try {
            assertThrows(IllegalStateException.class, () -> Machine.Helper.evalAt(f("::throwing::"), () -> {
                throw new IllegalStateException("boom");
            }));
            assertEquals(before.vid(), Machine.current().vid(), "the finally still restores");
        } finally {
            Machine.Helper.evalAt(f("::throwing::"), () -> Machine.current().pop());
            Machine.current(before);
        }
    }

    @Test
    void nestedEvalAtRestoresInOrder() {
        final Machine before = Machine.current();
        Machine.current().push(f("~::outer::"));
        Machine.current().push(f("~::inner::"));
        Machine.current(before);
        try {
            final AtomicReference<fURI> afterInner = new AtomicReference<>();
            Machine.Helper.evalAt(f("::outer::"), () -> {
                Machine.Helper.evalAt(f("::outer::inner::"), () -> noobj());
                afterInner.set(Machine.current().vid().resolve());
                return noobj();
            });
            assertEquals(f("::outer::"), afterInner.get(), "the inner scope restores the outer, not the root");
            assertEquals(before.vid(), Machine.current().vid(), "and the outer restores the caller");
        } finally {
            Machine.Helper.evalAt(f("::outer::inner::"), () -> Machine.current().pop());
            Machine.Helper.evalAt(f("::outer::"), () -> Machine.current().pop());
            Machine.current(before);
        }
    }
}
