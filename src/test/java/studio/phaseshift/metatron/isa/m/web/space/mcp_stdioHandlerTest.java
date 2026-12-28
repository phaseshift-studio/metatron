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

package studio.phaseshift.metatron.isa.m.web.space;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.space.stdio.handler.mcp_stdioHandler;
import studio.phaseshift.metatron.isa.m.web.type.mcpServer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MCP_SERVER_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The stdio MCP carrier: the framing, the tool-collection restructure, and the invariants that keep a stdio
 * session usable.
 * <p>
 * Streams are injected, so the production protocol path is driven with no process, no pipe and no JVM of its
 * own.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mcp_stdioHandlerTest extends AbstractMcpHandlerTest implements mInstSetCases {

    /**
     * {@code createTestVid()} addresses the server under {@code /test/…}, so the test space has to serve that
     * whole subtree — the base class's default pattern covers only {@code /test/emulator/#}.
     */
    @Override
    protected fURI testSpacePattern() {
        return f("/test/#");
    }

    /**
     * The minimal server: one tool, the eval instruction — an agent passes the code on the lhs (the block
     * {@code |(1+2)} stays raw and ships), and the instruction evaluates it, optionally at a target uri.
     */
    @Override
    protected mcpServer createMcpServer() {
        return new mcpServer(mutableMap(uri(TOOL), lst(Machine.read(f("eval")))),
                MCP_SERVER_TID, createTestVid());
    }

    private static String json(final Rec request) {
        return ObjJSONSerializer.simple().write(request).toString();
    }

    private Obj dispatch(final Rec request) {
        return this.mcp.handleMessage(json(request));
    }

    private static Rec call(final String name, final String arg) {
        return call(name, rec(uri(LHS), str(arg)));
    }

    private static Rec call(final String name, final Rec arguments) {
        return rec(uri(JSONRPC), str("2.0"), uri(ID), str("1"), uri("method"), str("tools/call"),
                uri("params"), rec(uri(NAME), str(name), uri("arguments"), arguments));
    }

    private mcp_stdioHandler carrier(final ByteArrayOutputStream sink) {
        return carrier(this.mcp, sink);
    }

    private static mcp_stdioHandler carrier(final mcpServer server, final ByteArrayOutputStream sink) {
        return (mcp_stdioHandler) mcp_stdioHandler.of(
                rec(mutableMap(uri(HOST), server)),
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(sink, true, StandardCharsets.UTF_8), false);
    }

    /**
     * A tool written as a collection is keyed by the instruction's own name — which is why the constructor
     * reshapes before {@code super(...)} type-checks the obj: a list that reached the predicate unreshaped
     * could not be constructed at all.
     */
    @Test
    void testToolCollectionIsRestructuredAndNamedByItsInstruction() {
        final Rec tools = this.mcp.at(uri(TOOL)).asRec();
        assertEquals(1, tools.jvm().size(), "the single tool in the collection is the single entry: " + tools);
        assertFalse(tools.at(uri("m_inst_eval")).isNoObj(),
                "the entry is keyed by the instruction's flattened tid, got: " + tools);
    }

    /**
     * Everything {@code tools/list} advertises must be callable by that same name — the invariant a
     * hand-written rec key violated silently (listed as one name, looked up as another).
     */
    @Test
    void testEverythingListedIsCallable() {
        final Rec listed = dispatch(rec(uri(JSONRPC), str("2.0"), uri(ID), str("list"),
                uri("method"), str("tools/list"))).asRec();
        final Obj tools = listed.at(uri(RESULT)).asRec().at(uri("tools"));
        assertFalse(tools.isNoObj(), "tools/list should warn of tools: " + listed);
        tools.asLst().lstValue().forEach(tool -> {
            final String name = tool.asRec().at(uri(NAME)).toCleanString();
            final Rec called = dispatch(call(name, "1+2")).asRec();
            assertTrue(called.has(uri(RESULT)),
                    "a listed tool must be callable by its advertised name: " + name + " -> " + called);
        });
    }

    /**
     * The wire carries one JSON object per line and nothing else.  A stdio session lives or dies on this: a
     * banner, a log line or a pretty-printed response would desynchronize the client.
     */
    @Test
    void testSendWritesExactlyOneJsonLine() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        carrier(sink).send(dispatch(rec(uri(JSONRPC), str("2.0"), uri(ID), str("ping"),
                uri("method"), str("ping"))));
        final String wire = sink.toString(StandardCharsets.UTF_8);
        assertTrue(wire.endsWith("\n"), "a frame is newline terminated");
        assertEquals(1, wire.lines().count(), "a frame is one line, got: " + wire);
        assertTrue(ObjJSONSerializer.simple().inputBytes(wire.trim()).isRec(),
                "the frame parses as one JSON object, got: " + wire);
    }

    /**
     * The carrier's state lives in its own jvm — not in Java fields — so a running transport is
     * introspectable from mtron like any other object.
     */
    @Test
    void testCarrierStateIsData() {
        final mcp_stdioHandler carrier = carrier(new ByteArrayOutputStream());
        assertFalse(carrier.at(uri(STATUS)).isNoObj(), "a serving carrier reports status as data: " + carrier);
        assertFalse(carrier.at(uri(HOST)).isNoObj(), "the server it carries is visible as data: " + carrier);
        carrier.close();
        assertFalse(carrier.at(uri(STATUS)).boolValue(), "a closed carrier reports not-serving");
    }

    /**
     * The code arrives on the lhs (schema-parsed to code::T) and the instruction evaluates it — the reason
     * {@code eval} is the foundational tool rather than an identity function over a string.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1+2                       % 3",
            "[1,2,3]>-.sum()           % 6",
            "10.as(real::T).mult(2.5)  % 25.0",
            "1.take(0)                 % null",
            "[a=>{1,2,3,4}]<<          % \"<a>\"",
            "{3}1.take(2)              % 1",
            "{1,2,3,4}.map(+2)         % [3,4,5,6]",
    }, delimiter = '%')
    void testEvalToolEvaluatesCodeOverTheWire(final String code, final String expected) {
        checkStdio(this.mcp, "m_inst_eval", rec(uri(LHS), str(code)), code, expected,
                text -> assertEquals(expected, text, code));
    }

    @Override
    public void checkExpression(final String code, final String expected) {
        checkStdio(this.mcp, "m_inst_eval", rec(uri(LHS), str(code)), code, expected, text -> {
            // Plain JSON flattens streams and drops coefficients. Compare its value directly, except that
            // URI equality resolves path segments (a/b/c/.. and a/b name the same address).
            final Obj answer = mInstSetCases.expectedResult(expected);
            if (answer.isNoObj()) {
                assertEquals("null", text, code);
                return;
            }
            final var value = JsonParser.parseString(text);
            if (answer.isUri())
                checkEquality(LOG, uri(answer.uriValue()), ObjJSONSerializer.simple().read(value), true);
            else
                assertEquals(ObjJSONSerializer.simple().write(answer), value, code);
        });
    }

    static void checkStdio(final mcpServer server, final String tool, final Rec arguments,
                           final String code, final String expected, final Consumer<String> check) {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final mcp_stdioHandler carrier = carrier(server, sink);
        try {
            carrier.send(carrier.handle(json(call(tool, arguments))));
            final var reply = JsonParser.parseString(sink.toString(StandardCharsets.UTF_8)).getAsJsonObject();
            if ("<ERROR>".equals(expected)) {
                final var error = reply.getAsJsonObject("error");
                assertEquals(-32603, error.get("code").getAsInt(), reply::toString);
                assertEquals(Machine.evaluate(code).asFail().message(), error.get("message").getAsString(), code);
            } else {
                final var content = reply.getAsJsonObject("result").getAsJsonArray("content").get(0)
                        .getAsJsonObject().getAsJsonPrimitive("text");
                assertTrue(content.isString(), reply::toString);
                final String text = content.getAsString();
                assertFalse(text.isBlank(), reply::toString);
                check.accept(text);
            }
        } finally {
            carrier.close();
        }
    }
}
