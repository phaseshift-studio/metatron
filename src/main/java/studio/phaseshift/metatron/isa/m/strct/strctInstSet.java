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

package studio.phaseshift.metatron.isa.m.strct;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.util.MTronException;

import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;

import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

@InstSet.JREService(vid = "/m/strct")
public class strctInstSet extends AbstractInstSet {

    public static final fURI STRCT_ISA_TID = M_ISA_TID.extend("strct");
    public static final fURI ADJ_REC_TID = STRCT_ISA_TID.extend("adj_rec");
    public static final fURI PIPE_STR_TID = STRCT_ISA_TID.extend("pipe_str");
    public static final fURI PNT_STR_TID = STRCT_ISA_TID.extend("pnt_str");
    public static final fURI HISTO_STR_TID = STRCT_ISA_TID.extend("histo_str");
    public static final fURI MTRX_STR_TID = STRCT_ISA_TID.extend("mtrx_str");
    public static final fURI TREE_REC_TID = STRCT_ISA_TID.extend("tree_rec");
    public static final fURI BINARY_REC_TID = STRCT_ISA_TID.extend("binary_rec");

    public strctInstSet() {
        this(Map.of(), INSTSET_TID, STRCT_ISA_TID);
    }

    public strctInstSet(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(mutableMap(Map.of(uri(PATTERN), uri(STRCT_ISA_TID.extend("#")))), INSTSET_TID, STRCT_ISA_TID);
    }

    @Override
    public void setup() {
        this.jvm().putAll(mutableMap(
                uri(PATTERN), uri(STRCT_ISA_TID.extend(ALL)),
                uri(TYPE), lst(
                        TypeBuilder.build().tid(STR_TID).vid(PNT_STR_TID, "a Cartesian plot weighted by point coefficients").create(),
                        TypeBuilder.build().tid(STR_TID).vid(HISTO_STR_TID, "a histogram of integer point coefficients").create(),
                        TypeBuilder.build().tid(STR_TID).vid(MTRX_STR_TID, "a rectangular list or adjacency matrix rendered as a string").create(),
                        TypeBuilder.build().tid(STR_TID).vid(PIPE_STR_TID, "a schema, a directed graph, a factored uri or bounding boxes drawn with Unicode pipes").create(),
                        TypeBuilder.build()
                                .tid(REC_TID)
                                .vid(ADJ_REC_TID, "a record of outgoing neighbors keyed by source")
                                .isaPredicate(rec(T(ALL_STAR), T(ALL.some())))
                                .constructor(strctInstSet::adjacency)
                                .create(),
                        TypeBuilder.build()
                                .tid(REC_TID.poly(ALL.s(cInt.MAYBESOME())))
                                .vid(TREE_REC_TID, "a tree of vertex-keyed child records")
                                .isaPredicate(rec(T(ALL_STAR), T(TREE_REC_TID)))
                                .constructor(strctInstSet::tree)
                                .create(),
                        TypeBuilder.build()
                                .tid(REC_TID.poly(ALL.s(cInt.MAYBESOME())))
                                .vid(BINARY_REC_TID, "a tree with at most two child keys per node")
                                .predicate((lhs, inst) -> isTree(inst.arg(0), 2) ? lhs : noobj())
                                .constructor(input -> {
                                    final Obj result = tree(input);
                                    if (!isTree(result, 2))
                                        throw MTronException.of("binary_rec accepts at most two children per node");
                                    return result;
                                })
                                .create()
                ),
                uri(INST), lst(InstBuilder.build()
                        .tid(AS_INST_TID, "draw the branches of a uri without expanding or dereferencing it")
                        .dom(URI_TID, "a uri with literal runs and alternatives")
                        .rng(PIPE_STR_TID, "a pipe diagram with one lane per alternative")
                        .argLst(T(PIPE_STR_TID))
                        .body((lhs, inst) -> str(ObjStrctSerializer.of(PIPE_STR_TID).write(lhs),
                                inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                        .create(),
                        schema(INSTSET_TID, "an instruction set with local type declarations"),
                        schema(TYPE_TID, "a type declaration"),
                        schema(TYPE_TID.maybeSome(), "a stream of type declarations"),
                        // start(int::T) has range int::T. The declaration itself is visible only when the cast runs.
                        schema(ALL.maybeSome(), "declarations whose range names the types they describe"),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "draw one bar per observed integer in ascending order, scaled to the largest frequency")
                                .dom(INT_TID.maybeSome(), "integers with exact nonnegative point coefficients")
                                .rng(HISTO_STR_TID, "a histogram with the peak frequency on the vertical axis")
                                .argLst(T(HISTO_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(HISTO_STR_TID).write(lhs), inst.arg(0).vidOrTid(), null))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "plot [x,y] pairs with increasing y upward and sum point coefficients in each cell")
                                .dom(LST_TID.maybeSome(), "pairs of finite integers or reals with exact nonnegative point coefficients")
                                .rng(PNT_STR_TID, "a Cartesian plot with heavier marks for larger weights relative to the peak")
                                .argLst(T(PNT_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(PNT_STR_TID).write(lhs), inst.arg(0).vidOrTid(), null))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "draw bounding boxes on one grid, reserving gaps between distinct edges where space permits")
                                .dom(LST_TID.maybeSome(), "[west,south,east,north] lists of four finite reals")
                                .rng(PIPE_STR_TID, "a schematic drawing with independently scaled axes and north at the top")
                                .argLst(T(PIPE_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(PIPE_STR_TID).write(lhs), inst.arg(0).vidOrTid(), null))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "draw the directed edges of an adjacency record")
                                .dom(ADJ_REC_TID, "the outgoing neighbors of each vertex")
                                .rng(PIPE_STR_TID, "the directed graph as a pipe diagram")
                                .argLst(T(PIPE_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(PIPE_STR_TID).write(lhs),
                                        inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "draw a rectangular list with each column aligned to its widest entry")
                                .dom(LST_TID, "a list of equally long row lists")
                                .rng(MTRX_STR_TID, "a matrix with one line per row in list order")
                                .argLst(T(MTRX_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(MTRX_STR_TID).write(lhs),
                                        inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "display edge coefficients with sources in rows and destinations in columns")
                                .dom(ADJ_REC_TID, "a record of outgoing neighbors keyed by source")
                                .rng(MTRX_STR_TID, "a square adjacency matrix with the same vertex order on both axes")
                                .argLst(T(MTRX_STR_TID))
                                .body((lhs, inst) -> str(ObjStrctSerializer.of(MTRX_STR_TID).write(lhs),
                                        inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), lhs.vid()))
                                .create(),
                        InstBuilder.build()
                                .tid(AS_INST_TID, "read each cell of an adjacency matrix that is not a dot as an edge from its row to its column")
                                .dom(MTRX_STR_TID, "an adjacency matrix: a header of vertex labels, then a row of cells for each source")
                                .rng(ADJ_REC_TID, "a record of outgoing neighbors keyed by source, in the order of the row labels")
                                .argLst(T(ADJ_REC_TID))
                                // built at no vid, then given the lhs's: a record built at a vid is written there
                                .body((lhs, inst) -> rec(ObjStrctSerializer.of(MTRX_STR_TID).readRec(lhs.strValue()).jvm(),
                                        inst.arg(0).vidOrTid().c(c -> c.mult(lhs.c())), null).selfVID(lhs.vid()))
                                .create())));
        docWrap(this, "a collection of poly refinement structures and instructions that leverage the constraints");
        super.setup();
    }

    private static Inst schema(final fURI domain, final String description) {
        return InstBuilder.build()
                .tid(AS_INST_TID, "draw type refinements, record fields and directed relations with their /prop declarations")
                .dom(domain, description)
                .rng(PIPE_STR_TID, "a schema drawn with Unicode pipes")
                .argLst(T(PIPE_STR_TID))
                .body((lhs, inst) -> {
                    if (lhs.isNoObj()) return str("", inst.arg(0).vidOrTid(), null);
                    if (lhs.isObjs()) return str(SchemaDrawing.draw(lhs.stream()), inst.arg(0).vidOrTid(), null);
                    if (!lhs.isType() && !lhs.isInstSet() && !INSTSET_TID.equals(lhs.tid().basePath()))
                        throw MTronException.of("expected a type declaration or instruction set");
                    return str(SchemaDrawing.draw(lhs), inst.arg(0).vidOrTid(), null);
                })
                .create();
    }

    private static Obj adjacency(final Obj input) {
        final Map<Obj, Obj> nodes = input.recValue();
        if (input.tid().equals(ADJ_REC_TID) || !nodes.values().stream().allMatch(Obj::isRec)) return input;
        final Map<Obj, Obj> rows = new LinkedHashMap<>();
        collectEdges(nodes, rows);
        return rec(rows);
    }

    private static void collectEdges(final Map<Obj, Obj> nodes, final Map<Obj, Obj> rows) {
        nodes.forEach((parent, subtree) -> {
            final Map<Obj, Obj> children = subtree.recValue();
            if (!children.isEmpty()) rows.merge(parent, objs(children.keySet()), Obj::append);
            collectEdges(children, rows);
        });
    }

    private static boolean isTree(final Obj node, final int maxChildren) {
        return node.isRec() && node.recValue().size() <= maxChildren &&
                node.recValue().values().stream().allMatch(child -> isTree(child, maxChildren));
    }

    private static Obj tree(final Obj input) {
        final Map<Obj, Obj> rows = input.recValue();
        if (rows.isEmpty()) return input;
        if (!input.tid().equals(ADJ_REC_TID) && rows.values().stream().allMatch(Obj::isRec)) {
            if (!isTree(input, Integer.MAX_VALUE))
                throw MTronException.of("tree_rec requires a child record at every vertex");
            return input;
        }
        final Set<Obj> children = new LinkedHashSet<>();
        rows.values().forEach(targets -> targets.stream().forEach(target -> {
            if (!target.c().isOne() || !children.add(target))
                throw MTronException.of("tree_rec requires one incoming edge per child: %s", target);
        }));
        final Set<Obj> roots = new LinkedHashSet<>(rows.keySet());
        roots.removeAll(children);
        if (roots.size() != 1) throw MTronException.of("tree_rec requires one root, found %s", roots);
        final Obj root = roots.iterator().next();
        final Set<Obj> visited = new LinkedHashSet<>();
        final Obj result = rec(root, childTable(root, rows, visited));
        if (visited.size() != children.size() + 1) throw MTronException.of("tree_rec contains an unreachable cycle");
        return result;
    }

    private static Obj childTable(final Obj parent, final Map<Obj, Obj> rows, final Set<Obj> visited) {
        visited.add(parent);
        final Map<Obj, Obj> children = new LinkedHashMap<>();
        if (rows.containsKey(parent))
            rows.get(parent).stream().forEach(child -> children.put(child, childTable(child, rows, visited)));
        return rec(children);
    }
}
