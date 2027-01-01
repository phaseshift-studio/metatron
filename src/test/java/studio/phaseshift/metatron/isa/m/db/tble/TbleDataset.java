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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

/** One record per line. Only the verified source survives a run. Each peer owns a disjoint range of input lines. */
final class TbleDataset {
    private final String source;
    private final String sha256;
    private final int rows;

    TbleDataset(final String source, final String sha256, final int rows) {
        this.source = source;
        this.sha256 = sha256;
        this.rows = rows;
    }

    Path cached(final Path directory) throws Exception {
        Files.createDirectories(directory);
        final Path file = directory.resolve(f(source).name());
        if (Files.exists(file)) {
            verify(file);
            return file;
        }
        final Path temporary = Files.createTempFile(directory, "download-", ".part");
        try {
            Machine.evaluate("fsspace::[pattern=>cache:#,q=>[mimeq::[=>]],route=>[cache:=><" + directory.toAbsolutePath() + ">]]@::mem/space/cache");
            try {
                final Obj fetched = Machine.evaluate("*<" + source + "?mimeq=text/plain>.to(<cache:" + temporary.getFileName() + "?mimeq=text/plain>).count()");
                if (!jnt(1).equals(fetched))
                    throw new IOException("Cannot fetch " + source + ": " + "%.160s".formatted(fetched));
            } finally {
                Machine.current().memory().removeSpace(f("::mem/space/cache"));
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

    private static final String FS = "fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@";
    private static final String DATA = "::mem/space/data";

    private static String importModule(final fURI schema) {
        return "import(<fs:lib/phaseshift/" + schema.name() + "/" + schema.name() + ".instset.mtron>," + schema.name() + ")";
    }

    private static String mount(final SqliteDatabaseConfig db, final fURI schema) {
        return "tblespace::[pattern=></data/#>,host=><" + db.getJdbcHost()
                + ">,driver=><" + db.getDriverClass() + ">,q=>[incrq::[=>]],schema=>[location=>" + schema
                + "],route=>[</data>=><>]]@" + DATA;
    }

    SqliteDatabaseConfig[] load(final Path file, final Path directory, final fURI type) throws Exception {
        return load(file, directory, type, false);
    }

    SqliteDatabaseConfig[] load(final Path file, final Path directory, final fURI type, final boolean sample) throws Exception {
        InstSet.importInstSet(f("/m/db/tble"));
        ObjmtronSerializer.eval(FS + "::mem/space/fs");
        final fURI schema = type.retract(1);
        final Obj imported = Machine.evaluate(importModule(schema) + ".count()");
        assertEquals(jnt(1), imported, imported::toString);
        final fURI collection = f("/data").extend(type.name());
        final SqliteDatabaseConfig[] databases = new SqliteDatabaseConfig[3];
        try (final BufferedReader input = Files.newBufferedReader(file)) {
            int id = 0;
            for (int i = 0; i < databases.length; i++) {
                final SqliteDatabaseConfig db = new SqliteDatabaseConfig(directory.resolve("peer-" + i + ".db").toString());
                databases[i] = db;
                final Obj opened = Machine.evaluate(mount(db, schema));
                final tbleSpace space = assertInstanceOf(tbleSpace.class, opened, opened::toString);
                try {
                    assertEquals(type, Machine.read(collection.addQ("typeq")).vid());
                    space.sjvm().setAutoCommit(false);
                    final int boundary = (i + 1) * rows / databases.length;
                    final int end = sample ? Math.min(id + 1, boundary) : boundary;
                    while (id < end) {
                        final int size = Math.min(250, end - id);
                        final StringBuilder batch = new StringBuilder();
                        for (int j = 0; j < size; j++) {
                            final String line = input.readLine();
                            assertNotNull(line, "Missing record " + (id + j + 1));
                            batch.append(line).append('\n');
                        }
                        Machine.write("dataset/input", str(batch.toString()));
                        final Obj result = Machine.evaluate("*dataset/input." + schema + "/inst/load()");
                        assertEquals(jnt(size), result, () -> "Loading " + type + " returned " + result);
                        id += size;
                        if (!sample && (id % 5000 == 0 || id == end))
                            System.out.printf("Loaded %,d of %,d rows, partition %d%n", id, rows, i + 1);
                    }
                    while (id < boundary) {
                        assertNotNull(input.readLine(), "Missing record " + (id + 1));
                        id++;
                    }
                    space.sjvm().commit();
                    assertEquals(type, Machine.read(collection.extend("1").addQ("typeq")).vid());
                } finally {
                    Machine.current().memory().removeSpace(f(DATA));
                    space.close();
                }
            }
            assertNull(input.readLine(), "More than " + rows + " records");
        } finally {
            Machine.current().memory().removeSpace(f("::mem/space/fs"));
        }
        return databases;
    }

    static void query(final SqliteDatabaseConfig[] databases, final fURI type, final Path directory, final Runnable queries) throws Exception {
        final fURI schema = type.retract(1);
        final Path boot = directory.resolve("peer.boot.mtron");
        Files.writeString(boot, Files.readString(Path.of("boot/space/tble/peer.boot.mtron"))
                + "\n" + FS + "~::mem/space/fs;\n" + importModule(schema) + ";\n");
        ObjmtronSerializer.eval("import(/m/math)");
        try (final PeerCluster peers = PeerCluster.build(databases.length).wsServers().prefixes(f("//1"), f("//2"), f("//3"))
                .bootAll(boot.toString()).interconnect().create()) {
            for (int i = 0; i < databases.length; i++) {
                final Obj mounted = peers.script(i + 1, mount(databases[i], schema) + ".count()");
                assertEquals(List.of(jnt(1)), mounted.stream().toList(), "Mount on peer " + (i + 1));
                final Obj declaration = peers.script(i + 1, "*</data/" + type.name() + "?typeq>");
                assertEquals(List.of(type), declaration.stream().map(Obj::vid).toList(), "Schema on peer " + (i + 1));
            }
            queries.run();
        } finally {
            for (int i = 1; i <= databases.length; i++)
                Machine.current().network().unregisterPrefix(f("//" + i));
        }
    }
}
