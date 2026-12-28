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

import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/** One record per line. Only the verified source survives a run. Each peer owns a disjoint range of row ids. */
record TbleDataset(URI source, String sha256, int rows, String createTable, String insert, BindRow bind) {

    @FunctionalInterface
    interface BindRow {
        void accept(PreparedStatement statement, int id, String line) throws SQLException;
    }

    Path cached(final Path directory) throws Exception {
        Files.createDirectories(directory);
        final Path file = directory.resolve(Path.of(source.getPath()).getFileName());
        if (Files.exists(file)) {
            verify(file);
            return file;
        }
        final Path temporary = Files.createTempFile(directory, "download-", ".part");
        try {
            final URLConnection connection = source.toURL().openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(60000);
            try (final InputStream input = connection.getInputStream()) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            verify(temporary);
            return Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void verify(final Path path) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (final InputStream input = Files.newInputStream(path)) {
            final byte[] buffer = new byte[65536];
            for (int n; (n = input.read(buffer)) != -1;)
                digest.update(buffer, 0, n);
        }
        if (!sha256.equals(HexFormat.of().formatHex(digest.digest())))
            throw new IOException("Unexpected SHA-256 for " + path + ". Check the source or remove the corrupt copy.");
    }

    SqliteDatabaseConfig[] load(final Path file, final Path directory) throws Exception {
        final SqliteDatabaseConfig[] databases = new SqliteDatabaseConfig[3];
        try (final BufferedReader input = Files.newBufferedReader(file)) {
            for (int i = 0; i < databases.length; i++) {
                databases[i] = new SqliteDatabaseConfig(directory.resolve("peer-" + i + ".db").toString());
                load(databases[i], input, i * rows / databases.length, (i + 1) * rows / databases.length);
            }
            assertNull(input.readLine(), "More than " + rows + " records");
        }
        return databases;
    }

    void query(final Path file, final Path directory, final Runnable queries) throws Exception {
        final SqliteDatabaseConfig[] databases = load(file, directory);
        ObjmtronSerializer.eval("import(/m/math)");
        try (final PeerCluster peers = PeerCluster.build(databases.length).wsServers().prefixes(f("//1"), f("//2"), f("//3"))
                .bootAll("boot/space/tble/peer.boot.mtron").interconnect().create()) {
            for (int i = 0; i < databases.length; i++) {
                final SqliteDatabaseConfig db = databases[i];
                final String mount = "tblespace::[pattern=></data/#>,host=><" + db.getJdbcHost()
                        + ">,driver=><" + db.getDriverClass() + ">,route=>[</data>=><>]]@::mem/space/data";
                final var mounted = peers.script(i + 1, mount + ".count()");
                assertEquals(List.of(jnt(1)), mounted.stream().toList(), "Mount on peer " + (i + 1));
            }
            queries.run();
        } finally {
            for (int i = 1; i <= databases.length; i++)
                Machine.current().network().unregisterPrefix(f("//" + i));
        }
    }

    private void load(final SqliteDatabaseConfig database, final BufferedReader input, final int start, final int end) throws Exception {
        try (final Connection connection = database.getConnection(); final Statement schema = connection.createStatement()) {
            connection.setAutoCommit(false);
            schema.execute(createTable);
            try (final PreparedStatement statement = connection.prepareStatement(insert)) {
                for (int id = start + 1; id <= end; id++) {
                    final String line = input.readLine();
                    assertNotNull(line, "Missing record " + id);
                    bind.accept(statement, id, line);
                    statement.addBatch();
                    if (id % 1000 == 0 || id == end)
                        statement.executeBatch();
                }
            }
            connection.commit();
        }
    }
}
