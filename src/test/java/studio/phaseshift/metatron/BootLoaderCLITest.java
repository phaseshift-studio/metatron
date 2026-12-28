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

package studio.phaseshift.metatron;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;

/**
 * CLI integration tests for {@link BootLoader#main(String[])}.
 * Uses {@link BootLoader#EXIT_HANDLER} to intercept exit calls and
 * capture stdout/stderr for assertion.
 */
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
public class BootLoaderCLITest extends AbstractMetatronTest {

    private final ByteArrayOutputStream outCapture = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errCapture = new ByteArrayOutputStream();
    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;
    private final InputStream originalIn = System.in;

    private static final class TestExit extends RuntimeException {
        private final int code;

        TestExit(int code) {
            this.code = code;
        }
    }

    static {
        BootLoader.TESTING = true;
    }

    @BeforeAll
    static void beforeAll() {
        Typer.Helper.enableAll();
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, false));
        BootLoader.BOOTING = true;
        BootLoader.TESTING = true;
    }

    @BeforeEach
    void setUp() {
        outCapture.reset();
        errCapture.reset();
        System.setOut(new PrintStream(outCapture));
        System.setErr(new PrintStream(errCapture));
        BootLoader.BOOTING = true;
        BootLoader.ONE_SHOT = false;
        BootLoader.EXIT_HANDLER = code -> {
            throw new TestExit(code);
        };
    }

    @AfterEach
    void tearDown() {
        BootLoader.EXIT_HANDLER = System::exit;
        BootLoader.TESTING = false;
        System.setOut(originalOut);
        System.setErr(originalErr);
        System.setIn(originalIn);
    }

    // ---- Immediate-exit flags -------------------------------------------

    @Test
    void testVersionFlag() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-v"}));
        assertEquals(0, ex.code);
        assertEquals("metatron " + Tokens.METATRON_VERSION + "\n", stdout());
    }

    @Test
    void testVersionLongFlag() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"--version"}));
        assertEquals(0, ex.code);
        assertEquals("metatron " + Tokens.METATRON_VERSION + "\n", stdout());
    }

    @Test
    void testHelpFlag() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-h"}));
        assertEquals(0, ex.code);
        assertTrue(stdout().contains("Usage: metatron"));
        assertTrue(stdout().contains("-b, --boot"));
        assertTrue(stdout().contains("-e, --eval"));
        assertTrue(stdout().contains("-f, --file"));
        assertTrue(stdout().contains("-c, --compile"));
        assertTrue(stdout().contains("metatron -f app.mtron -c app.c.mtron"), "a compile is among the examples");
        assertFalse(stdout().contains("--chat"), "--chat is gone (Marko, 2026-12-25)");
        assertTrue(stdout().contains("$METATRON_BOOT"));
    }

    @Test
    void testHelpLongFlag() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"--help"}));
        assertEquals(0, ex.code);
        assertTrue(stdout().contains("Usage: metatron"));
    }

    @Test
    void testNoArgsShowsHelp() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{}));
        assertEquals(0, ex.code);
        assertTrue(stdout().contains("Usage: metatron"));
    }

    // ---- Error cases ----------------------------------------------------

    @Test
    void testUnknownOption() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"--bogus", "abc"}));
        assertEquals(1, ex.code);
        assertTrue(stderr().contains("unknown option"));
        // assertTrue(stderr().contains("--bogus"));
    }

    @ParameterizedTest(name = "[{index}] {0} missing argument")
    @CsvSource(
            value = {
                    "-b  % missing -b argument",
                    "-e  % missing -e argument",
                    "-f  % missing -f argument",
                    "--boot  % missing --boot argument",
                    "--eval  % missing --eval argument",
                    "--file  % missing --file argument",
                    "-c  % missing -c argument",
                    "--compile  % missing --compile argument",
            },
            delimiter = '%')
    void testMissingArgument(String flag, String desc) {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{flag}));
        assertEquals(1, ex.code);
        assertTrue(stderr().contains("requires"));
    }

    // ---- Expression evaluation (-e and bare positional) ------------------

    @Test
    void testBarePositionalExpression() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"1 + 2"}));
        assertEquals(0, ex.code);
        assertEquals("3\n", stdout());
        assertEquals("", stderr());
    }

    @Test
    void testEvalSimpleExpression() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-e", "1 + 2"}));
        assertEquals(0, ex.code);
        assertEquals("3\n", stdout());
        assertEquals("", stderr());
    }

    @Test
    void testEvalQuietMode() {
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-q", "-e", "1 + 2"}));
        assertEquals(0, ex.code);
        assertEquals("3\n", stdout());
        assertEquals("", stderr());
    }

    // ---- File evaluation (-f) -------------------------------------------

    @Test
    void testEvalFile() throws Exception {
        final Path tmpFile = Files.createTempFile("mtron_test_", ".mtron");
        try {
            Files.writeString(tmpFile, "2 + 3");
            final TestExit ex =
                    assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-f", tmpFile.toString()}));
            assertEquals(0, ex.code);
            assertEquals("5\n", stdout());
            assertEquals("", stderr());
        } finally {
            Files.deleteIfExists(tmpFile);
        }
    }

    // ---- Legacy backward compatibility ----------------------------------

    @Test
    void testLegacySingleArgExpression() {
        // Legacy form boots the system and returns (no -e/-f, no exit).
        // load() returns because TESTING=true.
        assertDoesNotThrow(() -> BootLoader.main(new String[]{"[log=>info]"}));
        assertFalse(stderr().contains("unknown option"), "legacy form should not produce 'unknown option' error");
    }

    // ---- Pipe input (-p) ------------------------------------------------

    @ParameterizedTest(name = "[{index}] stdin ''{0}'' + expr ''{1}'' → ''{2}'' ({3})")
    @CsvSource(
            value = {
                    "3       % _ + 5       % 8           % identity _ binds pipe value",
                    "3       % + 5         % 8           % no _ needed, lhs is pipe",
                    "[1,2]   % _ * [a]   % [1,2,a]   % list concatenation via pipe",
                    "[1,2]   % mult([a]) % [1,2,a]   % list concat without _ (a prefix * dereferences)",
                    "hello   % _           % 'hello'     % identity returns pipe value",
            },
            delimiter = '%')
    void testPipeInput(String stdinStr, String expr, String expected, String desc) {
        System.setIn(new ByteArrayInputStream(stdinStr.getBytes()));
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-p", "-e", expr}));
        assertEquals(0, ex.code);
        assertEquals(expected + "\n", stdout());
        assertEquals("", stderr());
    }

    @Test
    void testPipeConstructsTheExpressionsLiterals(@TempDir final Path directory) throws Exception {
        // the piped expression is a statement applied by itself: a literal its type refuses, inside a rec, fails it.
        // The machine main boots declares the type, from its profile
        final Path profile = directory.resolve("pos.boot.mtron");
        Files.writeString(profile, """
                [== | [pipe_probe=>1] | ==]
                int::T[?>0]@cli_pos;
                """);
        System.setIn(new ByteArrayInputStream("3".getBytes()));
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-b", profile.toString(), "-p", "-e", "[a=>cli_pos::-1]"}));
        assertEquals(1, ex.code, stdout());
        assertTrue(stderr().contains("while constructing: cli_pos::-1"), stderr());
    }

    @Test
    void testPipeWithoutPFlagIgnoresStdin() {
        // Without -p, stdin is not read even if data is available (in test mode)
        System.setIn(new ByteArrayInputStream("3".getBytes()));
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-e", "1 + 2"}));
        assertEquals(0, ex.code);
        assertEquals("3\n", stdout());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {"[== | % | ==]", "[== boot args ==] % [===============]"})
    void readsBootArgumentsBeforeExecutingTheProfile(
            final String open, final String close, @TempDir final Path directory) throws Exception {
        final Path profile = directory.resolve("header.boot.mtron");
        Files.writeString(
                profile,
                "[== profile title ==]\n" + open + "\n[source_header_probe=>41]\n" + close
                        + "\n;\n*boot/args/source_header_probe.plus(1).to(header_result);\n");
        final TestExit exit = assertThrows(
                TestExit.class, () -> BootLoader.main(new String[]{"-b", profile.toString(), "-e", "*header_result"}));
        assertEquals(0, exit.code, stderr());
        assertEquals(1L, stdout().lines().filter("42"::equals).count(), stdout());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {"[== | % | ==]", "[== boot args ==] % [===============]"})
    void executesTheBootProfileSelectedByItsHeader(final String open, final String close, @TempDir final Path directory)
            throws Exception {
        final Path profile = directory.resolve("header.boot.mtron");
        final Path selected = directory.resolve("selected.boot.mtron");
        Files.writeString(selected, """
                [== | [selected_value=>42] | ==]
                *boot/args/selected_value.to(header_result);
                """);
        Files.writeString(profile, open + "\n[boot=><" + selected + ">]\n" + close + "\n;\n17.to(header_result);\n");
        final TestExit exit = assertThrows(
                TestExit.class, () -> BootLoader.main(new String[]{"-b", profile.toString(), "-e", "*header_result"}));
        assertEquals(0, exit.code, stderr());
        assertEquals(1L, stdout().lines().filter("42"::equals).count(), stdout());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[typer=>[refuse_redefinition=>false]] % [=>] % false",
            "[typer=>[refuse_redefinition=>true]] % [typer/refuse_redefinition=>false] % false",
            "[typer/refuse_redefinition=>false] % [typer=>[refuse_redefinition=>true]] % true"
    })
    void redefinitionPolicyAtBoot(final String header, final String overrides, final String expected,
                                  @TempDir final Path directory) throws Exception {
        final Path profile = Files.writeString(directory.resolve("policy.boot.mtron"), "[== | " + header + " | ==]\n1");
        final TestExit exit = assertThrows(TestExit.class, () -> BootLoader.main(new String[]{
                "-b", profile.toString(), overrides, "-e", "*::compiler/process/typer/refuse_redefinition"}));
        assertEquals(0, exit.code, stderr());
        assertEquals(1L, stdout().lines().filter(expected::equals).count(), stdout());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "-b % [== boot args ==] % [===============]",
            "-f % [== | % | ==]"
    })
    void commandLineOverridesTheHeaderPolicy(final String flag, final String open, final String close,
                                             @TempDir final Path directory) throws Exception {
        final String read = "*::compiler/process/typer/refuse_redefinition";
        final String override = "[typer/refuse_redefinition=>false]";
        final Path file = Files.writeString(directory.resolve("policy.app.mtron"),
                open + "\n[typer/refuse_redefinition=>true]\n" + close + "\n;\n" + read);
        final int exit = "-f".equals(flag) ? again(flag, file.toString(), override)
                : again(flag, file.toString(), override, "-e", read);
        assertEquals(0, exit, stderr());
        assertEquals("false\n", stdout());
    }

    // ---- Compile (-c) and an -f file's header ----------------------------

    /**
     * Run main once more in the same test: the state setUp gives each test's first run.
     */
    private int again(final String... args) {
        outCapture.reset();
        errCapture.reset();
        BootLoader.BOOTING = true;
        BootLoader.ONE_SHOT = false;
        return assertThrows(TestExit.class, () -> BootLoader.main(args)).code;
    }

    /// -c COMPILES THE -f FILE AND RUNS NONE OF IT (Marko, 2026-12-27): it writes the compiled program, linked against
    /// the core, with no header when no boot is given, and prints nothing a run would.
    @Test
    void testCompileWritesTheProgramAndRunsNoneOfIt(@TempDir final Path directory) throws Exception {
        final Path source = directory.resolve("app.mtron");
        final Path compiled = directory.resolve("app.c.mtron");
        Files.writeString(source, "print('ran');\n1.plus(2)\n");
        final TestExit ex = assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-f", source.toString(), "-c", compiled.toString()}));
        assertEquals(0, ex.code, stderr());
        assertFalse(stdout().contains("ran"), stdout());
        assertTrue(stderr().contains("compiled " + source), stderr());
        final String written = Files.readString(compiled);
        assertTrue(written.contains("plus?int<=int(2)"), written);
        assertFalse(written.startsWith("[=="), written);
    }

    /// A COMPILE REPORTS THE NAMES THIS MACHINE DOES NOT KNOW, at any depth, a cut's code included: those link when the
    /// program runs, and a boot that knows them would link them here. noobj, a start's argument, is no call.
    @Test
    void testCompileReportsTheNamesItDoesNotKnow(@TempDir final Path directory) throws Exception {
        final Path source = directory.resolve("unknown.mtron");
        Files.writeString(source, "1.plus(2);\nmove(~).zq_far();\n2.zq_near()\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(new String[]{
                "-f", source.toString(), "-c", directory.resolve("unknown.c.mtron").toString()})).code, stderr());
        assertTrue(stderr().contains("unknown here, left to link when it runs: zq_far, zq_near"), stderr());
        assertFalse(stderr().contains("noobj"), stderr());
        assertFalse(stderr().contains("/m/inst/end"), stderr());
    }

    /// A COMPILE IS NEVER INTERACTIVE (Marko, 2026-12-27): a console the boot opens is not built, so the run stays
    /// one-shot and the compile runs.
    @Test
    void testCompileOnABootThatOpensAConsole(@TempDir final Path directory) throws Exception {
        final Path boot = directory.resolve("console.boot.mtron");
        final Path source = directory.resolve("sum.mtron");
        final Path compiled = directory.resolve("sum.c.mtron");
        Files.writeString(boot, "[== | [boot_probe=>1] | ==]\nimport(/m/sys/ui,ui);\nconsole::[=>]@/sys/console;\n");
        Files.writeString(source, "1.plus(2)\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-b", boot.toString(), "-f", source.toString(), "-c", compiled.toString()})).code, stderr());
        assertTrue(BootLoader.ONE_SHOT, "no console was built, so the run stayed one-shot");
        assertTrue(Files.readString(compiled).contains("plus?int<=int(2)"));
        assertFalse(BootLoader.COMPILING, "the compile is over");
    }

    /// A COMPILED FILE IS ONE STATEMENT A LINE (Marko, 2026-12-27), laid out by the pretty printer, and runs as its source
    /// does.
    @Test
    void testACompiledFileIsAStatementALine(@TempDir final Path directory) throws Exception {
        final Path source = directory.resolve("lines.mtron");
        final Path compiled = directory.resolve("lines.c.mtron");
        Files.writeString(source, "/cli/a -> 1;\n/cli/b -> 2;\n*/cli/a.plus(*/cli/b)\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-f", source.toString(), "-c", compiled.toString()})).code, stderr());
        final List<String> lines = Files.readAllLines(compiled);
        assertEquals(3, lines.size(), String.join("\n", lines));
        assertFalse(String.join("\n", lines).contains("{<j>}"), String.join("\n", lines));
        assertEquals(0, again("-f", compiled.toString()), stderr());
        assertEquals("3\n", stdout());
    }

    /// A COMPILE THAT READ DATA SAYS SO (Marko, 2026-12-27): its program is planned against the data as it stands, and
    /// --no-data compiles it reading none, so it says nothing, and the program, planned when it runs, runs.
    @Test
    void testACompileThatReadDataSaysSoAndNoDataReadsNone(@TempDir final Path directory) throws Exception {
        final Path boot = directory.resolve("planned.boot.mtron");
        final Path source = directory.resolve("planned.mtron");
        final Path compiled = directory.resolve("planned.c.mtron");
        Files.writeString(boot, "[== | [boot_probe=>1] | ==]\n/cli/planned -> 42;\n");
        Files.writeString(source, "*/cli/planned.plus(1)\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(new String[]{
                "-b", boot.toString(), "-f", source.toString(), "-c", compiled.toString()})).code, stderr());
        assertTrue(stderr().contains("the compile read data"), stderr());
        assertEquals(0, again("-b", boot.toString(), "-f", source.toString(), "-c", compiled.toString(), "--no-data"),
                     stderr());
        assertFalse(stderr().contains("the compile read data"), stderr());
        assertEquals(0, again("-f", compiled.toString()), stderr());
        assertEquals("43\n", stdout());
    }

    /// A COMPILED FILE RUNS AS ITS SOURCE DOES: -f reads the program the compile wrote and runs it.
    @Test
    void testACompiledFileRuns(@TempDir final Path directory) throws Exception {
        final Path source = directory.resolve("sum.mtron");
        final Path compiled = directory.resolve("sum.c.mtron");
        Files.writeString(source, "1.plus(2)\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-f", source.toString(), "-c", compiled.toString()})).code, stderr());
        assertEquals(0, again("-f", compiled.toString()), stderr());
        assertEquals("3\n", stdout());
    }

    /// A COMPILE ON A BOOT NAMES IT, AND RUNS ON IT (Marko, 2026-12-27): the compiled file's header is
    /// [== | [boot=><boot>] | ==], and -f with no -b boots what its file's header names.
    @Test
    void testACompileNamesItsBootAndRunsOnIt(@TempDir final Path directory) throws Exception {
        final Path boot = directory.resolve("value.boot.mtron");
        final Path source = directory.resolve("read.mtron");
        final Path compiled = directory.resolve("read.c.mtron");
        Files.writeString(boot, "[== | [boot_probe=>1] | ==]\n/cli/compiled -> 42;\n");
        Files.writeString(source, "*/cli/compiled.plus(1)\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(
                new String[]{"-b", boot.toString(), "-f", source.toString(), "-c", compiled.toString()})).code, stderr());
        final String written = Files.readString(compiled);
        assertTrue(written.startsWith("[== | [boot=>"), written);
        assertTrue(written.contains(boot.toString()), written);
        assertEquals(0, again("-f", compiled.toString()), stderr());
        assertEquals("43\n", stdout());
    }

    /// AN -f FILE'S HEADER IS ITS BOOT ARGS WHEN NO BOOT IS GIVEN: it boots the profile its header names, and an
    /// explicit -b boots instead.
    @Test
    void testBootOverridesAFilesHeader(@TempDir final Path directory) throws Exception {
        final Path named = directory.resolve("named.boot.mtron");
        final Path given = directory.resolve("given.boot.mtron");
        final Path source = directory.resolve("which.mtron");
        Files.writeString(named, "[== | [boot_probe=>1] | ==]\n/cli/which -> 'named';\n");
        Files.writeString(given, "[== | [boot_probe=>2] | ==]\n/cli/which -> 'given';\n");
        Files.writeString(source, "[== | [boot=><" + named + ">] | ==]\n*/cli/which\n");
        assertEquals(0, assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-f", source.toString()})).code,
                     stderr());
        assertEquals("'named'\n", stdout());
        assertEquals(0, again("-b", given.toString(), "-f", source.toString()), stderr());
        assertEquals("'given'\n", stdout());
    }

    /// -c COMPILES THE FILE -f NAMES, INTO MTRON: without -f, or into another format, it refuses.
    @Test
    void testCompileRefusesWithoutAFileOrIntoAnotherFormat(@TempDir final Path directory) throws Exception {
        assertEquals(1, assertThrows(TestExit.class, () -> BootLoader.main(new String[]{"-c", "out.c.mtron"})).code);
        assertTrue(stderr().contains("-c compiles the file -f names"), stderr());
        final Path source = directory.resolve("one.mtron");
        Files.writeString(source, "1\n");
        assertEquals(1, again("-f", source.toString(), "-c", directory.resolve("one.json").toString()));
        assertTrue(stderr().contains("-c writes mtron"), stderr());
        assertEquals(1, again("-f", source.toString(), "--no-data"));
        assertTrue(stderr().contains("--no-data goes with -c"), stderr());
    }

    // ---- Helpers --------------------------------------------------------

    private String stdout() {
        return outCapture.toString();
    }

    private String stderr() {
        return errCapture.toString();
    }
}
