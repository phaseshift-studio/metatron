/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.web.parser;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_JSON_SERIALIZER_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSON_TYPE;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The JSON configurations share the language's default conversions. Read with simple and write with web. */
@InstSet.JREService(vid = "/m/web/serializer/obj_json/instset")
public final class jsonInstSet extends AbstractInstSet {
    public static final fURI JSON_ISA_TID = OBJ_JSON_SERIALIZER_TID.extend(INSTSET);

    public jsonInstSet() {
        super(mutableMap(uri(PATTERN), uri(JSON_ISA_TID.extend(ALL))), INSTSET_TID, JSON_ISA_TID);
        final List<Inst> conversions = List.of(
                docWrap(instC(AS_INST_TID.dom(WEB_JSON_TID).rng(REC_TID), lst(REC_TYPE), (lhs, inst) -> ObjJSONSerializer.simple().inputBytes(lhs.strValue())),
                        "parse a json document into a rec",
                        "*<http://localhost:8555/api/status>.as(rec::T)   [-- a json response parsed into rec::T --]"),
                docWrap(instC(AS_INST_TID.dom(REC_TID).rng(WEB_JSON_TID), lst(WEB_JSON_TYPE), (lhs, inst) -> str(new String(ObjJSONSerializer.web().outputBytes(lhs).array(), StandardCharsets.UTF_8), WEB_JSON_TID, null)),
                        "serialize a rec as a json document",
                        "[name=>'metatron',port=>8555].as(json::T)   [-- the rec as a json document --]"));
        this.jvm().put(uri(INST), lst(List.copyOf(conversions)));
        conversions.forEach(this::addInstruction);
    }

    /** Reuse the signatures without editing the shared instruction set or registering the receiver globally. */
    static InstSet bind(final ObjJSONSerializer receiver) {
        return InstSet.of(receiver.instset().insts(AS_INST_TID).stream().map(cast ->
                cast.f(WEB_JSON_TID.equals(cast.tid().dom().basePath())
                        ? Inst.f.of(lhs -> receiver.inputBytes(lhs.strValue()))
                        : Inst.f.of(lhs -> str(StandardCharsets.UTF_8.decode(receiver.outputBytes(lhs)).toString(),
                                WEB_JSON_TID, null)))).toList(), List.of(), null == receiver.vid() ? null : receiver.vid().extend(INSTSET));
    }

    @Override
    public void setup() {
        super.setup(true);
    }
}
