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

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MODULE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.HTML_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MARKDOWN_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

/**
 * DECLARED BY ONE INSTRUCTION SET, ADDRESSED BY ANOTHER — the two facts an instruction has, and the reason a
 * contract contributed to another set's operation must be recorded by its AUTHOR as well as placed at its
 * ADDRESS.
 * <p>
 * Memory routes an instruction write to the most specific instruction set ("the most specific gains the
 * write"), so a set that declares {@code as?datetime<=str} has that contract placed in /m's table — /m's
 * address — while the declaration was made by /m/math. The address cannot say who wrote it: the tid is
 * the shared operation's, and the docs follow the object into the address owner's {@code ?docq} space. What
 * can say it is the declaring set's own {@code inst} list, which this test asserts for both ways an instruction
 * set declares one — a row in its setup's {@code inst} list, and a row a TYPE it registers declared through
 * the builder.
 * <p>
 * The stores here are throwaway instruction sets mounted inside a pushed frame, so the machine's real
 * vocabulary is never written and everything leaves with the frame.
 */
@Isolated("Temporarily changes the process-wide staged writes")
public class InstSetDeclarationTest extends AbstractMetatronTest {

    private static final fURI OWNER_ISA = f("/t/decl/owner");
    private static final fURI AUTHOR_ISA = f("/t/decl/author");

    private static InstSet store(final fURI vid, final java.util.Map<Obj, Obj> jvm) {
        return new AbstractInstSet(jvm, INSTSET_TID, vid) {
        };
    }

    private static InstSet library(final fURI vid) {
        return store(vid, mutableMap(uri(PATTERN), uri(vid.extend(ALL))));
    }

    private static void mount(final InstSet isa) {
        InstSet.mount(isa);
        isa.setup();
    }

    /** the set's own declaration list — the record of what it PROVIDED, as opposed to what it addresses. */
    private static List<Inst> declared(final InstSet isa) {
        final Obj list = isa.jvm().get(uri(INST));
        if (null == list || list.isNoObj())
            return List.of();
        assertTrue(list.isLst(), "a declaration list is a lst");
        return list.lstValue().stream().filter(Obj::isInst).<Inst>map(Obj::as).toList();
    }

    private static boolean holds(final Iterable<Inst> insts, final Inst inst) {
        for (final Inst candidate : insts)
            if (candidate.tid().toString().equals(inst.tid().toString()))
                return true;
        return false;
    }

    @Test
    void declaredInfixFollowsTheCurrentInstructionSet() {
        final String expression = "1 combine 2";
        final Machine child = Machine.current().push(f("~::infix_test::"));
        try {
            assertTrue(Machine.parse(expression).isFail());
            final InstSet author = library(AUTHOR_ISA);
            child.instset().refer(author);
            assertTrue(Machine.parse(expression).isFail());
            author.jvm().put(uri(SUGAR), lst(lst(str("combine"), uri("/m/inst/plus"))));
            author.changed();
            final Obj parsed = Machine.parse(expression);
            assertFalse(parsed.isFail(), parsed::toString);
            assertEquals(parsed, Machine.parse(expression));
            author.jvm().remove(uri(SUGAR));
            author.changed();
            assertTrue(Machine.parse(expression).isFail());
        } finally {
            child.pop();
        }
    }

    @Test
    public void testADeclarationAtAnotherSetsAddressIsRecordedByItsAuthor() {
        final Machine child = Machine.current().push(f("~::isa_declaration::"));
        try {
            final InstSet owner = library(OWNER_ISA);
            mount(owner);
            // an instruction the AUTHOR declares, at the OWNER's operation address
            final Inst echo = instC(OWNER_ISA.extend("inst/echo").dom(INT_TID).rng(INT_TID), lst(), (lhs, inst) -> lhs);
            final InstSet author = store(AUTHOR_ISA, mutableMap(
                    uri(PATTERN), uri(AUTHOR_ISA.extend(ALL)),
                    uri(INST), lst(echo)));
            mount(author);

            assertTrue(holds(owner.insts(), echo), "the address owner holds the contract — jurisdiction is unchanged");
            assertFalse(holds(author.insts(), echo), "and the author's own table does not: memory routed by address");
            assertTrue(holds(declared(author), echo), "the author still records that it PROVIDED the contract");
            assertFalse(holds(declared(owner), echo), "the address owner does not record it as its own declaration");
        } finally {
            child.pop();
        }
    }

    @Test
    public void testATypeDeclaredInstructionIsRecordedByTheSetThatRegistersTheType() {
        final List<PendingWrites.Write> inheritedWrites = PendingWrites.writes();
        final Machine child = Machine.current().push(f("~::isa_type_declaration::"));
        try {
            final InstSet owner = library(OWNER_ISA);
            mount(owner);
            // a contract declared through a TYPE's builder: create() STAGES the write (PendingWrites) and stages
            // the declaration against the type's address; the set that registers the type drains the declaration
            // into its own `inst` list, and the queue publishes the write at the owner's address on the next
            // drain — the same order a boot follows, which is why the test drains explicitly here.
            final Inst cast = instC(OWNER_ISA.extend("inst/cast").dom(INT_TID).rng(STR_TID), lst(), (lhs, inst) -> lhs);
            final Type widget = TypeBuilder.build()
                    .tid(REC_TID)
                    .vid(AUTHOR_ISA.extend("widget"))
                    .inst(cast)
                    .create();
            final InstSet author = store(AUTHOR_ISA, mutableMap(
                    uri(PATTERN), uri(AUTHOR_ISA.extend(ALL)),
                    uri(TYPE), lst(widget)));
            mount(author);
            PendingWrites.drainRest();

            assertTrue(holds(owner.insts(), cast), "the address owner holds the builder-declared contract");
            assertFalse(holds(author.insts(), cast), "the author's table does not");
            assertTrue(holds(declared(author), cast), "the set that REGISTERED THE TYPE records the type's contract");
        } finally {
            PendingWrites.clear();
            inheritedWrites.forEach(write -> PendingWrites.write(write.address(), write.value()));
            child.pop();
        }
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

        @Test
        void readsTheBareModuleAsAFileObject() {
            final Obj value = Machine.read(f("mtrxfile:mtrx.instset.mtron"));
            final InstSet module = assertInstanceOf(InstSet.class, value, value::toString);
            assertEquals(f("/phaseshift/mtrx"), module.vid());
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
            final var root = f("/packages/mtrx");
            final Obj isa = Machine.read(f("/phaseshift/mtrx"));
            final Obj suite = Machine.parse(Files.readString(MATRIX_PRODUCT_TEST));
            this.frame = this.frame.pop().push(f("~::build_mtrx_from_space::"));
            Machine.evaluate("memspace::[pattern=>/packages/#]@~::mem/space/packages");
            Machine.write(root.extend("instset"), isa);
            Machine.write(root.extend("test"), suite);
            final String config = "mpckg::[module=>/packages/mtrx]";
            final var members = this.frame.instset().members();
            assertFalse(members.stream().anyMatch(member -> f("/phaseshift/mtrx").equals(member.vid())),
                        "the caller starts without the matrix vocabulary");

            checkCodeParseApply(LOG, "mtest::[module=>/packages/mtrx].run()>>failed", "0");
            checkCodeParseApply(LOG, config + ".test()>>passed", Integer.toString(suite.asRec().jvm().size()));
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

            // Rebuild a module whose previous docs are a bag inside a stored record, list or bag.
            final var packed = rec(
                    uri("instset"), isa,
                    uri("test"), suite,
                    uri("doc"), objs(str("# Old", MARKDOWN_TID, null), str("<html><body>Old</body></html>", HTML_TID, null)));
            Machine.write(f("/packages/packed"), packed);
            Machine.write(f("/packages/indexed"), lst(packed));
            Machine.write(f("/packages/keyed"), objs(rel(uri("first"), packed), rel(uri("second"), str("keep"))));
            for (final String path : List.of("/packages/packed", "/packages/indexed/0", "/packages/keyed/first")) {
                final Obj rebuilt = Machine.evaluate("mpckg::[module=>" + path + "].run()");
                assertInstanceOf(InstSet.class, rebuilt, rebuilt::toString);
                checkEquality(LOG, docs, Machine.read(f(path).extend("doc")), true);
            }
            checkCodeParseApply(LOG, "*/packages/keyed/second", "'keep'");

            final Inst cast = Machine.read(AS_INST_TID.dom(MARKDOWN_TID).rng(HTML_TID)).stream()
                    .filter(Obj::isObjInst)
                    .map(Obj::asInst)
                    .findFirst()
                    .orElseThrow();
            final Machine brokenHtml = this.frame.push(f("~::broken_html::"));
            try {
                Machine.evaluate("memspace::[pattern=>/m/inst/as]@~::mem/space/cast_override");
                Machine.write(AS_INST_TID, cast.f(Inst.f.of((lhs, inst) -> studio.phaseshift.metatron.isa.m.type.impl.MFail.fail("HTML conversion failed"))));
                final Obj failed = Machine.evaluate(config + ".run()");
                assertTrue(failed.isFail() && failed.toString().contains("HTML conversion failed"), failed::toString);
                checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);
            } finally {
                brokenHtml.pop();
            }

            final var moduleType = Machine.read(MODULE_TID).asType();
            final Machine brokenModule = this.frame.push(f("~::broken_module::"));
            try {
                Machine.evaluate("memspace::[pattern=>/m/module]@~::mem/space/module_override");
                Machine.write(MODULE_TID, moduleType.predicate(instLambda((lhs, inst) -> noobj())));
                checkCodeParseApply(LOG, config + ".run()", "<ERROR>");
                checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);
            } finally {
                brokenModule.pop();
            }

            Machine.write(root.extend("test"), Machine.parse("[bad=>[run=>[start(1)],expect=>2]]"));
            checkCodeParseApply(LOG, config + ".test()>>failed", "1");
            checkCodeParseApply(LOG, config + ".run()", "<ERROR>");
            checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);

            Machine.write(root.extend("test"), noobj());
            Machine.write(root.extend("doc"), noobj());
            checkCodeParseApply(LOG, config + ".doc().count()", "2");
            checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);
            checkCodeParseApply(LOG, "mdoc::[module=>/packages/mtrx].run().count()", "2");
            checkCodeParseApply(
                    LOG, "mdoc::[module=>/packages/mtrx,output=>unrouted-doc:/reference].run()", "<ERROR>");
            checkEquality(LOG, docs, Machine.read(root.extend("doc")), true);

            this.frame = this.frame.pop().push(f("~::mount_mtrx_build::"));
            Machine.write(f("/built-mtrx"), installable);
            checkCodeParseApply(LOG, "import(*/built-mtrx,matrix).count()", "1");
            checkCodeParseApply(LOG, "matrix:iden(1)", "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1]]");
        }

        @Test
        void buildsFromOneFileInstallerEvaluation() throws IOException {
            this.mountFixtureFiles();
            Machine.evaluate("memspace::[pattern=>/package-build/#]@~::mem/space/package-build");
            Machine.evaluate("/package-build/installer_runs -> 0");
            Files.writeString(this.directory.resolve("sample.instset.mtron"), """
                    [== | [instset=>/package-build-fixture,desc=>'sample',test=><test/#>] | ==]
                    |inst?{?}(){
                      */package-build/installer_runs.plus(1).to(/package-build/installer_runs);
                      /m/instset::[pattern=>/package-build-fixture/#]@/package-build-fixture
                    }
                    """);
            final Path tests = Files.createDirectory(this.directory.resolve("test"));
            Files.writeString(tests.resolve("sample.test.mtron"), "[sample=>[run=>[start(3)],expect=>3]]");

            final Obj built = Machine.evaluate("mpckg::[module=><fixture:sample.instset.mtron>].run()");
            assertInstanceOf(InstSet.class, built, built::toString);
            checkCodeParseApply(LOG, "*/package-build/installer_runs", "1");
            assertTrue(Files.readString(this.directory.resolve("sample/doc/sample.doc.html")).contains("<h1>sample</h1>"));
        }

        @Test
        void buildsTheFirstHtmlAndRunsTheGuideOnce() throws IOException {
            this.mountFixtureFiles();
            Machine.evaluate("memspace::[pattern=>/package-build/#]@~::mem/space/package-build");
            Machine.evaluate("/package-build/guide_runs -> 0");
            final Path sample = Files.createDirectory(this.directory.resolve("sample"));
            Files.writeString(sample.resolve("sample.instset.mtron"), """
                    [== | [instset=>/sample,desc=>'sample'] | ==]
                    /m/instset::[pattern=>/sample/#]@/sample
                    """);
            final Path doc = Files.createDirectory(sample.resolve("doc"));
            final Path guide = doc.resolve("sample.doc.md");
            Files.writeString(guide, """
                    # sample

                    ```mtron_pre
                    */package-build/guide_runs.plus(1).to(/package-build/guide_runs)
                    ```
                    """);
            final String build = "mpckg::[module=><fixture:sample/sample.instset.mtron>].run()";
            final Obj built = Machine.evaluate(build);
            assertInstanceOf(InstSet.class, built, built::toString);
            checkCodeParseApply(LOG, "*/package-build/guide_runs", "1");
            final Path html = doc.resolve("sample.doc.html");
            final String published = Files.readString(html);
            Files.writeString(guide, "```mtron_pre\nthrow('broken')\n```\n");
            checkCodeParseApply(LOG, build, "<ERROR>");
            assertEquals(published, Files.readString(html));
        }

        @Test
        @Disabled("hangs on main too, past JUnit's timeout interrupt (Marko, 2026-12-26); follow-up task_06e59c25 finds where it blocks")
        void buildsFromAPeerSpace() {
            try (final PeerCluster peers = PeerCluster.build(1).wsServers().prefixes(f("0")).create()) {
                final Machine parser = this.frame.push(f("~::parse_peer_setup::"));
                final Obj setup;
                try {
                    setup = Machine.parse("""
                                                  memspace::[pattern=>/packages/#]@~::mem/space/packages;
                                                  /packages/example/instset -> /m/instset::[pattern=>/peer-build-example/#]@/peer-build-example;
                                                  /packages/example/test -> mtest_test::[sample=>[run=>[start(3)],expect=>3]]
                                                  """);
                } finally {
                    parser.pop();
                }
                final Obj loaded = peers.node(1).eval(setup);
                assertFalse(loaded.isFail(), loaded::toString);
                final String config = "mpckg::[module=><//0/packages/example>]";
                final var members = this.frame.instset().members();
                assertFalse(members.stream().anyMatch(isa -> f("/peer-build-example").equals(isa.vid())),
                            "the peer fixture leaves the caller's vocabulary intact");
                checkCodeParseApply(LOG, config + ".test()>>passed", "1");
                assertEquals(members, this.frame.instset().members(), "testing leaves the caller's vocabulary intact");
                final Obj built = Machine.evaluate(config + ".run()");
                assertEquals(f("/peer-build-example"), assertInstanceOf(InstSet.class, built, built::toString).vid());
                checkCodeParseApply(LOG, "*//0/packages/example/doc.count()", "2");
                assertEquals(members, this.frame.instset().members(), "building leaves the caller's vocabulary intact");
            }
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
                        "[markdown=><//0:::fixture:mtrx/doc/mtrx.doc.md>,html=><//0:::fixture:mtrx/doc/mtrx.doc.html>]");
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
                assertEquals(oldTime, Files.getLastModifiedTime(markdown), "authored Markdown is left untouched");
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
            assertTrue(html.contains("metatron.phaseshift.studio/css/metatron.css"), () -> html);
            assertTrue(html.contains("metatron.phaseshift.studio/highlight/highlight.min.js"), () -> html);
            assertTrue(html.contains("metatron.phaseshift.studio/highlight/languages/mtron.min.js"), () -> html);
            assertTrue(html.contains("hljs.highlightAll()"), () -> html);
            assertTrue(html.contains("<h1>mtrx</h1>"), () -> html);
            assertTrue(html.contains("<details class=\"module-reference\" open>"), () -> html);
            assertTrue(html.contains("data-name=\"iden\"") && html.contains("iden_matrix_removal"), () -> html);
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
            final Path docs = Files.createDirectories(this.directory.resolve("sample/doc"));
            Files.writeString(docs.resolve("sample.doc.md"), "```mtron_pre\n1.plus(2)\n```\n");
            Files.writeString(Files.createDirectory(this.directory.resolve("doc")).resolve("other.md"),
                    "```mtron_pre\nthrow('unrelated')\n```\n");
            final Obj routes = Machine.read(f("~::route"));
            final Obj report = Machine.evaluate("mtest::[module=><fixture:sample.instset.mtron>].run()");
            assertFalse(report.isFail(), report::toString);
            assertEquals(this.frame, Machine.current(), "a test that pushes must restore the caller");
            assertEquals(routes, Machine.read(f("~::route")), "the suite must leave no route in the caller");
            assertEquals(2L, report.asRec().at(uri("passed")).intValue(), report::toString);
            assertTrue(report.asRec().at(uri("success")).boolValue(), report::toString);
            assertEquals(1L, report.asRec().at(uri("doc")).asRec().at(uri("passed")).intValue(), report::toString);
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
            assertTrue(result.at(uri("passed")).intValue() > 0, result::toString);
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
            assertTrue(format.isStr() && format.strValue().contains("│ Tests") && format.strValue().contains("│ Examples"), format::toString);
        }

        @Test
        void rewritesOnlyMatchingIdentityProducts() {
            final String left = "/phaseshift/mtrx/inst/iden(2).mult(/phaseshift/mtrx/inst/iden(";
            final Code same = Machine.parse(left + "2))").asCode();
            final Code different = Machine.parse(left + "3))").asCode();
            final Code rewritten = this.frame.compiler().process().rewriter().apply(same);
            assertEquals(1, rewritten.insts().size());
            assertEquals(2L, rewritten.insts().getFirst().arg(0).intValue(), rewritten::toString);
            final Code plan = this.frame.compiler().process().rewriter().apply(different);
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
