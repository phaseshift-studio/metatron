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

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.rewrite.RewriterBuilder;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.sys.space.fsSpace;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.LazyObjs;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.webInstSet;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instA;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSONLD_TYPE;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_JSONLD_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** The conversions and cursor instructions supplied by the JSON-LD serializer. */
@InstSet.JREService(vid = "/m/web/serializer/obj_jsonld/instset")
public final class jsonldInstSet extends AbstractInstSet {

    public static final fURI JSONLD_ISA_TID = webInstSet.OBJ_JSONLD_SERIALIZER_TID.extend(INSTSET);

    /** Each call opens its own cursor over the document. The windows return the same JSON strings as a file read. */
    public jsonldInstSet() {
        super(mutableMap(uri(PATTERN), uri(JSONLD_ISA_TID.extend(ALL))), INSTSET_TID, JSONLD_ISA_TID);
        final fURI records = webInstSet.WEB_JSON_TID.maybeSome();
        final List<Inst> operations = List.of(
                instC(COUNT_INST_TID.dom(WEB_JSONLD_TID).rng(INT_TID), lst(),
                      lhs -> count(this.records(lhs))),
                instC(TAKE_INST_TID.dom(WEB_JSONLD_TID).rng(records), lst(INT_TYPE),
                      (lhs, inst) -> take(this.records(lhs), inst.arg(0).intValue())),
                instC(SKIP_INST_TID.dom(WEB_JSONLD_TID).rng(records), lst(INT_TYPE),
                      (lhs, inst) -> skip(this.records(lhs), inst.arg(0).intValue())),
                instC(RANGE_INST_TID.dom(WEB_JSONLD_TID).rng(records), lst(INT_TYPE, isa_(INT_TYPE).else_(jnt(1)).tryToInst()),
                      (lhs, inst) -> take(skip(this.records(lhs), inst.arg(0).intValue()),
                                          inst.arg(1).orElse(jnt(1)).intValue())));
        final Inst rule = InstSet.Helper.rewriter(
                webInstSet.INST_TID.extend(REWRITE).extend("jsonld_cursor").q(ZINDEX, 1000),
                code -> rewrite(code, operations));
        final List<Inst> instructions = new ArrayList<>(operations);
        instructions.addAll(List.of(
                docWrap(instC(AS_INST_TID.dom(WEB_JSONLD_TID).rng(REC_TID.maybeSome()), lst(T(REC_TID.maybeSome())), (lhs, inst) -> ObjJSONLDSerializer.single().records(lhs.strValue())),
                        "parse a jsonld document into many recs",
                        "*<http://localhost:8555/api/status>.as(rec{*}::T)                    [-- a jsonld response parsed into rec{*}::T --]",
                        "*<http://localhost:8555/api/status>.as(jsonld{*}::T).as(rec{*}::T)   [-- as jsonld prior to rec{*}::T conversion --]"),
                docWrap(InstBuilder.build().tid(AS_INST_TID).dom(REC_TID).rng(WEB_JSONLD_TID)
                                .argLst(WEB_JSONLD_TYPE).law(Law.pure)
                                .body((lhs, inst) -> str(new String(ObjJSONLDSerializer.single().outputBytes(lhs).array(), StandardCharsets.UTF_8),
                                                         WEB_JSONLD_TID, null)).create(),
                        "serialize a rec as a jsonld document",
                        "[name=>'metatron',port=>8555].as(jsonld::T)   [-- the rec as a jsonld document --]")));
        this.jvm().putAll(mutableMap(uri(INST), lst(List.copyOf(instructions)), uri(REWRITE), lst(rule)));
        instructions.forEach(this::addInstruction);
        this.REWRITE_TABLE.put(rule.tid(), rule);
    }

    /** Keep the cursor rule and signatures, replacing only the two conversions on this receiver. */
    static InstSet bind(final ObjJSONLDSerializer receiver) {
        final InstSet source = ObjJSONLDSerializer.single().instset();
        final List<Inst> instructions = source.insts().stream().map(inst -> {
            if (!AS_INST_TID.equals(inst.tid().basePath())) return inst;
            return inst.f(WEB_JSONLD_TID.equals(inst.tid().dom().basePath())
                    ? Inst.f.of(lhs -> receiver.records(lhs.strValue()))
                    : Inst.f.of(lhs -> str(StandardCharsets.UTF_8.decode(receiver.outputBytes(lhs)).toString(),
                            WEB_JSONLD_TID, null)));
        }).toList();
        return InstSet.of(instructions, List.copyOf(source.rewrites()));
    }

    @Override
    public void setup() {
        // An explicit import keeps the /m/inst overloads on this set.
        super.setup(true);
    }

    // Only a leading, literal file read identifies this serializer. Preserve query processors, custom calls,
    // computed arguments and runs of an instruction for ordinary evaluation.
    private static Code rewrite(final Code code, final List<Inst> operations) {
        final List<Inst> steps = code.insts();
        if (steps.size() < 2) return code;
        final Inst from = steps.getFirst();
        if (!FROM_INST_TID.equals(from.tid().basePath()) || !from.arg(0).isUri() || !plain(from)) return code;
        final fURI address = from.arg(0).uriValue();
        if (address.hasQ() || address.hasPattern() || address.isBranch()
                || MIME.MIMEType.fromExtension(address.name(), null) != MIME.MIMEType.APPLICATION_LD_JSON
                || !(Machine.current().memory().getSpaceFor(address) instanceof fsSpace)) return code;
        final Inst call = steps.get(1);
        if (!plain(call) || !call.args().isLst() || !call.args().lstValue().stream().allMatch(jsonldInstSet::literal)) return code;
        // An earlier rewrite may already have expanded range(i,n) into skip(i).take(n).
        final boolean range = SKIP_INST_TID.equals(call.tid().basePath()) && call.args().count() == 1 && steps.size() > 2
                && TAKE_INST_TID.equals(steps.get(2).tid().basePath()) && plain(steps.get(2))
                && steps.get(2).args().count() == 1 && literal(steps.get(2).arg(0));
        final fURI op = range ? RANGE_INST_TID : call.tid().basePath();
        for (final Inst operation : operations) {
            if (!operation.tid().basePath().equals(op)) continue;
            final Inst bound = operation.args(range ? lst(call.arg(0), steps.get(2).arg(0)) : call.args());
            final long arity = bound.args().count();
            if (arity != operation.args().count() && !(RANGE_INST_TID.equals(op) && arity == 1)) return code;
            final int end = range ? 3 : 2;
            final boolean counted = !COUNT_INST_TID.equals(op) && steps.size() > end
                    && COUNT_INST_TID.equals(steps.get(end).tid().basePath()) && steps.get(end).args().isEmpty() && plain(steps.get(end));
            // An unresolved name can denote a child machine's override. Check every body the rewrite removes.
            final List<Inst> contracts = Rewriter.Helper.contracts(code);
            for (int i = 1; i < end + (counted ? 1 : 0); i++) {
                final Inst step = steps.get(i);
                final Inst contract = step.hasf() ? step : contracts.get(i);
                final fURI name = step.tid().basePath();
                if (contract == null || !builtin(name, contract)) return code;
                if (!step.hasf() && Machine.current().instset().read(name).stream().filter(Obj::isObjInst).map(Obj::asInst)
                        .anyMatch(candidate -> !WEB_JSONLD_TID.equals(candidate.tid().dom().basePath()) && !builtin(name, candidate)))
                    return code;
            }
            final List<Inst> pattern = new ArrayList<>(List.of(instA(FROM_INST_TID), instA(call.tid().basePath())));
            if (range) pattern.add(instA(TAKE_INST_TID));
            if (counted) pattern.add(instA(COUNT_INST_TID));
            return code.selfJVM(RewriterBuilder.search(steps).match(pattern).rewrite(match -> {
                final List<Inst> matched = List.copyOf(match.values());
                if (matched.getFirst() != from) return matched;
                final fURI result = counted ? COUNT_INST_TID.rng(INT_TID) : operation.tid();
                // Keep the space's actual read (including detach) and open a fresh cursor on every execution.
                return List.of(instC(result.dom(ALL.zero()), lst(from.arg(0), uri(op), bound.args()), (lhs, inst) -> {
                    final Obj records = Space.Helper.streamed(() -> from.apply(lhs));
                    if (records.isFail()) return records;
                    if (counted && TAKE_INST_TID.equals(op)) return count(records, bound.arg(0).intValue());
                    if (counted && RANGE_INST_TID.equals(op))
                        return count(skip(records, bound.arg(0).intValue()), bound.arg(1).orElse(jnt(1)).intValue());
                    final Obj resultObj = bound.f().apply(records, bound);
                    return counted ? count(resultObj) : resultObj;
                }));
            })).asCode();
        }
        return code;
    }

    private static boolean literal(final Obj arg) {
        return arg.isInt() && !arg.isType() && arg.c().isOne();
    }

    private static boolean plain(final Inst inst) {
        return inst.tid().s().isOne() && inst.tid().p().isOne() && Set.of(DOM, RNG, ARGS).containsAll(inst.tid().qMap().keySet());
    }

    private static boolean builtin(final fURI op, final Inst inst) {
        if (!inst.hasf()) return false;
        if (COUNT_INST_TID.equals(op)) return Obj.ObjType.skipLimit(inst) == Long.MAX_VALUE;
        if (TAKE_INST_TID.equals(op)) return inst.f().func() == Obj.ObjType.TAKE;
        if (SKIP_INST_TID.equals(op)) return inst.f().func() == Obj.ObjType.SKIP;
        return RANGE_INST_TID.equals(op) && inst.f().func() == Obj.ObjType.RANGE;
    }

    private Obj records(final Obj input) {
        return input.isStr() ? ObjJSONLDSerializer.single().inputBytes(input.strValue()) : input;
    }

    private static Obj count(final Obj records) {
        final long skipped = records instanceof final LazyObjs stream ? stream.skip(Long.MAX_VALUE) : 0;
        return jnt(skipped + records.stream().mapToLong(record -> Obj.Helper.copies(record).max()).sum());
    }

    private static Obj count(final Obj records, final long limit) {
        if (limit < 0 || !(records instanceof final LazyObjs stream)) return count(take(records, limit));
        try (stream) {
            final long skipped = stream.skip(limit);
            if (skipped == limit) return jnt(skipped);
            return jnt(skipped + count(take(stream, limit - skipped)).intValue());
        }
    }

    private static Obj skip(final Obj records, final long n) {
        if (!(records instanceof final LazyObjs stream)) return records.take(cInt.of(n)).get1();
        if (n < 0) return objs(stream.stream()).take(cInt.of(n)).get1();
        final long remaining = n - stream.skip(n);
        if (remaining > 0) return stream.take(cInt.of(remaining)).get1();
        return stream.isNoObj() ? noobj() : stream;
    }

    private static Obj take(final Obj records, final long n) {
        if (!(records instanceof final LazyObjs stream)) return records.take(cInt.of(n)).get0();
        try (stream) {
            return n < 0 ? objs(stream.stream()).take(cInt.of(n)).get0() : stream.takePrefix(cInt.of(n));
        }
    }
}
