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

package studio.phaseshift.metatron.furi.q;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class QProcIntegrationTest extends AbstractMetatronTest {

    private Space space;
    private static final fURI BASE = f("/t/qc");

    @BeforeEach
    public void setup() {
        space = memSpace.of(BASE.extend("#"), f("::mem/space/qc"));
        space.addQ(QCollection.constQ());
        space.addQ(QCollection.typeQ());
        space.addQ(QCollection.incrQ());
        space.addQ(QCollection.mintQ());
        space.addQ(QCollection.mimeQ());
    }

    // ================================================================
    // constQ — parameterized: blocks mutation of constant URIs
    // ================================================================

    @Training.SkipTraining(
            reason =
                    "the subject is a space's constq write policy: the assertion is that a seeded mutation is BLOCKED and the original value survives, not a value an expression yields")
    @ParameterizedTest(name = "[{index}] {3}")
    @CsvSource(
            value = {
                "/c1 % \"immutable\" % \"mutated\" % blocks overwrite after constQ",
                "/c2 % \"first\"     % \"second\"  % preserves initial value",
            },
            delimiter = '%')
    void testConstQ(final String uri, final String initial, final String mutate, final String desc) {
        final fURI target = f(BASE + uri);
        final Obj initialObj = ObjmtronSerializer.parse(initial);

        // Seed initial data directly (bypass qlessWrite)
        space.directWriter().apply(target, initialObj);
        checkEquality(LOG, initialObj, Space.Helper.detach(space.read(target)), true);

        // Register as constant (preWrite stores URI, qlessWrite blocks this write)
        space.write(f(BASE + uri + "?constq"), str("ignored"));

        // Attempt overwrite — qlessWrite returns fail
        final Obj blocked = space.write(target, ObjmtronSerializer.parse(mutate));
        assertTrue(blocked.isFail(), desc + ": mutation should be blocked");

        // Value must remain unchanged
        checkEquality(LOG, initialObj, Space.Helper.detach(space.read(target)), true);
    }

    /**
     * A LIFT KEEPS THE DATA (2026-12-24): {@code ?constq -> noobj} answers noobj, and a pre_write's noobj ends the write,
     * so the layer never writes noobj at the address the constant is kept at. The value stays, and takes a write once it
     * is free.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/t/qc/l1 -> 7; /t/qc/l1?constq -> true; /t/qc/l1?constq -> noobj                % noobj",
            "/t/qc/l2 -> 7; /t/qc/l2?constq -> true; /t/qc/l2?constq -> noobj; */t/qc/l2      % 7",
            "/t/qc/l3 -> 7; /t/qc/l3?constq -> true; /t/qc/l3?constq -> noobj; /t/qc/l3 -> 8  % 8",
    })
    void testConstQLiftKeepsTheData(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    // ================================================================
    // typeQ — parameterized: enforces type constraints on writes
    // ================================================================

    @Training.SkipTraining(
            reason =
                    "the subject is a space's typeq write policy (a write accepted or rejected under a declared type); the expected column is the state read back after the policy, not an evaluation of the input")
    @ParameterizedTest
    @CsvSource(
            value = {
                "/t1 % int::T     % 42                  % false % 42               % int accepted under int::T",
                "/t2 % int::T     % \"hi\"              % true  % {0}              % str rejected under int::T",
                "/t3 % str::T     % \"hi\"              % false % \"hi\"           % str accepted under str::T",
                "/t4 % str::T     % 99                  % true  % {0}              % int rejected under str::T",
                "/t5 % bool::T    % true                % false % true             % bool accepted under bool::T",
                "/t6 % bool::T    % 1                   % true  % {0}              % int rejected under bool::T",
                "/t7 % bool::T    % {true,false}        % true  % {0}              % bool{2} rejected under bool::T",
                "/t8 % bool{2}::T % {true,false}        % false % {true,false}     % bool{2} accepted under bool::T",
            },
            delimiter = '%')
    void testTypeQ(
            final String uri,
            final String typeConstraint,
            final String writeVal,
            final boolean expectFail,
            final String expectedRead,
            final String desc) {
        final fURI target = f(BASE + uri);

        // Declare type constraint (preWrite holds the address's data to it, then declares it)
        assertFalse(
                space.write(f(BASE + uri + "?typeq"), ObjmtronSerializer.parse(typeConstraint))
                        .isFail(),
                desc + ": the declaration is refused");

        // Write data — qlessWrite checks type, accepts or rejects
        final Obj dataObj = ObjmtronSerializer.parse(writeVal);
        try {
            final Obj writeResult = space.write(target, dataObj);

            if (expectFail) {
                assertTrue(writeResult.isFail(), desc + ": write should be rejected");
            } else {
                assertFalse(writeResult.isFail(), desc + ": write should succeed");
                checkEquality(
                        LOG, ObjmtronSerializer.parse(expectedRead), Space.Helper.detach(space.read(target)), true);
            }
        } catch (final Exception e) {
            assertTrue(expectFail, "expected an exception");
        }
    }

    // ================================================================
    // mimeQ — parameterized: MIME serialization on postRead
    // ================================================================

    @Training.SkipTraining(
            reason =
                    "the subject is a space's mimeq SERIALIZATION round trip: the input is a value written to a uri and the assertion re-parses the MIME output, not that the input evaluates to the expected column")
    @ParameterizedTest
    @CsvSource(
            value = {
                // "/m1 % text/plain        % \"hello\"    % str serialized as plain text",
                // "/m2 % text/plain        % 42           % jnt serialized as plain text",
                // "/m3 % text/plain        % true         % bool serialized as plain text",
                // "/m4 % application/json  % \"hello\"    % str serialized as JSON",
                "/m5 % application/json  % 42           % jnt serialized as JSON",
                "/m6 % application/json  % true         % bool serialized as JSON",
                "/m7 % application/json  % [a=>1,b=>2]  % rec serialized as JSON",
                "/m8 % application/x-mtron % \"hello\"    % str serialized as mtron",
                "/m9 % application/x-mtron % 42           % jnt serialized as mtron",
                "/m10 % application/x-mtron % true        % bool serialized as mtron",
            },
            delimiter = '%')
    void testMimeQ(final String uri, final String contentType, final String writeExpr, final String desc) {
        final MIME.MIMEType expectedContentType = MIME.MIMEType.of(contentType);
        final Obj mtronObj = ObjmtronSerializer.parse(writeExpr);
        assertEquals(mtronObj, space.write(f(BASE + uri), mtronObj));
        assertEquals(mtronObj, Space.Helper.detach(space.read(f(BASE + uri))));
        assertFalse(mtronObj.isNoObj());
        final Obj result = space.read(f(BASE + uri + "?mimeq=" + contentType));
        assertNotEquals(noobj(), result, desc + ": mimeQ should produce a result");
        assertTrue(result.isStr(), desc + ": mimeQ output should be a string");
        assertNotNull(result.strValue(), desc + ": mimeQ output should have content");
        LOG.warn("result post mime conversion: %s", result);
        final Obj reparsed = expectedContentType
                .serializer()
                .inputBytes(ByteBuffer.wrap(result.strValue().getBytes()));
        assertEquals(mtronObj, reparsed);
    }

    // ================================================================
    // incrQ — parameterized: auto-incrementing counter in path
    // ================================================================

    @Training.SkipTraining(
            reason =
                    "the subject is the vid an incrq write MINTS (a path position holding the counter), not a value the input evaluates to")
    @ParameterizedTest(name = "[{index}] {3}")
    @CsvSource(
            value = {
                "i0/_              % 2      % a    % basic-increment counter",
                "i1/counter/_/data % 3      % b    % single-increment counter",
                "i2/idx/_/a/b      % 3      % c    % simple counter",
                "i3/a/b/c/_/d      % 5      % d    % mid-path counter",
            },
            delimiter = '%')
    void testIncrQ(final String uri, final int pattern, final String value, final String desc) {
        final fURI vid = BASE.extend(uri).addQ("incrq");
        final Obj r1 =
                Machine.write(vid, ObjmtronSerializer.parse(value)); // ObjmtronSerializer.parse(value).vid(f(vid));
        LOG.warn("incr %s => %s", vid, r1.vid());
        assertNotNull(r1.vid(), desc + ": should have a VID");
        final int index = BASE.segmentLength() - 1 + pattern;
        assertTrue(
                CommonUtil.isInt(r1.vid().segments(index, "NOT_AN_INT")),
                desc + ": " + r1.vid() + " should contain counter at " + index);

        // Second write produces a different path
        final Obj r2 = ObjmtronSerializer.parse(value).vid(vid);
        assertNotNull(r2.vid(), desc + ": second write should also have VID");
        assertNotEquals(r1.vid(), r2.vid(), desc + ": paths should increment");
    }

    /**
     * ?INCRQ ATTACHES THE ID IT SECURED BY selfVID (QCollection.stamped; Marko, 2026-12-23): a rec given
     * {@code <x/_?incrq>} is then the entry's, read back at its own vid ($vid), and a value written there by {@code ->} is
     * answered by a copy at its address, so a literal a code writes once per run answers each run at its own id. Each row
     * is {@code how the entry is created % a code, $vid the created obj's vid % its answer}.
     */
    @Training.SkipTraining(
            reason =
                    "the first column creates an entry and the second is a code checked after it, so neither column evaluates to the other")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "[n=>7]@</t/qc/given/_?incrq>   % *$vid>>n                                                        % 7",
                    "/t/qc/given/_?incrq -> [n=>7]  % *$vid>>n                                                        % 7",
                    "/t/qc/given/_?incrq -> [n=>7]  % {1,2}.map(/t/qc/twice/_?incrq -> [n=>8]).vid().dedup().count() % 2",
            },
            delimiter = '%')
    void testIncrQAttachesItsIdToTheObjGivenIt(final String created, final String code, final String expected) {
        final Obj entry = ObjmtronSerializer.parse(created).apply();
        checkCodeParseApply(LOG, code.replace("$vid", String.valueOf(entry.vid())), expected);
    }

    /**
     * A REFUSED ?incrq WRITE NAMES NOTHING: a rec given {@code <x/_?incrq>} whose write a guard refuses (?typeq) has no
     * vid after it, since nothing holds an id for it, and nothing is written. ?incrq must never be given back on a vid
     * (Marko, 2026-12-24: "_?incrq is client -write->space qparam. never the other way around"). The declaration is
     * made first, apart from the rec: a rec given a vid is written as the code holding it is parsed.
     */
    @Test
    void testARefusedIncrQWriteNamesNothing() {
        ObjmtronSerializer.parse("/t/qc/typed/+?typeq -> int::T").apply();
        checkCodeParseApply(LOG, "[n=>7]@</t/qc/typed/_?incrq>", "[n=>7]");
        checkCodeParseApply(LOG, "*/t/qc/typed/+", "noobj");
    }

    /**
     * A PROGRAM LITERAL WRITTEN THROUGH AN ?incrq IS STAMPED BY THE WRITE, AS A VALUE READ IS: the literal applied by
     * itself is constructed and written at the address ?incrq secured, so its vid is the entry's, never the ?incrq
     * address.
     */
    @Test
    void testAnIncrQProgramLiteralIsStampedWithItsEntrysAddress() {
        final Obj entry = Machine.parse("[n=>7]@</t/qc/stamped/_?incrq>").apply();
        assertEquals(f("/t/qc/stamped/1"), entry.vid());
        checkCodeParseApply(LOG, "*" + entry.vid() + ">>n", "7");
    }

    @Test
    void testIncrQBroadcastsOnceAtTheNumberedAddress() {
        final List<fURI> broadcasts = new ArrayList<>();
        space.addQ(QProc.Helper.build(f("/test/qproc/writes"), f("writes"))
                .broadcast((vid, obj) -> {
                    broadcasts.add(vid);
                    return noobj();
                })
                .create());
        final Obj stored = Machine.write(BASE.extend("entries/_").addQ("incrq"), str("one event"));
        assertEquals(List.of(stored.vid()), broadcasts);
    }

    // ================================================================
    // mintQ — standalone: UUID vid minting on write
    // ================================================================

    @Test
    public void testMintQ() {
        final fURI target = f(BASE + "/mint?mintq");
        final Obj written = Machine.write(target, str("hello"));
        assertNotEquals(noobj(), written);
        assertNotNull(written.vid());
        assertTrue(
                written.vid().toString().startsWith(BASE + "/mint/"),
                "VID should be under /mint/ with a minted UUID path");
    }

    // ================================================================
    // subq concurrency — standalone: concurrent writes to subscribed patterns
    // ================================================================

    @Test
    public void testSubQConcurrency() {
        space.addQ(QCollection.subQ());
        final int numSubscriptions = 5;

        for (int i = 0; i < numSubscriptions; i++) {
            final String expr = BASE + "/sub" + i + "?subq -> sub::[code=>>>1.to($$/callback/" + i + ")]";
            ObjmtronSerializer.parse(expr).apply();
        }

        for (int i = 0; i < numSubscriptions; i++) for (int j = 0; j < 3; j++) Machine.write(BASE + "/sub" + i, jnt(j));

        CommonUtil.sleepThread(500);

        for (int i = 0; i < numSubscriptions; i++) {
            final Obj sub = Machine.read(BASE + "/sub" + i + "?subq");
            assertNotEquals(noobj(), sub, "subscription " + i + " should still exist");
        }
    }
}
