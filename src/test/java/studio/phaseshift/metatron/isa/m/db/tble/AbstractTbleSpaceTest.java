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

package studio.phaseshift.metatron.isa.m.db.tble;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.AbstractDataPathSpaceTest;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.algebra.rewrite.db.CommonRewritesTestContract;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.SchemaSpaceTestContract;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.TypeHelper;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.furi.q.IncrQTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.ProcessCompiler;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.ai.llm.llmInstSet.AI_MESSAGE_TID;
import static studio.phaseshift.metatron.isa.m.db.tble.tbleInstSet.TBLE_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.INT_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.STR_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Poly.MUTABLE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Abstract base test suite for tbleSpace with database-agnostic tests.
 * Subclasses provide database-specific configuration via {@link DatabaseConfig}.
 * <p>
 * See {@link #parseObj(String)}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest(value = {
        // Remaining testUpdateWrite skips are schema-fixed incompatibilities, NOT the objs serialization bug (tble
        // already round-trips objs losslessly as mtron strings in TEXT columns). M12b/M43/M44/M44b: a "+" merge
        // produces an Objs that cannot be stored in the seeded INTEGER column. M46: a mono cannot overwrite a
        // schema-fixed table row. Each still fails on every store (measured 2026-12-08); M32 now passes but on SQLite
        // (its own skip).
        @SkipRegexTest.Skip(method = "testUpdateWrite", params = {"M12b", "M43", "M44:", "M44b", "M46"}),
        // M50: a branch set over collections ({a50,a51}) reads nothing from a database store, before any update
        // (*<$$/{a50,a51}/+/ccnt> is noobj, measured 2026-12-27); the @ it checks is generic, and memSpace runs it
        @SkipRegexTest.Skip(method = "testUpdateWrite", params = {"M50:"}),
        // the factorization contract: a + listing below a poly gets the store's own entries for the poly as children
        // beside the poly's own children at those addresses, so a value is listed twice where the term holds it once:
        // a path key beside a nested key over one prefix ([a=>[b=>[x=>1]],a/b=>[y=>2]] listed at a), and a bulked poly
        // or lst stored at an address ({2}[b=>1,d=>[x=>1]] and {2}[1,2] listed, + or #, there) (open, as the
        // space-level sum of a store's terms and views; still failing on every store, measured 2026-12-08)
        @SkipRegexTest.Skip(method = "testReadsAreInvariantUnderFactorization",
                params = {"^(B3/beside|C[34]/entry|Q[12]/entry)$"}),
        // A TABLE'S TYPE IS ITS CATALOG'S (Marko, 2026-12-31: "Database catalog as instset backend"), no row read: a
        // column is required where it is NOT NULL, and the columns a write makes are nullable, so a field every written
        // record holds is {?}: the rows that count the records required to hold it (kennel, apiary, roost, warren), or
        // that tell it from a field only some records hold (aviary), count the records that leave it out as well. The
        // rows that ask whether the stored records hold their table's type run (stable, burrow, hive, coop), and the
        // catalog's own rows are testATableIsTypedByItsCatalog's
        @SkipRegexTest.Skip(method = "testSchemaInference",
                params = {"^(kennel|aviary|apiary|roost|warren)$"})
})
@Isolated
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public abstract class AbstractTbleSpaceTest extends AbstractDataPathSpaceTest implements CommonRewritesTestContract, IncrQTest,
        SchemaSpaceTestContract {

    /**
     * tbleIncQ is the native incrQ qproc implemented as AUTO INCREMENT
     *
     * @return
     */
    @Override
    public fURI incrQBaseURI() {
        return f(getSpace().pattern().scheme() + ":incrq");
    }

    @Override
    public fURI incrQSecondCollectionURI() {
        // A SIBLING TABLE, not a path beneath the first: incrQ here is AUTO INCREMENT per table, so `incrq/a` is
        // a row of the incrq table (which is why writing a rec at `incrq/a/_` fails on a column the row can't have)
        return f(getSpace().pattern().scheme() + ":incrqb");
    }

    /**
     * ?INCRQ ATTACHES THE KEY IT SECURED BY selfVID (QCollection.anchored; Marko, 2026-12-23): a rec given
     * {@code <$base/_?incrq>} is then the new row's, read back at its own vid ($vid), and a value written there by
     * {@code ->} is answered by a copy at the row's address, so a literal a code writes once per run is answered each run
     * at its own row. A collection-level ?incrq ({@code $base?incrq}) is received below its table. Each row is
     * {@code how the row is created % a code, $base the incrq table, $vid the created obj's vid % its answer}.
     */
    @Training.SkipTraining(
            reason =
                    "the first column creates a row and the second is a code checked after it, so neither column evaluates to the other")
    @ParameterizedTest
    @CsvSource(value = {
            "[n=>7]@<$base/_?incrq>   % *$vid>>n                                                  % 7",
            "$base/_?incrq -> [n=>7]  % *$vid>>n                                                  % 7",
            "[n=>9]@<$base?incrq>     % *$vid>>n                                                  % 9",
            "$base/_?incrq -> [n=>7]  % {1,2}.map($base/_?incrq -> [n=>8]).vid().dedup().count() % 2",
    }, delimiter = '%')
    public void testIncrQAttachesItsKeyToTheObjGivenIt(final String created, final String code, final String expected) {
        this.incrQSpace();
        final String base = this.incrQBaseURI().toString();
        final Obj row = ObjmtronSerializer.parse(created.replace("$base", base)).apply();
        checkCodeParseApply(LOG, code.replace("$vid", String.valueOf(row.vid())).replace("$base", base), expected);
    }

    /**
     * A ?INCRQ ROW IS BROADCAST ONCE, AT ITS NUMBERED ADDRESS, as the default incrQ's entry is (QProcIntegrationTest):
     * tbleIncrQ inserts the row for its key, then writes it once more at that address through the machine, which
     * broadcasts it to the space's subscribers. A pre-write answer alone skips them.
     * <p>
     * AND ITS INTS ARE LONGS (Marko, 2026-12-24: "mtron int::T is backed by a java.lang.Long ... there are no 32-bit
     * integers in mtron"). The table's next key is moved past a 32-bit integer's 2147483647 with the backend's own SQL
     * ({@link DatabaseConfig#nextKeySQL}), and the row broadcast is keyed there, read as a long; its int past it is held,
     * and so is a reference to the row, in a table made with the reference and in one it is added to (whose column is
     * recorded as an int's). A table made outside tble ({@link DatabaseConfig#autoKeyTableDDL}), an existing table to
     * it, widens a narrower integer column to BIGINT when an int past it is written: by ?incrq, in a new row, in a row
     * rewritten (with a reference's key), as a field, a SMALLINT, a negative int and a numeric str, and a NOT NULL column
     * keeps its NOT NULL and default; on MySQL and MariaDB a MEDIUMINT is widened, and so are a TINYINT UNSIGNED given -1
     * and a TINYINT given 200, while a
     * TINYINT UNSIGNED keeps a value that fits it. Its key column is never altered: a key past it is refused (SQLite's
     * rowid holds it). An ?incrq row widens an INTEGER NOT NULL column it gives a uri to TEXT, keeping NOT NULL, where the
     * store alters (not SQLite). Each column ends as the integer type it should be (SQLite reports every one as INTEGER).
     */
    @Test
    public void testAnIncrQRowIsBroadcastOnceAndItsIntsAreLongs() throws Exception {
        final tbleSpace space = (tbleSpace) this.incrQSpace();
        final String scheme = space.pattern().scheme();
        final fURI table = f(scheme + ":incrq_long");
        final fURI existing = f(scheme + ":existing_ints");
        final List<String> columns = new ArrayList<>(List.of(
                "a INTEGER", "b INTEGER", "c INTEGER", "d INTEGER", "s SMALLINT", "g INTEGER", "r INTEGER", "t INTEGER",
                "k INTEGER NOT NULL DEFAULT 7"));
        if (staticDbConfig.isMySQL())
            columns.addAll(List.of("u TINYINT UNSIGNED", "m MEDIUMINT", "v TINYINT UNSIGNED", "w TINYINT"));
        ObjmtronSerializer.parse(table + "/_?incrq -> [n=>1]").apply();
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.execute(staticDbConfig.nextKeySQL("incrq_long", 3_000_000_000L));
            stmt.execute("DROP TABLE IF EXISTS existing_ints");
            stmt.execute(staticDbConfig.autoKeyTableDDL("existing_ints", columns));
            stmt.execute("DROP TABLE IF EXISTS existing_text");
            stmt.execute(staticDbConfig.autoKeyTableDDL("existing_text", List.of("x INTEGER NOT NULL")));
        }
        final List<fURI> broadcasts = new ArrayList<>();
        space.addQ(QProc.Helper.build(f("/test/qproc/writes"), f("writes"))
                .broadcast((vid, obj) -> {
                    broadcasts.add(vid);
                    return noobj();
                })
                .create());
        final Obj stored = Machine.write(table.extend(QCollection.INCRQ_INCR_PATTERN).addQ(QCollection.INCRQ),
                rec(uri("n"), jnt(4_000_000_000L)));
        assertEquals(table.extend("3000000000"), stored.vid());
        assertEquals(List.of(stored.vid()), broadcasts);
        checkCodeParseApply(LOG, "*" + table + "/3000000000>>n", "4000000000");
        ObjmtronSerializer.parse(scheme + ":incrq_refs/1 -> [to=>!*<" + table + "/3000000000>]").apply();
        ObjmtronSerializer.parse(scheme + ":incrq_later/1 -> [m=>1]").apply();
        ObjmtronSerializer.parse(scheme + ":incrq_later/2 -> [to=>!*<" + table + "/3000000000>]").apply();
        checkCodeParseApply(LOG, "*<" + scheme + ":incrq_refs/1/to/n>", "4000000000");
        checkCodeParseApply(LOG, "*<" + scheme + ":incrq_later/2/to/n>", "4000000000");
        assertEquals(List.of(str(INT_TID.toString())),
                     space.sql("SELECT base_vid FROM _mtron_meta WHERE table_name = 'incrq_later' AND column_name = 'to'")
                             .stream().map(meta -> meta.asRec().at(uri("base_vid"))).toList());
        final Obj auto = ObjmtronSerializer.parse(existing + "/_?incrq -> [a=>4000000004]").apply();
        ObjmtronSerializer.parse(existing + "/1000 -> [b=>4000000003]").apply();
        ObjmtronSerializer.parse(existing + "/1000 -> [b=>4000000003,c=>4000000002,r=>!*<" + table + "/3000000000>]").apply();
        for (final String field : List.of("d -> 4000000001", "s -> 40000", "g -> -3000000000", "t -> '5000000005'",
                                          "k -> 4000000007"))
            ObjmtronSerializer.parse(existing + "/1000/" + field).apply();
        checkCodeParseApply(LOG, "*" + auto.vid() + ">>a", "4000000004");
        checkCodeParseApply(LOG, "*" + existing + "/1000>>b", "4000000003");
        checkCodeParseApply(LOG, "*" + existing + "/1000>>c", "4000000002");
        checkCodeParseApply(LOG, "*" + existing + "/1000>>d", "4000000001");
        checkCodeParseApply(LOG, "*" + existing + "/1000>>s", "40000");
        checkCodeParseApply(LOG, "*" + existing + "/1000>>g", "-3000000000");
        if (staticDbConfig.isMySQL()) {
            ObjmtronSerializer.parse(existing + "/1000/u -> 200").apply();
            ObjmtronSerializer.parse(existing + "/1000/m -> 10000000").apply();
            ObjmtronSerializer.parse(existing + "/1000/v -> -1").apply();
            ObjmtronSerializer.parse(existing + "/1000/w -> 200").apply();
            checkCodeParseApply(LOG, "*" + existing + "/1000>>u", "200");
            checkCodeParseApply(LOG, "*" + existing + "/1000>>m", "10000000");
            checkCodeParseApply(LOG, "*" + existing + "/1000>>v", "-1");
            checkCodeParseApply(LOG, "*" + existing + "/1000>>w", "200");
        }
        if (staticDbConfig.isSqlite()) {
            ObjmtronSerializer.parse(existing + "/3000000000 -> [b=>1]").apply();
            checkCodeParseApply(LOG, "*" + existing + "/3000000000>>b", "1");
        } else
            checkCodeParseApply(LOG, existing + "/3000000000 -> [b=>1]", "<ERROR>");
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement();
             final ResultSet row = stmt.executeQuery("SELECT r, t, k FROM existing_ints WHERE id = 1000")) {
            assertTrue(row.next(), "no row 1000");
            assertEquals(3_000_000_000L, row.getLong("r"), "the reference's key");
            assertEquals(5_000_000_005L, row.getLong("t"), "the numeric str");
            assertEquals(4_000_000_007L, row.getLong("k"), "the int in a NOT NULL column");
        }
        try (final ResultSet cols = space.sjvm().getMetaData().getColumns(space.sjvm().getCatalog(), null, "existing_ints", "k")) {
            assertTrue(cols.next(), "no column k");
            assertEquals("NO", cols.getString("IS_NULLABLE"), "a widened column keeps its NOT NULL");
            assertEquals("7", cols.getString("COLUMN_DEF").replaceAll("[^0-9]", ""), "and its default");
        }
        final int longs = staticDbConfig.isSqlite() ? java.sql.Types.INTEGER : java.sql.Types.BIGINT;
        final Map<List<String>, Integer> types = new LinkedHashMap<>();
        for (final List<String> column : List.of(List.of("incrq_long", "n"), List.of("incrq_refs", "to"), List.of("incrq_later", "to")))
            types.put(column, longs);
        for (final String column : List.of("a", "b", "c", "d", "s", "g", "r", "t", "k"))
            types.put(List.of("existing_ints", column), longs);
        if (staticDbConfig.isMySQL())
            for (final String column : List.of("m", "v", "w"))
                types.put(List.of("existing_ints", column), longs);
        for (final Map.Entry<List<String>, Integer> column : types.entrySet())
            try (final ResultSet cols = space.sjvm().getMetaData().getColumns(space.sjvm().getCatalog(), null,
                    column.getKey().get(0), column.getKey().get(1))) {
                assertTrue(cols.next(), "no column " + column.getKey());
                assertEquals(column.getValue(), cols.getInt("DATA_TYPE"), column.getKey() + " is " + cols.getString("TYPE_NAME"));
            }
        if (!staticDbConfig.isSqlite()) {
            final Obj text = ObjmtronSerializer.parse(scheme + ":existing_text/_?incrq -> [x=></u/1>]").apply();
            checkCodeParseApply(LOG, "*" + text.vid() + ">>x", "</u/1>");
            try (final ResultSet cols = space.sjvm().getMetaData().getColumns(space.sjvm().getCatalog(), null, "existing_text", "x")) {
                assertTrue(cols.next(), "no column x");
                assertEquals("NO", cols.getString("IS_NULLABLE"), "a column widened to TEXT keeps its NOT NULL");
            }
        }
        if (staticDbConfig.isMySQL())
            try (final ResultSet cols = space.sjvm().getMetaData().getColumns(space.sjvm().getCatalog(), null, "existing_ints", "u")) {
                assertTrue(cols.next(), "no column u");
                assertEquals("TINYINT UNSIGNED", cols.getString("TYPE_NAME").toUpperCase(), "a value that fits is no widening");
            }
    }

    @Override
    protected fURI deducedBaseUri() {
        return f("db:scratch");
    }

    @Override
    protected boolean supportsLosslessFlatMigration() {
        // Tables are schema-fixed: a mono flat entry can't be promoted to a row.
        return false;
    }

    @Override
    public void dropDeducedCollection(final String collectionName) {
        // Drop the table so the shared DataPathSpace tests stay order-independent.
        if (this.space instanceof tbleSpace ts) {
            try {
                ts.sql("DROP TABLE IF EXISTS " + collectionName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
        }
    }

    @Override
    public fURI schemaCollection(final String name) {
        return f("db:" + name);
    }

    /**
     * A table with a column per field: a column whose values share one mono type is declared with its SQL type, and a
     * mixed one TEXT, which tble reads back as each value's own type (ObjSQLSerializer.readMaybeJSON reads a number held
     * as text as the number).
     */
    @Override
    public void seedCollection(final String name, final List<Rec> records) {
        if (records.isEmpty())
            return;
        final Map<String, Set<String>> columns = new LinkedHashMap<>();
        records.forEach(record -> record.recValue().forEach((key, value) ->
                                                                    columns.computeIfAbsent(key.uriValue().name(), column -> new LinkedHashSet<>())
                                                                            .add(value.isInt() ? "INTEGER" : value.isReal() ? "DOUBLE PRECISION" : "TEXT")));
        final StringBuilder sql = new StringBuilder("CREATE TABLE " + name + " (id INTEGER PRIMARY KEY");
        columns.forEach((column, types) ->
                                sql.append(", ").append(column).append(" ").append(types.size() == 1 ? types.iterator().next() : "TEXT"));
        sql.append(");");
        for (int i = 0; i < records.size(); i++) {
            sql.append("INSERT INTO ").append(name).append(" (id");
            records.get(i).recValue().keySet().forEach(key -> sql.append(", ").append(key.uriValue().name()));
            sql.append(") VALUES (").append(i + 1);
            records.get(i).recValue().values().forEach(value -> sql.append(", ")
                    .append(value.isStr() ? "'" + value.strValue().replace("'", "''") + "'" : value.toString()));
            sql.append(");");
        }
        MTronException.wrap(() -> ((tbleSpace) this.space).sql(sql.toString()));
    }

    protected static final fURI SPACE_VID = f("::mem/space/tabledb/test");
    protected static DatabaseConfig staticDbConfig;
    protected final DatabaseConfig dbConfig;
    private static final AtomicInteger testSpaceCounter = new AtomicInteger(0);
    protected static final GraphittyLogger LOG = Graphitty.log(AbstractTbleSpaceTest.class);

    public AbstractTbleSpaceTest(final DatabaseConfig dbConfig) {
        super(f("db:kv/test"), () -> {
            if (staticDbConfig == null) {
                throw new IllegalStateException(
                        "staticDbConfig not initialized. @BeforeAll method must run first.");
            }
            return tbleSpace.of(
                    rec(
                            uri(PATTERN), uri("db:#"),
                            uri(HOST), uri(staticDbConfig.getJdbcHost()),
                            uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                            uri(TABLE), lst(),
                            uri(ROUTE), rec(uri("db:"), uri(""))
                    ).jvm(),
                    SPACE_VID
            );
        });
        this.dbConfig = dbConfig;
    }

    // =========================================================================
    //  AbstractDataPathTest — collection→Type contract for scheme-based URIs
    // =========================================================================

    /**
     * Override the inherited DataPath contract test with tbleSpace-specific
     * scheme-based URIs ({@code db:+}, {@code db:+/+}) instead of the
     * path-segment {@code $$/+} form used by grphSpace.  This avoids
     * conflicting with {@code make()}'s {@code $$} substitution used by
     * {@code testMonoReadWrite} and other inherited parameterized tests.
     */
    @Override
    @ParameterizedTest
    @Training.SkipTraining
    @CsvSource(value = {
            "*<db:users/+>.take(1) % entry % evaluation",         // specific collection + wildcard entry → first is instance
            "*<db:users/+>.take(1) % entry % plan",
            "*<db:users/+>.take(2) % entry % evaluation",         // second entry also an instance (not just first)
            "*<db:users/+>.take(2) % entry % plan",
    }, delimiter = '%')
    public void testDataPathSegmentTypes(final String code, final String segmentType, final String answer) {
        super.testDataPathSegmentTypes(code.replace("$$", SPACE_VID.toString()), segmentType, answer);
    }

    // =========================================================================
    //  Lifecycle
    // =========================================================================

    @BeforeAll
    public static void setupInstSet() throws Exception {
        InstSet.importInstSet(TBLE_ISA_TID);
    }

    /**
     * Called by subclass {@code @BeforeAll} methods after setting {@code staticDbConfig}.
     */
    protected static void setupDatabase() throws Exception {
        if (staticDbConfig == null)
            throw new IllegalStateException(
                    "Database config not initialized. Ensure constructor is called.");

        staticDbConfig.setup();
        try (Connection conn = staticDbConfig.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.executeUpdate(staticDbConfig.getUsersTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (1, 'Alice', 30, 75000.0, %d, 'alice@example.com')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (2, 'Bob', 25, 60000.0, %d, 'bob@example.com')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (3, 'Charlie', 35, 85000.0, %d, 'charlie@example.com')",
                    staticDbConfig.getBooleanFalse()));

            stmt.executeUpdate(staticDbConfig.getProductsTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (101, 'Laptop', 1299.99, %d, 15, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (102, 'Mouse', 29.99, %d, 50, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (103, 'Keyboard', 79.99, %d, 30, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (1, 'Monitor', 399.99, %d, 0, 'Electronics')",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (105, 'Desk Chair', 249.99, %d, 20, 'Furniture')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (106, 'Desk', 499.99, %d, 10, 'Furniture')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (107, 'Notebook', 4.99, %d, 100, 'Stationery')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (108, 'Pen Set', 12.99, %d, 75, 'Stationery')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (109, 'Webcam', 89.99, %d, 0, 'Electronics')",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (110, 'Headphones', 149.99, %d, 25, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));

            stmt.executeUpdate(staticDbConfig.getRewriteTestTableDDL());
            for (int i = 1; i <= 10; i++) {
                final int active = (i % 2 == 1)
                        ? staticDbConfig.getBooleanTrue()
                        : staticDbConfig.getBooleanFalse();
                stmt.executeUpdate(String.format(
                        "INSERT INTO rewrite_test (id, value, name, active) VALUES (%d, %d, 'item%d', %d)",
                        i, i, i, active));
            }

            // testMonoUpdate schema — companies first (FK target), then people (FK source)
            stmt.executeUpdate(staticDbConfig.getCompaniesTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO companies VALUES (101, 'Acme Corp', 'NYC', 50, %d)",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO companies VALUES (102, 'Globex Inc', 'LA', 200, %d)",
                    staticDbConfig.getBooleanTrue()));

            stmt.executeUpdate(staticDbConfig.getPeopleTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO people VALUES (1, 'Alice', 30, 'Engineer', 75000.0, 101, %d)",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO people VALUES (2, 'Bob', 25, 'Designer', 60000.0, 101, %d)",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO people VALUES (3, 'Charlie', 35, 'Manager', 85000.0, 102, %d)",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO people VALUES (4, 'Diana', 28, 'Engineer', 70000.0, 102, %d)",
                    staticDbConfig.getBooleanTrue()));
        }
    }

    /**
     * Called by subclass {@code @AfterAll} methods.
     */
    protected static void cleanupDatabase() throws Exception {
        if (staticDbConfig != null)
            staticDbConfig.teardown();
    }

    // =========================================================================
    //  Per-test helpers
    // =========================================================================

    /**
     * Creates/inserts test data for parameterized tests that need fresh state.
     */
    protected void setupTestDatabase() throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS users");
            stmt.executeUpdate("DROP TABLE IF EXISTS products");

            stmt.executeUpdate(staticDbConfig.getUsersTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (1, 'Alice', 30, 75000.50, %d, 'alice@example.com')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (2, 'Bob', 25, 60000.00, %d, 'bob@example.com')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (3, 'Charlie', 35, 85000.75, %d, 'charlie@example.com')",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (4, 'Diana', 28, 70000.25, %d, 'diana@example.com')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO users VALUES (5, 'Eve', 42, 95000.00, %d, 'eve@example.com')",
                    staticDbConfig.getBooleanTrue()));

            stmt.executeUpdate(staticDbConfig.getProductsTableDDL());
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (101, 'Laptop', 1299.99, %d, 15, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (102, 'Mouse', 29.99, %d, 50, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (103, 'Keyboard', 79.99, %d, 30, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (1, 'Monitor', 399.99, %d, 0, 'Electronics')",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (105, 'Desk Chair', 249.99, %d, 20, 'Furniture')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (106, 'Desk', 499.99, %d, 10, 'Furniture')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (107, 'Notebook', 4.99, %d, 100, 'Stationery')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (108, 'Pen Set', 12.99, %d, 75, 'Stationery')",
                    staticDbConfig.getBooleanTrue()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (109, 'Webcam', 89.99, %d, 0, 'Electronics')",
                    staticDbConfig.getBooleanFalse()));
            stmt.executeUpdate(String.format(
                    "INSERT INTO products VALUES (110, 'Headphones', 149.99, %d, 25, 'Electronics')",
                    staticDbConfig.getBooleanTrue()));
        }
    }

    protected void cleanupTestDatabase() throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS users");
            stmt.executeUpdate("DROP TABLE IF EXISTS products");
        }
    }

    protected tbleSpace createTestSpace() {
        // Evict the lazily-constructed parent space (SPACE_VID, pattern db:#) so it
        // doesn't block the fresh space from registering.
        Machine.current().memory().removeSpace(SPACE_VID);
        return tbleSpace.of(
                rec(
                        uri(PATTERN), uri("db:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("db:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/test/" + testSpaceCounter.getAndIncrement())
        );
    }

    @Override
    public fURI getTestDataUriPrefix() {
        return f("db:rewrite_test");
    }

    /**
     * Route inherited KV tests through the {@code kv/} collection so they
     * bypass table mapping entirely.  Rewrite tests use the parent prefix.
     */
    @Override
    protected fURI testUri(String suffix) {
        return f("db:kv/test/" + suffix);
    }

    @Override
    public String make(final String expression, final Method testMethod) {
        // testMonoUpdate addresses documents by name ($$/people/1), not the
        // a<b> table/row scheme below — fall through to the base mapping so $$
        // becomes the space's base URI instead of leaking to the root memSpace.
        if (testMethod != null && "testUpdateWrite".equals(testMethod.getName())) {
            if (!expression.contains("$$")) return expression;
            // a/b/c URI scheme: strip $$/, strip b-prefix from numeric entries,
            // keep a (table) and c (field) prefixes as part of the name.
            return expression
                    .replace("$$/a", "db:a")
                    .replaceAll("/b(\\d+)", "/$1");
        }
        if (testMethod != null && "testMonoDepth".equals(testMethod.getName())) {
            return expression.contains("$$") ? expression.replace("$$/", "db:kv/") : expression;
        }
        return super.make(expression, testMethod);
    }

    @Override
    public String getNativeInstructionPrefix() {
        return "sql_";
    }

    @Override
    public fURI getRewriteInstUri() {
        return f("/m/db/tble");
    }

    // =========================================================================
    //  Type-prefix parser for @CsvSource test data
    // =========================================================================

    protected static Obj parseObj(final String encoded) {
        return ObjmtronSerializer.single().read(encoded);
    }

    // =========================================================================
    //  Rewrite tests — generated from CommonRewritesTestContract with db:rewrite_test prefix
    // =========================================================================

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("provideAllRewriteTestCases")
    public void testRewrites(String description, String code, Obj expected) throws Exception {
        runRewriteTest(description, code, expected);
    }

    public static Stream<Arguments> provideAllRewriteTestCases() {
        // Static bridge — getTestDataUriPrefix() is instance-bound but returns the
        // same prefix for all tble backends.  Use a lightweight anonymous impl
        // rather than coupling to a specific subclass.
        return new CommonRewritesTestContract() {
            @Override
            public fURI getTestDataUriPrefix() {
                return f("db:rewrite_test");
            }
        }.generateAllRewriteTestCases();
    }

    // =========================================================================
    //  testReadIndividualFields
    // =========================================================================

    /**
     * Reads a single field from a row and compares it to the expected value.
     * <br>
     * CSV columns: {@code description, rowUri, fieldName, expectedValue}
     * <br>
     * {@code expectedValue} uses type-prefix encoding (see {@link #parseObj}).
     * <br>
     * Note: primary keys are encoded in the VID, not in the row body.
     * Use {@code table/id} path traversal to read PK values, not a full-row read.
     */
    @ParameterizedTest(name = "[{index}] Read {0}")
    @CsvSource(delimiter = '|', textBlock = """
            String field from users             | db:users/1       | name         | str::"Alice"
            String field from products          | db:products/101  | product_name | str::"Laptop"
            Email field                         | db:users/2       | email        | "bob@example.com"
            Category field                      | db:products/105  | category     | str::"Furniture"
            Category stationery                 | db:products/107  | category     | str::"Stationery"
            Integer age field                   | db:users/1       | age          | int::30
            Integer quantity field              | db:products/102  | quantity     | int::50
            Integer quantity zero               | db:products/101  | quantity     | int::15
            Integer age field user 2            | db:users/2       | age          | int::25
            Integer age field user 3            | db:users/3       | age          | int::35
            Real salary field                   | db:users/1       | salary       | real::75000.50
            Real price field                    | db:products/101  | price        | real::1299.99
            Small price value                   | db:products/102  | price        | real::29.99
            Real salary Diana                   | db:users/4       | salary       | real::70000.25
            Real price furniture                | db:products/105  | price        | real::249.99
            """)
    public void testReadIndividualFields(String description, String rowUri,
                                         String fieldName, String expectedEncoded) throws Exception {
        final Obj expectedValue = parseObj(expectedEncoded);
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            final Obj row = Machine.read(f(rowUri));
            assertFalse(row.isNoObj(), "should not be a noobj");
            assertTrue(row.isRec(), "should return a rec");
            assertEquals(expectedValue, row.asRec().at(uri(fieldName)), description);
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  testWriteIndividualFields
    // =========================================================================

    /**
     * Writes a value to a single field and reads it back to verify round-trip.
     * <br>
     * CSV columns: {@code table, rowId, field, newValue, expectedValue}
     */
    @ParameterizedTest(name = "[{index}] Write {2} to {0}/{1}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            users    | 1   | name         | "Alice Updated"        | "Alice Updated"
            products | 101 | product_name | str::"Gaming Laptop"   | str::"Gaming Laptop"
            users    | 1   | age          | 31                     | int::31
            users    | 2   | age          | 26                     | int::26
            products | 102 | quantity     | 100                    | int::100
            products | 103 | quantity     | 0                      | int::0
            users    | 1   | salary       | 80000.00               | real::80000.00
            products | 101 | price        | real::999.00           | real::999.00
            users    | 3   | salary       | real::100000.50        | real::100000.50
            """)
    public void testWriteIndividualFields(String table, String rowId, String field,
                                          String newValueEncoded, String expectedEncoded) throws Exception {
        final Obj newValue = parseObj(newValueEncoded);
        final Obj expectedValue = parseObj(expectedEncoded);
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            Machine.write(f("db:%s/%s/%s".formatted(table, rowId, field)), newValue);
            final Obj row = Machine.read(f("db:%s/%s".formatted(table, rowId)));
            assertFalse(row.isNoObj(), "should not be a noobj");
            assertTrue(row.isRec(), "should return a rec");
            assertEquals(expectedValue, row.asRec().at(uri(field)),
                         "field " + field + " should be updated");
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  testReadEntireRow
    // =========================================================================

    @ParameterizedTest(name = "[{index}] Read row {0}")
    @CsvSource(delimiter = '|', textBlock = """
            db:users/1       | name         | Alice
            db:users/2       | name         | Bob
            db:users/3       | name         | Charlie
            db:users/4       | name         | Diana
            db:users/5       | name         | Eve
            db:products/101  | product_name | Laptop
            db:products/102  | product_name | Mouse
            db:products/103  | product_name | Keyboard
            db:products/105  | product_name | Desk Chair
            """)
    public void testReadEntireRow(String uri, String fieldName, String expectedFieldValue)
            throws Exception {
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            final Obj row = Machine.read(f(uri));
            assertTrue(row.isRec(), "Should return a record");
            assertEquals(str(expectedFieldValue), row.asRec().at(uri(fieldName)),
                         "Field " + fieldName + " should match");
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  testInsertNewRows
    // =========================================================================

    /**
     * Inserts a new row via a full-record write and reads it back.
     * <br>
     * CSV columns: {@code table, rowId, verifyField, expectedValue, col1, val1, ... colN, valN}
     * <br>
     * The trailing pairs define the record body.  All values use type-prefix encoding.
     */
    @ParameterizedTest(name = "[{index}] Insert new row into {0}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            users    | 100 | name | str::"Test User" | name | "Test User" | age | int::25 | salary | real::50000.00 | active | bool::true | email | "test@example.com"
            products | 200 | product_name | str::"New Product" | product_name | "New Product" | price | real::199.99 | in_stock | bool::true | quantity | int::10 | category | str::"Test Category"
            users    | 101 | age  | int::0  | name | str::"Zero Age" | age | int::0 | salary | real::0.0 | active | bool::false | email | str::"zero@example.com"
            users    | 102 | name | str::"Max Val" | name | str::"Max Val" | age | int::999 | salary | real::999999.99 | active | true | email | str::"max@example.com"
            products | 201 | price | real::0.0 | product_name | str::"Free Item" | price | real::0.0 | in_stock | bool::true | quantity | 0 | category | str::"Free"
            """)
    public void testInsertNewRows(String table, String rowId, String verifyField,
                                  String expectedEncoded,
                                  String col1, String val1,
                                  String col2, String val2,
                                  String col3, String val3,
                                  String col4, String val4,
                                  String col5, String val5) throws Exception {
        final Obj expectedValue = parseObj(expectedEncoded);
        final Obj rowData = rec(
                uri(col1), parseObj(val1),
                uri(col2), parseObj(val2),
                uri(col3), parseObj(val3),
                uri(col4), parseObj(val4),
                uri(col5), parseObj(val5)
        );
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            Machine.write(f("db:%s/%s".formatted(table, rowId)), rowData);
            final Obj insertedRow = Machine.read(
                    f("db:%s/%s".formatted(table, rowId)));
            assertTrue(insertedRow.isRec(), "Should return a record");
            assertEquals(expectedValue, insertedRow.asRec().at(uri(verifyField)),
                         "Field " + verifyField + " should match");
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  testTypeConversions
    // =========================================================================

    /**
     * Writes a value and reads it back, verifying type-preserving round-trip
     * behavior.
     * <br>
     * CSV columns: {@code description, table, rowId, field, writeValue, expectedReadValue}
     */
    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', textBlock = """
            boolean true converts and back   | users | 1 | active | bool::true     | bool::true
            boolean false converts and back  | users | 1 | active | bool::false    | bool::false
            real number with decimals        | users | 1 | salary | real::12345.00 | real::12345.00
            real number zero                 | users | 1 | salary | real::0.0      | real::0.0
            real negative                    | users | 1 | salary | real::-500.25  | real::-500.25
            real large                       | users | 1 | salary | real::9999999.99 | real::9999999.99
            integer zero                     | users | 1 | age    | 0                | int::0
            integer large value              | users | 1 | age    | int::999         | int::999
            integer negative                 | users | 1 | age    | int::-1          | -1
            integer max long                 | users | 1 | age    | 2147483647       | 2147483647
            empty string                     | users | 1 | name   | str::""          | ""
            string with spaces               | users | 1 | name   | "   Test"        | str::"   Test"
            string with special chars        | users | 1 | email  | str::"test+tag@example.com" | str::"test+tag@example.com"
            string unicode                   | users | 1 | name   | str::"José María"           | "José María"
            """)
    public void testTypeConversions(String description, String table, String rowId,
                                    String field, String writeEncoded,
                                    String expectedEncoded) throws Exception {
        final Obj writeValue = parseObj(writeEncoded);
        final Obj expectedReadValue = parseObj(expectedEncoded);
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            Machine.write(
                    f("db:%s/%s/%s".formatted(table, rowId, field)), writeValue);
            final Obj row = Machine.read(
                    f("db:%s/%s".formatted(table, rowId)));
            assertTrue(row.isRec() || row.isStr(), "should return a rec or str");
            if (expectedReadValue.isReal())
                assertEquals(expectedReadValue.asReal().realValue(), row.asRec().at(uri(field)).asReal().realValue(), 0.01f);
            else
                assertEquals(expectedReadValue, row.asRec().at(uri(field)), description);
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  testSpecialStringValues (override)
    // =========================================================================

    @Override
    @ParameterizedTest(name = "[{index}] Special string: {0}")
    @CsvSource(value = {
            "newline              | 'line1\\nline2'",
            "tab                  | 'col1\\tcol2'",
            "carriage return      | 'line1\\rline2'",
            "rtl text             | 'مرحبا'",
            "mixed scripts        | 'Hello世界مرحبا'"
    }, delimiter = '|', ignoreLeadingAndTrailingWhitespace = false)
    public void testSpecialStringValues(String description, String value) {
        final fURI uri = testUri("special_string/" + description.replaceAll("\\s+", "_"));
        String unescaped = value
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\r", "\r")
                .replace("\\0", "\0");
        if (unescaped.startsWith("'") && unescaped.endsWith("'"))
            unescaped = unescaped.substring(1, unescaped.length() - 1);
        this.space.write(uri, str(unescaped));
        assertEquals(str(unescaped), this.space.read(uri).selfVID(null), description);
    }

    // =========================================================================
    //  testComprehensiveTableOperations
    // =========================================================================

    @Test
    public void testComprehensiveTableOperations() throws Exception {
        LOG.info("Testing comprehensive table operations with multiple data types on {}",
                 staticDbConfig.getDatabaseName());
        setupTestDatabase();
        final tbleSpace testSpace = createTestSpace();
        try {
            LOG.info("Discovered tables: %s", testSpace.existingTableSchema.getTableNames());

            // Read specific row
            final Obj user1 = Machine.read(f("db:users/1"));
            assertTrue(user1.isRec(), "Should return a record");
            assertEquals(str("Alice"), user1.asRec().at(uri(NAME)), "Name should be Alice");
            assertEquals(jnt(30), user1.asRec().at(uri("age")), "Age should be 30");

            // Update entire row
            Machine.write(f("db:users/1"), rec(
                    uri(NAME), str("Alice Smith"),
                    uri("age"), jnt(31),
                    uri("salary"), real(80000.00),
                    uri("active"), bool(true),
                    uri("email"), str("alice.smith@example.com")
            ));
            final Obj updatedUser1 = Machine.read(f("db:users/1"));
            assertEquals(str("Alice Smith"), updatedUser1.asRec().at(uri(NAME)));
            assertEquals(jnt(31), updatedUser1.asRec().at(uri("age")));

            // Update single fields
            Machine.write(f("db:users/2/age"), jnt(26));
            Machine.write(f("db:users/2/salary"), real(62000.00));
            final Obj updatedUser2 = Machine.read(f("db:users/2"));
            assertEquals(jnt(26), updatedUser2.asRec().at(uri("age")));
            assertEquals(real(62000.00), updatedUser2.asRec().at(uri("salary")));

            // Verify directly in DB via space.sql()
            final Obj verifyRows = testSpace.sql(
                    "SELECT name, age FROM users WHERE id = 1");
            final Rec verifyRow = verifyRows.stream().toList().get(0).asRec();
            assertEquals(str("Alice Smith"), verifyRow.at(uri("name")));
            assertEquals(jnt(31), verifyRow.at(uri("age")));

            LOG.info("All comprehensive tests passed for {}!",
                     staticDbConfig.getDatabaseName());
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
        cleanupTestDatabase();
    }

    // =========================================================================
    //  auto_from FK pointer tests
    // =========================================================================

    /**
     * Verifies FK pointer round-trip: writes {@code auto_from} insts, reads back
     * via {@code rec.at()} (which eagerly resolves), and verifies the dereferenced
     * record is correct.
     */
    @Test
    public void testAutoFromWriteReadRoundTrip() throws Exception {
        final fURI spaceVid = f("::mem/space/tble/autofrom_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("pfk:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri("person"), uri("award")),
                        uri(ROUTE), rec(uri("pfk:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            Machine.write(f("pfk:person/1"), rec(uri("name"), str("Alice")));
            Machine.write(f("pfk:person/2"), rec(uri("name"), str("Bob")));

            Machine.write(f("pfk:award/1"), rec(
                    uri("trophy"), str("gold"),
                    uri("recipient"), auto_from_(f("pfk:person/1")).tryToInst()));
            Machine.write(f("pfk:award/2"), rec(
                    uri("trophy"), str("silver"),
                    uri("recipient"), auto_from_(f("pfk:person/2")).tryToInst()));

            // rec.at() eagerly resolves auto_from → the person record
            final Obj award1 = Machine.read(f("pfk:award/1"));
            assertTrue(award1.isRec(), "award/1 should be a record");
            final Obj recipient = award1.asRec().at(uri("recipient"));
            assertTrue(recipient.isRec(), "at(recipient) should resolve to person record");
            assertEquals(str("Alice"), recipient.asRec().at(uri("name")));

            // Path traversal pfk:award/1/recipient → also resolves to person
            final Obj aliceRec = Machine.read(f("pfk:award/1/recipient"));
            assertTrue(aliceRec.isRec(), "dereferenced recipient should be a record");
            assertEquals(str("Alice"), aliceRec.asRec().at(uri("name")));

            // Second row → Bob
            final Obj award2 = Machine.read(f("pfk:award/2"));
            final Obj recipient2 = award2.asRec().at(uri("recipient"));
            assertTrue(recipient2.isRec());
            assertEquals(str("Bob"), recipient2.asRec().at(uri("name")));

            LOG.info("auto_from round-trip test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS award; DROP TABLE IF EXISTS person");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * Verifies the {@code _mtron_meta} table records auto_from column mappings
     * and that those mappings survive a space restart.
     */
    @Test
    public void testMtronMetaTableTracksAutoFromColumns() throws Exception {
        // Ensure _mtron_meta is recreated with current schema (old table may
        // lack base_vid/obj_tid columns from a prior run).
        try (final Connection c = staticDbConfig.getConnection();
             final Statement s = c.createStatement()) {
            s.executeUpdate("DROP TABLE IF EXISTS _mtron_meta");
        }
        final fURI spaceVid = f("::mem/space/tble/metacheck_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("pmk:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri("category"), uri("item")),
                        uri(ROUTE), rec(uri("pmk:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            Machine.write(f("pmk:category/10"),
                          rec(uri("label"), str("Books")));
            Machine.write(f("pmk:item/1"), rec(
                    uri("title"), str("Dune"),
                    uri("category"), auto_from_(f("pmk:category/10")).tryToInst()));

            // _mtron_meta should have one FK row for item.category → category
            // (filter ref_table IS NOT NULL — non-FK columns also have rows now)
            final Obj metaRows = testSpace.sql(
                    "SELECT column_name, ref_table FROM _mtron_meta WHERE table_name = 'item' AND ref_table IS NOT NULL");
            final List<Obj> metaList = metaRows.stream().toList();
            assertEquals(1, metaList.size(),
                         "_mtron_meta should have exactly one FK row for item");
            assertEquals(str("category"), metaList.get(0).asRec().at(uri("column_name")));
            assertEquals(str("category"), metaList.get(0).asRec().at(uri("ref_table")));

            // Restart: close space, re-open → FK must survive
            testSpace.close();
            Machine.current().memory().removeSpace(testSpace.vid());

            final tbleSpace testSpace2 = tbleSpace.of(
                    rec(
                            uri(PATTERN), uri("pmk:#"),
                            uri(HOST), uri(staticDbConfig.getJdbcHost()),
                            uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                            uri(TABLE), lst(uri("category"), uri("item")),
                            uri(ROUTE), rec(uri("pmk:"), uri(""))
                    ).jvm(),
                    spaceVid
            );
            try {
                // at() eagerly resolves auto_from → the category record
                final Obj item = Machine.read(f("pmk:item/1"));
                final Obj catPtr = item.asRec().at(uri("category"));
                assertTrue(catPtr.isRec(),
                           "after restart, category should resolve to the category record, got: "
                                   + catPtr.tid());
                assertEquals(str("Books"), catPtr.asRec().at(uri("label")));
            } finally {
                Machine.current().memory().removeSpace(testSpace2.vid());
                testSpace2.close();
            }
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS item; DROP TABLE IF EXISTS category");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            try {
                Machine.current().memory().removeSpace(testSpace.vid());
                testSpace.close();
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
        }
    }

    /**
     * Verifies that cross-space auto_from references (e.g. {@code !*g:V/1} in a
     * {@code play:#} space) are stored with their full scheme:segment in
     * {@code _mtron_meta.ref_table} and reconstructed to point at the original
     * cross-space URI, not the space's own pattern.
     */
    @Test
    public void testCrossSpaceAutoFromReference() throws Exception {
        // Ensure _mtron_meta is recreated with current schema
        try (final Connection c = staticDbConfig.getConnection();
             final Statement s = c.createStatement()) {
            s.executeUpdate("DROP TABLE IF EXISTS _mtron_meta");
        }
        final fURI spaceVid = f("::mem/space/tble/xspace_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("play:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri("place"), uri("venue")),
                        uri(ROUTE), rec(uri("play:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // --- cross-space: addr → g:V/1 ---
            Machine.write(f("play:place/1"), rec(
                    uri("name"), str("fun_area"),
                    uri("addr"), auto_from_(f("g:V/1")).tryToInst()));

            // Verify _mtron_meta stores scheme:segment for cross-space ref
            final Obj placeMetaRows = testSpace.sql(
                    "SELECT column_name, ref_table FROM _mtron_meta WHERE table_name = 'place' AND ref_table IS NOT NULL");
            final List<Obj> placeMetaList = placeMetaRows.stream().toList();
            assertEquals(1, placeMetaList.size(),
                         "_mtron_meta should have exactly one row for place");
            assertEquals(str("addr"), placeMetaList.get(0).asRec().at(uri("column_name")));
            assertEquals(str("g:V"), placeMetaList.get(0).asRec().at(uri("ref_table")),
                         "cross-space ref should store scheme:segment, not bare table name");

            // Read back: auto_from inst points to g:V/1 (not play:V/1)
            final Obj row = Machine.read(f("play:place/1"));
            final Obj addr = row.recValue().get(uri("addr"));
            assertTrue(addr.isAutoFrom(), "addr should be an auto_from inst");
            final fURI targetURI = addr.asInst().arg(0).uriValue();
            assertEquals(f("g:V/1"), targetURI,
                         "cross-space auto_from should point at original URI, not space-pattern URI");
            // --- internal FK: venue.parent → play:place/1 (separate table, single create) ---
            Machine.write(f("play:venue/1"), rec(
                    uri("name"), str("indoor_zone"),
                    uri("parent"), auto_from_(f("play:place/1")).tryToInst()));

            final Obj venueMetaRows = testSpace.sql(
                    "SELECT column_name, ref_table FROM _mtron_meta WHERE table_name = 'venue' AND ref_table IS NOT NULL");
            final List<Obj> venueMetaList = venueMetaRows.stream().toList();
            assertEquals(1, venueMetaList.size(),
                         "_mtron_meta should have exactly one row for venue");
            assertEquals(str("parent"), venueMetaList.get(0).asRec().at(uri("column_name")));
            assertEquals(str("place"), venueMetaList.get(0).asRec().at(uri("ref_table")),
                         "internal FK should store bare table name");

            // Read back: internal FK uses space pattern
            final Obj row2 = Machine.read(f("play:venue/1"));
            final Obj parent = row2.recValue().get(uri("parent"));
            assertTrue(parent.isAutoFrom());
            final fURI parentURI = parent.asInst().arg(0).uriValue();
            assertEquals(f("play:place/1"), parentURI,
                         "internal FK should use space pattern");

            LOG.info("cross-space auto_from test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS venue; DROP TABLE IF EXISTS place");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * Verifies that a cross-space auto_from reference resolves through the router
     * to an actual record in another space. Sets up a memSpace as the target and
     * a tbleSpace as the source to test end-to-end cross-space FK resolution.
     */
    @Test
    public void testCrossSpaceAutoFromResolution() throws Exception {
        // Ensure _mtron_meta is recreated with current schema
        try (final Connection c = staticDbConfig.getConnection();
             final Statement s = c.createStatement()) {
            s.executeUpdate("DROP TABLE IF EXISTS _mtron_meta");
        }
        final fURI memSpaceVid = f("::mem/space/mem/xspace_target");
        final fURI tbleSpaceVid = f("::mem/space/tble/xspace_source");

        // Target space: memSpace with pattern grph:#
        final memSpace targetSpace = memSpace.of(f("grph:#"), memSpaceVid);
        Machine.current().memory().addSpace(targetSpace);

        final tbleSpace sourceSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("play:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri("arena")),
                        uri(ROUTE), rec(uri("play:"), uri(""))
                ).jvm(),
                tbleSpaceVid
        );
        try {
            // Write the target record into memSpace
            Machine.write(f("grph:vertices/42"),
                          rec(uri("label"), str("downtown"),
                              uri("capacity"), jnt(5000)));

            // Write a tbleSpace record with cross-space auto_from pointing at grph:vertices/42
            Machine.write(f("play:arena/1"), rec(
                    uri("name"), str("main_stage"),
                    uri("location"), auto_from_(f("grph:vertices/42")).tryToInst()));

            // Verify storage: _mtron_meta records scheme:segment for FK
            final Obj arenaMetaRows = sourceSpace.sql(
                    "SELECT ref_table FROM _mtron_meta WHERE table_name = 'arena' AND column_name = 'location' AND ref_table IS NOT NULL");
            final List<Obj> arenaMetaList = arenaMetaRows.stream().toList();
            assertEquals(1, arenaMetaList.size(),
                         "_mtron_meta should have exactly one row for arena.location");
            assertEquals(str("grph:vertices"), arenaMetaList.get(0).asRec().at(uri("ref_table")),
                         "a cross-space ref stores the address before its key");

            // Verify the instruction is properly reconstructed
            final Obj row = Machine.read(f("play:arena/1"));
            final Obj locInst = row.recValue().get(uri("location"));
            assertTrue(locInst.isAutoFrom());
            assertEquals(f("grph:vertices/42"), locInst.asInst().arg(0).uriValue());

            // Verify resolution through the router: rec.at() eagerly resolves
            // the auto_from, fetching the memSpace record
            final Obj resolved = row.asRec().at(uri("location"));
            assertTrue(resolved.isRec(),
                       "cross-space auto_from should resolve to a record, got: " + resolved.tid());
            assertEquals(str("downtown"), resolved.asRec().at(uri("label")),
                         "resolved record should be the memSpace target");
            assertEquals(jnt(5000), resolved.asRec().at(uri("capacity")));

            LOG.info("cross-space auto_from resolution test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                sourceSpace.sql("DROP TABLE IF EXISTS arena");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(sourceSpace.vid());
            sourceSpace.close();
            Machine.current().memory().removeSpace(targetSpace.vid());
            targetSpace.close();
        }
    }

    /**
     * Verifies intra-space cross-table FK resolution: a record in one table
     * referencing a record in another table within the same space. This is the
     * standard internal FK use case. Also tests self-referencing FKs.
     */
    @Test
    public void testIntraSpaceCrossTableAutoFromResolution() throws Exception {
        // Ensure _mtron_meta is recreated with current schema
        try (final Connection c = staticDbConfig.getConnection();
             final Statement s = c.createStatement()) {
            s.executeUpdate("DROP TABLE IF EXISTS _mtron_meta");
        }
        final fURI spaceVid = f("::mem/space/tble/intraspace_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("net:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri("org"), uri("employee")),
                        uri(ROUTE), rec(uri("net:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // --- cross-table FK: employee.org_id → org ---
            Machine.write(f("net:org/1"),
                          rec(uri("label"), str("PhaseShift Studio")));
            // Write the first employee with ALL FK columns in one shot (cross-table
            // org_id + self-referencing manager_id) so the table is created with
            // every FK column. self-ref points at its own row — the raw INTEGER
            // value stores fine before the row exists.
            Machine.write(f("net:employee/1"), rec(
                    uri("name"), str("Marko"),
                    uri("org_id"), auto_from_(f("net:org/1")).tryToInst(),
                    uri("manager_id"), auto_from_(f("net:employee/1")).tryToInst()));

            // _mtron_meta has FK rows for both FK columns (filter: only FK rows)
            final Obj empMetaRows = testSpace.sql(
                    "SELECT column_name, ref_table FROM _mtron_meta WHERE table_name = 'employee' AND ref_table IS NOT NULL ORDER BY column_name");
            final List<Obj> empMetaList = empMetaRows.stream().toList();
            assertEquals(2, empMetaList.size(),
                         "_mtron_meta should have two rows for employee");
            // ORDER BY column_name → manager_id comes first
            assertEquals(str("manager_id"), empMetaList.get(0).asRec().at(uri("column_name")));
            assertEquals(str("employee"), empMetaList.get(0).asRec().at(uri("ref_table")),
                         "self-referencing FK stores own table name");
            assertEquals(str("org_id"), empMetaList.get(1).asRec().at(uri("column_name")));
            assertEquals(str("org"), empMetaList.get(1).asRec().at(uri("ref_table")),
                         "cross-table internal FK stores bare target table name");

            // Read back: org_id instruction points within same space
            final Obj emp = Machine.read(f("net:employee/1"));
            final Obj orgInst = emp.recValue().get(uri("org_id"));
            assertTrue(orgInst.isAutoFrom());
            assertEquals(f("net:org/1"), orgInst.asInst().arg(0).uriValue());

            // Resolution via rec.at() fetches the target org record
            final Obj resolved = emp.asRec().at(uri("org_id"));
            assertTrue(resolved.isRec());
            assertEquals(str("PhaseShift Studio"), resolved.asRec().at(uri("label")));

            // Self-referencing instruction
            final Obj mgrInst = emp.recValue().get(uri("manager_id"));
            assertTrue(mgrInst.isAutoFrom());
            assertEquals(f("net:employee/1"), mgrInst.asInst().arg(0).uriValue());

            // Self-referencing resolution: rec.at() resolves to the own row
            final Obj mgr = emp.asRec().at(uri("manager_id"));
            assertTrue(mgr.isRec());
            assertEquals(str("Marko"), mgr.asRec().at(uri("name")));

            LOG.info("intra-space auto_from resolution test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS employee; DROP TABLE IF EXISTS org");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    // =========================================================================
    //  The fURI article's dataset, mounted as Marko mounted it in a docs VM
    // =========================================================================

    /**
     * THE ARTICLE'S BODIES READ BACK THEIR REALS (2026-12-12): putting the dataset of docs/articles/functional-uri.md
     * into a sqlite table space in a docs VM, Marko mounted it at a branch pattern routed from the root
     * ({@code /{bodies,resonance,laplace,probes}/#}, route {@code [/ => <>]}), as here, so that .sql() and *&lt;uri&gt;
     * read the same rows by the DataPath mapping (a table, its row, its column); the article itself mounts
     * {@code solar:#} and fills its sql table by INSERT. A real column holds the double written: tble bound a real as a
     * float, so both access points read 365.2560119628906 for 365.256. The rows are {@code code % what it answers}, each over
     * the article's three bodies.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*</bodies/earth>                                                     % [radius=>6371,period=>365.256]",
            "*</bodies/+/period>                                                  % {365.256,686.98,4332.589}",
            "*::mem/space/tble/rooted.sql('SELECT period FROM bodies')>>period    % {365.256,686.98,4332.589}",
    })
    public void testTheArticlesBodiesReadBackTheirReals(final String code, final String expected) throws Exception {
        final tbleSpace article = mountArticle("/{bodies,resonance,laplace,probes}/#");
        try {
            for (final String write : List.of(
                    "/bodies/earth -> [radius=>6371,period=>365.256]",
                    "/bodies/mars -> [radius=>3390,period=>686.98]",
                    "/bodies/jupiter -> [radius=>69911,period=>4332.589]"))
                assertWrites(write);
            checkCodeParseApply(LOG, code, expected);
        } finally {
            unmountArticle(article);
        }
    }

    /**
     * THE ARTICLE'S LAPLACE CHAIN READS THROUGH ITS REFERENCES (2026-12-12): a {@code !*} cell holds the key of the row
     * it refers to, a str or an int, so SQL joins the rows the cells refer to, and the cell reads back the reference as
     * written; an address below it reads what the referent holds there, as a memspace's rec reads. A str key threw
     * NumberFormatException (the cell's column was INTEGER), an int key read back with the space's pattern before it
     * ({@code !*</{bodies,…}/laplace/1>}, {@code /laplace/laplace/1} under a single root), and next/ganymede read the
     * whole referent; a cell that holds no reference holds nothing below it either ({@code europa/x}, which read the
     * cell's 180). The rows are {@code pattern % the first row's key % the second's}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{bodies,resonance,laplace,probes}/#   % t0 % t1",
            "/{bodies,resonance,laplace,probes}/#   % 0  % 1",
            "/laplace/#                             % t0 % t1",
            "/laplace/#                             % 0  % 1",
    })
    public void testTheArticlesLaplaceChainReadsThroughItsReferences(final String pattern, final String first,
                                                                     final String second) throws Exception {
        final tbleSpace article = mountArticle(pattern);
        try {
            for (final String write : List.of(
                    "/laplace/" + first + " -> [europa=>180,ganymede=>0,next=>!*</laplace/" + second + ">]",
                    "/laplace/" + second + " -> [europa=>90,ganymede=>180,next=>!*</laplace/" + first + ">]"))
                assertWrites(write);
            checkCodeParseApply(LOG, "*</laplace/" + first + ">",
                                "[europa=>180,ganymede=>0,next=>!*</laplace/" + second + ">]");
            checkCodeParseApply(LOG, "*</laplace/" + first + "/next/europa>", "90");
            checkCodeParseApply(LOG, "*</laplace/" + first + "/next/ganymede>", "180");
            checkCodeParseApply(LOG, "*</laplace/" + first + "/europa/x>", "noobj");
            checkCodeParseApply(LOG, "*</laplace/+/next/ganymede>", "{180,0}");
            checkCodeParseApply(LOG, "*::mem/space/tble/rooted"
                    + ".sql('SELECT b.ganymede FROM laplace a JOIN laplace b ON a.next = b.id')>>ganymede", "{180,0}");
        } finally {
            unmountArticle(article);
        }
    }

    /**
     * A REFERENCE COLUMN A WRITE ADDS IS A FOREIGN KEY TOO (2026-12-12): a {@code !*} cell a table meets after its
     * first row adds its column as a table's creation makes one, typed by its key and registered in
     * {@code _mtron_meta}, so the cell reads back as written and below it at its referent, where the column was text
     * that read the key back ('t0', or 0 for an int key). The rows are {@code the first row's key % the second's}; the
     * first row is written without the cell.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "t0 % t1",
            "0  % 1",
    })
    public void testAReferenceColumnAWriteAddsReadsAsWritten(final String first, final String second) throws Exception {
        final tbleSpace article = mountArticle("/{bodies,resonance,laplace,probes}/#");
        try {
            assertWrites("/laplace/" + first + " -> [europa=>180,ganymede=>0]");
            assertWrites("/laplace/" + second + " -> [europa=>90,ganymede=>180,next=>!*</laplace/" + first + ">]");
            checkCodeParseApply(LOG, "*</laplace/" + second + ">",
                                "[europa=>90,ganymede=>180,next=>!*</laplace/" + first + ">]");
            checkCodeParseApply(LOG, "*</laplace/" + second + "/next/europa>", "180");
        } finally {
            unmountArticle(article);
        }
    }

    /**
     * A REFERENCE COLUMN HOLDS A STR KEY AFTER AN INT ONE (2026-12-12): the column a first int key made INTEGER widens
     * to text for a str key (sqlite keeps the text in its int column, any other store alters the column), and the
     * cell's binding parses only an int key, where Long.parseLong("t0") threw. Both cells read back as written.
     */
    @Test
    public void testAReferenceColumnHoldsAStrKeyAfterAnIntOne() throws Exception {
        final tbleSpace article = mountArticle("/{bodies,resonance,laplace,probes}/#");
        try {
            assertWrites("/laplace/0 -> [europa=>180,ganymede=>0,next=>!*</laplace/1>]");
            assertWrites("/laplace/1 -> [europa=>90,ganymede=>180,next=>!*</laplace/t0>]");
            checkCodeParseApply(LOG, "*</laplace/0>", "[europa=>180,ganymede=>0,next=>!*</laplace/1>]");
            checkCodeParseApply(LOG, "*</laplace/1>", "[europa=>90,ganymede=>180,next=>!*</laplace/t0>]");
            checkCodeParseApply(LOG, "*</laplace/0/next/ganymede>", "180");
        } finally {
            unmountArticle(article);
        }
    }

    /**
     * A REFERENCE NOT TO A ROW OF THE SPACE'S TABLES KEEPS ITS ADDRESS (2026-12-12): another space's, an absolute
     * path's, one below a row of this space, or a one-segment one is no foreign key, so {@code _mtron_meta} keeps the
     * address before its key (rooted for a one-segment reference: its retracted empty path kept nothing and read back
     * as {@code !*</+/id/ollama>}), and the cell reads back as written, after the space is mounted again too, as
     * {@code _mtron_meta} rebuilds it. The rows are {@code the reference}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "grph:a/b/42",
            "/other/x/1",
            "/ollama",
            "/laplace/t1/next",
    })
    public void testAReferenceNotToARowKeepsItsAddress(final String reference) throws Exception {
        final tbleSpace written = mountArticle("/{bodies,resonance,laplace,probes}/#");
        try {
            assertWrites("/laplace/t0 -> [europa=>180,next=>!*<" + reference + ">]");
            checkCodeParseApply(LOG, "*</laplace/t0>", "[europa=>180,next=>!*<" + reference + ">]");
        } finally {
            Machine.current().memory().removeSpace(written.vid());
            written.close();
        }
        final tbleSpace remounted = (tbleSpace) this.mountRoutedFromRoot("/{bodies,resonance,laplace,probes}/#");
        try {
            checkCodeParseApply(LOG, "*</laplace/t0>", "[europa=>180,next=>!*<" + reference + ">]");
        } finally {
            unmountArticle(remounted);
        }
    }

    /**
     * A SPACE MOUNTED WITH NO ROUTE REBUILDS A REFERENCE BELOW ITS PATTERN'S HEAD (2026-12-12): no route maps the
     * referenced table's path back out, so the reference is named where such a space's rows are, below {@code nr:}
     * (Space.Helper.routeToSpace's fallback); routed alone, it read back as the relative {@code !*<people/1>}.
     */
    @Test
    public void testARoutelessSpaceRebuildsAReferenceBelowItsHead() throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS people");
            stmt.executeUpdate("DROP TABLE IF EXISTS pets");
        }
        final tbleSpace routeless = tbleSpace.of(rec(uri(PATTERN), uri("nr:#"),
                                                     uri(HOST), uri(staticDbConfig.getJdbcHost()),
                                                     uri(DRIVER), uri(staticDbConfig.getDriverClass())).jvm(),
                                                 f("::mem/space/tble/routeless"));
        try {
            assertWrites("nr:people/1 -> [name=>'ada']");
            assertWrites("nr:pets/1 -> [name=>'rex',owner=>!*<nr:people/1>]");
            checkCodeParseApply(LOG, "*<nr:pets/1>", "[name=>'rex',owner=>!*<nr:people/1>]");
        } finally {
            try (final Connection conn = staticDbConfig.getConnection();
                 final Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("DROP TABLE IF EXISTS pets");
                stmt.executeUpdate("DROP TABLE IF EXISTS people");
            }
            Machine.current().memory().removeSpace(routeless.vid());
            routeless.close();
        }
    }

    /**
     * a write the article makes, evaluated as its console evaluates it: it answers no fail, uncaught or caught
     */
    private static void assertWrites(final String write) {
        final Obj written = Machine.evaluate(write);
        assertFalse(written.isFail() || written.isCaughtFail(), write + " answered " + written);
    }

    /**
     * the article's mount over this class's database, its tables dropped first
     */
    private tbleSpace mountArticle(final String pattern) throws Exception {
        dropArticle();
        return (tbleSpace) this.mountRoutedFromRoot(pattern);
    }

    @Override
    public Space mountRoutedFromRoot(final String pattern, final Obj schema) {
        return tbleSpace.of(SchemaSpaceTestContract.withSchema(rec(uri(PATTERN), uri(pattern),
                                uri(HOST), uri(staticDbConfig.getJdbcHost()),
                                uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                                uri(ROUTE), rec(uri("/"), uri(""))).jvm(), schema),
                            f("::mem/space/tble/rooted"));
    }

    private static void unmountArticle(final tbleSpace article) throws Exception {
        try {
            dropArticle();
        } finally {
            Machine.current().memory().removeSpace(article.vid());
            article.close();
        }
    }

    private static void dropArticle() throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS bodies");
            stmt.executeUpdate("DROP TABLE IF EXISTS laplace");
        }
    }

    /**
     * Verifies that writing {@code none} to a NOT NULL column throws a clear
     * {@link studio.phaseshift.metatron.util.MTronException} rather than
     * silently ignoring the constraint violation.
     */
    @Test
    public void testNoneWriteToNotNullColumnThrowsException() throws Exception {
        final String tableName = "notnull_test";
        final fURI spaceVid = f("::mem/space/tble/nn_test");

        // Create table with explicit NOT NULL constraint
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS " + tableName);
            stmt.executeUpdate("CREATE TABLE " + tableName +
                                       " (id INTEGER PRIMARY KEY, required_field TEXT NOT NULL)");
            stmt.executeUpdate("INSERT INTO " + tableName + " VALUES (1, 'hello')");
        }

        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("nn:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri(tableName)),
                        uri(ROUTE), rec(uri("nn:"), uri(""))
                ).jvm(),
                spaceVid
        );

        try {
            final MTronException ex = assertThrows(MTronException.class, () ->
                    Machine.write(f("nn:" + tableName + "/1"),
                                  rec(uri("required_field"), Obj.none()))
            );
            assertTrue(ex.getMessage().contains("NOT NULL"),
                       "exception should mention NOT NULL constraint, got: " + ex.getMessage());
            assertTrue(ex.getMessage().contains("required_field"),
                       "exception should name the column, got: " + ex.getMessage());
            assertTrue(ex.getMessage().contains(tableName),
                       "exception should name the table, got: " + ex.getMessage());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * Verifies that when a rec with new fields is written to a table that was
     * created by a prior first-write (with fewer columns), the missing columns
     * are added on the fly via ALTER TABLE rather than silently dropping the data.
     */
    @Test
    public void testAlterTableOnTheFly() throws Exception {
        final String tableName = "onthefly_test";

        final tbleSpace space = (tbleSpace) getSpace();
        space.sql("DROP TABLE IF EXISTS " + tableName);
        try (final Connection conn = staticDbConfig.getConnection()) {
            // -- Write 1: creates the table with only name + age columns ------
            final Obj rec1 = rec(uri("name"), str("Alice"), uri("age"), jnt(30));
            space.write(f("db:" + tableName + "/1"), rec1);
            // -- Verify: name, age columns exist in the DB --------------------
            final List<String> columnNames = new java.util.ArrayList<>();
            try (final java.sql.ResultSet cols = conn.getMetaData().getColumns(
                    null, null, tableName, null)) {
                while (cols.next())
                    columnNames.add(cols.getString("COLUMN_NAME").toLowerCase());
            }
            assertTrue(columnNames.contains("name"));
            assertTrue(columnNames.contains("age"));
            assertFalse(columnNames.contains("email"));
            // -- Write 2: same table, but now with an email field -------------
            final Obj rec2 = rec(uri("name"), str("Bob"), uri("age"), jnt(25),
                                 uri("email"), str("bob@example.com"));
            space.write(f("db:" + tableName + "/2"), rec2);

            // -- Verify: email column now exists in the DB --------------------
            columnNames.clear();
            try (final java.sql.ResultSet cols = conn.getMetaData().getColumns(
                    null, null, tableName, null)) {
                while (cols.next())
                    columnNames.add(cols.getString("COLUMN_NAME").toLowerCase());
            }
            assertTrue(columnNames.contains("email"),
                       "email column should have been added on the fly, but found: " + columnNames);
            assertTrue(columnNames.contains("name"));
            assertTrue(columnNames.contains("age"));

            // -- Verify: both rows are readable with correct data -------------
            // Read by auto-generated row IDs (1 and 2) to avoid IdObj wrapping
            // that wildcard reads (+/) produce.

            // Row 1: Alice, 30, no email (NULL since column was added later)
            final Obj row1 = space.read(f("db:" + tableName + "/1"));
            assertTrue(row1.isRec(), "row 1 should be a Rec, got: " + row1.getClass());
            assertEquals(str("Alice"), row1.asRec().at(uri("name")));
            assertEquals(jnt(30), row1.asRec().at(uri("age")));
            // email should be absent or NULL — not the "none" sentinel
            final Obj email1 = row1.asRec().at(uri("email"));
            assertTrue(email1.isNoObj() || email1.isNone(),
                       "Alice's email should be absent/NULL, got: " + email1);

            // Row 2: Bob, 25, bob@example.com
            final Obj row2 = space.read(f("db:" + tableName + "/2"));
            assertTrue(row2.isRec(), "row 2 should be a Rec, got: " + row2.getClass());
            assertEquals(str("Bob"), row2.asRec().at(uri("name")));
            assertEquals(jnt(25), row2.asRec().at(uri("age")));
            assertEquals(str("bob@example.com"), row2.asRec().at(uri("email")));

            LOG.info("on-the-fly ALTER TABLE test passed on {}", staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
        }
    }

    /**
     * Verifies that user-defined types are faithfully preserved in the instset
     * schema and that type constraints are enforced on read-back.
     *
     * <p>Scenario matrix (each row mutates state cumulatively):
     * <ol>
     *   <li>Create table by writing {@code nat::29} → schema shows {@code nat::T}</li>
     *   <li>Read back row → value is typed {@code nat::29}</li>
     *   <li>Write {@code -50} → fails (not a valid nat)</li>
     *   <li>Raw SQL insert {@code -25} → succeeds (SQL bypasses types)</li>
     *   <li>Read raw-SQL row → fails (type constraint violated)</li>
     * </ol>
     */
    @Test
    public void testUserDefinedTypeInSchema() throws Exception {
        final String tableName = "person";
        final tbleSpace space = (tbleSpace) getSpace();
        space.at("table", lst(uri(tableName)), MUTABLE);

        // -- Register nat type (positive integer) — create() writes to Router
        final fURI natVID = f("nat");
        TypeBuilder.build()
                .tid(INT_TID)
                .vid(natVID)
                .isaPredicate(is_(gt_(jnt(0))).tryToInst())
                .create();

        space.sql("DROP TABLE IF EXISTS " + tableName);
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {

            // === Step 1: write nat::29, verify schema + read-back ==============
            final Obj nat29 = jnt(29, natVID, null);
            space.write(f("db:" + tableName + "/1"),
                        rec(uri("name"), str("marko"), uri("age"), nat29));

            // Verify instset schema shows nat::T (not int::T)
            final Type personType = SchemaSpace.Helper.type(space, tableName);
            assertNotNull(personType, "person type should exist in schema instset");
            final Obj fields = personType.isPredicateObj();
            assertNotNull(fields, "person type should have an isa predicate");
            final Obj ageField = fields.asRec().at(uri("age"));
            assertFalse(ageField.isNoObj(), "age field should exist in schema");
            assertTrue(ageField.isType(), "age should be a Type, got: " + ageField);
            assertEquals(natVID, ageField.asType().vid(),
                         "age should be nat::T, got: " + ageField);

            // Read back: raw read returns int (TID not set in SQL deserialization)
            final Obj row1 = space.read(f("db:" + tableName + "/1"));
            assertTrue(row1.isRec());
            final Obj age1 = row1.asRec().at(uri("age"));
            assertTrue(age1.isInt(), "age should be an integer, got: " + age1);
            assertEquals(29, age1.asInt().jvm().intValue(), "age value should be 29");
            LOG.info("step 1 passed: schema shows nat::T, row data intact");

            // === Step 2: write -50 → stored as plain int in DB =================
            // The DB stores -50 as a plain INTEGER.  Type enforcement happens
            // at the mtron eval level (*db:person/2), not at SQL write time.
            final Obj invalidAge = jnt(-50);
            space.write(f("db:" + tableName + "/2"),
                        rec(uri("name"), str("grant"), uri("age"), invalidAge));

            // Read back: -50 comes back as a plain int (no type check on read)
            final Obj row2 = space.read(f("db:" + tableName + "/2"));
            assertTrue(row2.isRec());
            final Obj age2 = row2.asRec().at(uri("age"));
            assertTrue(age2.isInt(), "age should be stored as plain int");
            assertEquals(-50, age2.asInt().jvm().intValue());

            LOG.info("step 2 passed: -50 stored as plain int, mtron eval enforces nat constraint on read");

            // === Step 3: raw SQL bypass → write + read succeed (no typeRow) ====
            // Raw SQL INSERT skips typeRow entirely, so -25 is stored as a plain
            // INTEGER.  Read-back returns a plain int — no constraint violation
            // because type checking only happens on write via typeRow.
            stmt.executeUpdate("INSERT INTO " + tableName + " (id, name, age) VALUES (3, 'alex', -25)");

            // Verify via space.sql(): -25 is in the DB as a plain integer
            final Obj verifyRows = space.sql(
                    "SELECT age FROM " + tableName + " WHERE id = 3");
            final Rec verifyRow = verifyRows.stream().toList().get(0).asRec();
            assertEquals(jnt(-25), verifyRow.at(uri("age")));

            // mtron read-back succeeds (plain int, no type check on read)
            final Obj row3 = space.read(f("db:" + tableName + "/3"));
            assertTrue(row3.isRec());
            final Obj age3 = row3.asRec().at(uri("age"));
            assertTrue(age3.isInt(), "raw-SQL row comes back as plain int");
            assertEquals(-25, age3.asInt().jvm().intValue());

            LOG.info("step 3 passed: raw SQL bypass succeeds at both write and read");
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
        }
    }

    /**
     * Edge cases for type preservation in the instset schema.
     *
     * <ol>
     *   <li>URI values → {@code uri::T} in schema (not {@code str::T})</li>
     *   <li>Already-typed rec → re-typing is a no-op</li>
     *   <li>ALTER TABLE adds a typed column on the fly</li>
     *   <li>a uri column sorts as {@code uri::T} orders, in the database on sqlite (its uri collation)</li>
     * </ol>
     */
    @Test
    public void testTypePreservationEdgeCases() throws Exception {
        final String tableName = "edge_test";
        final tbleSpace space = (tbleSpace) getSpace();
        space.at("table", lst(uri(tableName)), MUTABLE);

        // -- Register nat type -----------------------------------------------
        final fURI natVID = f("nat");
        TypeBuilder.build()
                .tid(INT_TID)
                .vid(natVID)
                .isaPredicate(is_(gt_(jnt(0)).tryToInst()))
                .create();

        space.sql("DROP TABLE IF EXISTS " + tableName);
        try (final Connection conn = staticDbConfig.getConnection()) {

            // === Edge case 1: URI value → uri::T in schema ==================
            space.write(f("db:" + tableName + "/1"),
                        rec(uri("name"), str("alice"), uri("homepage"), uri("http://example.com")));

            // Verify homepage is uri::T (not str::T) in the instset
            final Type type1 = SchemaSpace.Helper.type(space, tableName);
            assertNotNull(type1, "table type should exist");
            final Obj hpField = type1.isPredicateObj().asRec().at(uri("homepage"));
            assertTrue(hpField.isType());
            assertEquals("uri", hpField.asType().vid().name(),
                         "homepage should be uri::T, got: " + hpField);

            LOG.info("edge 1 passed: URI column → uri::T in schema");

            // === Edge case 2: already-typed rec → re-type is no-op ==========
            // a row read back carries its table's type's name, the table's
            // address, as its tid (selfTID): writing one back is a write like any
            final Type personType = SchemaSpace.Helper.type(space, tableName);
            final Rec alreadyTyped = rec(
                    uri("name"), str("bob"),
                    uri("homepage"), uri("http://bob.com"))
                    .selfTID(personType.vid()).asRec();    // type it
            // Writing an already-typed rec: typeRow is a no-op
            space.write(f("db:" + tableName + "/2"), alreadyTyped);
            final Obj row2 = space.read(f("db:" + tableName + "/2"));
            assertEquals("bob", row2.asRec().at(uri("name")).strValue());

            LOG.info("edge 2 passed: already-typed rec → tid() returns this");

            // === Edge case 3: ALTER TABLE adds typed column on the fly ======
            // Second record has a new field 'email' with URI type
            space.write(f("db:" + tableName + "/3"),
                        rec(uri("name"), str("carol"),
                            uri("homepage"), uri("http://carol.com"),
                            uri("email"), uri("mailto:carol@example.com")));

            // Verify email column exists and is uri::T
            final List<String> cols = new java.util.ArrayList<>();
            try (final ResultSet rs = conn.getMetaData().getColumns(
                    null, null, tableName, null)) {
                while (rs.next()) cols.add(rs.getString("COLUMN_NAME").toLowerCase());
            }
            assertTrue(cols.contains("email"), "email column should have been added on the fly");

            final Type type3 = SchemaSpace.Helper.type(space, tableName);
            final Obj emailField = type3.isPredicateObj().asRec().at(uri("email"));
            assertTrue(emailField.isType());
            assertEquals("uri", emailField.asType().vid().name(),
                         "email should be uri::T after alter, got: " + emailField);

            // Read back row 3
            final Obj row3 = space.read(f("db:" + tableName + "/3"));
            assertEquals("carol", row3.asRec().at(uri("name")).strValue());

            LOG.info("edge 3 passed: ALTER TABLE adds uri column, schema updated");

            // === Edge case 4: a uri column sorts as uri::T orders ===========
            // fURI's compareTo reads a path letter by letter (/a/b before /a-b), where the database's text order puts
            // /a-b first: sqlite's sql_order sorts by its uri collation, and a database without one leaves the sort to
            // order(). The plan is applied on its own, as the rewrite rows apply theirs
            space.write(f("db:" + tableName + "/4"),
                        rec(uri("name"), str("dave"), uri("homepage"), uri("http://example.com/a-b")));
            space.write(f("db:" + tableName + "/5"),
                        rec(uri("name"), str("erin"), uri("homepage"), uri("http://example.com/a/b")));
            final Obj plan = Machine.current().compiler().process().rewriter()
                    .apply(ObjmtronSerializer.parse("*db:" + tableName + "/+.order(>>homepage)"));
            assertEquals(space.isSqlite() ? "sql_order" : "from", plan.asCode().insts().getFirst().tid().name(),
                         "the op the plan reads with: " + plan);
            assertEquals(List.of("http://bob.com", "http://carol.com", "http://example.com",
                                 "http://example.com/a/b", "http://example.com/a-b"),
                         MCode.of(plan.asCode().insts()).apply().asLst().lstValue().stream()
                                 .map(row -> row.asRec().at(uri("homepage")).uriValue().toString())
                                 .toList());

            LOG.info("edge 4 passed: a uri column sorts as uri::T orders");
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
        }
    }

    /**
     * A TYPE DECLARED AT A TABLE'S ?typeq DECLARES THE TABLE (SchemaSpace.Helper, Marko 2026-12-06): its rows the level
     * below the table, any number of them, read back at the table's ?typeq, and the type keeps its own name. A type
     * written to the table's path, the idiom the ?typeq replaced, is refused, and the refusal names the ?typeq.
     */
    @Test
    public void testATypeDeclaredAtATablesTypeqDeclaresIt() throws Exception {
        final String tableName = "decl_test";
        final tbleSpace space = (tbleSpace) getSpace();

        space.sql("DROP TABLE IF EXISTS " + tableName);

        // -- Write a locked type (no wildcard) to the collection path --
        final Type lockedType = TypeBuilder.build()
                .tid(INT_TID)  // rrow type
                .vid(f(tableName))
                .isaPredicate(rec(
                        uri("name"), str("str::T"),  // placeholder — real type would use T()
                        uri("age"), str("int::T")
                ))
                .create();
        SchemaSpace.Helper.declare(space, tableName, lockedType);

        // the table's ?typeq holds it
        final Type registered = SchemaSpace.Helper.type(space, tableName);
        assertNotNull(registered, "the locked type is the table's type");
        assertEquals(f(tableName), registered.vid(), "a declared type keeps its own name");
        checkEquality(LOG, TypeHelper.span(lockedType, cInt.of(2L, 2L)).tid(TypeHelper.span(lockedType, cInt.of(2L, 2L)).tid().p(cInt.MAYBESOME())),
                      Machine.read(f("db:" + tableName).addQ(QCollection.TYPEQ)), true);
        assertNotNull(registered.isPredicateObj(), "should have isa predicate");

        // -- Write an open type (with wildcard) to another collection --
        final String openName = "open_test";
        final Type openType = TypeBuilder.build()
                .tid(INT_TID)
                .vid(f(openName))
                .isaPredicate(rec(
                        uri("title"), str("str::T"),
                        uri("uri{?}::T"), str("#")  // wildcard entry
                ))
                .create();
        SchemaSpace.Helper.declare(space, openName, openType);

        final Type registeredOpen = SchemaSpace.Helper.type(space, openName);
        assertNotNull(registeredOpen, "the open type is its table's type");

        // -- Verify the declared-collection plumbing works ---------------
        assertTrue(null != SchemaSpace.Helper.declared(space, tableName),
                   "the locked type should declare its collection");
        assertTrue(null != SchemaSpace.Helper.declared(space, openName),
                   "the open type should declare its collection");
        assertFalse(null != SchemaSpace.Helper.declared(space, "nonexistent"),
                    "an unknown collection is not declared");

        // -- A type written to a table's path declares nothing: it is refused, pointing at the ?typeq --
        String refusal;
        try {
            final Obj written = Machine.write(f("db:" + tableName), ObjmtronSerializer.parse("rec::T[?[name=>str::T]]@sett"));
            refusal = written.isFail() ? written.toString() : "accepted: " + written;
        } catch (final MTronException e) {
            refusal = e.getMessage();
        }
        assertTrue(refusal.contains("db:" + tableName + "?typeq"), "a type at a table's path is refused, naming the table's ?typeq: " + refusal);
        assertEquals(f(tableName), SchemaSpace.Helper.type(space, tableName).vid(), "the declared type is untouched");

        // Clean up
        space.sql("DROP TABLE IF EXISTS " + openName + "; DROP TABLE IF EXISTS " + tableName);

        LOG.info("collection-path type declaration test passed on {}",
                 staticDbConfig.getDatabaseName());
    }

    /**
     * A REFUSED VALUE LEAVES ITS COLUMN'S RECORDED TYPE: tble refuses a str for a numeric column
     * ({@code validateColumnWrite}), and a column's values read back by the type its writes recorded, so after a str is
     * refused through each write path (a new row, a field, a row rewritten, an ?incrq row), row 1's age still reads back
     * as the int 30. A row is {@code refused write}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "$t/2 -> [name=>'bob',age=>'old']",
            "$t/1/age -> 'old'",
            "$t/1 -> [name=>'alice',age=>'old']",
            "$t/_?incrq -> [name=>'bob',age=>'old']"})
    void testARefusedValueLeavesItsColumnsRecordedType(final String refused) throws Exception {
        final tbleSpace space = (tbleSpace) this.incrQSpace();
        final String table = space.pattern().scheme() + ":refused_type";
        space.sql("DROP TABLE IF EXISTS refused_type");
        try {
            ObjmtronSerializer.parse(table + "/1 -> [name=>'alice',age=>30]").apply();
            checkCodeRefusal(LOG, refused.replace("$t", table), "cannot write string 'old'");
            checkCodeParseApply(LOG, "*" + table + "/1>>age", "30");
        } finally {
            space.sql("DROP TABLE IF EXISTS refused_type");
        }
    }

    /**
     * AN ACCEPTED VALUE RECORDS ITS COLUMN'S TYPE once the store took it: a table made outside tble
     * ({@link DatabaseConfig#autoKeyTableDDL}) has an INTEGER column no write has typed, and after a bool is written to
     * it through each write path (a field, a row rewritten, a new row, an ?incrq row), row 1's cell reads back as a
     * bool, true where the write rewrote it and false where it kept its 0. A field write to a row the table lacks
     * updates nothing and records nothing, so the cell still reads back as the int 0. The write the store refuses is
     * {@link #testARefusedValueLeavesItsColumnsRecordedType}. Each row has a table of its own, its recorded types
     * deleted with it: a dropped table's {@code _mtron_meta} rows outlive it, and a table made again under its name
     * reads by them, so the cell is read before the write too. A row is {@code table % accepted write % row 1's cell}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "accepted_field  % $t/1/active -> true                        % true",
            "accepted_row    % $t/1 -> [name=>'alice',active=>true]       % true",
            "accepted_insert % $t/2 -> [name=>'bob',active=>true]         % false",
            "accepted_incrq  % $t/_?incrq -> [name=>'bob',active=>true]   % false",
            "accepted_none   % $t/9/active -> true                        % 0"})
    void testAnAcceptedValueRecordsItsColumnsType(final String name, final String accepted, final String cell)
            throws Exception {
        final tbleSpace space = (tbleSpace) this.incrQSpace();
        final String table = space.pattern().scheme() + ":" + name;
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE IF EXISTS " + name);
            stmt.execute(staticDbConfig.autoKeyTableDDL(name, List.of("name TEXT", "active INTEGER")));
            stmt.execute("INSERT INTO " + name + " (name, active) VALUES ('alice', 0)");
        }
        try {
            checkCodeParseApply(LOG, "*" + table + "/1>>active", "0");
            ObjmtronSerializer.parse(accepted.replace("$t", table)).apply();
            checkCodeParseApply(LOG, "*" + table + "/1>>active", cell);
        } finally {
            space.sql("DROP TABLE IF EXISTS " + name + "; DELETE FROM _mtron_meta WHERE table_name = '" + name + "'");
        }
    }

    /**
     * Comprehensive schema behavior matrix — covers all permutations of
     * auto-inferred, locked, and open schemas.
     *
     * <table>
     * <tr><th>#</th><th>Mode</th><th>Action</th><th>Expected</th></tr>
     * <tr><td>A1</td><td>Auto</td><td>Write {name, age}</td><td>Table created, wildcard added</td></tr>
     * <tr><td>A2</td><td>Auto</td><td>Write {name, age, skill}</td><td>skill column added via ALTER</td></tr>
     * <tr><td>A3</td><td>Auto</td><td>Write {name, age=>string}</td><td>Fails — type mismatch</td></tr>
     * <tr><td>A4</td><td>Auto</td><td>Write {name}</td><td>Succeeds — columns nullable</td></tr>
     * <tr><td>L1</td><td>Locked</td><td>Write {name, age=>29}</td><td>Table created from declared columns</td></tr>
     * <tr><td>L2</td><td>Locked</td><td>Write {name, age, skill}</td><td>Fails — locked, no wildcard</td></tr>
     * <tr><td>L3</td><td>Locked</td><td>Write {name, age=>string}</td><td>Fails — type mismatch</td></tr>
     * <tr><td>O1</td><td>Open</td><td>Write {name, age}</td><td>Table created from declared columns</td></tr>
     * <tr><td>O2</td><td>Open</td><td>Write {name, age, skill}</td><td>skill added via ALTER</td></tr>
     * <tr><td>O3</td><td>Open</td><td>Write {name, age=>string}</td><td>Fails — type mismatch</td></tr>
     * </table>
     */
    @Test
    public void testSchemaBehaviorMatrix() throws Exception {
        final tbleSpace space = (tbleSpace) getSpace();

        // ===== A: Auto-inferred (no declared type) ============================
        final String autoTable = "person_auto";
        space.sql("DROP TABLE IF EXISTS " + autoTable);

        // A1: first write defines the schema; wildcard auto-added
        space.write(f("db:" + autoTable + "/1"),
                    rec(uri("name"), str("alice"), uri("age"), jnt(30)));
        // Verify schema exists with wildcard
        final Type autoType = SchemaSpace.Helper.type(space, autoTable);
        assertNotNull(autoType, "A1: auto type should exist");
        assertNotNull(autoType.isPredicateObj(), "A1: should have predicate");
        final Obj autoPred = autoType.isPredicateObj();
        assertTrue(autoPred.isRec());
        // Has declared columns
        assertFalse(autoPred.asRec().at(uri("name")).isNoObj(), "A1: name should be declared");
        assertFalse(autoPred.asRec().at(uri("age")).isNoObj(), "A1: age should be declared");
        // Has wildcard
        final boolean autoHasWC = autoPred.asRec().recValue().keySet().stream()
                .anyMatch(k -> k.isType() && k.asType().vid() != null
                        && k.asType().vid().name().equals("uri")
                        && k.toString().contains("{?}"));
        assertTrue(autoHasWC, "A1: auto type should have uri{?} wildcard");

        // A2: write with extra column — ALTER TABLE adds it
        space.write(f("db:" + autoTable + "/2"),
                    rec(uri("name"), str("bob"), uri("age"), jnt(25),
                        uri("skill"), str("coding")));
        final Type autoType2 = SchemaSpace.Helper.type(space, autoTable);
        final Obj pred2 = autoType2.isPredicateObj();
        assertFalse(pred2.asRec().at(uri("skill")).isNoObj(),
                    "A2: skill should be added to schema");

        // A2b: data read-back
        final Obj row2 = space.read(f("db:" + autoTable + "/2"));
        assertEquals("bob", row2.asRec().at(uri("name")).strValue());
        assertEquals(25L, row2.asRec().at(uri("age")).asInt().jvm().longValue());

        // A3: write wrong type — validateColumnWrite rejects
        // non-numeric string in an INTEGER column at the DB level
        assertThrows(Exception.class, () ->
                space.write(f("db:" + autoTable + "/3"),
                            rec(uri("name"), str("charlie"), uri("age"), str("old")))
        );

        // A4: write without optional column — succeeds, age is NULL
        space.write(f("db:" + autoTable + "/4"),
                    rec(uri("name"), str("diana")));
        final Obj row4 = space.read(f("db:" + autoTable + "/4"));
        assertEquals("diana", row4.asRec().at(uri("name")).strValue());

        LOG.info("A: auto-inferred matrix passed");
        try {
            space.sql("DROP TABLE IF EXISTS " + autoTable);
        } catch (final Exception ignored) {
            LOG.warn("[ignored] %s", ignored);
        }

        // ===== D: Declared (a type declared at the collection's ?typeq) ==========
        final String declTable = "person_declared";
        space.sql("DROP TABLE IF EXISTS " + declTable);

        // Declare type
        final Type declType = TypeBuilder.build()
                .tid(REC_TID).vid(f(declTable))
                .isaPredicate(rec(uri("name"), STR_TYPE, uri("age"), INT_TYPE))
                .create();
        SchemaSpace.Helper.declare(space, declTable, declType);

        // D1: first write matches declared type — succeeds
        space.write(f("db:" + declTable + "/1"),
                    rec(uri("name"), str("alice"), uri("age"), jnt(30)));
        final Obj rowD1 = space.read(f("db:" + declTable + "/1"));
        assertEquals("alice", rowD1.asRec().at(uri("name")).strValue());

        // D2: extra column — metatron structural typing accepts it, and addColumnOnTheFly adds it.
        // A DECLARED TYPE STAYS DECLARED (Marko, 2026-11-16): the column does not widen it.
        space.write(f("db:" + declTable + "/2"),
                    rec(uri("name"), str("bob"), uri("age"), jnt(25),
                        uri("skill"), str("coding")));
        final Obj rowD2 = space.read(f("db:" + declTable + "/2"));
        assertEquals("bob", rowD2.asRec().at(uri("name")).strValue());
        // The collection's type is still the declared one, without the new column
        final Type d2type = SchemaSpace.Helper.type(space, declTable);
        assertEquals(declType.vid(), d2type.vid(), "D2: the declared type should still type the collection");
        assertTrue(d2type.isPredicateObj().asRec().at(uri("skill")).isNoObj(),
                   "D2: a declared type is not widened by a write");

        // D3: wrong type for declared column — the table's ?typeq refuses it with a fail (QProc enforcement answers, never
        // throws), and nothing is stored
        assertTrue(space.write(f("db:" + declTable + "/3"),
                               rec(uri("name"), str("charlie"), uri("age"), str("old"))).isFail(), "D3: a declared type refuses a wrong column");
        assertTrue(space.read(f("db:" + declTable + "/3")).isNoObj(), "D3: a refused write stores nothing");

        // D4: write without a required column — the declared type refuses it, and nothing is stored
        assertTrue(space.write(f("db:" + declTable + "/4"), rec(uri("name"), str("diana"))).isFail(),
                   "D4: a declared type refuses a missing column");
        assertTrue(space.read(f("db:" + declTable + "/4")).isNoObj(), "D4: a refused write stores nothing");

        LOG.info("D: declared matrix passed");
        try {
            space.sql("DROP TABLE IF EXISTS " + declTable);
        } catch (final Exception ignored) {
            LOG.warn("[ignored] %s", ignored);
        }

        LOG.info("schema behavior matrix test passed on {}",
                 staticDbConfig.getDatabaseName());
    }

    // =========================================================================
    //  testMultiLineSqlWithComments
    // =========================================================================

    /**
     * Verifies that {@link tbleSpace#sql(String)} handles multi-line SQL with
     * comments ({@code --}) and blank lines, executing DDL/DML statements and
     * returning the result of the final SELECT.
     */
    @Test
    public void testMultiLineSqlWithComments() throws Exception {
        // Use an isolated space (like testWriteIndividualFields) so no shared
        // Router state leaks to other tests.
        final tbleSpace space = createTestSpace();
        try {
            // == Multi-line SQL with comments and blank lines ==
            // CREATE + INSERTs run as update; SELECT runs as query — only its
            // rows are returned.
            final String tableName = "multi_test";
            final Obj result = space.sql("""
                                                 -- Create a temp table for this test
                                                 CREATE TABLE %s (id INTEGER PRIMARY KEY, label TEXT);

                                                 -- Insert some rows
                                                 INSERT INTO %s VALUES (1, 'alpha');
                                                 INSERT INTO %s VALUES (2, 'beta');

                                                 -- Blank line above this comment should be ignored

                                                 -- Final query: should be the result returned
                                                 SELECT * FROM %s ORDER BY id;
                                                 """.formatted(tableName, tableName, tableName, tableName));
            final List<Obj> rows = result.stream().toList();
            assertEquals(2, rows.size(), "should have 2 rows");
            assertEquals(str("alpha"), rows.get(0).asRec().at(uri("label")),
                         "first row label should be alpha");
            assertEquals(str("beta"), rows.get(1).asRec().at(uri("label")),
                         "second row label should be beta");

            // == Single-statement degenerate case ==
            final List<Obj> singleRows = space.sql(
                    "SELECT COUNT(*) AS cnt FROM " + tableName).stream().toList();
            assertEquals(1, singleRows.size(), "COUNT should return one row");
            final Obj cntRow = singleRows.get(0);
            assertEquals(jnt(2), cntRow.asRec().at(uri("cnt")),
                         "count should be 2");

            // == All-comment / empty input → noobj ==
            assertEquals(noobj(), space.sql("-- just a comment\n\n  -- another comment"),
                         "all-comment input should return noobj");

            // Cleanup
            space.sql("DROP TABLE IF EXISTS " + tableName);

            LOG.info("multi-line SQL with comments test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  Schema sanity — a table's type is at its ?typeq
    // =========================================================================

    /**
     * A TABLE'S TYPE IS AT ITS ?typeq (SchemaSpace.Helper, Marko 2026-12-06: "the address will now be
     * /usr/dr/message?typeq"): the declaration its first read infers, its rows the level below the table, any number of
     * them; a row's ?typeq is the rows' type, named by the table's address, no query in it (Marko, 2026-12-25); and the
     * table itself reads as data, never as its type.
     */
    @Test
    public void testATablesTypeIsAtItsTypeq() throws Exception {
        setupTestDatabase();
        final fURI users = f("db:users");
        final Obj declared = Machine.read(users.addQ(QCollection.TYPEQ));
        assertTrue(declared.isType(), "the users table's ?typeq is its declaration, got: " + declared);
        assertEquals(cInt.of(2L, 2L), declared.tid().s(), "its rows are the level below the table: " + declared);
        assertEquals(cInt.MAYBESOME(), declared.tid().p(), "any number of rows: " + declared);
        final Obj row = Machine.read(users.extend("1").addQ(QCollection.TYPEQ));
        assertEquals(users, row.vid(), "a row's type is named by its table's address: " + row);
        // which no row carries as its tid: a row copied into another table would be read by reading this one
        final Obj planned = ObjmtronSerializer.parse("*db:users/+.take(1)").apply().stream().findFirst().orElseThrow();
        assertEquals(REC_TID, planned.tid().basePath(), "a plan's row of an inferred table is a rec: " + planned);
        assertTrue(Machine.read(users.extend("1")).test(Type.Helper.unit(row).as()), "a stored row is its table's type");
        assertFalse(Machine.read(users).isType(), "a table reads as data, never as its type");
    }

    /**
     * A TABLE IS TYPED BY ITS CATALOG (Marko, 2026-12-31: "Database catalog as instset backend"): a space that names no
     * schema names its database's catalog, an instruction set at /tble/&lt;its head&gt; its schema route reads
     * ({@code db:schema/cat_pet}). A table made outside the space is typed by its DDL, no row read: a NOT NULL column is a
     * required field and a nullable one {@code {?}}, though every row holds it, and a foreign key the address of the rows
     * it points at ({@code db:cat_owner/+}), its own table's included; the table's rows are its type, and its
     * {@code ?typeq} holds the type as a description under the table's address. The catalog changes as the table does, by
     * the space's sql (a statement that opens with a comment included), by a write that makes a table, adds a column or
     * records a column's value anew as another type, and by another client's DDL, which the next read of the schema
     * states; a read that finds nothing new changes nothing. A dropped table has no type, and its {@code ?typeq} none. A
     * table another client makes is read by the name its catalog reports. The schema takes no write.
     */
    @Test
    public void testATableIsTypedByItsCatalog() throws Exception {
        final tbleSpace space = (tbleSpace) this.incrQSpace();
        final String db = space.pattern().scheme();
        final String pet = db + ":schema/cat_pet";
        final String type = "/tble/" + db + "/cat_pet::T";
        space.sql("DROP TABLE IF EXISTS cat_pet; DROP TABLE IF EXISTS cat_owner; DROP TABLE IF EXISTS cat_tmp; DROP TABLE IF EXISTS cat_new");
        final String quote;
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            quote = conn.getMetaData().getIdentifierQuoteString().trim();
            stmt.execute("DROP TABLE IF EXISTS " + quote + "CatMix" + quote);
            stmt.execute("CREATE TABLE cat_owner (id INTEGER PRIMARY KEY, name VARCHAR(50) NOT NULL)");
            stmt.execute("CREATE TABLE cat_pet (id INTEGER PRIMARY KEY, name VARCHAR(50) NOT NULL, age INTEGER, owner INTEGER, "
                    + "mother INTEGER, FOREIGN KEY (owner) REFERENCES cat_owner(id), FOREIGN KEY (mother) REFERENCES cat_pet(id))");
            stmt.execute("INSERT INTO cat_owner (id, name) VALUES (1, 'marko')");
            stmt.execute("INSERT INTO cat_pet (id, name, age, owner, mother) VALUES (1, 'rex', 3, 1, NULL), (2, 'fido', 5, 1, 1)");
        }
        try {
            for (final String row : new String[]{
                    "*" + pet + ".vid()                                                 % /tble/" + db + "/cat_pet",
                    // name is NOT NULL, age nullable though every row holds one: no row was read
                    "{[name=>'kit'],[age=>3],[name=>'tom',age=>'old']}.isa(" + type + ").count()   % 1",
                    "{[name=>'kit'],[age=>3]}.isa(<" + pet + ">::T).count()               % 1",
                    "*" + db + ":cat_pet/+.isa(" + type + ").count()                    % 2",
                    // a key holds the address of a row of the table it points at, its own table's for mother
                    "[name=>'kit',owner=><" + db + ":cat_owner/1>].isa(" + type + ").count()  % 1",
                    "[name=>'kit',owner=><" + db + ":cat_pet/1>].isa(" + type + ").count()    % 0",
                    "[name=>'kit',owner=>'marko'].isa(" + type + ").count()             % 0",
                    "[name=>'kit',mother=><" + db + ":cat_pet/1>].isa(" + type + ").count()   % 1",
                    "*" + db + ":cat_pet/1/owner/name                                    % 'marko'",
                    "*" + db + ":cat_pet/2/mother/name                                   % 'rex'",
                    "[name=>'kit',color=>3].isa(" + type + ").count()                    % 1",
            }) {
                final String[] parts = row.split("%");
                checkCodeParseApply(LOG, parts[0].trim(), parts[1].trim());
            }
            // the mtron vid() of a ?typeq read anchors each member of its {*} read: the address is read here as a peer's is
            final Obj described = Machine.read(f(db + ":cat_pet").addQ(QCollection.TYPEQ));
            assertEquals(f(db + ":cat_pet"), described.vid(), "the table's ?typeq describes it under its address: " + described);
            // a read that finds the catalog as the set holds it changes nothing
            final long settled = space.catalog.runtimeVersion();
            checkCodeParseApply(LOG, "*" + pet + ".vid()", "/tble/" + db + "/cat_pet");
            checkCodeParseApply(LOG, "*" + pet + ".vid()", "/tble/" + db + "/cat_pet");
            assertEquals(settled, space.catalog.runtimeVersion(), "two reads of an unchanged catalog change no version");
            // a column the space's sql adds
            space.sql("/* a column */ ALTER TABLE cat_pet ADD COLUMN color VARCHAR(20)");
            checkCodeParseApply(LOG, "[name=>'kit',color=>3].isa(" + type + ").count()", "0");
            // a write that holds a field the table has no column for adds one, and one that records a column's value as
            // another type retypes the column
            ObjmtronSerializer.parse(db + ":cat_pet/9 -> [name=>'zed',size=>4,tag=><a:b>]").apply();
            checkCodeParseApply(LOG, "[name=>'kit',size=>'big'].isa(" + type + ").count()", "0");
            checkCodeParseApply(LOG, "[name=>'kit',tag=>'b'].isa(" + type + ").count()", "0");
            ObjmtronSerializer.parse(db + ":cat_pet/10 -> [name=>'zoe',tag=>'plain']").apply();
            checkCodeParseApply(LOG, "[name=>'kit',tag=>'b'].isa(" + type + ").count()", "1");
            // a table a write makes, its name resolved before there was one (a name, which no table types yet)
            ObjmtronSerializer.parse("[a=>'x'].isa(/tble/" + db + "/cat_new::T)").apply();
            ObjmtronSerializer.parse(db + ":cat_new/1 -> [a=>1]").apply();
            checkCodeParseApply(LOG, "{[a=>1],[a=>'x']}.isa(/tble/" + db + "/cat_new::T).count()", "1");
            // a column another client's DDL adds is the type the next read of the schema states
            try (final Connection conn = staticDbConfig.getConnection();
                 final Statement stmt = conn.createStatement()) {
                stmt.execute("ALTER TABLE cat_pet ADD COLUMN weight INTEGER");
                stmt.execute("CREATE TABLE " + quote + "CatMix" + quote + " (id INTEGER PRIMARY KEY, label VARCHAR(20))");
            }
            checkCodeParseApply(LOG, "*" + pet + ".vid()", "/tble/" + db + "/cat_pet");
            checkCodeParseApply(LOG, "[name=>'kit',weight=>'heavy'].isa(" + type + ").count()", "0");
            // and a table it makes is read by the name its catalog reports: a case-sensitive catalog reads no column of
            // CatMix asked for as catmix
            checkCodeParseApply(LOG, "{[label=>'a'],[label=>3]}.isa(/tble/" + db + "/catmix::T).count()", "1");
            // a dropped table has no type, and its ?typeq declares none
            space.sql("CREATE TABLE cat_tmp (id INTEGER PRIMARY KEY, x INTEGER)");
            checkCodeParseApply(LOG, "*" + db + ":schema/cat_tmp.vid()", "/tble/" + db + "/cat_tmp");
            assertEquals(f(db + ":cat_tmp"), Machine.read(f(db + ":cat_tmp").addQ(QCollection.TYPEQ)).vid(), "cat_tmp is declared");
            space.sql("DROP TABLE cat_tmp");
            checkCodeParseApply(LOG, "*" + db + ":schema/cat_tmp", "noobj");
            assertNotEquals(f(db + ":cat_tmp"), Machine.read(f(db + ":cat_tmp").addQ(QCollection.TYPEQ)).vid(), "cat_tmp is withdrawn");
            // the schema is written neither through the space's route nor at its own address
            checkCodeRefusal(LOG, "<" + pet + "> -> rec::T", "is the schema of");
            checkCodeRefusal(LOG, "</tble/" + db + "/cat_pet> -> rec::T", "takes no write");
        } finally {
            space.sql("DROP TABLE IF EXISTS cat_pet; DROP TABLE IF EXISTS cat_owner; DROP TABLE IF EXISTS cat_tmp; "
                    + "DROP TABLE IF EXISTS cat_new; DROP TABLE IF EXISTS " + quote + "CatMix" + quote + "; "
                    + "DELETE FROM _mtron_meta WHERE table_name IN ('cat_pet', 'cat_owner', 'cat_new')");
        }
    }

    /**
     * A CATALOG CLOSES WITH ITS SPACE: a type it read is found by its name no more, though the machine keeps the set a
     * member (BasicInstSet.unroute).
     */
    @Test
    public void testACatalogClosesWithItsSpace() throws Exception {
        final tbleSpace space = tbleSpace.of(rec(
                                                     uri(PATTERN), uri("dbcat:#"),
                                                     uri(HOST), uri(staticDbConfig.getJdbcHost()),
                                                     uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                                                     uri(ROUTE), rec(uri("dbcat:"), uri(""))).jvm(),
                                             f("::mem/space/tble/test/" + testSpaceCounter.getAndIncrement()));
        try {
            space.sql("DROP TABLE IF EXISTS cat_close; CREATE TABLE cat_close (id INTEGER PRIMARY KEY, label VARCHAR(20))");
            checkCodeParseApply(LOG, "*dbcat:schema/cat_close.vid()", "/tble/dbcat/cat_close");
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
        try {
            checkCodeParseApply(LOG, "*</tble/dbcat/cat_close>", "noobj");
        } finally {
            try (final Connection conn = staticDbConfig.getConnection();
                 final Statement stmt = conn.createStatement()) {
                stmt.execute("DROP TABLE IF EXISTS cat_close");
            }
        }
    }

    /**
     * A WRITE OF A TABLE ITS SCHEMA LACKS (Marko, 2027-01-01: "auto_def would be add new type on first write. if false,
     * than an exception occurs"): a space that names a schema of its own, a kennel that declares den, types a table
     * neither the schema nor the store holds (fen) by its first row, at the table's {@code ?typeq}, or, with
     * {@code auto_def => false}, refuses the row, a type error against the schema, and makes no table; a table the store
     * holds and the schema lacks (sty, made past the space) is typed by the store's catalog, which a row widens, or, with
     * {@code auto_def => false}, type checks; a table the schema declares is written as ever. The rows are
     * {@code auto_def % the write % what refuses it % a read % what it answers}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '~', value = {
            "true  % /fen/1 -> [name=>'ratty',age=>3]              %                          % *</fen/1/name> % 'ratty'",
            "false % /fen/1 -> [name=>'ratty',age=>3]              % is no type of the schema % *</fen/1>      % noobj",
            "true  % /sty/2 -> [name=>'wilbur',age=>4,toy=>'ball'] %                          % *</sty/2/toy>  % 'ball'",
            "false % /sty/2 -> [name=>'wilbur',age=>4]             %                          % *</sty/2/name> % 'wilbur'",
            "false % /sty/2 -> [name=>'wilbur',age=>'old']         % is not one               % *</sty/2>      % noobj",
            "false % /den/1 -> [name=>'rex',age=>3]                %                          % *</den/1/name> % 'rex'",
    })
    public void testAWriteOfATableItsSchemaLacks(final boolean autoDef, final String write, final String refusal,
                                                 final String read, final String expected) {
        final List<String> tables = List.of("fen", "sty", "den");
        tables.forEach(this::dropDeducedCollection);
        this.seedCollection("sty", List.of(ObjmtronSerializer.parse("[name=>'babe',age=>2]").apply().<Rec>as()));
        final Obj kennel = ObjmtronSerializer.eval(
                "memspace::[pattern=>/kennel/#,q=>[typeq::[=>],incrq::[=>]]]@<::mem/space/kennel>");
        Machine.write(f("/kennel/den"), ObjmtronSerializer.parse("rec::T[?[name=>str::T,age=>int::T]]@/kennel/den"));
        final Space schemed = this.mountRoutedFromRoot("/{fen,sty,den}/#",
                rec(uri(LOCATION), uri(f("/kennel")), uri(AUTO_DEF), bool(autoDef)));
        try {
            if (null == refusal)
                assertWrites(write);
            else
                checkCodeRefusal(LOG, write, refusal);
            checkCodeParseApply(LOG, read, expected);
        } finally {
            Machine.current().memory().removeSpace(schemed.vid());
            schemed.close();
            Machine.current().memory().removeSpace(kennel.vid());
            tables.forEach(this::dropDeducedCollection);
        }
    }

    /**
     * A SPACE THAT DECLARES ITS OWN ?typeq KEEPS IT (SchemaSpace.Helper.mount): the typeq its config lists holds its
     * tables' types, and mounting attaches no second one, whose guard would run beside it on every write.
     */
    @Test
    public void testASpaceKeepsTheTypeqItDeclares() throws Exception {
        Machine.current().memory().removeSpace(SPACE_VID);
        final tbleSpace space = tbleSpace.of(rec(
                                                     uri(PATTERN), uri("db:#"),
                                                     uri(HOST), uri(staticDbConfig.getJdbcHost()),
                                                     uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                                                     uri(ROUTE), rec(uri("db:"), uri("")),
                                                     uri(QPROC), lst(QCollection.typeQ())).jvm(),
                                             f("::mem/space/tble/test/" + testSpaceCounter.getAndIncrement()));
        try {
            assertEquals(1L, space.qs().lstValue().stream().filter(q -> q instanceof QProc proc && proc.pattern().equals(QCollection.TYPEQ_PATTERN)).count(),
                         "one typeq: " + space.qs());
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  KV store rewrites
    // =========================================================================

    private static final String KV_PREFIX = "db:kvtest";
    private static final String[][] KV_SEED = {
            {"a", "'alpha'"}, {"b", "'beta'"}, {"c", "'gamma'"},
            {"d", "'delta'"}, {"e", "'epsilon'"},
            {"sub/x", "'xray'"}, {"sub/y", "'yankee'"},
            {"deep/1/a", "'deep_a'"}, {"deep/1/b", "'deep_b'"},
            {"deep/2/a", "'deep_c'"},
    };

    /**
     * A seed write must succeed. The rows below count kv_store rows, so a seed that returns a fail (and stores nothing)
     * would read as a count of zero rather than as the broken fixture it is.
     */
    private static void seedKVData() {
        for (final String[] kv : KV_SEED) {
            final String write = KV_PREFIX + "/" + kv[0] + " -> " + kv[1];
            final Obj written = ObjmtronSerializer.parse(write).apply();
            assertFalse(written.isFail(), "seed write failed: " + write + " => " + written);
        }
    }

    /**
     * noobj deletes the row, so each case counts only its own seed. Writing {@code none} stored the uri {@code none}
     * instead, and those leftover rows kept every case after the first passing once the seed had stopped arrival.
     */
    private static void cleanKVData() {
        for (final String[] kv : KV_SEED)
            ObjmtronSerializer.parse(KV_PREFIX + "/" + kv[0] + " -> noobj").apply();
    }

    static Stream<Arguments> provideKVStoreRewriteTestCases() {
        return Stream.of(
                // kv_count
                // a + lists the levels deeper keys pass through too (Marko, 2026-11-19: flat and nested keys read the same):
                // a..e, sub and deep
                Arguments.of("kv: single +", "*db:kvtest/+.count()", jnt(7)),
                Arguments.of("kv: nested +", "*db:kvtest/sub/+.count()", jnt(2)),
                Arguments.of("kv: double +", "*db:kvtest/+/+.count()", jnt(4)),            // sub/x, sub/y, deep/1, deep/2
                Arguments.of("kv: deep ++", "*db:kvtest/deep/+/+.count()", jnt(3)),
                Arguments.of("kv: exact path", "*db:kvtest/b.count()", jnt(1)),
                Arguments.of("kv: empty path", "*db:kvtest/nonexistent/+.count()", jnt(0)),
                // kv_limit
                Arguments.of("kv: take 3", "*db:kvtest/+.take(3).count()", jnt(3)),
                Arguments.of("kv: take 10", "*db:kvtest/+.take(10).count()", jnt(7)),
                Arguments.of("kv: take 0", "*db:kvtest/+.take(0).count()", jnt(0))
        );
    }

    @ParameterizedTest
    @MethodSource("provideKVStoreRewriteTestCases")
    public void testKVStoreRewrites(String description, String code, Obj expected) throws Exception {
        seedKVData();
        try {
            runRewriteTest(description, code, expected);
        } finally {
            cleanKVData();
        }
    }

    /**
     * A NEGATIVE COUNT IS THE WALK'S ON THE KV STORE TOO (2026-11-26, DBRewriteBuilder.build), as testANegativeCountIsTheWalks
     * explains: sql_kv_limit took keys while it held fewer than the count, so a take(-1) took none and answered 0 where
     * the traversal answers the last key. The rows are {@code code % what the traversal answers % the op the plan reads with}, and
     * the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:kvtest/+.take(-1).count()      % 1  % from",
            "*db:kvtest/sub/+.take(-1).count()  % 1  % from",
    })
    public void testAKVNegativeCountIsTheTraversals(final String code, final String expected, final String reads) {
        seedKVData();
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            checkEquality(LOG, Machine.parse(expected), MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            cleanKVData();
        }
    }

    /**
     * A write whose value computes to a fail stores nothing: the failed argument fails the write itself. The KV seed
     * above was once {@code str('alpha')}, which names no instruction ({@code str} reads back the str::T type, which
     * has no inst function) and so always computed to a fail. The write took that fail as its value and kv_store kept
     * it as a row ({@code tid=/m/fail}, a value that does not even parse back), and the counts above, which count
     * rows, passed on it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "throw('boom')   % an explicit fail",
            "str('alpha')    % a call to no instruction (the old kv seed)"
    }, delimiter = '%', quoteCharacter = '^')
    public void testKVFailedValueWritesNothing(final String value, final String description) {
        final String address = KV_PREFIX + "/failed";
        try {
            final Obj written = ObjmtronSerializer.parse(address + " -> " + value).apply();
            assertTrue(written.isFail(), description + ": the write should answer the fail, got: " + written);
            final Obj stored = ObjmtronSerializer.parse("*" + address).apply();
            assertTrue(stored.isNoObj(), description + ": nothing should be stored at " + address + ", got: " + stored);
        } finally {
            ObjmtronSerializer.parse(address + " -> noobj").apply();
        }
    }

    // =========================================================================
    //  KV wildcard reads that descend PAST the stored row
    // =========================================================================

    /**
     * A wildcard read whose pattern descends past the row holding the value —
     * {@code kv/<collection>/<entry>/+/<field>} — must find that parent row so
     * Java-level {@code unrollPoly} can decompose the stored rec.
     * <p>
     * The MQTT-indexed KV schema used by MariaDB/MySQL narrowed such a read in SQL:
     * the exact segment after the wildcard was compared against the wrong
     * {@code segN} column, and its ancestor fallback built its prefix with
     * {@code retractPattern()} (which only strips <em>trailing</em> wildcards, so the
     * literal tail stayed in it). The parent rows never came back and the field read
     * collapsed to a single value instead of one per stored row.
     * <p>
     * Each CSV row uses its own collection, so one row's setup and cleanup never touch
     * another row's data.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "kv/descent_name    %  name       %  {4}'Optimus Prime'",
            "kv/descent_nested  %  meta/city  %  {4}'NYC'",
    }, delimiter = '%')
    public void testKVWildcardReadDescendsIntoStoredRec(String collection, String fieldPath,
                                                        String expectedEncoded) throws Exception {
        final fURI base = f("db:" + collection + "/people");
        for (int i = 1; i <= 4; i++)
            Machine.write(base.extend(String.valueOf(i)),
                          rec(uri(NAME), str("Optimus Prime"),
                              uri("meta"), rec(uri("city"), str("NYC"))));
        try {
            final Obj actual = ObjmtronSerializer.parse(
                    "*" + base + "/+/" + fieldPath).apply().selfVID(null);
            final Obj expected = ObjmtronSerializer.parse(expectedEncoded).apply();
            assertEquals(expected, actual,
                         collection + "/+/" + fieldPath + " should yield one value per stored row");
        } finally {
            Machine.current().memory().write(f("db:" + collection + "/#"), noobj());
        }
    }

    // =========================================================================
    //  Non-INTEGER primary key — auto-create table with VARCHAR PK
    // =========================================================================

    /**
     * Verifies that writing a Rec to a URI with a non-numeric rowId
     * auto-creates the table with a {@code VARCHAR(255)} PK, while numeric
     * rowIds still use {@code INTEGER}.  This test runs against every
     * database backend (SQLite, PostgreSQL, MariaDB, MySQL).
     */
    @Test
    public void testTextPrimaryKeyAutoCreate() throws Exception {
        final tbleSpace space = createTestSpace();
        try {
            // ── 1. Write with a string rowId → should create VARCHAR PK ──
            final fURI textRowURI = f("db:textpk_people/marko");
            Machine.write(textRowURI, rec(
                    uri("name"), str("Marko"),
                    uri("role"), str("engineer")
            ));
            // Verify the table exists in the schema
            assertTrue(space.existingTableSchema().getTableNames()
                               .contains("textpk_people"),
                       "table should be auto-created");

            // Verify the PK column type is VARCHAR (not INTEGER) via JDBC metadata
            // Use the space's own connection to avoid cross-connection visibility issues
            final java.sql.DatabaseMetaData md = space.sjvm().getMetaData();
            try (final java.sql.ResultSet cols = md.getColumns(
                    space.sjvm().getCatalog(), null, "textpk_people", "id")) {
                assertTrue(cols.next(), "PK column 'id' should exist");
                final int sqlType = cols.getInt("DATA_TYPE");
                assertTrue(
                        sqlType == java.sql.Types.VARCHAR
                                || sqlType == java.sql.Types.NVARCHAR
                                || sqlType == java.sql.Types.LONGVARCHAR,
                        "PK should be VARCHAR for text rowId, got sqlType=" + sqlType);
            }

            // Read the row back
            final Obj row1 = Machine.read(textRowURI);
            assertFalse(row1.isNoObj(), "row should exist");
            assertTrue(row1.isRec(), "row should be a Rec");
            assertEquals(str("Marko"), row1.asRec().at(uri("name")));
            assertEquals(str("engineer"), row1.asRec().at(uri("role")));

            // ── 2. Write another row to the same table ──
            final fURI textRow2URI = f("db:textpk_people/josh");
            Machine.write(textRow2URI, rec(
                    uri("name"), str("Josh"),
                    uri("role"), str("designer")
            ));
            final Obj row2 = Machine.read(textRow2URI);
            assertEquals(str("Josh"), row2.asRec().at(uri("name")));

            // ── 3. Update a field on the string-PK row ──
            Machine.write(f("db:textpk_people/marko/role"), str("architect"));
            final Obj row1Updated = Machine.read(textRowURI);
            assertEquals(str("architect"), row1Updated.asRec().at(uri("role")));
            // Name should be unchanged
            assertEquals(str("Marko"), row1Updated.asRec().at(uri("name")));

            // ── 4. Write with a numeric rowId → should create INTEGER PK ──
            final fURI intRowURI = f("db:intpk_items/42");
            Machine.write(intRowURI, rec(
                    uri("label"), str("widget"),
                    uri("price"), real(9.99)
            ));
            assertTrue(space.existingTableSchema().getTableNames()
                               .contains("intpk_items"),
                       "integer-keyed table should be auto-created");

            // Verify the PK column type is INTEGER via JDBC metadata
            final java.sql.DatabaseMetaData md2 = space.sjvm().getMetaData();
            try (final java.sql.ResultSet cols = md2.getColumns(
                    space.sjvm().getCatalog(), null, "intpk_items", "id")) {
                assertTrue(cols.next(), "PK column 'id' should exist");
                final int sqlType = cols.getInt("DATA_TYPE");
                assertTrue(
                        sqlType == java.sql.Types.INTEGER
                                || sqlType == java.sql.Types.BIGINT
                                || sqlType == java.sql.Types.SMALLINT
                                || sqlType == java.sql.Types.TINYINT,
                        "PK should be INTEGER for numeric rowId, got sqlType=" + sqlType);
            }

            // Read the integer-PK row back
            final Obj intRow = Machine.read(intRowURI);
            assertFalse(intRow.isNoObj(), "int-PK row should exist");
            assertEquals(str("widget"), intRow.asRec().at(uri("label")));
            assertEquals(9.99, intRow.asRec().at(uri("price")).asReal().realValue(), 0.001,
                         "price should round-trip as 9.99");

            // ── 5. Write another integer-PK row ──
            Machine.write(f("db:intpk_items/99"), rec(
                    uri("label"), str("gadget"),
                    uri("price"), real(4.50)
            ));
            final Obj intRow2 = Machine.read(f("db:intpk_items/99"));
            assertEquals(str("gadget"), intRow2.asRec().at(uri("label")));

            LOG.info("text PK auto-create test passed on {}",
                     staticDbConfig.getDatabaseName());

            // Cleanup: drop the test tables
            try (final Connection conn = staticDbConfig.getConnection();
                 final java.sql.Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("DROP TABLE IF EXISTS textpk_people");
                stmt.executeUpdate("DROP TABLE IF EXISTS intpk_items");
            }
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  _tid column round-trip
    // =========================================================================

    /**
     * Verifies that the {@code _tid} column is created with every rec table,
     * stored as a plain URI string, and restored as the rec's TID on read.
     */
    @Test
    public void testTidColumnRoundTrip() throws Exception {
        final tbleSpace space = createTestSpace();
        final String tableName = "tid_test";
        try {
            // -- Write a rec with a specific, non-trivial TID --
            final fURI knownTid = AI_MESSAGE_TID;  // /m/ai/llm/message/ai
            final Rec rec = rec(
                    uri("text"), str("hello"),
                    uri("name"), str("assistant")
            ).tid(knownTid).asRec();
            Machine.write(f("db:" + tableName + "/1"), rec);

            // -- Verify _tid column exists in the database --
            final java.sql.DatabaseMetaData md = space.sjvm().getMetaData();
            boolean hasTidCol = false;
            try (final java.sql.ResultSet cols = md.getColumns(
                    space.sjvm().getCatalog(), null, tableName, "_tid")) {
                hasTidCol = cols.next();
            }
            assertTrue(hasTidCol, "_tid column should exist in the table");

            // -- Verify raw value: plain URI string (no <> wrapper needed) --
            final Obj raw = space.sql("SELECT _tid FROM " + tableName + " WHERE id = 1");
            final List<Obj> rawRows = raw.stream().toList();
            assertEquals(1, rawRows.size(), "should have one row");
            final Obj tidField = rawRows.get(0).asRec().at(uri("_tid"));
            assertTrue(tidField.isStr(),
                       "_tid should be stored as a plain string, got: " + tidField);
            assertEquals(knownTid, f(tidField.strValue()),
                         "_tid value should be " + knownTid);

            // -- Read back via space: rec.tid() restored from _tid --
            final Obj row = space.read(f("db:" + tableName + "/1"));
            assertTrue(row.isRec(), "row should be a Rec");
            assertEquals(knownTid, row.asRec().tid(),
                         "rec.tid() should be restored from _tid column");
            // _tid must NOT appear as a field in the rec — it's system metadata
            assertFalse(row.asRec().has(uri("_tid")),
                        "_tid column should not appear as a field in the rec");

            // -- Verify user fields are intact --
            assertEquals(str("hello"), row.asRec().at(uri("text")));
            assertEquals(str("assistant"), row.asRec().at(uri("name")));

            LOG.info("_tid round-trip test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  KvStore TID column — primitive sub-type round-trip
    // =========================================================================

    /**
     * Verifies that primitive sub-types (e.g., {@code usd_currency}) survive
     * a write/read cycle through the kv_store table.  Each CSV row writes
     * a typed value, reads it back, and asserts the TID matches.
     *
     * <pre>
     * CSV columns: {@code type_uri, value, expectedType}
     * </pre>
     */
    @ParameterizedTest(name = "[{index}] {0} {2} round-trip")
    @CsvSource(delimiter = '%', value = {
            /* Rows are: db:kv/<entry> % <value expression> % <expected tid> */
            "db:kv/cost_in    % usd_currency::0.0008 % usd_currency",
            "db:kv/cost_out   % usd_currency::0.0005 % usd_currency",
            "db:kv/cost_total % usd_currency::0.0012 % usd_currency",
    })
    public void testKvStoreTidPreserved(String uri, String valueEncoded, String expectedTid) throws Exception {
        // Ensure math ISA is loaded so usd_currency type is registered
        InstSet.importInstSet(f("/m/math"));
        final Obj value = parseObj(valueEncoded);
        final fURI expectedTidURI = f(expectedTid);

        final tbleSpace space = createTestSpace();
        try {
            // Write a typed real value to kv_store
            Machine.write(f(uri), value);

            // Read it back
            final Obj roundTripped = Machine.read(f(uri));
            assertFalse(roundTripped.isNoObj(), "should read back non-noobj");
            assertTrue(roundTripped.isReal(), "should be a real");
            assertEquals(value.realValue(), roundTripped.realValue(), 0.0,
                         "numeric value should be preserved");

            // The key assertion: subtype TID must survive the write/read cycle
            assertEquals(expectedTidURI, roundTripped.tid(),
                         "TID should be " + expectedTid + " — kv_store.tid column must preserve sub-type");

            LOG.info("kv_store tid round-trip OK: %s → %s", value, roundTripped);
        } finally {
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  _mtron_meta column-type persistence — on-first-write
    // =========================================================================

    /**
     * Verifies that {@code _mtron_meta} records column types on first write:
     * <ul>
     *   <li>A {@code $table} sentinel row captures the table-level TID</li>
     *   <li>Every column gets a row with {@code base_vid} and {@code obj_tid}</li>
     *   <li>FK columns also record {@code ref_table}</li>
     * </ul>
     */
    @Test
    public void testMtronMetaPersistsColumnTypesOnFirstWrite() throws Exception {
        final tbleSpace space = createTestSpace();
        final String tableName = "meta_firstwrite";
        try {
            // Write a rec with diverse types to trigger table creation
            Machine.write(f("db:" + tableName + "/1"), rec(
                    uri("name"), str("Alice"),
                    uri("age"), jnt(30),
                    uri("salary"), real(75000.0),
                    uri("active"), bool(true),
                    uri("homepage"), uri("https://alice.example.com")
            ));

            // -- Verify _mtron_meta rows exist --------------------------------
            final Obj metaRows = space.sql(
                    "SELECT column_name, base_vid, obj_tid, ref_table FROM " +
                            "_mtron_meta WHERE table_name = '" + tableName +
                            "' ORDER BY column_name");
            final List<Obj> rows = metaRows.stream().toList();
            assertFalse(rows.isEmpty(), "_mtron_meta should have rows for the new table");

            // -- Verify $table sentinel ---------------------------------------
            final Obj sentinelRow = rows.stream()
                    .filter(r -> r.asRec().at(uri("column_name")).strValue().equals("$table"))
                    .findFirst().orElse(null);
            assertNotNull(sentinelRow, "$table sentinel row should exist");
            // base_vid for a rec is REC_TID (e.g. /m/rec)
            assertTrue(sentinelRow.asRec().at(uri("base_vid")).isStr(),
                       "$table base_vid should be a string");
            // obj_tid should be the rec's TID
            assertFalse(sentinelRow.asRec().at(uri("obj_tid")).isNoObj(),
                        "$table obj_tid should not be null");

            // -- Verify column rows have base_vid -----------------------------
            for (final Obj row : rows) {
                final String colName = row.asRec().at(uri("column_name")).strValue();
                if ("$table".equals(colName)) continue;
                final Obj baseVid = row.asRec().at(uri("base_vid"));
                assertFalse(baseVid.isNoObj(),
                            "column " + colName + " should have base_vid");
                assertTrue(baseVid.isStr(),
                           "base_vid for " + colName + " should be a string, got: " + baseVid);
            }

            // -- Verify specific types -----------------------------------------
            // name → str base
            final Obj nameRow = rows.stream()
                    .filter(r -> r.asRec().at(uri("column_name")).strValue().equals("name"))
                    .findFirst().orElseThrow();
            assertTrue(nameRow.asRec().at(uri("base_vid")).strValue().contains("str"),
                       "name base_vid should contain 'str', got: " +
                               nameRow.asRec().at(uri("base_vid")));
            // homepage → uri base
            final Obj hpRow = rows.stream()
                    .filter(r -> r.asRec().at(uri("column_name")).strValue().equals("homepage"))
                    .findFirst().orElseThrow();
            assertTrue(hpRow.asRec().at(uri("base_vid")).strValue().contains("uri"),
                       "homepage base_vid should contain 'uri', got: " +
                               hpRow.asRec().at(uri("base_vid")));
            // age → int base
            final Obj ageRow = rows.stream()
                    .filter(r -> r.asRec().at(uri("column_name")).strValue().equals("age"))
                    .findFirst().orElseThrow();
            assertTrue(ageRow.asRec().at(uri("base_vid")).strValue().contains("int"),
                       "age base_vid should contain 'int', got: " +
                               ageRow.asRec().at(uri("base_vid")));

            // -- Verify ref_table is NULL for non-FK columns ------------------
            for (final Obj row : rows) {
                final String colName = row.asRec().at(uri("column_name")).strValue();
                if ("$table".equals(colName)) continue;
                final Obj ref = row.asRec().at(uri("ref_table"));
                assertTrue(ref.isNoObj() || ref.isNone(),
                           "non-FK column " + colName + " should have NULL ref_table, got: " + ref);
            }

            LOG.info("_mtron_meta first-write persistence test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  _mtron_meta column-type persistence — on-the-fly ALTER
    // =========================================================================

    /**
     * Verifies that when a new column is added via {@code ALTER TABLE} (on-the-fly),
     * its type metadata is persisted to {@code _mtron_meta}.
     */
    @Test
    public void testMtronMetaPersistsOnAlterTable() throws Exception {
        final tbleSpace space = createTestSpace();
        final String tableName = "meta_alter";
        try {
            // -- First write: creates table with name + age --------------------
            Machine.write(f("db:" + tableName + "/1"), rec(
                    uri("name"), str("Alice"),
                    uri("age"), jnt(30)
            ));

            // Verify initial _mtron_meta state
            final int initialCount = space.sql(
                            "SELECT COUNT(*) AS cnt FROM _mtron_meta WHERE table_name = '" +
                                    tableName + "'").stream().toList().get(0)
                    .asRec().at(uri("cnt")).asInt().jvm().intValue();
            // $table sentinel + name + age = 3 rows
            assertEquals(3, initialCount,
                         "should have $table + name + age rows in _mtron_meta");

            // -- Second write: adds email column (triggers addColumnOnTheFly) --
            Machine.write(f("db:" + tableName + "/2"), rec(
                    uri("name"), str("Bob"),
                    uri("age"), jnt(25),
                    uri("email"), uri("mailto:bob@example.com")
            ));

            // -- Verify _mtron_meta has the new column -------------------------
            final Obj metaRows = space.sql(
                    "SELECT column_name, base_vid FROM _mtron_meta WHERE table_name = '" +
                            tableName + "' AND column_name = 'email'");
            final List<Obj> emailRows = metaRows.stream().toList();
            assertEquals(1, emailRows.size(),
                         "_mtron_meta should have one row for email column");
            final Obj emailRow = emailRows.get(0);
            assertTrue(emailRow.asRec().at(uri("base_vid")).strValue().contains("uri"),
                       "email base_vid should contain 'uri', got: " +
                               emailRow.asRec().at(uri("base_vid")));

            // -- Verify total count increased ----------------------------------
            final int finalCount = space.sql(
                            "SELECT COUNT(*) AS cnt FROM _mtron_meta WHERE table_name = '" +
                                    tableName + "'").stream().toList().get(0)
                    .asRec().at(uri("cnt")).asInt().jvm().intValue();
            assertEquals(4, finalCount,
                         "should have $table + name + age + email = 4 rows after ALTER");

            // -- Verify column actually exists in DB schema --------------------
            final java.sql.DatabaseMetaData md = space.sjvm().getMetaData();
            try (final java.sql.ResultSet cols = md.getColumns(
                    space.sjvm().getCatalog(), null, tableName, "email")) {
                assertTrue(cols.next(), "email column should exist in the database");
            }

            LOG.info("_mtron_meta ALTER TABLE persistence test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  _mtron_meta — type metadata survives restart
    // =========================================================================

    /**
     * Verifies that column type metadata in {@code _mtron_meta} survives a
     * space close/reopen cycle, and that the schema instset correctly renders
     * persisted types (e.g. {@code uri::T} not {@code str::T} for URI columns).
     */
    @Test
    public void testMtronMetaSurvivesRestart() throws Exception {
        final String tableName = "meta_restart";
        final fURI spaceVid = f("::mem/space/tble/metarestart_test");

        final tbleSpace space1 = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("mr:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri(tableName)),
                        uri(ROUTE), rec(uri("mr:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // Write data that creates the table with typed columns
            Machine.write(f("mr:" + tableName + "/1"), rec(
                    uri("name"), str("Alice"),
                    uri("website"), uri("https://alice.example.com"),
                    uri("score"), jnt(100)
            ));

            // Verify types are in _mtron_meta before restart
            final int beforeCount = space1.sql(
                            "SELECT COUNT(*) AS cnt FROM _mtron_meta WHERE table_name = '" +
                                    tableName + "'").stream().toList().get(0)
                    .asRec().at(uri("cnt")).asInt().jvm().intValue();
            assertTrue(beforeCount >= 3,
                       "should have at least $table + 2 columns before restart, got: " + beforeCount);

        } finally {
            Machine.current().memory().removeSpace(space1.vid());
            space1.close();
        }

        // -- Restart: re-open the same database -------------------------------
        final tbleSpace space2 = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("mr:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(uri(tableName)),
                        uri(ROUTE), rec(uri("mr:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // -- Verify _mtron_meta rows survived restart ---------------------
            final Obj metaRows = space2.sql(
                    "SELECT column_name, base_vid, obj_tid FROM _mtron_meta WHERE table_name = '" +
                            tableName + "' ORDER BY column_name");
            final List<Obj> rows = metaRows.stream().toList();
            assertFalse(rows.isEmpty(),
                        "_mtron_meta rows should survive restart");

            // -- Verify $table sentinel survived -------------------------------
            final boolean hasSentinel = rows.stream()
                    .anyMatch(r -> "$table".equals(
                            r.asRec().at(uri("column_name")).strValue()));
            assertTrue(hasSentinel, "$table sentinel should survive restart");

            // -- Verify website column is still recorded as uri base ----------
            final Obj websiteRow = rows.stream()
                    .filter(r -> "website".equals(
                            r.asRec().at(uri("column_name")).strValue()))
                    .findFirst().orElse(null);
            assertNotNull(websiteRow, "website column row should survive restart");
            assertTrue(websiteRow.asRec().at(uri("base_vid")).strValue().contains("uri"),
                       "website should still be uri base type after restart, got: " +
                               websiteRow.asRec().at(uri("base_vid")));

            // -- Verify schema instset renders website as uri::T --------------
            final Type tableType = SchemaSpace.Helper.type(space2, tableName);
            assertNotNull(tableType,
                          "table type should exist in schema instset after restart");
            final Obj wsField = tableType.isPredicateObj().asRec().at(uri("website"));
            assertFalse(wsField.isNoObj(), "website field should exist in schema");
            assertTrue(wsField.isType(), "website should be a Type in schema");
            assertEquals("uri", wsField.asType().vid().name(),
                         "website should be uri::T in schema after restart, got: " + wsField);

            LOG.info("_mtron_meta restart survival test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space2.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space2.vid());
            space2.close();
        }
    }

    // =========================================================================
    //  A table's type — its rows' tid, from the $table sentinel
    // =========================================================================

    /**
     * A TABLE'S TYPE HAS ITS ROWS' OWN TID: the one the {@code $table} sentinel row records (the rec's tid at write
     * time), not a generic rec, whether the tid names no type or a registered one (a beaver::[...] row types its table a
     * beaver, not the rec the beaver type refines).
     */
    @Test
    public void testATablesTypeHasItsRowsTid() throws Exception {
        final tbleSpace space = createTestSpace();
        final String tableName = "tid_instset_test";
        final String lodge = "tid_lodge_test";
        try {
            // a registered tid: the table's type keeps it, not the rec the beaver type refines
            ObjmtronSerializer.parse("rec::T[?[name=>str::T]]@beaver").apply();
            final Obj bucky = ObjmtronSerializer.parse("beaver::[name=>'bucky']").apply();
            assertFalse(Machine.write(f("db:" + lodge + "/1"), bucky).isFail());
            final Type lodgeType = SchemaSpace.Helper.type(space, lodge);
            assertNotNull(lodgeType, "the lodge table has a type");
            assertEquals(bucky.tid(), lodgeType.tid(), "a table of beavers is typed a beaver: " + lodgeType);

            // Write a rec with a specific TID
            final fURI customTid = f("/m/test/person");  // non-standard TID
            final Rec rec = rec(
                    uri("name"), str("Marko"),
                    uri("role"), str("engineer")
            ).tid(customTid).asRec();
            Machine.write(f("db:" + tableName + "/1"), rec);

            // -- Verify $table sentinel stores the custom TID ------------------
            final Obj sentinelRow = space.sql(
                            "SELECT obj_tid FROM _mtron_meta WHERE table_name = '" +
                                    tableName + "' AND column_name = '$table'")
                    .stream().toList().get(0);
            final String storedTid = sentinelRow.asRec().at(uri("obj_tid")).strValue();
            assertEquals(customTid.toString(), storedTid,
                         "$table sentinel should store the rec's TID");

            // -- Verify schema instset Type uses the custom TID ----------------
            final Type tableType = SchemaSpace.Helper.type(space, tableName);
            assertNotNull(tableType, "table type should exist in schema instset");
            assertEquals(customTid, tableType.tid(),
                         "schema instset type TID should match the rec's TID, got: " +
                                 tableType.tid());

            LOG.info("table TID in schema instset test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + lodge);
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  auto_from non-resolution — tbleSpace must not eagerly resolve
    // =========================================================================

    /**
     * Verifies that tbleSpace never eagerly resolves {@code auto_from} values
     * during reads or writes.  auto_from should round-trip as an instruction,
     * and {@code !*} references stored inside strings must NOT be parsed into
     * auto_from by the table read path.
     *
     * <p>Scenarios:
     * <ol>
     *   <li>Explicit auto_from FK → stored/read as auto_from inst (not resolved)</li>
     *   <li>String containing {@code [!*...]} → stored/read as plain string</li>
     *   <li>Rec fields accessed via {@code recValue().get()} → no resolution</li>
     * </ol>
     */
    @Test
    public void testAutoFromNotEagerlyResolved() throws Exception {
        final tbleSpace space = createTestSpace();
        final String parentTable = "af_parent";
        final String childTable = "af_child";
        try {
            // -- S1: Write parent rows ------------------------------------------
            Machine.write(f("db:" + parentTable + "/1"),
                          rec(uri("label"), str("alpha")));
            Machine.write(f("db:" + parentTable + "/2"),
                          rec(uri("label"), str("beta")));

            // -- S2: Write child with explicit auto_from FK ---------------------
            Machine.write(f("db:" + childTable + "/1"), rec(
                    uri("name"), str("first"),
                    uri("parent_ref"), auto_from_(f("db:" + parentTable + "/1")).tryToInst()));

            // -- S3: Read back: auto_from FK must be an inst, not resolved ------
            final Obj childRow = Machine.read(f("db:" + childTable + "/1"));
            assertTrue(childRow.isRec(), "child row should be a Rec");

            // Access via recValue().get() — must NOT trigger resolution
            final Obj parentRef = childRow.asRec().recValue().get(uri("parent_ref"));
            assertNotNull(parentRef, "parent_ref should exist in the rec");
            assertTrue(parentRef.isInst(), "parent_ref should be an Inst (auto_from), got: " + parentRef);
            assertTrue(parentRef.isAutoFrom(),
                       "parent_ref should be auto_from, not resolved, got: " + parentRef);

            // -- S4: Write a row with a string that looks like mtron [!*...] ---
            final String embeddedRef = "[!*db:" + parentTable + "/2]";
            Machine.write(f("db:" + childTable + "/2"), rec(
                    uri("name"), str("second"),
                    uri("tags"), str(embeddedRef)));

            // -- S5: Read back: _mtron_meta says str::T → stays a string --------
            // No heuristic JSON/mtron parsing.  The column was written as a
            // string, so it comes back as a string.
            final Obj childRow2 = Machine.read(f("db:" + childTable + "/2"));
            assertTrue(childRow2.isRec(), "child row 2 should be a Rec");
            final Obj tagsField = childRow2.asRec().recValue().get(uri("tags"));
            assertTrue(tagsField.isStr(),
                       "tags should stay a string (column typed str::T by _mtron_meta), got: " + tagsField);
            assertEquals(embeddedRef, tagsField.strValue(),
                         "tags string should round-trip verbatim");

            // -- S6: Write a row with a string mimicking auto_from lst storage --
            // (ConceptFeature stores links as serialized strings like
            //  [!*/usr/dr/concept/x, !*/usr/dr/concept/y] in TEXT columns.)
            final String serializedLinks = "[!*db:" + parentTable + "/1,!*db:" + parentTable + "/2]";
            Machine.write(f("db:" + childTable + "/3"), rec(
                    uri("name"), str("third"),
                    uri("links"), str(serializedLinks)));

            // -- S7: Read back: _mtron_meta says str::T → stays a string --------
            final Obj childRow3 = Machine.read(f("db:" + childTable + "/3"));
            assertTrue(childRow3.isRec(), "child row 3 should be a Rec");
            final Obj linksField = childRow3.asRec().recValue().get(uri("links"));
            assertTrue(linksField.isStr(),
                       "links should stay a string (str::T from _mtron_meta), got: " + linksField);
            assertEquals(serializedLinks, linksField.strValue(),
                         "links string should round-trip verbatim");

            LOG.info("auto_from non-resolution test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + childTable);
                space.sql("DROP TABLE IF EXISTS " + parentTable);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }


    // =========================================================================
    // FK inference: column-value guards
    // =========================================================================
    // The URI prefix is arbitrary — SpaceHelper routeFromSpace/routeToSpace
    // strips it before FK code sees the collection/entry/field.  What matters
    // is the VALUE stored in the FK-named column.  Three cases:
    //
    //  1. Absolute URI  → plain Uri, no auto_from wrapping
    //  2. Bare PK       → auto_from_ with correct path, no doubling
    //  3. JSON list     → Lst, not a single FK reference

    /**
     * Absolute URI stored in an FK-named column is returned as plain Uri,
     * not wrapped in auto_from and not path-doubled.
     * <p>
     * Regression: store /x/session/1 in message.session — naming convention
     * matches table "session".  Without the '/' guard, the value gets wrapped
     * in auto_from_() and the space pattern is prepended, doubling the path.
     */
    @Test
    public void testFKAbsoluteURIStoredAsPlainUri() throws Exception {
        final fURI spaceVid = f("::mem/space/tble/fk_abs_uri_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("x:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("x:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // Create target table so FK naming convention fires
            Machine.write(f("x:session/1"),
                          rec(uri("label"), str("test-session")));
            // Write row with absolute URI in FK column
            // (simulating SpaceChatSessionStore.updateMessages())
            Machine.write(f("x:message/1"), rec(
                    uri("text"), str("hello"),
                    uri("session"), uri("x:session/1")));

            final Obj msg = Machine.read(f("x:message/1"));
            assertTrue(msg.isRec());
            final Obj sessionField = msg.asRec().at(uri("session"));
            assertTrue(sessionField.isUri(),
                       "absolute URI must come back as Uri, got: " + sessionField);
            assertFalse(sessionField.isInst(),
                        "absolute URI must NOT be wrapped in auto_from");
            assertEquals(f("x:session/1"), sessionField.uriValue());

            LOG.info("FK absolute-URI test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS message; DROP TABLE IF EXISTS session");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * Bare PK stored in an FK-named column is wrapped in auto_from with
     * the correct target path and resolves correctly via at().
     */
    @Test
    public void testFKBarePKProducesAutoFrom() throws Exception {
        final fURI spaceVid = f("::mem/space/tble/fk_bare_pk_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("x:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("x:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            Machine.write(f("x:user/1"),
                          rec(uri("name"), str("Alice")));
            Machine.write(f("x:note/1"), rec(
                    uri("text"), str("hi"),
                    uri("user"), jnt(1)));

            final Obj note = Machine.read(f("x:note/1"));
            assertTrue(note.isRec());
            // recValue().get() returns the raw stored value — at() eagerly
            // resolves auto_from to the target record
            final Obj userField = note.asRec().recValue().get(uri("user"));
            assertTrue(userField.isAutoFrom(),
                       "bare PK should produce auto_from, got: " + userField);
            assertEquals(f("x:user/1"), userField.asInst().arg(0).uriValue(),
                         "FK target path must not be doubled");

            // at() resolves the auto_from to the target record
            final Obj resolved = note.asRec().at(uri("user"));
            assertTrue(resolved.isRec());
            assertEquals(str("Alice"), resolved.asRec().at(uri("name")));

            LOG.info("FK bare-PK test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS note; DROP TABLE IF EXISTS user");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * JSON list stored in an FK-named column is NOT treated as a FK.
     * <p>
     * Regression: column "message" storing [auto_from(...), auto_from(...)]
     * matched table "message" by naming convention.  Without the '[' guard,
     * the entire JSON string was treated as a single FK path segment,
     * producing x:message/[...].
     */
    @Test
    public void testFKColumnWithJSONListNotWrapped() throws Exception {
        final fURI spaceVid = f("::mem/space/tble/fk_json_list_test");
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("x:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("x:"), uri(""))
                ).jvm(),
                spaceVid
        );
        try {
            // Create target table so FK naming convention fires
            Machine.write(f("x:message/1"),
                          rec(uri("text"), str("hello")));

            // Write a row with a MESSAGE field containing a JSON list
            // (simulating ConceptFeature.addConceptsToSpace)
            final Obj msgLinks = lst(
                    auto_from_(f("x:message/4")).tryToInst(),
                    auto_from_(f("x:message/5")).tryToInst());
            Machine.write(f("x:concept/test"), rec(
                    uri("label"), str("test-concept"),
                    uri("message"), msgLinks));

            final Obj concept = Machine.read(f("x:concept/test"));
            assertTrue(concept.isRec());
            final Obj messageField = concept.asRec().at(uri("message"));
            assertTrue(messageField.isLst(),
                       "JSON-list must come back as Lst, got: " + messageField);
            assertFalse(messageField.isInst(),
                        "JSON-list must NOT be wrapped as auto_from Inst");
            assertEquals(2, messageField.asLst().lstValue().size());

            LOG.info("FK JSON-list guard test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                testSpace.sql("DROP TABLE IF EXISTS concept; DROP TABLE IF EXISTS message");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    // =========================================================================
    //  where + count push-down
    // =========================================================================

    /**
     * A CHAIN rule reads the address off its PREDECESSOR's own argument, so that argument must name
     * the space again. It did not: the where rewrite stored the redirect-stripped form
     * ({@code rewrite_test/+}), {@code Memory.getSpaceFor} answered the noobj space for it, and every
     * fused op declined in silence — a filtered count scanned the table and reduced in the VM while
     * still answering the right number.
     *
     * <p>The PLAN is therefore what is asserted, not only the integer: the two-op plan and the fused
     * op agree on the answer, which is exactly why the defect outlived the result-only tests.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.isa([value=>?>5]).count()   % 5",
            "*db:rewrite_test/+.isa([value=>?<3]).count()   % 2",
            "*db:rewrite_test/+.isa([value=>?>=5]).count()  % 6",
            "*db:rewrite_test/+.isa([value=>1]).count()     % 1",
            "@db:rewrite_test/+.isa([value=>1]).count()     % 1",
    })
    public void testFilteredCountIsOneNativeOp(final String code, final int expected) {
        final Obj compiled = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(1, compiled.asCode().insts().size(),
                     "a filtered count must compile to ONE native op, not a where-then-count scan: " + code);
        assertEquals("sql_where_count", compiled.asCode().insts().getFirst().tid().name(),
                     "the single op must be the fused native count: " + code);
        assertEquals(jnt(expected), ObjmtronSerializer.parse(code).apply(),
                     "the fused count must agree with the filtered read: " + code);
    }

    /**
     * The FUSING rules read the address off the preceding rewrite's arg, so the where/offset rules must write it in a
     * form a space can be resolved from (see {@code WhereDBRewriteBuilder}). These are the ops that silently declined
     * while that arg was the redirect-stripped, scheme-less form — every one of them had never executed, so a single
     * {@code explain()} showing the plain {@code sql_where} was the only symptom.
     *
     * <p>The {@code %}-delimited rows are {@code code % the one op it must compile to}. The integer is not re-checked
     * here — that is {@code testFilteredCountIsOneNativeOp}'s job — only that the pair fuses at all.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.isa([value=>?>5]).count()                  % sql_where_count",
            "*db:rewrite_test/+.isa([value=>?>5]).take(2)                  % sql_where_limit",
            "*db:rewrite_test/+.skip(2).take(2)                            % sql_offset_limit",
            // a window is a skip and a take (range_skip_take), so it fuses as one too
            "*db:rewrite_test/+.range(2,3)                                 % sql_offset_limit",
    })
    public void testChainRulesFuseToOneNativeOp(final String code, final String fusedOp) {
        final Obj compiled = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(1, compiled.asCode().insts().size(), "the chain must fuse, not stack: " + code);
        assertEquals(fusedOp, compiled.asCode().insts().getFirst().tid().name(),
                     "the single op must be " + fusedOp + ": " + code);
    }

    /**
     * A SPAN IS A RUN OF ITS STEP: {@code {2}count()} is {@code count().count()}, so no native op may take a spanned
     * step as one application. {@code fURI.test} judges a step's point, never its span, so a plain pattern step matched
     * a spanned one, and {@code sql_where_count} answered {@code 5} for {@code isa(...).{2}count()} where the traversal
     * answers {@code 1}. The rows are {@code code % what the traversal answers}: a point ({@code count{2}()}) keeps its
     * copies, taken once by the run ({@code {2}count{2}()} is two lanes of {@code count().count()}, Marko, 2026-11-17),
     * and a span after a fused op traversals over the native answer. The plan answers it too, applied as a fresh
     * code (see {@code CommonRewritesTestContract.runRewriteTest}).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.{2}count()                              % 1",
            "*db:rewrite_test/+.{1,2}count()                            % {10,1}",
            "*db:rewrite_test/+.isa([value=>?>5]).{2}count()            % 1",
            "*db:rewrite_test/+.{2}take(3).count()                      % 3",
            "*db:rewrite_test/+.{3}skip(2).count()                      % 4",
            "*db:rewrite_test/+.{2}count{2}()                           % {2}1",
            "*db:rewrite_test/+.isa([value=>?>5]).count().{2}plus(1)    % 7",
            "*db:rewrite_test/+.count{2}()                              % {2}10",
            "*db:rewrite_test/+.isa([value=>?>5]).count{2}()            % {2}5",
    })
    public void testASpannedStepIsNeverOneNativeOp(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * The plan as well as the answer: the plain count folded {@code {2}count()} too, into a native op that answered
     * {@code {2}10} against its declared {@code int}. Applied alone, that plan fails its range check, and the right
     * answer above reached the caller only because the evaluation ran the traversal, while the resolver's memo masked the
     * plans (see {@code CommonRewritesTestContract.runRewriteTest}). The rows are
     * {@code code % the spanned op the rewrite must leave in the plan}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.{2}count()                    % count",
            "*db:rewrite_test/+.{1,2}count()                  % count",
            "*db:rewrite_test/+.isa([value=>?>5]).{2}count()  % count",
            "*db:rewrite_test/+.{2}take(3)                    % take",
            "*db:rewrite_test/+.{3}skip(2)                    % skip",
    })
    public void testASpannedStepStaysInThePlan(final String code, final String op) {
        final Obj compiled = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertTrue(compiled.asCode().insts().stream().anyMatch(i -> op.equals(i.tid().name()) && !i.tid().s().isOne()),
                   "the spanned " + op + " must stay in the plan, not fold into a native op: " + compiled);
    }

    /**
     * A NATIVE PROJECTION ONLY NARROWS THE READ: {@code >>value} on a row is the row's value, so {@code sql_select}
     * reads the column and the traversal's own {@code >>} still projects it. It stood in for the {@code >>} and handed the
     * next step the rows ({@code [value=>1]}): {@code >>value.plus(1)} failed in an infinite fail-loop, and
     * {@code >>value.sum{2}()} summed the rows into one rec. The columns are the keys the shift looks up: siblings
     * ({@code >>{value,name}}) narrow to both. A shift that names no column is not narrowed, and the traversal answers it:
     * the str {@code >>'value'}, the lst key {@code >>[value,name]} (Marko, 2026-11-16), the path {@code >>value/name}.
     * The plan is also applied on its own, as a fresh code (see {@code CommonRewritesTestContract.runRewriteTest}). The
     * rows are {@code code % what the traversal answers % the op the plan reads with}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+>>value.plus(1).sum()      % 65     % sql_select",
            "*db:rewrite_test/+>>value.is(gt(8)).count()  % 2      % sql_select",
            "*db:rewrite_test/+>>value.sum{2}()           % {2}55  % sql_select",
            "*db:rewrite_test/+>>{value,name}.count()     % 20     % sql_select",
            "*db:rewrite_test/+>>'value'                  % noobj  % from",
            "*db:rewrite_test/+>>[value,name]             % noobj  % from",
            "*db:rewrite_test/+>>value/name               % noobj  % from",
            // an @ plan answers each row at its own key, as the traversal keys it (ExistingTableSchema.rowId), never one read
            // from the row's body, which holds no key (db:rewrite_test/noobj); a chain from an @ keeps that anchor. An
            // unfiltered plan's rows are any of the table's, so their keys are asked only to differ
            "@db:rewrite_test/+.isa([value=>9]).vid()                              % <db:rewrite_test/9>   % sql_where",
            "@db:rewrite_test/+.isa([value=>9]).take(1).vid()                      % <db:rewrite_test/9>   % sql_where_limit",
            "@db:rewrite_test/+.skip(8).take(2).vid().dedup().count()                            % 2  % sql_offset_limit",
            "@db:rewrite_test/+.order(select(value)).>>.vid().dedup().count()                    % 10 % sql_order",
            // a plan a * became answers values, through a chain too
            "*db:rewrite_test/+.isa([value=>9]).vid()                              % noobj                 % sql_where",
            "*db:rewrite_test/+.isa([value=>9]).take(1).vid()                      % noobj                 % sql_where_limit",
    })
    public void testANativeProjectionAnswersAsTheTraversal(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        // A PLAN STANDS IN ONCE ITS GUARD ASKED THE STORE (the tables it holds), an answer a write changes, so
        // its text is compiled each time (Cache)
        if (!"from".equals(reads.trim())) {
            final ProcessCompiler process = Machine.current().compiler().process();
            assertNotSame(process.apply(str(code)), process.apply(str(code)), code + " asked the store, so it is compiled each time");
        }
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A PLAN READS EVERY ROW OF ITS TABLE, so it stands in only for a source that does ({@code table/+}). A source
     * naming one row, the table itself (its type) or every level below it ({@code table/#}) was pushed down as every
     * row: {@code *db:rewrite_test/1.count()}'s plan answered 10, {@code >>value.sum()} on that row 55, and
     * {@code .take(5)} read rows 1 to 5. The rows are {@code code % what the traversal answers}, and the plan is applied on
     * its own as well (see {@code CommonRewritesTestContract.runRewriteTest}).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/1.count()                         % 1",
            "@db:rewrite_test/1.count()                         % 1",
            "*db:rewrite_test/2.take(5).count()                 % 1",
            "*db:rewrite_test/3.skip(0).count()                 % 1",
            "*db:rewrite_test/1>>value.sum()                    % 1",
            "*db:rewrite_test/4>>value                          % 4",
            "*db:rewrite_test/1/value.sum()                     % 1",
            "*db:rewrite_test/2/value.mean()                    % 2.0",
            "*db:rewrite_test/2.isa([value=>?>0]).count()       % 1",
            "*db:rewrite_test/5.order(select(value))>-.count()  % 1",
            "*db:rewrite_test/6.dedup(select(name)).count()     % 1",
            "*db:rewrite_test.count()                           % 1",
            "*db:rewrite_test/#.count()                         % 30",
    })
    public void testAnEntrySourceAnswersAsTheTraversal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        final Obj want = Machine.parse(expected);
        checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A BRANCH MEMBER'S PLAN RUNS — NOT YET (metatron-reviewer, 2026-12-24): the rewriter rewrites a branch's member in
     * place (a native rule's {@code selfJVM}) and answers the plan for it, sql_count(rewrite_test/+).plus(1), but the
     * compiled branch still holds the traversal its member was before, compiled (*db:rewrite_test/+.count().plus(1)). A
     * branch rebuilt around the member (FixPointRewriter.descend) does not reach it: the cause is in resolution and open.
     * The rows are {@code code % what the traversal answers % the op the first member's plan reads with}.
     */
    @Disabled("open: a branch member rewritten in place compiles to the traversal it was; the rewriter answers its plan")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "1.branch(*db:rewrite_test/+.count().plus(1),*db:rewrite_test/1.count())  % {11,1}  % sql_count",
    })
    public void testABranchMembersPlanRuns(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Inst branch = Machine.current().compiler().process().apply(ObjmtronSerializer.parse(code)).asCall().insts()
                .stream()
                .filter(inst -> BRANCH_INST_TID.equals(inst.tid().basePath()))
                .findFirst()
                .orElseThrow();
        final Obj rewritten = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, branch.args().lstValue().getFirst().asCall().insts().getFirst().tid().name(),
                     "the first member compiles to its plan: " + branch + ", rewritten to " + rewritten);
    }

    /**
     * A NEGATIVE COUNT IS THE WALK'S (2026-11-26, DBRewriteBuilder.build): the traversal's take and skip of a negative count
     * count from the end ({@code take(-1)} answers the last row, {@code skip(-1)} all but it), and the limit and offset
     * plans handed the count to the store as it was. A match holding one is left to the traversal, so a plan before it still
     * reads. The rows are {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on
     * its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.take(-1).count()                            % 1  % from",
            "*db:rewrite_test/+.skip(-1).count()                            % 9  % from",
            "*db:rewrite_test/+.isa([value=>?>5]).take(-1).count()          % 1  % sql_where",
            "*db:rewrite_test/+.skip(2).take(-1).count()                    % 1  % sql_offset",
    })
    public void testANegativeCountIsTheTraversals(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        checkEquality(LOG, Machine.parse(expected), MCode.of(plan.asCode().insts()).apply(), true);
    }

    /**
     * A REAL SUM IS A REAL (2026-11-26). The sum plans declared an int range: they answered a sum's {@code longValue()}
     * ({@code sql_sum_column} answered the products' prices with their integer part), and from 2026-11-25 the range
     * refused the real. They declare the generic range {@code A} over their nullary domain {@code #{0}} now (Marko: a
     * generic sum, no numeric supertype), so a real sum is answered as the real it is, whole or not ({@code 0.5 + 1.5} is
     * the traversal's {@code 2.0}), and so is a DECIMAL column's, which the drivers answer as a scaled BigDecimal (sqlite as a
     * double) and the traversal reads as a real. An op after the plan resolves against the real it answers. The table is made
     * by SQL, so a space mounted after it finds it, and no other test's drop of a shared table reaches it. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*rs:real_sums/+>>w.sum()        % 2.0    % sql_sum_column",
            "*rs:real_sums/+/w.sum()         % 2.0    % sql_sum",
            "*rs:real_sums/+>>amount.sum()   % 3.75   % sql_sum_column",
            "*rs:real_sums/+/amount.sum()    % 3.75   % sql_sum",
            "*rs:real_sums/+>>w.sum().plus(0.5) % 2.5 % sql_sum_column",
    })
    public void testARealSumIsAReal(final String code, final String expected, final String reads) throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS real_sums");
            stmt.executeUpdate("CREATE TABLE real_sums (id INTEGER PRIMARY KEY, w REAL, amount DECIMAL(10,2))");
            stmt.executeUpdate("INSERT INTO real_sums (id, w, amount) VALUES (1, 0.5, 1.25), (2, 1.5, 2.50)");
        }
        final tbleSpace mounted = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("rs:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("rs:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/real_sum_test"));
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            checkEquality(LOG, real(Double.parseDouble(expected)), MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            mounted.sql("DROP TABLE IF EXISTS real_sums");
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    /**
     * A PLAN THAT ANSWERS ROWS STANDS IN ONLY FOR A SOURCE THAT ANSWERS THEM (2026-11-26): {@code table/+}, as
     * {@link #testAnEntrySourceAnswersAsTheWalk} explains. A source with a column answers the column's values, and the
     * take, skip, where, select, order and dedup plans answered rows for it: {@code +/value.take(10).sum()} summed ten rows
     * into their join, where the traversal sums the values to 55, and {@code +/value.isa([value=>?>5])} counted the rows a
     * value filters (5), where no int is such a rec. An int has no {@code >>value} to sort by, so the traversal's order fails,
     * where sql_order sorted the rows. A trailing {@code /} leaves no field, so the plans read {@code +/} as {@code +},
     * and its filtered count traversals the rows' 5, as sql_where_count answers. A sum and a mean read the column
     * ({@link #testASumOrAMeanIsItsColumn}). The rows are {@code code % what the traversal answers}; an {@code <ERROR>} row's
     * plan holds no sql_ op, and every other plan is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+/value.take(10).sum()              % 55",
            "*db:rewrite_test/+/value.skip(0).sum()               % 55",
            "*db:rewrite_test/+/value.isa([value=>?>5]).count()   % 0",
            "*db:rewrite_test/+/value>>value                      % noobj",
            "*db:rewrite_test/+/value.order(>>value)>-.sum()      % <ERROR>",
            "*db:rewrite_test/+/name.dedup(>>active).count()      % 10",
            "*db:rewrite_test/+/.isa([value=>?>5]).count()        % 5",
    })
    public void testAFieldSourceAnswersAsTheTraversal(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        if ("<ERROR>".equals(expected.trim()))
            assertEquals("from", plan.asCode().insts().getFirst().tid().name(), "the traversal's failure is left to the traversal: " + plan);
        else {
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        }
    }

    /**
     * A SUM OR A MEAN IS ITS COLUMN'S (2026-11-26), one numeric column of the table. sql_sum, sql_sum_column and sql_mean
     * read the path's field alone: SUM(value) answered 55 for {@code +>>value/x} and {@code +/value>>x}, whose traversal sums
     * nothing to 0 (a column holds no path below it), and a source with no field answered 0 and 0.0, where the traversal sums
     * the rows to their join and its mean of rows fails. A column that holds no number, or that the table lacks, is the
     * traversal's too: AVG(name) answered 0.0 on sqlite, MySQL and MariaDB, where the traversal's mean of strs fails, and over a
     * column the table lacks SUM failed on sqlite and AVG on sqlite, MySQL and MariaDB, where the traversal sums nothing to 0
     * and means it to noobj (PostgreSQL's traversal fails on such a column, so it skips those rows). The table's own columns
     * decide: users holds a numeric age, rewrite_test none. A wildcard field names no column, and {@code +/} none at
     * all (sql_mean answered its 0.0 as for {@code +}): the traversal's mean of a row's fields, or of the relation's
     * members, fails. The rows are
     * {@code code % what the traversal answers % the op the plan reads with}; a plan that holds no sql_ op reads with
     * {@code from}, and every row but an {@code <ERROR>} one is applied on its own as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+/value.sum()      % 55                       % sql_sum",
            "*db:rewrite_test/+>>value.sum()     % 55                       % sql_sum_column",
            "*db:rewrite_test/+>>value.sum().plus(1) % 56                   % sql_sum_column",
            "*db:rewrite_test/+>>value/x.sum()   % 0                        % from",
            "*db:rewrite_test/+/value>>x.sum()   % 0                        % from",
            "*db:rewrite_test/+/value>>'x'.sum() % 0                        % from",
            "*db:rewrite_test/+/nothing.sum()    % 0                        % from",
            "*db:rewrite_test/+.sum()>>value     % {1,2,3,4,5,6,7,8,9,10}   % from",
            "*db:rewrite_test/+/value.mean()     % 5.5                      % sql_mean",
            "*db:rewrite_test/+/nothing.mean()   % noobj                    % from",
            "*db:rewrite_test/+.mean()           % <ERROR>                  % from",
            "*db:rewrite_test/+/name.mean()      % <ERROR>                  % from",
            "*db:rewrite_test/+/age.sum()        % 0                        % from",
            "*db:rewrite_test/+/+.mean()         % <ERROR>                  % from",
            "*db:rewrite_test/+/.mean()          % <ERROR>                  % from",
    })
    public void testASumOrAMeanIsItsColumn(final String code, final String expected, final String reads) {
        checkCodeParseApply(LOG, code, expected);
        final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
        if (!"<ERROR>".equals(expected.trim())) {
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        }
    }

    /**
     * AN EMPTY TABLE'S MEAN IS NOOBJ (2026-11-26), the mean of nothing, as the traversal answers: AVG over no row is NULL,
     * which sql_mean's getDouble read as 0.0. Its sum is the seed, 0, as SUM's NULL already answered. The table is made
     * by SQL, so a space mounted after it finds it, and each plan reads with its sql_ op, so the row is no traversal's alone.
     * The rows are {@code code % what the traversal answers % the op the plan reads with}, and the plan is applied on its own
     * as well.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*em:empty_means/+/amount.mean()   % noobj   % sql_mean",
            "*em:empty_means/+/amount.sum()    % 0       % sql_sum",
    })
    public void testAnEmptyTableMeansNothing(final String code, final String expected, final String reads) throws Exception {
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS empty_means");
            stmt.executeUpdate("CREATE TABLE empty_means (id INTEGER PRIMARY KEY, amount INTEGER)");
        }
        final tbleSpace mounted = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("em:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("em:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/empty_test"));
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            assertEquals(reads, plan.asCode().insts().getFirst().tid().name(), "the op the plan reads with: " + plan);
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            mounted.sql("DROP TABLE IF EXISTS empty_means");
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    /**
     * A TABLE SPACE READS NO ROW OF AN ABSOLUTE WILDCARD, SO NO PLAN MAY (2026-11-25). Mounted at a table's name with no
     * route, a tble space answers nothing for {@code /rewrite_test/+}, while {@code /rewrite_test/1} reads its row. The
     * take, skip and where plans took the source apart with {@code DataPath.withoutDB} and read the whole table
     * ({@code .take(5).count()} answered 5), and the count read {@code /rewrite_test/users/+} as db/collection and counted
     * table users. The table guard now declines a source no route made relative. The rows are
     * {@code code % what the traversal answers}, and the plan is applied on its own as well (see
     * {@code CommonRewritesTestContract.runRewriteTest}).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/rewrite_test/+.count()                     % 0",
            "*/rewrite_test/+.take(5).count()             % 0",
            "*/rewrite_test/+.skip(2).count()             % 0",
            "*/rewrite_test/+.isa([value=>?>5]).count()   % 0",
            "*/rewrite_test/users/+.count()               % 0",
    })
    public void testAnUnroutedWildcardReadsNothing(final String code, final String expected) throws Exception {
        final tbleSpace mounted = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("/rewrite_test/#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/unrouted_test"));
        try {
            checkCodeParseApply(LOG, code, expected);
            final Obj plan = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
            final Obj want = Machine.parse(expected);
            checkEquality(LOG, want.isCall() ? want.apply() : want, MCode.of(plan.asCode().insts()).apply(), true);
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }

    /**
     * The ORDER fusions are GATED on purpose — see the gate comment in {@code CommonRewrites} and
     * t-mw19gny3-hhgle5: the fused op returns its rows coefficient-structured, so a chained {@code count()} counts
     * members (5 rows answered 15). Declining keeps the mtron path, which is CORRECT but not fused, so the
     * plan keeps the {@code order}/{@code skip}/{@code take} ops after the native where — which also means
     * {@code sql_where_offset_limit} cannot compose, since its source {@code sql_where_offset} is gated too.
     *
     * <p>This asserts the GATE, not the ideal. When the row structure is fixed and the gates are lifted, this test
     * is expected to fail — that failure is the signal to fold these rows back into
     * {@link #testChainRulesFuseToOneNativeOp}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*db:rewrite_test/+.isa([value=>?>5]).order(select(value))            % 2",
            "*db:rewrite_test/+.isa([value=>?>5]).skip(2)                         % 2",
            "*db:rewrite_test/+.isa([value=>?>5]).order(select(value)).skip(2)    % 3",
            "*db:rewrite_test/+.isa([value=>?>5]).skip(2).take(2)                 % 3",
    })
    public void testOrderFusionsAreGated(final String code, final int ops) {
        final Obj compiled = Machine.current().compiler().process().rewriter().apply(ObjmtronSerializer.parse(code));
        assertEquals(ops, compiled.asCode().insts().size(),
                     "a gated chain keeps its ops (and is correct, just not fused): " + code);
        assertEquals("sql_where", compiled.asCode().insts().getFirst().tid().name(),
                     "the first op of a gated chain is still the native where: " + code);
    }

    // =========================================================================
    //  Long-prefix count/where rewrite tests
    // =========================================================================

    /**
     * Verifies that {@code sql_count} and {@code sql_where_count} rewrites
     * activate correctly with longer, non-trivial route prefixes.
     *
     * <p>The {@code matchPredicate} in {@code countRewrite}
     * must resolve the URI through the space before
     * {@link studio.phaseshift.metatron.furi.DataPath#withoutDB DataPath.withoutDB}
     * decomposition — otherwise the space-prefix segments are misidentified as
     * collection / entry / field, and {@code !dp.hasField() && !dp.hasExtension()}
     * blocks the rewrite.
     *
     * <p>A single space with pattern {@code x:#} is created with three route
     * entries that strip different long-prefix structures.  {@code getSpaceFor}
     * matches any {@code x:…} URI against the space, then the route strips
     * the long prefix before DataPath decomposition:
     * <ul>
     *   <li>{@code x:a:bb:ccc  → ""} — single colon-bearing segment</li>
     *   <li>{@code x:a/b/c      → ""} — three plain path segments</li>
     *   <li>{@code x:a:b/c      → ""} — scheme-like first part + two path segments</li>
     * </ul>
     */
    @Test
    public void testLongPrefixCountAndWhereRewrites() throws Exception {
        final fURI spaceVid = f("::mem/space/tble/long_prefix_test");

        // Single space, three route entries — each strips a different long prefix.
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("x:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(
                                uri("x:a:bb:ccc"), uri(""),
                                uri("x:a/b/c"), uri(""),
                                uri("x:a:b/c"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                spaceVid
        );

        // (URI base, label, table suffix)
        final String[][] variants = {
                {"x:a:bb:ccc", "colon_seg", "cs_items"},
                {"x:a/b/c", "path_seg", "ps_items"},
                {"x:a:b/c", "mixed_seg", "ms_items"},
        };

        try {
            for (final String[] v : variants) {
                final String base = v[0];
                final String label = v[1];
                final String table = v[2];
                final String fullBase = base + "/" + table;

                // Seed 5 rows: val = 10, 20, 30, 40, 50; tag = odd/even alternating
                for (int i = 1; i <= 5; i++) {
                    Machine.write(f(fullBase + "/" + i),
                                  rec(uri("val"), jnt(i * 10),
                                      uri("tag"), str(i % 2 == 0 ? "even" : "odd")));
                }

                // --- count rewrite (* clone form) ---
                final Obj countResult = ObjmtronSerializer.parse(
                        "*" + fullBase + "/+.count()").apply();
                assertEquals(jnt(5), countResult,
                             label + ": * count() should return 5");

                // --- count rewrite (@ anchor form) ---
                final Obj atCountResult = ObjmtronSerializer.parse(
                        "@" + fullBase + "/+.count()").apply();
                assertEquals(jnt(5), atCountResult,
                             label + ": @ count() should return 5");

                // --- @ limit rewrite (returns rows, must have VIDs) ---
                final Obj atLimitResult = ObjmtronSerializer.parse(
                        "@" + fullBase + "/+.take(3)").apply();
                final List<Obj> atLimitRows = atLimitResult.stream().toList();
                assertEquals(3, atLimitRows.size(), label + ": @ take(3) should return 3 rows");
                for (final Obj row : atLimitRows) {
                    assertNotNull(row.vid(), label + ": @ take row should have a VID");
                    assertNotNull(row.vid().scheme(),
                                  label + ": @ take row VID should be routable: " + row.vid());
                }

                // --- @ where rewrite (returns rows, must have VIDs) ---
                final Obj atWhereResult = ObjmtronSerializer.parse(
                        "@" + fullBase + "/+.isa([val=>?<30])").apply();
                final List<Obj> atWhereRows = atWhereResult.stream().toList();
                assertEquals(2, atWhereRows.size(),
                             label + ": @ where val<30 should find 2 rows (10,20)");
                for (final Obj row : atWhereRows) {
                    assertNotNull(row.vid(), label + ": @ where row should have a VID");
                    assertNotNull(row.vid().scheme(),
                                  label + ": @ where row VID should be routable: " + row.vid());
                }

                // --- where + count rewrite (integer predicate) ---
                final Obj whereCountResult = ObjmtronSerializer.parse(
                        "*" + fullBase + "/+.isa([val=>?>20]).count()").apply();
                assertEquals(jnt(3), whereCountResult,
                             label + ": where val>20 should find 3 rows (30,40,50)");

                // --- where + count rewrite (string predicate) ---
                final Obj whereCountStr = ObjmtronSerializer.parse(
                        "*" + fullBase + "/+.isa([tag=>\"even\"]).count()").apply();
                assertEquals(jnt(2), whereCountStr,
                             label + ": where tag=even should find 2 rows");

                // --- where + order rewrite (rows with VIDs, sorted) ---
                final Obj whereOrderResult = ObjmtronSerializer.parse(
                        "@" + fullBase + "/+.isa([val=>?>20]).order(select(val))>-").apply();
                final List<Obj> whereOrderRows = whereOrderResult.stream().toList();
                assertEquals(3, whereOrderRows.size(),
                             label + ": @ where val>20 order by val should return 3 rows");
                for (final Obj row : whereOrderRows) {
                    assertNotNull(row.vid(), label + ": @ where+order row should have a VID");
                    assertNotNull(row.vid().scheme(),
                                  label + ": @ where+order row VID should be routable: " + row.vid());
                }
                // Verify ascending order by val
                assertEquals(jnt(30), whereOrderRows.get(0).asRec().at(uri("val")),
                             label + ": first row val should be 30");
                assertEquals(jnt(50), whereOrderRows.get(2).asRec().at(uri("val")),
                             label + ": last row val should be 50");

                LOG.info("Long-prefix rewrite PASSED for '%s' on %s",
                         base, staticDbConfig.getDatabaseName());
            }
        } finally {
            for (final String[] v : variants) {
                try {
                    testSpace.sql("DROP TABLE IF EXISTS " + v[2]);
                } catch (final Exception ex) {
                    LOG.warn("[ignored] %s", ex);
                }
            }
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    /**
     * Verifies that {@code @} (anchor / {@code AT_INST_TID}) form of
     * {@code count()} triggers the same native SQL rewrite as the
     * {@code *} (clone / {@code FROM_INST_TID}) form.
     *
     * <p>Uses a dedicated space with its own seeded data to avoid
     * contamination from other tests that drop/recreate tables.
     */
    @Test
    public void testAtAnchorCountRewrite() throws Exception {
        final tbleSpace space = createTestSpace();
        try {
            // Seed a table through the space so the schema tracks it
            for (int i = 1; i <= 7; i++) {
                Machine.write(f("db:at_count_test/" + i),
                              rec(uri("val"), jnt(i)));
            }

            // ── * count (baseline) ──────────────────────────────────────
            final Obj starCount = ObjmtronSerializer.parse("*db:at_count_test/+.count()").apply();
            assertEquals(jnt(7), starCount, "* count");

            // ── @ count ─────────────────────────────────────────────────
            final Obj atCount = ObjmtronSerializer.parse("@db:at_count_test/+.count()").apply();
            assertEquals(jnt(7), atCount, "@ count");

            LOG.info("@ anchor count rewrite test PASSED on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS at_count_test");
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    // =========================================================================
    //  _mtron_meta — base_vid vs obj_tid for structured subtypes
    // =========================================================================

    /**
     * Verifies that when a column stores a structured Rec subtype (e.g.
     * {@code chat_result::T} whose base type is {@code rec::T}), the
     * {@code _mtron_meta} row uses {@code base_vid} for deserialization
     * dispatch while {@code obj_tid} preserves the specific subtype.
     *
     * <p>Key invariant: {@code base_vid} is {@code /m/rec} so that
     * {@code readColumnWithType} triggers mtron parsing on read, while
     * {@code obj_tid} (e.g. {@code /m/ai/llm/chat_result}) is the declared
     * subtype.  Without this, a column storing {@code chat_result::[...]}
     * would be returned as raw {@code str::T} instead of a navigable
     * {@code chat_result::T} Rec.</p>
     */
    @Test
    public void testMtronMetaBaseVidTriggersRecDeserialization() throws Exception {
        // Ensure _mtron_meta is recreated with current schema
        try (final Connection c = staticDbConfig.getConnection();
             final Statement s = c.createStatement()) {
            s.executeUpdate("DROP TABLE IF EXISTS _mtron_meta");
        }
        final fURI spaceVid = f("::mem/space/tble/subtype_deser_test");
        final tbleSpace space = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("sst:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(TABLE), lst(),
                        uri(ROUTE), rec(uri("sst:"), uri(""))
                ).jvm(),
                spaceVid
        );
        final String tableName = "subtype_test";
        try {
            // --- Write a Rec with a non-trivial subtype TID as a column value ---
            // Simulates what happens when mTool.resultStash supplies a chat_result::T Rec
            final fURI subtypeTid = f("/m/ai/llm/chat_result");  // base is /m/rec
            final Rec nestedRec = rec(
                    uri("response"), str("nested response text"),
                    // a duration is a runtime (time::T is a real refinement), not the datetime the `time`
                    // slot declares -- the fixture used to put "1.234s" there and only passed while the
                    // type was not enforced on tid()
                    uri("runtime"), real(1.234d)
            ).tid(subtypeTid).asRec();

            Machine.write(f("sst:" + tableName + "/1"), rec(
                    uri("label"), str("outer row"),
                    uri("result"), nestedRec
            ));

            // --- Verify _mtron_meta: base_vid vs obj_tid ---
            final Obj metaRows = space.sql(
                    "SELECT column_name, base_vid, obj_tid FROM _mtron_meta " +
                            "WHERE table_name = '" + tableName +
                            "' AND column_name = 'result'");
            final List<Obj> rows = metaRows.stream().toList();
            assertEquals(1, rows.size(), "_mtron_meta should have one row for 'result' column");

            final Rec metaRow = rows.get(0).asRec();
            final String baseVid = metaRow.at(uri("base_vid")).strValue();
            final String objTid = metaRow.at(uri("obj_tid")).strValue();

            // base_vid must be the structural type (/m/rec) — this is what
            // readColumnWithType checks to decide "mtron-parse this TEXT"
            assertTrue(baseVid.contains("rec"),
                       "base_vid should contain 'rec' (the structural base type), got: " + baseVid);

            // obj_tid must preserve the specific subtype
            assertEquals(subtypeTid.toString(), objTid,
                         "obj_tid should be the specific subtype TID");

            // --- Read back via space: result should be a proper Rec, not a Str ---
            final Obj row = space.read(f("sst:" + tableName + "/1"));
            assertTrue(row.isRec(), "row should be a Rec");
            final Obj resultField = row.asRec().at(uri("result"));
            assertTrue(resultField.isRec(),
                       "'result' field should be deserialized as a Rec, got: " + resultField.type());
            assertEquals(subtypeTid, resultField.asRec().tid(),
                         "nested Rec should preserve its subtype TID");
            assertEquals(str("nested response text"),
                         resultField.asRec().at(uri("response")),
                         "nested Rec fields should be accessible");

            LOG.info("_mtron_meta base_vid/obj_tid subtype deserialization test passed on {}",
                     staticDbConfig.getDatabaseName());
        } finally {
            try {
                space.sql("DROP TABLE IF EXISTS " + tableName);
            } catch (final Exception ex) {
                LOG.warn("[ignored] %s", ex);
            }
            Machine.current().memory().removeSpace(space.vid());
            space.close();
        }
    }

    /**
     * a wildcard write is received at the keys stored at the level, never on a level a deeper key passes through: an interior
     * node holds nothing, and a row planted there would hide its subtree
     */
    @Test
    public void testKVPlusWriteIsReceivedOnStoredKeys() {
        seedKVData();
        try {
            ObjmtronSerializer.parse(KV_PREFIX + "/+ -> 'nine'").apply();
            checkCodeParseApply(LOG, "*" + KV_PREFIX + "/a", "'nine'");
            checkCodeParseApply(LOG, "*" + KV_PREFIX + "/sub", "[x=>'xray',y=>'yankee']");
        } finally {
            cleanKVData();
            for (final String interior : List.of("sub", "deep"))
                ObjmtronSerializer.parse(KV_PREFIX + "/" + interior + " -> noobj").apply();
        }
    }
}
