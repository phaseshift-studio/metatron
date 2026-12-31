/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU Affero General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU Affero General Public License for more details.
 *
 *  You should have received a copy of the GNU Affero General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m.mach.network;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.space.http.HttpClient;
import studio.phaseshift.metatron.isa.m.web.space.http.httpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.to_;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.http.handler.mtron_httpHandler.MTRON_HTTP_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * The http client against a live mtron_http route: from as a GET and to as a POST, liveness by HEAD, and no eval — the
 * inherited eval test is skipped ({@link #supportsEval()}).
 */
public class HttpClientTest extends AbstractClientTest {

    private static Listener server;
    private static int port;

    @BeforeAll
    static void start() {
        InstSet.importInstSet(WEB_ISA_TID);
        port = generatePort();
        server = httpServer.of(rec(
                uri(ORIGIN), uri("http://localhost:" + port),
                uri(ROUTE), rec(uri("/mtron"), uri(MTRON_HTTP_TID.toString()))));
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Test
    void identicalConfigurationsStillBindDistinctReceivers() {
        final HttpClient first = (HttpClient) this.client;
        final HttpClient second = (HttpClient) this.newClient();
        final Inst a = Network.Helper.overrideIn(first, TO_INST_TID);
        final Inst b = Network.Helper.overrideIn(second, TO_INST_TID);
        assertSame(((Client.Instructions.Bound<?>) a.f().func()).body(), ((Client.Instructions.Bound<?>) b.f().func()).body());
        assertNotEquals(a.f(), b.f());
        second.jvm().put(uri(INSTSET), first.instset());
        Client.installInstSet(second);
        assertSame(b.f(), second.instset().insts(TO_INST_TID).getFirst().f());
    }

    @Test
    void oneWriteBodyUsesTheHeadersOfEachReceiver() throws IOException {
        final HttpServer far = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        final AtomicReference<String> header = new AtomicReference<>();
        far.createContext("/", exchange -> {
            header.set(exchange.getRequestHeaders().getFirst("X-Receiver"));
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        far.start();
        try {
            final var host = uri(f().scheme("http").authority("localhost").port(far.getAddress().getPort()));
            final HttpClient first = new HttpClient(host, rec(str("X-Receiver"), str("first")));
            final HttpClient second = new HttpClient(host, rec(str("X-Receiver"), str("second")));
            final Inst a = Network.Helper.overrideIn(first, TO_INST_TID);
            final Inst b = Network.Helper.overrideIn(second, TO_INST_TID);
            final Inst call = to_(host.uriValue().extend("write")).tryToInst().asInst();
            Network.Helper.dispatch(a, call, jnt(1));
            assertEquals("first", header.getAndSet(null));
            Network.Helper.dispatch(b, call, jnt(2));
            assertEquals("second", header.getAndSet(null));
            Network.Helper.dispatch(a, call, jnt(3));
            assertEquals("first", header.get());
        } finally {
            far.stop(0);
        }
    }

    @Override
    protected Client newClient() {
        return new HttpClient(uri("http://localhost:" + port + "/mtron"), rec0());
    }

    @Override
    protected boolean supportsEval() {
        return false;
    }

    @Override
    @Test
    void testTo() {
        checkEquality(LOG, jnt(42), this.client.to(jnt(42), f("/client/to")), true);
    }

    @Override
    @Test
    void testFrom() {
        assertFalse(this.client.from(f("/client/from")).isNoObj(), "a GET against the mtron route answers something");
    }

    /**
     * A POST NAMES ITS BODY'S PLACE BY THE NETWORK (open 7 of the location/data rulings): an obj this host sends leaves
     * with its vid at this host's {@code ::net/host}, over this machine's http listener, never as a path the far side
     * would read as its own. The far side records the body it was sent.
     */
    @Test
    void testAPostNamesItsBodysPlaceByTheNetwork() throws IOException {
        final int at = generatePort();
        final AtomicReference<String> body = new AtomicReference<>("");
        final HttpServer far = HttpServer.create(new InetSocketAddress("localhost", at), 0);
        far.createContext("/", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        far.start();
        try {
            new HttpClient(uri("http://localhost:" + at), rec0())
                    .to(jnt(42).selfVID(f("~/x")), f("http://localhost:" + at + "/y?mimeq=application/x-mtron"));
            final String host = Machine.current().network().read(f(HOST)).uriValue().toString();
            checkEquality(LOG, bool(true), bool(body.get().contains("http://" + host + ":" + port + "/x")), true);
        } finally {
            far.stop(0);
        }
    }
}
