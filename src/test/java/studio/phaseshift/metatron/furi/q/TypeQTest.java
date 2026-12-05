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

package studio.phaseshift.metatron.furi.q;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.AUTO;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.TYPEQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface TypeQTest extends QProcTest {

    /**
     * Base URI for typeQ test writes (e.g. {@code /t/typeq}).
     */
    fURI typeQBaseURI();

    /**
     * Optional hook for backend-specific setup.
     */
    default void setupTypeQ() {
    }

    /**
     * The space with {@code typeQ} attached, adding it when the backend did not. The space is the backend's shared one,
     * whose contract rows change a value's kind at an address, so the typeq added declares nothing itself (auto off):
     * {@link #testTheFirstWriteDeclares} runs the first-write default on a space of its own.
     */
    default Space typeQSpace() {
        final Space space = this.getSpace();
        if (space.qs().lstValue().stream().noneMatch(q -> ((QProc) q).pattern().equals(TYPEQ_PATTERN)))
            space.addQ(QCollection.typeQ(rec(uri(AUTO), bool(false))));
        this.setupTypeQ();
        return space;
    }

    /**
     * A DECLARED ADDRESS HOLDS WHAT ITS DECLARATION ADMITS (Marko, 2026-11-30): a type its instances, a value its
     * equal, and a coefficient how many, a zeroable one ({?}) a delete too. A pattern declares every address it covers.
     * A write the declaration does not admit, a delete included, yields a fail and leaves the address as it was. Each
     * row: the declaration % the address or pattern declared % the write % the read % its answer.
     */
    @ParameterizedTest
    @TestData(oneTime = true, value = {"nat -> int::T[?>0]"})
    @CsvSource(value = {
            "int::T       % $$/a    % $$/a -> 123         % *$$/a        % 123",
            "str::T       % $$/b    % $$/b ->\"hello\"    % *$$/b        % \"hello\"",
            "bool::T      % $$/c    % $$/c -> 23          % *$$/c        % <ERROR>",
            "bool::T      % $$/d    % $$/d -> noobj       % *$$/d        % <ERROR>",
            // "bool{0}::T   % $$/e  % $$/e -> noobj       % */t/e        % noobj",
            "int{2}::T    % $$/f    % $$/f -> 32          % *$$/f        % <ERROR>",
            "int{2}::T    % $$/g    % $$/g -> {12,34}     % *$$/g        % {12,34}",
            "int{3}::T    % $$/g3   % $$/g3 -> {12,34}    % *$$/g3       % <ERROR>",
            "nat::T       % $$/h    % $$/h -> -12         % *$$/h        % <ERROR>",
            "nat::T       % $$/i    % $$/i -> nat::-12    % *$$/i        % <ERROR>",
            "nat::T       % $$/j    % $$/j -> nat::15     % *$$/j        % nat::15",
            "#::T         % $$/k    % $$/k -> \"hello\"   % *$$/k        % \"hello\"",
            "int{?}::T    % $$/l    % $$/l -> noobj       % *$$/l        % noobj",
            "324          % $$/m    % $$/m -> 324         % *$$/m        % 324",
            "324          % $$/n    % $$/n -> 325         % *$$/n        % <ERROR>",
            "324          % $$/o    % $$/o -> noobj       % *$$/o        % <ERROR>",
            "{?}324       % $$/p    % $$/p -> noobj       % *$$/p        % noobj",
            "int::T       % $$/q/+  % $$/q/r -> 123       % *$$/q/r      % 123",
            "int::T       % $$/s/+  % $$/s/t -> \"hello\" % *$$/s/t      % <ERROR>",
            "int::T       % $$/u/#  % $$/u/v/w -> \"x\"   % *$$/u/v/w    % <ERROR>",
    }, delimiter = '%')
    default void testTypedVID(final String declare, final String declareVID, final String writeTo, final String readFrom, final String result) {
        this.typeQSpace();
        final Obj declared = ObjmtronSerializer.parse(declare);
        final fURI declaredAt = f(make(declareVID)).addQ(TYPEQ_PATTERN.toString());
        Machine.write(declaredAt, declared);
        assertEquals(declared, Machine.read(declaredAt));
        final Obj written = this.apply(writeTo);
        if (result.trim().equals("<ERROR>")) {
            assertTrue(written.isFail(), () -> "the declaration admits the write: " + written);
            assertEquals(noobj(), this.apply(readFrom));
        } else {
            final Obj expected = this.apply(result);
            assertEquals(expected, written);
            assertEquals(expected, this.apply(readFrom));
        }
    }

    /**
     * THE MOST SPECIFIC DECLARATION HOLDS (Marko, 2026-11-30): an address's own declaration holds over a pattern's,
     * and a withdrawn declaration (?typeq -> noobj) leaves the address to the pattern again.
     */
    @Test
    default void testTheMostSpecificDeclarationHolds() {
        this.typeQSpace();
        assertFalse(this.apply("$$/x/+?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/x/y?typeq -> str::T").isFail());
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/x/y?typeq"));
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/x/z?typeq"));
        assertFalse(this.apply("$$/x/y -> 'hello'").isFail());
        assertTrue(this.apply("$$/x/z -> 'hello'").isFail());
        assertFalse(this.apply("$$/x/z -> 5").isFail());
        assertFalse(this.apply("$$/x/y?typeq -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/x/y?typeq"));
        assertTrue(this.apply("$$/x/y -> 'again'").isFail());
    }

    /**
     * A DECLARATION THE DATA ALREADY BREAKS IS REFUSED (Marko, 2026-11-30): declaring an address or a pattern holds each
     * value it covers to the declaration first, and a refused declaration declares nothing.
     */
    @Test
    default void testADeclarationTheDataBreaksIsRefused() {
        this.typeQSpace();
        assertFalse(this.apply("$$/v -> 'hello'").isFail());
        assertTrue(this.apply("$$/v?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/v -> 'still free'").isFail());
        assertFalse(this.apply("$$/w/a -> 1").isFail());
        assertFalse(this.apply("$$/w/b -> 'x'").isFail());
        assertTrue(this.apply("$$/w/+?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/w/c -> 'y'").isFail());
        assertFalse(this.apply("$$/v?typeq -> str::T").isFail());
        assertTrue(this.apply("$$/v -> noobj").isFail());
        assertEquals(this.apply("'still free'"), this.apply("*$$/v"));
    }

    /**
     * AUTO, FIRST WRITE (Marko, 2026-11-30), THE DEFAULT (Marko, 2026-12-05: "make the default write_on_first"): a typeq
     * with no auto has the first write to an undeclared address declare its kind, any number of it, so another count
     * and a delete stay admitted and another kind is refused; a pattern declared as any declaration is holds over the
     * addresses it covers. Only false turns it off (Marko, 2026-12-05): typeq::[auto=>true] declares as the default
     * does, and typeq::[auto=>false] declares nothing itself, so another kind is admitted there.
     */
    @Test
    default void testTheFirstWriteDeclares() {
        final fURI vid = f("::mem/space/typeq_auto");
        final Space space = memSpace.of(rec(uri(PATTERN), uri(f("/typeq_auto/#"))), vid);
        space.addQ(QCollection.typeQ());
        final fURI offVid = f("::mem/space/typeq_auto_off");
        final Space off = memSpace.of(rec(uri(PATTERN), uri(f("/typeq_auto_off/#"))), offVid);
        off.addQ(QCollection.typeQ(rec(uri(AUTO), bool(false))));
        final fURI onVid = f("::mem/space/typeq_auto_on");
        final Space on = memSpace.of(rec(uri(PATTERN), uri(f("/typeq_auto_on/#"))), onVid);
        on.addQ(QCollection.typeQ(rec(uri(AUTO), bool(true))));
        try {
            assertFalse(this.apply("/typeq_auto/a -> 5").isFail());
            assertEquals(ObjmtronSerializer.parse("int{*}::T"), this.apply("*/typeq_auto/a?typeq"));
            assertFalse(this.apply("/typeq_auto/a -> {6,7}").isFail());
            assertTrue(this.apply("/typeq_auto/a -> 'five'").isFail());
            assertFalse(this.apply("/typeq_auto/a -> noobj").isFail());
            assertFalse(this.apply("/typeq_auto/b/+?typeq -> str::T").isFail());
            assertTrue(this.apply("/typeq_auto/b/c -> 5").isFail());
            assertFalse(this.apply("/typeq_auto_off/a -> 5").isFail());
            assertFalse(this.apply("/typeq_auto_off/a -> 'five'").isFail(), "with auto off, the first write declares nothing");
            assertEquals(this.apply("'five'"), this.apply("*/typeq_auto_off/a"));
            assertFalse(this.apply("/typeq_auto_on/a -> 5").isFail());
            assertTrue(this.apply("/typeq_auto_on/a -> 'five'").isFail(), "auto=>true declares as the default does");
        } finally {
            Machine.current().memory().removeSpace(vid);
            Machine.current().memory().removeSpace(offVid);
            Machine.current().memory().removeSpace(onVid);
        }
    }

    private Obj apply(final String expression) {
        return ObjmtronSerializer.parse(make(expression)).apply();
    }
}
