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

package studio.phaseshift.metatron.experiment.location;

import com.google.common.hash.Hashing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Key each occurrence by its starting byte. Only the workers parse the JSON. */
final class LocationBatches implements AutoCloseable {
    private final List<String> programs = new ArrayList<>();
    private final Path directory;

    LocationBatches(final Path source, final boolean owned) throws IOException {
        this.directory = Files.createTempDirectory(Path.of("target"), "locations-");
        try {
            final List<List<String>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            final byte[] data = Files.readAllBytes(source);
            int count = 0;
            for (int start = 0; start < data.length;) {
                int end = start;
                while (end < data.length && data[end] != '\n') end++;
                final String line = new String(data, start, end - start, UTF_8);
                if (!line.isBlank()) {
                    rows.get(owned ? owner(start) : 0).add("{\"" + start + "\":" + line + "}");
                    count++;
                }
                start = end + 1;
            }
            final int rounds = Math.ceilDiv(count, 3000);
            for (int round = 0; round < rounds; round++) {
                final List<String> reads = new ArrayList<>();
                for (int worker = 0; worker < (owned ? 3 : 1); worker++) {
                    final List<String> lines = rows.get(worker);
                    final Path file = this.directory.resolve(round + "-" + worker + ".jsonld");
                    Files.write(file, lines.subList(round * lines.size() / rounds, (round + 1) * lines.size() / rounds), UTF_8);
                    reads.add(owned ? (worker + 1) + "=>from(<fs:" + file + ">)" : "*<fs:" + file + "?partq=3>");
                }
                final String input = owned ? "[" + String.join(",", reads) + "]" : reads.getFirst();
                final String destination = owned ? "<//local/data/g/>" : "/data/g/";
                this.programs.add(input + ".-<.timeout(second::360.0).partition(<//${dom()}> => _ => "
                        + "rng().apply().as(rec::T).-<.to(" + destination + ");)");
            }
        } catch (final IOException | RuntimeException failure) {
            this.close();
            throw failure;
        }
    }

    // Equal weights in hash(<//{1,2,3}/data/g>) make the largest 53-bit sample the winner.
    private static int owner(final int offset) {
        int winner = 0;
        long best = -1;
        for (int i = 0; i < 3; i++) {
            final long score = Hashing.murmur3_128().hashString(offset + "//" + (i + 1), UTF_8).asLong() >>> 11;
            if (score > best) {
                best = score;
                winner = i;
            }
        }
        return winner;
    }

    List<String> programs() {
        return this.programs;
    }

    @Override
    public void close() throws IOException {
        try (final var paths = Files.list(this.directory)) {
            for (final Path file : paths.toList()) Files.delete(file);
        }
        Files.delete(this.directory);
    }
}
