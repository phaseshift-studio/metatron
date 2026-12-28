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

package studio.phaseshift.metatron.isa;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.AbstractMetatronTest.Outcome;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A ROUTE DECIDES WHERE A VALUE IS KEPT, NEVER WHAT IT IS (Marko, 2026-12-02): the contract for a space that can route a
 * data set over places. Each case is run twice against the space under test, its route MUTED (no route: the store
 * keeps what it is handed at its address) and DISTRIBUTED (a call route placing the data set's keys over two places),
 * and what a write returns and what a read returns look the same in both. A space may encode a placed value as it
 * pleases, split by place or whole, so long as the value it hands back is the value it was given.
 * <p>
 * THE TWO PLACES ARE THIS MACHINE, NAMED TWICE: it listens, and {@code //routeone} and {@code //routetwo} write its
 * listener two ways, so {@code hash} sees two places and splits the keys between them, and each place's part is kept
 * in this space under its own new prefix ({@code $$/one/+} and {@code $$/two/+}). No peer is connected, so any space whose
 * addresses are paths below {@code $$} can run the contract.
 */
public interface RouteTest {

    GraphittyLogger ROUTE_LOG = Graphitty.log(RouteTest.class);

    /**
     * the space under test, the one {@code $$} addresses
     */
    Space getSpace();

    /**
     * the expression with {@code $$} replaced by the space's base address
     */
    String make(final String expression);

    /**
     * WHAT GOES IN COMES OUT, MUTED OR DISTRIBUTED. Each row: a write % a second write, or none % a read. The data set is
     * {@code $$/r/g}; distributed, its route is {@code $$/r/+ => hash([<//routeone$$/one/+>,<//routetwo$$/two/+>])}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // a rec reads back as the rec: whole, by key, by its keys' values, and by a path into a value
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6]  %                              % *$$/r/g",
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6]  %                              % *$$/r/g/marko",
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6]  %                              % *$$/r/g/+",
            "$$/r/g -> [marko=>[age=>29],josh=>[age=>32]]                       %                              % *$$/r/g/marko/age",
            // a write replaces what was there, wherever its parts were kept
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4]                     % $$/r/g -> [bill=>3]          % *$$/r/g",
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4]                     % $$/r/g -> (bill=>3)          % *$$/r/g",
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4]                     % $$/r/g -> noobj              % *$$/r/g",
            // a bag of rels reads back as the bag, and a path traversals into a rel or a rec alike
            "$$/r/g -> {marko=>lop,josh=>ripple,peter=>[e=>6],vadas=>(e=>5)}    %                              % *$$/r/g",
            "$$/r/g -> {marko=>lop,josh=>ripple,peter=>[e=>6],vadas=>(e=>5)}    %                              % *$$/r/g/vadas/e",
            "$$/r/g -> {marko=>lop,josh=>ripple,peter=>[e=>6],vadas=>(e=>5)}    %                              % *$$/r/g/peter/e",
            // a keyed write is its key's alone, the rest of the set kept
            "$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4]                     % $$/r/g/marko -> 7            % *$$/r/g",
            "$$/r/g/marko -> 7                                                  %                              % *$$/r/g/marko",
            // a keyed value written at the branch is a merge, at every place it is placed: written at two places, the keys it
            // names and the rest it keeps read as they do at one (mInstSetTest's /zm rows assert the merge itself)
            "$$/r/g -> [marko=>1,josh=>2,peter=>3]                              % $$/r/g/ -> [josh=>4,vadas=>5] % *$$/r/g",
            "$$/r/g/ -> [lop=>(josh=>marko)]                                    % $$/r/g/ -> [lop=>(marko=>ripple)] % *$$/r/g",
    }, delimiter = '%')
    default void testARouteHandsBackWhatItWasGiven(final String first, final String then, final String read) {
        this.atTwoPlaces(() -> {
            final List<Outcome> muted = this.run(false, first, then, read);
            final List<Outcome> distributed = this.run(true, first, then, read);
            // every row answers muted, so two fails or two hangs are never taken for agreement
            assertTrue(null == muted.getFirst().failure() && null == muted.getLast().failure(),
                    () -> "muted, the write answered " + muted.getFirst() + " and the read " + muted.getLast());
            assertTrue(muted.getFirst().same(distributed.getFirst()),
                    () -> "the write answered " + muted.getFirst() + " muted, " + distributed.getFirst() + " distributed");
            assertTrue(muted.getLast().same(distributed.getLast()),
                    () -> "the read answered " + muted.getLast() + " muted, " + distributed.getLast() + " distributed");
            return null;
        });
    }

    /**
     * THE DISTRIBUTED RUN IS DISTRIBUTED: the keys of one written rec are split between the two places, each holding a
     * part and no key held twice, so the rows above compare a placed value with a whole one, never a value with itself.
     */
    @Test
    default void testARouteSplitsAWriteOverItsPlaces() {
        this.atTwoPlaces(() -> this.routed(true, () -> {
            Machine.evaluate(this.make("$$/r/g -> [marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6]"));
            AbstractMetatronTest.checkEquality(ROUTE_LOG, noobj(), Machine.read(f(this.make("$$/one/g"))), false);
            AbstractMetatronTest.checkEquality(ROUTE_LOG, noobj(), Machine.read(f(this.make("$$/two/g"))), false);
            AbstractMetatronTest.checkEquality(ROUTE_LOG, Machine.evaluate("[marko=>1,josh=>2,peter=>3,vadas=>4,lop=>5,ripple=>6]"),
                    Machine.evaluate(this.make("*$$/one/g + *$$/two/g")), true);
            AbstractMetatronTest.checkEquality(ROUTE_LOG, Machine.evaluate("6"),
                    Machine.evaluate(this.make("*$$/one/g/+.count().plus(*$$/two/g/+.count())")), true);
            return null;
        }));
    }

    /**
     * this machine, listening, and named twice: //routeone and //routetwo are its listener by two written forms
     */
    private <A> A atTwoPlaces(final Supplier<A> test) {
        InstSet.importInstSet(WEB_ISA_TID);
        final int port = AbstractMetatronTest.generatePort();
        final Listener self = wsServer.of(rec(mutableMap(
                uri(ORIGIN), uri("ws://0.0.0.0:" + port),
                uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString())))));
        CommonUtil.sleepThread(500);
        Machine.current().network().registerPrefix(f("routeone"), f("ws://localhost:" + port));
        Machine.current().network().registerPrefix(f("routetwo"), f("ws://127.0.0.1:" + port));
        try {
            return test.get();
        } finally {
            Machine.current().network().unregisterPrefix(f("routeone"));
            Machine.current().network().unregisterPrefix(f("routetwo"));
            self.close();
        }
    }

    /**
     * one run of a row, each step compiled and run as a user's program is: the outcome of the last write and of the read
     */
    private List<Outcome> run(final boolean distributed, final String first, final String then, final String read) {
        return this.routed(distributed, () -> {
            final Outcome wrote = Outcome.of(() -> Machine.evaluate(this.make(first)));
            return List.of(null == then ? wrote : Outcome.of(() -> Machine.evaluate(this.make(then))),
                    Outcome.of(() -> Machine.evaluate(this.make(read))));
        });
    }

    /**
     * the space's route muted or distributed beside its own routes, the data set and the places' parts cleared before
     * and after, and its own routes put back
     */
    private <A> A routed(final boolean distributed, final Supplier<A> body) {
        final Space space = this.getSpace();
        final Map<Obj, Obj> own = new LinkedHashMap<>(space.routes());
        final Map<Obj, Obj> routes = new LinkedHashMap<>(own);
        if (distributed)
            routes.put(uri(f(this.make("$$/r/+"))), Machine.parse(this.make("hash([<//routeone$$/one/+>,<//routetwo$$/two/+>])")));
        space.at(uri(ROUTE), rec(routes), Poly.MUTABLE);
        try {
            this.clear();
            return body.get();
        } finally {
            this.clear();
            space.at(uri(ROUTE), rec(own), Poly.MUTABLE);
        }
    }

    private void clear() {
        for (final String address : List.of("$$/r/g", "$$/one", "$$/two"))
            Machine.write(f(this.make(address)), noobj());
    }
}
