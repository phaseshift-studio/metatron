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
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.Tokens.REAL_TID;
import static studio.phaseshift.metatron.Tokens.STR_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.TYPEQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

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
    default void setupTypeQ() {}

    /**
     * The space with {@code typeQ} attached, adding it when the backend did not.
     */
    default Space typeQSpace() {
        final Space space = this.getSpace();
        if (space.qs().lstValue().stream().noneMatch(q -> ((QProc) q).pattern().equals(TYPEQ_PATTERN)))
            space.addQ(QCollection.typeQ());
        this.setupTypeQ();
        return space;
    }

    /**
     * A DECLARED ADDRESS HOLDS WHAT ITS DECLARATION ADMITS (Marko, 2026-11-30): a type its instances, a value its
     * equal, and a point how many, a zeroable one ({?}) a delete too. A SPAN SWEEPS THE LEVELS BELOW (Marko,
     * 2026-12-04): {1,3}int::T holds at the address, at each address one level below it and at each two levels below,
     * {3}int::T two levels below alone, the address free, and each level holds its point in total across its addresses.
     * A write the declaration does not admit, a delete included, yields a fail and leaves the address as it was. Each
     * row: the declaration % the address declared % the write % the read % its answer.
     */
    @Training.SkipTraining(
            reason =
                    "the subject is a space's typeq write policy: a declaration, then a write accepted or rejected under it; the expected column is the state read back after the policy, not an evaluation of the input")
    @ParameterizedTest
    @TestData(
            oneTime = true,
            value = {"nat -> int::T[?>0]"})
    @CsvSource(
            value = {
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
                    "{2}int::T      % $$/q    % $$/q/r -> 123           % *$$/q/r       % 123",
                    "{2}int::T      % $$/s    % $$/s/t -> \"hello\"     % *$$/s/t       % <ERROR>",
                    "{+}int::T      % $$/u    % $$/u/v/w -> \"x\"       % *$$/u/v/w     % <ERROR>",
                    "{2}int::T      % $$/q2   % $$/q2 -> \"free\"       % *$$/q2        % \"free\"",
                    "{2}int::T      % $$/q3   % $$/q3/r/t -> \"free\"   % *$$/q3/r/t    % \"free\"",
                    "{1,3}int::T    % $$/r1   % $$/r1/b/c -> \"abc\"    % *$$/r1/b/c    % <ERROR>",
                    "{1,3}int::T    % $$/r2   % $$/r2/b/c/d -> \"abc\"  % *$$/r2/b/c/d  % \"abc\"",
                    "{1,3}int::T    % $$/r3   % $$/r3/b/c -> 1          % *$$/r3/b/c    % 1",
                    "{1,3}int::T    % $$/r4   % $$/r4/b -> noobj        % *$$/r4/b      % <ERROR>",
                    "{1,3}int{?}::T % $$/r5   % $$/r5/a/b -> {2,45}     % *$$/r5/a/b    % <ERROR>",
                    "{1,3}int{?}::T % $$/r6   % $$/r6/a -> noobj        % *$$/r6/a      % noobj",
                    "{1,3}int{?}::T % $$/r12  % $$/r12 -> {2,45}        % *$$/r12       % <ERROR>",
                    "{1,3}int{?}::T % $$/r13  % $$/r13/a -> {2,45}      % *$$/r13/a     % <ERROR>",
                    "{3}int::T      % $$/r7   % $$/r7 -> \"free\"       % *$$/r7        % \"free\"",
                    "{3}int::T      % $$/r8   % $$/r8/a/b -> \"abc\"    % *$$/r8/a/b    % <ERROR>",
                    "{3}int::T      % $$/r9   % $$/r9/a/b -> 5          % *$$/r9/a/b    % 5",
                    "{0}int::T      % $$/r10  % $$/r10 -> \"free\"      % *$$/r10       % \"free\"",
                    "324{2}         % $$/r11  % $$/r11/a -> 325         % *$$/r11/a     % <ERROR>",
                    "{2,3}int::T    % $$/t1   % $$/t1 -> \"free\"       % *$$/t1        % \"free\"",
                    "{2,3}int::T    % $$/t2   % $$/t2/a -> \"x\"        % *$$/t2/a      % <ERROR>",
                    "{2,3}int::T    % $$/t3   % $$/t3/a/b -> \"x\"      % *$$/t3/a/b    % <ERROR>",
                    "{2,3}int::T    % $$/t4   % $$/t4/a/b/c -> \"x\"    % *$$/t4/a/b/c  % \"x\"",
                    "{*}int::T      % $$/t5   % $$/t5 -> \"x\"          % *$$/t5        % <ERROR>",
                    "{*}int::T      % $$/t6   % $$/t6/a/b/c/d -> \"x\"  % *$$/t6/a/b/c/d % <ERROR>",
                    "{1,2}int{2}::T % $$/t7   % $$/t7/a -> {12,34}      % *$$/t7/a      % {12,34}",
                    "{1,2}int{2}::T % $$/t8   % $$/t8/a -> 12           % *$$/t8/a      % <ERROR>",
                    "{1,2}int{2}::T % $$/t9   % $$/t9/a -> noobj        % *$$/t9/a      % <ERROR>",
                    "{1,2}int{*}::T % $$/t10  % $$/t10/a -> {1,2,3}     % *$$/t10/a     % {1,2,3}",
                    "{1,2}nat::T    % $$/t11  % $$/t11/a -> -5          % *$$/t11/a     % <ERROR>",
                    "{1,2}nat::T    % $$/t12  % $$/t12/a -> nat::15     % *$$/t12/a     % nat::15",
                    "int{*}::T      % $$/p1/+ % $$/p1/a -> 1            % *$$/p1/a      % 1",
                    "int{*}::T      % $$/p2/+ % $$/p2/a -> \"x\"        % *$$/p2/a      % <ERROR>",
                    "int{*}::T      % $$/p3/+ % $$/p3 -> \"free\"       % *$$/p3        % \"free\"",
                    "int::T         % $$/p4/+ % $$/p4/a -> {1,2}        % *$$/p4/a      % <ERROR>",
            },
            delimiter = '%')
    default void testTypedVID(
            final String declare,
            final String declareVID,
            final String writeTo,
            final String readFrom,
            final String result) {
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
     * THE MOST SPECIFIC DECLARATION HOLDS (Marko, 2026-11-30): an address's own declaration holds over a span that
     * sweeps it from above, and a withdrawn declaration (?typeq -> noobj) leaves the address to the span again.
     */
    @Test
    default void testTheMostSpecificDeclarationHolds() {
        this.typeQSpace();
        assertFalse(this.apply("$$/x?typeq -> {2}int::T").isFail());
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
     * A UNION IS ONE TERM, AND READS AS ITS MEMBERS (Marko, 2026-12-24): a union of types type checks its level as
     * their sum, a value admitted when it is any member, and declared over data it does not hold, it is stored and type
     * checks the writes after it. typeq returns it expanded, each member with the union's span and point, at its address
     * and below it, a member's parts included.
     */
    @Test
    default void testAUnionReadsAsItsMembers() {
        this.typeQSpace();
        assertFalse(this.apply("$$/un?typeq -> {2}#{*}::T[union(int::T,real::T)]@int_or_real").isFail());
        assertFalse(this.apply("$$/un/a -> 1").isFail());
        assertFalse(this.apply("$$/un/b -> 2.45").isFail());
        assertTrue(this.apply("$$/un/c -> 'hello'").isFail());
        for (final String read : List.of("*$$/un?typeq", "*$$/un/a?typeq"))
            assertEquals(List.of(INT_TID, REAL_TID), this.apply(read).stream().map(type -> type.tid().basePath()).toList(), read);
        assertFalse(this.apply("$$/ub/a -> 'x'").isFail());
        assertFalse(this.apply("$$/ub?typeq -> {2}#{*}::T[union(int::T,real::T)]@int_or_real").isFail());
        assertTrue(this.apply("$$/ub/b -> 'y'").isFail());
        assertFalse(this.apply("$$/ud?typeq -> {2}#{*}::T[union(rec::T[?[name=>str::T]],int::T)]@rec_or_int").isFail());
        assertTrue(this.apply("$$/ud/a -> 'anything'").isFail(), "a str is neither member of rec_or_int");
        assertEquals(2L, this.apply("*$$/ud/a?typeq").stream().count());
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/ud/a/name?typeq"));
        // a member's own point stays its own, the union's multiplying it: two ints, or a str
        assertFalse(this.apply("$$/u2?typeq -> #::T[union(int{2}::T,str::T)]@two_ints_or_str").isFail());
        assertEquals(List.of(ObjmtronSerializer.parse("int{2}::T"), ObjmtronSerializer.parse("str::T")),
                this.apply("*$$/u2?typeq").stream().toList());
        // a part below a union is the union of its members' parts, each member's read
        assertFalse(this.apply("$$/uv?typeq -> {2}#{*}::T[union(rec::T[?[name=>str::T]],rec::T[?[name=>int::T]])]@named_str_or_int")
                            .isFail());
        assertEquals(List.of(STR_TID, INT_TID), this.apply("*$$/uv/a/name?typeq").stream().map(type -> type.tid().basePath()).toList());
        // and a write there is judged by it, a part no member declares refused
        assertFalse(this.apply("$$/uu?typeq -> {2}#{*}::T[union(rec::T[?[name=>str::T]],int::T)]@rec_or_int").isFail());
        assertTrue(this.apply("$$/uu/a/name -> 5").isFail());
        assertFalse(this.apply("$$/uu/a/name -> 'ada'").isFail());
        // a branch read lists a union below its head as its members
        assertFalse(this.apply("$$/bu/un?typeq -> {2}#{*}::T[union(int::T,real::T)]@int_or_real").isFail());
        assertEquals(List.of(INT_TID, REAL_TID), this.apply("*$$/bu/?typeq").stream()
                .filter(arrow -> arrow.isRel() && f("un").equals(arrow.asRel().first().uriValue()))
                .flatMap(arrow -> arrow.asRel().second().stream()).map(type -> type.tid().basePath()).toList());
        // a union of values, law::T's of its labels, is no union of types: it is read as itself
        assertFalse(this.apply("$$/lw?typeq -> law::T").isFail());
        assertEquals(ObjmtronSerializer.parse("law::T"), this.apply("*$$/lw?typeq"));
    }

    /**
     * A SUM READS AS ITS TERMS, AS A UNION DOES ITS MEMBERS (Marko, 2026-12-27): {@code </sumq/{named,aged}>::T} at a
     * level is read there as its terms, a part below it as the union of its terms' parts, and a write there is type
     * checked by them: a part a term declares by that term, and one no term declares by the terms' rec types, which are
     * open ({@code ?[..]}) and admit it. Each term keeps its own point, the sum's own standing on the sum, and a sum that
     * names itself is read as its other terms, its least fixpoint, so a part below it reads nothing and a write there asks
     * it once.
     */
    @Test
    default void testASumReadsAsItsTerms() {
        this.typeQSpace();
        assertFalse(this.apply("rec::T[?[name=>str::T]]@/sumq/named").isFail());
        assertFalse(this.apply("rec::T[?[age=>int::T]]@/sumq/aged").isFail());
        assertFalse(this.apply("$$/sm/+?typeq -> </sumq/{named,aged}>::T").isFail());
        assertEquals(List.of(f("/sumq/named"), f("/sumq/aged")),
                this.apply("*$$/sm/a?typeq").stream().map(Obj::vid).toList(), "a sum is read as its terms");
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/sm/a/name?typeq"), "a part is its terms' part");
        assertFalse(this.apply("$$/sm/a -> [name=>'ada']").isFail());
        assertTrue(this.apply("$$/sm/a/name -> 5").isFail(), "a part a term declares is type checked by it");
        assertFalse(this.apply("$$/sm/a/name -> 'bo'").isFail());
        assertFalse(this.apply("$$/sm/a/color -> 'red'").isFail(), "a part no term declares is one the open terms admit");
        // a term keeps its own point, the sum's own standing on the sum
        final Map<String, Long> points = new LinkedHashMap<>();
        ObjmtronSerializer.parse("</sumq/{named,{3}aged}>::T").asType().getUnionPredicate()
                .forEach(term -> points.put(term.vid().name(), term.tid().p().min()));
        assertEquals(Map.of("named", 1L, "aged", 3L), points, "a term keeps its own point");
        // a sum that names itself holds what its other terms hold
        assertFalse(this.apply("<{/sumq/selfish,int}>::T@/sumq/selfish").isFail());
        assertFalse(this.apply("$$/ss?typeq -> /sumq/selfish::T").isFail());
        assertEquals(List.of(INT_TID), this.apply("*$$/ss?typeq").stream().map(term -> term.tid().basePath()).toList(),
                     "a sum met again adds no term");
        final Obj below = this.apply("*$$/ss/x?typeq");
        assertFalse(below.isFail(), () -> "a part below it is read once, the sum met again adding no term: " + below);
        assertFalse(this.apply("$$/ss/x -> 1").isFail(), "a write below it asks the sum once");
    }

    /**
     * A DECLARATION READS NO DATA (Marko, 2026-12-26: "Type errors will be found (if they exist) through normal
     * operations"): declared over values it does not hold, at its address and at the level its span sweeps, it is
     * stored with none of them read, in a space of its own whose reads are counted, and they are left as they are. A
     * read typed by it meets them as a type error, and every write after it is type checked by it: a value the type
     * does not hold is refused, one it holds is not, and neither is the delete of a value it does not hold.
     */
    @Test
    default void testADeclarationReadsNoData() {
        final AtomicInteger reads = new AtomicInteger();
        final memSpace space = memSpace.of(f("/typeq_nodata/#"), f("/sys/space/typeq_nodata"));
        space.addQ(QCollection.typeQ());
        space.addQ(QProc.Helper.build(f("/test/typeq_nodata_read"), f("typeq_nodata_read"))
                           .qlessRead((vid, obj) -> {
                               reads.incrementAndGet();
                               return noobj();
                           })
                           .create());
        try {
            assertFalse(this.apply("/typeq_nodata/v -> 'hello'").isFail());
            assertFalse(this.apply("/typeq_nodata/w/a -> 1").isFail());
            assertFalse(this.apply("/typeq_nodata/w/b -> 'x'").isFail());
            assertFalse(this.apply("/typeq_nodata/w/d -> 'z'").isFail());
            reads.set(0);
            assertFalse(this.apply("/typeq_nodata/v?typeq -> int::T").isFail());
            assertFalse(this.apply("/typeq_nodata/w?typeq -> {2}int{*}::T").isFail());
            assertEquals(0, reads.get(), "a declaration reads none of the data it covers");
            final Obj read = this.apply("*/typeq_nodata/v");
            assertTrue(read.isFail() && read.toString().contains("/m/int"), read::toString);
            assertTrue(this.apply("/typeq_nodata/v -> 'again'").isFail());
            assertFalse(this.apply("/typeq_nodata/v -> 5").isFail());
            assertTrue(this.apply("/typeq_nodata/w/c -> 'y'").isFail());
            assertFalse(this.apply("/typeq_nodata/w/c -> 3").isFail());
            assertFalse(this.apply("/typeq_nodata/w/d -> noobj").isFail());
            assertFalse(this.apply("/typeq_nodata/w?typeq -> noobj").isFail());
            assertEquals(this.apply("'x'"), this.apply("*/typeq_nodata/w/b"), "the declaration left the data as it was");
        } finally {
            Machine.current().memory().removeSpace(space.vid());
        }
    }

    /**
     * A SPAN SWEEPS THE SPACE (Marko, 2026-12-04): {1,3}int::T at x holds at x, x/+ and x/+/+, so each level there holds
     * one int in total and keeps it (a delete is refused), and the addresses below the sweep are free. With int{?} a
     * level may also be emptied, and two ints on one are refused, the span never raising the point. Below its address
     * the declaration reads one level shorter per level down.
     */
    @Test
    default void testASpanSweepsTheSpace() {
        this.typeQSpace();
        assertFalse(this.apply("$$/sweep/x?typeq -> {1,3}int::T").isFail());
        assertTrue(this.apply("$$/sweep/x/b/c -> 'abc'").isFail());
        assertFalse(this.apply("$$/sweep/x/b/c/d -> 'abc'").isFail());
        assertFalse(this.apply("$$/sweep/x/b/c -> 1").isFail());
        assertTrue(this.apply("$$/sweep/x/b/c -> noobj").isFail());
        assertEquals(this.apply("1"), this.apply("*$$/sweep/x/b/c"));
        assertFalse(this.apply("$$/sweep/y?typeq -> {1,3}int{?}::T").isFail());
        assertFalse(this.apply("$$/sweep/y/a -> 34").isFail());
        assertFalse(this.apply("$$/sweep/y/a -> noobj").isFail());
        assertTrue(this.apply("$$/sweep/y/a/b -> {2,45}").isFail());
        assertFalse(this.apply("$$/sweep/y/a/c/d -> 'abc'").isFail());
        assertFalse(this.apply("$$/sweep/y/a/c/d -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("int{?}::T"), this.apply("*$$/sweep/y/a/b?typeq"));
        assertEquals(ObjmtronSerializer.parse("{1,2}int{?}::T"), this.apply("*$$/sweep/y/a?typeq"));
        assertEquals(ObjmtronSerializer.parse("{1,3}int{?}::T"), this.apply("*$$/sweep/y?typeq"));
    }

    /**
     * WHAT A SPAN SAYS BELOW ITS ADDRESS (Marko, 2026-12-04): a ranged span holds at the end of every run it ranges
     * over and an exact span at the end of its one run, as 0.{0,10}plus(1) answers 0 through 10 and 0.{10}plus(1)
     * answers 10. Below its address the runs that reach go on one level shorter per level down, and where none reaches
     * the address may hold anything. A value's span reads alike, and a named type's (its vid is its name, never
     * spanned). A pattern declares at its head, a run of no steps below each address it names being no level of the head.
     * The typer's type at the address (Typer.type) is that answer too, read from the declarations alone.
     * Each row: the declaration % the address declared % the address read % what ?typeq answers there.
     */
    @Training.SkipTraining(
            reason =
                    "the subject is what ?typeq answers at an address under a declaration made at another; the expected column is that answer, not an evaluation of the declaration column")
    @ParameterizedTest
    @TestData(
            oneTime = true,
            value = {"nat -> int::T[?>0]"})
    @CsvSource(
            value = {
                    "{1,3}int{?}::T % $$/sw  % $$/sw         % {1,3}int{?}::T",
                    "{1,3}int{?}::T % $$/sw  % $$/sw/a       % {1,2}int{?}::T",
                    "{1,3}int{?}::T % $$/sw  % $$/sw/a/b     % int{?}::T",
                    "{1,3}int{?}::T % $$/sw  % $$/sw/a/c/d   % #{*}::T",
                    "{3}int::T      % $$/sx  % $$/sx         % {3}int::T",
                    "{3}int::T      % $$/sx  % $$/sx/a       % {2}int::T",
                    "{3}int::T      % $$/sx  % $$/sx/a/b     % int::T",
                    "{3}int::T      % $$/sx  % $$/sx/a/b/c   % #{*}::T",
                    "{+}str::T      % $$/sy  % $$/sy/a/b/c/d % {+}str::T",
                    "{0,2}int::T    % $$/sz  % $$/sz         % {0,2}int::T",
                    "{0,2}int::T    % $$/sz  % $$/sz/a       % int::T",
                    "{0,2}int::T    % $$/sz  % $$/sz/a/b     % #{*}::T",
                    "324{2}         % $$/sv  % $$/sv/a       % 324",
                    "{3}nat::T      % $$/sn  % $$/sn         % {3}nat::T",
                    "{3}nat::T      % $$/sn  % $$/sn/a       % {2}nat::T",
                    "{3}nat::T      % $$/sn  % $$/sn/a/b     % nat::T",
                    "{2,3}int::T    % $$/so  % $$/so         % {2,3}int::T",
                    "{2,3}int::T    % $$/so  % $$/so/a       % {1,2}int::T",
                    "{2,3}int::T    % $$/so  % $$/so/a/b     % int::T",
                    "{*}int::T      % $$/sp  % $$/sp/a/b/c   % {+}int::T",
                    "{1,2}int{2}::T % $$/sq  % $$/sq/a       % int{2}::T",
                    "{*}int::T      % $$/pz/+ % $$/pz        % {2,}int::T",
                    "{*}int::T      % $$/pz/+ % $$/pz/a      % {+}int::T",
                    "{?}int::T      % $$/py/+ % $$/py        % {2}int::T",
                    "{0,2}int::T    % $$/px/+ % $$/px        % {2,3}int::T",
                    "nat::T         % $$/pn/+ % $$/pn        % {2}nat::T",
                    "nat::T         % $$/pn/+ % $$/pn/a      % nat::T",
                    "lst[int,str]::T % $$/sm/+ % $$/sm/0     % lst[int,str]::T",
                    "lst[int,str]::T % $$/sm/+ % $$/sm/a/0   % int::T",
                    "lst[int,str]::T % $$/sm/+ % $$/sm/a/1   % str::T",
                    // a rec type holds its keys, an open key its rest, and a rel type its path past each vertex
                    "rec::T[?[name=>str::T,age=>int::T]]         % $$/sr/+ % $$/sr/a/name % str::T",
                    "rec::T[?[name=>str::T,age=>int::T]]         % $$/sr/+ % $$/sr/a/age  % int::T",
                    "rec::T[?[name=>str::T]]                     % $$/sr/+ % $$/sr/a/zz   % #{*}::T",
                    "rec::T[?[name=>str::T,uri{?}::T=>int::T]]   % $$/so/+ % $$/so/a/zz   % int{?}::T",
                    "rec::T[?[uri{?}::T=>int::T,name=>str::T]]   % $$/sx/+ % $$/sx/a/name % str::T",
                    "rec::T[?[{?}skill=>str::T]]                 % $$/sk/+ % $$/sk/a/skill % str{?}::T",
                    "rel[int,str]::T                             % $$/sl/+ % $$/sl/a/5    % str::T",
                    "rel[int,str,real]::T                        % $$/sp/+ % $$/sp/a/1    % rel[str,real]::T",
                    "rel[int,str,real]::T                        % $$/sp/+ % $$/sp/a/1/x  % real::T",
            },
            delimiter = '%')
    default void testWhatASpanSaysBelowItsAddress(
            final String declare, final String declareVID, final String readAt, final String answer) {
        this.typeQSpace();
        assertFalse(Machine.write(f(make(declareVID)).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse(declare))
                            .isFail());
        assertEquals(
                ObjmtronSerializer.parse(answer), Machine.read(f(make(readAt)).addQ(TYPEQ_PATTERN.toString())));
        assertEquals(ObjmtronSerializer.parse(answer), Machine.current().compiler().process().typer().type(f(make(readAt))));
    }

    /**
     * THE NEAREST DECLARATION SHADOWS EVERY ONE ABOVE IT (Marko, 2026-12-04: "with shadowing x/a/b is free. we are
     * using spans to compress data"): below an address with its own declaration that declaration alone holds, so where
     * its span does not reach, the address is free though a span above would sweep it, and the data there is the
     * nearer declaration's to judge when a span above is declared. Withdrawn, it leaves its subtree to the span above.
     * A step after a wildcard declares nothing: no span at one address says it.
     */
    @Test
    default void testTheNearestDeclarationShadows() {
        this.typeQSpace();
        assertFalse(this.apply("$$/shade?typeq -> {1,5}int::T").isFail());
        assertFalse(this.apply("$$/shade/a?typeq -> str::T").isFail());
        assertFalse(this.apply("$$/shade/a -> 'held'").isFail());
        assertTrue(this.apply("$$/shade/a -> 5").isFail());
        assertFalse(this.apply("$$/shade/a/b -> 'free'").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/shade/a/b?typeq"));
        assertTrue(this.apply("$$/shade/c/d -> 'abc'").isFail());
        assertFalse(this.apply("$$/shade/a?typeq -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("{1,4}int::T"), this.apply("*$$/shade/a?typeq"));
        assertTrue(this.apply("$$/shade/a/b -> 'again'").isFail());
        assertFalse(this.apply("$$/shade2 -> 7").isFail());
        assertFalse(this.apply("$$/shade2/a?typeq -> str::T").isFail());
        assertFalse(this.apply("$$/shade2/a -> 'held'").isFail());
        assertFalse(this.apply("$$/shade2?typeq -> {1,3}int{?}::T").isFail());
        assertTrue(this.apply("$$/shade2/+/c?typeq -> int::T").isFail());
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/shade2/a?typeq"));
    }

    /**
     * A NEARER DECLARATION KEEPS ITS WHOLE SUBTREE, ITS OWN ADDRESS INCLUDED (Marko, 2026-12-04, shadowing): a span that
     * skips its own address leaves that address free though a span above sweeps it, a {0} span declares no level and so
     * carves its subtree out of a sweep, a re-declaration replaces the levels it names and keeps the others (Marko,
     * 2026-12-05: a declaration writes "and/or updates" what its address holds), and the address's withdrawal clears
     * every level it holds.
     */
    @Test
    default void testANearerDeclarationKeepsItsSubtree() {
        this.typeQSpace();
        assertFalse(this.apply("$$/nx?typeq -> {1,3}int::T").isFail());
        assertFalse(this.apply("$$/nx -> 1").isFail());
        assertFalse(this.apply("$$/nx/a?typeq -> {2}str::T").isFail());
        assertFalse(this.apply("$$/nx/a -> 'free'").isFail());
        assertFalse(this.apply("$$/nx/a -> 5").isFail());
        assertTrue(this.apply("$$/nx/a/b -> 5").isFail());
        assertFalse(this.apply("$$/nx/a/b -> 'held'").isFail());
        assertTrue(this.apply("$$/nx/c -> 'x'").isFail());
        // written as the obj it is: through mtron, -> {0}int::T is -> id(), which declares the address's own uri
        assertFalse(
                Machine.write(f(make("$$/nx/d")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{0}int::T"))
                        .isFail());
        assertFalse(this.apply("$$/nx/d -> 'free'").isFail());
        assertFalse(this.apply("$$/nx/d/e -> 'free'").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/nx/d/e?typeq"));
        assertFalse(this.apply("$$/nx?typeq -> int::T").isFail());
        assertTrue(this.apply("$$/nx -> 'x'").isFail());
        assertTrue(this.apply("$$/nx/c -> 'x'").isFail());
        assertEquals(ObjmtronSerializer.parse("{1,2}int::T"), this.apply("*$$/nx/c?typeq"));
        assertFalse(this.apply("$$/nx?typeq -> noobj").isFail());
        assertFalse(this.apply("$$/nx/c -> 'x'").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/nx/c?typeq"));
    }

    /**
     * A WITHDRAWAL TOUCHES NO DATA (Marko, 2026-11-30): ?typeq -> noobj answers what the address admits without its own
     * declaration, never noobj, so the layer writes nothing at the address, whether the address declared anything or
     * not, and what it admits afterwards is the sweep above it, if any reaches it.
     */
    @Test
    default void testAWithdrawalKeepsTheData() {
        this.typeQSpace();
        assertFalse(this.apply("$$/wd -> 5").isFail());
        assertFalse(this.apply("$$/wd?typeq -> noobj").isFail());
        assertEquals(this.apply("5"), this.apply("*$$/wd"));
        assertFalse(this.apply("$$/wd?typeq -> {1,2}int::T").isFail());
        assertFalse(this.apply("$$/wd/a -> 6").isFail());
        assertFalse(this.apply("$$/wd/a?typeq -> noobj").isFail());
        assertEquals(this.apply("6"), this.apply("*$$/wd/a"));
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/wd/a?typeq"));
        assertFalse(this.apply("$$/wd?typeq -> noobj").isFail());
        assertEquals(this.apply("5"), this.apply("*$$/wd"));
        assertEquals(this.apply("6"), this.apply("*$$/wd/a"));
        assertFalse(this.apply("$$/wd/a -> 'now free'").isFail());
    }

    /**
     * A PATTERN WRITE IS RECEIVED AT EVERY ADDRESS IT MATCHES AT ONCE: each level it is received at is judged with all of it, so a
     * delete of every child is refused where the level's total would fall below its point, a write of every child where
     * a value is not the level's type or the child's own declaration refuses it, and then nothing is written.
     */
    @Test
    default void testAPatternWriteIsHeldToTheLevelItReaches() {
        this.typeQSpace();
        assertFalse(this.apply("$$/pd?typeq -> {2}int{+}::T").isFail());
        assertFalse(this.apply("$$/pd/a -> 1").isFail());
        assertFalse(this.apply("$$/pd/b -> 2").isFail());
        assertTrue(this.apply("$$/pd/+ -> noobj").isFail());
        assertTrue(this.apply("$$/pd/+ -> 'x'").isFail());
        assertEquals(this.apply("1"), this.apply("*$$/pd/a"));
        assertEquals(this.apply("2"), this.apply("*$$/pd/b"));
        assertFalse(this.apply("$$/pe?typeq -> {2}int{*}::T").isFail());
        assertFalse(this.apply("$$/pe/a -> 1").isFail());
        assertFalse(this.apply("$$/pe/+ -> noobj").isFail());
        assertEquals(noobj(), this.apply("*$$/pe/a"));
        assertFalse(this.apply("$$/pf/a?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/pf/a -> 1").isFail());
        assertFalse(this.apply("$$/pf/b -> 'free'").isFail());
        assertTrue(this.apply("$$/pf/+ -> 'x'").isFail());
        assertEquals(this.apply("1"), this.apply("*$$/pf/a"));
        assertEquals(this.apply("'free'"), this.apply("*$$/pf/b"));
        assertFalse(this.apply("$$/pf/+ -> 2").isFail());
        assertEquals(this.apply("2"), this.apply("*$$/pf/b"));
    }

    /**
     * A WRITE DECLARES DIFFERENCES (AGENTS.md, API design 6): writing back what ?typeq reads below a declaration stores
     * nothing, so the declaration above still holds there, a re-declaration above still reaches below, and once the
     * declaration above is withdrawn nothing is left below it.
     */
    @Test
    default void testARestatedDeclarationStoresNothing() {
        this.typeQSpace();
        assertFalse(this.apply("$$/rs?typeq -> {1,3}int::T").isFail());
        final Obj inherited = this.apply("*$$/rs/a?typeq");
        assertEquals(ObjmtronSerializer.parse("{1,2}int::T"), inherited);
        assertFalse(Machine.write(f(make("$$/rs/a")).addQ(TYPEQ_PATTERN.toString()), inherited)
                            .isFail());
        assertFalse(this.apply("$$/rs?typeq -> {1,3}str::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{1,2}str::T"), this.apply("*$$/rs/a?typeq"));
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/rs/a/b?typeq"));
        assertFalse(this.apply("$$/rs/c?typeq -> {1,2}str::T").isFail());
        assertFalse(this.apply("$$/rs?typeq -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/rs/c?typeq"));
        // a declaration that differs from what the address inherits is its own
        assertFalse(this.apply("$$/rs/d?typeq -> {1,2}int::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{1,2}int::T"), this.apply("*$$/rs/d?typeq"));
    }

    /**
     * A PATTERN DECLARES AT ITS LITERAL HEAD (Marko, 2026-12-05): the store keeps no + or # key, so x/a/+?typeq stores
     * its span at x/a ({2}), a trailing # opens it with the head included ({*}: "# includes the parent"), + then # is the
     * children and below ({2,}), and a step after a wildcard has no span at one address. The point is what each level
     * holds in total: int{+}::T over x/a's children is one or more ints among them and never a str, so the last can not
     * be deleted, and int::T over x's levels is one int on each.
     */
    @Test
    default void testAPatternDeclaresAtItsHead() {
        this.typeQSpace();
        assertFalse(this.apply("$$/pat/a/+?typeq -> int{+}::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{2}int{+}::T"), this.apply("*$$/pat/a?typeq"));
        assertEquals(ObjmtronSerializer.parse("int{+}::T"), this.apply("*$$/pat/a/+?typeq"));
        assertTrue(this.apply("$$/pat/a/b -> 'x'").isFail());
        assertFalse(this.apply("$$/pat/a/b -> 1").isFail());
        assertFalse(this.apply("$$/pat/a/c -> 2").isFail());
        assertFalse(this.apply("$$/pat/a/b -> noobj").isFail());
        assertTrue(this.apply("$$/pat/a/c -> noobj").isFail());
        assertFalse(this.apply("$$/pat/a -> 'free'").isFail());
        assertFalse(this.apply("$$/pat/h/#?typeq -> int::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{*}int::T"), this.apply("*$$/pat/h?typeq"));
        assertFalse(this.apply("$$/pat/h -> 1").isFail());
        assertFalse(this.apply("$$/pat/h/a -> 2").isFail());
        assertTrue(this.apply("$$/pat/h/b -> 3").isFail());
        assertFalse(this.apply("$$/pat/h/a/b/c -> 4").isFail());
        assertTrue(this.apply("$$/pat/h/a/b/c/d -> 'x'").isFail());
        assertFalse(this.apply("$$/pat/k/+/#?typeq -> int{*}::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{2,}int{*}::T"), this.apply("*$$/pat/k?typeq"));
        assertFalse(this.apply("$$/pat/k -> 'free'").isFail());
        assertTrue(this.apply("$$/pat/k/a/b -> 'x'").isFail());
        assertTrue(this.apply("$$/pat/+/c?typeq -> int::T").isFail());
        assertTrue(this.apply("$$/pat/#/c?typeq -> int::T").isFail());
        // below each address a pattern names, its run of no steps is no level of the head: x stays free
        assertFalse(this.apply("$$/pat/z/+?typeq -> {*}int::T").isFail());
        assertEquals(ObjmtronSerializer.parse("{2,}int::T"), this.apply("*$$/pat/z?typeq"));
        assertFalse(this.apply("$$/pat/z -> 'free'").isFail());
        assertTrue(this.apply("$$/pat/z/a -> 'x'").isFail());
        assertFalse(this.apply("$$/pat/z/a/b -> 1").isFail());
        assertFalse(this.apply("$$/pat/q/+?typeq -> {?}int::T").isFail());
        assertFalse(this.apply("$$/pat/q -> 'free'").isFail());
        assertTrue(this.apply("$$/pat/q/a -> 'x'").isFail());
        assertFalse(this.apply("$$/pat/q/a/b -> 'free'").isFail());
        // {0} at a pattern frees no one address, and a pattern that opens with a wildcard hangs below none
        assertTrue(Machine.write(
                        f(make("$$/pat/o/+")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{0}int::T"))
                           .isFail());
        assertTrue(Machine.write(
                        f(make("$$/pat/o/#")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{0}int::T"))
                           .isFail());
        final QProc.OnWrite guard = QCollection.typeQ().onWrite().orElseThrow();
        List.of("+", "/+", "#", "/#", "test:+", "/")
                .forEach(head -> assertTrue(
                        guard.preWrite(f(head).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("int::T"))
                                .orElseThrow()
                                .isFail(),
                        head));
    }

    /**
     * AN ADDRESS HOLDS A TERM PER RUN OF LEVELS IT DECLARES (Marko, 2026-12-05: a pattern declaration writes "and/or
     * updates" its head): a declaration replaces the levels it names and keeps the others, splitting a range it cuts
     * through, a pattern's withdrawal clears its levels alone, and the address's withdrawal clears every one.
     */
    @Test
    default void testAnAddressHoldsALevelPerDeclaration() {
        this.typeQSpace();
        assertFalse(this.apply("$$/lv?typeq -> str::T").isFail());
        assertFalse(this.apply("$$/lv/+?typeq -> int{*}::T").isFail());
        assertFalse(this.apply("$$/lv -> 'top'").isFail());
        assertTrue(this.apply("$$/lv -> 5").isFail());
        assertFalse(this.apply("$$/lv/a -> 5").isFail());
        assertTrue(this.apply("$$/lv/b -> 'x'").isFail());
        // a pattern is read, and withdrawn, at its head: a child's own declaration matches the + and is no head
        assertFalse(this.apply("$$/lv/c?typeq -> bool::T").isFail());
        assertEquals(ObjmtronSerializer.parse("int{*}::T"), this.apply("*$$/lv/+?typeq"));
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("$$/lv/+?typeq -> noobj"));
        assertFalse(this.apply("$$/lv/b -> 'x'").isFail());
        assertTrue(this.apply("$$/lv -> 5").isFail());
        // declared again over the str below, which it does not hold: a declaration reads no data
        assertFalse(this.apply("$$/lv/+?typeq -> int{*}::T").isFail());
        assertFalse(this.apply("$$/lv?typeq -> noobj").isFail());
        assertFalse(this.apply("$$/lv -> 5").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/lv?typeq"));
        assertFalse(this.apply("$$/sp?typeq -> {1,3}int{*}::T").isFail());
        assertFalse(this.apply("$$/sp/+?typeq -> str{*}::T").isFail());
        assertFalse(this.apply("$$/sp -> 1").isFail());
        assertFalse(this.apply("$$/sp/a -> 'x'").isFail());
        assertTrue(this.apply("$$/sp/b -> 1").isFail());
        assertFalse(this.apply("$$/sp/a/b -> 2").isFail());
        assertTrue(this.apply("$$/sp/a/c -> 'y'").isFail());
        final List<Obj> below = this.apply("*$$/sp/a?typeq").stream().toList();
        assertEquals(2, below.size());
        assertTrue(below.contains(ObjmtronSerializer.parse("str{*}::T")));
        assertTrue(below.contains(ObjmtronSerializer.parse("{2}int{*}::T")));
    }

    /**
     * A LEVEL HOLDS ITS POINT IN TOTAL (Marko, 2026-12-05: "{1,3}int{2}::T ... says at each level for 3 steps, that
     * level has 2 integers"), the span never raising it: two ints on a {2}int{2}::T level go in one write ("the user
     * writes x/a -> {2}5"), a lone 5 leaves the level holding one, a third int is one too many, and a pattern write is
     * the level's one change.
     */
    @Test
    default void testALevelHoldsItsPointInTotal() {
        this.typeQSpace();
        assertFalse(this.apply("$$/cnt?typeq -> {2}int{2}::T").isFail());
        assertTrue(this.apply("$$/cnt/a -> 5").isFail());
        assertFalse(this.apply("$$/cnt/a -> {2}5").isFail());
        assertTrue(this.apply("$$/cnt/b -> 6").isFail());
        assertTrue(this.apply("$$/cnt/b -> {2}6").isFail());
        assertTrue(this.apply("$$/cnt/a -> noobj").isFail());
        assertTrue(this.apply("$$/cnt/+ -> 7").isFail());
        assertFalse(this.apply("$$/cnt/+ -> {2}7").isFail());
        assertEquals(this.apply("{2}7"), this.apply("*$$/cnt/a"));
        assertFalse(this.apply("$$/rng?typeq -> {1,3}int{2}::T").isFail());
        assertFalse(this.apply("$$/rng -> {2}1").isFail());
        assertFalse(this.apply("$$/rng/a -> {2}2").isFail());
        assertTrue(this.apply("$$/rng/b -> 3").isFail());
        assertTrue(this.apply("$$/rng/b -> {2}3").isFail());
        assertFalse(this.apply("$$/rng/a/b -> {3,4}").isFail());
        assertFalse(this.apply("$$/rng/a/b/c -> 'free'").isFail());
        // a declaration over data reads none of it: the writes after it are counted as the level stands
        assertFalse(this.apply("$$/dc/a -> 1").isFail());
        assertFalse(this.apply("$$/dc/b -> 2").isFail());
        assertFalse(this.apply("$$/dc?typeq -> {2}int::T").isFail());
        assertTrue(this.apply("$$/dc/c -> 3").isFail());
        assertFalse(this.apply("$$/dc?typeq -> {2}int{2}::T").isFail());
    }

    /**
     * A DECLARED POLY HOLDS ITS PARTS (Marko, 2026-12-05: "if they reference the root addr of the lst::T, then a
     * lst[int,str]::T is what they should expect and be constrained to. If they look at x/0, then an int::T ... x/1 a
     * str::T. So, they need not write a lst[int,str]::T to edit index 0"): a write below an address holding a declared
     * lst or rec is judged by what the address holds after it, ?typeq below a lst, rec or rel type reads its slot, and a lst of only
     * ints is lst[int{*}], its infinite run closing the lst.
     */
    @Test
    @TestData(value = {"tqwalker -> rec::T[?[name=>str::T,age=>int::T]]@tqwalker"})
    default void testADeclaredPolyHoldsItsParts() {
        this.typeQSpace();
        assertFalse(this.apply("$$/pl?typeq -> lst[int,str]::T").isFail());
        assertFalse(this.apply("$$/pl -> [1,'a']").isFail());
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/pl/0?typeq"));
        assertEquals(ObjmtronSerializer.parse("str::T"), this.apply("*$$/pl/1?typeq"));
        assertFalse(this.apply("$$/pl/0 -> 5").isFail());
        assertTrue(this.apply("$$/pl/0 -> 'b'").isFail());
        assertFalse(this.apply("$$/pl/1 -> 'b'").isFail());
        assertTrue(this.apply("$$/pl/1 -> 6").isFail());
        assertEquals(this.apply("[5,'b']"), this.apply("*$$/pl"));
        // a name no index writes lies beside the lst, no part of it; a delete of a part, and a pattern write over every
        // part, are judged by what the lst holds after them
        assertFalse(this.apply("$$/pl/note -> 'n'").isFail());
        assertEquals(this.apply("'n'"), this.apply("*$$/pl/note"));
        assertTrue(this.apply("$$/pl/0 -> noobj").isFail());
        assertTrue(this.apply("$$/pl/+ -> 5").isFail());
        assertEquals(this.apply("[5,'b']"), this.apply("*$$/pl"));
        // past its finite runs the lst's tail is open, and an index a ranged run may or may not reach is the data's
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/pl/2?typeq"));
        assertFalse(this.apply("$$/pq?typeq -> lst[int{1,2},str]::T").isFail());
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/pq/0?typeq"));
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/pq/1?typeq"));
        // a rec in a lst (a lst in a lst's brackets is no fURI): a write two steps down is judged by the whole, and
        // ?typeq reads on past the rec, a field as its predicate declares it (Marko, 2026-12-24: "all polys")
        assertFalse(this.apply("$$/pn?typeq -> lst[int,tqwalker]::T").isFail());
        assertFalse(this.apply("$$/pn -> [1,tqwalker::[name=>'ada',age=>36]]").isFail());
        assertTrue(this.apply("$$/pn/1/age -> 'old'").isFail());
        assertFalse(this.apply("$$/pn/1/age -> 37").isFail());
        assertEquals(this.apply("37"), this.apply("*$$/pn/1/age"));
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/pn/1/age?typeq"));
        // a bag of declared lsts: each member holds the write
        assertFalse(this.apply("$$/pb?typeq -> lst[int,str]{*}::T").isFail());
        assertFalse(this.apply("$$/pb -> {[1,'a'],[2,'b']}").isFail());
        assertTrue(this.apply("$$/pb/0 -> 'z'").isFail());
        assertFalse(this.apply("$$/pb/0 -> 9").isFail());
        // a rel holds its arrow's head at the address its tail names, judged by the rel declared
        assertFalse(Machine.write(
                        f(make("$$/pv")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("(#::T=>int::T)"))
                            .isFail());
        assertFalse(this.apply("$$/pv -> (a=>1)").isFail());
        assertTrue(this.apply("$$/pv/a -> 'z'").isFail());
        assertFalse(this.apply("$$/pv/a -> 2").isFail());
        assertEquals(this.apply("2"), this.apply("*$$/pv/a"));
        // a poly a span sweeps holds its parts too: x/+ -> lst[int,str]::T, stored as {2}lst[int,str]::T at x, makes
        // each child of x a lst[int,str], so a write into one is a write to that lst
        assertFalse(this.apply("$$/sl/+?typeq -> lst[int,str]::T").isFail());
        assertFalse(this.apply("$$/sl/a -> [1,'a']").isFail());
        assertTrue(this.apply("$$/sl/a/0 -> 'b'").isFail());
        assertFalse(this.apply("$$/sl/a/0 -> 5").isFail());
        assertEquals(this.apply("[5,'a']"), this.apply("*$$/sl/a"));
        // a swept lst that holds nothing is judged by the slot ?typeq reads there, and restating that slot stores
        // nothing
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/sl/b/0?typeq"));
        assertTrue(this.apply("$$/sl/b/0 -> 'b'").isFail());
        assertFalse(this.apply("$$/sl/b/0?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/sl/+?typeq -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/sl/b/0?typeq"));
        assertFalse(this.apply("$$/pp/+?typeq -> tqwalker::T").isFail());
        assertFalse(this.apply("$$/pp/ada -> tqwalker::[name=>'ada',age=>36]").isFail());
        assertTrue(this.apply("$$/pp/ada/age -> 'old'").isFail());
        assertFalse(this.apply("$$/pp/ada/age -> 37").isFail());
        // a declared rec that holds nothing has each field judged by the type its predicate declares there, as a lst's
        // index is
        assertFalse(this.apply("$$/pr?typeq -> rec::T[?[name=>str::T,age=>int::T]]").isFail());
        assertTrue(this.apply("$$/pr/age -> 'old'").isFail());
        assertFalse(this.apply("$$/pr/age -> 37").isFail());
        // once the rec is stored it is judged whole: an edit that leaves it without its name is refused, and the one that
        // gives it its name is admitted
        assertTrue(this.apply("$$/pr/age -> 38").isFail());
        assertFalse(this.apply("$$/pr/name -> 'ada'").isFail());
        assertFalse(this.apply("$$/pr/age -> 38").isFail());
        // an optional key's part is optional: a delete may empty it
        assertFalse(this.apply("$$/ps?typeq -> rec::T[?[{?}skill=>str::T]]").isFail());
        assertFalse(this.apply("$$/ps/skill -> noobj").isFail());
        // a declared lst that holds nothing has each part judged by the type it registers there (Marko, 2026-12-05)
        assertFalse(this.apply("$$/pe?typeq -> lst[int,str]::T").isFail());
        assertTrue(this.apply("$$/pe/0 -> 'b'").isFail());
        assertFalse(this.apply("$$/pe/0 -> 5").isFail());
        assertTrue(this.apply("$$/pe/1 -> 6").isFail());
        assertFalse(this.apply("$$/pe/1 -> 'a'").isFail());
        // a slot's declared point coefficient is its point: lst[{2}int,str] holds two ints at index 0, and lst[{?}int,str] one or
        // none
        assertFalse(this.apply("$$/pm?typeq -> lst[{2}int,str]::T").isFail());
        assertTrue(this.apply("$$/pm/0 -> 5").isFail());
        assertFalse(this.apply("$$/pm/0 -> {5,6}").isFail());
        assertFalse(this.apply("$$/po?typeq -> lst[{?}int,str]::T").isFail());
        assertFalse(this.apply("$$/po/0 -> 5").isFail());
        assertFalse(this.apply("$$/po/0 -> noobj").isFail());
        // and by its point, the point coefficient at that index: two ints at one, or none, are refused
        assertTrue(this.apply("$$/pe/0 -> {5,6}").isFail());
        assertTrue(this.apply("$$/pe/0 -> noobj").isFail());
        assertEquals(this.apply("5"), this.apply("*$$/pe/0"));
        // what each lst of a bag holds at an index is read there together, so every one is judged
        assertFalse(this.apply("$$/bh?typeq -> {2}int{*}::T").isFail());
        assertTrue(this.apply("$$/bh -> {['s'],[1]}").isFail());
        assertFalse(this.apply("$$/bh -> {[2],[1]}").isFail());
        // re-declaring what a lst's slot already says stores nothing: withdrawn with the lst, the address is free
        assertFalse(this.apply("$$/rt?typeq -> lst[int,str]::T").isFail());
        assertFalse(this.apply("$$/rt/0?typeq -> int::T").isFail());
        assertFalse(this.apply("$$/rt?typeq -> noobj").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/rt/0?typeq"));
        assertFalse(this.apply("$$/pk?typeq -> lst[int{*}]::T").isFail());
        assertFalse(this.apply("$$/pk -> [1,2,3]").isFail());
        assertEquals(ObjmtronSerializer.parse("int::T"), this.apply("*$$/pk/2?typeq"));
        assertTrue(this.apply("$$/pk/1 -> 'x'").isFail());
        assertFalse(this.apply("$$/pk/1 -> 7").isFail());
        assertTrue(this.apply("$$/pk -> [1,'x']").isFail());
        assertFalse(this.apply("$$/pw?typeq -> tqwalker::T").isFail());
        assertFalse(this.apply("$$/pw -> tqwalker::[name=>'ada',age=>36]").isFail());
        assertTrue(this.apply("$$/pw/age -> 'old'").isFail());
        assertFalse(this.apply("$$/pw/age -> 37").isFail());
        assertEquals(this.apply("37"), this.apply("*$$/pw/age"));
    }

    /**
     * A LEVEL IS CLOSED WHATEVER WRITES IT: a poly written at an address puts its parts on the levels below it, judged
     * as the parts written one by one would be, by the declaration nearest each, and a branch lays its value out below
     * it. A poly written again replaces the parts it held, so a level counts the new ones alone.
     */
    @Test
    default void testAPolyWrittenAtAHeadIsHeldToItsLevels() {
        this.typeQSpace();
        assertFalse(this.apply("$$/ph?typeq -> {2}int{*}::T").isFail());
        assertTrue(this.apply("$$/ph -> [a=>'s']").isFail());
        assertTrue(this.apply("$$/ph/a -> 's'").isFail());
        assertEquals(noobj(), this.apply("*$$/ph/a"));
        assertFalse(this.apply("$$/ph -> [a=>1]").isFail());
        assertEquals(this.apply("1"), this.apply("*$$/ph/a"));
        assertTrue(this.apply("$$/ph -> [1,'s']").isFail());
        assertTrue(this.apply("$$/ph/ -> [c=>'s']").isFail());
        assertEquals(noobj(), this.apply("*$$/ph/c"));
        assertFalse(this.apply("$$/ph/ -> [c=>3]").isFail());
        assertEquals(this.apply("3"), this.apply("*$$/ph/c"));
        assertFalse(this.apply("$$/pi?typeq -> {3}int::T").isFail());
        assertTrue(this.apply("$$/pi -> [a=>[b=>'deep']]").isFail());
        assertFalse(this.apply("$$/pi -> [a=>[b=>4]]").isFail());
        assertEquals(this.apply("4"), this.apply("*$$/pi/a/b"));
        // a declaration below the address judges its own part
        assertFalse(this.apply("$$/pj/a?typeq -> str::T").isFail());
        assertTrue(this.apply("$$/pj -> [a=>5]").isFail());
        assertFalse(this.apply("$$/pj -> [a=>'ok',b=>5]").isFail());
        // the point is the level's: a rec written again replaces the parts the old one put there
        assertFalse(this.apply("$$/pc?typeq -> {2}int{2}::T").isFail());
        assertTrue(this.apply("$$/pc -> [a=>1]").isFail());
        assertFalse(this.apply("$$/pc -> [a=>1,b=>2]").isFail());
        assertFalse(this.apply("$$/pc -> [c=>3,d=>4]").isFail());
        assertTrue(this.apply("$$/pc -> [c=>3,d=>4,e=>5]").isFail());
        assertEquals(this.apply("3"), this.apply("*$$/pc/c"));
        assertEquals(noobj(), this.apply("*$$/pc/a"));
    }

    /**
     * A SPAN UNFOLDS NO FURTHER THAN THE TYPER'S BOUND for a uri's span (::compiler/process/typer/unfold/uri, 100 by
     * default): a declaration whose span has a last level past it is refused, a pattern's wildcards counting as levels,
     * and no data is read to tell, so an open span is stored however deep the data runs (Marko, 2026-12-26: a
     * declaration reads no data).
     */
    @Test
    default void testASpanUnfoldsNoFurtherThanTheTypersBound() {
        this.typeQSpace();
        assertFalse(
                Machine.write(f(make("$$/du")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{100}int::T"))
                        .isFail());
        assertTrue(
                Machine.write(f(make("$$/dv")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{101}int::T"))
                        .isFail());
        assertTrue(Machine.write(
                        f(make("$$/dw/+")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{100}int::T"))
                           .isFail());
        assertTrue(Machine.write(
                        f(make("$$/dx")).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("{1,101}int::T"))
                           .isFail());
        assertFalse(this.apply("$$/ob -> 1").isFail());
        assertFalse(this.apply("$$/ob/a -> 2").isFail());
        assertFalse(this.apply("$$/ob/a/b -> 3").isFail());
        try {
            Machine.current().compiler().process().typer().at("unfold/uri", jnt(2), Poly.MUTABLE);
            assertFalse(this.apply("$$/ob?typeq -> {+}int::T").isFail());
        } finally {
            Machine.current().compiler().process().typer().at("unfold/uri", jnt(Typer.UNFOLD_DEFAULT), Poly.MUTABLE);
        }
    }

    /**
     * A DECLARATION IS EXPLICIT: typeq infers nothing from the data, so a write declares nothing, whether it names one
     * address, a pattern's matches or a branch's entries: another kind written there later is admitted, and ?typeq
     * answers anything where nothing is declared.
     */
    @Test
    default void testAWriteDeclaresNothing() {
        this.typeQSpace();
        assertFalse(this.apply("$$/fw -> 5").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/fw?typeq"));
        assertFalse(this.apply("$$/fw -> 'five'").isFail());
        assertEquals(this.apply("'five'"), this.apply("*$$/fw"));
        assertFalse(this.apply("$$/fw -> noobj").isFail());
        assertFalse(this.apply("$$/fx -> [1,2]").isFail());
        assertFalse(this.apply("$$/fx/+ -> 'x'").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/fx/0?typeq"));
        assertFalse(this.apply("$$/fx/0 -> 5").isFail());
        assertFalse(this.apply("$$/fx -> 'flat'").isFail());
        assertEquals(this.apply("'flat'"), this.apply("*$$/fx"));
        assertFalse(this.apply("$$/fy/ -> [a=>1]").isFail());
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/fy/a?typeq"));
        assertFalse(this.apply("$$/fy/a -> 'one'").isFail());
        assertEquals(this.apply("'one'"), this.apply("*$$/fy/a"));
    }

    /**
     * ONLY DATA PATHS ARE TYPED (Marko, 2026-12-05: "I would not allow machine typing quite yet"): a declaration at an
     * address with a machine part is refused, the root's (::) included, while a bare root before data is no machine
     * (::/x is /x).
     */
    @Training.SkipTraining(
            reason =
                    "the subject is typeq's guard verdict on a declaration's address (refused or not), not a value an expression evaluates to")
    @ParameterizedTest
    @CsvSource(
            value = {
                    "::               % true",
                    "::a::/x          % true",
                    "//0::a::/x       % true",
                    "~::c::           % true",
                    "::a::/x?q=1      % true",
                    "::/typeq_data    % false",
            },
            delimiter = '%')
    default void testOnlyDataPathsAreTyped(final String path, final boolean refused) {
        final QProc.OnWrite guard = QCollection.typeQ().onWrite().orElseThrow();
        assertEquals(
                refused,
                guard.preWrite(f(path.trim()).addQ(TYPEQ_PATTERN.toString()), ObjmtronSerializer.parse("int::T"))
                        .orElseThrow()
                        .isFail(),
                path);
    }

    /**
     * A TYPE NAMED BY ITS OWN DECLARATION'S ADDRESS DESCRIBES, AND JUDGES NOTHING (Marko, 2026-12-06; SchemaSpace.Helper):
     * a database space declares what a collection holds under the collection's address, no ?typeq in the name (Marko,
     * 2026-12-25: "No more ?typeq in the type uri"), so a value written beside its records is not type checked by it,
     * while the same type under its own name refuses one. Either is declared over data it does not hold, as a declaration
     * reads no data (Marko, 2026-12-26). Each declaration reads back as written.
     */
    @Test
    default void testATypeNamedByItsDeclarationDescribes() {
        this.typeQSpace();
        final fURI described = this.typeQBaseURI().extend("described");
        final fURI declared = this.typeQBaseURI().extend("declared");
        final Obj records = ObjmtronSerializer.parse("{2}int{*}::T");
        try {
            assertFalse(Machine.write(described.extend("old"), ObjmtronSerializer.parse("'was here'"))
                                .isFail());
            assertFalse(
                    Machine.write(
                                    described.addQ(TYPEQ_PATTERN.toString()),
                                    records.vid(described))
                            .isFail(),
                    "a describing type is declared over data it does not hold");
            assertFalse(Machine.write(declared.extend("old"), ObjmtronSerializer.parse("'was here'"))
                                .isFail());
            assertFalse(
                    Machine.write(declared.addQ(TYPEQ_PATTERN.toString()), records)
                            .isFail(),
                    "a constraining type is declared over data it does not hold");
            assertFalse(
                    Machine.write(described.extend("a"), ObjmtronSerializer.parse("'free'"))
                            .isFail(),
                    "a describing type judges no write");
            assertTrue(
                    Machine.write(declared.extend("a"), ObjmtronSerializer.parse("'free'"))
                            .isFail(),
                    "a constraining type refuses one");
            assertEquals(described, Machine.read(described.addQ(TYPEQ_PATTERN.toString())).vid(), "it reads back as written");
            // a union named so describes too, as a document store declares a collection holding values beside its records
            final fURI union = this.typeQBaseURI().extend("described_union");
            assertFalse(Machine.write(union.addQ(TYPEQ_PATTERN.toString()),
                            ObjmtronSerializer.parse("{2}#{*}::T[union(rec::T[?[name=>str::T]],int::T)]").vid(union))
                                .isFail(), "a describing union is declared");
            assertFalse(Machine.write(union.extend("a"), ObjmtronSerializer.parse("'anything'")).isFail(),
                    "a union named by its declaration's address judges no write");
        } finally {
            Machine.write(this.typeQBaseURI().extend("described_union").addQ(TYPEQ_PATTERN.toString()), noobj());
            Machine.write(this.typeQBaseURI().extend("described_union").extend("a"), noobj());
            Machine.write(described.addQ(TYPEQ_PATTERN.toString()), noobj());
            Machine.write(declared.addQ(TYPEQ_PATTERN.toString()), noobj());
            Machine.write(described.extend("old"), noobj());
            Machine.write(described.extend("a"), noobj());
            Machine.write(declared.extend("old"), noobj());
        }
    }

    /**
     * A BRANCH READS THE DECLARATIONS BELOW ITS HEAD (Marko, 2026-12-06), each as stored and keyed by its path below the
     * head, as a branch read of the data keys its arrows: x/ is x/+/, its children's, and x/#/ every one below, x's own
     * keyed by the empty path. A pattern keeps its meaning, read at its head, and a branch with nothing declared below
     * answers anything, as an address nothing covers does.
     */
    @Test
    default void testABranchReadListsTheDeclarationsBelow() {
        this.typeQSpace();
        assertFalse(this.apply("$$/den?typeq -> {2}int{*}::T").isFail());
        assertFalse(this.apply("$$/den/fox?typeq -> str::T").isFail());
        assertFalse(this.apply("$$/den/vixen?typeq -> bool::T").isFail());
        assertFalse(this.apply("$$/den/vixen/cub?typeq -> real::T").isFail());
        final Map<fURI, Obj> children = new LinkedHashMap<>();
        this.apply("*$$/den/?typeq").stream()
                .forEach(arrow -> children.put(
                        arrow.asRel().first().uriValue(), arrow.asRel().second()));
        assertEquals(
                Map.of(f("fox"), ObjmtronSerializer.parse("str::T"), f("vixen"), ObjmtronSerializer.parse("bool::T")),
                children);
        assertEquals(
                children,
                this.apply("*$$/den/+/?typeq").stream()
                        .collect(Collectors.toMap(
                                arrow -> arrow.asRel().first().uriValue(),
                                arrow -> arrow.asRel().second())));
        assertEquals(4L, this.apply("*$$/den/#/?typeq").stream().count(), "the head, its children and a grandchild");
        assertTrue(this.apply("*$$/den/#/?typeq").stream()
                           .anyMatch(arrow -> f("vixen/cub").equals(arrow.asRel().first().uriValue())));
        assertEquals(
                ObjmtronSerializer.parse("int{*}::T"), this.apply("*$$/den/+?typeq"), "a pattern is read at its head");
        assertEquals(ObjmtronSerializer.parse("#{*}::T"), this.apply("*$$/den/fox/?typeq"), "nothing declared below");
    }

    /**
     * A DESCRIPTION OWNS NO SUBTREE (SchemaSpace.Helper): a declaration above a describing type type checks the writes
     * to the levels it reaches as if the description were not there, whichever came first, so a collection already
     * described is no more free than one not yet described. A description declared at a pattern describes too, and the same type declared at
     * another address constrains, its name being its own.
     */
    @Test
    default void testADescriptionShadowsNothing() {
        this.typeQSpace();
        final String typeq = TYPEQ_PATTERN.toString();
        final fURI zoo = this.typeQBaseURI().extend("zoo");
        final fURI pens = zoo.extend("pens");
        final fURI aviary = zoo.extend("aviary");
        final Obj rows = ObjmtronSerializer.parse("{2}int{*}::T");
        try {
            // described first, constrained from above later
            assertFalse(
                    Machine.write(pens.addQ(typeq), rows.vid(pens)).isFail());
            assertFalse(Machine.write(zoo.addQ(typeq), ObjmtronSerializer.parse("{3}int::T"))
                                .isFail());
            assertTrue(
                    Machine.write(pens.extend("b"), ObjmtronSerializer.parse("'tiger'"))
                            .isFail(),
                    "a write below a description is type checked by the declaration above it");
            assertFalse(Machine.write(pens.extend("b"), ObjmtronSerializer.parse("5"))
                                .isFail());
            // constrained from above first, described later: the same
            assertFalse(Machine.write(aviary.addQ(typeq), rows.vid(aviary))
                                .isFail());
            assertTrue(Machine.write(aviary.extend("c"), ObjmtronSerializer.parse("'parrot'"))
                               .isFail());
            // a description at a pattern is stored at its head and describes as well
            assertFalse(Machine.write(
                            zoo.extend("barn").extend("+").addQ(typeq),
                            ObjmtronSerializer.parse("int::T")
                                    .vid(zoo.extend("barn")))
                                .isFail());
            assertTrue(
                    Machine.write(zoo.extend("barn").extend("d"), ObjmtronSerializer.parse("'horse'"))
                            .isFail(),
                    "the declaration above still judges below a described pattern");
            Machine.write(zoo.addQ(typeq), noobj());
            assertFalse(
                    Machine.write(zoo.extend("barn").extend("d"), ObjmtronSerializer.parse("'horse'"))
                            .isFail(),
                    "with nothing above, a description judges nothing");
            // the name is the type's own: the description declared at another address constrains there
            assertFalse(Machine.write(zoo.extend("moat").addQ(typeq), rows.vid(pens))
                                .isFail());
            assertTrue(
                    Machine.write(zoo.extend("moat").extend("e"), ObjmtronSerializer.parse("'eel'"))
                            .isFail(),
                    "a type named by another address's declaration constrains");
        } finally {
            Machine.write(zoo.addQ(typeq), noobj());
            Machine.write(pens.addQ(typeq), noobj());
            Machine.write(aviary.addQ(typeq), noobj());
            Machine.write(zoo.extend("barn").addQ(typeq), noobj());
            Machine.write(zoo.extend("moat").addQ(typeq), noobj());
            Machine.write(pens.extend("b"), noobj());
            Machine.write(zoo.extend("barn").extend("d"), noobj());
        }
    }

    /**
     * ONE DECLARATION AT A TIME: a declaration reads what its head holds and stores it back with its own levels, so
     * declarations made at once at one head each keep their levels, none lost to another's store.
     */
    @Test
    default void testDeclarationsAtOneHeadAreAllKept() throws Exception {
        this.typeQSpace();
        final int writers = 16;
        final Obj type = ObjmtronSerializer.parse("int{*}::T");
        final List<fURI> patterns = IntStream.rangeClosed(1, writers)
                .mapToObj(depth -> f(make("$$/many" + "/+".repeat(depth))).addQ(TYPEQ_PATTERN.toString()))
                .toList();
        final CountDownLatch start = new CountDownLatch(1);
        final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        try {
            final List<Future<Obj>> declared = patterns.stream()
                    .map(pattern -> pool.submit(() -> {
                        start.await();
                        return Machine.write(pattern, type);
                    }))
                    .toList();
            start.countDown();
            for (final Future<Obj> each : declared)
                assertFalse(each.get(60, TimeUnit.SECONDS).isFail());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(writers, this.apply("*$$/many?typeq").stream().count());
    }

    private Obj apply(final String expression) {
        return ObjmtronSerializer.parse(make(expression)).apply();
    }
}
