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

/* THE SHARED ROWS: a file of src/test/resources that a Java test reads with @CsvFileSource(delimiter = '%') and a JS
   test reads here, so one row holds both sides. A line that starts with # is a comment, and each cell is trimmed, as
   the Java reader trims it. */
import { readFileSync } from 'node:fs';

function sharedRows(path) {
    const text = readFileSync(new URL('../../../../src/test/resources/' + path, import.meta.url), 'utf8');
    return text.split('\n').map((line) => line.trim()).filter((line) => line && !line.startsWith('#'))
        .map((line) => line.split('%').map((cell) => cell.trim()));
}

export { sharedRows };
