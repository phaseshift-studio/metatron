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

package studio.phaseshift.metatron.isa.m.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;

/**
 * THE PREFIX TABLE IS THE INSTRUCTION SET'S, because a MOUNT is what gives the name: {@code import(/m/math, math)} is
 * one act, and it produces both the vocabulary and the shorthand. Memory holds no part of it, which is why the table
 * answers at {@code *<::instset/prefix>} and nowhere else.
 * <p>
 * The rows below are the live form of the (never-subclassed, therefore never-run) {@code AbstractRouterTest}: a
 * prefixed written form denotes exactly what its aligned form denotes, and the short name inside the prefix is placed by
 * memory's redirect — {@code math:cos} is {@code /m/math/inst/cos}, not {@code /m/math/cos}.
 */
public class InstSetPrefixTest extends AbstractMetatronTest {

    @TestData(
            value = {"import(/m/math,math)"},
            oneTime = true)
    @ParameterizedTest
    @CsvSource(
            value = {
                "math:pi       | /m/math/pi", // a const lives directly under /m/math/
                "math:e        | /m/math/e",
                "math:e{3}     | /m/math/e{3}",
                "math:cos      | /m/math/inst/cos", // an inst lives under /m/math/inst/ — the redirect places it
                "math:inst/cos | /m/math/inst/cos", // a full path — naive extension under the prefix's root
            },
            delimiter = '|')
    void testTheWrittenFormDenotesTheAlignedAddress(final String small, final String big) {
        assertEquals(Machine.read(f(big)), Machine.read(f(small)), small + " denotes " + big);
    }

    /**
     * BOTH DIRECTIONS OF THE TABLE'S LIFE: a name binds, the binding is addressable where it is kept, and unbinding is
     * the universal close — after it the written form denotes nothing rather than denoting somewhere else.
     */
    @TestData(
            value = {"import(/m/math,math)"},
            oneTime = true)
    @Test
    void testTheTableIsAddressableAndRetractable() {
        final fURI tag = f("tag");
        final InstSet isa = Machine.current().instset();
        isa.registerPrefix(tag, f("/m/math"));
        try {
            assertEquals(Machine.read(f("/m/math/pi")), Machine.read(f("tag:pi")));
            // THE TABLE ANSWERS WHERE IT LIVES — the instset's own rec, not memory's
            final Obj table = Machine.read(f("::instset/prefix"));
            assertTrue(table.isRec(), "the prefix table is the instset's: " + table);
            assertEquals(f("/m/math"), table.asRec().at(uri("tag")).uriValue());
        } finally {
            isa.unregisterPrefix(tag);
        }
        assertTrue(Machine.read(f("tag:pi")).isNoObj(), "an unbound name denotes nothing");
    }

    /**
     * THE SAME TWO PROPERTIES AS THE NETWORK'S NAMES: the substitution carries the qualifiers, and a second pass is
     * the identity — which is what lets every boundary align defensively. The coefficient is the one most easily
     * lost: the table supplies the ROOT, never the multiplicity the caller wrote.
     */
    @TestData(
            value = {"import(/m/math,math)"},
            oneTime = true)
    @ParameterizedTest
    @CsvSource(
            value = {
                "math:e{3}   | /m/math/e{3}",
                "math:cos    | /m/math/inst/cos",
            },
            delimiter = '|')
    void testTheAlignmentIsIdempotentAndKeepsTheCoefficient(final String small, final String big) {
        final fURI once = Machine.Helper.align(Machine.current(), f(small));
        assertEquals(f(big), once, small + " denotes " + big);
        assertEquals(
                once,
                Machine.Helper.align(Machine.current(), once),
                "align is the identity on an aligned address: " + small);
    }

    /**
     * A TYPE IS NAMED BY THE FEWEST LAST SEGMENTS NO OTHER TYPE OF ITS SET ENDS IN (Marko, 2026-12-27): /deep/person/prop
     * and /deep/software/prop both end in prop, so each is named by its last two, and reads and writes by them, while
     * /deep/person keeps its last one. A row is {@code short name | the address it names}.
     */
    @TestData(
            value = {"/m/instset::[pattern=>/deep/#,type=>[uri::T@/deep/person,rec::T@/deep/person/prop,"
                    + "rec::T@/deep/software/prop]]@/deep"},
            oneTime = true)
    @ParameterizedTest
    @CsvSource(
            value = {
                "person/prop   | /deep/person/prop",
                "software/prop | /deep/software/prop",
                "person        | /deep/person",
            },
            delimiter = '|')
    void testATypeIsNamedByItsFewestUnsharedSegments(final String small, final String big) {
        assertEquals(f(big), Machine.current().memory().redirect(f(small), true), small + " names " + big);
        assertEquals(f(small), Machine.current().memory().redirect(f(big), false), big + " is written " + small);
    }

    /**
     * A PREFIX IS REGISTERED BY THREE PARAMETERS (Marko, 2026-12-27): the uri, the prefix value and the depth, counted
     * from the uri's end, at which the value stands, so /deep/person/prop at depth 2 under {@code dp} is
     * {@code dp:person/prop}, and unregistered it names nothing.
     */
    @TestData(
            value = {"/m/instset::[pattern=>/deep/#,type=>[uri::T@/deep/person,rec::T@/deep/person/prop,"
                    + "rec::T@/deep/software/prop]]@/deep"},
            oneTime = true)
    @Test
    void testAPrefixValueStandsAtItsDepth() {
        final fURI big = f("/deep/person/prop");
        Machine.current().memory().registerPrefix(big, "dp", 2);
        try {
            assertEquals(big, Machine.current().memory().redirect(f("dp:person/prop"), true));
        } finally {
            Machine.current().memory().unregisterPrefix(big, "dp", 2);
        }
        assertEquals(f("dp:person/prop"), Machine.current().memory().redirect(f("dp:person/prop"), true),
                     "an unregistered name names only itself");
    }

    /**
     * A CLOSED SET UNNAMES ITS TYPES BY THE NAMES IT GAVE THEM: person/prop is unnamed as person/prop, the name it was
     * registered by, so after the close it names nothing. The set is declared in a frame of its own, whose memory holds
     * its names.
     */
    @Test
    void testAClosedSetUnnamesItsTypesByTheirNames() {
        final Machine child = Machine.current().push(f("~::isa_close_names::"));
        try {
            Machine.parse("/m/instset::[pattern=>/shut/#,type=>[rec::T@/shut/person/prop,rec::T@/shut/software/prop]]@/shut")
                    .apply(noobj());
            assertEquals(f("/shut/person/prop"), child.memory().redirect(f("person/prop"), true));
            ((InstSet) child.memory().findSpace(f("/shut/person/prop"))).close();
            assertEquals(f("person/prop"), child.memory().redirect(f("person/prop"), true),
                         "a closed set's type names nothing");
        } finally {
            child.pop();
        }
    }

    /**
     * THE CHILD'S ACCESS POINT SHOWS WHAT RESOLUTION SEES: the EFFECTIVE table, own rows shadowing the enclosing machine's.
     * A level that binds one name still shows every name it inherits, because an access point that showed only the own table
     * would disagree with {@code alignPrefix}'s traversal in exactly the place a reader checks it.
     */
    @TestData(
            value = {"import(/m/math,math)"},
            oneTime = true)
    @Test
    void testTheChildAccessPointShowsTheEffectiveTable() {
        final Machine root = Machine.current();
        final String name = "prefixprobe" + Math.abs(RANDOM.nextInt(1_000_000));
        final Machine child = root.push(f("~::" + name + "::"));
        try {
            Machine.current(child);
            child.instset().registerPrefix(f("childprobe"), f("/m/math"));
            // THE CHILD'S ACCESS POINT, not the root's: the component lives under the machine's own address.
            final fURI address = f("::" + name + "::instset/prefix");
            final Obj table = Machine.read(address);
            assertTrue(table.isRec(), "the child access point answers a table: " + table);
            assertEquals(f("/m/math"), table.asRec().at(uri("math")).uriValue(), "the inherited row is visible");
            assertEquals(
                    f("/m/math"), table.asRec().at(uri("childprobe")).uriValue(), "the child's own row is visible");
        } finally {
            Machine.current(child);
            child.pop();
            Machine.current(root);
        }
    }
}
