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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.furi.fURI;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * The signature axis of a law: every {@link Law} constant answers the fURI signature of the thing it is a law about
 * ({@link Law#wrt()}) — "with respect to".
 * <p>
 * A law is a statement about a <em>structure</em> of operation on a set, so the signature is the structure and nothing else:
 * a binary operation on a carrier declares one operand type, an operation on the carrier with no operand types
 * declared declares none — that written form is ARITY-AGNOSTIC, so it covers an element law and an operation at any
 * arity — a relation answers a {@code bool}, a fold consumes many copies, and an effect or a form law has no
 * operation on a carrier to point at.
 * <p>
 * This is a pure enum test: nothing here leaves the fURI layer. The two properties that matter
 * are that the table is COMPLETE (no constant is left without a signature) and that every written form is one the parser
 * accepts and renders back byte for byte, the {@code args=[...]} component included: these uris are meant to be
 * compared against an instruction's contract, so a written form the parser cannot round trip would be a claim nobody could
 * read.
 */
public class LawTest extends AbstractMetatronTest {

    /**
     * The whole table, one row per constant — the audit list. Each expectation is the signature verbatim, so a
     * reclassification is a deliberate edit to a readable line rather than a silent change of behavior. The
     * components are in the canonical query order ({@code rng}, then {@code dom}, then {@code args}) because that is
     * the order {@link fURI#qString()} renders — the one the shorthand {@code inst?rng<=dom(args)} reads in.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // an OPERATION on the carrier: a binary op OR a fold. The arity is a claim, so both structures are named
            // and the arity-agnostic written form is deliberately absent — a commutative neg or a monoidic element is
            // a category error, not an example.
            // an action reads two sorts too, scalars acting on a carrier (A × S → A, Marko 2026-12-10)
            "action                 % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A{*} | inst?rng=A&dom=A&args=[S]",
            "window                 % inst?rng=A{*}&dom=A{*}&args=[int] | inst?rng=A{*}&dom=A{*}&args=[int,code]",
            "injective              % inst?rng=B&dom=A",
            "causal                 % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A{*}",
            "commutative            % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A{*}",
            "magmadic               % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A{*}",
            "monoidic               % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A{*}",
            // a binary operation on the carrier — A × A → A: the laws that read an operand equation
            "anti_distributive      % inst?rng=A&dom=A&args=[A]",
            "complement             % inst?rng=A&dom=A&args=[A]",
            "inverse                % inst?rng=A&dom=A&args=[A]",
            "left_distributive      % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A&args=[S]",
            "modular                % inst?rng=A&dom=A&args=[A]",
            "right_distributive     % inst?rng=A&dom=A&args=[A] | inst?rng=A&dom=A&args=[S]",
            // the carrier to itself, the arity stated only by `args` — an ELEMENT law, or a law whose claims
            // span arities: no `args` key at all is the arity-agnostic written form
            "absorbing              % inst?rng=A&dom=A",
            "idempotent             % inst?rng=A&dom=A",
            "involution             % inst?rng=A&dom=A",
            "unit                   % inst?rng=A&dom=A",
            // a relation on the carrier — A × A → bool
            "poset                  % inst?rng=bool&dom=A&args=[A]",
            // a graph's steps over its two sorts, vertices V and edges E (Marko, 2026-12-28): a vertex's adjacent vertices,
            // its incident edges and an edge's incident vertices, a labeled step called with zero or more labels L, and an
            // edge's one label
            "incidence              % inst?rng=V{*}&dom=V | inst?rng=E{*}&dom=V | inst?rng=V{*}&dom=E",
            "directed_incidence     % inst?rng=V{*}&dom=V | inst?rng=E{*}&dom=V | inst?rng=V{*}&dom=E",
            "labeled_incidence      % inst?rng=V{*}&dom=V&args=[L{*}] | inst?rng=E{*}&dom=V&args=[L{*}] | inst?rng=V{*}&dom=E&args=[L{*}] | inst?rng=L&dom=E",
            "boolean_adjacency      % inst?rng=V{*}&dom=V",
            // a fold — A{*} → A: the reducer's distributivity, and the closure it iterates
            "semi_right_distributive% inst?rng=A&dom=A{*}",
            // a form law — about an instruction's form, not an operation on a carrier
            "floatable              % inst",
            "blocked                % inst",
            "partial                % inst",
            "once                   % inst",
            // an effect — no carrier at all
            "pure                   % obj",
    })
    void lawAnswersItsSignature(final Law law, final String expected) {
        // the admissible SET: structures are separated by `|`, most specific first
        final List<fURI> signatures = law.wrt();
        final List<String> expectedSignatures = java.util.Arrays.stream(expected.split("\\|")).map(String::trim).toList();
        assertFalse(signatures.isEmpty(), law + " answers no signature");
        assertEquals(expectedSignatures, signatures.stream().map(fURI::toString).toList(),
                law + " answers a different set of structures");
        for (final fURI signature : signatures) {
            final String rendered = signature.toString();
            assertEquals(rendered, f(rendered).toString());   // the table itself is parseable, written as written
            // the args component, which is where the operand types live, survives the parser
            final List<String> expectedArgs = rendered.contains("args=[")
                    ? List.of(rendered.substring(rendered.indexOf("args=[") + "args=[".length(), rendered.lastIndexOf(']')).split(","))
                    : List.<String>of();
            assertEquals(expectedArgs, argText(signature.args()));
            assertEquals(argText(signature.args()), argText(f(rendered).args()));
        }
    }

    /**
     * The table is COMPLETE, and every entry obeys the canonical written form rules: the carrier is the poly variable
     * {@code A} (never {@code #}, which would flip {@link fURI#hasPattern()} for a query value), no {@code args} key is
     * written when there are no arguments, and a uri carrying arguments writes exactly one {@code args=[...]} key.
     */
    @Test
    void everyLawAnswersASignature() {
        for (final Law law : Law.values()) {
            assertFalse(law.wrt().isEmpty(), law + " answers no signature");
            for (final fURI signature : law.wrt()) {
            final String rendered = signature.toString();
            assertFalse(rendered.contains("#"), law + " writes its carrier with #, which flips hasPattern()");
            assertFalse(signature.hasPattern(), law + " should declare no wildcard: " + rendered);
            assertFalse(rendered.contains("args=[]"), law + " writes an empty args component: " + rendered);
            assertFalse(rendered.contains("args=]"), law + " writes a malformed args component: " + rendered);
            assertEquals(signature.hasArgs(), rendered.contains("args=["),
                    law + " carries args off the table: " + rendered);
            assertEquals(signature.hasArgs() ? 1 : 0, countArgsKeys(rendered),
                    law + " writes the wrong number of args keys: " + rendered);
            // the parser is the judge: parse, render, parse again -- every form must be stable
            final fURI parsed = f(rendered);
            assertEquals(rendered, parsed.toString(), law + " does not render back as written: " + rendered);
            assertEquals(rendered, f(parsed.toString()).toString(),
                    law + " is not stable across a second parse: " + rendered);
            assertEquals(argText(signature.args()), argText(parsed.args()),
                    law + " loses its argument types: " + rendered);
            }
        }
    }

    /**
     * A fold is written with the many-copies coefficient on its DOMAIN and none on its range — the one place a
     * signature states how many of the carrier arrive, so it is asserted apart from the table's arity cases.
     */
    @Test
    void aFoldConsumesManyAndAnswersOne() {
        assertEquals("A{*}", Law.semi_right_distributive.wrt().getFirst().dom().toString());
        assertEquals("A", Law.semi_right_distributive.wrt().getFirst().rng().toString());
        // the copies ARE the coefficient, so the argument list is empty
        assertEquals(List.<String>of(), argText(Law.semi_right_distributive.wrt().getFirst().args()));
    }

    private static List<String> argText(final List<fURI> args) {
        return args.stream().map(fURI::toString).toList();
    }

    private static int countArgsKeys(final String furi) {
        int count = 0;
        for (final String component : furi.substring(furi.indexOf('?') + 1).split("&"))
            if (component.startsWith("args="))
                count++;
        return count;
    }
}
