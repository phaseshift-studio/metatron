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

package studio.phaseshift.metatron.isa.m.mach.network;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.InstSet.JREService;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** Inspect a test peer's memspace. The result maps each stored key matching the pattern to its stored value. */
@JREService(vid = "/test/layout")
public class layoutInstSet extends AbstractInstSet {

    private static final fURI ISA = f("/test/layout");

    public layoutInstSet() {
        super(mutableMap(uri(PATTERN), uri(ISA.extend(ALL))), INSTSET_TID, ISA);
    }

    /**
     * Each pattern in the CSV layout maps to one expected record of raw entries per peer, in cluster order.
     * For example, {@code [</data/+>=>[[/data/a=>7],[=>]]]} requires a single entry on peer 0 and none on peer 1.
     */
    public static void checkLayout(final PeerCluster cluster, final String layout) {
        final Rec patterns = Machine.parse(layout).asRec();
        if (patterns.jvm().isEmpty())
            throw MTronException.of("expected at least one layout pattern");
        patterns.jvm().forEach((pattern, records) -> {
            final List<Obj> expected = records.lstValue();
            assertEquals(cluster.nodes().size(), expected.size(), "expected one layout per peer for " + pattern);
            final Obj probe = Machine.parse("<" + pattern.uriValue() + ">.stored()");
            assertAll("layout for " + pattern, IntStream.range(0, expected.size()).mapToObj(i -> () -> {
                final Obj actual = cluster.node(i + 1).eval(probe);
                assertEquals(expected.get(i).asRec(), actual, "stored entries at //" + i + pattern.uriValue());
            }));
        });
    }

    @Override
    public void setup() {
        this.jvm().put(uri(INST), lst(instC(ISA.extend("inst/stored").dom(URI_TID).rng(REC_TID), lst(), (lhs, inst) -> {
            final fURI pattern = lhs.uriValue();
            if (pattern.hasHost())
                throw MTronException.of("stored requires a peer-local pattern: %s", pattern);
            final Space space = Machine.current().memory().findSpace(pattern);
            // Other space types can project fields or traversal results from their direct readers.
            if (null == space || space.getClass() != memSpace.class)
                throw MTronException.of("stored requires a memspace for %s", pattern);
            final Rec entries = rec();
            space.directReader().apply(pattern).forEachRemaining(entry -> {
                if (!entry.obj().isNoObj())
                    entries.jvm().put(uri(entry.furi()), entry.obj());
            });
            return entries;
        })));
        super.setup();
    }
}
