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

package studio.phaseshift.metatron.isa.m.mach.type;

import studio.phaseshift.metatron.isa.m.mach.type.thread.mThread;
import studio.phaseshift.metatron.isa.m.type.Rec;

/**
 * computer::T — a computing instance: a thread (the watchdog for the chip) whose {@link #cache()} is the swappable,
 * persistable computation state. A {@code Processor} is the architecture; a {@code Computer} is the instance that
 * architecture mints ({@code processor.apply(code)}). The lifecycle is inherited from {@code mThread} verbatim —
 * {@code apply}/{@code applyAsync} start, {@code stop}/{@code pause}/{@code resume}/{@code yield} ask, and the answer
 * is the rhs — and computer::T refines thread::T, so the computer adds only {@link #cache()} (the "L1 cache" — the
 * current working set, distinct from the machine's {@code memory}). The compiler selects how the
 * code runs inside that lifecycle. A linear computer can run synchronously on the caller's thread.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public interface Computer extends mThread {

    /**
     * the swappable, persistable computation state — a single Rec addressed at {@code ::proc/<vid>/cache/<field>}.
     * One key to swap, one Rec to persist.
     */
    Rec cache();
}
