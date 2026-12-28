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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Theory resolution — reading a type's declared algebraic structures (the theory instances under
 * {@code object.theory}) in a theory-generic way, instead of hard-coding one type's names.
 *
 * <p>A type's law block is a rec of <em>named theory instances</em> (e.g. {@code ring}, {@code add_group},
 * {@code field}, {@code boolean}), each an instance of a theory type ({@code ring_theory :: T},
 * {@code group_theory :: T}, …) with its operations named by <em>role</em> ({@code add}, {@code mul},
 * {@code op}, {@code zero}, {@code one}, {@code inv}, …). These helpers navigate that two-level structure:</p>
 *
 * <pre>
 *   type  →  law  →  instance(name)  →  role(role)  →  inst | value
 * </pre>
 *
 * <p>PHASING OUT (Marko, 2026-12-02: "TheoryHelper should slowly go away. We should just read decq directly"). Its
 * methods delegate to the declaration a type reads ({@link QCollection#declaration}, a {@code ?decq} read), and new code
 * reads that directly; the callers move off this class as the codebase is refactored.</p>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class TheoryHelper extends MRec {

    public TheoryHelper(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    public static TheoryHelper from(final Rec rec) {
        return rec instanceof TheoryHelper ? (TheoryHelper) rec : new TheoryHelper(rec.jvm(), rec.tid(), rec.vid());
    }

    /**
     * The rec of a theory instance from a type's law block, keyed by its theory form ({@code mInstSet.RING_FORM},
     * {@code mInstSet.POSET_FORM}, …) — the empty rec when the type models it not.
     */
    public static Rec instance(final Type type, final fURI form) {
        return instances(type).at(form).orElse(rec0());
    }

    /**
     * The inst of a role (an {@code op}, {@code add}, {@code mul}, …) — falling back to the generic {@code op} —
     * noobj when the type models it not.
     */
    public static Inst inst(final Type type, final fURI form, final String role) {
        final Obj obj = instance(type, form).at(f(role));
        if (!obj.isNoObj())
            return obj.asInst();
        if (role.equals(OP))
            return noobj().asInst();
        final Obj op = instance(type, form).at(f(OP));
        return op.isNoObj() ? noobj().asInst() : op.asInst();
    }

    /**
     * A THEORY'S OWN DATA — what its type states beside its roles (Marko, 2026-11-08): its law battery ({@code law})
     * and its rules ({@code rewrite}). They are the theory's, never an instance's, so its type holds them under optional
     * keys no instance carries, and they are read off the registered type. noobj when the theory states none.
     */
    public static Obj stated(final fURI theory, final String key) {
        return stated(T(theory), key);
    }

    private static Obj stated(final Type type, final String key) {
        final Obj structure = type.isPredicateObj();
        return null == structure || !structure.isRec() ? noobj() : structure.asRec().jvm().entrySet().stream()
                .filter(entry -> entry.getKey().isUri() && key.equals(entry.getKey().uriValue().toString()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(noobj());
    }

    /** Concrete declarations in refinement order. The slots on theory::T describe their structure. */
    public static List<Obj> declarations(final fURI theory, final String key) {
        final List<Obj> values = new ArrayList<>();
        final Set<fURI> seen = new HashSet<>();
        Type type = T(theory);
        while (type.hasVID() && !type.isBaseType() && !mInstSet.THEORY_TID.equals(type.vid().basePath())
                && seen.add(type.vid().basePath())) {
            final Obj value = stated(type, key);
            if (!value.isNoObj()) values.add(value);
            type = type.parentType();
        }
        return values.reversed();
    }

    /** A refinement can add motifs under an inherited law as well as introduce a law. */
    public static Rec rules(final fURI theory) {
        final Map<Obj, List<Obj>> motifs = new LinkedHashMap<>();
        for (final Obj rules : declarations(theory, RULE))
            rules.asRec().jvm().forEach((law, list) ->
                    motifs.computeIfAbsent(law, ignored -> new ArrayList<>()).addAll(list.lstValue()));
        final Map<Obj, Obj> result = new LinkedHashMap<>();
        motifs.forEach((law, list) -> result.put(law, lst(list)));
        return rec(result);
    }

    /**
     * The named theory instances of a type — the {@code object::T.theory} rec, keyed by the user's name for
     * each instance (e.g. {@code ring}, {@code add_group}, {@code boolean}). Empty when the type models no
     * algebraic structure. This is the enumeration a law-driven rewrite traversals.
     */
    public static Algebra instances(final Type type) {
        // THE DECLARED ALGEBRA, READ LEANLY: the theory facet of the declaration the type reads (QCollection.declaration:
        // its own ?decq, or for a one-off type its frame declared nothing for, its nearest addressed ancestor's), not the
        // categorical lift (an object::T with its lazy incidence) that only the category instset builds. A type whose
        // path declares nothing answers the empty algebra — never a fail, so a law query declines rather than crashing.
        final fURI key = null == type.vid() ? null : type.vid().basePath();
        final Memo cached = null == key ? null : ALGEBRAS.get(key);
        if (null != cached)
            return cached.algebra();
        final long written = WRITES.get();
        final Obj declared = QCollection.declaration(type);
        final boolean spaceAnswered = declared.isRec();
        final Obj theory = spaceAnswered ? declared.asRec().atDirect(uri(THEORY)) : noobj();
        final Algebra algebra = theory.isRec() ? Algebra.of(theory.asRec()) : Algebra.empty();
        // a relative vid names a machine's own type (two machines may each declare an `a`), so only an absolute one is
        // memoized; and a read a declaration write overlapped is not, or it could restore what that write evicted
        if (null != key && memoizable(algebra, spaceAnswered) && key.isAbsolute() && written == WRITES.get()) {
            // a declaration whose obj does not name this type may be an ancestor's: a type that declares nothing reads the
            // first declaration on its path (QCollection.decQ), so a declaration arrival anywhere on it must drop this one
            final Obj declarer = declared.asRec().atDirect(uri(OBJ));
            final Memo memo = new Memo(algebra,
                    !declarer.isType() || null == declarer.asType().vid() || !key.equals(declarer.asType().vid().basePath()));
            ALGEBRAS.putIfAbsent(key, memo);
            // a declaration that was received between the check and the put evicted before the put: take the put back
            if (written != WRITES.get())
                ALGEBRAS.remove(key, memo);
        }
        return algebra;
    }

    /**
     * THE ALGEBRA MEMO, keyed by the type's VID base path (two refinements of one base share a tid, so a tid key would
     * answer one's algebra for the other). Kept current by the {@code ?decq} write hook ({@link #evict}): a declaration
     * drops its type's entry, and every entry a type inherited, before the write returns.
     */
    private static final Map<fURI, Memo> ALGEBRAS = new ConcurrentHashMap<>();

    /**
     * A memoized algebra, and whether the type took it from an ancestor's declaration: a declaration's write cannot tell
     * whose path it lies on, so every write drops the inherited ones, and each reads its path again.
     */
    private record Memo(Algebra algebra, boolean inherited) {
    }

    /**
     * The count of declarations written, so a read that one overlapped does not memoize.
     */
    private static final AtomicLong WRITES = new AtomicLong();

    /**
     * A {@code ?decq} DECLARATION WRITTEN TO {@code address} ({@code QCollection.EVICT}): its type's memoized algebra
     * is dropped, so is every algebra a type inherited (the declaration may lie on its path), and a read already in
     * flight will not memoize what it saw before.
     */
    public static void evict(final fURI address) {
        WRITES.incrementAndGet();
        ALGEBRAS.remove(address.basePath());
        ALGEBRAS.values().removeIf(Memo::inherited);
    }

    /**
     * A BOOT IS A FRESH WORLD — the memoized algebras hold role pointers into the spaces of the boot that read them, so a
     * second VM in the same JVM must not answer them ({@code BootLoader.resetMemos}, before any set mounts).
     */
    public static void reset() {
        ALGEBRAS.clear();
    }

    /**
     * WHETHER AN ANSWER MAY BE MEMOIZED — a pure function of what the read OBSERVED: a non-empty algebra always; an empty
     * one only when the type's space answered with a declaration ("declares nothing" is then a fact). A BLIND read — no
     * space reachable, or no declaration yet — is a fact about the machine asking, and memoizing it would answer "this
     * type declares no algebra" for the rest of the JVM's life.
     */
    public static boolean memoizable(final Rec laws, final boolean spaceAnswered) {
        return !laws.jvm().isEmpty() || spaceAnswered;
    }

    /**
     * The op address of a type's declared additive structure — the additive operation: the first theory
     * instance of {@code object[T].theory} that carries an additive role — the {@code add} role of a ring/field/rig,
     * or the {@code op} role of an {@code add_*} monoid/group. The role is read with {@code atDirect} (no call
     * evaluation; {@code rec.has} reports false on law keys that still resolve, so the noobj answer is the
     * presence test), and the auto pointer is unwrapped with {@code getPointer} without resolving it. For the
     * code ring this answers the branch address, for the int ring the plus address; a type declaring no additive
     * structure answers null, which degrades the additive normalizers — and their liveness — to the identity.
     */
    public static fURI additiveOperation(final Type type) {
        fURI add = null;
        for (final Map.Entry<Obj, Obj> instance : instances(type).jvm().entrySet()) {
            if (!instance.getValue().isRec())
                continue;
            final Rec block = instance.getValue().asRec();
            final String name = instance.getKey().isUri() ? instance.getKey().uriValue().name() : null;
            if (null != name && name.startsWith("add_")) {
                final fURI op = roleAddress(block, OP);
                if (null != op)
                    return op;  // the additive group's n-ary op (branch) — the form the normalizers fold
            } else if (null == add)
                add = roleAddress(block, ADD);
        }
        return add;
    }

    /**
     * The op address a law block's role (or a declaration's {@code inverse}) binds, or null when the block or the role
     * is absent, or the role binds a literal: the value arrives as a uri or a {@code !*} auto pointer naming its target
     * in its own argument, so the address is read without resolving — the target may be an as-yet-unresolved
     * registration.
     */
    public static fURI roleAddress(final Rec block, final String role) {
        if (null == block)
            return null;
        final Obj holder = block.atDirect(uri(role));
        if (holder.isNoObj())
            return null;
        if (holder.isUri())
            return holder.uriValue();
        return Obj.Helper.getPointer(holder).orElse(null);
    }

    // ---- stable, algebra-specific conveniences (used by the shipped rewrites) -----------------------------------------

    /**
     * The inverse op of a type's additive group — instance {@code add_group}, role {@code inv}
     * ({@code neg} for int / real; the coefficient −1 unapply for code).
     */
    public static Inst invInst(final Type type) {
        final Obj obj = instance(type, mInstSet.ADD_GROUP_FORM).at(f(INV));
        return obj.isNoObj() ? noobj().asInst() : obj.asInst();
    }
}
