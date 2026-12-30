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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Key each occurrence by its starting byte. Only the workers parse the JSON. */
final class LocationBatches implements AutoCloseable {
    enum Plan {
        ROUTED("to"), OWNED("to"), PAGE("sum?<=#{0,1000}().to"), SUM("sum().to?<=#{*}");

        final String write;

        Plan(final String write) {
            this.write = write;
        }
    }

    private final List<String> programs = new ArrayList<>();
    private final Path directory;

    LocationBatches(final Path source, final Plan plan) throws IOException {
        final boolean owned = plan == Plan.OWNED;
        this.directory = Files.createTempDirectory(Path.of("target"), "locations-");
        try {
            final List<List<String>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            final List<Map.Entry<fURI, Long>> places = Space.Helper.weighted(uri("//{1,2,3}/data/g"));
            final byte[] data = Files.readAllBytes(source);
            int count = 0;
            for (int start = 0; start < data.length;) {
                int end = start;
                while (end < data.length && data[end] != '\n') end++;
                final String line = new String(data, start, end - start, UTF_8);
                if (!line.isBlank()) {
                    final fURI owner = owned ? Space.Helper.hash(Integer.toString(start), places) : places.getFirst().getKey();
                    rows.get(Integer.parseInt(owner.host()) - 1).add("{\"" + start + "\":" + line + "}");
                    count++;
                }
                start = end + 1;
            }
            // This bounds the staged input per round across workers. Instruction domains apply inside a round.
            final int size = Integer.parseInt(System.getProperty("locations.batch", "3000"));
            if (size < 1) throw new IllegalArgumentException("locations.batch must be positive");
            final int rounds = Math.ceilDiv(count, size);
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
                        + "rng().apply().as(rec::T).-<." + plan.write + "(" + destination + ");)");
            }
        } catch (final IOException | RuntimeException failure) {
            this.close();
            throw failure;
        }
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
