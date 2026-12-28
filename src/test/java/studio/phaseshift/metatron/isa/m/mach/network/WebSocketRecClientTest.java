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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;

import javax.net.SocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.mach.type.network.Listener;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRecClient;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.handler.mtron_wsHandler.WS_MTRON_HANDLER_TID;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The ws protocol client against a live {@link wsServer}: to, from and eval over the mtron route, and a socket that is
 * connected while the server is up.
 */
public class WebSocketRecClientTest extends AbstractClientTest implements mInstSetCases {

    private static Listener server;
    private static int port;

    @BeforeAll
    static void start() {
        InstSet.importInstSet(WEB_ISA_TID);
        port = generatePort();
        server = wsServer.of(rec(
                uri(ORIGIN), uri("ws://localhost:" + port),
                uri(ROUTE), rec(uri("/mtron"), uri(WS_MTRON_HANDLER_TID.toString()))));
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @Override
    protected Client newClient() {
        return new WebSocketRecClient(new WebSocketRec(mutableMap(uri(HOST), uri("ws://localhost:" + port + "/mtron")), WS_CLIENT_TID, null));
    }

    @Test
    public void testReconnectUsesTheMachineTcpTimeout() {
        final int configured = Machine.current().processor().tracer().futureTimeoutMillis();
        final long deadline = System.currentTimeMillis() + configured + 60_000L;
        try (final WebSocketRecClient client = ScopedValue.where(Tracer.Helper.DEADLINE, deadline)
                .call(() -> (WebSocketRecClient) this.newClient())) {
            assertTrue(client.connected());
            final AtomicInteger timeout = new AtomicInteger();
            client.setSocketFactory(new SocketFactory() {
                @Override
                public Socket createSocket() {
                    return new Socket() {
                        @Override
                        public void connect(final SocketAddress address, final int millis) throws IOException {
                            timeout.set(millis);
                            super.connect(address, millis);
                        }
                    };
                }

                @Override
                public Socket createSocket(final String host, final int port) throws IOException {
                    return SocketFactory.getDefault().createSocket(host, port);
                }

                @Override
                public Socket createSocket(final InetAddress host, final int port) throws IOException {
                    return SocketFactory.getDefault().createSocket(host, port);
                }

                @Override
                public Socket createSocket(final String host, final int port, final InetAddress local, final int localPort) throws IOException {
                    return SocketFactory.getDefault().createSocket(host, port, local, localPort);
                }

                @Override
                public Socket createSocket(final InetAddress host, final int port, final InetAddress local, final int localPort) throws IOException {
                    return SocketFactory.getDefault().createSocket(host, port, local, localPort);
                }
            });
            client.closeConnection(1001, "restart");
            assertTrue(client.reconnectLink());
            assertEquals(configured, timeout.get(), "the TCP connect on the replacement socket uses the machine setting");
        }
    }

    @Override
    protected boolean supportsEval() {
        return true;
    }
}
