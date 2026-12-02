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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mTypes;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static studio.phaseshift.metatron.Tokens.M_ISA_INST_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;

/**
 * THE TYPE-AGNOSTIC ALGEBRA VALIDATOR — what a carrier's own declaration says about it, tested.
 *
 * <p>A subclass names the TYPE under test ({@link #carrier()}) and the ELEMENT its equations are written over
 * ({@link #sample()}). The inherited test derives the CLAIMS from the type itself; no Java marker interface is
 * consulted. A type models a set of theory instances ({@code object::T ?decq}: {@code ring => {add, mul, zero, one},
 * …}); each instance names its theory (the instance rec's tid), each theory states its LAW BATTERY in its own type
 * ({@code mTypes.axiomsOf}), and their union is what the carrier must satisfy. The union goes to
 * {@link AlgebraTool#analyzeType(Type, List)}, which tests every claim against every operation the type binds and
 * answers in a report. That derivation is the point: a carrier DECLARES its algebra, so the test reads the
 * declaration instead of restating it, and a theory added to a carrier is validated without touching Java.
 *
 * <p>The CSV tests below are NOT the source of truth — they are human-readable INTERPRETATIONS of the equation
 * templates the tool generates, kept because a reader can see the laws written out. Each runs only when the carrier
 * actually declares the operation the row is about ({@link AlgebraTool#binds(Type, fURI)}); otherwise it skips,
 * naming the carrier.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractAlgebraTest extends AbstractObjTest {

    /**
     * EVERY EQUATION RUNS IN A MACHINE OF ITS OWN (Marko, 2026-11-11: push, run, pop). The probes are written to
     * {@code a} and {@code b} ({@link #interpret}, and {@code AlgebraTool}'s slots), and a fork's classes share its
     * root, where one carrier's {@code a} is every other test's {@code a} too. The machine brackets the probe writes
     * and the evaluation, not the test method: a subclass's one-time {@code @TestData} seeds the method's first row
     * after {@code @BeforeEach}, and a machine popped after that row would take the seeds with it. Each machine is
     * named apart, as a class's methods run in parallel in one fork.
     */
    private static final AtomicLong MACHINES = new AtomicLong();

    /**
     * THE TYPE UNDER TEST — the carrier whose declared algebra the inherited test validates. Any mtron type works: a
     * refinement reads the operations of the type its algebra declares.
     */
    protected abstract Type carrier();

    /**
     * THE PROBE — an element of the carrier the equations are written over (it becomes {@code *a}), registered with
     * the tool through {@code AlgebraTool.registerSample}. A subclass with no representative value returns
     * {@code noobj()}; the tool then falls back to the type's declared {@code zero()}/{@code one()}, and when the type
     * names neither, the report answers {@code uncheckable "no probe"} instead of guessing.
     */
    protected abstract Obj sample();

    /**
     * THE DERIVED CONTRACT — every instance the carrier declares contributes its theory's battery, and the union is
     * validated against the carrier. A carrier that declares NO instance passes vacuously, and SAYS SO: the skip names
     * the carrier, so "nothing was declared" is never silently green.
     */
    @Test
    public void declaredInstancesEntailTheirLaws() {
        final Type carrier = this.carrier();
        final Rec instances = TheoryHelper.instances(carrier);
        assumeTrue(!instances.jvm().isEmpty(),
                () -> "carrier " + carrier.namedType() + " declares no theory instance in ?decq — nothing to validate");

        final List<Law> claims = new ArrayList<>();
        final List<fURI> unbattered = new ArrayList<>();
        for (final Map.Entry<Obj, Obj> instance : instances.jvm().entrySet()) {
            if (!instance.getValue().isRec())
                continue;
            final fURI theory = instance.getValue().asRec().tid();
            final fURI address = null == theory ? null : theory.basePath();
            final List<Law> battery = mTypes.axiomsOf(address);
            if (battery.isEmpty())
                unbattered.add(address);
            for (final Law law : battery)
                if (!claims.contains(law))
                    claims.add(law);
        }
        assertTrue(unbattered.isEmpty(),
                () -> "carrier " + carrier.namedType() + " declares instances whose theory declares no law battery: " + unbattered);
        assertFalse(claims.isEmpty(),
                () -> "carrier " + carrier.namedType() + " declares instances but no law battery was derived: " + instances);

        AlgebraTool.registerSample(carrier.tid(), this.sample());
        LOG.warn("validating %s: %d instance(s), claims %s", carrier.namedType(), instances.jvm().size(), claims);
        final Machine machine = Machine.current().push(f("algebra_" + MACHINES.incrementAndGet()));
        final AlgebraTool.Report report;
        try {
            report = AlgebraTool.analyzeType(carrier, claims);
        } finally {
            machine.pop();
        }
        assertTrue(report.ok(),
                () -> "carrier " + carrier.namedType() + " FAILS its own declared algebra " + claims + " — report " + report.toRec());
    }

    /**
     * Does the carrier's declared algebra bind this operation? The guard a hand-written interpretation asks.
     */
    protected boolean binds(final fURI operation) {
        return AlgebraTool.binds(this.carrier(), operation);
    }

    /**
     * Skip this interpretation unless the carrier declares every operation the row is about.
     */
    protected void requires(final fURI... operations) {
        for (final fURI operation : operations)
            assumeTrue(this.binds(operation),
                    () -> "carrier " + this.carrier().namedType() + " declares no " +
                            (null == operation ? null : operation.basePath()) + " operation");
    }

    /**
     * Write the probe into {@code *a} and READ the row as the equation it is: the tool's template, by hand.
     */
    protected void interpret(final String lhs, final String rhs) {
        final Machine machine = Machine.current().push(f("algebra_" + MACHINES.incrementAndGet()));
        try {
            machine.memory().write(f("a"), this.sample());
            final Obj left = ObjmtronSerializer.parse(lhs).apply();
            final Obj right = ObjmtronSerializer.parse(rhs).apply();
            assertTrue(AlgebraTool.equal(left, right),
                    () -> lhs + " != " + rhs + " (got " + left + " and " + right + " for " + this.carrier().namedType() + ")");
        } finally {
            machine.pop();
        }
    }

    /**
     * THE ADDITIVE-GROUP TEMPLATE, WRITTEN OUT — the equations the tool generates for a group's operation and its
     * inverse ({@code a + (-a) = 0}, …). Documentation; {@link #declaredInstancesEntailTheirLaws()} is the truth.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*a.zero() + *a.zero()                                                      % *a.zero()",
            "*a.zero().plus(*a).plus(*a.plus(*a.zero()))                                % *a.plus(*a)",
            "*a.zero().plus(*a)                                                         % *a",
            "*a.plus(*a.zero())                                                         % *a",
            "*a.plus(*a.neg())                                                          % *a.zero()",
            "*a.neg().plus(*a)                                                          % *a.zero()",
            "*a.minus(*a)                                                               % *a.zero()",
            "*a.zero().minus(*a)                                                        % *a.neg()",
    }, delimiter = '%')
    public void testPlusGroup(final String lhs, final String rhs) {
        this.requires(PLUS_INST_TID, NEG_INST_TID);
        this.interpret(lhs, rhs);
    }

    /**
     * THE MULTIPLICATIVE-GROUP TEMPLATE, WRITTEN OUT — {@code a·a⁻¹ = 1}, {@code 1/a = a⁻¹}, … (the row that wants the
     * numeric tolerance: {@code 23.5·(1/23.5)} is not exactly 1 in binary floating point).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*a.one().mult(*a.one())                                                    % *a.one()",
            "*a.one().mult(*a).mult(*a.mult(*a.one()))                                  % *a.mult(*a)",
            "*a.one().mult(*a)                                                          % *a",
            "*a.mult(*a.one())                                                          % *a",
            "*a.mult(*a.inv())                                                          % *a.one()",
            "*a.inv().mult(*a)                                                          % *a.one()",
            "*a.div(*a)                                                                 % *a.one()",
            "*a.one().div(*a)                                                           % *a.inv()",
    }, delimiter = '%')
    public void testMultGroup(final String lhs, final String rhs) {
        this.requires(MULT_INST_TID, INV_INST_TID);
        this.interpret(lhs, rhs);
    }

    /**
     * THE ADDITIVE-MONOID TEMPLATE, WRITTEN OUT — identity only ({@code 0 + a = a = a + 0}).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*a.zero().plus(*a.zero())                                                   % *a.zero()",
            "*a.zero().plus(*a)                                                          % *a",
            "*a.plus(*a.zero())                                                          % *a",
    }, delimiter = '%')
    public void testPlusMonoid(final String lhs, final String rhs) {
        this.requires(PLUS_INST_TID);
        this.interpret(lhs, rhs);
    }

    /**
     * THE MULTIPLICATIVE-MONOID TEMPLATE, WRITTEN OUT — {@code 1·a = a = a·1}.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*a.one().mult(*a.one())                                                   % *a.one()",
            "*a.one().mult(*a)                                                         % *a",
            "*a.mult(*a.one())                                                         % *a",
    }, delimiter = '%')
    public void testMultMonoid(final String lhs, final String rhs) {
        this.requires(MULT_INST_TID);
        this.interpret(lhs, rhs);
    }

    /**
     * THE POSET TEMPLATE, WRITTEN OUT — the one-element equations the tool's poset handler runs over a carrier that
     * declares an order ({@code a ≤ a}, {@code ¬ a < a}). The two-element ones (antisymmetry, the converses, and the
     * comparisons' faithfulness to the declared projection) need the partner, which only the tool holds.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*a.lte(*a)   % true",
            "*a.gte(*a)   % true",
            "*a.lt(*a)    % false",
            "*a.gt(*a)    % false",
    }, delimiter = '%')
    public void testPoset(final String lhs, final String rhs) {
        assumeTrue(TheoryHelper.instances(this.carrier()).models(f("poset")),
                () -> "carrier " + this.carrier().namedType() + " declares no poset");
        this.interpret(lhs, rhs);
    }

    ///
    /// parametric identities — the identity elements are instructions whose
    /// identity properties are realized at evaluation time, uniformly over
    /// every element of the ring.  The defining parametric law is element
    /// independence: one()/zero() do not depend on the element they are
    /// asked of (reynolds' parametricity / theorems-for-free style): a single
    /// polymorphic instruction covers what would otherwise require infinite
    /// enumeration (e.g. the universal diagonal relation for rel).
    ///
    @ParameterizedTest
    @CsvSource(value = {
            "*a.one().zero()                                                         % *a.zero()",
            "*a.zero().one()                                                         % *a.one()",
            "*a.zero().zero()                                                        % *a.zero()",
            "*a.mult(*a).one()                                                       % *a.one()",
            "*a.mult(*a).zero()                                                      % *a.zero()",
            "*a.one().mult(*a.zero())                                                % *a.zero()",
            "*a.mult(*a.zero())                                                      % *a.zero()",
            // zero-on-the-left annihilator (0*a = 0) is pinned per-conformer where it
            // renders canonically (Int/Lst green); rel splits the top-level zero render
            // (noobj vs noobj=>noobj) — see RelTest.testRelZeroSink + the canonical-zero note.

    }, delimiter = '%')
    public void testParametricIdentities(final String lhs, final String rhs) {
        this.requires(PLUS_INST_TID, MULT_INST_TID);
        this.interpret(lhs, rhs);
    }

    /**
     * Skip this row unless the carrier declares the operations its {@code needs} column names ({@code -} for none):
     * the coefficient laws hold for every carrier through {@code id()}, and only the rows that need a real operation
     * (a run that repeats, a span that stays on its instruction) ask for one.
     */
    protected void needs(final String operations) {
        for (final String operation : operations.trim().split(" +"))
            if (!"-".equals(operation))
                this.requires(M_ISA_INST_TID.extend(operation));
    }

    ///
    /// coefficients (Marko, 2026-11-10). A POINT, x{p}, is p of x at one address: a scalar on its element, the
    /// ring's +. A SPAN, {n}x, is x n times in a row, laid along an index axis: the ring's *. Each is tested on
    /// values (*a in a stream), instructions (id(), and a real operation where a law needs one) and types (what
    /// type() infers). The last test is how the two compose: the span exponentiates the point.
    ///

    /**
     * THE POINT — points add across a sum, multiply along a chain, and are central: a point floats to any place in a
     * chain (the floating coefficient theorem). A zero point annihilates.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // values: two copies of an obj are one obj with point 2, and points add across a sum (a branch, the ring's +)
            "*a.branch(id(),id())                            % *a.id{2}()                                  % -",
            "*a.branch(id{2}(),id{3}())                      % *a.id{5}()                                  % -",
            "*a.id{1}()                                      % *a                                          % -",
            // instructions: points multiply along a chain, commute, and float to any place in it
            "*a.id{2}().id{3}()                              % *a.id{6}()                                  % -",
            "*a.id{2}().id{3}()                              % *a.id{3}().id{2}()                          % -",
            "*a.id{3}().id()                                 % *a.id().id{3}()                             % -",
            "*a.plus{3}(*a)                                  % *a.plus(*a).id{3}()                         % plus",
            "*a.id{3}().plus(*a)                             % *a.plus{3}(*a)                              % plus",
            "*a.id{0}()                                      % noobj                                       % -",
            // types: the inferred type carries the point, and points multiply in it
            "*a.id{2}().id{3}().type()                       % *a.id{6}().type()                           % -",
            "*a.branch(id(),id()).type()                     % *a.id{2}().type()                           % -",
            "*a.id().type()                                  % *a.type()                                   % -",
    }, delimiter = '%')
    public void testPointCoefficient(final String lhs, final String rhs, final String needs) {
        this.needs(needs);
        this.interpret(lhs, rhs);
    }

    /**
     * THE SPAN — a run is its instruction repeated, {0} is no step at all, runs add along a chain, and a span stays on
     * the instruction it is written on: spans are not central. A value is idempotent ({@code v.v = v}), so a value's
     * run is the value.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // values: a value applied to a value is the value, so its run is itself. Read left to right and greedy
            // (Marko), {2}*a is {2}from(a), the run from(a).from(a), not a point on the value
            "*a.*a                                           % *a                                          % -",
            "*a.*a.*a                                        % *a                                          % -",
            "{2}*a                                           % *a                                          % -",
            "{2}*a                                           % *a.*a                                       % -",
            // instructions: {0} is no step, {1} is one, and runs add along a chain
            "*a.{0}id()                                      % *a                                          % -",
            "*a.{1}id()                                      % *a.id()                                     % -",
            "*a.{0}plus(*a)                                  % *a                                          % plus",
            "*a.{3}plus(*a)                                  % *a.plus(*a).plus(*a).plus(*a)               % plus",
            "*a.{2}plus(*a).{3}plus(*a)                      % *a.{5}plus(*a)                              % plus",
            // a span stays on its instruction
            "*a.{2}plus(*a).mult(*a)                         % *a.plus(*a).plus(*a).mult(*a)               % plus mult",
            "*a.plus(*a).{2}mult(*a)                         % *a.plus(*a).mult(*a).mult(*a)               % plus mult",
            // types: the inferred type follows the run, and a run of the identity keeps the type
            "*a.{2}plus(*a).type()                           % *a.plus(*a).plus(*a).type()                 % plus",
            "*a.{3}id().type()                               % *a.type()                                   % -",
            "*a.{0}id().type()                               % *a.type()                                   % -",
    }, delimiter = '%')
    public void testSpanCoefficient(final String lhs, final String rhs, final String needs) {
        this.needs(needs);
        this.interpret(lhs, rhs);
    }

    /**
     * THE POINT AND THE SPAN — a point is parallel, a span serial (Marko, 2026-11-17): {@code {n}x{p}} is p lanes of the
     * n-step run, {@code p·xⁿ}, the point applied once, as map and a trailing id carry it, so {@code {n}x{p}} is
     * {@code {n}x.id{p}()} and {@code map{p}(x.….x)}. Only a run of a sum compounds, every step of it a branch:
     * {@code {n}branch(x,x)} is {@code 2ⁿxⁿ}, Theorem 7's {@code (cx)ⁿ = cⁿxⁿ}. A zero run is the identity with the point
     * kept, so a zero point annihilates whatever the span, and a span does not distribute over a branch.
     */
    @ParameterizedTest
    @CsvSource(value = {
            // the point is applied once, on values and in the inferred type: lanes of a run, never a run of lanes
            "*a.{2}id{3}()                                   % *a.id{3}()                                  % -",
            "*a.{2}id{3}().type()                            % *a.id{3}().type()                           % -",
            "*a.{2}plus{3}(*a)                               % *a.plus(*a).plus(*a).id{3}()                % plus",
            "*a.{2}plus{3}(*a)                               % *a.map{3}(plus(*a).plus(*a))                % plus",
            // the point floats to the end of the run: on the run, on its last step, or on the spanned step, it is one
            "*a.{2}id().id{3}()                              % *a.id{3}()                                  % -",
            "*a.plus(*a).plus{3}(*a)                         % *a.plus(*a).plus(*a).id{3}()                % plus",
            "*a.{3}id{2}()                                   % *a.id{2}()                                  % -",
            "*a.{3}id{2}().type()                            % *a.id{2}().type()                           % -",
            "*a.branch({3}id(),{3}id())                      % *a.id{2}()                                  % -",
            // a run of a sum compounds, every step of it a branch (Theorem 7)
            "*a.{2}branch(id(),id())                         % *a.id{4}()                                  % -",
            "*a.{3}branch(id(),id())                         % *a.id{8}()                                  % -",
            // a zero run is the identity with its point kept, so a zero point annihilates whatever the span
            "*a.{0}id{3}()                                   % *a.id{3}()                                  % -",
            "*a.{0}plus{3}(*a)                               % *a.id{3}()                                  % plus",
            "*a.{0}id{0}()                                   % noobj                                       % -",
            // a range takes the point on each of its runs, the zero run too
            "*a.{0,1}plus{3}(*a)                             % *a.branch(id(),plus(*a)).id{3}()            % plus",
            // a span does not distribute over a branch: the square of a sum keeps its cross terms
            "*a.{2}branch(plus(*a),id())                     % *a.branch(plus(*a).plus(*a),plus(*a),plus(*a),id())   % plus",
    }, delimiter = '%')
    public void testPointSpanCoefficient(final String lhs, final String rhs, final String needs) {
        this.needs(needs);
        this.interpret(lhs, rhs);
    }

}
