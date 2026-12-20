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

package studio.phaseshift.metatron.isa.m.type.impl;

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static studio.phaseshift.metatron.Tokens.URI_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

public class MUri extends MObj implements Uri {

    private static Uri EMPTY_URI = null;

    /**
     * Memoized parsed template expressions.
     * null = not yet parsed, empty list = no templates or already parsed with no templates
     */
    private volatile List<Tuple.Pair<fURI.Component, Obj>> parsedTemplatesCache = null;

    public MUri(final fURI jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
        if (jvm.isZero())
            this.tid = this.tid.zero();
    }

    @Override
    public List<Tuple.Pair<fURI.Component, Obj>> parsedTemplates() {
        // Double-checked locking for thread-safe memoization
        if (parsedTemplatesCache == null) {
            synchronized (this) {
                if (parsedTemplatesCache == null) {
                    parsedTemplatesCache = parseTemplateExpressions();
                }
            }
        }
        return parsedTemplatesCache;
    }

    /**
     * Parse all template expression strings to Obj instances.
     * Called once and memoized.
     */
    private List<Tuple.Pair<fURI.Component, Obj>> parseTemplateExpressions() {
        final fURI furi = this.jvm();
        if (!furi.hasTemplates()) {
            return List.of();
        }

        final List<Tuple.Pair<fURI.Component, String>> templates = furi.templates();
        final List<Tuple.Pair<fURI.Component, Obj>> result = new ArrayList<>(templates.size());

        for (final Tuple.Pair<fURI.Component, String> template : templates) {
            final fURI.Component component = template.get0();
            final String exprStr = template.get1();

            final Obj expr = ObjmtronSerializer.parse(exprStr);
            if (expr.stream().anyMatch(Obj::isFail)) {
                // a template expression that does not parse is a schema error, and this method's
                // contract is to throw a descriptive MTronException: this is the boundary where the
                // parser's fail::T VALUE becomes an exception
                throw MTronException.of("failed to parse template expression '${%s}': %s", exprStr,
                                        studio.phaseshift.metatron.isa.m.parser.mParser.faultOf(expr).getMessage());
            }
            result.add(Tuple.Pair.with(component, expr));
        }

        return result;
    }

    public static Uri uri(final String jvm) {
        return uri(fURI.Singleton.valueOf(jvm), URI_TID, null);
    }

    public static Uri uri() {
        if (null == EMPTY_URI)
            EMPTY_URI = new MUri(f(""), URI_TID, null);
        return EMPTY_URI;
    }

    public static Uri uri(final fURI jvm) {
        return uri(jvm, URI_TID, null);
    }

    public static Uri uri(final fURI jvm, final fURI tid) {
        return uri(jvm, tid, null);
    }

    public static Uri uri(final fURI jvm, final fURI tid, final fURI vid) {
        return null == tid ? new MUri(jvm, URI_TID, vid) : new MUri(jvm, tid, vid);
    }

    public static Uri uri(final String jvm, final fURI tid) {
        return uri(f(jvm), tid, null);
    }

    @Override
    public Uri clone(final Object jvm, final fURI tid, final fURI vid) {
        MUri clone = super.clone(jvm, tid, vid);
        final cInt span = clone.tid.s();
        if (clone.jvm().isZero())
            clone.tid = clone.tid.zero();
        else if (span.isExact() && null != span.min() && 1L != span.min()) {
            // A SPAN ON A URI IS ITS POWER (Marko, 2026-11-24): a value carries its span on its tid ({point}value{span}),
            // and a uri's product concatenates paths, so an exact span a uri is retyped onto is realized here, as its zero
            // is: an answer that takes its lhs's span, 'a.b'{3}.as(uri::T) or 5{3}.tid(), is the path's power, written as
            // it reads. Not in self(), which a clone calls twice with the same tid (objCheckAndSave, then selfTID), so the
            // path would be raised twice; and not in the constructor, where a uri made with a span on its tid fails its
            // type check first ({2}a/b is not a {2}uri::T). A range stays on the tid: a quoted uri's range is the sum of its
            // powers, realized as it is parsed (Uri.Helper.power), and no value carries one onto a uri, a value's span
            // being exact (mParser.m_value_span). The test reads the span's fields, as this runs on every uri cloned and
            // isOne() would build a cInt each time
            clone.jvm = fURI.Helper.power(clone.jvm(), Typer.Helper.unfolds(Typer.UNFOLD_URI, span.min()));
            clone.tid = clone.tid.s(cInt.ONE());
            clone.parsedTemplatesCache = null;
        }
        // Reset parsed templates cache if jvm changed (different fURI means different templates)
        if (!Objects.equals(jvm, this.jvm)) {
            clone.parsedTemplatesCache = null;
        }
        return clone;
    }

    @Override
    public fURI jvm() {
        return (fURI) this.jvm;
    }
}
