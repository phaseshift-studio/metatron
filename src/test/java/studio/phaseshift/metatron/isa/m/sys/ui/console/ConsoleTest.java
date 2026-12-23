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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.jline.reader.impl.LineReaderImpl;
import org.jline.utils.AttributedString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

/**
 * A console is one consumer of its executor, not the executor itself: it
 * references the one that stands on its own rec, and the turns it takes stay
 * on that executor's ledgers after the turn is over — so a read of the
 * executor's doors (the submit and the result ones) sees the whole session,
 * not just the last line.
 */
public class ConsoleTest extends AbstractMetatronTest {

    private static final fURI VID = f("/sys/console_test");

    @Test
    void aFailedReadAndAFailedCommandReturnToTheCommandPrompt() throws IOException {
        final AtomicInteger traces = new AtomicInteger();
        final Console console = new Console(rec(), VID) {
            @Override
            void command(final String line) {
                if (":broken".equals(line)) {
                    throw new IllegalStateException("command failed");
                }
                super.command(line);
            }

            @Override
            void showLastTurnFailure(final String view) {
                assertEquals("trace", view);
                traces.incrementAndGet();
            }
        };
        try {
            new CommandPalette(console).attach(rec());
            final var question = console.human().post("question?");
            final List<String> prompts = new ArrayList<>();
            console.readCommands(new LineReaderImpl(Console.getTerminal()) {
                @Override
                public String readLine(final String prompt) {
                    prompts.add(prompt);
                    return switch (prompts.size()) {
                        case 1 -> throw new NullPointerException("midVal is null");
                        case 2 -> ":broken";
                        case 3 -> "y";
                        case 4 -> {
                            assertEquals(1, traces.get(), "y opens the trace viewer");
                            yield "6.mult(7)";
                        }
                        default -> null;
                    };
                }
            });
            assertTrue(question.answer().isCompletedExceptionally(), "release the job waiting for input");
            assertEquals(
                    List.of("see stack trace [y/N]? ", "see stack trace [y/N]? ", console.prompt(), console.prompt()),
                    prompts.subList(1, prompts.size()));
            assertEquals(1, traces.get(), "the explicit command displayed the saved exception");
            assertFalse(console.inReadLine(), "EOF releases the reader");
            final Lst answers = console.executor().at(uri("result"));
            checkEquality(this.LOG, answers.lstValue().getLast().asRec().at(uri(OBJ)), jnt(42), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theConsoleKeepsOneExecutorOnItsOwnRec() {
        final Console console = new Console(rec(), VID);
        try {
            final Executor executor = console.<Executor>at(uri("executor"));
            assertSame(console.executor(), executor, "the rec's executor is the console's own");
            console.execute("7");
            // the doors read the ledgers as they stand: the submit door the line, the result door its answer
            final Lst submits = executor.at(uri("submit"));
            final Lst answers = executor.at(uri("result"));
            assertEquals(1L, submits.count(), "the console's line stands on the submit ledger");
            checkEquality(this.LOG, submits.lstValue().getFirst().asRec().at(uri(CODE)), jnt(7), true);
            assertFalse(
                    submits.lstValue().getFirst().asRec().at(uri(USER)).isNoObj(), "the line names who submitted it");
            assertEquals(1L, answers.count(), "and its answer on the result ledger");
            checkEquality(this.LOG, answers.lstValue().getFirst().asRec().at(uri(OBJ)), jnt(7), true);
            checkEquality(
                    this.LOG,
                    answers.lstValue().getFirst().asRec().at(uri(SUBMIT)),
                    submits.lstValue().getFirst().asRec().at(uri(SEQ)),
                    true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theConsolesTurnsStayOnThatExecutorsLedgers() {
        final Console console = new Console(rec(), VID);
        try {
            console.execute("7.mult(6)");
            console.execute("2.plus(3)");
            console.execute("7");
            final Executor executor = console.executor();
            assertEquals(
                    3L,
                    executor.at(uri("submit")).asLst().count(),
                    "every executed line stands on the history, read through the submit door");
            // a job's answer lands when it halts, on a thread of its own: wait for all three
            assertTrue(awaits(() -> executor.at(uri("result")).asLst().count() >= 3, 2000), "every answer lands");
            // each answer names the submit it answers, whatever order the jobs halted in
            final Map<Obj, Obj> answers = new HashMap<>();
            executor.at(uri("result"))
                    .asLst()
                    .lstValue()
                    .forEach(landed -> answers.put(
                            landed.asRec().at(uri(SUBMIT)), landed.asRec().at(uri(OBJ))));
            final List<Obj> submits = executor.at(uri("submit")).asLst().lstValue().stream()
                    .map(submit -> submit.asRec().<Obj>at(uri(SEQ)))
                    .toList();
            checkEquality(this.LOG, answers.get(submits.get(0)), jnt(42), true);
            checkEquality(this.LOG, answers.get(submits.get(1)), jnt(5), true);
            checkEquality(this.LOG, answers.get(submits.get(2)), jnt(7), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theConsolesExecutorIsReadableWhereTheConsoleStands() {
        final Console console = new Console(rec(), VID);
        try {
            console.execute("7.mult(6)");
            Machine.write(VID, console);
            final Obj read = Machine.read(VID.extend("executor"));
            checkEquality(this.LOG, read, console.executor(), true);
        } finally {
            closeConsole(console);
        }
    }

    /**
     * The console's subscriptions at its executor's doors: a read of ?subq at a door answers the ones that match it.
     */
    private static long subscriptionsAt(final fURI vid) {
        return subscriptionsOf(vid.extend("executor").extend("history"));
    }

    /**
     * The subscriptions a door's ?subq read answers: the ones whose target matches it.
     */
    private static long subscriptionsOf(final fURI door) {
        final Obj subscriptions = Machine.read(door.addQ(SUBQ));
        return subscriptions.isLst() ? subscriptions.asLst().count() : 0L;
    }

    @Test
    void theConsoleSubscribesToItsExecutorsStreamUntilItCloses() {
        final Console console = new Console(rec(), VID);
        try {
            assertEquals(1L, subscriptionsAt(VID), "the console's subscriber stands at its executor's doors");
        } finally {
            closeConsole(console);
        }
        assertEquals(0L, subscriptionsAt(VID), "a closed console takes its subscriber with it");
    }

    @Test
    void anyoneMaySubscribeToTheSharedStream() {
        // the funnel publishes at the executor's doors, so a subscriber of anyone's sees every entry the console sees
        final Console console = new Console(rec(), VID);
        final List<Obj> heard = Collections.synchronizedList(new ArrayList<>());
        try {
            Machine.write(
                    VID.extend("executor").extend("chat").addQ(SUBQ),
                    instC(f("/test/console/listener").dom(LST_TID).rng(NOOBJ_TID), lst(), (lhs, inst) -> {
                        heard.add(lhs.asLst().at(1));
                        return noobj();
                    }));
            console.executor().recValue().remove(uri(OUT)); // shown nowhere: the subscriber is the test's
            console.executor().chat(uri("/usr/claude"), str("the build is green"));
            assertTrue(awaits(() -> !heard.isEmpty(), 2000), "the subscriber heard the chat line");
            checkEquality(this.LOG, heard.getFirst().asRec().at(uri(TEXT)), str("the build is green"), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void anAgentsWorkShowsOnThePanelButTheConsolesOwnDoesNot() {
        final Console console = new Console(rec(), VID);
        try {
            console.executor().recValue().put(uri(OUT), uri(WIDGET));
            CommandPalette.toggleCollabPanel();
            assertNotNull(console.collabPanel, "the agent glyph opened the panel");
            console.executor().chat(uri_noobj(), str("only mine"));
            console.executor().chat(uri("/usr/claude"), str("are you there?"));
            assertTrue(
                    awaits(
                            () -> null != console.collabPanel
                                    && console.collabPanel.format().contains("are you there?"),
                            2000),
                    "the agent's line shows on the panel");
            assertFalse(
                    console.collabPanel.format().contains("only mine"), "the console's own line is not shown again");
            CommandPalette.toggleCollabPanel();
            assertNull(console.collabPanel, "a second click closed it");
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void anEntryRendersAsWhatItIs() {
        // a submit as its prompt line, led by the submitter's name in place of mtron, an answer as its result line,
        // a chat line as said: what an agent wrote shown as written, never read as markup
        final Executor executor = new Executor(f("/usr/marko"), null);
        executor.submit(jnt(7), uri("/usr/claude"));
        executor.chat(uri("/usr/claude"), str("{{r}}are you there?{{X}}"));
        assertEquals(
                List.of(
                        "/usr/claude> 7",
                        "==>7",
                        "\uD83D\uDCAC /usr/claude {{r}}are you there?{{X}}"),
                executor.entries().stream()
                        .map(entry -> shown(Console.entryMarkup(entry)))
                        .toList());
        // the submitter, prompt and result use the shared stream's key style (the formatted value after the result
        // prompt is highlight's, not ours)
        final List<String> raw = executor.entries().stream().limit(2).map(Console::entryMarkup).toList();
        assertTrue(raw.getFirst().startsWith("{{k}}/usr/claude> "), "the prompt is styled: " + raw);
        assertTrue(raw.get(1).startsWith("{{k}}==>{{X}}"), "the result is styled: " + raw);
    }

    /**
     * What a person sees of a line of markup: resolved, then its terminal styling dropped (never parsed again, so text
     * the markup made literal stays literal).
     */
    private static String shown(final String markup) {
        return AttributedString.stripAnsi(Graphitty.string(markup)).trim();
    }

    /**
     * A console whose writes are recorded as shown rather than sent to the terminal (the test JVM's stdout is the
     * test harness's own channel).
     */
    private static Console recording(final fURI vid, final List<String> shown) {
        return new Console(rec(), vid) {
            @Override
            public void write(final Object object) {
                if (!(object instanceof Obj)) shown.add(shown(object.toString()));
            }
        };
    }

    @Test
    void anAgentsWorkShowsInlineAndTheConsolesOwnDoesNot() {
        // out console (the default): the agent's line and its job's answer, landed on the job's own thread, are shown
        // as they happened; the console's own line was its turn's to show
        final List<String> shown = Collections.synchronizedList(new ArrayList<>());
        final Console console = recording(VID, shown);
        try {
            shown.clear();
            console.executor().submit(ObjmtronSerializer.parse("5.mult(5)"), uri_noobj());
            console.executor().submit(ObjmtronSerializer.parse("6.mult(7)"), uri("/usr/claude"));
            assertTrue(
                    awaits(() -> shown.contains("==>42"), 2000), "the agent's answer is shown: " + shown);
            assertEquals(
                    List.of("/usr/claude> start(6).mult(7)", "==>42"),
                    List.copyOf(shown),
                    "the agent's submit then its answer, and nothing of the console's own");
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void aRemoteConsoleMovesEveryLineToThePeerAndBack() {
        final Console console = new Console(rec(), VID);
        new CommandPalette(console).attach(rec());
        try {
            checkEquality(this.LOG, uri(console.remote), uri("//local"), true);
            checkEquality(this.LOG, str(console.prefix), str(""), true);
            console.command(":remote //0");
            checkEquality(this.LOG, uri(console.remote), uri("//0"), true);
            checkEquality(this.LOG, str(console.prefix), str("move(//0).."), true);
            console.command(":remote");
            checkEquality(this.LOG, str(console.prefix), str("move(//0).."), true);
            console.command(":remote //local");
            checkEquality(this.LOG, uri(console.remote), uri("//local"), true);
            checkEquality(this.LOG, str(console.prefix), str(""), true);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void aClosedPanelSaysOnTheBarThatAgentsShared() {
        final List<String> shown = Collections.synchronizedList(new ArrayList<>());
        final Console console = recording(VID, shown);
        try {
            console.executor().recValue().put(uri(OUT), uri(WIDGET));
            shown.clear();
            console.executor().chat(uri("/usr/claude"), str("pushed the fix"));
            assertTrue(
                    awaits(
                            () -> StatusLine.history().stream()
                                    .anyMatch(message -> message.contains("new on the shared console")),
                            2000),
                    "the bar says so: " + StatusLine.history());
            assertEquals(List.of(), List.copyOf(shown), "and nothing is printed inline");
            assertNull(console.collabPanel, "nor is the panel opened for the person");
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void closingTheConsoleTakesOnlyItsOwnSubscription() {
        // the console's subscription is named, so it leaves alone; a third party's at the same doors stays
        final Console console = new Console(rec(), VID);
        final fURI chat = VID.extend("executor").extend("chat");
        try {
            Machine.write(
                    chat.addQ(SUBQ),
                    instC(f("/test/console/listener").dom(LST_TID).rng(NOOBJ_TID), lst(), (lhs, inst) -> noobj()));
            assertEquals(2L, subscriptionsOf(chat), "the console's and the third party's");
        } finally {
            closeConsole(console);
        }
        try {
            assertEquals(1L, subscriptionsOf(chat), "the third party's outlives the console");
        } finally {
            Machine.write(chat.addQ(SUBQ), noobj());
        }
    }

    @Test
    void anExecutorInASpaceWithoutSubqPublishesNothingAndRunsAsEver() {
        // a space that declares no subq refuses a ?subq read outright (a console cannot even stand there: its panes
        // subscribe at its address); an executor there asks first, publishes nothing, and its lines run once
        final Space space = memSpace.of(f("/t/nosubq/#"), f("::mem/space/nosubq"));
        try {
            final Executor executor = new Executor(f("/usr/marko"), f("/t/nosubq/console/executor"));
            final Obj answer = executor.submit(ObjmtronSerializer.parse("6.mult(7)"), uri("/usr/claude"));
            assertTrue(answer instanceof Computer, "the line started: " + answer);
            assertTrue(awaits(() -> executor.at(uri(RESULT)).asLst().count() == 1, 2000), "its answer landed");
            checkEquality(
                    this.LOG,
                    executor.at(uri(RESULT))
                            .asLst()
                            .lstValue()
                            .getFirst()
                            .asRec()
                            .at(uri(OBJ)),
                    jnt(42),
                    true);
            executor.chat(uri("/usr/claude"), str("nobody hears this"));
            assertEquals(
                    List.of(0L, 1L),
                    executor.at(uri(HISTORY)).asLst().lstValue().stream()
                            .map(entry -> entry.asRec().at(uri(SEQ)).intValue())
                            .toList(),
                    "one submit and one answer: the line ran once");
            assertTrue(space.isSpace(), "the space stood for the test");
        } finally {
            Machine.write(f("::mem/space/nosubq"), noobj());
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                ":collab> are you there?  % are you there?",
                ":collab>are you there?   % are you there?",
                ":collab >  hi            % hi",
                ":collab>                 % ", // no text, nothing said
                ":nosuchcommand> hi       % " // no such command, nothing done
            },
            delimiter = '%')
    void aColonLineNamesItsCommandUpToASpaceOrAChevron(final String line, final String said) {
        final Console console = new Console(rec(), VID);
        try {
            new CommandPalette(console).attach(rec());
            console.command(line);
            assertEquals(
                    null == said ? List.of() : List.of(str(said)),
                    console.executor().at(uri(CHAT)).asLst().lstValue().stream()
                            .map(entry -> entry.asRec().<Obj>at(uri(TEXT)))
                            .toList(),
                    line);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void aColonLineHandsItsCommandWhatFollowsTheName() {
        final Console console = new Console(rec(), VID);
        try {
            new CommandPalette(console).attach(rec());
            console.command(":collab +halt -history");
            assertTrue(console.executor().allows(HALT), "+halt reached :collab");
            assertFalse(console.executor().allows(HISTORY), "and -history");
        } finally {
            closeConsole(console);
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "on                % submit  % true",
                "off               % submit  % false",
                "+halt             % halt    % true",
                "-history          % history % false",
                "on +halt -chat    % chat    % false",
                "+nosuchtool       % nosuchtool % false" // an unknown tool is reported, and allowed nothing
            },
            delimiter = '%')
    void theCollabCommandSetsTheExecutorsAllowances(final String args, final String tool, final boolean allowed) {
        final Console console = new Console(rec(), VID);
        try {
            new CommandPalette(console).attach(rec());
            console.at("menu/collab").apply(str(args));
            assertEquals(allowed, console.executor().allows(tool), ":collab " + args + " leaves " + tool);
        } finally {
            closeConsole(console);
        }
    }

    @Test
    void theCollabCommandRoutesAndTalks() {
        final Console console = new Console(rec(), VID);
        try {
            new CommandPalette(console).attach(rec());
            console.at("menu/collab").apply(str("out widget"));
            checkEquality(this.LOG, console.executor().at(uri(OUT)), uri(WIDGET), true);
            console.at("menu/collab").apply(str("out noobj"));
            checkEquality(this.LOG, console.executor().at(uri(OUT)), noobj(), true);
            console.at("menu/collab").apply(str("out sideways"));
            checkEquality(this.LOG, console.executor().at(uri(OUT)), noobj(), true);
            // `:collab> are you there?` reaches :collab as "> are you there?" (see Console's colon dispatch)
            console.at("menu/collab").apply(str("> are you there?"));
            final Obj said = console.executor().at(uri(CHAT)).asLst().lstValue().getFirst();
            checkEquality(this.LOG, said.asRec().at(uri(TEXT)), str("are you there?"), true);
            assertFalse(said.asRec().at(uri(USER)).isNoObj(), "the console's line names its user");
            console.at("menu/collab").apply(str(">   "));
            assertEquals(1L, console.executor().at(uri(CHAT)).asLst().count(), "an empty line says nothing");
            final Rec status = console.at("menu/collab").apply(noobj()).asRec();
            checkEquality(this.LOG, status.at(uri(CHAT)), jnt(1), true);
            assertFalse(status.at(uri(ALLOW)).isNoObj(), "the status shows what agents may do");
        } finally {
            closeConsole(console);
        }
    }
}
