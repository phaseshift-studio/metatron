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

package studio.phaseshift.metatron.isa.m.math.cat;

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.util.*;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.MUTABLE;
import static studio.phaseshift.metatron.isa.m.mInstSet.rec;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_PLAN_TID;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter.Helper.carriers;
import static studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter.Helper.contracts;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.*;
import static studio.phaseshift.metatron.isa.m.math.cat.catInstSet.PATH_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Type.TYPE_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;


/**
 * The {@code /type} registrations of the category — the 17 type blocks (the category and its
 * object, morphism, path and abstraction; the law, class and theory labels; and the nine algebraic
 * theories) with their {@code docWrap} docs, assigned into the {@code catInstSet} type fields.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class catTypes {

    /**
     * The registered type blocks — the {@code lst} the {@code catInstSet} setup puts at {@code /type}.
     *
     * @param self the registering instset (the {@code path}/{@code abstraction} constructors read its live rewrites)
     * @return the docwrapped type registrations
     */
    public static Lst registered(final InstSet self) {
        // THE LAW TYPE IS THE BASE SET'S, NOT A UNION OF LABELS: the vocabulary is DATA at /m/law (one uri per law,
        // published by Law.register()), so law::T is a nominal refinement of uri::T that reads the store
        // (mTypes.LAW_TYPE). The category RENDERS it — morphism::T.law and plan::T's cut hold law values — but does
        // not redeclare the vocabulary; the old union(Law.values()) list is gone.
        catInstSet.LAW_TYPE = mInstSet.LAW_TYPE;
        return lst(
                CATEGORY_TYPE = TypeBuilder.build()
                        .tid(REC_TID.poly(f(OBJ)))
                        .vid(CATEGORY_TID, "a categorical structure to be refined into an object or morphism")
                        .isaPredicate(rec(
                                uri(OBJ), ALL_TYPE,
                                uri(INSTSET).maybe(), lst(URI_TYPE),
                                uri(ORBIT).maybe(), T(CATEGORY_TID)), Map.of(
                                uri(OBJ), "the type \\(X\\) lifted to a vertex: \\(\\mathrm{obj} = X\\)",
                                uri(INSTSET).maybe(), "uri patterns \\(P\\) selecting the instsets \\(\\mathcal{S}\\) from which the category's morphisms are generated",
                                uri(ORBIT).maybe(), "the reversible-core component: \\(\\mathrm{orbit}(X) = \\{Y : X \\sim^{*} Y\\}\\), where \\(X \\sim Y \\iff X \\to Y \\wedge Y \\to X\\)"))
                        .create(),
                CLASS_TYPE = TypeBuilder.build()
                        .tid(REC_TID)
                        .vid(CLASS_TID, "the set-theoretic class of a morphism — the union of the class labels")
                        .isaPredicate(union_(Arrays.stream(MorphClass.values()).map(e -> (Obj) uri(e.name())).toList()).tryToInst())
                        .create(),
                MORPHISM_TYPE = TypeBuilder.build()
                        .tid(CATEGORY_TID)
                        .vid(MORPHISM_TID, "an inst as a categorical morphism incident to a source object (dom) and a target object (rng)")
                        .isaPredicate(rec(
                                uri(OBJ), INST_TYPE,
                                uri(FORM), union_(Arrays.stream(Inst.Form.values()).map(e -> (Obj) uri(e.name())).toList()).tryToInst(),
                                // THE CATEGORY GRAPH IS BY REFERENCE (auto_from): morphism and object name each other
                                // and never embed the registered type -- an embedded pair closed a cycle, and each boot
                                // re-registered the previous boot's staged objects one level deeper (x4 rendered size per
                                // test class, measured 443 -> 842,361 chars after five)
                                uri(SRC).maybe(), auto_from_(OBJECT_TID).tryToInst(),
                                uri(TRGT).maybe(), auto_from_(OBJECT_TID).tryToInst(),
                                // the analysis is an auto inst the constructor computes on read (a predicate passes an
                                // auto value unread), and these are the entries it answers
                                uri(ANALYSIS).maybe(), rec(uri(POSITION).maybe().asUri(), LST_TYPE, uri(CONTESTED).maybe(), LST_TYPE,
                                                           uri(ORBIT).maybe(), ALL_TYPE, uri(FAMILY).maybe(), LST_TYPE,
                                                           uri(INVERSE).maybe(), URI_TYPE, uri(COMBINER).maybe(), URI_TYPE),
                                uri(LAW).maybe(), lst(catInstSet.LAW_TYPE.c(cInt.SOME())),
                                uri(CLASS).maybe(), lst(CLASS_TYPE.c(cInt.SOME())),
                                uri(DERIVATION).maybe(), rec(uri(LHS), CODE_TYPE, uri(RHS), CODE_TYPE)), mutableMap(uri(OBJ), "the inst \\(f\\) lifted to an edge: \\(\\mathrm{obj} = f\\)", uri(FORM), "the n-tid coefficient structure \\((c_{\\mathrm{dom}}, c_{\\mathrm{rng}})\\) in regex notation: \\(\\mathrm{mapper} = (1,\\pm 1),\\; \\mathrm{filter} = (1, ?),\\; \\mathrm{reducer} = (\\ast, 1),\\; \\mathrm{flatmapper} = (1, +),\\; \\ldots\\)",
                                                                                                                    uri(SRC).maybe(), "the source object the morphism leaves: \\(\\mathrm{src}(f) = \\mathrm{dom}(f)\\)",
                                                                                                                    uri(TRGT).maybe(), "the target object the morphism enters: \\(\\mathrm{trgt}(f) = \\mathrm{rng}(f)\\)",
                                                                                                                    uri("analysis/position").maybe(), "the edge's place among its siblings: \\(\\mathrm{position}(f) \\subseteq \\{\\mathrm{duplicate}, \\mathrm{ambiguous}, \\mathrm{incomparable}, \\mathrm{coupling}, \\mathrm{isochain}, \\mathrm{retract}\\}\\)",
                                                                                                                    uri("analysis/contested").maybe(), "the conflicting edges behind the ambiguous/incomparable labels: \\(\\mathrm{contested}(f) = \\{g : \\mathrm{trgt}(g) = \\mathrm{trgt}(f) \\wedge \\mathrm{src}(g) \\parallel \\mathrm{src}(f)\\} \\cup \\{g : \\mathrm{src}(g) = \\mathrm{src}(f) \\wedge \\mathrm{trgt}(g) \\parallel \\mathrm{trgt}(f)\\}\\)",
                                                                                                                    uri("analysis/orbit").maybe(), "the reversible-core component of the morphism's dom: \\(\\mathrm{orbit}(f) = \\{X : \\mathrm{dom}(f) \\sim^{*} X\\}\\)",
                                                                                                                    uri("analysis/family").maybe(), "the same-name siblings: \\(\\mathrm{family}(f) = \\{g : \\mathrm{op}(g) = \\mathrm{op}(f)\\}\\)",
                                                                                                                    uri("analysis/inverse").maybe(), "the opposing edge \\(f^{-1}\\) with \\(f \\cdot f^{-1} = 1\\)",
                                                                                                                    uri("analysis/combiner").maybe(), "the fold the partials of a reducer recombine through, computed from its laws and derivation: \\((a \\uplus b) \\cdot r = (a \\cdot r \\uplus b \\cdot r) \\cdot \\mathrm{combiner}(r)\\)",
                                                                                                                    uri(LAW).maybe(), "the declared process laws \\(\\mathcal{L}\\) the morphism obeys, e.g. \\(\\mathrm{commutative}: f(x,y) = f(y,x)\\)",
                                                                                                                    uri(CLASS).maybe(), "the set-theoretic class of the morphism: \\(\\mathrm{class}(f) \\subseteq \\{\\mathrm{endo}, \\mathrm{iso}, \\mathrm{auto}, \\mathrm{mono}, \\mathrm{epi}, \\mathrm{section}, \\mathrm{retraction}\\}\\)",
                                                                                                                    uri(DERIVATION).maybe(), "the declared derivation of the morphism: \\(\\mathrm{lhs}\\) the derived instruction and \\(\\mathrm{rhs}\\) its primitive composition, e.g. \\(a \\div b \\mapsto a \\cdot b^{-1}\\)"))
                        .constructor(arg -> {
                            final Rec objInstRec = arg.isRec() && arg.asRec().has(OBJ) ? arg.asRec() : rec(uri(OBJ), arg);
                            // read directly: an initial instruction held in a rec is auto-resolved on an ordinary read
                            final Inst inst = objInstRec.atDirect(OBJ).asInst();
                            final Rec entry = Law.Helper.lawsOf(inst.tid());
                            // no declaration and no contract of its own: the form and class are read off the dom/rng
                            // its registrations agree on, so start's {0} => A is initial, not the bare # => # mapper
                            final List<Inst> structures = entry.isNoObj() && !inst.tid().hasDom() ? registrations(inst) : List.of(inst);
                            final Map<Obj, Obj> block = new LinkedHashMap<>();
                            block.put(uri(NAME), uri(inst.tid().name()));
                            block.put(uri(FORM), uri(formOf(structures, inst).name()));
                            final Lst clazz = classOf(structures);
                            if (0 < clazz.count())
                                block.put(uri(CLASS), clazz);
                            block.put(uri(SRC), auto_(instLambda(inst.dom().vid().name(), (_, _) -> rec(mutableMap(uri(OBJ), inst.dom()), OBJECT_TID, null)).tryToInst()));
                            block.put(uri(TRGT), auto_(instLambda(inst.rng().vid().name(), (_, _) -> rec(mutableMap(uri(OBJ), inst.rng()), OBJECT_TID, null)).tryToInst()));
                            block.put(uri(ANALYSIS), auto_(instLambda((_, _) -> {
                                final Map<Obj, Obj> analysis = new LinkedHashMap<>();
                                analysis.put(uri(FAMILY), auto_(instLambda((_, _) -> catGraph.family(inst))).tryToInst());
                                analysis.put(uri(CONTESTED), auto_(instLambda((_, _) -> catGraph.contested(inst))).tryToInst());
                                analysis.put(uri(ORBIT), auto_(instLambda((_, _) -> catGraph.orbit(inst))).tryToInst());
                                analysis.put(uri(POSITION), auto_(instLambda((_, _) -> catGraph.position(inst))).tryToInst());
                                final fURI inverse = TheoryHelper.roleAddress(entry, INVERSE);
                                if (null != inverse)
                                    analysis.put(uri(INVERSE), uri(inverse));
                                // the edge the partials recombine through -- computed off the laws and the
                                // derivation, never declared (Law.Helper.combiner); a reducer without one has none
                                final fURI combiner = Law.Helper.combinerOf(inst);
                                if (null != combiner)
                                    analysis.put(uri(COMBINER), uri(combiner));
                                return rec(analysis);
                            })).tryToInst());
                            block.putAll(objInstRec.jvm());
                            final Obj laws = entry.atDirect(LAW);
                            if (laws.isLst() && !laws.asLst().isEmpty())
                                block.put(uri(LAW), laws);
                            final Obj derivation = entry.atDirect(DERIVATION);
                            if (derivation.isRec())
                                block.put(uri(DERIVATION), derivation);
                            return rec(block).clone().selfTID(MORPHISM_TID.poly(inst.typeId()));
                        })
                        .create(),
                OBJECT_TYPE = TypeBuilder.build()
                        .tid(CATEGORY_TID)
                        .vid(OBJECT_TID, "a type as a categorical object incident to targeting morphisms and sourcing morphisms")
                        .isaPredicate(rec(
                                uri(OBJ), TYPE_TYPE,
                                uri(MORPHED_TO).maybe().asUri(), lst(auto_from_(MORPHISM_TID).tryToInst()),
                                uri(MORPHED_FROM).maybe().asUri(), lst(auto_from_(MORPHISM_TID).tryToInst()),
                                uri(THEORY).maybe().asUri(), rec(THEORY_FORM_TYPE, THEORY_TYPE)), Map.of(
                                uri(OBJ), "the type \\(A\\) lifted to a vertex: \\(\\mathrm{obj} = A\\)",
                                uri(MORPHED_TO).maybe(), "the morphisms sourced from this object (out-edges): \\(\\mathrm{morphed\\_to}(A) = \\{f : \\mathrm{src}(f) = A\\}\\)",
                                uri(MORPHED_FROM).maybe(), "the morphisms targeted at this object (in-edges): \\(\\mathrm{morphed\\_from}(A) = \\{f : \\mathrm{trgt}(f) = A\\}\\)",
                                uri(THEORY).maybe(), "the structural theories \\(\\mathcal{T}\\) the object models"))
                        .constructor(arg -> {
                            final Rec object = arg.isRec() && arg.asRec().has(uri(OBJ)) ? arg.asRec() : rec(uri(OBJ), arg);
                            final Obj obj = object.at(OBJ);
                            // a type with no address models no object: answer noobj (the caller's
                            // orElse already means "no theories"), never raise — a fail here is
                            // stacked into fail space AND, mid-rewrite, aborts the rewrite that asked
                            if (!obj.isType() || null == obj.vid())
                                return noobj();
                            object.at(THEORY, TheoryHelper.instances(obj.asType()), MUTABLE);
                            object.at(MORPHED_TO, auto_(instLambda((ignore, i) -> {
                                final Obj insts = Machine.read(f("/m/inst/+").dom(obj.vid()));//.rng(i.arg(0).orElse(uri(ALL.maybeSome())).uriValue())); // TODO: constrain to instset
                                return objs(insts.stream().map(Obj::asInst).filter(m -> !m.tid().dom().isGeneric() && !m.tid().rng().isGeneric()).map(m -> rec(mutableMap(uri(OBJ), m), MORPHISM_TID, null)));
                            })).tryToInst(), MUTABLE);
                            object.at(MORPHED_FROM, auto_(instLambda((o, i) -> {
                                final Obj insts = Machine.read(f("/m/inst/+")/*.dom(i.arg(0).orElse(uri(ALL.maybeSome())).uriValue())*/.rng(obj.vid())); // TODO: constrain to instset
                                return objs(insts.stream().map(Obj::asInst).filter(m -> !m.tid().dom().isGeneric() && !m.tid().rng().isGeneric()).map(m -> rec(mutableMap(uri(OBJ), m), MORPHISM_TID, null)));
                            })).tryToInst(), MUTABLE);
                            return object.selfTID(OBJECT_TID.poly(obj.typeId()));
                        })
                        .create(),
                PATH_TYPE = TypeBuilder.build()
                        .tid(CATEGORY_TID)
                        .vid(PATH_TID, "code as a categorical path incident to iso-semantic rewritten forms")
                        .isaPredicate(rec(
                                uri(OBJ), CODE_TYPE,
                                uri(ORIGIN).maybe(), T(PLACE_TID),
                                uri(WHERE).maybe(), REC_TYPE,
                                uri(PEER).maybe(), lst(REC_TYPE),
                                T(URI_TID).maybe(), T(MACH_PLAN_TID)), Map.of(
                                uri(OBJ), "the code \\(p\\) itself — the vertex",
                                uri(ORIGIN).maybe(), "where the code starts — the machine's own place, attached on lift; absent means not placeable (bind requires it)",
                                uri(WHERE).maybe(), "the realized placement — span → place, written by the pass that applied a distribution rule",
                                uri(PEER).maybe(), "the peer recs the deployment used",
                                T(URI_TID).maybe(), "one out-edge per live rewrite \\(r\\) of the machine's rewrite pool, keyed by the rule's name and holding its \\(\\mathrm{name}\\) and its \\(\\mathrm{result}\\), the vertex \\(r(p)\\); a rule is live on \\(p\\) iff \\(r(p) \\neq p\\), so a normal form has no edge"))
                        .constructor(arg -> {
                            final Rec path = arg.isRec() && arg.asRec().has(uri(OBJ)) ? arg.asRec() : rec(uri(OBJ), arg);
                            final Code code = path.atDirect(OBJ);
                            if (!code.isCode())
                                return noobj();
                            // the location coordinate: attach the machine's own place as origin when the path
                            // has none — a program is placeable only where it answers (bind requires it)
                            if (path.at(ORIGIN).isNoObj()) {
                                final Obj origin = Places.self();
                                if (!origin.isNoObj())
                                    path.at(ORIGIN, origin, MUTABLE);
                            }
                            // ONE OUT-EDGE PER LIVE REWRITE (Marko, 2026-11-12): the edges are the machine's rewrite pool,
                            // and a rule is live on this vertex iff applying it changes the code, code != rewrite(code). A rule
                            // that refuses the chain answers a fail, no code, so it moves the vertex nowhere. The edge names the
                            // rule and holds the vertex it reaches, lifted only when it is read, with the placement a
                            // distribution rule realized (its where)
                            for (final Inst rewrite : Machine.current().instset().rewrites()) {
                                try {
                                    final Obj rewritten = rewrite.apply(code);
                                    if (!rewritten.isCode() || rewritten.equals(code))
                                        continue;
                                    path.at(uri(rewrite.tid().name()), rec(mutableMap(uri(NAME), uri(rewrite.tid().name()),
                                                                                      uri(RESULT), auto_(instLambda(_ -> PATH_TYPE.constructor().apply(realized(rewritten.asCode())))).tryToInst()), MACH_PLAN_TID, null), MUTABLE);
                                } catch (final Exception e) {
                                    //do nothing
                                }
                            }
                            return path.selfTID(PATH_TID);
                        })
                        .create(),
                ABSTRACTION_TYPE = TypeBuilder.build()
                        .tid(CATEGORY_TID)
                        .vid(ABSTRACTION_TID, "code lifted pointwise along \\(\\alpha\\) into the classification alphabet — the pure search API a plan's selector reads")
                        .isaPredicate(rec(
                                uri(OBJ), lst(auto_from_(MORPHISM_TID).tryToInst()),
                                uri(WHERE).maybe(), lst(T(CATEGORY_TID))), Map.of(
                                uri(OBJ), "the abstract word \\(\\alpha(f_1 \\cdot \\ldots \\cdot f_n) = \\alpha(f_1) \\cdot \\ldots \\cdot \\alpha(f_n)\\): each chain instruction as its \\(\\mathrm{morphism}\\) carrying law, form, class and analysis, with the ORIGINAL inst in \\(\\mathrm{obj}\\) so \\(\\gamma\\) (traversal \\(\\mathrm{obj}\\) in order) recovers the exact code",
                                uri(WHERE).maybe(), "the α place-class word: the located path's places as a list (the α image of \\(\\mathrm{path}.\\mathrm{where}\\) / \\(\\mathrm{path}.\\mathrm{origin}\\)) — the API a placement guard reads"))
                        .constructor(arg -> {
                            final boolean located = arg.isRec() && arg.asRec().has(uri(OBJ));
                            final Obj source = located ? arg.asRec().at(OBJ) : arg;
                            if (source.isLst())
                                return arg.asRec().selfTID(ABSTRACTION_TID);    // already lifted
                            if (!source.isCode())
                                return noobj();
                            final Code code = source.asCode();
                            final List<Type> carriers = carriers(code);
                            final List<Inst> contracts = contracts(code);
                            final List<Obj> morphisms = new ArrayList<>();
                            for (int i = 0; i < code.insts().size(); i++) {
                                final Inst chain = code.insts().get(i);
                                // the declared n-tid (the obj of the ?decq claim Law.Helper.declared answers) keys
                                // the chain instruction in-graph, read at the carrier flowing into it
                                final Rec declared = Law.Helper.declared(chain.tid().basePath(), carriers.get(i));
                                final Inst keyed = declared.isNoObj() ? chain : chain.tid(declared.atDirect(OBJ).tid());
                                Obj morphism;
                                try {
                                    morphism = MORPHISM_TYPE.constructor().apply(keyed);
                                } catch (final Exception e) {
                                    morphism = noobj();
                                }
                                // lossless α: store the ORIGINAL inst in obj, so γ (traversal obj in order)
                                // recovers the exact code — the form/law/class were computed from keyed
                                if (morphism.isNoObj())
                                    morphisms.add(rec(mutableMap(uri(OBJ), chain), MORPHISM_TID, null));
                                else {
                                    final Rec block = morphism.asRec();
                                    block.at(uri(OBJ), chain, MUTABLE);
                                    // THE SHAPE IS THE CONTRACT THAT RAN: form and class are read off the resolver's
                                    // pick at the carrier, which knows the arity and binds the generics, claimed or not.
                                    // A claim keys the laws, derivation and analysis, but read at the carrier alone it can
                                    // name the wrong overload (cc() reads a coefficient and cc(3) sets one, both claimed
                                    // at the generic A, so the carrier's claim names the reader for both)
                                    attachStructure(block, chain, contracts.get(i));
                                    morphisms.add(block);
                                }
                            }
                            final Rec abstraction = rec(uri(OBJ), lst(morphisms));
                            // the place-class word (§11.4): where the code can GO — its connected peers — or the
                            // realized placement when the pass has written one. Computed for any code, not just
                            // a located path: the reach is the machine's, not the program's.
                            final Obj word = located ? placeWord(arg.asRec()) : Places.reachable();
                            if (!word.isNoObj())
                                abstraction.at(uri(WHERE), word, MUTABLE);
                            return abstraction.selfTID(ABSTRACTION_TID);
                        })
                        .create(),
                PLACE_TYPE = TypeBuilder.build()
                        .tid(CATEGORY_TID)
                        .vid(PLACE_TID, "a machine as the location coordinate — where code runs, the vertex beside path::T")
                        .isaPredicate(rec(
                                uri(OBJ), URI_TYPE,
                                uri(AUTHORITY), lst(URI_TYPE),
                                uri(INSTSET).maybe(), lst(URI_TYPE),
                                uri(SOURCE).maybe(), URI_TYPE,
                                uri(LINKED_TO).maybe().asUri(), lst(REC_TYPE),
                                uri(LINKED_FROM).maybe().asUri(), lst(REC_TYPE),
                                uri(STATUS).maybe().asUri(), URI_TYPE), mutableMap(
                                uri(OBJ), "the machine address //host[/path] — who evaluates: \\(\\mathrm{host}()\\) is the roster key, \\(\\mathrm{path}()\\) the frame vid (empty = the root machine)",
                                uri(AUTHORITY), "the transports that reach the machine scheme://host:port; two aliases of one machine are values, never two places",
                                uri(INSTSET).maybe(), "ISAs resolvable here (the vocabulary coordinate)",
                                uri(SOURCE).maybe(), "who declared it (mdns, boot profile, a connect)",
                                uri(LINKED_TO).maybe(), "outbound peers whose service is this place",
                                uri(LINKED_FROM).maybe(), "inbound peers from this place",
                                uri(STATUS).maybe(), "up/down/known, derived over the connects"))
                        .constructor(Places::place)
                        .create()

        );
    }

    /**
     * The op's registered contracts — the dom/rng a bare instruction gleans its structure from — or the instruction itself
     * when nothing is registered under its op.
     */
    private static List<Inst> registrations(final Inst inst) {
        // read from the Java list, not catGraph.family's lst: a poly holding an initial contract ({0} => A) evaluates it
        final List<Inst> registered = catGraph.instructions().stream()
                .filter(registration -> registration.tid().basePath().equals(inst.tid().basePath())).toList();
        return registered.isEmpty() ? List.of(inst) : registered;
    }

    /**
     * Attach the form and class of the contract the resolver picked, the one that ran, whether or not a {@code ?decq}
     * claim declares the op: the seed's {@code {0} => A} reads initial and is no endomorphism, and {@code cc(3)} on an
     * int reads {@code int => int{**}}, an endomorphism, where the claim read at the carrier names the reader. The
     * contract is read here and never stored, since a rec or lst holding an initial instruction evaluates it.
     */
    private static void attachStructure(final Rec morphism, final Inst chain, final Inst contract) {
        if (null == contract || !contract.tid().hasDom() || !contract.tid().basePath().equals(chain.tid().basePath()))
            return;
        morphism.at(uri(FORM), uri(Inst.Form.of(contract).name()), MUTABLE);
        final Lst clazz = catGraph.clazz(contract);
        morphism.at(uri(CLASS), 0 < clazz.count() ? clazz : noobj(), MUTABLE);
    }

    /**
     * The form the structures agree on, else the instruction's own: one registration ({@code start}) or overloads of one
     * coefficient structure decide it, and overloads that disagree decide nothing.
     */
    private static Inst.Form formOf(final List<Inst> structures, final Inst inst) {
        final Set<Inst.Form> forms = new HashSet<>();
        structures.forEach(structure -> forms.add(Inst.Form.of(structure)));
        return 1 == forms.size() ? forms.iterator().next() : Inst.Form.of(inst);
    }

    /**
     * The class labels every structure carries — sound, since a label is only forced when every contract the op might
     * run under forces it.
     */
    private static Lst classOf(final List<Inst> structures) {
        if (1 == structures.size())
            return catGraph.clazz(structures.getFirst());
        final List<Obj> common = new ArrayList<>(catGraph.clazz(structures.getFirst()).lstValue());
        structures.stream().skip(1).forEach(structure -> common.retainAll(catGraph.clazz(structure).lstValue()));
        return lst(common);
    }

    /**
     * The place-class word (§11.4): a located path's realized placement (span → place) abstracted into a flat list of
     * places, or the reachable places (the connected peers' hosts) when nothing has been realized — the α word of
     * locations, the same lift as the instruction word. {@code noobj} for an unlocated path.
     */
    private static Obj placeWord(final Rec path) {
        final Obj where = path.at(WHERE);
        if (where.isRec() && !where.asRec().jvm().isEmpty()) {
            // the realized placement is span => [designator => realized lanes] (one entry per shipped span); the word
            // is the flat list of PLACES those designators name — the same structure Places.reachable() returns, never the
            // span-keyed, demand-weighted rec it was written as. `local` is this machine; `//host` is a place.
            final List<Obj> places = new ArrayList<>();
            where.asRec().values().filter(Obj::isRec).forEach(realized -> realized.asRec().keys()
                    .map(designator -> LOCAL.equals(designator.toString()) ? Places.self() : Places.place(designator))
                    .filter(place -> !place.isNoObj())
                    .forEach(places::add));
            return places.isEmpty() ? Places.reachable() : lst(places);
        }
        // the place-class word is where the code can GO — its connected peers — not where it starts (the origin)
        return Places.reachable();
    }
}
