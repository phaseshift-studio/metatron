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

package studio.phaseshift.metatron.isa.m.sys.ui.graphitty;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.DEBUG;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.event.Level;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.MqttCodec;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.MqttPacket;
import studio.phaseshift.metatron.isa.m.iot.space.mqtt.mqttServer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.sys.LogAnalyzer;
import studio.phaseshift.metatron.isa.m.sys.LogObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * A payload or exception message carrying a percent sign is literal text, never a
 * format template. Formatting it raises {@link java.util.IllegalFormatException},
 * and an escaping formatter exception surfaces at the transport as a bogus protocol
 * error — this is the bug class that produced "error sending mcp response:
 * Conversion = '`'" and "MissingFormatArgumentException: Format specifier '%s'"
 * on the ws_server MCP handler.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated
public class GraphittyLoggerTest extends AbstractMetatronTest {

    private static final GraphittyLogger LOG = Graphitty.log(GraphittyLoggerTest.class);

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                "INFO % /usr/alice % true",
                "WARN % /usr/alice/process % true",
                "DEBUG % /usr/alice % false",
                "DEBUG % /dev/test_app/worker % true",
                "INFO % /dev/test_app/worker % true",
                "TRACE % /dev/test_app/worker % false",
                "ERROR % /dev/test_application/worker % false"
            })
    void testSenderThreshold(final Level level, final String sender, final boolean expected) {
        final Obj sink = ObjmtronSerializer.parse("[level=>[info=>[/usr/#],debug=>[/dev/test_app/#]]]");
        assertEquals(expected, LogObj.check(sink, level, f(sender)));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                "info=>[<#>],off=>[/dev/test_app/#] % ERROR % /dev/test_app/worker % false",
                "off=>[/dev/test_app/#],debug=>[/dev/#] % DEBUG % /dev/test_app/worker % false",
                "info=>[<#>],off=>[/dev/test_app/#] % INFO % /dev/test_application/worker % true",
                "info=>[<#>],off=>[/dev/test_app/#] % DEBUG % /usr/amy % false"
            })
    void testOffVeto(final String rules, final Level level, final String sender, final boolean expected) {
        final Obj sink = ObjmtronSerializer.parse("[level=>[" + rules + "]]");
        assertEquals(expected, LogObj.check(sink, level, f(sender)));
    }

    @Test
    void testClassLoggerOffBeforeConsoleAndPaneOutput() {
        final Obj previous = Machine.read(Machine.Helper.LOG_SINK);
        final GraphittyLogger classLogger = Graphitty.log(GraphittyLoggerTest.class);
        final Logger backend = (Logger) classLogger.logger();
        final ListAppender<ILoggingEvent> console = new ListAppender<>();
        console.start();
        backend.addAppender(console);
        GraphittyLogger.registerPaneWriter((id, message) -> this.captured.add(Graphitty.strip(message)));
        try {
            Machine.write(Machine.Helper.LOG_SINK, ObjmtronSerializer.parse("[level=>[error=>[GraphittyLoggerTest]]]"));
            classLogger.error("enabled");
            classLogger.targetPane(0).error("enabled");
            Machine.write(Machine.Helper.LOG_SINK, ObjmtronSerializer.parse("[level=>[off=>[<#>]]]"));
            classLogger.error("muted");
            classLogger.targetPane(-1).error("muted");
            assertEquals(
                    List.of("[GraphittyLoggerTest] enabled"),
                    console.list.stream()
                            .map(event -> Graphitty.strip(event.getFormattedMessage()))
                            .toList());
            assertEquals(List.of("[ERROR] [GraphittyLoggerTest] enabled"), this.captured);
        } finally {
            backend.detachAppender(console);
            console.stop();
            GraphittyLogger.registerPaneWriter((id, message) -> {});
            Machine.write(Machine.Helper.LOG_SINK, previous);
        }
    }

    @Test
    void testMqttServerLogsUseTheServingObj() throws Exception {
        final Obj previous = Machine.read(Machine.Helper.LOG_SINK);
        final var id = f("/usr/mqtt_log_test");
        final int port = generatePort();
        final ListAppender<ILoggingEvent> output = new ListAppender<>();
        final Logger backend = (Logger) org.slf4j.LoggerFactory.getLogger(mqttServer.class);
        output.start();
        backend.addAppender(output);
        try {
            Machine.write(
                    Machine.Helper.LOG_SINK,
                    ObjmtronSerializer.parse(
                            "[level=>[info=>[" + mqttServer.MQTT_SERVER_TID + "],debug=>[" + id + "]]]"));
            try (final var server = mqttServer.serve(f("mqtt://127.0.0.1").port(port))) {
                assertEquals(mqttServer.MQTT_SERVER_TID, server.vidOrTid().basePath());
                assertTrue(output.list.stream()
                        .map(e -> Graphitty.strip(e.getFormattedMessage()))
                        .anyMatch(message ->
                                message.startsWith("[" + mqttServer.MQTT_SERVER_TID + "] mqtt_server listening:")));
                server.selfVID(id);
                try (final Socket client = new Socket("127.0.0.1", port)) {
                    client.setSoTimeout(5000);
                    MqttCodec.write(client.getOutputStream(), new MqttPacket.PingReq());
                    assertEquals(
                            -1,
                            client.getInputStream().read(),
                            "the broker closes a connection whose first packet is a ping");
                }
                assertTrue(output.list.stream()
                        .map(e -> Graphitty.strip(e.getFormattedMessage()))
                        .anyMatch(message -> message.startsWith("[" + id + "] mqtt connection from ")));
                assertEquals(
                        1L,
                        Machine.read(f("/sys/log?analq"))
                                .asRec()
                                .at("source")
                                .asRec()
                                .at(uri(id))
                                .intValue());
            }
        } finally {
            backend.detachAppender(output);
            output.stop();
            Machine.write(Machine.Helper.LOG_SINK, previous);
        }
    }

    @Test
    void testMissingSinkAdmitsDebugToPane() {
        final GraphittyLogger logger = new GraphittyObjLogger(str("worker")) {
            @Override
            protected studio.phaseshift.metatron.furi.fURI sinkAddress() {
                return f("/sys/logger_test_missing");
            }
        };
        GraphittyLogger.registerPaneWriter((id, msg) -> this.captured.add(Graphitty.strip(msg)));
        try {
            logger.targetPane(0).debug("missing sink");
            assertEquals(1, this.captured.size());
            assertEquals(true, this.captured.getFirst().endsWith("] missing sink"));
        } finally {
            GraphittyLogger.registerPaneWriter((id, msg) -> {});
        }
    }

    @Test
    void testMissingSinkConsoleFallsBackToTheLoggerLevel() {
        final java.util.concurrent.atomic.AtomicBoolean evaluated =
                new java.util.concurrent.atomic.AtomicBoolean();
        final GraphittyLogger logger = new GraphittyObjLogger(str("worker")) {
            @Override
            protected studio.phaseshift.metatron.furi.fURI sinkAddress() {
                return f("/sys/logger_test_missing_console");
            }
        };
        final Logger backend = (Logger) logger.logger();
        final ListAppender<ILoggingEvent> console = new ListAppender<>();
        console.start();
        backend.addAppender(console);
        final ch.qos.logback.classic.Level previous = backend.getLevel();
        try {
            backend.setLevel(ch.qos.logback.classic.Level.ERROR);
            logger.debug("muted %s", (java.util.function.Supplier<String>) () -> {
                evaluated.set(true);
                return "argument";
            });
            logger.info("muted");
            logger.error("kept");
            assertEquals(1, console.list.size(), "only the enabled level reaches the console: " + console.list);
            assertTrue(console.list.getFirst().getFormattedMessage().endsWith("kept"));
            assertFalse(evaluated.get(), "a level-filtered line never evaluates its arguments");
        } finally {
            backend.setLevel(previous);
            backend.detachAppender(console);
            console.stop();
        }
    }

    @Test
    void testConcurrentLogAnalysis() {
        final LogAnalyzer analyzer = new LogAnalyzer();
        final var amy = f("/usr/amy");
        final var app = f("/dev/test_app");
        java.util.stream.IntStream.range(0, 1000)
                .parallel()
                .forEach(i -> analyzer.count(i % 4 == 0 ? Level.TRACE : Level.INFO, i % 2 == 0 ? amy : app));
        final Analysis result = analyzer.analysis();
        assertEquals(250L, result.at("events/trace").intValue());
        assertEquals(750L, result.at("events/info").intValue());
        assertEquals(500L, result.at("source").asRec().at(uri(amy)).intValue());
        assertEquals(500L, result.at("source").asRec().at(uri(app)).intValue());
    }

    @Test
    void testLogAnalysisCountsAcceptedEventsByLevelAndCompleteSenderUri() {
        final Obj previous = Machine.read(Machine.Helper.LOG_SINK);
        final Obj amy = str("parent", null, f("/usr/log_analysis_amy"));
        final Obj childSender = str("child", null, f("/usr/log_analysis_amy/worker"));
        try {
            Machine.write(
                    Machine.Helper.LOG_SINK,
                    ObjmtronSerializer.parse("[level=>[info=>[/usr/log_analysis_amy/#,/usr/log_analysis_amy]]]"));
            final Rec before =
                    ObjmtronSerializer.parse("*/sys/log?analq").apply().asRec();
            amy.logger().targetPane(0).info("first");
            amy.logger().warn("second");
            childSender.logger().info("third");
            childSender.logger().debug("filtered");
            final Rec after =
                    ObjmtronSerializer.parse("*/sys/log?analq").apply().asRec();
            for (final String name : List.of("info", "warn")) {
                final Obj prior = before.asRec().at("events").asRec().at(name);
                final Obj count = after.at("events").asRec().at(name);
                assertEquals(Analysis.COUNTER_TID, count.tid().basePath());
                assertEquals(
                        (prior.isNoObj() ? 0 : prior.intValue()) + ("info".equals(name) ? 2 : 1), count.intValue());
            }
            final Rec sources = after.at("source");
            assertEquals(2L, sources.jvm().get(uri(amy.vid())).intValue());
            assertEquals(1L, sources.jvm().get(uri(childSender.vid())).intValue());
            final Machine parent = Machine.current();
            final Machine child = parent.push(f("~::log_analysis_child::"));
            try {
                amy.logger().info("child frame");
                Machine.current(parent);
                amy.logger()
                        .info(
                                "%s",
                                (java.util.function.Supplier<String>) () -> {
                                    Machine.current(child);
                                    return "accepted in the parent";
                                });
                final Rec local =
                        ObjmtronSerializer.parse("*~/sys/log?analq").apply().asRec();
                assertEquals(
                        1L, local.at("source").asRec().jvm().get(uri(amy.vid())).intValue());
            } finally {
                child.pop();
            }
            assertEquals(
                    3L,
                    Machine.read(f("/sys/log?analq"))
                            .asRec()
                            .at("source")
                            .asRec()
                            .jvm()
                            .get(uri(amy.vid()))
                            .intValue());
        } finally {
            Machine.write(Machine.Helper.LOG_SINK, previous);
            Machine.write(childSender.vid(), noobj());
            Machine.write(amy.vid(), noobj());
        }
    }

    @ParameterizedTest
    @CsvSource({"trace", "debug"})
    void testLogReadsSinkOnlyWhenTheLocalPolicyAdmitsIt(final String level) {
        final Machine machine = Machine.current();
        final fURI address = Machine.Helper.LOG_SINK;
        final fURI located = Machine.Helper.locate(machine.vid(), address);
        final Space space = machine.memory().findSpace(located);
        final Obj previous = Machine.read(address);
        final AtomicInteger reads = new AtomicInteger();
        final QProc observer = QProc.Helper.build(f("/test/log_read"), f("log_read"))
                .qlessRead((vid, sink) -> {
                    if (located.equals(vid)) reads.incrementAndGet();
                    return noobj();
                })
                .create();
        final Obj sender = str("worker", null, f("/usr/logger_read_test"));
        GraphittyLogger.registerPaneWriter((id, msg) -> this.captured.add(Graphitty.strip(msg)));
        space.addQ(observer);
        try {
            Machine.write(address, ObjmtronSerializer.parse("[level=>[info=>[/usr/#]]]"));
            final GraphittyLogger logger = sender.logger().targetPane(0);
            reads.set(0);
            logger.log(level, "filtered");
            assertEquals(0, reads.get(), "a rejected event does not read the sink through its q-procs");

            Machine.write(address, ObjmtronSerializer.parse("[level=>[" + level + "=>[/usr/logger_read_test]]]"));
            reads.set(0);
            logger.log(level, "admitted");
            assertEquals(1, reads.get(), "an admitted event reads the current sink through its q-procs");
            assertEquals(List.of("[" + level.toUpperCase(Locale.ROOT) + "] [/usr/logger_read_test] admitted"), this.captured);
        } finally {
            space.qs().lstValue().remove(observer);
            Machine.write(address, previous);
            GraphittyLogger.registerPaneWriter((id, msg) -> {});
        }
    }

    @Test
    void testAcceptedTraceReachesPaneAndSubscriber() throws Exception {
        final Obj previous = Machine.read(Machine.Helper.LOG_SINK);
        final String entries = "/sys/logger_test_entries";
        final var subscription = f(entries + "/+?subq");
        final CompletableFuture<Obj> received = new CompletableFuture<>();
        final Obj sender = str("worker", null, f("/usr/logger_test"));
        try {
            Machine.write(subscription, instLambda(pub -> {
                sender.logger().trace("subscriber handled the event");
                received.complete(pub.asLst().at(1));
                return noobj();
            }));
            Machine.write(
                    Machine.Helper.LOG_SINK,
                    ObjmtronSerializer.parse("[level=>[trace=>[/usr/logger_test]],root=>" + entries + "]"));
            GraphittyLogger.registerPaneWriter((id, msg) -> this.captured.add(Graphitty.strip(msg)));
            final GraphittyLogger logger = sender.logger().targetPane(0);
            logger.trace("100% done");
            final Rec entry = received.get(5, TimeUnit.SECONDS).asRec();
            assertEquals(1L, Machine.read(f(entries + "/+")).stream().count(), "one entry per log call");
            assertEquals(uri("trace"), entry.at("level"));
            assertEquals(uri("/usr/logger_test"), entry.at("source"));
            assertEquals(str("100% done"), entry.at("message"));
            Machine.write(
                    Machine.Helper.LOG_SINK,
                    ObjmtronSerializer.parse("[level=>[info=>[/usr/#]],root=>" + entries + "]"));
            LOG.warn("class warning outside /usr");
            logger.debug(
                    "filtered %s",
                    (java.util.function.Supplier<String>) () -> {
                        throw new AssertionError("a filtered event evaluated its payload");
                    });
            assertEquals(1L, Machine.read(f(entries + "/+")).stream().count());
            final Obj sourceBefore = Machine.read(f("/sys/log?analq"))
                    .asRec()
                    .at("source")
                    .asRec()
                    .at(uri(sender.vid()));
            Machine.write(
                    Machine.Helper.LOG_SINK,
                    ObjmtronSerializer.parse(
                            "[level=>[info=>[/usr/#],off=>[/usr/logger_test]],root=>" + entries + "]"));
            logger.error(
                    "vetoed %s",
                    (java.util.function.Supplier<String>) () -> {
                        throw new AssertionError("a vetoed error evaluated its payload");
                    });
            assertEquals(
                    sourceBefore,
                    Machine.read(f("/sys/log?analq"))
                            .asRec()
                            .at("source")
                            .asRec()
                            .at(uri(sender.vid())));
            assertEquals(1L, Machine.read(f(entries + "/+")).stream().count(), "a vetoed error has no stored entry");
            assertEquals(List.of("[TRACE] [/usr/logger_test] 100% done"), this.captured);
        } finally {
            Machine.write(Machine.Helper.LOG_SINK, previous);
            Machine.write(subscription, noobj());
            Machine.write(f(entries + "/+"), noobj());
            Machine.write(sender.vid(), noobj());
            GraphittyLogger.registerPaneWriter((id, msg) -> {});
        }
    }

    /**
     * Neither {@code status()} nor {@code log()} may format a message twice: with no
     * arguments a message is literal text, and the line {@code status()} already
     * formatted (its arguments spliced in) must not be re-formatted on its way
     * through {@code log()}.
     */
    @ParameterizedTest()
    @CsvSource(
            quoteCharacter = '"',
            delimiter = '|',
            value = {
                "sent %s to %s              | {text: use %s and %d}    | mcp response payload carrying percent tokens",
                "error sending %s to %s: %s | Conversion = `           | percent followed by a backtick",
                "dropping session: %s       | MissingFormatArgumentException: Format specifier '%s' | exception text carrying a percent token",
                "100% of the space is live  | noobj                    | bare percent in the message itself",
                "reading %d tokens from %s  | 128                      | fewer arguments than specifiers"
            })
    public void testStatusAndLogSurvivePercentContent(final String format, final String arg, final String desc) {
        final String literal = format + " " + arg;
        assertDoesNotThrow(() -> LOG.status(DEBUG, format, arg), desc + " [status with args]");
        assertDoesNotThrow(() -> LOG.log(DEBUG, format, arg), desc + " [log with args]");
        assertDoesNotThrow(() -> LOG.status(DEBUG, literal), desc + " [status, no args]");
        assertDoesNotThrow(() -> LOG.log(DEBUG, literal), desc + " [log, no args]");
    }

    /**
     * Arguments are values: a percent token inside one reaches the line verbatim and
     * is never treated as a specifier, nor silently deleted by an argument sanitizer.
     */
    @ParameterizedTest()
    @CsvSource(
            quoteCharacter = '"',
            delimiter = '|',
            value = {
                "loaded %s tokens | a %s and a %d    | loaded a %s and a %d tokens | percent tokens inside an argument are values",
                "reading %s       | 100% coverage     | reading 100% coverage       | percent inside an argument reaching a template"
            })
    public void testLogArgumentsAreValues(
            final String format, final String arg, final String expected, final String desc) {
        final String line = Graphitty.strip(LOG.localError(format, arg).orElse("logging disabled"));
        assertEquals("[" + GraphittyLoggerTest.class.getSimpleName() + "] " + expected, line, desc);
    }

    /**
     * A malformed template — a literal percent next to a specifier, or an argument
     * count below the specifier count — degrades to the text with the arguments
     * appended rather than throwing out of the logger.
     */
    @ParameterizedTest()
    @CsvSource(
            quoteCharacter = '"',
            delimiter = '|',
            value = {
                "compiled 100% of %s  | 12 files | compiled 100% of %s 12 files | literal percent next to a specifier",
                "mismatched %s and %s | one      | mismatched %s and %s one     | fewer arguments than specifiers"
            })
    public void testMalformedTemplateDegradesToText(
            final String format, final String arg, final String expected, final String desc) {
        final String line = Graphitty.strip(LOG.localError(format, arg).orElse("logging disabled"));
        assertEquals("[" + GraphittyLoggerTest.class.getSimpleName() + "] " + expected, line, desc);
    }

    /**
     * {@code print} (and so {@code none}) must emit a string literally: its Graphitty
     * markup resolves, but mtron syntax highlighting is not layered on top — which is
     * how the integer-highlight yellow used to override an explicit {@code {{g}}} green
     * on a trailing number, and identifier-highlight blue used to tint the plain text.
     */
    private final List<String> captured = new ArrayList<>();

    @AfterEach
    void tearDown() {
        GraphittyLogger.registerAppendPaneWriter((id, msg) -> {});
        GraphittyLogger.setDefaultTargetPane(-1);
    }

    @Test
    void testNoneEmitsLiteralMarkupWithoutSyntaxHighlighting() {
        GraphittyLogger.registerAppendPaneWriter((id, msg) -> this.captured.add(msg));
        GraphittyLogger.setDefaultTargetPane(0);

        new GraphittyLogger().none("abc{{r}}bcd{{<3}}{{g}}467");

        assertEquals(1, this.captured.size(), "one message was written");
        final String msg = this.captured.get(0);
        assertTrue(msg.contains("\033[32m"), "{{g}} green reaches the line: " + msg.replace("\033", "<E>"));
        assertFalse(
                msg.contains("\033[33m"), "no integer-highlight yellow overrides it: " + msg.replace("\033", "<E>"));
        assertFalse(
                msg.contains("\033[34m"), "no identifier-highlight blue on the text: " + msg.replace("\033", "<E>"));
    }

    /**
     * The whole {@code print} instruction path, not just {@code none}: the string's
     * Graphitty markup resolves (colour and cursor move survive), but mtron syntax
     * highlighting is not layered on top — so an explicit {@code {{g}}} on a trailing
     * number stays green and the {@code {{<N}}} move is intact for the screen to apply.
     */
    @Test
    void testPrintInstructionEmitsLiteralMarkup() {
        GraphittyLogger.registerAppendPaneWriter((id, msg) -> this.captured.add(msg));
        GraphittyLogger.setDefaultTargetPane(0);

        ObjmtronSerializer.parse("print(\"abc{{r}}bcd{{<3}}{{g}}467\")").apply();

        assertEquals(1, this.captured.size(), "print wrote one message");
        final String msg = this.captured.get(0);
        assertTrue(msg.contains("\033[32m"), "{{g}} green reaches the terminal: " + msg.replace("\033", "<E>"));
        assertTrue(
                msg.contains("\033[3D"),
                "the {{<3}} cursor move survives for the screen to apply: " + msg.replace("\033", "<E>"));
        assertFalse(
                msg.contains("\033[33m"), "no integer-highlight yellow overrides it: " + msg.replace("\033", "<E>"));
        assertFalse(
                msg.contains("\033[34m"), "no identifier-highlight blue on the text: " + msg.replace("\033", "<E>"));
    }
}
