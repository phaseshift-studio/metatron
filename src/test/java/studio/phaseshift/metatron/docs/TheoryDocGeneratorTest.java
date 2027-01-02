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

package studio.phaseshift.metatron.docs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

class TheoryDocGeneratorTest extends AbstractMetatronTest {
    @ParameterizedTest
    @CsvSource(value = {
            "add_monoid % 'monoid.html?type=%2Fm%2Fint&amp;form=add_monoid#instances'",
            "mul_monoid % 'monoid.html?type=%2Fm%2Fint&amp;form=mul_monoid#instances'"
    }, delimiter = '%')
    void instanceLink(final String form, final String expected) {
        assertEquals(expected, TheoryDocGenerator.instanceHref(f("/m/theory/monoid_theory"), f("/m/int"), form));
    }

    @Test
    void registeredTheories(final @TempDir Path output) throws IOException {
        InstSetDocGenerator.documented(List.of("/m"));
        InstSetDocGenerator.initSerializers();
        try {
            final InstSet m = (InstSet) Machine.read(f("/m"));
            final TheoryDocGenerator docs = new TheoryDocGenerator(m.types().stream()
                    .filter(t -> t.vid() != null).toList(), Set.of("/m"));
            docs.write(output, "..");
            final String index = Files.readString(output.resolve("index.html"));
            final String overview = docs.overview();
            for (final var type : m.types()) {
                if (type.vid() == null || !type.vid().toString().startsWith("/m/theory/")) continue;
                final String name = TheoryDocGenerator.file(type.vid());
                assertNotEquals(-1, index.indexOf("href=\"" + name + "\""), name);
                assertNotEquals(-1, overview.indexOf("href=\"../theory/" + name + "\""), name);
                assertNotEquals(0L, Files.size(output.resolve(name)));
            }
            final String monoid = Files.readString(output.resolve("monoid.html"));
            for (final String text : List.of("id=\"magmadic\"", "inherited from <a href=\"magma.html\"", "id=\"unit\"",
                    "op(id)", "verify() → true", "verify() → false", "../theory/index.html", "data-form=\"mul_monoid\""))
                assertNotEquals(-1, monoid.indexOf(text), text);
            final String action = Files.readString(output.resolve("right_monoid_action.html"));
            assertNotEquals(-1, action.indexOf("x · e = x, where e is the scalar identity"));
            final String graph = Files.readString(output.resolve("directed_graph.html"));
            for (final String text : List.of("id=\"incidence\"", "id=\"directed_incidence\"", "sorts and sample variables", "$outV"))
                assertNotEquals(-1, graph.indexOf(text), text);
            assertNotEquals(-1, Files.readString(output.resolve("poset.html")).indexOf("order (optional)"));
            assertNotEquals(-1, Files.readString(output.resolve("ring.html")).indexOf("commutative_group.html"));
            assertNotEquals(-1, Files.readString(output.resolve("laws.html")).indexOf("group.html#monoidic"));
            assertNotEquals(-1, Files.readString(output.resolve("types.html")).indexOf("form=add_monoid#instances"));
        } finally {
            InstSetDocGenerator.documented(List.of());
        }
    }
}
