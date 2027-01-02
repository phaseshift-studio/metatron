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

package studio.phaseshift.metatron.isa;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.TestCategory;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest({
        // OPEN: a value at an address with an entry stored below it reads as the sum of both in a rec (Marko, 2026-11-25,
        // "keep every term"), but a space reads the first answer, and its listing nests a deeper entry over the value:
        // a store may answer one datum at several addresses (a document and its fields), so summing its levels needs it
        // to tell its terms from its views. Until then these two reads of uri.adoc's n/m/r, laid out as monos, wait
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^V2/entry$"}),
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^V3/entry$"}),
        // OPEN, the same question at one address: the polys of a stream stored above the address read are the store's
        // answers there, read apart (a graph answers a step with each element it reaches), so what each holds below
        // does not add as the polys of a key's bag do. Ruled (Marko, 2026-11-25): they add, a stored stream reading in
        // its fused normal form, as uri.adoc's form B, a stream of recs, equals form A, their fusion
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^B[14]/stream$"}),
        // OPEN: a space's + read lists the polys held at an address one by one, a key's bag (nested) or a stream stored
        // at the address itself (stream), so a child that two of them hold is listed per distinct value, where the
        // normal form holds it once (Rec.at's [a=>{[b=>[x=>1]],[b=>[y=>2]]}]>>(a/+) lists it once). The stream case
        // waits on the ruling above as well
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^B3/(nested|stream)$"}),
        // OPEN: a + read takes its values from the traversal, which fires no reference, so the terms a reference reads are
        // not listed (Rec.at's own + past the first segment lists them, but misses the keys beside the reference)
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^R3/"})
})
public abstract class AbstractSpaceTest extends AbstractMetatronTest {

    protected int sleepBetweenReads = 0;
    protected Space space;
    protected final Supplier<Space> spaceSupplier;
    protected static final List<String> PREVIOUS_LINE = new ArrayList<>(List.of("", "", ""));
    /**
     * Set to true when a seed write is skipped (rejected by root enforcement); cleared on next non-"." row.
     */
    protected static boolean seedWriteSkipped = false;
    protected final fURI baseURI;

    public AbstractSpaceTest(final Supplier<Space> spaceSupplier) {
        this(f("/t"), spaceSupplier);
    }

    public AbstractSpaceTest(final fURI baseURI, final Supplier<Space> spaceSupplier) {
        super();
        this.baseURI = baseURI;
        this.spaceSupplier = spaceSupplier;
    }

    public int sleepBetweenReads() {
        return this.sleepBetweenReads;
    }

    public Space getSpace() {
        return this.space;
    }

    /**
     * Called when a write expression evaluates to a fail object during testMonoReadWrite.
     * Override to return true in spaces that enforce root type constraints (e.g. dcmntSpace)
     * so that tests writing non-conforming values at the document root are skipped gracefully
     * rather than failed.
     *
     * @param writeFailObj the fail obj returned by the write expression
     * @return true if this failure is expected and the test case should be skipped
     */
    protected boolean expectWriteRejection(final Obj writeFailObj) {
        return false;
    }

    @BeforeEach
    protected void setup() {
        this.space = this.spaceSupplier.get();
        if (null == this.space)
            Assertions.fail("space supplier yielded a null space");
        if (this.space.vid() == null)
            LOG.debug("provided space has no vid and thus can not be shutdown automatically");

    }

    @AfterEach
    protected void stop() {
        if (null == this.space) {
            Assertions.fail("space nullified over course of testing");
            return;
        }
        assertDoesNotThrow(this.space::close);
        this.space = null;
    }

    public static Map<fURI, Obj> generateRandomData(final fURI furiPrefix, int size) {
        final Map<fURI, Obj> data = new HashMap<>();
        for (int i = 0; i < size; i++) {
            data.put(furiPrefix.extend("x" + i), str("value" + i));
        }
        return data;
    }

    // an instruction's signature, which a key keeps only when the obj it holds is a call, an inst or code
    private static final Set<String> SIGNATURE = Set.of("dom", "rng");

    // the tests of a store's keys, whose $$ a subclass may write below a base of its own (make)
    protected static final Set<String> KEY_TESTS = Set.of("testAStoreKeepsBareAddresses", "testAnUnexpandedAddressStoresNothing",
            "testAWriteReplacesWhatItsAddressNames", "testAReadLooksUpTheKeyAWriteStoresAt");

    /**
     * A STORE KEEPS BARE ADDRESSES (Marko, 2026-12-21: "a store's address only contain stripped address. no qparams, no
     * coefficients, no machine ::, no host, no scheme. just data paths ... just x is x in space"): a write is stored at
     * its address's bare data path, so no store keeps a shadow of x. A key keeps only what names the obj it holds: a
     * poly bracket when the obj is a type ("it should only be allowed if the obj being written is a type"), an
     * instruction's dom, rng and args when the obj is an inst ("dom/rng/args should only be allow[ed] if the obj being
     * written is an inst") or code ("an inst with code in it"), and ?typeq, for now. Every key the store returns under
     * the row's subtree is bare but for that, every type it holds is named without a coefficient, and the write is
     * stored at the row's key. A point coefficient is consumed by the write, and a span is replaced by the path it
     * denotes. Each row: the write % the key it is stored at.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // a query
            "$$/qa/x?k=v -> 1                          % $$/qa/x",
            "$$/qb/x?k=v&j=w -> 1                      % $$/qb/x",
            "$$/qc/x?k -> 1                            % $$/qc/x",
            "$$/qd/x?hop=0 -> 1                        % $$/qd/x",
            "$$/qe/x?replace -> 1                      % $$/qe/x",
            "$$/qf/x/y?k=v -> 1                        % $$/qf/x/y",
            "$$/qg/x/?k=v -> [y=>1]                    % $$/qg/x/y",
            "1.to(<$$/qh/x?k=v>)                       % $$/qh/x",
            // a coefficient: the address's point, a range, a maybe, and copies of the address itself
            "<$$/ca/x{2}> -> 1                         % $$/ca/x/x",
            "<$$/cb/x{?}> -> 1                         % $$/cb/x",
            "<$$/cc/x{1,3}> -> 1                       % $$/cc/x",
            "{2}<$$/cd/x> -> 1                         % $$/cd/x",
            "1.to(<$$/ce/x{2}>)                        % $$/ce/x/x",
            "<$$/cf/x{2}?k=v> -> 1                     % $$/cf/x/x",
            // a span of zero is the empty path, so the write goes to the parent
            "<$$/cj/x{0}> -> 1                         % $$/cj",
            "{0,4}<$$/cg/x> -> 1                       % $$/cg/x",
            "{-1}<$$/ch/x> -> 1                        % $$/ch/x",
            // a coefficient on the whole address is its power: the path written that many times
            "<$$/ci/x>{2} -> 1                         % <$$/ci/x>{2}",
            // a location, here or an authority before the path
            "~$$/la/x -> 1                             % $$/la/x",
            "::$$/lb/x -> 1                            % $$/lb/x",
            "//local$$/lc/x -> 1                       % $$/lc/x",
            // a dot segment
            "<$$/da/./x> -> 1                          % $$/da/x",
            "<$$/db/y/../x> -> 1                       % $$/db/x",
            // a construction that writes itself where its vid says
            "1@$$/sa/x                                 % $$/sa/x",
            "1@<$$/sb/x?k=v>                           % $$/sb/x",
            // a type stored as a value: named without a coefficient, its poly brackets kept
            "$$/ta/x -> int{2}                         % $$/ta/x",
            "$$/tb/x -> lst[int{*}]                    % $$/tb/x",
            "$$/tc/x -> lst[int{1,2},str]::T           % $$/tc/x",
            // a template is filled before the write, a wildcard and a sum are expanded to the addresses they name
            "3.to(<$$/te/${_}>)                        % $$/te/3",
            "$$/wa/a -> 1; $$/wa/b -> 2; <$$/wa/+> -> 7 % $$/wa/b",
            "$$/wb/a/b -> 1; <$$/wb/#> -> 7            % $$/wb/a/b",
            "<$$/su/{a,b}/x> -> 1                      % $$/su/b/x",
            "<$$/sv/{a,b}> -> 1                        % $$/sv/a",
            // a poly bracket names a type and dom, rng and args name an instruction: each is part of the key only of
            // the obj it names
            "<$$/pa/x[int]> -> 1                       % $$/pa/x",
            "<$$/pb/f?dom=int&rng=int> -> 1            % $$/pb/f",
            "<$$/pc/x[int]> -> lst[int]::T             % $$/pc/x[int]",
            "<$$/pd/f?dom=int&rng=int> -> |plus(1)     % $$/pd/f?dom=int&rng=int",
            "<$$/pe/f[int]?dom=int&rng=int> -> |plus(1) % $$/pe/f[int]?dom=int&rng=int",
            "<$$/pf/f?dom=int&rng=int> -> lst[int]::T  % $$/pf/f",
            "<$$/pg/x[int]> -> |plus(1)                % $$/pg/x",
            "<$$/ph/f?dom=int&rng=int> -> |(plus(1).plus(2)) % $$/ph/f?dom=int&rng=int",
    })
    public void testAStoreKeepsBareAddresses(final String write, final String key) {
        final fURI base = f(this.make("$$"));
        // here, a location and an authority lead a path, never a scheme's address
        org.junit.jupiter.api.Assumptions.assumeTrue(!base.hasScheme()
                || !(write.startsWith("~") || write.startsWith("::") || write.startsWith("//")), "a path base leads with here");
        // a key written as a uri expression (a power of an address) is the address it evaluates to
        final fURI expected = key.startsWith("<") ? ObjmtronSerializer.parse(this.make(key)).apply().uriValue() : f(this.make(key));
        final fURI subtree = expected.head(base.segmentLength() + 1).polyLess();
        Machine.current().memory().write(subtree.extend("#"), noobj());
        Machine.current().memory().write(subtree, noobj());
        final Obj written = ObjmtronSerializer.parse(this.make(write)).apply();
        assertFalse(written.isFail(), written::toString);
        // the subtree's root and everything below it, whatever bracket names it (# in a bracket accepts any, fURI.test's
        // bracket rule): a write may go to the root itself (a span of zero)
        final List<Space.IdObj> stored = Stream.concat(IteratorUtil.stream(this.space.directReader().apply(subtree)),
                IteratorUtil.stream(this.space.directReader().apply(subtree.extend("#").poly(List.of("#"))))).distinct().toList();
        // the obj a key holds decides what the key may keep of a name, and a listing may return a reference to it (a
        // file's)
        final Function<Space.IdObj, Obj> held = id -> id.obj().isAutoFrom() ? id.obj().dereference() : id.obj();
        final List<String> shadows = stored.stream()
                .filter(id -> !id.furi().qMap().keySet().stream()
                        .allMatch(q -> "typeq".equals(q) || (held.apply(id).isCall() && SIGNATURE.contains(q)))
                        || (id.furi().hasPoly() && !held.apply(id).isType()
                                && !(held.apply(id).isCall() && (id.furi().hasDom() || id.furi().hasRng())))
                        || !id.furi().p().isOne() || !id.furi().s().isOne() || id.furi().hasMachine() || id.furi().hasHost()
                        || id.furi().hasPattern() || id.furi().hasTemplates() || id.furi().hasBranches()
                        || id.furi().path().contains("::")
                        || (id.furi().hasScheme() && !id.furi().scheme().equals(base.scheme())))
                .map(id -> id.furi().toString()).toList();
        assertTrue(shadows.isEmpty(), () -> write + " stored shadow addresses " + shadows);
        final List<String> counted = stored.stream().map(held).flatMap(Obj::stream)
                .filter(obj -> obj.isType() && null != obj.vid() && (!obj.vid().p().isOne() || !obj.vid().s().isOne()))
                .map(Obj::toString).toList();
        assertTrue(counted.isEmpty(), () -> write + " stored types named with a coefficient " + counted);
        assertTrue(stored.stream().anyMatch(id -> id.furi().equals(expected)),
                () -> write + " was stored at " + stored.stream().map(Space.IdObj::furi).toList() + ", not " + expected);
    }

    /**
     * AN ADDRESS LEFT UNEXPANDED STORES NOTHING (Marko, 2026-12-21: "wildcards shouldn't store ... sums shouldn't store,
     * they should be expanded ... labeled machines shouldn't store"): a wildcard that matches nothing, a zero point (the
     * ring's zero), a machine that is not here and a q-proc the space does not declare (a ?docq: "it should throw")
     * name no key, so the write leaves the row's subtree empty, whether it returns or fails. Each row: the write % the
     * subtree it must leave empty.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<$$/na/+> -> 7                            % $$/na",
            "<$$/nb/#> -> 7                            % $$/nb",
            "<$$/nc/+/x> -> 7                          % $$/nc",
            "{0}<$$/nd/x> -> 1                         % $$/nd",
            "::zz::$$/ne/x -> 1                        % $$/ne",
            "<$$/nf/x?docq> -> 'a doc'                 % $$/nf",
    })
    public void testAnUnexpandedAddressStoresNothing(final String write, final String subtree) {
        org.junit.jupiter.api.Assumptions.assumeTrue(!f(this.make("$$")).hasScheme() || !write.startsWith("::"), "a path base leads with a machine");
        final fURI empty = f(this.make(subtree));
        Machine.current().memory().write(empty.extend("#"), noobj());
        Machine.current().memory().write(empty, noobj());
        ObjmtronSerializer.parse(this.make(write)).apply();
        final List<fURI> stored = Stream.concat(IteratorUtil.stream(this.space.directReader().apply(empty)),
                IteratorUtil.stream(this.space.directReader().apply(empty.extend("#")))).map(Space.IdObj::furi).distinct().toList();
        assertTrue(stored.isEmpty(), () -> write + " stored " + stored);
    }

    /**
     * A WRITE REPLACES WHAT ITS ADDRESS NAMES (Marko, 2026-12-21). A value that is no call written at a signature
     * deletes the instruction there and is written at the bare name ("twice?rng=int&dom=int -> 1 ... that should delete
     * twice?rng=int&dom=int and then write 1 to twice"); code keeps its signature, as an inst does ("an inst with code
     * in it"). A delete is no type, so a delete at a bracket deletes the bare name ("x[int] -> noobj ... x->noobj. yea,
     * noobj is not a type"), and a call, so a delete at a signature deletes the instruction there. Each row: the writes
     * % the key that holds nothing after them % the key that holds a value.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<$$/ra/f?dom=int&rng=int> -> |plus(1); <$$/ra/f?dom=int&rng=int> -> 1 % $$/ra/f?dom=int&rng=int % $$/ra/f",
            "<$$/rb/f?dom=int&rng=int> -> |(plus(1).plus(2)); <$$/rb/f?dom=int&rng=int> -> 'one' % $$/rb/f?dom=int&rng=int % $$/rb/f",
            "$$/rc/x -> 5; <$$/rc/x[int]> -> lst[int]::T; <$$/rc/x[int]> -> noobj % $$/rc/x % $$/rc/x[int]",
            "$$/rd/f -> 5; <$$/rd/f?dom=int&rng=int> -> |plus(1); <$$/rd/f?dom=int&rng=int> -> noobj % $$/rd/f?dom=int&rng=int % $$/rd/f",
    })
    public void testAWriteReplacesWhatItsAddressNames(final String write, final String gone, final String kept) {
        final fURI held = f(this.make(kept));
        final fURI subtree = held.head(f(this.make("$$")).segmentLength() + 1).polyLess();
        Machine.current().memory().write(subtree.extend("#"), noobj());
        Machine.current().memory().write(subtree, noobj());
        final Obj written = ObjmtronSerializer.parse(this.make(write)).apply();
        assertFalse(written.isFail(), written::toString);
        assertTrue(IteratorUtil.stream(this.space.directReader().apply(f(this.make(gone)))).allMatch(id -> id.obj().isNoObj()),
                () -> write + " left a value at " + this.make(gone));
        assertTrue(IteratorUtil.stream(this.space.directReader().apply(held)).anyMatch(id -> !id.obj().isNoObj()),
                () -> write + " left no value at " + held);
    }

    /**
     * A READ LOOKS UP THE KEY A WRITE STORES AT (Space.Helper.key): a query that names nothing stored is no part of what
     * the store reads, as it was no part of what the write stored ("just x is x in space"). Each row: the write % the
     * address the store reads % the value it returns there.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/ka/x -> 1                              % $$/ka/x?k=v      % 1",
            "$$/kb/x/y?j=w -> 2                        % $$/kb/x/y?k=v&j=w % 2",
            // no query is part of a name but an instruction's dom, rng and args (Marko, 2026-12-24): ?typeq neither
            "$$/kc/x -> 3                              % $$/kc/x?typeq    % 3",
    })
    public void testAReadLooksUpTheKeyAWriteStoresAt(final String write, final String read, final String value) {
        final fURI address = f(this.make(read));
        final fURI subtree = address.qLess().head(f(this.make("$$")).segmentLength() + 1);
        Machine.current().memory().write(subtree.extend("#"), noobj());
        Machine.current().memory().write(subtree, noobj());
        ObjmtronSerializer.parse(this.make(write)).apply();
        final Obj expected = ObjmtronSerializer.parse(value).apply();
        assertTrue(IteratorUtil.stream(this.space.directReader().apply(address)).anyMatch(id -> expected.equals(id.obj())),
                () -> address + " does not read " + expected);
    }

    protected fURI openSegmentSpanRoot() {
        return testUri("span");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // Each scenario has its own subtree, including on spaces that retain writes across rows.
            "read         %                %     % +{*}/d       % 23",
            "zero         % +{*}/d         % 5   % d            % 5",
            "deep         % +{*}/d         % 5   % x/y/d        % 5",
            "sibling      % +{*}/d         % 5   % x/y/other    % 7",
            "unwritten    % new/+{*}/d     % 9   % new/d        % 9",
            "positive     %                %     % +{+}/d       % 23",
            "literal      %                %     % x{*}/y/d     % 23",
            "lower_bound  %                %     % +{3,}/d      % noobj",
            "exclude_zero % d              % 17  % +{+}/d       % 23",
            "delete_deep  % +{*}/d         % noobj % x/y/d      % noobj",
            "keyed        %                %     % +{*}/d/      % x/y/d=>23",
            "missing      %                %     % +{*}/missing % noobj",
            "composed     %                %     % +{*}/+{*}/d  % {3}23",
            "fixed_depth  % +/+/d          % 6   % +{*}/d       % 6"
    })
    public void testOpenSegmentSpan(final String scenario, final String writePath, final String value,
                                    final String readPath, final String expected) {
        final String prefix = openSegmentSpanRoot().extend(scenario) + "/";
        checkCodeParseApply(LOG, "<" + prefix + "x/y/d> -> 23", "23");
        checkCodeParseApply(LOG, "<" + prefix + "x/y/other> -> 7", "7");
        if (this.sleepBetweenReads > 0) CommonUtil.sleepThread(this.sleepBetweenReads);
        if (writePath != null) {
            checkCodeParseApply(LOG, "<" + prefix + writePath + "> -> " + value, value);
            if (this.sleepBetweenReads > 0) CommonUtil.sleepThread(this.sleepBetweenReads);
        }
        checkCodeParseApply(LOG, "*<" + prefix + readPath + ">", expected);
    }

    @TestCategory.Read
    @ParameterizedTest
    @TestData(value = {
            """
                    routes -> [db:abc                   => c,
                               db:ddd                   => v:embed,
                               db:llm_message_embedding => v:llm_embeddings,
                               db:                      => <>,
                               /x/y                     => v:]
                    """
    })
    @CsvSource(value = {
            "db:abc/c                                        % c/c",
            "db:x                                            % x",
            "xyz:abc                                         % xyz:abc",
            "db:a                                            % a",
            "db:abc/def/                                     % c/def/",
            "db:ddd/1                                        % v:embed/1",
            "db:llm_message_embedding/10                     % v:llm_embeddings/10",
            "db:llm_message_embedding/15?embedq              % v:llm_embeddings/15?embedq",
            "db:llm_message_embedding/20?embedq=gemma4       % v:llm_embeddings/20?embedq=gemma4",
            "/x/y/z                                          % v:z"
    }, delimiter = '%')
    public void testSpaceRouter(final String lhs, final String expected) {
        final Map<Uri, Obj> routes = (Map) Machine.read(f("routes")).asRec().jvm();
        final fURI actual = Space.Helper.routeFromSpace(f(lhs), routes);
        LOG.debug("testing route from space: %s => %s [expected: %s]", lhs, actual, expected);
        assertEquals(f(expected), actual);
    }

    @TestCategory.Write
    @TestCategory.Read
    @ParameterizedTest
    @CsvSource(value = {
            "1.to(a)                                               % *a                                % 1",
            "$$ -> [a,b,c]                                         % *<$$>                              % [a,b,c]",
            // # answers only leaves, each at its full uri: the lst is structure, not data (Marko, 2026-11-19)
            ".                                                     % *<$$/#>                            % {a,b,c}",
            ".                                                     % *<$$/0>                            % a",
            ".                                                     % *<$$/1>                            % b",
            ".                                                     % *<$$/2>                            % c",
            ".                                                     % *<$$/+>                            % {a,b,c}",
            ".                                                     % *<$$/+/>                           % {<0>=>a,<1>=>b,<2>=>c}",
            // a trailing '/' reads the arrows below the address (Marko, 2026-12-05): its entries, as its +/ does
            ".                                                     % *<$$/>                             % {<0>=>a,<1>=>b,<2>=>c}",
            ".                                                     % *<$$/+>                            % [a,b,c]>-",
            ".                                                     % *<$$/0>                            % a",
            ".                                                     % *<$$/1>                            % b",
            ".                                                     % *<$$/2>                            % c",
            "$$ -> [a,[b,[c,d],e],f]                               % *<$$/0>                            % a",
            ".                                                     % *<$$>                              % [a,[b,[c,d],e],f]",
            ".                                                     % *<$$/+>                            % {a,[b,[c,d],e],f}",
            ".                                                     % *<$$/+/>                           % {<0>=>a,<1>=>[b,[c,d],e],<2>=>f}",
            ".                                                     % *<$$/+/+>                          % {b,[c,d],e}",
            ".                                                     % *<$$/+/+/>                         % {<1/0>=>b,<1/1>=>[c,d],<1/2>=>e}",
            ".                                                     % *<$$/+/+/+/>                       % {<1/1/0>=>c,<1/1/1>=>d}",
            ".                                                     % *<$$/+/+/+>                        % {c,d}",
            // ".                                                     % *<$$/+/+/#>                        % {c,d}",
            ".                                                     % *<$$/+>                            % {a,[b,[c,d],e],f}",
            ".                                                     % *<$$/+/>                           % {<0>=>a,<1>=>[b,[c,d],e],<2>=>f}",
            ".                                                     % *<$$/+/+>                          % {b,[c,d],e}",
            ".                                                     % *<$$/+/+/>                         % {<1/0>=>b,<1/1>=>[c,d],<1/2>=>e}",
            ".                                                     % *<$$/RaNDoM>                       % noobj",
            ".                                                     % *<$$/0/0>                          % noobj",
            ".                                                     % *$$/1/0                            % b",
            ".                                                     % *$$/1/1                            % [c,d]",
            ".                                                     % *$$/0/1/1                          % noobj",
            ".                                                     % *$$/1/1/1                          % d",
            ".                                                     % *$$/1/1/+                          % {c,d}",
            ".                                                     % *$$/+                              % {a,[b,[c,d],e],f}",
            ".                                                     % *$$/+/+                            % {b,[c,d],e}",
            ".                                                     % *$$/+/+/+                          % {c,d}",
            ".                                                     % *$$/+/+/+/+                        % noobj",
            ".                                                     % *$$/+/+/+/+/+                      % noobj",
            ".                                                     % *$$/+/+/+/                         % {<1/1/0>=>c,<1/1/1>=>d}",
            //   ".                                                     % *$$/#                              % {[a,[b,[c,d],e],f],a,[b,[c,d],e],b,[c,d],c,d,e,f}",
            "$$ -> [a=>1,b=>2,c=>3]                                % *<$$>                              % [a=>1,b=>2,c=>3]",
            ".                                                     % *<$$/a>                            % 1",
            ".                                                     % *$$/b                              % 2",
            ".                                                     % *$$/c                              % 3",
            ".                                                     % *$$/c                              % 3",
            ".                                                     % *$$/+                              % {1,2,3}",
            // ".                                                     % *$$/#                              % {1,2,3,[a=>1,b=>2,c=>3]}",
            // ".                                                     % *$$/#/                             % {$$/a=>1,$$/b=>2,$$/c=>3,$$=>[a=>1,b=>2,c=>3]}",
            ".                                                     % *<$$/+>.sum()                      % 6",
            // ".                                                     % *<$$/#>.>>.sum()                   % .",
            ".                                                     % *<$$/+>.sum?int<=int{*}()          % .",
            // ".                                                     % *<$$/#>.>>.sum?int<=int{*}()       % .",
            //  ".                                                     % *</+/+>.sum?int<=int{*}()          % .",
            //         "$$/ -> [a=>1,b=>2,c=>3]                               % *<$$/>                               % [$$/a=>1,$$/b=>2,$$/c=>3]>-",
            ".                                                     % *<$$/x>                            % noobj",
            ".                                                     % *$$/a                              % 1",
            "$$ -> [a=>[1,2,3]]                                    % *$$/a/0                            % 1",
            ".                                                     % *$$/a/1                            % 2",
            "$$ -> [a=>[!*$$,2,3]]                                 % *$$/a/0                            % [a=>[!*$$,2,3]]",
            ".                                                     % *$$/a/1                            % 2",
            "$$ -> [a=>[b=>2,c=>3],d=>4]                           % *$$/a/b                            % 2",
            //".                                                     % *$$/#                              % [[a=>[b=>2,c=>3],d=>4],[b=>2,c=>3],2,3,4]>-", TODO: make poly.at() consistent with space.read()
            ".                                                     % *<$$/x>                            % noobj",
            //      ".                                                     % *$$/                               % [$$/a=>[b=>2,c=>3],$$/d=>4]>-",
            ".                                                     % *$$/+/                             % {a=>[b=>2,c=>3],d=>4}",
            ".                                                     % *$$/a/c                            % 3",
            ".                                                     % *$$/a                              % [b=>2,c=>3]",
            ".                                                     % *$$/d                              % 4",
            ".                                                     % *$$/+                              % [[b=>2,c=>3],4]>-",
            //   ".                                                     % *$$/+/#                            % [[a=>[b=>2,c=>3],d=>4],[b=>2,c=>3],2,3,4]>-",
            //     ".                                                     % *$$/+/+/#                          % [[b=>2,c=>3],2,3,4]>-",
            //         ".                                                     % *$$/a/                             % [$$/a/b=>2,$$/a/c=>3]>-",
            ".                                                     % *$$/a/+                            % {2,3}",
            //          ".                                                     % *$$/a/+/                           % [$$/a/b=>2,$$/a/c=>3]>-",
            //  "[$$/a/b -> 2, $$/a/c -> 3, $$/d -> 4]                 % *$$/+/                             % [$$/a/b=>2,$$/a/c=>3]>-",
            // Additional wildcard pattern tests
            "$$ -> [x=>1,y=>2,z=>3]                                % *<$$/+>                            % {1,2,3}",
            ".                                                     % *<$$/+/>                           % {x=>1,y=>2,z=>3}",
            "$$ -> [a=>[b=>1,c=>2],d=>[e=>3,f=>4]]                 % *<$$/+/+>                          % {1,2,3,4}",
            ".                                                     % *<$$/a/+>                          % {1,2}",
            ".                                                     % *<$$/d/+>                          % {3,4}",
            ".                                                     % *<$$/+/b>                          % 1",
            ".                                                     % *<$$/+/e>                          % 3",
            "$$ -> [a=>[b=>[c=>10,d=>20],e=>[f=>30,g=>40]],h=>[i=>[j=>50,k=>60]]]  % *<$$/a/+/+>        % {10,20,30,40}",
            ".                                                     % *<$$/a/b/+>                        % {10,20}",
            ".                                                     % *<$$/+/+/+>                        % {10,20,30,40,50,60}",
            "$$ -> [a=>1,b=>2,c=>3,d=>4,e=>5]                      % *<$$/+>                            % {1,2,3,4,5}",
            ".                                                     % *<$$/b>                            % 2",
            ".                                                     % *<$$/+/>                           % {a=>1,b=>2,c=>3,d=>4,e=>5}",
            "$$ -> {[a=>[b=>[d=>1]]],[a=>[c=>[d=>2]]]}             % *<$$/a/b/d>                        % 1",
            ".                                                     % *<$$/a/b/+>                        % 1",
            ".                                                     % *<$$/a/+/+>                        % {1,2}",
            ".                                                     % *<$$/+/+/+>                        % {1,2}",
            ".                                                     % *<$$/a>                            % {[b=>[d=>1]],[c=>[d=>2]]}",
            "1.vid(abc)                                            % *abc                               % 1",
            "1.vid(abc)                                            % *abc.vid(<.>)                      % 1",
            // "[1@a,2@b,3@c]@d.map(10).vid(b)                        % *d                               % [1@a,10@b,3@c]@d",
            // "[1@a,2@b,3@c]@d.map(10@b)                             % *d                               % [1@a,10@b,3@c]@d",
            // "[1@a,2@b,3@c]@d.map(*b + 10@b)                        % *d                               % [1@a,12@b,3@c]@d",
            // "[1@a,2@b,3@c]@d.map(*b + 10@b).to(d)                  % *d                               % 12@d",
            // "[1@a,2@b,3@c]@d                                       % *d._/_.vid(<.>)\\_.vid(<.>)      % [1,2,3]",
            // "[1@a,2@b,3@c]@d.map(*b + 10@b).to(d)                  % *d._/_.vid(<.>)\\_               % [1,2,3]@d",
            // "[1@a,2@b,3@c]@d.map(*b + 10@b).to(d)                  % *d._.vid(<.>)                    % 12",
            // ========================================
            // ADDITIONAL TEST CASES - Added for enhanced coverage
            // ========================================
            // EDGE CASES - Empty and Null-like Values
            "$$ -> []                                              % *<$$>                              % []",
            "$$ -> [a=>[]]                                         % *$$/a                              % []",
            "$$ -> [a=>[b=>[]]]                                    % *$$/a/b                            % []",
            "$$ -> [a=>[],b=>[]]                                   % *<$$/+>                            % {[],[]}",
            // DEEP NESTING - Test limits of nested structures
            "$$ -> [a=>[b=>[c=>[d=>[e=>5]]]]]                      % *$$/a/b/c/d/e                      % 5",
            // ".                                                     % *<$$/+/+/+/+/+>                    % {5}",
            ".                                                     % *$$/a/b/c/d                        % [e=>5]",
            "$$ -> [a=>[b=>[c=>[d=>[e=>[f=>[g=>[h=>8]]]]]]]]       % *$$/a/b/c/d/e/f/g/h                % 8",
            //  ".                                                     % *<$$/+/+/+/+/+/+/+/+>              % {8}",
            // MIXED TYPES IN RECORDS - Different value types at same level
            "$$ -> [int=>42,str=><hello>,bool=>true,real=>3.14]   % *$$/int                            % 42",
            ".                                                     % *$$/str                            % <hello>",
            ".                                                     % *$$/bool                           % true",
            ".                                                     % *$$/real                           % 3.14",
            ".                                                     % *<$$/+>                            % {42,<hello>,true,3.14}",
            // MIXED TYPES IN LISTS
            "$$ -> [42,<hello>,true,3.14,[nested=>1]]             % *$$/0                              % 42",
            ".                                                     % *$$/1                              % <hello>",
            ".                                                     % *$$/2                              % true",
            ".                                                     % *$$/3                              % 3.14",
            ".                                                     % *$$/4                              % [nested=>1]",
            ".                                                     % *$$/4/nested                       % 1",
            ".                                                     % *<$$/+>                            % {42,<hello>,true,3.14,[nested=>1]}",
            // LARGE RECORDS - Many fields at same level
            "$$ -> [a=>1,b=>2,c=>3,d=>4,e=>5,f=>6,g=>7,h=>8,i=>9,j=>10] % *<$$/+>                       % {1,2,3,4,5,6,7,8,9,10}",
            ".                                                     % *$$/e                              % 5",
            ".                                                     % *$$/j                              % 10",
            ".                                                     % *<$$/+>.sum()                      % 55",
            // LARGE LISTS
            "$$ -> [0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]        % *$$/0                              % 0",
            ".                                                     % *$$/15                             % 15",
            ".                                                     % *<$$/+>                            % {0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}",
            // WILDCARD PATTERNS - More complex combinations
            "$$ -> [a=>[x=>1,y=>2],b=>[x=>3,y=>4],c=>[x=>5,y=>6]] % *<$$/+/x>                          % {1,3,5}",
            ".                                                     % *<$$/+/y>                          % {2,4,6}",
            ".                                                     % *<$$/a/+>                          % {1,2}",
            ".                                                     % *<$$/b/+>                          % {3,4}",
            ".                                                     % *<$$/c/+>                          % {5,6}",
            // SYMMETRIC STRUCTURES - Same structure repeated
            "$$ -> [left=>[a=>1,b=>2],right=>[a=>3,b=>4]]         % *<$$/+/a>                          % {1,3}",
            ".                                                     % *<$$/+/b>                          % {2,4}",
            ".                                                     % *$$/left                           % [a=>1,b=>2]",
            ".                                                     % *$$/right                          % [a=>3,b=>4]",
            // OVERWRITE TESTS - Writing to same path multiple times
            "$$ -> [a=>1]                                          % *$$/a                              % 1",
            "$$ -> [a=>2]                                          % *$$/a                              % 2",
            "$$ -> [a=>3]                                          % *$$/a                              % 3",
            "$$ -> [a=>[b=>1]]                                     % *$$/a/b                            % 1",
            "$$ -> [a=>[b=>2]]                                     % *$$/a/b                            % 2",

            // SPECIAL KEY NAMES - Keys that might cause issues
            "$$ -> [0=>1,1=>2,2=>3]                                % *$$/0                              % 1",
            ".                                                     % *$$/1                              % 2",
            ".                                                     % *$$/2                              % 3",
            // "$$ -> [+=>1,-=>2,*=>3]                                % *$$/+                              % 1",
            // ".                                                     % *$$/-                              % 2",
            // ".                                                     % *$$/*                              % 3",
            // NUMERIC KEYS IN RECORDS (not list indices)
            "$$ -> [100=>a,200=>b,300=>c]                          % *$$/100                            % a",
            ".                                                     % *$$/200                            % b",
            ".                                                     % *$$/300                            % c",
            ".                                                     % *<$$/+>                            % {a,b,c}",
            // BOUNDARY - Very long key names
            "$$ -> [veryLongKeyNameThatGoesOnAndOnAndOn=>42]       % *$$/veryLongKeyNameThatGoesOnAndOnAndOn % 42",
            "$$ -> [a123456789012345678901234567890=>99]           % *$$/a123456789012345678901234567890     % 99",
            // UNICODE IN KEYS
            "$$ -> [你好=>1,世界=>2]                                % *$$/你好                            % 1",
            ".                                                     % *$$/世界                            % 2",
            ".                                                     % *<$$/+>                            % {1,2}",
            // NESTED LISTS
            "$$ -> [[1,2],[3,4],[5,6]]                             % *$$/0                              % [1,2]",
            ".                                                     % *$$/0/0                            % 1",
            ".                                                     % *$$/0/1                            % 2",
            ".                                                     % *$$/1/0                            % 3",
            ".                                                     % *$$/2/1                            % 6",
            ".                                                     % *<$$/+/+>                          % {1,2,3,4,5,6}",
            // RECORDS IN LISTS
            "$$ -> [[a=>1],[b=>2],[c=>3]]                          % *$$/0/a                            % 1",
            ".                                                     % *$$/1/b                            % 2",
            ".                                                     % *$$/2/c                            % 3",
            ".                                                     % *<$$/+/+>                          % {1,2,3}",
            // LISTS IN RECORDS
            "$$ -> [a=>[1,2,3],b=>[4,5,6]]                         % *$$/a/0                            % 1",
            ".                                                     % *$$/a/2                            % 3",
            ".                                                     % *$$/b/0                            % 4",
            ".                                                     % *<$$/+/+>                          % {1,2,3,4,5,6}",
            ".                                                     % *<$$/a/+>                          % {1,2,3}",
            // HETEROGENEOUS NESTING - Mix of lists and records
            "$$ -> [a=>[1,[x=>2],3],b=>[[y=>4],5,6]]               % *$$/a/0                            % 1",
            ".                                                     % *$$/a/1/x                          % 2",
            ".                                                     % *$$/a/2                            % 3",
            ".                                                     % *$$/b/0/y                          % 4",
            ".                                                     % *$$/b/1                            % 5",
            // SINGLE ELEMENT STRUCTURES
            "$$ -> [a=>1]                                          % *<$$>                              % [a=>1]",
            ".                                                     % *$$/a                              % 1",
            ".                                                     % *<$$/+>                            % {1}",
            "$$ -> [1]                                             % *<$$>                              % [1]",
            ".                                                     % *$$/0                              % 1",
            ".                                                     % *<$$/+>                            % {1}",
            // NEGATIVE NUMBERS
            "$$ -> [a=>-1,b=>-42,c=>-999]                          % *$$/a                              % -1",
            ".                                                     % *$$/b                              % -42",
            ".                                                     % *$$/c                              % -999",
            ".                                                     % *<$$/+>                            % {-1,-42,-999}",
            // FLOATING POINT EDGE CASES
            "$$ -> [a=>0.0,b=>-0.0,c=>1.5,d=>-1.5]                 % *$$/a                              % 0.0",
            ".                                                     % *$$/c                              % 1.5",
            ".                                                     % *$$/d                              % -1.5",
            // BOOLEAN COMBINATIONS
            "$$ -> [t=>true,f=>false]                              % *$$/t                              % true",
            ".                                                     % *$$/f                              % false",
            ".                                                     % *<$$/+>                            % {true,false}",
            // WILDCARD WITH TRAILING SLASH - Return as records
            "$$ -> [a=>1,b=>2,c=>3]                                % *<$$/+/>                           % {a=>1,b=>2,c=>3}",
            "$$ -> [x=>[y=>1,z=>2]]                                % *<$$/+/+/>                         % {<x/y>=>1,<x/z>=>2}",
            // CROSS-LEVEL WILDCARDS
            "$$ -> [a=>[b=>[c=>1]],d=>[e=>[f=>2]]]                 % *<$$/+/+/+>                        % {1,2}",
            "$$ -> [a=>[x=>1,y=>2],b=>[x=>3,y=>4]]                 % *<$$/+/x>                          % {1,3}",
            // ========================================
            // REGRESSION TESTS - Bugs found in real usage
            // ========================================
            // Bug: Strings were being converted to URIs (biasTowardsURI issue)
            "$$ -> <hello>                                         % *<$$>                              % <hello>",
            ".                                                     % *$$                                % <hello>",
            "$$ -> <world>                                         % *$$                                % <world>",
            "$$ -> <test123>                                       % *$$                                % <test123>",
            "$$ -> <a/b/c>                                         % *$$                                % <a/b/c>",
            // Bug: Nested records with lists were failing JSON parse
            "$$ -> [a=>[b=>[c=>d,e=>[1,2,3]]]]                     % *<$$>                              % [a=>[b=>[c=>d,e=>[1,2,3]]]]",
            ".                                                     % *$$                                % [a=>[b=>[c=>d,e=>[1,2,3]]]]",
            ".                                                     % *$$/a                              % [b=>[c=>d,e=>[1,2,3]]]",
            ".                                                     % *$$/a/b                            % [c=>d,e=>[1,2,3]]",
            ".                                                     % *$$/a/b/c                          % d",
            ".                                                     % *$$/a/b/e                          % [1,2,3]",
            ".                                                     % *$$/a/b/e/0                        % 1",
            ".                                                     % *$$/a/b/e/1                        % 2",
            ".                                                     % *$$/a/b/e/2                        % 3",
            // Deep nested structure with multiple lists
            "$$ -> [a=>[b=>[c=>[1,2,3,3],d=>2]]]                   % *<$$>                              % [a=>[b=>[c=>[1,2,3,3],d=>2]]]",
            ".                                                     % *$$                                % [a=>[b=>[c=>[1,2,3,3],d=>2]]]",
            ".                                                     % *$$/a                              % [b=>[c=>[1,2,3,3],d=>2]]",
            ".                                                     % *$$/a/b                            % [c=>[1,2,3,3],d=>2]",
            ".                                                     % *$$/a/b/c                          % [1,2,3,3]",
            ".                                                     % *$$/a/b/c/0                        % 1",
            ".                                                     % *$$/a/b/c/1                        % 2",
            ".                                                     % *$$/a/b/c/2                        % 3",
            ".                                                     % *$$/a/b/c/3                        % 3",
            ".                                                     % *$$/a/b/d                          % 2",
            // Strings that look like URIs but should stay strings
            "$$ -> <http://example.com>                            % *$$                                % <http://example.com>",
            "$$ -> <file:///path/to/file>                          % *$$                                % <file:///path/to/file>",
            "$$ -> <user@domain.com>                               % *$$                                % <user@domain.com>",
            "$$ -> <192.168.1.1>                                   % *$$                                % <192.168.1.1>",
            // Strings with special characters that were problematic
            // <hello world> not allowed by MQTT ... force fURI to have no spaces?
            "$$ -> <hello_world>                                   % *$$                                % <hello_world>",
            "$$ -> <a+b>                                           % *$$                                % <a+b>",
            "$$ -> <a-b>                                           % *$$                                % <a-b>",
            "$$ -> <a*b>                                           % *$$                                % <a*b>",
            // Complex nested structures with mixed types
            "$$ -> [users=>[alice=>[age=>30,tags=>[admin,user]],bob=>[age=>25,tags=>[user]]]] % *<$$> % [users=>[alice=>[age=>30,tags=>[admin,user]],bob=>[age=>25,tags=>[user]]]]",
            ".                                                     % *$$/users/alice/age                % 30",
            ".                                                     % *$$/users/alice/tags               % [admin,user]",
            ".                                                     % *$$/users/alice/tags/0             % admin",
            ".                                                     % *$$/users/bob/age                  % 25",
            ".                                                     % *$$/users/bob/tags/0               % user",
            ".                                                     % *<$$/users/+/age>                  % {30,25}",
            ".                                                     % *<$$/users/+/tags/+>               % {admin,user,user}",
            // Records with numeric string keys (not list indices)
            "$$ -> [0=><zero>,1=><one>,2=><two>]                   % *$$/0                              % <zero>",
            ".                                                     % *$$/1                              % <one>",
            ".                                                     % *$$/2                              % <two>",
            ".                                                     % *<$$/+>                            % {<zero>,<one>,<two>}",
            // Empty strings
            "$$ -> <>                                              % *$$                                % <>",
            "$$ -> [a=><>,b=><test>]                               % *$$/a                              % <>",
            ".                                                     % *$$/b                              % <test>",
            // Strings with only special characters
            "$$ -> </>                                             % *$$                                % </>",
            "$$ -> <///>                                           % *$$                                % <///>",
            "$$ -> <...>                                           % *$$                                % <...>",
            // "$$ -> <_>                                              % *$$                                % <_>",
            // Very deeply nested lists and records (10 levels!)
            "$$ -> [a=>[b=>[c=>[d=>[e=>[f=>[g=>[h=>[i=>[j=>[1,2,3]]]]]]]]]]] % *$$/a/b/c/d/e/f/g/h/i/j % [1,2,3]",
            ".                                                     % *$$/a/b/c/d/e/f/g/h/i/j/0          % 1",
            ".                                                     % *$$/a/b/c/d/e/f/g/h/i/j/2          % 3",
            // Lists containing records containing lists
            "$$ -> [[a=>[1,2]],[b=>[3,4]],[c=>[5,6]]]              % *$$/0/a                            % [1,2]",
            ".                                                     % *$$/0/a/0                          % 1",
            ".                                                     % *$$/1/b/1                          % 4",
            ".                                                     % *$$/2/c                            % [5,6]",
            ".                                                     % *<$$/+/+/+>                        % {1,2,3,4,5,6}",
            // Records with list values containing records
            "$$ -> [x=>[[a=>1],[b=>2]],y=>[[c=>3],[d=>4]]]         % *$$/x/0/a                          % 1",
            ".                                                     % *$$/x/1/b                          % 2",
            ".                                                     % *$$/y/0/c                          % 3",
            ".                                                     % *$$/y/1/d                          % 4",
            ".                                                     % *<$$/+/+/+>                        % {1,2,3,4}",
            // Alternating nesting patterns
            "$$ -> [a=>[[b=>[c=>[[d=>1]]]]]]                        % *$$/a/0/b/c/0/d                    % 1",
            "$$ -> [[[[a=>1]]]]                                     % *$$/0/0/0/a                        % 1",
            // Overwriting entire structures
            "$$ -> [data=>[v1=>1]]                                 % *$$/data/v1                        % 1",
            "$$ -> [data=>[v1=>1,v2=>2]]                           % *$$/data/v1                        % 1",
            ".                                                     % *$$/data/v2                        % 2",
            ".                                                     % *<$$/data/+>                       % {1,2}",
            "$$ -> [data=>[v1=>1,v2=>2,nested=>[a=>3,b=>4]]]       % *$$/data/nested/a                  % 3",
            ".                                                     % *$$/data/nested/b                  % 4",
            ".                                                     % *<$$/data/+>                       % {1,2,[a=>3,b=>4]}"
    }, delimiter = '%')
    public void testMonoReadWrite(final String writeExpression, final String readExpression, final String expectedExpression) {
        if (!writeExpression.equals(".")) {
            Machine.current().memory().write(this.testUri("#"), noobj());
            seedWriteSkipped = false; // reset on every new seed write
        }
        // If the current seed write was rejected, skip all dependent "." rows too
        if (seedWriteSkipped) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false,
                    "skipping: depends on a seed write that was rejected by this space's root constraint");
            return;
        }
        final Obj writeObj = ObjmtronSerializer.parse(make(writeExpression.equals(".") ? PREVIOUS_LINE.getFirst() : writeExpression)).apply();
        // If the write was explicitly rejected by the space (e.g. root type enforcement),
        // allow subclasses to declare this failure expected and skip the test gracefully.
        if (writeObj.isFail() && expectWriteRejection(writeObj)) {
            seedWriteSkipped = true;
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "space rejected write (root type constraint): " + writeObj);
            return;
        }
        if (this.sleepBetweenReads > 0)
            CommonUtil.sleepThread(this.sleepBetweenReads);
        final Obj readObj = ObjmtronSerializer.single().read(make(readExpression.equals(".") ? PREVIOUS_LINE.get(1) : readExpression)).apply();
        final Obj resultObj = ObjmtronSerializer.single().read(make(expectedExpression.equals(".") ? PREVIOUS_LINE.get(2) : expectedExpression)).apply();
        if (!writeExpression.equals("."))
            PREVIOUS_LINE.set(0, make(writeExpression));
        if (!readExpression.equals("."))
            PREVIOUS_LINE.set(1, make(readExpression));
        if (!expectedExpression.equals("."))
            PREVIOUS_LINE.set(2, make(expectedExpression));
        Graphitty.log(this.space).debug("\n\twrite [%s => %s]\n\tread [%s => %s]\n\texpected [%s => %s]",
                make(writeExpression), writeObj,
                make(readExpression), readObj,
                make(expectedExpression), resultObj);
        assertEquals(resultObj, readObj.selfVID(null));
    }

    /**
     * Tests that dereferencing a URI prefix (container) returns an aggregated Rec
     * of all children stored beneath it, rather than {@code noobj}.
     * <p>
     * Uses the {@code testMonoUpdate} pattern: {@link TestData} writes seed data,
     * then a sequential {@code for} loop evaluates each row without clearing between steps.
     * <p>
     * Row format: {@code writeExpression % readExpression % expectedExpression}
     */
    @TestCategory.Rootless
    @Test
    @TestData(value = {
            // seed: two siblings under one container
            "$$/rootless/a -> 1",
            "$$/rootless/b -> 2",
    })
    public void testMonoRootlessReadWrites() {
        final String[] value = {
                // Single-level container aggregates siblings
                "$$/rootless/c -> 3                                               % *$$/rootless                      % [a=>1,b=>2,c=>3]",
                ".                                                                 % *$$/rootless/a                    % 1",
                ".                                                                 % *$$/rootless/c                    % 3",
                // Immediate child — depth-1 fallback finds p under x
                "$$/rootless/nested/x/p -> 10                                      % *$$/rootless/nested/x             % [p=>10]",
                ".                                                                 % *$$/rootless/nested/x/p           % 10",
        };
        int counter = 0;
        try {
            for (final String expression : value) {
                counter++;
                final String[] parts = expression.split("%");
                final String writeExpression = parts[0].trim();
                final String readExpression = parts[1].trim();
                final String expectedExpression = parts[2].trim();

                if (!writeExpression.equals("."))
                    ObjmtronSerializer.parse(make(writeExpression)).apply();

                if (this.sleepBetweenReads > 0)
                    CommonUtil.sleepThread(this.sleepBetweenReads);

                final Obj readObj = ObjmtronSerializer.parse(make(readExpression)).apply();
                final Obj expectedObj = ObjmtronSerializer.parse(make(expectedExpression)).apply();

                LOG.none("{{G}}TEST[%d]{{X}}\n\twrite [%s]\n\tread [%s]\n\texpected [%s]\n",
                        counter, make(writeExpression), make(readExpression), make(expectedExpression));
                assertEquals(expectedObj, readObj,
                        Graphitty.string("{{R}}TEST[" + counter + "]{{X}}: write: " + make(writeExpression) + " | read: " + make(readExpression)));
            }
        } finally {
            // clean up rootless data so it doesn't pollute other tests (shared DB backends)
            Machine.current().memory().write(make("$$/rootless/#"), noobj());
        }
    }

    @TestCategory.Update
    @Test
    @TestData(value = {
            // --- people (4 rows) ---
            "$$/people/1 -> [name=>'Alice', age=>30, title=>'Engineer', salary=>75000.0, company=>!*$$/companies/101, active=>true]",
            "$$/people/2 -> [name=>'Bob', age=>25, title=>'Designer', salary=>60000.0, company=>!*$$/companies/101, active=>true]",
            "$$/people/3 -> [name=>'Charlie', age=>35, title=>'Manager', salary=>85000.0, company=>!*$$/companies/101, active=>false]",
            "$$/people/4 -> [name=>'Diana', age=>28, title=>'Engineer', salary=>70000.0, company=>!*$$/companies/102, active=>true]",
            // --- companies (2 rows) — referenced via !*$$/people/X/company ---
            "$$/companies/101 -> [name=>'Acme Corp', city=>'NYC', employees=>50, public=>false]",
            "$$/companies/102 -> [name=>'Globex Inc', city=>'LA', employees=>200, public=>true]",
            // --- a rec nested in a rec, for updates below a stored vid (Marko, 2026-12-02) ---
            "$$/x -> [a=>[b=>[c=>1, d=>2], e=>3]]",
            // --- a typed lst, whose update can fail its type ---
            "$$/ints -> lst[int{*}]::[1,2,3,4,6]",
    })
    public void testMonoUpdate() {
        final String[] value = {
                "*$$/people/1                                                         %  *$$/people/1/name.map(*$$/people/1/name)                        % \"Alice\"",
                "*$$/people/1                                                         %  *$$/people/1>>name                                              % \"Alice\"",
                "*$$/people/1                                                         %  *$$/people/1/name                                               % \"Alice\"",
                "*$$/people/1                                                         %  *$$/people/1/age                                                % 30",
                "@$$/people/1 >>= [age=>29,title=> +' Specialist']                    %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>29,title=>'Engineer Specialist']",
                "*$$/people/1 >>= [age=>30,title=>'NONE']                             %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>29,title=>'Engineer Specialist']",
                "@$$/people/+.?[salary=>?>72000.0]>>=[salary=>+100000.0]             %  *$$/people/+/salary.sum?real<=real{*}()                         % 490000.0",
                "@$$/people/1/age >>= 45                                              %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>45,title=>'Engineer Specialist']",
                "*$$/people/1/age >>= 55                                              %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>45,title=>'Engineer Specialist']",
                "@$$/people/1/age >>=(+ 12 * 2)                                       %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>114,title=>'Engineer Specialist']",
                "@$$/people/1/age >>= 140                 %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'Alice',age=>140,title=>'Engineer Specialist']",
                "@$$/people/1 >>= [name=>'XYZ']                                       %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'XYZ',age=>140,title=>'Engineer Specialist']",
                "@$$/people/1 >>= [name=>+'ZYX']                                      %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'XYZZYX',age=>140,title=>'Engineer Specialist']",
                "@$$/people/1 >>= [name=>_+'ABC']                            %  *$$/people/1==[name=>_,age=>_,title=>_]                         % [name=>'XYZZYXABC',age=>140,title=>'Engineer Specialist']",
                "@$$/people/2 >>= [name=>-<[_, ' the ', *$$/people/2/title]._/sum()\\_>-]  %  *$$/people/2==[name=>_,age=>_,title=>_]                         % [name=>'Bob the Designer',age=>25,title=>'Designer']",
                //  "@<$$/people/+>                                                       %  *<$$/people/+>.vid()                                            % {$$/people/1,$$/people/2,$$/people/3,$$/people/4}",
                "@<$$/people/+>.>>= [name=>\"Micky Mouse\"]                           %  *<$$/people/+>.>>name                                           % {4}\"Micky Mouse\"",
                "@<$$/people/+>.>>= [name=>\"Optimus Prime\"]                         %  *<$$/people/+/name>                                             % {4}\"Optimus Prime\"",
                // "@<$$/people/+/name>.>>= \"Dark Wing Duck\"                           %  *<$$/people/+>==[name=>_]>>name                                 % {4}\"Dark Wing Duck\"",
                "@<$$/people/+>.>>= [name=>none]                                      %  *<$$/people/+/name>                                             % noobj",
                "@<$$/people/+>                                                       %  *<$$/people/2>==[active=>_]                                     % [active=>true]",
                "@<$$/people/+>.>>=[active=>not(_)]                                   %  *<$$/people/2>==[active=>_]                                     % [active=>false]",
                "@<$$/companies/102>.>>=[name=> _ + ' ' + *<$$/companies/102/city>]                %  *<$$/companies/102/name>                                        % \"Globex Inc LA\"",
                "noobj                                                                %  *$$/people/+.>>company.group([>>name => _])==[_=>count()]       % [\"Acme Corp\"=>3,\"Globex Inc LA\"=>1]",
                // A REC BELOW A STORED VID (Marko, 2026-12-02: "that is like fundamental to metatron"): a clone (*) is
                // updated off the graph and the stored rec holds, while an anchor (@) is updated where it is bound, the
                // path past the stored rec's vid traversing into that rec, whose read shows the change at every level. A
                // direct update changes the keys the rec has and adds the keys it names, but not by a call on a missing key
                "*$$/x/a >>= [e=>35]                                                  %  *$$/x/a                                                         % [b=>[c=>1,d=>2],e=>3]",
                "@$$/x/a >>= [e=>35]                                                  %  *$$/x/a                                                         % [b=>[c=>1,d=>2],e=>35]",
                "*$$/x/a >>= [bb=>36]                                                 %  *$$/x/a                                                         % [b=>[c=>1,d=>2],e=>35]",
                "@$$/x/a >>= [bb=>36]                                                 %  *$$/x/a                                                         % [b=>[c=>1,d=>2],e=>35,bb=>36]",
                "@$$/x/a >>= [zz=>+1]                                                 %  *$$/x/a                                                         % [b=>[c=>1,d=>2],e=>35,bb=>36]",
                "*$$/x/a/b >>= [c=>10]                                                %  *$$/x/a/b                                                       % [c=>1,d=>2]",
                "@$$/x/a/b >>= [c=>10]                                                %  *$$/x                                                           % [a=>[b=>[c=>10,d=>2],e=>35,bb=>36]]",
                "@$$/x/a/b/c >>= 7                                                    %  *$$/x                                                           % [a=>[b=>[c=>7,d=>2],e=>35,bb=>36]]",
                // ... and an update by a call computes against the rec where it is bound, the traversal join here (Marko's rows)
                "*$$/x/a/b >>= * [7=>3,2=>5]                                          %  *$$/x/a/b                                                       % [c=>7,d=>2]",
                "@$$/x/a/b >>= * [7=>3,2=>5]                                          %  *$$/x/a/b                                                       % [c=>[7=>3],d=>[2=>5]]",
                "@$$/x/a/b >>= [1=>3,2=>5]                                            %  *$$/x/a/b                                                       % [c=>[7=>3],d=>[2=>5],1=>3,2=>5]",
                // A FAILED UPDATE WRITES NOTHING (Marko, 2026-12-02): ints concatenated onto a lst[int{*}] are written, and strs fail
                // its type, which the update once answered with the unchanged lst, written back as a silent no-op
                "@$$/ints >>= * [7,8]                                                 %  *$$/ints                                                        % lst[int{*}]::[1,2,3,4,6,7,8]",
                "@$$/ints >>= * [a,b,c]                                               %  *$$/ints                                                        % lst[int{*}]::[1,2,3,4,6,7,8]",
                // TODO: write >>= update test cases
                // Format: *$$/people/1 >>= [field=>newVal]   %   *$$/people/1/field   %   expectedValue
                // Foreign-key dereference: !*$$/people/1/company reads the linked company record
        };
        int counter = 0;
        try {
            for (final String expression : value) {
                counter++;
                final String[] parts = expression.split("%");
                final String updateExpression = parts[0].trim();
                final String readExpression = parts[1].trim();
                final String expectedExpression = parts[2].trim();

                ObjmtronSerializer.parse(make(updateExpression)).apply();

                if (this.sleepBetweenReads > 0)
                    CommonUtil.sleepThread(this.sleepBetweenReads);

                final Obj readObj = ObjmtronSerializer.parse(make(readExpression)).apply();
                final Obj expectedObj = ObjmtronSerializer.parse(make(expectedExpression)).apply();

                if (!updateExpression.equals("."))
                    PREVIOUS_LINE.set(0, make(updateExpression));
                if (!readExpression.equals("."))
                    PREVIOUS_LINE.set(1, make(readExpression));
                if (!expectedExpression.equals("."))
                    PREVIOUS_LINE.set(2, make(expectedExpression));

                LOG.none("{{G}}TEST[%d]{{X}}\n\tupdate [%s]\n\tread [%s]\n\texpected [%s]\n",
                        counter, make(updateExpression), make(readExpression), make(expectedExpression));
                assertEquals(expectedObj, readObj, Graphitty.string("{{R}}TEST[" + counter + "]{{X}}: update: " + make(updateExpression) + " | read: " + make(readExpression)));
            }
        } finally {
            Machine.current().memory().write(make("$$/#"), noobj());
        }
    }

    /**
     * A FAILED UPDATE ANSWERS ITS FAIL (Marko, 2026-12-02): an update whose computation fails, a concatenation that fails a
     * typed lst's type or a ref that is no write on a rec, answers the fail::T, where it once answered the unchanged lhs,
     * a no-op no one saw. The update that holds its type still answers the new value. Each row: the update % its answer.
     */
    @ParameterizedTest
    @TestData(value = {
            "$$/ints -> lst[int{*}]::[1,2,3,4,6]",
            "$$/rec -> [c=>1,d=>2]",
    })
    @CsvSource(value = {
            "@$$/ints >>= * [a,b,c]     % <ERROR>",
            "*$$/ints >>= * [a,b,c]     % <ERROR>",
            "@$$/rec >>= ref([1=>3])    % <ERROR>",
            "@$$/ints >>= * [7,8]       % lst[int{*}]::[1,2,3,4,6,7,8]",
    }, delimiter = '%')
    public void testAFailedUpdateAnswersItsFail(final String update, final String answer) {
        checkCodeParseApply(LOG, make(update.trim()), make(answer.trim()));
    }

    @TestCategory.Read
    @ParameterizedTest
    @TestData(value = {
            // --- nested org structure with cross-references ---
            "$$/org/acme -> [name=>'Acme Corp', hq=>[city=>'NYC',zip=>10001]]",
            "$$/org/glb -> [name=>'Globex Inc', hq=>[city=>'LA',zip=>90001]]",
            // --- people with nested address and cross-reference ---
            "$$/ppl/1 -> [name=>'Alice', age=>30, address=>[street=>'123 Main',city=>'NYC',zip=>10001], worksFor=>!*$$/org/acme]",
            "$$/ppl/2 -> [name=>'Bob', age=>25, address=>[street=>'456 Oak',city=>'LA',zip=>90001], worksFor=>!*$$/org/acme]",
            "$$/ppl/3 -> [name=>'Charlie', age=>35, address=>[street=>'789 Pine',city=>'NYC',zip=>10001], worksFor=>!*$$/org/glb]",
    })

    @CsvSource(value = {
            // ── direct field reads ──
            "*$$/ppl/1/name                      % \"Alice\"",
            "*$$/ppl/1>>name                     % \"Alice\"",
            "*$$/ppl/1/age                       % 30",
            // ── multi-field wildcard ──
            "*$$/ppl/1>>{name,age}               % {30,\"Alice\"}",
            "*$$/ppl/1/+                         % {30,\"Alice\",[name=>'Acme Corp', hq=>[city=>'NYC',zip=>10001]],[street=>'123 Main',city=>'NYC',zip=>10001]}",
            // ── nested sub-document traversal ──
            "*$$/ppl/1/address/city              % \"NYC\"",
            "*$$/ppl/1/address/+                 % {'123 Main','NYC',10001}",
            // ── cross-reference dereference ──
            "*$$/ppl/1/worksFor/name             % \"Acme Corp\"",
            "*$$/ppl/1/worksFor/hq/city          % \"NYC\"",
            "*$$/ppl/1/worksFor/hq               % [city=>\"NYC\",zip=>10001]",
            "*$$/ppl/1/worksFor/hq.>>{city,zip}  % {\"NYC\",10001}",
            // ── deeper traversal through cross-ref ──
            "*$$/ppl/3/worksFor/name             % \"Globex Inc\"",
            "*$$/ppl/3/address/city              % \"NYC\"",
    }, delimiter = '%')
    public void testMonoDepth(final String lookupExpression, final String expectedResult) {
        final Obj lookup = ObjmtronSerializer.parse(make(lookupExpression)).apply();
        final Obj result = ObjmtronSerializer.parse(make(expectedResult)).apply();
        assertEquals(result, lookup, "lookup: " + make(lookupExpression) + " | expected: " + make(expectedResult));
    }

    /**
     * Tests that {@code >>} traversals the URI reference graph synthesizing the implicit
     * "directory spine": a flat space storing only {@code /a/b/c/d -> 42} still lets
     * {@code /a.>>} yield {@code /a/b}, {@code /a.>>.>>} yield {@code /a/b/c}, and so on.
     * Deeper leaves that diverge fan out at the level where they branch.
     */
    @TestCategory.Read
    @ParameterizedTest
    @TestData(value = {
            "$$/a/b/c/d -> 42",
            "$$/a/b/c/e -> 54",
            "$$/x/y     -> [z=>1,zz=>[2,3]]"
    })
    @CsvSource(value = {
            "$$/a.>>                        % {$$/a/b}",
            "$$/a.>>.>>                     % {$$/a/b/c}",
            // each step meets the uris the step before it returns, uri{*}, a range uri's own rshift declares, so all three
            // bind uri's own contract while they compile
            "$$/a.>>.>>.>>                  % {$$/a/b/c/d,$$/a/b/c/e}",
            "$$/a.>>.>>.>>.*_               % {42,54}",
            "$$/a/.>>                       % {$$/a/b/}",
            "$$/a/.>>.>>                    % {$$/a/b/c/}",
            "$$/a/.>>.>>.>>                 % {$$/a/b/c/d/,$$/a/b/c/e/}",
            "$$/a/.>>.>>.*_                 % {d=>42,e=>54}",
            "$$/x.>>                        %  $$/x/y",
            "$$/x/y.>>                      % {$$/x/y/z,$$/x/y/zz}",
            "$$/x/y.>>.*_                   % {1,[2,3]}",
            "$$/x/y.>>.>>                   % {$$/x/y/zz/0,$$/x/y/zz/1}",
            "$$/x/y.>>.>>.*_                % {2,3}",
            // >> ON A URI IS URI'S OWN CONTRACT OF RSHIFT (Marko, 2026-12-27): a uri a rec's field selects, which the
            // compiler cannot type, takes it when it runs, and in a stream beside a rec each takes its own
            "[k=>$$/x/y]>>k.>>              % {$$/x/y/z,$$/x/y/zz}",
            "{$$/x/y,[z=>2]}.>>z            % {$$/x/y/z,2}"
    }, delimiter = '%')
    public void testRshiftUriGraphSpine(final String lookupExpression, final String expectedExpression) {
        final String lookupExpr = make(lookupExpression);
        final Obj lookup = ObjmtronSerializer.parse(lookupExpr).apply();
        final Obj expected = ObjmtronSerializer.parse(make(expectedExpression)).apply();
        assertEquals(expected, lookup, "lookup: " + lookupExpr + " | expected: " + make(expectedExpression));
    }

    // ========================================
    // Factorization invariance
    // ========================================

    @TestCategory.Read
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "a/name:N                   % a=>[N=>name=>'Sandy']",
            "+/name:N                   % {a=>[N=>name=>'Sandy'],b=>[N=>name=>'Sandy']}",
            "+/name:N/                  % {a=>[N=>[a/name=>'Sandy']],b=>[N=>[b/name=>'Sandy']]}",
            "+:A/name:N/                % {a=>[A=>[N=>[a/name=>'Sandy']]],b=>[A=>[N=>[b/name=>'Sandy']]]}",
            "a:A/name                   % namedread=>[A=>a=>name=>'Sandy']",
            "a:A/name:N                 % namedread=>[A=>a=>[N=>name=>'Sandy']]",
            "+:A/name                   % {a=>[A=>name=>'Sandy'],b=>[A=>name=>'Sandy']}",
            "{a/name:N,b/age:Y}         % namedread=>[N=>a=>name=>'Sandy',Y=>b=>age=>9]",
            "{a/name:N,missing/age:Y}   % noobj",
            "+/{name:N,age:Y}            % {a=>[N=>name=>'Sandy',Y=>age=>8],b=>[N=>name=>'Sandy',Y=>age=>9]}",
            "a:A/missing                % noobj",
            "a:A/+                      % namedread=>[A=>a=>[name=>'Sandy',age=>8]]",
            "a:A/age:A                  % noobj",
            "{a/name:N,a/name:N}        % a=>[N=>[name=>{2}'Sandy']]"
    })
    public void testNamedSegmentReads(final String path, final String expected) {
        final fURI root = this.testUri("namedread");
        final Obj data = ObjmtronSerializer.parse("[a=>[name=>'Sandy',age=>8],b=>[name=>'Sandy',age=>9]]");
        try {
            final Obj written = Machine.write(root, data);
            if (written.isFail() && expectWriteRejection(written))
                org.junit.jupiter.api.Assumptions.assumeTrue(false, "space rejected the fixture");
            checkCodeParseApply(LOG, "*<" + root.extend(path) + ">", expected);
        } finally {
            Machine.write(root, noobj());
        }
    }

    @TestCategory.Read
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "field:A    | field%3AA", "field%3AA | field%3aA", "field%253AA | field%253AA", "café:A | caf%C3%A9%3AA", "café:É | caf%C3%A9%3A%C3%89",
            "x%3A:A | x%253A%3AA"
    })
    public void testLiteralTagDelimiter(final String written, final String read) {
        final fURI root = this.testUri("tagquotes");
        try {
            Machine.write(root.extend(written), jnt(17));
            checkCodeParseApply(LOG, "*<" + root.extend(read) + ">", "17");
        } finally {
            Machine.write(root.extend(read), noobj());
        }
    }

    @TestCategory.Read
    @ParameterizedTest
    @CsvSource({"field%3AA", "x%253A%3AA"})
    public void testNamedReadKeepsTheEscapedMatchAddress(final String key) {
        final fURI root = this.testUri("tagquotes");
        final fURI escaped = root.extend(key);
        try {
            Machine.write(escaped, rec("name", str("Sandy")));
            final fURI query = root.extend("+:MATCH/name");
            assertEquals(rel(uri(key), rec("MATCH", rec("name", str("Sandy")))), Machine.read(query));
            checkCodeParseApply(LOG, "*<" + escaped + ">", "[name=>'Sandy']");
        } finally {
            Machine.write(escaped, noobj());
        }
    }

    /**
     * FACTORIZATION INVARIANCE — the law Space exists for. A rec or a lst written to a space is laid out in the uri
     * address space: in the uri reference ring extension ({@code x/y}) is multiplication and branching
     * ({@code {x,y}}) is addition, and distributivity makes every layout of the same data a factorization of one term —
     * flat keys ({@code $$/x/a/b/c -> 1}), a path-keyed rec ({@code [a/b/c=>1]}), nested recs
     * ({@code [a=>[b=>[c=>1]]]}), or any mix across writes. So every read answers alike whatever the layout, and a
     * distributed structure looks colocated (Marko, 2026-11-19; docs/website/adoc/uri.adoc, "Spatial Embeddings"):
     * <ul>
     *     <li>an element read, and a {@code +} read at any depth (a matrix's row and its column);</li>
     *     <li>an interior address reads as its whole subtree, and {@code +} lists every address a direct read
     *     answers;</li>
     *     <li>{@code #} answers only non-poly leaves, each at its full flattened uri;</li>
     *     <li>the uri tree ({@code .>>}) traversals the same addresses, and never invents one;</li>
     *     <li>a literal key that prefixes an address answers it before a wildcard key that merely matches it.</li>
     * </ul>
     * An answer is compared as its data reads ({@link #readThrough}): a space may answer a lazy reference where a layout
     * holds the value, and the two are the same data (fsSpace's files). A case id is {@code <structure><read>/<layout>},
     * so a space that does not honor a read (or a layout) yet skips it by id with
     * {@link studio.phaseshift.metatron.SkipRegexTest} until it does.
     */
    @TestCategory.Read
    @ParameterizedTest
    @MethodSource("provideFactorizationCases")
    public void testReadsAreInvariantUnderFactorization(final String id, final String[] layout, final String read, final String expected) {
        try {
            for (final String write : layout) {
                final Obj written = ObjmtronSerializer.parse(make(write)).apply();
                if (written.isFail() && expectWriteRejection(written))
                    return;
            }
            if (this.sleepBetweenReads > 0)
                CommonUtil.sleepThread(this.sleepBetweenReads);
            final Obj answer = ObjmtronSerializer.parse(make(read)).apply();
            assertEquals(ObjmtronSerializer.parse(make(expected)).apply(), readThrough(answer.selfVID(null)),
                    id + ": " + make(read) + " after " + make(String.join("; ", layout)));
        } finally {
            // only the roots this case wrote ($$/m, $$/x, ...): a space may hold data of its own beside them. Everything
            // below a root, and the root itself -- a pattern below it does not reach a value stored AT it (fsSpace keeps
            // a whole container in one file there), and the next layout would merge into what this one left
            Stream.of(layout).map(write -> write.split("[/ ]")[1]).distinct().forEach(root -> {
                Machine.current().memory().write(make("$$/" + root + "/#"), noobj());
                Machine.current().memory().write(make("$$/" + root), noobj());
            });
        }
    }

    /**
     * an answer as its data reads. A reference is the same data as the obj it reads, only rendered differently (Marko,
     * 2026-11-21), so a space that answers by reference -- fsSpace lays a directory out with each file a lazy
     * {@code !*<file>} -- is measured by what each reference reads. The traversal itself fires nothing: a rec's values and a
     * rel's range are taken direct ({@code secondDirect}, as {@code atDirect} takes them, where {@code second()} would
     * fire any auto), so only a {@code !*} reference is read, once and deliberately. An answer holding none is the
     * answer itself; a rebuilt rec or rel keeps its tid, and none carries a vid, so rebuilding writes nothing (a clone
     * that carries a vid saves itself through Machine.write).
     */
    private static Obj readThrough(final Obj answer) {
        if (answer.isAutoFrom())
            return readThrough(answer.dereference());
        if (answer.isObjs()) {
            final List<Obj> each = answer.stream().toList();
            final List<Obj> read = each.stream().map(AbstractSpaceTest::readThrough).toList();
            return IntStream.range(0, each.size()).allMatch(i -> read.get(i) == each.get(i)) ? answer : objs(read);
        }
        if (answer.isRel()) {
            final Obj range = answer.asRel().secondDirect();
            final Obj read = readThrough(range);
            return read == range ? answer : rel(answer.asRel().firstDirect(), read, answer.tid(), null);
        }
        if (answer.isRec()) {
            final List<Rel> entries = answer.asRec().elements().toList();
            final List<Obj> values = entries.stream().map(Rel::secondDirect).toList();
            final List<Obj> read = values.stream().map(AbstractSpaceTest::readThrough).toList();
            if (IntStream.range(0, values.size()).allMatch(i -> read.get(i) == values.get(i)))
                return answer;
            final Map<Obj, Obj> rebuilt = new LinkedHashMap<>();
            IntStream.range(0, entries.size()).forEach(i -> rebuilt.put(entries.get(i).firstDirect(), read.get(i)));
            return rec(rebuilt, answer.tid(), null);
        }
        return answer;
    }

    /**
     * the platonic 3x4 matrix of uri.adoc ("Isomorphic != Identical"): entry-wise, row-wise, and one nested lst
     */
    private static final List<Map.Entry<String, String[]>> MATRIX = List.of(
            Map.entry("entry", new String[]{
                    "$$/m/0/0 -> 0", "$$/m/0/1 -> 1", "$$/m/0/2 -> 2", "$$/m/0/3 -> 3",
                    "$$/m/1/0 -> 4", "$$/m/1/1 -> 5", "$$/m/1/2 -> 6", "$$/m/1/3 -> 7",
                    "$$/m/2/0 -> 8", "$$/m/2/1 -> 9", "$$/m/2/2 -> 10", "$$/m/2/3 -> 11"}),
            Map.entry("row", new String[]{"$$/m/0 -> [0,1,2,3]", "$$/m/1 -> [4,5,6,7]", "$$/m/2 -> [8,9,10,11]"}),
            Map.entry("nested", new String[]{"$$/m -> [[0,1,2,3],[4,5,6,7],[8,9,10,11]]"}));

    private static final String[] MATRIX_READS = {
            "*$$/m/0/0          % 0",
            "*$$/m/2/3          % 11",
            "*$$/m/0/+          % {0,1,2,3}",
            "*$$/m/+/0          % {0,4,8}",
            "*$$/m/+/+          % {0,1,2,3,4,5,6,7,8,9,10,11}",
            "$$/m.>>            % {$$/m/0,$$/m/1,$$/m/2}",
            "$$/m/1.>>          % {$$/m/1/0,$$/m/1/1,$$/m/1/2,$$/m/1/3}",
            "*$$/m/#/           % {<0/0>=>0,<0/1>=>1,<0/2>=>2,<0/3>=>3,<1/0>=>4,<1/1>=>5,<1/2>=>6,<1/3>=>7,<2/0>=>8,<2/1>=>9,<2/2>=>10,<2/3>=>11}"};

    /**
     * the rec of uri.adoc ("The Algebraic Structure of Data"): nested, partly and fully path-keyed, flat keys, and split
     * across writes (the second write is received in the rec the first stored)
     */
    private static final List<Map.Entry<String, String[]>> REC = List.of(
            Map.entry("nested", new String[]{"$$/x -> [a=>[b=>[c=>1,d=>2],e=>[c=>3,d=>4,f=>5]],g=>[b=>[c=>6]]]"}),
            Map.entry("partial", new String[]{"$$/x -> [a/b=>[c=>1,d=>2],a/e/c=>3,a/e/d=>4,a/e/f=>5,g/b=>[c=>6]]"}),
            Map.entry("pathkeys", new String[]{"$$/x -> [a/b/c=>1,a/b/d=>2,a/e/c=>3,a/e/d=>4,a/e/f=>5,g/b/c=>6]"}),
            Map.entry("entry", new String[]{
                    "$$/x/a/b/c -> 1", "$$/x/a/b/d -> 2", "$$/x/a/e/c -> 3", "$$/x/a/e/d -> 4", "$$/x/a/e/f -> 5", "$$/x/g/b/c -> 6"}),
            Map.entry("split", new String[]{"$$/x/a -> [b=>[c=>1,d=>2]]", "$$/x/a/e -> [c=>3,d=>4,f=>5]", "$$/x/g/b/c -> 6"}));

    private static final String[] REC_READS = {
            "*$$/x/a/b/c        % 1",
            "*$$/x/a/b/+        % {1,2}",
            "*$$/x/a/+/+        % {1,2,3,4,5}",
            "*$$/x/+/b/+        % {1,2,6}",
            "*$$/x/+/+/c        % {1,3,6}",
            "*$$/x/a/+/c        % {1,3}",
            "*$$/x/g/+/+        % 6",
            "*$$/x/g/b          % [c=>6]",
            "*$$/x/g            % [b=>[c=>6]]",
            "*$$/x/+            % {[b=>[c=>1,d=>2],e=>[c=>3,d=>4,f=>5]],[b=>[c=>6]]}",
            "$$/x.>>            % {$$/x/a,$$/x/g}",
            "$$/x.>>.>>         % {$$/x/a/b,$$/x/a/e,$$/x/g/b}",
            "*$$/x/#/           % {<a/b/c>=>1,<a/b/d>=>2,<a/e/c>=>3,<a/e/d>=>4,<a/e/f>=>5,<g/b/c>=>6}",
            "$$/x/a.>>e         % $$/x/a/e",
            "$$/x/a.>>z         % noobj",
            "*$$/x/g/b/         % (c=>6)"};

    /**
     * a stored leaf beside a branch that is only stored deeper (a network level's host beside its web/ws server)
     */
    private static final List<Map.Entry<String, String[]>> BESIDE = List.of(
            Map.entry("entry", new String[]{"$$/w/host -> 'h'", "$$/w/web/ws -> 1", "$$/w/web/http -> 2"}),
            Map.entry("nested", new String[]{"$$/w -> [host=>'h',web=>[ws=>1,http=>2]]"}),
            Map.entry("pathkeys", new String[]{"$$/w -> [host=>'h',web/ws=>1,web/http=>2]"}));

    private static final String[] BESIDE_READS = {
            "*$$/w/+            % {'h',[ws=>1,http=>2]}",
            "$$/w.>>            % {$$/w/host,$$/w/web}",
            "*$$/w/web          % [ws=>1,http=>2]",
            "*$$/w/+/+          % {1,2}",
            "*$$/w/web/+/       % {ws=>1,http=>2}"};

    /**
     * a literal key beside a wildcard key that also matches the address (the web gateway's http/# beside a connected
     * http member): the literal key that prefixes the address answers it
     */
    private static final List<Map.Entry<String, String[]>> WILDCARD = List.of(
            Map.entry("nested", new String[]{"$$/p -> [http=>[<#>=>[origin=>'gateway'],quarry=>[<8777>=>[origin=>'quarry']]]]"}),
            Map.entry("pathkeys", new String[]{"$$/p -> [<http/#>=>[origin=>'gateway'],<http/quarry/8777>=>[origin=>'quarry']]"}));

    private static final String[] WILDCARD_READS = {
            "*$$/p/http/quarry/8777/origin  % 'quarry'",
            "*$$/p/http/quarry/8777         % [origin=>'quarry']"};

    /**
     * navigating the reference (uri.adoc, "Navigating the Reference Structure"): a uri traversals to a child that exists,
     * retracts to its parent, descends zero, and never invents an address
     */
    private static final List<Map.Entry<String, String[]>> NAVIGATION = List.of(
            Map.entry("entry", new String[]{"$$/n/m/r -> 1"}),
            Map.entry("nested", new String[]{"$$/n -> [m=>[r=>1]]"}));

    private static final String[] NAVIGATION_READS = {
            "$$/n/m.>>r         % $$/n/m/r",
            "$$/n/m/r.<<        % $$/n/m",
            "$$/n/m/r.>>0       % $$/n/m/r",
            "$$/n/m.>>q         % noobj"};

    /**
     * keys that cross, as Rec.at reads them (a read is linear: every key or entry an address meets adds, Claim 4 of
     * ring-theoretic-distributed-structures.md): the term a·x + a·b·c laid out as monos at their addresses, as one poly
     * nested or path-keyed, as a path key beside a nested key over the same prefix, as a poly with another written
     * under it, and as a poly with a mono written under it. An address read through a poly moves through the space,
     * into the poly(s), and to the mono, so every layout answers as the rec does. The root is not read: it answers the
     * poly a layout stored there as written, the same data in another form
     */
    private static final List<Map.Entry<String, String[]>> CROSSING = List.of(
            Map.entry("entry", new String[]{"$$/l/a/x -> 1", "$$/l/a/b/c -> 2"}),
            Map.entry("nested", new String[]{"$$/l -> [a=>[x=>1,b=>[c=>2]]]"}),
            Map.entry("pathkeys", new String[]{"$$/l -> [a/x=>1,a/b/c=>2]"}),
            Map.entry("beside", new String[]{"$$/l -> [a=>[x=>1],a/b=>[c=>2]]"}),
            Map.entry("split", new String[]{"$$/l/a -> [x=>1]", "$$/l/a/b -> [c=>2]"}),
            Map.entry("under", new String[]{"$$/l -> [a=>[x=>1]]", "$$/l/a/b/c -> 2"}));

    private static final String[] CROSSING_READS = {
            "*$$/l/a/b/c        % 2",
            "*$$/l/a/x          % 1",
            "*$$/l/a/b          % [c=>2]",
            "*$$/l/a            % [x=>1,b=>[c=>2]]",
            "*$$/l/a/+          % {1,[c=>2]}",
            "*$$/l/a/b/         % (c=>2)"};

    /**
     * a value at an interior address with an entry below it (uri.adoc's n/m/r -> 1 and n/m/r/s -> 2): every read keeps
     * every term (Marko, 2026-11-25, "keep every term"), so the address holds the value and its entries, and its parent
     * holds both at it, as the merge's normal form does. No layout writes the entry below into a poly holding the value:
     * a write there is received in the poly, and a rec write replaces the value it is received at (open). The entry layout's two
     * interior reads wait on a space-level sum of terms (open: skipped in this class's header)
     */
    private static final List<Map.Entry<String, String[]>> VALUE_AND_BELOW = List.of(
            Map.entry("entry", new String[]{"$$/v/n/m/r -> 1", "$$/v/n/m/r/s -> 2"}),
            Map.entry("nested", new String[]{"$$/v -> [n=>[m=>[r=>{1,[s=>2]}]]]"}),
            Map.entry("pathkeys", new String[]{"$$/v -> [n/m/r=>1,n/m/r/s=>2]"}),
            Map.entry("beside", new String[]{"$$/v -> [n=>[m=>[r=>1]],n/m/r/s=>2]"}));

    private static final String[] VALUE_AND_BELOW_READS = {
            "*$$/v/n/m/r/s      % 2",
            "*$$/v/n/m/r        % {1,[s=>2]}",
            "*$$/v/n/m          % [r=>{1,[s=>2]}]"};

    /**
     * a bag of polys at a key. A key's recs are one rec (the merge's normal form), so the polys the bag holds are terms
     * read below the key, and the bag reads as its path-keyed layout and as a path key beside a nested key do. The key
     * itself is not read: it answers the bag as written, a literal keeping its form until a merge reads it (Marko,
     * 2026-11-24). A bag stored at an address waits (open: skipped in this class's header)
     */
    private static final List<Map.Entry<String, String[]>> BAG = List.of(
            Map.entry("nested", new String[]{"$$/s -> [a=>{[b=>[x=>1]],[b=>[y=>2]]}]"}),
            Map.entry("stream", new String[]{"$$/s/a -> {[b=>[x=>1]],[b=>[y=>2]]}"}),
            Map.entry("pathkeys", new String[]{"$$/s -> [a/b/x=>1,a/b/y=>2]"}),
            Map.entry("beside", new String[]{"$$/s -> [a=>[b=>[x=>1]],a/b=>[y=>2]]"}));

    private static final String[] BAG_READS = {
            "*$$/s/a/b          % [x=>1,y=>2]",
            "*$$/s/a/b/y        % 2",
            "*$$/s/a/+          % [x=>1,y=>2]",
            "*$$/s/+/b          % [x=>1,y=>2]",
            "*$$/s/#/           % {<a/b/x>=>1,<a/b/y>=>2}"};

    /**
     * a bulked poly at a key or stored at an address: a read below it, and its + listing, read it in the merge's
     * normal form, its multiplicity spread into its entries ({2}[d=>[x=>1]] is stored as [d=>[x=>{2}1]])
     */
    private static final List<Map.Entry<String, String[]>> BULKED = List.of(
            Map.entry("nested", new String[]{"$$/c -> [a=>{2}[b=>1,d=>[x=>1]]]"}),
            Map.entry("pathkeys", new String[]{"$$/c -> [a/b=>{2}1,a/d/x=>{2}1]"}),
            Map.entry("entry", new String[]{"$$/c/a -> {2}[b=>1,d=>[x=>1]]"}));

    private static final String[] BULKED_READS = {
            "*$$/c/a/b          % {2}1",
            "*$$/c/a/d          % [x=>{2}1]",
            "*$$/c/a/+          % {{2}1,[x=>{2}1]}",
            "*$$/c/a/#/         % {b=>{2}1,<d/x>=>{2}1}"};

    /**
     * a bag whose polys hold a literal key and a pattern key over one prefix: read in its normal form, the fused rec
     * keeps the literal key over the pattern, where reading each poly apart would add both
     */
    private static final List<Map.Entry<String, String[]>> FUSED = List.of(
            Map.entry("nested", new String[]{"$$/f -> [a=>{[b/#=>1],[b/c=>2]}]"}),
            Map.entry("pathkeys", new String[]{"$$/f -> [a/b/#=>1,a/b/c=>2]"}));

    private static final String[] FUSED_READS = {
            "*$$/f/a/b/c        % 2"};

    /**
     * a bulked lst stored at an address: its + listing and its # leaves carry the copies its slots hold
     */
    private static final List<Map.Entry<String, String[]>> BULKED_LST = List.of(
            Map.entry("entry", new String[]{"$$/q -> {2}[1,2]"}));

    private static final String[] BULKED_LST_READS = {
            "*$$/q/+            % {{2}1,{2}2}",
            "*$$/q/#/           % {<0>=>{2}1,<1>=>{2}2}"};

    /**
     * a poly's key holding an auto_from beside a key under the address read, the reference's target written beside the
     * poly, nested with it, or path-keyed: the read moves through the space into the poly, fires the reference, reads
     * below what it reads, and adds the key under the address, as Rec.at reads it. The + read waits (open: skipped in
     * this class's header)
     */
    private static final List<Map.Entry<String, String[]>> REFERENCE = List.of(
            Map.entry("entry", new String[]{"$$/r/x -> [b=>[c=>1]]", "$$/r/p -> [a=>!*<$$/r/x>,a/b/c=>2]"}),
            Map.entry("nested", new String[]{"$$/r -> [x=>[b=>[c=>1]],p=>[a=>!*<$$/r/x>,a/b/c=>2]]"}),
            Map.entry("pathkeys", new String[]{"$$/r -> [x/b/c=>1,p/a=>!*<$$/r/x>,p/a/b/c=>2]"}));

    private static final String[] REFERENCE_READS = {
            "*$$/r/p/a/b        % [c=>{1,2}]",
            "*$$/r/p/a/b/c      % {1,2}",
            "*$$/r/p/a/b/+      % {1,2}"};

    /**
     * A reference in a poly of a bag reaches its enclosing scope ({@code ../../y}) during a single path read.
     */
    private static final List<Map.Entry<String, String[]>> UP = List.of(
            Map.entry("nested", new String[]{"$$/u -> [y=>[c=>7],a=>{[b=>!*<../../y>],[q=>1]},a/b/d=>2]"}),
            Map.entry("pathkeys", new String[]{"$$/u -> [y/c=>7,a=>{[b=>!*<../../y>],[q=>1]},a/b/d=>2]"}));

    private static final String[] UP_READS = {
            "*$$/u/a/b          % [c=>7,d=>2]"};

    protected static Stream<Arguments> provideFactorizationCases() {
        return Stream.of(
                        factorizations("M", MATRIX, MATRIX_READS),
                        factorizations("X", REC, REC_READS),
                        factorizations("W", BESIDE, BESIDE_READS),
                        factorizations("P", WILDCARD, WILDCARD_READS),
                        factorizations("N", NAVIGATION, NAVIGATION_READS),
                        factorizations("L", CROSSING, CROSSING_READS),
                        factorizations("V", VALUE_AND_BELOW, VALUE_AND_BELOW_READS),
                        factorizations("B", BAG, BAG_READS),
                        factorizations("C", BULKED, BULKED_READS),
                        factorizations("F", FUSED, FUSED_READS),
                        factorizations("Q", BULKED_LST, BULKED_LST_READS),
                        factorizations("R", REFERENCE, REFERENCE_READS),
                        factorizations("U", UP, UP_READS))
                .flatMap(cases -> cases);
    }

    /**
     * every read of a structure against every layout of it: the law is the product, so the cases are too
     */
    private static Stream<Arguments> factorizations(final String structure, final List<Map.Entry<String, String[]>> layouts, final String[] reads) {
        final List<Arguments> cases = new ArrayList<>();
        for (int i = 0; i < reads.length; i++) {
            final String[] read = reads[i].split("%");
            for (final Map.Entry<String, String[]> layout : layouts)
                cases.add(Arguments.of(structure + (i + 1) + "/" + layout.getKey(), layout.getValue(), read[0].trim(), read[1].trim()));
        }
        return cases.stream();
    }

    @ParameterizedTest
    @TestData(oneTime = false, value = {""})
    @CsvSource(value = {
            "[a=>[b=>[c=>d]]]@$$                            % >>=[bb=>cc]               % *$$          % [a=>[b=>[c=>d]],bb=>cc]@$$",
            "[a=>[b=>[c=>d]@$$/a]]@$$/b                     % >>=[bb=>cc]@$$/c          % *$$/b        % [a=>[b=>[c=>d]@$$/a],bb=>cc]@$$/b",
            "[a=>[b=>[c=>d]@$$/a]]@$$/b                     % >>=[bb=>cc]@$$/c          % *$$/c        % [bb=>cc]@$$/c",
            "[a=>[b=>[c=>d]@$$/a]]@$$/b                     % >>=[a=>[bb=>cc]]          % *$$/b        % [a=>[b=>[c=>d]@$$/a,bb=>cc]]@$$/b",
            "[a=>[b=>[c=>d]@$$/a]]@$$/b                     % >>=[a=>[_=> * cc]]        % *$$/b        % <ERROR>",
            "[a=>[b=>c,d=>e]]@$$/a                          % >>=[a=>[_=> * cc]]        % *$$/a        % [a=>[b=>c/cc,d=>e/cc]]@$$/a",
            "[a=>[b=>c,d=>e]]@$$/a                          % >>=[a=>[_=> * cc]]        % *$$/a/a/b    % c/cc",
            // "[a=>[b=>c,d=>e]]@$$/a                          % >>=[a=>[b=>|!*$$/a]]      % *$$/a/a/b  % [a=>[b=>|!*$$/a,d=>e]]@$$/a",
            // "[a=>[b=>c,d=>e]]@$$/a                          % >>=[a=>[b=>|!*$$/a]]      % *$$/a      % [a=>[b=>|!*$$/a,d=>e]]@$$/a",
            "[a=>[b=>c,d=>e]]@$$/a                          % >>=[a=>[b=>|!*$$/a]]      % *$$/a/a/d    % e",
    }, delimiter = '%')
    public void testPolyReadWrite(final String writeExpression, final String mutationExpression, final String readExpression, final String expectedExpression) {
        /*final Obj writeObj = ObjmtronSerializer.parse(make(writeExpression)).apply();
        final Obj mutationObj = ObjmtronSerializer.parse(make(mutationExpression)).apply(writeObj);
        final Obj readObj = ObjmtronSerializer.parse(make(readExpression)).apply(mutationObj);
        final Obj expectedObj = ObjmtronSerializer.parse(make(expectedExpression)).apply();
        this.space.logger().error("\n\twrite [%s => %s]\n\tmutation [%s => %s]\n\tread [%s => %s]\n\texpected [%s => %s]",
                make(writeExpression), writeObj,
                make(mutationExpression), mutationObj,
                make(readExpression), readObj,
                make(expectedExpression), expectedObj);
        try {
            if (readObj.toString().contains("fail::"))
                assertEquals("<ERROR>", expectedExpression);
            else
                assertEquals(expectedObj, readObj);
        } catch (final Exception e) {
            LOG.error(e);
        }*/
    }

    public String make(final String expression) {
        if (!expression.contains("$$")) return expression;
        final Method testMethod = resolveTestMethod();
        return make(expression, testMethod);
    }

    /**
     * Traversal the stack to find the @Test/@ParameterizedTest method that invoked make().
     */
    private Method resolveTestMethod() {
        for (final StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (frame.getMethodName().startsWith("test")) {
                try {
                    final Method[] methods = this.getClass().getMethods();
                    for (final Method m : methods) {
                        if (m.getName().equals(frame.getMethodName())) {
                            return m;
                        }
                    }
                } catch (final Exception ignored) {
                }
            }
        }
        return null;
    }

    /**
     * Replace {@code $$} placeholder with the appropriate base URI for the given test method.
     * Subclasses override to customize per-test: e.g. tbleSpace maps {@code $$} to {@code db:}
     * for table-mapped tests while keeping {@code db:kv/test} for key-value tests.
     */
    public String make(final String expression, final Method testMethod) {
        return expression.contains("$$") ? expression.replace("$$", this.baseURI.toString()) : expression;
    }

    // ========================================
    // Reusable Parameterized Tests for All Space Implementations
    // ========================================

    /**
     * Provides a base URI pattern for test data.
     * Subclasses can override to customize the URI pattern for their space.
     * Default: baseURI + "/test/"
     */
    public fURI getTestDataUriPrefix() {
        return f(this.baseURI.toString() + "/test/");
    }

    /**
     * Helper method to create test URIs.
     */
    protected fURI testUri(String suffix) {
        return f(getTestDataUriPrefix() + suffix);
    }

    // ========================================
    // String Corner Cases Tests
    // ========================================

    /**
     * Test string corner cases: empty, special chars, unicode, SQL injection attempts, etc.
     * Subclasses can add more test cases by providing additional data via @MethodSource.
     */
    @TestCategory.Boundary
    @ParameterizedTest(name = "[{index}] String: {0}")
    @CsvSource(value = {
            "empty string              | ''",
            "single space              | ' '",
            "multiple spaces           | '   '",
            "special chars             | 'test!@#$%^&*()'",
            "unicode                   | '你好世界'",
            //   "SQL injection attempt     | 'DROP TABLE users; --'",
            //   "single quote              | 'it''s'",
            "double quotes             | '\"quoted\"'",
            //   "backslashes               | 'path\\to\\file'",
            "very long string          | 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'",
            "mixed case                | 'MiXeD CaSe StRiNg'",
            "punctuation               | 'Hello, World! How are you?'",
            "ampersand                 | 'Tom & Jerry'",
            "percent sign              | '100% complete'",
            "underscore                | 'test_value_123'"
    }, delimiter = '|')
    public void testStringCornerCases(String description, String value) {
        final fURI uri = testUri("string/" + description.replaceAll("\\s+", "_"));

        // Write string value
        this.space.write(uri, str(value));

        // Read back and verify
        final Obj result = this.space.read(uri).selfVID(null);
        assertEquals(str(value), result, description);
    }

    // ========================================
    // Integer Boundary Tests
    // ========================================

    /**
     * Test integer boundary values: zero, min/max, negative, various magnitudes.
     */
    @TestCategory.Boundary
    @ParameterizedTest(name = "[{index}] Integer: {0} = {1}")
    @CsvSource(value = {
            "zero                      | 0",
            "one                       | 1",
            "negative one              | -1",
            "small positive            | 42",
            "small negative            | -42",
            "hundred                   | 100",
            "thousand                  | 1000",
            "million                   | 1000000",
            "max int32                 | 2147483647",
            "min int32                 | -2147483648",
            "max int64                 | 9223372036854775807",
            "min int64                 | -9223372036854775808"
    }, delimiter = '|')
    public void testIntegerBoundaries(String description, long value) {
        final fURI uri = testUri("integer/" + description.replaceAll("\\s+", "_"));

        // Write integer value
        this.space.write(uri, jnt(value));

        // Read back and verify
        final Obj result = this.space.read(uri).selfVID(null);
        assertEquals(jnt(value), result, description);
    }

    // ========================================
    // Real/Double Boundary Tests
    // ========================================

    /**
     * Test real/double boundary values with tolerance for floating point precision.
     */
    @TestCategory.Boundary
    @ParameterizedTest(name = "[{index}] Real: {0} = {1}")
    @CsvSource(value = {
            "zero                      | 0.0",
            "one                       | 1.0",
            "negative one              | -1.0",
            "small decimal             | 0.5",
            "negative decimal          | -0.5",
            "large decimal             | 12345.67",
            "very small positive       | 0.0001",
            "very small negative       | -0.0001",
            "pi approximation          | 3.14159",
            "e approximation           | 2.71828",
            "large positive            | 999999.99",
            "large negative            | -999999.99"
    }, delimiter = '|')
    public void testRealBoundaries(String description, double value) {
        final fURI uri = testUri("real/" + description.replaceAll("\\s+", "_"));

        // Write real value
        this.space.write(uri, real(value));

        // Read back and verify with tolerance
        final Obj result = this.space.read(uri);
        assertTrue(result.isReal(), "Result should be a real number");
        assertEquals(value, result.asReal().jvm(), 0.01, description);
    }

    // ========================================
    // Boolean Tests
    // ========================================

    /**
     * Test boolean values.
     */
    @TestCategory.Boundary
    @ParameterizedTest(name = "[{index}] Boolean: {0} = {1}")
    @CsvSource(value = {
            "true value                | true",
            "false value               | false",
            "true again                | true",
            "false again               | false"
    }, delimiter = '|')
    public void testBooleanValues(String description, boolean value) {
        final fURI uri = testUri("boolean/" + description.replaceAll("\\s+", "_"));

        // Write boolean value
        this.space.write(uri, bool(value));

        // Read back and verify
        final Obj result = this.space.read(uri).selfVID(null);
        assertEquals(bool(value), result, description);
    }

    // ========================================
    // Non-Existent Access Tests
    // ========================================

    /**
     * Test reading non-existent keys returns noobj.
     */
    @TestCategory.Read
    @ParameterizedTest(name = "[{index}] Non-existent: {0}")
    @CsvSource(value = {
            "simple missing key",
            "missing/nested/key",
            "missing_with_underscores",
            "missing-with-dashes",
            "missing.with.dots"
    })
    public void testNonExistentAccess(String key) {
        final fURI uri = testUri("nonexistent/" + key);

        // Read non-existent key
        final Obj result = this.space.read(uri);
        assertTrue(result.isNoObj(), "Non-existent key should return noobj: " + key);
    }

    // ========================================
    // Sequential Update Tests
    // ========================================

    /**
     * Test sequential updates to the same key.
     */
    @TestCategory.Write
    @TestCategory.Read
    @ParameterizedTest(name = "[{index}] Sequential updates: {0} iterations")
    @CsvSource(value = {
            "3",
            "5",
            "10"
    })
    public void testSequentialUpdates(int iterations) {
        final fURI uri = testUri("sequential/updates");

        // Perform sequential updates
        for (int i = 0; i < iterations; i++) {
            this.space.write(uri, jnt(i));

            // Verify each update
            final Obj result = this.space.read(uri).selfVID(null);
            assertEquals(jnt(i), result, "Iteration " + i + " should match");
        }

        // Final verification
        final Obj finalResult = this.space.read(uri).selfVID(null);
        assertEquals(jnt(iterations - 1), finalResult, "Final value should be last iteration");
    }

    // ========================================
    // CRUD Operations Tests
    // ========================================

    /**
     * Test basic CRUD operations: Create, Read, Update, Delete.
     */
    @TestCategory.Write
    @TestCategory.Read
    @TestCategory.Drop
    @ParameterizedTest(name = "[{index}] CRUD: {0}")
    @CsvSource(value = {
            "string value  | test_string  | 'Hello World'",
            "integer value | test_int     | 42",
            "boolean value | test_bool    | true"
    }, delimiter = '|')
    public void testBasicCRUD(String description, String key, String valueStr) {
        final fURI uri = testUri("crud").extend(key);
        final Obj value = parseTestValue(valueStr);

        // CREATE: Write initial value
        this.space.write(uri, value);

        // READ: Verify it exists
        Obj result = this.space.read(uri).selfVID(null);
        assertFalse(result.isNoObj(), "Value should exist after create");
        assertEquals(value, result, "Read value should match written value");

        // UPDATE: Write new value
        final Obj updatedValue = str("updated_" + valueStr);
        this.space.write(uri, updatedValue);

        result = this.space.read(uri).selfVID(null);
        assertEquals(updatedValue, result, "Updated value should match");

        // DELETE: Write noobj
        this.space.write(uri, noobj());

        result = this.space.read(uri).selfVID(null);
        assertEquals(noobj(), result, "Value should not exist after delete");
    }

    /**
     * Helper to parse test values from CSV strings.
     */
    private Obj parseTestValue(String valueStr) {
        if (valueStr.equals("true") || valueStr.equals("false")) {
            return bool(Boolean.parseBoolean(valueStr));
        } else if (valueStr.startsWith("'") && valueStr.endsWith("'")) {
            return str(valueStr.substring(1, valueStr.length() - 1));
        } else {
            try {
                return jnt(Long.parseLong(valueStr));
            } catch (NumberFormatException e) {
                try {
                    return real(Double.parseDouble(valueStr));
                } catch (NumberFormatException e2) {
                    return str(valueStr);
                }
            }
        }
    }

    // ========================================
    // Type Preservation Tests
    // ========================================

    /**
     * Test that types are preserved through write/read cycles.
     */
    @TestCategory.Type
    @ParameterizedTest(name = "[{index}] Type preservation: {0}")
    @MethodSource("provideTypePreservationTestCases")
    public void testTypePreservation(String description, Obj value) {
        final fURI uri = testUri("type_preservation/" + description.replaceAll("\\s+", "_"));

        // Write value
        this.space.write(uri, value);

        // Read back
        final Obj result = this.space.read(uri).selfVID(null);

        // Verify value and type
        if (value.isReal())
            assertEquals(value.asReal().jvm(), result.asReal().jvm(), 0.0001, description);
        else
            assertEquals(value, result, description);
        assertEquals(value.getClass(), result.getClass(), "type class should be preserved: " + description);
    }

    protected static Stream<Arguments> provideTypePreservationTestCases() {
        return Stream.of(
                Arguments.of("boolean true", bool(true)),
                Arguments.of("boolean false", bool(false)),
                Arguments.of("integer zero", jnt(0)),
                Arguments.of("integer positive", jnt(42)),
                Arguments.of("integer negative", jnt(-999)),
                Arguments.of("integer max", jnt(Long.MAX_VALUE)),
                Arguments.of("integer min", jnt(Long.MIN_VALUE)),
                Arguments.of("real zero", real(0.0)),
                Arguments.of("real positive", real(3.14159)),
                Arguments.of("real negative", real(-273.15)),
                Arguments.of("string empty", str("")),
                Arguments.of("string simple", str("hello")),
                Arguments.of("string with spaces", str("hello world")),
                Arguments.of("string unicode", str("你好世界")),
                Arguments.of("record simple", rec(uri("name"), str("Alice"), uri("age"), jnt(30))),
                Arguments.of("list simple", lst(jnt(1), jnt(2), jnt(3))),
                Arguments.of("list mixed", lst(str("a"), jnt(1), bool(true)))
        );
    }

    // ========================================
    // Nested Structure Tests
    // ========================================

    /**
     * Test nested records (documents).
     */
    @TestCategory.Nested
    @ParameterizedTest(name = "[{index}] Nested record: depth {0}")
    @CsvSource(value = {
            "1",
            "2",
            "3",
            "5"
    })
    public void testNestedRecords(int depth) {
        final fURI uri = testUri("nested/depth_" + depth);

        // Build nested structure
        Obj nested = str("deepest value");
        for (int i = 0; i < depth; i++) {
            nested = rec(uri("level" + i), nested);
        }

        // Write nested structure
        this.space.write(uri, nested);

        // Read back
        final Obj result = this.space.read(uri);
        assertFalse(result.isNoObj(), "Nested structure should exist");

        // Navigate down the nesting
        Obj current = result;
        for (int i = depth - 1; i >= 0; i--) {
            assertTrue(current.isRec(), "Level " + i + " should be a record");
            current = current.asRec().at(uri("level" + i));
        }

        assertEquals(str("deepest value"), current, "Should reach deepest value");
    }

    // ========================================
    // List/Array Handling Tests
    // ========================================

    /**
     * Test list handling: empty lists, single element, multiple elements.
     */
    @TestCategory.List
    @ParameterizedTest(name = "[{index}] List: {0}")
    @MethodSource("provideListTestCases")
    public void testListHandling(String description, studio.phaseshift.metatron.isa.m.type.Lst listValue, int expectedCount) {
        final fURI uri = testUri("list/" + description.replaceAll("\\s+", "_"));

        // Write list
        this.space.write(uri, listValue);

        // Read back
        final Obj result = this.space.read(uri).selfVID(null);
        assertTrue(result.isLst(), "Result should be a list");
        assertEquals(expectedCount, result.asLst().count(), "List should have correct count");
        assertEquals(listValue, result, description);
    }

    protected static Stream<Arguments> provideListTestCases() {
        return Stream.of(
                Arguments.of("empty list", lst(), 0),
                Arguments.of("single element", lst(jnt(1)), 1),
                Arguments.of("multiple integers", lst(jnt(1), jnt(2), jnt(3)), 3),
                Arguments.of("multiple strings", lst(str("a"), str("b"), str("c")), 3),
                Arguments.of("mixed types", lst(jnt(1), str("two"), bool(true)), 3),
                Arguments.of("large list", lst(jnt(1), jnt(2), jnt(3), jnt(4), jnt(5), jnt(6), jnt(7), jnt(8), jnt(9), jnt(10)), 10)
        );
    }

    // ========================================
    // Update Operations Tests
    // ========================================

    /**
     * Test updating from one type to another.
     */
    @TestCategory.Type
    @ParameterizedTest(name = "[{index}] Type change: {0} -> {1}")
    @MethodSource("provideTypeChangeTestCases")
    public void testTypeChanges(String description, Obj initialValue, Obj updatedValue) {
        final fURI uri = testUri("type_change/" + description.replaceAll("\\s+", "_"));

        // Write initial value
        this.space.write(uri, initialValue);
        Obj result = this.space.read(uri).selfVID(null);
        assertEquals(initialValue, result, "Initial value should match");

        // Update to different type
        this.space.write(uri, updatedValue);
        result = this.space.read(uri).selfVID(null);
        assertEquals(updatedValue, result, "Updated value should match");
    }

    protected static Stream<Arguments> provideTypeChangeTestCases() {
        return Stream.of(
                Arguments.of("int to string", jnt(42), str("forty-two")),
                Arguments.of("string to int", str("123"), jnt(456)),
                Arguments.of("bool to string", bool(true), str("yes")),
                Arguments.of("int to bool", jnt(1), bool(false)),
                Arguments.of("simple to record", str("simple"), rec(uri("key"), str("value"))),
                Arguments.of("record to simple", rec(uri("key"), str("value")), str("simple"))
        );
    }

    // ========================================
    // Concurrent Field Updates Tests
    // ========================================

    /**
     * Test updating multiple fields in a record independently.
     */
    @TestCategory.Update
    @ParameterizedTest(name = "[{index}] Multi-field update: {0} fields")
    @CsvSource(value = {
            "2",
            "3",
            "5"
    })
    public void testMultiFieldUpdates(int fieldCount) {
        final fURI baseUri = testUri("multifield/record");

        // Write initial record with multiple fields
        final Map<Obj, Obj> fields = new HashMap<>();
        for (int i = 0; i < fieldCount; i++) {
            fields.put(uri("field" + i), str("initial" + i));
        }
        this.space.write(baseUri, rec(fields));

        // Update each field independently
        for (int i = 0; i < fieldCount; i++) {
            final fURI fieldUri = f(baseUri.toString() + "/field" + i);
            this.space.write(fieldUri, str("updated" + i));
        }

        // Read back entire record and verify all fields updated
        final Obj result = this.space.read(baseUri).selfVID(null);
        if (result.isRec()) {
            final Rec resultRec = result.asRec();
            for (int i = 0; i < fieldCount; i++) {
                final Obj fieldValue = resultRec.at(uri("field" + i));
                assertEquals(str("updated" + i), fieldValue, "Field " + i + " should be updated");
            }
        }
        // Note: Some spaces may not support field-level updates, so we don't fail if not a record
    }

    // ========================================
    // Special Value Tests
    // ========================================

    /**
     * Test special string values that might cause issues.
     */
    @TestCategory.Special
    @ParameterizedTest(name = "[{index}] Special string: {0}")
    @CsvSource(value = {
            "newline              | 'line1\\nline2'",
            "tab                  | 'col1\\tcol2'",
            "carriage return      | 'line1\\rline2'",
            "null character       | 'before\\0after'",
            // "emoji                | '😀🎉🚀'",
            "rtl text             | 'مرحبا'",
            "mixed scripts        | 'Hello世界مرحبا'"
    }, delimiter = '|', ignoreLeadingAndTrailingWhitespace = false)
    public void testSpecialStringValues(String description, String value) {
        final fURI uri = testUri("special_string/" + description.replaceAll("\\s+", "_"));

        // Unescape special characters
        String unescaped = value
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\r", "\r")
                .replace("\\0", "\0");

        // Remove surrounding quotes if present
        if (unescaped.startsWith("'") && unescaped.endsWith("'")) {
            unescaped = unescaped.substring(1, unescaped.length() - 1);
        }

        // Write and read back
        this.space.write(uri, str(unescaped));
        final Obj result = this.space.read(uri);
        assertEquals(str(unescaped), Space.Helper.detach(result), description);
    }

    // ========================================
    // Empty/Null Handling Tests
    // ========================================

    /**
     * Test empty record handling.
     */
    @TestCategory.Type
    @ParameterizedTest(name = "[{index}] Empty record test {0}")
    @CsvSource(value = {
            "1",
            "2",
            "3"
    })
    public void testEmptyRecords(int testNumber) {
        final fURI uri = testUri("empty_record/test_" + testNumber);

        // Write empty record
        final Rec emptyRec = rec();
        this.space.write(uri, emptyRec);

        // Read back
        final Obj result = this.space.read(uri);

        // Should either be empty record or noobj depending on space implementation
        assertTrue(result.isRec() || result.isNoObj(),
                "Empty record should return record or noobj");

        if (result.isRec()) {
            assertTrue(result.asRec().jvm().isEmpty() || result.asRec().jvm().size() == 1,
                    "Empty record should have 0 or 1 fields (may include auto-generated ID)");
        }
    }

    // =========================================================================
    // Combinatorial read/write contract tests
    // Each space must pass these — they exercise the core Space.Helper contracts.
    // =========================================================================

    @TestCategory.Write
    @TestCategory.Read
    @ParameterizedTest
    @CsvSource(value = {
            // ── WRITE concrete node mono, READ exact ──
            "$$/_ops_/x -> 42                                        % *$$/_ops_/x                        % 42",
            ".                                                       % *$$/_ops_/x                        % 42",
            // ── WRITE concrete node rec, READ exact, READ sub-key, READ wildcard ──
            "$$/_ops_/rec -> [a=>1,b=>2,c=>3]                       % *$$/_ops_/rec                      % [a=>1,b=>2,c=>3]",
            ".                                                       % *$$/_ops_/rec/a                    % 1",
            ".                                                       % *$$/_ops_/rec/b                    % 2",
            ".                                                       % *$$/_ops_/rec/+                    % {1,2,3}",
            // ── WRITE concrete node lst, READ exact, READ index, READ wildcard ──
            "$$/_ops_/lst -> [10,20,30]                             % *$$/_ops_/lst                      % [10,20,30]",
            ".                                                       % *$$/_ops_/lst/0                    % 10",
            ".                                                       % *$$/_ops_/lst/1                    % 20",
            ".                                                       % *$$/_ops_/lst/+                    % {10,20,30}",
            // ── BRANCH read returns keyed pairs ──
            "$$/_ops_/nested -> [x=>100,y=>200]                     % *<$$/_ops_/nested/+>              % {100,200}",
            // ── NESTED wildcard traversals into sub-polys ──
            "$$/_ops_/nested2 -> [a=>[x=>1,y=>2],b=>[x=>3,y=>4]]    % *<$$/_ops_/nested2/a/+>           % {1,2}",
            ".                                                       % *<$$/_ops_/nested2/+/x>           % {1,3}",
            // ── MID-PATH wildcard: +/field ──
            "$$/_ops_/people -> [p1=>[name=>alice,age=>30],p2=>[name=>bob,age=>25]] % *$$/_ops_/people/+/name        % {alice,bob}",
            // ── ANCHORED write-back (@ then >>=) ──  TODO: pattern write-back issue
    }, delimiter = '%')
    public void testBasicOperations(final String writeExpression, final String readExpression, final String expectedExpression) {
        if (!writeExpression.equals(".")) {
            Machine.current().memory().write(this.testUri("#"), noobj());
        }
        final Obj writeObj = ObjmtronSerializer.parse(make(writeExpression.equals(".") ? PREVIOUS_LINE.get(0) : writeExpression)).apply();
        if (writeObj.isFail() && expectWriteRejection(writeObj))
            return;
        final Obj readObj = ObjmtronSerializer.parse(make(readExpression.equals(".") ? PREVIOUS_LINE.get(1) : readExpression)).apply();
        final Obj resultObj = ObjmtronSerializer.parse(make(expectedExpression.equals(".") ? PREVIOUS_LINE.get(2) : expectedExpression)).apply();
        if (!writeExpression.equals(".")) PREVIOUS_LINE.set(0, make(writeExpression));
        if (!readExpression.equals(".")) PREVIOUS_LINE.set(1, make(readExpression));
        if (!expectedExpression.equals(".")) PREVIOUS_LINE.set(2, make(expectedExpression));
        assertEquals(resultObj, readObj.selfVID(null));
        // Clean up _ops_ subtree so wildcard reads in other tests don't pick this up.
        Machine.current().memory().write(this.testUri("_ops_/#"), noobj());
    }

    // =========================================================================
    //  QProc registration
    // =========================================================================

    @Test
    public void testAddQProcStoredAndRetrievable() {
        final QProc q = QCollection.incrQ();
        this.space.addQ(q);
        final List<QProc> qprocs = this.space.qs().lstValue().stream()
                .map(o -> (QProc) o).toList();
        assertFalse(qprocs.isEmpty(), "qs() should not be empty after addQ");
        assertTrue(qprocs.stream().anyMatch(qp -> qp.pattern().equals(QCollection.INCRQ_PATTERN)),
                "qs() should contain the added incrQ");
    }

    @Test
    public void testMultipleQProcs() {
        this.space.addQ(QCollection.incrQ());
        this.space.addQ(QCollection.subQ());
        final List<QProc> qprocs = this.space.qs().lstValue().stream()
                .map(o -> (QProc) o).toList();
        assertTrue(qprocs.size() >= 2, "should have >= 2 qprocs, got " + qprocs.size());
        assertTrue(qprocs.stream().anyMatch(qp -> qp.pattern().equals(QCollection.INCRQ_PATTERN)),
                "should contain incrQ");
        assertTrue(qprocs.stream().anyMatch(qp -> qp.pattern().equals(QCollection.SUBQ_PATTERN)),
                "should contain subq");
    }

    // =========================================================================
    //  Update Write Matrix (>>=) — Comprehensive Cross-Space Contract Tests
    //
    //  URI scheme:  $$/a<testId>[/b<entryId>[/c<fieldName>[/...]]]
    //  C/R/A tags:  C=change existing, R=remove, A=add new, _=no change
    //    tbleSpace: supports __A (ALTER column), _R_, C__ without type change
    //    memSpace:  supports all combinations
    // =========================================================================

    public record UpdateTestCase(
            String id, String description, String[] seed,
            String update, String read, String expected, String[] tags) {
        @Override
        public String toString() {
            return id + ": " + description;
        }
    }

    protected String cleanupExpr() {
        return "$$/+/#";
    }

    static Stream<UpdateTestCase> provideAllUpdateWriteCases() {
        return Stream.concat(Stream.concat(Stream.concat(Stream.concat(Stream.concat(Stream.concat(
                                provideMonoWriteCases(), provideRecWriteCases()),
                        provideNestedFieldCases()), provideWildcardCases()),
                provideCrossRefCases()), provideDeleteCases()), provideEdgeCases());
    }

    static String[] seed(final String... e) {
        return e;
    }

    static String[] tags(final String... t) {
        return t;
    }

    // ── Mono (M01–M05) ──

    static Stream<UpdateTestCase> provideMonoWriteCases() {
        return Stream.of(
                tc("M01", "Overwrite existing mono", s("$$/a01->0"), "@$$/a01>>=1", "*$$/a01", "1", t("mono", "C__")),
                tc("M02", "Write mono over existing mono", s("$$/a02->42"), "@$$/a02>>=1", "*$$/a02", "1", t("mono", "C__")),
                tc("M03", "Compute mono from existing (+1)", s("$$/a03->41"), "@$$/a03>>=+1", "*$$/a03", "42", t("mono", "C__")),
                tc("M04", "Compute mono with complex expr", s("$$/a04->10"), "@$$/a04 >>= (+ 12 * 2)", "*$$/a04", "44", t("mono", "C__")),
                tc("M05", "Overwrite string mono", s("$$/a05->'old'"), "@$$/a05>>='hello'", "*$$/a05", "'hello'", t("mono", "C__"))
        );
    }

    // ── Rec (M06–M19) ──

    static Stream<UpdateTestCase> provideRecWriteCases() {
        return Stream.of(
                tc("M06", "ADD: a named field is received in an empty LHS", s("$$/a06/b0->[=>]"), "@$$/a06/b0>>=[ca=>1]", "*$$/a06/b0", "[ca=>1]", t("rec", "__A")),
                tc("M07", "Merge rec: field replace", s("$$/a07/b0->[ca=>0,cb=>2]"), "@$$/a07/b0>>=[ca=>1]", "*$$/a07/b0==[ca=>_,cb=>_]", "[ca=>1,cb=>2]", t("rec", "C__")),
                tc("M08", "Replace single field", s("$$/a08/b0->[ca=>0]"), "@$$/a08/b0>>=[ca=>1]", "*$$/a08/b0", "[ca=>1]", t("rec", "C__")),
                tc("M09", "Compute field from existing", s("$$/a09/b0->[ca=>0]"), "@$$/a09/b0>>=[ca=>+1]", "*$$/a09/b0", "[ca=>1]", t("rec", "C__")),
                tc("M10", "Field delete via none", s("$$/a10/b0->[ca=>0,cb=>2]"), "@$$/a10/b0>>=[ca=>none]", "*$$/a10/b0", "[cb=>2]", t("rec", "_R_")),
                tc("M11", "Delete last field → empty rec", s("$$/a11/b0->[ca=>0]"), "@$$/a11/b0>>=[ca=>none]", "*$$/a11/b0", "[=>]", t("rec", "_R_")),
                tc("M12a", "ADD: an RHS-only field is added", s("$$/a120/b0->[ca=>0,cc=>3]"), "@$$/a120/b0>>=[ca=>1,cb=>2]", "*$$/a120/b0", "[ca=>1,cb=>2,cc=>3]", t("rec", "C_A")),
                tc("M12b", "MERGE: + adds fields, overlap → Objs", s("$$/a121/b0->[ca=>0,cc=>3]"), "@$$/a121/b0>>=+[ca=>1,cb=>2]", "*$$/a121/b0==[ca=>_,cb=>_,cc=>_]", "[ca=>{0,1},cb=>2,cc=>3]", t("rec", "C_A")),
                tc("M13", "String concat on field", s("$$/a13/b0->[cname=>'Alice']"), "@$$/a13/b0>>=[cname=>+' Specialist']", "*$$/a13/b0", "[cname=>'Alice Specialist']", t("rec", "C__")),
                tc("M14", "ADD: a named sub-rec is received in an empty LHS", s("$$/a14/b0->[=>]"), "@$$/a14/b0>>=[ca=>[cb=>1]]", "*$$/a14/b0", "[ca=>[cb=>1]]", t("rec", "__A")),
                tc("M15a", "ADD: a field named in a sub-rec is added", s("$$/a150/b0->[ca=>[cc=>2]]"), "@$$/a150/b0>>=[ca=>[cb=>1]]", "*$$/a150/b0/ca", "[cb=>1,cc=>2]", t("rec", "__A")),
                tc("M15b", "Merge sub-rec (+ prefix)", s("$$/a151/b0->[ca=>[cc=>2]]"), "@$$/a151/b0>>=[ca=>+[cb=>1]]", "*$$/a151/b0/ca==[cb=>_,cc=>_]", "[cb=>1,cc=>2]", t("rec", "__A")),
                tc("M16", "Deep compute on nested leaf", s("$$/a16/b0->[ca=>[cb=>0]]"), "@$$/a16/b0>>=[ca=>[cb=>+1]]", "*$$/a16/b0/ca", "[cb=>1]", t("rec", "C__")),
                tc("M17", "+ on sub-rec: overlap → Objs", s("$$/a17/b0->[ca=>[cb=>0,cc=>2]]"), "@$$/a17/b0>>=[ca=>+[cb=>+1]]", "*$$/a17/b0/ca==[cb=>_,cc=>_]", "[cb=>{0,plus(1)},cc=>2]", t("rec", "C_A")),
                tc("M18", "Deep field delete", s("$$/a18/b0->[ca=>[cb=>0,cc=>2]]"), "@$$/a18/b0>>=[ca=>[cb=>none]]", "*$$/a18/b0/ca", "[cc=>2]", t("rec", "_R_")),
                tc("M19", "Self-ref compute on rec field", s("$$/a19/b0->[cname=>'Bob',ctitle=>'Designer']"), "@$$/a19/b0 >>= [cname=>-<[_, ' the ', *$$/a19/b0/ctitle]._/sum()\\_>-]", "*$$/a19/b0==[cname=>_]", "[cname=>'Bob the Designer']", t("rec", "C__"))
        );
    }

    // ── Nested Field (M20–M27) ──

    static Stream<UpdateTestCase> provideNestedFieldCases() {
        return Stream.of(
                tc("M20", "Overwrite nested field mono", s("$$/a20/b0->[ca=>1]"), "@$$/a20/b0/ca>>=2", "*$$/a20/b0/ca", "2", t("nested", "C__")),
                tc("M21", "Compute nested field mono", s("$$/a21/b0->[ca=>41]"), "@$$/a21/b0/ca>>=+1", "*$$/a21/b0/ca", "42", t("nested", "C__")),
                tc("M22", "Complex expr on nested field", s("$$/a22/b0->[ca=>10]"), "@$$/a22/b0/ca >>= (+ 12 * 2)", "*$$/a22/b0/ca", "44", t("nested", "C__")),
                tc("M23", "Delete nested field via noobj", s("$$/a23/b0->[ca=>1,cb=>2]"), "@$$/a23/b0/ca>>=noobj", "*$$/a23/b0==[cb=>_]", "[cb=>2]", t("nested", "_R_")),
                tc("M24", "ADD: a field named on a sub-rec via its path", s("$$/a24/b0->[ca=>[cb=>0]]"), "@$$/a24/b0/ca>>=[cc=>1]", "*$$/a24/b0/ca", "[cb=>0,cc=>1]", t("nested", "__A")),
                tc("M25", "Merge sub-rec via path (+ prefix)", s("$$/a25/b0->[ca=>[cb=>0]]"), "@$$/a25/b0/ca>>=+[cc=>1]", "*$$/a25/b0/ca==[cb=>_,cc=>_]", "[cb=>0,cc=>1]", t("nested", "__A")),
                tc("M26", "ADD: a field named on a deep sub-rec", s("$$/a26/b0->[ca=>[cb=>[cc=>0]]]"), "@$$/a26/b0/ca/cb>>=[cd=>1]", "*$$/a26/b0/ca/cb", "[cc=>0,cd=>1]", t("nested", "__A")),
                tc("M27", "Deep field compute (3 levels)", s("$$/a27/b0->[ca=>[cb=>41]]"), "@$$/a27/b0/ca/cb>>=+1", "*$$/a27/b0/ca/cb", "42", t("nested", "C__"))
        );
    }

    // ── Wildcard (M28–M31) ──

    static Stream<UpdateTestCase> provideWildcardCases() {
        return Stream.of(
                tc("M28", "Bulk rec write to wildcard", s("$$/a28/b1->[cname=>'Alice',ccount=>0]", "$$/a28/b2->[cname=>'Bob',ccount=>0]"), "@<$$/a28/+> >>= [cname=>'Mickey']", "*<$$/a28/+/cname>", "{2}'Mickey'", t("wildcard", "C__")),
                tc("M29", "Bulk toggle boolean", s("$$/a29/b1->[cactive=>true]", "$$/a29/b2->[cactive=>false]"), "@<$$/a29/+> >>= [cactive=>not(_)]", "*<$$/a29/+/cactive>", "{false,true}", t("wildcard", "C__")),
                tc("M30", "Bulk compute on counter", s("$$/a30/b1->[ccnt=>0]", "$$/a30/b2->[ccnt=>5]"), "@<$$/a30/+> >>= [ccnt=>+1]", "*<$$/a30/+/ccnt>", "{1,6}", t("wildcard", "C__")),
                tc("M50", "Bulk update across a branch set, each match at its own arm's address", s("$$/a50/b1->[ccnt=>0]", "$$/a51/b2->[ccnt=>5]"), "@<$$/{a50,a51}/+> >>= [ccnt=>+1]", "*<$$/{a50,a51}/+/ccnt>", "{1,6}", t("wildcard", "C__")),
                tc("M31", "Bulk self-ref string compute", s("$$/a31/b1->[cname=>'Acme Corp',ccity=>'NYC']", "$$/a31/b2->[cname=>'Globex Inc',ccity=>'LA']"), "@<$$/a31/+> >>= (-<[cname=>-<[>>cname,' ',>>ccity]._/sum()\\_>-,ccity => >>ccity])", "*<$$/a31/+/cname>", "{'Acme Corp NYC','Globex Inc LA'}", t("wildcard", "C__"))
        );
    }

    // ── CrossRef (M32–M34) ──

    static Stream<UpdateTestCase> provideCrossRefCases() {
        return Stream.of(
                tc("M32", ">>= through cross-ref overwrites ref field", s("$$/a32/b0->[cref=>!*$$/a32y/b0]", "$$/a32y/b0->[cname=>'Old']"), "@$$/a32/b0/cref>>=[cname=>'New']", "*$$/a32/b0/cref/cname", "'New'", t("crossref", "C__")),
                tc("M33", "Write !* cross-ref as field value", s("$$/a33x/b0->[ca=>0]", "$$/a33y/b0->[cz=>1]"), "@$$/a33x/b0>>=[ca=>!*$$/a33y/b0]", "*$$/a33x/b0/ca", "[cz=>1]", t("crossref", "C_A")),
                tc("M34", "Cross-ref field replace + deref", s("$$/a34x/b0->[ca=>1]", "$$/a34y/b0->[cb=>2]"), "@$$/a34x/b0>>=[ca=>!*$$/a34y/b0]", "*$$/a34x/b0/ca/cb", "2", t("crossref", "C_A"))
        );
    }

    // ── Delete (M35–M39) ──

    static Stream<UpdateTestCase> provideDeleteCases() {
        return Stream.of(
                tc("M35", "Delete mono via noobj", s("$$/a35->42"), "@$$/a35>>=noobj", "*$$/a35", "noobj", t("delete", "_R_")),
                tc("M36", "Delete empty location (no-op)", null, "@$$/a36>>=noobj", "*$$/a36", "noobj", t("delete", "_R_")),
                tc("M37", "Delete entire rec via noobj", s("$$/a37/b0->[ca=>1,cb=>2]"), "@$$/a37/b0>>=noobj", "*$$/a37/b0", "noobj", t("delete", "_R_")),
                tc("M38", "Bulk delete via wildcard noobj", s("$$/a38/b1->1", "$$/a38/b2->2", "$$/a38/b3->3"), "@<$$/a38/+> >>= noobj", "*<$$/a38/+>", "noobj", t("delete", "_R_")),
                tc("M39", "Delete nested field (parent persists)", s("$$/a39/b0->[ca=>1,cb=>2]"), "@$$/a39/b0/ca>>=noobj", "*$$/a39/b0", "[cb=>2]", t("delete", "_R_"))
        );
    }

    // ── Edge Cases (M40–M49) ──

    static Stream<UpdateTestCase> provideEdgeCases() {
        return Stream.of(
                tc("M40", "SELECT: overlapping sub-rec fields merge", s("$$/a40/b0->[ca=>[cb=>0,cc=>2]]"), "@$$/a40/b0>>=[ca=>[cb=>1]]", "*$$/a40/b0/ca==[cb=>_,cc=>_]", "[cb=>1,cc=>2]", t("edge", "C__")),
                tc("M41", "SELECT: empty sub-rec RHS → no-op", s("$$/a41/b0->[ca=>[cb=>1]]"), "@$$/a41/b0>>=[ca=>[=>]]", "*$$/a41/b0/ca", "[cb=>1]", t("edge", "___")),
                tc("M42", "Mono replaces sub-rec via field path", s("$$/a42/b0->[ca=>[cb=>0]]"), "@$$/a42/b0/ca>>=42", "*$$/a42/b0/ca", "42", t("edge", "C__")),
                tc("M43", "+ merge same-key: should be Objs NOT compute", s("$$/a43/b0->[ca=>0]"), "@$$/a43/b0>>=+[ca=>1]", "*$$/a43/b0", "[ca=>{0,1}]", t("edge", "C__")),
                tc("M44", "+ merge same-key diff-type → Objs", s("$$/a44/b0->[ca=>0]"), "@$$/a44/b0>>=+[ca=>+1]", "*$$/a44/b0", "[ca=>{0,plus(1)}]", t("edge", "C__")),
                tc("M44b", "+ merge: 1+2→3 is BUG, should be {1,2}", s("$$/a441/b0->[ca=>1]"), "@$$/a441/b0>>=+[ca=>2]", "*$$/a441/b0", "[ca=>{1,2}]", t("edge", "C__")),
                tc("M44c", "+ merge no overlap (pure field-add)", s("$$/a442/b0->[cb=>2]"), "@$$/a442/b0>>=+[ca=>1]", "*$$/a442/b0==[ca=>_,cb=>_]", "[ca=>1,cb=>2]", t("edge", "__A")),
                tc("M45", ">>= rec overwrites mono", s("$$/a45->42"), "@$$/a45>>=[ca=>1]", "*$$/a45", "[ca=>1]", t("edge", "C__")),
                tc("M46", ">>= mono overwrites rec", s("$$/a46/b0->[ca=>0]"), "@$$/a46/b0>>=1", "*$$/a46/b0", "1", t("edge", "C__")),
                tc("M47", "Deep compute via field path (like M16)", s("$$/a47/b0->[ca=>[cb=>0]]"), "@$$/a47/b0/ca>>=[cb=>+1]", "*$$/a47/b0/ca", "[cb=>1]", t("edge", "C__")),
                tc("M48", "Double-nested +: outer + creates Objs", s("$$/a48/b0->[ca=>[cb=>0,cc=>2]]"), "@$$/a48/b0>>=+[ca=>+[cb=>+1]]", "*$$/a48/b0/ca", "{[cb=>0,cc=>2],plus([cb=>plus(1)])}", t("edge", "C_A")),
                tc("M49", "Muted write (*x, no @) no persist", s("$$/a49->42"), "*$$/a49>>=1", "*$$/a49", "42", t("edge", "___"))
        );
    }

    // ── harness helpers ──

    static UpdateTestCase tc(String id, String desc, String[] seed, String upd, String read, String exp, String[] tags) {
        return new UpdateTestCase(id, desc, seed, upd, read, exp, tags);
    }

    static String[] s(String... e) {
        return e;
    }

    static String[] t(String... t) {
        return t;
    }

    // ========================================

    @TestCategory.Update
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("provideAllUpdateWriteCases")
    public void testUpdateWrite(final UpdateTestCase tc) {
        try {
            if (tc.seed() != null)
                for (final String expr : tc.seed()) {
                    final Obj r = ObjmtronSerializer.parse(make(expr)).apply();
                    if (r.isFail() && expectWriteRejection(r)) return;
                }
            final Obj up = ObjmtronSerializer.parse(make(tc.update())).apply();
            if (up.isFail() && expectWriteRejection(up)) return;
            if (this.sleepBetweenReads > 0) CommonUtil.sleepThread(this.sleepBetweenReads);
            final Obj rd = ObjmtronSerializer.parse(make(tc.read())).apply();
            final Obj ex = ObjmtronSerializer.parse(make(tc.expected())).apply();
            assertEquals(ex, rd.selfVID(null),
                    tc.id() + ": " + tc.description() +
                            "\n\tupdate: " + make(tc.update()) +
                            "\n\tread:   " + make(tc.read()));
        } finally {
            Machine.current().memory().write(make(cleanupExpr()), noobj());
        }
    }


    /**
     * A SPACE ROUTES A VID THROUGH ITS {@code route} TABLE — a server's {@code [/ => <fs:/home/user>, /mcp =>
     * mcp_mtron]}, a space's scheme mapping. The table is read in rec order, and several keys can match one vid:
     * {@code /} matches everything, {@code /mcp} matches {@code /mcp/…}.
     * <p>
     * THE MOST SPECIFIC MATCH MUST WIN: routing is a longest-key match, not "whichever the rec happened to iterate
     * first", or a catch-all registered before a specific route silently swallows it.
     */
    @Test
    void testTheMostSpecificRouteWinsRegardlessOfInsertionOrder() {
        final Map<Uri, Obj> routes = new LinkedHashMap<>();
        routes.put(uri("/"), uri("/srv/root"));     // the catch-all, registered FIRST -- the usual layout
        routes.put(uri("/mcp"), uri("/srv/mcp"));

        assertEquals(uri("/srv/mcp/q").uriValue(), Space.Helper.routeFromSpace(f("/mcp/q"), routes),
                "/mcp is more specific than / and must win over insertion order");
        assertEquals(uri("/srv/root/x/y").uriValue(), Space.Helper.routeFromSpace(f("/x/y"), routes),
                "the catch-all still serves what only it matches");
    }

    /**
     * THE WAY BACK: {@code routeToSpace} maps a vid that already lives under a route's TARGET back to the space-relative
     * address, so a write through a routed space is received where the route says it should. Two things must hold.
     */
    @Test
    void testTheMostSpecificTargetWinsForWrites() {
        final Map<Uri, Obj> routes = new LinkedHashMap<>();
        routes.put(uri("/a"), uri("/srv"));       // the general target, registered FIRST
        routes.put(uri("/b"), uri("/srv/mcp"));   // the specific one, which owns /srv/mcp/...
        assertEquals(uri("/b/q").uriValue(), Space.Helper.routeToSpace(f("/srv/mcp/q"), routes),
                "/srv/mcp is the longer target and must own /srv/mcp/q, whatever the rec order");
    }

    @Test
    void testATargetMatchesBySegmentNotByText() {
        final Map<Uri, Obj> routes = new LinkedHashMap<>();
        routes.put(uri("/mcp"), uri("/srv/mcp"));     // the text-prefix match, registered FIRST
        routes.put(uri("/files"), uri("/srv"));
        // /srv/mcp-api STARTS WITH /srv/mcp as text but is not UNDER it as an address
        assertEquals(uri("/files/mcp-api/x").uriValue(), Space.Helper.routeToSpace(f("/srv/mcp-api/x"), routes),
                "a target is an address, not a text prefix");
    }
}
