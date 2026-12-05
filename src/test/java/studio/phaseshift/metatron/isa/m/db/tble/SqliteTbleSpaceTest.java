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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.TestReport;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.SchemaSpaceTestContract;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.sql.Connection;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Test suite for tbleSpace with SQLite database.
 * Extends AbstractTbleSpaceTest to inherit all common database tests.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@TestReport
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class SqliteTbleSpaceTest extends AbstractTbleSpaceTest implements SchemaSpaceTestContract, SweepTest {

    private static final String DB_PATH = "target/test-tabledb-space.db";

    public SqliteTbleSpaceTest() {
        super(new SqliteDatabaseConfig(DB_PATH));
    }

    /**
     * the kv namespace beside db:kv/test: the database outlives each test, and the inherited rows store polys at
     * db:kv/test itself, so a sweep below it reads that poly's own addressing, never the space's
     */
    @Override
    public fURI sweepBase() {
        return f("db:kv/sweep");
    }

    @BeforeAll
    public static void setupSqliteDatabase() throws Exception {
        // Initialize the static config before calling setupDatabase
        staticDbConfig = new SqliteDatabaseConfig(DB_PATH);
        setupDatabase();
    }

    @AfterAll
    public static void cleanupSqliteDatabase() throws Exception {
        cleanupDatabase();
    }

    @Override
    public fURI schemaCollection(final String name) {
        return f("db:" + name);
    }

    /**
     * A column whose values share one mono type is declared with its SQL type, and a mixed one with none, so SQLite
     * keeps each value's own storage class (an INTEGER column would hand 'old' back as text and 3 as an int, but a TEXT
     * column hands 3 back as '3').
     */
    @Override
    public void seedCollection(final String name, final List<Rec> records) {
        if (records.isEmpty())
            return;
        final Map<String, Set<String>> columns = new LinkedHashMap<>();
        records.forEach(record -> record.recValue().forEach((key, value) ->
                columns.computeIfAbsent(key.uriValue().name(), column -> new LinkedHashSet<>())
                        .add(value.isInt() ? "INTEGER" : value.isReal() ? "REAL" : "TEXT")));
        final StringBuilder sql = new StringBuilder("CREATE TABLE " + name + " (id INTEGER PRIMARY KEY");
        columns.forEach((column, types) -> sql.append(", ").append(column).append(types.size() == 1 ? " " + types.iterator().next() : ""));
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

    // All common tests are inherited from AbstractTbleSpaceTest
    // Add SQLite-specific tests below if needed

    // SQLite-specific test - not inherited by other databases
    @Test
    public void testTableMapping() throws Exception {
        LOG.info("Testing table mapping feature");

        // Create a test table with some data directly in the database
        try (Connection conn = staticDbConfig.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS users");
            stmt.executeUpdate("CREATE TABLE users (id INTEGER PRIMARY KEY, name TEXT, age INTEGER)");
            stmt.executeUpdate("INSERT INTO users (id, name, age) VALUES (1, 'Alice', 30)");
            stmt.executeUpdate("INSERT INTO users (id, name, age) VALUES (2, 'Bob', 25)");
            stmt.executeUpdate("INSERT INTO users (id, name, age) VALUES (3, 'Charlie', 35)");
        }

        // Create a new space instance to pick up the new table
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("db:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("db:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tabledb/test2")
        );

        try {
            // Check if table was discovered
            if (testSpace.existingTableSchema != null) {
                LOG.info("discovered tables: {}", testSpace.existingTableSchema.getTableNames());
            } else {
                LOG.warn("existingTableSchema is null");
            }

            // Use Machine.read() to test table mapping
            final Obj row1 = Machine.read(f("db:users/1"));
            assertFalse(row1.isNoObj(), "Row 1 should not be noobj");
            assertTrue(row1.isRec(), "Row 1 should be a record");
            final Rec row1Rec = row1.asRec();
            assertEquals(str("Alice"), row1Rec.at(uri(NAME)), "Name should be Alice");
            assertEquals(jnt(30), row1Rec.at(uri("age")), "Age should be 30");

            // Read all rows using pattern
            final Obj allRows = Machine.read(f("db:users/+"));
            assertFalse(allRows.isNoObj(), "Should return results");
        } finally {
            testSpace.close();

            // Clean up - ensure this happens even if test fails
            try (Connection conn = staticDbConfig.getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("DROP TABLE IF EXISTS users");
            }
        }
    }

    /**
     * Test that TypedKeyValueSchema preserves types correctly (isomorphic mapping).
     * This verifies we're not losing type information through JSON conversion.
     * SQLite-specific test - uses hardcoded SQLite path.
     */
    @ParameterizedTest(name = "[{index}] Type preservation: {0}")
    @MethodSource("provideTypedStorageTestCases")
    public void testTypedStoragePreservation(String description, String uri, Obj writeValue, Obj expectedValue) throws Exception {
        // Clean up stale DB from previous test runs
        new java.io.File("target/test-typed-storage.db").delete();
        // SQLite-specific: hardcoded path
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("tblekv:#"),
                        uri(HOST), uri("sqlite:target/test-typed-storage.db"),
                        uri(DRIVER), uri("org.sqlite.JDBC"),
                        uri(ROUTE), rec(uri("tblekv:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/typed")
        );

        try {
            // Write the value
            Machine.write(f(uri), writeValue);

            // Read it back
            final Obj actualValue = Machine.read(f(uri)).selfVID(null);

            // Verify exact type preservation
            assertEquals(expectedValue, actualValue, description);
            assertEquals(expectedValue.getClass(), actualValue.getClass(),
                    "Type class should be preserved: " + description);
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();
        }
    }

    private static Stream<Arguments> provideTypedStorageTestCases() {
        return Stream.of(
                // Primitive types should be stored natively, not as JSON
                Arguments.of("Boolean true", "tblekv:kv/bool1", bool(true), bool(true)),
                Arguments.of("Boolean false", "tblekv:kv/bool2", bool(false), bool(false)),
                Arguments.of("Integer zero", "tblekv:kv/int1", jnt(0), jnt(0)),
                Arguments.of("Integer positive", "tblekv:kv/int2", jnt(42), jnt(42)),
                Arguments.of("Integer negative", "tblekv:kv/int3", jnt(-999), jnt(-999)),
                Arguments.of("Real zero", "tblekv:kv/real1", real(0.0), real(0.0)),
                Arguments.of("Real positive", "tblekv:kv/real2", real(3.14159), real(3.14159)),
                Arguments.of("String empty", "tblekv:kv/str1", str(""), str("")),
                Arguments.of("String simple", "tblekv:kv/str2", str("hello"), str("hello")),

                // Complex types should use ObjmtronSerializer
                Arguments.of("Record", "tblekv:kv/rec1",
                        rec(uri(NAME), str("Alice"), uri("age"), jnt(30)),
                        rec(uri(NAME), str("Alice"), uri("age"), jnt(30))),
                Arguments.of("List", "tblekv:kv/lst1",
                        lst(jnt(1), jnt(2), jnt(3)),
                        lst(jnt(1), jnt(2), jnt(3)))
        );
    }

    /**
     * Test that poly unrolling works for existing table schemas.
     * SQLite-specific test.
     */
    @Test
    public void testPolyUnrollingExistingTable() throws Exception {
        // Create test database with users table
        try (final Connection conn = staticDbConfig.getConnection();
             final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("DROP TABLE IF EXISTS users");
            stmt.executeUpdate("""
                    CREATE TABLE users (
                        id INTEGER PRIMARY KEY,
                        name TEXT NOT NULL,
                        age INTEGER,
                        salary REAL,
                        active BOOLEAN,
                        email TEXT
                    )
                    """);
            stmt.executeUpdate("INSERT INTO users VALUES (1, 'Alice', 30, 75000.50, 1, 'alice@example.com')");
            stmt.executeUpdate("INSERT INTO users VALUES (2, 'Bob', 25, 60000.00, 1, 'bob@example.com')");
            stmt.executeUpdate("INSERT INTO users VALUES (3, 'Charlie', 35, 85000.75, 0, 'charlie@example.com')");
        }

        // Create space with table mapping
        final tbleSpace testSpace = tbleSpace.of(
                rec(
                        uri(PATTERN), uri("db:#"),
                        uri(HOST), uri(staticDbConfig.getJdbcHost()),
                        uri(DRIVER), uri(staticDbConfig.getDriverClass()),
                        uri(ROUTE), rec(uri("db:"), uri("")),
                        uri(TABLE), lst()
                ).jvm(),
                f("::mem/space/tble/polytest")
        );

        try {
            // Read the entire row first to verify it's a Record
            final Obj entireRow = Machine.read(f("db:users/1"));
            LOG.info("Read entire row: {} (type: {})", entireRow, entireRow.getClass().getSimpleName());
            assertTrue(entireRow.isRec(), "Should return a Record for the entire row");

            // Now read individual fields using poly unrolling
            final Obj nameField = Machine.read(f("db:users/1/name"));
            assertEquals(str("Alice"), Space.Helper.detach(nameField), "Should return just the name field value");

            final Obj ageField = Machine.read(f("db:users/1/age"));
            assertEquals(jnt(30), Space.Helper.detach(ageField), "Should return just the age field value");

            final Obj salaryField = Machine.read(f("db:users/1/salary"));
            assertEquals(real(75000.50), Space.Helper.detach(salaryField), "Should return just the salary field value");

            final Obj activeField = Machine.read(f("db:users/1/active"));
            try {
                assertEquals(bool(true), Space.Helper.detach(activeField), "Should return just the active field value");
            } catch (AssertionError e) {
                assertEquals(jnt(1), Space.Helper.detach(activeField), "Should return just the active field value");
            }

            final Obj emailField = Machine.read(f("db:users/1/email"));
            assertEquals(str("alice@example.com"), Space.Helper.detach(emailField), "Should return just the email field value");
        } finally {
            Machine.current().memory().removeSpace(testSpace.vid());
            testSpace.close();

            // Clean up database
            try (final Connection conn = staticDbConfig.getConnection();
                 final Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("DROP TABLE IF EXISTS users");
            }
        }
    }

    /**
     * Test that poly unrolling works for key-value schemas (TypedKeyValueSchema).
     * This test uses the main test space, so it works for all databases.
     */
    @Test
    public void testPolyUnrollingKeyValueSchema() throws Exception {
        // Store a Record in the key-value schema
        final Obj testRecord = rec(
                uri(NAME), str("Bob"),
                uri("age"), jnt(25),
                uri("city"), str("New York")
        );
        Machine.write(this.testUri("person/123"), testRecord);

        // Read the entire record first
        final Obj entireRecord = Machine.read(this.testUri("person/123"));
        assertEquals(testRecord, Space.Helper.detach(entireRecord), "Should return the entire record");

        // Now read individual fields using poly unrolling
        final Obj nameField = Machine.read(this.testUri("person/123/name"));
        assertEquals(str("Bob"), Space.Helper.detach(nameField), "Should return just the name field value");

        final Obj ageField = Machine.read(this.testUri("person/123/age"));
        assertEquals(jnt(25), Space.Helper.detach(ageField), "Should return just the age field value");

        final Obj cityField = Machine.read(this.testUri("person/123/city"));
        assertEquals(str("New York"), Space.Helper.detach(cityField), "Should return just the city field value");
    }

    /**
     * Test that poly unrolling works with nested Records.
     */
    @Test
    public void testPolyUnrollingNestedRecords() {
        // Store a nested Record
        final Obj nestedRecord = rec(
                uri(USER), rec(
                        uri(NAME), str("Charlie"),
                        uri("age"), jnt(35)
                ),
                uri(STATUS), str("active")
        );
        Machine.write(this.testUri("data/789"), nestedRecord);

        // Access nested field
        final Obj userName = Machine.read(this.testUri("data/789/user/name"));
        assertEquals(str("Charlie"), Space.Helper.detach(userName), "Should return nested field value");

        final Obj userAge = Machine.read(this.testUri("data/789/user/age"));
        assertEquals(jnt(35), Space.Helper.detach(userAge), "Should return nested field value");

        final Obj status = Machine.read(this.testUri("data/789/status"));
        assertEquals(str("active"), Space.Helper.detach(status), "Should return top-level field value");
    }
}
