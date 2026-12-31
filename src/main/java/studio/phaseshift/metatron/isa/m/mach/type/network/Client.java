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

package studio.phaseshift.metatron.isa.m.mach.type.network;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.InstSetProviderObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.TriFunction;

import java.util.function.BiFunction;

import static studio.phaseshift.metatron.Tokens.INST;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.isa.m.mInstSet.EVAL_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.FROM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.TO_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * CLIENT — the one Java API every protocol client answers, the harness's own line to a peer: the three
 * instructions a metatron node must serve for universal computing, exposed as methods. {@code ws_client},
 * {@code mqtt_client}, {@code mcp_client} and {@code http_client} each implement it.
 * <p>
 * A capability a client does not serve is a refusal, not a read of nothing: {@link #eval(Obj)} on a client with no
 * {@code eval} (the {@code http_client}, whose POST stores and evaluates nothing) throws, mirroring the mtron layer,
 * where the same absence is the missing {@code inst => eval} override and {@code law_shard} declines to ship code
 * there. The two expressions of the fact never drift.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Client extends InstSetProviderObj {

    /**
     * The protocol supplies the bodies once. Binding a connection supplies only the receiver. The native
     * signatures come from the current machine, so no machine's instruction definitions are cached here.
     * A protocol without remote execution omits eval. Explicit mappings take precedence.
     */
    record Instructions<R extends Rec>(TriFunction<R, Obj, Inst, Obj> from,
                                       TriFunction<R, Obj, Inst, Obj> to,
                                       TriFunction<R, Obj, Inst, Obj> eval) {

        public void bind(final R receiver, final Rec overrides) {
            if (null != this.eval) this.bind(receiver, overrides, EVAL_INST_TID, this.eval);
            this.bind(receiver, overrides, FROM_INST_TID, this.from);
            this.bind(receiver, overrides, TO_INST_TID, this.to);
        }

        private void bind(final R receiver, final Rec overrides, final fURI tid, final TriFunction<R, Obj, Inst, Obj> body) {
            if (overrides.jvm().containsKey(uri(tid))) return;
            final Obj instruction = Network.Helper.override(tid, new Bound<>(receiver, body));
            if (instruction.isObjInst()) overrides.jvm().put(uri(tid), instruction);
        }

        /**
         * A binding has identity. Comparing or hashing functions must never inspect a live connection
         * (an MCP client can ask its server for the tool list in hashCode).
         */
        public static final class Bound<R extends Rec> implements BiFunction<Obj, Inst, Obj> {
            private final R receiver;
            private final TriFunction<R, Obj, Inst, Obj> body;

            private Bound(final R receiver, final TriFunction<R, Obj, Inst, Obj> body) {
                this.receiver = receiver;
                this.body = body;
            }

            public TriFunction<R, Obj, Inst, Obj> body() {
                return this.body;
            }

            @Override
            public Obj apply(final Obj lhs, final Inst inst) {
                return this.body.apply(this.receiver, lhs, inst);
            }
        }
    }

    /** Derive the local index from this connection's overrides, even if the config carried another index. */
    static void installInstSet(final Rec client) {
        final Obj overrides = client.atDirect(uri(INST));
        client.jvm().remove(uri(INSTSET));
        if (overrides.isRec()) {
            final InstSet isa = InstSet.of(overrides.asRec().jvm().values().stream().filter(Obj::isObjInst).map(Obj::asInst).toList());
            if (!isa.isNoObj()) client.jvm().put(uri(INSTSET), isa);
        }
    }

    /**
     * Evaluate {@code code} where the client reaches, and answer its result. A client that serves no {@code eval}
     * refuses: {@link studio.phaseshift.metatron.util.MTronException}.
     */
    Obj eval(Obj code);

    /**
     * Write {@code obj} at {@code address} through the client, and answer the write's answer (the obj written).
     */
    Obj to(Obj obj, fURI address);

    /**
     * Read {@code address} through the client.
     */
    Obj from(fURI address);

    /**
     * Whether the client's connection is live right now.
     */
    boolean isConnected();
}
