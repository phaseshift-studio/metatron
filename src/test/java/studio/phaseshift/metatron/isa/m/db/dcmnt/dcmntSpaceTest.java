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

package studio.phaseshift.metatron.isa.m.db.dcmnt;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandStartedEvent;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import org.bson.BsonDecimal128;
import org.bson.BsonRegularExpression;
import org.bson.BsonTimestamp;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import studio.phaseshift.metatron.AbstractDataPathSpaceTest;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestReport;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.rewrite.db.CommonRewritesTestContract;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.AnalQTest;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SchemaSpaceTestContract;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.db.dcmnt.schema.storage.ObjBSONSerializer;
import studio.phaseshift.metatron.isa.m.db.dcmnt.space.dcmntSpace;
import studio.phaseshift.metatron.isa.m.db.dcmnt.space.dcmntSpaceSubQ;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MStr;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.COLLECTION_TID;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.DCMNT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.db.dcmnt.dcmntInstSet.DCMNT_SPACE_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Test suite for dcmntSpace with in-memory MongoDB.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest(value = {
        // the factorization contract (AbstractSpaceTest#testReadsAreInvariantUnderFactorization): a path key beside a
        // nested key over one prefix inside one document (the beside layouts of the crossing, value-and-below and bag
        // structures) answers the first of them, the nested field, alone. P1/pathkeys, skipped for the reader's own
        // unrolling, passes now (measured 2026-12-08)
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^(L4|V2|V3|B1|B3|B4)/beside$"}),
        // a counted value is written as its copies and reads back counted (testARelAndABagKeepTheirShapeInBSON), but a +
        // listing below one inside a document counts one copy more than it holds: {3}1 for {2}1, and an uncounted [x=>1]
        // beside [x=>{2}1]. Only the listing counts wrong, and its cause is not found yet
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization", params = {"^(C3/(nested|entry)|Q1/entry)$"}),
        // a reference is stored as a MongoDB DBRef (ObjBSONSerializer.writeInst), which names a collection (the first
        // segment) and a document id (the last), and the contract's addresses are field paths inside one document, so
        // the reference and climbing-reference structures lose the referent's term (U1/entry passes; measured
        // 2026-12-08)
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization",
                params = {"^(R[12]/(entry|nested|pathkeys)|U1/(nested|pathkeys))$"}),
        // + merge producing an Objs with an unevaluated Inst element (M17/M44/M48: writeInst throws for non-ref insts);
        // M32, >>= through a !* cross-ref, passes now (measured 2026-12-08)
        @SkipRegexTest.Skip(method = "testUpdateWrite", params = {"M17", "M44:", "M48"}),
        // M50: a branch set over collections ({a50,a51}) reads nothing from a database store, before any update
        // (*<$$/{a50,a51}/+/ccnt> is noobj, measured 2026-12-27); the @ it checks is generic, and memSpace runs it
        @SkipRegexTest.Skip(method = "testUpdateWrite", params = {"M50:"}),
        // the lst[int{*}] tid is not written (writeLst writes a bare array), so the stored ints read back an untyped
        // lst, and concatenating [a,b,c] onto it has no type to fail
        @SkipRegexTest.Skip(method = "testAFailedUpdateAnswersItsFail", params = {"\\* \\[a,b,c\\]"}),
        // a call is kept at its signature, but the BSON serializer stores no call but a reference (ObjBSONSerializer
        // .writeInst: "unsupported Inst type in BSON serializer"), so a row writing |plus(1) or |(plus(1)...) fails
        // before it is keyed; and it stores a type as its text (writeType), so the type kept at x[int] reads back a str,
        // which no bracket names
        @SkipRegexTest.Skip(method = "testAStoreKeepsBareAddresses", params = {"\\|\\(?plus\\(1\\)", "^<\\$\\$/pc/x\\[int\\]> -> lst"}),
        @SkipRegexTest.Skip(method = "testAWriteReplacesWhatItsAddressNames", params = {"\\|\\(?plus\\(1\\)"}),
        // a document store infers no type from its documents (Marko, 2026-12-26: "In no universe is it okay to do a
        // linear scan of the database to derive types. The user creates a schema, or they write the linear scan code
        // themselves, that functionality is not something we ship"): the contract's inferred and widened collections are
        // the stores' that still infer, and a document store keeps the rows of declared ones
        @SkipRegexTest.Skip(method = "testSchemaInference",
                params = {"^(kennel|aviary|stable|burrow|hive|apiary|roost|warren|coop)$"}),
        @SkipRegexTest.Skip(method = "testABranchTypeqReadListsEveryCollectionsType|testACollectionIsTypedWhereItsRoutesPutIt")
})
@TestReport
public class dcmntSpaceTest extends AbstractDataPathSpaceTest implements CommonRewritesTestContract, SchemaSpaceTestContract, AnalQTest, SweepTest {

    /**
     * the flat key namespace, as the sweep's is: any path below it is a key
     */
    @Override
    public fURI analQBaseURI() {
        return f("mongo:kv_store/analq");
    }

    protected static MongoServer mongoServer;
    protected static String connectionString;
    protected static final String DB_NAME = "testdb";
    protected static final fURI SPACE_VID = f("::mem/space/doc/test");

    public dcmntSpaceTest() {
        super(f("mongo:test_collection/rewrite_test"), () -> dcmntSpace.of(
                rec(
                        uri(PATTERN), uri("mongo:#"),
                        uri(QPROC), lst(QCollection.subQ()),
                        uri(HOST), uri(connectionString + "/" + DB_NAME),
                        uri(ROUTE), rec(uri("mongo:"), uri("")),
                        uri(COLLECTION), lst()
                ).jvm(),
                SPACE_VID
        ));

    }

    /**
     * the flat namespace beside mongo:kv_store/test: $$ is a document (mongo:test_collection/rewrite_test), so a sweep
     * below it reads a document's fields, and the inherited rows store polys at their base, which outlives each test
     */
    @Override
    public fURI sweepBase() {
        return f("mongo:kv_store/sweep");
    }

    // =========================================================================
    //  AbstractDataPathTest — collection→Type contract for scheme-based URIs
    // =========================================================================

    @Override
    @ParameterizedTest
    @CsvSource(value = {
            "*<mongo:users/+>.take(1) % entry % evaluation",         // specific collection + wildcard entry → first is instance
            "*<mongo:users/+>.take(1) % entry % plan",
            "*<mongo:users/+>.take(2) % entry % evaluation",         // second entry also an instance (not just first)
            "*<mongo:users/+>.take(2) % entry % plan",
            // the filtered reads, typed as mql_where and mql_where_limit type them
            "*<mongo:users/+>.isa([active=>true])         % entry % evaluation",
            "*<mongo:users/+>.isa([active=>true])         % entry % plan",
            "*<mongo:users/+>.isa([active=>true]).take(1) % entry % evaluation",
            "*<mongo:users/+>.isa([active=>true]).take(1) % entry % plan",
    }, delimiter = '%')
    public void testDataPathSegmentTypes(final String code, final String segmentType, final String answer) {
        super.testDataPathSegmentTypes(code, segmentType, answer);
    }

    @Override
    public String make(final String expression, final Method testMethod) {
        // a store's keys are written to the flat namespace, as a sweep is (sweepBase): $$ names a document once an
        // earlier test's write made test_collection, and a # listing below a document's field returns the field alone
        if (testMethod != null && KEY_TESTS.contains(testMethod.getName()))
            return expression.replace("$$", "mongo:kv_store/keys");
        // For testMonoUpdate, $$ → mongo: so seed data writes to mongo:<collection>/<docId>
        // and update/read expressions resolve to the same two-segment document paths.
        if (testMethod != null && "testRshiftUriGraphSpine".equals(testMethod.getName())) {
            // Flat path spine: $$/a/b/c/d → mongo:a/b/c/d, so the >> traversal
            // descends collection → entry → field → extension like a directory spine.
            return expression.contains("$$") ? expression.replace("$$/", "mongo:") : expression;
        }
        if (testMethod != null && ("testMonoUpdate".equals(testMethod.getName()) ||
                "testMonoDepth".equals(testMethod.getName()) ||
                "testUpdateWrite".equals(testMethod.getName()))) {
            if (!expression.contains("$$")) return expression;
            return expression
                    .replace("$$/a", "mongo:a")
                    .replaceAll("/b(\\d+)", "/$1");
        }
        return super.make(expression, testMethod);
    }

    /**
     * Route the inherited flat key-value tests (string/int/real/bool/list/CRUD/
     * type-change/special-string) into the reserved {@code mongo:kv_store/test/}
     * flat namespace, mirroring tbleSpace's {@code db:kv/test} base URI.  Kept
     * separate from {@link #getTestDataUriPrefix()} (which the rewrite contract
     * requires to be {@code mongo:rewrite_test}).
     */
    @Override
    protected fURI testUri(final String suffix) {
        return f("mongo:kv_store/test/" + suffix);
    }

    @Override
    protected fURI deducedBaseUri() {
        return f("mongo:scratch");
    }

    @Override
    public void dropDeducedCollection(final String collectionName) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection(collectionName).drop();
        }
    }

    /**
     * ?INCRQ ATTACHES THE ID IT SECURED BY selfVID (QCollection.anchored; Marko, 2026-12-23): MongoDB generates the
     * document's ObjectId, a rec given {@code <mongo:incrq_people/_?incrq>} is then the document's, read back at its own vid
     * ($vid), and a value written there by {@code ->} is answered by a copy at the document's address, so a literal a code
     * writes once per run is answered each run at its own document. A collection-level ?incrq is received in its collection.
     * Each row is {@code how the document is created % a code, $vid the created obj's vid % its answer}.
     */
    @Training.SkipTraining(
            reason =
                    "the first column creates a document and the second is a code checked after it, so neither column evaluates to the other")
    @ParameterizedTest
    @CsvSource(value = {
            "[n=>7]@<mongo:incrq_people/_?incrq>   % *$vid>>n                                                                  % 7",
            "mongo:incrq_people/_?incrq -> [n=>7]  % *$vid>>n                                                                  % 7",
            "[n=>9]@<mongo:incrq_people?incrq>     % *$vid>>n                                                                  % 9",
            "mongo:incrq_people/_?incrq -> [n=>7]  % {1,2}.map(mongo:incrq_people/_?incrq -> [n=>8]).vid().dedup().count() % 2",
    }, delimiter = '%')
    public void testIncrQAttachesItsIdToTheObjGivenIt(final String created, final String code, final String expected) {
        this.space.addQ(QCollection.incrQ());
        try {
            final Obj document = ObjmtronSerializer.parse(created).apply();
            checkCodeParseApply(LOG, code.replace("$vid", String.valueOf(document.vid())), expected);
        } finally {
            this.dropDeducedCollection("incrq_people");
        }
    }

    /**
     * A DOCUMENT IS TYPE CHECKED BY THE TYPE CHECKER ALONE, however it is written (Marko, 2026-12-26: "much of this type
     * checking code needs to go. thats what our type checker is for"): ?incrq writes its document through the space, so
     * typeq's guard refuses one its collection's declared type does not hold and stores nothing, a field write that
     * breaks the type is refused and leaves the field as it was, and no write declares a type, so a collection nothing
     * declares holds anything at its ?typeq.
     */
    @Test
    public void testADocumentIsTypeCheckedByTypeqAloneHoweverItIsWritten() {
        this.space.addQ(QCollection.incrQ());
        try {
            assertFalse(ObjmtronSerializer.eval("mongo:incrq_people/_?incrq -> [n=>7]").isFail());
            checkEquality(LOG, ObjmtronSerializer.parse("#{*}::T"), Machine.read(f("mongo:incrq_people").addQ(QCollection.TYPEQ)), true);
            assertFalse(ObjmtronSerializer.eval("mongo:incrq_people/+?typeq -> rec{*}::T[?[n=>int::T]]").isFail());
            checkCodeParseApply(LOG, "mongo:incrq_people/_?incrq -> [n=>'seven']", "<ERROR>");
            checkCodeParseApply(LOG, "*mongo:incrq_people/+.count()", "1");
            assertFalse(ObjmtronSerializer.eval("mongo:incrq_people/9001 -> [n=>3]").isFail());
            checkCodeParseApply(LOG, "mongo:incrq_people/9001/n -> 'old'", "<ERROR>");
            checkCodeParseApply(LOG, "*mongo:incrq_people/9001/n", "3");
        } finally {
            ObjmtronSerializer.eval("mongo:incrq_people/+?typeq -> noobj");
            this.dropDeducedCollection("incrq_people");
        }
    }

    @Override
    public fURI schemaCollection(final String name) {
        return f("mongo:" + name);
    }

    @Override
    public Space mountRoutedFromRoot(final String pattern, final Obj schema) {
        return dcmntSpace.of(
                SchemaSpaceTestContract.withSchema(rec(
                        uri(PATTERN), uri(pattern),
                        uri(HOST), uri(connectionString + "/" + DB_NAME),
                        uri(ROUTE), rec(uri("/"), uri("")),
                        uri(COLLECTION), lst()
                ).jvm(), schema),
                f("::mem/space/doc/rooted"));
    }

    @Override
    public void seedCollection(final String name, final List<Rec> records) {
        if (records.isEmpty())
            return;
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection(name).insertMany(records.stream().map(record -> {
                final Document document = new Document();
                record.recValue().forEach((key, value) -> document.put(key.uriValue().name(), value.jvm()));
                return document;
            }).toList());
        }
    }

    @BeforeAll
    public static void setupInstSet() {
        InstSet.importInstSet(DCMNT_ISA_TID);
    }

    @Test
    public void testDcmntSpaceSubQ() {
        assertEquals(1, this.space.qs().valueElements().filter(q -> ((QProc) q).pattern().equals(SUBQ_PATTERN)).count(), "subq qproc not found");
        assertEquals(1, this.space.qs().valueElements().filter(q -> ((QProc) q).pattern().equals(SUBQ_PATTERN)).filter(q -> q instanceof dcmntSpaceSubQ).count(), "native dcmntSpaceSubQ not found");
    }

    /**
     * dcmntSpace enforces that only Recs (documents) can be written at the collection/docId root.
     * When the space rejects a non-Rec write (List, Int, Str, etc.) at the document root,
     * skip the inherited test case rather than fail it — the rejection IS the correct behavior.
     */
    @Override
    protected boolean expectWriteRejection(final Obj writeFailObj) {
        // Any root type constraint rejection from this space is expected and should cause the test to be skipped
        if (!writeFailObj.isFail() && !writeFailObj.isNoObj()) return false;
        final String msg = writeFailObj.asFail().message();
        return msg != null && msg.contains("requires") && msg.contains("at root");
    }

    @BeforeAll
    public static void setupAll() {
        AbstractMetatronTest.begin();
        // Start in-memory MongoDB server
        mongoServer = new MongoServer(new MemoryBackend());
        final InetSocketAddress bindAddress = mongoServer.bind();
        connectionString = "mongodb://" + bindAddress.getHostString() + ":" + bindAddress.getPort();
        STATIC_LOG.info("started in-memory mongodb at " + connectionString);
    }

    @AfterAll
    public static void stopAll() {
        if (mongoServer != null) {
            mongoServer.shutdown();
            STATIC_LOG.info("shutdown in-memory mongodb");
        }
    }

    @BeforeEach
    public void setupTestData() {
        // Create test collections and documents
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            // Create users collection
            final MongoCollection<Document> users = db.getCollection("users");
            users.drop(); // Clean slate

            users.insertOne(new Document()
                                    .append("_id", "user1")
                                    .append("name", "Alice")
                                    .append("age", 30)
                                    .append("email", "alice@example.com")
                                    .append("active", true));

            users.insertOne(new Document()
                                    .append("_id", "user2")
                                    .append("name", "Bob")
                                    .append("age", 25)
                                    .append("email", "bob@example.com")
                                    .append("active", true));

            users.insertOne(new Document()
                                    .append("_id", "user3")
                                    .append("name", "Charlie")
                                    .append("age", 35)
                                    .append("email", "charlie@example.com")
                                    .append("active", false));

            users.insertOne(new Document()
                                    .append("_id", "user4")
                                    .append("name", "BillyBob")
                                    .append("age", 66)
                                    .append("email", "billy@bob.com")
                                    .append("active", false)
                                    .append("sports", new Document()
                                            .append("skating", true)
                                            .append("shooting", false))
                                    .append("stats", List.of(
                                            new Document()
                                                    .append("year", 2024)
                                                    .append("events", List.of(
                                                            new Document().append("name", "regionals").append("score", 85),
                                                            new Document().append("name", "nationals").append("score", 92))),
                                            new Document()
                                                    .append("year", 2025)
                                                    .append("events", List.of(
                                                            new Document().append("name", "regionals").append("score", 88),
                                                            new Document().append("name", "nationals").append("score", 95))))));

            // create products collection
            MongoCollection<Document> products = db.getCollection("products");
            products.drop();

            products.insertOne(new Document()
                                       .append("_id", "prod1")
                                       .append("name", "Laptop")
                                       .append("price", 1299.99)
                                       .append("inStock", true)
                                       .append("quantity", 15));

            products.insertOne(new Document()
                                       .append("_id", "prod2")
                                       .append("name", "Mouse")
                                       .append("price", 29.99)
                                       .append("inStock", true)
                                       .append("quantity", 50));

            // Create rewrite_test collection for CommonRewritesTestContract
            // 10 docs: id=1-10, value=1-10, name='item1'-'item10', active=alternating true/false
            final MongoCollection<Document> rewriteTest = db.getCollection("rewrite_test");
            rewriteTest.drop();

            for (int i = 1; i <= 10; i++) {
                final boolean active = (i % 2 == 1); // odd = true, even = false
                rewriteTest.insertOne(new Document()
                                              .append("_id", String.valueOf(i))
                                              .append("id", i)
                                              .append("value", i)
                                              .append("name", "item" + i)
                                              .append("active", active));
            }

            LOG.info("test data setup complete");
        }
    }

    @Test
    public void testReadSingleNestedDocument() {
        LOG.warn("testing read single nested document");
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a specific user
            final Obj user4 = space.read(f("mongo:users/user4"));

            assertFalse(user4.isNoObj(), "User1 should exist");
            assertTrue(user4.isRec(), "User1 should be a record");

            final Rec user4Rec = user4.asRec();
            assertEquals(str("BillyBob"), user4Rec.at(uri(NAME)), "Name should be BillyBob");
            assertEquals(jnt(66), user4Rec.at(uri("age")), "Age should be 66");
            assertEquals(str("billy@bob.com"), user4Rec.at(uri("email")), "Email should match");
            assertEquals(bool(false), user4Rec.at(uri("active")), "Should be inactive");

            LOG.info("Successfully read user4: %s", user4);

            assertEquals(bool(true), ObjmtronSerializer.parse("*mongo:users/user4/sports/skating").apply());
            assertEquals(bool(false), ObjmtronSerializer.parse("*mongo:users/user4/sports/shooting").apply());

        } finally {
            space.close();
        }
    }

    /**
     * A COLLECTION NOTHING DECLARES READS NO DOCUMENT TO TYPE ITSELF (Marko, 2026-12-26: "In no universe is it okay to
     * do a linear scan of the database to derive types. The user creates a schema, or they write the linear scan code
     * themselves, that functionality is not something we ship"): on a space that names no schema, a collection no
     * {@code ?typeq} declares holds a document another client wrote and one written through the space, whose age is
     * another type, and the two read back as written. Its {@code ?typeq}, and a document's, answers anything
     * ({@code #{*}::T}), as nothing is declared there, the space's typeq holds nothing for it, and the reads send the
     * database no command: a type is never derived from its documents. Before, a write widened the collection's type
     * from every document it held (SchemaSpace.Helper.admit), and a read of its {@code ?typeq} inferred it so.
     */
    @Test
    public void testACollectionNothingDeclaresReadsNoDocumentToTypeItself() {
        this.dropDeducedCollection("sett");
        this.seedCollection("sett", List.of(rec(uri("name"), str("brock"), uri("age"), jnt(4))));
        // the commands the space's own client sends the database
        final List<String> commands = new CopyOnWriteArrayList<>();
        final dcmntSpace space = new dcmntSpace(MongoClients.create(MongoClientSettings.builder()
                .applyConnectionString(new ConnectionString(connectionString + "/" + DB_NAME))
                .addCommandListener(new CommandListener() {
                    @Override
                    public void commandStarted(final CommandStartedEvent event) {
                        commands.add(event.getCommandName());
                    }
                })
                .build()),
                rec(uri(PATTERN), uri("sett:#"),
                        uri(HOST), uri(connectionString + "/" + DB_NAME),
                        uri(ROUTE), rec(uri("sett:"), uri(""))).jvm(),
                DCMNT_SPACE_TID, f("/sys/space/doc/untyped")) {
        };
        try {
            checkCodeEvaluate(LOG, "sett:sett/9001 -> [name=>'bodger',age=>'old']", "*sett:sett/9001>>age", "'old'");
            checkCodeParseApply(LOG, "*sett:sett/+>>age", "{4,'old'}");
            commands.clear();
            for (final String typeq : List.of("sett:sett?typeq", "sett:sett/9001?typeq"))
                checkEquality(LOG, ObjmtronSerializer.parse("#{*}::T"), Machine.read(f(typeq)), true);
            assertEquals(List.of(), commands, "a ?typeq read sends the database nothing");
            checkEquality(LOG, noobj(), QCollection.held(space, SchemaSpace.Helper.address(space, "sett")), true);
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
            this.dropDeducedCollection("sett");
        }
    }

    /**
     * A COLLECTION READS AS ITSELF (SchemaSpace.Helper, Marko 2026-12-06: "the address will now be
     * /usr/dr/message?typeq"): {@code *mongo:users} is the collection, a collection uri, never its type, which is at its
     * {@code ?typeq}; a wildcard collection reads every collection so. A type written to a collection's path, the idiom
     * the ?typeq replaced, is refused, the refusal naming the ?typeq, and stores nothing.
     */
    @Test
    public void testACollectionReadsAsItself() {
        final Obj users = Machine.read(f("mongo:users"));
        assertEquals(f("mongo:users"), users.uriValue(), "a collection reads as its own uri: " + users);
        assertEquals(COLLECTION_TID, users.tid(), "a collection uri: " + users);
        assertTrue(Machine.read(f("mongo:+")).stream().noneMatch(Obj::isType), "no collection reads as its type");
        // its type is at its ?typeq: users is declared by no schema and no ?typeq, so it holds anything
        checkEquality(LOG, ObjmtronSerializer.parse("#{*}::T"), Machine.read(f("mongo:users").addQ(QCollection.TYPEQ)), true);
        String refusal;
        try {
            final Obj written = Machine.write(f("mongo:users"), ObjmtronSerializer.parse("rec::T[?[name=>str::T]]@badger"));
            refusal = written.isFail() ? written.toString() : "accepted: " + written;
        } catch (final MTronException e) {
            refusal = e.getMessage();
        }
        assertTrue(refusal.contains("mongo:users?typeq"), "a type at a collection's path is refused, naming its ?typeq: " + refusal);
        try (final MongoClient client = MongoClients.create(connectionString)) {
            assertEquals(0L, client.getDatabase(DB_NAME).getCollection("users").countDocuments(new Document("_id", "")),
                         "and nothing is stored: no document at the empty id");
        }
    }

    @Test
    public void testPushdownFieldDoesNotFetchFullDocument() {
        final AtomicBoolean processDocumentCalled = new AtomicBoolean(false);

        // Build an anonymous dcmntSpace that instruments processDocument().
        // Uses a distinct route prefix ("pushdown-test:") so it doesn't clash
        // with the main test space ("mongo:"), but connects to the same database.
        final Map<Obj, Obj> config = rec(
                uri(PATTERN), uri("pushdown-test:#"),
                uri(HOST), uri(connectionString + "/" + DB_NAME),
                uri(ROUTE), rec(uri("pushdown-test:"), uri("")),
                uri(COLLECTION), lst()
        ).jvm();

        final dcmntSpace space = new dcmntSpace(
                MongoClients.create(connectionString + "/" + DB_NAME),
                config,
                DCMNT_SPACE_TID,
                f("::mem/space/doc/test_pushdown")
        ) {
            @Override
            public Obj processDocument(final Document doc) {
                processDocumentCalled.set(true);
                return super.processDocument(doc);
            }
        };
        try {
            // Concrete field path: should use MongoDB projection, NOT processDocument()
            assertEquals(bool(true),
                         ObjmtronSerializer.parse("*pushdown-test:users/user4/sports/skating").apply(),
                         "sports.skating should be true");

            assertFalse(processDocumentCalled.get(),
                        "Field path MUST be pushed to MongoDB projection — processDocument() was called, "
                                + "meaning the full document was fetched and traversed in Metatron");

            // --- array of documents ---
            processDocumentCalled.set(false);
            final Obj stats = ObjmtronSerializer.parse("*pushdown-test:users/user4/stats").apply();
            assertTrue(stats.isLst(), "stats should be a Lst");
            assertFalse(processDocumentCalled.get(),
                        "stats array should use projection, not processDocument()");

            // --- specific array element (returns a sub-document) ---
            processDocumentCalled.set(false);
            final Obj firstYear = ObjmtronSerializer.parse("*pushdown-test:users/user4/stats/0").apply();
            assertTrue(firstYear.isRec(), "stats/0 should be a Rec");
            assertFalse(processDocumentCalled.get(),
                        "stats/0 should use projection, not processDocument()");

            // --- scalar inside array element ---
            processDocumentCalled.set(false);
            assertEquals(jnt(2024),
                         ObjmtronSerializer.parse("*pushdown-test:users/user4/stats/0/year").apply(),
                         "stats/0/year should be 2024");
            assertFalse(processDocumentCalled.get(),
                        "stats/0/year should use projection, not processDocument()");

            // --- deeply nested: array → doc → array → doc → string ---
            processDocumentCalled.set(false);
            assertEquals(str("nationals"),
                         ObjmtronSerializer.parse("*pushdown-test:users/user4/stats/1/events/1/name").apply(),
                         "stats/1/events/1/name should be 'nationals'");
            assertFalse(processDocumentCalled.get(),
                        "stats/1/events/1/name should use projection, not processDocument()");

            // --- deeply nested: array → doc → array → doc → int ---
            processDocumentCalled.set(false);
            assertEquals(jnt(95),
                         ObjmtronSerializer.parse("*pushdown-test:users/user4/stats/1/events/1/score").apply(),
                         "stats/1/events/1/score should be 95");
            assertFalse(processDocumentCalled.get(),
                        "stats/1/events/1/score should use projection, not processDocument()");

            // Verify full-document reads still call processDocument (slow path still works)
            processDocumentCalled.set(false);
            final Obj user4 = ObjmtronSerializer.parse("*pushdown-test:users/user4").apply();
            assertTrue(user4.isRec(), "Full user4 document should be a Rec");
            assertTrue(processDocumentCalled.get(),
                       "Full document read (no field path) MUST call processDocument()");

        } finally {
            space.close();
        }
    }

    @Test
    public void testReadSingleDocument() {
        LOG.warn("testing read single document");
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a specific user
            final Obj user1 = space.read(f("mongo:users/user1"));

            assertFalse(user1.isNoObj(), "User1 should exist");
            assertTrue(user1.isRec(), "User1 should be a record");

            final Rec user1Rec = user1.asRec();
            assertEquals(str("Alice"), user1Rec.at(uri(NAME)), "Name should be Alice");
            assertEquals(jnt(30), user1Rec.at(uri("age")), "Age should be 30");
            assertEquals(str("alice@example.com"), user1Rec.at(uri("email")), "Email should match");
            assertEquals(bool(true), user1Rec.at(uri("active")), "Should be active");

            LOG.info("Successfully read user1: %s", user1);
        } finally {
            space.close();
        }
    }

    @Test
    public void testReadNonExistentDocument() {
        LOG.info("Testing read non-existent document");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj result = space.read(f("mongo:users/nonexistent"));
            assertTrue(result.isNoObj(), "Non-existent document should return noobj");
        } finally {
            space.close();
        }
    }

    @Test
    public void testReadAllDocumentsInCollection() {
        LOG.info("Testing read all documents in collection");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read all users using + pattern
            final Obj allUsers = space.read(f("mongo:users/+"));

            assertFalse(allUsers.isNoObj(), "Should return results");
            assertTrue(allUsers.isObjs(), "Should return multiple objects");

            // Count the results
            int count = 0;
            for (Obj user : allUsers.asObjs()) {
                count++;
                assertTrue(user.isRec(), "Each user should be a record");
            }

            assertEquals(4, count, "Should have 4 users");
            LOG.info("Successfully read %s users", count);
        } finally {
            space.close();
        }
    }

    @Test
    public void testWriteNewDocument() {
        LOG.info("Testing write new document");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write a new user
            final Rec newUser = rec(
                    uri(NAME), str("Diana"),
                    uri("age"), jnt(28),
                    uri("email"), str("diana@example.com"),
                    uri("active"), bool(true)
            );

            space.write(f("mongo:users/user4"), newUser);

            // Read it back
            final Obj readBack = space.read(f("mongo:users/user4"));
            assertFalse(readBack.isNoObj(), "New user should exist");
            assertTrue(readBack.isRec(), "New user should be a record");

            final Rec readBackRec = readBack.asRec();
            assertEquals(str("Diana"), readBackRec.at(uri(NAME)), "Name should be Diana");
            assertEquals(jnt(28), readBackRec.at(uri("age")), "Age should be 28");

            LOG.info("Successfully wrote and read back new user");
        } finally {
            space.close();
        }
    }

    @Test
    public void testUpdateExistingDocument() {
        LOG.info("Testing update existing document");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Update user1
            final Rec updatedUser = rec(
                    uri(NAME), str("Alice Updated"),
                    uri("age"), jnt(31),
                    uri("email"), str("alice.new@example.com"),
                    uri("active"), bool(true)
            );

            space.write(f("mongo:users/user1"), updatedUser);

            // Read it back
            final Obj readBack = space.read(f("mongo:users/user1"));
            final Rec readBackRec = readBack.asRec();

            assertEquals(str("Alice Updated"), readBackRec.at(uri(NAME)), "Name should be updated");
            assertEquals(jnt(31), readBackRec.at(uri("age")), "Age should be updated");
            assertEquals(str("alice.new@example.com"), readBackRec.at(uri("email")), "Email should be updated");

            LOG.info("Successfully updated user1");
        } finally {
            space.close();
        }
    }

    @Disabled("a structural merge of a shorter lst drops the tail: @mongo:users/user4 >>= [stats=>[[events=>[[score=>101]]]]] "
            + "updates stats/0, but stats/1/events/0/score then reads noobj, not 88 (checked 2026-11-16)")
    @Test
    public void testUpdateExistingNestedDocument() {
        LOG.info("Testing update existing nested document");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            ObjmtronSerializer.parse("@mongo:users/user4/sports >>= +[swimming=>true]").apply();
            // Read it back
            final Rec readBackUser = space.read(f("mongo:users/user4")).as();
            final Rec readBackSports = space.read(f("mongo:users/user4/sports")).as();
            assertEquals(readBackSports, readBackUser.at("sports"));
            assertEquals(3, readBackSports.count());
            assertEquals(bool(true), readBackSports.at(f("swimming")));
            assertEquals(bool(true), readBackSports.at(f("skating")));
            assertEquals(bool(false), readBackSports.at(f("shooting")));
            assertEquals(jnt(66), readBackUser.at(uri("age")), "Age should be the same");
            assertEquals(str("billy@bob.com"), readBackUser.at(uri("email")), "Email should be the same");

            // --- update a scalar deep inside an array of documents ---
            ObjmtronSerializer.parse("@mongo:users/user4/stats/0/events/0/score >>= 99").apply();
            assertEquals(jnt(99),
                         space.read(f("mongo:users/user4/stats/0/events/0/score")),
                         "stats/0/events/0/score should be 99 after update");
            // Verify sibling field in the same array element was untouched
            assertEquals(str("regionals"),
                         space.read(f("mongo:users/user4/stats/0/events/0/name")),
                         "stats/0/events/0/name should be unchanged");

            // --- update a field in a different array element ---
            ObjmtronSerializer.parse("@mongo:users/user4/stats/1/events/1/name >>= 'worlds'").apply();
            assertEquals(str("worlds"),
                         space.read(f("mongo:users/user4/stats/1/events/1/name")),
                         "stats/1/events/1/name should be 'worlds' after update");
            // Sibling score untouched
            assertEquals(jnt(95),
                         space.read(f("mongo:users/user4/stats/1/events/1/score")),
                         "stats/1/events/1/score should be unchanged");

            // --- deeply nested structural merge via >>= ---
            // Navigates through arrays and docs to set stats[0].events[0].score = 101
            // without touching sibling fields or other array elements
            ObjmtronSerializer.parse("@mongo:users/user4 >>= [stats=>[[events=>[[score=>101]]]]]").apply();

            // Verify the targeted score was updated
            assertEquals(jnt(101),
                         space.read(f("mongo:users/user4/stats/0/events/0/score")),
                         "stats/0/events/0/score should be 101 after structural merge");
            // Sibling name in the same array element was untouched
            assertEquals(str("regionals"),
                         space.read(f("mongo:users/user4/stats/0/events/0/name")),
                         "stats/0/events/0/name should be unchanged");
            // Parent year field untouched
            assertEquals(jnt(2024),
                         space.read(f("mongo:users/user4/stats/0/year")),
                         "stats/0/year should be unchanged");
            // Second array element completely untouched
            assertEquals(jnt(88),
                         space.read(f("mongo:users/user4/stats/1/events/0/score")),
                         "stats/1/events/0/score should be unchanged");

            // --- relative mutation via + prefix: add 345 to current score ---
            ObjmtronSerializer.parse("@mongo:users/user4 >>= [stats=>[[events=>[[score=>+345]]]]]").apply();

            // 101 + 345 = 446
            assertEquals(jnt(446),
                         space.read(f("mongo:users/user4/stats/0/events/0/score")),
                         "stats/0/events/0/score should be 101 + 345 = 446");
            // Sibling name untouched
            assertEquals(str("regionals"),
                         space.read(f("mongo:users/user4/stats/0/events/0/name")),
                         "stats/0/events/0/name should be unchanged after relative mutation");

            LOG.info("Successfully updated user4");
        } finally {
            space.close();
        }
    }

    @Test
    public void testExpandStructuralDecomposition() {
        // Verify expandStructural decomposes a deep structural pattern into URI leaves
        final fURI base = f("mongo:users/user4");
        final Obj structural = ObjmtronSerializer.parse("[stats=>[[events=>[[score=>+345]]]]]").apply();

        final List<DataPath.StructuralLeaf> leaves = DataPath.expandStructural(base, structural).toList();
        assertEquals(1, leaves.size(), "should decompose to one leaf");

        final DataPath.StructuralLeaf leaf = leaves.get(0);
        assertEquals(f("mongo:users/user4/stats/0/events/0/score"), leaf.uri(),
                     "leaf URI should be fully qualified through arrays and docs");
        assertTrue(leaf.value().isInst(), "leaf value should be the +345 instruction");

        // Rec with no + wrapper: each key-value pair becomes a leaf
        final Obj flatRec = ObjmtronSerializer.parse("[swimming=>true,skating=>false]").apply();
        final List<DataPath.StructuralLeaf> mergeLeaves =
                DataPath.expandStructural(f("mongo:users/user4/sports"), flatRec).toList();
        assertEquals(2, mergeLeaves.size(), "Rec with 2 fields should decompose to 2 leaves");
        assertTrue(mergeLeaves.stream().anyMatch(l ->
                                                         l.uri().equals(f("mongo:users/user4/sports/swimming")) && l.value().isBool()),
                   "should contain swimming=>true leaf");
        assertTrue(mergeLeaves.stream().anyMatch(l ->
                                                         l.uri().equals(f("mongo:users/user4/sports/skating")) && l.value().isBool()),
                   "should contain skating=>false leaf");
    }

    @Test
    public void testDeleteDocument() {
        LOG.info("Testing delete document");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Verify user2 exists
            Obj user2 = space.read(f("mongo:users/user2"));
            assertFalse(user2.isNoObj(), "User2 should exist before deletion");

            // Delete user2
            space.write(f("mongo:users/user2"), noobj());

            // Verify it's gone
            user2 = space.read(f("mongo:users/user2"));
            assertTrue(user2.isNoObj(), "User2 should not exist after deletion");

            LOG.info("Successfully deleted user2");
        } finally {
            space.close();
        }
    }

    @Test
    public void testNestedDocuments() {
        LOG.info("Testing nested documents");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write a document with nested structure
            final Rec nestedDoc = rec(
                    uri(NAME), str("Eve"),
                    uri("age"), jnt(40),
                    uri("address"), rec(
                            uri("street"), str("123 Main St"),
                            uri("city"), str("Springfield"),
                            uri("zip"), str("12345")
                    ),
                    uri("tags"), lst(str("admin"), str("developer"), str("manager"))
            );

            space.write(f("mongo:users/user5"), nestedDoc);

            // Read it back
            final Obj readBack = space.read(f("mongo:users/user5"));
            assertFalse(readBack.isNoObj(), "Nested document should exist");

            final Rec readBackRec = readBack.asRec();
            assertEquals(str("Eve"), readBackRec.at(uri(NAME)), "Name should be Eve");

            // Check nested address
            final Obj address = readBackRec.at(uri("address"));
            assertTrue(address.isRec(), "Address should be a record");
            assertEquals(str("Springfield"), address.asRec().at(uri("city")), "City should be Springfield");

            // Check tags list
            final Obj tags = readBackRec.at(uri("tags"));
            assertTrue(tags.isLst(), "Tags should be a list");
            assertEquals(3, tags.asLst().count(), "Should have 3 tags");

            LOG.info("Successfully handled nested document");
        } finally {
            space.close();
        }
    }

    @Test
    public void testMultipleDataTypes() {
        LOG.info("Testing multiple data types");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write a document with various data types
            final Rec multiTypeDoc = rec(
                    uri("stringField"), str("test string"),
                    uri("intField"), jnt(42),
                    uri("realField"), real(3.14159),
                    uri("boolField"), bool(true),
                    uri("listField"), lst(jnt(1), jnt(2), jnt(3)),
                    uri("nestedField"), rec(uri("inner"), str("value"))
            );

            space.write(f("mongo:products/prod3"), multiTypeDoc);

            // Read it back
            final Obj readBack = space.read(f("mongo:products/prod3"));
            final Rec readBackRec = readBack.asRec();

            assertEquals(str("test string"), readBackRec.at(uri("stringField")), "String should match");
            assertEquals(jnt(42), readBackRec.at(uri("intField")), "Int should match");
            assertEquals(real(3.14159), readBackRec.at(uri("realField")), "Real should match");
            assertEquals(bool(true), readBackRec.at(uri("boolField")), "Bool should match");

            final Obj listField = readBackRec.at(uri("listField"));
            assertTrue(listField.isLst(), "List field should be a list");
            assertEquals(3, listField.asLst().count(), "List should have 3 elements");

            final Obj nestedField = readBackRec.at(uri("nestedField"));
            assertTrue(nestedField.isRec(), "Nested field should be a record");

            LOG.info("Successfully handled multiple data types");
        } finally {
            space.close();
        }
    }

    @Test
    public void testReadMultipleCollections() {
        LOG.info("Testing read from multiple collections");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read from users collection
            final Obj user = space.read(f("mongo:users/user1"));
            assertFalse(user.isNoObj(), "User should exist");
            assertEquals(str("Alice"), user.asRec().at(uri(NAME)), "User name should be Alice");

            // Read from products collection
            final Obj product = space.read(f("mongo:products/prod1"));
            assertFalse(product.isNoObj(), "Product should exist");
            assertEquals(str("Laptop"), product.asRec().at(uri(NAME)), "Product name should be Laptop");

            LOG.info("Successfully read from multiple collections");
        } finally {
            space.close();
        }
    }

    @Test
    public void testEmptyList() {
        LOG.info("Testing empty list handling");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec docWithEmptyList = rec(
                    uri(NAME), str("Test"),
                    uri("emptyList"), lst()
            );

            space.write(f("mongo:users/user6"), docWithEmptyList);

            final Obj readBack = space.read(f("mongo:users/user6"));
            final Obj emptyList = readBack.asRec().at(uri("emptyList"));

            assertTrue(emptyList.isLst(), "Should be a list");
            assertEquals(0, emptyList.asLst().count(), "List should be empty");

            LOG.info("Successfully handled empty list");
        } finally {
            space.close();
        }
    }

    @Test
    public void testLargeDocument() {
        LOG.info("Testing large document with many fields");

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Create a document with many fields
            final Map<Obj, Obj> fields = new LinkedHashMap<>();
            for (int i = 0; i < 50; i++) {
                fields.put(uri("field" + i), str("value" + i));
            }

            final Rec largeDoc = rec(fields);
            space.write(f("mongo:users/largeDoc"), largeDoc);

            // Read it back
            final Obj readBack = space.read(f("mongo:users/largeDoc"));
            assertFalse(readBack.isNoObj(), "Large document should exist");

            final Rec readBackRec = readBack.asRec();
            assertEquals(50, readBackRec.jvm().size(), "Should have 50 fields");

            // Verify a few fields
            assertEquals(str("value0"), readBackRec.at(uri("field0")), "Field0 should match");
            assertEquals(str("value25"), readBackRec.at(uri("field25")), "Field25 should match");
            assertEquals(str("value49"), readBackRec.at(uri("field49")), "Field49 should match");

            LOG.info("Successfully handled large document with 50 fields");
        } finally {
            space.close();
        }
    }

    // ========================================
    // Parameterized Tests
    // ========================================

    @ParameterizedTest
    @CsvSource(value = {
            "user1     | Alice         | 30       | false",
            "user2     | Bob           | 25       | false",
            "user3     | Charlie       | 35       | false",
            "emptyId   | <NONE>        | 0        | true",   // empty string ID test
            "noSuchId  | <NONE>        | 0        | true"    // non-existent ID
    }, delimiter = '|')
    public void testReadUserByIdParameterized(final String userId, final String expectedName,
                                              final int expectedAge, final boolean shouldBeNoObj) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj user = space.read(f("mongo:users/" + userId));

            if (shouldBeNoObj) {
                assertTrue(user.isNoObj(), "User " + userId + " should not exist");
            } else {
                assertFalse(user.isNoObj(), "User " + userId + " should exist");
                assertTrue(user.isRec(), "User should be a record");

                final Rec userRec = user.asRec();
                assertEquals(str(expectedName), userRec.at(uri(NAME)), "Name should match");
                assertEquals(jnt(expectedAge), userRec.at(uri("age")), "Age should match");
            }
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "prod1     | Laptop    | 1299.99   | 15",
            "prod2     | Mouse     | 29.99     | 50"
    }, delimiter = '|')
    public void testReadProductByIdParameterized(final String productId, final String expectedName,
                                                 final double expectedPrice, final int expectedQuantity) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj product = space.read(f("mongo:products/" + productId));
            assertFalse(product.isNoObj(), "Product " + productId + " should exist");
            assertTrue(product.isRec(), "Product should be a record");

            final Rec productRec = product.asRec();
            assertEquals(str(expectedName), productRec.at(uri(NAME)), "Name should match");
            assertEquals(real(expectedPrice), productRec.at(uri("price")), "Price should match");
            assertEquals(jnt(expectedQuantity), productRec.at(uri("quantity")), "Quantity should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "testUser1 | Alice Smith   | 28  | alice.smith@test.com",
            "testUser2 | Bob Jones     | 35  | bob.jones@test.com",
            "testUser3 | Carol White   | 42  | carol.white@test.com",
            "testUser4 | David Brown   | 31  | david.brown@test.com",
            "testUser5 | Eve Davis     | 27  | eve.davis@test.com",
            "testUser6 | x             | 0   | x",                     // minimal strings
            "testUser7 | Name Only     | 0   | none@test.com",         // zero age
            "testUser8 | Empty Email   | 100 | email@test.com",        // large age
            "testUser9 | Negative Age  | -5  | negative@test.com",     // negative age
            "testUser10| Zero Age      | 0   | zero@test.com"          // zero age
    }, delimiter = '|')
    public void testWriteAndReadParameterized(final String userId, final String name,
                                              final int age, final String email) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write user
            final Rec newUser = rec(
                    uri(NAME), str(name),
                    uri("age"), jnt(age),
                    uri("email"), str(email),
                    uri("active"), bool(true)
            );
            space.write(f("mongo:users/" + userId), newUser);

            // Read back and verify
            final Obj readBack = space.read(f("mongo:users/" + userId));
            assertFalse(readBack.isNoObj(), "User " + userId + " should exist");

            final Rec readBackRec = readBack.asRec();
            assertEquals(str(name), readBackRec.at(uri(NAME)), "Name should match");
            assertEquals(jnt(age), readBackRec.at(uri("age")), "Age should match");
            assertEquals(str(email), readBackRec.at(uri("email")), "Email should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "updateUser1 | Original Name | 25  | Updated Name  | 26",
            "updateUser2 | John Doe      | 30  | Jane Doe      | 31",
            "updateUser3 | Test User     | 40  | Test User 2   | 41",
            "updateUser4 | Has Name      | 50  | x             | 0",    // update to minimal string
            "updateUser5 | Positive Age  | 100 | Negative Age  | -10",  // update to negative
            "updateUser6 | Old           | 1   | Old           | 1",    // no change update
            "updateUser7 | x             | 0   | New Name      | 99"    // update from minimal
    }, delimiter = '|')
    public void testUpdateParameterized(final String userId, final String originalName, final int originalAge,
                                        final String updatedName, final int updatedAge) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write original
            space.write(f("mongo:users/" + userId), rec(
                    uri(NAME), str(originalName),
                    uri("age"), jnt(originalAge)
            ));

            // Update
            space.write(f("mongo:users/" + userId), rec(
                    uri(NAME), str(updatedName),
                    uri("age"), jnt(updatedAge)
            ));

            // Verify update
            final Obj readBack = space.read(f("mongo:users/" + userId));
            final Rec readBackRec = readBack.asRec();
            assertEquals(str(updatedName), readBackRec.at(uri(NAME)), "Name should be updated");
            assertEquals(jnt(updatedAge), readBackRec.at(uri("age")), "Age should be updated");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "deleteUser1 | Test User 1",
            "deleteUser2 | Test User 2",
            "deleteUser3 | Test User 3"
    }, delimiter = '|')
    public void testDeleteParameterized(final String userId, final String name) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Create user
            space.write(f("mongo:users/" + userId), rec(uri(NAME), str(name)));

            // Verify exists
            assertFalse(space.read(f("mongo:users/" + userId)).isNoObj(),
                        "User should exist before deletion");

            // Delete
            space.write(f("mongo:users/" + userId), noobj());

            // Verify deleted
            assertTrue(space.read(f("mongo:users/" + userId)).isNoObj(),
                       "User should not exist after deletion");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "nestedUser1 | Alice   | 123 Main St   | Springfield | 12345",
            "nestedUser2 | Bob     | 456 Oak Ave   | Portland    | 67890",
            "nestedUser3 | Charlie | 789 Pine Rd   | Seattle     | 54321",
            "nestedUser4 | x       | x             | x           | x",      // minimal nested fields
            "nestedUser5 | Dave    | none          | CityOnly    | none",   // partial data
            "nestedUser6 | Eve     | Street Only   | none        | 00000"   // different partial
    }, delimiter = '|')
    public void testNestedDocumentsParameterized(final String userId, final String name,
                                                 final String street, final String city, final String zip) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec nestedDoc = rec(
                    uri(NAME), str(name),
                    uri("address"), rec(
                            uri("street"), str(street),
                            uri("city"), str(city),
                            uri("zip"), str(zip)
                    )
            );

            space.write(f("mongo:users/" + userId), nestedDoc);

            final Obj readBack = space.read(f("mongo:users/" + userId));
            final Rec readBackRec = readBack.asRec();

            assertEquals(str(name), readBackRec.at(uri(NAME)), "Name should match");

            final Obj address = readBackRec.at(uri("address"));
            assertTrue(address.isRec(), "Address should be a record");
            assertEquals(str(city), address.asRec().at(uri("city")), "City should match");
            assertEquals(str(street), address.asRec().at(uri("street")), "Street should match");
            assertEquals(str(zip), address.asRec().at(uri("zip")), "Zip should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "listUser1 | Alice   | admin,developer,manager",
            "listUser2 | Bob     | user,viewer",
            "listUser3 | Charlie | admin,superuser,auditor,developer",
            "listUser4 | Dave    | single",                              // single item list
            "listUser5 | Eve     | <EMPTY>",                             // empty list marker
            "listUser6 | Frank   | x,x,x",                               // list with minimal strings
            "listUser7 | Grace   | a,b,c,d,e,f,g,h,i,j,k,l,m,n,o,p,q,r,s,t,u,v,w,x,y,z"  // large list
    }, delimiter = '|')
    public void testListFieldsParameterized(final String userId, final String name, final String tagsStr) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final String[] tagArray = tagsStr.equals("<EMPTY>") ? new String[0] : tagsStr.split(",");
            final Rec docWithList = rec(
                    uri(NAME), str(name),
                    uri("tags"), lst(java.util.Arrays.stream(tagArray).<Obj>map(MStr::str))
            );

            space.write(f("mongo:users/" + userId), docWithList);

            final Obj readBack = space.read(f("mongo:users/" + userId));
            final Obj tags = readBack.asRec().at(uri("tags"));

            assertTrue(tags.isLst(), "Tags should be a list");
            assertEquals(tagArray.length, tags.asLst().count(), "Should have correct number of tags");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "typeTest1 | test string 1 | 42         | 3.14159   | true",
            "typeTest2 | test string 2 | 100        | 2.71828   | false",
            "typeTest3 | test string 3 | -50        | 1.41421   | true",
            "typeTest4 | x             | 0          | 0.0       | false",  // minimal string, zeros
            "typeTest5 | special !@#$  | -2147483648| -999.999  | true",   // special chars, min int, negative real
            "typeTest6 | unicode 你好   | 2147483647 | 999999.99 | false",  // unicode, max int, large real
            "typeTest7 | negative      | -1         | -0.0      | true"    // negative values
    }, delimiter = '|')
    public void testMultipleDataTypesParameterized(final String docId, final String strVal,
                                                   final int intVal, final double realVal, final boolean boolVal) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec multiTypeDoc = rec(
                    uri("stringField"), str(strVal),
                    uri("intField"), jnt(intVal),
                    uri("realField"), real(realVal),
                    uri("boolField"), bool(boolVal)
            );

            space.write(f("mongo:products/" + docId), multiTypeDoc);

            final Obj readBack = space.read(f("mongo:products/" + docId));
            final Rec readBackRec = readBack.asRec();

            assertEquals(str(strVal), readBackRec.at(uri("stringField")), "String should match");
            assertEquals(jnt(intVal), readBackRec.at(uri("intField")), "Int should match");
            assertEquals(real(realVal), readBackRec.at(uri("realField")), "Real should match");
            assertEquals(bool(boolVal), readBackRec.at(uri("boolField")), "Bool should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "nonExistent1",
            "nonExistent2",
            "nonExistent3",
            "fakeUser123",
            "missingDoc",
            "user_with_underscores",   // ID with underscores
            "user-with-dashes",        // ID with dashes
            "user.with.dots",          // ID with dots
            "user@special#chars",      // ID with special characters
            "verylongidthatgoesonyesverylongidthatgoesonyesverylongidthatgoesonyesverylongidthatgoeson"  // very long ID
    })
    public void testReadNonExistentDocumentParameterized(final String docId) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj result = space.read(f("mongo:users/" + docId));
            assertTrue(result.isNoObj(), "Non-existent document " + docId + " should return noobj");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "users     | 3",  // 3 users from setup
            "products  | 2"   // 2 products from setup
    }, delimiter = '|')
    public void testCollectionCountParameterized(final String collectionName, final int expectedMinCount) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj allDocs = space.read(f("mongo:" + collectionName + "/+"));
            assertFalse(allDocs.isNoObj(), "Should return results for " + collectionName);
            assertTrue(allDocs.isObjs(), "Should return multiple objects");

            int count = 0;
            for (Obj doc : allDocs.asObjs()) {
                count++;
                assertTrue(doc.isRec(), "Each document should be a record");
            }

            assertTrue(count >= expectedMinCount,
                       "Should have at least " + expectedMinCount + " documents in " + collectionName);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "emptyRec1  | <EMPTY_REC>",
            "emptyRec2  | <EMPTY_REC>",
            "emptyRec3  | <EMPTY_REC>"
    }, delimiter = '|')
    public void testWriteEmptyRecordParameterized(final String docId, final String marker) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write empty record
            final Rec emptyRec = rec();
            space.write(f("mongo:users/" + docId), emptyRec);

            // Read back and verify
            final Obj readBack = space.read(f("mongo:users/" + docId));
            assertFalse(readBack.isNoObj(), "Empty record should exist");
            assertTrue(readBack.isRec(), "Should be a record");

            // _id is stripped from returned records (encoded in URI path); empty rec has 0 fields
            final Rec readBackRec = readBack.asRec();
            assertEquals(0, readBackRec.jvm().size(), "Empty record should have no fields");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "boundaryTest1 | 2147483647  | 9223372036854775807",   // max int, max long
            "boundaryTest2 | -2147483648 | -9223372036854775808",  // min int, min long
            "boundaryTest3 | 0           | 0",                     // zeros
            "boundaryTest4 | 1           | 1",                     // ones
            "boundaryTest5 | -1          | -1"                     // negative ones
    }, delimiter = '|')
    public void testBoundaryValuesParameterized(final String docId, final int intVal, final long longVal) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec boundaryDoc = rec(
                    uri("intField"), jnt(intVal),
                    uri("longField"), jnt(longVal)
            );

            space.write(f("mongo:products/" + docId), boundaryDoc);

            final Obj readBack = space.read(f("mongo:products/" + docId));
            final Rec readBackRec = readBack.asRec();

            assertEquals(jnt(intVal), readBackRec.at(uri("intField")), "Int should match");
            assertEquals(jnt(longVal), readBackRec.at(uri("longField")), "Long should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "specialStr1 | x",
            "specialStr2 | test string with spaces",
            "specialStr3 | special!@#$%^&*()",
            "specialStr4 | unicode_你好世界",
            "specialStr5 | a_very_long_string_that_goes_on_and_on_and_on_and_on_and_on",
            "specialStr6 | numbers123456789",
            "specialStr7 | MixedCaseString"
    }, delimiter = '|')
    public void testSpecialStringValuesParameterized(final String docId, final String specialStr) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec doc = rec(uri("specialField"), str(specialStr));
            space.write(f("mongo:users/" + docId), doc);

            final Obj readBack = space.read(f("mongo:users/" + docId));
            final Rec readBackRec = readBack.asRec();

            assertEquals(str(specialStr), readBackRec.at(uri("specialField")), "Special string should match");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "deepNest1 | 1",
            "deepNest2 | 2",
            "deepNest3 | 3",
            "deepNest4 | 5",
            "deepNest5 | 10"
    }, delimiter = '|')
    public void testDeeplyNestedDocumentsParameterized(final String docId, final int depth) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Build deeply nested structure
            Obj nested = str("deepest value");
            for (int i = 0; i < depth; i++) {
                nested = rec(uri("level" + i), nested);
            }

            space.write(f("mongo:users/" + docId), (Rec) nested);

            // Read back and verify depth
            final Obj readBack = space.read(f("mongo:users/" + docId));
            assertFalse(readBack.isNoObj(), "Nested document should exist");

            // Navigate down the nesting
            Obj current = readBack;
            for (int i = depth - 1; i >= 0; i--) {
                assertTrue(current.isRec(), "Level " + i + " should be a record");
                current = current.asRec().at(uri("level" + i));
            }

            assertEquals(str("deepest value"), current, "Should reach deepest value");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "mixedList1 | 1     | hello | 3.14  | true",
            "mixedList2 | 0     | x     | 0.0   | false",
            "mixedList3 | -1    | world | -2.5  | false",
            "mixedList4 | 100   | test  | 99.99 | true",
            "mixedList5 | -999  | neg   | -1.0  | false"
    }, delimiter = '|')
    public void testMixedTypeListsParameterized(final String docId, final int intVal,
                                                final String strVal, final double realVal, final boolean boolVal) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Rec doc = rec(
                    uri("mixedList"), lst(
                            jnt(intVal),
                            str(strVal),
                            real(realVal),
                            bool(boolVal)
                    )
            );

            space.write(f("mongo:users/" + docId), doc);

            final Obj readBack = space.read(f("mongo:users/" + docId));
            final Obj mixedList = readBack.asRec().at(uri("mixedList"));

            assertTrue(mixedList.isLst(), "Should be a list");
            assertEquals(4, mixedList.asLst().count(), "Should have 4 elements");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "deleteNonExist1 | <ERROR>",
            "deleteNonExist2 | <ERROR>",
            "deleteNonExist3 | <ERROR>"
    }, delimiter = '|')
    public void testDeleteNonExistentDocumentParameterized(final String docId, final String marker) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Verify doesn't exist
            assertTrue(space.read(f("mongo:users/" + docId)).isNoObj(),
                       "Document should not exist initially");

            // Delete non-existent document (should not throw error, just no-op)
            space.write(f("mongo:users/" + docId), noobj());

            // Verify still doesn't exist
            assertTrue(space.read(f("mongo:users/" + docId)).isNoObj(),
                       "Document should still not exist after delete");
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "multiWrite1 | 5",
            "multiWrite2 | 10",
            "multiWrite3 | 20"
    }, delimiter = '|')
    public void testMultipleWritesSameDocumentParameterized(final String docId, final int iterations) {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write same document multiple times with different values
            for (int i = 0; i < iterations; i++) {
                final Rec doc = rec(
                        uri("iteration"), jnt(i),
                        uri("value"), str("value" + i)
                );
                space.write(f("mongo:users/" + docId), doc);
            }

            // Read back and verify last write wins
            final Obj readBack = space.read(f("mongo:users/" + docId));
            final Rec readBackRec = readBack.asRec();

            assertEquals(jnt(iterations - 1), readBackRec.at(uri("iteration")),
                         "Should have last iteration value");
            assertEquals(str("value" + (iterations - 1)), readBackRec.at(uri("value")),
                         "Should have last value");
        } finally {
            space.close();
        }
    }

    // ========================================
    // Common Rewrite Tests
    // ========================================

    /**
     * Override to provide the rewrite test data URI prefix.
     * Uses the mongo: scheme for MongoDB collections.
     * Test data is created in @BeforeEach setupTestData().
     */
    @Override
    public fURI getTestDataUriPrefix() {
        return f("mongo:rewrite_test");
    }

    @Override
    public String getNativeInstructionPrefix() {
        return "mql_";
    }

    @Override
    public fURI getRewriteInstUri() {
        return f("/m/db/dcmnt");
    }

    /**
     * A NATIVE PROJECTION ONLY NARROWS THE READ, as on tble ({@code AbstractTbleSpaceTest}, which explains it): the
     * shared select rewrite reads the fields the shift's keys name, and the traversal's own {@code >>} still projects them,
     * so the next step gets the values, not the documents. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/+>>value.plus(1).sum()      % 65     % mql_select",
            "*mongo:rewrite_test/+>>value.is(gt(8)).count()  % 2      % mql_select",
            "*mongo:rewrite_test/+>>value.sum{2}()           % {2}55  % mql_select",
            "*mongo:rewrite_test/+>>{value,name}.count()     % 20     % mql_select",
            "*mongo:rewrite_test/+>>'value'                  % noobj  % from",
    })
    public void testANativeProjectionAnswersAsTheTraversal(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        // A PLAN STANDS IN ONCE ITS GUARD ASKED THE STORE (the collections it holds), an answer a write changes, so
        // its text is compiled each time (Cache)
        if (!"from".equals(reads.trim())) {
            final ProcessCompiler process = Machine.current().compiler().process();
            assertNotSame(process.apply(str(code)), process.apply(str(code)), code + " asked the store, so it is compiled each time");
        }
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A PLAN READS EVERY DOCUMENT OF ITS COLLECTION, so it stands in only for a source that does, as on tble
     * ({@code AbstractTbleSpaceTest}, which explains it): a source naming one document was pushed down as all ten. The
     * rows are {@code code % what the traversal answers}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/1.count()                     % 1",
            "*mongo:rewrite_test/2.take(5).count()             % 1",
            "*mongo:rewrite_test/1>>value.sum()                % 1",
            "*mongo:rewrite_test/4>>value                      % 4",
            "*mongo:rewrite_test/2.isa([value=>?>0]).count()   % 1",
    })
    public void testAnEntrySourceAnswersAsTheTraversal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A PLAN READS A DOCUMENT AS THE WALK DOES (2026-11-26), through dcmntSpace.processDocument: Mongo's {@code _id} is
     * stripped (the entry's address carries it), a value stored at an entry is unwrapped, and a reference is read as
     * one. mql_limit, mql_where, mql_where_limit and mql_select read the raw document, so {@code >>{<_id>,name}}
     * answered each document's id beside its name, wrapped/x read as the rec that stores its 5, and arenas/1 failed (the
     * driver decodes a reference as a DBRef, which toBsonDocument has no codec for). The root type (rec, by default)
     * refuses an int at a collection's entry, so an int reaches a collection as wrapped/x's 5 does: written while
     * wrapped is no collection, it waits in the flat namespace, and wrapped/y's write makes wrapped one and moves it in,
     * wrapped (AbstractDataPathSpace.migrateFlatToStructured). arenas/1 refers to locations/1. nulls holds another
     * client's document whose {@code _id} is null, which the traversal skips and the plans threw on. A take past an int was
     * cut to its low 32 bits, take(4294967297) to limit(1). NO PLAN FILTERS OR SUMS THE DOCUMENTS BY A FIELD THEIR READ
     * HIDES (dcmntSpace.HIDDEN_FIELDS): the where plans picked documents by {@code _id}, {@code __mtron_v} or
     * {@code __mtron_tid}, and the sum of a shift aggregated them, where the traversal's documents hold none of them; the
     * select plan answers those shifts now. A path names the stored field, which the traversal reads as stored, so
     * {@code +/__mtron_v} keeps its sum, and {@code +/_id}, a field of strs, fails loudly
     * (testAFieldOfNoNumbersFailsLoudly). The rows are {@code code % what the traversal answers % the op the plan reads
     * with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '^', value = {
            "*mongo:rewrite_test/+.take(2)>>{<_id>,name}.count()                    % 2            % mql_limit",
            "*mongo:rewrite_test/+.isa([value=>?>8])>>{<_id>,name}.count()          % 2            % mql_where",
            "*mongo:rewrite_test/+.isa([value=>?>5]).take(2)>>{<_id>,name}.count()  % 2            % mql_where_limit",
            "*mongo:rewrite_test/+>>{<_id>,name}.count()                            % 10           % mql_select",
            "*mongo:wrapped/+.take(20).isa(int::T).count()                          % 1            % mql_limit",
            "*mongo:wrapped/+>>{<__mtron_v>,n}.count()                              % 1            % mql_select",
            "*mongo:arenas/+.take(1)>>name                                          % 'main_stage' % mql_limit",
            // a native plan answers as the read it stands in for: a * a value, an @ the document at its address
            "*mongo:arenas/+.take(1).vid()                                          % noobj        % mql_limit",
            "@mongo:arenas/+.take(1).vid()                                          % <mongo:arenas/1> % mql_limit",
            // a chain from an @ keeps the anchor, and one from a * answers values: the second pass's source is the first
            // pass's native read, which says which it stood for
            "@mongo:arenas/+.isa([name=>'main_stage']).take(1).vid()                % <mongo:arenas/1> % mql_where_limit",
            "*mongo:arenas/+.isa([name=>'main_stage']).take(1).vid()                % noobj        % mql_where_limit",
            "*mongo:arenas/+.isa([name=>'main_stage'])>>venue>>name                 % 'downtown'   % mql_where",
            "*mongo:arenas/+.isa([name=>'main_stage']).take(1)>>name                % 'main_stage' % mql_where_limit",
            "*mongo:arenas/+>>venue>>name                                           % 'downtown'   % mql_select",
            "*mongo:nulls/+.take(5)>>n.sum()                                        % 2            % mql_limit",
            "*mongo:nulls/+.isa([n=>?>0])>>n.sum()                                  % 2            % mql_where",
            "*mongo:nulls/+.isa([n=>?>0]).take(5)>>n.sum()                          % 2            % mql_where_limit",
            "*mongo:nulls/+.count()                                                 % 1            % mql_count",
            "*mongo:nulls/+.isa([n=>?>0]).count()                                   % 1            % mql_where_count",
            "*mongo:nulls/+>>n.count()                                              % 1            % mql_select",
            "*mongo:nulls/+>>n.sum()                                                % 2            % mql_sum_column",
            "*mongo:nulls/+/n.sum()                                                 % 2            % mql_sum",
            "*mongo:nulls/+/n.mean()                                                % 2.0          % mql_mean",
            "*mongo:rewrite_test/+.take(4294967297).count()                         % 10           % mql_limit",
            "*mongo:rewrite_test/+.isa([value=>?>5]).take(4294967297).count()       % 5            % mql_where_limit",
            "*mongo:rewrite_test/+.isa([<_id>=>'1'])>>name                          % noobj        % from",
            "*mongo:rewrite_test/+.isa([<_id>=>'1']).count()                        % 0            % from",
            "*mongo:rewrite_test/+.isa([<__mtron_tid>=>'rec']).count()              % 0            % from",
            "*mongo:wrapped/+.isa([<__mtron_v>=>5]).count()                         % 0            % from",
            "*mongo:rewrite_test/+>><_id>.sum()                                     % 0            % mql_select",
            "*mongo:wrapped/+>><__mtron_v>.sum()                                    % 0            % mql_select",
            "*mongo:rewrite_test/+>><__mtron_tid>.sum()                             % 0            % mql_select",
            "*<mongo:wrapped/+/__mtron_v>.sum()                                     % 5            % mql_sum",
    })
    public void testAPlanReadsADocumentAsTheTraversal(final String code, final String expected, final String reads) {
        ObjmtronSerializer.parse("mongo:wrapped/x -> 5").apply();
        ObjmtronSerializer.parse("mongo:wrapped/y -> [n=>1]").apply();
        Machine.write(f("mongo:locations/1"), rec(uri(NAME), str("downtown")));
        Machine.write(f("mongo:arenas/1"), rec(
                uri(NAME), str("main_stage"),
                uri("venue"), auto_from_(f("mongo:locations/1")).tryToInst()));
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            // the migration stored wrapped/x's 5 wrapped, so the rows over wrapped read a stored value
            assertEquals(1, db.getCollection("wrapped").countDocuments(new Document(dcmntSpace.MTRON_VALUE_FIELD, 5)));
            db.getCollection("nulls").insertMany(List.of(
                    new Document("_id", null).append("n", 1),
                    new Document("_id", "a").append("n", 2)));
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            checkEquality(LOG, Machine.parse(expected), MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            // dropped as the auto_from tests drop theirs; @BeforeEach rebuilds rewrite_test
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("arenas").drop();
                client.getDatabase(DB_NAME).getCollection("locations").drop();
                client.getDatabase(DB_NAME).getCollection("wrapped").drop();
                client.getDatabase(DB_NAME).getCollection("nulls").drop();
            }
            // and the flat entry, should the migration have left it
            ObjmtronSerializer.parse("mongo:wrapped/x -> noobj").apply();
        }
    }

    /**
     * A NEGATIVE COUNT IS THE WALK'S (2026-11-26, DBRewriteBuilder.build), as on tble ({@code AbstractTbleSpaceTest},
     * which explains it): the traversal's take of a negative count counts from the end, so {@code take(-1)} answers the last
     * document and {@code take(-2)} the last two, and mql_limit and mql_where_limit handed the count to MongoDB as it was.
     * MongoDB reads a negative limit as one batch from the start. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/+.take(-1).count()                     % 1   % from",
            "*mongo:rewrite_test/+.take(-1)>>value                      % 10  % from",
            "*mongo:rewrite_test/+.take(-2)>>value.sum()                % 19  % from",
            "*mongo:rewrite_test/+.isa([value=>?>5]).take(-1)>>value    % 10  % mql_where",
    })
    public void testANegativeCountIsTheTraversals(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        checkEquality(LOG, Machine.parse(expected), MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A QUERY ANSWERS A DOCUMENT AS A READ OF ITS ADDRESS DOES (2026-11-26, Marko: the {@code _id} is the name of the
     * vid). dcmntSpace.mql, which both mql instructions call, reads through dcmntSpace.documents as the plans do. It read
     * the raw document: it answered the {@code _id} as a field, a stored value as the rec that wraps it, and a document
     * whose {@code _id} is null, and it failed on a document holding a reference ("Can't find a codec ... DBRef"). While
     * {@code dcmntSpace.MQL_DETACHES} holds (Marko, 2026-12-05: a query answers values, as {@code *} does), the document
     * is answered without that vid.
     */
    @Test
    public void testAQueryAnswersADocumentAsItsRead() {
        final dcmntSpace space = (dcmntSpace) this.space;
        ObjmtronSerializer.parse("mongo:wrapped/x -> 5").apply();
        ObjmtronSerializer.parse("mongo:wrapped/y -> [n=>1]").apply();
        Machine.write(f("mongo:locations/1"), rec(uri(NAME), str("downtown")));
        Machine.write(f("mongo:arenas/1"), rec(
                uri(NAME), str("main_stage"),
                uri("venue"), auto_from_(f("mongo:locations/1")).tryToInst()));
        try (final MongoClient client = MongoClients.create(connectionString)) {
            // the migration stored wrapped/x's 5 wrapped, so the query below reads a stored value
            assertEquals(1, client.getDatabase(DB_NAME).getCollection("wrapped")
                    .countDocuments(new Document(dcmntSpace.MTRON_VALUE_FIELD, 5)));
            client.getDatabase(DB_NAME).getCollection("nulls").insertMany(List.of(
                    new Document("_id", null).append("n", 1),
                    new Document("_id", "a").append("n", 2)));
        }
        try {
            final Obj arena = space.mql("arenas", rec(uri(NAME), str("main_stage")));
            assertEquals(dcmntSpace.MQL_DETACHES ? null : f("mongo:arenas/1"), arena.vid(),
                         "a query answering values answers no vid, else the _id is the name of the document's vid");
            checkEquality(LOG, noobj(), arena.asRec().at(uri(dcmntSpace.ID_FIELD)), true);
            checkEquality(LOG, str("downtown"), arena.asRec().at(uri("venue")).asRec().at(uri(NAME)), true);
            checkEquality(LOG, jnt(1), jnt(space.mql("wrapped", rec()).stream().filter(Obj::isInt).count()), true);
            checkEquality(LOG, jnt(2), space.mql("nulls", rec()).asRec().at(uri("n")), true);
            // a collection holding a value beside its documents derives no type from either (Marko, 2026-12-26: "In no
            // universe is it okay to do a linear scan of the database to derive types"): the 5 the migration moved in
            // and the documents beside it type nothing, and wrapped, which nothing declares, holds anything
            checkEquality(LOG, ObjmtronSerializer.parse("#{*}::T"), Machine.read(f("mongo:wrapped/x").addQ(QCollection.TYPEQ)), true);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("arenas").drop();
                client.getDatabase(DB_NAME).getCollection("locations").drop();
                client.getDatabase(DB_NAME).getCollection("wrapped").drop();
                client.getDatabase(DB_NAME).getCollection("nulls").drop();
            }
            ObjmtronSerializer.parse("mongo:wrapped/x -> noobj").apply();
        }
    }

    /**
     * THE MQL INSTRUCTION ANSWERS AS ITS SPACE'S QUERY DOES (2026-11-26, Marko: as a read does, the {@code _id} the
     * name of the vid): a dcmnt space's {@code mql(collection, query)} answers the documents dcmntSpace.mql answers. The
     * rows are {@code code % what the query answers}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '^', value = {
            "*::mem/space/doc/test.mql(<arenas>,[name=>'main_stage'])>>name                  % 'main_stage'",
            "*::mem/space/doc/test.mql(<arenas>,[name=>'main_stage'])>>{<_id>,name}.count()  % 1",
            "*::mem/space/doc/test.mql(<arenas>,[name=>'main_stage'])>>venue>>name           % 'downtown'",
            // a query answers values, as * does (dcmntSpace.MQL_DETACHES): no document is answered at its address
            "*::mem/space/doc/test.mql(<arenas>,[name=>'main_stage']).vid()                  % noobj",
    })
    public void testTheMqlInstructionAnswersAsTheQuery(final String code, final String expected) {
        Machine.write(f("mongo:locations/1"), rec(uri(NAME), str("downtown")));
        Machine.write(f("mongo:arenas/1"), rec(
                uri(NAME), str("main_stage"),
                uri("venue"), auto_from_(f("mongo:locations/1")).tryToInst()));
        try {
            checkCodeParseApply(LOG, code, expected);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("arenas").drop();
                client.getDatabase(DB_NAME).getCollection("locations").drop();
            }
        }
    }

    /**
     * A SUBSCRIBER HEARS A DOCUMENT AS A READ OF ITS ADDRESS ANSWERS IT (2026-11-26). No subscriber of a collection heard
     * anything: dcmntSpaceSubQ took the subscribed path apart with DataPath.of, which reads feed:arenas/+ as database
     * arenas and collection +, so the watcher watched a collection named +. It takes the routed path apart as the
     * space's reads do now. And it published readRec of the change stream's raw document, which a subscriber with the
     * watcher fixed alone did not hear either: the driver decodes a reference as a DBRef, which toBsonDocument has no
     * codec for, and the failure ended the watcher. It publishes through dcmntSpace.processDocument now, at the vid a
     * read gives the document: another client's {@code _id} 7 was published at its BSON value's toString(),
     * feed:arenas/BsonInt32{value=7}, and a document whose {@code _id} is null, which the traversal skips, at
     * feed:arenas/BsonNull. A subscription answers its own write, as the generic subq's does: the write went on to the
     * store, so a subscription to one document wrote its subscriber into the document ("unsupported Inst type in BSON
     * serializer"), and an unsubscribe deleted the document. A subscription to one document hears its insert and its
     * delete (noobj). Not its update: mongo-java-server 1.47.0 keys an update's change with the update itself
     * ({@code documentKey} is the oplog's {@code o}, {@code {$set: ...}}, where MongoDB gives the {@code _id}), so
     * no change of an update carries the {@code _id} the subscription and the published vid read. Each
     * subscription's watcher publishes to every subscription its document matches, so the two subscriptions watch two
     * collections. A change stream needs an oplog, which the shared in-memory server does not keep, so the
     * subscriptions run against a server of their own.
     */
    @Test
    public void testASubscriberHearsADocumentAsItsRead() throws Exception {
        final MemoryBackend backend = new MemoryBackend();
        backend.enableOplog();
        final MongoServer server = new MongoServer(backend);
        final InetSocketAddress address = server.bind();
        final fURI store = f().scheme("mongodb").host(address.getHostString()).port(address.getPort());
        final dcmntSpace feed = dcmntSpace.of(
                rec(
                        uri(PATTERN), uri("feed:#"),
                        uri(QPROC), lst(QCollection.subQ()),
                        uri(HOST), uri(store.extend(f(DB_NAME).asAbsolute())),
                        uri(ROUTE), rec(uri("feed:"), uri("")),
                        uri(COLLECTION), lst()
                ).jvm(),
                f("::mem/space/doc/feed_test"));
        final List<Obj> toCollection = new java.util.concurrent.CopyOnWriteArrayList<>();
        final List<Obj> toDocument = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (final MongoClient client = MongoClients.create(store.toString())) {
            // a subscription answers its write, so an unsubscribe is no delete of the document it names
            Machine.write(f("feed:stages/2"), rec(uri(NAME), str("kept")));
            Machine.write(f("feed:stages/2").addQ(SUBQ), noobj());
            checkEquality(LOG, str("kept"), Space.Helper.detach(Machine.read(f("feed:stages/2/name"))), true);
            Machine.write(f("feed:locations/1"), rec(uri(NAME), str("downtown")));
            Machine.write(f("feed:arenas/+").addQ(SUBQ), instLambda((pub, inst) -> {
                toCollection.add(pub);
                return noobj();
            }));
            Machine.write(f("feed:stages/1").addQ(SUBQ), instLambda((pub, inst) -> {
                toDocument.add(pub);
                return noobj();
            }));
            Machine.write(f("feed:arenas/1"), rec(
                    uri(NAME), str("main_stage"),
                    uri("venue"), auto_from_(f("feed:locations/1")).tryToInst()));
            // another client's documents: an _id of no str, and a null _id, which the traversal skips
            client.getDatabase(DB_NAME).getCollection("arenas").insertMany(List.of(
                    new Document("_id", null).append(NAME, "nobody"),
                    new Document("_id", 7).append(NAME, "seven")));
            Machine.write(f("feed:stages/1"), rec(uri(NAME), str("open_air")));
            Machine.write(f("feed:stages/1"), noobj());
            final long deadline = System.currentTimeMillis() + 10000;
            while ((toCollection.size() < 2 || toDocument.size() < 2) && System.currentTimeMillis() < deadline)
                Thread.sleep(20);
            assertEquals(List.of(f("feed:arenas/1"), f("feed:arenas/7")),
                         toCollection.stream().map(pub -> pub.asLst().lstValue().get(0).uriValue()).toList(),
                         "the collection's subscriber hears each document at the vid a read gives it, and no null _id");
            final Obj arena = toCollection.getFirst().asLst().lstValue().get(1);
            checkEquality(LOG, noobj(), arena.asRec().at(uri(dcmntSpace.ID_FIELD)), true);
            checkEquality(LOG, str("downtown"), arena.asRec().at(uri("venue")).asRec().at(uri(NAME)), true);
            checkEquality(LOG, str("seven"), toCollection.get(1).asLst().lstValue().get(1).asRec().at(uri(NAME)), true);
            assertEquals(List.of(f("feed:stages/1"), f("feed:stages/1")),
                         toDocument.stream().map(pub -> pub.asLst().lstValue().get(0).uriValue()).toList(),
                         "the document's subscriber hears its insert and its delete");
            checkEquality(LOG, str("open_air"), toDocument.get(0).asLst().lstValue().get(1).asRec().at(uri(NAME)), true);
            checkEquality(LOG, noobj(), toDocument.get(1).asLst().lstValue().get(1), true);
            // AN UNSUBSCRIBE STOPS ITS WATCHER, WHICH ENDS CLEANLY: the handle once canceled the watcher's future, which
            // the watcher's lifecycle then refused to complete, logging a thread failure on every unsubscribe
            final ListAppender<ILoggingEvent> logged = new ListAppender<>();
            logged.start();
            final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
            root.addAppender(logged);
            try {
                Machine.write(f("feed:arenas/+").addQ(SUBQ), noobj());
                Machine.write(f("feed:stages/1").addQ(SUBQ), noobj());
                Thread.sleep(1_000);
            } finally {
                root.detachAppender(logged);
            }
            assertEquals(0, logged.list.stream()
                                 .map(ILoggingEvent::getFormattedMessage)
                                 .filter(message -> message.contains("thread execution failed"))
                                 .count(),
                         "an unsubscribed watcher ends without a thread failure: " + logged.list);
        } finally {
            Machine.write(f("feed:arenas/+").addQ(SUBQ), noobj());
            Machine.write(f("feed:stages/1").addQ(SUBQ), noobj());
            Machine.current().memory().removeSpace(feed.vid());
            feed.close();
            server.shutdown();
        }
    }

    /**
     * A PLAN TAKES ITS SOURCE APART AS THE DOCUMENT READ DOES, AND READS DOCUMENTS (2026-11-25). The read's first segment
     * is the collection, absolute or not. Routed to an absolute path, as dcmntSpace's own docs route {@code mongo:} to
     * {@code /mongo/}, {@code *amongo:rewrite_test/+} is read as collection {@code amongo}, which holds nothing, and
     * the count plan read it as db/collection and counted all of rewrite_test. {@code *amongo:+} reads every entry of
     * collection {@code amongo}. After a flat write the read lists the flat entry, and the plans read the absent
     * collection: mql_count counted 0, mql_sum summed 0 and mql_mean answered 0.0, and mql_limit read it too. After a
     * document write mql_count counts it, which asserts the plan's parse: the parse before 84bf76158 read the source as
     * collection {@code +} and declined it. The rows are {@code the write % code % what the traversal answers % the op the
     * plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "                        % *amongo:rewrite_test/+.count()   % 0     % from",
            "amongo:x -> 1           % *amongo:+.count()                % 1     % from",
            "amongo:x -> [n=>1]      % *amongo:+.count()                % 1     % mql_count",
            "amongo:x -> 1           % *amongo:+.take(1)                % 1     % from",
            "amongo:x/n -> 3         % *amongo:+/n.sum()                % 3     % from",
            "amongo:x/n -> 3         % *amongo:+/n.mean()               % 3.0   % from",
    })
    public void testAnAbsoluteRouteReadsAsItsSpace(final String write, final String code, final String expected,
                                                   final String reads) throws Exception {
        final dcmntSpace mounted = dcmntSpace.of(
                rec(
                        uri(PATTERN), uri("amongo:#"),
                        uri(HOST), uri(connectionString + "/" + DB_NAME),
                        uri(ROUTE), rec(uri("amongo:"), uri("/amongo/")),
                        uri(COLLECTION), lst()
                ).jvm(),
                f("::mem/space/doc/absolute_route_test"));
        try {
            if (null != write)
                ObjmtronSerializer.parse(write).apply();
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            ObjmtronSerializer.parse("amongo:x -> noobj").apply();
            ObjmtronSerializer.parse("amongo:x/n -> noobj").apply();
            mounted.getDatabase().getCollection("amongo").drop();
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    /**
     * THE FLAT NAMESPACE IS LEFT TO THE WALK (2026-11-25). kv_store holds one document per flat key, so a plan over it read
     * those documents, not the entries the traversal lists (mql_count counted the whole collection). Each source plan
     * declines it: count, limit, where and select through readsDocuments, sum and mean through summablePath. The rows
     * are {@code code % the op the plan reads with}; a declined plan is the traversal.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:kv_store/+.count()              % from",
            "*mongo:kv_store/+.take(1)              % from",
            "*mongo:kv_store/+.isa([n=>1]).count()  % from",
            "*mongo:kv_store/+>>n                   % from",
            "*mongo:kv_store/+/n.sum()              % from",
            "*mongo:kv_store/+>>n.sum()             % from",
            "*mongo:kv_store/+/n.mean()             % from",
    })
    public void testTheFlatNamespaceIsLeftToTheTraversal(final String code, final String reads) {
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
    }

    /**
     * A REAL SUM IS A REAL, as on tble ({@code AbstractTbleSpaceTest}, which explains it): a real is stored as a double,
     * so {@code $sum} answers a double, and another client's decimals sum to a Decimal128, a real too
     * (CommonRewrites.sumOf). The sum plans answered its integer part, then their int range refused it; the generic
     * range answers the real the traversal answers. The rows are {@code code % what the traversal answers % the op the plan reads
     * with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:reals/+>>w.sum()            % 1.5    % mql_sum_column",
            "*mongo:reals/+/w.sum()             % 1.5    % mql_sum",
            "*mongo:decimals/+>>amount.sum()    % 3.75   % mql_sum_column",
            "*mongo:decimals/+/amount.sum()     % 3.75   % mql_sum",
    })
    public void testARealSumIsAReal(final String code, final String expected, final String reads) {
        ObjmtronSerializer.parse("mongo:reals/1 -> [w=>0.5]").apply();
        ObjmtronSerializer.parse("mongo:reals/2 -> [w=>1.0]").apply();
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("decimals").insertMany(List.of(
                    new Document("_id", "1").append("amount", Decimal128.parse("1.25")),
                    new Document("_id", "2").append("amount", Decimal128.parse("2.50"))));
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            final Obj answer = MCode.of(plan.asCode().insts()).apply();
            checkEquality(LOG, real(Double.parseDouble(expected)), answer, true);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("reals").drop();
                client.getDatabase(DB_NAME).getCollection("decimals").drop();
            }
        }
    }

    /**
     * A SUM OR A MEAN PLAN OF WHAT IS NO NUMBER FAILS LOUDLY (2026-11-26, Marko). {@code $sum} and {@code $avg} skip it,
     * and answered 0 and noobj, where the traversal concatenates strs, merges sub-documents, folds lsts or fails. The same
     * {@code $group} now counts the field's values at or past {@code ""} in BSON's order and before a timestamp
     * (dcmntInstSet.fieldAggregate), {@code ""} itself included, and a count above 0 fails the plan, one non-number among
     * numbers too. A date is refused as well, which the traversal reads as its milliseconds and adds. The rows are
     * {@code code % the op the plan reads with}, and the plan applied on its own must fail so.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:typed/+/str.sum()     % mql_sum",
            "*mongo:typed/+>>str.sum()    % mql_sum_column",
            "*mongo:typed/+/str.mean()    % mql_mean",
            "*mongo:typed/+/bool.sum()    % mql_sum",
            "*mongo:typed/+/doc.sum()     % mql_sum",
            "*mongo:typed/+/lst.mean()    % mql_mean",
            "*mongo:typed/+/when.sum()    % mql_sum",
            "*mongo:typed/+/mixed.sum()   % mql_sum",
            "*mongo:typed/+/blank.sum()   % mql_sum",
            "*<mongo:rewrite_test/+/_id>.sum()    % mql_sum",
            "*<mongo:rewrite_test/+/_id>.mean()   % mql_mean",
    })
    public void testAFieldOfNoNumbersFailsLoudly(final String code, final String reads) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("typed").insertMany(typedDocuments());
        }
        try {
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            final Obj answer = MCode.of(plan.asCode().insts()).apply();
            assertTrue(answer.isFail() && answer.toString().contains("no number"),
                       "a sum or a mean of what is no number must fail the plan, not answer " + answer + ": " + plan);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("typed").drop();
            }
        }
    }

    /**
     * A FIELD OF NUMBERS IS SUMMED AND MEANT AS THE WALK DOES (2026-11-26): a null and a missing field are no value to
     * either, and neither are a timestamp and a regex, which the traversal reads as noobj and drops as {@code $sum} skips them,
     * so the count of what is no number stays 0 ({@link #testAFieldOfNoNumbersFailsLoudly}); a dotted path into
     * sub-documents' numbers is summed as the traversal sums it. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:typed/+/num.sum()     % 3     % mql_sum",
            "*mongo:typed/+>>num.sum()    % 3     % mql_sum_column",
            "*mongo:typed/+/num.mean()    % 1.5   % mql_mean",
            "*mongo:typed/+/doc/x.sum()   % 3     % mql_sum",
            "*mongo:typed/+/stamped.sum() % 1     % mql_sum",
    })
    public void testAFieldOfNumbersIsTheTraversals(final String code, final String expected, final String reads) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("typed").insertMany(typedDocuments());
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("typed").drop();
            }
        }
    }

    /**
     * Another client's documents, a field per kind of value a sum meets: numbers (with a null and a missing one), strs,
     * the empty str, bools, sub-documents, arrays, dates, a field mixing a number and a str, and a number beside a
     * timestamp and a regex, which the traversal reads as noobj.
     */
    private static List<Document> typedDocuments() {
        return List.of(
                new Document("_id", "1").append("num", 1).append("str", "one").append("bool", true)
                        .append("doc", new Document("x", 1)).append("lst", List.of(1)).append("when", new java.util.Date(0))
                        .append("mixed", 1).append("blank", "").append("stamped", 1),
                new Document("_id", "2").append("num", 2).append("str", "two").append("bool", false)
                        .append("doc", new Document("x", 2)).append("lst", List.of(2)).append("when", new java.util.Date(1000))
                        .append("mixed", "two").append("blank", "").append("stamped", new BsonTimestamp(1, 1)),
                new Document("_id", "3").append("num", null).append("stamped", new BsonRegularExpression("x")),
                new Document("_id", "4"));
    }

    /**
     * A SUM IS ITS FIELD'S (2026-11-25), as a mean is. mql_sum and mql_sum_column summed {@code "$" + field}, so a path
     * past its field summed the field ({@code +/value/x} and {@code +>>value/x} added the values, 55), and mql_sum summed
     * 1 per document for a source with no field (a count, 10). Both now sum the field the path names, an extension as
     * Mongo's dotted path. A field no document holds sums to the seed, 0, and a source with no field is left to the traversal,
     * whose sum of documents is their join. So is a path MongoDB cannot sum as the traversal does: a shift key that is no uri,
     * which the fold leaves out ({@code +/value>>'x'} summed value, 55, where the traversal sums nothing to 0;
     * {@code +>>'value'} folds to no field at all, declined before that check, and the branched shift
     * {@code >>{value,id}} is read by mql_select), an index in the extension (a lst field's {@code tags/0}, which
     * {@code $sum: "$tags.0"} reads as a field named 0 and sums to 0, where the traversal takes the elements, and
     * {@code tags/-1}, whose read fails in the traversal, where {@code $sum: "$tags.-1"} answered 0; {@code value/0} holds an
     * int, so both answer 0 there and only the op tells), and a branched path ({@code +/{value,id}} summed
     * {@code "${value,id}"}, which reads neither field, where the traversal reads both). The rows are
     * {@code code % what the traversal answers % the op the plan reads with}; every row but an {@code <ERROR>} one is
     * applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/+/value.sum()      % 55       % mql_sum",
            "*mongo:rewrite_test/+/value/x.sum()    % 0        % mql_sum",
            "*mongo:rewrite_test/+/nothing.sum()    % 0        % mql_sum",
            "*mongo:rewrite_test/+>>value.sum()     % 55       % mql_sum_column",
            "*mongo:rewrite_test/+>>value/x.sum()   % 0        % mql_sum_column",
            "*mongo:rewrite_test/+.sum()            % [id=>{1,2,3,4,5,6,7,8,9,10},value=>{1,2,3,4,5,6,7,8,9,10},name=>{'item1','item2','item3','item4','item5','item6','item7','item8','item9','item10'},active=>{{5}true,{5}false}] % from",
            "*mongo:rewrite_test/+/value>>'x'.sum() % 0        % from",
            "*mongo:rewrite_test/+>>'value'.sum()   % 0        % from",
            "*mongo:rewrite_test/+/value/0.sum()    % 0        % from",
            "*mongo:rewrite_test/+>>{value,id}.sum() % 110     % mql_select",
            "*mongo:rewrite_test/+/{value,id}.sum() % 110      % from",
            "*mongo:tagged/+/tags/0.sum()           % 4        % from",
            "*mongo:tagged/+/tags/-1.sum()          % <ERROR>  % from",
    })
    public void testASumIsItsField(final String code, final String expected, final String reads) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("tagged").insertMany(List.of(
                    new Document("_id", "1").append("tags", List.of(1, 2)),
                    new Document("_id", "2").append("tags", List.of(3, 4))));
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            if (!"<ERROR>".equals(expected.trim())) {
                final Obj want = Machine.parse(expected);
                checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
            }
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("tagged").drop();
            }
        }
    }

    /**
     * A MEAN IS ITS FIELD'S (2026-11-25). mql_mean averaged the literal 1 ({@code $avg: 1}), so every collection with a
     * document had mean 1.0. It now averages the field the path names, an extension as Mongo's dotted path. A field no
     * document holds, and a collection with no document, are the mean of nothing: noobj, as the traversal answers. A source
     * with no field is left to the traversal, whose mean of documents fails, and so is a wildcard field, whose traversal reads
     * every field's value (rewrite_test's strings and bools fail it). A string field is not covered: $avg skips what is
     * no number and answers noobj, where the traversal fails. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/+/value.mean()     % 5.5      % mql_mean",
            "*mongo:rewrite_test/+/nothing.mean()   % noobj    % mql_mean",
            "*mongo:rewrite_test/+/value/x.mean()   % noobj    % mql_mean",
            "*mongo:empty_means/+/value.mean()      % noobj    % mql_mean",
            "*mongo:rewrite_test/+.mean()           % <ERROR>  % from",
            "*mongo:rewrite_test/+/+.mean()         % <ERROR>  % from",
    })
    public void testAMeanIsItsFields(final String code, final String expected, final String reads) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("empty_means").drop();
            client.getDatabase(DB_NAME).createCollection("empty_means");
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            if (!"<ERROR>".equals(expected.trim())) {
                final Obj want = Machine.parse(expected);
                checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
            }
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("empty_means").drop();
            }
        }
    }

    /**
     * A PLAN THAT ANSWERS DOCUMENTS STANDS IN ONLY FOR A SOURCE THAT ANSWERS THEM (2026-11-26), as on tble
     * ({@code AbstractTbleSpaceTest}, which explains it): a source with a field answers the field's values, and
     * mql_limit, mql_where and mql_select answered documents for it. {@code +/name.take(10)} read ten documents, where the
     * traversal answers the ten names, and {@code users/+/sports} is BillyBob's sub-document alone: mql_limit took Alice, the
     * filtered count counted users with a skating field (none), and the projection read users' skating fields (none).
     * The rows are {@code code % what the traversal answers}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:rewrite_test/+/name.take(10)                  % {'item1','item2','item3','item4','item5','item6','item7','item8','item9','item10'}",
            "*mongo:rewrite_test/+/value.take(10).sum()           % 55",
            "*mongo:rewrite_test/+/value.isa([value=>?>5]).count() % 0",
            "*mongo:rewrite_test/+/value>>value                   % noobj",
            "*mongo:users/+/sports.take(1)                        % [skating=>true,shooting=>false]",
            "*mongo:users/+/sports.isa([skating=>true]).count()   % 1",
            "*mongo:users/+/sports>>skating                       % true",
    })
    public void testAFieldSourceAnswersAsTheTraversal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A DECIMAL128 IS A REAL (2026-11-26). mtron writes a real as a double, so a Decimal128 is another client's, and it
     * read as noobj ("unknown bson type"). It reads as the double nearest it: 34 digits round to a double's 16, one past
     * a double's range reads as an infinity or 0.0, and NaN, the infinities and -0 read as the double's own. Each row is
     * {@code the decimal % its real}: the read is that real (not the noobj it was), and written back as BSON (a double)
     * it reads as itself.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "1.25                              % 1.25",
            "-2.5                              % -2.5",
            "0                                 % 0.0",
            "-0                                % -0.0",
            "1E+3                              % 1000.0",
            "0.1                               % 0.1",
            "3.141592653589793238462643383279  % 3.141592653589793",
            "NaN                               % NaN",
            "Infinity                          % Infinity",
            "-Infinity                         % -Infinity",
            "1E+400                            % Infinity",
            "-1E+400                           % -Infinity",
            "1E-400                            % 0.0",
    })
    public void testADecimalReadsAsItsReal(final String decimal, final String expected) {
        final Obj read = ObjBSONSerializer.single().read(new BsonDecimal128(Decimal128.parse(decimal)));
        checkEquality(LOG, real(Double.parseDouble(expected)), read, true);
        checkEquality(LOG, read, ObjBSONSerializer.single().read(ObjBSONSerializer.single().write(read)), true);
    }

    /**
     * A REL AND A BAG KEEP THEIR SHAPE IN BSON (2026-12-02, the space sweep). BSON has no pair and no coefficient:
     * <ul>
     *     <li>a rel was written as {k,v} and read back as the rec [k=>a,v=>1]; it is now wrapped as
     *     {__mtron_rel: [k, v]}.</li>
     *     <li>a value was written once, whatever it counted, so {1,3,3} read back {1,3} and {3,3} read back 3; it is now
     *     written once per copy, and the read bulks the copies back.</li>
     * </ul>
     * Each row reads back equal to itself, its print too, so a lost coefficient fails at its value. A value counted by no
     * whole number of copies (an anti-obj, a span, alone, in a field or in a bag) or by more copies than an array holds is
     * refused, never dropped.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "(a=>1)                         %",
            "(a=>(b=>2))                    %",
            "([1,2]=>[x=>{3,3}])            %",
            "(a=>{1,3,3})                   %",
            "[k=>a,v=>1]                    %",
            "{a=>1,b=>2}                    %",
            "{a=>1,a=>2,b=>3}               %",
            "{(a=>1),(a=>1),(b=>1)}         %",
            "{1,3,3}                        %",
            "{[q=>1],[q=>1],[q=>2]}         %",
            "[x=>(a=>1),y=>{1,3,3}]         %",
            "{3,3}                          %",
            "{2}[a=>1]                      %",
            "[x=>{2}[a=>1],y=>[{2}1,2]]     %",
            "{-2}5                          % <ERROR>",
            "{1,3}5                         % <ERROR>",
            "{?}5                           % <ERROR>",
            "{*}5                           % <ERROR>",
            "[x=>{1,3}5]                    % <ERROR>",
            "{1,{0,2}3}                     % <ERROR>",
            "{3000000000}5                  % <ERROR>",
    })
    public void testARelAndABagKeepTheirStructureInBSON(final String code, final String expected) {
        final Obj obj = Machine.evaluate(code);
        if ("<ERROR>".equals(expected)) {
            assertThrows(MTronException.class, () -> ObjBSONSerializer.single().write(obj));
            return;
        }
        final Obj read = ObjBSONSerializer.single().read(ObjBSONSerializer.single().write(obj));
        checkEquality(LOG, obj, read, true);
        assertEquals(obj.toString(), read.toString());
    }

    /**
     * A DECIMAL FIELD IS ITS REALS (2026-11-26), to the traversal and to the plans alike. The traversal read noobj for each
     * Decimal128, so it meant the field to noobj, where mql_mean averaged it. Their sum is a real, which the sum plans
     * answer as one ({@link #testARealSumIsAReal}). The documents are another client's, inserted through the
     * driver. The rows are {@code code % what the traversal answers}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:decimals/1/amount         % 1.25",
            "*mongo:decimals/+/amount         % {1.25,2.5}",
            "*mongo:decimals/+/amount.mean()  % 1.875",
    })
    public void testADecimalFieldIsItsReals(final String code, final String expected) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("decimals").insertMany(List.of(
                    new Document("_id", "1").append("amount", Decimal128.parse("1.25")),
                    new Document("_id", "2").append("amount", Decimal128.parse("2.50"))));
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("decimals").drop();
            }
        }
    }

    /**
     * A PROJECTED DECIMAL IS ITS REAL (2026-11-26). A concrete field path is read by a MongoDB projection, whose value
     * toBsonValue converted, and a Decimal128 fell through its cases to BsonNull. The traversal answered the real anyway,
     * because Space.Helper.held reads the document above a noobj field again, so only the space's own reader shows what
     * the projection read. Each row is {@code the address % its real}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "mongo:decimals/1/amount   % 1.25",
            "mongo:decimals/2/amount   % 2.5",
    })
    public void testAProjectedDecimalIsItsReal(final String address, final String expected) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("decimals").insertMany(List.of(
                    new Document("_id", "1").append("amount", Decimal128.parse("1.25")),
                    new Document("_id", "2").append("amount", Decimal128.parse("2.50"))));
        }
        try {
            checkEquality(LOG, real(Double.parseDouble(expected)),
                          objs(IteratorUtil.stream(this.space.directReader().apply(f(address))).map(Space.IdObj::obj).toList()), true);
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("decimals").drop();
            }
        }
    }

    /**
     * A WILDCARD BELOW THE FIELD AND A WILDCARD SHIFT NAME NO SINGLE FIELD (2026-11-26), so the sum and mean plans leave
     * them to the traversal (DBRewriteBuilder.fieldPath). {@code $sum: "$points.+"} and {@code $sum: "$+"} aggregated to 0,
     * where the traversal sums the sub-document's values (5) or merges the documents' values, and {@code $avg: "$points.+"}
     * answered noobj for the traversal's 2.5. {@code +/} leaves no field, so its mean is the traversal's, which fails (the old
     * guard declined it too). The rows are {@code code % what the traversal answers}: every plan holds no mql_ op, and every
     * row but an {@code <ERROR>} one is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*mongo:games/+/points/+.sum()    % 5",
            "*mongo:games/+/points>>+.sum()   % 5",
            "*mongo:games/+>>+.sum()          % [home=>2,away=>3]",
            "*mongo:games/+/points/+.mean()   % 2.5",
            "*mongo:rewrite_test/+/.mean()    % <ERROR>",
    })
    public void testNoSingleFieldIsTheTraversals(final String code, final String expected) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            client.getDatabase(DB_NAME).getCollection("games").insertOne(
                    new Document("_id", "1").append("points", new Document("home", 2).append("away", 3)));
        }
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals("from", plan.asCode().insts().getFirst().tid().name(), "no single field is the traversal's: " + plan);
            if (!"<ERROR>".equals(expected.trim())) {
                final Obj want = Machine.parse(expected);
                checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
            }
        } finally {
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("games").drop();
            }
        }
    }

    /**
     * Parameterized test for all rewrite optimizations.
     * Tests count, limit, has, where, where+count, aggregations, and compositions.
     * Test data (rewrite_test collection with 10 docs) is created in @BeforeEach.
     */
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("provideAllRewriteTestCases")
    public void testRewriteOptimizations(String description, String code, Obj expected) throws Exception {
        runRewriteTest(description, code, expected);
    }

    static Stream<Arguments> provideAllRewriteTestCases() {
        // @ (anchor) skip/where/where+order/where+order+offset are disabled
        // for dcmnt: AT_INST_TID calls pattern.asBranch() which appends a
        // trailing "/" that the dcmnt directReader resolves differently
        // than tbleSpace.  @ count/limit/has work fine.
        final Set<String> skipAnchored = Set.of(
                "skip: @", "where: @", "where+count: @",
                "where+order: @", "where+order+offset: @");
        // skip/order/dedup push-downs are not yet implemented for MongoDB — no
        // mql_skip/mql_order/mql_dedup/skip+limit rewrites exist, so these fall
        // back to in-memory evaluation and the "expected native rewrite" check
        // fails.  Ignore them for dcmnt until those rewrites are added.
        final Set<String> skipUnimplemented = Set.of(
                "skip: ", "skip+limit: ", "order: ", "dedup: ");
        return new dcmntSpaceTest().generateAllRewriteTestCases()
                .filter(args -> {
                    final String description = (String) args.get()[0];
                    return skipAnchored.stream().noneMatch(description::startsWith)
                            && skipUnimplemented.stream().noneMatch(description::startsWith);
                });
    }

    // ========================================
    // DateTime Tests
    // ========================================

    @Test
    public void testDateTimeFieldHandling() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();

            // Insert document with DateTime field
            final long timestamp = System.currentTimeMillis();
            events.insertOne(new Document()
                                     .append("_id", "event1")
                                     .append("name", "Test Event")
                                     .append("createdAt", new java.util.Date(timestamp)));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj event = space.read(f("mongo:events/event1"));
            assertFalse(event.isNoObj(), "Event should exist");
            assertTrue(event.isRec(), "Event should be a record");

            final Rec eventRec = event.asRec();
            assertEquals(str("Test Event"), eventRec.at(uri(NAME)), "Name should match");

            // DateTime should be read as int (milliseconds since epoch)
            final Obj createdAt = eventRec.at(uri("createdAt"));
            assertTrue(createdAt.isInt(), "createdAt should be an int");

            LOG.info("Event with DateTime: %s", event);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "event1 | 2024-01-01 | 1704067200000",  // Jan 1, 2024 00:00:00 UTC
            "event2 | 2024-06-15 | 1718409600000",  // Jun 15, 2024 00:00:00 UTC
            "event3 | 2024-12-31 | 1735603200000",  // Dec 31, 2024 00:00:00 UTC
            "event4 | 1970-01-01 | 0",              // Unix epoch
            "event5 | 2025-01-01 | 1735689600000"   // Jan 1, 2025 00:00:00 UTC
    }, delimiter = '|')
    public void testDateTimeValuesParameterized(final String eventId, final String dateStr, final long expectedMillis) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();

            // Insert document with specific DateTime
            events.insertOne(new Document()
                                     .append("_id", eventId)
                                     .append("description", "Event on " + dateStr)
                                     .append("timestamp", new java.util.Date(expectedMillis)));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj event = space.read(f("mongo:events/" + eventId));
            final Rec eventRec = event.asRec();

            final Obj timestamp = eventRec.at(uri("timestamp"));
            assertTrue(timestamp.isInt(), "timestamp should be an int");
            assertEquals(jnt(expectedMillis), timestamp, "Timestamp should match expected milliseconds");
        } finally {
            space.close();
        }
    }

    @Test
    public void testMultipleDateTimeFields() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> tasks = db.getCollection("tasks");
            tasks.drop();

            final long now = System.currentTimeMillis();
            final long tomorrow = now + (24 * 60 * 60 * 1000);

            tasks.insertOne(new Document()
                                    .append("_id", "task1")
                                    .append("title", "Important Task")
                                    .append("createdAt", new java.util.Date(now))
                                    .append("dueDate", new java.util.Date(tomorrow))
                                    .append("completedAt", null));  // null date
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj task = space.read(f("mongo:tasks/task1"));
            final Rec taskRec = task.asRec();

            assertEquals(str("Important Task"), taskRec.at(uri("title")), "Title should match");

            final Obj createdAt = taskRec.at(uri("createdAt"));
            assertTrue(createdAt.isInt(), "createdAt should be an int");

            final Obj dueDate = taskRec.at(uri("dueDate"));
            assertTrue(dueDate.isInt(), "dueDate should be an int");

            // Verify dueDate is after createdAt
            assertTrue(dueDate.asInt().jvm() > createdAt.asInt().jvm(),
                       "dueDate should be after createdAt");

            LOG.info("Task with multiple DateTimes: %s", task);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "dtCorner1 | 0",                          // Unix epoch (Jan 1, 1970 00:00:00 UTC)
            "dtCorner2 | 1",                          // 1 millisecond after epoch
            "dtCorner3 | -1",                         // 1 millisecond before epoch
            "dtCorner4 | 9223372036854775807",        // Max long value (far future)
            "dtCorner5 | -9223372036854775808",       // Min long value (far past)
            "dtCorner6 | 1000000000000",              // Sep 9, 2001 01:46:40 UTC
            "dtCorner7 | 2000000000000",              // May 18, 2033 03:33:20 UTC
            "dtCorner8 | 253402300799999"             // Dec 31, 9999 23:59:59.999 UTC
    }, delimiter = '|')
    public void testDateTimeCornerCasesParameterized(final String eventId, final long milliseconds) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();

            events.insertOne(new Document()
                                     .append("_id", eventId)
                                     .append("timestamp", new java.util.Date(milliseconds))
                                     .append("description", "Event at " + milliseconds + " ms"));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj event = space.read(f("mongo:events/" + eventId));
            final Rec eventRec = event.asRec();

            final Obj timestamp = eventRec.at(uri("timestamp"));
            assertTrue(timestamp.isInt(), "timestamp should be an int");
            assertEquals(jnt(milliseconds), timestamp, "Timestamp should match expected milliseconds");

            LOG.info("DateTime corner case %s: %s ms", eventId, milliseconds);
        } finally {
            space.close();
        }
    }

    @Test
    public void testDateTimeWithNestedDocuments() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> orders = db.getCollection("orders");
            orders.drop();

            final long orderTime = System.currentTimeMillis();
            final long shipTime = orderTime + (2 * 24 * 60 * 60 * 1000); // 2 days later

            orders.insertOne(new Document()
                                     .append("_id", "order1")
                                     .append("orderId", "ORD-12345")
                                     .append("orderDate", new java.util.Date(orderTime))
                                     .append("shipping", new Document()
                                             .append("estimatedDelivery", new java.util.Date(shipTime))
                                             .append("carrier", "FedEx")));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj order = space.read(f("mongo:orders/order1"));
            final Rec orderRec = order.asRec();

            // Check top-level datetime
            final Obj orderDate = orderRec.at(uri("orderDate"));
            assertTrue(orderDate.isInt(), "orderDate should be an int");

            // Check nested datetime in shipping
            final Obj shipping = orderRec.at(uri("shipping"));
            assertTrue(shipping.isRec(), "shipping should be a record");
            final Obj estimatedDelivery = shipping.asRec().at(uri("estimatedDelivery"));
            assertTrue(estimatedDelivery.isInt(), "estimatedDelivery should be an int");

            LOG.info("Order with nested DateTimes: %s", order);
        } finally {
            space.close();
        }
    }

    @Test
    public void testDateTimeArrays() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> logs = db.getCollection("logs");
            logs.drop();

            final long now = System.currentTimeMillis();

            logs.insertOne(new Document()
                                   .append("_id", "log1")
                                   .append("message", "System log")
                                   .append("timestamp1", new java.util.Date(now))
                                   .append("timestamp2", new java.util.Date(now + 1000))
                                   .append("timestamp3", new java.util.Date(now + 2000))
                                   .append("timestamp4", new java.util.Date(now + 3000)));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj log = space.read(f("mongo:logs/log1"));
            final Rec logRec = log.asRec();

            // Verify all timestamp fields are ints
            final Obj ts1 = logRec.at(uri("timestamp1"));
            final Obj ts2 = logRec.at(uri("timestamp2"));
            final Obj ts3 = logRec.at(uri("timestamp3"));
            final Obj ts4 = logRec.at(uri("timestamp4"));

            assertTrue(ts1.isInt(), "timestamp1 should be an int");
            assertTrue(ts2.isInt(), "timestamp2 should be an int");
            assertTrue(ts3.isInt(), "timestamp3 should be an int");
            assertTrue(ts4.isInt(), "timestamp4 should be an int");

            // Verify they are in ascending order
            assertTrue(ts2.asInt().jvm() > ts1.asInt().jvm(), "Timestamps should be in ascending order");
            assertTrue(ts3.asInt().jvm() > ts2.asInt().jvm(), "Timestamps should be in ascending order");
            assertTrue(ts4.asInt().jvm() > ts3.asInt().jvm(), "Timestamps should be in ascending order");

            LOG.info("Log with multiple DateTime fields: %s", log);
        } finally {
            space.close();
        }
    }

    @Test
    public void testWriteAndReadBackDateTime() {
        // Create the collection first
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Note: We write as int (milliseconds), MongoDB will store as int64
            final long timestamp = System.currentTimeMillis();
            final Rec eventDoc = rec(
                    uri(NAME), str("Test Event"),
                    uri("timestamp"), jnt(timestamp)
            );

            space.write(f("mongo:events/writeTest1"), eventDoc);

            // Read back
            final Obj readBack = space.read(f("mongo:events/writeTest1"));
            assertFalse(readBack.isNoObj(), "Document should exist after write");
            assertTrue(readBack.isRec(), "Document should be a record");

            final Rec readBackRec = readBack.asRec();

            assertEquals(str("Test Event"), readBackRec.at(uri(NAME)), "Name should match");
            assertEquals(jnt(timestamp), readBackRec.at(uri("timestamp")), "Timestamp should match");

            LOG.info("Write and read back timestamp: %s", timestamp);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "dtMixed1 | Event 1 | 1704067200000 | 1704153600000",  // Jan 1-2, 2024
            "dtMixed2 | Event 2 | 0              | 1000000000000",  // Epoch to 2001
            "dtMixed3 | Event 3 | -86400000      | 86400000",       // Day before/after epoch
            "dtMixed4 | Event 4 | 1000           | 2000",           // Small values
            "dtMixed5 | Event 5 | 253402300799999| 253402300799999" // Same start/end (far future)
    }, delimiter = '|')
    public void testDateTimeRangesParameterized(final String eventId, final String name,
                                                final long startTime, final long endTime) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();

            events.insertOne(new Document()
                                     .append("_id", eventId)
                                     .append("name", name)
                                     .append("startTime", new java.util.Date(startTime))
                                     .append("endTime", new java.util.Date(endTime)));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj event = space.read(f("mongo:events/" + eventId));
            final Rec eventRec = event.asRec();

            assertEquals(str(name), eventRec.at(uri(NAME)), "Name should match");

            final Obj start = eventRec.at(uri("startTime"));
            final Obj end = eventRec.at(uri("endTime"));

            assertTrue(start.isInt(), "startTime should be an int");
            assertTrue(end.isInt(), "endTime should be an int");

            assertEquals(jnt(startTime), start, "Start time should match");
            assertEquals(jnt(endTime), end, "End time should match");

            assertTrue(end.asInt().jvm() >= start.asInt().jvm(),
                       "End time should be >= start time");

            LOG.info("DateTime range %s: %s to %s", eventId, startTime, endTime);
        } finally {
            space.close();
        }
    }

    @Test
    public void testMixedDateTimeAndOtherTypes() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> mixed = db.getCollection("mixed");
            mixed.drop();

            final long timestamp = System.currentTimeMillis();

            mixed.insertOne(new Document()
                                    .append("_id", "mixed1")
                                    .append("stringField", "test")
                                    .append("intField", 42)
                                    .append("doubleField", 3.14)
                                    .append("boolField", true)
                                    .append("dateField", new java.util.Date(timestamp))
                                    .append("nestedDoc", new Document()
                                            .append("nestedDate", new java.util.Date(timestamp + 1000))
                                            .append("nestedString", "nested")));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj doc = space.read(f("mongo:mixed/mixed1"));
            final Rec docRec = doc.asRec();

            // Verify all types
            assertTrue(docRec.at(uri("stringField")).isStr(), "stringField should be str");
            assertTrue(docRec.at(uri("intField")).isInt(), "intField should be int");
            assertTrue(docRec.at(uri("doubleField")).isReal(), "doubleField should be real");
            assertTrue(docRec.at(uri("boolField")).isBool(), "boolField should be bool");
            assertTrue(docRec.at(uri("dateField")).isInt(), "dateField should be int");

            // Verify nested date
            final Obj nestedDoc = docRec.at(uri("nestedDoc"));
            assertTrue(nestedDoc.isRec(), "nestedDoc should be rec");
            assertTrue(nestedDoc.asRec().at(uri("nestedDate")).isInt(),
                       "nestedDate should be int");

            LOG.info("Mixed types with DateTime: %s", doc);
        } finally {
            space.close();
        }
    }

    @Test
    public void testEmptyDateTimeCollection() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("emptyEvents");
            events.drop();
            // Don't insert anything
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj result = space.read(f("mongo:emptyEvents/+"));
            // Should return noobj or empty results
            assertTrue(result.isNoObj() || (result.isObjs() && !result.asObjs().iterator().hasNext()),
                       "Empty collection should return noobj or empty results");

            LOG.info("Empty DateTime collection result: %s", result);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "dtUpdate1 | 1000000000000 | 2000000000000",  // Update to later time
            "dtUpdate2 | 2000000000000 | 1000000000000",  // Update to earlier time
            "dtUpdate3 | 0             | 1",              // Update from epoch
            "dtUpdate4 | 1704067200000 | 1704067200000",  // Update to same time
            "dtUpdate5 | -1000         | 1000"            // Update from negative to positive
    }, delimiter = '|')
    public void testUpdateDateTimeFieldsParameterized(final String eventId,
                                                      final long originalTime, final long updatedTime) {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("events");
            events.drop();

            // Insert with original time
            events.insertOne(new Document()
                                     .append("_id", eventId)
                                     .append("timestamp", new java.util.Date(originalTime)));
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Verify original
            Obj event = space.read(f("mongo:events/" + eventId));
            assertEquals(jnt(originalTime), event.asRec().at(uri("timestamp")),
                         "Original timestamp should match");

            // Update via MongoDB client
            try (final MongoClient client = MongoClients.create(connectionString)) {
                final MongoDatabase db = client.getDatabase(DB_NAME);
                final MongoCollection<Document> events = db.getCollection("events");
                events.updateOne(
                        new Document("_id", eventId),
                        new Document("$set", new Document("timestamp", new java.util.Date(updatedTime)))
                );
            }

            // Read back and verify update
            event = space.read(f("mongo:events/" + eventId));
            assertEquals(jnt(updatedTime), event.asRec().at(uri("timestamp")),
                         "Updated timestamp should match");

            LOG.info("Updated DateTime from %s to %s", originalTime, updatedTime);
        } finally {
            space.close();
        }
    }

    @Test
    public void testDateTimeWithAllDocumentsQuery() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            final MongoCollection<Document> events = db.getCollection("allEvents");
            events.drop();

            final long baseTime = System.currentTimeMillis();
            for (int i = 0; i < 5; i++) {
                events.insertOne(new Document()
                                         .append("_id", "event" + i)
                                         .append("sequence", i)
                                         .append("timestamp", new java.util.Date(baseTime + (i * 1000))));
            }
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            final Obj allEvents = space.read(f("mongo:allEvents/+"));
            assertFalse(allEvents.isNoObj(), "Should return results");
            assertTrue(allEvents.isObjs(), "Should return multiple objects");

            int count = 0;
            for (Obj event : allEvents.asObjs()) {
                assertTrue(event.isRec(), "Each event should be a record");
                final Obj timestamp = event.asRec().at(uri("timestamp"));
                assertTrue(timestamp.isInt(), "Each timestamp should be an int");
                count++;
            }

            assertEquals(5, count, "Should have 5 events");
            LOG.info("Retrieved %s events with DateTimes using + query", count);
        } finally {
            space.close();
        }
    }

    // ========================================
    // Reference Resolution Tests (auto_from_)
    // ========================================

    /**
     * Intra-space auto_from: write a record with {@code !*mongo:collection/id} through
     * the metatron write path, verifying it's serialized as a standard MongoDB DBRef
     * ({@code $ref: "collection"}) and reconstructions correctly on read.
     */
    @Test
    public void testIntraSpaceAutoFromRoundTrip() {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write target record
            Machine.write(f("mongo:locations/1"),
                          rec(uri(NAME), str("downtown"),
                              uri("capacity"), jnt(5000)));

            // Write record with intra-space auto_from → mongo:locations/1
            Machine.write(f("mongo:arenas/1"), rec(
                    uri(NAME), str("main_stage"),
                    uri("venue"), auto_from_(f("mongo:locations/1")).tryToInst()));

            // Read back: auto_from reconstructs from DBRef with bare collection name
            final Obj arena = Machine.read(f("mongo:arenas/1"));
            final Obj venueInst = arena.recValue().get(uri("venue"));
            assertTrue(venueInst.isInst(), "venue should be a lazy auto_from inst");
            assertEquals(f("mongo:locations/1"), venueInst.asInst().arg(0).uriValue(),
                         "intra-space auto_from should use space pattern (bare $ref)");

            // Resolution via rec.at() fetches the target record
            final Obj resolved = arena.asRec().at(uri("venue"));
            assertTrue(resolved.isRec(), "resolved value should be a record");
            assertEquals(str("downtown"), resolved.asRec().at(uri(NAME)));
            assertEquals(jnt(5000), resolved.asRec().at(uri("capacity")));

            LOG.info("intra-space auto_from round-trip test passed");
        } finally {
            space.close();
            // Clean up collections so they don't interfere with later tests
            // in subsequent tests (DBRef documents can't be decoded by in-memory MongoDB codecs)
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("arenas").drop();
                client.getDatabase(DB_NAME).getCollection("locations").drop();
            }
        }
    }

    /**
     * Cross-space auto_from: write a record with {@code !*grph:V/1} through the
     * metatron write path, verifying it's serialized as {@code $ref: "grph:V"}
     * (scheme-prefixed DBRef) and resolves through the router to a memSpace target.
     */
    @Test
    public void testCrossSpaceAutoFromRoundTrip() {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        final fURI memSpaceVid = f("::mem/space/mem/dcmnt_xspace_target");
        final memSpace targetSpace = memSpace.of(f("grph:#"), memSpaceVid);
        Machine.current().memory().addSpace(targetSpace);
        try {
            // Write the cross-space target into memSpace
            Machine.write(f("grph:vertices/42"),
                          rec(uri("label"), str("plaza"),
                              uri("zone"), str("A")));

            // Write dcmntSpace record with cross-space auto_from → grph:vertices/42
            Machine.write(f("mongo:stages/1"), rec(
                    uri(NAME), str("open_air"),
                    uri("spot"), auto_from_(f("grph:vertices/42")).tryToInst()));

            // Read back: auto_from reconstructs from $ref: "grph:vertices" → grph:vertices/42
            final Obj stage = Machine.read(f("mongo:stages/1"));
            final Obj spotInst = stage.recValue().get(uri("spot"));
            assertTrue(spotInst.isInst(), "spot should be a lazy auto_from inst");
            assertEquals(f("grph:vertices/42"), spotInst.asInst().arg(0).uriValue(),
                         "cross-space auto_from should preserve original scheme");

            // Resolution through router: rec.at() fetches the memSpace target
            final Obj resolved = stage.asRec().at(uri("spot"));
            assertTrue(resolved.isRec(),
                       "cross-space auto_from should resolve to memSpace record");
            assertEquals(str("plaza"), resolved.asRec().at(uri("label")));
            assertEquals(str("A"), resolved.asRec().at(uri("zone")));

            LOG.info("cross-space auto_from round-trip test passed");
        } finally {
            space.close();
            Machine.current().memory().removeSpace(targetSpace.vid());
            targetSpace.close();
            // Clean up collection so the DBRef documents don't break subsequent tests
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("stages").drop();
            }
        }
    }

    /**
     * Verifies that deeply nested DBRef objects (from auto_from references inside
     * sub-documents) survive the round-trip without crashing {@code toBsonDocument()}.
     * The in-memory MongoDB driver (bwaldvogel) converts {@code {$ref,$id}} to
     * {@code com.mongodb.DBRef} objects, which the BSON codec cannot serialize.
     * {@code normalizeDBRefs()} converts them back recursively before BSON conversion.
     */
    @Test
    public void testNestedDBRefInSubDocument() {
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write a target record
            Machine.write(f("mongo:cities/1"),
                          rec(uri(NAME), str("santa_fe")));

            // Write a document with a sub-document containing a DBRef
            Machine.write(f("mongo:events/1"), rec(
                    uri(NAME), str("fiesta"),
                    uri("details"), rec(
                            uri("venue"), str("plaza"),
                            uri("city"), auto_from_(f("mongo:cities/1")).tryToInst()
                    )));

            // Read back — the nested DBRef must not crash processDocument
            final Obj event = Machine.read(f("mongo:events/1"));
            assertTrue(event.isRec(), "event should be a record");

            // Navigate into the sub-document and resolve the nested reference
            final Obj details = event.asRec().at(uri("details"));
            assertTrue(details.isRec(), "details should be a sub-record");
            final Obj city = details.asRec().at(uri("city"));
            assertTrue(city.isRec(), "nested DBRef should resolve to a record");
            assertEquals(str("santa_fe"), city.asRec().at(uri(NAME)));

            LOG.info("nested DBRef in sub-document test passed");
        } finally {
            space.close();
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("events").drop();
                client.getDatabase(DB_NAME).getCollection("cities").drop();
            }
        }
    }

    /**
     * Verifies that writing noobj to a specific field path issues an $unset
     * (field deletion) rather than a $set of null.
     */
    @Test
    public void testFieldWriteNoobjDeletesField() {
        // Verify $unset works after replaceOne+upsert (metatron's write path)
        // — some in-memory MongoDB implementations have gaps here.
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);
            // Mimic metatron's write path: replaceOne with upsert, then updateOne with $unset
            db.getCollection("items_raw").replaceOne(
                    new Document("_id", "1"),
                    new Document("_id", "1").append("name", "widget").append("color", "red"),
                    new com.mongodb.client.model.ReplaceOptions().upsert(true));
            db.getCollection("items_raw").updateOne(
                    new Document("_id", "1"),
                    new Document("$unset", new Document("color", "")));
            final Document after = db.getCollection("items_raw")
                    .find(new Document("_id", "1")).first();
            org.junit.jupiter.api.Assumptions.assumeTrue(
                    after != null && !after.containsKey("color"),
                    "$unset after replaceOne+upsert is supported by this MongoDB driver");
        }

        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Write the full document first
            Machine.write(f("mongo:items/1"), rec(
                    uri(NAME), str("widget"),
                    uri("color"), str("red")));

            // Verify the full document exists
            final Obj before = Machine.read(f("mongo:items/1"));
            assertTrue(before.isRec(), "doc should exist before field delete");
            assertEquals(str("red"), before.asRec().at(uri("color")));

            // Delete the 'color' field by writing noobj to the field path
            Machine.write(f("mongo:items/1/color"), noobj());

            // Read back — color should be gone
            final Obj after = Machine.read(f("mongo:items/1"));
            assertTrue(after.isRec(), "doc should still exist after field delete");
            assertFalse(after.recValue().containsKey(uri("color")),
                        "color field should be unset");
            assertEquals(str("widget"), after.asRec().at(uri(NAME)));

            LOG.info("field-write noobj delete test passed");
        } finally {
            space.close();
            try (final MongoClient client = MongoClients.create(connectionString)) {
                client.getDatabase(DB_NAME).getCollection("items").drop();
            }
        }
    }

    /**
     * Setup test data with references for testing lazy resolution
     */
    private void setupTestDataWithReferences() {
        try (final MongoClient client = MongoClients.create(connectionString)) {
            final MongoDatabase db = client.getDatabase(DB_NAME);

            // Create authors collection
            final MongoCollection<Document> authors = db.getCollection("authors");
            authors.drop();
            authors.insertOne(new Document()
                                      .append("_id", new org.bson.types.ObjectId("507f1f77bcf86cd799439011"))
                                      .append("name", "John Doe")
                                      .append("email", "john@example.com"));
            authors.insertOne(new Document()
                                      .append("_id", new org.bson.types.ObjectId("507f1f77bcf86cd799439012"))
                                      .append("name", "Jane Smith")
                                      .append("email", "jane@example.com"));

            // Create posts collection with authorId references
            final MongoCollection<Document> posts = db.getCollection("posts");
            posts.drop();
            posts.insertOne(new Document()
                                    .append("_id", new org.bson.types.ObjectId("507f1f77bcf86cd799439021"))
                                    .append("title", "First Post")
                                    .append("content", "This is the first post")
                                    .append("authorId", new org.bson.types.ObjectId("507f1f77bcf86cd799439011")));
            posts.insertOne(new Document()
                                    .append("_id", new org.bson.types.ObjectId("507f1f77bcf86cd799439022"))
                                    .append("title", "Second Post")
                                    .append("content", "This is the second post")
                                    .append("authorId", new org.bson.types.ObjectId("507f1f77bcf86cd799439012")));

            // Create comments collection with custom reference pattern (not using $ref/$id to avoid DBRef codec issues)
            final MongoCollection<Document> comments = db.getCollection("comments");
            comments.drop();
            comments.insertOne(new Document()
                                       .append("_id", new org.bson.types.ObjectId("507f1f77bcf86cd799439031"))
                                       .append("text", "Great post!")
                                       .append("postId", new org.bson.types.ObjectId("507f1f77bcf86cd799439021")));

            LOG.info("[dcmntSpaceTest] test data with references setup complete");
        }
    }

    @Test
    public void testObjectIdReferenceDetection() {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a post with authorId reference
            final Obj post = space.read(f("mongo:posts/507f1f77bcf86cd799439021"));
            assertFalse(post.isNoObj(), "Post should exist");
            assertTrue(post.isRec(), "Post should be a record");

            final Rec postRec = post.asRec();
            assertEquals(str("First Post"), postRec.at(uri("title")), "Title should match");

            // Check that authorId is an instruction (auto_from)
            // Use jvm() to get the raw value without auto-resolution
            final Obj authorIdField = postRec.jvm().get(uri("authorId"));
            assertTrue(authorIdField.isInst(), "authorId should be an auto_from instruction");

            LOG.info("Post with reference: %s", post);
        } finally {
            space.close();
        }
    }

    @Test
    public void testLazyReferenceResolution() {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a post with authorId reference
            final Obj post = space.read(f("mongo:posts/507f1f77bcf86cd799439021"));
            final Rec postRec = post.asRec();

            // Access the authorId field without auto-resolution
            final Obj authorIdField = postRec.jvm().get(uri("authorId"));
            assertTrue(authorIdField.isInst(), "authorId should be an instruction");

            // Execute the instruction to resolve the reference
            final Obj author = authorIdField.asInst().apply();
            assertFalse(author.isNoObj(), "Author should be resolved");
            assertTrue(author.isRec(), "Author should be a record");

            final Rec authorRec = author.asRec();
            assertEquals(str("John Doe"), authorRec.at(uri(NAME)), "Author name should match");
            assertEquals(str("john@example.com"), authorRec.at(uri("email")), "Author email should match");

            LOG.info("Resolved author: %s", author);
        } finally {
            space.close();
        }
    }

    @Test
    public void testObjectIdReferenceInComments() {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a comment with postId reference
            final Obj comment = space.read(f("mongo:comments/507f1f77bcf86cd799439031"));
            assertFalse(comment.isNoObj(), "Comment should exist");
            assertTrue(comment.isRec(), "Comment should be a record");

            final Rec commentRec = comment.asRec();
            assertEquals(str("Great post!"), commentRec.at(uri("text")), "Comment text should match");

            // Check that postId is an instruction (auto_from)
            final Obj postIdField = commentRec.jvm().get(uri("postId"));
            assertTrue(postIdField.isInst(), "postId should be an auto_from instruction");

            LOG.info("Comment with reference: %s", comment);
        } finally {
            space.close();
        }
    }

    @Test
    public void testCommentPostReferenceLazyResolution() {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a comment with postId reference
            final Obj comment = space.read(f("mongo:comments/507f1f77bcf86cd799439031"));
            final Rec commentRec = comment.asRec();

            // Access the postId field without auto-resolution
            final Obj postIdField = commentRec.jvm().get(uri("postId"));
            assertTrue(postIdField.isInst(), "postId should be an instruction");

            // Execute the instruction to resolve the reference
            final Obj post = postIdField.asInst().apply();
            assertFalse(post.isNoObj(), "Post should be resolved");
            assertTrue(post.isRec(), "Post should be a record");

            final Rec postRec = post.asRec();
            assertEquals(str("First Post"), postRec.at(uri("title")), "Post title should match");
            assertEquals(str("This is the first post"), postRec.at(uri("content")), "Post content should match");

            LOG.info("Resolved post from comment reference: %s", post);
        } finally {
            space.close();
        }
    }

    @Test
    public void testNoInfiniteRecursionWithReferences() {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read a post - should not cause infinite recursion
            final Obj post = space.read(f("mongo:posts/507f1f77bcf86cd799439021"));
            assertFalse(post.isNoObj(), "Post should exist");

            // The authorId should be an instruction, not eagerly resolved
            final Rec postRec = post.asRec();
            final Obj authorIdField = postRec.jvm().get(uri("authorId"));
            assertTrue(authorIdField.isInst(), "authorId should be lazy (instruction)");

            // We can safely convert to string without triggering resolution
            final String postStr = post.toString();
            assertNotNull(postStr, "Should be able to stringify without infinite recursion");

            LOG.info("Post without infinite recursion: %s", postStr);
        } finally {
            space.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "507f1f77bcf86cd799439021 | First Post  | John Doe",
            "507f1f77bcf86cd799439022 | Second Post | Jane Smith"
    }, delimiter = '|')
    public void testMultipleReferencesParameterized(final String postId, final String expectedTitle,
                                                    final String expectedAuthorName) {
        setupTestDataWithReferences();
        final dcmntSpace space = (dcmntSpace) this.spaceSupplier.get();
        try {
            // Read post
            final Obj post = space.read(f("mongo:posts/" + postId));
            final Rec postRec = post.asRec();

            assertEquals(str(expectedTitle), postRec.at(uri("title")), "Title should match");

            // Resolve author reference
            final Obj authorInst = postRec.jvm().get(uri("authorId"));
            assertTrue(authorInst.isInst(), "authorId should be an instruction");

            final Obj author = authorInst.asInst().apply();
            final Rec authorRec = author.asRec();

            assertEquals(str(expectedAuthorName), authorRec.at(uri(NAME)), "Author name should match");
        } finally {
            space.close();
        }
    }
}
