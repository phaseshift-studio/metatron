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

package studio.phaseshift.metatron.furi.q;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.TestCategory;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_SUB_TID;
import static studio.phaseshift.metatron.furi.q.QCollection.SUBQ_TID;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated
public interface SubQTest extends QProcTest {

    @TestCategory.Write
    @TestCategory.Read
    @TestCategory.Concurrent
    @ParameterizedTest(name = "[{index}] String: {0}")
    @CsvSource(value = {
            "$$/xyz?subq     ->sub::[code=>>>1.to($$/abc)]             % $$/xyz -> 32            % *$$/abc.eq(32)",
            "$$/xyz?subq     ->sub::[code=>>>1.plus(10).to($$/abc)]    % $$/xyz -> 12            % *$$/abc.eq(22)",
            "$$/xyz/a?subq   ->sub::[code=>>>0.to($$/abc)]             % $$/xyz/a -> 12          % *$$/abc.eq($$/xyz/a)",
            "$$/xyz/#?subq   ->sub::[code=>>>0.to($$/abc)]             % $$/xyz/a -> 12          % *$$/abc.eq($$/xyz/a)",
            //   "$$/xyz/+/+?subq ->sub::[code=>>>0.to($$/abc)]             % $$/xyz/a -> 12          % *$$/abc.else(true)",
            "$$/xyz/+/+?subq ->sub::[code=>>>1.to($$/abc)]             % $$/xyz/a/b -> 12        % *$$/abc.eq(12)",
            // A BRANCH URI IS n URIS (Marko, 2026-11-13): each term passes the q-procs on its own, so a branched write
            // reaches the subscription on its term, and a branched subscription registers on every term
            "$$/xyz/a?subq   ->sub::[code=>>>0.to($$/abc)]             % $$/xyz/{a,b} -> 12      % *$$/abc.eq($$/xyz/a)",
            "$$/xyz/{a,b}?subq ->sub::[code=>>>1.to($$/abc)]           % $$/xyz/b -> 12          % *$$/abc.eq(12)"
    }, delimiter = '%')
    default void testSubQ(String subscription, String writing, String expecting) {
        this.attachQ(SUBQ_TID);
        final Obj sub = ObjmtronSerializer.parse(make(subscription)).apply();
        assertEquals(SUBQ_SUB_TID, sub.tid());
        final Obj writeObj = ObjmtronSerializer.parse(make(writing)).apply();
        assertNotEquals(sub, writeObj);
        CommonUtil.sleepThread(500);
        final Obj result = ObjmtronSerializer.parse(make(expecting)).apply();
        assertFalse(result.isNoObj(), "subscription code didn't fire (or didn't fire in time)");
        assertTrue(result.isBool(), "expected a boolean value from checking message result");
        assertTrue(result.boolValue());
        //Machine.write(subscription, noobj());
    }

    /**
     * AN UNSUBSCRIBE THAT NAMES A SUBSCRIPTION REMOVES THAT ONE (Marko, 2026-12-03): {@code ?subq=<vid>} names a
     * sub::T by its vid, so a subscriber leaving takes nobody else's at the same address with it; a bare {@code ?subq}
     * still removes every subscription whose target the address matches.
     */
    @TestCategory.Write
    @Test
    default void testSubQUnsubscribesOneByName() throws InterruptedException {
        this.attachQ(SUBQ_TID);
        final fURI address = f(make("$$/xyz/named"));
        final CountDownLatch heard = new CountDownLatch(1);
        for (final String name : List.of("kept", "named"))
            Machine.write(address.addQ(SUBQ), rec(mutableMap(uri(TARGET), uri(address),
                    uri(CODE), instC(f("/test/subq/" + name).dom(LST_TID).rng(NOOBJ_TID), lst(), (lhs, inst) -> {
                        if ("kept".equals(name)) {
                            mSystem.out().print("heard");
                            heard.countDown();
                        }
                        return noobj();
                    })), SUBQ_SUB_TID, f("/test/subq/" + name)));
        assertEquals(List.of(f("/test/subq/kept"), f("/test/subq/named")), subscribers(address), "both subscribed");
        // A DELIVERY IS THE SUBSCRIBER'S: a write made inside an evaluation (its stdout bound, as an agent's tool call
        // binds it) never hands that evaluation what the subscription prints
        final mSystem.Capture writer = new mSystem.Capture();
        writer.run(() -> Machine.write(address, jnt(1)));
        assertTrue(heard.await(5, TimeUnit.SECONDS), "the subscription heard the write");
        assertEquals("", writer.text(), "the subscriber's print was received in the writer's stdout");
        Machine.write(address.addQ(SUBQ, f("/test/subq/named")), noobj());
        assertEquals(List.of(f("/test/subq/kept")), subscribers(address), "the named one alone left");
        Machine.write(address.addQ(SUBQ, f("/test/subq/nobody")), noobj());
        assertEquals(List.of(f("/test/subq/kept")), subscribers(address), "a name that names no subscription removes none");
        Machine.write(address.addQ(SUBQ), noobj());
        assertEquals(List.of(), subscribers(address), "a bare unsubscribe removes every one at the address");
    }

    /**
     * The vids of the subscriptions a ?subq read at {@code address} answers, in the order they subscribed.
     */
    private static List<fURI> subscribers(final fURI address) {
        final Obj subscriptions = Machine.read(address.addQ(SUBQ));
        return subscriptions.isLst() ? subscriptions.asLst().lstValue().stream().map(Obj::vid).toList() : List.of();
    }
}
