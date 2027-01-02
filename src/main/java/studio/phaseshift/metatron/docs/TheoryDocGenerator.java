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

package studio.phaseshift.metatron.docs;

import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.docs.DocsUtil.esc;
import static studio.phaseshift.metatron.docs.InstSetDocGenerator.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.THEORY_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The reference viewed from a theory, its laws, or a type that declares an instance. */
final class TheoryDocGenerator {
    private final ObjmtronUISerializer serializer = ObjmtronUISerializer.prettyPrint();
    private final Map<fURI, Type> definitions = new LinkedHashMap<>();
    private final Map<String, Set<fURI>> laws = new TreeMap<>();
    private final Map<fURI, List<Instance>> instances = new LinkedHashMap<>();
    private final Map<String, List<Instance>> carriers = new TreeMap<>();
    private final Set<String> built;

    private record Instance(fURI carrier, String form, Rec roles, fURI source) {
        boolean inherited() {
            return this.source != null && !this.source.equals(this.carrier);
        }

        String label() {
            return this.carrier + " · " + this.form;
        }

        String href() {
            return instanceHref(this.roles.tid(), this.carrier, this.form);
        }
    }

    TheoryDocGenerator(final Collection<Type> types, final Set<String> built) {
        this.built = built;
        final List<Type> ordered = types.stream().sorted(Comparator.comparing(t -> t.vid().toString())).toList();
        for (final Type type : ordered) {
            if (type.vid().hasPrefix(THEORY_TID) && !type.vid().equals(THEORY_TID))
                this.definitions.put(type.vid(), type);
        }
        for (final fURI id : this.definitions.keySet()) {
            for (final fURI ancestor : chain(id))
                for (final String law : statedLaws(ancestor))
                    this.laws.computeIfAbsent(law, ignored -> new LinkedHashSet<>()).add(id);
        }
        for (final Type type : ordered) {
            final var algebra = TheoryHelper.instances(type);
            if (algebra.isEmpty()) continue;
            final Obj owner = QCollection.declaration(type).asRec().atDirect(uri(OBJ));
            for (final fURI form : algebra.theories()) {
                final Rec roles = algebra.theory(form);
                if (!includes(roles.tid())) continue;
                final Instance instance = new Instance(type.vid(), form.name(), roles, owner.vid());
                this.instances.computeIfAbsent(roles.tid(), ignored -> new ArrayList<>()).add(instance);
                this.carriers.computeIfAbsent(type.vid().toString(), ignored -> new ArrayList<>()).add(instance);
            }
        }
    }

    boolean includes(final fURI id) {
        return this.definitions.containsKey(id);
    }

    boolean hasLaw(final String law) {
        return this.laws.containsKey(law);
    }

    private static String name(final fURI id) {
        return id.name().replaceFirst("_theory$", "");
    }

    static String file(final fURI id) {
        return name(id) + ".html";
    }

    static String instanceHref(final fURI id, final fURI type, final String form) {
        return file(id) + "?type=" + URLEncoder.encode(type.toString(), StandardCharsets.UTF_8)
                + "&amp;form=" + URLEncoder.encode(form, StandardCharsets.UTF_8) + "#instances";
    }

    private static String link(final String href, final String label) {
        return "<a href=\"" + href + "\">" + esc(label) + "</a>";
    }

    private static String theory(final fURI id) {
        return link(file(id), name(id));
    }

    private static String code(final String expression) {
        return "<pre><code class=\"language-mtron\">" + esc(expression) + "</code></pre>";
    }

    private List<fURI> chain(final fURI id) {
        final List<fURI> result = new ArrayList<>();
        fURI current = id;
        while (includes(current) && !result.contains(current)) {
            result.addFirst(current);
            current = this.definitions.get(current).tid();
        }
        return result;
    }

    private static List<String> statedLaws(final fURI id) {
        final Obj stated = TheoryHelper.stated(id, LAW);
        return stated.isLst() ? stated.lstValue().stream().map(o -> o.uriValue().name()).toList() : List.of();
    }

    private static Map<Obj, Obj> entries(final Obj value) {
        return value.isRec() ? value.asRec().jvm() : Map.of();
    }

    private static String typeLink(final fURI type) {
        return link("../instset/" + vidToFilename(extractInstset(type.toString())) + "#" + vidToAnchor(type.toString()), type.toString());
    }

    void write(final Path directory, final String depth) throws IOException {
        if (this.definitions.isEmpty()) throw MTronException.of("no algebraic theories found");
        Files.createDirectories(directory);
        page(directory, depth, "index.html", "algebraic theories", hierarchy(THEORY_TID, false), null);
        page(directory, depth, "laws.html", "laws of computation", lawIndex(), null);
        page(directory, depth, "types.html", "types and their theories", typeIndex(), null);
        for (final fURI id : this.definitions.keySet())
            page(directory, depth, file(id), name(id).replace('_', ' '), detail(id), id);
    }

    private void page(final Path directory, final String depth, final String filename, final String title,
                      final String body, final fURI id) throws IOException {
        final StringBuilder html = new StringBuilder(SiteChrome.header(depth, esc(title) + " · metatron",
                "<link rel=\"stylesheet\" href=\"" + depth + "/css/theory.css\">"
                        + "<script defer src=\"" + depth + "/js/theory.js\"></script>"));
        html.append("<div class=\"theory-doc\"><nav aria-label=\"algebraic theories\"><code>/m/theory</code>");
        for (final String item : List.of("index", "laws", "types")) {
            final String path = item + ".html";
            html.append("<a href=\"").append(path).append("\"")
                    .append(filename.equals(path) ? " aria-current=\"page\"" : "").append(">")
                    .append(item.equals("index") ? "theories" : item.equals("laws") ? "laws" : "types").append("</a>");
        }
        html.append("</nav>");
        if (id == null) {
            html.append("<h1>").append(title).append("</h1>");
            if (filename.equals("index.html"))
                html.append("<p>each branch adds structure to its parent. follow a refinement, compare the types that model it, or start with a law</p>");
            html.append("<label class=\"filter\" hidden>find <input type=\"search\" placeholder=\"filter this page\"></label>")
                    .append("<p hidden role=\"status\">no matches</p>");
        }
        Files.writeString(directory.resolve(filename), html.append(body).append("</div>").append(SiteChrome.footer(depth)));
    }

    /** The instruction set overview links to the same three indexes as the theory reference. */
    String overview() {
        return """
                <section class="theory-overview" aria-label="algebraic theories">
                    <h2><a href="../theory/index.html"><i class="bi bi-diagram-3" aria-hidden="true"></i> algebraic theories</a></h2>
                    <p>explore the algebraic structure shared by the machine's types</p>
                    <div><a href="../theory/index.html">%d theories</a>
                        <a href="../theory/laws.html">%d laws</a>
                        <a href="../theory/types.html">%d types</a></div>
                </section>
                <nav class="legend-index legend-left theory-tree" aria-label="theory hierarchy">
                    <details open><summary>theory hierarchy</summary>%s</details>
                </nav>
                """.formatted(this.definitions.size(), this.laws.size(), this.carriers.size(), hierarchy(THEORY_TID, true));
    }

    private String hierarchy(final fURI parent, final boolean compact) {
        final StringBuilder rows = new StringBuilder();
        for (final Type type : this.definitions.values()) {
            if (!type.tid().equals(parent)) continue;
            final fURI id = type.vid();
            if (compact)
                rows.append("<li>").append(link("../theory/" + file(id), name(id)));
            else
                rows.append("<li data-entry id=\"").append(esc(name(id))).append("\"><div>").append(theory(id)).append("<span>")
                        .append(esc(TheoryExamples.introduction(name(id)))).append("</span></div>");
            rows.append(hierarchy(id, compact)).append("</li>");
        }
        return rows.isEmpty() ? "" : "<ul class=\"refinements\">" + rows + "</ul>";
    }

    private String typeIndex() {
        final StringBuilder html = new StringBuilder("<p>each form selects a particular interpretation. inherited declarations identify their source</p>");
        this.carriers.forEach((address, list) -> {
            final Instance first = list.getFirst();
            html.append("<section data-entry><h2>").append(typeLink(first.carrier())).append("</h2>")
                    .append(origin(first)).append("<div class=\"links\">");
            for (final Instance instance : list)
                html.append(link(instance.href(), instance.form() + " · " + name(instance.roles().tid())));
            html.append("</div></section>");
        });
        return html.toString();
    }

    private static String origin(final Instance instance) {
        return !instance.inherited() ? ""
                : "<small>declaration inherited from " + esc(instance.source().toString()) + "</small>";
    }

    private String lawIndex() {
        final StringBuilder html = new StringBuilder("<p>follow a theory to read the equations for its roles. a single law can have several interpretations</p>");
        this.laws.forEach((law, ids) -> {
            html.append("<section data-entry id=\"").append(law).append("\"><h2>").append(law)
                    .append("</h2>").append(TheoryExamples.law(law)).append("<div class=\"links\">");
            for (final fURI id : ids)
                html.append(link(file(id) + "#" + law, name(id) + (statedLaws(id).contains(law) ? "" : " · inherited")));
            html.append("</div></section>");
        });
        return html.toString();
    }

    private String detail(final fURI id) {
        final List<fURI> path = chain(id);
        final StringBuilder html = new StringBuilder("<div class=\"lineage\">" + link("index.html#" + name(id), "theory"));
        for (final fURI ancestor : path)
            html.append(" › ").append(id.equals(ancestor) ? esc(name(id)) : theory(ancestor));
        final Rec doc = fetchDoc(id);
        html.append("</div><h1>").append(esc(id.name())).append("::T</h1><p>")
                .append(esc(TheoryExamples.introduction(name(id)))).append("</p>");
        if (doc != null) html.append("<p class=\"definition\">").append(esc(TheoryExamples.prose(fieldStr(doc, "desc")))).append("</p>");
        html.append("<div class=\"links\">").append(typeLink(id));
        for (final Type child : this.definitions.values())
            if (child.tid().equals(id)) html.append(link(file(child.vid()), "refinement · " + name(child.vid())));
        html.append("<details class=\"theory-definition\"><summary>complete mtron definition</summary>")
                .append(code(this.serializer.write(this.definitions.get(id)))).append("</details></div>")
                .append(TheoryExamples.illustration(name(id)));
        bindings(html, id);
        html.append("<section><h2>roles</h2><table><thead><tr><th>role</th><th>type</th><th>introduced by</th></tr></thead><tbody>");
        final Map<String, fURI> origins = new LinkedHashMap<>();
        for (final fURI ancestor : path)
            roles(ancestor).forEach((key, value) -> origins.putIfAbsent(key.uriValue().name(), ancestor));
        roles(id).forEach((key, value) -> {
            final String role = key.uriValue().name();
            html.append("<tr><th>").append(esc(role)).append(key.c().min() == 0 ? " (optional)" : "")
                    .append("</th><td>").append(esc(this.serializer.write(value))).append("</td><td>")
                    .append(theory(origins.get(role))).append("</td></tr>");
        });
        html.append("</tbody></table>");
        final List<Obj> sorts = TheoryHelper.declarations(id, "sort");
        if (!sorts.isEmpty()) html.append("<h3>sorts and sample variables</h3>").append(code(this.serializer.write(sorts.getLast())));
        html.append("</section>");
        for (final fURI ancestor : path) {
            entries(TheoryHelper.stated(ancestor, THEORY)).forEach((key, component) -> {
                final Obj target = component.asRec().atDirect(TYPE);
                html.append("<section><h3>contains · ").append(esc(this.serializer.write(key))).append("</h3>")
                        .append(target.isUri() && includes(target.uriValue()) ? theory(target.uriValue()) : "")
                        .append(code(this.serializer.write(component))).append("</section>");
            });
        }
        html.append("<section><h2>laws and rules</h2><p>each equation uses the roles of its own theory. "
                + "a refinement can add rules. the preview substitutes declared roles and leaves unbound variables in mtron notation</p>");
        this.laws.forEach((law, ids) -> {
            if (!ids.contains(id)) return;
            html.append("<article class=\"law\" id=\"").append(law).append("\"><h3>").append(link("laws.html#" + law, law))
                    .append("</h3>").append(TheoryExamples.law(law, name(id)));
            for (final fURI ancestor : path) {
                final Obj rule = TheoryHelper.stated(ancestor, RULE);
                final Obj motifs = rule.isRec() ? rule.asRec().atDirect(law) : null;
                if (statedLaws(ancestor).contains(law) || (motifs != null && motifs.isLst())) {
                    html.append("<div>").append(ancestor.equals(id) ? "declared here" : "inherited from " + theory(ancestor));
                    if (motifs != null && motifs.isLst()) {
                        html.append("<details><summary>mtron rules · ").append(motifs.lstValue().size()).append("</summary>");
                        for (final Obj motif : motifs.lstValue()) html.append(code(this.serializer.write(motif)));
                        html.append("</details>");
                    }
                    html.append("</div>");
                }
            }
            html.append("</article>");
        });
        html.append("</section>");
        for (final fURI ancestor : path) {
            final Obj rewrites = TheoryHelper.stated(ancestor, REWRITE);
            if (rewrites.isLst()) html.append("<section class=\"rewrites\"><h2>rewrites · ").append(theory(ancestor))
                    .append("</h2>").append(code(this.serializer.write(rewrites))).append("</section>");
        }
        return html.append(TheoryExamples.reading(name(id))).toString();
    }

    private Map<Obj, Obj> roles(final fURI id) {
        final Map<Obj, Obj> result = new LinkedHashMap<>();
        entries(this.definitions.get(id).isPredicateObj()).forEach((key, value) -> {
            if (!Set.of(LAW, RULE, REWRITE, THEORY, "sort").contains(key.uriValue().name())) result.put(key, value);
        });
        return result;
    }

    private void bindings(final StringBuilder html, final fURI id) {
        final List<Instance> list = this.instances.getOrDefault(id, List.of()).stream()
                .sorted(Comparator.comparing(Instance::inherited)).toList();
        html.append("<section id=\"instances\"><h2>modeled by</h2>");
        if (list.isEmpty()) {
            html.append("<p>no instance declares this theory directly</p>");
            this.instances.forEach((child, models) -> {
                if (!chain(child).contains(id)) return;
                html.append("<div class=\"links\">through ").append(theory(child));
                for (final Instance model : models)
                    if (!model.inherited()) html.append(link(model.href(), model.label()));
                html.append("</div>");
            });
        } else {
            final long inherited = list.stream().filter(Instance::inherited).count();
            html.append("<label hidden>type and form <select>");
            for (final Instance instance : list)
                html.append("<option>").append(esc(instance.label())).append("</option>");
            html.append("</select></label>");
            if (inherited != 0 && inherited != list.size())
                html.append("<label hidden><input type=\"checkbox\"> include ").append(inherited).append(" inherited forms</label>");
            for (final Instance instance : list) {
                html.append("<article data-inherited=\"").append(instance.inherited()).append("\" data-carrier=\"").append(esc(instance.carrier().toString())).append("\" data-form=\"")
                        .append(esc(instance.form())).append("\"><h3>").append(typeLink(instance.carrier()))
                        .append(" · ").append(esc(instance.form())).append("</h3>").append(origin(instance))
                        .append("<dl>");
                instance.roles().jvm().forEach((key, value) -> html.append("<dt>").append(esc(key.uriValue().name()))
                        .append("</dt><dd data-binding=\"")
                        .append(esc(roleValue(value))).append("\" data-value=\"")
                        .append(esc(this.serializer.write(value.dereference()))).append("\">").append(roleValueHtml(value, this.built, "../instset/"))
                        .append("</dd>"));
                html.append("</dl>").append(TheoryExamples.check(instance.carrier().toString(), instance.form())).append("</article>");
            }
        }
        html.append("</section>");
    }
}
