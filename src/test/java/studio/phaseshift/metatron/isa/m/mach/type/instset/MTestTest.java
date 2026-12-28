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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;

@Isolated("Mounts temporary module packages")
class MTestTest extends AbstractMetatronTest {

    @Test
    void wireReportIdentifiesAnInstructionWithAJavaBody() {
        final var nativeInst = InstBuilder.build()
                .tid(f("/wire-test/inst/native"))
                .dom(INT_TID)
                .rng(INT_TID)
                .argLst()
                .body((lhs, inst) -> lhs)
                .create();
        final var isa = new AbstractInstSet(mutableMap(uri(INST), lst(nativeInst)), INSTSET_TID, f("/wire-test")) {
            @Override
            public void setup() {}
        };
        final var report = MTest.wireReport(isa, Machine.current());
        final var check = report.at(uri(INST)).asLst().lstValue().getFirst().asRec();
        assertEquals(false, report.at(uri("friendly")).boolValue(), report::toString);
        assertEquals(false, check.at(uri("friendly")).boolValue(), check::toString);
        assertEquals("contains a Java function", check.at(uri("message")).strValue());
    }

    @TempDir
    Path directory;

    private Rec verify() {
        final Machine frame = Machine.current().push();
        try {
            Machine.evaluate("fsspace::[pattern=>lib:#,q=>[mimeq::[=>]],route=>[lib:=><" + this.directory
                    + ">]]@~::mem/space/lib");
            final var report = Machine.evaluate("mtest::[module=><lib:sample/sample.instset.mtron>].run()");
            assertTrue(report.isRec(), report::toString);
            return report.asRec();
        } finally {
            frame.pop();
        }
    }

    @Test
    void observesOnlyExecutedContractsAndReportsMissingDescriptions() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,prefix=>s,desc=>'sample'] | ==]
                /m/instset::[pattern=>s:#,type=>[int::T@s:used,int::T@s:unused],
                  inst=>[s:inst/plusone?int<=int(){plus(1)},s:inst/plusone?str<=str(){_},
                         s:inst/reject?int<=int(){throw('rejected')},
                         s:inst/echo?int<=int(amount=>int::T){*amount}]]@s:;
                docs::[desc=>'Increment.',rng=>'The successor.']@<s:inst/plusone?int<=int&docq>;
                docs::[desc=>'',dom=>'Text.']@<s:inst/plusone?str<=str&docq>;
                decs::[=>]@<s:inst/plusone?int<=int&decq>
                """);
        Files.writeString(Files.createDirectory(sample.resolve("test")).resolve("cases.test.mtron"), """
                [inc=>[run=>[start(2)./sample/inst/plusone()],expect=>3],
                 rejected=>[run=>"2./sample/inst/reject()",expect=>fail::T],
                 literal=>[run=>"/sample/used::2",expect=>/sample/used::2],
                 mention=>[run=>[start('/sample/inst/echo')],expect=>'/sample/inst/echo'],
                 doc=>[run=>"*</sample/inst/plusone?int<=int&docq>.>>desc",expect=>'Increment.'],
                 claim=>[run=>"*</sample/inst/plusone?int<=int&decq>.>>obj.count()",expect=>1]]
                """);
        final Rec report = verify();
        final String table = report.atDirect(uri("format")).strValue();
        assertTrue(report.atDirect(uri("success")).boolValue(), table);
        final Rec coverage = report.atDirect(uri("coverage"));
        assertEquals(2, coverage.atDirect(uri("inst")).asRec().atDirect(uri("covered")).intValue(), table);
        assertEquals(1, coverage.atDirect(uri("type")).asRec().atDirect(uri("covered")).intValue(), table);
        assertTrue(table.contains("/sample/unused"), table);
        assertTrue(table.contains("no dom description provided for plusone?int<=int"), table);
        assertFalse(table.contains("no rng description provided for plusone?int<=int"), table);
        assertTrue(table.contains("no argument amount description provided for echo"), table);
        assertTrue(table.contains("no description provided for plusone?str<=str"), table);
        assertFalse(table.contains("no dom description provided for plusone?str<=str"), table);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "missing % none",
            "step % multiple matches"
    })
    void rejectsUnresolvedDeclarations(final String name, final String reason) throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,prefix=>s,desc=>'sample'] | ==]
                /m/instset::[pattern=>s:#,inst=>[s:inst/step?int<=int(){plus(1)},
                    s:inst/step?int<=int(n=>int::T){plus(*n)}]]@s:;
                decs::[=>]@<s:inst/%s?int<=int&decq>
                """.formatted(name));
        final String table = failure();
        assertTrue(table.contains("expected one object") && table.contains(reason), table);
    }

    @Test
    void countsASpecializedCallAgainstItsDeclaration() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,prefix=>s,desc=>'sample'] | ==]
                /m/instset::[pattern=>s:#,inst=>[s:inst/dimension?int<=#{?}(n=>nat::T){*n}]]@s:
                """);
        Files.writeString(Files.createDirectory(sample.resolve("test")).resolve("cases.test.mtron"), """
                [size=>[run=>[dimension(3)],expect=>3]]
                """);
        final Rec report = verify();
        final String table = report.atDirect(uri("format")).strValue();
        assertTrue(report.atDirect(uri("success")).boolValue(), table);
        final Rec coverage = report.atDirect(uri("coverage"));
        assertEquals(1, coverage.atDirect(uri("inst")).asRec().atDirect(uri("covered")).intValue(), table);
    }

    private String failure() {
        final Rec report = verify();
        final String table = report.atDirect(uri("format")).strValue();
        assertFalse(report.atDirect(uri("success")).boolValue(), table);
        return table;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "noobj % expected a module header",
            "[== | [instset=>/sample] | ==] % expected a module header",
            "[== | [instset=>/sample,desc=>sample] | ==] % expected a module header",
            "[== | [instset=>/sample,desc=>'sample',author=>'author'] | ==] % expected a module header",
            "[== | [instset=>/sample,desc=>'sample',icon=><../outside.svg>] | ==] % expected a module-local SVG filename",
            "[== | [instset=>/other,desc=>'sample'] | ==] % does not match package directory"
    })
    void rejectsInvalidPackageHeaders(final String header, final String diagnostic) throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), header);
        final String failure = failure();
        assertTrue(failure.contains(diagnostic), failure);
    }

    @Test
    void reportsMissingOptionalPackageEntries() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        final var report = verify();
        assertTrue(report.atDirect(uri("success")).boolValue(), report.atDirect(uri("format")).strValue());
        assertEquals(f("/sample"), report.atDirect(uri("instset")).uriValue());
        assertEquals(List.of("missing doc/ directory", "missing header field author", "missing header field prefix",
                             "missing header field test", "missing test/ directory"),
                report.atDirect(uri("warnings")).asLst().lstValue().stream()
                        .map(value -> value.strValue()).sorted().toList());
        assertEquals(0L, report.atDirect(uri("passed")).intValue());
        assertFalse(Files.exists(sample.resolve("doc")), "verification must not publish documentation");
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
            Files.writeString(sample.resolve("sample.instset.mtron"), "[== | [instset=>/sample,desc=>'sample'] | ==]\n/m/instset::[pattern=>/sample/#]@/sample");
            final Path subdirectory = Files.createDirectory(sample.resolve(child));
            if ("sample.doc.html".equals(missing)) Files.writeString(subdirectory.resolve("sample.doc.md"), "# sample");
        }
        final String failure = failure();
        assertTrue(failure.contains(missing), failure);
    }

    @Test
    void rejectsBrokenDocumentationEvenWhenEveryTestPasses() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        Files.writeString(Files.createDirectory(sample.resolve("test")).resolve("sample.test.mtron"),
                "[one=>[run=>[start(1)],expect=>1]]");
        final Path docs = Files.createDirectory(sample.resolve("doc"));
        Files.writeString(docs.resolve("sample.doc.html"), "previous");
        Files.writeString(docs.resolve("sample.doc.md"), """
                ```mtron_pre
                [ERROR] 1.plus(2)
                ```
                """);
        final Rec report = verify();
        assertEquals(0, report.atDirect(uri("failed")).intValue());
        assertFalse(report.atDirect(uri("success")).boolValue());
        assertEquals(1, report.atDirect(uri("doc")).asRec().atDirect(uri("failed")).intValue());
        assertTrue(report.atDirect(uri("format")).strValue().contains("expected an error, got 3"));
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
        final String failure = failure();
        assertTrue(failure.contains("FAIL  wrong_answer"), failure);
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
        final var report = verify();
        assertEquals(1, report.atDirect(uri("passed")).intValue(), report::toString);
        assertEquals(2, report.atDirect(uri("failed")).intValue(), report::toString);
        assertEquals(2, report.atDirect(uri("doc")).asRec().atDirect(uri("examples")).intValue(), report::toString);
        final String message = report.atDirect(uri("format")).strValue();
        assertFalse(report.atDirect(uri("success")).boolValue(), message);
        assertEquals(3, report.atDirect(uri("total")).intValue(), message);
        final Rec docReport = report.atDirect(uri("doc"));
        assertEquals(2, docReport.atDirect(uri("files")).intValue(), message);
        assertEquals(1, docReport.atDirect(uri("passed")).intValue(), message);
        assertEquals(1, docReport.atDirect(uri("failed")).intValue(), message);
        for (final String text : List.of("│ Tests          │      3 │      1 │      2 │", "second.test.mtron", "FAIL  two",
                "expected  3", "actual    2", "empty.test.mtron", "sample.doc.md", "broken example",
                "empty.md: empty Markdown"))
            assertTrue(message.contains(text), message);
        assertFalse(message.contains("only text"), message);
        assertEquals(authored, Files.readString(guide));
        assertEquals("previous", Files.readString(doc.resolve("sample.doc.html")));
    }

    @Test
    void aggregatesSuccessfulAndFailedModules() throws IOException {
        final Path sample = Files.createDirectory(this.directory.resolve("sample"));
        Files.writeString(sample.resolve("sample.instset.mtron"), """
                [== | [instset=>/sample,desc=>'sample'] | ==]
                /m/instset::[pattern=>/sample/#]@/sample
                """);
        final Path test = Files.createDirectory(sample.resolve("test")).resolve("sample.test.mtron");
        Files.writeString(test, "[one=>[run=>[start(1)],expect=>1]]");
        final Path doc = Files.createDirectory(sample.resolve("doc"));
        Files.writeString(doc.resolve("sample.doc.html"), "previous");
        final Path guide = doc.resolve("sample.doc.md");
        Files.writeString(guide, "```mtron_pre\n1.plus(2)\n```\n");
        final Rec passing = verify();
        Files.writeString(test, "[one=>[run=>[start(1)],expect=>2]]");
        Files.writeString(guide, "```mtron_pre\nthrow('example')\n```\n");
        final String summary = MTest.summary(List.of(passing, verify()));
        assertTrue(summary.contains("Modules: 2   Failed modules: 1"), summary);
        assertTrue(summary.contains("│ Tests          │      2 │      1 │      1 │"), summary);
        assertTrue(summary.contains("│ Examples       │      2 │      1 │      1 │"), summary);
        assertTrue(summary.contains("│ Total          │      4 │      2 │      2 │"), summary);
    }
}
