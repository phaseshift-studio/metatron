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

package studio.phaseshift.metatron.furi.form;

import studio.phaseshift.metatron.furi.C;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.util.Tuple;

import java.util.List;
import java.util.Map;

/*
 * fURI with Template support - extends the most complete fURI (SAXPPCQfURI) and adds template storage.
 * Templates are ${expr} placeholders that get evaluated at the Uri (monadic) level. It is also the one form that
 * carries a span ({@link fURI#s()}): fURI.of routes any uri whose span is not one here. And it is the form for a
 * machine part ({@link fURI#machine()}) beside anything but a scheme, an authority and a path (XXMPXXXfURI and
 * SAMPXXXfURI hold those).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class SAMPPCQTfURI extends SAXPPCQfURI {

    protected final List<Tuple.Pair<fURI.Component, String>> templates;
    protected final cInt span;
    protected final List<String> machine;

    public SAMPPCQTfURI(final cInt span,
                        final String scheme,
                        final String host,
                        final int port,
                        final List<String> machine,
                        final List<String> path,
                        final List<String> poly,
                        final C<?, ?> coefficient,
                        final Map<String, String> query,
                        final List<Tuple.Pair<fURI.Component, String>> templates) {
        super(scheme, host, port, path, poly, coefficient, query);
        this.templates = null == templates ? List.of() : templates;
        this.span = null == span ? cInt.ONE() : span;
        this.machine = machine;
    }

    @Override
    public List<String> machine() {
        return this.machine;
    }

    @Override
    public boolean hasMachine() {
        return !this.machine.isEmpty();
    }

    @Override
    public cInt s() {
        return this.span;
    }

    @Override
    public List<Tuple.Pair<fURI.Component, String>> templates() {
        return this.templates;
    }

    @Override
    public boolean hasTemplates() {
        return !this.templates.isEmpty();
    }
}
