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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;

/** The user-defined vocabulary is written and loaded entirely in mtron. */
@Isolated("Mounts an instruction set with staged declarations")
class MtrxInstSetTest extends AbstractMetatronTest {

    private static final String M = "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>2,<1>=>3],<1>=>[<0>=>4,<1>=>5]]";
    private static final String F = "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1,<1>=>2],<1>=>[<0>=>3,<1>=>4]]";
    private static final String PACKAGE_DIRECTORY = "lib/phaseshift/mtrx";
    private static final String MODULE_SOURCE = PACKAGE_DIRECTORY + "/mtrx.instset.mtron";
    private static final String LIBRARY_FILES =
            "fsspace::[pattern=>mtrxfile:#,q=>[mimeq::[=>]],route=>[mtrxfile:=><" + PACKAGE_DIRECTORY + ">]]@~::mem/space/mtrxfile";
    private static final String LOAD_LIBRARY = "<mtrxfile:mtrx.instset.mtron>?{0}()";
    private static final Path MATRIX_PRODUCT_TEST = Path.of(PACKAGE_DIRECTORY, "test", "mtrx.test.mtron");

    @TempDir
    Path directory;

    private Machine frame;

    @BeforeEach
    void loadMtrx() {
        this.frame = Machine.current().push(f("~::mtrx_test::"));
        Machine.evaluate(LIBRARY_FILES);
        checkCodeParseApply(LOG, LOAD_LIBRARY, "noobj");
    }

    @AfterEach
    void popMtrx() {
        if (null != this.frame) this.frame.pop();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                "iden(0) % /phaseshift/mtrx/mtrx::[=>]",
                "iden(3) % /phaseshift/mtrx/mtrx::[<0>=>[<0>=>1],<1>=>[<1>=>1],<2>=>[<2>=>1]]",
                "iden(-1) % <ERROR>",
                "hada(" + M + "," + F + ") % /phaseshift/mtrx/mtrx::[<0>=>[<0>=>2,<1>=>6],<1>=>[<0>=>12,<1>=>20]]",
                M + " o " + F + " o " + F + " % /phaseshift/mtrx/mtrx::[<0>=>[<0>=>2,<1>=>12],<1>=>[<0>=>36,<1>=>80]]",
                M + " o (" + F + " o " + F
                        + ") % /phaseshift/mtrx/mtrx::[<0>=>[<0>=>2,<1>=>12],<1>=>[<0>=>36,<1>=>80]]",
                "hada(iden(2)," + F + ") % /phaseshift/mtrx/mtrx::[<0>=>[<0>=>1],<1>=>[<1>=>4]]",
                "/phaseshift/mtrx/vec::[<0>=>[<0>=>1,<1>=>2]] % <ERROR>",
                "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>leaf]] % <ERROR>"
            })
    void evaluatesMatrixExpressions(final String expression, final String expected) {
        checkCodeParseApply(LOG, expression, expected);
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
                    "before munit");
            this.checkModuleReport(module);
            assertEquals(this.frame, Machine.current(), "the runner must restore the calling frame");
            assertTrue(
                    this.frame.instset().members().stream()
                            .noneMatch(isa -> f("/phaseshift/mtrx").equals(isa.vid())),
                    "after munit");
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
        final Obj report = Machine.evaluate("munit::[module=><fixture:sample.instset.mtron>].run()");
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
        final var report = Machine.evaluate("munit::[module=><" + module + ">].run()");
        assertFalse(report.isFail(), report::toString);
        final var result = report.asRec();
        assertEquals(1L, result.at(uri("passed")).intValue(), result::toString);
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
        final var format = Machine.evaluate("munit::[module=><" + module + ">].run()>>format");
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
        checkCodeParseApply(LOG, LOAD_LIBRARY, "noobj");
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
