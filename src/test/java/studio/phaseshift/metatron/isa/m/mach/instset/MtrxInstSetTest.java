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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

/** The user-defined vocabulary is written and loaded entirely in mtron. */
@Isolated("Mounts an instruction set with staged declarations")
class MtrxInstSetTest extends AbstractMetatronTest {

    private static final String M = "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>2,<1>=>3],<1>=>[<0>=>4,<1>=>5]]";
    private static final String F = "/phaseshift/mtrx/mtrx::[<0>=>[<0>=>1,<1>=>2],<1>=>[<0>=>3,<1>=>4]]";
    private static final String LIBRARY_FILES =
            "fsspace::[pattern=>mtrxfile:#,q=>[mimeq::[=>]],route=>[mtrxfile:=><lib/phaseshift>]]@~::mem/space/mtrxfile";
    private static final String LOAD_LIBRARY = "<mtrxfile:mtrx.instset.mtron>?{0}()";
    private static final Path MATRIX_PRODUCT_TEST = Path.of("lib/phaseshift/test/mtrx.test.mtron");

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
    void importsAndTestsTheModuleFromAPeer() {
        this.frame = this.frame.pop().push(f("~::mtrx_peer_test::"));
        try (final PeerCluster peers =
                PeerCluster.build(1).wsServers().prefixes(f("0")).create()) {
            peers.script(
                    1,
                    "fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><"
                            + Path.of("").toAbsolutePath() + ">]]@~::mem/space/fs");
            final String module = "//0/fs:lib/phaseshift/mtrx.instset.mtron";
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
        }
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
        assertEquals(1, this.frame.compiler().rewriter().apply(same).insts().size());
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
