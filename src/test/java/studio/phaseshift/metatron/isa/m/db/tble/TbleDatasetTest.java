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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class TbleDatasetTest extends AbstractMetatronTest {

    @Test
    void cacheAndPartitionVerifiedSource(@TempDir final Path directory) throws Exception {
        final Path source = Files.writeString(directory.resolve("words.txt"), "one\ntwo\nthree\nfour\nfive\n");
        Machine.evaluate("fsspace::[pattern=>source:#,q=>[mimeq::[=>]],route=>[source:=><" + directory + ">]]@::mem/space/source");
        final TbleDataset words = new TbleDataset("source:words.txt",
                "bd730ce8302e79285f8badd523321160eee75d1023990d6a4f9f703cae7ef184", 5);
        final Path cache = directory.resolve("cache");
        final Path copy = words.cached(cache);
        Files.delete(source);

        assertEquals(copy, words.cached(cache));
        final List<String> expected = List.of("one", "two", "three", "four", "five");
        assertEquals(expected, Files.readAllLines(copy));
        final Path lines = directory.resolve("locations.txt");
        Files.write(lines, expected.stream().map(word ->
                "{\"place_id\":42,\"display_name\":\"" + word + " City\",\"address\":{}}").toList());
        final SqliteDatabaseConfig[] databases = words.load(lines, directory, f("/phaseshift/location/place"));
        assertEquals(3, databases.length);
        TbleDataset.query(databases, f("/phaseshift/location/place"), directory, () ->
                checkCodeParseApply(LOG, "*//{1,2,3}/data/place/+.count()", "5"));
        final List<List<String>> partitions = List.of(List.of("one"), List.of("two", "three"), List.of("four", "five"));

        for (int i = 0; i < databases.length; i++) {
            int id = 0;
            try (final var connection = databases[i].getConnection();
                 final var query = connection.createStatement();
                 final var result = query.executeQuery("SELECT id, display_name FROM place ORDER BY id")) {
                final List<String> values = new ArrayList<>();
                while (result.next()) {
                    assertEquals(++id, result.getInt(1));
                    values.add(result.getString(2));
                }
                assertEquals(partitions.get(i).stream().map(word -> word + " City").toList(), values);
            }
        }
        // Reopen without schema=>... to read back the type derived from the table and its stored records.
        final var catalog = assertInstanceOf(tbleSpace.class, Machine.evaluate(
                "tblespace::[pattern=>catalog:#,host=><" + databases[0].getJdbcHost()
                        + ">,driver=><org.sqlite.JDBC>,route=>[catalog:=><>]]@::mem/space/catalog"));
        try {
            final var inferred = Machine.read("catalog:place?typeq").asType();
            assertEquals(f("catalog:place"), inferred.vid());
            assertEquals(INT_TID, inferred.isPredicateObj().asRec().at(uri("place_id")).asType().tid().basePath());
            checkCodeParseApply(LOG, "*catalog:place/1/display_name", "'one City'");
        } finally {
            Machine.current().memory().removeSpace(f("::mem/space/catalog"));
            catalog.close();
        }
        Files.writeString(copy, "incomplete");
        assertThrows(IOException.class, () -> words.cached(cache));
        assertEquals("incomplete", Files.readString(copy));
        Files.move(copy, source);
        assertThrows(IOException.class, () -> words.cached(cache));
        try (final var files = Files.list(cache)) {
            assertEquals(List.of(), files.toList());
        }
    }
}
