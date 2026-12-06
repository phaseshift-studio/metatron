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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * The menu in Ring Theoretic Distributed Structures. Subclasses choose how the two peers are reached.
 */
public abstract class AbstractDistributedStructuresTest extends AbstractMetatronTest {

    private static PeerCluster cluster;

    protected static void startPeers(final PeerCluster.Builder peers) {
        cluster = peers.prefixes(f("//east"), f("//west")).create();
        cluster.script(1, "/n/m/0 -> [0,1,2,3]", "/n/m/1 -> [4,5,6,7]");
        cluster.script(2, "/n/m -> [[0,1,2,3],[4,5,6,7]]");
    }

    @AfterAll
    static void stopPeers() {
        if (null != cluster)
            cluster.close();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "</a/b/d> + </a/c/d>                 % </a/{b,c}/d>",
            "</a/b> + </c/d>                     % </{a/b,c/d}>",
            "</a/{b,c}/d> + {-1}</a/c/d>         % </a/b/d>",
    })
    void test_A_prefix_suffix_compression(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    // East stores each row separately. West stores the entire matrix at /n/m.
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*<//east/n/m/0/3> % *<//west/n/m/0/3> % 3",
            "*<//east/n/m/1/0> % *<//west/n/m/1/0> % 4",
            "*<//east/n/m/+/0> % *<//west/n/m/+/0> % {0,4}",
            "*<//east/n/m/+/4> % *<//west/n/m/+/4> % noobj",
    })
    void test_B_layout_invariant_views(final String rows, final String nested, final String expected) {
        checkCodeParseApply(LOG, rows, expected);
        checkCodeParseApply(LOG, nested, expected);
    }
}
