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

package studio.phaseshift.metatron.isa.m.db.tble.schema.storage;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.db.tble.tbleSpace;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;

import java.sql.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/**
 * Typed key-value schema that stores primitive types (Bool, Int, Real, Str) natively
 * and complex types (Inst, Code, Rec, Lst, etc.) as strings using ObjmtronSerializer.
 * <p>
 * This provides an isomorphic, error-free mapping between Metatron objects and SQL,
 * avoiding JSON conversion peculiarities.
 * <p>
 * Table structure:
 * - furi: VARCHAR(512) PRIMARY KEY - the object's URI
 * - type: VARCHAR(32) NOT NULL - the Metatron type (bool, int, real, str, complex)
 * - bool_val: BOOLEAN - for Bool objects
 * - int_val: BIGINT - for Int objects
 * - real_val: DOUBLE PRECISION - for Real objects
 * - str_val: TEXT - for Str objects
 * - complex_val: TEXT - for complex objects (Inst, Code, Rec, Lst, etc.)
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class TypedKeyValueSchema implements TableSchema {

    private static final String TABLE_NAME = "kv_store";
    private static final String SELECT_COLUMNS =
            "furi, type, tid, bool_val, int_val, real_val, str_val, complex_val";
    private static final ObjmtronSerializer SERIALIZER = ObjmtronSerializer.single();

    @Override
    public void initialize(final Connection conn) throws SQLException {
        // Create table with typed columns for isomorphic mapping
        final String createTable = """
                                   CREATE TABLE IF NOT EXISTS kv_store (
                                       furi VARCHAR(512) NOT NULL PRIMARY KEY,
                                       type VARCHAR(32) NOT NULL,
                                       tid VARCHAR(512),
                                       bool_val BOOLEAN,
                                       int_val BIGINT,
                                       real_val DOUBLE PRECISION,
                                       str_val TEXT,
                                       complex_val TEXT
                                   );
                                   """;

        // Create index on furi for fast lookups
        final String createIndex = """
                                   CREATE INDEX IF NOT EXISTS idx_furi ON kv_store(furi);
                                   """;

        try (final Statement stmt = conn.createStatement()) {
            stmt.executeUpdate(createTable);
            stmt.executeUpdate(createIndex);
        }
    }

    @Override
    public int write(final Connection conn, final fURI furi, final String objJson) throws SQLException {
        // Parse the JSON string back to Obj (this is a temporary bridge until we refactor the interface)
        final Obj obj = objJson == null || objJson.isEmpty() ? noobj() : ObjJSONSerializer.simple().inputBytes(objJson);

        return write(conn, furi, obj);
    }

    /**
     * Write an Obj directly to the database with proper type mapping.
     */
    public int write(final Connection conn, final fURI furi, final Obj obj) throws SQLException {
        if (obj.isNoObj()) {
            return delete(conn, furi);
        }

        // Detect database type for appropriate upsert syntax
        final String dbProductName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        final boolean isPostgreSQL = dbProductName.contains(tbleSpace.POSTGRESQL);

        // Determine the type and appropriate column
        final String type;
        final String sql;

        if (obj.isBool()) {
            type = "bool";
            if (isPostgreSQL) {
                sql = "INSERT INTO " + TABLE_NAME + " (furi, type, tid, bool_val) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT (furi) DO UPDATE SET type = EXCLUDED.type, tid = EXCLUDED.tid, bool_val = EXCLUDED.bool_val;";
            } else {
                sql = "REPLACE INTO " + TABLE_NAME + " (furi, type, tid, bool_val) VALUES (?, ?, ?, ?);";
            }
        } else if (obj.isInt()) {
            type = "int";
            if (isPostgreSQL) {
                sql = "INSERT INTO " + TABLE_NAME + " (furi, type, tid, int_val) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT (furi) DO UPDATE SET type = EXCLUDED.type, tid = EXCLUDED.tid, int_val = EXCLUDED.int_val;";
            } else {
                sql = "REPLACE INTO " + TABLE_NAME + " (furi, type, tid, int_val) VALUES (?, ?, ?, ?);";
            }
        } else if (obj.isReal()) {
            type = "real";
            if (isPostgreSQL) {
                sql = "INSERT INTO " + TABLE_NAME + " (furi, type, tid, real_val) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT (furi) DO UPDATE SET type = EXCLUDED.type, tid = EXCLUDED.tid, real_val = EXCLUDED.real_val;";
            } else {
                sql = "REPLACE INTO " + TABLE_NAME + " (furi, type, tid, real_val) VALUES (?, ?, ?, ?);";
            }
        } else if (obj.isStr()) {
            type = "str";
            if (isPostgreSQL) {
                sql = "INSERT INTO " + TABLE_NAME + " (furi, type, tid, str_val) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT (furi) DO UPDATE SET type = EXCLUDED.type, tid = EXCLUDED.tid, str_val = EXCLUDED.str_val;";
            } else {
                sql = "REPLACE INTO " + TABLE_NAME + " (furi, type, tid, str_val) VALUES (?, ?, ?, ?);";
            }
        } else {
            // Complex types: Inst, Code, Rec, Lst, Poly, etc.
            type = "complex";
            if (isPostgreSQL) {
                sql = "INSERT INTO " + TABLE_NAME + " (furi, type, tid, complex_val) VALUES (?, ?, ?, ?) " +
                        "ON CONFLICT (furi) DO UPDATE SET type = EXCLUDED.type, tid = EXCLUDED.tid, complex_val = EXCLUDED.complex_val;";
            } else {
                sql = "REPLACE INTO " + TABLE_NAME + " (furi, type, tid, complex_val) VALUES (?, ?, ?, ?);";
            }
        }

        try (final PreparedStatement stmt = conn.prepareStatement(sql)) {
            // a stored obj has no vid (Space.Helper.strip), and the writer's obj keeps its own
            final Obj writeObj = Space.Helper.strip(obj);
            stmt.setString(1, furi.toString());
            stmt.setString(2, type);
            // Store the TID if it differs from the base type default
            final fURI objTid = writeObj.tid();
            stmt.setString(3, objTid != null ? objTid.toString() : null);

            // Set the appropriate value based on type (index 4 now)
            if (obj.isBool()) {
                stmt.setBoolean(4, writeObj.asBool().boolValue());
            } else if (obj.isInt()) {
                stmt.setLong(4, writeObj.asInt().intValue());
            } else if (obj.isReal()) {
                stmt.setDouble(4, writeObj.asReal().realValue());
            } else if (obj.isStr()) {
                stmt.setString(4, writeObj.asStr().strValue());
            } else {
                // Use ObjmtronSerializer for complex types
                stmt.setString(4, SERIALIZER.write(writeObj));
            }

            return stmt.executeUpdate();
        }
    }

    @Override
    public Iterator<Space.IdObj> read(final Connection conn, final fURI pattern) throws SQLException {
        final String sql;
        final PreparedStatement stmt;

        if (pattern.hasPattern()) {
            // Pattern query - return all objects
            sql = "SELECT " + SELECT_COLUMNS + " FROM " + TABLE_NAME + ";";
            stmt = conn.prepareStatement(sql);
        } else {
            // Exact match query
            sql = "SELECT " + SELECT_COLUMNS + " FROM " + TABLE_NAME + " WHERE furi = ?;";
            stmt = conn.prepareStatement(sql);
            stmt.setString(1, pattern.toString());
        }

        final ResultSet rs = stmt.executeQuery();
        final List<Space.IdObj> results = decode(rs);

        rs.close();
        stmt.close();

        return results.iterator();
    }

    @Override
    public Iterator<Space.IdObj> readWhere(final Connection conn, final String whereClause,
                                           final long limit) throws SQLException {
        final String sql = "SELECT " + SELECT_COLUMNS + " FROM " + TABLE_NAME
                + " WHERE " + whereClause + " LIMIT " + limit + ";";
        try (final PreparedStatement stmt = conn.prepareStatement(sql);
             final ResultSet rs = stmt.executeQuery()) {
            return decode(rs).iterator();
        }
    }

    /**
     * Reconstruct the objects stored in the rows of a typed-column result set.
     */
    private List<Space.IdObj> decode(final ResultSet rs) throws SQLException {
        final List<Space.IdObj> results = new ArrayList<>();

        while (rs.next()) {
            final fURI furi = f(rs.getString("furi"));
            final String type = rs.getString("type");
            final String tidStr = rs.getString("tid");
            final fURI tid = tidStr != null && !tidStr.isEmpty() ? f(tidStr) : null;
            final Obj obj;

            // Reconstruct the Obj based on its type
            switch (type) {
                case "bool":
                    obj = tid != null ? bool(rs.getBoolean("bool_val"), tid, null) : bool(rs.getBoolean("bool_val"));
                    break;
                case "int":
                    obj = tid != null ? jnt(rs.getLong("int_val"), tid, null) : jnt(rs.getLong("int_val"));
                    break;
                case "real":
                    obj = tid != null ? real(rs.getDouble("real_val"), tid, null) : real(rs.getDouble("real_val"));
                    break;
                case "str":
                    obj = tid != null ? str(rs.getString("str_val"), tid, null) : str(rs.getString("str_val"));
                    break;
                case "complex": {
                    // a complex value is evaluated when first touched (Space.IdObj#lazy): its text is taken now, as the
                    // row moves on, and evaluated by the first reader of the value
                    final String json = rs.getString("complex_val");
                    results.add(Space.IdObj.lazy(furi, () -> SERIALIZER.read(json)));
                    continue;
                }
                default:
                    throw new SQLException("Unknown type: " + type);
            }

            results.add(Space.IdObj.of(furi, obj));
        }
        return results;
    }

    @Override
    public int delete(final Connection conn, final fURI furi) throws SQLException {
        final String sql = "DELETE FROM " + TABLE_NAME + " WHERE furi = ?;";
        try (final PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, furi.toString());
            return stmt.executeUpdate();
        }
    }

    @Override
    public String version() {
        return "2.0-typed";
    }
}
