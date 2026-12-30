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

package studio.phaseshift.metatron.isa.m.web.space.http;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.network.Client;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Str;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * HTTP_CLIENT as a named instance — the one http peer, carrying {@code from} as a GET and {@code to} as a POST, and no
 * {@code eval}: a POST stores what it is sent and evaluates nothing, so {@link #eval(Obj)} refuses rather than answer.
 * The {@code http_client::T} constructor builds one of these, so the gateway and the test harness share the class.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class HttpClient extends MRec implements Client {

    public HttpClient(final Obj host, final Rec header) {
        super(mutableMap(uri(HOST), host), REC_TID, null);
        for (final String name : Str.Helper.cleanStrings(header.jvm()).keySet())
            if (httpClient.RESTRICTED.stream().anyMatch(name::equalsIgnoreCase))
                throw MTronException.of("an http_client header can not name %s: the http stack sets it itself", name);
        // THE HEADERS ARE THE CLIENT'S OWN STATE (Marko, 2026-12-25): kept in its rec, where every request reads them
        if (!header.isEmpty())
            this.jvm().put(uri(HEADER), header);
        this.jvm().put(uri(INST), rec(
                uri(FROM_INST_TID), Network.Helper.override(FROM_INST_TID, (lhs, inst) -> httpClient.get(inst.arg(0).uriValue(), this.header())),
                uri(TO_INST_TID), Network.Helper.override(TO_INST_TID, (lhs, inst) -> httpClient.post(lhs, inst.arg(0).uriValue(), this.header()))));
        Client.installInstSet(this);
        this.jvm().put(uri(STATUS), Network.Helper.statusOf(() -> host.isUri() && (host.uriValue().hasPattern() || httpClient.head(host.uriValue(), this.header()))));
    }

    /**
     * the headers this client's requests send: its rec's {@code header}, as it stands when a request is made
     */
    private Rec header() {
        return this.at(uri(HEADER)).orElse(rec0()).asRec();
    }

    @Override
    public Obj eval(final Obj code) {
        throw MTronException.of("http_client serves no eval: a POST stores what it is sent and evaluates nothing");
    }

    @Override
    public Obj to(final Obj obj, final fURI address) {
        return httpClient.post(obj, this.resolve(address), this.header());
    }

    @Override
    public Obj from(final fURI address) {
        return httpClient.get(this.resolve(address), this.header());
    }

    @Override
    public boolean isConnected() {
        final Obj host = this.at(uri(HOST));
        return host.isUri() && httpClient.head(host.uriValue(), this.header());
    }

    private fURI resolve(final fURI address) {
        return address.hasHost() ? address : this.at(uri(HOST)).uriValue().extend(address);
    }
}
