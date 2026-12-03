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

package studio.phaseshift.metatron.isa.m.iot.miot.space;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.SkipRegexTest;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.furi.q.SubQTest;
import studio.phaseshift.metatron.isa.AbstractSpaceTest;
import studio.phaseshift.metatron.isa.SweepTest;
import studio.phaseshift.metatron.isa.m.iot.MoquetteServer;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.iot.iotInstSet.IOT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.iot.miot.miotInstSet.MIOT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@SkipRegexTest(tags = {
        "write",       // Skip write tests
        "read",        // Skip read tests
        "update",      // Skip update tests
        "drop",        // Skip delete tests
        "boundary",    // Skip all boundary value tests
        "type",        // Skip all type preservation tests
        "nested",      // Skip all nested structure tests
        "list",        // Skip all list handling tests
        "special"      // Skip all special value tests
})
public class miotSpaceTest extends AbstractSpaceTest implements SubQTest, SweepTest {

    private static final int PORT = generatePort();

    public miotSpaceTest() {
        super(() -> {
            try {
                return miotSpace.of(rec(
                        uri(QPROC), lst(QCollection.subQ()),
                        uri(HOST), uri("mqtt://127.0.0.1:" + PORT),
                        uri(PATTERN), uri("/t/#"),
                        uri(SERIALIZER), ObjmtronSerializer.single(), // USING MTRON SERIALIZER (JSON SERIALIZER ISN'T ONE-TO-ONE WITH TEST EXPECTATION TYPES)
                        uri(REWRITE), rel(uri("/t"), uri("/t"))), f("/memory/space/t"));
                //space.directWriter().apply(f("#"), noobj());
            } catch (Exception e) {
                throw MTronException.of(e);
            }
        });
        this.sleepBetweenReads = 20;
    }

    @BeforeAll
    public static void setupAll() {
        InstSet.importInstSet(IOT_ISA_TID);
        InstSet.importInstSet(MIOT_ISA_TID);
        AbstractMetatronTest.begin();
        MoquetteServer.run(PORT);
    }

    @AfterAll
    public static void stopAll() {
        MoquetteServer.clear();
        MoquetteServer.stop();
        CommonUtil.sleepThread(1000);
    }

    @Override
    public void testMonoUpdate() {

    }
}
