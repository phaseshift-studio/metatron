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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

import org.jline.reader.*;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.ExplainTool;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.List;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mCompleter implements Completer {

    protected Console console;

    public mCompleter(final Console console) {
        this.console = console;
    }

    public void complete(final LineReader reader, final ParsedLine commandLine, final List<Candidate> candidates) {
        try {
            final Buffer buffer = reader.getBuffer();
            final String bufferString = buffer.toString();
            if (!bufferString.isEmpty()) {
                if (bufferString.trim().endsWith(".")) {
                    final String b = bufferString.substring(0, bufferString.length() - 1);
                    final Obj o = ObjmtronSerializer.parse(b);
                    if (o.isCode()) {
                        final Inst lastInst = o.resolve(noobj()).codeValue().getLast();
                        final Obj insts = Machine.read(f("/m/inst/#?dom=" + lastInst.tid().rng()));
                        insts.forEach(i -> candidates.add(new Candidate(i.<Inst>as().tid().basePath() + "(" + (i.<Inst>as().args().isEmpty() ? ")" : ""), Graphitty.string(i.toString()), null, null, "", null, false)));
                    }
                } else if (bufferString.startsWith("*") && bufferString.trim().endsWith("/")) {
                    final fURI typed = f(bufferString.substring(1) + "+/");
                    final fURI head = Space.Helper.head(typed);
                    Machine.read(typed).forEach(r -> candidates.add(new Candidate("*" + head.extend(r.<Rel>as().first().uriValue()), Graphitty.string(r.toString()), null, null, "", null, false)));
                } else {
                    final Obj o = ObjmtronSerializer.parse(bufferString);
                    if (o.isCode())
                        candidates.add(new Candidate("", new ExplainTool(o.as()).format(), null, null, "", null, false));
                }
            }
        } catch (final Exception e) {
            // do nothing
        }
    }

    private List<Candidate> makeCandidate(final Obj obj, final boolean unique) {
        if (obj.isRec()) {
            return obj.<Rec>as().elements()
                    .filter(r -> r.first().isUri())
                    .map(r -> new Candidate(
                            "/" + r.first().uriValue().toString(),
                            Graphitty.string(r.first().toString()),
                            null, //r.first().uriValue().toString(),
                            null,
                            "/",
                            null,
                            !r.second().isPoly())).toList();
        } else if (obj.isRel()) {
            return obj.<Rel>as().stream()
                    .map(Obj::<Rel>as)
                    .filter(r -> r.first().isUri())
                    .map(r -> new Candidate(
                            "*" + r.first().uriValue().toString(),
                            Graphitty.string(r.first().toString()),
                            null, //r.first().uriValue().toString(),
                            null,
                            "/",
                            null,
                            !r.second().isPoly())).toList();
        } else {
            return List.of();
        }
    }
}
