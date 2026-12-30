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

import org.petitparser.parser.Parser;
import org.petitparser.parser.primitive.StringParser;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.mTypes;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.M_ISA_INST_TID;
import static studio.phaseshift.metatron.Tokens.ACTION;
import static studio.phaseshift.metatron.Tokens.ID;
import static studio.phaseshift.metatron.isa.m.mInstSet.RIGHT_MONOID_ACTION_FORM;
import static studio.phaseshift.metatron.Tokens.OP;
import static studio.phaseshift.metatron.Tokens.ONE;
import static studio.phaseshift.metatron.Tokens.ORDER;
import static studio.phaseshift.metatron.Tokens.REL_TID;
import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.Tokens.ZERO;
import static studio.phaseshift.metatron.Tokens.ROLE;
import static studio.phaseshift.metatron.Tokens.REASON;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/**
 * THE ALGEBRA TESTER (Marko, 2026-12-02) — what a type's own declaration says about it, tested. A type's own test
 * registers it (AbstractObjTest#algebra, Marko 2026-12-18: UriTest registers uri::T), with two or three of its elements
 * ({@link #register}), and {@link #verify}s it; an instruction set's test registers the types it declares that have no
 * test class of their own, a refinement included ({@code nat}, {@code datetime}).
 *
 * <p>THE DECLARATION IS THE TRUTH. A type models a set of theory instances ({@code ?decq}: {@code ring => {add, mul,
 * zero, one}, …}); each instance names its theory (the instance rec's tid), each theory states its LAW BATTERY in its
 * own type ({@code mTypes.axiomsOf}), and their union is what the type must satisfy. The union goes to
 * {@link AlgebraTool#analyzeType(Type, List)}, which tests every claim against every operation the type binds, over the
 * registered elements, and answers in a report. The type is held to what it declares, so a theory added to a type is
 * verified without touching Java.
 *
 * <p>EVERY ROLE POINTS AT SOMETHING REAL. A role that points at an operation ({@code auto_from_(OP.dom(X).rng(Y))})
 * and names no registered contract dereferences to {@code noobj}, the rec drops the role, and the tool binds no
 * operation for it, so no claim notices: {@link #verify} names every such role (element::T's {@code proj}, 2026-12-09).
 *
 * <p>THE TEMPLATES are human-readable INTERPRETATIONS of the equations the tool generates, kept because a reader can see
 * the laws written out. Each runs with {@code *a} the registered sample wherever the type declares what the row needs.
 */
public final class AlgebraTester {

    private static final GraphittyLogger LOG = Graphitty.log(AlgebraTester.class);

    /**
     * EVERY TYPE IS VERIFIED IN A MACHINE OF ITS OWN (Marko, 2026-11-11: push, run, pop). Its elements are written to
     * {@code a} and {@code b}, and the tests of a class share its root, where one type's {@code a} would be every later
     * test's.
     */
    private static final AtomicLong MACHINES = new AtomicLong();

    /**
     * THE TEMPLATES, WRITTEN OUT — each row {@code lhs % rhs % needs}: what the type must declare for the row to be
     * about it, the operations it binds ({@code plus}, {@code neg}), the theory instances it models ({@code poset}) or
     * a role one of its instances holds, written {@code role:converse}; {@code -} for nothing.
     */
    private static final List<String> TEMPLATES = List.of(
            // THE ADDITIVE GROUP: a + (-a) = 0, …
            "*a.zero() + *a.zero()                                    % *a.zero()                                  % plus neg",
            "*a.zero().plus(*a).plus(*a.plus(*a.zero()))              % *a.plus(*a)                                % plus neg",
            "*a.zero().plus(*a)                                       % *a                                         % plus neg",
            "*a.plus(*a.zero())                                       % *a                                         % plus neg",
            "*a.plus(*a.neg())                                        % *a.zero()                                  % plus neg",
            "*a.neg().plus(*a)                                        % *a.zero()                                  % plus neg",
            "*a.minus(*a)                                             % *a.zero()                                  % plus neg",
            "*a.zero().minus(*a)                                      % *a.neg()                                   % plus neg",
            // THE MULTIPLICATIVE GROUP: a·a⁻¹ = 1, 1/a = a⁻¹, … (23.5·(1/23.5) is not exactly 1 in binary floating
            // point, which the tool's numeric tolerance absorbs)
            "*a.one().mult(*a.one())                                  % *a.one()                                   % mult inv",
            "*a.one().mult(*a).mult(*a.mult(*a.one()))                % *a.mult(*a)                                % mult inv",
            "*a.one().mult(*a)                                        % *a                                         % mult inv",
            "*a.mult(*a.one())                                        % *a                                         % mult inv",
            "*a.mult(*a.inv())                                        % *a.one()                                   % mult inv",
            "*a.inv().mult(*a)                                        % *a.one()                                   % mult inv",
            "*a.div(*a)                                               % *a.one()                                   % mult inv",
            "*a.one().div(*a)                                         % *a.inv()                                   % mult inv",
            // THE ADDITIVE MONOID: 0 + a = a = a + 0
            "*a.zero().plus(*a.zero())                                % *a.zero()                                  % plus",
            "*a.zero().plus(*a)                                       % *a                                         % plus",
            "*a.plus(*a.zero())                                       % *a                                         % plus",
            // THE MULTIPLICATIVE MONOID: 1·a = a = a·1
            "*a.one().mult(*a.one())                                  % *a.one()                                   % mult",
            "*a.one().mult(*a)                                        % *a                                         % mult",
            "*a.mult(*a.one())                                        % *a                                         % mult",
            // PARAMETRIC IDENTITIES: the identity elements are instructions whose identity properties are realized at
            // evaluation time, uniformly over every element of the ring. one()/zero() do not depend on the element they
            // are asked of (Reynolds' parametricity): one polymorphic instruction covers what would otherwise need an
            // infinite enumeration (the universal diagonal relation for rel). The zero-on-the-left annihilator (0·a = 0)
            // is stated per type where it renders canonically: rel splits the top-level zero render (noobj vs
            // noobj=>noobj), see RelTest.testRelZeroSink
            "*a.one().zero()                                          % *a.zero()                                  % plus mult",
            "*a.zero().one()                                          % *a.one()                                   % plus mult",
            "*a.zero().zero()                                         % *a.zero()                                  % plus mult",
            "*a.mult(*a).one()                                        % *a.one()                                   % plus mult",
            "*a.mult(*a).zero()                                       % *a.zero()                                  % plus mult",
            "*a.one().mult(*a.zero())                                 % *a.zero()                                  % plus mult",
            "*a.mult(*a.zero())                                       % *a.zero()                                  % plus mult",
            // THE CONVERSE (Marko, 2026-12-09): an involution, Gᵀᵀ = G. The tool's claims judge anti_distributive over the
            // two elements, (a·b)ᵀ = bᵀ·aᵀ, but not the involution, as the converse is no inverse role: tensor_theory's
            // rules judge it when a tensor is verified, and this row on every type whose instance holds a converse.
            // The law at b = a was dropped: an arrow that does not meet itself makes both sides zero, whatever conv does
            "*a.conv().conv()                                         % *a                                         % role:converse",
            // THE ORDER (Marko, 2026-12-24: "make sure that AbstractObjTest is in fact verifying a declared order"): every
            // element is at most itself and never below itself, and the comparisons read one order both ways, over the
            // sample and its partner, wherever the type declares the order its comparisons read. Antisymmetry is the
            // tool's (AlgebraTool.poset), judged through the order's projection, which may tie two values (two hens of one
            // age), so it is no row here
            "*a.lte(*a)                                               % true                                       % role:order",
            "*a.gte(*a)                                               % true                                       % role:order",
            "*a.lt(*a)                                                % false                                      % role:order",
            "*a.gt(*a)                                                % false                                      % role:order",
            "*a.lt(*b)                                                % *b.gt(*a)                                  % role:order",
            "*a.lte(*b)                                               % *b.gte(*a)                                 % role:order",
            // THE POLYNOMIAL (Marko, 2026-12-17: "single_polynomial -< a 'sum' of monomials >- single_polynomial"): the
            // sum is free on its monomials. The sum of the monomials split gives is the polynomial, and split after it
            // the monomials, which split leaves as they are; a sum's monomials keep their counts. sum() collects in
            // every carrier, as uri's, rel's and rec's merge do, while a lst's >- spills its slots (Marko, 2026-12-23)
            "*a.split().sum()                                         % *a                                         % polynomial",
            "*a.split().split()                                       % *a.split()                                 % polynomial",
            "*a.split().sum().split()                                 % *a.split()                                 % polynomial",
            "*a.plus(*a).split().sum()                                % *a.plus(*a)                                % polynomial",
            // COEFFICIENTS (Marko, 2026-11-10). A POINT, x{p}, is p of x at one address: a scalar on its element, the
            // ring's +. A SPAN, {n}x, is x n times in a row, laid along an index axis: the ring's *. Each is tested on
            // values (*a in a stream), instructions (id(), and a real operation where a law needs one) and types (what
            // type() infers). THE POINT: points add across a sum, multiply along a chain, and are central, floating to
            // any place in a chain (the floating coefficient theorem); a zero point annihilates. Two copies of an obj
            // are one obj with point 2, and points add across a sum (a branch, the ring's +)
            "*a.branch(id(),id())                                     % *a.id{2}()                                 % -",
            "*a.branch(id{2}(),id{3}())                               % *a.id{5}()                                 % -",
            "*a.id{1}()                                               % *a                                         % -",
            // instructions: points multiply along a chain, commute, and float to any place in it
            "*a.id{2}().id{3}()                                       % *a.id{6}()                                 % -",
            "*a.id{2}().id{3}()                                       % *a.id{3}().id{2}()                         % -",
            "*a.id{3}().id()                                          % *a.id().id{3}()                            % -",
            "*a.plus{3}(*a)                                           % *a.plus(*a).id{3}()                        % plus",
            "*a.id{3}().plus(*a)                                      % *a.plus{3}(*a)                             % plus",
            "*a.id{0}()                                               % noobj                                      % -",
            // types: the inferred type carries the point, and points multiply in it
            "*a.id{2}().id{3}().type()                                % *a.id{6}().type()                          % -",
            "*a.branch(id(),id()).type()                              % *a.id{2}().type()                          % -",
            "*a.id().type()                                           % *a.type()                                  % -",
            // THE SPAN: a run is its instruction repeated, {0} is no step at all, runs add along a chain, and a span
            // stays on the instruction it is written on: spans are not central. A value is idempotent (v.v = v), so a
            // value's run is the value. Read left to right and greedy (Marko), {2}*a is {2}from(a), the run
            // from(a).from(a), not a point on the value
            "*a.*a                                                    % *a                                         % -",
            "*a.*a.*a                                                 % *a                                         % -",
            "{2}*a                                                    % *a                                         % -",
            "{2}*a                                                    % *a.*a                                      % -",
            // instructions: {0} is no step, {1} is one, and runs add along a chain
            "*a.{0}id()                                               % *a                                         % -",
            "*a.{1}id()                                               % *a.id()                                    % -",
            "*a.{0}plus(*a)                                           % *a                                         % plus",
            "*a.{3}plus(*a)                                           % *a.plus(*a).plus(*a).plus(*a)              % plus",
            "*a.{2}plus(*a).{3}plus(*a)                               % *a.{5}plus(*a)                             % plus",
            // a span stays on its instruction
            "*a.{2}plus(*a).mult(*a)                                  % *a.plus(*a).plus(*a).mult(*a)              % plus mult",
            "*a.plus(*a).{2}mult(*a)                                  % *a.plus(*a).mult(*a).mult(*a)              % plus mult",
            // types: the inferred type follows the run, and a run of the identity keeps the type
            "*a.{2}plus(*a).type()                                    % *a.plus(*a).plus(*a).type()                % plus",
            "*a.{3}id().type()                                        % *a.type()                                  % -",
            "*a.{0}id().type()                                        % *a.type()                                  % -",
            // THE POINT AND THE SPAN: a point is parallel, a span serial (Marko, 2026-11-17). {n}x{p} is p lanes of the
            // n-step run, p·xⁿ, the point applied once, as map and a trailing id carry it, so {n}x{p} is {n}x.id{p}()
            // and map{p}(x.….x). Only a run of a sum compounds, every step of it a branch: {n}branch(x,x) is 2ⁿxⁿ,
            // Theorem 7's (cx)ⁿ = cⁿxⁿ. The point is applied once, on values and in the inferred type: lanes of a run,
            // never a run of lanes
            "*a.{2}id{3}()                                            % *a.id{3}()                                 % -",
            "*a.{2}id{3}().type()                                     % *a.id{3}().type()                          % -",
            "*a.{2}plus{3}(*a)                                        % *a.plus(*a).plus(*a).id{3}()               % plus",
            "*a.{2}plus{3}(*a)                                        % *a.map{3}(plus(*a).plus(*a))               % plus",
            // the point floats to the end of the run: on the run, on its last step, or on the spanned step, it is one
            "*a.{2}id().id{3}()                                       % *a.id{3}()                                 % -",
            "*a.plus(*a).plus{3}(*a)                                  % *a.plus(*a).plus(*a).id{3}()               % plus",
            "*a.{3}id{2}()                                            % *a.id{2}()                                 % -",
            "*a.{3}id{2}().type()                                     % *a.id{2}().type()                          % -",
            "*a.branch({3}id(),{3}id())                               % *a.id{2}()                                 % -",
            // a run of a sum compounds, every step of it a branch (Theorem 7)
            "*a.{2}branch(id(),id())                                  % *a.id{4}()                                 % -",
            "*a.{3}branch(id(),id())                                  % *a.id{8}()                                 % -",
            // a zero run is the identity with its point kept, so a zero point annihilates whatever the span
            "*a.{0}id{3}()                                            % *a.id{3}()                                 % -",
            "*a.{0}plus{3}(*a)                                        % *a.id{3}()                                 % plus",
            "*a.{0}id{0}()                                            % noobj                                      % -",
            // a range takes the point on each of its runs, the zero run too
            "*a.{0,1}plus{3}(*a)                                      % *a.branch(id(),plus(*a)).id{3}()           % plus",
            // a span does not distribute over a branch: the square of a sum keeps its cross terms
            "*a.{2}branch(plus(*a),id())                              % *a.branch(plus(*a).plus(*a),plus(*a),plus(*a),id())   % plus");

    /**
     * How a template's need names a ROLE rather than an operation or an instance: {@code role:converse}.
     */
    private static final String ROLE_NEED = "role:";

    /**
     * A DECLARED ORDER IS JUDGED (Marko, 2026-12-24): an uncheckable verdict leaves a report ok, so an order whose
     * projection could not be probed would pass unseen beside the laws that held. Whether the type declares an order,
     * its poset was claimed, and no verdict that holds is the order's.
     */
    public static boolean judgesNoOrder(final Algebra instances, final List<Law> judged, final AlgebraTool.Report report) {
        return judged.contains(Law.poset) && holdsRole(instances, ORDER) && report.holds().lstValue().stream()
                .noneMatch(row -> uri(ORDER).equals(row.asRec().atDirect(uri(ROLE))));
    }

    /**
     * Whether one of the type's declared instances holds this ROLE — the need of a row about a role the analyzer reads
     * apart from its operations: a converse is in no {@code AlgebraTool} operation list (its laws are read from the
     * graph or tensor instance beside the product), so {@code binds} never answers it (2026-12-09).
     */
    private static boolean holdsRole(final Algebra instances, final String role) {
        return instances.theories().stream().anyMatch(form -> !instances.theory(form).at(f(role)).isNoObj());
    }

    /**
     * A type under test with the two of its elements its equations are written over, and the checks that wait on a
     * named gap.
     */
    private record Registration(Type type, Obj sample, Obj partner, Obj third, String gap, List<Pattern> waiting, AlgebraTool.GraphSamples graph) {
    }

    private final List<Registration> registrations = new ArrayList<>();

    /**
     * REGISTER A TYPE with two of its elements: the sample every equation is written over ({@code *a}) and a distinct
     * partner ({@code *b}), which a law over two operands needs (on a free monoid no term built from ONE element can
     * falsify {@code a·b = b·a}). Both are values of the type: a refinement's carry its address in their tid.
     */
    public AlgebraTester register(final Type type, final Obj sample, final Obj partner) {
        return this.register(type, sample, partner, (String) null);
    }

    /** Register one explicit assignment for a, b and c in the theory's stored operation rules. */
    public AlgebraTester register(final Type type, final Obj a, final Obj b, final Obj c) {
        this.registrations.add(new Registration(type, a, b, c, null, List.of(), null));
        return this;
    }

    /**
     * three samples, and a named gap the templates its {@code waiting} regexes find wait on, as {@link #register(Type, Obj,
     * Obj, String, String...)} names one for two
     */
    public AlgebraTester register(final Type type, final Obj a, final Obj b, final Obj c, final String gap, final String... waiting) {
        this.registrations.add(new Registration(type, a, b, c, gap, Arrays.stream(waiting).map(Pattern::compile).toList(), null));
        return this;
    }

    /**
     * REGISTER A TYPE WHOSE DECLARATION RUNS AHEAD of what it can do: the GAP names what it waits on, and the checks
     * that wait with it are the {@code waiting} regexes, found in a template's lhs, or in {@code ?decq <law>} for each
     * claim its declared theories entail ({@code \?decq} alone holds every claim back, {@code \?decq monoidic} that one
     * claim). {@link #verify()} names every waiting check with its gap and holds the type to the rest, so a gap is
     * never a silent skip.
     */
    public AlgebraTester register(final Type type, final Obj sample, final Obj partner, final String gap, final String... waiting) {
        this.registrations.add(new Registration(type, sample, partner, null, gap, Arrays.stream(waiting).map(Pattern::compile).toList(), null));
        return this;
    }

    /** Register a graph's sorts, each a carrier with its own samples, without requiring them in its declaration. */
    public AlgebraTester register(final Type type, final AlgebraTool.GraphSamples samples) {
        this.registrations.add(new Registration(type, samples.vertices().getFirst(), samples.vertices().getLast(), null, null,
                                                List.of(), samples));
        return this;
    }

    /**
     * VERIFY every registered type, all failures named at once: the claims its declared theories entail, judged by
     * the tool over its two elements, then every template that is about it. A type that declares no theory instance,
     * a role that points at no instruction, an instance whose theory states no law battery, a claim that fails or that
     * no declared role can check, a declaration of which nothing could be judged, and a template whose two sides
     * differ each fail it. A type whose templates did not all run warns how many did, how many wait on its gap, and
     * how many are not about it, naming the needs it lacks (a warning, as the tests log nothing quieter).
     */
    public void verify() {
        final List<String> failures = new ArrayList<>();
        for (final Registration registration : this.registrations) {
            final Type type = registration.type();
            final Algebra instances = TheoryHelper.instances(type);
            if (instances.jvm().isEmpty()) {
                failures.add(type.namedType() + " declares no theory instance in ?decq, so there is nothing to verify");
                continue;
            }
            failures.addAll(dangling(type, instances));
            final List<Law> claims = new ArrayList<>();
            final List<fURI> unbattered = new ArrayList<>();
            for (final fURI form : instances.theories()) {
                // theory() answers rec0() for a form the algebra does not model, and that declares no theory
                final Rec instance = instances.theory(form);
                if (instance.isEmpty())
                    continue;
                final fURI theory = null == instance.tid() ? null : instance.tid().basePath();
                final List<Law> battery = mTypes.axiomsOf(theory);
                if (battery.isEmpty())
                    unbattered.add(theory);
                battery.stream().filter(law -> !claims.contains(law)).forEach(claims::add);
            }
            if (!unbattered.isEmpty()) {
                failures.add(type.namedType() + " declares instances whose theory declares no law battery: " + unbattered);
                continue;
            }
            AlgebraTool.registerSample(type.vid(), registration.sample(), registration.partner());
            final Predicate<String> waits = check -> registration.waiting().stream().anyMatch(regex -> regex.matcher(check).find());
            final Machine machine = Machine.current().push(f("~::algebra_" + MACHINES.incrementAndGet() + "::"));
            try {
                checkCoefficientIdentities(registration, instances, failures);
                // One instruction can bind both OP and ACTION. The operation report favors the group
                // binding, so verify a right action on its own monoid with the registered samples in both sorts.
                final Rec action = instances.theory(RIGHT_MONOID_ACTION_FORM);
                final fURI step = TheoryHelper.roleAddress(action, ACTION);
                if (null != step && step.args().equals(List.of(type.vid().basePath()))) {
                    final List<Obj> samples = List.of(registration.sample(), registration.partner());
                    if (!AlgebraTool.verify(action, List.of(type, type), List.of(samples, samples)))
                        failures.add(type.namedType() + " fails its right monoid action " + action);
                }
                // A CLAIM WAITS ON ITS OWN (Marko, 2026-12-09): a waiting regex is found in "?decq <law>", so \?decq
                // alone holds every claim back, while \?decq (monoidic|right_distributive) holds back only the claims a
                // gap breaks, and the type is held to the rest
                final List<Law> waiting = claims.stream().filter(law -> waits.test("?decq " + law.name())).toList();
                final List<Law> judged = claims.stream().filter(law -> !waiting.contains(law)).toList();
                if (!waiting.isEmpty())
                    LOG.warn("%s: the claims %s wait on %s", type.namedType(), waiting, registration.gap());
                if (!judged.isEmpty()) {
                    final AlgebraTool.Report report = AlgebraTool.analyzeType(type, judged, registration.graph(), registration.third());
                    final List<String> unprobed = report.uncheckable().lstValue().stream()
                            .map(Obj::asRec).filter(row -> uri("graph").equals(row.atDirect(uri(ROLE))))
                            .<Obj>map(row -> row.atDirect(uri(REASON)))
                            .map(Obj::strValue).distinct().toList();
                    if (!unprobed.isEmpty())
                        failures.add(type.namedType() + " lacks graph samples for its declared laws: " + unprobed);
                    if (!report.ok())
                        failures.add(type.namedType() + " fails its declared algebra " + judged + ": " + report.toRec());
                    else if (report.holds().lstValue().isEmpty())
                        failures.add(type.namedType() + " declares " + judged + ", but nothing was judged (are its elements values of it?): " + report.toRec());
                    else if (judgesNoOrder(instances, judged, report))
                        failures.add(type.namedType() + " declares an order, but none of its equations was judged: " + report.toRec());
                }
                final List<String> waited = new ArrayList<>();
                final List<String> unrelated = new ArrayList<>();
                final Set<String> lacks = new TreeSet<>();
                for (final String template : TEMPLATES) {
                    final String[] row = template.split("%");
                    // a need is an operation the type binds or an instance it models, or, written role:<name>, a role an
                    // instance holds: written out, because a name can be both (inv is the multiplicative inverse
                    // instruction and the role every additive group binds to neg)
                    final List<String> lacking = Arrays.stream(row[2].trim().split(" +")).filter(need -> !"-".equals(need)
                            && (need.startsWith(ROLE_NEED)
                            ? !holdsRole(instances, need.substring(ROLE_NEED.length()))
                            : !instances.models(f(need)) && !AlgebraTool.binds(type, M_ISA_INST_TID.extend(need)))).toList();
                    if (!lacking.isEmpty()) {
                        unrelated.add(row[0].trim());
                        lacks.addAll(lacking);
                        continue;
                    }
                    if (waits.test(row[0].trim())) {
                        LOG.warn("%s: %s = %s waits on %s", type.namedType(), row[0].trim(), row[1].trim(), registration.gap());
                        waited.add(row[0].trim());
                        continue;
                    }
                    machine.memory().write(f("a"), registration.sample());
                    machine.memory().write(f("b"), registration.partner());
                    try {
                        final Obj left = ObjmtronSerializer.parse(row[0].trim()).apply();
                        final Obj right = ObjmtronSerializer.parse(row[1].trim()).apply();
                        if (!AlgebraTool.equal(left, right))
                            failures.add(type.namedType() + ": " + row[0].trim() + " != " + row[1].trim() + " (got " + left + " and " + right + ")");
                    } catch (final Throwable e) {
                        failures.add(type.namedType() + ": " + row[0].trim() + " = " + row[1].trim() + " could not be evaluated: " + e.getMessage());
                    }
                }
                if (!waited.isEmpty() || !unrelated.isEmpty())
                    LOG.warn("%s: %s of %s templates ran, %s wait on its gap, %s are not about it (it binds or models no %s)", type.namedType(),
                             TEMPLATES.size() - waited.size() - unrelated.size(), TEMPLATES.size(), waited.size(), unrelated.size(), lacks);
            } finally {
                machine.pop();
            }
        }
        assertTrue(failures.isEmpty(), () -> "types whose declared algebra does not hold:\n  " + String.join("\n  ", failures));
    }

    private static void checkCoefficientIdentities(final Registration registration, final Algebra instances, final List<String> failures) {
        final Obj sample = registration.sample();
        final String literal = coefficientLiteral(sample);
        for (final fURI form : instances.theories()) {
            final Rec instance = instances.theory(form);
            try {
                final Obj zero = coefficientIdentity(registration.type(), form, instance, sample, ZERO);
                final Obj one = coefficientIdentity(registration.type(), form, instance, sample, ONE);
                for (final String pattern : List.of("{0}%s", "%s{0}", "{0}%s{0}")) {
                    final Obj expected = "%s{0}".equals(pattern) ? one : zero;
                    if (expected == null) continue; // this instance does not declare that identity
                    final Obj actual = coefficientValue(pattern.formatted(literal), sample, registration.type(), form, instance);
                    if (actual == null || actual.isFail() || expected.isFail() || actual.isNoObj() != expected.isNoObj()
                            || !AlgebraTool.equal(actual, expected))
                        failures.add(registration.type().namedType() + " " + form + ": " + pattern.formatted(literal)
                                             + " (got " + actual + ", expected " + expected + ")");
                }
            } catch (final RuntimeException e) {
                failures.add(registration.type().namedType() + " " + form + ": coefficient check for " + literal + ": " + e.getMessage());
            }
        }
    }

    /** Read only the coefficients around the registered value. Its constructor may already have evaluated a zero span. */
    static Obj coefficientValue(final String expression, final Obj sample, final Type type, final fURI form, final Rec instance) {
        final Parser count = mParser.m_furi_coefficient().map(body -> cInt.of(body.toString()));
        final Parser literal = StringParser.of(coefficientLiteral(sample));
        final Parser span = mParser.opt(count, cInt.ONE());
        // Try the complete unpointed value first: an operand can itself start with a brace.
        final Parser unpointed = mParser.seq(literal, span).end().map((List<?> parts) -> List.of(cInt.ONE(), parts.get(1)));
        final Parser pointed = mParser.seq(count, literal, span).end().map((List<?> parts) -> List.of(parts.get(0), parts.get(2)));
        final List<cInt> axes = mParser.choice(unpointed, pointed).parse(expression).get();
        if (axes.stream().anyMatch(axis -> !axis.isZero() && !axis.isOne()))
            throw MTronException.of("expected a zero or unit coefficient in %s", expression);
        if (axes.getFirst().isZero()) return coefficientIdentity(type, form, instance, sample, ZERO);
        return axes.getLast().isZero() ? coefficientIdentity(type, form, instance, sample, ONE) : sample;
    }

    private static Obj coefficientIdentity(final Type type, final fURI form, final Rec instance, final Obj sample, final String role) {
        String slot = role;
        if (instance.atDirect(uri(slot)).isNoObj()) {
            final fURI op = TheoryHelper.roleAddress(instance, OP);
            final boolean namedMonoid = ZERO.equals(role) ? form.name().startsWith("add_")
                    : form.name().startsWith("mul_") || form.name().startsWith("shuffle_");
            if (!namedMonoid || op == null || (op.hasDom() && !type.pathIncludes(T(op.dom())))) return null;
            slot = ID;
        }
        final Obj holder = instance.atDirect(uri(slot));
        if (holder.isNoObj()) return null;
        final Obj declared = AlgebraTool.value(type, instance, slot);
        if (declared == null) throw MTronException.of("unresolved %s => %s", slot, holder);
        return !sample.isCall() && Obj.Helper.getPointer(holder).isPresent() ? declared.apply(sample) : declared;
    }

    /** Delimit the whole URI or arrow so a trailing brace belongs to the value rather than its last segment or end. */
    private static String coefficientLiteral(final Obj sample) {
        if (URI_TID.equals(sample.tid())) return "<" + sample.asUri().uriValue().valueString() + ">";
        final String text = ObjmtronSerializer.single().write(sample);
        return REL_TID.equals(sample.tid()) ? "(" + text + ")" : text;
    }

    /**
     * THE ROLES THAT POINT AT NOTHING — every role of every theory instance the type declares whose value is a pointer,
     * and whose address {@link #real} cannot find. A role that binds a literal element ({@code zero => 0}) or a type
     * address ({@code objects => /m/mach/machine}) points at no instruction and is not asked.
     */
    private static List<String> dangling(final Type type, final Algebra instances) {
        final List<Inst> insts = List.copyOf(Machine.current().instset().insts());
        final List<String> dangling = new ArrayList<>();
        for (final Map.Entry<Obj, Obj> instance : instances.jvm().entrySet()) {
            if (!instance.getKey().isUri() || !instance.getValue().isRec())
                continue;
            for (final Map.Entry<Obj, Obj> role : instance.getValue().asRec().jvm().entrySet()) {
                final fURI address = Obj.Helper.getPointer(role.getValue()).orElse(null);
                if (null != address && !real(address, insts))
                    dangling.add(type.namedType() + "." + instance.getKey().uriValue().name() + "."
                                         + (role.getKey().isUri() ? role.getKey().uriValue().name() : role.getKey()) + " => "
                                         + address + " points at nothing: no instruction is registered for that operation over "
                                         + "that carrier, and the lift admits none");
            }
        }
        return dangling;
    }

    /**
     * WHETHER A ROLE'S ADDRESS NAMES AN INSTRUCTION — a role names one operation's contract over one carrier, the
     * address's dom, so the instruction is REGISTERED (its tid is the address), COVERED by a registration of the same
     * operation over a carrier on the address's path, or ADMITTED by the lift over that carrier. COVERED is the family
     * read a role pointer takes: code's {@code end} role is answered by {@code end?rng=/m/code{0}&dom=/m/code} and its
     * {@code branch} role by the generic {@code branch?dom=A}, while a lost {@code zero?bool} is never answered by
     * {@code zero?int}, as bool's path does not include int. ADMITTED is asked over the address's carrier, never the
     * type's: nat's {@code add} names int's {@code plus}, and the machine's groupoid a {@code uri} operation the
     * machine's own path never includes.
     */
    private static boolean real(final fURI address, final List<Inst> insts) {
        if (null == address.basePath())
            return false;
        final Type carrier = address.hasDom() ? T(address.dom()) : null;
        if (insts.stream().anyMatch(inst -> null != inst.tid() && (address.equals(inst.tid())
                || (null != inst.tid().basePath() && inst.tid().basePath().bimatches(address.basePath().asNode())
                && (null == carrier || carrier.pathIncludes(inst.dom()))))))
            return true;
        try {
            return null != Typer.Helper.deduceTypeInst(Machine.current().instset(), carrier, address);
        } catch (final Throwable e) {
            return false;                                       // an unparseable address answers no instruction
        }
    }
}
