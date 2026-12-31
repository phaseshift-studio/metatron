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
import studio.phaseshift.metatron.util.MTronException;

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
        ROUTED("to"), OWNED("to"), OWNED_TYPED("to"),
        // A split rec emits one-entry recs. A branch distributes a bag by key when its members are rels.
        REL("as(rel::T).to?<=#{0,1000}"),
        PAGE("sum?<=#{0,1000}().to"), SUM("sum().to?<=#{*}");

        boolean owned() {
            return this == OWNED || this == OWNED_TYPED;
        }

        final String write;

        Plan(final String write) {
            this.write = write;
        }
    }

    private final List<String> programs = new ArrayList<>();
    private final Path directory;

    LocationBatches(final Path source, final Plan plan) throws IOException {
        final boolean owned = plan.owned();
        final String convert = plan == Plan.OWNED_TYPED ? "as?rec<=json(rec::T)" : "as(rec::T)";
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
            if (size < 1) throw MTronException.of("locations.batch must be positive");
            final int rounds = Math.ceilDiv(count, size);
            for (int round = 0; round < rounds; round++) {
                final List<String> reads = new ArrayList<>();
                int preceding = 0;
                for (int worker = 0; worker < (owned ? 3 : 1); worker++) {
                    final List<String> lines = rows.get(worker);
                    final Path file = this.directory.resolve(round + "-" + worker + ".jsonld");
                    final int start = boundary(round, rounds, preceding, lines.size());
                    final int end = boundary(round + 1, rounds, preceding, lines.size());
                    Files.write(file, lines.subList(start, end), UTF_8);
                    preceding += lines.size();
                    reads.add(owned ? (worker + 1) + "=>from(<fs:" + file + ">)" : "*<fs:" + file + "?partq=3>");
                }
                final String input = owned ? "[" + String.join(",", reads) + "]" : reads.getFirst();
                final String destination = owned ? "<//local/data/g/>" : "/data/g/";
                this.programs.add(input + ".-<.timeout(second::360.0).partition(<//${dom()}> => _ => "
                        + "rng().apply()." + convert + ".-<." + plan.write + "(" + destination + ");)");
            }
        } catch (final IOException | RuntimeException failure) {
            this.close();
            throw failure;
        }
    }

    /** Distribute each worker’s remainder across consecutive rounds, continuing where the previous worker stopped. */
    static int boundary(final int round, final int rounds, final int preceding, final int rows) {
        final int first = preceding % rounds;
        final int extra = rows % rounds;
        final int beforeWrap = Math.min(extra, Math.max(0, round - first));
        final int afterWrap = Math.min(round, Math.max(0, extra - (rounds - first)));
        return round * (rows / rounds) + beforeWrap + afterWrap;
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
