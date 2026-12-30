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

package studio.phaseshift.metatron.algebra;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DECQ;
import static studio.phaseshift.metatron.furi.q.QCollection.DECS_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MOD_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.THEORY_FORM_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A DECLARATION IS ADMITTED ONLY WHEN IT IS SOUND ({@code Law.Helper.validate}, Phase 3): a {@code ?decq} write whose
 * laws are not all {@code law::T} (the union of the vocabulary's labels), or whose derivation cannot run both ways, is
 * refused with a fail before the store holds it, and the declaration already there stays. Each row rewrites the
 * {@code law} and {@code derivation} facets of int {@code mod}'s real declaration and restores it afterwards; the
 * derivations name instructions no chain contains, so no other test can see them fire.
 * <p>
 * Whether a declared law is about its instruction's contract is the soundness {@code validate} leaves to a check over
 * every registered declaration, since some built-in claims await a structure of their own ({@link #ALLOWLIST}). The class
 * runs in one thread, so that check never reads the claim a row has written to {@code mod}.
 */
@Execution(ExecutionMode.SAME_THREAD)
public class DeclarationValidationTest extends AbstractMetatronTest {

    /**
     * KNOWN EXCEPTIONS — EACH ONE NAMES AN INSTRUCTION'S ADDRESS AND THE ISSUE THAT JUSTIFIES TOLERATING IT, written as
     * {@code "<address> — <issue>"}. An entry is a public apology, not a switch: it stays visible in this source file,
     * so every reader sees why the declared law is exempt, and removing an entry is the day the underlying issue got
     * fixed. The addresses render rng before dom, the canonical query order ({@code inst?rng<=dom(args)}), so an entry
     * must begin with that exact text.
     */
    private static final Set<String> ALLOWLIST = Set.of(
            // mean is a REDUCTION, not an endo or a binary operation: it maps a stream of ints to a real, so no
            // signature in the six names its map, and its commutativity/magmadic claims are about the reduction
            // (order-independence of the fold) rather than about an operation of the carrier. Removing this entry
            // needs a structure for a carrier-changing fold, not a looser match.
            "/m/inst/mean?rng=/m/real{?}&dom=/m/int{*}&args — mean reduces a stream of ints to a real, so neither the "
                    + "arity-agnostic endo structure (rng != dom) nor the binary structure (zero arguments) is its contract; "
                    + "the commutative/magmadic claims are about the reduction, and no signature names that yet",
            // mean over reals is at least an endo, so only its magmadic claim (written binary) has no subject
            "/m/inst/mean?rng=/m/real{?}&dom=/m/real{*}&args — mean is a zero-argument reduction, so the binary magmadic "
                    + "structure does not name it (its commutative claim matches the arity-agnostic endo structure)");

    /**
     * The catch-all import mounts every set, so every declaration the law check reads is answerable. {@code /m/math} is
     * re-imported afterwards for the same reason {@code catInstSetTest} does it: the catch-all re-adds the base
     * {@code /m} set and re-registers its types against a fresh space.
     */
    @BeforeAll
    public static void importAllInstSets() {
        InstSet.importInstSet(f("#"));
        InstSet.importInstSet(f("/m/math"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            // a law is a law::T, the union of the declared labels (Marko, 2026-11-08)
            "[commutative,pure]  %                     %                                  % true",
            "[not_a_law]         %                     %                                  % false",
            "[pure,'pure']       %                     %                                  % false",
            // a label's verdict is kept for the boot: a label admitted above does not admit one beside it
            "[pure,not_a_law]    %                     %                                  % false",
            // law::T's own address claims every law; a lone label is no lst of laws
            "</m/law>            %                     %                                  % true",
            "pure                %                     %                                  % false",
            // a derivation runs both ways: its lhs ends in the instruction it defines and its sides declare the same names
            "                    % mod(#::T@b)         % siftveil(#::T@b).quarrymark()    % true",
            "                    % mod()               % siftveil().quarrymark()          % true",
            "                    % mod(#::T@b)         % siftveil(#::T@c).quarrymark()    % false",
            "                    % mod(#::T@b)         % siftveil().quarrymark()          % false",
            "                    % siftveil(#::T@b)    % mod(#::T@b)                      % false",
            // half an equation is no equation
            "                    % mod(#::T@b)         %                                  % false",
    }, delimiter = '%')
    void testADeclarationIsAdmittedOnlyWhenSound(final String laws, final String lhs, final String rhs, final boolean admitted) {
        final fURI address = Inst.Helper.operationTid(MOD_INST_TID.dom(INT_TID).rng(INT_TID)).addQ(DECQ);
        final Obj original = Machine.read(address);
        assertTrue(original.isRec(), "int mod declares its laws, got " + original);
        final Map<Obj, Obj> claim = mutableMap(original.asRec().jvm());
        claim.remove(uri(DERIVATION));
        if (null != laws)
            claim.put(uri(LAW), ObjmtronSerializer.parse(laws));
        if (null != lhs || null != rhs)
            claim.put(uri(DERIVATION), rec(mutableMap(
                    uri(LHS), null == lhs ? noobj() : code(ObjmtronSerializer.<Call>parse(lhs)),
                    uri(RHS), null == rhs ? noobj() : code(ObjmtronSerializer.<Call>parse(rhs)))));
        final Obj declaration = rec(claim, DECS_TID, null);
        try {
            final Obj written = Machine.write(address, declaration);
            if (admitted) {
                assertFalse(written.isFail(), "a sound declaration is admitted, got " + written);
                assertEquals(declaration, Machine.read(address), "and the store holds it");
            } else {
                assertTrue(written.isFail(), "an unsound declaration is refused with a fail, got " + written);
                assertEquals(original, Machine.read(address), "and the declaration already there stays");
            }
        } finally {
            Machine.write(address, noobj());
            Machine.write(address, original);
        }
    }

    /**
     * A THEORY FORM IS ONE OF theory_form::T's (Marko, 2026-11-08): a theory with several op roles is keyed by its own
     * name, a one-op theory by the instruction family its op binds, {@code add} for plus and {@code mul} for mult. The
     * type is read back by its address, so a row also proves it is registered there.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "ring                    % true",
            "near_ring               % true",
            "add_monoid              % true",
            "mul_group               % true",
            "add_commutative_monoid  % true",
            "free_groupoid           % true",
            "action                  % true",
            "right_monoid_action     % true",
            "monoid_action           % true",
            "monoid_action_a         % true",
            "monoid_action_b         % true",
            "ring_a                  % true",
            "ring_b                  % true",
            // a second structure over one sum is keyed by its operation's family and its theory's name
            "shuffle_rig             % true",
            "shuffle_ring            % true",
            "shuffle_monoid          % true",
            "shuffle_commutative_monoid % true",
            // lst's Hadamard product is keyed by the product's name (Marko, 2026-12-23), not by hmult, its instruction
            "hadamard_ring           % true",
            "hadamard_commutative_monoid % true",
            // a one-op theory's bare name says nothing of the instruction its op binds
            "monoid                  % false",
            // mult is the instruction; mul is the theory's role
            "mult_monoid             % false",
            // what plus does on a carrier is the instruction's business, not the theory's
            "concat_monoid           % false",
            "merge_monoid            % false",
            // a str is no uri
            "'ring'                  % false",
    }, delimiter = '%', quoteCharacter = '~')
    void testATheoryFormIsOneOfTheUnions(final String form, final boolean admitted) {
        final Type forms = T(THEORY_FORM_TID);
        assertTrue(forms.toString().contains("union("), "theory_form::T states its forms as a union, got " + forms);
        assertEquals(admitted, !forms.apply(ObjmtronSerializer.parse(form)).isNoObj(), form + " as a theory_form::T");
    }

    /**
     * A DECLARATION'S THEORIES ARE KEYED BY theory_form::T: each row writes str's own declaration back with its monoid
     * re-keyed under the row's keys. One key outside the union refuses the whole declaration, and the one already there
     * stays; a theory block that is no rec is refused too.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "[add_monoid]                % true",
            "[mul_monoid]                % true",
            "[add_monoid,ring]           % true",
            "[mult_monoid]               % false",
            "[concat_monoid]             % false",
            "[add_monoid,concat_monoid]  % false",
            "['add_monoid']              % false",
            // the theories are a rec keyed by form: a lone form is none
            "add_monoid                  % false",
    }, delimiter = '%', quoteCharacter = '~')
    void testADeclarationsTheoriesAreKeyedByForm(final String forms, final boolean admitted) {
        final fURI address = STR_TID.addQ(DECQ);
        final Obj original = Machine.read(address);
        assertTrue(original.isRec(), "str declares its algebra, got " + original);
        final Obj monoid = original.asRec().atDirect(uri(THEORY)).asRec().atDirect(uri(mInstSet.ADD_MONOID_FORM));
        assertTrue(monoid.isRec(), "str models an add_monoid, got " + original);
        final Obj keys = ObjmtronSerializer.parse(forms);
        final Map<Obj, Obj> theories = new LinkedHashMap<>();
        if (keys.isLst())
            keys.lstValue().forEach(key -> theories.put(key, monoid));
        final Map<Obj, Obj> claim = mutableMap(original.asRec().jvm());
        claim.put(uri(THEORY), keys.isLst() ? rec(theories) : keys);
        final Obj declaration = rec(claim, DECS_TID, null);
        try {
            final Obj written = Machine.write(address, declaration);
            if (admitted) {
                assertFalse(written.isFail(), "a declaration keyed by forms is admitted, got " + written);
                assertEquals(declaration, Machine.read(address), "and the store holds it");
            } else {
                assertTrue(written.isFail(), "a declaration keyed by anything else is refused with a fail, got " + written);
                assertEquals(original, Machine.read(address), "and the declaration already there stays");
            }
        } finally {
            Machine.write(address, noobj());
            Machine.write(address, original);
        }
    }

    /**
     * A MONOID ACTION NAMES ITS MONOID BY FORM (the article session, 2026-12-11): each row puts its value in the monoid
     * role of uri's own monoid action and asks monoid_action_theory::T. A theory form is admitted, and a miswritten one
     * or a str is refused. A pointer is read where it is used, as every role's is, so the type admits it, and AlgebraTool
     * answers its action unchecked (AlgebraToolTest.aMonoidTheScalarsDoNotModelLeavesTheActionUnchecked).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "add_monoid                                  % true",
            "mul_monoid                                  % true",
            "add_monid                                   % false",
            "'add_monoid'                                % false",
            "!*</m/inst/plus?rng=/m/int&dom=/m/int>      % true",
    }, delimiter = '%', quoteCharacter = '~')
    void testAMonoidActionNamesItsMonoidByForm(final String monoid, final boolean admitted) {
        final Obj declared = Machine.read(URI_TID.addQ(DECQ));
        assertTrue(declared.isRec(), "uri declares its algebra, got " + declared);
        final Obj action = declared.asRec().atDirect(uri(THEORY)).asRec().atDirect(uri(mInstSet.MONOID_ACTION_FORM_A));
        assertTrue(action.isRec(), "uri models a monoid_action, got " + declared);
        final Map<Obj, Obj> roles = mutableMap(action.asRec().jvm());
        roles.put(uri(MONOID), ObjmtronSerializer.parse(monoid));
        assertEquals(admitted, !T(mInstSet.MONOID_ACTION_THEORY_TID).apply(rec(roles)).isNoObj(),
                monoid + " as a monoid action's monoid");
    }

    /**
     * EVERY DECLARED LAW IS ABOUT ITS INSTRUCTION'S CONTRACT. An instruction's declared process laws (its {@code ?decq}
     * claim) are claims about the KIND of operation it is, so every one of them must pass the same signature match the
     * analyzer applies before it renders an equation: {@link AlgebraTool#matches(Law, Inst)} compares
     * {@link Law#wrt()} with the instruction's {@code dom}/{@code rng} — one poly variable {@code A}, so every
     * occurrence must be bound to the same carrier — and its arity, but ONLY when the signature declares an {@code args}
     * component (no {@code args} is the arity-agnostic written form and matches any arity).
     * <p>
     * THE FAILURE IS THE POINT: a claim that does not match is a CATEGORY ERROR, not a counterexample, so the message
     * prints every offending pair as {@code law @ inst_address — the law is about <structure>}. That is what makes a law
     * quietly written on the wrong kind of operation a checked fact instead of a claim nothing ever consults. Known
     * exceptions live in {@link #ALLOWLIST} with the issue that justifies them, never in a looser match.
     */
    @Test
    void testEveryDeclaredLawMatchesItsInstruction() {
        final List<Inst> insts = List.copyOf(Machine.current().instset().insts());
        final List<String> mismatched = new ArrayList<>();
        final List<String> exempt = new ArrayList<>();
        int checked = 0;
        for (final Inst inst : insts) {
            if (null == inst || null == inst.tid())
                continue;
            final String address = inst.tid().toString();
            for (final Law law : declaredLaws(inst)) {
                checked++;
                if (AlgebraTool.matches(law, inst))
                    continue;
                final String row = law.name() + " @ " + inst.tid() + " — the law is about " + law.wrt();
                if (ALLOWLIST.stream().anyMatch(entry -> entry.startsWith(address)))
                    exempt.add(row);
                else
                    mismatched.add(row);
            }
        }
        LOG.warn("declared laws: %d checked, %d exempted by the allowlist: %s", checked, exempt.size(), exempt);
        assertTrue(0 < checked,
                "no instruction declares a law: ?decq answered nothing, so the check would be vacuous");
        assertTrue(mismatched.isEmpty(), () -> """
                instructions whose declared law is about a different structure than their contract:
                  %s""".formatted(String.join("\n  ", mismatched)));
    }

    /**
     * THE LAWS AN INSTRUCTION DECLARES — its {@code ?decq} rec (where {@code InstBuilder.create} stages the claims
     * an instruction makes about itself), read raw and as {@link Law.Helper#lawsOf(fURI)} answers it, unioned in
     * declaration order and deduplicated. Both are reads of a DECLARATION, never of a tentative claim: the two reads
     * may state the same law, and the check must report each claim once.
     */
    private static List<Law> declaredLaws(final Inst inst) {
        final List<Law> laws = new ArrayList<>();
        final Obj fromDecq = Machine.read(Inst.Helper.operationTid(inst.tid()).addQ(DECQ));
        if (fromDecq.isRec())
            addLaws(laws, fromDecq.asRec().atDirect(uri(LAW)));
        addLaws(laws, Law.Helper.lawsOf(inst.tid()).atDirect(uri(LAW)));
        return laws;
    }

    /**
     * Add the laws a declared {@code law => [..]} lst names, ignoring names outside the vocabulary. A slot that
     * names the LAW TYPE's address ({@code uri(LAW_TID)}, the {@code law::T} form) means "any law" and expands to the
     * whole vocabulary, so a type-valued slot can never silently disable the check.
     */
    private static void addLaws(final List<Law> laws, final Obj declared) {
        if (null == declared || declared.isNoObj())
            return;
        if (declared.isUri() && Law.LAW_TID.equals(declared.uriValue())) {
            for (final Law law : Law.values())
                if (!laws.contains(law))
                    laws.add(law);
            return;
        }
        if (!declared.isLst())
            return;
        for (final Obj obj : declared.lstValue())
            for (final Law law : Law.values())
                if (obj.isUri() && law.name().equals(obj.uriValue().name()) && !laws.contains(law))
                    laws.add(law);
    }
}
