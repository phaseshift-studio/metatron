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
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.id_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Rel.rel0;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * THE /m TYPE DECLARATIONS — the sibling of {@link mInsts}, and the counterpart of {@code catTypes}: the instset's
 * file stays the instset (constants, sugar, the aggregation boundary), while its TYPES are declared here, one line per
 * carrier, in the same structure {@code catTypes} uses.
 * <p>
 * A type is declared by its ADDRESSES ({@code tid} = the representation it refines, {@code vid} = its name), its
 * PREDICATE (the refinement) and — the axis this whole effort has been moving — its ALGEBRA ({@code law => ...}),
 * the theory instances the type models. The algebra is declared with {@code TypeBuilder} and persisted to
 * {@code ?decq} by the drain that runs when this set is mounted, which is why it can be written here, before any
 * space exists.
 * <p>
 * The ADDRESSES below are declared against the {@code Tokens} addresses only, so the fields depend on nothing in
 * {@link mInstSet} — no class-initialisation cycle, whatever loads first. The declarations that use addresses or types
 * initialized by {@code mInstSet} are methods called when it assembles its vocabulary.
 * {@code mInstSet} re-exports the types by name for the (many) call sites that read {@code mInstSet.INT_TYPE}.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class mTypes {

    private mTypes() {
    }

    public static final Type BOOL_TYPE = TypeBuilder.build().tid(BOOL_TID).vid(BOOL_TID).create();

    public static final Type BYTES_TYPE = TypeBuilder.build().tid(BYTES_TID).vid(BYTES_TID).create();

    public static final Type INT_TYPE = TypeBuilder.build().tid(INT_TID).vid(INT_TID).create();

    public static final Type REAL_TYPE = TypeBuilder.build().tid(REAL_TID).vid(REAL_TID).create();

    public static final Type STR_TYPE = TypeBuilder.build().tid(STR_TID).vid(STR_TID).create();

    public static final Type URI_TYPE = TypeBuilder.build().tid(URI_TID).vid(URI_TID).create();

    public static final Type REL_TYPE = TypeBuilder.build().tid(REL_TID).vid(REL_TID).create();

    public static final Type LST_TYPE = TypeBuilder.build().tid(LST_TID).vid(LST_TID).create();

    public static final Type REC_TYPE = TypeBuilder.build().tid(REC_TID).vid(REC_TID).create();

    public static final Type INST_TYPE = TypeBuilder.build().tid(M_ISA_INST_TID).vid(M_ISA_INST_TID).create();

    public static final Type CODE_TYPE = TypeBuilder.build().tid(CODE_TID).vid(CODE_TID).create();

    public static final Type NOOBJ_TYPE = TypeBuilder.build()
            .tid(NOOBJ_TID.zero()).vid(NOOBJ_TID.zero())
            .predicate((lhs, inst) -> noobj())
            .create();

    static Type testType() {
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MTEST_TEST_TID)
                .isaPredicate(rec(URI_TYPE, rec(uri(RUN), T(ALL_STAR), uri("expect"), T(ANY_TID))))
                .desc("a test suite keyed by case name, each case holding a run and its expected value")
                .create();
    }

    static Type moduleType(final Type testType) {
        // Document type references are available by name while the web instruction set is unmounted.
        final Type markdown = T(f("/m/web/mime/markdown"));
        final Type html = T(f("/m/web/mime/html"));
        final fURI docTypes = markdown.vid().plus(html.vid()).basePath();
        final Obj docKey = uri(DOC);
        final Rec structure = rec(uri(INSTSET), InstSet.INSTSET_TYPE, docKey, T(ALL.c(cInt.of(2))), uri(TEST), testType);
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MODULE_TID)
                .predicate((module, _) -> {
                    if (!module.test(structure)) return noobj();
                    // The bag's tid sums its members' labels, so check for precisely the two document types.
                    return module.asRec().atDirect(docKey).tid().basePath().equals(docTypes) ? module : noobj();
                })
                .slots(mutableMap(
                        uri(INSTSET), "the instruction set declaration",
                        docKey, "one Markdown document and one HTML document as a stream",
                        uri(TEST), "the named test suite"))
                .desc("an instruction set packaged with its Markdown and HTML documentation and test suite")
                .create();
    }

    /**
     * THE MACHINE'S ADDRESS — {@code machInstSet.MACH_MACHINE_TID} is exactly this expression, written here rather
     * than imported. It is the one address this file does not read from {@code Tokens}, and the reason is the same
     * class-initialisation cycle {@link #declareAlgebras()} exists to avoid, one instset over: reading that class's
     * constant while this set initialises observes the field at its default, because the machine's own set has not
     * reached it. The ADDRESS is the fact and it is a {@code Tokens} fact ({@code machInstSet} derives it the same
     * way), so {@code declareAlgebras()} can key the machine's type vid ({@code /m/mach/machine}) without touching
     * that class — and the machine's set still drains the declaration when it mounts.
     */
    private static final fURI MACH_MACHINE_TID = MACH_ISA_TID.extend("machine");

    /**
     * DECLARE EVERY CARRIER'S ALGEBRA — one {@code TypeBuilder.declare} per carrier, holding the theory instances
     * the carrier models, keyed by instance name ({@code ring}, {@code add_group}, …). Each role points at the LIVE
     * instruction through an {@code auto_from_} ({@code !*}) pointer, so the block names the operation rather than
     * copying it, and each instance is typed by its theory ({@code ring_theory::T}, …).
     * <p>
     * THIS IS A METHOD, NEVER STATIC FIELD INITIALIZERS: the recs name the instruction tids ({@code PLUS_INST_TID},
     * …, initialized in {@link mInstSet}) and the theory tids ({@code RING_THEORY_TID}, …). A field here would
     * close a class-initialisation cycle — this class initialises while {@code mInstSet} does, so a field reading
     * its constants can observe their defaults. {@code mInstSet}'s end-of-class static block invokes this after
     * every constant exists.
     * <p>
     * The declaration is STAGED only; {@code ?decq} is the store of record, the claim is published there on first
     * read (the q-proc's lazy hook), and {@code TheoryHelper.instances} serves it from there.
     */
    public static void declareAlgebras() {
        // int: a ring — an add_group (plus/neg) and a mul_monoid (mult/1, no mul_group: integer division
        // truncates, so 5.div(2).mult(2) is 4) — with the monoid constituents written out. Each key is a
        // theory_form::T: a theory's own name, or add_/mul_ for the instruction family a one-op theory binds. And a
        // poset ordered as itself: its order projection is id(), so the comparator reads the int (as real, str and bool)
        declare(INT_TYPE, rec(mutableMap(
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                            uri(MUL), auto_from_(MULT_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                            uri(Tokens.ZERO), jnt(0),
                                            uri(Tokens.ONE), jnt(1)),
                                    RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                                 uri(ID), jnt(0),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                                  uri(ID), jnt(0)),
                                          MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(INT_TID).rng(INT_TID)).tryToInst(),
                                                  uri(ID), jnt(1)),
                                          MONOID_THEORY_TID, null),
                // Integer translations act on integers through the additive monoid.
                uri(RIGHT_MONOID_ACTION_FORM), rec(mutableMap(
                                                           uri(ACTION), auto_from_(PLUS_INST_TID.dom(INT_TID).rng(INT_TID).args(INT_TID)).tryToInst(),
                                                           uri(MONOID), uri(ADD_MONOID_FORM)),
                                                      RIGHT_MONOID_ACTION_THEORY_TID, null),
                uri(POSET_FORM), rec(mutableMap(
                                             uri(ORDER), id_().tryToInst()),
                                     POSET_THEORY_TID, null))));
        // real: a field — a ring where the non-zero mult elements are a group (inv = 1/x); plus the constituents
        declare(REAL_TYPE, rec(mutableMap(
                uri(FIELD_FORM), rec(mutableMap(
                                             uri(ADD), auto_from_(PLUS_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                             uri(MUL), auto_from_(MULT_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                             uri(Tokens.ZERO), real(0.0d),
                                             uri(Tokens.ONE), real(1.0d),
                                             uri(INV), auto_from_(INV_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst()),
                                     FIELD_THEORY_TID, null),
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                            uri(MUL), auto_from_(MULT_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                            uri(Tokens.ZERO), real(0.0d),
                                            uri(Tokens.ONE), real(1.0d)),
                                    RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                                 uri(ID), real(0.0d),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(MUL_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(MULT_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                                 uri(ID), real(1.0d),
                                                 uri(INV), auto_from_(INV_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                                  uri(ID), real(0.0d)),
                                          MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(REAL_TID).rng(REAL_TID)).tryToInst(),
                                                  uri(ID), real(1.0d)),
                                          MONOID_THEORY_TID, null),
                uri(POSET_FORM), rec(mutableMap(
                                             uri(ORDER), id_().tryToInst()),
                                     POSET_THEORY_TID, null))));
        // bool: a Boolean algebra — or=join(PLUS), and=meet(MULT), not=complement — a complemented distributive
        // lattice and a rig (idempotent semiring) with bottom=false / top=true, with the monoid constituents written
        // out: a theory refines no other, so each structure a carrier models is its own instance
        declare(BOOL_TYPE, rec(mutableMap(
                uri(BOOLEAN_FORM), rec(mutableMap(
                                               uri(OR), auto_from_(PLUS_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                               uri(AND), auto_from_(MULT_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                               uri(NOT), auto_from_(NOT_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                               uri(Tokens.ZERO), bool(false),
                                               uri(Tokens.ONE), bool(true)),
                                       BOOLEAN_THEORY_TID, null),
                uri(RIG_FORM), rec(mutableMap(
                                           uri(ADD), auto_from_(PLUS_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                           uri(MUL), auto_from_(MULT_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                           uri(Tokens.ZERO), bool(false),
                                           uri(Tokens.ONE), bool(true)),
                                   RIG_THEORY_TID, null),
                uri(LATTICE_FORM), rec(mutableMap(
                                               uri(MEET), auto_from_(MEET_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                               uri(JOIN), auto_from_(JOIN_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                               uri(BOTTOM), bool(false),
                                               uri(TOP), bool(true)),
                                       BOUNDED_LATTICE_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                                  uri(ID), bool(false)),
                                          MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(BOOL_TID).rng(BOOL_TID)).tryToInst(),
                                                  uri(ID), bool(true)),
                                          MONOID_THEORY_TID, null),
                // the lattice's order, false below true
                uri(POSET_FORM), rec(mutableMap(
                                             uri(ORDER), id_().tryToInst()),
                                     POSET_THEORY_TID, null))));
        // str: a monoid under concatenation (PLUS), identity "", and a poset ordered as itself (lexicographic)
        declare(STR_TYPE, rec(mutableMap(
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(STR_TID).rng(STR_TID)).tryToInst(),
                                                  uri(ID), str("")),
                                          MONOID_THEORY_TID, null),
                uri(POSET_FORM), rec(mutableMap(
                                             uri(ORDER), id_().tryToInst()),
                                     POSET_THEORY_TID, null))));
        // uri: the PATH RING. PLUS is the sum, a branch of addresses ({a/b,c/d}), MULT is extension (a/b·c/d is
        // a/b/c/d), the empty uri <> is the one, and the zero is {1}noobj, the uri of a hole (Uri.ZERO): it adds nothing
        // to a sum, a sum whose terms cancel answers it, and it absorbs an extension. It cannot be noobj, a zero
        // address: a rec drops a noobj value (this declaration would lose it) and a noobj operand flows nothing. A
        // RING (Marko, 2026-12-16): the sum is a group, <a/b/c> - <a/b/c> being the hole <noobj>
        declare(URI_TYPE, rec(mutableMap(
                uri(RING_FORM_A), rec(mutableMap(
                                              uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                              uri(MUL), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                              uri(Tokens.ZERO), Uri.ZERO,
                                              uri(Tokens.ONE), uri()),
                                      RING_THEORY_TID, null),
                uri(RING_FORM_B), rec(mutableMap(
                                              uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                              uri(MUL), auto_from_(LINK_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                              uri(Tokens.ZERO), Uri.ZERO,
                                              uri(Tokens.ONE), uri(PLUS_FURI)),
                                      RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                 uri(ID), Uri.ZERO,
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(ID), Uri.ZERO),
                                          MONOID_THEORY_TID, null),
                // the sum is keyed by the words alone, as lst's and rec's are: {a/b,c/d} is {c/d,a/b}
                uri(ADD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                              uri(OP), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                              uri(ID), Uri.ZERO),
                                                      COMMUTATIVE_MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(ID), uri()),
                                          MONOID_THEORY_TID, null),
                // THE MASKS ACT ON THE PATH RING (Marko, 2026-12-10): select?uri<=uri[lst] writes a uri's data segment by
                // segment, additive in the uri and in the mask; the hole absorbs every mask, and the mask that keeps
                // every segment, [{*}_], is the one. The action names its contract whole, its args too: the projection
                // through a rec is a select over uri as well
                uri(ACTION_FORM), rec(mutableMap(
                                              uri(ACTION), auto_from_(SELECT_INST_TID.dom(URI_TID).rng(URI_TID.maybe())
                                                                              .args(LST_TID)).tryToInst(),
                                              uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                              uri("scalar_add"), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                              uri(Tokens.ZERO), Uri.ZERO,
                                              uri(Tokens.ONE), lst(instB(ID_INST_TID.s(cInt.MAYBESOME()), lst()))),
                                      ACTION_THEORY_TID, null),
                // THE SHUFFLE RING (Marko, 2026-12-11): a second product over the same sum, every interleaving of two
                // uris' data. It has the path ring's zero and one, commutes and associates, and is keyed by its
                // family, as a second structure over one sum is, so each of its laws is judged in its own block
                uri(SHUFFLE_RING_FORM), rec(mutableMap(
                                                    uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                    uri(MUL), auto_from_(SHUFFLE_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                    uri(Tokens.ZERO), Uri.ZERO,
                                                    uri(Tokens.ONE), uri()),
                                            RING_THEORY_TID, null),
                uri(SHUFFLE_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                  uri(OP), auto_from_(SHUFFLE_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                                  uri(ID), uri()),
                                                          COMMUTATIVE_MONOID_THEORY_TID, null),
                // THE INTEGERS ACT BY ROTATION (2026-12-11): rot?uri<=uri[int] pushes the data forward, the integers
                // acting through their add_monoid (plus adds two shifts, 0 is the shift that leaves a uri), a monoid
                // action with no sum of scalars. Its one is of the carrier (Marko: a role holds a uri, or a function into
                // one): the identity function, id(), which the identity shift acts as
                uri(MONOID_ACTION_FORM_A), rec(mutableMap(
                                                     uri(ACTION), auto_from_(ROT_INST_TID.dom(URI_TID).rng(URI_TID.maybe())
                                                                                     .args(INT_TID)).tryToInst(),
                                                     uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                     uri(Tokens.ZERO), Uri.ZERO,
                                                     uri(Tokens.ONE), id_().tryToInst(),
                                                     uri(MONOID), uri(ADD_MONOID_FORM)),
                                             MONOID_ACTION_THEORY_TID, null),
                // Ordered prefix steps act by successive left quotients. The scalar identity is the empty list
                // from lst's multiplicative monoid; its action is the identity function on the URI.
                uri(MONOID_ACTION_FORM_B), rec(mutableMap(
                                                       uri(ACTION), auto_from_(DERIV_INST_TID.dom(URI_TID).rng(URI_TID)
                                                                                       .args(URI_PREFIX_STEPS_TID)).tryToInst(),
                                                       uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                       uri(Tokens.ZERO), Uri.ZERO,
                                                       uri(Tokens.ONE), id_().tryToInst(),
                                                       uri(MONOID), uri(MUL_MONOID_FORM)),
                                               MONOID_ACTION_THEORY_TID, null),
                // THE LATTICE OF WALKS (2026-12-11): meet keeps each traversal at the lesser of its two points and join at the
                // greater, rec's lattice read through a uri's patterns (Uri.Helper.bound). A point may be negative and
                // none is greatest, so no uri is below or above every uri, and the lattice names no bottom and no top:
                // the hole is the zero point, and x ∨ <noobj> and x ∧ <noobj> are x's positive and negative parts. It is
                // declared after the rig, whose sum and product AlgebraTool reads as the type's
                uri(LATTICE_FORM), rec(mutableMap(
                                               uri(MEET), auto_from_(MEET_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                               uri(JOIN), auto_from_(JOIN_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst()),
                                       LATTICE_THEORY_TID, null),
                // THE POLYNOMIAL (Marko, 2026-12-17): a uri is a sum of words, its monomials, which split expands it into
                // and merge collects back, <x/{a,b}>-< being {<x/a>,<x/b>} and {<x/a>,<x/b>}>- <x/{a,b}>
                uri(POLYNOMIAL_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), Uri.ZERO,
                                                  uri(Tokens.ONE), uri(),
                                                  uri(EXPAND), auto_from_(SPLIT_INST_TID.dom(URI_TID).rng(URI_TID.maybeSome())).tryToInst(),
                                                  uri(FACTOR), auto_from_(MERGE_INST_TID.dom(URI_TID.maybeSome()).rng(URI_TID)).tryToInst()),
                                          POLYNOMIAL_THEORY_TID, null),
                // THE HADAMARD RING (Marko, 2026-12-24): a second product over the same sum, hmult (=o=), lst's and rel's
                // over uris: two terms multiply as a match, at the traversals both match (fURI.Helper.meet), their points
                // multiplied. The bare # matches every traversal, so it is the one, and the hole is the zero. Keyed by the
                // product's name, as lst's is
                uri(HADAMARD_RING_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(HMULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), Uri.ZERO,
                                                  uri(Tokens.ONE), uri(ALL)),
                                          RING_THEORY_TID, null),
                uri(HADAMARD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                uri(OP), auto_from_(HMULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                                uri(ID), uri(ALL)),
                                                        COMMUTATIVE_MONOID_THEORY_TID, null),
                // THE ORDER OF SPECIFICITY (Marko, 2026-12-24: "now that we have a sound compareTo for fURI, can you add
                // an order to uri's ?decq"): a uri is ordered as itself, as real is, and the comparator hands it a fURI,
                // whose compareTo is a total order consistent with equals: over the scheme, the host, the machine and the
                // path, a pattern before the patterns that hold it, and two names letter by letter. The lattice keeps two
                // traversals apart that the order still ranks, and its points are no part of the order's letters
                uri(POSET_FORM), rec(mutableMap(
                                             uri(ORDER), id_().tryToInst()),
                                     POSET_THEORY_TID, null))));
        // bytes: a monoid under concatenation (PLUS), identity the empty buffer
        declare(BYTES_TYPE, rec(mutableMap(
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(BYTES_TID).rng(BYTES_TID)).tryToInst(),
                                                  uri(ID), bytes(new byte[0])),
                                          MONOID_THEORY_TID, null))));
        // lst: the WORD RING (Marko, 2026-11-25), the free algebra over objects. PLUS is the sum, which factors a shared
        // prefix and suffix, [a,b,c] + [a,d,c] is [a,{b,d},c], keyed by the words alone, so the order of the operands
        // does not change it, and NEG puts -1 on a lst's first letter, so the sum is an abelian group. Its zero is
        // [noobj], the lst of a hole, through which no word runs ("noobj is not in the carrier set of lst::T. [noobj]
        // is."), so a rec names it. MULT is concatenation, [1,2]·[3] is [1,2,3]: associative, not commutative, with the
        // empty lst [,] as its unity, and the zero absorbs it. mul_monoid is declared beside the ring, as code's is: its
        // id is the unity the rewriter drops (x·[,] is x, as written). add_commutative_monoid's commutative holds PLUS
        // alone, the operation that declares Law.commutative (AlgebraTool.analyzeType), never concatenation. The
        // monoids are declared too: a theory refines no other, so the group does not make lst a monoid
        declare(LST_TYPE, rec(mutableMap(
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                            uri(MUL), auto_from_(MULT_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                            uri(Tokens.ZERO), lst(noobj()),
                                            uri(Tokens.ONE), lst()),
                                    RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                 uri(ID), lst(noobj()),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(ID), lst(noobj())),
                                          MONOID_THEORY_TID, null),
                uri(ADD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                              uri(OP), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                              uri(ID), lst(noobj())),
                                                      COMMUTATIVE_MONOID_THEORY_TID, null),
                uri(MONOID_ACTION_FORM_A), rec(mutableMap(
                                                     uri(ACTION), auto_from_(ROT_INST_TID.dom(LST_TID).rng(LST_TID)
                                                                                     .args(INT_TID)).tryToInst(),
                                                     uri(ADD), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                     uri(Tokens.ZERO), lst(noobj()),
                                                     uri(Tokens.ONE), id_().tryToInst(),
                                                     uri(MONOID), uri(ADD_MONOID_FORM)),
                                             MONOID_ACTION_THEORY_TID, null),
                uri(MONOID_ACTION_FORM_B), rec(mutableMap(
                                                       uri(ACTION), auto_from_(DERIV_INST_TID.dom(LST_TID).rng(LST_TID)
                                                                                       .args(LST_TID.any())).tryToInst(),
                                                       uri(ADD), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                       uri(Tokens.ZERO), lst(noobj()),
                                                       uri(Tokens.ONE), id_().tryToInst(),
                                                       uri(MONOID), uri(MUL_MONOID_FORM)),
                                               MONOID_ACTION_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(ID), lst()),
                                          MONOID_THEORY_TID, null),
                // THE POLYNOMIAL (Marko, 2026-12-23): a lst is a sum of words, its monomials, which split expands it into,
                // a lst of one word each, and sum collects back, [1,{2,5},3]-< being {[1,2,3],[1,5,3]} and its sum
                // [1,{2,5},3]. The factor is sum, not merge: a lst's >- spills its slots into a stream
                uri(POLYNOMIAL_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(MULT_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), lst(noobj()),
                                                  uri(Tokens.ONE), lst(),
                                                  uri(EXPAND), auto_from_(SPLIT_INST_TID.dom(LST_TID).rng(LST_TID.maybeSome())).tryToInst(),
                                                  uri(FACTOR), auto_from_(SUM_INST_TID.dom(LST_TID.maybeSome()).rng(LST_TID)).tryToInst()),
                                          POLYNOMIAL_THEORY_TID, null),
                // THE HADAMARD RING (Marko, 2026-12-23): a second product over the word ring's sum, hmult (=o=), the
                // words of two lsts multiplied position by position where their lengths agree. It has the word ring's
                // zero, and its one is [{*}_], every word at point one, which keeps any lst, as uri's mask [{*}_] keeps
                // any uri. It commutes, and is keyed by the product's name (Marko, 2026-12-23) where a second structure
                // over one sum is otherwise keyed by its operation's family, so each of its laws is judged in its own
                // block. Declared after the word ring, whose sum and product AlgebraTool reads as lst's
                uri(HADAMARD_RING_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(HMULT_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), lst(noobj()),
                                                  uri(Tokens.ONE), lst(instB(ID_INST_TID.s(cInt.MAYBESOME()), lst()))),
                                          RING_THEORY_TID, null),
                uri(HADAMARD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                uri(OP), auto_from_(HMULT_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                                                                uri(ID), lst(instB(ID_INST_TID.s(cInt.MAYBESOME()), lst()))),
                                                        COMMUTATIVE_MONOID_THEORY_TID, null))));
        // rel: a RING (Marko, 2026-11-28; Parametric Identities in Ring Theory, Definition 1). The carrier is a BAG of
        // rels, a lone rel a bag of one (Marko, 2026-12-01), and a rel is bilinear in its ends ({a,b}=>c is
        // (a=>c) + (b=>c)), so PLUS, which adds the argument's rels once, is the free abelian group on arrows, with NEG
        // the -1 point. A sum is written in rec's normal form, its rels of one head one rel (Marko, 2026-12-04:
        // (a=>b)+(a=>c) is a=>{b,c}). MULT, composition, (a=>b)·(b=>c) is a=>c, is bilinear in the middle: the matrix product, with
        // the parametric unity id()=>id(), Rel's own one(), as its identity, and CONVERSE the flip. The zero is no
        // arrow, the empty bag (noobj=>noobj reads as noobj, the zero-sink laws in RelTest), which no rec keeps and no
        // slot holds, so it is stated as the operation that answers it, zero(): a parametric identity, as code states
        // its zero as end(). PLUS takes the lhs bag whole (Marko, 2026-12-01; parked until the lhs's own kind came to
        // vote a mixed grain, 2026-12-18), so (x+y)+z is {x,y,z}, a counted rel is its own monomial and weights no
        // argument, {2}(a=>b) + (b=>c) is {{2}(a=>b),(b=>c)}, and a zero the expression states on the left is the
        // argument. A zero computed at run time (*x.zero().plus(y)) is an empty stream, which no instruction is
        // applied to, a gather's barrier included (rel's algebra registration waits on it)
        declare(REL_TYPE, relAlgebra());
        // rec: a RING (Marko, 2026-11-24). PLUS is the deep merge, a COMMUTATIVE monoid with the empty rec as its
        // identity (merge is keyed, so the order of the operands does not change the result), one rec at a time, the
        // rec's coefficient on its values (Marko, 2026-12-18), and NEG puts the -1 coefficient on each value, so the
        // merge is an abelian group. MULT is the traversal join, which keeps the middle,
        // [a=>b]·[b=>c] is [a=>(b=>c)]: associative but not commutative, with the identity arrow [_=>_], the traversal of
        // length zero, as its unity. The carrier is the recs in the merge's normal form (no empty sub-rec, a key's recs
        // one rec): a literal outside it answers its normal form under +, · and the unity, never itself. mul_monoid is
        // declared beside the ring, as lst's and code's are: its id is the unity the rewriter drops (x·[_=>_] is x), so
        // a literal keeps its written form there ([a=>[=>]]·[_=>_] is [a=>[=>]] in mtron, [=>] through Rec.mult), as
        // the rewriter's drop of the merge's zero already keeps it ([a=>[=>]] + [=>] is [a=>[=>]]).
        // add_commutative_monoid's commutative holds PLUS alone, the operation that declares Law.commutative
        // (AlgebraTool.analyzeType), never the join. The monoids are declared too: a theory refines no other, so the
        // group does not make rec a monoid
        declare(REC_TYPE, rec(mutableMap(
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                            uri(MUL), auto_from_(MULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                            uri(Tokens.ZERO), rec(),
                                            uri(Tokens.ONE), rec(id_().tryToInst(), id_().tryToInst())),
                                    RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                 uri(ID), rec(),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(ID), rec()),
                                          MONOID_THEORY_TID, null),
                uri(ADD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                              uri(OP), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                              uri(ID), rec()),
                                                      COMMUTATIVE_MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(ID), rec(id_().tryToInst(), id_().tryToInst())),
                                          MONOID_THEORY_TID, null),
                // the LATTICE OF WALKS (2026-12-03): meet keeps the traversals both recs hold at the lesser point coefficient, join the traversals
                // either holds at the greater. The empty rec is the bottom, the join's identity; no rec is above every rec
                uri(LATTICE_FORM), rec(mutableMap(
                                               uri(MEET), auto_from_(MEET_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                               uri(JOIN), auto_from_(JOIN_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                               uri(BOTTOM), rec()),
                                       LATTICE_THEORY_TID, null),
                // the TENSOR OF WALKS (2026-12-09; the graph of traversals since 2026-12-03): a rec keeps the traversals its
                // product composes, the join vertex staying in the traversal ([a=>b]*[b=>c] = [a=>b=>c]), its point coefficients the
                // parallel traversals, so plus is the union, [_=>_] the diagonal and converse the transpose. A relation's
                // product keeps only a traversal's ends: that head and tail is the multigraph's
                uri(TENSOR_FORM), rec(mutableMap(
                                              uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                              uri(MUL), auto_from_(MULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                              uri(Tokens.ZERO), rec(),
                                              uri(Tokens.ONE), rec(id_().tryToInst(), id_().tryToInst()),
                                              uri(CONVERSE), auto_from_(CONV_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst()),
                                      TENSOR_THEORY_TID, null),
                // THE POLYNOMIAL (Marko, 2026-12-17): a rec is a sum of arrows, its monomials recs of one arrow each, which
                // split expands it into and merge collects back, [a=>{1,2}]-< being {[a=>1],[a=>2]} and its merge [a=>{1,2}]
                uri(POLYNOMIAL_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(MULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), rec(),
                                                  uri(Tokens.ONE), rec(id_().tryToInst(), id_().tryToInst()),
                                                  uri(EXPAND), auto_from_(SPLIT_INST_TID.dom(REC_TID).rng(REC_TID.maybeSome())).tryToInst(),
                                                  uri(FACTOR), auto_from_(MERGE_INST_TID.dom(REC_TID.maybeSome()).rng(REC_TID)).tryToInst()),
                                          POLYNOMIAL_THEORY_TID, null),
                uri(SHUFFLE_RING_FORM), rec(mutableMap(
                                                    uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                    uri(MUL), auto_from_(SHUFFLE_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                    uri(Tokens.ZERO), rec(),
                                                    uri(Tokens.ONE), rec(id_().tryToInst(), id_().tryToInst())),
                                            RING_THEORY_TID, null),
                uri(SHUFFLE_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                  uri(OP), auto_from_(SHUFFLE_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                                  uri(ID), rec(id_().tryToInst(), id_().tryToInst())),
                                                          COMMUTATIVE_MONOID_THEORY_TID, null),
                uri(MONOID_ACTION_FORM_A), rec(mutableMap(
                                                     uri(ACTION), auto_from_(ROT_INST_TID.dom(REC_TID).rng(REC_TID)
                                                                                     .args(INT_TID)).tryToInst(),
                                                     uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                     uri(Tokens.ZERO), rec(),
                                                     uri(Tokens.ONE), id_().tryToInst(),
                                                     uri(MONOID), uri(ADD_MONOID_FORM)),
                                             MONOID_ACTION_THEORY_TID, null),
                uri(MONOID_ACTION_FORM_B), rec(mutableMap(
                                                     uri(ACTION), auto_from_(DERIV_INST_TID.dom(REC_TID).rng(REC_TID)
                                                                                       .args(REC_PREFIX_STEPS_TID)).tryToInst(),
                                                     uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                     uri(Tokens.ZERO), rec(),
                                                     uri(Tokens.ONE), id_().tryToInst(),
                                                     uri(MONOID), uri(MUL_MONOID_FORM)),
                                             MONOID_ACTION_THEORY_TID, null),
                // THE HADAMARD RING (Marko, 2026-12-24): a second product over the deep merge, hmult (=o=), rel's over a
                // rec's entries: each entry meets each entry key with key and value with value, a nested rec entry by
                // entry. Its one is [_=>_], the traversal join's one, read entry by entry: every entry, where the join reads it
                // as the traversal of length zero. Keyed by the product's name, as lst's is
                uri(HADAMARD_RING_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(HMULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), rec(),
                                                  uri(Tokens.ONE), rec(id_().tryToInst(), id_().tryToInst())),
                                          RING_THEORY_TID, null),
                uri(HADAMARD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                uri(OP), auto_from_(HMULT_INST_TID.dom(REC_TID).rng(REC_TID)).tryToInst(),
                                                                uri(ID), rec(id_().tryToInst(), id_().tryToInst())),
                                                        COMMUTATIVE_MONOID_THEORY_TID, null))));
        // code: the function/stream ring — add=branch (parallel split/merge), mul=compose (serial),
        // zero=end (the 0-function, ≡ id{0}::T), one=id (the parametric identity), inv=additive inverse (coeff −1)
        declare(CODE_TYPE, rec(mutableMap(
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst(),
                                            uri(MUL), auto_from_(COMPOSE_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst(),
                                            uri(Tokens.ZERO), auto_from_(END_INST_TID.dom(CODE_TID).rng(CODE_TID.zero())).tryToInst(),
                                            uri(Tokens.ONE), auto_from_(ID_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst()),
                                    RING_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(BRANCH_INST_TID).tryToInst(),
                                                 uri(ID), auto_from_(END_INST_TID.dom(CODE_TID).rng(CODE_TID.zero())).tryToInst(),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(BRANCH_INST_TID).tryToInst(),
                                                  uri(ID), auto_from_(END_INST_TID.dom(CODE_TID).rng(CODE_TID.zero())).tryToInst()),
                                          MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(COMPOSE_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst(),
                                                  uri(ID), auto_from_(ID_INST_TID.dom(CODE_TID).rng(CODE_TID)).tryToInst()),
                                          MONOID_THEORY_TID, null))));
        // machine: the frame system is a GROUPOID — the objects are machines (frames), the morphisms are the
        // invertible URI extensions, composition is descent (push) and its inverse is ascent (pop). The
        // extensions are the NAMES of the morphisms, so there are infinitely many: one per address. At any
        // one object that endomorphism monoid is FREE on the extensions, and the machine stack is one
        // particular such structure — the groupoid of frames. Its identity is `here` (`.`), matching uri::T
        // below, so `push … pop` reduces to the identity exactly as `a/../` does.
        //
        // The morphisms act on the ADDRESS, which is why the operation is bound to the uri ring's `*`
        // (path composition): push is vid·e and pop is vid·e⁻¹, and the strict-descendant requirement is
        // what makes e invertible — an escaping extension is not in this groupoid at all.
        declare(MACH_MACHINE_TID, rec(mutableMap(
                uri(FREE_GROUPOID_FORM), rec(mutableMap(
                                                     uri("objects"), uri(MACH_MACHINE_TID),
                                                     uri("morphisms"), uri(URI_TID),
                                                     uri(OP), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                     uri(ID), uri("."),
                                                     uri(INV), uri("..")),
                                             GROUP_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(URI_TID).rng(URI_TID)).tryToInst(),
                                                  uri(ID), uri(".")),
                                          MONOID_THEORY_TID, null))));
    }

    /**
     * THE LAWS A THEORY ENTAILS — the battery its type states beside its roles ({@code TheoryHelper.stated}: a theory's
     * laws are its own data, Marko, 2026-11-08). Empty when the theory states none.
     */
    public static List<Law> axiomsOf(final fURI theory) {
        if (null == theory)
            return List.of();
        final Set<Law> laws = new LinkedHashSet<>();
        for (final Obj battery : TheoryHelper.declarations(theory, LAW)) {
            if (battery.isUri() && Law.LAW_TID.equals(battery.uriValue())) return List.of(Law.values());
            if (battery.isLst()) battery.lstValue().stream().filter(Obj::isUri)
                    .map(obj -> law(obj.uriValue().name())).filter(Objects::nonNull).forEach(laws::add);
        }
        return List.copyOf(laws);
    }

    /**
     * The {@link Law} an axiom name denotes, or null when the name is not a law of this vocabulary.
     */
    private static Law law(final String name) {
        for (final Law law : Law.values())
            if (law.name().equals(name))
                return law;
        return null;
    }

    /**
     * The theory instances declared by rel::T.
     */
    public static Rec relAlgebra() {
        return rec(mutableMap(
                uri(RING_FORM), rec(mutableMap(
                                            uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID.maybeSome()).rng(REL_TID.maybeSome())).tryToInst(),
                                            uri(MUL), auto_from_(MULT_INST_TID.dom(REL_TID.maybeSome()).rng(REL_TID.maybeSome())).tryToInst(),
                                            uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                            uri(Tokens.ONE), rel0().one()),
                                    RING_THEORY_TID, null),
                // THE POLYNOMIAL (Marko, 2026-12-17): rel's theories are a bag's, rel{*}, whose monomials are arrows:
                // split expands a rel into its arrows, and merge collects arrows back into their sum, one rel per head
                uri(POLYNOMIAL_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(MUL), auto_from_(MULT_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(Tokens.ONE), rel0().one(),
                                                  uri(EXPAND), auto_from_(SPLIT_INST_TID.dom(REL_TID).rng(REL_TID.maybeSome())).tryToInst(),
                                                  uri(FACTOR), auto_from_(MERGE_INST_TID.dom(REL_TID.maybeSome()).rng(REL_TID.maybeSome())).tryToInst()),
                                          POLYNOMIAL_THEORY_TID, null),
                // Signed arrow points have neither a bottom nor a top. Composition counts paths through
                // distinct middle vertices, so it distributes over join only after taking the support.
                uri(LATTICE_FORM), rec(mutableMap(
                                               uri(MEET), auto_from_(MEET_INST_TID.dom(REL_TID.any()).rng(REL_TID.any())).tryToInst(),
                                               uri(JOIN), auto_from_(JOIN_INST_TID.dom(REL_TID.any()).rng(REL_TID.any())).tryToInst()),
                                       LATTICE_THEORY_TID, null),
                uri(ADD_GROUP_FORM), rec(mutableMap(
                                                 uri(OP), auto_from_(PLUS_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                 uri(ID), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                 uri(INV), auto_from_(NEG_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst()),
                                         GROUP_THEORY_TID, null),
                uri(ADD_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(PLUS_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(ID), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst()),
                                          MONOID_THEORY_TID, null),
                uri(ADD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                              uri(OP), auto_from_(PLUS_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                              uri(ID), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst()),
                                                      COMMUTATIVE_MONOID_THEORY_TID, null),
                uri(ACTION_FORM), rec(mutableMap(
                        uri(ACTION), auto_from_(SELECT_INST_TID.dom(REL_TID.any()).rng(REL_TID.any()).args(LST_TID)).tryToInst(),
                        uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID.any()).rng(REL_TID.maybeSome())).tryToInst(),
                        uri("scalar_add"), auto_from_(PLUS_INST_TID.dom(LST_TID).rng(LST_TID)).tryToInst(),
                        uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                        uri(Tokens.ONE), lst(instB(ID_INST_TID.s(cInt.MAYBESOME()), lst()))), ACTION_THEORY_TID, null),
                uri(MONOID_ACTION_FORM_B), rec(mutableMap(
                                                       uri(ACTION), auto_from_(DERIV_INST_TID.dom(REL_TID.any()).rng(REL_TID.any())
                                                                                       .args(REL_PREFIX_STEPS_TID)).tryToInst(),
                                                       uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID.any()).rng(REL_TID.maybeSome())).tryToInst(),
                                                       uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                       uri(Tokens.ONE), id_().tryToInst(), uri(MONOID), uri(MUL_MONOID_FORM)),
                                               MONOID_ACTION_THEORY_TID, null),
                // rel's sum is a group (add_group), so the shuffle over it is a ring, as uri's is
                uri(SHUFFLE_RING_FORM), rec(mutableMap(
                                                    uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID.any()).rng(REL_TID.maybeSome())).tryToInst(),
                                                    uri(MUL), auto_from_(SHUFFLE_INST_TID.dom(REL_TID.maybeSome()).rng(REL_TID.maybeSome())).tryToInst(),
                                                    uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                    uri(Tokens.ONE), rel0().one()),
                                            RING_THEORY_TID, null),
                uri(SHUFFLE_MONOID_FORM), rec(mutableMap(
                                                      uri(OP), auto_from_(SHUFFLE_INST_TID.dom(REL_TID.maybeSome()).rng(REL_TID.maybeSome())).tryToInst(),
                                                      uri(ID), rel0().one()),
                                              MONOID_THEORY_TID, null),
                uri(MUL_MONOID_FORM), rec(mutableMap(
                                                  uri(OP), auto_from_(MULT_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(ID), rel0().one()),
                                          MONOID_THEORY_TID, null),
                // THE HADAMARD RING (Marko, 2026-12-23): a second product over the sum of arrows, hmult (=o=), lst's over
                // arrows: two rels multiplied end by end, as the cells of two matrices are. Its one is (_=>_), the
                // value composition's one is, read end by end: every arrow, where composition reads it as each vertex to
                // itself. Keyed by the product's name, as lst's is
                uri(HADAMARD_RING_FORM), rec(mutableMap(
                                                  uri(ADD), auto_from_(PLUS_INST_TID.dom(REL_TID.any()).rng(REL_TID.maybeSome())).tryToInst(),
                                                  uri(MUL), auto_from_(HMULT_INST_TID.dom(REL_TID).rng(REL_TID.any())).tryToInst(),
                                                  uri(Tokens.ZERO), auto_from_(ZERO_INST_TID.dom(REL_TID).rng(REL_TID)).tryToInst(),
                                                  uri(Tokens.ONE), rel0().one()),
                                          RING_THEORY_TID, null),
                uri(HADAMARD_COMMUTATIVE_MONOID_FORM), rec(mutableMap(
                                                                uri(OP), auto_from_(HMULT_INST_TID.dom(REL_TID).rng(REL_TID.any())).tryToInst(),
                                                                uri(ID), rel0().one()),
                                                        COMMUTATIVE_MONOID_THEORY_TID, null)));
    }

    /**
     * DECLARE one carrier's algebra, written as the algebra itself — the REC form of
     * {@link TypeBuilder#declare(Type, Algebra)}, because every declaration on this class is the block a reader
     * answers ({@code ring => [add => …, mul => …]}) and {@link Algebra#of(Rec)} is the identity on it.
     */
    private static void declare(final Type type, final Rec law) {
        TypeBuilder.declare(type, Algebra.of(law));
    }

    /**
     * {@link #declare(Type, Rec)} by ADDRESS — the form a THEORY type takes: it is registered by the (optional)
     * category, and the declaration is keyed by its vid either way.
     */
    private static void declare(final fURI vid, final Rec law) {
        TypeBuilder.declare(vid, Algebra.of(law));
    }
}
