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

package studio.phaseshift.metatron.isa.m.db.dcmnt.space;

import org.bson.types.ObjectId;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.BaseQ;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.Map;

import static studio.phaseshift.metatron.Tokens.M_ISA_INST_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

/**
 * dcmntSpace-specific {@code incrQ}.
 * <p>
 * Extends {@link BaseQ} with a reference to the space so the preWrite secures a new document's
 * {@link ObjectId} and writes the document through the space at it, as {@code vecIncrQ} writes its own: the
 * write passes the space's q-procs, so typeq's guard type checks it against its collection's declared type,
 * and a refused write answers its fail and stores nothing.
 */
public class dcmntIncrQ extends BaseQ {

    public dcmntIncrQ(final dcmntSpace space) {
        super(buildJvm(space), INCRQ_PATTERN, INCRQ_TID);
    }

    private static Map<Obj, Obj> buildJvm(final dcmntSpace space) {
        return mutableMap(
                uri(PATTERN), uri(INCRQ_PATTERN),
                uri(PRE_WRITE), instC(
                        M_ISA_INST_TID
                                .dom(ALL.maybe())
                                .rng(ALL.maybeSome()),
                        lst(mInstSet.URI_TYPE,
                                T(ALL)),
                        (lhs, inst) -> {
                            final fURI vid = inst.arg(0).uriValue();
                            final Obj obj = inst.arg(1);
                            // the ObjectId's hex fills the address's slot, where the space's writer makes it the
                            // document's _id and a read finds the document; a value that is no rec is held as its val
                            final fURI slot = QCollection.slot(vid.removeQ(INCRQ_PATTERN), new ObjectId().toHexString());
                            final Obj answer = space.write(slot, obj.isRec() ? obj : rec(mutableMap(uri("val"), obj)));
                            // the id is attached by selfVID (QCollection.anchored) once the document holds it
                            if (answer.stream().noneMatch(Obj::isFail))
                                return QCollection.anchored(vid, obj, slot);
                            // a refused write names nothing on the obj given this address: ?incrq is never given back
                            // on a vid (Marko, 2026-12-24)
                            if (vid.equals(obj.vid()))
                                obj.selfVID(null);
                            return answer;
                        }),
                uri(POST_WRITE), noobj(),
                uri(PRE_READ), noobj(),
                uri(POST_READ), noobj(),
                uri(QLESS_WRITE), noobj()
        );
    }
}
