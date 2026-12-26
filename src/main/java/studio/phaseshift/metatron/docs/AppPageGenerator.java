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

import com.google.gson.JsonArray;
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
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Writes the website's apps: the mtron applications agents built from a prompt, one page each, a page
 * per revision of each, and an index of them all.
 *
 * <p>An app lives in {@code docs/apps/<slug>/}:</p>
 * <ul>
 *     <li>{@code prompt.md}: the problem, the prompt as given, and the checks the application must pass;</li>
 *     <li>{@code <slug>.app.mtron}: the application as it stands, a boot profile, and a copy of its last
 *     revision;</li>
 *     <li>{@code benchmark.json}: the agent and how it built the first revision, from its times and runs to
 *     its tokens, lines and survey;</li>
 *     <li>{@code experience.md}: the agent's survey and its account of the work;</li>
 *     <li>{@code acceptance.steps}: the prompt's checks as console-harness steps, which
 *     {@code bin/metatron-apps verify} plays at the console the application opens;</li>
 *     <li>{@code gaps.json}: each gap in metatron the work found, when it was found, the workaround the
 *     application took, and when its fix was committed and merged, which {@code bin/metatron-apps gaps}
 *     reads from the commits that name the gap;</li>
 *     <li>{@code revision/<n>/}: each revision of the application, kept as it was:
 *     {@code <slug>.app.mtron}, {@code revision.json} (when, by whom, why, and which gaps' fixes it uses)
 *     and {@code verified.json}, the commit a run of its checks passed on, when, and how many checks.
 *     {@code bin/metatron-apps revise} adds a revision.</li>
 * </ul>
 *
 * <p>{@code docs/published-apps.json} lists the apps the site shows, in order. For each one this writes
 * {@code docs/website/apps/<slug>.html}, a copy of its application file at
 * {@code docs/website/apps/<slug>/<slug>.app.mtron}, and for each revision
 * {@code docs/website/apps/<slug>/revision/<n>/index.html} with that revision's file beside it; then
 * {@code docs/website/apps/index.html}. The pages wear the articles' look at the width of the Tractatus's,
 * and each carries the phrase {@value #TAGLINE} under its title. Nothing is loaded or evaluated: the files
 * are read as they are, and a build that changes nothing leaves no diff.</p>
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

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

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
     * Write {@code app}'s page, the copy of its application file, and each revision's page and file under
     * {@code websiteDir}, answering how many of those files changed.
     */
    static int write(final Path websiteDir, final App app) throws IOException {
        final Path apps = websiteDir.resolve("apps");
        final Path home = apps.resolve(app.slug());
        int written = 0;
        if (DocsUtil.writeIfChanged(apps.resolve(app.slug() + ".html"), renderPage(app))) written++;
        if (DocsUtil.writeIfChanged(home.resolve(app.slug() + ".app.mtron"), app.source())) written++;
        for (final Revision revision : app.revisions()) {
            final Path dir = home.resolve("revision").resolve(String.valueOf(revision.number()));
            if (DocsUtil.writeIfChanged(dir.resolve("index.html"), renderRevision(app, revision))) written++;
            if (DocsUtil.writeIfChanged(dir.resolve(app.slug() + ".app.mtron"), revision.source())) written++;
        }
        return written;
    }

    /**
     * {@code app}'s page, {@code apps/<slug>.html}: the title with the tagline and the agent that built
     * the application, then the problem, the benchmarks, the gaps the work found and how fast they were
     * fixed, the application, its revisions, the agent's experience and the last verification.
     */
    static String renderPage(final App app) {
        final String depth = "..";
        final String slug = DocsUtil.esc(app.slug());
        final String title = DocsUtil.esc(app.entry().title());
        final JsonObject agent = object(app.benchmark(), "agent");
        final StringBuilder page = new StringBuilder();
        page.append(SiteChrome.header(depth, title + " · PhaseShift Studio", MarkdownRunner.articleExtraHead(depth)));
        page.append("    <div class=\"article-doc app-page\">\n");
        page.append("        <h1 class=\"article-title mb-1\">").append(title).append("</h1>\n");
        page.append("        <small class=\"article-subtitle\">").append(TAGLINE).append(" · ")
                .append(DocsUtil.esc(app.entry().summary())).append(" <a href=\"").append(slug).append('/')
                .append(slug).append(".app.mtron\">[mtron]</a></small>\n");
        page.append("        <div class=\"article-author\">built by ").append(DocsUtil.esc(text(agent, "model")))
                .append(" in ").append(DocsUtil.esc(text(agent, "client"))).append(", ")
                .append(DocsUtil.esc(text(app.benchmark(), "date"))).append(" · times at ").append(clock(app.offset()))
                .append("</div>\n");
        page.append("    </div>\n");
        page.append("    <div class=\"article-body app-page\">\n");
        page.append(section("the problem", markdown(app.prompt())));
        page.append(section("benchmarks", "        <p>The agent's work on the application as it was first built.</p>\n"
                + benchmarks(app.benchmark(), app.offset())));
        if (!app.gaps().isEmpty()) page.append(section("found and fixed", foundAndFixed(app)));
        page.append(section("the app", application(app)));
        if (!app.revisions().isEmpty()) page.append(section("revisions", revisions(app)));
        page.append(section("experience", markdown(app.experience())));
        page.append(section("verification", verification(app.slug(), app.verified())));
        page.append("    </div>\n");
        page.append(SiteChrome.footer(depth));
        return page.toString();
    }

    /**
     * A revision's page, {@code apps/<slug>/revision/<n>/index.html}: why it was made, what changed against
     * the revision before it, the gaps whose fixes it uses, its verification and its source, with links to
     * the revisions on either side.
     */
    static String renderRevision(final App app, final Revision revision) {
        final String depth = "../../../..";
        final String slug = DocsUtil.esc(app.slug());
        final String title = DocsUtil.esc(app.entry().title()) + " · revision " + revision.number();
        final List<Revision> revisions = app.revisions();
        final int at = revisions.indexOf(revision);
        final StringBuilder page = new StringBuilder();
        page.append(SiteChrome.header(depth, title + " · PhaseShift Studio", MarkdownRunner.articleExtraHead(depth)));
        page.append("    <div class=\"article-doc app-page\">\n");
        page.append("        <h1 class=\"article-title mb-1\">").append(title).append("</h1>\n");
        page.append("        <small class=\"article-subtitle\">").append(TAGLINE).append(" · ")
                .append(DocsUtil.esc(text(revision.info(), "why"))).append(" <a href=\"").append(slug)
                .append(".app.mtron\">[mtron]</a></small>\n");
        page.append("        <div class=\"article-author\">by ").append(DocsUtil.esc(text(revision.info(), "by")))
                .append(", ").append(DocsUtil.esc(when(text(revision.info(), "at"), app.offset()))).append(' ')
                .append(clock(app.offset())).append(" · ");
        if (at > 0)
            page.append("<a href=\"../").append(revisions.get(at - 1).number()).append("/index.html\">← revision ")
                    .append(revisions.get(at - 1).number()).append("</a> · ");
        page.append("<a href=\"../../../").append(slug).append(".html\">the app</a>");
        if (at < revisions.size() - 1)
            page.append(" · <a href=\"../").append(revisions.get(at + 1).number()).append("/index.html\">revision ")
                    .append(revisions.get(at + 1).number()).append(" →</a>");
        page.append("</div>\n");
        page.append("    </div>\n");
        page.append("    <div class=\"article-body app-page\">\n");
        final StringBuilder changed = new StringBuilder();
        if (at == 0) changed.append("        <p>The application as it was first built.</p>\n");
        else {
            changed.append("        <p>Against revision ").append(revisions.get(at - 1).number()).append(":</p>\n");
            changed.append(renderDiff(diff(revisions.get(at - 1).source().lines().toList(), revision.source().lines().toList())));
        }
        final List<String> used = new ArrayList<>();
        if (revision.info().has("gaps") && revision.info().get("gaps").isJsonArray())
            for (final JsonElement id : revision.info().getAsJsonArray("gaps")) {
                // App.read refuses a gap the ledger does not hold
                final JsonObject gap = app.gaps().asList().stream().map(JsonElement::getAsJsonObject)
                        .filter(known -> text(known, "id").equals(id.getAsString())).findFirst().orElseThrow();
                used.add("<a href=\"../../../" + slug + ".html#gap-" + id.getAsInt() + "\">gap " + id.getAsInt() + "</a>, "
                        + DocsUtil.esc(text(gap, "title")));
            }
        if (!used.isEmpty())
            changed.append("        <p>It uses the fixes for ").append(String.join("; ", used)).append(".</p>\n");
        page.append(section("what changed", changed.toString()));
        page.append(section("verification", verification(app.slug() + "@" + revision.number(), revision.verified())));
        page.append(section("the app", "        <pre><code class=\"language-mtron\">" + DocsUtil.esc(revision.source())
                + "</code></pre>\n"));
        page.append("    </div>\n");
        page.append(SiteChrome.footer(depth));
        return page.toString();
    }

    /**
     * The index, {@code apps/index.html}: what the apps have found so far, a row per app with what it does
     * and how its agent did, then each technique the apps show with the apps that show it.
     */
    static String renderIndex(final List<App> apps) {
        final String depth = "..";
        final StringBuilder page = new StringBuilder();
        page.append(SiteChrome.header(depth, "apps · PhaseShift Studio", MarkdownRunner.articleExtraHead(depth)));
        page.append("    <div class=\"article-doc app-page\">\n");
        page.append("        <h1 class=\"article-title mb-1\">apps</h1>\n");
        page.append("        <small class=\"article-subtitle\">mtron applications agents built from a prompt, each one ")
                .append(TAGLINE).append("</small>\n");
        page.append("    </div>\n");
        page.append("    <div class=\"article-body app-page\">\n");
        page.append("        <p>Each app began as a prompt that asks an agent to build an mtron application. Its page holds"
                + " the prompt and the checks the application must pass, how the agent did the work, the gaps in"
                + " metatron the work found and how fast they were fixed, each revision of the application, and the"
                + " agent's account of the work.</p>\n");
        page.append("        <p>").append(stats(apps)).append("</p>\n");
        page.append("        <table>\n");
        page.append("            <thead><tr><th>app</th><th>what it does</th><th>agent</th><th>minutes</th>"
                + "<th>lines of code as first built</th><th>survey</th><th>gaps fixed</th><th>revisions</th><th>verified</th>"
                + "</tr></thead>\n");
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
                    .append(fixed(app.gaps())).append(" of ").append(app.gaps().size()).append("</td><td>")
                    .append(app.revisions().size()).append("</td><td>")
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
     * What the apps have found so far: how many apps, gaps found and fixed, revisions, and the median time a
     * fixed gap took from found to merged.
     */
    static String stats(final List<App> apps) {
        final List<Duration> turnarounds = new ArrayList<>();
        int gaps = 0;
        int fixed = 0;
        int revisions = 0;
        for (final App app : apps) {
            gaps += app.gaps().size();
            fixed += fixed(app.gaps());
            revisions += app.revisions().size();
            for (final JsonElement gap : app.gaps()) {
                final Duration turnaround = between(text(object(gap.getAsJsonObject(), "found"), "at"),
                        text(object(gap.getAsJsonObject(), "fix"), "merged"));
                if (!turnaround.isNegative()) turnarounds.add(turnaround);
            }
        }
        final StringBuilder line = new StringBuilder();
        line.append(apps.size()).append(apps.size() == 1 ? " app · " : " apps · ").append(gaps)
                .append(gaps == 1 ? " gap found · " : " gaps found · ").append(fixed).append(" fixed");
        if (!turnarounds.isEmpty()) {
            turnarounds.sort(Comparator.naturalOrder());
            final int middle = turnarounds.size() / 2;
            final Duration median = turnarounds.size() % 2 == 1 ? turnarounds.get(middle)
                    : turnarounds.get(middle - 1).plus(turnarounds.get(middle)).dividedBy(2);
            line.append(" · median found → merged ").append(duration(median));
        }
        line.append(" · ").append(revisions).append(revisions == 1 ? " revision" : " revisions");
        return line.toString();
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
    private static String benchmarks(final JsonObject benchmark, final ZoneOffset offset) {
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
                table.append("            <tr><td>").append(DocsUtil.esc(when(text(milestone.getAsJsonObject(), "at"), offset)))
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
     * The gaps the work found and how fast each was fixed: a row per gap with its repro and the workaround
     * the application took, where each fixed gap's time went, and every event of the work in order.
     */
    private static String foundAndFixed(final App app) {
        final StringBuilder html = new StringBuilder();
        html.append("        <table>\n            <thead><tr><th>#</th><th>gap</th><th>found</th><th>fix</th>"
                + "<th>merged</th><th>found → merged</th></tr></thead>\n            <tbody>\n");
        for (final JsonElement element : app.gaps()) {
            final JsonObject gap = element.getAsJsonObject();
            final JsonObject found = object(gap, "found");
            final JsonObject fix = object(gap, "fix");
            final List<String> commits = new ArrayList<>();
            if (fix.has("commits") && fix.get("commits").isJsonArray())
                for (final JsonElement commit : fix.getAsJsonArray("commits"))
                    commits.add("<code>" + DocsUtil.esc(commit.getAsString()) + "</code>");
            final Duration turnaround = between(text(found, "at"), text(fix, "merged"));
            html.append("            <tr id=\"gap-").append(DocsUtil.esc(text(gap, "id"))).append("\"><td>")
                    .append(DocsUtil.esc(text(gap, "id"))).append("</td><td>").append(DocsUtil.esc(text(gap, "title")))
                    .append("<br><small>found during ").append(DocsUtil.esc(text(found, "during")));
            if (!text(gap, "repro").isEmpty())
                html.append(" · repro <code>").append(DocsUtil.esc(text(gap, "repro"))).append("</code>");
            if (!text(gap, "workaround").isEmpty())
                html.append(" · workaround: ").append(DocsUtil.esc(text(gap, "workaround")));
            html.append("</small></td><td>").append(DocsUtil.esc(when(text(found, "at"), app.offset()))).append("</td><td>")
                    .append(commits.isEmpty() ? DocsUtil.esc(text(gap, "status")) : String.join(" ", commits))
                    .append("</td><td>").append(DocsUtil.esc(when(text(fix, "merged"), app.offset()))).append("</td><td>")
                    .append(turnaround.isNegative() ? DocsUtil.esc(text(gap, "status")) : duration(turnaround))
                    .append("</td></tr>\n");
        }
        html.append("            </tbody>\n        </table>\n");
        final StringBuilder stages = new StringBuilder();
        for (final JsonElement element : app.gaps()) {
            final JsonObject gap = element.getAsJsonObject();
            final JsonObject fix = object(gap, "fix");
            final String found = text(object(gap, "found"), "at");
            final String filed = text(object(gap, "filed"), "at");
            if (between(found, text(fix, "merged")).isNegative()) continue;
            stages.append("            <tr><td>").append(DocsUtil.esc(text(gap, "id"))).append("</td><td>")
                    .append(stage(found, filed)).append("</td><td>").append(stage(filed, text(fix, "committed")))
                    .append("</td><td>").append(stage(text(fix, "committed"), text(fix, "merged"))).append("</td><td>")
                    .append(stage(found, text(fix, "merged"))).append("</td></tr>\n");
        }
        if (!stages.isEmpty())
            html.append("        <table>\n            <thead><tr><th>#</th><th>found → filed</th><th>filed → fix committed</th>"
                            + "<th>fix committed → merged</th><th>found → merged</th></tr></thead>\n            <tbody>\n")
                    .append(stages).append("            </tbody>\n        </table>\n");
        html.append("        <table>\n            <thead><tr><th>time</th><th>event</th></tr></thead>\n            <tbody>\n");
        for (final Event event : events(app))
            html.append("            <tr><td>").append(event.at().withOffsetSameInstant(app.offset()).format(WHEN)).append("</td><td>")
                    .append(DocsUtil.esc(event.what())).append("</td></tr>\n");
        html.append("            </tbody>\n        </table>\n");
        return html.toString();
    }

    /**
     * Every event of the work in time order: the build's start and milestones, each gap found, filed, fixed
     * and merged, and each revision.
     */
    static List<Event> events(final App app) {
        final List<Event> events = new ArrayList<>();
        final JsonObject time = object(app.benchmark(), "time");
        event(events, text(time, "started"), "the agent starts on the prompt");
        if (time.has("milestones") && time.get("milestones").isJsonArray())
            for (final JsonElement milestone : time.getAsJsonArray("milestones"))
                event(events, text(milestone.getAsJsonObject(), "at"), text(milestone.getAsJsonObject(), "what"));
        for (final JsonElement element : app.gaps()) {
            final JsonObject gap = element.getAsJsonObject();
            final String id = "gap " + text(gap, "id");
            final JsonObject fix = object(gap, "fix");
            event(events, text(object(gap, "found"), "at"), id + " found: " + text(gap, "title"));
            event(events, text(object(gap, "filed"), "at"), id + " filed as a " + text(object(gap, "filed"), "as"));
            event(events, text(fix, "committed"), id + " fixed in " + text(fix, "commits"));
            event(events, text(fix, "merged"), id + "'s fix merged to main");
        }
        for (final Revision revision : app.revisions())
            event(events, text(revision.info(), "at"), "revision " + revision.number() + ": " + text(revision.info(), "why"));
        events.sort(Comparator.comparing(Event::at));
        return events;
    }

    private static void event(final List<Event> events, final String at, final String what) {
        if (!at.isEmpty()) events.add(new Event(time(at), what));
    }

    /**
     * The revisions as a table, the last one the application as it stands, each linking to its page.
     */
    private static String revisions(final App app) {
        final String slug = DocsUtil.esc(app.slug());
        final StringBuilder html = new StringBuilder();
        html.append("        <table>\n            <thead><tr><th>revision</th><th>when</th><th>by</th><th>why</th>"
                + "<th>uses the fixes for</th><th>verified</th></tr></thead>\n            <tbody>\n");
        for (final Revision revision : app.revisions()) {
            final JsonObject info = revision.info();
            html.append("            <tr><td><a href=\"").append(slug).append("/revision/").append(revision.number())
                    .append("/index.html\">").append(revision.number()).append("</a></td><td>")
                    .append(DocsUtil.esc(when(text(info, "at"), app.offset()))).append("</td><td>").append(DocsUtil.esc(text(info, "by")))
                    .append("</td><td>").append(DocsUtil.esc(text(info, "why"))).append("</td><td>")
                    .append(text(info, "gaps").isEmpty() ? "" : "gaps " + DocsUtil.esc(text(info, "gaps")))
                    .append("</td><td>").append(revision.verified().size() == 0 ? "not yet"
                            : DocsUtil.esc(text(revision.verified(), "checks")) + " checks on <code>"
                            + DocsUtil.esc(text(revision.verified(), "commit")) + "</code>")
                    .append("</td></tr>\n");
        }
        html.append("            </tbody>\n        </table>\n");
        return html.toString();
    }

    /**
     * The application: how to run it, what its first run held, and its source, a tab per revision with the
     * last one open, so a reader can thumb through the application as each revision left it.
     */
    private static String application(final App app) {
        final String slug = DocsUtil.esc(app.slug());
        final StringBuilder html = new StringBuilder();
        html.append("        <p>Run it from the checkout root: <code>bin/metatron -b docs/apps/").append(slug).append('/')
                .append(slug).append(".app.mtron</code></p>\n");
        final JsonObject outcome = object(app.benchmark(), "outcome");
        if (outcome.size() > 0) {
            html.append("        <p>What the application as it was first built held after its run:</p>\n");
            html.append("        <table>\n            <tbody>\n");
            for (final String key : outcome.keySet()) row(html, key.replace('_', ' '), text(outcome, key));
            html.append("            </tbody>\n        </table>\n");
        }
        if (app.revisions().isEmpty()) {
            html.append("        <pre><code class=\"language-mtron\">").append(DocsUtil.esc(app.source()))
                    .append("</code></pre>\n");
            return html.toString();
        }
        html.append("        <ul class=\"nav nav-tabs app-revision-tabs\" role=\"tablist\">\n");
        for (final Revision revision : app.revisions()) {
            final boolean last = revision.equals(app.revisions().getLast());
            final String pane = slug + "-revision-" + revision.number();
            html.append("            <li class=\"nav-item\" role=\"presentation\"><button class=\"nav-link")
                    .append(last ? " active" : "").append("\" id=\"").append(slug).append("-tab-").append(revision.number())
                    .append("\" data-bs-toggle=\"tab\" data-bs-target=\"#").append(pane).append("\" type=\"button\" role=\"tab\"")
                    .append(" aria-controls=\"").append(pane).append("\" aria-selected=\"").append(last).append("\">revision ")
                    .append(revision.number()).append("</button></li>\n");
        }
        html.append("        </ul>\n        <div class=\"tab-content\">\n");
        for (final Revision revision : app.revisions()) {
            final boolean last = revision.equals(app.revisions().getLast());
            final JsonObject info = revision.info();
            html.append("        <div class=\"tab-pane fade").append(last ? " show active" : "").append("\" id=\"").append(slug)
                    .append("-revision-").append(revision.number()).append("\" role=\"tabpanel\" aria-labelledby=\"").append(slug)
                    .append("-tab-").append(revision.number()).append("\">\n");
            html.append("        <p class=\"app-revision-note\">").append(DocsUtil.esc(text(info, "why"))).append(" · by ")
                    .append(DocsUtil.esc(text(info, "by"))).append(", ").append(DocsUtil.esc(when(text(info, "at"), app.offset())))
                    .append(" · ")
                    .append(revision.verified().size() == 0 ? "not verified yet"
                            : "passed " + DocsUtil.esc(text(revision.verified(), "checks")) + " checks on <code>"
                            + DocsUtil.esc(text(revision.verified(), "commit")) + "</code>")
                    .append(" · <a href=\"").append(slug).append("/revision/").append(revision.number())
                    .append("/index.html\">its page</a></p>\n");
            html.append("        <pre><code class=\"language-mtron\">").append(DocsUtil.esc(revision.source()))
                    .append("</code></pre>\n        </div>\n");
        }
        html.append("        </div>\n");
        return html.toString();
    }

    /**
     * The last run of the application's checks, or how to make one: {@code bin/metatron-apps verify} of
     * {@code target}, an app's slug or, for one revision, {@code <slug>@<n>}.
     */
    private static String verification(final String target, final JsonObject verified) {
        if (verified.size() == 0)
            return "        <p>Not verified yet: <code>bin/metatron-apps verify " + DocsUtil.esc(target)
                    + "</code> runs the application's checks and records the result here.</p>\n";
        return "        <p>The application passed " + DocsUtil.esc(text(verified, "checks")) + " checks on commit <code>"
                + DocsUtil.esc(text(verified, "commit")) + "</code>, " + DocsUtil.esc(text(verified, "date")) + ".</p>\n";
    }

    /**
     * The lines of {@code to} against {@code from} as a unified diff: each line marked {@code " "},
     * {@code "-"} or {@code "+"}, a removed line before the line that replaced it, and only the changed lines
     * with three unchanged lines on either side; {@code "@"} stands for a run of unchanged lines left out.
     */
    static List<String> diff(final List<String> from, final List<String> to) {
        final int[][] common = new int[from.size() + 1][to.size() + 1];
        for (int i = from.size() - 1; i >= 0; i--)
            for (int j = to.size() - 1; j >= 0; j--)
                common[i][j] = from.get(i).equals(to.get(j)) ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
        final List<String> lines = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < from.size() || j < to.size()) {
            if (i < from.size() && j < to.size() && from.get(i).equals(to.get(j))) {
                lines.add(" " + from.get(i));
                i++;
                j++;
            } else if (i < from.size() && (j == to.size() || common[i + 1][j] >= common[i][j + 1])) {
                lines.add("-" + from.get(i));
                i++;
            } else {
                lines.add("+" + to.get(j));
                j++;
            }
        }
        final boolean[] kept = new boolean[lines.size()];
        for (int k = 0; k < lines.size(); k++)
            if (!lines.get(k).startsWith(" "))
                for (int c = Math.max(0, k - 3); c <= Math.min(lines.size() - 1, k + 3); c++) kept[c] = true;
        final List<String> hunks = new ArrayList<>();
        for (int k = 0; k < lines.size(); k++) {
            if (kept[k]) hunks.add(lines.get(k));
            else if (k == 0 || kept[k - 1]) hunks.add("@");
        }
        return hunks;
    }

    private static String renderDiff(final List<String> hunks) {
        final StringBuilder html = new StringBuilder("        <pre class=\"app-diff\"><code class=\"nohighlight\">");
        for (final String line : hunks) {
            if (line.equals("@")) {
                html.append("<span class=\"app-diff-skip\">⋯</span>\n");
                continue;
            }
            final String kind = switch (line.charAt(0)) {
                case '+' -> "app-diff-add";
                case '-' -> "app-diff-del";
                default -> "app-diff-same";
            };
            html.append("<span class=\"").append(kind).append("\">").append(DocsUtil.esc(line)).append("</span>\n");
        }
        return html.append("</code></pre>\n").toString();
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

    /**
     * A span of time as days and hours, hours and minutes, or minutes.
     */
    static String duration(final Duration span) {
        final long minutes = span.toMinutes();
        if (minutes >= 24 * 60) return minutes / (24 * 60) + " d " + minutes % (24 * 60) / 60 + " h";
        if (minutes >= 60) return minutes / 60 + " h " + String.format(Locale.ROOT, "%02d", minutes % 60) + " m";
        return minutes + " m";
    }

    /**
     * The time from {@code from} to {@code to}, two ISO times with an offset; a negative span when either
     * is absent.
     */
    private static Duration between(final String from, final String to) {
        return from.isEmpty() || to.isEmpty() ? Duration.ofSeconds(-1) : Duration.between(time(from), time(to));
    }

    private static String stage(final String from, final String to) {
        final Duration span = between(from, to);
        return span.isNegative() ? "" : duration(span);
    }

    /**
     * An ISO time with an offset, as written in an app's records; anything else stops the build.
     */
    private static OffsetDateTime time(final String at) {
        try {
            return OffsetDateTime.parse(at);
        } catch (final DateTimeParseException e) {
            throw MTronException.of("%s is not a time with an offset, as 2026-12-25T07:40:30-07:00", at);
        }
    }

    /**
     * An ISO time on one clock, {@code offset}'s: a merge read from a reflog may carry another offset than the
     * work's own times, and a page that printed each at its own would read out of order.
     */
    private static String when(final String at, final ZoneOffset offset) {
        return at.isEmpty() ? "" : time(at).withOffsetSameInstant(offset).format(WHEN);
    }

    private static String clock(final ZoneOffset offset) {
        return offset.equals(ZoneOffset.UTC) ? "UTC" : "UTC" + offset.getId();
    }

    private static int fixed(final JsonArray gaps) {
        int fixed = 0;
        for (final JsonElement gap : gaps) if (text(gap.getAsJsonObject(), "status").equals("fixed")) fixed++;
        return fixed;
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

    private static JsonObject jsonIfAny(final Path file) throws IOException {
        return Files.isRegularFile(file) ? json(file) : new JsonObject();
    }

    /**
     * One event of an app's work: when it happened and what happened.
     */
    record Event(OffsetDateTime at, String what) {
    }

    /**
     * One revision of an application, kept as it was: its number, its source, its record (when, by whom,
     * why, and the gaps whose fixes it uses) and the last run of its checks (an empty record when none).
     */
    record Revision(int number, String source, JsonObject info, JsonObject verified) {
    }

    /**
     * One app as its directory holds it: the published entry, the prompt, the application file, the
     * benchmark record, the experience, the gap ledger and the revisions in order. Its verification is its
     * last revision's, or the app's own {@code verified.json} before it has a revision.
     */
    record App(DocsUtil.PublishedApp entry, String prompt, String source, JsonObject benchmark,
               String experience, JsonArray gaps, List<Revision> revisions, JsonObject verified) {

        /**
         * Read an app's directory. A revision without its {@code revision.json}, or one that uses the fix of a
         * gap the ledger does not hold, stops the build, naming it, rather than show a revision by nobody or
         * link a gap the page lacks.
         */
        static App read(final Path appsDir, final DocsUtil.PublishedApp entry) throws IOException {
            final Path dir = appsDir.resolve(entry.slug());
            final String file = entry.slug() + ".app.mtron";
            final Path gapsFile = dir.resolve("gaps.json");
            final JsonArray gaps = Files.isRegularFile(gapsFile)
                    ? JsonParser.parseString(Files.readString(gapsFile, StandardCharsets.UTF_8)).getAsJsonArray()
                    : new JsonArray();
            final List<Revision> revisions = new ArrayList<>();
            final Path revisionDir = dir.resolve("revision");
            if (Files.isDirectory(revisionDir))
                try (final var numbers = Files.list(revisionDir)) {
                    for (final Path number : numbers.filter(n -> n.getFileName().toString().matches("[1-9][0-9]*"))
                            .sorted(Comparator.comparingInt(n -> Integer.parseInt(n.getFileName().toString()))).toList()) {
                        if (!Files.isRegularFile(number.resolve("revision.json")))
                            throw MTronException.of("%s holds no revision.json, which bin/metatron-apps revise writes", number);
                        final JsonObject info = json(number.resolve("revision.json"));
                        if (info.has("gaps") && info.get("gaps").isJsonArray())
                            for (final JsonElement id : info.getAsJsonArray("gaps"))
                                if (gaps.asList().stream().noneMatch(gap -> text(gap.getAsJsonObject(), "id").equals(id.getAsString())))
                                    throw MTronException.of("%s uses the fix for gap %s, which %s does not hold", number,
                                            id.getAsString(), gapsFile);
                        revisions.add(new Revision(Integer.parseInt(number.getFileName().toString()),
                                Files.readString(number.resolve(file), StandardCharsets.UTF_8), info,
                                jsonIfAny(number.resolve("verified.json"))));
                    }
                }
            return new App(entry,
                    Files.readString(dir.resolve("prompt.md"), StandardCharsets.UTF_8),
                    Files.readString(dir.resolve(file), StandardCharsets.UTF_8),
                    json(dir.resolve("benchmark.json")),
                    Files.readString(dir.resolve("experience.md"), StandardCharsets.UTF_8),
                    gaps,
                    List.copyOf(revisions),
                    revisions.isEmpty() ? jsonIfAny(dir.resolve("verified.json")) : revisions.getLast().verified());
        }

        String slug() {
            return this.entry.slug();
        }

        /**
         * The offset the app's pages show every time at: the one its work began in, UTC when the benchmark
         * gives no start.
         */
        ZoneOffset offset() {
            final String started = text(object(this.benchmark, "time"), "started");
            return started.isEmpty() ? ZoneOffset.UTC : time(started).getOffset();
        }
    }
}
