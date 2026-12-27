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

package studio.phaseshift.metatron.isa.m.mach.instset;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.instset.InstSetTool;
import studio.phaseshift.metatron.util.MTronException;

/**
 * Run every instruction set package in the library.
 */
@Isolated("Runs module tests and documentation examples in disposable frames")
class ModulesTest extends AbstractMetatronTest {

    @TempDir
    Path directory;

    @Test
    void verifiesInstructionSetPackages() throws IOException {
        final Path root = Path.of("lib");
        final List<Path> packages = packageDirectories(root);
        assertFalse(packages.isEmpty(), () -> "no instruction set packages under " + root);
        final Machine frame = Machine.current().push();
        final var reports = new ArrayList<InstSetTool.Report>();
        try {
            Machine.evaluate("fsspace::[pattern=>lib:#,q=>[mimeq::[=>]],route=>[lib:=><lib/>]]@~::mem/space/lib");
            assertAll(root.toString(), packages.stream().<Executable>map(directory -> () -> {
                System.out.println("Checking " + directory);
                final var report = InstSetTool.inspect(root, directory);
                reports.add(report);
                System.out.println(report.summary());
                report.check();
            }));
        } finally {
            frame.pop();
            System.out.println(InstSetTool.summary(packages.size(), reports));
        }
    }

    private static List<Path> packageDirectories(final Path root) throws IOException {
        final Set<Path> packages = new TreeSet<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(final Path directory, final BasicFileAttributes attributes)
                    throws IOException {
                if (directory.equals(root)) return FileVisitResult.CONTINUE;
                final String name = directory.getFileName().toString();
                if (packages.contains(directory.getParent()) && ("doc".equals(name) || "test".equals(name)))
                    return FileVisitResult.SKIP_SUBTREE;
                try (final var children = Files.list(directory)) {
                    if (children.anyMatch(child -> child.getFileName().toString().endsWith(".instset.mtron")
                            || child.equals(directory.resolve("doc")) || child.equals(directory.resolve("test"))))
                        packages.add(directory);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return List.copyOf(packages);
    }

    @Test
    void discoversPackagesWithoutDiscoveringTheirFixtures() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        final Path examples = Files.createDirectories(sample.resolve("doc/examples"));
        Files.createDirectory(examples.resolve("test"));
        Files.createFile(examples.resolve("examples.instset.mtron"));
        Files.createDirectories(sample.resolve("test/fixtures"));
        Files.createFile(sample.resolve("test/fixtures/fixtures.instset.mtron"));
        Files.createFile(sample.resolve("sample.instset.mtron"));
        final Path second = this.directory.resolve("second");
        Files.createDirectories(second.resolve("test"));
        assertEquals(List.of(sample, second), packageDirectories(this.directory));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "noobj % expected a module header",
            "[== | [instset=>/sample] | ==] % expected a module header",
            "[== | [instset=>/sample,desc=>sample] | ==] % expected a module header",
            "[== | [instset=>/sample,desc=>'sample',author=>'author'] | ==] % expected a module header",
            "[== | [instset=>/other,desc=>'sample'] | ==] % does not match package directory"
    })
    void rejectsInvalidPackageHeaders(final String header, final String diagnostic) throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), header);
        final var failure = assertThrows(MTronException.class, () -> InstSetTool.verify(this.directory, sample));
        assertTrue(failure.getMessage().contains(diagnostic), failure::getMessage);
    }

    @Test
    void reportsMissingOptionalPackageEntries() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        final var report = InstSetTool.verify(sample);
        assertEquals(f("/sample"), report.instset());
        assertEquals(List.of("missing header field prefix", "missing header field author", "missing header field test",
                             "missing doc/ directory", "missing test/ directory"), report.warnings());
        assertEquals(0L, report.testsPassed());
        assertFalse(Files.exists(sample.resolve("doc")), "documentation is generated in a copy");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "source % sample.instset.mtron",
            "doc % sample.doc.md",
            "doc % sample.doc.html",
            "test % sample.test.mtron"
    })
    void rejectsIncompletePackageDirectories(final String child, final String missing) throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        if (!"source".equals(child)) {
            Files.writeString(sample.resolve("sample.instset.mtron"), "[== | [instset=>/sample,desc=>'sample'] | ==]");
            final Path subdirectory = Files.createDirectory(sample.resolve(child));
            if ("sample.doc.html".equals(missing)) Files.writeString(subdirectory.resolve("sample.doc.md"), "# sample");
        }
        final var failure = assertThrows(MTronException.class, () -> InstSetTool.verify(sample));
        assertTrue(failure.getMessage().contains(missing), failure::getMessage);
    }

    @Test
    void rejectsAFailingPackageTest() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample',test=><test/#>] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        final Path tests = Files.createDirectory(sample.resolve("test"));
        Files.writeString(tests.resolve("sample.test.mtron"), "[wrong_answer=>[run=>[start(1)],expect=>2]]");
        final var failure = assertThrows(MTronException.class, () -> InstSetTool.verify(sample));
        assertTrue(failure.getMessage().contains("FAIL  wrong_answer"), failure::getMessage);
        assertFalse(Files.exists(sample.resolve("doc")), "a failed test must leave the original package untouched");
    }

    @Test
    void collectsFailuresAcrossFilesAndChecksAuthoredExamples() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        final Path tests = Files.createDirectory(sample.resolve("test"));
        Files.writeString(tests.resolve("sample.test.mtron"), "[one=>[run=>[start(1)],expect=>1]]");
        Files.writeString(tests.resolve("second.test.mtron"), "[two=>[run=>[start(2)],expect=>3]]");
        Files.writeString(tests.resolve("empty.test.mtron"), "[=>]");
        final Path doc = Files.createDirectory(sample.resolve("doc"));
        final Path guide = doc.resolve("sample.doc.md");
        final String authored = """
                # sample

                ```mtron_pre
                1.plus(2)
                [NO_OUTPUT] throw('broken example')
                ```

                ```mtron
                throw('only text')
                ```
                """;
        Files.writeString(guide, authored);
        Files.writeString(doc.resolve("empty.md"), "  \n");
        Files.writeString(doc.resolve("sample.doc.html"), "previous");
        final var report = InstSetTool.inspect(this.directory, sample);
        assertEquals(1, report.testsPassed(), report::summary);
        assertEquals(2, report.testsFailed(), report::summary);
        assertEquals(2, report.examples(), report::summary);
        final String message = assertThrows(MTronException.class, report::check).getMessage();
        for (final String text : List.of("3 tests, 1 passed, 2 failed", "second.test.mtron", "FAIL  two",
                "expected  3", "actual    2", "empty.test.mtron", "sample.doc.md", "broken example",
                "empty.md: empty Markdown"))
            assertTrue(message.contains(text), message);
        assertFalse(message.contains("only text"), message);
        assertEquals(authored, Files.readString(guide));
        assertEquals("previous", Files.readString(doc.resolve("sample.doc.html")));
    }
}
