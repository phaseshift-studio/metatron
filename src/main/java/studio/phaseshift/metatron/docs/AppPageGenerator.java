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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Writes the website's apps: the mtron applications agents built from a prompt, one page each and
 * an index of them all.
 *
 * <p>An app lives in {@code docs/apps/<slug>/}:</p>
 * <ul>
 *     <li>{@code prompt.md}: the problem, the prompt as given, and the checks the application must pass;</li>
 *     <li>{@code <slug>.app.mtron}: the application, a boot profile;</li>
 *     <li>{@code benchmark.json}: the agent and how it did the work, from its times and runs to its tokens,
 *     lines and survey;</li>
 *     <li>{@code experience.md}: the agent's survey and its account of the work;</li>
 *     <li>{@code acceptance.steps}: the prompt's checks as console-harness steps, which
 *     {@code bin/metatron-apps verify} plays at the console the application opens;</li>
 *     <li>{@code verified.json}, once a run of the application passed its checks: the commit it ran on, when,
 *     and how many checks it passed.</li>
 * </ul>
 *
 * <p>{@code docs/published-apps.json} lists the apps the site shows, in order. For each one this
 * writes {@code docs/website/apps/<slug>.html} and a copy of its application file at
 * {@code docs/website/apps/<slug>/<slug>.app.mtron}, then {@code docs/website/apps/index.html}. The
 * pages wear the articles' look, and each carries the phrase {@value #TAGLINE} under its title.
 * Nothing is loaded or evaluated: the files are read as they are, and a build that changes nothing
 * leaves no diff.</p>
 *
 * <h3>Usage</h3>
 * <pre>
 * java studio.phaseshift.metatron.docs.AppPageGenerator [-a &lt;apps-dir&gt;] [-p &lt;published-apps&gt;] [-w &lt;website-dir&gt;]
 * </pre>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class AppPageGenerator {

    private static final GraphittyLogger LOG = Graphitty.log(AppPageGenerator.class);

    /**
     * The phrase every app page and the index carry under their title.
     */
    static final String TAGLINE = "a metatron bomb";

    private AppPageGenerator() {
    }

    public static void main(final String[] args) throws IOException {
        Path appsDir = Path.of("docs/apps");
        Path published = Path.of("docs/published-apps.json");
        Path websiteDir = Path.of("docs/website");
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-a", "--apps" -> appsDir = Path.of(args[++i]);
                case "-p", "--published-apps" -> published = Path.of(args[++i]);
                case "-w", "--website" -> websiteDir = Path.of(args[++i]);
                default -> LOG.error("[apps] ignoring unknown arg: %s", args[i]);
            }
        }
        final List<App> apps = new ArrayList<>();
        for (final DocsUtil.PublishedApp entry : DocsUtil.readPublishedApps(published))
            apps.add(App.read(appsDir, entry));
        int written = 0;
        for (final App app : apps) written += write(websiteDir, app);
        if (DocsUtil.writeIfChanged(websiteDir.resolve("apps").resolve("index.html"), renderIndex(apps))) written++;
        LOG.info("[apps] %d apps, %d files written", apps.size(), written);
    }

    /**
     * Write {@code app}'s page and the copy of its application file under {@code websiteDir},
     * answering how many of the two files changed.
     */
    static int write(final Path websiteDir, final App app) throws IOException {
        final Path apps = websiteDir.resolve("apps");
        int written = 0;
        if (DocsUtil.writeIfChanged(apps.resolve(app.slug() + ".html"), renderPage(app))) written++;
        if (DocsUtil.writeIfChanged(apps.resolve(app.slug()).resolve(app.slug() + ".app.mtron"), app.source()))
            written++;
        return written;
    }

    /**
     * {@code app}'s page, {@code apps/<slug>.html}: the title with the tagline and the agent that built
     * the application, then the problem, the benchmarks, the application, the agent's experience and
     * the last verification.
     */
    static String renderPage(final App app) {
        final String depth = "..";
        final String slug = DocsUtil.esc(app.slug());
        final String title = DocsUtil.esc(app.entry().title());
        final JsonObject agent = object(app.benchmark(), "agent");
        final StringBuilder page = new StringBuilder();
        page.append(SiteChrome.header(depth, title + " · PhaseShift Studio", MarkdownRunner.articleExtraHead(depth)));
        page.append("    <div class=\"article-doc\">\n");
        page.append("        <h1 class=\"article-title mb-1\">").append(title).append("</h1>\n");
        page.append("        <small class=\"article-subtitle\">").append(TAGLINE).append(" · ")
                .append(DocsUtil.esc(app.entry().summary())).append(" <a href=\"").append(slug).append('/')
                .append(slug).append(".app.mtron\">[mtron]</a></small>\n");
        page.append("        <div class=\"article-author\">built by ").append(DocsUtil.esc(text(agent, "model")))
                .append(" in ").append(DocsUtil.esc(text(agent, "client"))).append(", ")
                .append(DocsUtil.esc(text(app.benchmark(), "date"))).append("</div>\n");
        page.append("    </div>\n");
        page.append("    <div class=\"article-body\">\n");
        page.append(section("the problem", markdown(app.prompt())));
        page.append(section("benchmarks", benchmarks(app.benchmark())));
        page.append(section("the app", application(app)));
        page.append(section("experience", markdown(app.experience())));
        page.append(section("verification", verification(app)));
        page.append("    </div>\n");
        page.append(SiteChrome.footer(depth));
        return page.toString();
    }

    /**
     * The index, {@code apps/index.html}: a row per app with what it does and how its agent did, then
     * each technique the apps show with the apps that show it.
     */
    static String renderIndex(final List<App> apps) {
        final String depth = "..";
        final StringBuilder page = new StringBuilder();
        page.append(SiteChrome.header(depth, "apps · PhaseShift Studio", MarkdownRunner.articleExtraHead(depth)));
        page.append("    <div class=\"article-doc\">\n");
        page.append("        <h1 class=\"article-title mb-1\">apps</h1>\n");
        page.append("        <small class=\"article-subtitle\">mtron applications agents built from a prompt, each one ")
                .append(TAGLINE).append("</small>\n");
        page.append("    </div>\n");
        page.append("    <div class=\"article-body\">\n");
        page.append("        <p>Each app began as a prompt that asks an agent to build an mtron application. Its page holds"
                + " the prompt and the checks the application must pass, how the agent did the work, the application"
                + " file, and the agent's account of the work.</p>\n");
        page.append("        <table>\n");
        page.append("            <thead><tr><th>app</th><th>what it does</th><th>agent</th><th>minutes</th>"
                + "<th>lines of code</th><th>survey</th><th>verified</th></tr></thead>\n");
        page.append("            <tbody>\n");
        for (final App app : apps) {
            final String slug = DocsUtil.esc(app.slug());
            page.append("            <tr><td><a href=\"").append(slug).append(".html\">")
                    .append(DocsUtil.esc(app.entry().title())).append("</a></td><td>")
                    .append(DocsUtil.esc(app.entry().summary())).append("</td><td>")
                    .append(DocsUtil.esc(text(object(app.benchmark(), "agent"), "model"))).append("</td><td>")
                    .append(DocsUtil.esc(text(object(app.benchmark(), "time"), "minutes_to_verified"))).append("</td><td>")
                    .append(DocsUtil.esc(text(object(app.benchmark(), "result"), "code_lines"))).append("</td><td>")
                    .append(stars(object(app.benchmark(), "survey"), "overall")).append("</td><td>")
                    .append(app.verified().size() == 0 ? "not yet" : "<code>"
                            + DocsUtil.esc(text(app.verified(), "commit")) + "</code>").append("</td></tr>\n");
        }
        page.append("            </tbody>\n");
        page.append("        </table>\n");
        page.append("        <h2>techniques</h2>\n");
        page.append("        <ul>\n");
        for (final Map.Entry<String, List<App>> technique : techniques(apps).entrySet()) {
            page.append("            <li>").append(DocsUtil.esc(technique.getKey())).append(": ")
                    .append(technique.getValue().stream().map(app -> "<a href=\"" + DocsUtil.esc(app.slug()) + ".html\">"
                            + DocsUtil.esc(app.entry().title()) + "</a>").collect(Collectors.joining(", ")))
                    .append("</li>\n");
        }
        page.append("        </ul>\n");
        page.append("    </div>\n");
        page.append(SiteChrome.footer(depth));
        return page.toString();
    }

    /**
     * Each technique the apps show, in the order they are first met, with the apps that show it.
     */
    private static Map<String, List<App>> techniques(final List<App> apps) {
        final Map<String, List<App>> techniques = new LinkedHashMap<>();
        for (final App app : apps)
            for (final String technique : app.entry().techniques())
                techniques.computeIfAbsent(technique, t -> new ArrayList<>()).add(app);
        return techniques;
    }

    /**
     * A part of an app's Markdown as html under one of the page's sections: its own title line is
     * dropped, since the section names it, and its headings move one level down.
     */
    private static String markdown(final String markdown) {
        final String body = markdown.startsWith("# ") ? markdown.substring(markdown.indexOf('\n') + 1) : markdown;
        return MarkdownRunner.shiftHeadingsDown(HTMLMarkdownSerializer.toHTML(body));
    }

    /**
     * The benchmarks as a table: the agent, how it started, the times, the runs and tool calls, the
     * tokens, the lines, the milestones and the survey. A field the record lacks gives no row.
     */
    private static String benchmarks(final JsonObject benchmark) {
        final JsonObject agent = object(benchmark, "agent");
        final JsonObject time = object(benchmark, "time");
        final JsonObject result = object(benchmark, "result");
        final StringBuilder table = new StringBuilder("        <table>\n            <tbody>\n");
        row(table, "agent", String.join(" · ", nonEmpty(text(agent, "model"), text(agent, "harness"),
                text(agent, "client"), text(agent, "effort").isEmpty() ? "" : text(agent, "effort") + " effort")));
        row(table, "start", String.join(" · ", nonEmpty(text(agent, "start"), text(agent, "memory"))));
        row(table, "consulted", text(agent, "consulted"));
        row(table, "base commit", text(object(benchmark, "repository"), "base"));
        row(table, "minutes to the first working run", text(time, "minutes_to_first_working_run"));
        row(table, "minutes to the verified app", text(time, "minutes_to_verified"));
        row(table, "minutes in all", text(time, "minutes_total"));
        row(table, "runs", counts(object(benchmark, "runs")));
        row(table, "tool calls", counts(object(benchmark, "tool_calls")));
        row(table, "tokens", counts(object(benchmark, "tokens")));
        row(table, "tokens counted from", text(benchmark, "tokens_source"));
        row(table, "lines", String.join(" · ", nonEmpty(
                text(result, "lines").isEmpty() ? "" : text(result, "lines") + " lines",
                text(result, "code_lines").isEmpty() ? "" : text(result, "code_lines") + " of code",
                text(result, "statements").isEmpty() ? "" : text(result, "statements") + " statements")));
        table.append("            </tbody>\n        </table>\n");
        if (time.has("milestones") && time.get("milestones").isJsonArray()) {
            table.append("        <table>\n            <thead><tr><th>time</th><th>milestone</th></tr></thead>\n            <tbody>\n");
            for (final JsonElement milestone : time.getAsJsonArray("milestones"))
                table.append("            <tr><td>").append(DocsUtil.esc(text(milestone.getAsJsonObject(), "at")))
                        .append("</td><td>").append(DocsUtil.esc(text(milestone.getAsJsonObject(), "what")))
                        .append("</td></tr>\n");
            table.append("            </tbody>\n        </table>\n");
        }
        final JsonObject survey = object(benchmark, "survey");
        if (survey.size() > 0) {
            table.append("        <table>\n            <thead><tr><th>survey</th><th>stars</th></tr></thead>\n            <tbody>\n");
            for (final String dimension : survey.keySet())
                table.append("            <tr><td>").append(DocsUtil.esc(dimension.replace('_', ' ')))
                        .append("</td><td>").append(stars(survey, dimension)).append("</td></tr>\n");
            table.append("            </tbody>\n        </table>\n");
        }
        return table.toString();
    }

    /**
     * The application: how to run it, what its run held, and its source.
     */
    private static String application(final App app) {
        final String slug = DocsUtil.esc(app.slug());
        final StringBuilder html = new StringBuilder();
        html.append("        <p>Run it from the checkout root: <code>bin/metatron -b docs/apps/").append(slug).append('/')
                .append(slug).append(".app.mtron</code></p>\n");
        final JsonObject outcome = object(app.benchmark(), "outcome");
        if (outcome.size() > 0) {
            html.append("        <table>\n            <tbody>\n");
            for (final String key : outcome.keySet()) row(html, key.replace('_', ' '), text(outcome, key));
            html.append("            </tbody>\n        </table>\n");
        }
        html.append("        <pre><code class=\"language-mtron\">").append(DocsUtil.esc(app.source()))
                .append("</code></pre>\n");
        return html.toString();
    }

    /**
     * The last run of the application's checks, or how to make one.
     */
    private static String verification(final App app) {
        if (app.verified().size() == 0)
            return "        <p>Not verified yet: <code>bin/metatron-apps verify " + DocsUtil.esc(app.slug())
                    + "</code> runs the application's checks and records the result here.</p>\n";
        return "        <p>The application passed " + DocsUtil.esc(text(app.verified(), "checks")) + " checks on commit <code>"
                + DocsUtil.esc(text(app.verified(), "commit")) + "</code>, " + DocsUtil.esc(text(app.verified(), "date"))
                + ".</p>\n";
    }

    private static String section(final String title, final String html) {
        return "        <h2>" + title + "</h2>\n" + html + "\n";
    }

    private static void row(final StringBuilder table, final String label, final String value) {
        if (value.isEmpty()) return;
        table.append("            <tr><td>").append(DocsUtil.esc(label)).append("</td><td>").append(DocsUtil.esc(value))
                .append("</td></tr>\n");
    }

    /**
     * A record of counts as one line: {@code 161 requests · 238,413 output}, numbers grouped by
     * thousands, keys spelled with spaces. A field that is not a number is not a count.
     */
    static String counts(final JsonObject counts) {
        final List<String> parts = new ArrayList<>();
        for (final String key : counts.keySet()) {
            final JsonElement value = counts.get(key);
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber())
                parts.add(String.format(Locale.ROOT, "%,d", value.getAsLong()) + " " + key.replace('_', ' '));
        }
        return String.join(" · ", parts);
    }

    /**
     * A survey score as five stars, filled up to the score. A score is a whole number from one to five,
     * and anything else stops the build, naming the dimension, rather than show a made-up rating.
     */
    static String stars(final JsonObject survey, final String dimension) {
        final String score = text(survey, dimension);
        if (score.isEmpty()) return "";
        if (!score.matches("[1-5]"))
            throw MTronException.of("the survey's %s is %s, and a score is a whole number from 1 to 5", dimension, score);
        final int filled = Integer.parseInt(score);
        return "★".repeat(filled) + "☆".repeat(5 - filled);
    }

    private static List<String> nonEmpty(final String... parts) {
        final List<String> kept = new ArrayList<>();
        for (final String part : parts) if (!part.isEmpty()) kept.add(part);
        return kept;
    }

    private static JsonObject object(final JsonObject obj, final String key) {
        return obj.has(key) && obj.get(key).isJsonObject() ? obj.getAsJsonObject(key) : new JsonObject();
    }

    /**
     * A field as text: a string or number as itself, a list joined by commas, a record as
     * {@code key value} pairs, and an absent field as the empty string.
     */
    private static String text(final JsonObject obj, final String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return "";
        final JsonElement value = obj.get(key);
        if (value.isJsonPrimitive()) return value.getAsString();
        if (value.isJsonArray()) {
            final List<String> items = new ArrayList<>();
            for (final JsonElement item : value.getAsJsonArray()) items.add(item.isJsonPrimitive() ? item.getAsString() : item.toString());
            return String.join(", ", items);
        }
        final List<String> pairs = new ArrayList<>();
        for (final String field : value.getAsJsonObject().keySet())
            pairs.add(field + " " + text(value.getAsJsonObject(), field));
        return String.join(" · ", pairs);
    }

    private static JsonObject json(final Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /**
     * One app as its directory holds it: the published entry, the prompt, the application file, the
     * benchmark record, the experience, and the last verification (an empty record when there is none).
     */
    record App(DocsUtil.PublishedApp entry, String prompt, String source, JsonObject benchmark,
               String experience, JsonObject verified) {

        static App read(final Path appsDir, final DocsUtil.PublishedApp entry) throws IOException {
            final Path dir = appsDir.resolve(entry.slug());
            final Path verified = dir.resolve("verified.json");
            return new App(entry,
                    Files.readString(dir.resolve("prompt.md"), StandardCharsets.UTF_8),
                    Files.readString(dir.resolve(entry.slug() + ".app.mtron"), StandardCharsets.UTF_8),
                    json(dir.resolve("benchmark.json")),
                    Files.readString(dir.resolve("experience.md"), StandardCharsets.UTF_8),
                    Files.isRegularFile(verified) ? json(verified) : new JsonObject());
        }

        String slug() {
            return this.entry.slug();
        }
    }
}
