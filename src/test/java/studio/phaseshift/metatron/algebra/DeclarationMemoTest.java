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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.DECQ;
import static studio.phaseshift.metatron.furi.q.QCollection.DECS_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.MOD_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.gte_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.is_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;

/**
 * THE ALGEBRA MEMOS FOLLOW THE STORE: a {@code ?decq} write evicts what {@link TheoryHelper#instances},
 * {@link Law.Helper#derivations()} and {@link Law.Helper#claimants} derived from the declaration it replaced, before the
 * write returns, so a declaration made at runtime is read at once. A relative type is a machine's own, so its algebra is
 * never memoized for others.
 */
public class DeclarationMemoTest extends AbstractMetatronTest {

    @Test
    public void aLawDeclaredAtRuntimeLicensesItsEquation() {
        // int mod declares pure alone, so mod·mod stays. Declared idempotent at runtime (x % m % m is x % m), the claim
        // licenses /m's law_idempotent rewrite, op·op ⇝ op, at once; the restored claim takes the rule away again. The snapshot reads
        // mod again and keeps every other claim: one claimant joins the law, another law's claimants stand, and the
        // restored claimants are the ones they were, in their order
        final fURI address = Inst.Helper.operationTid(MOD_INST_TID.dom(INT_TID).rng(INT_TID)).addQ(DECQ);
        final Obj original = Machine.read(address);
        final Code chain = ObjmtronSerializer.parse("5.mod(3).mod(3)").asCode();
        // the pool's own law_idempotent, as the machine registered it
        final Inst idempotent = Machine.current().instset().rewrites().stream()
                .filter(rewrite -> "law_idempotent".equals(rewrite.tid().name())).findFirst().orElseThrow();
        // mod declares no idempotent law
        checkEquality(LOG, chain.tryToInst(), idempotent.apply(chain).asCode().tryToInst(), true);
        final List<Inst> idempotents = Law.Helper.claimants(Law.idempotent);
        final List<Inst> involutions = Law.Helper.claimants(Law.involution);
        final Map<Obj, Obj> claim = mutableMap(original.asRec().jvm());
        claim.put(uri(LAW), ObjmtronSerializer.parse("[pure,idempotent]"));
        try {
            Machine.write(address, noobj());
            Machine.write(address, rec(claim, DECS_TID, null));
            // the declared law licenses its rule
            checkEquality(LOG, ObjmtronSerializer.parse("5.mod(3)").asCode().tryToInst(), idempotent.apply(chain).asCode().tryToInst(), true);
            final List<Inst> declared = Law.Helper.claimants(Law.idempotent);
            assertEquals(idempotents.size() + 1, declared.size(), "mod joins the law's claimants alone, got " + declared);
            assertTrue(declared.containsAll(idempotents), "every other claimant stays, got " + declared);
            assertEquals(involutions, Law.Helper.claimants(Law.involution), "a law the claim does not state keeps its claimants");
        } finally {
            Machine.write(address, noobj());
            Machine.write(address, original);
        }
        // the restored claim takes the rule away
        checkEquality(LOG, chain.tryToInst(), idempotent.apply(chain).asCode().tryToInst(), true);
        assertEquals(idempotents, Law.Helper.claimants(Law.idempotent), "the restored claimants are the ones they were, in their order");
    }

    @Test
    public void aDirectDeclarationCanIntroduceOnce() {
        final fURI address = Inst.Helper.operationTid(MOD_INST_TID.dom(INT_TID).rng(INT_TID)).addQ(DECQ);
        final Rec original = Machine.read(address).asRec();
        final Inst mod = original.atDirect(uri(OBJ)).asInst();
        final Map<Obj, Obj> claim = mutableMap(original.jvm());
        claim.put(uri(LAW), ObjmtronSerializer.parse("[pure,once]"));
        assertFalse(Law.Helper.firesOnce(mod));
        try {
            Machine.write(address, noobj());
            assertFalse(Machine.write(address, rec(claim, DECS_TID, null)).isFail());
            assertTrue(Law.Helper.firesOnce(mod));
        } finally {
            Machine.write(address, noobj());
            Machine.write(address, original);
        }
        assertFalse(Law.Helper.firesOnce(mod));
    }

    @Test
    public void aClaimABuilderStagesIsReadByTheNextSnapshot() {
        // a builder stages its claim and writes nothing to ?decq, so only the staging revision tells the snapshot, and the
        // claim is received when the traversal reads it again. The instruction is one the store answers without a claim, under a
        // base path no claim is staged under: nothing but the staged write can make the traversal read it again
        final Set<fURI> claimed = PendingWrites.writes().stream().map(PendingWrites.Write::address)
                .filter(staged -> staged.hasQ(DECQ)).map(fURI::basePath).collect(Collectors.toSet());
        final Inst bare = Machine.current().instset().insts().stream()
                .filter(inst -> null != inst.tid() && inst.args().isEmpty() && !claimed.contains(inst.tid().basePath())
                        && !Machine.read(Inst.Helper.operationTid(inst.tid()).addQ(DECQ)).isRec())
                .findFirst().orElseThrow();
        final fURI address = Inst.Helper.operationTid(bare.tid()).addQ(DECQ);
        final List<Inst> idempotents = Law.Helper.claimants(Law.idempotent);
        final Inst skip = ObjmtronSerializer.parse("skip(1)").asInst();
        final var publish = QCollection.LAZY_PUBLISH;
        final AtomicReference<fURI> requested = new AtomicReference<>();
        try {
            assertFalse(Law.Helper.firesOnce(bare));
            PendingWrites.write(address, rec(mutableMap(uri(LAW), ObjmtronSerializer.parse("[pure,idempotent,once]"), uri(OBJ), bare), DECS_TID, null));
            QCollection.LAZY_PUBLISH = key -> {
                if (address.equals(key)) requested.set(key);
                return publish.test(key);
            };
            assertFalse(Law.Helper.firesOnce(skip));
            assertNull(requested.get(), "checking skip must leave an unrelated staged declaration unread");
            assertTrue(Law.Helper.firesOnce(bare), "a staged once claim is visible before any other algebra query");
            final List<Inst> declared = Law.Helper.claimants(Law.idempotent);
            assertTrue(declared.stream().anyMatch(term -> term.tid().basePath().equals(bare.tid().basePath())),
                    "the staged claim of " + bare.tid() + " makes it a claimant, got " + declared);
        } finally {
            QCollection.LAZY_PUBLISH = publish;
            // the log keeps every write it staged, so the claim is withdrawn by staging noobj in its place, and noobj
            // written to ?decq clears the claim the read published
            PendingWrites.write(address, noobj());
            Machine.write(address, noobj());
        }
        assertFalse(Law.Helper.firesOnce(bare), "a withdrawn once claim no longer fires");
        assertEquals(idempotents, Law.Helper.claimants(Law.idempotent), "the withdrawn claim leaves the claimants as they were");
    }

    /**
     * A COPY of a type's declared theory, two levels down. A builder-declared theory is the live Algebra the staged
     * claim and the store share ({@link Algebra#of} answers an Algebra as itself), so it must never be handed to another
     * declaration.
     */
    private static Obj theoryOf(final fURI type) {
        final Rec theory = Machine.read(type.addQ(DECQ)).asRec().atDirect(uri(THEORY)).asRec();
        final Map<Obj, Obj> copy = new LinkedHashMap<>();
        theory.jvm().forEach((name, instance) -> copy.put(name, instance.isRec()
                ? rec(mutableMap(instance.asRec().jvm()), instance.tid(), instance.vid()) : instance));
        return rec(copy);
    }

    private static Obj declaration(final Obj theory) {
        return rec(mutableMap(uri(OBJ), str("ledgerwick"), uri(THEORY), theory), DECS_TID, null);
    }

    private static Set<Obj> instances(final fURI type) {
        return TheoryHelper.instances(T(type)).jvm().keySet();
    }

    /**
     * A TEST VM REMEMBERS THE CLAIMS ITS BOOTS ADMITTED (Marko, 2026-12-16), and a production one, whose memo is null, does
     * not: a claim equal to one admitted at its address is received without the tests it passed. Under a validator that refuses
     * every claim, the remembered claim is received again once the store forgot it, while an unequal claim is refused, as the
     * remembered one is where nothing is remembered.
     */
    @Test
    public void aTestVmRemembersTheClaimsItsBootsAdmitted() {
        final fURI ledger = f("/ledgerwick/ledger").addQ(DECQ);
        final Obj claim = rec(mutableMap(uri(OBJ), str("ledgerwick")), DECS_TID, null);
        final Map<fURI, Obj> admitted = QCollection.ADMITTED;
        final Function<Rec, Obj> validate = QCollection.VALIDATE;
        assertNotNull(admitted, "a test VM remembers the claims its boots admit");
        try {
            assertFalse(Machine.write(ledger, claim).isFail(), "the claim is admitted");
            Machine.write(ledger, noobj());
            QCollection.VALIDATE = declaration -> fail(MTronException.of("this validator refuses every claim"));
            assertFalse(Machine.write(ledger, claim).isFail(), "the remembered claim is received without the tests it passed");
            assertEquals(claim, Machine.read(ledger), "and the store holds it");
            Machine.write(ledger, noobj());
            assertTrue(Machine.write(ledger, rec(mutableMap(uri(OBJ), str("quillon")), DECS_TID, null)).isFail(),
                    "an unequal claim is tested");
            QCollection.ADMITTED = null;
            assertTrue(Machine.write(ledger, claim).isFail(), "where nothing is remembered, every claim is tested");
        } finally {
            QCollection.VALIDATE = validate;
            QCollection.ADMITTED = admitted;
            Machine.write(ledger, noobj());
        }
    }

    @Test
    public void aTypesAlgebraDeclaredAtRuntimeIsReadAtOnce() {
        final fURI vellum = f("/ledgerwick/vellum");
        final Obj intTheory = theoryOf(INT_TID);
        final Obj boolTheory = theoryOf(BOOL_TID);
        assertNotEquals(intTheory.asRec().jvm().keySet(), boolTheory.asRec().jvm().keySet(), "the two algebras differ");
        try {
            Machine.write(vellum.addQ(DECQ), declaration(intTheory));
            assertEquals(intTheory.asRec().jvm().keySet(), instances(vellum), "a declared algebra is read (and memoized)");
            // an override is declared noobj first
            Machine.write(vellum.addQ(DECQ), noobj());
            Machine.write(vellum.addQ(DECQ), declaration(boolTheory));
            assertEquals(boolTheory.asRec().jvm().keySet(), instances(vellum), "the re-declaration is read, not the memo");
        } finally {
            Machine.write(vellum.addQ(DECQ), noobj());
        }
        assertEquals(intTheory.asRec().jvm().keySet(), instances(INT_TID), "int's own algebra is untouched");
    }

    /**
     * A TYPE THAT DECLARES NOTHING HAS THE ALGEBRA ON ITS PATH (Marko, 2026-12-02): its {@code ?decq} answers the first
     * declaration on its path to the root, unchanged (its obj names the declarer), past a predicate as instruction
     * admission traversals past one. The memo follows a re-declaration anywhere on the path, a read written back stores
     * nothing, and a declaration of the type's own is met first. With nothing declared on the way, the base type answers.
     */
    @Test
    public void aTypeThatDeclaresNothingReadsTheFirstDeclarationOnItsPath() {
        final fURI parchment = f("/ledgerwick/parchment");
        final fURI folio = parchment.extend("folio");
        final fURI quire = folio.extend("quire");
        TypeBuilder.build().tid(INT_TID).vid(parchment).create();
        TypeBuilder.build().tid(parchment).vid(folio).create();
        TypeBuilder.build().tid(folio).vid(quire).predicate(is_(gte_(jnt(0))).tryToInst()).create();
        PendingWrites.drainUnder(f("/ledgerwick"));
        final Obj intTheory = theoryOf(INT_TID);
        final Obj boolTheory = theoryOf(BOOL_TID);
        try {
            Machine.write(parchment.addQ(DECQ), rec(mutableMap(uri(OBJ), T(parchment), uri(THEORY), intTheory), DECS_TID, null));
            final Obj declared = Machine.read(parchment.addQ(DECQ));
            assertEquals(declared, Machine.read(folio.addQ(DECQ)), "the folio reads its parent's declaration, unchanged");
            assertEquals(declared, Machine.read(quire.addQ(DECQ)), "and the quire its grandparent's, past its own predicate");
            assertEquals(intTheory.asRec().jvm().keySet(), instances(quire), "the algebra read (and memoized) is the parchment's");
            Machine.write(parchment.addQ(DECQ), noobj());
            Machine.write(parchment.addQ(DECQ), rec(mutableMap(uri(OBJ), T(parchment), uri(THEORY), boolTheory), DECS_TID, null));
            assertEquals(boolTheory.asRec().jvm().keySet(), instances(quire), "a re-declaration on the path reaches the memo");
            // the folio's read written back declares nothing: the folio still follows the parchment
            Machine.write(folio.addQ(DECQ), Machine.read(folio.addQ(DECQ)));
            Machine.write(parchment.addQ(DECQ), noobj());
            Machine.write(parchment.addQ(DECQ), declared);
            assertEquals(intTheory.asRec().jvm().keySet(), instances(folio), "a read written back stored no copy to shadow the parchment");
            // ... but a declaration that differs from the inherited one is received, whatever type its obj names
            Machine.write(folio.addQ(DECQ), rec(mutableMap(uri(OBJ), T(parchment), uri(THEORY), boolTheory), DECS_TID, null));
            assertEquals(boolTheory.asRec().jvm().keySet(), instances(folio), "a declaration that is not the inherited one is stored");
            Machine.write(folio.addQ(DECQ), noobj());
            // clearing a declaration withdraws only the declaration: the type it was beside is still there to read
            assertTrue(Machine.read(folio).isType(), "clearing folio's ?decq leaves folio itself, got " + Machine.read(folio));
            assertEquals(intTheory.asRec().jvm().keySet(), instances(quire), "the quire's memo holds the parchment's, inherited");
            Machine.write(folio.addQ(DECQ), rec(mutableMap(uri(OBJ), T(folio), uri(THEORY), boolTheory), DECS_TID, null));
            assertEquals(Machine.read(folio.addQ(DECQ)), Machine.read(quire.addQ(DECQ)), "the quire's path meets the folio's own first");
            assertEquals(boolTheory.asRec().jvm().keySet(), instances(quire), "and the folio's write dropped the quire's inherited memo");
        } finally {
            Machine.write(folio.addQ(DECQ), noobj());
            Machine.write(parchment.addQ(DECQ), noobj());
        }
        assertEquals(Machine.read(INT_TID.addQ(DECQ)), Machine.read(quire.addQ(DECQ)), "with nothing declared on the way, int answers");
    }

    /**
     * THE WALK ENDS: a type refining the root reads no declaration (never the root's own address, a wildcard: its ?decq
     * read falls through to the type itself, as an undeclared read of a type does), and two types refining each other
     * end the traversal at the cycle, where each step of it is a read that would never return. Two ONE-OFF types refining each
     * other end it too: their own ?decq reads answer their bindings, so only QCollection.declaration's own guard meets
     * that cycle, and without it the traversal recurses until the stack dies.
     */
    @Test
    public void theTraversalEndsAtTheRootAndAtACycle() {
        final fURI loose = f("/ledgerwick/loose");
        final fURI yin = f("/ledgerwick/yin");
        final fURI yang = f("/ledgerwick/yang");
        TypeBuilder.build().tid(ALL).vid(loose).create();
        TypeBuilder.build().tid(yin).vid(yang).create();
        TypeBuilder.build().tid(yang).vid(yin).create();
        PendingWrites.drainUnder(f("/ledgerwick"));
        assertTrue(T(yin).pathIncludes(T(yang)) && T(yang).pathIncludes(T(yin)), "yin and yang refine each other");
        final Obj rooted = Machine.read(loose.addQ(DECQ));
        assertFalse(rooted.stream().anyMatch(Obj::isRec), "a type refining the root reads no declaration (never the root's wildcard), got " + rooted);
        assertTrue(instances(loose).isEmpty(), "so it models no algebra");
        for (final fURI side : List.of(yang, yin)) {
            final Obj cycled = Machine.read(side.addQ(DECQ));
            assertFalse(cycled.stream().anyMatch(Obj::isRec), "a cycle on the path ends the traversal, from either side, got " + cycled);
            assertTrue(instances(side).isEmpty(), "and neither side models an algebra");
        }
        // dusk refines real, dawn refines dusk, and dusk, cleared, is bound again to refine dawn: a cycle in this frame
        ObjmtronSerializer.parse("real::T@dusk").apply();
        ObjmtronSerializer.parse("dusk::T@dawn").apply();
        Machine.write(f("dusk"), noobj());
        ObjmtronSerializer.parse("dawn::T@dusk").apply();
        assertTrue(T(f("dusk")).pathIncludes(T(f("dawn"))), "dusk refines dawn");
        assertTrue(T(f("dawn")).pathIncludes(T(f("dusk"))), "and dawn refines dusk");
        for (final fURI side : List.of(f("dusk"), f("dawn")))
            assertTrue(instances(side).isEmpty(), "a cycle of one-off types ends the traversal, from either side");
    }

    @Test
    public void aDerivationWrittenAtRuntimeReachesTheRewriteList() {
        // written straight to ?decq, so no builder stages it: only the write hook can tell the snapshot. Its rhs names
        // instructions no chain contains, so the rule is inert for every other test.
        final fURI address = Inst.Helper.operationTid(MOD_INST_TID.dom(INT_TID).rng(INT_TID));
        final Code lhs = code(ObjmtronSerializer.<Call>parse("mod(#::T@b)"));
        final Code rhs = ObjmtronSerializer.parse("thornwhistle(#::T@b).quillfeather()");
        final Obj original = Machine.read(address.addQ(DECQ));
        final Map<Obj, Obj> claim = original.isRec() ? mutableMap(original.asRec().jvm()) : mutableMap(uri(OBJ), str("mod"));
        claim.put(uri(DERIVATION), rec(mutableMap(uri(LHS), lhs, uri(RHS), rhs)));
        assertFalse(Law.Helper.derivations().values().stream().anyMatch(d -> d.atDirect(uri(RHS)).toString().equals(rhs.toString())),
                "the snapshot is taken, and holds no such equation yet");
        try {
            Machine.write(address.addQ(DECQ), noobj());
            Machine.write(address.addQ(DECQ), rec(claim, DECS_TID, null));
            assertTrue(Law.Helper.derivations().values().stream().anyMatch(d -> d.atDirect(uri(RHS)).toString().equals(rhs.toString())),
                    "a derivation written at runtime feeds the rewrite list, got " + Law.Helper.derivations());
        } finally {
            Machine.write(address.addQ(DECQ), noobj());
            if (original.isRec())
                Machine.write(address.addQ(DECQ), original);
        }
    }

    @Test
    public void eachMachineReadsItsOwnRelativeTypesAlgebra() throws Exception {
        // two threads, each in a scratch machine of its own: the first declares a relative `vellum` and reads it, the
        // second declares nothing for its own `vellum`, so it must read no algebra, never the first one's
        final fURI vellum = f("vellum");
        final Obj intTheory = theoryOf(INT_TID);
        final AtomicReference<Set<Obj>> first = new AtomicReference<>();
        final AtomicReference<Set<Obj>> second = new AtomicReference<>();
        final Thread declaring = new Thread(() -> {
            Machine.current().push(f("~::ledger_first::"));
            try {
                Machine.write(vellum.addQ(DECQ), declaration(intTheory));
                first.set(instances(vellum));
            } finally {
                Machine.current().pop();
            }
        });
        declaring.start();
        declaring.join();
        final Thread reading = new Thread(() -> {
            Machine.current().push(f("~::ledger_second::"));
            try {
                second.set(instances(vellum));
            } finally {
                Machine.current().pop();
            }
        });
        reading.start();
        reading.join();
        assertEquals(intTheory.asRec().jvm().keySet(), first.get(), "the declaring machine reads its algebra");
        assertEquals(Set.of(), second.get(), "the other machine's `vellum` declares no algebra");
        assertEquals(intTheory.asRec().jvm().keySet(), instances(INT_TID), "int's own algebra is untouched");
    }

    /**
     * THE MEMO DECISION IS MADE FROM WHAT THE READ OBSERVED. {@link TheoryHelper#memoizable(Rec, boolean)} is a pure
     * function of the block a law read produced and whether the type's own space answered it, so the rule is stated
     * here rather than through a boot/close integration test (which would have to tear the shared VM down inside a
     * test method). A non-empty block is always safe to memoize. An empty one is safe only when a {@code ?decq} rec
     * actually came back; a BLIND read — the owning space was not reachable, or held no declaration yet — must
     * answer its caller and never enter the memo, because {@code TheoryHelper}'s memo is static and only a boot
     * clears it ({@code BootLoader.resetMemos}), so memoizing it would answer "this type declares no algebra" for the
     * rest of that boot. Each row: the block the read produced % how the read went % whether it is memoizable.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "empty     % blind                   % false",
            "empty     % settled, space answered % true",
            "non-empty % blind                   % true",
    }, delimiter = '%')
    public void testTypeLawsAreMemoizedOnlyFromAnObservedAnswer(final String block, final String read, final boolean memoized) {
        final Rec laws = block.equals("empty") ? rec0() : rec(uri(mInstSet.RING_FORM), uri(mInstSet.RING_THEORY_TID));
        final boolean spaceAnswered = read.equals("settled, space answered");
        assertEquals(memoized, TheoryHelper.memoizable(laws, spaceAnswered),
                "the memo decision for a " + block + " block from a " + read + " read");
    }
}
