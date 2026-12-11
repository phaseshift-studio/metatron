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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE SCALARS' PRODUCT IS EXACT OR NULL (2026-12-11). {@link AlgebraTool#compose} answers the product an action's law
 * reads, {@code x·(st)}, and null where the masks do not compose. Each row is two masks and the product they compose
 * to, or {@code null}. A product is held to the law, {@code (x·s)·t = x·(st)}, on uris of one, two and three
 * positions, a branched position, a route, a branch marker and a query.
 */
public class AlgebraToolComposeTest extends AbstractMetatronTest {

    private static final List<fURI> CARRIERS = List.of(f("/a"), f("/a/b"), f("/a/b/c"), f("/a/{b,d}/c"),
            f("//0//1/a/b"), f("a/b/"), f("/a/b?q=1"));

    @ParameterizedTest
    @CsvSource(value = {
            // AlgebraTool's own masks: a replacement and a brace of code, a match and a deletion, then a replacement
            // and a run that keeps whatever the brace answered
            "[e,{plus(<f>),?(<b>),<>}]   % [g,{*}_]              % [g,{plus(<f>),?(<b>),<>}]",
            // under a keep the second's slot stands; a segment the second keeps stands
            "[_,e]                       % [g,_]                 % [g,e]",
            "[_,_]                       % [plus(<f>),?(<b>)]    % [plus(<f>),?(<b>)]",
            // over a segment the second's value stands, a brace of values as well
            "[e,_]                       % [g,_]                 % [g,_]",
            "[1,_]                       % [{g,<h/k>},_]         % [{g,<h/k>},_]",
            // past a slot that moves positions the second keeps the rest with a run
            "[<p/q>]                     % [{*}_]                % [<p/q>]",
            "[<>,e]                      % [_,{*}_]              % [<>,e]",
            // a keep of one position would cut what the first lengthened
            "[<p/q>]                     % [_]                   % null",
            // code, a match or a type over a segment answers by the segment
            "[e,_]                       % [{plus(<f>),<x>},_]   % null",
            "[e,_]                       % [?(<e>),_]            % null",
            "[e,_]                       % [uri::T,_]            % null",
            // a sub-word moves the second's later slots
            "[_,e]                       % [{[g,_],k},_]         % null",
            // a first slot that spells no one segment: the empty str deletes, a query rides on the term, a type filters
            "['',_]                      % [g,_]                 % null",
            "[<x?q=1>,_]                 % [g,_]                 % null",
            "[int::T,_]                  % [g,_]                 % null",
            // a keep with a point multiplies its word
            "[_,e].neg()                 % [g,_]                 % null",
            // a span, masks of two lengths
            "[{2}_]                      % [g]                   % null",
            "[e,_]                       % [g]                   % null",
    }, delimiter = '%')
    void testTheScalarsComposeToTheirProductOrNotAtAll(final String first, final String second, final String product) {
        final Obj s = ObjmtronSerializer.parse(first).apply();
        final Obj t = ObjmtronSerializer.parse(second).apply();
        final Obj st = AlgebraTool.compose(s, t);
        if ("null".equals(product)) {
            assertNull(st, first + " and " + second + " compose to no product, got " + st);
            return;
        }
        checkEquality(LOG, ObjmtronSerializer.parse(product).apply(), st, true);
        for (final fURI x : CARRIERS)
            checkEquality(LOG, uri(Uri.Helper.select(Uri.Helper.select(x, s.asLst()), t.asLst())),
                    uri(Uri.Helper.select(x, st.asLst())), true);
    }
}
