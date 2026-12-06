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

package studio.phaseshift.metatron.isa.m.sys.ui.tool;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.widget.SelectorWidget;

import java.util.List;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class fURISelectorTool extends SelectorWidget<fURI, fURISelectorTool> {

    public fURISelectorTool(final String originalBufferText) {
        super(originalBufferText, List.of("furi", "", "furi"));

        if (!originalBufferText.isEmpty()) {
            final fURI typed = f(originalBufferText.substring(1) + "+/");
            final fURI head = Space.Helper.head(typed);
            Machine.read(typed).stream().forEach(rel -> {
                if (rel.isRel()) {
                    this.items.add(head.extend(rel.asRel().first().uriValue()));
                }
            });
        }
        populateRows();
    }

    @Override
    protected List<String> cellsForItem(final fURI item) {
        return List.of(item.toString());
    }

    @Override
    protected String getTitleLine() {
        return Graphitty.string("{{g}}%d fURIs found{{X}}", items.size());
    }

    @Override
    protected void writeSelection(final fURI item) {
        final String furiName = item.toString();
        final var buf = Console.LOCAL_INSTANCE.getReader().getBuffer();
        buf.clear();
        terminal.writer().write(Graphitty.string("{{<%d}}", item.name().length() + 1));
        buf.write("*" + furiName + "/");
        buf.cursor(buf.length());
    }

    @Override
    public String toString() {
        return "fURISelector[count=" + items.size() + "]";
    }
}
