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

package studio.phaseshift.metatron.isa.m.db.vec;

import java.util.List;
import java.util.function.UnaryOperator;

import studio.phaseshift.metatron.algebra.rewrite.plan.Env;
import studio.phaseshift.metatron.algebra.rewrite.plan.Placement;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Decider;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.StructureCompiler;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.db.vec.vecInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** One cell of a matrix product from a packed row and a packed column, each indexed by the inner coordinate. */
public final class MatrixProduct {
    private MatrixProduct() {
    }

    static Inst decideInst() {
        return instC(VEC_ISA_TID.extend("inst/decide").dom(MACH_DECIDER_TID).rng(MACH_DECISION_TID),
                lst(T(MACH_PARTITION_REPORT_TID), T(MACH_PARTITION_REPORT_TID)),
                (lhs, inst) -> decide(PartitionReport.from(inst.arg(0)), PartitionReport.from(inst.arg(1)), lhs.as()));
    }

    /** The caller supplies observations made at placement time. Each physical reference names one complete list. */
    public static Report decide(final PartitionReport row, final PartitionReport column, final Decider decider) {
        final fURI left = address(row);
        final fURI right = address(column);
        final long length = row.size().atDirect("item_count").intValue();
        if (length < 1 || length > Integer.MAX_VALUE || length != column.size().atDirect("item_count").intValue())
            throw MTronException.of("dot requires two nonempty lists of equal representable length");
        final Rec refs = rec("row", row.ref(), "column", column.ref());
        final PartitionReport cell = new PartitionReport(null).category("dot");
        cell.add(uri("row"), row).add(uri("column"), column);
        final Rec candidates = rec();
        final int reads = (left.hasHost() && !Network.Helper.reachesSelf(left) ? 1 : 0)
                + (right.hasHost() && !Network.Helper.reachesSelf(right) ? 1 : 0);
        final long fetched = Math.multiplyExact(length, reads);
        candidates.jvm().put(uri("local"), candidate("local", f("~"), refs, cell, dot(left, right), reads, fetched));
        // An executable observation names machines on which the same dot instruction is available.
        // The two complete vectors can be consumed there without another transport read.
        if (reads == 2 &&
                uri(DOT_TID).equals(row.atDirect("operation")) && uri(DOT_TID).equals(column.atDirect("operation"))) {
            final UnaryOperator<fURI> resolve = StructureCompiler.Helper.executableOwner(Env.snapshot(), Placement.Structure.TREE.inst());
            final fURI owner = resolve.apply(left.origin());
            if (owner != null && owner.hasHost() && owner.equals(resolve.apply(right.origin()))) {
                final Code body = dot(left.localize(), right.localize());
                final Code remote = code(List.of(instB(CUT_INST_TID, lst(uri(owner.q(HOP, 0)), body))));
                candidates.jvm().put(uri(owner), candidate("single_owner", owner, refs, cell, remote, 1, 1));
            }
        }
        final Report request = new Report().reads(lst(List.of(row.logicalRef().asInst().arg(0), column.logicalRef().asInst().arg(0)), MACH_STRUCT_PARTITION_TID, null))
                .workload(rec("dot", jnt(1))).objective(rec(MIN, uri("transferred_items"))).candidates(candidates);
        return new Report(decider.apply(request).jvm(), null);
    }

    private static fURI address(final PartitionReport operand) {
        if (!operand.ref().isAutoFrom() || !operand.logicalRef().isAutoFrom() || !operand.size().atDirect("item_count").isInt())
            throw MTronException.of("dot operand requires logical and physical references and item_count: %s", operand);
        final fURI address = Machine.Helper.align(Machine.current(), operand.ref().asInst().arg(0).uriValue());
        if (address.hasPattern() || address.hasBranches() || address.hasMachine() || address.hasTemplates()
                || fURI.Helper.hopsEnd(address.path()) > 1 || !address.p().isOne() || !address.s().isOne()
                || address.qMap().size() != 1 || !"0".equals(address.q(HOP)))
            throw MTronException.of("dot requires a literal, hop-zero physical list reference: %s", address);
        return address;
    }

    private static Code dot(final fURI row, final fURI column) {
        final Inst asVec = instB(AS_INST_TID, lst(T(VEC_TID)));
        final Code right = code(List.of(instB(FROM_INST_TID.q(HOP, 0), lst(uri(column))), asVec));
        return code(List.of(instB(FROM_INST_TID.q(HOP, 0), lst(uri(row))), asVec, instB(DOT_TID, lst(right))));
    }

    private static Rec candidate(final String mode, final fURI place, final Rec refs, final PartitionReport cell,
                                 final Code program, final int requests, final long items) {
        return rec("mode", uri(mode), PLACE, uri(place), REFERENCES, refs, "partition", cell, CODE, program,
                COST, rec("requests", jnt(requests), "transferred_items", jnt(items)));
    }
}
