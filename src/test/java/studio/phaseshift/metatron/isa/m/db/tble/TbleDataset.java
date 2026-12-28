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
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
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
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;

/** One record per line. Only the verified source survives a run. Each peer owns a disjoint range of row ids. */
final class TbleDataset {
    private final URI source;
    private final String sha256;
    private final int rows;

    TbleDataset(final URI source, final String sha256, final int rows) {
        this.source = source;
        this.sha256 = sha256;
        this.rows = rows;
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

    private static final String FS = "fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@";
    private static final String DATA = "::mem/space/data";

    private static String mount(final SqliteDatabaseConfig db, final fURI schema) {
        return "tblespace::[pattern=></data/#>,host=><" + db.getJdbcHost()
                + ">,driver=><" + db.getDriverClass() + ">,schema=>" + schema
                + ",route=>[</data>=><>]]@" + DATA;
    }

    SqliteDatabaseConfig[] load(final Path file, final Path directory, final fURI type, final Function<String, Rec> decode) throws Exception {
        InstSet.importInstSet(f("/m/db/tble"));
        ObjmtronSerializer.eval(FS + "::mem/space/fs");
        final fURI schema = type.retract(1);
        InstSet.importInstSet(f("fs:boot/space/tble/" + schema.name() + ".instset.mtron"));
        final fURI collection = f("/data").extend(type.name());
        final SqliteDatabaseConfig[] databases = new SqliteDatabaseConfig[3];
        try (final BufferedReader input = Files.newBufferedReader(file)) {
            int id = 0;
            for (int i = 0; i < databases.length; i++) {
                final SqliteDatabaseConfig db = new SqliteDatabaseConfig(directory.resolve("peer-" + i + ".db").toString());
                databases[i] = db;
                final tbleSpace space = (tbleSpace) ObjmtronSerializer.parse(mount(db, schema)).apply();
                try {
                    assertEquals(type, Machine.read(collection.addQ("typeq")).vid());
                    space.sjvm().setAutoCommit(false);
                    while (id < (i + 1) * rows / databases.length) {
                        final String line = input.readLine();
                        assertNotNull(line, "Missing record " + (id + 1));
                        final Obj result = Machine.write(collection.extend(Integer.toString(++id)), decode.apply(line));
                        if (result.isFail())
                            throw new IOException("Record " + id + " failed: " + result);
                    }
                    space.sjvm().commit();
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

    void query(final SqliteDatabaseConfig[] databases, final fURI type, final Path directory, final Runnable queries) throws Exception {
        final fURI schema = type.retract(1);
        final Path boot = directory.resolve("peer.boot.mtron");
        Files.writeString(boot, Files.readString(Path.of("boot/space/tble/peer.boot.mtron"))
                + "\n" + FS + "~::mem/space/fs;\nimport(*<fs:boot/space/tble/" + schema.name() + ".instset.mtron>);\n");
        ObjmtronSerializer.eval("import(/m/math)");
        try (final PeerCluster peers = PeerCluster.build(databases.length).wsServers().prefixes(f("//1"), f("//2"), f("//3"))
                .bootAll(boot.toString()).interconnect().create()) {
            for (int i = 0; i < databases.length; i++) {
                final Obj mounted = peers.script(i + 1, mount(databases[i], schema) + ".count()");
                assertEquals(List.of(jnt(1)), mounted.stream().toList(), "Mount on peer " + (i + 1));
                final Obj declaration = peers.script(i + 1, "*</data/" + type.name() + "?typeq>.vid()");
                assertEquals(List.of(type), declaration.stream().map(Obj::uriValue).toList(), "Schema on peer " + (i + 1));
            }
            queries.run();
        } finally {
            for (int i = 1; i <= databases.length; i++)
                Machine.current().network().unregisterPrefix(f("//" + i));
        }
    }
}
