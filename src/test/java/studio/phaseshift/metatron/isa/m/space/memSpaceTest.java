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

package studio.phaseshift.metatron.isa.m.space;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.TestReport;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.*;
import studio.phaseshift.metatron.isa.AbstractSpaceTest;
import studio.phaseshift.metatron.isa.RouteTest;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.io.File;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.DATA;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.ROOT;
import static studio.phaseshift.metatron.Tokens.SUPER;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.MEM_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

@TestReport
public class memSpaceTest extends AbstractSpaceTest implements PartQTest, SubQTest, LineQTest, LockQTest, IncrQTest, DecQTest, AnalQTest, TypeQTest, RouteTest, SweepTest {

    public memSpaceTest() {
        super(() -> {
            /*Graphitty.log(memSpaceTest.class).debug("deleting persisted memspace data at {{y}}/tmp/memspace-test.mtron{{X}}");
            final File file = new File("/tmp/memspace-test.mtron");
            if (file.exists())
                file.delete();*/
            final Space space = memSpace.of(rec(uri(PATTERN), uri("/t/#")), /*uri(PERSIST), uri("/tmp/memspace-test.mtron"),*/ f("::mem/space/mem"));
            space.addQ(QCollection.subQ());
            space.addQ(QCollection.lockQ());
            space.addQ(QCollection.typeQ());
            return space;
        });
    }

    @Test
    void testPartQNativeBag() {
        this.attachQ(QCollection.PARTQ_TID);
        this.getSpace().write(f("/t/bag"), Machine.evaluate("{1,2,3,4}"));
        assertEquals(List.of(jnt(1), jnt(2)), this.getSpace().read(f("/t/bag?partq=2/1")).stream().toList());
        this.getSpace().write(f("/t/one"), jnt(1));
        assertEquals(jnt(1), this.getSpace().read(f("/t/one?partq=1/1")));
    }

    @Override
    public fURI typeQBaseURI() {
        return f(this.baseURI.toString() + "/typeq");
    }

    @Override
    public fURI incrQBaseURI() {
        return f(this.baseURI.toString() + "/incrq");
    }

    @Override
    public fURI decqBaseURI() {
        return f(this.baseURI.toString() + "/decq");
    }

    @Override
    public fURI analQBaseURI() {
        return f(this.baseURI.toString() + "/analq");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[18=>cool,32=>hot]",
            "[?>18=>warm]"
    })
    void testDeleteRecordByWildcard(final String record) {
        checkCodeParseApply(LOG, "/t/join/keys -> " + record, record);
        checkCodeEvaluate(LOG, "/t/join/# -> noobj", "*/t/join/keys", "noobj");
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void testMemSpaceAsCode(final boolean serialize, @TempDir final File directory) {
        Machine.evaluate("memspace::[pattern=></snapshot/#>]@::mem/space/snapshot");
        final String convert = "*::mem/space/snapshot.as(code::T)";
        assertEquals(List.of(), Machine.evaluate(convert).asCode().codeValue());
        Machine.evaluate("/snapshot/a -> 'hello'; /snapshot/b -> [1,2,3]");
        final Obj a = Machine.read(f("/snapshot/a"));
        final Obj b = Machine.read(f("/snapshot/b"));
        if (serialize)
            Machine.evaluate("fsspace::[pattern=>snap:#,route=>[snap:=><" + directory + ">]]@::mem/space/snap");
        final Obj snapshot = Machine.evaluate(serialize ? convert + ".to(<snap:usr.memspace.mtron>)" : convert);
        Machine.evaluate("/snapshot/a -> noobj; /snapshot/b -> noobj");
        assertEquals(noobj(), Machine.read(f("/snapshot/a")));
        assertEquals(noobj(), Machine.read(f("/snapshot/b")));
        if (serialize)
            Machine.Helper.evaluate(new File(directory, "usr.memspace.mtron"));
        else
            Machine.evaluate(snapshot.asCode());
        assertEquals(a, Machine.read(f("/snapshot/a")));
        assertEquals(b, Machine.read(f("/snapshot/b")));
    }

    @Test
    public void testPersistence() {
        File file = new File("/tmp/memspace-test.mtron");
        assert !file.exists() || file.delete();
        final memSpace space = memSpace.of(rec(
                uri(DATA), uri("/tmp/memspace-test.mtron"),
                uri(PATTERN), uri("/tt/#")), f("::mem/space/mem_persist_1"));
        final Map<fURI, Obj> data = generateRandomData(space.pattern().retractPattern(), 10);
        data.forEach(Machine::write);
        data.forEach((k, v) -> assertEquals(v, Space.Helper.detach(Machine.read(k))));
        space.close();
        final memSpace space2 = memSpace.of(rec(
                uri(DATA), uri("/tmp/memspace-test.mtron"),
                uri(PATTERN), uri("/tt/#")), f("::mem/space/mem_persist_2"));
        data.forEach((k, v) -> assertEquals(v, Space.Helper.detach(Machine.read(k))));
        space2.close();
    }

    @Test
    public void testReadsKeepSpaceSuperRelation() {
        final memSpace live = memSpace.of(rec(uri(PATTERN), uri("/live_parent/#"), uri(SUPER), uri("/space_super")), f("::mem/space/live_parent"));
        final memSpace other = memSpace.of(rec(uri(PATTERN), uri("/live_other/#"), uri(SUPER), uri("/other_super")), f("::mem/space/live_other"));
        final Obj superSpace = uri("/space_super");
        final Obj otherSuperSpace = uri("/other_super");
        final fURI holder = this.baseURI.extend("holder");
        try {
            // a space stored at the key
            Machine.write(holder, rec(uri("s"), live));
            AbstractMetatronTest.checkEquality(LOG, uri("/live_parent/#"),
                    Machine.read(holder.extend("s").extend(PATTERN)).selfVID(null), true);
            AbstractMetatronTest.checkEquality(LOG, superSpace, live.at(SUPER), true);
            // a bag of spaces at a key, read below by Rec.at
            final Obj read = rec(uri("a"), objs(live, other)).at(uri(f("a").extend(PATTERN)));
            AbstractMetatronTest.checkEquality(LOG, objs(uri("/live_parent/#"), uri("/live_other/#")),
                    objs(read.stream().map(obj -> (Obj) obj.selfVID(null)).toList()), true);
            AbstractMetatronTest.checkEquality(LOG, superSpace, live.at(SUPER), true);
            AbstractMetatronTest.checkEquality(LOG, otherSuperSpace, other.at(SUPER), true);
        } finally {
            Machine.write(holder, noobj());
            live.close();
            other.close();
        }
    }

    @ParameterizedTest()
    @TestData(value = {
            "/t/code -> [a => [x => 1, y => 2], b => 'hello']"
    })
    @CsvSource(value = {
            "*/t/code       % [a=>[x=>1,y=>2],b=>'hello']",
            "*/t/code/a     % [x=>1,y=>2]",
            // a cell that is only a 'quoted' str loses its quotes to the CSV parser (' is its quote character)
            "*/t/code/b     % \"hello\"",
            "*/t/code/a/x   % 1",
            "*/t/code/a/y   % 2",
            // a + read is a stream of what it matched
            "*/t/code/a/+   % {1,2}",
            // in between deciding whether recs can be index accessed
            // "*/t/code/a/0   % 1",
            // "*/t/code/a/1   % 2",
            // "*/t/code/0/a/x % 1",
            // "*/t/code/1     % \"hello\"",
            // "*/t/code/+/a  % [1,2]",
    }, delimiter = '%')
    void testListElementReads(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest()
    @TestData(value = {
            "/dev/proj -> [name => 't', code => [[kind => 'class', sig => 'greet(String)'], [kind => 'ctor']]]"
    })
    @CsvSource(value = {
            "*/dev/proj/name   % \"t\"",
            "*/dev/proj/code   % [[kind=>'class',sig=>'greet(String)'], [kind=>'ctor']]",
            "*/dev/proj/code/0 % [kind=>'class',sig=>'greet(String)']",
            "*/dev/proj/code/1 % [kind=>'ctor']",
            "*/dev/proj/code/+ % {[kind=>'class',sig=>'greet(String)'], [kind=>'ctor']}",
            "*/dev/proj/code/0/kind % \"class\"",
    }, delimiter = '%')
    void testProjectStructuredListReads(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest()
    @TestData(value = {
            "/t/proj -> [name => 't', code => []]",
            "/t/proj/code/0 -> ['kind' => 'method', 'name' => 'greet']"
    })
    @CsvSource(value = {
            "*/t/proj/name   % \"t\"",
            "*/t/proj/code   % [['kind'=>'method','name'=>'greet']]",
            "*/t/proj/code/0 % ['kind'=>'method','name'=>'greet']",
    }, delimiter = '%')
    void testRecListFieldAppendWrite(final String code, final String expected) {
        // an element write into a rec list field that is still empty — the ide pull
        // grows its code list this way; the element must be written at index == size
        // (Lst.at append) instead of throwing "lst index out of bounds: 0 > 0".
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A WRITE PAST A LST'S END GROWS IT (Marko, 2026-12-02): the positions between hold noobj, the holes a lst keeps at
     * its ordinals; a noobj written past the end deletes nothing, and a negative index counts from the end and fails before
     * the start. A write below a slot reaches into the poly the slot holds, so a slot past the end, or a hole, holds none
     * to write into and the write is refused by name.
     */
    @ParameterizedTest()
    @TestData(value = {
            "/t/gap -> [1]",
            "/t/gap/3 -> 4",
            "/t/gap/9 -> noobj",
            "/t/neg -> [5,6,7]",
            "/t/neg/-1 -> 8",
            "/t/nest -> [5,6,[x=>7]]",
            "/t/nest/-1/x -> 8",
    })
    @CsvSource(value = {
            "*/t/gap        % [1,noobj,noobj,4]",
            "*/t/gap/3      % 4",
            "*/t/gap/1      % noobj",
            "*/t/neg        % [5,6,8]",
            "/t/neg/-4 -> 9               % <ERROR>",
            "*/t/nest                     % [5,6,[x=>8]]",
            "/t/gap/6/x -> 1              % <ERROR>",
            "/t/gap/1/x -> 1              % <ERROR>",
            "/t/nest/-9/x -> 1            % <ERROR>",
    }, delimiter = '%')
    void testLstWritePastTheEnd(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest()
    @TestData(value = {
            // A BRANCH URI IS A SUM OF ADDRESSES (Marko, 2026-11-10), n uris read and written in parallel (2026-11-13):
            // the access point linearizes it, and its write writes each term
            "/t/br/{a,b}/c -> 23"
    })
    @CsvSource(value = {
            "/t/session -> [renderer=>[/m/web/portal_page/hello=>[js=>42]]]; */t/session/renderer/m % [web=>[portal_page=>[hello=>[js=>42]]]]",
            "*/t/br/{a,b}/c                        % {2}23",
            // two branched segments are the product of their terms, four addresses, two of them written
            "*/t/br/{a,b}/{c,d}                    % {2}23",
            "/t/br/{a,b}/{c,d} -> 1; */t/br/{a,b}/{c,d}  % {4}1",
            "*/t/br/a/c                            % 23",
            "*/t/br/b/c                            % 23",
            "*/t/br/+/c                            % {2}23",
            // a branch that holds nothing adds nothing, and a branch may span segments
            "*/t/br/{a,b,q}/c                      % {2}23",
            "*/t/br/{a/x,b}/c                      % 23",
            // a sum, not a union: the wildcard and the a branch both read /t/br/a/c
            "*/t/br/{+,a}/c                        % {3}23",
            "*<{/,/t/br/absent:Z}>                  % noobj",
            "/t/forest -> [branch=>[name=>7],deep=>[twig=>[name=>8],bud=>[name=>9]]]; *</t/forest/#/name:N> % {branch=>[N=>name=>7],deep=>{twig=>[N=>name=>8],bud=>[N=>name=>9]}}",
            "/t/members -> {[station=>[temp=>18]],[station=>[temp=>23]]}; *</t/members/{+:B/,+/temp:T}> % station=>[B=>[station=>[temp=>{18,23}]],T=>temp=>{18,23}]",
            // the branches are separate addresses: rewriting or deleting one leaves the other
            "/t/br/a/c -> 7; */t/br/{a,b}/c        % {7,23}",
            "/t/br/a/c -> noobj; */t/br/{a,b}/c    % 23",
            // the write answers its obj, as any write does (x -> y is y), however many terms it wrote
            "/t/br/{x,y}/c -> 5                    % 5",
            "/t/br/{x,y}/c -> noobj                % noobj",
    }, delimiter = '%')
    void testBranchReadWrite(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @Test
    void testSpanWithSparseAndCyclicListings() {
        final fURI base = f("/flat");
        final fURI deep = f("/flat/x/y/d");
        final fURI cycle = f("/flat/loop");
        final AtomicInteger visits = new AtomicInteger();
        final memSpace flat = new memSpace(mutableMap(uri(PATTERN), uri("/flat/#")), MEM_SPACE_TID, f("::mem/flat"), false) {
            @Override
            public Function<fURI, Iterator<IdObj>> directReader() {
                return pattern -> {
                    if (pattern.equals(cycle.extend("+"))) {
                        if (visits.incrementAndGet() > 40) throw new AssertionError("repeated the cycle");
                        return IdObj.of(cycle, uri("here")).iterator();
                    }
                    return this.sjvm().entrySet().stream().filter(entry -> entry.getKey().test(pattern))
                            .map(entry -> IdObj.of(entry.getKey(), entry.getValue())).iterator();
                };
            }
        };
        flat.write(cycle, uri("here"));
        flat.write(deep, uri("before"));
        final fURI span = fURI.Singleton.valueOf("/flat/+{*}/d");
        assertEquals(uri("before"), flat.read(span).selfVID(null));
        flat.write(span, uri("after"));
        assertEquals(uri("after"), flat.read(deep).selfVID(null));
        assertEquals(uri("after"), flat.read(base.extend("d")).selfVID(null));
    }

    @Test
    void testSpanChecksTheRootConstraintOnItsZeroArm() {
        final memSpace constrained = memSpace.unregistered(rec(uri(PATTERN), uri("flat:#"), uri(ROOT), T(REC_TID)), f("::mem/constrained"));
        final fURI root = f("flat:col/id");
        assertEquals(true, constrained.write(root, uri("value")).isFail());
        assertEquals(true, constrained.write(fURI.Singleton.valueOf("flat:col/+{*}/id"), uri("value")).isFail());
        assertEquals(noobj(), constrained.read(root));
    }

    /**
     * A READ COUNTS AS ITS URI COUNTS (Marko, 2026-12-11): what a uri names comes back counted as the uri is, by the
     * copies of the uri value ({2}<a>) and by a term's own exact point (<{2}a>, a branch member's {2}a), through from,
     * at and a pattern alike, and the store is not written. Each row: the expression % its answer.
     */
    @ParameterizedTest()
    @TestData(value = {"/t/br/{a,b}/c -> 23", "/t/ref -> {2}</t/br/a/c>", "/t/refs -> {2}</t/br/{{3}a,b}/c>",
            "/t/members -> {[station=>[temp=>18]],[station=>[temp=>23]]}"})
    @CsvSource(value = {
            // a term's own point
            "*</t/br/a/{2}c>                       % {2}23",
            "*</t/br/{{2}a,b}/c>                   % {3}23",
            "*</t/br/{{-1}a,{2}b}/c>               % 23",
            "from(</t/br/a/c> + </t/br/a/c>)       % {2}23",
            "from(</t/br/{a,b}/c>.minus(</t/br/b/c>)) % 23",
            // the uri value's copies, written or stored, and both together
            "*({2}</t/br/a/c>)                     % {2}23",
            "*({2}</t/br/{{3}a,b}/c>)              % {8}23",
            "@({2}</t/br/a/c>).count()             % 2",
            "**/t/ref                              % {2}23",
            "**/t/refs                             % {8}23",
            "from(*/t/ref)                         % {2}23",
            // an anchored answer is counted: an expected 23@/t/br/a/c would itself be a write at /t/br/a/c
            "@(*/t/ref).count()                    % 2",
            "@(*/t/refs).count()                   % 8",
            "{2}</t/br/a/c>.*_                     % {2}23",
            // at by its own point, a pattern by its point or its copies, and the anchor kept
            "@</t/br/a/{2}c>.count()               % 2",
            "@</t/br/+/{2}c>.count()               % 4",
            "@({2}</t/br/+/c>).count()             % 4",
            "@({2}</t/br/a/c>).vid()               % </t/br/a/c>",
            "*</t/br/+/{2}c>                       % {4}23",
            "*({2}</t/br/+/c>)                     % {4}23",
            // THE COUNT IS THE TID'S (Marko, 2026-12-11): @ anchors at the address, never its point, and * keeps no vid
            // two copies, each anchored at the bare address
            "@</t/br/a/{2}c>.vid()                 % {2}</t/br/a/c>",
            "@</t/br/a/{2}c>.cc()                  % 2",
            "*({2}</t/br/a/c>).cc()                % 2",
            "*({2}</t/br/a/c>).vid()               % noobj",
            // a pattern's zero point reads nothing, and a ranged point is no count: one copy per match
            "@</t/br/+/{0}c>.count()               % 0",
            "@</t/br/+/{?}c>.count()               % 2",
            "*</t/br/{{?}a,b}/c>                   % {2}23",
            // nothing counted is nothing
            "*({2}</t/absent>)                     % noobj",
            // a template's expansion keeps the uri's copies (Uri.apply), and @ anchors a point it does not count bare
            "c.*({2}</t/br/a/${_}>)                % {2}23",
            "@</t/br/a/{?}c>.vid()                 % </t/br/a/c>",
            // a named read's arms are joined, not summed: its copies count once, on what the traversals answer
            "*({2}</t/members/{+:B/,+/temp:T}>).count() % *</t/members/{+:B/,+/temp:T}>.count().mult(2)",
            // a counted read writes nothing, anchored or not
            "*</t/br/a/{2}c>; */t/br/a/c           % 23",
            "@({2}</t/br/a/c>); */t/br/a/c         % 23",
    }, delimiter = '%')
    void testAReadCountsAsItsUriCounts(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A TRAILING / READS THE ARROWS BELOW A HEAD (Marko, 2026-12-05), the root's included: / as a node is the empty
     * path, so its arrows are the root's children, as /+/ reads them, never the relative + (a frame's variables).
     * Each row: the expression % its answer.
     */
    @ParameterizedTest
    @TestData(value = {"/t/rt -> 1", "rt_var -> 2"})
    @CsvSource(value = {
            "*</>.count().eq(*</+/>.count())              % true",
            "*</t/>.count().eq(*</t/+/>.count())          % true",
    }, delimiter = '%')
    void testATrailingSlashAtTheRootReadsItsChildren(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest()
    @TestData(value = {
            // branches in different spaces are written to, and read from, each their own space. Per row, not oneTime:
            // the class rebuilds its /t space before every row, so a oneTime write to /t/br reached the first row only
            "memspace::[pattern=>/u/#]@::mem/space/mem_u",
            "/{t,u}/br -> 23"
    })
    @CsvSource(value = {
            "*/t/br                  % 23",
            "*/u/br                  % 23",
            "*/{t,u}/br              % {2}23",
            "*/{t,u,v}/br            % {2}23",
    }, delimiter = '%')
    void testBranchesAcrossSpaces(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * a live obj a test can watch close: it counts its closes
     */
    private static final class Held extends MStr implements AutoCloseable {
        private final AtomicInteger closes = new AtomicInteger();

        private Held(final String value) {
            super(value);
        }

        @Override
        public void close() {
            this.closes.incrementAndGet();
        }
    }

    /**
     * A DELETE CLOSES WHAT IT REMOVES, once -- a stream stored at an address closing each of its members (Marko,
     * 2026-11-21: a stream closes as its members do). A write asks only whether something is stored
     * (Space.Helper.resolveWrite), so the store that holds live objects is the one that closes them.
     */
    @Test
    public void testADeleteClosesEachMemberOfAStoredStream() {
        final Held first = new Held("first");
        final Held second = new Held("second");
        final Held single = new Held("single");
        try {
            Machine.current().memory().write(f("/t/held"), objs(List.<Obj>of(first, second)));
            Machine.current().memory().write(f("/t/one"), single);
            checkCodeParseApply(LOG, "*</t/held>.count()", "2");
            Machine.current().memory().write(f("/t/held"), noobj());
            Machine.current().memory().write(f("/t/one"), noobj());
            assertEquals(1, first.closes.get(), "a stream's first member is closed once");
            assertEquals(1, second.closes.get(), "a stream's second member is closed once");
            assertEquals(1, single.closes.get(), "a single value is closed once");
        } finally {
            Machine.current().memory().write(f("/t/held"), noobj());
            Machine.current().memory().write(f("/t/one"), noobj());
        }
    }

    /**
     * A SPACE CLOSING CLOSES WHAT IT HOLDS, a stream's members one by one, and spares a machine and itself wherever they
     * sit -- alone at an address or a member of a stream there. Here the stream holds the space itself: closed whole, it
     * would close the space within its own close; the same per-member filter spares a machine.
     */
    @Test
    public void testClosingASpaceClosesEachMemberAndSparesItself() {
        final memSpace store = memSpace.of(f("/tc/#"), f("/sys/space/close_" + System.nanoTime()));
        final Held first = new Held("first");
        final Held second = new Held("second");
        store.write(f("/tc/members"), objs(List.<Obj>of(first, second, store)));
        store.close();
        assertEquals(1, first.closes.get(), "the stream's first member is closed once");
        assertEquals(1, second.closes.get(), "the stream's second member is closed once");
    }

    /**
     * a stream of polys stored at one address holds what each of them holds, so {@code #} answers every leaf obj there,
     * as {@code +} does (Space.Helper keeps each distinct obj a listing or a leaf answers at an address)
     */
    @Test
    public void testLeavesKeepEveryObjAtAnAddress() {
        try {
            ObjmtronSerializer.parse("/t/multi -> {[a=>1],[a=>2]}").apply();
            checkCodeParseApply(LOG, "*</t/multi/+>", "{1,2}");
            checkCodeParseApply(LOG, "*</t/multi/#>", "{1,2}");
        } finally {
            Machine.current().memory().write(f("/t/multi"), noobj());
        }
    }
}
