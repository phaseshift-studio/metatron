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

package studio.phaseshift.metatron.furi.q;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.INCRQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.TYPEQ_PATTERN;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface TypeQTest extends QProcTest {

    /**
     * Base URI for incrQ test writes (e.g. {@code sqlite:incrq}).
     */
    fURI typeQBaseURI();

    /**
     * Optional hook for backend-specific setup.
     */
    default void setupTypeQ() {
    }

    /**
     * The space with {@code incrQ} attached, adding it when the backend did not.
     */
    default Space typeQSpace() {
        final Space space = this.getSpace();
        if (space.qs().lstValue().stream().noneMatch(q -> ((QProc) q).pattern().equals(INCRQ_PATTERN)))
            space.addQ(QCollection.incrQ());
        this.setupTypeQ();
        return space;
    }

    @ParameterizedTest
    @TestData(oneTime = true, value = {"nat -> int::T[?>0]"})
    @CsvSource(value = {
            "int::T       % $$/a  % $$/a -> 123         % *$$/a        % 123",
            "str::T       % $$/b  % $$/b ->\"hello\"    % *$$/b        % \"hello\"",
            "bool::T      % $$/c  % $$/c -> 23          % *$$/c        % <ERROR>",
            "bool::T      % $$/d  % $$/d -> noobj       % *$$/d        % <ERROR>",
            // "bool{0}::T   % $$/e  % $$/e -> noobj       % *$$/e        % noobj",
            "int{2}::T    % $$/f  % $$/f -> 32          % *$$/f        % <ERROR>",
            "int{2}::T    % $$/g  % $$/g -> {12,34}     % *$$/g        % {12,34}",
            "int{3}::T    % $$/g  % $$/g -> {12,34}     % *$$/g        % <ERROR>",
            "nat::T       % $$/h  % $$/h -> -12         % *$$/h        % <ERROR>",
            "nat::T       % $$/i  % $$/i -> nat::-12    % *$$/i        % <ERROR>",
            "nat::T       % $$/j  % $$/j -> nat::15     % *$$/j        % nat::15",
            "#::T         % $$/k  % $$/k -> \"hello\"   % *$$/k        % \"hello\"",
    }, delimiter = '%')
    default void testTypedVID(final String specifyType, final String writeVID, final String writeTo, final String readFrom, final String result) {
        final Type type = ObjmtronSerializer.parse(specifyType);
        final fURI write = f(make(writeVID));
        Machine.write(write.addQ(TYPEQ_PATTERN.toString()), type);
        assertEquals(type, Machine.read(write.addQ(TYPEQ_PATTERN.toString())));
        assertTrue(type.isType());
        assertEquals(Machine.parse(writeTo).apply(), Machine.parse(result));
        if (!result.trim().equals("<ERROR>"))
            assertEquals(Machine.parse(result), Machine.parse(readFrom).apply());
        else
            assertThrows(MTronException.class, () -> ObjmtronSerializer.parse(readFrom).apply());
    }
}
