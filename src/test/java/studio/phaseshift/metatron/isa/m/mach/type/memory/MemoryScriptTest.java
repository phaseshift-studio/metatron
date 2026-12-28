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

package studio.phaseshift.metatron.isa.m.mach.type.memory;

import org.junit.jupiter.api.Disabled;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;

/**
 * THE COMPONENT AS A SPACE — the memory half of the component contract (the network half is
 * {@code NetworkComponentScriptTest}, the processor half {@code ProcessorScriptTest}).
 * <p>
 * The memory is the machine's ADDRESS SPACE, and its structure must say so: {@code ~::mem} answers the memory space
 * itself, carrying its configuration; its index of mounted spaces is {@code ~::mem/space} (a mount at
 * {@code ~::mem/space/dev} is read back there); its name table is {@code ~::mem/redirect}; and a processor
 * attached after boot at {@code ~::mem/q} answers at the branch.
 * <p>
 * {@code BasicMemory} does not satisfy this yet — it is a rec beside a private index map — so these scripts state
 * the contract and the refactor is measured against them.
 */
public class MemoryScriptTest extends AbstractMetatronTest {

    /**
     * {@code *~::mem} IS the memory space: it answers, its type is a {@code memSpace}, its vid is the branch
     * address, and its configuration is read below it.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "*~::mem.count()                                % 1                  [-- the branch answers the memory --]",
            "*~::mem.?/m/mach/component/memory::T.count()     % 1                  [-- it is a memory::T --]",
            "*~::mem.?/m/space/memspace::T.count()           % 1                  [-- BasicMemory IS a memSpace --]",
            "@~::mem.vid()                                  % <::mem>          [-- the branch address is its vid --]",
            "*~::mem/pattern.?uri::T.count()                 % 1                  [-- the space carries its pattern --]",
            "*~::mem/q.?lst::T.count()                       % 1                  [-- the space carries its q list, a lst::T --]"
    })
    @Disabled("BasicMemory is a rec beside a private index map, not a space: the branch reads back 0, expected 1 "
            + "(measured 2026-12-08)")
    void testTheMemoryBranchIsTheMemorySpace() {
    }

    /**
     * A q-proc attached after boot at {@code ~::mem/q} is in the LIVE list, answers at the branch, and is
     * retracted by {@code ::mem/q -> noobj}.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "*~::mem/q.>>.?~analq::T.count()                 % 0                  [-- no analq processor yet --]",
            "[STATE] @~::mem/q >>= mult([analq::T])",
            "*~::mem/q.>>.?~analq::T.count()                 % 1                  [-- the update was received at the live memory --]",
            "*~::mem/q?analq.?/m/mach/analysis::T.count()     % 1                  [-- the attached processor answers at the branch --]",
            "[STATE] ::mem/q -> noobj",
            "*~::mem/q.>>.?~analq::T.count()                 % 0                  [-- the deletion retracts it --]"
    })
    @Disabled("BasicMemory is a rec beside a private index map, not a space: the qproc reads back 0, expected 1 "
            + "(measured 2026-12-08)")
    void testAQProcIsWrittenToTheLiveMemory() {
    }

    /**
     * The index of mounted spaces IS an address: a space mounted at {@code ~::mem/space/dev} is read back at that
     * address as the live space, and the name table answers at {@code ~::mem/redirect}, its version counter beside it at
     * {@code ~::mem/redirect_version}. A machine with no parent answers both (a pushed machine's memory answers neither),
     * and no machine takes a write at the version or below it.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
            "[STATE] memspace::[pattern=><ms-script/#>]@~::mem/space/ms-script",
            "*~::mem/space/ms-script.count()                 % 1                  [-- the mount is read back at its address --]",
            "*~::mem/redirect.count()                        % 1                  [-- the name table answers at its address --]",
            "*~::mem/redirect_version.?int::T.count()        % 1                  [-- its version counter, an int, beside it --]",
            "~::mem/redirect_version -> 0                    % <ERROR>            [-- moved by the table's writes, never written --]",
            "~::mem/redirect_version/x -> 1                  % <ERROR>            [-- nor below it --]",
            "[STATE] push(~::ms-pushed::)",
            "*~::mem/redirect_version.count()                % 0                  [-- a pushed machine answers it no more than the table --]",
            "~::mem/redirect_version -> 0                    % <ERROR>            [-- and takes no write there either --]",
            "[STATE] pop()",
            "[STATE] ::mem/space/ms-script -> noobj"
    })
    void testTheSpaceIndexAndNameTableAreAddresses() {
    }
}
