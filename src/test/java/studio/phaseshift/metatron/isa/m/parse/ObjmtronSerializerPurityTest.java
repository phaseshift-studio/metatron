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

package studio.phaseshift.metatron.isa.m.parse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.web.type.ObjByteBufferSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.CLOSE;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.Tokens.PROC;
import static studio.phaseshift.metatron.Tokens.SEND;
import static studio.phaseshift.metatron.Tokens.SEND_RECV;
import static studio.phaseshift.metatron.Tokens.STATUS;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The contract of the pure mtron serializer: every {@code write(obj)} is legal, complete
 * mtron, and {@code read} brings it back equal to what was written.  This is what makes the
 * output travelable — a database row, an http body, a message between spaces — without loss.
 * A BUILT obj is one exception: what its constructor derived in Java is left out, and the read
 * builds it again from its data ({@link #testABuiltObjTravelsAsItsData}). An empty code is the other: it is written
 * as the unit, id(), and reads back as that instruction, equal to it in the code ring but not as a Java obj
 * ({@link #testAnEmptyCodeIsWrittenAsTheUnitByEveryWriter}).
 * The display side (clipping, indentation, links) is asserted in ObjmtronUISerializerTest.
 */
public class ObjmtronSerializerPurityTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(value = {
            "noobj",
            "bool::true",
            "bool::false",
            "int{42}::7",
            "1",
            "-100",
            "real::2.12",
            "real::1.23456789012345678",        // more than 4 decimals: must survive lossless
            "real::0.30000000000000004",
            "12.25",
            "-12.35",
            "str::'a simple string'",
            "str::\"a single quote ' inside\"",
            "str::'a hundred aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'",
            "str::\"a 'quoted' word with a `backquote`\"",
            "str::'round;trip'",        // a ';' in a quoted str is data, not a statement separator
            "uri::a/b/c",
            "<http://test.uri.com>",
            "<http://test.uri.com?a=b&c=d>",
            "<a b/c>",                          // a space in the uri forces the <...> wrap
            "<+/x>",                            // a leading wildcard must be wrapped
            "<#/multi>",
            "<a.b.c>",                          // a dot must be wrapped
            "uri{2}::a/b",
            "0x0a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f3031323334353637",
            "int::T",
            "real::T",
            "uri::T",
            "{2}int{3}::T",                     // a type that leads with its span
            "lst[{3}int{2}]::T",                // a slot run's span lives in the poly
            "int::T[?>0]",                      // a refinement: the predicate is written with the type
            "[=>]",
            "rec::[a=>b,c=>d]",
            "rec{0}::[a=>b,c=>[c=>d]]",
            "rec::[a=>[b=>[c=>[d=>[e=>[f=>[g=>42]]]]]]]",
            "rec::[k00=>v00,k01=>v01,k02=>v02,k03=>v03,k04=>v04,k05=>v05,k06=>v06,k07=>v07,k08=>v08,k09=>v09,k10=>v10,k11=>v11,k12=>v12,k13=>v13,k14=>v14]",
            "rec::[op=>plus(2).mult(7),n=>3]",  // an inst leaf inside a rec
            "rec::[a=>'x',b=>uri::/p/q,c=>[1,2]]",
            "[,]",
            "[1,2,3,4,5]",
            "[<a>,<b>,<c>,<d>]",
            "[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]",
            "[a,[b,12,'abc'],[a=>b,c=>[c=>d]]]",
            "[a=>b,c=>[c=>d]]",
            "[a=>b,c=>[b=>d]]",
            "[<a>=>b,c=><d>]",
            "start(1).plus(2).mult(7)",         // an expression is read as its result, 21: a bare code with no start is noobj
            "{1,2,3,4,5}",
            "{,}",
            "<>",
            "<{2}>",
            "{3}<{2}>",                         // the obj coefficient before the brackets, the value's point inside
            "/a/a/b{6}",                        // a uri's own point, which the writer brackets: </a/a/b{6}>
            "{2}a/b/c{3}",                      // the obj coefficient before the brackets, the uri's own point inside
            "</a/{{6}a/b,b/c}>",                // a branch that leads with a point
            "{2}</a/{b,c}>",
            "<{{5}http://a.com/a,{4}ws://a.com/a}>",   // a root branch: whole uris summed
            "/a/b/c + /a/c/c/d + {2}/a/a/{3}b.-<",      // a split hands back pointed terms
            "<{2}/a/b>",                        // a value that leads with its span: bare, a leading {2} is the obj coefficient
            "<{2}/m/int{3}>",
            "{3}<{2}/a/b{4}>",                  // an obj coefficient, a span and a point on one uri
            "[<{2}/a/b>,{2}/a/b]",              // one uri spanning 2 beside one counted twice: two different slots
            "{3}5{3}",                          // a value is {point}value{span}: its point before it, its span after it
            "5{3}",
            "{2}2.5{2}",
            "true{2}",
            "\"abc\"{2}",
            "0x0102{2}",
            "[{3}5{3},5{3},{3}5]",              // a span, a point, and both, side by side in one lst's slots
            "{[1,2],[3,4],[5,6]}",
            "{true,false,{1,0},{-100,12.35,-12.35}}"
    }, delimiter = '|')
    public void testWriteIsLegalMtronThatReadsBack(final String expr) {
        final ObjmtronSerializer ser = ObjmtronSerializer.single();
        // THE OBJ IS WHAT READING THE ROW GIVES, the same machine evaluation that brings the written text back.
        // Applying the parse is not that: a type applied to nothing answers noobj, so int::T round-tripped noobj and
        // tested nothing. A row that names something must not evaluate to nothing.
        final Obj obj = ser.read(expr);
        assertFalse(obj.isNoObj() && !ObjmtronSerializer.parse(expr).isNoObj(),
                String.format("the row evaluated to noobj, so its round trip tests nothing: %s", expr));
        final String written = ser.write(obj);
        LOG.debug("%s ==> %s", expr, written);

        // the written text is mtron: it parses and it is not a fail
        final Obj parsed = ObjmtronSerializer.parse(written);
        assertFalse(parsed.isFail(), String.format("write produced unparseable output: %s", written));

        // ... and reading it back is lossless, value and type
        final Obj readBack = ser.read(written);
        assertFalse(readBack.isFail(), String.format("read-back failed: %s", written));
        assertEquals(obj, readBack, String.format("round-trip lost data: %s", written));
        assertEquals(obj.type(), readBack.type(), String.format("round-trip changed the type: %s", written));
    }

    /**
     * A TYPE IS WRITTEN WITH ITS SPAN BEFORE IT. Applying a type tests its input, so a type row in the round trip
     * above answers noobj and says nothing about how the type is written: these rows write the parsed type itself.
     * A type is {span}type{point}, and before ::T a leading {n} is the span, so {2}int{3}::T needs no brackets, while
     * a uri VALUE that leads with its span does (<{2}/a/b>: bare, its {2} is the obj coefficient).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "int::T             % int::T",
            "{2}int{3}::T       % {2}int{3}::T",
            "{3}int{2}::T       % {3}int{2}::T",        // the same count, 6, but another type: spans never compress
            "<{2}int{3}>::T     % {2}int{3}::T",        // the bracketed written form reads the same type
            "{2}int::T          % {2}int::T",
            "lst[{3}int{2}]::T  % lst[{3}int{2}]::T",   // a slot run's span lives in the poly, not before the name
            // a type's point trails its name bare, where a uri VALUE's own point is bracketed (</a{2}>)
            "int{*}::T          % int{*}::T",
            "int{2,3}::T        % int{2,3}::T",
            // a name that brackets for itself keeps its point inside, the one place the grammar reads it there
            "<#{*}>::T          % <#{*}>::T",
            "<a/{b,c}{3}>::T    % <a/{b,c}{3}>::T",
            // so does a name with a query: after it, a trailing {3} would read as the query value's point
            "person{3}?role=admin::T % <person{3}?role=admin>::T",
    }, delimiter = '%')
    public void testATypeIsWrittenWithItsSpanBeforeIt(final String expr, final String expected) {
        final Obj type = ObjmtronSerializer.parse(expr);
        assertTrue(type.isType(), String.format("not a type: %s", type));
        final String written = ObjmtronSerializer.single().write(type);
        LOG.debug("%s ==> %s", expr, written);
        assertEquals(expected, written);
        assertEquals(type, ObjmtronSerializer.parse(written), String.format("the written form reads another type: %s", written));
    }

    /**
     * ZERO MEMBERS IS A NOOBJ, not an empty bracket pair. {@code objs} is the one composite whose
     * empty form is not an empty delimited body: {@code MObjs.isNoObj()} is {@code jvm.isEmpty()}, so
     * the root writer already renders it {@code noobj}. A NESTED one used to route through
     * {@code writeObjs}, whose reduce seed is {@code ""} — the {@code a,b} remainder it sliced was
     * empty, so the write threw {@code Range [1, 0) out of bounds for length 0} and any value holding
     * one could not be printed at all. The machine hit exactly that: {@code SwarmProcessor}'s state
     * rec seeds {@code halted => objs0()}, so {@code /sys/processor.toString()} threw, and a test
     * that concatenated the slot into an assertion message died on the message instead of reporting
     * the assertion.
     */
    @Test
    public void testZeroMembersRendersAsNoObjWhereverItSits() {
        final ObjmtronSerializer ser = ObjmtronSerializer.single();
        assertEquals("noobj", ser.write(objs0()), "an empty objs is its own noobj");
        assertEquals("noobj", ser.writeObjs(objs0()), "writeObjs never slices an empty remainder");
        assertEquals("noobj", new String(ObjByteBufferSerializer.singleton().writeObjs(objs0()).array()),
                "and neither does the byte serializer");
        // a rec's CONSTRUCTOR strips noobj values (Rec.Helper.cleanMap), so the empty objs is seeded
        // onto the live map after construction -- which is exactly how SwarmProcessor seeds its own
        // state rec, and how the field reached the writer in the first place
        final Rec inner = rec(mutableMap());
        inner.jvm().put(uri("b"), objs0());
        final Rec outer = rec(mutableMap());
        outer.jvm().put(uri("a"), inner);
        assertEquals("[a=>[b=>noobj]]", ser.write(outer), "a nested empty objs renders as the noobj it is");
        // the display serializer reaches the same text by a different branch (its writeClip has no
        // objs arm at all); the diagnostic render is the one with no markup to strip first
        final String diagnostic = ObjmtronUISerializer.diagnostic().write(outer);
        assertTrue(diagnostic.contains("noobj"), String.format("the display serializer agrees: %s", diagnostic));
        final Rec state = rec(mutableMap());
        state.jvm().put(uri("halted"), objs0());
        assertEquals("[halted=>noobj]", ser.write(state), "and a nested empty objs never throws");
        final Obj readBack = ser.read(ser.write(state));
        assertFalse(readBack.isFail(), "read-back failed");
        assertTrue(readBack.asRec().at(uri("halted")).isNoObj(), "and reads back as noobj");
    }

    /**
     * AN EMPTY CODE IS THE UNIT, id() (Marko, 2026-11-24), and every writer writes it as it writes the unit: here as a
     * rec's value, which the wire reads back with its key kept, where a noobj value is dropped. The rows of
     * {@code ObjmtronSerializerTest.testAnEmptyCodeIsWrittenAsTheUnit} hold it alone, pointed and in the other slots. Its
     * instructions joined to nothing, so the wire wrote nothing at all (a shipped program arrived as
     * {@code reply(,<0x91cc5da9>)}), and the byte serializer sliced the empty chain and threw.
     */
    @Test
    public void testAnEmptyCodeIsWrittenAsTheUnitByEveryWriter() {
        final ObjmtronSerializer ser = ObjmtronSerializer.single();
        final Code empty = code(List.of());
        final Rec holder = rec(uri("program"), empty);
        assertEquals("[program=>/m/inst/id()]", ser.write(holder), "the wire writes it as the unit");
        final Rec back = ser.read(ser.write(holder)).asRec();
        assertEquals(1, back.jvm().size(), "the read keeps its key: " + back);
        checkEquality(LOG, ser.read("[program=>id()]"), back, true);
        assertEquals(ObjmtronUISerializer.diagnostic().write(rec(uri("program"), empty.one())),
                ObjmtronUISerializer.diagnostic().write(holder), "the display draws it as it draws the unit");
        final ObjByteBufferSerializer bytes = ObjByteBufferSerializer.singleton();
        assertEquals(new String(bytes.write(empty.one()).array()), new String(bytes.write(empty).array()),
                "and so does the byte serializer");
        // ITS TEXT READS BACK AS THE UNIT, equal in the ring and not in Java: the instruction id{c}(), where Java built an
        // empty MCode. The byte serializer's unit was </m/inst/id?args>(), which did not parse
        checkEquality(LOG, ObjmtronSerializer.parse("id{3}()"), bytes.read(bytes.write(empty.c(cInt.of(3L)))), true);
        checkEquality(LOG, ObjmtronSerializer.parse("[program=>id()]"), bytes.read(bytes.write(holder)), true);
    }

    /**
     * THE BYTE SERIALIZER WRITES A CODE AS ITS BARE CHAIN, the {@code |[…]|} brackets gone from the grammar (Marko,
     * 2026-11-24), and each instruction's head as the mtron serializer writes it, so the text reads back as the code.
     * It wrote the code's type before the chain and each instruction as {@code <tid>(…)}, and neither parses: the
     * parser reads {@code /m/code::/m/inst/start} as a uri typed {@code /m/code}, and a tid carrying {@code ?args=[…]}
     * does not parse inside the angle brackets. Its arguments keep this serializer's typed values ({@code </m/int>::1}).
     * The strict rows are {@code ObjByteBufferSerializerTest.testAProgramReadsBackAsItself}.
     */
    @Test
    public void testTheByteSerializerWritesACodeWithoutBrackets() {
        final ObjByteBufferSerializer bytes = ObjByteBufferSerializer.singleton();
        final Code program = ObjmtronSerializer.parse("start(1).plus(2)").asCode();
        assertEquals("/m/inst/start(</m/int>::1)./m/inst/plus(</m/int>::2)", new String(bytes.write(program).array()));
        checkEquality(LOG, program, bytes.read(bytes.write(program)), true);
    }

    /**
     * THE MACHINE'S OWN COMPONENTS ARE PRINTABLE. A processor seeds
     * {@code halted => objs0()} onto its state rec, which is an empty objs — the one value the writer
     * could not render (see the zero-members test above), so {@code /sys/processor.toString()} threw
     * {@code Range [1, 0) out of bounds for length 0}. This is the symptom at its source, stated
     * against the live machine rather than a hand-built rec: it is what broke
     * {@code NetworkIdentityTest.testComponentSlotsAreBoundNotDeferred}, whose assertion message
     * concatenated the slot.
     */
    @Test
    public void testTheMachinesProcessorIsPrintable() {
        final Obj processor = Machine.current().atDirect(uri(PROC));
        final String written = ObjmtronSerializer.single().write(processor);
        LOG.debug("the machine's processor => %s", written);
        assertTrue(written.contains("comp=>"),
                String.format("the seeded halted queue is the noobj it is: %s", written));
        final String diagnostic = ObjmtronUISerializer.diagnostic().write(processor);
        assertTrue(diagnostic.contains("comp=>"), String.format("and the display serializer renders it too: %s", diagnostic));
    }

    /**
     * A FAIL'S DIAGNOSTIC TRAVELS. A fail's message is prose — spaces, brackets, colons, a stray {@code @} — and the
     * grammar reads a bracket as an OBJ slot ({@code fail::[<obj>]…}). Written raw, as it used to be, such a message
     * was not mtron at all: the fail left one machine addressed and arrived on the other as a parse error, so a round
     * trip whose answer was a fail could never be matched to its trip (the address was gone, and the trip waited out
     * its deadline). Writing the message as a str — escaped and quoted, exactly what the slot already reads — makes it
     * travel, its vid included.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "inst apply failure: a [value] unable to convert uri::T (at /m/inst/plus)",
            "unable to locate inst-f noobj::T => anchor?block(noobj,/wire/noobj)",
            "a message with a 'single' quote and a \"double\" one",
            "''", // an empty message is still a message
    }, quoteCharacter = '"', emptyValue = "''")
    public void testAFailsMessageTravels(final String message) {
        final Obj failed = fail(MTronException.of(message)).selfVID(f("a3f91c2b"));
        final String written = ObjmtronSerializer.single().write(failed);
        LOG.debug("a fail on the wire => %s", written);
        final Obj readBack = ObjmtronSerializer.single().read(written);
        assertTrue(readBack.isFail(), String.format("a fail must read back as a fail: %s", written));
        assertEquals(f("a3f91c2b"), readBack.vid(), String.format("round-trip lost the vid: %s", written));
        assertEquals(message, readBack.asFail().message(), String.format("round-trip lost the message: %s", written));
    }

    /**
     * A MULTILINE diagnostic too — the str writer switches to triple quotes for it, and the fail slot reads it back.
     */
    @Test
    public void testAMultilineFailMessageTravels() {
        final Obj failed = fail(MTronException.of("unable to determine inst function:\n\t2 => plus?dom=int(a) | [inst]\n\tint::T X=> [a]"));
        final String written = ObjmtronSerializer.single().write(failed);
        LOG.debug("a multiline fail on the wire => %s", written);
        final Obj readBack = ObjmtronSerializer.single().read(written);
        assertEquals(failed.asFail().message(), readBack.<studio.phaseshift.metatron.isa.m.type.Fail>as().message(),
                String.format("round-trip lost the multiline message: %s", written));
    }

    /**
     * A SPECULATIVE READ COSTS THE MACHINE NOTHING. Parsing is how a reader asks "is this text an obj?" — a JSON
     * string value, a docker label, an MQTT discovery field — and the answer is usually no. Every parse fail used to
     * be minted through {@code MFail.fail}, which FILES the fail in the machine's fail space as it mints it, so a
     * machine that had never failed accumulated thousands of frames just from reading payloads. The parser now mints
     * an unfiled fault; a caller that reports it can still address it.
     */
    @Test
    public void testASpeculativeParseCostsTheFailStackNothing() {
        final long before = failStackDepth();
        final Obj first = ObjmtronSerializer.parse("QoS level for MQTT messages of this device");
        final Obj second = ObjmtronSerializer.parse("SSL/TLS key");
        final Obj third = Machine.parse("/etc/ssl/mqtt-client.crt");
        LOG.debug("speculative parses => %s / %s / %s", first, second, third);
        assertTrue(first.isFail() && second.isFail() && third.isFail(), "these are not mtron, so they are faults");
        assertEquals(before, failStackDepth(), "a parse attempt must not file into a fail stack");
    }

    /**
     * every fail filed in this machine: its own stack, and each evaluation's under the computer that ran it
     */
    private static long failStackDepth() {
        return Machine.read(f("~::proc/fail/+")).stream().count()
                + Machine.read(f("~::proc/comp/+/fail/+")).stream().count();
    }

    @Test
    public void testVidTaggedReadsBack() {
        // a vid-tagged value (as one read from space would be) carries its vid out and back
        // (/m is the in-memory space the test boot loads, so the vid is a live address)
        final Obj obj = str("here").vid(f("/m/purity/vid"));
        final String written = ObjmtronSerializer.single().write(obj);
        LOG.debug("vid-tagged => %s", written);
        assertTrue(written.contains("@"), String.format("the vid is not in the output: %s", written));
        final Obj readBack = ObjmtronSerializer.single().read(written);
        assertFalse(readBack.isFail(), String.format("read-back failed: %s", written));
        assertEquals(obj, readBack, String.format("round-trip lost the value: %s", written));
        assertEquals(obj.vid(), readBack.vid(), String.format("round-trip lost the vid: %s", written));
    }

    /**
     * A BUILT OBJ TRAVELS AS ITS DATA. {@code ws_handler}'s constructor derives Java bodies — send, send_recv, the
     * eval/from/to overrides, status, close — that text can name but not carry, and a request for its instset indexes
     * the overrides in one ({@link Client#installInstSet}, as {@code WebSocketRecClient.instset()} does). The writer
     * leaves them out, and reading the text back re-runs the constructor, which derives them again on whichever machine
     * reads it: a client shipped to a peer is rebuilt there instead of arriving with bodies it cannot run, and an
     * instset written as text would keep the next request there from indexing the overrides derived there.
     */
    @Test
    public void testABuiltObjTravelsAsItsData() {
        final Rec built = ObjmtronSerializer.parse("ws_handler::[host=><ws://localhost:8555/mtron>]");
        assertTrue(built.atDirect(uri(STATUS)).isObjInst(), String.format("the constructor derives a status: %s", built));
        Client.installInstSet(built);
        assertTrue(built.atDirect(uri(INSTSET)).isInstSet(), String.format("a request indexes the overrides: %s", built));
        final String written = ObjmtronSerializer.single().write(built);
        LOG.debug("built => %s", written);
        for (final String derived : List.of(SEND, SEND_RECV, INST, INSTSET, STATUS, CLOSE))
            assertFalse(written.contains(derived + "=>"), String.format("%s is derived, not data: %s", derived, written));
        final Rec rebuilt = ObjmtronSerializer.single().read(written).asRec();
        assertEquals(built.tid(), rebuilt.tid(), String.format("the read builds the same type: %s", written));
        assertEquals((Obj) built.atDirect(uri(HOST)), rebuilt.atDirect(uri(HOST)), String.format("the data travels: %s", written));
        assertTrue(rebuilt.atDirect(uri(STATUS)).isObjInst(), String.format("the read derives the status again: %s", rebuilt));
        assertTrue(rebuilt.atDirect(uri(SEND)).isObjInst(), String.format("the read derives send again: %s", rebuilt));
        // a request after the read indexes the overrides the read derived, Java bodies again, so the instset is left out
        // again: one read back from text would have kept the request from indexing them, and been written
        Client.installInstSet(rebuilt);
        assertTrue(rebuilt.atDirect(uri(INSTSET)).isInstSet(), String.format("a request after the read indexes the overrides: %s", rebuilt));
        final String rewritten = ObjmtronSerializer.single().write(rebuilt);
        assertFalse(rewritten.contains(INSTSET + "=>"), String.format("the read's instset is derived: %s", rewritten));
        // a lst of Java instructions is derived too, while a lst with a data member in it, or with none, is data
        final Obj send = built.atDirect(uri(SEND));
        final String lsts = ObjmtronSerializer.single().write(built.at(uri("javas"), lst(send)).at(uri("mixed"), lst(send, jnt(1))).at(uri("none"), lst()));
        assertFalse(lsts.contains("javas=>"), String.format("a lst of Java instructions is derived: %s", lsts));
        assertTrue(lsts.contains("mixed=>"), String.format("a lst with a data member is data: %s", lsts));
        assertTrue(lsts.contains("none=>"), String.format("an empty lst is data: %s", lsts));
        // an instset with nothing in it but its q table is no Java body: a pushed frame keeps the one it starts with
        final Machine frame = Machine.current().push(f("~::purity_instset::"));
        try {
            assertTrue(ObjSerializer.Helper.dataFields(frame).containsKey(uri(INSTSET)),
                    String.format("a frame's empty instset is data: %s", frame.instset()));
        } finally {
            frame.pop();
        }
    }

    /**
     * THE SERIALIZER MAY LOAD FIRST. Building {@link ObjmtronSerializer}'s instance builds objs, and every obj build
     * initializes {@code Obj.Helper}, so a static there that read {@code single()} read it mid-build and kept null for
     * the life of the JVM (a no-VM docs test loaded the serializer first, and every later VM boot in that fork failed in
     * objToString). This JVM loaded both long ago, so a fresh class loader replays the order: the serializer first, then
     * a write through {@code Obj.Helper}.
     */
    @Test
    public void testTheSerializerLoadingFirstLeavesObjToStringWorking() throws Exception {
        final List<URL> urls = new ArrayList<>();
        for (final String entry : System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")).split(File.pathSeparator))
            urls.add(Path.of(entry).toUri().toURL());
        try (final URLClassLoader fresh = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            Class.forName(ObjmtronSerializer.class.getName(), true, fresh);
            final Object kiln = Class.forName(MStr.class.getName(), true, fresh).getMethod("str", String.class).invoke(null, "kiln");
            final Class<?> obj = Class.forName(Obj.class.getName(), true, fresh);
            assertEquals("'kiln'", Class.forName(Obj.Helper.class.getName(), true, fresh).getMethod("objToString", obj).invoke(null, kiln),
                    "the serializer loaded first, and objToString still writes");
        }
    }
}
