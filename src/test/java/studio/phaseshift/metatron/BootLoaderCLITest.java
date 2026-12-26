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

    // ---- Helpers --------------------------------------------------------

    private String stdout() {
        return outCapture.toString();
    }

    private String stderr() {
        return errCapture.toString();
    }
}
