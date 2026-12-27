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

import static org.junit.jupiter.api.DynamicTest.dynamicTest;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.instset.MTest;
import studio.phaseshift.metatron.isa.m.type.Rec;

/**
 * Run every instruction set package in the library.
 */
@Isolated("Runs module tests and documentation examples in disposable frames")
class ModulesTest extends AbstractMetatronTest {

    @TempDir
    Path directory;

    @TestFactory
    @Execution(ExecutionMode.SAME_THREAD)
    List<DynamicTest> verifiesInstructionSetPackages() throws IOException {
        final Path root = Path.of("lib");
        final List<Path> packages = packageDirectories(root);
        assertFalse(packages.isEmpty(), () -> "no instruction set packages under " + root);
        final List<Rec> reports = new ArrayList<>();
        return packages.stream().map(directory -> dynamicTest(directory.toString(), () -> {
            final Machine frame = Machine.current().push();
            try {
                Machine.evaluate("fsspace::[pattern=>lib:#,q=>[mimeq::[=>]],route=>[lib:=><lib/>]]@~::mem/space/lib");
                var address = f("lib:");
                for (final Path segment : root.relativize(directory)) address = address.extend(segment.toString());
                final Rec report = MTest.run(address.extend(directory.getFileName() + ".instset.mtron"));
                reports.add(report);
                final String table = report.atDirect(uri("format")).strValue();
                System.out.println(table);
                assertTrue(report.atDirect(uri("success")).boolValue(), table);
            } finally {
                frame.pop();
                if (reports.size() == packages.size()) System.out.println(MTest.summary(reports));
            }
        })).toList();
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
}
