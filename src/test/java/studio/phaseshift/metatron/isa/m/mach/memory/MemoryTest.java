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

package studio.phaseshift.metatron.isa.m.mach.memory;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * {@link Memory#mostSpecific(Rec, fURI)} — the sort order that makes space selection deterministic.
 * <p>
 * A scheme-less catch-all ({@code #}) matches <em>every</em> address via the {@code #}-path rule, so
 * {@code mostSpecific} must rank it below any pattern that shares the address's scheme. The pinned order is:
 * <ol>
 *   <li>a pattern carrying a scheme outranks one without (so {@code http://#} beats {@code #} for
 *       {@code http://…}, and {@code db:#} beats {@code #} for {@code db:…});</li>
 *   <li>among otherwise-equal patterns, the more concrete path wins ({@code /m/#} beats {@code #});</li>
 *   <li>the catch-all {@code #} is the fallback when nothing else covers the address;</li>
 *   <li>a branched pattern (a machine's space, {@code {::a::+,::a::+/#}}) is as specific as its term that holds the
 *       address, never its whole text.</li>
 * </ol>
 */
public class MemoryTest extends AbstractMetatronTest {

    private static Rec spaces;

    @BeforeAll
    public static void setupSpaces() {
        spaces = rec(
                uri("#"), memSpace.of(f("#"), null),
                uri("http://#"), memSpace.of(f("http://#"), null),
                uri("db:#"), memSpace.of(f("db:#"), null),
                uri("/m/#"), memSpace.of(f("/m/#"), null),
                // a machine's space and the root's: branched patterns, each weighed by the term that holds the address
                uri("a"), memSpace.of(f("{::a::+,::a::+/#}"), null),
                uri("root"), memSpace.of(f("{/#,::,::+,::+/#}"), null));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "http://localhost:8555/index.html % http://#",
            "http://localhost:8555 % http://#",
            "db:users/1 % db:#",
            "/m/inst/plus % /m/#",
            "ftp://example.com/file % #",
            // a branched pattern is as specific as its term that holds the address, never its whole text: the root's /#
            // loses /m/… to /m/# and wins the rest of the data, and a machine's space answers its parts and their data
            "/usr/marko/age % {/#,::,::+,::+/#}",
            "::proc/fail % {/#,::,::+,::+/#}",
            "::a::proc/fail % {::a::+,::a::+/#}",
            "::a::proc % {::a::+,::a::+/#}",
    }, delimiter = '%')
    void testMostSpecific(final String vidStr, final String expectedPattern) {
        final Space space = Memory.mostSpecific(spaces, f(vidStr));
        assertNotNull(space, "mostSpecific(" + vidStr + ") should resolve a space");
        assertEquals(expectedPattern, space.pattern().toString(), "mostSpecific(" + vidStr + ")");
    }

    /**
     * THE MOST SPECIFIC OF TWO PATTERNS THAT HOLD THE ADDRESS IS ONE PATTERN, whichever space was mounted first: each row
     * mounts its two spaces in both orders. A literal is more specific than +, and + than #, position by position
     * from the left, and a pattern that ends is more specific than one that goes on with a #.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // one pattern below the other
            "/a/b   % /a/b    % /a/+     % /a/b",
            "/a/b   % /a/b    % /a/#     % /a/b",
            "/a/b   % /a/#    % /#       % /a/#",
            "/a/b   % /#      % #        % /#",
            "/a/b   % /a/+    % /a/+/#   % /a/+",
            "/a/b   % /a/#    % /a/b/#   % /a/b/#",
            "/a/b   % /a/+    % /a/#     % /a/+",
            "//1/a  % //+/a   % //1/a    % //1/a",
            "//1/a  % //1/+   % //1/#    % //1/+",
            // neither below the other: the leftmost literal decides
            "/a/b/c % /a/+/c  % /a/b/+   % /a/b/+",
            "/a/b   % /a/+    % /+/b     % /a/+",
            "//1/a  % //+/a   % //1/#    % //1/#",
            // a branched pattern weighs as its most specific term that holds the address, not its first
            "/a/x   % {/#,/a/x} % /a/+   % /{#,a/x}",
            // two spaces that hold the address by one term are told apart by their whole patterns
            "/x     % /#      % {/#,::#,::#/#} % /#",
            // the path is weighed before the port: both hold the port-less address, and a/b is more specific than #
            "//h/a/b % //h:8080/a/b % //h/# % //h:8080/a/b",
    }, delimiter = '%')
    void testMostSpecificOfTwo(final String vid, final String first, final String second, final String expected) {
        for (final List<String> order : List.of(List.of(first.strip(), second.strip()), List.of(second.strip(), first.strip()))) {
            final Rec mounted = rec(uri("x"), memSpace.of(f(order.get(0)), null), uri("y"), memSpace.of(f(order.get(1)), null));
            final Space space = Memory.mostSpecific(mounted, f(vid.strip()));
            assertNotNull(space, "mostSpecific(" + vid + ") should resolve a space");
            assertEquals(expected.strip(), space.pattern().toString(), "mostSpecific(" + vid + ") mounted as " + order);
        }
    }
}
