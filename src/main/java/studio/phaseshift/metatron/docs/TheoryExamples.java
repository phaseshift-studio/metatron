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

package studio.phaseshift.metatron.docs;

import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.docs.DocsUtil.esc;

/** Reading notes and small examples. Signatures, inheritance and rules come from the registered types. */
final class TheoryExamples {
    private TheoryExamples() {
    }

    static String introduction(final String name) {
        return switch (name) {
            case "magma" -> "Combine two elements and stay in the same carrier.";
            case "monoid" -> "Regroup an ordered reduction. An empty part contributes the identity.";
            case "commutative_monoid" -> "Combine partial results in the order they arrive.";
            case "group" -> "Undo a contribution by applying its inverse on the appropriate side.";
            case "commutative_group" -> "Reorder contributions and retract any one of them.";
            case "rig" -> "Add alternatives and multiply choices across independent stages.";
            case "ring" -> "Add negative contributions to cancel earlier ones.";
            case "field" -> "Divide by any nonzero element. Multiplication commutes.";
            case "polynomial" -> "Expand a sum into independent monomials and factor it back.";
            case "tensor" -> "Reverse a product by taking the converse of its factors in reverse order.";
            case "near_ring" -> "Distribute on the left. The right side needs a separate argument.";
            case "poset" -> "Compare elements without requiring every pair to be comparable.";
            case "semilattice" -> "Merge unordered contributions without counting duplicates.";
            case "lattice" -> "Combine two elements by their greatest lower bound or least upper bound.";
            case "bounded_lattice" -> "Supply a greatest and a least element for empty meets and joins.";
            case "boolean" -> "Complement a value and combine alternatives with AND and OR.";
            case "graph" -> "Follow incidence between vertices and edges, counting both ends of a loop.";
            case "directed_graph" -> "Distinguish the tail and head of every edge.";
            case "directed_labeled_graph" -> "Select edges by their labels before following them.";
            case "boolean_graph" -> "Allow at most one edge for each ordered pair of vertices.";
            case "action" -> "Combine scalars by addition or multiplication and apply them to a carrier.";
            case "right_monoid_action" -> "Apply two successive actions as one, in execution order.";
            case "monoid_action" -> "Apply the same action before or after adding values.";
            default -> "Inspect the roles and laws declared by this theory.";
        };
    }

    static String law(final String name) {
        return law(name, "");
    }

    static String law(final String name, final String theory) {
        final String consequence = switch (name) {
            case "monoidic" -> "Regroup a reduction without reordering its inputs.";
            case "magmadic" -> "Use a result as the next operand.";
            case "unit" -> "Identify a value that leaves an input unchanged.";
            case "inverse" -> "Cancel a value against its inverse.";
            case "commutative" -> "Exchange the operands of the specified operation.";
            case "absorbing" -> "A known absorbing value can determine the result.";
            case "left_distributive" -> "Apply a common left factor to each summand.";
            case "right_distributive" -> "Apply a common right factor to each summand.";
            case "idempotent" -> "Merging a value with itself leaves it unchanged.";
            case "absorption" -> "Remove a redundant meet inside a join, or the dual expression.";
            case "involution" -> "Two successive applications cancel.";
            case "complement" -> "Combine a value and its complement to reach a bound.";
            case "poset" -> "Use the declared comparison to identify bounds.";
            case "incidence" -> "Count incident edges from either end.";
            case "directed_incidence" -> "Replace one adjacency step with two incidence steps.";
            case "labeled_incidence" -> "Restrict a traversal to matching labels.";
            case "boolean_adjacency" -> "Represent each adjacency count by a single bit.";
            case "action" -> "Compose successive actions in scalar order.";
            case "injective" -> "Recover equality of inputs from equality of outputs.";
            case "orthogonal" -> "Inspect one summand without interference from another.";
            case "anti_distributive" -> "Reverse a path by reversing its steps and their order.";
            default -> "";
        };
        final String equation = switch (name) {
            case "monoidic" -> "(a · b) · c = a · (b · c)";
            case "idempotent" -> "a · a = a";
            case "action" -> "(x · s) · t = x · (s ∘ t)";
            case "unit" -> theory.endsWith("action") ? "x · e = x, where e is the scalar identity." : InstSetDocGenerator.lawDoc(Law.unit);
            default -> InstSetDocGenerator.lawDoc(Law.valueOf(name));
        };
        return "<p>" + esc(consequence) + "</p><div class=\"equation\">" + esc(equation) + "</div>";
    }

    static String illustration(final String name) {
        final String question = switch (name) {
            case "magma", "monoid", "commutative_monoid" -> "What changes when operands are regrouped or reversed?";
            case "group", "commutative_group" -> "How does an inverse cancel a contribution?";
            case "graph", "directed_graph", "directed_labeled_graph", "boolean_graph" -> "How many times does a traversal reach the same vertex?";
            case "poset", "semilattice", "lattice", "bounded_lattice" -> "Where do two subsets meet and join?";
            case "boolean" -> "What happens when a value is complemented?";
            case "action", "right_monoid_action", "monoid_action" -> "How do successive actions combine?";
            case "tensor" -> "What happens when a path is reversed?";
            case "polynomial" -> "How does a product expand into monomials?";
            case "rig", "ring", "near_ring", "field" -> "What happens when a factor is distributed?";
            default -> "";
        };
        if (question.isEmpty()) return "";
        final String counterexample = name.equals("monoid") || name.equals("commutative_monoid")
                ? "<details><summary>Counterexample · string concatenation</summary>"
                + "<p>Concatenation preserves order. Reversing ‘a’ and ‘b’ gives ‘ba’ instead of ‘ab’. "
                + "The stronger commutative monoid claim fails.</p>"
                + evaluate("commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/str&dom=/m/str>,id=>''].verify(carrier=>[str::T],sample=>[['a','b']])", false)
                + "</details>" : "";
        final String sample = switch (name) {
            case "magma" -> "magma_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>].verify(carrier=>[int::T],sample=>[[1,2]])";
            case "semilattice" -> "semilattice_theory::[op=>!*</m/inst/plus?rng=/m/bool&dom=/m/bool>].verify(carrier=>[bool::T],sample=>[[false,true]])";
            case "commutative_monoid" -> "commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0].verify(carrier=>[int::T],sample=>[[2,3]])";
            case "commutative_group" -> "commutative_group_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0,inv=>!*</m/inst/neg?rng=/m/int&dom=/m/int>].verify(carrier=>[int::T],sample=>[[-2,0,3]])";
            default -> "";
        };
        return "<section class=\"example\" data-example=\"" + esc(name) + "\" hidden><h2>" + question
                + "</h2><div class=\"controls\"></div><div class=\"figure-area\" aria-live=\"polite\"></div></section>" + counterexample
                + (sample.isEmpty() ? "" : "<details><summary>Check an example instance</summary>" + evaluate(sample, true) + "</details>");
    }

    static String check(final String address, final String form) {
        final String args = switch (address + "/" + form) {
            case "/m/int/add_monoid", "/m/int/mul_monoid", "/m/int/add_group", "/m/int/poset" -> "[int::T],sample=>[[2,3]]";
            case "/m/int/ring" -> "[int::T],sample=>[[-2,0,3]]";
            case "/m/str/add_monoid" -> "[str::T],sample=>[['a','b']]";
            case "/m/real/field" -> "[real::T],sample=>[[0.0,0.5,4.0]]";
            case "/m/bool/boolean" -> "[bool::T],sample=>[[false,true]]";
            case "/m/rel/lattice" -> "[rel{**}::T],sample=>[[(a=>b),{-1}(b=>c),{a=>b,b=>c}]]";
            case "/m/uri/ring_a", "/m/uri/shuffle_ring" -> "[uri::T],sample=>[[</a/b>,</c/d>]]";
            case "/m/rec/tensor" -> "[rec::T],sample=>[[[a=>b],[b=>c]]]";
            case "/m/uri/monoid_action_a" -> "[uri::T,int::T],sample=>[[<a/b>,<c/d>],[0,1]]";
            case "/m/int/right_monoid_action" -> "[int::T,int::T],sample=>[[2,3],[0,1]]";
            default -> "";
        };
        final String query = "*" + address + "?decq.>>theory/" + form;
        return args.isEmpty() ? "<details><summary>Inspect this declaration</summary><pre><code class=\"language-mtron\">"
                + esc(query) + "</code></pre></details>" : evaluate(query + ".verify(carrier=>" + args + ")", true);
    }

    private static String evaluate(final String expression, final boolean expected) {
        final Obj result = Obj.Helper.construct(Machine.parse(expression)).apply();
        if (!result.isBool() || result.boolValue() != expected)
            throw MTronException.of("theory example %s expected %s, got %s", expression, expected, result);
        return "<div class=\"check\"><strong>verify() → " + expected + "</strong> · checked on the supplied samples"
                + "<pre><code class=\"language-mtron\">" + esc(expression) + "</code></pre></div>";
    }

    static String reading(final String name) {
        final String article = switch (name) {
            case "tensor", "polynomial" -> "tensor-product-computing-machine";
            case "action", "monoid_action", "right_monoid_action" -> "functional-uri";
            case "graph", "directed_graph", "boolean_graph", "directed_labeled_graph" -> "graph-traversal-rings";
            case "ring", "field", "rig", "near_ring" -> "parametric-identities-in-ring-theory";
            default -> "stream-ring-theory";
        };
        return "<section class=\"links\"><a href=\"../tractatus/type.html#sec-algebras\">Algebras in the Tractatus</a>"
                + "<a href=\"../articles/" + article + ".html\">" + article.replace('-', ' ') + "</a></section>";
    }
}
