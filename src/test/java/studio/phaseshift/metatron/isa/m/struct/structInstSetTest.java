/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.struct;

import org.junit.jupiter.params.ParameterizedTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.isa.AbstractInstSetTest;

class structInstSetTest extends AbstractInstSetTest {

    structInstSetTest() {
        super(structInstSet::new);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[=>] % <empty>",
            "[a=>{2}b] % |   a  b|a  ·  2|b  ·  ·|",
            "[a=>a] % |   a|a  1|",
            "[b=>a,a=>b] % |   a  b|a  ·  1|b  1  ·|",
            "[a=>{b,b,b}] % |   a  b|a  ·  3|b  ·  ·|",
            "[c=>{a,b},a=>{b,c},b=>{a,c}] % |   a  b  c|a  ·  1  1|b  1  ·  1|c  1  1  ·|"
    })
    void rendersMatrix(final String graph, final String expected) {
        final Obj matrix = Machine.evaluate(graph + ".as(/m/struct/adj_rec::T).as(/m/struct/mtrx_str::T)");
        assertEquals(structInstSet.MTRX_STR_TID, matrix.tid());
        assertEquals(expected.equals("<empty>") ? "" : expected.replace('|', '\n'), matrix.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[=>] % <empty>",
            "[a=>b,b=>c] % a|└─► b|    └─► c",
            "[a=>b,c=>d] % a|└─► b||c|└─► d",
            "[a=>[,]] % a|└─► [,]",
            "[a=>{b,[,]}] % a|├─► b|└─► [,]",
            "[a=>a] % ┌─► a ─┐|└──────┘",
            "[a=>b,b=>a] % ┌─► a ─► b ─┐|└───────────┘",
            "[//1=>//2,//3=>//1,//2=>//3] % ┌─► //1 ─► //2 ─► //3 ─┐|└──────────────────────┘",
            "[a=>b,c=>b] % ·┌───┐| │   ├─────┐| │   ▼     │|[a]  [b]  [c]",
            "[//1=>{//2,//3},//2=>{//4,//5,//6}] % //1|├─► //2|│   ├─► //4|│   ├─► //5|│   └─► //6|└─► //3"
    })
    void rendersAdjacency(final String graph, final String expected) {
        final Obj diagram = Machine.evaluate(graph + ".as(/m/struct/adj_rec::T).as(/m/struct/pipe_str::T)");
        assertEquals(structInstSet.PIPE_STR_TID, diagram.tid());
        final String drawing = expected.equals("<empty>") ? "" : expected.replace('·', ' ').replace('|', '\n');
        assertEquals(drawing.contains("\n") ? "\n" + drawing + "\n" : drawing, diagram.strValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/m/struct/adj_rec::[a=>[b=>[d=>[=>]],c=>[=>]]].as(rec::T) % [a=>{b,c},b=>d]",
            "[a=>[b=>[=>]]].as(/m/struct/adj_rec::T).as(rec::T) % [a=>b]",
            "[//local=>[//1=>[//4=>[=>]],//2=>[=>]]].as(/m/struct/adj_rec::T).as(rec::T) % [//local=>{//1,//2},//1=>//4]",
            "[a=>{b,c},b=>d].as(/m/struct/tree_rec::T).as(/m/struct/adj_rec::T).as(rec::T) % [a=>{b,c},b=>d]",
            "/m/struct/adj_rec::[1=>{2,3}].as(rec::T) % [1=>{2,3}]",
            "/m/struct/adj_rec::[a=>[=>]].as(rec::T) % [=>]",
            "/m/struct/tree_rec::[a=>{b,c},b=>d].as(rec::T) % [a=>[b=>[d=>[=>]],c=>[=>]]]",
            "/m/struct/tree_rec::[=>].as(rec::T) % [=>]",
            "/m/struct/binary_rec::[=>].as(rec::T) % [=>]",
            "/m/struct/tree_rec::[a=>[b=>1]] % <ERROR>",
            "/m/struct/adj_rec::[a=>[b=>1]] % <ERROR>",
            "/m/struct/tree_rec::[a=>b,b=>a] % <ERROR>",
            "/m/struct/tree_rec::[a=>b,c=>b] % <ERROR>",
            "/m/struct/tree_rec::[a=>b,c=>d] % <ERROR>",
            "/m/struct/tree_rec::[a=>b,c=>d,d=>c] % <ERROR>",
            "/m/struct/binary_rec::[a=>{north,south}].as(rec::T) % [a=>[north=>[=>],south=>[=>]]]",
            "/m/struct/binary_rec::[r=>[s=>[a=>[=>],b=>[=>],c=>[=>]]]] % <ERROR>"
    })
    void constructsRecords(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "tree_rec   % [a=>[child=>[d=>[=>]]]]                     % [d=>[=>]]",
            "binary_rec % [a=>[child=>[d=>[=>]]]]                     % [d=>[=>]]",
            "tree_rec   % [a=>[child=>[d=>[=>]]],b=>[child=>[e=>[=>]]]] % {[d=>[=>]],[e=>[=>]]}",
            "binary_rec % [a=>[child=>[d=>[=>]]],b=>[child=>[e=>[=>]]]] % {[d=>[=>]],[e=>[=>]]}"
    })
    void readsChildThroughPlainKeys(final String type, final String tree, final String expected) {
        checkCodeParseApply(LOG, "/m/struct/" + type + "::" + tree + ">>child", expected);
    }

    @ParameterizedTest
    @CsvSource({"tree_rec", "binary_rec"})
    void readsBothAuthorityFibers(final String type) {
        final String siblings = "[//1=>[child=>[//4=>[=>]]],//2=>[child=>[//5=>[=>]]]]";
        checkCodeParseApply(LOG, "/m/struct/" + type + "[<//+>]::" + siblings + ">>child",
                            "{[//4=>[=>]],[//5=>[=>]]}");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "[+]    % [d=>[=>]]",
            "[<//+>] % [e=>[=>]]",
            "[#]    % {[d=>[=>]],[e=>[=>]]}"
    })
    void projectsSelectedChildKeys(final String selector, final String expected) {
        final String tree = "[a=>[child=>[d=>[=>]]],//b=>[child=>[e=>[=>]]]]";
        checkCodeParseApply(LOG, "/m/struct/tree_rec" + selector + "::" + tree + ">>child", expected);
    }
}
