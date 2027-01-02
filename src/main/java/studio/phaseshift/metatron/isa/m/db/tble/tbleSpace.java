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

import org.sqlite.Collation;
import studio.phaseshift.metatron.furi.DataPath;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractDataPathSpace;
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.db.tble.schema.storage.TableSchema;
import studio.phaseshift.metatron.isa.m.db.tble.schema.storage.TypedKeyValueSchema;
import studio.phaseshift.metatron.isa.m.db.tble.schema.storage.fURIAwareIndexedSchema;
import studio.phaseshift.metatron.isa.m.db.tble.space.ExistingTableSchema;
import studio.phaseshift.metatron.isa.m.db.tble.space.tbleCatalog;
import studio.phaseshift.metatron.isa.m.db.tble.space.tbleIncrQ;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Lst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjSQLSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.sql.*;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.tble.tbleInstSet.TBLE_ISA_INST_TID;
import static studio.phaseshift.metatron.isa.m.db.tble.tbleInstSet.TBLE_ISA_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.ALL_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * A dual-mode JDBC-backed {@link Space} that provides both a key-value store and
 * automatic SQL-table mapping.
 *
 * <h3>Modes</h3>
 * <dl>
 *   <dt>Key-Value</dt>
 *   <dd>Paths matching the reserved collection names {@code "kv_store"} (KV schema
 *       internal table), {@code "_mtron_meta"} (FK metadata), and {@code "kv"}
 *       (conventional KV namespace) are stored as typed key-value pairs.  On
 *       MariaDB/MySQL this uses an indexed MQTT-pattern schema; on PostgreSQL,
 *       SQLite, and others a {@link TypedKeyValueSchema} preserves full type
 *       fidelity.</dd>
 *   <dt>Table Mapping</dt>
 *   <dd>All other collection paths are automatically treated as SQL tables.
 *       The space auto-discovers existing SQL tables via JDBC metadata and
 *       creates new tables on first Rec write ("create-on-first-write").
 *       A table's type is at its {@code ?typeq} ({@code *db:person?typeq}):
 *       declared there, or inferred from its rows when first read
 *       ({@link SchemaSpace.Helper}).</dd>
 * </dl>
 *
 * <h3>Foreign keys and {@code auto_from}</h3>
 * <p>When a record field is an {@code auto_from} instruction, tbleSpace stores
 * only the raw FK value in a column of the key's kind ({@code BIGINT} for an int
 * key, an int being a long, text for any other) and records the pointer metadata in {@code _mtron_meta}.
 * On read the pointer is reconstructed as written, through the space's routes, and
 * lazily resolved — see {@link ExistingTableSchema)}.
 *
 * <h3>Configuration</h3>
 * <pre>{@code
 * tbleSpace.of(rec(
 *     uri(PATTERN), uri("db:#"),
 *     uri(HOST),    uri("postgresql://localhost:5432/mydb"),
 *     uri(DRIVER),  uri("org.postgresql.Driver"),
 *     uri(ROUTE),   rec(uri("db:"), uri(""))
 * ).jvm(), f("~::mem/space/tble"));
 * }</pre>
 * The {@code TABLE} config key is deprecated and ignored — table mapping is
 * always on.  All collection paths except {@code "kv_store"}, {@code "_mtron_meta"},
 * and {@code "kv"} are candidates for auto table creation.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class tbleSpace extends AbstractDataPathSpace<Connection> implements SchemaSpace {

    // ---- Database product-name fragments (matched case-insensitively) -----------

    public static final String MARIADB = "mariadb";
    public static final String MYSQL = "mysql";
    public static final String POSTGRESQL = "postgresql";
    public static final String SQLITE = "sqlite";

    /**
     * THE COLLATION A URI COLUMN SORTS BY ON SQLITE (2026-12-24): {@code uri::T}'s own order, fURI's compareTo (its
     * poset declares {@code order=>id()}), so a native ORDER BY of a column of uris answers as {@code order()} does, where
     * the database's text order put {@code /a-b} before {@code /a/b}. A value a read turns into a datetime
     * (ObjSQLSerializer's uri column read) is sorted as the uri it is stored as, where {@code order()} reads its
     * instant. A database without the collation leaves the sort of a uri column to {@code order()} (tbleInstSet's
     * order guard)
     */
    public static final String URI_COLLATION = "mtron_uri";

    // ---- Type system -----------------------------------------------------------

    public static fURI SQL_INST_TID = TBLE_ISA_INST_TID.extend(SQL);
    public static fURI TBLE_SPACE_TID = TBLE_ISA_TID.extend(SPACE).extend("tblespace");

    /**
     * WHERE A TABLE SPACE THAT NAMES NO SCHEMA FILES ITS CATALOG ({@link tbleCatalog}): below this, at its pattern's head
     * ({@code /tble/acme} for a space at {@code acme:#}), as a graph names /tp3/modern.
     */
    public static final fURI CATALOGS = f("/tble");

    /**
     * A statement that changes the catalog: it makes, alters, renames or drops a table, past any comment it opens with (a
     * line comment is stripped before a statement is matched).
     */
    private static final Pattern DDL = Pattern.compile("\\s*(?:/\\*.*?\\*/\\s*)*(CREATE|ALTER|DROP|RENAME)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    // ---- Instance state --------------------------------------------------------

    protected ObjSerializer<?> serializer;
    protected TableSchema schema;
    protected ExistingTableSchema existingTableSchema;
    protected boolean tablesDiscovered = false;
    protected String databaseName;
    protected String backend;
    // the space's schema when it names none: its database's catalog, an instruction set (null when it names one)
    protected tbleCatalog catalog;

    // =========================================================================
    //  Factory
    // =========================================================================

    /**
     * Creates and returns a new {@code tbleSpace} from a configuration map.
     * The {@code HOST} key must be a JDBC-connectable URI <em>without</em> the
     * {@code jdbc:} prefix — it is prepended automatically.
     */
    public static tbleSpace of(final Map<Obj, Obj> config, final fURI vid) {
        // Ensure vid is never null — generate a default from tid if missing
        //final fURI effectiveVid = null != vid ? vid : TBLE_SPACE_TID.extend("default");
        MTronException.wrap(() -> Class.forName(config.get(uri(DRIVER)).uriValue().toString()));
        try {
            final Connection conn = DriverManager.getConnection(
                    JDBC + config.get(uri(HOST)).autoResolve(noobj()).uriValue().toString());
            // MariaDB/MySQL: allow explicit zero PK values (avoid AUTO_INCREMENT trigger).
            try (final Statement stmt = conn.createStatement()) {
                stmt.execute("SET sql_mode = 'NO_AUTO_VALUE_ON_ZERO'");
            } catch (final SQLException ignored) { /* not MariaDB/MySQL, or no permission */ }
            // Defensive copy: the constructor mutates the config map (adds TABLE/SCHEMA
            // entries).  The original map is the shared jvm() of the caller's Rec —
            // modifying it concurrently while another thread iterates it causes
            // ConcurrentModificationException.
            try {
                // schema initialization runs after the space has mounted: a failure must not leave it there
                return Space.Helper.construct(() -> new tbleSpace(conn, new LinkedHashMap<>(config), TBLE_SPACE_TID, vid));
            } catch (final RuntimeException e) {
                try {
                    conn.close();
                } catch (final SQLException closing) {
                    e.addSuppressed(closing);
                }
                throw e;
            }
        } catch (final SQLException ex) {
            throw MTronException.of(ex);
        }
    }

    // =========================================================================
    //  Constructor
    // =========================================================================

    protected tbleSpace(final Connection sjvm, final Map<Obj, Obj> config,
                        final fURI tid, final fURI vid) {
        super(sjvm, config, tid, vid);
        // Re-route QPROC entries through addQ() so the override can substitute
        // tbleIncrQ for the default AtomicLong-based incrQ.
        final Lst qprocs = this.at(uri(QPROC)).orElse(lst()).asLst();
        if (!qprocs.isEmpty()) {
            final List<QProc> snapshot = new ArrayList<>(qprocs.<QProc>elements().toList());
            this.at(uri(QPROC), lst(), MUTABLE);
            for (final QProc q : snapshot)
                this.addQ(q);
        }
        LOG.info("connected {{b}}%s{{X}}", this.at(HOST));
        try {
            this.databaseName = sjvm.getCatalog() != null ? sjvm.getCatalog() : "db";
            initializeSchema(sjvm);
            initializeTableMapping(sjvm);
        } catch (final SQLException ex) {
            throw MTronException.of(ex);
        }
        // A SPACE THAT NAMES NO SCHEMA NAMES ITS CATALOG (Marko, 2026-12-31: "Database catalog as instset backend"), so the
        // mount routes its schema there, and a table's type is read from it when a read names the table
        if (null == SchemaSpace.Helper.schema(this) && Machine.loaded())
            this.mountCatalog();
        SchemaSpace.Helper.mount(this);
    }

    /**
     * THE SCHEMA IS THE CATALOG ({@link tbleCatalog}), filed at {@link #CATALOGS} below the pattern's head and named as the
     * space's schema: a member of the machine's instruction set, a set at the same address replaced, as a re-mounted
     * space's is (BasicInstSet.refer, which takes no setup: the set declares nothing, and reads no table until a read
     * names one).
     */
    private void mountCatalog() {
        final fURI location = catalogLocation(Space.Helper.head(
                this.pattern().hasBranches() ? this.pattern().branches().findFirst().orElseThrow() : this.pattern()));
        this.catalog = new tbleCatalog(this, location);
        InstSet.mount(this.catalog);
        this.at(uri(SCHEMA), rec(uri(LOCATION), uri(location)), MUTABLE);
    }

    /**
     * WHERE A HEAD'S CATALOG IS FILED: below {@link #CATALOGS}, its scheme, host, port and path in turn ({@code /tble/acme}
     * for {@code acme:}, {@code /tble/db/ginger.local/3306} for {@code db://ginger.local:3306/}, {@code /tble/usr/dr} for
     * {@code /usr/dr/}), so the spaces of two databases file two catalogs.
     */
    private static fURI catalogLocation(final fURI head) {
        return Stream.of(Stream.ofNullable(head.hasScheme() ? head.scheme() : null),
                        Stream.ofNullable(head.hasHost() ? head.host() : null),
                        Stream.ofNullable(head.hasPort() ? String.valueOf(head.port()) : null),
                        head.segments().stream().filter(segment -> !segment.isEmpty()))
                .flatMap(parts -> parts)
                .reduce(CATALOGS, fURI::extend, (a, b) -> b);
    }

    /**
     * A CATALOG IS READ WHEN A READ NAMES A TABLE, never at mount: the discovery of the tables stays lazy, and a read of
     * a table or of its {@code ?typeq} declares the type it reads. A schema the space names is declared at mount.
     */
    @Override
    public boolean declaresSchemaOnMount() {
        return null == this.catalog;
    }

    /**
     * Whether the space's connection is open: its catalog is read through it.
     */
    public boolean isOpen() {
        try {
            return null != this.sjvm() && !this.sjvm().isClosed();
        } catch (final SQLException e) {
            return false;
        }
    }

    public String getDatabaseName() {
        return this.databaseName;
    }

    /**
     * The detected database product name (e.g. {@code sqlite}, {@code postgresql}, {@code mariadb}).
     */
    public String backend() {
        return this.backend;
    }

    /**
     * Convenience: true when the backend is SQLite.
     */
    public boolean isSqlite() {
        return this.backend != null && this.backend.contains(SQLITE);
    }

    @Override
    public void close() {
        try {
            // the catalog goes with its connection: memory routes no read to it any more (BasicInstSet's unrouted), and
            // the set, which the machine keeps a member, holds no type a name would still find
            if (null != this.catalog && Machine.loaded()) {
                Machine.current().memory().removeSpace(this.catalog.vid());
                this.catalog.clear();
            }
            if (null != this.sjvm() && !this.sjvm().isClosed())
                this.sjvm().close();
        } catch (final Exception e) {
            LOG.error(e);
        } finally {
            super.close();
        }
    }

    // =========================================================================
    //  Schema / table-mapping initialization
    // =========================================================================

    /**
     * Auto-detects the database product and installs the matching KV schema, and on sqlite the
     * {@link #URI_COLLATION}: two stored uris parsed as a read parses them ({@link ObjSQLSerializer#storedUri}), one
     * collation per connection, as the driver binds it to the connection it is created on.
     */
    private void initializeSchema(final Connection conn) throws SQLException {
        final String dbProductName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        this.backend = dbProductName;
        if (dbProductName.contains(MARIADB) || dbProductName.contains(MYSQL)) {
            this.schema = new fURIAwareIndexedSchema();
            this.serializer = this.at(SERIALIZER).orElse(ObjmtronSerializer.single());
            LOG.info("detected {{b}}mariadb/mysql{{X}} using {{y}}mqtt{{X}} schema {{g}}[{{b}}serializer: {{y}}%s{{g}}]", this.serializer.typeId());
        } else {
            this.schema = new TypedKeyValueSchema();
            this.serializer = this.at(SERIALIZER).orElse(ObjmtronSerializer.single());
            LOG.info("detected {{b}}%s{{X}} using {{y}}typed{{X}} schema {{g}}[{{b}}serializer: {{y}}%s{{g}}]", dbProductName, this.serializer.typeId());
        }
        if (this.isSqlite())
            Collation.create(conn, URI_COLLATION, new Collation() {
                @Override
                protected int xCompare(final String lhs, final String rhs) {
                    return ObjSQLSerializer.storedUri(lhs).compareTo(ObjSQLSerializer.storedUri(rhs));
                }
            });
        this.schema.initialize(conn);
        LOG.info("initialized schema {{b}}%s{{X}} (version: %s)",
                this.schema.getClass().getSimpleName(), this.schema.version());
    }

    /**
     * Sets up table-mapping support without running the expensive catalog traversal.
     *
     * <p>The existing-table discovery ({@link #ensureTables()}) is deferred
     * until a collection that could map to a SQL table is first accessed, or a
     * kv plan is first compiled, as its guard must know a table from a kv path
     * ({@code tbleInstSet}'s kvGuard), so per-space construction stays cheap.
     */
    private void initializeTableMapping(final Connection conn) {
        this.existingTableSchema = new ExistingTableSchema(this, "kv_store");
    }

    /**
     * Lazily discovers the existing tables (populating {@link #existingTableSchema}) on the first table-mapped access:
     * the catalog traversal SQL reads, writes and rewrite guards need to see the real tables. Idempotent. A table's type is
     * the {@link SchemaSpace.Helper}'s, inferred when it is first read.
     */
    public void ensureTables() {
        if (this.tablesDiscovered)
            return;
        this.tablesDiscovered = true;
        try {
            this.existingTableSchema.initialize(this.sjvm());
        } catch (final SQLException e) {
            this.tablesDiscovered = false; // allow a later retry
            throw MTronException.of(e);
        }
    }

    @Override
    public Space addQ(final QProc qProc) {
        // Intercept incrQ: replace the default in-memory counter with our
        // DB-backed version that has a reference to this space.
        final QProc toAdd = qProc.pattern().equals(QCollection.INCRQ_PATTERN)
                ? new tbleIncrQ(this) : qProc;
        final Obj key = uri(QPROC);
        if (this.at(key).isNoObj())
            this.at(key, lst(), MUTABLE);
        this.at(key).asLst().add(toAdd, MUTABLE);
        return this;
    }

    /**
     * Exposed for {@link tbleIncrQ} — access to table schema.
     */
    public ExistingTableSchema existingTableSchema() {
        return this.existingTableSchema;
    }

    // =========================================================================
    //  Table-config helpers
    // =========================================================================

    /**
     * Returns {@code true} when {@code collectionName} is eligible for
     * create-on-first-write table creation.  Excludes the KV schema table
     * ({@code "kv_store"}) and the FK meta table ({@code "_mtron_meta"}).
     */
    protected boolean isTableCandidate(final String collectionName) {
        final String n = collectionName.toLowerCase();
        return !n.equals("kv_store")
                && !n.equals("_mtron_meta")
                && !n.equals("kv")
                && !n.equals("msg");
    }

    /**
     * The tables the catalog holds (the key/value and metadata tables are not collections), lowercased as a table's
     * type is addressed.
     */
    @Override
    public Stream<String> collections() {
        return MTronException.wrap(() -> {
            final List<String> tables = new ArrayList<>();
            try (final ResultSet catalog = this.sjvm().getMetaData().getTables(this.sjvm().getCatalog(), null, "%", new String[]{"TABLE"})) {
                while (catalog.next())
                    tables.add(catalog.getString("TABLE_NAME").toLowerCase());
            }
            return tables;
        }).stream().filter(this::isTableCandidate);
    }

    /**
     * A TABLE'S FIELDS, AS ITS CATALOG STATES THEM ({@link ExistingTableSchema#fields}), no row read (Marko, 2026-12-26:
     * "In no universe is it okay to do a linear scan of the database to derive types").
     */
    @Override
    public Rec fields(final String table) {
        return this.collections().anyMatch(table::equalsIgnoreCase)
                ? MTronException.wrap(() -> this.existingTableSchema.fields(this.sjvm(), table))
                : rec0();
    }

    /**
     * THE CATALOG'S TYPES DESCRIBE THE TABLES: declared at each table's {@code ?typeq} under the table's address, they type
     * check no write, as the database checks its columns; a type a {@code ?typeq} declaration states under a name of its
     * own constrains, as ever. A schema the space names is the user's, and its types constrain.
     */
    @Override
    public boolean describes(final String key) {
        return null != this.catalog;
    }

    /**
     * THE TYPE A TABLE'S CATALOG STATES ({@link ExistingTableSchema#fields}, no row read), named by the schema and the
     * table ({@code /tble/acme/customers}): its columns as fields, open as tble's tables are (a field no column holds yet
     * is one a write adds a column for), its tid the one its rows were made with. Null for a table not among the tables
     * the catalog lists, as the caller read them once for every table it reads, and for a space that names a schema of
     * its own.
     */
    public Type catalogType(final String table, final List<String> tables) {
        // the table is registered as its type is read (ExistingTableSchema.fields), and no other is: the discovery of
        // every table stays lazy, so a table made outside the space before its first table read is discovered then
        if (null == this.catalog || !this.isTableCandidate(table) || !tables.contains(table))
            return null;
        final Rec fields = MTronException.wrap(() -> this.existingTableSchema.fields(this.sjvm(), table));
        final Map<Obj, Obj> predicate = new LinkedHashMap<>(fields.jvm());
        predicate.put(T(URI_TID.maybe()), ALL_TYPE);
        final fURI type = this.catalog.vid().extend(table);
        // a rec type given its rows' tid as it is: built by T from it, a tid that names a registered type (fox::[...])
        // would rebase the type onto fox's own; rows that carry the table's address name no refinement of it
        return T(REC_TID, null, isa_(rec(predicate)).tryToInst(), null)
                .tid(type.equals(fields.tid()) || SchemaSpace.Helper.address(this, table).equals(fields.tid()) ? REC_TID : fields.tid())
                .vid(type)
                .as();
    }

    /**
     * THE CATALOG'S TABLES READ AND DECLARED AGAIN: every table it lists, for a read of every table's type, or the
     * tables the schema holds, as DDL the space ran may have altered or dropped any of them (a table it made is read when
     * a read names it). A table the catalog no longer lists has its type withdrawn ({@link #declare}).
     */
    private void declareCatalog(final boolean every) {
        final List<String> held = this.catalog.tables();
        final List<String> tables = every ? this.catalog.refreshAll() : this.catalog.refreshHeld();
        held.stream().filter(table -> !tables.contains(table)).forEach(table -> this.declare(table, null));
        tables.forEach(table -> this.declare(table, this.catalog.type(table)));
    }

    /**
     * A TABLE'S CATALOG TYPE, READ AGAIN AND DECLARED AT ITS {@code ?typeq} ({@link #declare}).
     */
    private void declareCatalog(final String table) {
        this.declare(table, this.catalog.refresh(table));
    }

    /**
     * A TABLE'S CATALOG TYPE DECLARED AT ITS {@code ?typeq}, a description under the table's address
     * ({@link #describes}), where the {@code ?typeq} holds a description or nothing, and withdrawn there for a table the
     * catalog no longer lists (null): a type of the user's own declared there is kept, and a declaration that states what
     * is held already is no write.
     */
    private void declare(final String table, final Type type) {
        final fURI address = SchemaSpace.Helper.address(this, table);
        final Type held = SchemaSpace.Helper.held(this, table);
        if (null != held && !address.equals(held.vid()))
            return;
        if (null == type) {
            if (null != held)
                SchemaSpace.Helper.withdraw(this, table);
            return;
        }
        final Type description = type.vid(address).asType();
        if (null == held || !SchemaSpace.Helper.states(held, description))
            SchemaSpace.Helper.declare(this, table, description);
    }

    /**
     * THE CATALOG AFTER A STATEMENT OR A WRITE CHANGED IT: read again after it succeeded, and a read that fails is
     * logged, as the change it follows has been made; after a statement that failed, a failure to read it is suppressed
     * in that failure, which the caller is told.
     */
    private void afterCatalogChange(final Runnable declaration, final Exception failure) {
        try {
            declaration.run();
        } catch (final RuntimeException e) {
            if (null != failure)
                failure.addSuppressed(e);
            else
                LOG.warn("the catalog of %s was changed and could not be read again: %s", this.vid(), e.getMessage());
        }
    }

    // =========================================================================
    //  SQL execution
    // =========================================================================

    /**
     * Executes a multi-line SQL expression against this space's JDBC connection.
     * <p>
     * SQL comments ({@code --}) and blank lines are ignored.  The expression is
     * split on {@code ;} into individual statements.  All statements except the
     * last are executed as updates (DDL/DML).  The final statement is executed
     * and its result set — if any — is converted to mtron {@link Rec} rows via
     * {@link ObjSQLSerializer#readCurrentAsRec(ResultSet)} and returned as an
     * {@code Objs} stream.  When the final statement produces no result set
     * (e.g. a terminal INSERT or CREATE), {@code noobj} is returned.
     *
     * @param sqlExpression one or more SQL statements separated by semicolons
     * @return the result of the last statement as a stream of rows, or noobj
     * @throws SQLException if a database error occurs
     */
    public Obj sql(final String sqlExpression) throws SQLException {
        // 1. Normalize: strip comments, blank lines, split into statements
        final List<String> lines = sqlExpression
                .lines()
                .map(String::trim)
                .filter(l -> !l.isEmpty() && !l.startsWith("--"))
                .toList();

        if (lines.isEmpty())
            return noobj();

        final String[] statements = String.join(" ", lines).split(";");

        // Filter out blank fragments after the split
        final List<String> valid = new ArrayList<>();
        for (final String s : statements) {
            final String trimmed = s.trim();
            if (!trimmed.isBlank())
                valid.add(trimmed);
        }

        if (valid.isEmpty())
            return noobj();

        // DDL MAKES, ALTERS OR DROPS TABLES: the catalog is read again and each table's type declared from it, a table the
        // space never wrote included, so the schema and the catalog stay in step (Marko, 2026-12-27)
        if (null == this.catalog || valid.stream().noneMatch(statement -> DDL.matcher(statement).lookingAt()))
            return this.execute(valid);
        final Obj result;
        try {
            result = this.execute(valid);
        } catch (final SQLException | RuntimeException e) {
            // a statement before the one that failed may have changed the catalog
            this.afterCatalogChange(() -> this.declareCatalog(false), e);
            throw e;
        }
        this.afterCatalogChange(() -> this.declareCatalog(false), null);
        return result;
    }

    /**
     * The statements run in turn: all but the last as updates, the last as the query whose result set is returned.
     */
    private Obj execute(final List<String> statements) throws SQLException {
        for (int i = 0; i < statements.size() - 1; i++) {
            LOG.status(DEBUG, "sql update: %s", statements.get(i));
            try (final Statement stmt = this.sjvm().createStatement()) {
                stmt.executeUpdate(statements.get(i));
            }
        }
        final String lastStmt = statements.getLast();
        LOG.status(DEBUG, "sql query: %s", lastStmt);
        try (final Statement stmt = this.sjvm().createStatement()) {
            if (stmt.execute(lastStmt)) {
                try (final ResultSet rs = stmt.getResultSet()) {
                    Obj objs = objs0();
                    while (rs.next()) {
                        objs = objs.append(ObjSQLSerializer.readCurrentAsRec(rs));
                    }
                    return objs;
                }
            }
            return noobj();
        }
    }

    // =========================================================================
    //  Path resolution
    // =========================================================================
    // =========================================================================
    //  I/O — Writer
    // =========================================================================

    @Override
    public BiFunction<fURI, Obj, Obj> directWriter() {
        return (pattern, obj) -> {
            try {
                if (pattern.hasPattern()) {
                    // Wildcard write: expand to matching keys, write to each -- a level's interior node (noobj: a
                    // deeper key passes through it, nothing is stored there) is no key to write
                    IteratorUtil.stream(this.directReader().apply(pattern))
                            .filter(kv -> !kv.obj().isNoObj())
                            .toList()
                            .forEach(kv -> this.write(kv.furi(), obj));
                } else {
                    final fURI aligned = Space.Helper.routeFromSpace(pattern, this.routes());

                    // Lazy table discovery — the table paths below need the real tables.
                    // Collections that can't map to SQL tables (kv/msg) skip the catalog traversal entirely.
                    final DataPath dp = DataPath.of(f(this.databaseName).extend(aligned));
                    if (dp.hasCollection() && isTableCandidate(dp.collection().toLowerCase())) {
                        this.ensureTables();
                        // a table's type is declared at its ?typeq (SchemaSpace.Helper), never by a write to its path
                        if (obj.isType() && !dp.hasEntry())
                            throw MTronException.of("%s is a table: its type is declared at %s", pattern, pattern.addQ(QCollection.TYPEQ));
                    }

                    if (this.existingTableSchema.isTablePath(aligned)) {
                        // ── table-mapped path (existing table) ──
                        // WHAT THE TABLE IS ASKED TO HOLD: the row a rec write replaces, or the row a field write leaves
                        final String coll = dp.collection().toLowerCase();
                        if (dp.hasEntry() && !dp.entryIsWildcard() && dp.hasField()) {
                            final Iterator<IdObj> rows = this.existingTableSchema.read(this.sjvm(), f(dp.collection()).extend(dp.entry()));
                            final Obj row = rows.hasNext() ? rows.next().obj() : noobj();
                            if (row.isRec())
                                SchemaSpace.Helper.admit(this, coll, row.asRec().at(uri(dp.hasExtension()
                                        ? f(dp.field()).extend(dp.extension()) : f(dp.field())), obj, IMMUTABLE));
                        } else if (dp.hasEntry() && !dp.entryIsWildcard() && obj.isRec())
                            SchemaSpace.Helper.admit(this, coll, obj);
                        this.existingTableSchema.write(this.sjvm(), aligned, obj);

                    } else if (obj.isRec()) {
                        final String coll = dp.collection().toLowerCase();
                        if (dp.hasEntry() && !dp.entryIsWildcard()
                                && isTableCandidate(coll)) {
                            // before the table exists: a new table's first record is its type
                            SchemaSpace.Helper.admit(this, coll, obj);
                            if (!this.existingTableSchema.getTableNames().contains(coll)) {
                                this.existingTableSchema.createTableFromRecord(
                                        this.sjvm(), coll, obj.asRec(), dp.entry());
                                // Promote flat kv entries parked under this prefix
                                // into the new table (standard, schema-enforcing writes).
                                this.migrateFlatToStructured(coll);
                            }
                            this.existingTableSchema.write(this.sjvm(), aligned, obj.asRec());
                        } else {
                            writeFlat(aligned, obj);
                        }

                    } else {
                        // ── key-value path ──
                        writeFlat(aligned, obj);
                    }
                }
            } catch (final SQLException e) {
                throw MTronException.of(e);
            }
            // A WRITE ANSWERS WHAT IT WROTE, ITS VID UNTOUCHED (2026-12-02, the space sweep): no caller reads a vid here
            // (AbstractSpace.write answers the obj it was handed), and setting one saves the obj at it -- the store's own
            // relative path (kv/test/x), which is the machine's variable stack, so every kv write also was received there, and
            // a write below a lst stored there threw (Lst.at parsing a name as an index)
            return obj;
        };
    }

    /**
     * Dispatches a key-value write to the appropriate schema backend.
     */
    @Override
    protected void writeFlat(final fURI pattern, final Obj obj) {
        try {
            if (this.schema instanceof TypedKeyValueSchema typed) {
                typed.write(this.sjvm(), pattern, obj);
            } else {
                final String json = obj.isNoObj() ? null : this.serializer.write(obj).toString();
                this.schema.write(this.sjvm(), pattern, json);
            }
        } catch (final SQLException e) {
            throw MTronException.of(e);
        }
    }

    // =========================================================================
    //  I/O — Reader
    // =========================================================================

    /**
     * A TABLE'S TYPE IS READ WHEN ITS {@code ?typeq} IS (SchemaSpace.Helper: discovery is lazy): from its catalog, and
     * declared there, the type a table the catalog no longer lists withdrawn; a branch read of the space's
     * ({@code *db:/?typeq}), or a wildcard table's, reads every table the catalog lists, so the read returns each one's
     * type. A space that names a schema of its own infers a table its schema has no type for.
     */
    @Override
    public Obj read(final fURI vid) {
        if (vid.hasQ(QCollection.TYPEQ)) {
            final DataPath dp = DataPath.of(f(this.databaseName).extend(Space.Helper.routeFromSpace(vid.qLess(), this.routes())));
            if (dp.hasCollection() ? dp.collectionIsWildcard() : vid.qLess().isBranch()) {
                this.ensureTables();
                if (null != this.catalog)
                    this.declareCatalog(true);
                else
                    SchemaSpace.Helper.types(this).forEach(type -> {
                    });
            } else if (dp.hasCollection() && isTableCandidate(dp.collection().toLowerCase())) {
                this.ensureTables();
                // the catalog states the table's type now: its ?typeq is read as the catalog has it
                if (null != this.catalog)
                    this.declareCatalog(dp.collection().toLowerCase());
                else
                    SchemaSpace.Helper.type(this, dp.collection().toLowerCase());
            }
        }
        return super.read(vid);
    }

    /**
     * A WRITE, AND THEN THE TABLES IT MADE OR ALTERED DECLARED AGAIN FROM THE CATALOG (Marko, 2026-12-27: the schema and
     * the catalog "are always in sync"), whichever path stored it: a row, a field, a row a ?incrq numbered. A table made by
     * its first row, given a column, or a column whose logical type a write recorded anew
     * ({@link ExistingTableSchema#altered}); a write that changes no catalog declares nothing.
     */
    @Override
    public Obj write(final fURI vid, final Obj obj) {
        if (null == this.catalog)
            return super.write(vid, obj);
        final Runnable declaration = () -> this.existingTableSchema.altered().forEach(this::declareCatalog);
        final Obj written;
        try {
            written = super.write(vid, obj);
        } catch (final RuntimeException e) {
            // the write may have made a table, or a column, before it failed
            this.afterCatalogChange(declaration, e);
            throw e;
        }
        this.afterCatalogChange(declaration, null);
        return written;
    }

    @Override
    public Function<fURI, Iterator<IdObj>> directReader() {
        return (pattern) -> {
            try {
                LOG.debug("looking for table vid: %s", pattern);
                // a read looks up the key a write stores at (Space.Helper.key): x?k=v reads x
                final fURI aligned = Space.Helper.routeFromSpace(Space.Helper.key(pattern), this.routes());
                if (pattern.hasScheme() && aligned.hasScheme() && !pattern.scheme().equals(aligned.scheme())) {
                    LOG.warn("interspace reroute: %s => %s", pattern, aligned);
                    return Machine.read(aligned).stream().map(o -> new IdObj(aligned, o)).iterator();
                }
                // Lazy table discovery: the table paths below need the real tables.
                final DataPath dp = DataPath.of(f(this.databaseName).extend(aligned));
                if (dp.hasCollection() && isTableCandidate(dp.collection().toLowerCase()))
                    this.ensureTables();

                // ── table-mapped path (entry-level) ──
                if (this.existingTableSchema != null
                        && this.existingTableSchema.isTablePath(aligned)) {
                    final Iterator<IdObj> raw = this.existingTableSchema.read(
                            this.sjvm(), aligned);
                    final List<IdObj> all = new ArrayList<>();
                    raw.forEachRemaining(kv -> {
                        // Use the value's base uri as the polyvid whenever the pattern carries a
                        // wildcard, so unrollPoly expands against the stored value's location
                        // rather than the pattern itself (a node pattern like field/+ would
                        // otherwise fabricate keys under the wildcard segment).
                        final fURI external = pattern.hasPattern()
                                ? Space.Helper.routeToSpace(kv.furi(), this.routes())
                                : pattern;
                        final fURI rawUri = Space.Helper.routeToSpace(kv.furi(), this.routes());
                        // Only API the raw value when it sits at the pattern's depth; on a
                        // wildcard read the unrollPoly below emits the matching children instead
                        // (mirrors dcmntSpace's docVID.test(nodePattern) gate).  Compare in the
                        // space-internal form: routeToSpace can reconstruct an external via a
                        // different route entry in multi-route spaces.
                        // the row's value is passed on undecoded (Space.IdObj#lazy), and opened only for a pattern
                        // that reaches below it
                        if (!pattern.hasPattern() || kv.furi().test(aligned.asNode()))
                            all.add(new IdObj(rawUri, kv.value()));
                        if (pattern.hasPattern() && Space.Helper.reachesBelow(external, pattern.asNode()) && kv.obj().isPolyStruct())
                            all.addAll(Space.Helper.unrollPoly(
                                    external, kv.obj().as(), pattern.asNode()));
                    });
                    return all.iterator();
                }

                // ── key-value path ──
                return this.flat(aligned, pattern);

            } catch (final Error | Exception e) {
                throw MTronException.of(e);
            }
        };
    }

    /**
     * Wraps a raw result iterator, adding poly-unrolling for wildcard patterns.
     * Shared by both the table-mapped and key-value read paths.
     */
    private Iterator<IdObj> collectResults(final Iterator<IdObj> raw,
                                           final fURI pattern) {
        final List<IdObj> all = new ArrayList<>();
        raw.forEachRemaining(kv -> {
            // Convert internal URI (without scheme prefix) back to external URI
            // so that fURI.test() and unrollPoly() work against the original pattern.
            final fURI external = Space.Helper.routeToSpace(kv.furi(), this.routes());
            if (pattern.hasPattern()) {
                // Wildcard query: include the base if it matches the pattern,
                // then independently unroll any poly children (they may match
                // even when the parent doesn't), opening the row's value only
                // for a pattern that reaches below it (Space.IdObj#lazy).
                if (external.test(pattern.asNode()))
                    all.add(new IdObj(external, kv.value()));
                if (Space.Helper.reachesBelow(external, pattern.asNode()) && kv.obj().isPolyStruct())
                    all.addAll(Space.Helper.unrollPoly(
                            external, kv.obj().as(), pattern.asNode()));
            } else {
                // Exact match — convert and add
                all.add(new IdObj(external, kv.value()));
            }
        });
        return all.iterator();
    }

    // =======================================================================
    //  AbstractDataPathSpace hooks — flat kv_store fallback + migration
    // =======================================================================

    @Override
    protected boolean isReservedFlatName(final String firstSegment) {
        return !isTableCandidate(firstSegment);
    }

    @Override
    protected boolean isStructuredCollection(final fURI relativePath) {
        return this.existingTableSchema != null
                && this.existingTableSchema.isTablePath(relativePath);
    }

    @Override
    protected Iterator<IdObj> readFlat(final fURI relativePath, final fURI pattern) {
        try {
            return collectResults(this.schema.read(this.sjvm(), relativePath), pattern);
        } catch (final SQLException e) {
            throw MTronException.of(e);
        }
    }

    @Override
    protected void writeStructured(final fURI relativePath, final Obj obj) {
        final DataPath dp = DataPath.withoutDB(relativePath);
        if (obj.isRec() && dp.hasEntry() && !dp.hasField())
            SchemaSpace.Helper.admit(this, dp.collection().toLowerCase(), obj);
        try {
            this.existingTableSchema.write(this.sjvm(), relativePath, obj);
        } catch (final SQLException e) {
            throw MTronException.of(e);
        }
    }

    @Override
    protected Stream<FlatEntry> scanFlat(final String collectionPrefix) {
        final String prefix = collectionPrefix + "/";
        try {
            return IteratorUtil.stream(this.schema.read(this.sjvm(), f(collectionPrefix + "/#")))
                    .filter(kv -> kv.furi().toString().startsWith(prefix))
                    .map(kv -> new FlatEntry(kv.furi().toString(), kv.obj()));
        } catch (final SQLException e) {
            throw MTronException.of(e);
        }
    }

    @Override
    protected void removeFlat(final String fullKey) {
        try {
            this.schema.delete(this.sjvm(), f(fullKey));
        } catch (final SQLException e) {
            throw MTronException.of(e);
        }
    }
}
