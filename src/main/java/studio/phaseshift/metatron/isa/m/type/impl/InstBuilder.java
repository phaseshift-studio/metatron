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

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection.Docs;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.TriFunction;
import studio.phaseshift.metatron.util.Tuple.Triplet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.q.QCollection.DECS_TID;
import static studio.phaseshift.metatron.furi.q.QCollection.DOCS_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * BUILD AN INSTRUCTION IN ONE CHAIN — the friendly API over {@code instC}. A single declaration states the
 * contract ({@code tid/dom/rng/argLst}), the implementation ({@code body}), its DOCS ({@code ?docq}) and its
 * process LAWS with its two relations — its INVERSE and its DERIVATION ({@code ?decq}) — instead of scattering
 * the four across an {@code instC} call, a documentation call and a separate {@code ?decq} write:
 *
 * <pre>{@code
 * InstBuilder.build().tid(PLUS_INST_TID, "addition")
 *         .dom(INT_TID, "the lhs integer")
 *         .rng(INT_TID, "the sum")
 *         .argLst(INT_TYPE, "the int to add")
 *         .body((lhs, inst) -> ...)
 *         .law(commutative, right_distributive, action, pure)
 *         .create();
 * }</pre>
 *
 * <p>DOCUMENTATION IS INLINE: the doc string is the second argument of the method it documents, exactly as it is
 * in {@link AbstractObjBuilder}. There is no {@code doc(...)} step and no separate documentation call, because a
 * doc kept apart from the declaration it describes drifts from it and is forgotten on the way in. The argument
 * docs are POSITIONAL — {@code argLst(int::T, "the addend", int::T, "the augend")} is legal and keeps both strings
 * in the order the arguments were declared — because an instruction's arguments are a sequence, not a set, and
 * two arguments of the same type are two distinct positions.
 *
 * <p>NOTHING IS WRITTEN HERE. An instruction is built while its instruction set is still initializing, before the
 * space that would receive it exists, so {@link #create()} composes the value and QUEUES the writes — the object at
 * its contract address, its docs at {@code ?docq}, its declaration at {@code ?decq} — in the retained staging log
 * ({@link PendingWrites}). The set that owns the address publishes the object when it mounts, and a declaration is
 * published on first read (the q-proc's lazy hook), so it is answerable the moment the instruction is created and
 * stays answerable after a re-mount. The ONE thing kept here is the declared FORM index: an operation's form
 * ({@link #DECLARED_FORMS}) and the form a contract states ({@link #CONTRACT_FORMS}), keyed by the operation's address
 * and, for a contract, its dom and rng types with their coefficients aside, rather than the full n-tid, because a
 * rewrite reads the form off an instruction whose tid has been RETYPED to its declared contract, and the staging log —
 * which is keyed by that full n-tid — would miss exactly the reads that matter.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class InstBuilder extends AbstractObjBuilder<InstBuilder, Inst> {

    /**
     * THE DECLARED FORMS, IN MEMORY, keyed by the OPERATION's base path. A form is a fact about the operation, not
     * about one registration: every dom/rng specialization of {@code as} is the same typer, and a rewrite reads a
     * form off an instruction whose tid has been RETYPED to its declared contract, so a map keyed by the full n-tid
     * would miss exactly the reads that matter. {@link #create()} stages the facet beside the instruction in
     * {@code ?decq}, as it does the laws, inverse and derivation.
     */
    private static final Map<fURI, Inst.Form> DECLARED_FORMS = new ConcurrentHashMap<>();

    /**
     * THE FORM ONE CONTRACT DECLARES (Marko, 2026-12-18: "you can hardcode the form on the InstBuilder"): an operation
     * may take another form on another carrier, as plus is a mapper on an int or a rec and a gather on a rel, whose sum
     * is its bag of rels, so it takes its stream whole. So a form a builder declares is kept for its contract too, keyed by the operation and its
     * dom and rng types with their coefficients aside ({@link #contract}), as a rewrite reads it off a tid retyped to that
     * contract whatever count the call states. It answers before the operation's form, except for an operation
     * declared as a whole ({@link #declareForm}, the typers).
     */
    private static final Map<fURI, Inst.Form> CONTRACT_FORMS = new ConcurrentHashMap<>();

    /**
     * the operations whose form is declared as a whole ({@link #declareForm}): every contract of theirs answers it
     */
    private static final Set<fURI> WHOLE_FORMS = ConcurrentHashMap.newKeySet();

    /**
     * the operations whose form one contract's builder stated: a contract that states another form after it keeps that
     * form for itself alone, so int's plus, a mapper, stays plus's form, and rel's sum is a gather apart
     */
    private static final Set<fURI> STATED_FORMS = ConcurrentHashMap.newKeySet();

    /**
     * the contracts that state a one-obj-at-a-time form over a dom that admits any count ({@link #takesEachWhole}), keyed
     * as {@link #CONTRACT_FORMS} keys them
     */
    private static final Set<fURI> EACH_WHOLE = ConcurrentHashMap.newKeySet();

    /**
     * {@link #takesEachWhole}'s answer per call tid: the processor asks it of every monad a gather-structured call meets
     * ({@code Inst.isGather}), so it is read once, forgotten when a contract registers, and bounded
     */
    private static final Map<fURI, Boolean> EACH_WHOLE_READS = new ConcurrentHashMap<>();

    private static final int EACH_WHOLE_READS_MAX = 4096;

    /**
     * FORGET EVERY DECLARED FORM — the build-time index of the forms an {@code ?decq} claim states. Part of
     * {@code BootLoader.resetCaches()}: a form is a property of the declaration in THIS JVM, not a fact to carry
     * across a reset (the declarations themselves live in the retained log / the store).
     */
    public static void reset() {
        DECLARED_FORMS.clear();
        CONTRACT_FORMS.clear();
        WHOLE_FORMS.clear();
        STATED_FORMS.clear();
        EACH_WHOLE.clear();
        EACH_WHOLE_READS.clear();
    }

    private fURI dom;
    private fURI rng;
    private Poly<?, ?> args = lst();
    private BiFunction<Obj, Inst, Obj> body;
    private String domDesc;
    private String rngDesc;
    private final List<String> argDocList = new ArrayList<>();

    /**
     * THE ARGUMENT DOCS KEYED BY THE ARGUMENT'S OWN KEY — the form a {@code rec(...)} argument list needs, where a
     * position is not the identity.
     */
    private final Map<Obj, String> keyedArgDocs = new LinkedHashMap<>();
    private Obj seed;
    private Inst.Form form;
    private Algebra algebra;
    private fURI converse;
    private TriFunction<Triplet<Poly, Inst.f, Obj>, fURI, fURI, Inst> constructor;
    private boolean blocking = false;
    private boolean appliesArgumentElements;
    private Function<Inst, List<Obj>> appliedCodes;

    private InstBuilder() {
    }

    public static InstBuilder build() {
        return new InstBuilder();
    }

    /** Declares the theory instances of this instruction at its contract's {@code ?decq}. */
    public InstBuilder algebra(final Algebra algebra) {
        this.algebra = algebra;
        return this;
    }

    /**
     * Add a CHECKED worked example — the example text in mtron, the expected result (mtron text), and a
     * description of what is happening. ExamplesTest evaluates the expected text and compares it to the example
     * text's result; an example whose expected is null documents but is not checked. Only an instruction builder
     * states checked examples: a type builder's docq keeps the bare example text, so the triple stays off its
     * chain rather than being silently dropped there.
     */
    public InstBuilder example(final String expr, final String expected, final String desc) {
        this.examples.add(new Example(expr, expected, desc));
        return this;
    }

    /**
     * The domain — the type of the lhs the instruction is applied to — with the doc string for that domain inline.
     */
    public InstBuilder dom(final fURI dom, final String desc) {
        this.domDesc = desc;
        return this.dom(dom);
    }

    public InstBuilder dom(final fURI dom) {
        this.dom = dom;
        return this;
    }

    public InstBuilder blocking() {
        this.blocking = true;
        return this;
    }

    /**
     * The range — the type of the value the instruction answers — with the doc string for that range inline.
     */
    public InstBuilder rng(final fURI rng, final String desc) {
        this.rngDesc = desc;
        return this.rng(rng);
    }

    public InstBuilder rng(final fURI rng) {
        this.rng = rng;
        return this;
    }

    /**
     * The declared arguments with their docs inline, one doc per POSITION — so two arguments of the same type are
     * two documented positions rather than one collapsed key.
     */
    /**
     * THE ARGUMENT DOCS KEYED BY THE ARGUMENT'S OWN KEY — the form a {@code rec(...)} argument list needs, where a
     * position is not the identity (an {@code apply(lhs, args)} contract documents {@code lhs} and {@code args},
     * not "arg 0"). Merges into the doc rec's {@code args} slot beside any positional docs.
     */
    public InstBuilder argDocs(final Map<Obj, String> docs) {
        if (null != docs)
            this.keyedArgDocs.putAll(docs);
        return this;
    }

    public InstBuilder argLst(final Obj arg0, final String arg0Desc) {
        this.argDocList.add(arg0Desc);
        return this.argLst(arg0);
    }

    public InstBuilder argLst(final Obj arg0, final String arg0Desc, final Obj arg1, final String arg1Desc) {
        this.argDocList.add(arg0Desc);
        this.argDocList.add(arg1Desc);
        return this.argLst(arg0, arg1);
    }

    public InstBuilder argLst(final Obj arg0, final String arg0Desc, final Obj arg1, final String arg1Desc,
                              final Obj arg2, final String arg2Desc) {
        this.argDocList.add(arg0Desc);
        this.argDocList.add(arg1Desc);
        this.argDocList.add(arg2Desc);
        return this.argLst(arg0, arg1, arg2);
    }

    public InstBuilder argLst(final Obj arg0, final String arg0Desc, final Obj arg1, final String arg1Desc,
                              final Obj arg2, final String arg2Desc, final Obj arg3, final String arg3Desc) {
        this.argDocList.add(arg0Desc);
        this.argDocList.add(arg1Desc);
        this.argDocList.add(arg2Desc);
        this.argDocList.add(arg3Desc);
        return this.argLst(arg0, arg1, arg2, arg3);
    }

    public InstBuilder argLst(final Obj... argTypes) {
        this.args = lst(argTypes);
        return this;
    }

    public InstBuilder args(final Poly<?, ?> args) {
        this.args = args;
        return this;
    }

    /**
     * the fold's identity ({@code sum}'s 0, {@code prod}'s 1) — passed through as the inst's seed.
     */
    public InstBuilder seed(final Obj seed) {
        this.seed = seed;
        return this;
    }

    public InstBuilder body(final BiFunction<Obj, Inst, Obj> body) {
        this.body = body;
        return this;
    }

    /**
     * THE CLASS THE INSTRUCTION IS MINTED AS, when its body lives on a class rather than in a lambda
     * ({@link BranchInst}): the constructor takes the inst's own triplet -- args, f(), seed -- exactly as
     * {@link MInst#instC} builds it. A call bound from the definition is a clone of it ({@code args(...)},
     * {@code f(...)}), so every bound call is that class too.
     */
    public InstBuilder inst(final TriFunction<Triplet<Poly, Inst.f, Obj>, fURI, fURI, Inst> constructor) {
        this.constructor = constructor;
        return this;
    }

    /**
     * Declare the instruction's {@link Inst.Form FORM} — a facet an n-tid coefficient structure cannot derive, stated for
     * this contract ({@link #CONTRACT_FORMS}), and for its operation unless another contract stated another first:
     * rel's sum is a gather, where int's and rec's plus state mapper (Marko, 2026-12-18). The typer is the form
     * declared for a whole operation ({@link #declareForm}): an instruction whose subject is the OBJECT'S TYPE/IDENTITY
     * rather than its value ({@code as}, {@code ::}, {@code type()}, {@code vid()}, {@code tid()}). Such an instruction is
     * opaque to a wrapper's {@code {self} ∪ components} fan-out — {@code as} decides what the value IS, so it
     * cannot be distributed over the old basis — and the rewriter neither floats it across a coefficient change nor
     * merges two of them ({@link Inst.Form#isFloatable()} and {@link Inst.Form#isBlocked()} are both false).
     * Queued with the other declaration facets at {@code ?decq}.
     */
    public InstBuilder form(final Inst.Form form) {
        this.form = form;
        return this;
    }

    /**
     * shorthand for {@code form(Inst.Form.typer)} — the declared facet of an instruction that retypes the one obj.
     */
    public InstBuilder typer() {
        return this.form(Inst.Form.typer);
    }

    /** Declare that the body applies the elements of its single list or relation argument to the lhs. */
    public InstBuilder appliesArgumentElements() {
        this.appliesArgumentElements = true;
        return this;
    }

    /**
     * Declare the codes the body applies to the lhs of a call, as a branch applies its members, a repeat its code and a
     * template its slots: a call that states no domain takes the grain they admit ({@link Inst.Helper#grainOf}).
     */
    public InstBuilder appliedCodes(final Function<Inst, List<Obj>> appliedCodes) {
        this.appliedCodes = appliedCodes;
        return this;
    }

    /**
     * Declare the instruction's CONVERSE (Marko, 2026-11-13): the relation it states, run backward -- its dom and rng
     * flipped, the same arguments. plus(2) backward is minus(2), out() backward is in(). A negative span runs it
     * ({-1}plus(2) is minus(2)). It is no INVERSE: an inverse is a one-way retraction the rewriter cancels
     * ({@code f·g = ε}); a converse is the whole backward relation, which never cancels ({@code out().in()} is not
     * {@code ε}). The two meet on a bijection, where each names the other. Queued with the other facets at {@code ?decq}.
     */
    public InstBuilder converse(final fURI converse) {
        this.converse = converse;
        return this;
    }

    /**
     * Declare an ALREADY-REGISTERED operation's form by its base path — the call a registration site makes when its
     * instructions are built by {@code instC(...)} rather than through this builder (which is how the obj/inst area
     * registers {@code as}, {@code type()}, {@code vid()} and {@code tid()}). The declaration is per OPERATION, so
     * every dom/rng specialization of it is covered and a RETAINED instruction still answers {@link Inst.Form#of}
     * after a rewrite retypes its tid.
     */
    public static void declareForm(final Inst.Form form, final fURI... opTids) {
        for (final fURI opTid : opTids)
            if (null != opTid && null != opTid.basePath()) {
                DECLARED_FORMS.put(opTid.basePath(), form);
                WHOLE_FORMS.add(opTid.basePath());
            }
    }

    /**
     * The form a contract or its operation DECLARED, or null when it left its form to the n-tid structure — the hash read
     * {@link Inst.Form#of} makes before it falls back to the structural derivations: the contract's own form first, for
     * a tid that names its dom, then its operation's, and an operation declared as a whole only its own.
     */
    public static Inst.Form declaredForm(final fURI instTid) {
        if (null == instTid)
            return null;
        final Inst.Form contract = instTid.hasDom() && !WHOLE_FORMS.contains(instTid.basePath())
                ? CONTRACT_FORMS.get(contract(instTid)) : null;
        return null != contract ? contract : DECLARED_FORMS.get(instTid.basePath());
    }

    /**
     * WHETHER A CONTRACT TAKES EACH OBJ WHOLE (Marko, 2026-12-18): it states a one-obj-at-a-time form over a dom that
     * admits any count, so the processor hands its body each obj with its count, and no barrier gathers the stream for
     * it. rec's sum is one: a rec is one rec, its coefficient its monomials' ({2}[a=>b] + [c=>d] is [a=>{2}b,c=>d]),
     * never copies of the sum and never the stream whole
     */
    public static boolean takesEachWhole(final fURI instTid) {
        if (null == instTid || !instTid.hasDom())
            return false;
        final Boolean read = EACH_WHOLE_READS.get(instTid);
        if (null != read)
            return read;
        final boolean each = EACH_WHOLE.contains(contract(instTid));
        if (EACH_WHOLE_READS.size() >= EACH_WHOLE_READS_MAX)
            EACH_WHOLE_READS.clear();
        EACH_WHOLE_READS.put(instTid, each);
        return each;
    }

    /**
     * WHETHER A CONTRACT TAKES ITS LHS WHOLE (2026-12-18): it states its form over a dom that admits any count, a gather
     * that takes the stream whole (rel's sum) or a mapper that takes each obj whole (rec's sum, {@link #takesEachWhole}).
     * Where an operation's definitions mix their grains, these are the lhs's own kind's ({@code Inst.resolve})
     */
    public static boolean takesWhole(final fURI instTid) {
        return null != instTid && instTid.hasDom() && null == instTid.dom().c().max()
                && !WHOLE_FORMS.contains(instTid.basePath()) && CONTRACT_FORMS.containsKey(contract(instTid));
    }

    /**
     * the address a contract's form is kept at ({@link #CONTRACT_FORMS}): the operation and its dom and rng types,
     * their coefficients aside, so a call that states its own count still finds the contract it is bound to
     */
    private static fURI contract(final fURI tid) {
        final fURI op = tid.hasDom() ? tid.basePath().dom(tid.dom().one()) : tid.basePath();
        return tid.hasRng() ? op.rng(tid.rng().one()) : op;
    }

    /**
     * Declare an ALREADY-BUILT instruction's {@link #converse CONVERSE} -- the call a registration site makes when its
     * instructions are built by {@code instC(...)} rather than through this builder (the graph's out/in/both), as
     * {@link #declareForm} is for a form. It answers the instruction, so it wraps the {@code instC(...)} it declares.
     */
    public static Inst declareConverse(final Inst inst, final fURI converse) {
        PendingWrites.write(PendingWrites.decq(Inst.Helper.operationTid(inst.tid())), claimRec(inst, List.of(), null, converse, null, null, null));
        return inst;
    }

    /**
     * The instruction — composed exactly as {@code instC} would compose it, then QUEUED: the object at its contract
     * address (the write the owning set indexes at mount), its docs at {@code ?docq} when the chain documented any
     * slot, and its claim at {@code ?decq} when it declared laws, an inverse, a derivation or a form. Nothing is
     * written to a space here: an instruction set builds its instructions during its own static initialization,
     * before a machine exists to write to.
     */
    @Override
    public Inst create() {
        if (null == this.tid)
            throw MTronException.of("tid must be set before creating an inst");
        final fURI composed = null == this.dom || null == this.rng ? this.tid : this.tid.dom(this.dom).rng(this.rng);
        // the declared ARGUMENT types complete the contract (A x B -> C) in the tid's `args` component — a no-op
        // unless MInst.ARGS_IN_TID says a tid is where the contract is carried
        final fURI keyed = MInst.keyed(composed, this.args);
        // A DECLARED ALIGN IS THE BINDER'S (Law.align): the contract's operands are taken into the lhs's type as they
        // are bound, so the body computes on them as they come
        final Inst.Alignment alignment = this.laws.contains(Law.align) ?
                Inst.Alignment.of(this.dom, this.rng, this.args, this.laws.contains(Law.poset)) : null;
        final Triplet<Poly, Inst.f, Obj> value = Triplet.with(this.args,
                                                              Inst.f.of(this.body, this.appliesArgumentElements, this.appliedCodes, alignment),
                                                              null == this.seed ? noobj() : this.seed);
        final Inst inst = null == this.constructor ? new MInst(value, keyed, null) : this.constructor.apply(value, keyed, null);
        PendingWrites.write(inst.tid(), inst);
        final Rec doc = this.docRec(inst);
        if (!doc.isEmpty())
            PendingWrites.write(PendingWrites.docq(inst.tid()), doc);
        // AND AT THE BARE ADDRESS: a reader asks `and()`, not `and()?rng=…&args=…`, and resolving that from
        // the doc q-proc must not require a value read (which would resolve the inst as a side effect).
        if (!inst.tid().basePath().equals(inst.tid()))
            PendingWrites.write(PendingWrites.docq(inst.tid().basePath()), doc);
        final Rec claim = claimRec(inst, List.copyOf(this.laws), this.inverse, this.converse, this.derivation, this.algebra, null == this.form ? Inst.Form.of(inst) : this.form);
        if (!claim.isEmpty())
            PendingWrites.write(PendingWrites.decq(Inst.Helper.operationTid(inst.tid())), claim);
        // a FORM is a declaration too: the contract's own when it states one, its operation's when no other contract
        // stated another first, and a contract that states none answers its operation's, as its structure derives it
        final fURI op = keyed.basePath();
        if (null != this.form) {
            CONTRACT_FORMS.put(contract(keyed), this.form);
            if (this.form.isFloatable() && null != this.dom && null == this.dom.c().max()) {
                EACH_WHOLE.add(contract(keyed));
                EACH_WHOLE_READS.clear();
            }
            if (!WHOLE_FORMS.contains(op) && STATED_FORMS.add(op))
                DECLARED_FORMS.put(op, this.form);
        } else if (!WHOLE_FORMS.contains(op))
            // never displacing one: a formless contract at a stated contract's dom and rng would read that form
            DECLARED_FORMS.putIfAbsent(op, Inst.Form.of(inst));
        if (this.blocking)
            Inst.Helper.BLOCKING_INST.add(this.tid.basePath());
        return inst;
    }

    /**
     * THE CLAIM REC — what an instruction declares beside itself, composed ONCE so the queued write and the drained
     * write cannot disagree: the process laws it obeys, the opposing edge it declares, the relation it runs backward,
     * its defining equation and the form it declared. A facet that was never declared is omitted rather than written
     * as a null or an empty list, so the rec carries exactly the claims the instruction made; a claim of nothing at
     * all is the empty rec.
     */
    private static Rec claimRec(final Inst inst, final List<Law> laws, final fURI inverse, final fURI converse,
                                final Rec derivation, final Algebra algebra, final Inst.Form form) {
        final Map<Obj, Obj> facets = new LinkedHashMap<>();
        if (null != laws && !laws.isEmpty())
            facets.put(uri(LAW), lst(laws.stream().map(l -> (Obj) uri(l.name())).toList()));
        if (null != inverse)
            facets.put(uri(INVERSE), uri(inverse));
        if (null != converse)
            facets.put(uri(CONVERSE), uri(converse));
        if (null != derivation)
            facets.put(uri(DERIVATION), derivation);
        if (null != form)
            facets.put(uri(FORM), uri(form.name()));
        if (null != algebra)
            facets.put(uri(THEORY), algebra);
        if (facets.isEmpty())
            return rec0();
        // the instruction the declaration is made about, exactly as docq's obj slot names it — so several contracts
        // that declare the SAME laws stay distinct, and a reader can tell which obj a declaration belongs to
        facets.put(uri(OBJ), inst);
        return rec(facets, DECS_TID, null);
    }

    /**
     * THE DOC REC — what the chain documented, in the one structure {@code ?docq} stores: the obj the docs describe, the
     * {@code desc}/{@code dom}/{@code rng} prose, the POSITIONAL argument docs and the worked examples. A slot the
     * chain never stated falls back to the contract it describes (the dom and rng addresses) and is otherwise
     * {@code noobj}; an undocumented chain answers the empty rec, which is what tells {@link #create()} that there
     * is no doc write to queue.
     */
    private Rec docRec(final Inst inst) {
        final String domDoc = null == this.domDesc ? (null == this.dom ? null : this.dom.toString()) : this.domDesc;
        final String rngDoc = null == this.rngDesc ? (null == this.rng ? null : this.rng.toString()) : this.rngDesc;
        final Map<Obj, Obj> keyed = new LinkedHashMap<>();
        this.keyedArgDocs.forEach((key, doc) -> keyed.put(key, str(doc)));
        final Obj argsDoc = !keyed.isEmpty()
                ? rec(keyed)
                : this.argDocList.isEmpty() ?
                noobj() :
                lst(this.argDocList.stream().map(doc -> (Obj) str(null == doc ? "" : doc)).toList());
        final List<Obj> examples = this.examples.stream().map(example -> (Obj) example.toRec()).toList();
        if (null == this.description && null == this.domDesc && null == this.rngDesc
                && argsDoc.isNoObj() && examples.isEmpty())
            return rec0();
        return new Docs(mutableMap(
                uri(OBJ), inst,
                uri(DOM), null == domDoc || domDoc.isBlank() ? noobj() : str(domDoc),
                uri(RNG), null == rngDoc || rngDoc.isBlank() ? noobj() : str(rngDoc),
                uri(ARGS), argsDoc,
                uri(DESC), null == this.description || this.description.isBlank() ? noobj() : str(this.description),
                uri(EXAMPLE), examples.isEmpty() ? noobj() : lst(examples)),
                DOCS_TID, null);
    }
}
