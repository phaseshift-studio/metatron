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

package studio.phaseshift.metatron.isa.m.db.grph;

import org.apache.tinkerpop.gremlin.process.traversal.dsl.graph.__;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.LOCATION;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.MTRON_ID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.SCHEMA;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE GRAPH BENCHMARK ON JANUSGRAPH ({@link AbstractGrphBenchmarkToolTest}): each dataset is loaded into its own
 * JanusGraph, an in-memory one behind a Gremlin Server in a container ({@link JanusGraphContainer}), so each side's
 * Gremlin crosses the network, and a row's traversal side is bytecode sent to the server, as Java code that holds a
 * remote traversal source runs it.
 * <p>
 * JanusGraph mints its own ids: the loader keeps each element's dataset id as its {@code mid_} property
 * ({@link GraphLoader}), so a row's ids are read through it ({@link #ids}). A Janus edge id is a string, which a
 * script quotes.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class JanusGrphBenchmarkToolTest extends AbstractGrphBenchmarkToolTest {

    private static final JanusGraphContainer MODERN_GRAPH = new JanusGraphContainer();
    private static final JanusGraphContainer GRATEFUL_GRAPH = new JanusGraphContainer();
    private static final Pattern ADDRESS = Pattern.compile("(gd?:)([VE])/(\\d+)");
    private static final Pattern SEED = Pattern.compile("g\\.([VE])\\((\\d+)\\)");
    private static Ids modernIds;
    private static Ids gratefulIds;

    @BeforeAll
    public static void mountGraphs() {
        MODERN_GRAPH.setup();
        GRATEFUL_GRAPH.setup();
        modern = graph(f("g:#"), f("g:"), f("/sys/space/grph/benchmark/g"), GraphLoader.MODERN, MODERN_SCHEMA, MODERN_GRAPH);
        grateful = graph(f("gd:#"), f("gd:"), f("/sys/space/grph/benchmark/gd"), GraphLoader.GRATEFUL, GRATEFUL_SCHEMA,
                         GRATEFUL_GRAPH);
        modernIds = Ids.of(modern);
        gratefulIds = Ids.of(grateful);
    }

    private static grphSpace graph(final fURI pattern, final fURI route, final fURI vid, final fURI dataset,
                                   final fURI schema, final JanusGraphContainer janus) {
        return grphSpace.of(rec(uri(PATTERN), uri(pattern),
                uri(HOST), uri(f("//" + janus.getHost() + ":" + janus.getPort())),
                uri(CONFIG), rec(uri(grphSpace.DATASET), uri(dataset)),
                uri(SCHEMA), rec(uri(LOCATION), uri(schema)),
                uri(ROUTE), rec(uri(route), uri(""))), vid);
    }

    @AfterAll
    public static void unmountGraphs() {
        report("JanusGraph over the network");
        Machine.current().memory().removeSpace(modern.vid());
        Machine.current().memory().removeSpace(grateful.vid());
        MODERN_GRAPH.teardown();
        GRATEFUL_GRAPH.teardown();
    }

    /**
     * An address names the element by the id JanusGraph gave it ({@code g:V/1} is {@code g:V/4232}), and a script's
     * seed by that id as a script writes it ({@code g.E(7)} is {@code g.E('1l0-39k-1lh-3bc')}).
     */
    @Override
    protected String ids(final grphSpace graph, final String text) {
        final Ids ids = graph == modern ? modernIds : gratefulIds;
        final String addresses = ADDRESS.matcher(text).replaceAll(address -> Matcher.quoteReplacement(
                address.group(1) + address.group(2) + "/" + ids.id(address.group(2), address.group(3))));
        return SEED.matcher(addresses).replaceAll(seed -> Matcher.quoteReplacement(
                "g." + seed.group(1) + "(" + grphSpace.gremlinId(ids.id(seed.group(1), seed.group(2))) + ")"));
    }

    /**
     * A graph's ids by the dataset's: each vertex's and each edge's {@code mid_} to the id JanusGraph gave it.
     */
    private record Ids(Map<String, String> vertices, Map<String, String> edges) {

        static Ids of(final grphSpace graph) {
            return new Ids(minted(graph.sjvm().V().project("mid", "id").by(__.values(MTRON_ID)).by(__.id()).toList()),
                    minted(graph.sjvm().E().project("mid", "id").by(__.values(MTRON_ID)).by(__.id()).toList()));
        }

        private static Map<String, String> minted(final List<Map<String, Object>> rows) {
            return rows.stream().collect(Collectors.toMap(row -> row.get("mid").toString(), row -> row.get("id").toString()));
        }

        String id(final String kind, final String loaded) {
            return Optional.ofNullable(("V".equals(kind) ? this.vertices : this.edges).get(loaded))
                    .orElseThrow(() -> MTronException.of("no %s was loaded with id %s", "V".equals(kind) ? "vertex" : "edge", loaded));
        }
    }
}
