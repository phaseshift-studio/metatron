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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.AbstractObjTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer.parse;

/**
 * Contract resolution across a refinement: a contract is declared once, at the most general pair of endpoints
 * it can honour, and a query traversals each endpoint's path to the root to find it. {@code nat}'s path is
 * nat -> int -> #, so a nat on either side of {@code plus} resolves to the int contract — a refined query
 * widens to the contract, it never resolves to nothing and never displaces the nominal pair.
 * <p>
 * This boots every inst set ({@code #}): with only the IO isa loaded the nat-qualified reads resolve to
 * nothing at all, because the type those queries name does not exist yet — so the boot is part of the case,
 * not incidental. It lives beside {@link LatticeReadTest}, its admission-facing peer.
 */
public class ContractResolutionTest extends AbstractObjTest {

    @BeforeAll
    public static void importAllInstSets() {
        InstSet.importInstSet(f("#"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "*plus?nat<=nat % both endpoints refined — nat -> int -> # on both sides",
            "*plus?nat<=int % a nat rng with an int dom",
            "*plus?int<=nat % a nat dom with an int rng",
            "*plus?int<=int % the nominal pair — widened queries must not displace it",
    }, delimiter = '%')
    void testPlusResolvesToTheIntContract(final String read, final String why) {
        final List<Obj> resolved = parse(read).apply().stream().toList();
        assertEquals(1, resolved.size(), why);
        final Inst contract = resolved.getFirst().asInst();
        assertEquals(f("/m/int"), contract.tid().dom(), why);
        assertEquals(f("/m/int"), contract.tid().rng(), why);
    }

    /**
     * A READ ANSWERS THE WINNER, NEVER A CONTRACT IT OUTRANKS (Marko, 2026-12-02): the candidates are gathered from
     * every set of the union (datetime's cast is the math set's, uri's own is /m's), and the ranking is taken over all
     * of them. {@code as?uri<=uri} is admitted for {@code as?datetime<=uri}, as uri lies on datetime's path, and the
     * exact contract outranks it; int's own comparison outranks the generic one every declared order shares.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "*as?datetime<=uri % /m/uri % /m/math/datetime % the exact rng outranks uri's own cast, which datetime's path admits",
            "*gt?bool<=int     % /m/int % /m/bool          % int's own comparison outranks the generic one",
            // >> ON A URI IS ITS OWN INSTRUCTION (Marko, 2026-12-27: "uri's >> should be a different instruction, not part
            // of the big rshift switch-style method so that it can have different laws applied to it"): the traversal of
            // the uri graph is uri's contract of rshift, and datetime's field selection is datetime's
            "*rshift?uri{*}<=uri % /m/uri          % /m/uri{*} % the uri graph's traversal is uri's own rshift, which outranks the generic one",
            "*rshift?<=datetime  % /m/math/datetime % #{*}     % datetime's field selection is its own rshift, which outranks uri's traversal on datetime's path",
    }, delimiter = '%')
    void testAReadAnswersOnlyTheWinningContract(final String read, final String dom, final String rng, final String why) {
        final List<Obj> resolved = parse(read).apply().stream().toList();
        assertEquals(1, resolved.size(), why + ", got " + resolved);
        assertEquals(f(dom), resolved.getFirst().asInst().tid().dom(), why);
        assertEquals(f(rng), resolved.getFirst().asInst().tid().rng(), why);
    }

    /**
     * A PATTERNED READ IS ANSWERED WHOLE: {@code /m/inst/+} names every family at once, and a ranking is one family's, so
     * int's own contracts answer beside the ones int reaches up its path (a root or generic dom), as the category's
     * morphed_to and the console's completion read them.
     */
    @Test
    void testAPatternedReadAnswersEveryFamilyWhole() {
        final List<Inst> contracts = Machine.read(f("/m/inst/+").dom(f("/m/int"))).stream()
                .filter(Obj::isObjInst).map(Obj::asInst).toList();
        assertTrue(contracts.stream().anyMatch(contract -> f("/m/int").equals(contract.tid().dom())),
                "int's own contracts answer, got " + contracts);
        assertTrue(contracts.stream().anyMatch(contract -> !f("/m/int").equals(contract.tid().dom())),
                "and so do the contracts int reaches up its path, got " + contracts);
    }
}
