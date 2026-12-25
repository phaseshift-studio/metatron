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

package studio.phaseshift.metatron.isa.m.db.vec;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.vec.vecInstSet.VEC_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractDataPathTest;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SchemaSpaceTestContract;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.vec.space.VectorDBClient;
import studio.phaseshift.metatron.isa.m.db.vec.space.vecSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/**
 * Abstract base test suite for {@link vecSpace}.
 * <p>
 * Tests follow the {@code @ParameterizedTest + @CsvSource} convention
 * using mtron expressions and
 * {@link AbstractMetatronTest#checkCodeParseApply}.
 * Seed data is declared via {@link TestData @TestData} annotations.
 * <p>
 * ChromaDB keeps each document as its serialized text beside its vector, and a collection names a document by its path
 * below the collection, so Space.Helper derives a document's parts, the levels between documents and the partial
 * writes from the documents stored: the inherited space tests run in full, the shared contract's open-ruling rows aside.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractVecSpaceTest extends AbstractDataPathTest implements SchemaSpaceTestContract {

    protected static final fURI SPACE_VID = f("::mem/space/vctr/test");
    protected static final String COLL = "test";
    protected static VectorDBClient staticClient;

    public AbstractVecSpaceTest() {
        super(f("vctr:" + COLL + "/r"), spaceSupplier());
    }

    // ---- mtron $$ substitution for inherited parameterized tests ----

    @Override
    public fURI getTestDataUriPrefix() {
        return f("vctr:" + COLL + "/");
    }

    private static Supplier<Space> spaceSupplier() {
        return () -> {
            if (staticClient == null) throw new IllegalStateException("staticClient not initialized.");
            return vecSpace.of(
                    staticClient,
                    rec(
                                    uri(PATTERN), uri("vctr:#"),
                                    uri(HOST), uri("http://chromadb:8000/api/v2"),
                                    uri(QPROC), lst(QCollection.embedQ()),
                                    uri(DRIVER), uri("studio.phaseshift.metatron.isa.m.db.vec.space.ChromaV2Client"),
                                    uri(ROUTE), rec(uri("vctr:"), uri("")),
                                    uri(CONFIG), rec(uri(EMBED), rec(uri("#"), lst(real(0.1), real(2.3)))))
                            .jvm(),
                    SPACE_VID);
        };
    }

    // =========================================================================
    //  Lifecycle
    // =========================================================================

    @BeforeAll
    public static void setupInstSet() throws Exception {
        InstSet.importInstSet(VEC_ISA_TID);
    }

    /**
     * every case starts on an empty store, and a cleanup the server refuses fails the case with the server's answer: a
     * case run past a failed cleanup would read the collections the case before it left
     */
    @BeforeEach
    public void clearDatabase() throws Exception {
        for (final VectorDBClient.CollectionData c : staticClient.listCollections()) {
            staticClient.deleteCollection(c.name());
        }
    }

    /**
     * ?INCRQ ATTACHES THE ID IT GENERATED BY selfVID (QCollection.stamped; Marko, 2026-12-23): a rec given
     * {@code <vctr:pile?incrq>} is then the document's, read back at its own vid ($vid), and a value written there by
     * {@code ->} is answered by a copy at the document's address, so a literal a code writes once per run is answered each
     * run at its own document. A write its documents' declared type refuses ({@code vctr:pile/+?typeq}, an open count of
     * them, so the type is what refuses) answers its fail, never an address that holds nothing, and a rec given the
     * address it was refused at names nothing: ?incrq must never be given back on a vid (Marko, 2026-12-24). The last
     * row declares the type in its first column, before the rec is parsed: a rec given a vid is written as it is parsed. Each row is {@code how the document is created % a code, $vid the created obj's vid % its answer}.
     */
    @Training.SkipTraining(
            reason =
                    "the first column creates a document and the second is a code checked after it, so neither column evaluates to the other")
    @ParameterizedTest
    @CsvSource(value = {
            "[metal=>'zinc']@<vctr:pile?incrq>   % *$vid>>metal                                                       % \"zinc\"",
            "vctr:pile?incrq -> [metal=>'zinc']  % *$vid>>metal                                                       % \"zinc\"",
            "vctr:pile?incrq -> [metal=>'zinc']  % {1,2}.map(vctr:pile?incrq -> [metal=>'tin']).vid().dedup().count() % 2",
            "vctr:pile?incrq -> [metal=>'zinc']  % vctr:pile/+?typeq -> rec{*}::T[?[metal=>str::T]]; vctr:pile?incrq -> [metal=>3] % <ERROR>",
            "vctr:pile?incrq -> [metal=>'zinc']; vctr:pile/+?typeq -> rec{*}::T[?[metal=>str::T]]  % [metal=>3]@<vctr:pile?incrq> % [metal=>3]",
    }, delimiter = '%')
    public void testIncrQAttachesItsIdToTheObjGivenIt(final String created, final String code, final String expected) {
        this.space.addQ(QCollection.incrQ());
        final Obj document = ObjmtronSerializer.parse(created).apply();
        AbstractMetatronTest.checkCodeParseApply(LOG, code.replace("$vid", String.valueOf(document.vid())), expected);
    }

    // =========================================================================
    //  A collection reads as data, its type at its ?typeq (SchemaSpaceTestContract)
    // =========================================================================

    @Override
    @ParameterizedTest
    @TestData({"<vctr:test/a> -> [name=>\"Alice\",age=>30]", "<vctr:test/b> -> [name=>\"Bob\",age=>40]"})
    @CsvSource(
            value = {
                // a collection reads as data and its type is at its ?typeq (SchemaSpaceTestContract): entry rows alone
                "*<vctr:test/+>.take(1)  % entry % evaluation",
                "*<vctr:test/+>.take(2)  % entry % evaluation",
            },
            delimiter = '%')
    public void testDataPathSegmentTypes(final String code, final String segmentType, final String answer) {
        super.testDataPathSegmentTypes(code, segmentType, answer);
    }

    /**
     * A COLLECTION READS AS DATA (SchemaSpace.Helper, Marko 2026-12-06: "the address will now be
     * /usr/dr/message?typeq"; 2026-12-08: a vector collection reads as its documents): {@code *vctr:pile} is the
     * documents below it, never its type, which is at its {@code ?typeq}, named by the collection's address (Marko,
     * 2026-12-25), the union of the type inferred from the documents that are recs and the types of those that are not
     * (Marko, 2026-12-24). A type written to the collection's path, the idiom the ?typeq replaced, is refused, the refusal
     * naming the ?typeq.
     */
    @Test
    public void testACollectionReadsAsDataAndItsTypeIsAtItsTypeq() throws Exception {
        // pile holds two recs, a document that is no rec, and a rec below a record's level; coil holds one rec
        AbstractMetatronTest.checkCodeParseApply(
                LOG, "<vctr:pile/volta> -> [metal=>'zinc',volts=>1.1]", "[metal=>'zinc',volts=>1.1]");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:pile/daniell> -> [metal=>'copper']", "[metal=>'copper']");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:pile/count> -> 2", "2");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:pile/spare/volta> -> [glass=>true]", "[glass=>true]");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:coil/volta> -> [turns=>40]", "[turns=>40]");
        // the documents, never a type, and a wildcard collection reads every collection's
        AbstractMetatronTest.checkCodeParseApply(
                LOG,
                "*<vctr:pile>",
                "[volta=>[metal=>'zinc',volts=>1.1],daniell=>[metal=>'copper'],count=>2,spare=>[volta=>[glass=>true]]]");
        final Obj collections = Machine.read(f("vctr:+"));
        assertTrue(collections.stream().noneMatch(Obj::isType), "no collection reads as its type: " + collections);
        AbstractMetatronTest.checkCodeParseApply(LOG, "*<vctr:+>.count()", "2");
        AbstractMetatronTest.checkCodeParseApply(LOG, "*<vctr:+/volta>", "{[metal=>'zinc',volts=>1.1],[turns=>40]}");
        // the type at the ?typeq: a union of the records' type, inferred from the documents that are recs, and int, the
        // 2's, read as its members, its records the level below, and named by pile's address
        final List<Obj> members = Machine.read(f("vctr:pile").addQ(QCollection.TYPEQ)).stream().toList();
        assertEquals(Set.of(REC_TID, INT_TID), Set.copyOf(members.stream().map(member -> member.tid().basePath()).toList()),
                "pile's ?typeq is the union of its records' type and int: " + members);
        assertEquals(Set.of(cInt.of(2L, 2L)), Set.copyOf(members.stream().map(member -> member.tid().s()).toList()),
                "its records are the level below the collection: " + members);
        final Type pile = SchemaSpace.Helper.type((SchemaSpace) this.space, "pile");
        assertEquals(f("vctr:pile"), pile.vid(), "pile's type is named by its address");
        assertTrue(Machine.read(f("vctr:pile/daniell")).test(pile), "a stored document is its collection's type");
        // every record holds a str metal, and only some a volts: the 2 adds no field, and the rec below a record's
        // level is no record, so neither makes metal optional
        assertEquals(
                List.of("[metal=>'lead']"),
                this.admitted("pile", "[metal=>'lead']", "[volts=>1.5]", "[metal=>3]"),
                "pile admits a str metal, volts optional");
        // a record written once the type is held widens it (cells, an int one record holds), and a rec written below a
        // record's level does not (metal stays required)
        AbstractMetatronTest.checkCodeParseApply(
                LOG, "<vctr:pile/leclanche> -> [metal=>'zinc',cells=>6]", "[metal=>'zinc',cells=>6]");
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:pile/spare/daniell> -> [jar=>'clay']", "[jar=>'clay']");
        assertEquals(
                List.of("[metal=>'lead',cells=>2]"),
                this.admitted("pile", "[metal=>'lead',cells=>2]", "[metal=>'lead',cells=>'six']", "[volts=>1.5]"),
                "pile admits an int cells, and still requires metal");
        // jar, seeded past the space, is inferred by the same rule from what it stores, at its first ?typeq read
        staticClient.upsert(
                staticClient.createCollection("jar").id(),
                f("jar"),
                new VectorDBClient.EntityData(
                        f("a"),
                        ObjmtronSerializer.parse("[metal=>'zinc',volts=>1.1]").apply(),
                        rec0(),
                        null),
                new VectorDBClient.EntityData(
                        f("b"), ObjmtronSerializer.parse("[metal=>'copper']").apply(), rec0(), null),
                new VectorDBClient.EntityData(
                        f("c"), ObjmtronSerializer.parse("2").apply(), rec0(), null),
                new VectorDBClient.EntityData(
                        f("d/e"), ObjmtronSerializer.parse("[glass=>true]").apply(), rec0(), null));
        assertEquals(
                List.of("[metal=>'lead']"),
                this.admitted("jar", "[metal=>'lead']", "[volts=>1.5]", "[metal=>3]"),
                "jar admits a str metal, volts optional");
        // a write that fails on its embedding declares nothing, and one that carries its embedding admits its document,
        // never the obj and embed it was written in
        AbstractMetatronTest.checkCodeParseApply(LOG, "<vctr:tin/a> -> [obj=>[metal=>'tin'],embed=>[1,2]]", "<ERROR>");
        AbstractMetatronTest.checkCodeParseApply(
                LOG,
                "<vctr:tin/b> -> [obj=>[alloy=>'bronze'],embed=>[0.5,0.25]]",
                "[obj=>[alloy=>'bronze'],embed=>[0.5,0.25]]");
        assertEquals(
                List.of("[alloy=>'brass']"),
                this.admitted("tin", "[metal=>'tin']", "[alloy=>'brass']"),
                "tin's type is its one stored document's");
        // a type at a collection's path, a wildcard collection's too, is refused, naming its ?typeq
        final String atPile = refusalOf(f("vctr:pile"), "rec::T[?[metal=>str::T]]@cell");
        assertTrue(atPile.contains("vctr:pile?typeq"), "refused, naming pile's ?typeq: " + atPile);
        final String atEvery = refusalOf(f("vctr:+"), "rec::T[?[metal=>str::T]]@cell");
        assertTrue(atEvery.contains("vctr:+?typeq"), "refused, naming the wildcard's ?typeq: " + atEvery);
        // a collection deleted past the space keeps the type its ?typeq declares, as a table's and a document
        // collection's do: the typeq holds it, not the store
        staticClient.deleteCollection("pile");
        final Type kept = SchemaSpace.Helper.type((SchemaSpace) this.space, "pile");
        assertEquals(f("vctr:pile"), kept.vid(), "pile's ?typeq keeps its type once pile is deleted: " + kept);
    }

    /**
     * what writing a type at an address answers: the fail's text, or the refusal's message
     */
    private static String refusalOf(final fURI address, final String type) {
        try {
            final Obj written = Machine.write(address, ObjmtronSerializer.parse(type));
            return written.isFail() ? written.toString() : "accepted: " + written;
        } catch (final MTronException e) {
            return e.getMessage();
        }
    }

    /**
     * the records the type a collection's ?typeq holds now admits, as written: the unit of its {2}T{*} declaration, as
     * AbstractTbleSpaceTest reads a table's
     */
    private List<String> admitted(final String collection, final String... records) {
        final Type type = SchemaSpace.Helper.type((SchemaSpace) this.space, collection);
        return Stream.of(records)
                .filter(record -> ObjmtronSerializer.parse(record).apply().test(type))
                .toList();
    }

    /**
     * A SPACE MOUNTS ONE ?typeq (SchemaSpace.Helper.mount): the space under test, whose config lists embedq alone,
     * gains one, and a space whose config lists its own keeps that one, with no second whose guard would run beside it
     * on every write.
     */
    @Test
    public void testASpaceMountsOneTypeqAndKeepsTheOneItDeclares() {
        assertEquals(1L, typeqs(this.space), "the space under test mounts one typeq: " + this.space.qs());
        final vecSpace kept = vecSpace.of(
                staticClient,
                rec(
                                uri(PATTERN), uri("kept:#"),
                                uri(HOST), uri("http://chromadb:8000/api/v2"),
                                uri(QPROC), lst(QCollection.embedQ(), QCollection.typeQ()),
                                uri(DRIVER), uri("studio.phaseshift.metatron.isa.m.db.vec.space.ChromaV2Client"),
                                uri(ROUTE), rec(uri("kept:"), uri("")))
                        .jvm(),
                f("::mem/space/vctr/kept"));
        try {
            assertEquals(1L, typeqs(kept), "a declared typeq is kept, and no second one mounted: " + kept.qs());
        } finally {
            Machine.current().memory().removeSpace(kept.vid());
            kept.close();
        }
    }

    private static long typeqs(final Space space) {
        return space.qs().lstValue().stream()
                .filter(q -> q instanceof QProc proc && proc.pattern().equals(QCollection.TYPEQ_PATTERN))
                .count();
    }

    /**
     * A BRANCH ?typeq READ OF A PATH-MOUNTED SPACE LISTS ITS COLLECTIONS' TYPES, keyed by collection: the read of /vec/
     * names no collection, so it infers every collection the store holds first, one seeded past the space included.
     */
    @Test
    public void testABranchTypeqReadOfAPathMountedSpaceListsItsCollectionsTypes() throws Exception {
        final vecSpace mounted = vecSpace.of(
                staticClient,
                rec(
                                uri(PATTERN), uri("/vec/#"),
                                uri(HOST), uri("http://chromadb:8000/api/v2"),
                                uri(QPROC), lst(QCollection.embedQ()),
                                uri(DRIVER), uri("studio.phaseshift.metatron.isa.m.db.vec.space.ChromaV2Client"),
                                uri(ROUTE), rec(uri("/vec"), uri("")))
                        .jvm(),
                f("::mem/space/vctr/mounted"));
        try {
            staticClient.upsert(
                    staticClient.createCollection("fen").id(),
                    f("fen"),
                    new VectorDBClient.EntityData(
                            f("a"), ObjmtronSerializer.parse("[name=>'ratty']").apply(), rec0(), null));
            final Map<fURI, Obj> listed = new LinkedHashMap<>();
            Machine.read(f("/vec/").addQ(QCollection.TYPEQ)).stream()
                    .forEach(arrow -> listed.put(
                            arrow.asRel().first().uriValue(), arrow.asRel().second()));
            assertTrue(listed.containsKey(f("fen")), "fen is listed: " + listed);
            assertEquals(f("/vec/fen"), listed.get(f("fen")).vid(), "fen's type, named by the collection's address: " + listed);
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    @Override
    public fURI schemaCollection(final String name) {
        return f("vctr:" + name);
    }

    @Override
    public Space mountRoutedFromRoot(final String pattern, final Obj schema) {
        return vecSpace.of(
                staticClient,
                SchemaSpaceTestContract.withSchema(rec(
                                uri(PATTERN), uri(pattern),
                                uri(HOST), uri("http://chromadb:8000/api/v2"),
                                uri(QPROC), lst(QCollection.embedQ()),
                                uri(DRIVER), uri("studio.phaseshift.metatron.isa.m.db.vec.space.ChromaV2Client"),
                                uri(ROUTE), rec(uri("/"), uri("")),
                                uri(CONFIG), rec(uri(EMBED), rec(uri("#"), lst(real(0.1), real(2.3)))))
                        .jvm(), schema),
                f("::mem/space/vctr/rooted"));
    }

    @Override
    public void seedCollection(final String name, final List<Rec> records) {
        if (records.isEmpty()) return;
        try {
            staticClient.upsert(
                    staticClient.createCollection(name).id(),
                    f(name),
                    IntStream.range(0, records.size())
                            .mapToObj(i -> new VectorDBClient.EntityData(
                                    f(String.valueOf(i + 1)), records.get(i), rec0(), null))
                            .toArray(VectorDBClient.EntityData[]::new));
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    @Override
    public void dropDeducedCollection(final String collectionName) {
        try {
            if (staticClient.listCollections().stream().anyMatch(c -> collectionName.equals(c.name())))
                staticClient.deleteCollection(collectionName);
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    // =========================================================================
    //  Core vecSpace tests — mInstSetTest style
    // =========================================================================

    @ParameterizedTest
    @TestData({
        "<vctr:test/a> -> 345",
        "<vctr:test/b> -> \"hello\"",
        "<vctr:test/c> -> 3.1400",
        "<vctr:test/rec1> -> [name=>\"Alice\",age=>30]"
    })
    @CsvSource(
            value = {
                // scalar read-back (type preserved via ObjmtronSerializer)
                "*<vctr:test/a>                             % 345",
                "*<vctr:test/b>                             % \"hello\"",
                "*<vctr:test/c>                             % 3.1400",
                // rec read-back
                "*<vctr:test/rec1>                          % [name=>\"Alice\",age=>30]",
                // rec field navigation
                "*<vctr:test/rec1/name>                     % \"Alice\"",
                "*<vctr:test/rec1/age>                      % 30",
                // wildcard listing
                "*<vctr:test/+>.count()                     % 4",
                // embedding virtual field (384-d from TestEmbeddingFunction)
                "*<vctr:test/a?embedq>.>-.>-.count()          % 2",
                // non-existent
                "*<vctr:test/noSuch>                        % noobj",
                "*<vctr:nosuch/x>                           % noobj",
            },
            delimiter = '%')
    public void testVecRead(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({
        "<vctr:test/given> -> [obj=>\"spark\",embed=>[0.25,0.75]]",
        "<vctr:test/noted> -> [obj=>\"coil\",embed=>[0.5,0.25],meta=>[inventor=>\"nikola\"]]",
        "<vctr:test/made> -> \"arc\""
    })
    @CsvSource(
            value = {
                // a write that carries its embedding stores its obj with that embedding, not the collection's
                "*<vctr:test/given>                     % \"spark\"",
                "*<vctr:test/given?embedq>              % [0.25,0.75]",
                // ... and a write that carries metadata is stored too (a vecSpace read answers no metadata:
                // testUpsertKeepsMetadata reads it back through the client)
                "*<vctr:test/noted>                     % \"coil\"",
                "*<vctr:test/noted?embedq>              % [0.5,0.25]",
                // a plain write is embedded by the collection's embedding function
                "*<vctr:test/made>                      % \"arc\"",
                "*<vctr:test/made?embedq>.>-.>-.count() % 2",
            },
            delimiter = '%')
    public void testVecEmbedding(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({
        "<vctr:test/m/0/0> -> \"ohm\"",
        "<vctr:test/m/1/0> -> \"volt\"",
        "<vctr:test/s> -> \"watt\"",
        "<vctr:test/s/a> -> \"amp\"",
        "<vctr:test/s/a> -> noobj",
        "<vctr:test/t> -> \"watt\"",
        "<vctr:test/t/a> -> \"amp\"",
        "<vctr:test/t> -> noobj",
        "<vctr:test/s/e> -> [obj=>\"joule\",embed=>[0.5,0.25]]"
    })
    @CsvSource(
            value = {
                // a collection names a document by its path below the collection: keys that end alike are documents
                // apart
                "*<vctr:test/m/0/0>           % \"ohm\"",
                "*<vctr:test/m/1/0>           % \"volt\"",
                "*<vctr:test/m/+/0>.count()   % 2",
                // a delete removes the document its address names, never the one at its entry: s/a went and s stays
                "*<vctr:test/s>               % \"watt\"",
                "*<vctr:test/s/a>             % noobj",
                // ... t went and t/a stays, and t reads as its subtree
                "*<vctr:test/t/a>             % \"amp\"",
                "*<vctr:test/t>               % [a=>\"amp\"]",
                // ?embedq reads a document below an entry by its own name
                "*<vctr:test/s/e?embedq>      % [0.5,0.25]",
            },
            delimiter = '%')
    public void testVecDocumentsNamedByPath(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({"<vctr:volt/a> -> 1", "<vctr:ampere/a> -> 2", "<vctr:ampere/b> -> 3", "<vctr:+/a> -> noobj"})
    @CsvSource(
            value = {
                // a pattern whose collection is a wildcard writes every collection's documents it matches: a noobj
                // deletes each, and a document it does not match stays
                "*<vctr:volt/a>    % noobj",
                "*<vctr:ampere/a>  % noobj",
                "*<vctr:ampere/b>  % 3",
            },
            delimiter = '%')
    public void testVecWildcardCollectionWrites(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @TestData({
        "<vctr:test/m/0/0> -> \"ohm\"",
        "<vctr:test/m/1/0> -> \"volt\"",
        "<vctr:test/m/+/0> -> \"amp\"",
        "<vctr:test/s> -> \"watt\"",
        "<vctr:test/s/a> -> \"joule\"",
        "<vctr:test/s/b/c> -> \"farad\"",
        "<vctr:test/k> -> \"kelvin\"",
        "<vctr:test/s/#> -> noobj"
    })
    @CsvSource(
            value = {
                // a pattern write writes every document it matches
                "*<vctr:test/m/0/0>       % \"amp\"",
                "*<vctr:test/m/1/0>       % \"amp\"",
                // a noobj written to s/# deletes every document it matches: s itself (# matches no segment too) and all
                // below
                "*<vctr:test/s/a>         % noobj",
                "*<vctr:test/s/b/c>       % noobj",
                "*<vctr:test/s>           % noobj",
                "*<vctr:test/k>           % \"kelvin\"",
                // a document needs a name below its collection: a write at the collection itself is refused
                "<vctr:test> -> \"arc\"    % <ERROR>",
            },
            delimiter = '%')
    public void testVecPatternWrites(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    // =========================================================================
    //  VectorDBClient.query() tests
    // =========================================================================

    @Test
    public void testQueryNearestNeighbors() throws Exception {
        final String collName = "querytest";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);

        // Write 5 documents — all get the same constant embedding [0.1, 0.2]
        staticClient.upsert(
                coll.id(),
                f(collName),
                new VectorDBClient.EntityData(f("a"), str("alpha"), rec0(), null),
                new VectorDBClient.EntityData(f("b"), str("beta"), rec0(), null),
                new VectorDBClient.EntityData(f("c"), str("gamma"), rec0(), null),
                new VectorDBClient.EntityData(f("d"), str("delta"), rec0(), null),
                new VectorDBClient.EntityData(f("e"), str("epsilon"), rec0(), null));

        // Bulk query with a single vector
        final Lst queryVec = lst(real(0.1), real(0.2));
        final List<VectorDBClient.GetResult> results = staticClient.query(coll.id(), List.of(queryVec), 3);
        assertEquals(1, results.size(), "one result per query vector");
        final VectorDBClient.GetResult result = results.get(0);

        // nResults should cap return count
        assertEquals(3, result.entities().size(), "nResults should cap returned entities");
        assertEquals(3, result.distances().size(), "distances size should match entities size");

        // All docs share the same embedding → all distances should be ~0
        for (int i = 0; i < result.distances().size(); i++) {
            final float d = result.distances().get(i);
            assertTrue(d >= 0.0f && d < 0.001f, "distance should be near zero for identical vectors, got " + d);
        }

        // Returned ids should be a subset of the written docs
        final Set<String> expectedIds = Set.of("a", "b", "c", "d", "e");
        for (final VectorDBClient.EntityData entity : result.entities()) {
            assertTrue(
                    expectedIds.contains(entity.id().name()),
                    "returned id should be one of the written docs: " + entity.id());
        }
    }

    @Test
    public void testQueryRespectsNResults() throws Exception {
        final String collName = "querylimit";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);

        // Write 10 documents
        for (int i = 0; i < 10; i++) {
            staticClient.upsert(
                    coll.id(),
                    f(collName),
                    new VectorDBClient.EntityData(f(String.valueOf(i)), str("doc" + i), rec0(), null));
        }

        final Lst queryVec = lst(real(0.1), real(0.2));

        // Ask for fewer than exist
        assertEquals(
                1,
                staticClient
                        .query(coll.id(), List.of(queryVec), 1)
                        .get(0)
                        .entities()
                        .size(),
                "nResults=1 should return exactly 1");
        assertEquals(
                5,
                staticClient
                        .query(coll.id(), List.of(queryVec), 5)
                        .get(0)
                        .entities()
                        .size(),
                "nResults=5 should return exactly 5");

        // Ask for more than exist — should return all available
        assertEquals(
                10,
                staticClient
                        .query(coll.id(), List.of(queryVec), 20)
                        .get(0)
                        .entities()
                        .size(),
                "nResults > count should return all available documents");
    }

    @Test
    public void testUpsertKeepsEachEntitysEmbedding() throws Exception {
        final String collName = "keeps";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);

        // one batch: an entity that carries an embedding, and one that carries none
        staticClient.upsert(
                coll.id(),
                f(collName),
                new VectorDBClient.EntityData(f("given"), str("spark"), rec0(), lst(real(0.25), real(0.75))),
                new VectorDBClient.EntityData(f("made"), str("arc"), rec0(), null));

        final List<VectorDBClient.EntityData> read =
                staticClient.get(coll.id(), List.of("given", "made")).entities();
        final VectorDBClient.EntityData given =
                read.stream().filter(e -> e.id().equals(f("given"))).findFirst().orElseThrow();
        final VectorDBClient.EntityData made =
                read.stream().filter(e -> e.id().equals(f("made"))).findFirst().orElseThrow();

        // an entity's own embedding is the one stored
        AbstractMetatronTest.checkEquality(LOG, lst(real(0.25), real(0.75)), given.embedding(), true);
        // the embedding function ([0.1,0.2], stored as 32-bit floats) embeds the entity that carries none
        assertEquals(0.1, made.embedding().lstValue().get(0).asReal().realValue(), 1e-6);
        assertEquals(0.2, made.embedding().lstValue().get(1).asReal().realValue(), 1e-6);
    }

    @Test
    public void testUpsertKeepsMetadata() throws Exception {
        final String collName = "notes";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);

        staticClient.upsert(
                coll.id(),
                f(collName),
                new VectorDBClient.EntityData(
                        f("noted"), str("coil"), rec(uri("inventor"), str("nikola"), uri("year"), str("1891")), null),
                new VectorDBClient.EntityData(f("plain"), str("arc"), rec0(), null));

        final List<VectorDBClient.EntityData> read =
                staticClient.get(coll.id(), List.of("noted", "plain")).entities();
        final VectorDBClient.EntityData noted =
                read.stream().filter(e -> e.id().equals(f("noted"))).findFirst().orElseThrow();
        final VectorDBClient.EntityData plain =
                read.stream().filter(e -> e.id().equals(f("plain"))).findFirst().orElseThrow();

        AbstractMetatronTest.checkEquality(LOG, str("nikola"), noted.metadata().at(uri("inventor")), true);
        AbstractMetatronTest.checkEquality(LOG, str("1891"), noted.metadata().at(uri("year")), true);
        // an entity written without metadata reads none back
        AbstractMetatronTest.checkEquality(LOG, rec0(), plain.metadata(), true);
    }

    @Test
    public void testCountCountsTheCollectionsDocuments() throws Exception {
        final String collName = "census";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);
        assertEquals(0, staticClient.count(coll.id()), "a new collection holds no document");

        staticClient.upsert(
                coll.id(),
                f(collName),
                new VectorDBClient.EntityData(f("volta"), str("pile"), rec0(), null),
                new VectorDBClient.EntityData(f("faraday"), str("cage"), rec0(), null),
                new VectorDBClient.EntityData(f("ampere"), str("law"), rec0(), null));
        assertEquals(3, staticClient.count(coll.id()));

        // an upsert of a stored id replaces its document, and a delete removes one
        staticClient.upsert(
                coll.id(), f(collName), new VectorDBClient.EntityData(f("volta"), str("battery"), rec0(), null));
        staticClient.delete(coll.id(), List.of("ampere"));
        assertEquals(2, staticClient.count(coll.id()));

        // a collection the server does not hold is an error the server names, never a number misread from its answer
        assertThrows(MTronException.class, () -> staticClient.count(f("00000000-0000-0000-0000-000000000000")));
    }

    @Test
    public void testDeleteCollectionRefusesACollectionTheServerDoesNotHold() throws Exception {
        staticClient.createCollection("farad");
        staticClient.deleteCollection("farad");
        assertEquals(
                List.of(),
                staticClient.listCollections().stream()
                        .map(VectorDBClient.CollectionData::name)
                        .toList(),
                "a deleted collection is listed no more, and the store emptied before the case lists none");
        // a delete the server refuses is an error naming the server's answer, never a delete that silently did nothing
        final MTronException refusal = assertThrows(MTronException.class, () -> staticClient.deleteCollection("farad"));
        assertTrue(refusal.getMessage().contains("farad"), "the refusal names the collection: " + refusal.getMessage());
    }

    @Test
    public void testGetResultDistancesEmptyForNonQuery() throws Exception {
        final String collName = "nonquery";
        staticClient.createCollection(collName);
        final VectorDBClient.CollectionData coll = staticClient.getCollection(collName);

        staticClient.upsert(coll.id(), f(collName), new VectorDBClient.EntityData(f("x"), str("test"), rec0(), null));

        // get() should NOT populate distances
        final VectorDBClient.GetResult getResult = staticClient.get(coll.id(), List.of("x"));
        assertTrue(getResult.distances().isEmpty(), "distances should be empty for get() results");

        // getAll() should NOT populate distances
        final VectorDBClient.GetResult allResult = staticClient.getAll(coll.id());
        assertTrue(allResult.distances().isEmpty(), "distances should be empty for getAll() results");
    }
}
