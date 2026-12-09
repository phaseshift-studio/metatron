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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.mach.type.instset.InstSetTool;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.util.MTronException;

/** Filesystem packages and the runtime that loads mtron instruction sets. */
@Isolated("Mounts an instruction set with staged declarations")
class InstSetTest extends AbstractMetatronTest {

    @TempDir
    Path directory;

    @Test
    void verifiesInstructionSetPackages() throws IOException {
        final String[] directoryRoots = {"lib"};
        for (final String directoryRoot : directoryRoots) {
            final Path root = Path.of(directoryRoot);
            final List<Path> packages = packageDirectories(root);
            assertFalse(packages.isEmpty(), () -> "no instruction set packages under " + root);
            assertAll(directoryRoot, packages.stream().<Executable>map(directory -> () -> InstSetTool.verify(root, directory)));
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

    @Nested
    class ModuleRuntime {
        private static final String PACKAGE_DIRECTORY = "lib/phaseshift/mtrx";
        private static final String MODULE_SOURCE = PACKAGE_DIRECTORY + "/mtrx.instset.mtron";
        private static final String LIBRARY_FILES =
                "fsspace::[pattern=>mtrxfile:#,q=>[mimeq::[=>]],route=>[mtrxfile:=><" + PACKAGE_DIRECTORY + ">]]@~::mem/space/mtrxfile";
        private static final String LOAD_LIBRARY = "import(<mtrxfile:mtrx.instset.mtron>).count()";
        private static final Path MATRIX_PRODUCT_TEST = Path.of(PACKAGE_DIRECTORY, "test", "mtrx.test.mtron");

        @TempDir
        Path directory;

        private Machine frame;

        @BeforeEach
        void loadMtrx() {
            this.frame = Machine.current().push(f("~::mtrx_test::"));
            Machine.evaluate(LIBRARY_FILES);
            checkCodeParseApply(LOG, LOAD_LIBRARY, "1");
        }

        @AfterEach
        void popMtrx() {
            if (null != this.frame) this.frame.pop();
        }

        @ParameterizedTest
        @CsvSource(delimiter = '%', value = {
                "iden(-1)",
                "/phaseshift/mtrx/vec::[<0>=>[<0>=>1,<1>=>2]]",
                "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>leaf]]"
        })
        void rejectsInvalidMatrixExpressions(final String expression) {
            checkCodeParseApply(LOG, expression, "<ERROR>");
        }

        @Test
        void readsTheBareModuleAsAFileObject() {
            final Obj value = Machine.read(f("mtrxfile:mtrx.instset.mtron"));
            final InstSet module = assertInstanceOf(InstSet.class, value, value::toString);
            assertEquals(f("/phaseshift/mtrx"), module.vid());
        }

        @Test
        void runsTheMatrixProductTest() throws IOException {
            this.checkMatrixProduct();
        }

        private void checkMatrixProduct() throws IOException {
            final var test = Machine.parse(Files.readString(MATRIX_PRODUCT_TEST))
                    .asRec()
                    .at(uri("matrix_product"))
                    .asRec();
            final var run = test.at(uri("run")).asLst().lstValue().getFirst();
            assertEquals(test.at(uri("expect")), run.apply(noobj()), MATRIX_PRODUCT_TEST::toString);
        }

        @Test
        void buildsTheMatrixModuleFromSpace() throws IOException {
            Machine.evaluate("memspace::[pattern=>/packages/#]@~::mem/space/packages");
            final var root = f("/packages/mtrx");
            final Obj isa = Machine.read(f("/phaseshift/mtrx"));
            final Obj suite = Machine.parse(Files.readString(MATRIX_PRODUCT_TEST));
            Machine.write(root.extend("instset"), isa);
            Machine.write(root.extend("test"), suite);
            final String config = "mpckg::[module=>/packages/mtrx]";
            final var members = this.frame.instset().members();

            checkCodeParseApply(LOG, "mtest::[module=>/packages/mtrx].run()>>failed", "0");
            checkCodeParseApply(LOG, config + ".test()>>passed", "7");
            checkCodeParseApply(LOG, "*/packages/mtrx/doc", "noobj");

            final Obj built = Machine.evaluate(config + ".run()");
            final InstSet installable = assertInstanceOf(InstSet.class, built, built::toString);
            assertEquals(f("/phaseshift/mtrx"), installable.vid());
            assertEquals(members, this.frame.instset().members(), "building leaves the caller's vocabulary intact");

            final Obj docs = Machine.read(root.extend("doc"));
            assertEquals(2L, docs.stream().count(), docs::toString);
            assertEquals(
                    Set.of(f("/m/web/mime/markdown"), f("/m/web/mime/html")),
                    Set.copyOf(docs.stream().map(value -> value.tid().basePath()).toList()));
            final Obj html = docs.stream()
                    .filter(value -> f("/m/web/mime/html").equals(value.tid().basePath()))
                    .findFirst().orElseThrow();
            assertTrue(html.strValue().contains("<h1>mtrx</h1>"), html::toString);

            Machine.write(root.extend("test"), Machine.parse("[bad=>[run=>[start(1)],expect=>2]]"));
            checkCodeParseApply(LOG, config + ".test()>>failed", "1");
            checkCodeParseApply(LOG, config + ".run()", "<ERROR>");
            checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);

            Machine.write(root.extend("test"), noobj());
            Machine.write(root.extend("doc"), noobj());
            checkCodeParseApply(LOG, config + ".doc().count()", "2");
            checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);
            checkCodeParseApply(LOG, "mdoc::[module=>/packages/mtrx].run().count()", "2");

            this.frame = this.frame.pop().push(f("~::mount_mtrx_build::"));
            Machine.write(f("/built-mtrx"), installable);
            checkCodeParseApply(LOG, "import(*/built-mtrx,matrix).count()", "1");
            checkCodeParseApply(LOG, "matrix:iden(1)", "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1]]");
        }

        @Test
        void runsTheModuleTestsAndReportsWireChecks() {
            this.checkModuleReport("mtrxfile:mtrx.instset.mtron");
        }

        @Test
        void documentsTheModuleFromMarkdown() throws IOException {
            this.mountFixtureFiles();
            this.copyMatrixModule();
            final String code = "mdoc::[module=><fixture:mtrx/mtrx.instset.mtron>,output=><fixture:mtrx/doc/>].run()";
            final String expected = "[markdown=><fixture:mtrx/doc/mtrx.doc.md>,html=><fixture:mtrx/doc/mtrx.doc.html>]";
            checkCodeParseApply(LOG, code, expected);
            final Path docs = this.directory.resolve("mtrx/doc");
            this.checkDocumentation(docs);
            final String html = Files.readString(docs.resolve("mtrx.doc.html"));
            checkCodeParseApply(
                    LOG, "mdoc::[module=><fixture:mtrx/mtrx.instset.mtron>,output=><fixture:mtrx/doc?append>].run()", expected);
            assertEquals(html, Files.readString(docs.resolve("mtrx.doc.html")));
            assertEquals(this.frame, Machine.current());
        }

        @Test
        void documentsAModuleOnAPeer() throws IOException {
            this.copyMatrixModule();
            try (final PeerCluster peers =
                    PeerCluster.build(1).wsServers().prefixes(f("0")).create()) {
                peers.script(
                        1,
                        "fsspace::[pattern=>fixture:#,q=>[mimeq::[=>]],route=>[fixture:=><" + this.directory
                                + ">]]@~::mem/space/fixture");
                final String code = "mdoc::[module=><//0/fixture:mtrx/mtrx.instset.mtron>";
                checkCodeParseApply(
                        LOG,
                        code + ",output=><//0/fixture:mtrx/doc/>].run()",
                        "[markdown=><//0//fixture:mtrx/doc/mtrx.doc.md>,html=><//0//fixture:mtrx/doc/mtrx.doc.html>]");
                this.checkDocumentation(this.directory.resolve("mtrx/doc"));
                final Obj report = Machine.evaluate(code + ",output=><//0/fixture:reference/>].run()");
                assertTrue(report.isRec(), report::toString);
                assertEquals(
                        "mtrx.doc.md", report.asRec().at(uri("markdown")).uriValue().name());
                this.checkDocumentation(this.directory.resolve("reference"));
            }
        }

        @Test
        void expandsPrefixedTemplatesAndDocumentsAuthoredDescriptions() throws IOException {
            this.mountFixtureFiles();
            Files.writeString(this.directory.resolve("sample.instset.mtron"), """
                    [== | [instset=>/mdoc-review,prefix=>sample] | ==]
                    |inst?#{?}<={0}(){
                      /m/instset::[pattern=>sample:#,
                        inst=>[sample:inst/lookup?uri<=int(){ <sample:cell/${_}> }]]@sample:;
                      docs::[desc=>'Returns a cell address.'].to(<sample:inst/lookup?docq>)
                    }
                    """);
            checkCodeParseApply(LOG, "import(<fixture:sample.instset.mtron>,cells).count()", "1");
            checkCodeParseApply(LOG, "1.cells:lookup()", "/mdoc-review/cell/1");
            checkCodeParseApply(
                    LOG,
                    "mdoc::[module=><fixture:sample.instset.mtron>].run()",
                    "[markdown=><fixture:sample/doc/sample.doc.md>,html=><fixture:sample/doc/sample.doc.html>]");
            final String markdown = Files.readString(this.directory.resolve("sample/doc/sample.doc.md"));
            assertTrue(markdown.contains("Returns a cell address."), () -> markdown);
        }

        @Test
        void preservesThePreviousMarkdownWhenTheHtmlDestinationCannotBeWritten() throws IOException {
            this.mountFixtureFiles();
            this.copyMatrixModule();
            final Path docs = Files.createDirectories(this.directory.resolve("mtrx/doc"));
            final Path markdown = docs.resolve("mtrx.doc.md");
            final Path html = docs.resolve("mtrx.doc.html");
            Files.writeString(markdown, "Previous Markdown");
            final FileTime oldTime = FileTime.fromMillis(1000);
            Files.setLastModifiedTime(markdown, oldTime);
            Files.writeString(html, "Previous HTML");
            assumeTrue(Files.getFileStore(html).supportsFileAttributeView("posix"));
            final var writable = Files.getPosixFilePermissions(html);
            Files.setPosixFilePermissions(html, PosixFilePermissions.fromString("r--r--r--"));
            try {
                assumeFalse(Files.isWritable(html), "the process must honor the file's read-only permissions");
                checkCodeParseApply(
                        LOG,
                        "mdoc::[module=><fixture:mtrx/mtrx.instset.mtron>,output=><fixture:mtrx/doc/>].run()",
                        "<ERROR>");
                assertEquals("Previous Markdown", Files.readString(markdown));
                assertEquals("Previous HTML", Files.readString(html));
                assertNotEquals(oldTime, Files.getLastModifiedTime(markdown), "Markdown was written and restored");
            } finally {
                Files.setPosixFilePermissions(html, writable);
            }
        }

        private void copyMatrixModule() throws IOException {
            final Path packageDirectory = Files.createDirectories(this.directory.resolve("mtrx"));
            Files.copy(Path.of(MODULE_SOURCE), packageDirectory.resolve("mtrx.instset.mtron"));
        }

        private void checkDocumentation(final Path docs) throws IOException {
            final String markdown = Files.readString(docs.resolve("mtrx.doc.md"));
            assertFalse(markdown.contains("complex multiplication"), "the matrix overload has its own contract");
            for (final String text : List.of(
                    "# mtrx",
                    "/phaseshift/mtrx",
                    "drstynx",
                    "sparse integer matrices",
                    "## Types",
                    "vec",
                    "## Instructions",
                    "iden",
                    "hada",
                    "mult",
                    "## Rewrites",
                    "iden_matrix_removal",
                    "=>iden(n::T)",
                    "## Sugars",
                    "' o '")) {
                assertTrue(markdown.contains(text), () -> "missing " + text + " in " + markdown);
            }
            final String html = Files.readString(docs.resolve("mtrx.doc.html"));
            assertTrue(html.startsWith("<!doctype html>"), () -> html);
            assertTrue(html.contains("<style>"), () -> html);
            assertTrue(html.contains("scrollbar-color: var(--primary) transparent"), () -> html);
            assertTrue(html.contains("<h1>mtrx</h1>"), () -> html);
            assertTrue(html.contains(HTMLMarkdownSerializer.toHTML(markdown)), () -> html);
        }

        @Test
        void importsAndTestsTheModuleFromAPeer() {
            this.frame = this.frame.pop().push(f("~::mtrx_peer_test::"));
            this.frame.instset().registerPrefix(f("mtrx"), f("/m/math"));
            try (final PeerCluster peers =
                    PeerCluster.build(1).wsServers().prefixes(f("0")).create()) {
                peers.script(
                        1,
                        "fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><"
                                + Path.of("").toAbsolutePath() + ">]]@~::mem/space/fs");
                final String module = "//0/fs:" + MODULE_SOURCE;
                assertTrue(
                        this.frame.instset().members().stream()
                                .noneMatch(isa -> f("/phaseshift/mtrx").equals(isa.vid())),
                        "before mtest");
                this.checkModuleReport(module);
                assertEquals(this.frame, Machine.current(), "the runner must restore the calling frame");
                assertTrue(
                        this.frame.instset().members().stream()
                                .noneMatch(isa -> f("/phaseshift/mtrx").equals(isa.vid())),
                        "after mtest");
                checkCodeParseApply(LOG, "import(<" + module + ">,psmtrx).count()", "1");
                checkCodeParseApply(LOG, "psmtrx:iden(1)", "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1]]");
                checkCodeParseApply(LOG, "psmtrx:mtrx::[<0>=>[<0>=>1]]", "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1]]");
                checkCodeParseApply(LOG, "psmtrx:mtrx::[<0>=>[<0>=>leaf]]", "<ERROR>");
                checkCodeParseApply(LOG, "*<~::instset/prefix/mtrx>", "/m/math");
                assertEquals(f("mtrx:pi"), Machine.parse("<mtrx:pi>").uriValue());
            }
        }

        @Test
        void rejectedModuleImportsLeaveTheCallerVocabularyIntact() throws IOException {
            this.mountFixtureFiles();
            this.writeFixtureModule("other", "module");
            final var before = this.frame.instset().members();
            checkCodeParseApply(LOG, "import(<fixture:sample.instset.mtron>)", "<ERROR>");
            assertEquals(before, this.frame.instset().members(), "the metadata mismatch must leave the caller unchanged");

            this.writeFixtureModule("module", "module");
            this.frame.instset().registerPrefix(f("reserved"), f("/m/math"));
            checkCodeParseApply(LOG, "import(<fixture:sample.instset.mtron>,reserved)", "<ERROR>");
            assertEquals(before, this.frame.instset().members(), "the conflicting prefix must leave the caller unchanged");
            checkCodeParseApply(LOG, "*<~::instset/prefix/reserved>", "/m/math");
            checkCodeParseApply(LOG, "import(<fixture:sample.instset.mtron>,accepted).count()", "1");
        }

        @Test
        void reportsCasesFromBothFilesAndRestoresTheCallingFrame() throws IOException {
            this.mountFixtureFiles();
            this.writeFixtureModule("module", "module");
            final Path tests = Files.createDirectory(this.directory.resolve("test"));
            Files.writeString(
                    tests.resolve("first.test.mtron"), "[shared=>[run=>[start(1).push(~::case_child::)],expect=>1]]");
            Files.writeString(tests.resolve("second.test.mtron"), "[shared=>[run=>[start(2)],expect=>2]]");
            final Obj routes = Machine.read(f("~::route"));
            final Obj report = Machine.evaluate("mtest::[module=><fixture:sample.instset.mtron>].run()");
            assertFalse(report.isFail(), report::toString);
            assertEquals(this.frame, Machine.current(), "a test that pushes must restore the caller");
            assertEquals(routes, Machine.read(f("~::route")), "the suite must leave no route in the caller");
            assertEquals(2L, report.asRec().at(uri("passed")).intValue(), report::toString);
            assertEquals(
                    List.of("first.test.mtron", "second.test.mtron"),
                    report.asRec().at(uri("cases")).asLst().lstValue().stream()
                            .map(entry -> entry.asRec().at(uri("source")).uriValue().name())
                            .toList());
        }

        private void mountFixtureFiles() {
            Machine.evaluate("fsspace::[pattern=>fixture:#,q=>[mimeq::[=>]],route=>[fixture:=><" + this.directory
                    + ">]]@~::mem/space/fixture");
        }

        private void writeFixtureModule(final String declared, final String actual) throws IOException {
            Files.writeString(this.directory.resolve("sample.instset.mtron"), """
                    [== | [instset=>/munit-review/%s,test=><test/#>] | ==]
                    |inst?{?}(){ /m/instset::[pattern=>/munit-review/%s/#]@/munit-review/%s }
                    """.formatted(declared, actual, actual));
        }

        private void checkModuleReport(final String module) {
            final var report = Machine.evaluate("mtest::[module=><" + module + ">].run()");
            assertFalse(report.isFail(), report::toString);
            final var result = report.asRec();
            assertEquals(7L, result.at(uri("passed")).intValue(), result::toString);
            assertEquals(0L, result.at(uri("failed")).intValue(), result::toString);
            final var wire = result.at(uri("wire")).asRec();
            assertTrue(
                    wire.at(uri("instset"))
                            .asLst()
                            .lstValue()
                            .getFirst()
                            .asRec()
                            .at(uri("friendly"))
                            .boolValue(),
                    wire::toString);
            assertEquals(true, wire.at(uri("friendly")).boolValue(), wire::toString);
            assertEquals(2, wire.at(uri("type")).asLst().lstValue().size());
            assertEquals(3, wire.at(uri("inst")).asLst().lstValue().size());
            assertEquals(1, wire.at(uri("sugar")).asLst().lstValue().size());
            assertEquals(1, wire.at(uri("rewrite")).asLst().lstValue().size());
            final var format = Machine.evaluate("mtest::[module=><" + module + ">].run()>>format");
            assertTrue(format.isStr() && format.strValue().contains("PASS  matrix_product"), format::toString);
        }

        @Test
        void rewritesOnlyMatchingIdentityProducts() {
            final String left = "/phaseshift/mtrx/inst/iden(2).mult(/phaseshift/mtrx/inst/iden(";
            final Code same = Machine.parse(left + "2))").asCode();
            final Code different = Machine.parse(left + "3))").asCode();
            final Code rewritten = this.frame.compiler().rewriter().apply(same);
            assertEquals(1, rewritten.insts().size());
            assertEquals(2L, rewritten.insts().getFirst().arg(0).intValue(), rewritten::toString);
            final Code plan = this.frame.compiler().rewriter().apply(different);
            assertEquals(2, plan.insts().size(), plan::toString);
        }

        @Test
        void namesTheMountedVocabulary() {
            checkCodeParseApply(LOG, "import(/phaseshift/mtrx,matrix).count()", "0");
            checkCodeParseApply(LOG, "matrix:iden(1)", "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1]]");
            checkCodeParseApply(LOG, "import(/phaseshift/missing_matrix,missing_matrix)", "<ERROR>");
            checkCodeParseApply(LOG, "*<::instset/prefix/missing_matrix>.count()", "0");
        }

        @Test
        void roundTripsTheVocabularyIntoASiblingFrame() throws IOException {
            final Machine parent = this.frame.pop();
            this.frame = null;
            assertTrue(Machine.parse("1 o 2").isFail(), "the sugar is absent outside the mounting frame");
            assertEquals(
                    0,
                    parent.instset().insts().stream()
                            .filter(inst -> f("/phaseshift/mtrx/mtrx")
                                    .equals(inst.tid().dom().basePath()))
                            .count(),
                    "the matrix product overload is absent outside the mounting frame");
            this.frame = parent.push(f("~::mtrx_save::"));
            final String fs =
                    "fsspace::[pattern=>snapshot:#,route=>[snapshot:=><" + this.directory + ">]]@~::mem/space/snapshot";
            Machine.evaluate(fs);
            Machine.evaluate(LIBRARY_FILES);
            checkCodeParseApply(LOG, LOAD_LIBRARY, "1");
            Machine.evaluate("*/phaseshift/mtrx.to(<snapshot:mtrx.instset.mtron>)");
            assertTrue(Files.isRegularFile(this.directory.resolve("mtrx.instset.mtron")), "the instruction set was saved");
            this.frame.pop();
            this.frame = parent.push(f("~::mtrx_restore::"));
            Machine.evaluate(fs);
            final var restored = Machine.evaluate("source(<snapshot:mtrx.instset.mtron>.as(bytes::T).as(str::T))");
            assertFalse(restored.isFail(), restored::toString);
            this.checkMatrixProduct();
        }
    }
}
