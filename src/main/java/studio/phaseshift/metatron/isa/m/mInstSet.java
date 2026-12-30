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

package studio.phaseshift.metatron.isa.m;

import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.algebra.rewrite.RewriterBuilder;
import studio.phaseshift.metatron.algebra.rewrite.plan.*;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Sugar;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.MachinePerspective;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analysis;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;
import studio.phaseshift.metatron.isa.m.mach.type.instset.MDoc;
import studio.phaseshift.metatron.isa.m.mach.type.instset.MPckg;
import studio.phaseshift.metatron.isa.m.mach.type.instset.MTest;
import studio.phaseshift.metatron.isa.m.parser.mFluent;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.algebra.Law.LAW_TID;
import static studio.phaseshift.metatron.furi.QProc.QPROC_TID;
import static studio.phaseshift.metatron.furi.QProc.QPROC_TYPE;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.*;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MILLIS_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.Fail.FAIL_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

@InstSet.JREService(vid = "/m")
public class mInstSet extends AbstractInstSet {

    public static final fURI MODULE_TID = M_ISA_TID.extend("module");
    public static final fURI MTEST_TEST_TID = M_ISA_TID.extend("mtest_test");

    // the TYPE DECLARATIONS live in mTypes (the sibling of mInsts, mirroring catTypes); re-exported by name
    public static final Type BOOL_TYPE = mTypes.BOOL_TYPE;

    public static final Type BYTES_TYPE = mTypes.BYTES_TYPE;

    // ---------- the FOUNDATIONAL ALGEBRA VOCABULARY: the theories a type models ----------
    // These live with the instruction set, not with the category: the category is OPTIONAL (mounted only by
    // importing /m/math/cat), while a type's algebra is a fact about the type. The category renders them
    // (object::T>>theory, morphism::T.law); it does not own them.
    public static final fURI THEORY_TID = M_ISA_TID.extend("theory");
    public static final fURI RING_THEORY_TID = THEORY_TID.extend("ring_theory");
    public static final fURI GROUP_THEORY_TID = THEORY_TID.extend("group_theory");
    public static final fURI COMMUTATIVE_GROUP_THEORY_TID = THEORY_TID.extend("commutative_group_theory");
    public static final fURI MAGMA_THEORY_TID = THEORY_TID.extend("magma_theory");
    public static final fURI MONOID_THEORY_TID = THEORY_TID.extend("monoid_theory");
    public static final fURI COMMUTATIVE_MONOID_THEORY_TID = THEORY_TID.extend("commutative_monoid_theory");
    public static final fURI FIELD_THEORY_TID = THEORY_TID.extend("field_theory");
    public static final fURI RIG_THEORY_TID = THEORY_TID.extend("rig_theory");
    public static final fURI BOOLEAN_THEORY_TID = THEORY_TID.extend("boolean_theory");
    public static final fURI LATTICE_THEORY_TID = THEORY_TID.extend("lattice_theory");
    public static final fURI BOUNDED_LATTICE_THEORY_TID = THEORY_TID.extend("bounded_lattice_theory");
    public static final fURI SEMILATTICE_THEORY_TID = THEORY_TID.extend("semilattice_theory");
    public static final fURI NEAR_RING_THEORY_TID = THEORY_TID.extend("near_ring_theory");
    public static final fURI POSET_THEORY_TID = THEORY_TID.extend("poset_theory");
    public static final fURI GRAPH_THEORY_TID = THEORY_TID.extend("graph_theory");
    public static final fURI DIRECTED_GRAPH_THEORY_TID = THEORY_TID.extend("directed_graph_theory");
    public static final fURI DIRECTED_LABELED_GRAPH_THEORY_TID = THEORY_TID.extend("directed_labeled_graph_theory");
    public static final fURI BOOLEAN_GRAPH_THEORY_TID = THEORY_TID.extend("boolean_graph_theory");
    public static final fURI TENSOR_THEORY_TID = THEORY_TID.extend("tensor_theory");
    public static final fURI POLYNOMIAL_THEORY_TID = THEORY_TID.extend("polynomial_theory");
    public static final fURI ACTION_THEORY_TID = THEORY_TID.extend("action_theory");
    public static final fURI RIGHT_MONOID_ACTION_THEORY_TID = THEORY_TID.extend("right_monoid_action_theory");
    public static final fURI MONOID_ACTION_THEORY_TID = THEORY_TID.extend("monoid_action_theory");
    public static final fURI FORM_TID = M_ISA_TID.extend(FORM);
    public static final fURI THEORY_FORM_TID = M_ISA_TID.extend("theory_form");
    // THE THEORY FORMS (theory_form::T), the keys of a type's theory block: a theory's own name, or add_/mul_ and a
    // one-op theory's name. A second structure over the same sum is keyed by its operation's family and its theory's
    // name (Marko, 2026-12-11): uri's shuffle is a second product beside mult, its ring shuffle_ring. Every declaration
    // and every reader keys by these, never by a string literal
    public static final fURI RING_FORM = f("ring");
    public static final fURI RING_FORM_A = f("ring_a");
    public static final fURI RING_FORM_B = f("ring_b");
    public static final fURI FIELD_FORM = f("field");
    public static final fURI RIG_FORM = f("rig");
    public static final fURI BOOLEAN_FORM = f("boolean");
    public static final fURI LATTICE_FORM = f("lattice");
    public static final fURI NEAR_RING_FORM = f("near_ring");
    public static final fURI POSET_FORM = f("poset");
    public static final fURI ADD_GROUP_FORM = f("add_group");
    public static final fURI MUL_GROUP_FORM = f("mul_group");
    public static final fURI ADD_MONOID_FORM = f("add_monoid");
    public static final fURI MUL_MONOID_FORM = f("mul_monoid");
    public static final fURI ADD_COMMUTATIVE_MONOID_FORM = f("add_commutative_monoid");
    public static final fURI MUL_COMMUTATIVE_MONOID_FORM = f("mul_commutative_monoid");
    public static final fURI ADD_SEMILATTICE_FORM = f("add_semilattice");
    public static final fURI MUL_SEMILATTICE_FORM = f("mul_semilattice");
    public static final fURI FREE_GROUPOID_FORM = f("free_groupoid");
    public static final fURI GRAPH_FORM = f("graph");
    public static final fURI TENSOR_FORM = f("tensor");
    public static final fURI POLYNOMIAL_FORM = f("polynomial");
    public static final fURI ACTION_FORM = f("action");
    public static final fURI RIGHT_MONOID_ACTION_FORM = f("right_monoid_action");
    public static final fURI MONOID_ACTION_FORM = f("monoid_action");
    public static final fURI MONOID_ACTION_FORM_A = f("monoid_action_a");
    public static final fURI MONOID_ACTION_FORM_B = f("monoid_action_b");
    public static final fURI SHUFFLE_RIG_FORM = f("shuffle_rig");
    public static final fURI SHUFFLE_RING_FORM = f("shuffle_ring");
    public static final fURI SHUFFLE_MONOID_FORM = f("shuffle_monoid");
    public static final fURI SHUFFLE_COMMUTATIVE_MONOID_FORM = f("shuffle_commutative_monoid");
    public static final fURI HADAMARD_RING_FORM = f("hadamard_ring");
    public static final fURI HADAMARD_COMMUTATIVE_MONOID_FORM = f("hadamard_commutative_monoid");

    public static final Type INT_TYPE = mTypes.INT_TYPE;

    public static final Type REAL_TYPE = mTypes.REAL_TYPE;

    public static final Type STR_TYPE = mTypes.STR_TYPE;

    public static final Type URI_TYPE = mTypes.URI_TYPE;

    public static final Type REL_TYPE = mTypes.REL_TYPE;

    public static final Type LST_TYPE = mTypes.LST_TYPE;

    public static final Type REC_TYPE = mTypes.REC_TYPE;

    /**
     * Cache for fully resolved instructions when ALL arguments are literals (non-call objects).
     * Key: "lhsType|instBasePath|args" - includes lhs type, instruction name, and literal args
     * Value: The fully resolved instruction (safe to reuse since literal args don't depend on lhs)
     * Call args (inst, code, type) are NOT cached because they depend on the lhs value.
     */
    // Map<String, Inst> RESOLUTION_CACHE = new ConcurrentHashMap<>();
    // ThreadLocal<Boolean> REWRITE_MODE = ThreadLocal.withInitial(() -> false);

    public static final Type INST_TYPE = mTypes.INST_TYPE;

    public static final Type CODE_TYPE = mTypes.CODE_TYPE;
    public static final Type NOOBJ_TYPE = mTypes.NOOBJ_TYPE;

    public static final fURI CAUSE_INST_TID = M_ISA_INST_TID.extend("cause");
    public static final fURI NATIVE_INST_TID = M_ISA_INST_TID.extend("native");
    public static final fURI SERIALIZE_INST_TID = M_ISA_INST_TID.extend("serialize");
    public static final fURI ID_INST_TID = M_ISA_INST_TID.extend("id");
    public static final fURI DEDUP_INST_TID = M_ISA_INST_TID.extend("dedup");
    public static final fURI EXPLAIN_INST_TID = M_ISA_INST_TID.extend("explain");
    public static final fURI PROFILE_INST_TID = M_ISA_INST_TID.extend("profile");
    public static final fURI HAS_INST_TID = M_ISA_INST_TID.extend("has");
    public static final fURI EVAL_INST_TID = M_ISA_INST_TID.extend("eval");
    public static final fURI PARSE_INST_TID = M_ISA_INST_TID.extend("parse");
    public static final fURI FORK_INST_TID = M_ISA_INST_TID.extend("fork");
    public static final fURI CATCH_INST_TID = M_ISA_INST_TID.extend("catch");
    public static final fURI APPLY_INST_TID = M_ISA_INST_TID.extend("apply");
    public static final fURI START_INST_TID = M_ISA_INST_TID.extend("start");
    public static final fURI COUNT_INST_TID = M_ISA_INST_TID.extend("count");
    public static final fURI SUM_INST_TID = M_ISA_INST_TID.extend("sum");
    public static final fURI CC_INST_TID = M_ISA_INST_TID.extend("cc");
    public static final fURI CS_INST_TID = M_ISA_INST_TID.extend("cs");
    public static final fURI CP_INST_TID = M_ISA_INST_TID.extend("cp");
    public static final fURI PROD_INST_TID = M_ISA_INST_TID.extend("prod");
    public static final fURI MEAN_INST_TID = M_ISA_INST_TID.extend("mean");
    public static final fURI SUP_INST_TID = M_ISA_INST_TID.extend("sup");
    public static final fURI INF_INST_TID = M_ISA_INST_TID.extend("inf");
    public static final fURI MEET_INST_TID = M_ISA_INST_TID.extend("meet");
    public static final fURI JOIN_INST_TID = M_ISA_INST_TID.extend("join");
    public static final fURI POW_INST_TID = M_ISA_INST_TID.extend("pow");
    public static final fURI MOD_INST_TID = M_ISA_INST_TID.extend("mod");
    public static final fURI REDUCE_INST_TID = M_ISA_INST_TID.extend("reduce");
    public static final fURI NEG_INST_TID = M_ISA_INST_TID.extend("neg");
    public static final fURI CONV_INST_TID = M_ISA_INST_TID.extend("conv");
    public static final fURI ROT_INST_TID = M_ISA_INST_TID.extend("rot");
    public static final fURI REASSOC_INST_TID = M_ISA_INST_TID.extend("reassoc");
    public static final fURI CYCLE_INST_TID = M_ISA_INST_TID.extend("cycle");
    public static final fURI MULT_INST_TID = M_ISA_INST_TID.extend("mult");
    public static final fURI LINK_INST_TID = M_ISA_INST_TID.extend("link");
    public static final fURI SHUFFLE_INST_TID = M_ISA_INST_TID.extend("shuffle");
    public static final fURI HMULT_INST_TID = M_ISA_INST_TID.extend("hmult");
    public static final fURI DIV_INST_TID = M_ISA_INST_TID.extend("div");
    public static final fURI INV_INST_TID = M_ISA_INST_TID.extend("inv");
    public static final fURI ZERO_INST_TID = M_ISA_INST_TID.extend("zero");
    public static final fURI ONE_INST_TID = M_ISA_INST_TID.extend("one");
    public static final fURI PLUS_INST_TID = M_ISA_INST_TID.extend("plus");
    public static final fURI MINUS_INST_TID = M_ISA_INST_TID.extend("minus");
    public static final fURI NAME_INST_TID = M_ISA_INST_TID.extend("name");
    public static final fURI MAP_INST_TID = M_ISA_INST_TID.extend("map");
    public static final fURI MAPP_INST_TID = M_ISA_INST_TID.extend("mapp");
    public static final fURI FILTER_INST_TID = M_ISA_INST_TID.extend("filter");
    public static final fURI RANDOM_INST_TID = M_ISA_INST_TID.extend("random");
    public static final fURI SIDE_INST_TID = M_ISA_INST_TID.extend("side");
    public static final fURI TO_INST_TID = M_ISA_INST_TID.extend("to");
    public static final fURI FROM_INST_TID = M_ISA_INST_TID.extend("from");
    public static final fURI PURE_FROM_INST_TID = M_ISA_INST_TID.extend("pure_from");
    public static final fURI HASH_INST_TID = M_ISA_INST_TID.extend(HASH);
    public static final fURI REF_INST_TID = M_ISA_INST_TID.extend("ref");
    public static final fURI REL_PREFIX_STEPS_TID = LST_TID.poly(REL_TID.any().s(cInt.MAYBESOME()));
    public static final fURI URI_PREFIX_STEPS_TID = LST_TID.poly(URI_TID.any().s(cInt.MAYBESOME()));
    public static final fURI DERIV_INST_TID = M_ISA_INST_TID.extend("deriv");
    public static final fURI LOCALIZE_INST_TID = M_ISA_INST_TID.extend("localize"); // -<
    public static final fURI BRANCH_INST_TID = M_ISA_INST_TID.extend("branch"); // -<[]>-
    public static final fURI PARTITION_INST_TID = M_ISA_INST_TID.extend("partition");
    public static final fURI SPLIT_INST_TID = M_ISA_INST_TID.extend("split"); // -<
    public static final fURI CHOOSE_INST_TID = M_ISA_INST_TID.extend("choose"); // -<|
    public static final fURI MERGE_INST_TID = M_ISA_INST_TID.extend("merge");
    public static final fURI COMPOSE_INST_TID = M_ISA_INST_TID.extend("compose"); // a·b — serial composition (a then b)
    public static final fURI FILL_TID = M_ISA_INST_TID.extend("fill");
    public static final fURI FIND_TID = M_ISA_INST_TID.extend("find");
    public static final fURI RANGE_INST_TID = M_ISA_INST_TID.extend("range");
    public static final fURI WITHIN_INST_TID = M_ISA_INST_TID.extend("within");
    public static final fURI AUTO_INST_TID = M_ISA_INST_TID.extend("auto");
    public static final fURI AUTO_FROM_INST_TID = M_ISA_INST_TID.extend("auto_from");
    public static final fURI AUTO_TO_INST_TID = M_ISA_INST_TID.extend("auto_to");
    public static final fURI AUTO_AT_INST_TID = M_ISA_INST_TID.extend("auto_at");
    public static final fURI BLOCK_INST_TID = M_ISA_INST_TID.extend("block");
    public static final fURI RNG_INST_TID = M_ISA_INST_TID.extend("rng");
    public static final fURI DOM_INST_TID = M_ISA_INST_TID.extend("dom");
    public static final fURI TID_INST_TID = M_ISA_INST_TID.extend("tid");
    public static final fURI VID_INST_TID = M_ISA_INST_TID.extend("vid");
    public static final fURI TYPE_INST_TID = M_ISA_INST_TID.extend("type");
    public static final fURI GET_INST_TID = M_ISA_INST_TID.extend("get");
    public static final fURI THROW_INST_TID = M_ISA_INST_TID.extend("throw");
    public static final fURI AS_INST_TID = M_ISA_INST_TID.extend("as");
    public static final fURI REVERSE_INST_TID = M_ISA_INST_TID.extend("reverse");
    public static final fURI CLOSE_INST_TID = M_ISA_INST_TID.extend("close");
    public static final fURI REPEAT_INST_TID = M_ISA_INST_TID.extend("repeat");
    public static final fURI LOOP_INST_TID = M_ISA_INST_TID.extend("loop");
    public static final fURI PATH_INST_TID = M_ISA_INST_TID.extend("path");
    public static final fURI AT_INST_TID = M_ISA_INST_TID.extend("at");
    public static final fURI IS_INST_TID = M_ISA_INST_TID.extend("is");
    public static final fURI ISA_INST_TID = M_ISA_INST_TID.extend("isa");
    public static final fURI VERIFY_INST_TID = M_ISA_INST_TID.extend("verify");
    public static final fURI TEST_INST_TID = M_ISA_INST_TID.extend("test");
    public static final fURI SORTA_INST_TID = M_ISA_INST_TID.extend("sorta");
    public static final fURI OR_INST_TID = M_ISA_INST_TID.extend("or");
    public static final fURI AND_INST_TID = M_ISA_INST_TID.extend("and");
    public static final fURI EQ_INST_TID = M_ISA_INST_TID.extend("eq");
    public static final fURI NEQ_INST_TID = M_ISA_INST_TID.extend("neq");
    public static final fURI GT_INST_TID = M_ISA_INST_TID.extend("gt");
    public static final fURI ORDER_INST_TID = M_ISA_INST_TID.extend("order");
    public static final fURI KMERGE_INST_TID = M_ISA_INST_TID.extend("kmerge");
    public static final fURI LT_INST_TID = M_ISA_INST_TID.extend("lt");
    public static final fURI GTE_INST_TID = M_ISA_INST_TID.extend("gte");
    public static final fURI ARGS_INST_TID = M_ISA_INST_TID.extend("args");
    public static final fURI LTE_INST_TID = M_ISA_INST_TID.extend("lte");
    public static final fURI NOT_INST_TID = M_ISA_INST_TID.extend("not");
    public static final fURI TAKE_INST_TID = M_ISA_INST_TID.extend("take");
    public static final fURI SKIP_INST_TID = M_ISA_INST_TID.extend("skip");
    public static final fURI BARRIER_INST_TID = M_ISA_INST_TID.extend("barrier");
    public static final fURI REIFY_INST_TID = M_ISA_INST_TID.extend("reify");
    public static final fURI UNION_INST_TID = M_ISA_INST_TID.extend("union");
    public static final fURI SELECT_INST_TID = M_ISA_INST_TID.extend("select");
    public static final fURI ZIP_INST_TID = M_ISA_INST_TID.extend("zip");
    public static final fURI CASCADE_INST_TID = M_ISA_INST_TID.extend("cascade");
    public static final fURI REMOVE_INST_TID = M_ISA_INST_TID.extend("remove");
    public static final fURI UPDATE_INST_TID = M_ISA_INST_TID.extend("update");
    public static final fURI ACTIVE_INST_TID = M_ISA_INST_TID.extend(ACTIVE);
    public static final fURI INACTIVE_INST_TID = M_ISA_INST_TID.extend(INACTIVE);
    public static final fURI GROUP_INST_TID = M_ISA_INST_TID.extend("group");
    public static final fURI ELSE_INST_TID = M_ISA_INST_TID.extend("else");
    public static final fURI END_INST_TID = M_ISA_INST_TID.extend("end");
    public static final fURI IMPORT_INST_TID = M_ISA_INST_TID.extend("import");
    public static final fURI SOURCE_INST_TID = M_ISA_INST_TID.extend("source");
    public static final fURI SWAP_INST_TID = M_ISA_INST_TID.extend("swap");
    public static final fURI PRINT_INST_TID = M_ISA_INST_TID.extend("print");
    public static final fURI PRINTLN_INST_TID = M_ISA_INST_TID.extend("println");
    public static final fURI LSHIFT_INST_TID = M_ISA_INST_TID.extend("lshift");
    public static final fURI RSHIFT_INST_TID = M_ISA_INST_TID.extend("rshift");
    public static final fURI MATH_INST_TID = M_ISA_INST_TID.extend("math");
    public static final fURI LIMIT_INST_TID = M_ISA_INST_TID.extend("limit");
    public static final fURI PATH_TID = M_ISA_INST_TID.extend("path");
    public static final fURI Q_INST_TID = M_ISA_INST_TID.extend("q");
    public static final fURI URI_C_TID = M_ISA_INST_TID.extend("uri:c");
    public static final fURI LCASE_INST_TID = M_ISA_INST_TID.extend("lcase");
    public static final fURI UCASE_INST_TID = M_ISA_INST_TID.extend("ucase");
    public static final fURI SCHEME_INST_TID = M_ISA_INST_TID.extend("scheme");
    public static final fURI AUTHORITY_INST_TID = M_ISA_INST_TID.extend("authority");
    public static final fURI HOST_INST_TID = M_ISA_INST_TID.extend("host");
    public static final fURI PORT_INST_TID = M_ISA_INST_TID.extend("port");
    public static final fURI REWRITER_TYPE_TID = f("/m/sys/rewriter");
    /// ////////////
    /// ////////////
    public static final fURI POLY_TID = M_ISA_TID.extend("poly");
    public static final fURI MONO_TID = M_ISA_TID.extend("mono");
    public static final fURI NUM_TID = M_ISA_TID.extend("num");

    public static final fURI MEM_SPACE_TID = M_ISA_TID.extend("space").extend("memspace");
    public static Type MEM_SPACE_TYPE;
    public static Type REGEX_TYPE;
    public static final fURI REGEX_TID = STR_TID.extend("rx");

    public static final Type ALL_TYPE = TypeBuilder.build().tid(ALL).vid(ALL).create();
    public static final Type ALL_MAYBE_TYPE = TypeBuilder.build().tid(ALL.maybe()).vid(ALL.maybe()).create();
    public static final Type ANY_TYPE = TypeBuilder.build().tid(ANY_TID).vid(ANY_TID).create();
    // Each type lists its labels in a single branched fURI.
    public static final Type LAW_TYPE = TypeBuilder.build().tid(URI_TID).vid(LAW_TID)
            .isaPredicate(uri(fURI.Helper.sum(Arrays.stream(Law.values()).map(law -> f(law.name()))))).create();
    public static final Type FORM_TYPE = TypeBuilder.build().tid(URI_TID).vid(FORM_TID)
            .isaPredicate(uri(fURI.Helper.sum(Arrays.stream(Inst.Form.values()).map(form -> f(form.name()))))).create();
    /**
     * THE ALGEBRAIC THEORIES ARE /m's (Marko, 2026-11-08): the core types declare their algebras over them (int's ring,
     * add_group, …), and every instruction set inherits them for its own types; the category instruction set keeps
     * category theory (adjunctions, pullbacks, products, …). A theory is a named tuple of roles (role => op or element),
     * and {@code theory::T} is their nominal super-type.
     * <p>
     * A THEORY'S LAWS AND RULES ARE ITS OWN DATA (Marko, 2026-11-08). {@code ?decq} holds what is declared ABOUT a type
     * (int's algebras, an instruction's claims), but a theory is itself data about types, so what it uses to do its job
     * sits in its definition beside its roles: the roles are its fields (templates), its {@code rewrite} rules its methods
     * (what to do with those templates), and its {@code law} battery the process laws an instance of it entails. Both
     * are the theory's, never an instance's, so they sit under optional keys no instance carries ({@code MObj} checks a
     * theory instance built at runtime against its theory). The batteries, each defensible on its own terms:
     * <ul>
     *   <li>MONOID — an associative operation with an identity: {@code monoidic} + {@code unit}; its identity drops out,
     *       {@code op(id) ⇝ ε}.</li>
     *   <li>COMMUTATIVE_MONOID — the monoid's laws plus {@code commutative}: lst under concatenation is not one (append is
     *       ordered), rec under deep merge is (merge is keyed).</li>
     *   <li>GROUP — a monoid with inverses: those two + {@code inverse} ({@code a·a⁻¹ = a⁻¹·a = id}).</li>
     *   <li>RING — an abelian additive group and a multiplicative monoid distributing over it. The battery is FLAT — a law
     *       is not attributed to a role — so a type-level analysis answers {@code commutative}, the +'s law,
     *       uncheckable on the operation a ring binds as its mul (rec's traversal join), while an operation another instance
     *       binds as its op (code's compose, under mul_monoid) is held to all of it.</li>
     *   <li>FIELD — a commutative ring whose non-zero elements are a multiplicative group: the ring's laws, the extra
     *       structure being the {@code inv} role.</li>
     *   <li>RIG — monoids with distributivity and an absorbing zero, {@code absorbing} ({@code 0·a = a·0 = 0}), which
     *       only additive inverses derive, so the rig states it; no {@code inverse} (a ring adds it), and no
     *       {@code idempotent} (nat is a rig and is not idempotent).</li>
     *   <li>BOOLEAN — a complemented distributive lattice: commutative idempotent monoids, distributivity,
     *       {@code involution} for the complement and {@code complement} for {@code b∧¬b = ⊥}, {@code b∨¬b = ⊤}.</li>
     *   <li>LATTICE / SEMILATTICE — join and meet are each an idempotent commutative monoid.</li>
     *   <li>NEAR_RING — one-sided distributivity only; its signature declares no identity and no inverse, and
     *       {@code semi_right_distributive} is an instruction claim about reducers (Thm 19), not an axiom (Thm 18).</li>
     *   <li>POSET — {@code poset}: the carrier is ordered, and its comparisons are the order's. Its one role, {@code order},
     *       is a projection, not an operation, so the law is judged over the type (AlgebraTool's poset handler), never
     *       over one instruction. The order it states, {@code x ≤ y ⇔ order(x) ≤ order(y)}, is a preorder whose ties
     *       are what the projection merges, and its image is the partial order.</li>
     *   <li>ACTION — two-sorted, scalars acting on a carrier: {@code action} ({@code (x·s)·t = x·(st)}),
     *       {@code unit} ({@code x·1 = x}), {@code absorbing} ({@code 0·s = 0}), and distributivity on both sides, over
     *       the carrier's sum and over the scalars'. No {@code monoidic}: the action is no operation of one carrier.</li>
     *   <li>RIGHT_MONOID_ACTION — a monoid acts on a set X. Its identity fixes each x and its product
     *       composes successive actions in execution order. X needs no addition or zero.</li>
     *   <li>MONOID_ACTION — the ACTION with no sum of scalars: {@code action} ({@code (x·s)·t = x·(s∘t)}, the
     *       product the op of the scalars' monoid its {@code monoid} role names by form), {@code unit},
     *       {@code absorbing}, and distributivity over the carrier's sum alone. Its {@code one} is of the carrier, the
     *       identity function the identity scalar (the monoid's {@code id}) acts as. uri's rotation is one: the integers
     *       act through their {@code add_monoid}, and {@code id()} is its one.</li>
     * </ul>
     */
    public static final Type THEORY_TYPE = TypeBuilder.build().tid(REC_TID).vid(THEORY_TID,
                                                                                "the nominal super-type of the algebraic theories: a theory names its operations by role, e.g. \\(\\mathrm{ring} \\mapsto \\{\\mathrm{add}, \\mathrm{mul}, \\mathrm{zero}, \\mathrm{one}\\}\\)")
            .isaPredicate(rec(uri(LAW).maybe().asUri(), T(LST_TID.poly(LAW_TID.s(cInt.C_SOME))),
                              uri(THEORY).maybe(), rec(URI_TYPE, REC_TYPE), uri("sort").maybe(), LST_TYPE, uri(RULE).maybe(), rec(URI_TYPE, LST_TYPE))).create();
    // A THEORY'S LAW BATTERY AND ITS REWRITE RULES ARE THE THEORY'S OWN DATA: an instance rec carries the theory's
    // roles (e.g. add/mul/zero/one) and never its `law` or `rewrite` slots, so those keys are OPTIONAL in the structure an
    // instance is held to. The battery is read from the type (TheoryHelper.stated), never matched against the value.
    public static final Type RING_THEORY_TYPE = TypeBuilder.build().tid(RIG_THEORY_TID).vid(RING_THEORY_TID,
                                                                                            "the theory of rings \\(\\langle R, +, \\cdot, 0, 1 \\rangle\\): \\(+\\) an abelian group, \\(\\cdot\\) a monoid, distributive on both sides: \\(a \\cdot (b + c) = a \\cdot b + a \\cdot c\\) and \\((a + b) \\cdot c = a \\cdot c + b \\cdot c\\)")
            .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(LAW).maybe(),
                              laws(Law.inverse), uri(THEORY).maybe(),
                              rec(uri(ADD_GROUP_FORM), rec(uri(TYPE), uri(COMMUTATIVE_GROUP_THEORY_TID), uri(ROLE),
                                                           rec(uri(OP), uri(ADD), uri(ID), uri(ZERO), uri(INV), lst(uri(ADD_GROUP_FORM), uri(INV))))))).create();
    public static final Type GROUP_THEORY_TYPE = TypeBuilder.build().tid(MONOID_THEORY_TID).vid(GROUP_THEORY_TID,
                                                                                                "the theory of groups \\(\\langle G, \\cdot, 1, {}^{-1} \\rangle\\): \\(g \\cdot g^{-1} = g^{-1} \\cdot g = 1\\)")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(INV), INST_TYPE, uri(LAW).maybe(),
                              laws(Law.inverse),
                              uri(RULE).maybe(), groupRules(),
                              // an element and its inverse cancel on either side, a·a⁻¹ = 1 and a⁻¹·a = 1, in the theory's own
                              // role names over a named operand: op(inv(a)) binds the instruction DEFINED that way (minus ≡
                              // plus∘neg, div ≡ mult∘inv), so int's add_group gives plus(a)·minus(a) and minus(a)·plus(a)
                              uri(REWRITE).maybe(), lst(rec(MCode.code(List.of(instB(f(OP), lst(T(ALL, f("a"), null, null))),
                                                                               instB(f(OP), lst(instB(f(INV), lst(T(ALL, f("a"), null, null))))))),
                                                            MCode.code(List.<Inst>of())), rec(MCode.code(
                            List.of(instB(f(OP), lst(instB(f(INV), lst(T(ALL, f("a"), null, null))))),
                                    instB(f(OP), lst(T(ALL, f("a"), null, null))))), MCode.code(List.<Inst>of())))))
            .create();
    public static final Type MAGMA_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID)
            .vid(MAGMA_THEORY_TID, "a binary operation with exactly one result in its carrier")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(LAW).maybe(), laws(Law.magmadic),
                              uri(RULE).maybe(), rec(uri(Law.magmadic.name()), magmaMotifs()))).create();
    public static final Type MONOID_THEORY_TYPE = TypeBuilder.build().tid(MAGMA_THEORY_TID).vid(MONOID_THEORY_TID,
                                                                                                "the theory of monoids \\(\\langle M, \\cdot, 1 \\rangle\\): \\(m \\cdot 1 = 1 \\cdot m = m\\) and \\((m \\cdot n) \\cdot p = m \\cdot (n \\cdot p)\\)")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(LAW).maybe(), laws(Law.monoidic, Law.unit),
                              uri(RULE).maybe(), rec(monoidRules()),
                              // the monoid's identity drops out, op(id) ⇝ ε, in the theory's own role names: every monoid
                              // instance binds op and id (Law.Helper.bind)
                              uri(REWRITE).maybe(),
                              lst(rec(MCode.code(List.of(instB(f(OP), lst(uri(ID))))), MCode.code(List.<Inst>of()))))).create();
    public static final Type COMMUTATIVE_MONOID_THEORY_TYPE = TypeBuilder.build().tid(MONOID_THEORY_TID)
            .vid(COMMUTATIVE_MONOID_THEORY_TID,
                 "the theory of commutative monoids \\(\\langle M, \\cdot, 1 \\rangle\\): a monoid whose operation commutes, \\(m \\cdot n = n \\cdot m\\)")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(LAW).maybe(),
                              laws(Law.commutative), uri(RULE).maybe(), commutativeRules())).create();
    public static final Type COMMUTATIVE_GROUP_THEORY_TYPE = TypeBuilder.build().tid(GROUP_THEORY_TID)
            .vid(COMMUTATIVE_GROUP_THEORY_TID, "a group whose operation commutes")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID), ALL_TYPE, uri(INV), INST_TYPE,
                              uri(LAW).maybe(), laws(Law.commutative), uri(RULE).maybe(), commutativeRules())).create();
    public static final Type FIELD_THEORY_TYPE = TypeBuilder.build().tid(RING_THEORY_TID).vid(FIELD_THEORY_TID,
                                                                                              "the theory of fields \\(\\langle F, +, \\cdot, 0, 1, {}^{-1} \\rangle\\): a commutative ring where every non-\\(0\\) element has a multiplicative inverse, \\(x \\cdot x^{-1} = 1\\)")
            .isaPredicate(
                    rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE, uri(INV),
                        INST_TYPE, uri(LAW).maybe(),
                        laws(Law.commutative, Law.unit, Law.inverse), uri(RULE).maybe(), fieldRules())).create();
    public static final Type RIG_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(RIG_THEORY_TID,
                                                                                       "the theory of rigs (semirings) \\(\\langle S, +, \\cdot, 0, 1 \\rangle\\): a commutative additive monoid and a multiplicative monoid, with \\(\\cdot\\) distributive over \\(+\\) and \\(0\\) absorbing, \\(0 \\cdot a = a \\cdot 0 = 0\\); additive inverses are not required")
            .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(LAW).maybe(),
                              laws(Law.monoidic, Law.unit, Law.commutative, Law.absorbing, Law.left_distributive,
                                   Law.right_distributive),
                              uri(RULE).maybe(), rigRules()))
            .create();
    public static final Type BOOLEAN_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(BOOLEAN_THEORY_TID,
                                                                                           "the theory of Boolean algebras \\(\\langle B, \\lor, \\land, \\lnot, 0, 1 \\rangle\\): a complemented distributive lattice, \\(b \\lor \\lnot b = 1\\) and \\(b \\land \\lnot b = 0\\)")
            .isaPredicate(
                    rec(uri(OR), INST_TYPE, uri(AND), INST_TYPE, uri(NOT), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE),
                        ALL_TYPE, uri(LAW).maybe(),
                        laws(Law.monoidic, Law.unit, Law.commutative, Law.idempotent, Law.involution,
                             Law.complement, Law.absorption, Law.left_distributive, Law.right_distributive), uri(RULE).maybe(), booleanRules(),
                        uri(THEORY).maybe(), rec(uri("and_magma"), magmaBinding(AND), uri("or_magma"), magmaBinding(OR),
                                                 uri("bounded_lattice"), rec(uri(TYPE), uri(BOUNDED_LATTICE_THEORY_TID), uri(ROLE),
                                                                             rec(uri(MEET), uri(AND), uri(JOIN), uri(OR), uri(TOP), uri(ONE), uri(BOTTOM), uri(ZERO)))))).create();
    public static final Type LATTICE_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(LATTICE_THEORY_TID,
                                                                                           "a lattice has a meet and a join, each associative, commutative and idempotent, with both absorption identities")
            .isaPredicate(rec(uri(MEET), INST_TYPE, uri(JOIN), INST_TYPE, uri(BOTTOM).maybe(), ALL_TYPE, uri(TOP).maybe(), ALL_TYPE,
                              uri(LAW).maybe(), laws(Law.monoidic, Law.commutative, Law.idempotent, Law.absorption, Law.poset),
                              uri(RULE).maybe(), latticeOrderRules(),
                              uri(THEORY).maybe(), rec(uri("meet_semilattice"), semilatticeBinding(MEET, TOP),
                                                       uri("join_semilattice"), semilatticeBinding(JOIN, BOTTOM)))).create();
    public static final Type BOUNDED_LATTICE_THEORY_TYPE = TypeBuilder.build().tid(LATTICE_THEORY_TID).vid(BOUNDED_LATTICE_THEORY_TID,
                                                                                                           "a lattice with a greatest element (the meet identity) and a least element (the join identity)")
            .isaPredicate(rec(uri(MEET), INST_TYPE, uri(JOIN), INST_TYPE, uri(TOP), ALL_TYPE, uri(BOTTOM), ALL_TYPE,
                              uri(LAW).maybe(), laws(Law.unit))).create();
    public static final Type SEMILATTICE_THEORY_TYPE = TypeBuilder.build().tid(MAGMA_THEORY_TID).vid(SEMILATTICE_THEORY_TID,
                                                                                                     "an associative, commutative, idempotent operation, with an identity when one is supplied")
            .isaPredicate(rec(uri(OP), INST_TYPE, uri(ID).maybe(), ALL_TYPE, uri("join_order").maybe(), BOOL_TYPE, uri(LAW).maybe(),
                              laws(Law.monoidic, Law.commutative, Law.idempotent, Law.poset), uri(RULE).maybe(), semilatticeRules(),
                              uri(THEORY).maybe(), rec(uri("commutative_monoid").maybe().asUri(), rec(uri(TYPE), uri(COMMUTATIVE_MONOID_THEORY_TID),
                                                                                                      uri(ROLE), rec(uri(OP), uri(OP), uri(ID), uri(ID))),
                                                       uri("poset"), rec(uri(TYPE), uri(POSET_THEORY_TID), uri(ROLE),
                                                                         rec(uri(LEQ), orderBinding(LEQ), uri(GEQ), orderBinding(GEQ)))))).create();
    public static final Type NEAR_RING_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(NEAR_RING_THEORY_TID,
                                                                                             "the theory of near-rings \\(\\langle N, +, \\cdot, 0 \\rangle\\): \\(+\\) a group, \\(\\cdot\\) a semigroup, one-sided distributivity, no multiplicative \\(1\\) (reserved for barrier types)")
            .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(LAW).maybe(),
                              laws(Law.monoidic, Law.left_distributive))).create();
    // A TYPE STATES ITS ORDER ONCE (Marko, 2026-12-02): its order role is the projection the comparator reads
    // (CommonUtil.ObjComparator), so gt/gte/lt/lte and order/kmerge/sup/inf compare any type that declares one, and a
    // type that declares none cannot be compared. A projection that merges objs orders them as equals: two zones'
    // written forms of one instant are each at least the other
    public static final Type POSET_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(POSET_THEORY_TID,
                                                                                         "a partial order given by binary leq or geq predicates, or by a unary order projection for the comparator")
            .isaPredicate(rec(uri(ORDER).maybe().asUri(), INST_TYPE, uri(LEQ).maybe(), INST_TYPE, uri(GEQ).maybe(), INST_TYPE,
                              uri(LAW).maybe(), laws(Law.poset), uri(RULE).maybe(), posetRules())).create();

    // THE GRAPH THEORIES ARE VERTEX/EDGE DISTINCTIONS (Marko, 2026-12-28: "all graph_theories will be vertex/edge
    // distinctions. they have to be"): two sorts, vertices V and edges E, and a labeled graph's labels L, so no role
    // works on both sorts. Every edge has two ends, so no theory states its arity; the root assumes no direction ("we
    // can't assume directed in graph_theory"), and the hierarchy is a simple one ("hopefully we can simplify our
    // graph_theory hierarchy (its a bit over the top)" ... "okay. I like it."): graph_theory > directed_graph_theory, and
    // directed_labeled_graph_theory and boolean_graph_theory each refine the directed one
    public static final Type GRAPH_THEORY_TYPE = graphTheory(THEORY_TID, GRAPH_THEORY_TID,
                                                             "the theory of graphs over two sorts, vertices and edges, every edge joining two vertices in no stated direction, a loop its one vertex twice: adjV returns a vertex's adjacent vertices, incE its incident edges and incV an edge's incident vertices. incE and incV are converses, counting multiplicity, so a loop is incident twice, and a vertex's adjacent vertices are its incident edges' incident vertices, the vertex itself once less for each incident edge",
                                                             Law.incidence);
    public static final Type DIRECTED_GRAPH_THEORY_TYPE = graphTheory(GRAPH_THEORY_TID, DIRECTED_GRAPH_THEORY_TID,
                                                                      "a graph whose every edge has one tail and one head: outE and inE return a vertex's out-edges and in-edges, outV and inV an edge's tail and head, and out and in a vertex's out-adjacent and in-adjacent vertices. The graph's steps are their sums, incE = outE + inE, incV = outV + inV and adjV = out + in, each direction's edge and end steps are converses, and out composes outE then inV, in composes inE then outV",
                                                                      Law.directed_incidence);
    public static final Type DIRECTED_LABELED_GRAPH_THEORY_TYPE = graphTheory(DIRECTED_GRAPH_THEORY_TID, DIRECTED_LABELED_GRAPH_THEORY_TID,
                                                                              "a directed graph whose every edge has exactly one label, label, of a third sort. Every step takes zero or more labels, none meaning every edge: an edge step keeps the edges that carry one of them, an edge's end steps return its ends only when it carries one, and out, in and adjV follow the matching edges",
                                                                              Law.labeled_incidence);
    public static final Type BOOLEAN_GRAPH_THEORY_TYPE = graphTheory(DIRECTED_GRAPH_THEORY_TID, BOOLEAN_GRAPH_THEORY_TID,
                                                                     "a directed graph with at most one edge for each ordered pair of vertices",
                                                                     Law.boolean_adjacency);

    // A tensor product retains each intermediate vertex of a composed traversal.
    public static final Type TENSOR_THEORY_TYPE = TypeBuilder.build().tid(RIG_THEORY_TID).vid(TENSOR_THEORY_TID,
                                                                                              "the theory of traversal tensors \\(\\langle T, +, \\cdot, 0, 1, {}^{\\top} \\rangle\\): an involutive rig whose product keeps the traversals it composes, the join vertex staying in the traversal, \\([a \\Rightarrow b] \\cdot [b \\Rightarrow c] = [a \\Rightarrow b \\Rightarrow c]\\), where a relation's keeps only their ends; \\(+\\) the union, \\(1\\) the diagonal, and \\({}^{\\top}\\) the converse, which reverses every traversal, \\(T^{\\top\\top} = T\\) and \\((S \\cdot T)^{\\top} = T^{\\top} \\cdot S^{\\top}\\)")
            .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(CONVERSE), INST_TYPE, uri(LAW).maybe(),
                              laws(Law.involution, Law.anti_distributive), uri(RULE).maybe(), tensorRules())).create();
    // THE POLYNOMIAL THEORY (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >- single_polynomial") is a
    // ring whose summands are orthogonal (Marko, 2026-12-18: "if you have a ring with orthogonal summands, then you have
    // an instance of polynomial_theory"). Its roles take algebra's names, as add and mul do (Marko: "whatever the algebra
    // names are"): expand, the split instruction (-<), multiplies a polynomial out into the stream of its monomials, and
    // factor, the merge instruction (>-), or sum() for a lst, whose >- spills its slots, its inverse ("The inverse of
    // expansion is factoring"), gathers such a stream
    // back into one polynomial, common factors pulled out (x/a + x/b is x/{a,b}) and like terms added, each in its own
    // carrier. Its laws beyond the ring's are injective, as factor undoes expand, and orthogonal, as its summands never
    // interfere, each stated in the theory's role names (polynomialRules) and judged by them (AlgebraTool.polynomial)
    public static final Type POLYNOMIAL_THEORY_TYPE = TypeBuilder.build().tid(RING_THEORY_TID).vid(POLYNOMIAL_THEORY_TID,
                                                                                                   "the theory of polynomials \\(\\langle P, +, \\cdot, 0, 1, \\mathrm{expand}, \\mathrm{factor} \\rangle\\): a ring whose summands are orthogonal, expand multiplying a polynomial out into its monomials and factor, its inverse, gathering them into one polynomial, common factors pulled out: \\(\\mathrm{factor}(\\mathrm{expand}(p)) = p\\), a monomial is its own one summand, and the summands of \\(p + q\\) are those of \\(p\\) and of \\(q\\), like terms adding")
            .isaPredicate(rec(uri(ADD), INST_TYPE, uri(MUL), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(EXPAND), INST_TYPE, uri(FACTOR), INST_TYPE, uri(LAW).maybe(),
                              laws(Law.injective, Law.orthogonal), uri(RULE).maybe(), polynomialRules())).create();
    // THE ACTION THEORY (Marko, 2026-12-10) is two-sorted, the first theory that is: scalars with a sum of their own act
    // on a carrier by additive maps, as a semiring does on a semimodule (a monoid action keeps no sum of scalars, the
    // monoid action theory beside it). Its roles are the action, the carrier's
    // sum and zero, and the scalars' one; its laws are the action's (the scalars' product read through the action), its
    // unit, the zero it absorbs, and its distributivity on both sides, over the carrier's sum and over the scalars'. uri
    // declares it, its masks acting on its data (select?uri<=uri[lst], Uri.Helper.select), and AlgebraTool judges it over
    // the carrier's two elements and two scalars of the sort the action's argument declares
    public static final Type ACTION_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(ACTION_THEORY_TID,
                                                                                          "the theory of semimodule actions \\(\\langle X, S, \\cdot, +, 0, 1 \\rangle\\): scalars \\(S\\), a monoid with a sum of its own, acting on \\(X\\) by additive maps, \\(x \\cdot 1 = x\\), \\((x \\cdot s) \\cdot t = x \\cdot (st)\\), \\((x + y) \\cdot s = x \\cdot s + y \\cdot s\\), \\(x \\cdot (s + t) = x \\cdot s + x \\cdot t\\) and \\(0 \\cdot s = 0\\)")
            .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(ADD), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(MONOID).maybe(), URI_TYPE, uri("scalar_add"), INST_TYPE,
                              uri("sort").maybe(), lst(lst(uri("X"), uri("a"), uri("b")), lst(uri("S"), uri("s"), uri("t"))),
                              uri(LAW).maybe(), laws(Law.action, Law.unit, Law.absorbing, Law.left_distributive, Law.right_distributive),
                              uri(RULE).maybe(), actionRules(), uri(THEORY).maybe(), rec(uri("monoid_action"),
                                                                                         rec(uri(TYPE), uri(MONOID_ACTION_THEORY_TID), uri(ROLE),
                                                                                             rec(uri(MONOID), uri(MONOID), uri(ACTION), uri(ACTION), uri(ADD), uri(ADD),
                                                                                                 uri(ZERO), uri(ZERO), uri(ONE), instLambda("carrier_identity", REC_TID, INST_TID,
                                                                                                                                            (instance, factory) -> id_().tryToInst())))))).create();

    /*
     * /m's REWRITES, ONE PER RULE (Marko, 2026-11-10) — a rewrite is a simple, semantically specific alteration, turned
     * on and off by adding it to or removing it from the machine's rewrite pool, so the pool is the table: each rule is
     * its own rewrite, and path::T draws one edge per rule. A rule rewrite's declared ARGUMENT is its rules alone
     * (Marko, 2026-11-13: no key): a value, not a type, so it resolves with its rules already bound and no type
     * resolution takes place (InstSet.Helper.rewriter). Its BODY is where they hold, the gate it hands Law.Helper.rewrite
     * with them, written beside the rule rather than picked by a key:
     * - a LAW's rule is stated in the name op, the instruction whose claim states the law, and the law's claimants bind
     *   op (Law.Helper.claimed); the gate reads the law at the chain's carrier;
     * - a FORM's rule is stated over a named hole, and the gate asks that the operation of what the hole captured declares
     *   the form;
     * - a PLAIN rule applies as it stands, and a ${...} template in its change computes an argument from the names the run
     *   bound.
     */

    /**
     * {@code map_nest} — a PLAIN rule: a map of a map is the map, whatever it maps. map hands each obj to its argument one
     * at a time, so the outer map adds nothing: {@code map(map(+2)) ⇝ map(+2)}, and {@code form_map_unwrap} unwraps the
     * rest. A pattern's map states map's own endpoints, maybe in ({@code #{?}}) and any number out ({@code #{*}}, Marko,
     * 2026-11-17: {@code map?B{*}<=A{?}}), so a RESOLVED map ({@code map?/m/int{*}<=...}) tests it too: an endpoint a
     * pattern leaves out reads as {@code #}, which an {@code int{*}} is not, and a pattern stating the old {@code #{?}}
     * out held no map at all once map's range was {@code {*}}. It is its own rule, not the mapper's: map's form is
     * {@code standard}, its {@code {?} ⇒ {*}} structure no mapper's, since what it hands on is what its argument does
     * ({@code map(is(gt(1)))} filters).
     */
    public static final Rec MAP_NEST = rec(MCode.code(List.of(instB(MAP_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()),
                                                                    lst(instB(MAP_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(T(ALL, f("f"), null, null))))))),
                                           MCode.code(List.of(instB(MAP_INST_TID, lst(T(ALL, f("f"), null, null))))));

    /**
     * {@code form_map_unwrap} — a FORM rule (Marko, 2026-11-09: mapper only): a mapping of a mapper is the mapper. Its hole
     * ranges over the form, so {@code map(f)} unwraps where the operation of f, an instruction or the op symbol a chain
     * carries before resolution ({@code map(neg)}), declares the mapper form. {@code map(neg) ⇝ neg()}, while
     * {@code map(sum())} stays.
     * FOR ANY FUNCTION, not just mapper forms, it is the same rule applied as it stands, with no gate, or in Java
     * {@code rec(MCode.code(List.of(instB(MAP_INST_TID, lst(T(ALL, f("f"), null, null))))), T(ALL, f("f"), null, null))}.
     * That is the Java fold the mapper rule replaced, and it is unsound for a function that consumes the stream:
     * {@code {1,2,3}.map(sum())} sums each element alone, {@code {1,2,3}}, while {@code {1,2,3}.sum()} is 6.
     */
    public static final Rec FORM_MAP_UNWRAP = rec(MCode.code(
                                                          List.of(instB(MAP_INST_TID.dom(ALL.maybe()).rng(ALL.maybeSome()), lst(T(ALL, f("f"), null, null))))),
                                                  T(ALL, f("f"), null, null));

    /**
     * {@code law_involution} — an involution pair drops out, {@code op·op ⇝ ε}, where the operation is an involution at the
     * chain's carrier, or the carrier's additive-group inverse.
     */
    public static final Rec LAW_INVOLUTION =
            rec(MCode.code(List.of(instB(f(OP), lst()), instB(f(OP), lst()))), MCode.code(List.<Inst>of()));

    /**
     * {@code law_idempotent} — an idempotent pair is one, {@code op·op ⇝ op}, where the operation is declared idempotent at
     * the chain's carrier. The claimant's term fixes the pair's operands equal.
     */
    public static final Rec LAW_IDEMPOTENT = rec(MCode.code(List.of(instB(f(OP), lst()), instB(f(OP), lst()))),
                                                 MCode.code(List.of(instB(f(OP), lst()))));

    /**
     * {@code law_monoidic} — a fold of a fold is the fold, {@code op·op ⇝ op}, for a reducer or join declared monoidic at
     * the chain's carrier. Its rule is idempotent's, {@code op·op ⇝ op}: what tells the two apart is the law whose claimants
     * bind {@code op} and the gate that reads it.
     */
    public static final Rec LAW_MONOIDIC = rec(MCode.code(List.of(instB(f(OP), lst()), instB(f(OP), lst()))),
                                               MCode.code(List.of(instB(f(OP), lst()))));

    /**
     * {@code law_poset} — two filters on one comparison are the filter on the stricter bound,
     * {@code x > a ∧ x > b ⇔ x > max(a, b)}. The comparison decides which bound that is, not its name, so the gate
     * evaluates it (law_poset's gate): a rule holds where the bound it keeps, b, is ordered past a or equals it.
     * The pair is stated both ways round, so the bound kept is the second (b second) or the first (b first). Only filters
     * compose: a bare comparison answers a bool, and {@code x.gt(a).gt(b)} compares that bool with b.
     */
    public static final Rec LAW_POSET = rec(MCode.code(
                                                    List.of(instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("a"), null, null))))),
                                                            instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))),
                                            MCode.code(List.of(instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))), MCode.code(
                    List.of(instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))),
                            instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("a"), null, null))))))),
                                            MCode.code(List.of(instB(IS_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))), MCode.code(
                    List.of(instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("a"), null, null))))),
                            instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))),
                                            MCode.code(List.of(instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))), MCode.code(
                    List.of(instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))),
                            instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("a"), null, null))))))),
                                            MCode.code(List.of(instB(FILTER_INST_TID, lst(instB(f(OP), lst(T(ALL, f("b"), null, null))))))));

    /**
     * {@code law_absorbing} — an absorbing op is a constant of the chain, so a run before it that cannot change what it
     * answers is dead code, {@code …·g·zero ⇝ …·zero}. The run is a SPANNED element (Marko, 2026-11-09:
     * {@code {span}inst{point}}), {@code {+}#{*}<=#{*}({*}#::T)}: one or more instructions of any name, endpoints and
     * arguments, laid over the chain as a lst type's entries are laid over its indices. The longest run is tried first,
     * and one the gate refuses (the seed, an effectful instruction, a filter before a strict op) gives way to a shorter
     * one (law_absorbing's gate).
     */
    public static final Rec LAW_ABSORBING = rec(MCode.code(
                                                        List.of(instB(ALL.s(cInt.SOME()).dom(ALL.maybeSome()).rng(ALL.maybeSome()),
                                                                      lst(T(ALL.s(cInt.MAYBESOME()), null, null, null))), instB(f(OP), lst()))),
                                                MCode.code(List.of(instB(f(OP), lst()))));

    /**
     * {@code else_after_count} — a PLAIN rule: no claimant to bind and no gate. count is total, so an else after it is dead
     * code.
     */
    public static final Rec ELSE_AFTER_COUNT =
            rec(MCode.code(List.of(instB(COUNT_INST_TID, lst()), instB(ELSE_INST_TID, lst(T(ALL))))),
                MCode.code(List.of(instB(COUNT_INST_TID, lst()))));

    // The declaration and the literal rewrite share one equation. Only the lhs tests the argument types.
    static final Code RANGE_LHS = MCode.code(List.of(instB(RANGE_INST_TID, lst(T(INT_TID, f("i"), null, null), T(INT_TID, f("n"), null, null)))));
    static final Code RANGE_RHS = MCode.code(List.of(instB(SKIP_INST_TID, lst(T(ALL, f("i"), null, null))),
                                                   instB(TAKE_INST_TID, lst(T(ALL, f("n"), null, null)))));

    /**
     * {@code range_skip_take} — a PLAIN rule: a window is a skip and a take, {@code range(i, n) ⇝ skip(i)·take(n)}, its
     * offset skip's count and its length take's (Marko, 2026-11-26). The change read n as an end ({@code take(n - i)}) where
     * range's body reads a length, so a literal range and a computed one answered different windows. Only literal bounds
     * match ({@code int::T} refuses an instruction), so a computed range stays range, and its body answers the same.
     */
    public static final Rec RANGE_SKIP_TAKE = rec(RANGE_LHS, RANGE_RHS);

    /**
     * A GRAPH THEORY OVER ITS SORTS (Marko, 2026-12-28): vertices V and edges E, each a carrier with samples of its own
     * ({@code va} and {@code vb} vertices, {@code ea} an edge), and a labeled graph's labels L ({@code l}). A refinement
     * holds every role of the theories it refines and states its own law, so a verify runs its rules and theirs
     * ({@link TheoryHelper#rules}).
     */
    private static Type graphTheory(final fURI parent, final fURI address, final String description, final Law law) {
        final Map<Obj, Obj> roles = new LinkedHashMap<>();
        Stream.of(ADJ_V, INC_E, INC_V).forEach(role -> roles.put(uri(role), INST_TYPE));
        if (Law.incidence != law)
            Stream.of(OUT_E, IN_E, OUT_V, IN_V, OUT, IN).forEach(role -> roles.put(uri(role), INST_TYPE));
        if (Law.labeled_incidence == law)
            roles.put(uri(LABEL), INST_TYPE);
        roles.put(uri(LAW).maybe(), laws(law));
        final Lst vertices = lst(uri("V"), uri("va"), uri("vb")), edges = lst(uri("E"), uri("ea"));
        if (Law.incidence == law)
            roles.put(uri("sort").maybe(), lst(vertices, edges));
        if (Law.labeled_incidence == law)
            roles.put(uri("sort").maybe(), lst(vertices, edges, lst(uri("L"), uri("l"))));
        roles.put(uri(RULE).maybe(), rec(uri(law.name()), lst(graphRules(law))));
        return TypeBuilder.build().tid(parent).vid(address, description).isaPredicate(rec(roles)).create();
    }

    /**
     * THE RULES OF A GRAPH LAW, in the theory's role names over its samples: how many times a sample is among a
     * traversal's results, or the bag of a traversal's results, each result counted by its identity
     * ({@code group([id()=>count()])}).
     */
    private static List<Obj> graphRules(final Law law) {
        final Rec multiplicities = rec(instB(ID_INST_TID, lst()), instB(COUNT_INST_TID, lst()));
        final List<Obj> rules = new ArrayList<>();
        switch (law) {
            case incidence -> {
                // every edge joins two vertices, a loop its one vertex twice
                rules.add(graphTraversal("$ea", graphStep(INC_V, false)).count_().eq_(jnt(2)));
                // incE and incV are converses, counting multiplicity: a loop is incident twice, as bothE and bothV return it
                rules.add(graphConverse("$va", graphStep(INC_E, false), "$ea", graphStep(INC_V, false)));
                // a vertex's adjacent vertices are its incident edges' incident vertices, the vertex itself once less for
                // each incident edge: as many times less as it has incident edges when the target is the vertex itself
                rules.add(graphCount("$va", "$vb", graphStep(ADJ_V, false))
                                  .eq_(graphCount("$va", "$vb", graphStep(INC_E, false), graphStep(INC_V, false))
                                               .minus_(graphCount("$va", "$vb")
                                                               .mult_(graphTraversal("$va", graphStep(INC_E, false)).count_()))));
                rules.add(graphSort("$va", INC_E, "$E"));
                rules.add(graphSort("$ea", INC_V, "$V"));
                rules.add(graphSort("$va", ADJ_V, "$V"));
            }
            case directed_incidence -> {
                // every edge has one tail and one head
                Stream.of(OUT_V, IN_V).forEach(role -> rules.add(graphTraversal("$ea", graphStep(role, false)).count_().eq_(jnt(1))));
                // the root's steps are the sums of their two directions, as bags
                for (final List<String> sum : List.of(List.of("$va", INC_E, OUT_E, IN_E), List.of("$ea", INC_V, OUT_V, IN_V),
                                                      List.of("$va", ADJ_V, OUT, IN)))
                    rules.add(graphTraversal(sum.get(0), graphStep(sum.get(1), false)).group_(multiplicities)
                                      .eq_(graphTraversal(sum.get(0)).branch_(graphStep(sum.get(2), false), graphStep(sum.get(3), false))
                                                   .group_(multiplicities)));
                // each direction's edge and end steps are converses, and its adjacency composes them
                rules.add(graphConverse("$va", graphStep(OUT_E, false), "$ea", graphStep(OUT_V, false)));
                rules.add(graphConverse("$va", graphStep(IN_E, false), "$ea", graphStep(IN_V, false)));
                rules.add(graphCount("$va", "$vb", graphStep(OUT, false))
                                  .eq_(graphCount("$va", "$vb", graphStep(OUT_E, false), graphStep(IN_V, false))));
                rules.add(graphCount("$va", "$vb", graphStep(IN, false))
                                  .eq_(graphCount("$va", "$vb", graphStep(IN_E, false), graphStep(OUT_V, false))));
                Stream.of(OUT_E, IN_E).forEach(role -> rules.add(graphSort("$va", role, "$E")));
                Stream.of(OUT_V, IN_V).forEach(role -> rules.add(graphSort("$ea", role, "$V")));
                Stream.of(OUT, IN).forEach(role -> rules.add(graphSort("$va", role, "$V")));
            }
            case labeled_incidence -> {
                // an edge has exactly one label, of the label sort
                rules.add(graphTraversal("$ea", graphStep(LABEL, false)).count_().eq_(jnt(1)));
                rules.add(graphSort("$ea", LABEL, "$L"));
                // an edge step called with a label keeps the edges that carry it
                for (final String role : List.of(OUT_E, IN_E, INC_E))
                    rules.add(graphCount("$va", "$ea", graphStep(role, true))
                                      .eq_(graphCount("$va", "$ea", graphStep(role, false), is_(graphLabeled()).tryToInst().asInst())));
                // an edge's end steps return its ends only when it carries the label
                for (final String role : List.of(OUT_V, IN_V, INC_V))
                    rules.add(graphTraversal("$ea", graphStep(role, true)).group_(multiplicities)
                                      .eq_(graphTraversal("$ea", is_(graphLabeled()).tryToInst().asInst(), graphStep(role, false))
                                                   .group_(multiplicities)));
                // adjacency follows the matching edges
                rules.add(graphCount("$va", "$vb", graphStep(OUT, true))
                                  .eq_(graphCount("$va", "$vb", graphStep(OUT_E, true), graphStep(IN_V, false))));
                rules.add(graphCount("$va", "$vb", graphStep(IN, true))
                                  .eq_(graphCount("$va", "$vb", graphStep(IN_E, true), graphStep(OUT_V, false))));
                rules.add(graphTraversal("$va", graphStep(ADJ_V, true)).group_(multiplicities)
                                  .eq_(graphTraversal("$va").branch_(graphStep(OUT, true), graphStep(IN, true)).group_(multiplicities)));
            }
            case boolean_adjacency -> rules.add(graphCount("$va", "$vb", graphStep(OUT, false)).lte_(jnt(1)));
            default -> throw MTronException.of("%s is no graph law", law);
        }
        return rules;
    }

    /** A role's step, called with the label {@code $l} when labeled. */
    private static Inst graphStep(final String role, final boolean labeled) {
        return instB(f("$" + role), labeled ? lst(from_(f("$l")).tryToInst()) : lst());
    }

    private static <F extends mFluent<F>> F graphTraversal(final String start, final Inst... steps) {
        final F traversal = from_(f(start));
        for (final Inst step : steps)
            traversal.addInst(step);
        return traversal;
    }

    /**
     * How many times the target sample is among a traversal's results, each result compared by its identity: equal to
     * the target, and at the target's address, 0 standing for the address of an element that has none. eq compares a
     * relation's or a record's facts, never its address, so two parallel edges, or two vertices with one record, are
     * equal and still two elements.
     */
    private static <F extends mFluent<F>> F graphCount(final String start, final String target, final Inst... steps) {
        final F traversal = graphTraversal(start, steps);
        traversal.is_(eq_(from_(f(target)).tryToInst()))
                .is_(vid_().else_(jnt(0)).eq_(from_(f(target)).vid_().else_(jnt(0)).tryToInst()).tryToInst())
                .count_();
        return traversal;
    }

    private static Code graphConverse(final String start, final Inst forward, final String end, final Inst reverse) {
        final mFluent<?> count = graphCount(start, end, forward);
        count.eq_(graphCount(end, start, reverse));
        return count;
    }

    /**
     * Each result of a role's step is of its sort: as many results test true against the sort's carrier as the step
     * returns. Each result is tested where the step hands it on, so the test meets the result's own type.
     */
    private static Code graphSort(final String start, final String role, final String carrier) {
        final mFluent<?> sorted = graphTraversal(start, graphStep(role, false));
        sorted.addInst(instB(TEST_INST_TID, lst(from_(f(carrier)).tryToInst())));
        sorted.is_(eq_(bool(true)));
        sorted.count_();
        sorted.eq_(graphTraversal(start, graphStep(role, false)).count_());
        return sorted;
    }

    /** Whether an edge carries the label {@code $l}. */
    private static Call graphLabeled() {
        return MCode.code(List.of(graphStep(LABEL, false), eq_(from_(f("$l")).tryToInst()).tryToInst().asInst()));
    }

    private static Code ruleTerm(final Call left, final fURI instruction, final Call right) {
        final List<Inst> term = new ArrayList<>(left.insts());
        term.add(instB(instruction, lst(right.tryToInst())));
        return MCode.code(term);
    }

    private static Rec posetRules() {
        final Call a = from_(f("$a")), b = from_(f("$b"));
        final Code x = from_(f("$order")).apply_(a), y = from_(f("$order")).apply_(b);
        final List<Obj> rules = new ArrayList<>(List.of(ruleTerm(x, LTE_INST_TID, x), ruleTerm(x, GTE_INST_TID, x),
                                                        from_(f("$order")).apply_(a).lt_(x).eq_(bool(false)),
                                                        from_(f("$order")).apply_(a).gt_(x).eq_(bool(false))));
        for (final String role : List.of(LEQ, GEQ)) {
            final fURI op = f("$" + role);
            rules.addAll(partialOrderMotifs((lhs, rhs) -> ruleTerm(lhs, op, rhs)).lstValue());
            rules.add(ruleTerm(ruleTerm(a, op, b), EQ_INST_TID, ruleTerm(x, LEQ.equals(role) ? LTE_INST_TID : GTE_INST_TID, y)));
        }
        rules.add(ruleTerm(ruleTerm(a, f("$leq"), b), EQ_INST_TID, ruleTerm(b, f("$geq"), a)));
        return rec(uri(Law.poset.name()), lst(rules));
    }

    private static Rec semilatticeRules() {
        final Map<Obj, Obj> rules = monoidRules();
        rules.remove(uri(Law.unit.name()));
        rules.putAll(commutativeRules().jvm());
        final Call a = from_(f("$a"));
        rules.put(uri(Law.idempotent.name()), lst(ruleTerm(ruleTerm(a, f("$op"), a), EQ_INST_TID, a)));
        return rec(rules);
    }

    private static Lst partialOrderMotifs(final BiFunction<Call, Call, Code> relation) {
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Code ab = relation.apply(a, b);
        final Code chain = ruleTerm(ab, MULT_INST_TID, relation.apply(b, c));
        return lst(relation.apply(a, a),
                   ruleTerm(ruleTerm(ab, MULT_INST_TID, relation.apply(b, a)), EQ_INST_TID, ruleTerm(a, EQ_INST_TID, b)),
                   ruleTerm(chain, EQ_INST_TID, ruleTerm(chain, MULT_INST_TID, relation.apply(a, c))));
    }

    private static Rec actionRules() {
        final Call a = from_(f("$a")), s = from_(f("$s")), t = from_(f("$t"));
        final fURI act = f("$action");
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$one"))), EQ_INST_TID, a)),
                   uri(Law.left_distributive.name()), lst(ruleTerm(ruleTerm(a, act, ruleTerm(s, f("$scalar_add"), t)),
                                                                   EQ_INST_TID, ruleTerm(ruleTerm(a, act, s), f("$add"), ruleTerm(a, act, t)))));
    }

    private static Rec rightMonoidActionRules() {
        final Call a = from_(f("$a")), s = from_(f("$s")), t = from_(f("$t"));
        final fURI act = f("$" + ACTION);
        final Code as = ruleTerm(a, act, s);
        return rec(uri(Law.action.name()), lst(ruleTerm(ruleTerm(as, act, t), EQ_INST_TID,
                                                        ruleTerm(a, act, ruleTerm(s, f("$scalar_op"), t)))),
                   uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$scalar_id"))), EQ_INST_TID, a)));
    }

    private static Rec monoidActionRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), s = from_(f("$s"));
        final fURI act = f("$" + ACTION), add = f("$" + ADD);
        final Code as = ruleTerm(a, act, s);
        final Call zero = from_(f("$" + ZERO));
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, act, from_(f("$scalar_id"))), EQ_INST_TID,
                                                      from_(f("$one")).apply_(a))),
                   uri(Law.absorbing.name()), lst(ruleTerm(ruleTerm(zero, act, s), EQ_INST_TID, zero)),
                   uri(Law.right_distributive.name()), lst(ruleTerm(ruleTerm(ruleTerm(a, add, b), act, s), EQ_INST_TID,
                                                                    ruleTerm(as, add, ruleTerm(b, act, s)))));
    }

    private static Rec magmaBinding(final String operation) {
        return rec(uri(TYPE), uri(MAGMA_THEORY_TID), uri(ROLE), rec(uri(OP), uri(operation)));
    }

    private static Rec semilatticeBinding(final String operation, final String identity) {
        return rec(uri(TYPE), uri(SEMILATTICE_THEORY_TID), uri(ROLE), rec(uri(OP), uri(operation), uri(ID).maybe(), uri(identity),
                                                                          uri("join_order"), bool(JOIN.equals(operation))));
    }

    private static Inst orderBinding(final String comparison) {
        return instLambda("semilattice_" + comparison, REC_TID, INST_TID, (instance, factory) -> {
            final boolean joinOrder = bool(true).equals(instance.asRec().at(uri("join_order")));
            final boolean equalsLeft = LEQ.equals(comparison) != joinOrder;
            final Inst op = instance.asRec().at(uri(OP)).asInst();
            final fURI carrier = op.tid().dom();
            return instLambda(carrier, BOOL_TID, lst(T(carrier)), (lhs, call) -> {
                final Obj rhs = call.arg(0);
                final Obj product = op.args(lst(rhs)).apply(lhs);
                final Obj bound = equalsLeft ? lhs : rhs;
                return product.isFail() ? product : bool(product.equals(bound)
                                                                 || (REL_TID.equals(carrier.basePath()) && Rel.Helper.equalGraphs(product, bound)));
            });
        });
    }

    private static Rec latticeOrderRules() {
        final Call a = from_(f("$a")), b = from_(f("$b"));
        final Map<Obj, Obj> rules = mutableMap(uri(Law.absorption.name()), lst(
                ruleTerm(ruleTerm(a, f("$meet"), ruleTerm(a, f("$join"), b)), EQ_INST_TID, a),
                ruleTerm(ruleTerm(a, f("$join"), ruleTerm(a, f("$meet"), b)), EQ_INST_TID, a)));
        final Code meetOrder = ruleTerm(ruleTerm(a, f("$meet"), b), EQ_INST_TID, a);
        final Code joinOrder = ruleTerm(ruleTerm(a, f("$join"), b), EQ_INST_TID, b);
        rules.put(uri(Law.poset.name()), lst(ruleTerm(meetOrder, EQ_INST_TID, joinOrder)));
        return rec(rules);
    }

    private static Rec booleanRules() {
        final Map<Obj, Obj> rules = new LinkedHashMap<>();
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Inst not = instB(f("$not"), lst());
        final Code complement = from_(f("$a")).addInst(not);
        rules.put(uri(Law.involution.name()), lst(from_(f("$a")).addInst(not).addInst(not).eq_(a)));
        rules.put(uri(Law.complement.name()), lst(ruleTerm(ruleTerm(a, f("$and"), complement), EQ_INST_TID, from_(f("$zero"))),
                                                  ruleTerm(ruleTerm(a, f("$or"), complement), EQ_INST_TID, from_(f("$one")))));
        final List<Obj> left = new ArrayList<>(), right = new ArrayList<>();
        for (final String role : List.of(AND, OR)) {
            final fURI op = f("$" + role), other = f(role.equals(AND) ? "$or" : "$and");
            final Code ac = ruleTerm(a, op, c);
            left.add(ruleTerm(ruleTerm(a, op, ruleTerm(b, other, c)), EQ_INST_TID, ruleTerm(ruleTerm(a, op, b), other, ac)));
            right.add(ruleTerm(ruleTerm(ruleTerm(a, other, b), op, c), EQ_INST_TID, ruleTerm(ac, other, ruleTerm(b, op, c))));
        }
        rules.put(uri(Law.left_distributive.name()), lst(left));
        rules.put(uri(Law.right_distributive.name()), lst(right));
        return rec(rules);
    }

    private static Rec fieldRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), zero = from_(f("$zero")), one = from_(f("$one"));
        final fURI mul = f("$mul");
        final Code inverse = from_(f("$a")).addInst(instB(f("$inv"), lst()));
        final Code reciprocal = ruleTerm(ruleTerm(a, mul, inverse), EQ_INST_TID, one);
        final Code member = ruleTerm(inverse, TEST_INST_TID.dom(ALL.maybeSome()).rng(BOOL_TID), from_(f("$A")));
        final Code nonzeroInverse = from_(f("$a")).choose_(rec(is_(eq_(zero)), bool(true), id_(),
                                                               ruleTerm(member, MULT_INST_TID, reciprocal))).rng_();
        return rec(uri(Law.commutative.name()), lst(ruleTerm(ruleTerm(a, mul, b), EQ_INST_TID, ruleTerm(b, mul, a))),
                   uri(Law.unit.name()), lst(from_(f("$zero")).neq_(one)),
                   uri(Law.inverse.name()), lst(nonzeroInverse));
    }

    private static Rec rigRules() {
        final Call a = from_(f("$a")), b = from_(f("$b")), c = from_(f("$c"));
        final Call zero = from_(f("$zero")), one = from_(f("$one"));
        final fURI add = f("$add"), mul = f("$mul");
        final Code abSum = ruleTerm(a, add, b), bcSum = ruleTerm(b, add, c);
        final Code ab = ruleTerm(a, mul, b), ac = ruleTerm(a, mul, c), bc = ruleTerm(b, mul, c);
        return rec(uri(Law.unit.name()), lst(ruleTerm(ruleTerm(a, add, zero), EQ_INST_TID, a),
                                             ruleTerm(ruleTerm(zero, add, a), EQ_INST_TID, a),
                                             ruleTerm(ruleTerm(a, mul, one), EQ_INST_TID, a),
                                             ruleTerm(ruleTerm(one, mul, a), EQ_INST_TID, a)),
                   uri(Law.monoidic.name()), lst(ruleTerm(ruleTerm(abSum, add, c), EQ_INST_TID, ruleTerm(a, add, bcSum)),
                                                 ruleTerm(ruleTerm(ab, mul, c), EQ_INST_TID, ruleTerm(a, mul, bc))),
                   uri(Law.commutative.name()), lst(ruleTerm(abSum, EQ_INST_TID, ruleTerm(b, add, a))),
                   // zero annihilates: a ring derives it from its additive inverses, so a rig states it
                   uri(Law.absorbing.name()), lst(ruleTerm(ruleTerm(zero, mul, a), EQ_INST_TID, zero),
                                                  ruleTerm(ruleTerm(a, mul, zero), EQ_INST_TID, zero)),
                   uri(Law.left_distributive.name()), lst(ruleTerm(ruleTerm(a, mul, bcSum), EQ_INST_TID, ruleTerm(ab, add, ac))),
                   uri(Law.right_distributive.name()), lst(ruleTerm(ruleTerm(abSum, mul, c), EQ_INST_TID, ruleTerm(ac, add, bc))));
    }

    private static Rec tensorRules() {
        final Call a = from_(f("$a")).tryToInst(), b = from_(f("$b")).tryToInst();
        final Inst converse = instB(f("$converse"), lst());
        final Code aConverse = from_(f("$a")).addInst(converse);
        final Code involution = from_(f("$a")).addInst(converse).addInst(converse).eq_(a);
        final Code reversed = from_(f("$b")).addInst(converse).addInst(instB(f("$mul"), lst(aConverse)));
        final Code antiDistributive = from_(f("$a")).addInst(instB(f("$mul"), lst(b))).addInst(converse).eq_(reversed);
        return rec(uri(Law.involution.name()), lst(involution), uri(Law.anti_distributive.name()), lst(antiDistributive));
    }

    /**
     * THE POLYNOMIAL'S RULES, in its role names: expand loses nothing, as factor undoes it (injective), and its summands
     * never interfere (orthogonal): a monomial is its own one summand, and the summands of a and of b, taken together,
     * factor into a + b, like terms adding. A rule answers one boolean, so a stream of summands is gathered by factor or
     * counted; a like term's count is the carrier's to carry (uri's {@code </a/b> + </a/b>} is {@code </{2}a/b>}, one
     * summand), so a sum's summands are compared through factor, never counted
     */
    private static Rec polynomialRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Inst expand = instB(f("$expand"), lst()), factor = instB(f("$factor"), lst());
        final Inst sum = instB(f("$add"), lst(from_(f("$b")).tryToInst()));
        return rec(uri(Law.injective.name()), lst(from_(f("$a")).addInst(expand).addInst(factor).eq_(a)),
                   uri(Law.orthogonal.name()), lst(
                        from_(f("$a")).addInst(expand).addInst(expand).count_()
                                .eq_(from_(f("$a")).addInst(expand).count_()),
                        from_(f("$a")).branch_(expand, from_(f("$b")).addInst(expand)).addInst(factor)
                                .eq_(from_(f("$a")).addInst(sum))));
    }

    private static Inst ruleOp(final Obj argument) {
        return instB(f("$op"), lst(argument));
    }

    private static Lst magmaMotifs() {
        final Call a = from_(f("$a")).tryToInst(), b = from_(f("$b")).tryToInst();
        // Gather the result for one membership test. The carrier supplies its own cardinality.
        return lst(ruleTerm(ruleTerm(a, f("$op"), b), TEST_INST_TID.dom(ALL.any()).rng(BOOL_TID), from_(f("$A"))));
    }

    private static Map<Obj, Obj> monoidRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Call b = from_(f("$b")).tryToInst();
        final Call c = from_(f("$c")).tryToInst();
        final Call id = from_(f("$id")).tryToInst();
        final Code rightUnit = from_(f("$a")).addInst(ruleOp(id)).eq_(a);
        final Code leftUnit = from_(f("$id")).addInst(ruleOp(a)).eq_(a);
        final Code bc = from_(f("$b")).addInst(ruleOp(c));
        final Code associative = from_(f("$a")).addInst(ruleOp(b)).addInst(ruleOp(c))
                .eq_(from_(f("$a")).addInst(ruleOp(bc)));
        return mutableMap(uri(Law.unit.name()), lst(rightUnit, leftUnit), uri(Law.monoidic.name()), lst(associative));
    }

    private static Rec groupRules() {
        final Call a = from_(f("$a")).tryToInst();
        final Call id = from_(f("$id")).tryToInst();
        final Inst inverse = instB(f("$inv"), lst());
        final Code rightInverse = from_(f("$a")).addInst(ruleOp(from_(f("$a")).addInst(inverse))).eq_(id);
        final Code leftInverse = from_(f("$a")).addInst(inverse).addInst(ruleOp(a)).eq_(id);
        return rec(uri(Law.inverse.name()), lst(rightInverse, leftInverse));
    }

    private static Rec commutativeRules() {
        final Code ba = from_(f("$b")).addInst(ruleOp(from_(f("$a")).tryToInst()));
        return rec(uri(Law.commutative.name()), lst(from_(f("$a")).addInst(ruleOp(from_(f("$b")).tryToInst())).eq_(ba)));
    }

    /**
     * A theory's law battery as its type states it: the labels, a lst of {@code law::T}.
     */
    private static Lst laws(final Law... laws) {
        return lst(Arrays.stream(laws).map(law -> (Obj) uri(law.name())).toList());
    }

    /**
     * {@code theory_form::T} — THE KEYS OF A TYPE'S THEORY BLOCK (Marko, 2026-11-08). A theory with several op roles is
     * keyed by its own name ({@code ring}); a theory with one {@code op} role by the instruction family that op binds,
     * {@code add} for {@code plus} and {@code mul} for {@code mult} ({@code add_group}, {@code mul_monoid}). The key is
     * the only thing that tells two instances of one theory apart (int's {@code add_monoid} and {@code mul_monoid}), so
     * it is stated in the theory's vocabulary, never in what an instruction does on a carrier. A second structure over
     * the same sum is keyed by its operation's family and its theory's name (Marko, 2026-12-11): uri's shuffle product
     * is a second ring beside mult's, {@code shuffle_ring}, and a commutative monoid, {@code shuffle_commutative_monoid}.
     * rel's shuffle, over its group sum, is a {@code shuffle_ring} too, and the Hadamard product of lsts, rels, uris and
     * recs (Marko, 2026-12-23, 2026-12-24) is {@code hadamard_ring} and {@code hadamard_commutative_monoid}, keyed by the
     * product's name.
     * Each is judged in its own block ({@code AlgebraTool}), so the first structure's verdicts do not move.
     * {@code free_groupoid} is the machine's frame groupoid, until the category instruction set has a groupoid
     * theory. The union IS the predicate, as it is {@code law::T}'s, and a {@code ?decq} write keyed by anything else
     * is refused.
     */
    public static final Type THEORY_FORM_TYPE = TypeBuilder.build().tid(URI_TID).vid(THEORY_FORM_TID).predicate(
            union_(Stream.of(RING_FORM, RING_FORM_A, RING_FORM_B, FIELD_FORM, RIG_FORM, BOOLEAN_FORM, LATTICE_FORM, NEAR_RING_FORM, POSET_FORM,
                             ADD_GROUP_FORM, MUL_GROUP_FORM, ADD_MONOID_FORM, MUL_MONOID_FORM, ADD_COMMUTATIVE_MONOID_FORM,
                             MUL_COMMUTATIVE_MONOID_FORM, ADD_SEMILATTICE_FORM, MUL_SEMILATTICE_FORM, FREE_GROUPOID_FORM,
                             GRAPH_FORM, TENSOR_FORM, POLYNOMIAL_FORM, ACTION_FORM, RIGHT_MONOID_ACTION_FORM, MONOID_ACTION_FORM,
                             MONOID_ACTION_FORM_A, MONOID_ACTION_FORM_B, SHUFFLE_RIG_FORM,
                             SHUFFLE_RING_FORM, SHUFFLE_MONOID_FORM, SHUFFLE_COMMUTATIVE_MONOID_FORM, HADAMARD_RING_FORM,
                             HADAMARD_COMMUTATIVE_MONOID_FORM)
                           .map(form -> (Obj) uri(form)).toList()).tryToInst()).create();

    // Both actions name a scalar monoid by form, so their predicates follow THEORY_FORM_TYPE.
    public static final Type RIGHT_MONOID_ACTION_THEORY_TYPE = TypeBuilder.build().tid(THEORY_TID).vid(RIGHT_MONOID_ACTION_THEORY_TID,
            "the theory of right monoid actions \\(\\langle X, S, \\cdot, \\circ, 1 \\rangle\\): a monoid \\((S, \\circ, 1)\\) acting on a set \\(X\\), \\(x \\cdot 1 = x\\) and \\((x \\cdot s) \\cdot t = x \\cdot (s \\circ t)\\)")
            .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(MONOID), THEORY_FORM_TYPE,
                              uri(LAW).maybe(), laws(Law.action, Law.unit),
                              uri("sort").maybe(), lst(lst(uri("X"), uri("a")), lst(uri("S"), uri("s"), uri("t"))),
                              uri(RULE).maybe(), rightMonoidActionRules())).create();

    // THE MONOID ACTION THEORY (2026-12-11; the name the article session chose, Marko delegating) is the action theory
    // with the scalars' sum forgotten: a monoid acts on a carrier by additive maps, and the monoid is named by its form,
    // the monoid role (the article session: a structure acts, not one of its operations), read off the scalars' own
    // algebra, its op the scalars' product and its id the identity scalar. Its one is of the carrier, the identity
    // function that scalar acts as (Marko, 2026-12-11: a role holds a uri, or a function into one). Its laws are the
    // action's, its unit, the zero it absorbs, and its distributivity over the carrier's sum. uri declares it for its
    // rotation (rot?uri<=uri[int], Uri.Helper.rot): the integers act through their add_monoid, so the action theory's
    // x·(s+t) = x·s + x·t would read the shifts' plus as a sum of scalars, and fail. It is declared after
    // THEORY_FORM_TYPE, whose union its monoid role reads: a T(THEORY_FORM_TID) built while this class initializes reads
    // no registry, holds no union, and would admit anything
    public static final Type MONOID_ACTION_THEORY_TYPE = TypeBuilder.build().tid(RIGHT_MONOID_ACTION_THEORY_TID).vid(MONOID_ACTION_THEORY_TID,
                                                                                                 "the theory of monoid actions by additive maps \\(\\langle X, S, \\cdot, +, \\circ, 0, 1 \\rangle\\): a monoid \\((S, \\circ, 1)\\) acting on \\(X\\), \\(x \\cdot 1 = x\\), \\((x \\cdot s) \\cdot t = x \\cdot (s \\circ t)\\), \\((x + y) \\cdot s = x \\cdot s + y \\cdot s\\) and \\(0 \\cdot s = 0\\), with no sum of scalars")
            .isaPredicate(rec(uri(ACTION), INST_TYPE, uri(ADD), INST_TYPE, uri(ZERO), ALL_TYPE, uri(ONE), ALL_TYPE,
                              uri(MONOID), THEORY_FORM_TYPE, uri(LAW).maybe(),
                              laws(Law.action, Law.unit, Law.absorbing, Law.right_distributive),
                              uri("sort").maybe(), lst(lst(uri("X"), uri("a"), uri("b")), lst(uri("S"), uri("s"), uri("t"))),
                              uri(RULE).maybe(), monoidActionRules())).create();

    public static final Type SPACE_TYPE = TypeBuilder.build().tid(REC_TID).vid(SPACE_TID).isaPredicate(
                    rec(uri(PATTERN), URI_TYPE, uri(QPROC).maybe(), lst(QPROC_TYPE.maybe().asType()), uri(ROUTE).maybe(),
                        rec(T(URI_TID.maybe()), URI_TYPE), uri(SCHEMA).maybe(), URI_TYPE,
                        uri(ON_CLOSE).maybe(), ALL_TYPE))
            .slots(Map.of(uri(PATTERN), "the uri address region the space will manage", uri(QPROC).maybe(),
                          "query processors (qproc) that augment space capabilities", uri(ROUTE).maybe(),
                          "a secondary router after global router for inter and intra-space redirects, mapping a prefix to new prefixes: an address substitutes its prefix, an address naming places keeps a copy at each (/data/a=><//{0,1}/data/a>), and a call places each key below it at the new prefix it answers (/data/+=>hash(<//{0,1}/data/+>))",
                          uri(SCHEMA).maybe(), "the location of the types a schema space's collections are, read at <its pattern's head>/schema",
                          uri(ON_CLOSE).maybe(), "an optional shutdown down hook"))
            .desc("storage systems structured as uri addressed objs")
            .example("memspace::[pattern=>/usr/marko/#,q=>[mimeq::[=>]]]@~::mem/space/usr/marko").create();

    public static final fURI REPORT_TID = M_ISA_TID.extend("report");
    private static final Rec REPORT_EXTENSIONS = rec(T(URI_TID.maybe()), T(REPORT_TID.maybe()));
    public static final Type REPORT_TYPE = TypeBuilder.build().tid(REC_TID).vid(REPORT_TID)
            .isaPredicate(rec(uri(FORMAT), STR_TYPE, uri(EXT).maybe().asUri(), REPORT_EXTENSIONS),
                          Map.of(uri(FORMAT), "the report rendered as text", uri(EXT).maybe(), "named child reports, each with its own format"))
            .desc("a structured report with a string representation of its data").create();
    public static final fURI EXPLAIN_REPORT_TID = REPORT_TID.extend("explain_report");
    public static final Type EXPLAIN_REPORT_TYPE =
            TypeBuilder.build().tid(REPORT_TID).vid(EXPLAIN_REPORT_TID).isaPredicate(rec(uri(FORMAT), STR_TYPE,
                                                                                         // dom/rng/rewrite/f are optional keys: the rec builder drops a noobj field (and cleanMap
                                                                                         // drops the whole key with it), and every one of these is legitimately noobj — `dom` for
                                                                                         // any expression starting at a literal, `rewrite` when the submitted code is the last
                                                                                         // stage, `f` for an inst with no function. a mandatory key made explain() fail its own
                                                                                         // type_pred check.
                                                                                         uri(DESC),
                                                                                         rec(uri(DOM).maybe().asUri(), URI_TYPE, uri(RNG).maybe().asUri(), URI_TYPE, uri(INSTS), INT_TYPE,
                                                                                             uri(REWRITE).maybe().asUri(), T(EXPLAIN_REPORT_TID.maybe())), uri(PER_INST),
                                                                                         lst(rec(uri(OP), URI_TYPE, uri(DOM).maybe().asUri(), URI_TYPE, uri(RNG).maybe().asUri(), URI_TYPE,
                                                                                                 uri(ARGS), union_(LST_TYPE, REC_TYPE).tryToInst(), uri(Tokens.F).maybe().asUri(), ALL_TYPE,
                                                                                                 uri(FORM), FORM_TYPE,
                                                                                                 // omitted when the coefficient is unbounded below (cc's A.any()): such a
                                                                                                 // range has no least count
                                                                                                 uri(C_DOM).maybe().asUri(), INT_TYPE, uri(C_RNG).maybe().asUri(), INT_TYPE)),
                                                                                         uri(EQUATION).maybe().asUri(), STR_TYPE, uri(EXT).maybe().asUri(), REPORT_EXTENSIONS), Map.of(uri(FORMAT),
                                                                                                                                                                                       "lazily constructed pretty-print format (the current text table) — a lazy inst, materialized interactively",
                                                                                                                                                                                       uri(DESC),
                                                                                                                                                                                       "expression-level metadata of the COMPILED chain: whole-expression dom/rng, inst count, and the rewrite chain — desc.rewrite is the SUBMITTED expression's explanation ({?}), which terminates the chain (noobj)",
                                                                                                                                                                                       uri(PER_INST),
                                                                                                                                                                                       "lst of per-instruction stage recs (op/dom/rng/args/f/form/c_dom/c_rng) — args are the real objs, not their string renderings; f is the wrapped function ('<j>' = java/opaque)",
                                                                                                                                                                                       uri(EQUATION).maybe(),
                                                                                                                                                                                       "the equation the chain realizes, in unicode (Marko, 2026-11-30): the expression as written = the plan that runs, Σ(g·g) = Σₚ Σ((Δₚg)·g); desc.rewrite's explanation holds the term as written alone",
                                                                                                                                                                                       uri(EXT).maybe(),
                                                                                                                                                                                       "the explain extensions (Marko, 2026-11-20): rewrites beside explain_analysis, each writing its rec at ext/<name> (ext/topology) and appending that rec's format to this one's"))
                    .desc("a structured explanation of a resolved expression produced by explain()")
                    .example("1.plus(2).explain()>>desc>>rng     [-- int — the type flowing out of the expression --]")
                    .example(
                            "1.plus(2).explain()>>per_inst      [-- per-inst recs: [op=>start,args=>[1],form=>initial,c_dom=>0,c_rng=>1], [op=>plus,dom=>int,rng=>int,args=>[2],f=>'<j>',form=>mapper,c_dom=>1,c_rng=>1] --]")
                    .example("1.plus(2).explain()>>format         [-- the str::T text table --]").example(
                            "6.plus(0).explain()>>desc>>insts    [-- 1 — the reported chain is the COMPILED one, so the unit law already dropped plus(0) --]")
                    .example(
                            "6.plus(0).explain()>>desc>>rewrite  [-- the SUBMITTED rec: >>insts is 2 (start, plus), the expression as written --]")
                    .create();
    public static final fURI PROFILE_REPORT_TID = REPORT_TID.extend("profile_report");

    public static final Type PROFILE_REPORT_TYPE = TypeBuilder.build().tid(REPORT_TID).vid(PROFILE_REPORT_TID).isaPredicate(
                    rec(uri(FORMAT), STR_TYPE, uri(EXT).maybe().asUri(), REPORT_EXTENSIONS, uri(STAGE),
                        rec(uri(REWRITE), rec(uri(MIN), MILLIS_TYPE, uri(MAX), MILLIS_TYPE), uri(RESOLVE),
                            rec(uri(MIN), MILLIS_TYPE, uri(MAX), MILLIS_TYPE), uri(APPLY),
                            rec(uri(MIN), MILLIS_TYPE, uri(MAX), MILLIS_TYPE)), uri(INSTS), INT_TYPE, uri(RESOLVE),
                        rec(uri(INST_RESOLVE), MILLIS_TYPE, uri(GENERIC_BINDING), MILLIS_TYPE, uri(INST_COMPOSITION),
                            MILLIS_TYPE), uri(REWRITE), rec(uri(RULES),
                                                            lst(rec(uri(NAME), URI_TYPE, uri(IN), INT_TYPE, uri(OUT), INT_TYPE, uri(TIME),
                                                                    MILLIS_TYPE)), uri(TOTAL),
                                                            rec(uri(IN), INT_TYPE, uri(OUT), INT_TYPE, uri(TIME), MILLIS_TYPE)), uri(APPLY),
                        rec(uri(SPLIT), MILLIS_TYPE, uri(APPLY), MILLIS_TYPE, uri(NEXT), MILLIS_TYPE), uri(PER_INST),
                        lst(rec(uri(NAME), URI_TYPE, uri(MONAD_IN), INT_TYPE, uri(C_IN), INT_TYPE, uri(MONAD_OUT), INT_TYPE,
                                uri(C_OUT), INT_TYPE, uri(TIME), MILLIS_TYPE)), uri(FLOW),
                        rec(uri(MONADS), INT_TYPE, uri(C_SUM), INT_TYPE, uri(COMPRESSION), REAL_TYPE, uri(PROCESSORS),
                            INT_TYPE), uri(CACHE),
                        rec(uri(HITS), INT_TYPE, uri(MISSES), INT_TYPE, uri(HIT_RATE), REAL_TYPE),
                        // THE ENTRIES A REPORT ADDS (profileTable's machine, and a collated report's place, depth, leaf,
                        // level and path; profileCollate) are optional: a pattern's key is required unless it is
                        // optional (Rec#test), and a lane's report holds none of a collated report's entries
                        uri(MACHINE).maybe().asUri(), URI_TYPE,
                        // RECURSIVE -- A COLLATED REPORT IS AN INDEX OF REPORTS: place => [<place> => profile_report::T].
                        // T(PROFILE_REPORT_TID.maybe()) is a FORWARD REFERENCE to this very type, which is why the entry
                        // is written T(PROFILE_REPORT_TID) and never PROFILE_REPORT_TYPE: the Java field does not exist
                        // yet while this predicate is being built, and the tid resolves through the type graph at test
                        // time. Each level holds the reports of the places below it, so one profile describes ANY
                        // topology -- a star's flat fan-out, a tree's nested hops, a divide-and-conquer plan
                        uri(PLACE).maybe().asUri(), rec(T(URI_TID.maybe()), T(PROFILE_REPORT_TID.maybe())),
                        uri(DEPTH).maybe().asUri(), INT_TYPE,
                        uri(LEAF).maybe().asUri(), rec(uri(COUNT), INT_TYPE, uri(C_SUM), INT_TYPE, uri(TIME), MILLIS_TYPE),
                        uri(LEVEL).maybe().asUri(), LST_TYPE,
                        uri(PATH).maybe().asUri(), LST_TYPE),
                    Map.ofEntries(Map.entry(uri(FORMAT), "lazily constructed pretty print format"),
                                  Map.entry(uri(EXT).maybe(), "named child reports, each with its own format"),
                                  Map.entry(uri(STAGE), "per-pipeline-stage min/max wall-clock timings (rewrite/resolve/apply)"),
                                  Map.entry(uri(INSTS), "the resolved instruction count"),
                                  Map.entry(uri(RESOLVE), "resolve sub-stages (inst-resolve/generic-binding/inst-composition)"),
                                  Map.entry(uri(REWRITE), "per-rewrite-rule instruction reduction (rules + net total)"),
                                  Map.entry(uri(APPLY), "processor sub-stages (split/apply/next)"),
                                  Map.entry(uri(PER_INST), "per-instruction monad/coefficient flow + time"),
                                  Map.entry(uri(FLOW), "bulk-compression flow (monads propagated vs coefficient sum)"),
                                  Map.entry(uri(CACHE), "type-graph cache hit/miss/hit-rate"),
                                  Map.entry(uri(MACHINE).maybe(), "the machine the report was made on: its host, its vid and its process id"),
                                  Map.entry(uri(PLACE).maybe(),
                                            "a distributed profile's places: each lane's report, keyed by the place it was dealt to, named as the topology names it (//0, else //host:port, //local at home)"),
                                  Map.entry(uri(DEPTH).maybe(), "the levels of places below this report (a star is 1)"),
                                  Map.entry(uri(LEAF).maybe(),
                                            "the leaves below this report: how many (count), the objs their runs carried (c_sum) and their summed apply (time)"),
                                  Map.entry(uri(LEVEL).maybe(), "per level below this report, the places' apply: count, min, max and total"),
                                  Map.entry(uri(PATH).maybe(),
                                            "the critical path: the slowest place at each level, from here down to a leaf")))
            .desc("a structured profile report produced by profile(); a distributed profile nests its places' reports")
            .example("{1,2,3}.sum().profile()>>format    [-- the str::T text table --]")
            .example("{1,2,3}.sum().profile()>>flow      [-- [monads=>…,coeff_sum=>…,compression=>…,processors=>…] --]")
            .create();

    /* public static final Type MONO_TYPE = TypeBuilder.build()
    .tid(MONO_TID)
    .vid(MONO_TID)
    .predicate((lhs, inst) -> bool(lhs.isBytes() || lhs.isBool() || lhs.isInt() || lhs.isReal() || lhs.isStr() || lhs.isUri() || lhs.isObjInst()))
    .create();*/

    /* public static final Type NUM_TYPE = TypeBuilder.build()
    .tid(NUM_TID)
    .vid(NUM_TID)
    .predicate((lhs, inst) -> bool(lhs.isInt() || lhs.isReal()))
    .create();*/

    /* public static final Type POLY_TYPE = TypeBuilder.build()
    .tid(POLY_TID)
    .vid(POLY_TID)
    .predicate((lhs, inst) -> bool(lhs.isLst() || lhs.isRec() || lhs.isRel() || lhs.isCode()))
    .create();*/
    public static final Uri NONE = uri(f("none"), URI_TID, null);

    public mInstSet() {
        super(new LinkedHashMap<>(Map.<Obj, Obj>of(uri(PATTERN), uri(M_ISA_TID.extend(ALL)), uri(QPROC), lst())),
              INSTSET_TID, M_ISA_TID);
    }

    // resolved rewrite match patterns, memoized on first use so the per-application
    // is_(eq_(zero_())) / is_(eq_(one_())) construction (each inst build runs
    // objCheckAndSave → objTypeCheck → a full type test) happens once, not on every rewrite pass.
    // private static final AtomicReference<List<Inst>> PLUS_ZERO_MATCH = new AtomicReference<>();
    // private static final AtomicReference<List<Inst>> MULT_ONE_MATCH = new AtomicReference<>();

    /*private static List<Inst> cachedMatch(final AtomicReference<List<Inst>> ref, final java.util.function.Supplier<List<Inst>> build) {
        final List<Inst> existing = ref.get();
        if (null != existing)
            return existing;
        ref.compareAndSet(null, build.get());
        return ref.get();
    }*/

    public void setup() {
        // RE-STAGED EVERY BOOT, not once per JVM. The algebra recs point at LIVE operation insts (`!*plus`, `!*mult`,
        // their roles), and the retained log would otherwise hand a later boot the objects of an earlier machine --
        // the role pointers then name dead spaces and an algebra reads as "no role-bearing operation".
        mTypes.declareAlgebras();
        final Type testType = mTypes.testType();
        this.selfTID(INSTSET_TID);
        this.jvm().putAll(new LinkedHashMap<>(Map.of(uri(PATTERN), uri(M_ISA_TID.extend(ALL)), uri(TYPE),
                                                     lst(MDoc.type(), MTest.type(), MPckg.type(), testType, mTypes.moduleType(testType),
                                                         //  docWrap(MONO_TYPE, "an atomic obj"),
                                                         //  docWrap(POLY_TYPE, "a obj composed of other objs"),
                                                         //  docWrap(NOOBJ_TYPE, "a no object"),
                                                         docWrap(ALL_TYPE, "universal type matching all objs within coefficient range",
                                                                 "abc.isa(#::T)                  [-- abc --]",
                                                                 "12.3.isa(#::T)                 [-- 12.3 --]",
                                                                 "{2}'c string'.isa(#{+}::T)     [-- {2}'c string' --]"),
                                                         docWrap(BOOL_TYPE, "a 2 valued mono: true or false", "true", "false",
                                                                 "true.and(_,not(_)) [-- false --]", "true.or(_,not(_))  [-- true -- ]"),
                                                         docWrap(INT_TYPE, "a 64-bit signed integer", "123", "-234", "123+(-234) [-- -111 --]"),
                                                         docWrap(REAL_TYPE, "a 64-bit floating point number", "123.45", "-234.56",
                                                                 "123.45+(-234.56) [-- -111.11   --]", "12.34E-5         [-- 0.0001234 --]"),
                                                         docWrap(BYTES_TYPE, "a sequence of 8-bit unsigned integers", "0xab12",
                                                                 "0xab + 0x12                            [-- 0xab12 --]",
                                                                 "0x6d+0x74+0x72+0x6f+0x6e.as(str::T)    [-- mtron  --]"),
                                                         docWrap(STR_TYPE, "an ordered sequence of UTF-32 characters", "\"double quoted\"",
                                                                 "'singled quoted'", "\"\"\" multi-line triple double quoted \"\"\"",
                                                                 "''' multi-line triple single quoted '''",
                                                                 "\"lhs processed by ${_} template parameter\"",
                                                                 "5.map('result: ${+2}')   [-- result 7 --]"),
                                                         docWrap(URI_TYPE, "a uniform resource identifier",
                                                                 "a/b/c                            [-- relative/node uri              --]",
                                                                 "/a/b/c/                          [-- absolute/branch uri            --]",
                                                                 "a/b/c/                           [-- relative/branch uri            --]",
                                                                 "/a/b/c                           [-- absolute/node uri              --]",
                                                                 "<http://mtron.gov/tax?a=b&c=d>   [-- use < > when . or space in uri --]"),
                                                         docWrap(FORM_TYPE, "the form of an instruction, determined by its declaration or its domain and range",
                                                                 "*/m/form/+            [-- every instruction form --]"),
                                                         docWrap(LAW_TYPE,
                                                                 "a process law — one of the labels the law vocabulary declares, a union of uris",
                                                                 "law::commutative      [-- a law: commutative is one of the union's labels --]",
                                                                 "law::not_a_law        [-- no law: the union names no such label          --]",
                                                                 "*/m/law/+             [-- every stored process law                       --]"),
                                                         REPORT_TYPE, EXPLAIN_REPORT_TYPE, PROFILE_REPORT_TYPE,
                                                         THEORY_TYPE, RING_THEORY_TYPE, GROUP_THEORY_TYPE, MAGMA_THEORY_TYPE, MONOID_THEORY_TYPE,
                                                         COMMUTATIVE_MONOID_THEORY_TYPE, COMMUTATIVE_GROUP_THEORY_TYPE, FIELD_THEORY_TYPE, RIG_THEORY_TYPE, BOOLEAN_THEORY_TYPE,
                                                         LATTICE_THEORY_TYPE, BOUNDED_LATTICE_THEORY_TYPE, SEMILATTICE_THEORY_TYPE, NEAR_RING_THEORY_TYPE, POSET_THEORY_TYPE,
                                                         GRAPH_THEORY_TYPE, DIRECTED_GRAPH_THEORY_TYPE, DIRECTED_LABELED_GRAPH_THEORY_TYPE,
                                                         BOOLEAN_GRAPH_THEORY_TYPE,
                                                         TENSOR_THEORY_TYPE, POLYNOMIAL_THEORY_TYPE, ACTION_THEORY_TYPE, RIGHT_MONOID_ACTION_THEORY_TYPE,
                                                         MONOID_ACTION_THEORY_TYPE, docWrap(THEORY_FORM_TYPE,
                                                                                                                                                            "a theory form — the key a type's theory block gives an instance: a theory's own name, or add_ or mul_ and a one-op theory's name; a union of uris",
                                                                                                                                                            "theory_form::ring         [-- a theory with several op roles: its own name          --]",
                                                                                                                                                            "theory_form::add_monoid   [-- a one-op theory: the instruction family its op binds  --]"),
                                                         docWrap(REL_TYPE, "a directed binary poly coupling two objs", "a=>b",
                                                                 "a=>b=>c=>d       [-- a=>(b=>(c=>d)) --]", "a=>b=>c=>d.>>    [-- b=>(c=>d)      --]",
                                                                 "a=>b=>c=>d>>.>>  [-- c=>d           --]", "(a=>b)(b=>c)     [-- a=>c           --]",
                                                                 "{a,b}=>{c,d}     [-- 2-2 hyper-rel  --]", "{a=>b}=>{e=>f}   [-- functor rel    --]"),
                                                         docWrap(LST_TYPE, "an ordered sequence poly of objs", "[,]              [-- empty lst  --]",
                                                                 "[a,b,c]          [-- 3 uri lst  --]", "['a','b','c']    [-- 3 str lst  --]",
                                                                 "[a,[b,[c,d],e]]  [-- nested lst --]"),
                                                         docWrap(REC_TYPE, "a poly composed of uniquely keyed rels",
                                                                 "[=>]                  [-- empty rec      --]",
                                                                 "[a=>1,b=>2]           [-- 2 uri=>int rec --]",
                                                                 "[a=>[b=>1,c=>[d=>3]]] [-- nested rec     --]",
                                                                 "[a=>[b=>+1,c=>_]]     [-- inst values    --]"), docWrap(INST_TYPE,
                                                                                                                          "a call with apply defined by an lhs obj, a poly of args, and an body of code",
                                                                                                                          "abc(?int::T,?int::T){ *<0> + *<1> }        [-- position args inst    --]",
                                                                                                                          "abc(a=>?int::T,b=>?int::T){ *a + *b }      [-- named args inst       --]",
                                                                                                                          "abc(a=>else(1),b=>else(2)){ *a + *b }      [-- default args inst     --]",
                                                                                                                          "abc(a=>?int::T,b=>?>3.else(4)){ *a + *b }  [-- contextual args inst  --]",
                                                                                                                          "abc(a=>?int::T,b=>|(*a +10)){ _.*b }       [-- dependent arg inst    --]",
                                                                                                                          "(_,_){*0 + *1}                             [-- 2-arg lambda inst     --]"),
                                                         docWrap(CODE_TYPE, "a call with apply defined by an lhs obj and a sequence of insts",
                                                                 "12.plus(mult(_))            [-- 2-depth code           --]",
                                                                 "1-<[_,-<[_,_]>-]>-.sum()    [-- sugar'd branching code --]"),
                                                         //  docWrap(OBJS_TYPE, "an ordered sequence poly of objs and
                                                         // noobjs"),
                                                         docWrap(FAIL_TYPE, "a reified exception obj that can be caught",
                                                                 "fail::[ouch]                [-- a fail obj with message --]",
                                                                 "fail::[doh] + 2             [-- plus(2) skipped over    --]",
                                                                 "fail::[dah] + 2 + catch(9)  [-- fail flattened to 9     --]"),
                                                         /// ///////////////////////////////////
                                                         MEM_SPACE_TYPE = TypeBuilder.build().tid(SPACE_TID).vid(MEM_SPACE_TID)
                                                                 // .isaPredicate(rec(uri(DATA).maybe().asUri(),
                                                                 // URI_TYPE).maybe())
                                                                 .constructor(instC(INST_CTOR_TID.rng(MEM_SPACE_TID), lst(isa_(REC_TYPE).tryToInst()),
                                                                                    (lhs, inst) -> memSpace.of(inst.arg(0).asRec(), inst.arg(0).vid())),
                                                                              Map.of(uri(DATA).maybe(),
                                                                                     "a file location to save space state (reads on creation and writes on close)"))
                                                                 .desc("an in-memory space with objs indexed by a topic trie").create(),
                                                        /*docWrap(ESTORE_SPACE_TYPE = TypeBuilder.build()
                                                                .tid(SPACE_TID)
                                                                .vid(ESTORE_SPACE_TID)
                                                                // .isaPredicate(rec(uri(DATA).maybe().asUri(), URI_TYPE).maybe())
                                                                .constructor(
                                                                        instC(INST_CTOR_TID.rng(ESTORE_SPACE_TID),
                                                                                lst(isa_(REC_TYPE).tryToInst()),
                                                                                (lhs, inst) -> estoreSpace.of(inst.arg(0).asRec(), inst.arg(0).vid()))).create(), "", "",
                                                        Map.of(uri(DATA).maybe(), "a file location to save space state (reads on creation and writes on close)"),
                                                        "an in-memory space with objs indexed by a topic trie"),*/
                                                         docWrap(QPROC_TYPE, """
                                                                 qprocs (query processors) are optional space components.
                                                                 qproc behaviors are driven by a qprocs specified uri ?-query pattern.
                                                                 not all spaces have the same set of attached qprocs.
                                                                 qprocs must be attached to a space before use. a space's qprocs are accessible at
                                                                      *space/vid/qProc — i.e. a space \\(\\mathcal{S}\\) exposes its qprocs as \\(\\mathrm{qprocs}(\\mathcal{S})\\)
                                                                 """),
                                                         /// ///////////////////////////////////
                                                         REGEX_TYPE = TypeBuilder.build().tid(STR_TID).vid(REGEX_TID, "a str refined to a regex pattern")
                                                                 .create(),
                                                         /// ///////////////////////////////////
                                                         SUBQ_TYPE = TypeBuilder.build().tid(QPROC_TID).vid(SUBQ_TID, """
                                                                         uri publish-subscribe qproc.
                                                                         when writing an inst to a subq uri, be sure to |-block prefix
                                                                         so as to store the inst and not its evaluation in the assignment.
                                                                         """).isaPredicate(rec(uri(SUB).maybe().asUri(), rec(T(URI_TID.maybe()), SUBQ_TYPE)),
                                                                                           Map.of(uri(SUB).maybe().asUri(),
                                                                                                  "subscriptions to register immediately upon construction"))
                                                                 .constructor(QCollection::subQ).example(
                                                                         "/usr/ai/#?subq -> sub::[code=>print('ai update: ${_}')] [-- /usr/ai subtree watch  --]",
                                                                         "a?subq         -> sub::[code=>>>1+1.println(_).to(a)]   [-- infinite incr loop     --]",
                                                                         "*tree?subq                                              [-- all subs for tree      --]",
                                                                         "*tree/#?subq                                            [-- all subs for all tree  --]")
                                                                 .create(), SUB_TYPE, PUB_TYPE, LOCK_TYPE, ANALQ_TYPE,
                                                         docWrap(TYPEQ_TYPE, "addr type constraint qproc. a declaration is stored without reading the data it covers, and the writes after it are type checked by it",
                                                                 "abc?typeq -> int::T             [-- abc can only reference a single integer --]",
                                                                 "abc -> 'not an int'             [-- yields a fail::T --]",
                                                                 "abc?typeq -> int{?}::T          [-- one integer or none: abc can be deleted --]",
                                                                 "abc?typeq -> 324                [-- abc can only reference 324 --]",
                                                                 "abc?typeq -> {1,3}int{*}::T     [-- abc and the levels one and two below it hold integers only --]",
                                                                 "/people/+?typeq -> person{*}::T [-- every entry under /people is a person: {2}person{*}::T at /people --]",
                                                                 "xyz -> 5                        [-- undeclared: xyz may hold anything, and the write declares nothing --]"),
                                                         docWrap(DOCS_TYPE,
                                                                 "a documentation structure to attach to objs and access via docq query processor"),
                                                         docWrap(DECS_TYPE,
                                                                 "an algebraic declaration to attach to objs and access via decq query processor"),
                                                         docWrap(DOCQ_TYPE, "documentation qproc",
                                                                 "*docq?docq [-- this documentation --]",
                                                                 "*int?docq  [-- documentation for int::T --]"),
                                                         docWrap(DECQ_TYPE, "declaration qproc"),
                                                         docWrap(MINTQ_TYPE, "mint a unique uri extension to obj vid",
                                                                 "1@abc?mintq [-- 1@abc/235ae3 --]"),
                                                         docWrap(SHORTQ_TYPE, "create an untyped smaller representation of obj referent",
                                                                 "*abc?shortq=10 [-- optional value is max length of obj components (default " +
                                                                         DEFAULT_SHORTQ_MAX_LENGTH + ") --]"),
                                                         docWrap(SAFEQ_TYPE, "warns when the space is being written to"),
                                                         docWrap(INCRQ_TYPE, "internal counter increments and appends value to vid"),
                                                         docWrap(EMBEDQ_TYPE,
                                                                 "store and retrieve an obj's vector embedding. On a vec space, embedq::[model=>!*<location>] references the model the space embeds with, read at each write: a spec there is built into a model at every write, and with nothing there a write that brings no embedding fails"),
                                                         docWrap(CONSTQ_TYPE, "prevents the vid from being mutated once set"),
                                                         docWrap(REFQ_TYPE, "enables uri-to-uri referencing"),
                                                         docWrap(LINEQ_TYPE, "read or write a str to another str at a particular line or line range",
                                                                 "*<mtron.txt?lineq=14>    [-- \"line 14\"                             --][-- read a single line  --]",
                                                                 "<mtron.txt?lineq=14>     -> \"line 14 replacement\"                     [-- write a single line --]",
                                                                 "<mtron.txt?lineq=14-25>  -> \"\"\"line 14\\\u200Bnthrough 25 replacement\"\"\"     [-- write a line range  --]",
                                                                 "*<mtron.txt?lineq=14-25> [-- \"\"\"line 14\\\u200Bnthrough 25 replacement\"\"\" --][-- read a line range   --]",
                                                                 "*<mtron.txt?mimeq=text/plain&lineq=2>                                 [-- read 2nd line of the mime transformed encoding --]"),
                                                         docWrap(PARTQ_TYPE, "partition an mtron bag or newline-delimited JSON by count, weighted labels or a path of cuts. Each label holds a from instruction. Apply it to read the part",
                                                                 "*<data.mtron?partq=4>             [-- [1=>*<data.mtron?partq=1-2108>,2=>...,3=>...,4=>...] --]",
                                                                 "*<data.mtron?partq=[{2}//0,//1]>  [-- [//0=>*<...>,//1=>*<...>]: //0 twice //1's bytes --]",
                                                                 "*<data.mtron?partq=4/3>           [-- the members of the third of four parts --]"),
                                                         docWrap(MIMEQ_TYPE, "maps the obj to the specified mime type"), docWrap(LOCKQ_TYPE,
                                                                                                                                 "advisory locks over regions of space: a write to a uri matching a held, unexpired lock throws",
                                                                                                                                 "cs:src/#?lockq -> lock::[usr=>/usr/agent1,expire=>datetime://...]   [-- acquire --]",
                                                                                                                                 "cs:src/.../Foo.java -> ...                                          [-- throws while locked --]",
                                                                                                                                 "cs:src/#?lockq -> noobj                                             [-- release --]")),
                                                     uri(CONST), lst(
                        /*docWrap(NONE, "a token uri denoting nothing. used for deleting obj in space.")*/), uri(INST),
                                                     lst(Stream.of(Stream.of(MTest.instruction(), MDoc.instruction()), MPckg.instructions().stream(),
                                                                   Bytes.BytesType.insts().stream(), mInsts.int_insts().stream(), mInsts.real_insts().stream(),
                                                                   mInsts.bool_insts().stream(), mInsts.bytes_insts().stream(), mInsts.str_insts().stream(),
                                                                   mInsts.uri_insts().stream(), mInsts.rels_insts().stream(), mInsts.lsts_insts().stream(),
                                                                   mInsts.rec_insts().stream(), mInsts.inst_insts().stream(), mInsts.code_insts().stream(),
                                                                   mInsts.objs_insts().stream(), mInsts.fail_insts().stream(), ObjType.insts().stream(), Stream.of(
                                                                             docWrap(instC(M_ISA_INST_TID.extend("save").dom(ALL).rng(ALL), lst(),
                                                                                           (lhs, inst) -> lhs.save()),
                                                                                     "persist the lhs obj at its own vid — a no-op when the lhs has no vid",
                                                                                     "42@abc.save()   [-- 42@abc --]"), docWrap(instA(INST_CTOR_TID),
                                                                                                                                "the generic type constructor — the base of the type-literal syntax, refined by each type to its own constructor: \\(c_{\\tau}(\\mathrm{spec}) \\mapsto v : \\tau\\)",
                                                                                                                                "memspace::[data=>/usr/marko]   [-- a memspace::T built from its constructor arg --]"),
                                                                             docWrap(instC(M_ISA_INST_TID.extend("lcd").dom(ALL.maybe()).rng(ALL.maybe()),
                                                                                           lst(T(ALL_STAR)), (lhs, inst) -> Type.Helper.findLCD(
                                                                                                     inst.arg(0).stream().map(o -> o.isType() ? o.asType() : o.type())
                                                                                                             .toList())), null, "the lcd of the arg type set",
                                                                                     Map.of(jnt(0), "a collection of objs (non-type obj types are extracted)"),
                                                                                     "calculates the deepest branch of the type hierarchy for which all the argument types are a refinement off")))
                                                                 .flatMap(i -> i)), uri(REWRITE), lst(
                        // capture the original (pre-collapse) code for profile(): runs
                        // FIRST so the id/plus/mult collapses below don't strip the
                        // code before it is timed.
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("profile_analysis").q(ZINDEX, 1000),
                                                        code -> {
                                                            final List<Inst> insts = code.insts();
                                                            if (insts.isEmpty() || insts.size() < 2) return code;
                                                            // TWO MARKERS, ONE CAPTURE: the profile() a
                                                            // writer types, and the bare
                                                            // profile_collate() a distribution plan
                                                            // ends a profiled master's run with
                                                            // (Shard), its lanes answering reports. A
                                                            // minted collator carries its run as its
                                                            // argument, so it is never a marker.
                                                            final Tuple.Pair<Integer, Inst> profileInst =
                                                                    IteratorUtil.indexedStream(insts.iterator())
                                                                            .filter(i -> PROFILE_INST_TID.equals(i.get1().tid().basePath()) ||
                                                                                    (PROFILE_COLLATE_TID.equals(i.get1().tid().basePath()) &&
                                                                                            i.get1().args().isEmpty())).findAny().orElse(null);
                                                            if (null == profileInst) return code;
                                                            final List<Inst> preceding = new ArrayList<>(insts.subList(0, profileInst.get0()));
                                                            // capture the pre-collapse code by CLOSURE,
                                                            // not as an inst arg — an arg (even
                                                            // block-wrapped) is resolved/collapsed by
                                                            // the outer resolve, which would strip
                                                            // id()/plus(0)/mult(1) before the rewrite
                                                            // can be timed.
                                                            final Code precedingCode = MCode.of(preceding);
                                                            final List<Inst> bundledCode = new ArrayList<>();
                                                            // dom is maybe (not maybeSome): one lhs in,
                                                            // exactly one report out. a bulk (gather)
                                                            // dom made the monad loop apply this inst
                                                            // *and* flush it through the barrier, so
                                                            // profile() returned two reports — a {2}
                                                            // objs, printed as two tables end to end.
                                                            bundledCode.add(PROFILE_INST_TID.equals(profileInst.get1().tid().basePath()) ?
                                                                                    profileAnalysis(precedingCode) : profileCollate(precedingCode));
                                                            if (profileInst.get0() + 1 < insts.size()) {
                                                                final Inst capInst = insts.get(profileInst.get0() + 1);
                                                                bundledCode.add(capInst.dom(PROFILE_REPORT_TYPE));
                                                                if (profileInst.get0() + 2 < insts.size()) {
                                                                    bundledCode.addAll(insts.subList(profileInst.get0() + 2, insts.size()));
                                                                }
                                                            }
                                                            return code.jvm(bundledCode);
                                                        }),
                                "rewrites a().b().c().profile() to profile_analysis(a().b().c()), and a distribution plan's a().branch(…).profile_collate() to profile_collate(a().branch(…)), the master's run timed around its branch: \\(\\mathrm{profile} \\leadsto \\mathrm{profile\\_analysis}(\\ldots)\\)"),

                        // THE UNIT LAW (Marko, 2026-11-08): monoid_theory states op(id)
                        // ⇝ ε, every monoid instance a carrier declares binds it
                        // (Law.Helper.rules), and each bound unit drops from a chain.
                        // The theories are /m's, so the law runs on the base path, the
                        // category imported or not: it is the id_removal and the
                        // plus_zero / mult_one this table once written syntactically,
                        // now read off the declared algebras (code's mul_monoid binds
                        // id(), since composition is adjacency). THE IDENTITY IS A
                        // VALUE, SO THE OPERAND IS COMPARED, one rule at a time: a
                        // match only type-tests, and a computed operand passes by its
                        // range (plus(map(3).neg()) would pass as plus(0), and
                        // derivation_contraction would never see it). Only
                        // composition's identity is one: the additive group's id is
                        // end, composition's zero, and taking it for the identity
                        // turned 5.end() into 5. A lone instruction is a selector (a
                        // payload), not a morphism to collapse, so the bare identity
                        // stays alone; a sole unit such as [plus(0)] still drops.
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("theory_unit_removal"), code -> {
                                    Code out = code;
                                    for (final Rec unit : Law.Helper.rules(MONOID_THEORY_TID)) {
                                        // the unit's equation read off its raw
                                        // map: a rel minted per unit per pass
                                        // type-checked itself
                                        final Inst term =
                                                unit.recValue().keySet().iterator().next().asCall().insts().getFirst();
                                        out = Law.Helper.rewrite(out, List.of(unit), (scanned, start, length) ->
                                                term.args().equals(scanned.insts().get(start).args()) &&
                                                        (!term.args().isEmpty() || 1 < scanned.insts().size()));
                                    }
                                    return out;
                                }),
                                "the monoid's identity rule, stated once on monoid_theory and bound by every monoid instance of the operand's type: an operation applied to its own identity drops out, \\(\\mathrm{op}(\\mathrm{id}) \\leadsto \\varepsilon\\), and code's identity operation drops out of a chain, composition being adjacency. e.g. \\(x + 0 \\leadsto x\\), \\(x \\cdot 1 \\leadsto x\\), \\(x \\cdot \\langle\\rangle \\leadsto x\\), \\(x \\cdot \\mathrm{id} \\leadsto x\\)"),

                        // ONE REWRITE PER RULE (Marko, 2026-11-10; its rules alone,
                        // 2026-11-13): each carries its rules as its declared argument
                        // (InstSet.Helper.rewriter) and hands them to
                        // Law.Helper.rewrite under its own gate. A law's rule is stated
                        // in the name op, which the law's claimants bind
                        // (Law.Helper.claimed), and its gate reads the law at the
                        // carrier flowing into the run (Rewriter.Helper.carriers)
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("map_nest"), MAP_NEST,
                                                        (code, rules) -> Law.Helper.rewrite(code, List.of(rules),
                                                                                            (scanned, start, length) -> true)),
                                "the stream lift is idempotent: a mapping of a mapping is the mapping, whatever it maps, \\(\\mathrm{map}(\\mathrm{map}(f)) \\leadsto \\mathrm{map}(f)\\). e.g. \\(\\mathrm{map}(\\mathrm{map}(\\mathrm{sum})) \\leadsto \\mathrm{map}(\\mathrm{sum})\\)"),
                        // the hole ranges over the form: a run changes only where the
                        // operation of what the hole captured, an instruction or the op
                        // symbol a chain carries before resolution (map(neg)), declares
                        // the mapper form
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("form_map_unwrap"), FORM_MAP_UNWRAP,
                                                        (code, rules) -> {
                                                            Code out = code;
                                                            for (final Map.Entry<Obj, Obj> rule : rules.recValue().entrySet()) {
                                                                final List<Inst> pattern = rule.getKey().asCall().insts();
                                                                out = Law.Helper.rewrite(out, List.of(rec(rule.getKey(), rule.getValue())),
                                                                                         (scanned, start, length) -> {
                                                                                             final Map<fURI, Obj> holes = Code.Helper.bind(
                                                                                                     scanned.insts().subList(start, start + length), pattern);
                                                                                             return null != holes && !holes.isEmpty() && holes.values().stream()
                                                                                                     .allMatch(hole -> Inst.Form.mapper ==
                                                                                                             InstBuilder.declaredForm(
                                                                                                                     hole.isInst() ? hole.asInst().tid() :
                                                                                                                             hole.isUri() ?
                                                                                                                                     Machine.current().memory()
                                                                                                                                             .alignPrefix(
                                                                                                                                                     hole.uriValue()) :
                                                                                                                                     null));
                                                                                         });
                                                            }
                                                            return out;
                                                        }),
                                "the stream lift unwraps: a mapping of a mapper is the mapper, \\(\\mathrm{map}(f) \\leadsto f\\), where the operation of \\(f\\) declares the mapper form. e.g. \\(\\mathrm{map}(\\mathrm{neg}) \\leadsto \\mathrm{neg}\\), while \\(\\mathrm{map}(\\mathrm{sum})\\) stays"),
                        // an involution at the carrier, by its own declared law or as
                        // the carrier's additive-group inverse
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_involution"), LAW_INVOLUTION,
                                                        (code, rules) -> Law.Helper.rewrite(code, Law.Helper.claimed(rules, Law.involution),
                                                                                            (scanned, start, length) -> {
                                                                                                final Inst op = scanned.insts().get(start);
                                                                                                final Type carrier = Rewriter.Helper.carriers(scanned).get(start);
                                                                                                if (Law.Helper.declares(op, carrier, Law.involution))
                                                                                                    return true;
                                                                                                final Inst inverse = TheoryHelper.invInst(carrier);
                                                                                                return !inverse.isNoObj() && inverse.test(op);
                                                                                            })),
                                "the involution law: an adjacent pair of an operation that is an involution at the chain's carrier drops out, \\(f \\cdot f \\leadsto \\varepsilon\\), as does a pair of the carrier's additive-group inverse. e.g. \\(\\mathrm{neg} \\cdot \\mathrm{neg} \\leadsto \\varepsilon\\)"),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_idempotent"), LAW_IDEMPOTENT,
                                                        (code, rules) -> Law.Helper.rewrite(code, Law.Helper.claimed(rules, Law.idempotent),
                                                                                            (scanned, start, length) -> Law.Helper.declares(scanned.insts().get(start),
                                                                                                                                            Rewriter.Helper.carriers(scanned).get(start), Law.idempotent))),
                                "the idempotent law: an adjacent pair of an operation declared idempotent at the chain's carrier, its operands equal, is one, \\(f \\cdot f \\leadsto f\\). e.g. \\(\\mathrm{ucase} \\cdot \\mathrm{ucase} \\leadsto \\mathrm{ucase}\\)"),
                        // a fold: the contract dispatch picks at the carrier gathers
                        // many to one (a reducer or a join), and the operation is
                        // declared monoidic there -- the structure a repeated fold is
                        // idempotent on
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_monoidic"), LAW_MONOIDIC,
                                                        (code, rules) -> Law.Helper.rewrite(code, Law.Helper.claimed(rules, Law.monoidic),
                                                                                            (scanned, start, length) -> {
                                                                                                final Inst op = scanned.insts().get(start);
                                                                                                // A PAGED FOLD IS NO FOLD OF THE WHOLE (Marko, 2026-12-17: a
                                                                                                // stated dom is used, never widened): pages of pages are not
                                                                                                // pages, so a fold whose call states a bounded dom keeps it
                                                                                                if (IntStream.range(start, start + length).mapToObj(scanned.insts()::get)
                                                                                                        .anyMatch(fold -> fold.tid().hasDom() && !fold.isGather()))
                                                                                                    return false;
                                                                                                final Rec declared = Law.Helper.declared(op.tid().basePath(),
                                                                                                                                         Rewriter.Helper.carriers(scanned).get(start));
                                                                                                if (declared.isNoObj())
                                                                                                    return false;
                                                                                                final Inst.Form form = Inst.Form.of(op.tid(declared.atDirect(OBJ).tid()));
                                                                                                return (Inst.Form.reducer == form || Inst.Form.join == form) &&
                                                                                                        Law.Helper.declares(declared, Law.monoidic);
                                                                                            })),
                                "the monoidic law: a fold of a fold is the fold, \\(f \\cdot f \\leadsto f\\), for a reducer or join declared monoidic at the chain's carrier. e.g. \\(\\mathrm{sum} \\cdot \\mathrm{sum} \\leadsto \\mathrm{sum}\\)"),
                        // THE STRICTER BOUND: the gate reads the bounds a and b its run
                        // bound, so each claimed rule runs under its own pattern. The
                        // bound kept, b, is ordered past a by the comparison itself (b
                        // > a under gt, b < a under lt), or the two are equal. The
                        // comparison is evaluated, so it must be declared pure as well
                        // as poset at the carrier, and both bounds must be values. A
                        // pair the order relates neither way stays
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_poset"), LAW_POSET,
                                                        (code, rules) -> {
                                                            Code out = code;
                                                            for (final Rec rule : Law.Helper.claimed(rules, Law.poset)) {
                                                                final List<Inst> pattern =
                                                                        rule.recValue().keySet().iterator().next().asCall().insts();
                                                                out = Law.Helper.rewrite(out, List.of(rule), (scanned, start, length) -> {
                                                                    final Map<fURI, Obj> names =
                                                                            Code.Helper.bind(scanned.insts().subList(start, start + length),
                                                                                             pattern);
                                                                    final Obj a = null == names ? null : names.get(f("a"));
                                                                    final Obj b = null == names ? null : names.get(f("b"));
                                                                    if (null == a || null == b || a.isCall() || b.isCall())
                                                                        return false;
                                                                    final Inst comparison =
                                                                            scanned.insts().get(start).arg(0).asCall().insts().getFirst();
                                                                    final Rec declared = Law.Helper.declared(comparison.tid().basePath(),
                                                                                                             Rewriter.Helper.carriers(scanned).get(start));
                                                                    return Law.Helper.declares(declared, Law.poset) &&
                                                                            Law.Helper.declares(declared, Law.pure) && (a.equals(b) ||
                                                                            Processor.Helper.apply(b, comparison.args(lst(a))).booleanCheck());
                                                                });
                                                            }
                                                            return out;
                                                        }),
                                "the poset law: two filters on one comparison are the filter on the stricter bound, the comparison evaluated to tell which, \\(x > a \\wedge x > b \\Leftrightarrow x > \\max(a, b)\\). e.g. \\(\\mathrm{is}(\\mathrm{gt}(1)) \\cdot \\mathrm{is}(\\mathrm{gt}(3)) \\leadsto \\mathrm{is}(\\mathrm{gt}(3))\\)"),
                        // THE ABSORBED RUN: the rule's {+}#, which a rewrite takes as
                        // long as it can and shortens where this refuses it, never
                        // holds the seed (the chain's initial form, read off the
                        // contract its typing resolved it to), and the op must be
                        // absorbing at the carrier flowing into it. Dropping each
                        // instruction of the run must not change what the op answers,
                        // read off declarations alone, so an undeclared op is never
                        // dropped. PURE: one that is not is effectful (side, print, to)
                        // and stops the run. MULTIPLICITY: a terminal op (rng {0})
                        // answers noobj whatever reaches it, so any pure instruction
                        // goes; any other answers a constant per obj, so the
                        // instruction must hand it one obj per obj -- a mapper, or a
                        // filter when the op is non-strict, its {?} dom firing on the
                        // noobj the filter leaves ({1,2,3}.is(gt(1)).zero() is {2}0).
                        // CARRIER: the op's law was read for the chain's carrier, so
                        // the instruction maps its own carrier to itself at both ends,
                        // since a declaration is found by EITHER end
                        // (5.as(str::T).zero() is '', not 0)
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_absorbing"), LAW_ABSORBING,
                                                        (code, rules) -> Law.Helper.rewrite(code, Law.Helper.claimed(rules, Law.absorbing),
                                                                                            (scanned, start, length) -> {
                                                                                                final List<Type> carriers = Rewriter.Helper.carriers(scanned);
                                                                                                final int last = start + length - 1;
                                                                                                final Inst seed = Rewriter.Helper.contracts(scanned).getFirst();
                                                                                                if (0 == start && null != seed && seed.isInitial())
                                                                                                    return false;
                                                                                                // A CONSTANT TAKES NO ARGUMENT (2026-12-10): an operation that takes
                                                                                                // one and declares absorbing has an absorbing element, the zero
                                                                                                // select?uri<=uri[lst] keeps whatever its mask, and what reaches it
                                                                                                // still changes what it answers
                                                                                                if (0L < scanned.insts().get(last).args().count())
                                                                                                    return false;
                                                                                                final Rec absorbing =
                                                                                                        Law.Helper.declared(scanned.insts().get(last).tid().basePath(),
                                                                                                                            carriers.get(last));
                                                                                                if (!Law.Helper.declares(absorbing, Law.absorbing))
                                                                                                    return false;
                                                                                                final fURI op = absorbing.atDirect(OBJ).tid();
                                                                                                final Long least = op.dom().c().min();
                                                                                                return IntStream.range(start, last).allMatch(i -> {
                                                                                                    final Rec prior =
                                                                                                            Law.Helper.declared(scanned.insts().get(i).tid().basePath(),
                                                                                                                                carriers.get(i));
                                                                                                    // a swallowed
                                                                                                    // instruction is
                                                                                                    // dropped with
                                                                                                    // everything it is
                                                                                                    // handed, so all of it
                                                                                                    // must be pure
                                                                                                    if (prior.isNoObj() ||
                                                                                                            !scanned.insts().get(i).tid(prior.atDirect(OBJ).tid()).isPure())
                                                                                                        return false;
                                                                                                    if (op.rng().c().isZero())
                                                                                                        return true;
                                                                                                    final fURI tid = prior.atDirect(OBJ).tid();
                                                                                                    final fURI dom = tid.dom().basePath();
                                                                                                    if (!dom.equals(tid.rng().basePath()) || !(dom.isGeneric() ||
                                                                                                            (null != carriers.get(i).vid() &&
                                                                                                                    dom.equals(carriers.get(i).vid().basePath()))))
                                                                                                        return false;
                                                                                                    final Inst.Form form = Inst.Form.of(scanned.insts().get(i).tid(tid));
                                                                                                    return Inst.Form.mapper == form ||
                                                                                                            (Inst.Form.filter == form && (null == least || 0L >= least));
                                                                                                });
                                                                                            })),
                                "the absorbing law \\(g \\cdot f \\leadsto f\\): an operation of no argument declared absorbing at the chain's carrier, a constant, swallows the run before it that cannot change what it answers -- pure instructions that hand it one obj per obj and keep the carrier, a filter too when its dom is non-strict, any pure instruction when it answers noobj, never the seed. e.g. \\((x + 3) \\cdot \\mathrm{zero} \\leadsto x \\cdot \\mathrm{zero}\\), while \\(\\{1,2,3\\}.\\mathrm{is}(\\mathrm{gt}(1)).\\mathrm{zero}\\) keeps its filter"),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("else_after_count"), ELSE_AFTER_COUNT,
                                                        (code, rules) -> Law.Helper.rewrite(code, List.of(rules),
                                                                                            (scanned, start, length) -> true)),
                                "count is total, so an else after it is dead code: \\(\\mathrm{count} \\cdot \\mathrm{else}(x) \\leadsto \\mathrm{count}\\)"),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("filter_float"), mInstSet::filterFloat),
                                "A meta-filter \\(W_n \\in \\{\\mathrm{take}(n),\\mathrm{skip}(n)\\}\\), n a literal int, chooses by position alone, so it slides left past every pure step with fixed arguments that answers one copy per copy, whatever the carrier: \\(f_1 \\cdots f_k \\cdot W_n \\leadsto W_n \\cdot f_1 \\cdots f_k\\), each \\(f_i\\) with \\(c_{dom} = c_{rng} = 1\\). A run of pure, total filters on one carrier commutes, so it sorts by rank \\(c/(1-s)\\), its cost over the share it drops: an equality first, a type check last, a disequality after it."),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("law_window"), mInstSet::composeWindows),
                                "Compose adjacent nonnegative skip and take windows in order. A skip consumes at most the remaining limit, and a take tightens it."),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("range_skip_take"), RANGE_SKIP_TAKE,
                                                        (code, rules) -> Law.Helper.rewrite(code, List.of(rules),
                                                                                            (scanned, start, length) -> true)),
                                "a window is a skip and a take, its bounds literal ints: \\(\\mathrm{range}(i, n) \\leadsto \\mathrm{skip}(i) \\cdot \\mathrm{take}(n)\\)"),

                        // THE INVERSE LAW: group_theory states op(a)·op(inv(a)) ⇝ ε and
                        // op(inv(a))·op(a) ⇝ ε, every group instance a carrier declares
                        // binds them (Law.Helper.rules), and an adjacent pair with
                        // equal operands cancels where the second is the inverse the
                        // first declares at the chain's carrier, in that direction. The
                        // theories are /m's. A declared inverse is one-sided:
                        // inverse(f) = g claims x.f().g() = x (f a section, g its
                        // retraction), never x.g().f() = x -- on int, x.mult(2).div(2)
                        // is x but 5.div(2).mult(2) is 4. Endpoints are unavailable
                        // before resolution, so the operand type that selected the
                        // declaration is the type guard. An operand that is its type's
                        // declared zero never cancels: the zero annihilates under mult
                        // (mult(0) has no inverse), and under plus it is the unit law's
                        // anyway. An involution's pair is law_involution's.
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("inverse_cancellation"),
                                                        code -> Law.Helper.rewrite(code, Law.Helper.rules(GROUP_THEORY_TID),
                                                                                   (scanned, start, length) -> {
                                                                                       final Inst a = scanned.insts().get(start);
                                                                                       final Inst b = scanned.insts().get(start + 1);
                                                                                       final fURI inverse = TheoryHelper.roleAddress(
                                                                                               Law.Helper.declared(a.tid().basePath(),
                                                                                                                   Rewriter.Helper.carriers(scanned).get(start)), INVERSE);
                                                                                       return null != inverse && b.tid().basePath().equals(inverse.basePath()) &&
                                                                                               a.args().equals(b.args()) && a.args().elements().noneMatch(
                                                                                               arg -> TheoryHelper.instances(arg.type()).jvm().values().stream()
                                                                                                       .anyMatch(block -> block.isRec() &&
                                                                                                               arg.equals(block.asRec().at(ZERO))));
                                                                                   })),
                                "the inverse law \\(f \\cdot f^{-1} \\leadsto \\varepsilon\\) on the declared opposing edge: an adjacent inverse pair with equal operands cancels -- \\(x + 3 - 3 \\leadsto x\\), \\(x \\cdot 2 \\div 2 \\leadsto x\\)"),

                        // DERIVATION CONTRACTION: a derived instruction's primitive
                        // composition folds back to the derived operation (plus . neg
                        // |-> minus, mult . inv |-> div), read off the derivations
                        // instructions declare beside themselves
                        // (Law.Helper.derivations). Each equation runs backward: every
                        // contiguous run that tests the rhs becomes the lhs, its holes
                        // reading what the rhs's holes matched. The rhs is matched as a
                        // whole WINDOW (a one-instruction rhs nests its composition in
                        // its args, plus(map(#::T@b).neg())), since matching only its
                        // last instruction would contract every sum to count. AN
                        // EQUATION SPEAKS WHERE ITS CONTRACT RUNS (Marko, 2026-11-08):
                        // only where the carrier flowing into the run dispatches the
                        // derived op to the contract that declares it
                        // (Law.Helper.selects). Real's div ≡ mult·inv once contracted
                        // an int's 7.mult(2.inv()) to a truncating div, and int's minus
                        // ≡ plus·neg a lst's plus into the lst minus.
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("derivation_contraction"), code -> {
                                    Code out = code;
                                    for (final Map.Entry<fURI, List<Rec>> contraction : Law.Helper.contractions().entrySet()) {
                                        // range_skip_take orients this equation toward the two primitives. Contracting it
                                        // here would undo that rewrite and hide take's finite demand from the processor.
                                        if (RANGE_INST_TID.equals(contraction.getKey().basePath())
                                                && RANGE_LHS.equals(contraction.getValue().getFirst().atDirect(RANGE_RHS))) continue;
                                        out = Law.Helper.rewrite(out, contraction.getValue(),
                                                                 (scanned, start, length) -> Law.Helper.selects(
                                                                         Rewriter.Helper.carriers(scanned).get(start), contraction.getKey()));
                                    }
                                    return out;
                                }),
                                "folds a derived instruction's primitive composition back to the derived operation, from the type's declared \\(\\mathrm{derivation}\\): \\(\\mathrm{plus} \\cdot \\mathrm{neg} \\leadsto \\mathrm{minus}\\), \\(\\mathrm{mult} \\cdot \\mathrm{inv} \\leadsto \\mathrm{div}\\)"),

                        // THE CODE RING'S NORMAL FORMS, read off the additive op its
                        // theory declares (branch): the left-distributive form (Marko,
                        // 2026-11-10: two parallel expressions run as one, branched
                        // where their instructions differ), a·b + a·c ⇝ a·(b + c); like
                        // terms, x + x ⇝ x{2}; and the one-term sum, S(x) ⇝ x. The
                        // category registered the last two until 2026-11-12: its
                        // rewrites are /m's now. Each reads the op off the code ring's
                        // declared theory at rewrite time, so no body names branch, and
                        // a code ring that declares no additive op leaves the chain as
                        // it is. The op is matched by its base path: it is registered
                        // generic, so a space read's admitted() would drop it, and the
                        // bare address is unique to the code ring. Two members are the
                        // same term by Law.Helper.sameMember, the one test both laws
                        // read.
                        //
                        // THE LEFT-DISTRIBUTIVE FORM goes as far as the like-term
                        // normal form and no further: one shared instruction a pass
                        // (the fixpoint reaches a longer prefix); every member alike in
                        // its head and point, so no point moves, and in its span, or
                        // sharing the shortest of exact runs; every member keeping a
                        // remainder, so no unit is introduced; and the head pure, as it
                        // then runs once instead of once per member. The head takes one
                        // obj at a time (a mapper, filter or flatmapper), so the members
                        // it heads hold one obj a call, and the factored branch keeps
                        // that grain: a branch no call states takes the meet of its
                        // members' domains (Inst.Helper#grainOf), so where a remainder's head
                        // would take more, the factored branch states the grain the
                        // members had
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("branch_factor"), code -> {
                                    final fURI op = TheoryHelper.additiveOperation(T(CODE_TID));
                                    if (null == op) return code;
                                    final List<Inst> insts = code.insts();
                                    final Predicate<Obj> factorable =
                                            m -> m.isCode() && m.c().isOne() && 1 < m.asCode().insts().size();
                                    // the rewriter runs before resolution, so a
                                    // head's form and purity are read for the
                                    // carrier flowing into its branch.
                                    // EVERY CHAIN IS PROBED, ONE WITHOUT THE OP
                                    // TOO: the probe memoizes a chain that
                                    // resolves whole (Resolver.Helper
                                    // .RESOLVE_CACHE), and the compile's resolve
                                    // stage is answered that entry when no later
                                    // rule changes the chain, so skipping the
                                    // probe moves its cost there. The memo keys
                                    // the instructions (2026-12-24), not the
                                    // code, so a chain a later rule rewrites in
                                    // place (DBRewriteBuilder's selfJVM,
                                    // split_merge_*, pred_extract) is resolved
                                    // again, and its plan runs (a branch
                                    // member's does not yet: open)
                                    final List<Type> carriers = Rewriter.Helper.carriers(code);
                                    boolean changed = false;
                                    final List<Inst> out = new ArrayList<>(insts.size() + 1);
                                    for (int i = 0; i < insts.size(); i++) {
                                        final Inst inst = insts.get(i);
                                        // A LAYOUT FACTORS NOTHING: a head run
                                        // ahead of a deal changes what each
                                        // lane is dealt (a filter moves the
                                        // members between lanes), and a lane's
                                        // head is its move
                                        final List<Obj> members =
                                                op.basePath().equals(inst.tid().basePath()) && !inst.args().isRec() &&
                                                        !BranchInst.isLayout(inst) ? inst.args().elements().toList() :
                                                        List.of();
                                        final Inst head = 2 > members.size() || !factorable.test(members.getFirst()) ? null :
                                                members.getFirst().asCode().insts().getFirst();
                                        final Rec declared = null == head ? noobjRec() :
                                                Law.Helper.declared(head.tid().basePath(), carriers.get(i));
                                        // HEADS ALIKE BUT FOR AN EXACT SPAN
                                        // SHARE THEIR SHORTEST RUN (Marko,
                                        // 2026-11-15: a span stays on its
                                        // instruction), a^m.b + a^n.c = a^m.(b
                                        // + a^(n-m).c): {2}plus(1).mult(3) and
                                        // {3}plus(1).mult(4) share {2}plus(1),
                                        // as their unrolled chains shared
                                        // plus(1).plus(1), the longer keeping
                                        // the rest of its run
                                        final boolean exact = null != head && members.stream().allMatch(
                                                m -> factorable.test(m) && m.asCode().insts().getFirst().tid().s().isExact() &&
                                                        0 < m.asCode().insts().getFirst().tid().s().min());
                                        if (declared.isNoObj() ||
                                                !EnumSet.of(Inst.Form.mapper, Inst.Form.filter, Inst.Form.flatmapper).contains(
                                                        Inst.Form.of(head.tid(declared.atDirect(OBJ).tid())).subring()) ||
                                                !head.tid(declared.atDirect(OBJ).tid()).isPure() || !members.stream().allMatch(
                                                m -> factorable.test(m) && Law.Helper.sameMember(exact ?
                                                                                                         m.asCode().insts().getFirst()
                                                                                                                 .tid(m.asCode().insts().getFirst().tid().s(head.tid().s())) :
                                                                                                         m.asCode().insts().getFirst(), head) &&
                                                        m.asCode().insts().getFirst().tid().p().equals(head.tid().p()))) {
                                            out.add(inst);
                                            continue;
                                        }
                                        final long shortest = exact ?
                                                members.stream().mapToLong(m -> m.asCode().insts().getFirst().tid().s().min())
                                                        .min().orElseThrow() : 0L;
                                        changed = true;
                                        // a narrowed span is a fresh
                                        // instruction (instB writes the tid),
                                        // never a clone (Shard.unroll)
                                        out.add(!exact || shortest == head.tid().s().min() ? head :
                                                        instB(head.tid().s(cInt.of(shortest)), head.args()));
                                        final List<Obj> remainders = members.stream().map(m -> {
                                            final List<Inst> rest = new ArrayList<>(m.asCode().insts());
                                            final Inst shared = rest.removeFirst();
                                            if (exact && shortest < shared.tid().s().min()) rest.addFirst(
                                                    instB(shared.tid().s(cInt.of(shared.tid().s().min() - shortest)),
                                                          shared.args()));
                                            return (Obj) MCode.code(rest).tryToInst();
                                        }).toList();
                                        // THE FACTORED BRANCH KEEPS ITS GRAIN
                                        // (2026-12-27): a branch no call states
                                        // takes the grain its members admit
                                        // (Inst.Helper#grainOf), and the shared
                                        // head takes one obj at a time, so
                                        // where the remainders, read for what
                                        // the head emits, would take more, the
                                        // branch states the grain it had, and
                                        // {1,2}.branch(plus(1).count(),plus(1).sum())
                                        // has each member still read one obj
                                        final Type flowing = head.tid(declared.atDirect(OBJ).tid()).rng();
                                        final Inst factored = inst.args(lst(remainders));
                                        out.add(inst.tid().hasDom() || Inst.Helper.takesOneObj(remainders, flowing) ? factored
                                                        : factored.tid(factored.tid().dom(InstSet.A.maybe())));
                                    }
                                    return changed ? MCode.code(out) : code;
                                }),
                                "the left-distributive normal form, law-indexed: members of the algebra's additive op that all start with the same pure instruction share it ahead of the op -- \\(\\mathrm{branch}(a \\cdot b, a \\cdot c) \\leadsto a \\cdot \\mathrm{branch}(b, c)\\), \\(ab + ac = a(b + c)\\) -- one instruction a pass, the heads alike to their point and to their span (exact runs sharing the shortest, \\(a^m b + a^n c \\leadsto a^m (b + a^{n-m} c)\\)) and taking one obj at a time (a map, filter or flatmap), every member keeping a remainder, and the factored branch keeping its members' grain"),
                        // THE LIKE-TERM LAW: equal members of an occurrence of the op
                        // collapse to the member that first appeared, carrying the
                        // summed multiplicities, S(x,x,…,x) ⇝ S(x{n}). A LAYOUT IS A
                        // ROUTE TABLE (BranchInst#isLayout): its members are SCHEDULED
                        // (each runs at its lane's place), not free additive terms.
                        // Equal lanes under ONE key are already summed by the rec
                        // itself (a => x, a => x is a => x{2}), lanes at different
                        // places never collapse, and equal seeded lanes of a planned
                        // deal each hold their own part, which one lane with their
                        // summed point would not. A MEMBER'S MULTIPLICITY is the
                        // coefficient the law sums: an inst's own point p, the point of
                        // a code's last inst (on the member's output), else the obj's
                        // point (a stream's count). Never the head's: a point there
                        // floats past a reducer, so
                        // 5.branch(plus(1).count(),plus(1).count()) collapsed to
                        // plus{2}(1).count() and answered 2, not {2}1. Never the whole
                        // coefficient b·d: a span is part of the function (like terms
                        // share it), so summing it as a point read {?}plus(1) + plus(1)
                        // as plus{1,2}(1). The same holds for a type and a value: a
                        // type's span is its filter's power ({0}nat::T is the identity,
                        // no nat::T) and a value's a run the branch keeps curled
                        // (Marko, 2026-11-18), so terms of one span alone are alike
                        // (Law.Helper.sameMember). The summed point is written back
                        // there, its span untouched
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("branch_collapse"), code -> {
                                    final fURI op = TheoryHelper.additiveOperation(T(CODE_TID));
                                    if (null == op) return code;
                                    final Function<Obj, cInt> multiplicity =
                                            member -> member.isCode() && !member.asCode().insts().isEmpty() ?
                                                    member.asCode().insts().getLast().tid().p() :
                                                    member.isObjs() ? member.c() : member.tid().p();
                                    boolean changed = false;
                                    final List<Inst> out = new ArrayList<>(code.insts().size());
                                    for (final Inst inst : code.insts()) {
                                        if (!op.basePath().equals(inst.tid().basePath()) || inst.args().isRec() ||
                                                2 > inst.args().count() || BranchInst.isLayout(inst)) {
                                            out.add(inst);
                                            continue;
                                        }
                                        final List<Obj> reps = new ArrayList<>();
                                        final List<cInt> sums = new ArrayList<>();
                                        for (final Obj arg : inst.args().elements().toList()) {
                                            int slot = -1;
                                            for (int j = 0; j < reps.size(); j++) {
                                                if (Law.Helper.sameMember(reps.get(j), arg)) {
                                                    slot = j;
                                                    break;
                                                }
                                            }
                                            if (-1 == slot) {
                                                reps.add(arg);
                                                sums.add(multiplicity.apply(arg));
                                            } else sums.set(slot, sums.get(slot).plus(multiplicity.apply(arg)));
                                        }
                                        if (reps.size() < inst.args().count()) {
                                            changed = true;
                                            final List<Obj> merged = new ArrayList<>(reps.size());
                                            // a representative is kept as
                                            // written only when it already
                                            // carries the sum: the first member
                                            // may be zero-pointed
                                            // (branch(id{0}(),id()) sums to 1
                                            // on id{0}()), so a sum of 1 is no
                                            // proof of an unpointed rep
                                            for (int i = 0; i < reps.size(); i++) {
                                                final Obj rep = reps.get(i);
                                                final cInt sum = sums.get(i);
                                                if (multiplicity.apply(rep).equals(sum)) merged.add(rep);
                                                else if (rep.isCode() && !rep.asCode().insts().isEmpty()) {
                                                    final List<Inst> insts = new ArrayList<>(rep.asCode().insts());
                                                    insts.set(insts.size() - 1, insts.getLast().p(sum).asInst());
                                                    merged.add(MCode.code(insts));
                                                } else merged.add(rep.isObjs() ? rep.c(sum) : Law.Helper.withPoint(rep, sum));
                                            }
                                            out.add(inst.args(lst(merged)));
                                        } else out.add(inst);
                                    }
                                    return changed ? MCode.code(out) : code;
                                }),
                                "the additive like-term law, law-indexed: equal members of any occurrence of the algebra's additive op collapse to the single member with the summed coefficients -- on the code ring (S read from \\(\\mathrm{object}[\\mathrm{code}].\\mathrm{law}\\), \\(S = \\mathrm{branch}\\)) \\(\\mathrm{branch}(+2, +4, +2) \\leadsto \\mathrm{branch}(+2\\{2\\}, +4)\\) -- the additive normal form the code ring's distributivity law consumes"),
                        // THE ONE-TERM SUM LAW: an occurrence of the op whose members
                        // have come to one is that member, added to nothing, S(x) ⇝ x.
                        // The frame unwraps and its own coefficient folds into the
                        // member, branch{c}(b) ⇝ b{c}: a code member takes it on its
                        // last inst, where its multiplicity is read, and any other
                        // member takes the multiplication itself. A call member splices
                        // in by its insts, a non-call member lifts to the map that
                        // emits it, stream-transparent either way. A LONE MEMBER IS ONE
                        // TERM AS THE ONE LANE IT MEANS (BranchInst#lanes), and only a
                        // lane that never changes machines (BranchInst#moves) inlines:
                        // the branch's merge returns home (Marko, 2026-11-24), where an
                        // inlined lane keyed to another place, or a member that moves,
                        // would run here or leave the caller wherever it moved. A
                        // SPANNED ONE-TERM SUM IS A RUN of the frame,
                        // never a point on its member (Marko, 2026-11-15): {2}branch(b)
                        // is b.b, so it stays for Inst.Helper.runs to traversal, where
                        // folding its c() (span x point) in made {2}branch(plus{3}(34))
                        // one plus{6}(34)
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("branch_inline"), code -> {
                                    final fURI op = TheoryHelper.additiveOperation(T(CODE_TID));
                                    if (null == op) return code;
                                    boolean changed = false;
                                    final List<Inst> out = new ArrayList<>(code.insts().size());
                                    for (final Inst inst : code.insts()) {
                                        // A DESIGNATOR KEY names its places
                                        // when the branch runs
                                        // (BranchInst#designated), and a branch
                                        // its lanes refuse (a ?split, retired:
                                        // a deal is a partition's) refuses
                                        // there, so neither is inlined, where
                                        // an inlined member would skip the
                                        // refusal
                                        final List<BranchInst.Lane> lanes;
                                        try {
                                            lanes = op.basePath().equals(inst.tid().basePath()) && 1 == inst.args().count() &&
                                                    inst.tid().s().isOne() &&
                                                    (!inst.args().isRec() || !BranchInst.designated(inst)) ?
                                                    BranchInst.lanes(inst) : List.of();
                                        } catch (final MTronException e) {
                                            out.add(inst);
                                            continue;
                                        }
                                        if (1 == lanes.size() && !BranchInst.moves(lanes.getFirst().member())) {
                                            final Obj lone = lanes.getFirst().member();
                                            final cInt c = inst.c();
                                            final Obj member;
                                            if (cInt.ONE().equals(c)) member = lone;
                                            else if (lone.isCode()) {
                                                final List<Inst> insts = new ArrayList<>(lone.asCode().insts());
                                                insts.set(insts.size() - 1, (Inst) insts.getLast().c(o -> o.mult(c)));
                                                member = MCode.code(insts);
                                            } else member = lone.c(o -> o.mult(c));
                                            changed = true;
                                            if (member.isCall()) out.addAll(member.asCall().insts());
                                            else out.add((Inst) map_(member).tryToInst());
                                        } else out.add(inst);
                                    }
                                    return changed ? MCode.code(out) : code;
                                }),
                                "the one-term sum law, law-indexed: an occurrence of the algebra's additive op with a single member is that member added to nothing -- \\(\\mathrm{a} \\cdot \\mathrm{branch}(b) \\cdot \\mathrm{c} \\leadsto \\mathrm{a} \\cdot b \\cdot \\mathrm{c}\\), the frame's own coefficient folded into the member, \\(\\mathrm{branch}\\{c\\}(b) \\leadsto b\\{c\\}\\) -- a non-call member unwraps as the map that emits it, \\(\\mathrm{branch}(x) \\leadsto \\mathrm{map}(x)\\)"),
                        // THE POINT FLOATS OFF A MAP'S ARGUMENT (Marko, 2026-11-17):
                        // map(x{c}) ⇝ map{c}(x), the map emitting c copies of what x
                        // emits once, so its range of one obj holds and map(int{2}::T)
                        // is map{2}(int::T). branch(int::T,int::T) compiles to it: its
                        // like terms sum to branch(int{2}::T) and its one member
                        // inlines as map(int{2}::T). A value or a type floats its point
                        // when the point is exact: a ranged one is a quantifier, and a
                        // call keeps its points where its reducers count them
                                                        /*docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("map_float"), code -> {
                                                            boolean changed = false;
                                                            final List<Inst> out = new ArrayList<>(code.insts().size());
                                                            for (final Inst inst : code.insts()) {
                                                                final Obj arg = MAP_INST_TID.equals(inst.tid().basePath()) && inst.args().isLst() &&
                                                                        1 == inst.args().count() ? inst.arg(0) : noobj();
                                                                final cInt point = arg.isNoObj() || arg.isCall() || (!arg.isType() && !arg.tid().s().isOne())
                                                                        ? cInt.ONE() : arg.isType() ? arg.tid().p() : arg.c();
                                                                if (point.isExact() && null != point.min() && !point.isOne() && !point.isZero()) {
                                                                    final Obj once = arg.isType() ? arg.p(cInt.ONE()) : arg.c(cInt.ONE());
                                                                    final Inst floated = (Inst) map_(once).tryToInst();
                                                                    out.add(floated.tid(floated.tid().s(inst.tid().s()).p(inst.tid().p().mult(point))).asInst());
                                                                    changed = true;
                                                                } else
                                                                    out.add(inst);
                                                            }
                                                            return changed ? MCode.code(out) : code;
                                                        }), "the point floats off a map's argument: \\(\\mathrm{map}(x\\{c\\}) \\leadsto \\mathrm{map}\\{c\\}(x)\\), the map emitting \\(c\\) copies of what \\(x\\) emits once, for a value or a type \\(x\\) and an exact \\(c\\). e.g. \\(\\mathrm{map}(\\mathrm{int}\\{2\\}) \\leadsto \\mathrm{map}\\{2\\}(\\mathrm{int})\\)"),*/

                        // Compress a bare rshift chain into a single traversal: >>.>>.>> =>
                        // >> 3.
                        // DISABLED: the fold is only referentially sound on a uri
                        // (where >> N is a depth traversal); on a rec >> N is still
                        // positional, so >>.>>.>>.>> (a value broadcast) ≠ >> 4 (an
                        // index). Once rec >> N is unified as "descend N", this becomes
                        // sound everywhere.
                        // InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("rshift_chain"),
                        //         code -> code.selfJVM(
                        //                 Rewriter.search(code.insts())
                        //
                        // .match(Tuple.Pair.with(instA(RSHIFT_INST_TID), 2))
                        //                         .rewriteChain(run -> {
                        //                             if (run.stream().anyMatch(i ->
                        // !i.args().isEmpty()))
                        //                                 return run;
                        //                             return
                        // List.of(instB(RSHIFT_INST_TID, lst(jnt(run.size()))));
                        //                         })).asCode()),

                        // Collapse identical branches in split-merge by summing
                        // coefficients
                        // Pattern: -<[inst,inst,...]>- → inst{n}
                        // This leverages the ring structure where identical branches
                        // collapse on merge
                        // Note: Only applies to split-merge pairs, as split alone
                        // creates superposition
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("split_merge_collapse"),
                                                        code -> code.selfJVM(RewriterBuilder.search(code.insts())
                                                                                     .match(List.of(instA(SPLIT_INST_TID), instA(MERGE_INST_TID))).rewrite(map -> {
                                                                    final List<Inst> matched = map.values().stream().toList();
                                                                    final Inst splitInst = matched.get(0);
                                                                    final Inst mergeInst = matched.get(1);

                                                                    if (splitInst.args().count() > 0 && splitInst.arg(0).isLst()) {
                                                                        final Lst branches = splitInst.arg(0).asLst();
                                                                        // Check if all branches
                                                                        // are identical
                                                                        // instructions
                                                                        if (branches.count() > 1) {
                                                                            final List<Obj> branchList = branches.elements().toList();
                                                                            final Obj firstBranch = branchList.get(0);

                                                                            // First check if
                                                                            // firstBranch is an
                                                                            // instruction
                                                                            if (!firstBranch.isInst()) {
                                                                                return matched;
                                                                            }

                                                                            // Check if all
                                                                            // branches are the
                                                                            // same instruction
                                                                            boolean allIdentical = branchList.stream().allMatch(
                                                                                    b -> b.isInst() && b.asInst().tid().basePath()
                                                                                            .equals(firstBranch.asInst().tid().basePath()) &&
                                                                                            b.asInst().args().count() ==
                                                                                                    firstBranch.asInst().args().count() &&
                                                                                            (b.asInst().args().count() == 0 || b.asInst().arg(0)
                                                                                                    .equals(firstBranch.asInst().arg(0))));

                                                                            if (allIdentical) {
                                                                                // Sum the
                                                                                // coefficients
                                                                                // (using max()
                                                                                // since
                                                                                // coefficients
                                                                                // are exact
                                                                                // values)
                                                                                final long totalCoeff =
                                                                                        branchList.stream().mapToLong(b -> b.asInst().c().max())
                                                                                                .sum();

                                                                                // Return single
                                                                                // instruction
                                                                                // with summed
                                                                                // coefficient
                                                                                // The merge is
                                                                                // implicit in
                                                                                // the collapsed
                                                                                // instruction
                                                                                return List.of(firstBranch.asInst().c(c -> cInt.of(totalCoeff))
                                                                                                       .asInst());
                                                                            }
                                                                        }
                                                                    }
                                                                    return matched;
                                                                })).asCode()),
                                "applies the abelian monoid law on split code paths: \\(\\mathrm{split}([f\\{c_1\\}, \\ldots, f\\{c_n\\}]) \\cdot \\mathrm{merge} \\leadsto f\\{\\sum_i c_i\\}\\)"),

                        // Left factoring: pull out common prefix from split branches
                        // Pattern: a-<[b.c.d, b.c.e]>- → a.b.c-<[d, e]>-
                        // This reduces clock cycles by executing common prefix once
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("split_merge_left_factor"),
                                                        code -> code.selfJVM(RewriterBuilder.search(code.asCode().insts())
                                                                                     .match(List.of(instA(SPLIT_INST_TID), instA(MERGE_INST_TID))).repeat()
                                                                                     .rewrite(map -> {
                                                                                         final List<Inst> matched = map.values().stream().toList();
                                                                                         final Inst splitInst = matched.get(0);
                                                                                         final Inst mergeInst = matched.get(1);

                                                                                         if (splitInst.args().count() > 0 && splitInst.arg(0).isLst()) {
                                                                                             final Lst branches = splitInst.arg(0).asLst();
                                                                                             final List<Obj> branchList = branches.jvm();

                                                                                             if (branchList.size() > 1) {
                                                                                                 // Get instruction
                                                                                                 // lists for each
                                                                                                 // branch
                                                                                                 final List<List<Inst>> branchInsts =
                                                                                                         branchList.stream().map(b -> b.<Call>as().insts()).toList();

                                                                                                 // Find common
                                                                                                 // prefix length
                                                                                                 int commonPrefixLen = 0;
                                                                                                 final int minLen =
                                                                                                         branchInsts.stream().mapToInt(List::size).min().orElse(0);

                                                                                                 for (int i = 0; i < minLen; i++) {
                                                                                                     final Inst firstInst = branchInsts.get(0).get(i);
                                                                                                     final int idx = i;
                                                                                                     final boolean allMatch = branchInsts.stream().allMatch(
                                                                                                             insts -> insts.get(idx).tid().equals(firstInst.tid()) &&
                                                                                                                     insts.get(idx).args().equals(firstInst.args()));
                                                                                                     if (allMatch) {
                                                                                                         commonPrefixLen++;
                                                                                                     } else {
                                                                                                         break;
                                                                                                     }
                                                                                                 }

                                                                                                 if (commonPrefixLen > 0 && commonPrefixLen < minLen) {
                                                                                                     // Only optimize
                                                                                                     // if there's a
                                                                                                     // common prefix
                                                                                                     // AND remaining
                                                                                                     // instructions
                                                                                                     // (don't
                                                                                                     // optimize if
                                                                                                     // all branches
                                                                                                     // are identical
                                                                                                     // - that's
                                                                                                     // handled by
                                                                                                     // collapse
                                                                                                     // rewrite)

                                                                                                     // Extract
                                                                                                     // common prefix
                                                                                                     final List<Inst> commonPrefix =
                                                                                                             branchInsts.get(0).subList(0, commonPrefixLen);

                                                                                                     // Create new
                                                                                                     // branches
                                                                                                     // without the
                                                                                                     // common prefix
                                                                                                     final int commonPrefixLenFinal = commonPrefixLen;
                                                                                                     final List<Obj> newBranches = branchInsts.stream()
                                                                                                             .map(insts -> (Obj) MCode.of(
                                                                                                                     insts.subList(commonPrefixLenFinal,
                                                                                                                                   insts.size())).tryToInst()).toList();

                                                                                                     // Return:
                                                                                                     // common_prefix
                                                                                                     // +
                                                                                                     // split(new_branches)
                                                                                                     // + merge
                                                                                                     return Stream.concat(commonPrefix.stream(),
                                                                                                                          Stream.of(instB(SPLIT_INST_TID, lst(lst(newBranches))),
                                                                                                                                    instB(MERGE_INST_TID, lst()))).toList();
                                                                                                 }
                                                                                             }
                                                                                         }
                                                                                         // No optimization possible,
                                                                                         // return original
                                                                                         return matched;
                                                                                     })).asCode()),
                                "leverages distributive ring law to pull common monoidally bound components to the right: \\(\\mathrm{split}([p \\cdot d, p \\cdot e]) \\cdot \\mathrm{merge} \\leadsto p \\cdot \\mathrm{split}([d, e]) \\cdot \\mathrm{merge}\\)"),

                        // Right factoring: pull out common suffix from split branches
                        // Pattern: a-<[b.d, c.d]>- → a-<[b, c]>-.d
                        // This reduces clock cycles by executing common suffix once
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("split_merge_right_factor"),
                                                        code -> code.selfJVM(RewriterBuilder.search(code.asCode().insts())
                                                                                     .match(List.of(instA(SPLIT_INST_TID), instA(MERGE_INST_TID))).repeat()
                                                                                     .rewrite(map -> {
                                                                                         final List<Inst> matched = map.values().stream().toList();
                                                                                         final Inst splitInst = matched.get(0);
                                                                                         final Inst mergeInst = matched.get(1);

                                                                                         if (splitInst.args().count() > 0 && splitInst.arg(0).isLst()) {
                                                                                             final Lst branches = splitInst.arg(0).asLst();
                                                                                             final List<Obj> branchList = branches.jvm();

                                                                                             if (branchList.size() > 1) {
                                                                                                 // Get instruction
                                                                                                 // lists for each
                                                                                                 // branch
                                                                                                 final List<List<Inst>> branchInsts =
                                                                                                         branchList.stream().map(b -> b.<Call>as().insts()).toList();

                                                                                                 // Find common
                                                                                                 // suffix length
                                                                                                 int commonSuffixLen = 0;
                                                                                                 final int minLen =
                                                                                                         branchInsts.stream().mapToInt(List::size).min().orElse(0);

                                                                                                 for (int i = 1; i <= minLen; i++) {
                                                                                                     final int offset = i;
                                                                                                     final Inst firstInst = branchInsts.getFirst()
                                                                                                             .get(branchInsts.getFirst().size() - offset);
                                                                                                     final boolean allMatch =
                                                                                                             branchInsts.stream().allMatch(insts -> {
                                                                                                                 final Inst inst1 = insts.get(insts.size() - offset);
                                                                                                                 return inst1.tid().equals(firstInst.tid()) &&
                                                                                                                         inst1.args().equals(firstInst.args());
                                                                                                             });
                                                                                                     if (allMatch) {
                                                                                                         commonSuffixLen++;
                                                                                                     } else {
                                                                                                         break;
                                                                                                     }
                                                                                                 }
                                                                                                 if (commonSuffixLen > 0 && commonSuffixLen < minLen) {
                                                                                                     // Only optimize
                                                                                                     // if there's a
                                                                                                     // common suffix
                                                                                                     // AND remaining
                                                                                                     // instructions
                                                                                                     // (don't
                                                                                                     // optimize if
                                                                                                     // all branches
                                                                                                     // are identical
                                                                                                     // - that's
                                                                                                     // handled by
                                                                                                     // collapse
                                                                                                     // rewrite)

                                                                                                     // Extract
                                                                                                     // common suffix
                                                                                                     final List<Inst> firstBranchInsts = branchInsts.getFirst();
                                                                                                     final List<Inst> commonSuffix = firstBranchInsts.subList(
                                                                                                             firstBranchInsts.size() - commonSuffixLen,
                                                                                                             firstBranchInsts.size());

                                                                                                     // Create new
                                                                                                     // branches
                                                                                                     // without the
                                                                                                     // common suffix
                                                                                                     final int commonSuffixLenFinal = commonSuffixLen;
                                                                                                     final List<Obj> newBranches = branchInsts.stream()
                                                                                                             .map(insts -> (Obj) MCode.of(insts.subList(0,
                                                                                                                                                        insts.size() - commonSuffixLenFinal))
                                                                                                                     .tryToInst()).toList();

                                                                                                     // Return:
                                                                                                     // split(new_branches)
                                                                                                     // + merge +
                                                                                                     // common_suffix
                                                                                                     return Stream.concat(
                                                                                                             Stream.of(instB(SPLIT_INST_TID, lst(lst(newBranches))),
                                                                                                                       instB(MERGE_INST_TID, lst())),
                                                                                                             commonSuffix.stream()).toList();
                                                                                                 }
                                                                                             }
                                                                                         }
                                                                                         // No optimization possible,
                                                                                         // return original
                                                                                         return matched;
                                                                                     })).asCode()),
                                "leverages distributive ring law to pull common monoidally bound components to the left: \\(\\mathrm{split}([d \\cdot r, e \\cdot r]) \\cdot \\mathrm{merge} \\leadsto \\mathrm{split}([d, e]) \\cdot \\mathrm{merge} \\cdot r\\)"),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("explain_analysis").q(ZINDEX, 1000),
                                                        code -> {
                                                            final List<Inst> insts = code.insts();
                                                            if (insts.isEmpty() || insts.size() < 2) return code;
                                                            final Tuple.Pair<Integer, Inst> explainInst =
                                                                    IteratorUtil.indexedStream(insts.iterator())
                                                                            .filter(i -> i.get1().tid().basePath().equals(EXPLAIN_INST_TID))
                                                                            .findAny().orElse(null);
                                                            if (null == explainInst || explainInst.get0() <= 0)
                                                                return code;
                                                            final List<Inst> preceding = new ArrayList<>(insts.subList(0, explainInst.get0()));
                                                            // capture BOTH stages of the chain by
                                                            // CLOSURE, not as an inst arg — an arg
                                                            // (even block-wrapped) is
                                                            // resolved/collapsed by the outer resolve,
                                                            // which would strip id()/plus(0)/mult(1)
                                                            // before explain can be computed.
                                                            //
                                                            // SUBMITTED is the expression as written.
                                                            // COMPILED is that same chain through the
                                                            // compiler's own rewriter (Code.rewrite ->
                                                            // compiler().process().rewriter()), which is what
                                                            // actually runs — and therefore what
                                                            // explain() REPORTS. Capturing only
                                                            // SUBMITTED (all this once did) made
                                                            // explain() render the pre-collapse chain
                                                            // while the compiler collapsed it: the
                                                            // table then contradicted both the
                                                            // documented "prints the compiled code" and
                                                            // profile(), which measures that same 8 ->
                                                            // 2 reduction.
                                                            //
                                                            // each stage gets its OWN list: the
                                                            // fixpoint replaces its input's inst list
                                                            // in place (selfJVM), so a shared list
                                                            // would hand the submitted table the
                                                            // rewritten rows. The insts themselves are
                                                            // never mutated — a rule that retypes an
                                                            // inst builds a new one — so SUBMITTED
                                                            // keeps rendering what the user wrote.
                                                            final Code submitted = MCode.of(new ArrayList<>(preceding)).resolve(noobj());
                                                            final Code compiled =
                                                                    MCode.of(new ArrayList<>(preceding)).rewrite().resolve(noobj());
                                                            // a chain the laws can empty outright would
                                                            // leave no insts to describe — report the
                                                            // submitted stage in that case rather than
                                                            // tripping over an empty stage list
                                                            final Code reported = compiled.insts().isEmpty() ? submitted : compiled;
                                                            final List<Inst> bundledCode = new ArrayList<>();
                                                            // dom is maybe (not maybeSome), mirroring
                                                            // profile_analysis: one lhs in, exactly one
                                                            // report out. see profile_analysis — a
                                                            // gather dom double-applied the report,
                                                            // which here merged into a single
                                                            // explanation{2} and a double-width
                                                            // >>format.
                                                            bundledCode.add(instC(M_ISA_INST_TID.extend("explain_analysis").dom(ALL.maybe())
                                                                                          .rng(EXPLAIN_REPORT_TID), lst(),
                                                                                  (lhs, inst) -> explainRec(reported, submitted)));
                                                            if (explainInst.get0() + 1 < insts.size()) {
                                                                final Inst capInst = insts.get(explainInst.get0() + 1);
                                                                bundledCode.add(capInst.dom(EXPLAIN_REPORT_TYPE));
                                                                if (explainInst.get0() + 2 < insts.size()) {
                                                                    bundledCode.addAll(insts.subList(explainInst.get0() + 2, insts.size()));
                                                                }
                                                            }
                                                            return code.jvm(bundledCode);
                                                        }),
                                "rewrites a().b().c().explain() to explain_analysis(a().b().c()), carrying trailing insts (e.g. >>format) — \\(\\mathrm{explain} \\leadsto \\mathrm{explain\\_analysis}(\\ldots)\\), mirror of profile_analysis"),
                        // AN EXPLAIN EXTENSION IS A REWRITE (Marko, 2026-11-20): no
                        // query processor and no plugin API. It meets x.explain()
                        // before explain_analysis takes it (it keeps the default
                        // ?zindex) and puts an instruction after the marker that holds
                        // x by closure, as explain_analysis does. explain_analysis
                        // carries that instruction as it carries any after the marker,
                        // so at run time the explanation flows through it: it writes
                        // its rec at ext/<name> and appends that rec's format to the
                        // explanation's. x.explain()>>ext/topology/format is this
                        // extension's view, x.explain()>>format the table with the view
                        // after it. A chain that fans out nowhere has no topology, and
                        // its explanation stays as it was.
                        // THE EQUATION A PLAN REALIZES (Marko, 2026-11-30), an explain
                        // extension as explain_topology is: it meets x.explain() before
                        // law_shard rewrites x (it keeps the default ?zindex, where
                        // explain_analysis runs last), so it holds x as written. At run
                        // time it writes the equation on the explanation that flows
                        // through: equation, x as written = the plan that runs;
                        // desc.rewrite's equation, x as written; and >>format renders
                        // it after the table when the plan lays out lanes (where the
                        // topology draws them), or is not x as written.
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("explain_equation"), code -> {
                                    final List<Inst> insts = code.insts();
                                    final fURI extension = EXPLAIN_INST_TID.extend(EQUATION);
                                    final int marker = IntStream.range(0, insts.size())
                                            .filter(i -> EXPLAIN_INST_TID.equals(insts.get(i).tid().basePath())).findFirst()
                                            .orElse(-1);
                                    if (0 >= marker || insts.stream().anyMatch(inst -> extension.equals(inst.tid().basePath())))
                                        return code;
                                    final List<Inst> asked = new ArrayList<>(insts.subList(0, marker));
                                    final List<Inst> extended = new ArrayList<>(insts);
                                    extended.add(marker + 1,
                                                 instC(extension.dom(ALL.maybe()).rng(EXPLAIN_REPORT_TID), lst(), (lhs, inst) -> {
                                                     if (!lhs.isRec()) return lhs;
                                                     final String written = Equation.of(MCode.of(new ArrayList<>(asked)));
                                                     final Code plan = MCode.of(new ArrayList<>(asked)).rewrite().resolve(noobj());
                                                     final String planned = Equation.of(plan);
                                                     if (written.isEmpty() || planned.isEmpty()) return lhs;
                                                     final String equation =
                                                             written.equals(planned) ? written : written + " = " + planned;
                                                     final String table = lhs.asRec().at(uri(FORMAT)).strValue();
                                                     final Rec child = rec(uri(FORMAT), str(equation), uri("submitted"), str(written),
                                                                           uri("compiled"), str(planned)).tid(REPORT_TID);
                                                     final Rec equated = lhs.asRec().at(f(EQUATION), str(equation), Poly.MUTABLE)
                                                             .at(f(EXT).extend(EQUATION), child, Poly.MUTABLE);
                                                     final Rec explained = equated.at(uri(f(DESC).extend(REWRITE))).isRec() ?
                                                             equated.at(f(DESC).extend(REWRITE).extend(EQUATION), str(written),
                                                                        Poly.MUTABLE) : equated;
                                                     return written.equals(planned) &&
                                                             plan.insts().stream().noneMatch(BranchInst::isLayout) ? explained :
                                                             explained.at(f(FORMAT),
                                                                          auto_(() -> str(table + "\n " + equation + "\n")),
                                                                          Poly.MUTABLE);
                                                 }));
                                    return code.jvm(extended);
                                }),
                                "an explain extension: the equation the chain realizes, in unicode, at explain()>>ext/equation/format and explain()>>equation, the " +
                                        "expression as written = the plan that runs (a place's part is Δ₁g, the whole read by address g, a " +
                                        "layout's lanes Σₚ), the term as written at explain()>>desc>>rewrite>>equation, and rendered after " +
                                        "explain()>>format's table when the plan lays out lanes or is not the expression as written"),
                        docWrap(InstSet.Helper.rewriter(M_ISA_REWRITE_TID.extend("explain_topology"), code -> {
                                    final List<Inst> insts = code.insts();
                                    final fURI extension = EXPLAIN_INST_TID.extend(EXT).extend(TOPOLOGY);
                                    final int marker = IntStream.range(0, insts.size())
                                            .filter(i -> EXPLAIN_INST_TID.equals(insts.get(i).tid().basePath())).findFirst()
                                            .orElse(-1);
                                    if (0 >= marker || insts.stream().anyMatch(inst -> extension.equals(inst.tid().basePath())))
                                        return code;
                                    final List<Inst> asked = new ArrayList<>(insts.subList(0, marker));
                                    final List<Inst> extended = new ArrayList<>(insts);
                                    extended.add(marker + 1,
                                                 instC(extension.dom(ALL.maybe()).rng(EXPLAIN_REPORT_TID), lst(), (lhs, inst) -> {
                                                     final Obj topology = Topology.explain(
                                                             MCode.of(new ArrayList<>(asked)).rewrite().resolve(noobj()));
                                                     if (topology.isNoObj() || !lhs.isRec()) return lhs;
                                                     final String table = lhs.asRec().at(uri(FORMAT)).strValue();
                                                     final String drawing = topology.asRec().at(uri(FORMAT)).strValue();
                                                     return lhs.asRec().at(f(EXT).extend(TOPOLOGY), topology.tid(REPORT_TID), Poly.MUTABLE)
                                                             .at(f(FORMAT), auto_(() -> str(table + drawing)), Poly.MUTABLE);
                                                 }));
                                    return code.jvm(extended);
                                }),
                                "an explain extension: the distribution topology of the compiled chain, its point coefficients " +
                                        "alone (the seed, each lane's share and what its instructions leave, the merge at home and " +
                                        "what the master's instructions leave), as data at explain()>>ext/topology/flow, drawn at " +
                                        "explain()>>ext/topology/format and appended to explain()>>format. A lane with levels left " +
                                        "re-plans where it runs, so that machine explains it (a peer is asked over the network) and " +
                                        "its subtree is drawn inside the lane"),
                        InstBuilder.build().tid(M_ISA_REWRITE_TID.extend("pred_extract")).body((code, inst) -> {
                            if (code.asCode().insts().stream()
                                    .noneMatch(i -> i.tid().basePath().equals(REPEAT_INST_TID))) return code;
                            return code.selfJVM(code.asCode().insts().stream().map(i -> {
                                if (!i.tid().basePath().equals(REPEAT_INST_TID)) return i;
                                Inst out = i;
                                out = extractIntComparison(out, EMIT);
                                out = extractIntComparison(out, UNTIL);
                                return out;
                            }).collect(CommonUtil.ListCollector.single()));
                        }).create(),
                        // THE DISTRIBUTION RULES ARE /m's (Marko, 2026-11-24), as every
                        // local rule has been since 2026-11-12: a peer that never
                        // imported /m/math/cat had no law_shard, so a lane it was sent
                        // with hop budget left ran flat and the tree never branched.
                        // Connecting a peer is the opt-in (peers are explicit): a machine
                        // that connects nothing and states no place set pays one look at
                        // its peer map for law_shard, and one scan for a whole-frontier
                        // repeat for law_bsp, before either takes a snapshot of its
                        // network. Both run after every database pushdown
                        // (?pre=[/m/db/+/inst/rewrite]: a fold pushed into its store is
                        // no fold to deal) and, in /m's own rank, after the local laws
                        // (0) and before the capture rules (1000).
                        //
                        // the distribution kernel -- Thm 19 of Stream Ring Theory,
                        // registered as a rewrite: (a+b)·r = (a·r + b·r)·combiner(r)
                        // for a reducer whose partials recombine through a monoidic,
                        // commutative fold -- r itself (sum, prod), the fold its
                        // derivation names (count -> sum, order(s) -> kmerge(s)), or
                        // pointwise for a keyed group. The seed bulk is factored over
                        // the machine's connected peers, the elementwise (floatable) run
                        // is replicated per factor with a local partial reduce, and the
                        // combiner is applied once more at home:
                        //
                        //   {1,2,3}.plus(2).sum()
                        //     |->  branch(<a> => start({1,3}).plus(2).sum?hop=0(),
                        //                 <b> => start({2}).plus(2).sum?hop=0()).sum()
                        //
                        // branch keys each part by the place it runs (<~> home, a
                        // peer's authority); a remote lane ships its program uncompiled
                        // to its place's eval, every lane runs on its own virtual
                        // thread, and the branch gathers the partials for the combiner.
                        // A peer with hop budget left re-plans its part over its own
                        // peers (the tree).
                        //
                        // POLICY: the guard requires connected peers and a hop budget (the
                        // plan's tree placement, or ?hop=n on the chain; ?hop=0 opts a
                        // fold out), so on a lone machine the rule is the identity and
                        // the default schedule is unchanged. Whether a NETWORKED
                        // machine should auto-distribute every eligible chain at
                        // compile time, or only via an explicit >>law_shard edge, is
                        // policy.
                        // THE SUPERSTEP (Marko, 2026-11-22): a whole-frontier repeat
                        // whose code is pure and floatable deals its frontier over the
                        // connected peers every pass -- the loop stays home, each pass a
                        // partition that deals the frontier by hash, the placement
                        // function, and merges the lanes before the next pass
                        // (lock-step BSP):
                        //
                        //   x.repeat?<=A{*}(code=>out(),until=>loop()?>4)
                        //     |->
                        // x.repeat?<=A{*}(code=>partition?<=A{*}(hash([<//p>,<//q>]) =>
                        // {<//p?hop=0> => out(),
                        //
                        //      <//q?hop=0> => out()}),
                        //                          until=>loop()?>4)
                        //
                        // its own rule, not a cut in law_shard's plan (Marko): only the
                        // connected peers take a share, never the roster
                        docWrap(InstSet.Helper.rewriter(
                                        M_ISA_REWRITE_TID.extend("law_bsp").q(PRE, DB_REWRITES).q(ZINDEX, 500),
                                        code -> Bsp.apply(code)),
                                "the superstep: a whole-frontier repeat (repeat?<=A{*}) whose code is pure and floatable deals its frontier over the connected peers every pass -- \\(\\mathrm{repeat}^{\\{*\\}}(f) \\leadsto \\mathrm{repeat}^{\\{*\\}}(\\mathrm{branch}^{\\{*\\}}_{\\mathrm{part}}(p_1 \\Rightarrow f, \\ldots, p_n \\Rightarrow f))\\): the loop stays home and each pass is a branch that parts the frontier over the peers (lock-step BSP). A repeat past its statement's explain() or profile() stays home: it reads their report, which is never dealt"),
                        docWrap(InstSet.Helper.rewriter(
                                        M_ISA_REWRITE_TID.extend("law_shard").q(PRE, DB_REWRITES).q(ZINDEX, 500), code -> {
                                            if (SumExecution.matches(code)) return SumExecution.apply(code);
                                            if (Shard.lone(Machine.current().network().peers(), code)) return code;
                                            // A LANE CARRIES A READ ONLY AS ITS ADDRESS
                                            // (Shard.pureReads, Marko, 2026-11-28): the
                                            // reads a plan may move are bound first,
                                            // and a chain nothing distributes keeps its
                                            // own A PLACED ARGUMENT IS JOINED WHERE ITS
                                            // PARTS LIVE (Parts, Marko, 2026-11-30),
                                            // before the plan, which leaves the layout
                                            // it lays down as written
                                            final Code parted = Parts.apply(code);
                                            final Code bound = Shard.pureReads(parted);
                                            final Code planned = PlanInterpreter.lower(PlanInterpreter.SHARD_PLAN, bound);
                                            return planned.equals(bound) ? parted : planned;
                                        }),
                                "the distribution kernel \\((a+b) \\cdot r = (a \\cdot r + b \\cdot r) \\cdot \\mathrm{combiner}(r)\\) (Thm 19): factor the seed bulk over the connected peers, replicate the floatable run per factor with a local partial reduce, recombine the partials behind a barrier through the reducer's combiner -- computed, never declared: \\(\\Sigma\\) and \\(\\Pi\\) recombine through themselves, \\(\\mathrm{count}\\) through \\(\\Sigma\\), \\(\\mathrm{order}(s)\\) through \\(\\mathrm{kmerge}(s)\\), \\(\\mathrm{group}([k \\Rightarrow h])\\) pointwise through \\(\\Sigma\\) then \\(\\mathrm{combiner}(h)\\) per key, and \\(\\mathrm{mean}\\) through itself after its lift \\(\\ell\\), each lane returning its mean weighted by its count -- \\(\\{1,2,3\\}.f.\\mathrm{count} \\leadsto \\mathrm{branch}(a \\Rightarrow \\{1,3\\}.f.\\mathrm{count},\\ b \\Rightarrow \\{2\\}.f.\\mathrm{count}).\\Sigma\\). No run starts past a statement's explain() or profile(): what follows them reads their report, which is never dealt, and a run before them stops there, so they run at home, a ';' cap after them too"))

                                        /*uri(SUGAR), lst(sugars().stream()
                                        .map(s -> rec(
                                                START, null == s.getStartToken() ? noobj() : str(s.getStartToken()),
                                                END, null == s.getEndToken() ? noobj() : str(s.getEndToken()),
                                                ARGS, jnt(s.getArgCount()),
                                                PATTERN, s.getInstChain().stream().map(fURI::toUri).collect(new CommonUtil.LstCollector()))))*/)));
        docWrap(this,
                "the core instruction set of metatron containing the base types and useful instructions to manipulate them");
        // PUBLISH THE LAW VOCABULARY AS DATA, IN THIS SET'S OWN MOUNT: one uri per law at /m/law/<label>, its prose at
        // ?docq and its structures at ?decq are staged here and written in the drain super.setup() runs for /m — so the
        // values, the law::T type above and the space that owns them are published together. register() is
        // address-keyed, so a re-mount (or a second call) republishes the same writes rather than duplicating them.
        Law.register();
        for (final Inst.Form form : Inst.Form.values()) {
            final fURI address = FORM_TID.extend(form.name());
            PendingWrites.write(address, uri(form.name()));
            PendingWrites.write(PendingWrites.docq(address), QCollection.Docs.doc(form.description));
        }
        super.setup();
    }

    /**
     * The per-evaluation dom and rng of one instruction, the branch applying its own rule: its c_dom is its
     * grain ({?} refines to {1}, an explicit {*} barrier or {n} page is kept), and its c_rng is the sum of its
     * branches' rngs, each branch program typed at that grain. Every other instruction reports its compiled
     * dom/rng as-is — those are its declared coefficients, since a {1} dom feeds one obj per evaluation and the
     * stream's multiplicity is c_out's business, not c_dom's. This is the single source of truth for the
     * instruction table, shared by explain()'s table and the ExplainTool widget.
     */
    public record ExplainTypes(Type dom, Type rng, cInt cDom, cInt cRng) {
    }

    public static ExplainTypes explainTypes(final Inst i) {
        // only a local branch applies its own rule; a layout (BranchInst#isLayout: lanes headed by cuts, a deal, keys)
        // is a route table the plan rewriter types, and its rng is the compiler's (the topology extension owns the
        // distributed count)
        if (!i.tid().basePath().equals(BRANCH_INST_TID) || !i.args().isLst() || BranchInst.isLayout(i))
            return new ExplainTypes(i.dom(), i.rng(), i.dom().c(), i.rng().c());
        final cInt grain = i.dom().c().isMaybe() ? cInt.ONE() : i.dom().c();
        final List<Obj> programs = i.args().values().filter(b -> !b.isNoObj()).toList();
        // a branch program emits its range times the coefficients of its instructions: plus{2}(2) is two ints, and a
        // collapsed code carries its summed coefficient on an inner inst
        final cInt sum = programs.stream().map(o -> o.isCall() ? o.asCall().insts().stream().map(Obj::c)
                        .reduce(o.isCode() ? o.rng().c().mult(o.c()) : o.rng().c(), cInt::mult) : o.c())
                .reduce(cInt.ZERO(), cInt::plus);
        final List<Type> rngs = programs.stream().filter(Obj::isCall).map(o -> o.asCall().rng()).toList();
        final Type lcd = rngs.isEmpty() ? i.rng() : Type.Helper.findLCD(rngs);
        return new ExplainTypes(T(i.dom().tid().c(grain)), T(lcd.tid().c(sum)), grain, sum);
    }

    /**
     * THE COUNT OF ONE RUN, NOT OF ONE EVALUATION: {@code {n}inst} applies the step n times, so a step that answers
     * more than one obj (a branch's lanes, or a map over them) compounds over the span, and a span range sums its
     * independent runs, Σ c^k (Definition 3). A mapper answers one obj per evaluation, so its span is invisible
     * (1^k = 1); a branch's is the whole count. A negative run traversals the converse the same number of steps.
     */
    private static cInt runCoef(final cInt rng, final cInt span) {
        if (null != span.min() && span.min().equals(span.max())) return pow(rng, Math.abs(span.min()));
        final long lo = null == span.min() ? 0 : span.min();
        if (null == span.max()) {
            // no last run: unbounded above, its least being the first run's answer (the zero run answers one obj)
            final cInt first = pow(rng, Math.abs(lo));
            return cInt.of(first.min(), null);
        }
        cInt sum = cInt.ZERO();
        for (long k = lo; k <= span.max(); k++) sum = sum.plus(pow(rng, Math.abs(k)));
        return sum;
    }

    /**
     * {@code base} raised to {@code exponent}, the coefficient arithmetic of a run: the zero run answers the unity,
     * one stays one, and a zero coefficient (an answer of nothing) stays zero past the zero run.
     */
    private static cInt pow(final cInt base, final long exponent) {
        if (0 == exponent || base.isOne()) return cInt.ONE();
        if (base.isZero()) return cInt.ZERO();
        cInt acc = cInt.ONE();
        for (long i = 0; i < exponent; i++) acc = acc.mult(base);
        return acc;
    }

    /**
     * The running output count after one stage, shared by the per-inst recs and the text table so they cannot
     * disagree: a stage's RUN, never one evaluation (see {@link #runCoef}). {0} (initial) and {*} (gather) reset it
     * to the run; {1} and {?} (per-element) scale it by the run; {n>1} (page) groups the stream and scales it.
     */
    private static cInt nextRunning(final cInt running, final ExplainTypes e, final Inst inst) {
        // A finite take emits at most its bound once. Its zeroable domain is not a repeated page size.
        final Long limit = Obj.ObjType.takeLimit(inst);
        if (null != limit && inst.isGather())
            return cInt.of(null == running.min() ? 0L : Math.min(limit, running.min()),
                           null == running.max() ? limit : Math.min(limit, running.max()));
        final cInt run = runCoef(e.cRng(), inst.tid().s());
        return (e.cDom().isZero() || null == e.cDom().max()) ? run :
                e.cDom().lte(cInt.ONE()) ? running.mult(run) : running.div(e.cDom()).mult(run);
    }

    /**
     * Build a column-justified text table of the instructions in {@code code}. A cell may hold SEVERAL
     * LINES (the UI serializer breaks a branch's place-keyed args one entry per line), so a row is as
     * tall as its tallest cell. Terminal-free — suitable for use in rewrites and non-interactive contexts.
     */
    private static String explainTable(final Code code) {
        final List<String> headers = List.of("op", "dom", "rng", "args", "f", "desc", "c_dom", "c_rng", "c_out");
        final List<List<String>> rows = new ArrayList<>();
        rows.add(headers);
        cInt running = cInt.ONE();
        for (final Inst i : code.insts()) {
            // AN INSTRUCTION IS {span}inst{point}, written as the language writes it: c() is span x point, a value's
            // count of copies, so {10}plus(4) read as plus{10}, a point of ten, and {2}plus{3}(1) as plus{6}
            final ExplainTypes e = explainTypes(i);
            // c_out is the running output count of a stage's RUN, never one evaluation: a span compounds a step that
            // answers more than one obj (a branch's lanes), and a range sums its runs
            running = nextRunning(running, e, i);
            rows.add(List.of((i.tid().s().isOne() ? "" : ("{" + i.tid().s() + "}")) + i.tid().name() +
                                     (i.tid().p().isOne() ? "" : ("{" + i.tid().p() + "}")), e.dom().vid().small() + "::T",
                             e.rng().vid().small() + "::T", explainArgs(i),
                             i.hasf() ? (i.f().isLambda() ? "<j>" : "<m>") : "<?>", Inst.Form.of(i).toString(),
                             "{" + e.cDom() + "}", "{" + e.cRng() + "}", "{" + running + "}"));
        }
        final int cols = headers.size();
        final int[] widths = new int[cols];
        for (final List<String> row : rows)
            for (int c = 0; c < cols; c++) widths[c] = Math.max(widths[c], widestLine(row.get(c)));
        final StringBuilder sb = new StringBuilder("\n");
        for (final List<String> row : rows) {
            final List<String[]> cells = row.stream().map(cell -> cell.split("\n", -1)).toList();
            final int height = cells.stream().mapToInt(lines -> lines.length).max().orElse(1);
            for (int line = 0; line < height; line++) {
                for (int c = 0; c < cols; c++)
                    sb.append(String.format(" %-" + widths[c] + "s ",
                                            line < cells.get(c).length ? cells.get(c)[line] : ""));
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * ONE ARGUMENT LIST, RENDERED BY THE UI SERIALIZER — the same writer the console, the docs pipeline and
     * a log line use, so a branch's place-keyed args break and clip the way every rec does: an entry per
     * line once the rec reads wider than {@link ObjmtronUISerializer#NESTED_STRING_THRESHOLD}, and the
     * serializer's own {@code ...} when the list runs past its clip.
     */
    private static String explainArgs(final Inst inst) {
        return inst.args().isEmpty() ? "" : ObjmtronUISerializer.diagnostic().write(inst.args());
    }

    /**
     * The widest physical line of a (possibly multi-line) cell.
     */
    private static int widestLine(final String cell) {
        return Arrays.stream(cell.split("\n", -1)).mapToInt(String::length).max().orElse(0);
    }

    /**
     * The dom/rng value of a stage rec: a zero-coefficient (noobj) type yields noobj itself,
     * otherwise the type's vid as a uri. (a noobj{c} uri and a noobj literal parse to different
     * classes — noobj-vs-noobj is the one equivalence test literals can express)
     */
    private static Obj domRngValue(final Type t) {
        // a range unbounded below has no min (cc's A.any(): a coefficient may be set negative), and is no zero
        if (Long.valueOf(0L).equals(t.c().min())) return noobj();
        return uri(f(t.vid().small().pathString()));
    }

    /**
     * The least count a coefficient admits, or noobj (the slot omitted) when it is unbounded below, as a range is
     * whose coefficient may be set negative (cc's A.any()).
     */
    private static Obj least(final cInt c) {
        return null == c.min() ? noobj() : jnt(c.min());
    }

    /**
     * The int-comparison tids a repeat's until/emit predicate may fold to, as a superposition (branch) so one
     * {@code test()} matches {@code gt}/{@code lt}/{@code gte}/{@code lte}/{@code eq}/{@code neq} alike.
     */
    private static final fURI INT_CMP_TID =
            GT_INST_TID.plus(LT_INST_TID).plus(GTE_INST_TID).plus(LTE_INST_TID).plus(EQ_INST_TID).plus(NEQ_INST_TID);

    /**
     * Forward windows form a submonoid of code under composition, up to equality on ordered streams.
     * The identity skips zero copies. Every zero-length window is absorbing. In execution order
     * {@code range(i,m).range(j,n)} has offset {@code i+j} and length {@code min(max(m-j,0),n)}.
     * An unrestricted length is represented by omitting take. A negative bound reads from the end
     * and lies outside this calculation.
     */
    private static Code composeWindows(final Code code) {
        final List<Inst> steps = code.insts();
        for (int start = 0; start + 1 < steps.size();) {
            if (!forwardWindow(steps.get(start)) || !forwardWindow(steps.get(start + 1))) {
                start++;
                continue;
            }
            final List<Inst> contracts = Rewriter.Helper.contracts(code);
            if (!declaredWindow(SKIP_INST_TID) || !declaredWindow(TAKE_INST_TID)) return code;
            int end = start;
            long offset = 0;
            long limit = -1;
            while (end < steps.size() && forwardWindow(steps.get(end))) {
                final Inst step = steps.get(end);
                final Inst contract = contracts.get(end);
                if (contract == null || !Obj.ObjType.isWindow(contract)) return code;
                final long n = step.arg(0).intValue();
                if (TAKE_INST_TID.equals(step.tid().basePath())) {
                    limit = limit < 0 ? n : Math.min(limit, n);
                } else {
                    final long consumed = limit < 0 ? n : Math.min(limit, n);
                    if (consumed > Long.MAX_VALUE - offset) return code;
                    offset += consumed;
                    if (limit >= 0) limit -= consumed;
                }
                end++;
            }
            if (end > start + 2 || !SKIP_INST_TID.equals(steps.get(start).tid().basePath())
                    || !TAKE_INST_TID.equals(steps.get(start + 1).tid().basePath())) {
                final List<Inst> result = new ArrayList<>(steps.subList(0, start));
                if (offset > 0 || limit < 0) result.add(instB(SKIP_INST_TID, lst(jnt(offset))));
                if (limit >= 0) result.add(instB(TAKE_INST_TID, lst(jnt(limit))));
                result.addAll(steps.subList(end, steps.size()));
                return MCode.of(result, code.tid(), code.vid());
            }
            start = end;
        }
        return code;
    }

    // A child can replace the generic body while inheriting the declaration. A serializer's
    // overload has its own domain and does not change the generic stream operation.
    private static boolean declaredWindow(final fURI op) {
        if (!Law.Helper.declaresAtEveryContract(op, Law.window) || !Law.Helper.declaresAtEveryContract(op, Law.pure)) return false;
        final List<Inst> generic = Machine.current().instset().read(op).stream().filter(Obj::isObjInst).map(Obj::asInst)
                .filter(inst -> inst.tid().dom().basePath().isGeneric()).toList();
        return !generic.isEmpty() && generic.stream().allMatch(Obj.ObjType::isWindow);
    }

    private static boolean forwardWindow(final Inst step) {
        final fURI op = step.tid().basePath();
        return (SKIP_INST_TID.equals(op) || TAKE_INST_TID.equals(op)) && plainStep(step)
                && step.args().count() == 1 && step.arg(0).isInt() && !step.arg(0).isType()
                && step.arg(0).c().isOne() && step.arg(0).intValue() >= 0;
    }

    /**
     * A META-FILTER SLIDES LEFT, WHATEVER THE TYPE (Marko, 2026-12-18): take(n) and skip(n) choose by position alone,
     * never by the obj, so one moves left past any step that answers one copy per copy ({@link #keepsCopies}), whatever
     * its carrier, as after a read whose type the chain does not know. A PREDICATE FILTER SORTS AMONG THE FILTERS BESIDE
     * IT, and only among them: pure, total filters on one carrier commute, so a run of them is ordered by rank
     * ({@link #filterRank}), the cheapest first, ties in source order.
     */
    private static Code filterFloat(final Code code) {
        final List<Inst> steps = code.insts();
        for (int i = 1; i < steps.size(); i++) {
            final Inst window = steps.get(i);
            final fURI op = window.tid().basePath();
            if (!op.equals(TAKE_INST_TID) && !op.equals(SKIP_INST_TID) || !plainStep(window) || 1 != window.args().count()
                    || window.arg(0).isType() || !window.arg(0).isInt() || !window.arg(0).c().isOne())
                continue;
            // every body the machine binds for the window now is a window (an override's too), so it binds a window
            // wherever it slides
            final List<Inst> bodies = Machine.current().instset().read(op).stream().filter(Obj::isObjInst).map(Obj::asInst).toList();
            if (bodies.isEmpty() || !bodies.stream().allMatch(Obj.ObjType::isWindow))
                continue;
            final List<Inst> contracts = Rewriter.Helper.contracts(code);
            int start = i;
            while (start > 0 && keepsCopies(steps.get(start - 1), contracts.get(start - 1)))
                start--;
            if (start < i) {
                final List<Inst> moved = new ArrayList<>(steps);
                moved.add(start, moved.remove(i));
                return MCode.of(moved, code.tid(), code.vid());
            }
        }
        return sortFilters(code);
    }

    /**
     * the first run of filters whose order {@link #filterRank} changes, sorted, or the code as it is: a run is the
     * filters side by side on one carrier, each proven pure and total there, so none fails on what another drops
     */
    private static Code sortFilters(final Code code) {
        final List<Inst> steps = code.insts();
        // the typing probe is paid only by a chain that holds two filters side by side
        if (IntStream.range(1, steps.size() - 1).noneMatch(k -> filterCall(steps.get(k)) && filterCall(steps.get(k + 1))))
            return code;
        final List<Inst> contracts = Rewriter.Helper.contracts(code);
        final List<Type> carriers = Rewriter.Helper.carriers(code);
        int from = 1;
        for (int k = 1; k <= steps.size(); k++) {
            final boolean sortable = k < steps.size() && filterCall(steps.get(k)) && null != contracts.get(k)
                    && carriers.get(k).equals(carriers.get(from))
                    && (steps.get(k).arg(0).isObjCall()
                    ? computedFilter(steps.get(k), carriers.get(k), contracts.get(k))
                    : literalFilterArg(steps.get(k).arg(0)) && pureFilter(steps.get(k), carriers.get(k), contracts.get(k)));
            if (sortable)
                continue;
            if (k - from > 1) {
                final List<Integer> order = new ArrayList<>(IntStream.range(from, k).boxed().toList());
                order.sort(Comparator.comparingDouble(at -> filterRank(steps.get(at))));
                if (!order.equals(IntStream.range(from, k).boxed().toList())) {
                    final List<Inst> sorted = new ArrayList<>(steps);
                    for (int at = from; at < k; at++)
                        sorted.set(at, steps.get(order.get(at - from)));
                    final Code candidate = MCode.of(sorted, code.tid(), code.vid());
                    final List<Inst> after = Rewriter.Helper.contracts(candidate);
                    // A move can change dispatch. Every filter in the sorted run must still bind the same body.
                    final int first = from;
                    if (IntStream.range(first, k).allMatch(at -> sameBody(contracts.get(order.get(at - first)), after.get(at))))
                        return candidate;
                }
            }
            from = k + 1;
        }
        return code;
    }

    /**
     * whether a step is a filter a run of filters may sort: is, isa or has, of one argument
     */
    private static boolean filterCall(final Inst step) {
        final fURI op = step.tid().basePath();
        return plainStep(step) && 1 == step.args().count()
                && (IS_INST_TID.equals(op) || ISA_INST_TID.equals(op) || HAS_INST_TID.equals(op));
    }

    /**
     * WHERE A FILTER SORTS AMONG THE FILTERS BESIDE IT (Marko, 2026-12-18): its cost over the share it drops, c / (1 - s),
     * as a filter's cost is paid only by what reaches it, so a cheap filter that drops much goes first. The cost is its
     * kind's: an equality (is(eq(x)), isa(value)) 1, a key's existence (has(key)) 2, a comparison (is(gt(x)) and its
     * kin) 3, a type check (isa(type)) 4, and a computed predicate's each instruction before its test 1 more. The share
     * it passes is its kind's default: an equality 1/10, a key 1/2, an ordering 1/3, a disequality 9/10, a type 1/2.
     */
    private static double filterRank(final Inst filter) {
        final fURI op = filter.tid().basePath();
        final Obj arg = filter.arg(0);
        if (ISA_INST_TID.equals(op))
            return arg.isType() ? rank(4, 0.5d) : rank(1, 0.1d);
        if (HAS_INST_TID.equals(op))
            return rank(2, 0.5d);
        if (!arg.isCall())
            return rank(1, 0.5d);
        final List<Inst> predicate = arg.asCall().insts();
        final fURI test = predicate.getLast().tid().basePath();
        final int before = predicate.size() - 1;
        if (EQ_INST_TID.equals(test))
            return rank(1 + before, 0.1d);
        if (NEQ_INST_TID.equals(test))
            return rank(3 + before, 0.9d);
        if (GT_INST_TID.equals(test) || LT_INST_TID.equals(test) || GTE_INST_TID.equals(test) || LTE_INST_TID.equals(test))
            return rank(3 + before, 1.0d / 3.0d);
        return rank(4 + before, 0.5d);
    }

    private static double rank(final int cost, final double passes) {
        return cost / (1.0d - passes);
    }

    /**
     * A STEP A META-FILTER SLIDES PAST (Marko, 2026-12-18): one that answers one copy per copy, dom_c = rng_c = 1, at its
     * contract, or at every contract its operation declares when the chain does not know its carrier. It is pure, so
     * the copies a slide leaves unread had no effect, and its arguments are fixed, so none hides an effect or a test (a
     * template, a refinement).
     */
    private static boolean keepsCopies(final Inst step, final Inst contract) {
        if (!plainStep(step) || !step.isPure()
                || !step.args().elements().allMatch(arg -> !arg.isType() && arg.c().isOne() && literalFilterArg(arg)))
            return false;
        return null == contract ? everyContract(step.tid().basePath(), mInstSet::oneToOne) : oneToOne(contract);
    }

    private static boolean oneToOne(final Inst contract) {
        return contract.dom().c().isOne() && contract.rng().c().isOne();
    }

    /**
     * whether every contract an operation declares (its {@code ?decq} claims) meets the test: an operation that
     * declares none meets none
     */
    private static boolean everyContract(final fURI op, final Predicate<Inst> test) {
        final List<Obj> claims = Machine.read(op.basePath().addQ(DECQ)).stream().toList();
        return !claims.isEmpty() && claims.stream().allMatch(claim -> {
            final Obj declared = claim.isRec() ? claim.asRec().atDirect(uri(OBJ)) : noobj();
            return declared.isInst() && test.test(declared.asInst());
        });
    }

    private static boolean plainStep(final Inst step) {
        return !step.hasf() && step.args().isLst() && !step.hasVID() && step.tid().s().isOne() && step.tid().p().isOne()
                && !step.tid().removeQ(ARGS).hasQ();
    }

    private static boolean literalFilterArg(final Obj arg) {
        // A poly or a refinement can carry executable code of its own.
        if (arg.isType())
            return arg.asType().isBaseType() && !arg.asType().hasPredicate();
        return arg.isInt() || arg.isBool() || arg.isStr() && !arg.asStr().hasTemplates() || arg.isReal() || arg.isBytes()
                || arg.isUri() && !arg.isAuto() && !arg.asUri().hasTemplates();
    }

    private static boolean pureFilter(final Inst step, final Type carrier, final Inst selected) {
        final Inst typed = Law.Helper.keyed(step, carrier);
        if (IS_INST_TID.equals(step.tid().basePath()) && !step.arg(0).isCall() && !step.arg(0).isBool())
            return false;
        return Inst.Form.filter == Inst.Form.of(typed) && claimedBody(typed, selected) && typed.isPure()
                && Law.Helper.declares(typed.tid(), Law.partial);
    }

    private static boolean computedFilter(final Inst step, final Type carrier, final Inst selected) {
        if (1 != step.args().count() || !step.arg(0).isObjCall() || !pureFilter(step, carrier, selected))
            return false;
        // A predicate that fails on a rejected value would make the order observable. Prove the
        // pointwise maps in its body and its final comparison at the carrier each one receives.
        final List<Inst> predicate = step.arg(0).asCall().insts();
        final List<Inst> contracts = Rewriter.Helper.contracts(carrier, step.arg(0).asCall().asCode());
        Type operand = carrier;
        for (int i = 0; i < predicate.size(); i++) {
            final Inst test = predicate.get(i);
            if (!plainStep(test))
                return false;
            final Inst typed = Law.Helper.keyed(test, operand);
            if (i + 1 == predicate.size()) {
                if (1 != test.args().count() || test.arg(0).isType() || !literalFilterArg(test.arg(0))
                        || !operand.typeId().basePath().equals(test.arg(0).typeId().basePath()))
                    return false;
                return claimedBody(typed, contracts.get(i)) && typed.isPure() && (mInsts.equalityComparison(contracts.get(i))
                        || typed.dom().typeId().basePath().equals(operand.typeId().basePath())
                        && Law.Helper.declares(typed.tid(), Law.poset));
            }
            if (!preservesCopies(test, operand, contracts.get(i)))
                return false;
            operand = typed.rng();
        }
        return false;
    }

    private static boolean preservesCopies(final Inst step, final Type carrier, final Inst selected) {
        final Inst typed = Law.Helper.keyed(step, carrier);
        return Inst.Form.mapper == Inst.Form.of(typed) && typed.dom().c().isOne() && typed.rng().c().isOne()
                && typed.dom().typeId().basePath().equals(carrier.typeId().basePath())
                && claimedBody(typed, selected) && typed.isPure() && Law.Helper.declares(typed.tid(), Law.injective)
                && fixedArguments(step, typed);
    }

    private static boolean sameBody(final Inst first, final Inst second) {
        return null != first && null != second && first.hasf() && second.hasf() && first.f().func() == second.f().func();
    }

    private static boolean claimedBody(final Inst typed, final Inst selected) {
        final Obj claimant = Law.Helper.lawsOf(typed.tid()).atDirect(OBJ);
        return claimant.isObjInst() && sameBody(claimant.asInst(), selected);
    }

    private static boolean fixedArguments(final Inst step, final Inst typed) {
        final List<fURI> expected = typed.tid().args();
        if (!step.args().isLst() || step.args().count() != expected.size())
            return false;
        for (int i = 0; i < expected.size(); i++) {
            final Obj arg = step.arg(i);
            if (arg.isType() || !literalFilterArg(arg) || !arg.c().isOne() || !arg.typeId().basePath().equals(expected.get(i).basePath()))
                return false;
        }
        return true;
    }

    /**
     * Every database instset's rewrites, {@code /m/db/+/inst/rewrite}: the distribution rules run after them all, so
     * their {@code ?pre} is this one family, written as the {@code [{+}uri::T]} it reads back as.
     */
    private static final List<fURI> DB_REWRITES = List.of(DB_ISA_TID.extend("+").extend(INST).extend(REWRITE));

    /**
     * Lift a repeat's until/emit predicate out of its filter wrapper when it is {@code is(cmp(int))} (or
     * {@code filter(cmp(int))}), the wrapper's one argument being the one comparison instruction: the repeat body's
     * single-inst apply then runs the native {@code intValue() OP arg(0).intValue()} directly — no monadic traversal,
     * no nested processor, no per-iteration re-resolve. A predicate that is not that structure leaves the inst unchanged.
     */
    private static Inst extractIntComparison(final Inst repeat, final String key) {
        final Obj predicate = repeat.arg(key, 0);
        if (predicate.isNoObj() || !predicate.isInst()) return repeat;
        final Inst filter = predicate.asInst();
        final fURI wrapper = filter.tid().basePath();
        if ((!IS_INST_TID.equals(wrapper) && !FILTER_INST_TID.equals(wrapper)) || 1 != filter.args().count() ||
                !filter.arg(0).isCall()) return repeat;
        final List<Inst> tested = filter.arg(0).<Call>as().asCode().insts();
        if (1 != tested.size() || !tested.getFirst().test(instB(INT_CMP_TID, lst(INT_TYPE)))) return repeat;
        // resolve to the native int overload so the repeat body's apply runs intValue() OP arg(0).intValue()
        // directly — a resolved inst carries its f, so resolve() short-circuits and no processor is spawned.
        final Inst nativeComparison = tested.getFirst().resolve(jnt(0));
        return repeat.args(repeat.args().asRec().at(uri(key), nativeComparison));
    }

    /**
     * Build the explain_report::T rec of the COMPILED instructions in {@code code}: expression-level
     * metadata (desc), per-instruction stages (per_inst), and a lazily constructed format
     * (today's text table) — with the rewrite chain wired, {@code desc.rewrite} being the
     * explanation of {@code submitted}, the chain as the user wrote it. Terminal-free — suitable
     * for use in rewrites and non-interactive contexts.
     */
    private static Rec explainRec(final Code code, final Code submitted) {
        final List<Inst> insts = code.insts();
        // per-instruction stage records
        final List<Obj> perInstRecs = new ArrayList<>();
        cInt running = cInt.ONE();
        for (final Inst i : insts) {
            final ExplainTypes e = explainTypes(i);
            running = nextRunning(running, e, i);
            perInstRecs.add(
                    rec(uri(OP), uri(f(i.tid().name())), uri(DOM), domRngValue(e.dom()), uri(RNG), domRngValue(e.rng()),
                        // the args as their own objs (ints, calls, ...), not their string renderings
                        uri(ARGS), lst(i.args().elements().toList()), uri(Tokens.F),
                        i.hasf() ? (i.f().isLambda() ? str("<j>") : i.getMtronFunctionObj()) : noobj(), uri(FORM),
                        uri(f(Inst.Form.of(i).toString())), uri(C_DOM), least(e.cDom()), uri(C_RNG),
                        least(e.cRng()), uri(C_OUT), least(running)));
        }
        // rewrite-stage chain: this rec describes the COMPILED code, so it points BACK at the submitted
        // expression's rec; that rec is the chain's last and terminates it (noobj). explain() therefore
        // returns the HEAD of the chain — the stage that runs — and >>desc>>rewrite traversals to what was written.
        final Obj submittedRec = null == submitted ? noobj() : explainRec(submitted, null);
        return rec(
                mutableMap(uri(FORMAT), auto_(instLambda(ALL.maybe(), STR_TID, (lhs, inst) -> str(explainTable(code)))),
                           uri(DESC), rec(uri(DOM), domRngValue(explainTypes(insts.getFirst()).dom()), uri(RNG),
                                          domRngValue(explainTypes(insts.getLast()).rng()), uri(INSTS), jnt(insts.size()),
                                          uri(REWRITE), submittedRec), uri(PER_INST), lst(perInstRecs)), EXPLAIN_REPORT_TID, null);
    }

    /**
     * Time the resolve (compile) and apply (evaluate) stages of {@code code} after a single
     * warm-up run, and return a small text table of min/max stage times. Terminal-free —
     * suitable for use in rewrites and non-interactive contexts.
     */
    /**
     * THE INSTRUCTION {@code profile()} MINTS — {@code profile} is a MAKER: it is not itself the instruction
     * that gets evaluated, the rewrite mints this one around the captured program instead.
     * <p>
     * It is a FOLD and a BARRIER: it aggregates every monad the run produced up to the marker and answers ONE
     * compressed {@code profile::profiling} rec. That is why it declares {@code monoidic} (the partials
     * regroup), {@code commutative} (a collation cannot depend on arrival order) and {@code pure} (it
     * observes, it does not mutate) — the same three laws {@code sum} declares, so a shard may end in a
     * {@code profile_analysis} and have its report recombined at the master.
     * <p>
     * The captured program is bound by CLOSURE, never as an argument: an inst arg — even block-wrapped — is
     * resolved/collapsed by the outer resolve, which would strip {@code id()}, {@code plus(0)} and
     * {@code mult(1)} before they could be timed (see the {@code profile_analysis} rewrite rule).
     * <p>
     * THE DOM STAYS {@code maybe}, not {@code maybeSome}: a bulk dom made the monad loop apply this inst AND
     * flush it through the barrier, so {@code profile()} answered two reports — a {@code {2}} objs printed as
     * two tables end to end. That is the tension to settle when the shard end-cap is merged: {@code Form.reducer}
     * (which {@code law_shard}'s cut reads) is derived from a many-to-one dom, so this inst currently reads
     * as a mapper however its laws are declared.
     */
    public static final fURI PROFILE_ANALYSIS_TID = M_ISA_INST_TID.extend("profile_analysis");

    /**
     * Mint the analysis inst for a captured program: {@code profile()} in a chain is replaced by one of these,
     * closed over everything that preceded the marker.
     */
    public static Inst profileAnalysis(final Code preceding) {
        return InstBuilder.build().tid(PROFILE_ANALYSIS_TID,
                                       "the analysis stage profile() mints: aggregate the monads up to the marker into one compressed report")
                .dom(ALL.maybe(), "the monads the run produced up to the profile marker")
                .rng(PROFILE_REPORT_TID, "the compressed profile report").args(lst(preceding))
                .body((lhs, inst) -> profileTable(preceding, new AtomicReference<>()))
                .law(Law.monoidic, Law.commutative, Law.pure)
                // THE FORM IS DECLARED, not derived: Form.of reads a many-to-one dom as a reducer, and this
                // inst's dom is deliberately `maybe` (a bulk dom made it answer two reports). Declared so
                // Law.Helper.combiner's FORM gate lets the declared laws be consulted — without it the inst
                // classifies as a mapper and declaresAll is never reached.
                .form(Inst.Form.reducer)
                .desc("profile() is a MAKER: this is the instruction it mints around the captured program. A FOLD and a BARRIER — it aggregates every monad up to the marker and answers one compressed profile::profiling rec, so its laws are the ones a shard's report needs in order to recombine at the master: monoidic (the partials regroup), commutative (a collation is order-free) and pure (it observes, it does not mutate). The program is captured by closure, never as an argument, so the outer resolve cannot collapse the instructions being timed.")
                .create();
    }

    /**
     * THE COLLATION INSTRUCTION — {@code profile_collate(run)}: the master's half of a DISTRIBUTED profile, and the
     * reason {@code profile_report::T} is recursive.
     * <p>
     * THE MASTER'S RUN IS TIMED AROUND ITS BRANCH. A profiled cut ships lanes that end in {@code profile()}, so each
     * answers a report instead of a partial, and ends the master's run with a bare {@code profile_collate()}. The
     * {@code profile_analysis} rule, which runs after the distribution rule, captures the run before that marker as it
     * captures a local one and mints this instruction over it. The body times the run as {@code profile()} times a
     * local run (one warm-up, five timed runs), so the master's own report is an ordinary profile_report::T whose
     * {@code apply} holds the branch's gather wait, the one number no lane can report. The reports the last timed run
     * gathered nest under it: ONE report, {@code place => [<place> => profile_report::T, …]}.
     * <p>
     * KEYED, NEVER POSITIONAL — a reader must be able to say WHICH machine owns a number without reconstructing the
     * fan-out order, and the topologies differ (a star's flat fan-out, a tree's hops, a divide-and-conquer plan), so the
     * structure has to be self-describing rather than implied by the layout. THE KEY IS THE PLACE, named as the topology
     * names its lane ({@code //0}, else {@code //host:port}); reports that do not line up with the routes, or a name two
     * lanes share, are keyed by the machine that made them, its path encoding
     * ({@link studio.phaseshift.metatron.isa.m.mach.machInstSet#PATH_ENCODING_TID}): {@code ws/localhost/1112/mtron} is
     * one addressable segment, {@code ws://localhost:1112/mtron} is not a key at all.
     * <p>
     * A TREE NESTS LIKE THE TREE. An interior node, a peer handed a lane with hop budget left, is a master to its own
     * places, so it answers a collated report and its parent nests it whole. The figures of a whole tree are FOLDED
     * BOTTOM-UP, because they form a commutative monoid: each node folds its places' figures as it collates, and a leaf
     * contributes itself, so nothing below a place is traversed twice — {@code depth} (the levels below), {@code leaf}
     * (how many leaves, the objs their runs carried as {@code c_sum}, their summed apply as {@code time}), {@code level}
     * (per level below, the places' apply: count, min, max, total) and {@code path} (the critical path: the slowest
     * place at each level, down to a leaf). A place's apply is its stage apply min, its steady-state run.
     * <p>
     * MONOIDIC + COMMUTATIVE + PURE for the same reason the other two profiling insts are: the reports regroup across
     * lanes and machines, the index does not depend on arrival order, and collation observes.
     */
    public static final fURI PROFILE_COLLATE_TID = M_ISA_INST_TID.extend("profile_collate");

    /**
     * Mint the collation inst over the master's captured run. Deliberately NOT registered as an instruction of the
     * ISA: like {@link #profileAnalysis(Code)} it is a MAKER's product, minted by the {@code profile_analysis} rule
     * where a distribution plan ended a profiled master's run in a bare {@code profile_collate()}.
     */
    public static Inst profileCollate(final Code run) {
        return InstBuilder.build().tid(PROFILE_COLLATE_TID,
                                       "the master's half of a distributed profile: its run timed around the branch, the lanes' reports nested under it")
                .dom(ALL.maybe(), "the monads the master's run produced up to the marker").rng(PROFILE_REPORT_TID,
                                                                                               "the master's own report, each lane's report under place, keyed by the place it was dealt to")
                .args(lst(run)).form(Inst.Form.reducer).law(Law.monoidic, Law.commutative, Law.pure)
                .body((lhs, inst) -> {
                    final AtomicReference<Obj> gathered = new AtomicReference<>(noobj());
                    final Rec own = profileTable(run, gathered);
                    // THE PLACES: each report the last timed run gathered, NAMED AS THE TOPOLOGY NAMES ITS LANE (Marko,
                    // 2026-11-22: "booger//633589 ... align it with //<prefix> or ws://<host>:<port>"): by the address
                    // the master dealt the lane to, read through this machine's names (//0), else //host:port, and
                    // //local for a lane at home. The lanes answer in their order, one report each
                    // (BranchInst#route), so report i is lane i's. A run whose reports do not line up with its routes
                    // keys them by the machine that made them, as does a name two lanes share (two lanes at home). A
                    // third report on one name and one machine (law_shard's third home lane) takes the second's key,
                    // so it overwrites that report: not yet fixed, as a peerless shard collates no lane report at all
                    // yet. A report that names no machine (one made in a machine without a vid) is the local one by
                    // construction.
                    final List<Obj> reports = gathered.get().stream().filter(Obj::isRec).toList();
                    final List<Obj> keys = run.insts().stream().filter(BranchInst::isLayout).findFirst()
                            .map(branch -> BranchInst.lanes(branch).stream()
                                    .map(lane -> (Obj) uri(lane.home() ? f("~") : lane.place())).toList())
                            .orElse(List.of());
                    final Map<Obj, Obj> places = new LinkedHashMap<>();
                    for (int r = 0; r < reports.size(); r++) {
                        final Obj where = reports.get(r).asRec().at(uri(MACHINE));
                        final Obj byMachine = where.isUri() ? uri(where.uriValue().pathEncoding()) : uri(LOCAL);
                        final Obj named = keys.size() == reports.size() ? uri(f(placeName(keys.get(r)))) : byMachine;
                        places.put(places.containsKey(named) ? byMachine : named, reports.get(r));
                    }
                    // THE SUBTREE, FOLDED BOTTOM-UP: leaves, objs and lane time add, depth takes the max, and a place's
                    // level i is this node's level i + 1, merged as counts and totals add and min and max fold
                    long leaves = 0L, objs = 0L, depth = 0L;
                    double time = 0.0, slowest = -1.0;
                    Obj straggler = noobj();
                    final List<double[]> levels = new ArrayList<>();
                    for (final Map.Entry<Obj, Obj> place : places.entrySet()) {
                        final Rec report = place.getValue().asRec();
                        final double apply = report.at(uri(f(STAGE).extend(APPLY).extend(MIN))).realValue();
                        final boolean collated = !report.at(uri(PLACE)).isNoObj();
                        leaves += collated ? report.at(uri(f(LEAF).extend(COUNT))).intValue() : 1L;
                        objs += profileObjs(report);
                        time += collated ? report.at(uri(f(LEAF).extend(TIME))).realValue() : apply;
                        depth = Math.max(depth, collated ? report.at(uri(DEPTH)).intValue() : 0L);
                        final List<double[]> below = new ArrayList<>(List.of(new double[]{1.0, apply, apply, apply}));
                        report.at(uri(LEVEL)).elements().map(Obj::asRec).forEach(level -> below.add(
                                new double[]{level.at(uri(COUNT)).intValue(), level.at(uri(MIN)).realValue(), level.at(
                                        uri(MAX)).realValue(), level.at(uri(TOTAL)).realValue()}));
                        for (int i = 0; i < below.size(); i++) {
                            if (levels.size() == i) {
                                levels.add(below.get(i));
                                continue;
                            }
                            final double[] merged = levels.get(i);
                            merged[0] += below.get(i)[0];
                            merged[1] = Math.min(merged[1], below.get(i)[1]);
                            merged[2] = Math.max(merged[2], below.get(i)[2]);
                            merged[3] += below.get(i)[3];
                        }
                        if (apply > slowest) {
                            slowest = apply;
                            straggler = place.getKey();
                        }
                    }
                    // THE CRITICAL PATH: the straggler, then the straggler's own critical path, down to a leaf
                    final List<Obj> path = new ArrayList<>();
                    if (!straggler.isNoObj()) {
                        path.add(straggler);
                        places.get(straggler).asRec().at(uri(PATH)).elements().forEach(path::add);
                    }
                    final Map<Obj, Obj> fields = new LinkedHashMap<>();
                    own.<Rel>elements().forEach(kv -> fields.put(kv.first(), kv.second()));
                    fields.put(uri(PLACE), rec(places));
                    fields.put(uri(DEPTH), jnt(places.isEmpty() ? 0L : depth + 1L));
                    fields.put(uri(LEAF), rec(uri(COUNT), jnt(leaves), uri(C_SUM), jnt(objs), uri(TIME),
                                              real(time, MILLIS_TYPE.vid(), null)));
                    fields.put(uri(LEVEL), lst(levels.stream()
                                                       .map(level -> (Obj) rec(uri(COUNT), jnt((long) level[0]), uri(MIN),
                                                                               real(level[1], MILLIS_TYPE.vid(), null), uri(MAX),
                                                                               real(level[2], MILLIS_TYPE.vid(), null), uri(TOTAL),
                                                                               real(level[3], MILLIS_TYPE.vid(), null))).toList()));
                    fields.put(uri(PATH), lst(path));
                    // THE ROOT'S HEADER, its body one level in, as each place's header heads the place's body
                    final StringBuilder root = new StringBuilder(
                            String.format("%n  master %s   apply %.3f ms, %d places%n", "//" + LOCAL,
                                          own.at(uri(f(STAGE).extend(APPLY).extend(MIN))).realValue(), places.size()));
                    profileText(rec(fields), true).lines().forEach(line -> root.append("  ").append(line).append('\n'));
                    final String text = root.toString();
                    fields.put(uri(FORMAT), auto_(instLambda(ALL.maybe(), STR_TID, (self, format) -> str(text))));
                    return rec(fields, PROFILE_REPORT_TID, null);
                })
                .desc("the master's half of a distributed profile: the plan ends a profiled master's run in a bare profile_collate(), and the profile_analysis rule mints this instruction over the run before it. It times the master's run as profile() times a local run, so its apply holds the branch's gather wait, and nests the report each lane answered under place, keyed by the place it was dealt to, named as the topology names it (//0, else //host:port). A tree nests like the tree, and the figures of the whole tree (depth, leaf, level, path) fold bottom-up as each node collates. Same laws as profile(): monoidic, commutative, pure.")
                .create();
    }

    /**
     * THE OBJS A PLACE TOOK: a collated place's leaves' coefficient sum, else the largest stream its run carried, the
     * most coefficients any one of its instructions answered (read off its per-instruction flow). Under the seed axis
     * that is the members dealt to it (its start's, a bulked member counting every copy it holds); under the run axis,
     * where every lane's start answers the one seed, it is the terms the lane unrolled (its spanned instruction's).
     */
    private static long profileObjs(final Rec report) {
        return !report.at(uri(PLACE)).isNoObj() ? report.at(uri(f(LEAF).extend(C_SUM))).intValue() :
                report.at(uri(PER_INST)).elements().mapToLong(inst -> inst.asRec().at(uri(C_OUT)).intValue()).max()
                        .orElse(0L);
    }

    /**
     * THE MACHINE THIS REPORT WAS GENERATED ON — the host the network answers at composed with the vid of
     * the machine the profile ran in, i.e. the mtron {@code ::net/host} applied to the machine's own vid
     * ({@code booger/abc}). Written without the dereference marker in this comment on purpose: the literal
     * sequence would terminate the javadoc block.
     * <p>
     * A PROFILING REC PRODUCED ON A SHARD MUST NAME ITS ORIGIN, or a collated report cannot attribute a
     * number: the master sees k reports of identical structure and has nothing but arrival order to key them by.
     * The host is the network component's own field (read at the component, not through the full read path,
     * since this runs inside a profile); a machine with no vid — a rootless construct — contributes no
     * identity rather than a bare host, which would read as a machine called "".
     */
    /**
     * A LANE'S PLACE, NAMED AS THE TOPOLOGY NAMES IT: a key with no host is home, //local; any other is read through
     * this machine's names (Network.Helper#placeName).
     */
    private static String placeName(final Obj key) {
        final fURI written = key.uriValue().resolve().qLess();
        return !written.hasHost() ? "//" + LOCAL : Network.Helper.placeName(Machine.current().network(), written);
    }

    private static Obj machineIdentity() {
        final Machine machine = Machine.current();
        final fURI vid = machine.vid();
        if (null == vid) return noobj();
        final Obj host = machine.network().read(f(HOST));
        final Obj composed = host.isUri() ? uri(host.uriValue().extend(vid)) : uri(vid);
        // THE PROCESS ID IS PART OF THE IDENTITY, because host+frame is a PLACE, not a VM. Every peer forked on
        // one host is a root machine on the same OS host, so they all answer `<host>/.` -- a collated profile
        // then cannot tell a shard's report from the master's, `merge` BULKS the two indistinguishable values
        // and the index collapses to one row labelled `master`. Measured: two local peers produced
        // [master => profile_report::[insts=>3]] where insts=3 was a SLAVE's chain.
        // The pid rides the PATH, not a `?q`: the collation key is pathEncoding(), which renders the path.
        return uri(composed.uriValue().toString() + "/" + ProcessHandle.current().pid());
    }

    /**
     * TIME A RUN: one warm-up, then five timed runs of {@code code}, each rewritten, resolved and applied, and the
     * report of what they cost. What the last timed run answered is handed back through {@code answer}: a collator's
     * run answers the reports its lanes made.
     */
    private static Rec profileTable(final Code code, final AtomicReference<Obj> answer) {
        // snapshot the pre-collapse insts: Code.rewrite() mutates its input in place (via
        // selfJVM), so the timed loop must rewrite a fresh copy each iteration — the snapshot
        // is what makes the original 7 → 3 reduction measurable.
        final List<Inst> originalInsts = code.insts();
        // A PROFILE REHOMES ITS EXPRESSION (Marko, 2026-11-24: explain() and profile() are the return home): each run
        // starts where the profile stands and comes back to it, so a machine change in the profiled chain (a cut into
        // this server's tree persists, as a move does) neither starts the next run elsewhere nor leaves the caller
        // there
        final Machine home = Machine.current();
        final MachinePerspective.Step published = MachinePerspective.last();
        // warm the resolver + type graph so the timed runs are steady-state
        try {
            Machine.Helper.evalAt(home, () -> MCode.of(new ArrayList<>(originalInsts)).resolve(noobj()).apply(noobj()));
        } catch (final Throwable ignored) {
            // cold-start semi-resolution may throw; the timed loop below will API a real failure
        }
        // THE TIMED RUNS ARE PROFILED INTO AN ANALYZER OF THEIR OWN: every probe they pass -- the resolver's stages,
        // each rewrite rule, the processor's split/apply/next, each instruction's flow, the type graph's hits and
        // misses -- records into it and nowhere else, so a profile measures exactly its own runs (never a concurrent
        // evaluation's) and zeroes no one's meters. The warm-up above is not profiled.
        final Analyzer profile = new BasicAnalyzer();
        final Analyzer outer = Analyzer.PROFILE.get();
        final int iters = 5;
        long resolveMin = Long.MAX_VALUE, resolveMax = 0L;
        long rewriteMin = Long.MAX_VALUE, rewriteMax = 0L;
        long applyMin = Long.MAX_VALUE, applyMax = 0L;
        final AtomicReference<Code> lastRewritten = new AtomicReference<>();
        final AtomicReference<Code> lastResolved = new AtomicReference<>();
        Analyzer.PROFILE.set(profile);
        try {
            for (int i = 0; i < iters; i++) {
                final long rw0 = System.nanoTime();
                final Code rewritten = MCode.of(new ArrayList<>(originalInsts)).rewrite();
                final long rw1 = System.nanoTime();
                final Code resolved = Machine.current().compiler().process().resolver().apply(noobj(), rewritten);
                // EACH ROW TIMES ITS OWN STAGE (2026-11-25). The typer is the compile's last stage, so it is timed with
                // the resolver, and the run is the processor's alone: resolved.apply(noobj()) handed the code to
                // Machine.evaluate, which compiled it again, so the apply row held a second rewrite and resolve, and
                // the resolve row was timed from the start of the rewrite
                final Code typed = Machine.current().compiler().process().typer().apply(resolved);
                final long r1 = System.nanoTime();
                final long a0 = System.nanoTime();
                answer.set(Machine.Helper.evalAt(home, () -> typed.insts().isEmpty() ? typed.apply(noobj()) :
                        Machine.current().processor().apply(typed).apply(noobj())));
                final long a1 = System.nanoTime();
                rewriteMin = Math.min(rewriteMin, rw1 - rw0);
                rewriteMax = Math.max(rewriteMax, rw1 - rw0);
                resolveMin = Math.min(resolveMin, r1 - rw1);
                resolveMax = Math.max(resolveMax, r1 - rw1);
                applyMin = Math.min(applyMin, a1 - a0);
                applyMax = Math.max(applyMax, a1 - a0);
                lastRewritten.set(rewritten);
                lastResolved.set(resolved);
            }
        } finally {
            Analyzer.PROFILE.set(outer);
            // the bar shows where the caller stands: a run that moved published its arrival, and the expression is home
            if (published != MachinePerspective.last()) MachinePerspective.publish(home);
        }
        final Code rewritten = lastRewritten.get();
        final Code resolved = lastResolved.get();
        final Analysis analysis = profile.analysis();
        // a meter's reading at its path -- a counter's count, a timer's total (…/total) -- or 0 for a probe the runs
        // never passed
        final ToLongFunction<fURI> read = path -> analysis.at(uri(path)).orElse(jnt(0)).intValue();
        final long tResolve = read.applyAsLong(f(RESOLVE).extend(INST_RESOLVE).extend(TOTAL));
        final long tBind = read.applyAsLong(f(RESOLVE).extend(GENERIC_BINDING).extend(TOTAL));
        final long tCompose = read.applyAsLong(f(RESOLVE).extend(INST_COMPOSITION).extend(TOTAL));
        final long tSplit = read.applyAsLong(f(APPLY).extend(SPLIT).extend(TOTAL));
        final long tApply = read.applyAsLong(f(APPLY).extend(APPLY).extend(TOTAL));
        final long tNext = read.applyAsLong(f(APPLY).extend(NEXT).extend(TOTAL));
        // rewrite => [<rule> => [in, out, time]], each rule read off its own rec, slowest first
        final ToLongFunction<Obj> ruleTime =
                rule -> rule.asRec().at(uri(f(TIME).extend(TOTAL))).orElse(jnt(0)).intValue();
        final ToLongFunction<Obj> ruleIn = rule -> rule.asRec().at(uri(IN)).orElse(jnt(0)).intValue();
        final ToLongFunction<Obj> ruleOut = rule -> rule.asRec().at(uri(OUT)).orElse(jnt(0)).intValue();
        final List<Map.Entry<Obj, Obj>> rules =
                new ArrayList<>(analysis.at(uri(REWRITE)).orElse(rec()).asRec().jvm().entrySet());
        rules.sort((a, b) -> Long.compare(ruleTime.applyAsLong(b.getValue()), ruleTime.applyAsLong(a.getValue())));
        // the net reduction (original → rewritten inst count) and the total rule time
        final long totalRuleTime = rules.stream().mapToLong(rule -> ruleTime.applyAsLong(rule.getValue())).sum();
        final long monads = read.applyAsLong(f(FLOW).extend(MONADS));
        final long coeffSum = read.applyAsLong(f(FLOW).extend(C_SUM));
        final long hits = read.applyAsLong(f(CACHE).extend(HITS));
        final long misses = read.applyAsLong(f(CACHE).extend(MISSES));
        final double ms = 1_000_000.0; // nanos -> millis
        // per-rewrite-rule reduction records, sorted by time (the order the text table reads them in)
        final List<Obj> ruleRecs = rules.stream()
                .map(rule -> (Obj) rec(uri(NAME), rule.getKey(), uri(IN), jnt(ruleIn.applyAsLong(rule.getValue())),
                                       uri(OUT), jnt(ruleOut.applyAsLong(rule.getValue())), uri(TIME),
                                       real(ruleTime.applyAsLong(rule.getValue()) / ms, MILLIS_TYPE.vid(), null))).toList();
        // per-instruction monad/coefficient flow records
        final List<Inst> insts = resolved.insts();
        final List<Obj> perInstRecs = new ArrayList<>();
        for (int i = 0; i < insts.size(); i++) {
            final fURI at = f(PER_INST).extend(String.valueOf(i));
            perInstRecs.add(rec(uri(NAME), uri(f(insts.get(i).tid().name())), uri(MONAD_IN),
                                jnt(read.applyAsLong(at.extend(MONAD_IN)) / iters), uri(C_IN),
                                jnt(read.applyAsLong(at.extend(C_IN)) / iters), uri(MONAD_OUT),
                                jnt(read.applyAsLong(at.extend(MONAD_OUT)) / iters), uri(C_OUT),
                                jnt(read.applyAsLong(at.extend(C_OUT)) / iters), uri(TIME),
                                real(read.applyAsLong(at.extend(TIME).extend(TOTAL)) / ms / iters, MILLIS_TYPE.vid(), null)));
        }
        final Map<Obj, Obj> fields = mutableMap(
                // WHICH MACHINE PRODUCED THIS REPORT — `*::net/host.mult(*~/.vid())`, e.g. booger/abc.
                // Without it a collated report cannot say where a number came from; with it, the master
                // keys the shards' reports by origin instead of by arrival order.
                uri(MACHINE), machineIdentity(), uri(STAGE), rec(uri(REWRITE),
                                                                 rec(uri(MIN), real(rewriteMin / ms, MILLIS_TYPE.vid(), null), uri(MAX),
                                                                     real(rewriteMax / ms, MILLIS_TYPE.vid(), null)), uri(RESOLVE),
                                                                 rec(uri(MIN), real(resolveMin / ms, MILLIS_TYPE.vid(), null), uri(MAX),
                                                                     real(resolveMax / ms, MILLIS_TYPE.vid(), null)), uri(APPLY),
                                                                 rec(uri(MIN), real(applyMin / ms, MILLIS_TYPE.vid(), null), uri(MAX),
                                                                     real(applyMax / ms, MILLIS_TYPE.vid(), null))), uri(INSTS), jnt(insts.size()),
                uri(RESOLVE),
                rec(uri(INST_RESOLVE), real(tResolve / ms / iters, MILLIS_TYPE.vid(), null), uri(GENERIC_BINDING),
                    real(tBind / ms / iters, MILLIS_TYPE.vid(), null), uri(INST_COMPOSITION),
                    real(tCompose / ms / iters, MILLIS_TYPE.vid(), null)), uri(REWRITE),
                rec(uri(RULES), lst(ruleRecs), uri(TOTAL),
                    rec(uri(IN), jnt(originalInsts.size()), uri(OUT), jnt(rewritten.insts().size()), uri(TIME),
                        real(totalRuleTime / ms, MILLIS_TYPE.vid(), null))), uri(APPLY),
                rec(uri(SPLIT), real(tSplit / ms / iters, MILLIS_TYPE.vid(), null), uri(APPLY),
                    real(tApply / ms / iters, MILLIS_TYPE.vid(), null), uri(NEXT),
                    real(tNext / ms / iters, MILLIS_TYPE.vid(), null)), uri(PER_INST), lst(perInstRecs), uri(FLOW),
                rec(uri(MONADS), jnt(monads), uri(C_SUM), jnt(coeffSum), uri(COMPRESSION),
                    real(0L == monads ? 0.0 : (double) coeffSum / (double) monads), uri(PROCESSORS),
                    jnt(read.applyAsLong(f(FLOW).extend(PROCESSORS)))),
                // the type graph's lookups during the timed runs; a run that looked nothing up missed nothing
                uri(CACHE), rec(uri(HITS), jnt(hits), uri(MISSES), jnt(misses), uri(HIT_RATE),
                                real(0L == hits + misses ? 1.0 : (double) hits / (double) (hits + misses))));
        // the text is rendered from the fields, as a nesting master renders a place's, and the format leads the report
        final String text = profileText(rec(fields), true);
        final Map<Obj, Obj> report =
                mutableMap(uri(FORMAT), auto_(instLambda(ALL.maybe(), STR_TID, (lhs, inst) -> str("\n" + text))));
        report.putAll(fields);
        return rec(report, PROFILE_REPORT_TID, null);
    }

    /**
     * A PROFILE'S TEXT, RENDERED FROM ITS DATA and never from the run that made it: a place's report crosses the wire
     * as data (its own format is a lambda of the machine that made it), so the master renders every place it nests from
     * the place's fields. THE TEXT NESTS LIKE THE TREE: a collated report's body leads with the summary over its direct
     * places (and at the {@code root} the figures of the whole tree), then its own run, then each place under a header
     * of its own (its key, its apply, and a leaf's objs or a node's count of places), the place's body one level in. A
     * leaf's body is its run alone. The formulas are named where they print: imbalance is max ÷ mean apply, and
     * efficiency is Σ lane apply ÷ (k × gather wait), the gather wait being the master's own apply (min, as every apply
     * here is: the steady-state run).
     */
    private static String profileText(final Rec report, final boolean root) {
        // a reading at a path of a report's rec, or 0 where the report holds none
        final ToDoubleBiFunction<Obj, fURI> ms = (rec, path) -> {
            final Obj value = rec.asRec().at(uri(path));
            return value.isReal() ? value.realValue() : 0.0;
        };
        final ToLongBiFunction<Obj, fURI> n = (rec, path) -> {
            final Obj value = rec.asRec().at(uri(path));
            return value.isInt() ? value.intValue() : 0L;
        };
        final fURI applied = f(STAGE).extend(APPLY).extend(MIN);
        final StringBuilder sb = new StringBuilder();
        final Obj places = report.at(uri(PLACE));
        final Obj straggler = report.at(uri(PATH)).elements().findFirst().orElse(noobj());
        if (!places.isNoObj()) {
            final List<Rel> children = places.asRec().<Rel>elements().toList();
            final double wait = ms.applyAsDouble(report, applied);
            final double[] applies =
                    children.stream().mapToDouble(child -> ms.applyAsDouble(child.second(), applied)).toArray();
            final double total = Arrays.stream(applies).sum();
            final double mean = children.isEmpty() ? 0.0 : total / children.size();
            final double max = Arrays.stream(applies).max().orElse(0.0);
            final int width = children.stream().mapToInt(child -> child.first().toString().length()).max().orElse(0);
            sb.append(String.format(
                    "  places      %d, gathered in %.3f ms (the master's apply, its gather wait included)%n",
                    children.size(), wait));
            sb.append(String.format("  %-" + Math.max(5, width) + "s  %8s  %10s  %6s%n", "place", "objs", "apply (ms)",
                                    "share"));
            for (int i = 0; i < children.size(); i++)
                sb.append(String.format("  %-" + Math.max(5, width) + "s  %8d  %10.3f  %5.1f%%%s%n",
                                        children.get(i).first(), profileObjs(children.get(i).second().asRec()), applies[i],
                                        0.0 == total ? 0.0 : applies[i] * 100.0 / total,
                                        children.get(i).first().equals(straggler) ? "  straggler" : ""));
            sb.append(String.format("  apply       min %.3f   max %.3f   mean %.3f (ms)%n",
                                    Arrays.stream(applies).min().orElse(0.0), max, mean));
            sb.append(String.format("  imbalance   %.2f (max ÷ mean apply)%n", 0.0 == mean ? 0.0 : max / mean));
            sb.append(String.format("  efficiency  %.3f (Σ lane apply ÷ (k × gather wait))%n",
                                    0.0 == wait || children.isEmpty() ? 0.0 : total / (children.size() * wait)));
            if (root) {
                sb.append(String.format("  tree        depth %d   leaves %d   objs %d   lane time %.3f ms%n",
                                        n.applyAsLong(report, f(DEPTH)), n.applyAsLong(report, f(LEAF).extend(COUNT)),
                                        n.applyAsLong(report, f(LEAF).extend(C_SUM)), ms.applyAsDouble(report, f(LEAF).extend(TIME))));
                final List<Obj> levels = report.at(uri(LEVEL)).elements().toList();
                for (int i = 0; i < levels.size(); i++) {
                    final long count = n.applyAsLong(levels.get(i), f(COUNT));
                    final double levelMean = 0L == count ? 0.0 : ms.applyAsDouble(levels.get(i), f(TOTAL)) / count;
                    sb.append(String.format("  level %-5d %d places, imbalance %.2f%n", i + 1, count,
                                            0.0 == levelMean ? 0.0 : ms.applyAsDouble(levels.get(i), f(MAX)) / levelMean));
                }
                // the critical path, traversed down the places it names (by key equality: a machine's path may hold a
                // dot segment, <host/./pid>, which a uri lookup would resolve away)
                final StringJoiner critical = new StringJoiner(" → ");
                Obj step = report;
                for (final Obj hop : report.at(uri(PATH)).elements().toList()) {
                    step = step.isNoObj() ? step :
                            step.asRec().at(uri(PLACE)).<Rel>elements().filter(place -> place.first().equals(hop))
                                    .findFirst().map(Rel::second).orElse(noobj());
                    critical.add(
                            String.format("%s %.3f ms", hop, step.isNoObj() ? 0.0 : ms.applyAsDouble(step, applied)));
                }
                sb.append("  critical    ").append(critical).append('\n');
            }
        }
        sb.append("  stage     min (ms)   max (ms)\n");
        for (final String stage : List.of(REWRITE, RESOLVE, APPLY))
            sb.append(String.format("  %-8s  %8.3f   %8.3f%n", stage,
                                    ms.applyAsDouble(report, f(STAGE).extend(stage).extend(MIN)),
                                    ms.applyAsDouble(report, f(STAGE).extend(stage).extend(MAX))));
        sb.append(String.format("  insts     %d%n", n.applyAsLong(report, f(INSTS))));
        final double tResolve = ms.applyAsDouble(report, f(RESOLVE).extend(INST_RESOLVE));
        final double tBind = ms.applyAsDouble(report, f(RESOLVE).extend(GENERIC_BINDING));
        final double tCompose = ms.applyAsDouble(report, f(RESOLVE).extend(INST_COMPOSITION));
        final double resSum = tResolve + tBind + tCompose;
        sb.append("  resolve sub-stages (avg ms):\n");
        sb.append(String.format("    inst-resolve      %8.3f  %5.1f%%%n", tResolve,
                                0.0 == resSum ? 0.0 : tResolve * 100.0 / resSum));
        sb.append(String.format("    generic-binding   %8.3f  %5.1f%%%n", tBind,
                                0.0 == resSum ? 0.0 : tBind * 100.0 / resSum));
        sb.append(String.format("    inst-composition  %8.3f  %5.1f%%%n", tCompose,
                                0.0 == resSum ? 0.0 : tCompose * 100.0 / resSum));
        sb.append("  rewrite rules:\n");
        final List<Obj> rules = report.at(uri(f(REWRITE).extend(RULES))).elements().limit(6).toList();
        sb.append("                ");
        rules.forEach(rule -> sb.append(String.format("%-20s", rule.asRec().at(uri(NAME)))));
        sb.append("\n      insts.in  ");
        rules.forEach(rule -> sb.append(String.format("%-20d", n.applyAsLong(rule, f(IN)))));
        sb.append("\n      insts.out ");
        rules.forEach(rule -> sb.append(String.format("%-20d", n.applyAsLong(rule, f(OUT)))));
        sb.append("\n      time(ms)  ");
        rules.forEach(rule -> sb.append(String.format("%-20.3f", ms.applyAsDouble(rule, f(TIME)))));
        sb.append('\n');
        sb.append(String.format("      TOTAL     inst.in %d   inst.out %d   time(ms) %.3f%n",
                                n.applyAsLong(report, f(REWRITE).extend(TOTAL).extend(IN)),
                                n.applyAsLong(report, f(REWRITE).extend(TOTAL).extend(OUT)),
                                ms.applyAsDouble(report, f(REWRITE).extend(TOTAL).extend(TIME))));
        final double tSplit = ms.applyAsDouble(report, f(APPLY).extend(SPLIT));
        final double tApply = ms.applyAsDouble(report, f(APPLY).extend(APPLY));
        final double tNext = ms.applyAsDouble(report, f(APPLY).extend(NEXT));
        final double appSum = tSplit + tApply + tNext;
        sb.append("  apply sub-stages (avg ms):\n");
        sb.append(
                String.format("    split     %8.3f  %5.1f%%%n", tSplit, 0.0 == appSum ? 0.0 : tSplit * 100.0 / appSum));
        sb.append(
                String.format("    apply     %8.3f  %5.1f%%%n", tApply, 0.0 == appSum ? 0.0 : tApply * 100.0 / appSum));
        sb.append(String.format("    next      %8.3f  %5.1f%%%n", tNext, 0.0 == appSum ? 0.0 : tNext * 100.0 / appSum));
        sb.append("  per-instruction (per iteration):\n");
        final List<Obj> perInst = report.at(uri(PER_INST)).elements().toList();
        sb.append("                ");
        perInst.forEach(inst -> sb.append(String.format("%-10s", inst.asRec().at(uri(NAME)))));
        sb.append('\n');
        for (final String[] row : new String[][]{{"in.monad  ", MONAD_IN}, {"in.coeff  ", C_IN}, {"out.monad ", MONAD_OUT}, {"out.coeff ", C_OUT}}) {
            sb.append("      ").append(row[0]);
            perInst.forEach(inst -> sb.append(String.format("%-10d", n.applyAsLong(inst, f(row[1])))));
            sb.append('\n');
        }
        sb.append("      time(ms)  ");
        perInst.forEach(inst -> sb.append(String.format("%-10.3f", ms.applyAsDouble(inst, f(TIME)))));
        sb.append('\n');
        sb.append(String.format("  flow       monads=%d coeff-sum=%d compression=%.2f processors=%d%n",
                                n.applyAsLong(report, f(FLOW).extend(MONADS)), n.applyAsLong(report, f(FLOW).extend(C_SUM)),
                                ms.applyAsDouble(report, f(FLOW).extend(COMPRESSION)),
                                n.applyAsLong(report, f(FLOW).extend(PROCESSORS))));
        sb.append(String.format("  cache     hits=%d misses=%d hit=%.1f%%%n",
                                n.applyAsLong(report, f(CACHE).extend(HITS)), n.applyAsLong(report, f(CACHE).extend(MISSES)),
                                ms.applyAsDouble(report, f(CACHE).extend(HIT_RATE)) * 100.0));
        if (!places.isNoObj()) places.asRec().<Rel>elements().forEach(child -> {
            final Obj below = child.second().asRec().at(uri(PLACE));
            sb.append(String.format("  %s   apply %.3f ms, %s%s%n", child.first(),
                                    ms.applyAsDouble(child.second(), applied),
                                    below.isNoObj() ? "a leaf, objs " + profileObjs(child.second().asRec()) :
                                            below.asRec().<Rel>elements().count() + " places",
                                    child.first().equals(straggler) ? ", straggler" : ""));
            profileText(child.second().asRec(), false).lines()
                    .forEach(line -> sb.append("  ").append(line).append('\n'));
        });
        return sb.toString();
    }

    @Override
    public void close() {
        // do nothing
    }

    @Override
    public Set<Sugar> sugars() {
        return new LinkedHashSet<>(List.of(
                Sugar.prefix(">=<", List.of(MAPP_INST_TID), 1),
                Sugar.prefix("%==", List.of(GROUP_INST_TID), 1),
                Sugar.prefix("=o=", List.of(HMULT_INST_TID), 1),
                // Sugar.prefix("=*=", List.of(MMULT_INST_TID), 1),
                Sugar.prefix("==", List.of(SELECT_INST_TID), 1),
                Sugar.prefix("??", List.of(SORTA_INST_TID), 1),
                Sugar.prefix("?~", List.of(IS_INST_TID, SORTA_INST_TID), 1),
                Sugar.prefix("?=", List.of(IS_INST_TID, EQ_INST_TID), 1),
                Sugar.prefix("?>=", List.of(IS_INST_TID, GTE_INST_TID), 1),
                Sugar.prefix("?>", List.of(IS_INST_TID, GT_INST_TID), 1),
                Sugar.prefix("?<=", List.of(IS_INST_TID, LTE_INST_TID), 1),
                Sugar.prefix("?<", List.of(IS_INST_TID, LT_INST_TID), 1),
                Sugar.prefix("?!=", List.of(IS_INST_TID, NEQ_INST_TID), 1),
                Sugar.prefix("?", List.of(ISA_INST_TID), 1),
                Sugar.prefix("!@", List.of(AUTO_AT_INST_TID), 1),
                Sugar.prefix("@", List.of(AT_INST_TID), 1),
                Sugar.prefix("|", List.of(BLOCK_INST_TID), 1),
                Sugar.prefix("^", List.of(SWAP_INST_TID, BLOCK_INST_TID), 1),
                Sugar.wrap("_/", "\\_", List.of(WITHIN_INST_TID), 1),
                // Sugar.wrap("=", "=>", List.of(AS_INST_TID), 1),  // TODO: gut
                Sugar.prefix("_", List.of(ID_INST_TID), 0),
                Sugar.prefix("~*", List.of(LINK_INST_TID), 1),
                Sugar.prefix("* ", List.of(MULT_INST_TID), 1),
                Sugar.prefix("*", List.of(FROM_INST_TID), 1),
                Sugar.prefix(">|", List.of(CASCADE_INST_TID), 1),
                Sugar.prefix(">|", List.of(CASCADE_INST_TID), 0),
                // Sugar.prefix(">|", List.of(BARRIER_INST_TID), 0),
                Sugar.prefix(">-", List.of(MERGE_INST_TID), 1),
                Sugar.prefix(">-", List.of(MERGE_INST_TID), 0),
                Sugar.prefix("-<|", List.of(CHOOSE_INST_TID), 1),
                Sugar.prefix("-<", List.of(SPLIT_INST_TID), 1),
                Sugar.prefix("-<", List.of(SPLIT_INST_TID), 0),
                Sugar.prefix("->", List.of(REF_INST_TID), 1),
                Sugar.prefix(">>=", List.of(UPDATE_INST_TID), 1),
                Sugar.prefix(">>", List.of(RSHIFT_INST_TID), 1),
                Sugar.prefix(">>", List.of(RSHIFT_INST_TID), 0),
                Sugar.prefix("<<", List.of(LSHIFT_INST_TID), 1),
                Sugar.prefix("<<", List.of(LSHIFT_INST_TID), 0),
                Sugar.prefix("+", List.of(PLUS_INST_TID), 1),
                Sugar.prefix("-", List.of(MINUS_INST_TID), 1),
                Sugar.prefix(";", List.of(END_INST_TID), 0),
                // Sugar.prefix("=", List.of(EQ_INST_TID), 1),
                //  Sugar.wrap("(", ")", List.of(GET_INST_TID), 1),
                // Sugar.prefix("./", List.of(GET_INST_TID), 1),
                // Sugar.prefix("^*", List.of(M_ISA_INST_TID.extend("auto_to")), 0),
                Sugar.prefix("!*", List.of(AUTO_FROM_INST_TID), 1),
                Sugar.prefix("!", List.of(AUTO_INST_TID), 1),
                // Sugar.prefix("~", List.of(THREAD_INST_TID), 1),
                Sugar.prefix("∂", List.of(DERIV_INST_TID), 1),
                Sugar.infix(" & ", List.of(AND_INST_TID)),
                Sugar.infix(" | ", List.of(OR_INST_TID))));
    }

    static {
        // EVERY CARRIER'S ALGEBRA IS DECLARED AT ITS TYPE (mTypes.declareAlgebras) — the theory instances it
        // models, with !* pointers to the live operations. Invoked from this static block, not from a field
        // initializer in mTypes, because the recs name the inst tids above and the theory tids below: a field
        // there would close a class-initialisation cycle. Staged here, and published to ?decq on first read (the
        // q-proc's lazy hook).
        mTypes.declareAlgebras();
        // A THEORY'S LAW BATTERY AND RULES ARE NOT DECLARED HERE: they are the theory's own data, stated in its
        // type (THEORY_TYPE's javadoc), so nothing is staged for /m/theory/*?decq.
    }
}
