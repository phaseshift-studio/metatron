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

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.docs.AppPageGenerator.App;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * An app is a directory of docs/apps/ named by its slug, and docs/published-apps.json decides which
 * apps the site shows. The generator reads each published app's files as they are and writes its page,
 * a copy of its application file and the index; it evaluates nothing.
 */
public class AppPageGeneratorTest extends AbstractMetatronTest {

    private static final String SOURCE = """
            [== crawl -- a metatron bomb ==]
            <Seed>.repeat?<=uri{*}(code=>*<https://x.org/${_}>.select('(?<=href=")[^"]+'),until=>loop()?>1);
            """;

    /**
     * A benchmark with every part the page shows.
     */
    private static final String FULL = """
            { "date": "2026-12-25",
              "agent": { "model": "claude-opus-5-5", "harness": "claude", "client": "Claude Code desktop",
                         "effort": "max", "start": "warm", "consulted": ["docs/skills", "lib/phaseshift/clstr"] },
              "repository": { "base": "00059b232" },
              "time": { "minutes_to_first_working_run": 37, "minutes_to_verified": 90, "minutes_total": 93,
                        "milestones": [ { "at": "07:22:54", "what": "fetch, parse and store on one node" } ] },
              "runs": { "docs_probes": 14 },
              "tokens_source": "the session transcript",
              "tokens": { "requests": 161, "output": 238413 },
              "result": { "lines": 87, "code_lines": 47, "statements": 23 },
              "outcome": { "pages": 14, "pages_per_peer": { "//1": 2, "//2": 4 } },
              "survey": { "docs_findability": 4, "error_messages": 2, "overall": 4 } }""";

    /**
     * A benchmark that names only its agent's model.
     */
    private static final String BARE = "{ \"agent\": { \"model\": \"claude-opus-5-5\" } }";

    /**
     * Two published apps that share a technique, and a third that is not published.
     */
    private static Path apps(final Path tmp) throws IOException {
        final Path apps = tmp.resolve("apps");
        app(apps, "crawl", FULL, true);
        app(apps, "chat", BARE, false);
        app(apps, "draft", BARE, false);
        Files.writeString(tmp.resolve("published-apps.json"), """
                [ { "slug": "crawl", "title": "crawl", "icon": "bi-diagram-3", "summary": "A crawler.",
                    "techniques": ["a cluster from clstr harvest", "web pages read through http_client"] },
                  { "slug": "chat", "summary": "A chat.", "techniques": ["a cluster from clstr harvest"] },
                  { "slug": "draft", "enabled": false } ]""");
        return apps;
    }

    private static void app(final Path apps, final String slug, final String benchmark, final boolean verified)
            throws IOException {
        final Path dir = apps.resolve(slug);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("prompt.md"), "# " + slug + "\n\nBuild an mtron application that crawls.\n\n"
                + "## Acceptance checks\n\n1. four peers are harvested\n");
        Files.writeString(dir.resolve(slug + ".app.mtron"), SOURCE);
        Files.writeString(dir.resolve("benchmark.json"), benchmark);
        Files.writeString(dir.resolve("experience.md"), "# Experience\n\n## Survey\n\nThe language part was fast.\n");
        if (verified)
            Files.writeString(dir.resolve("verified.json"), "{ \"commit\": \"f34a7ac42\", \"date\": \"2026-12-25\", \"checks\": 10 }");
    }

    private static App read(final Path tmp, final String slug) throws IOException {
        final Path apps = apps(tmp);
        final DocsUtil.PublishedApp entry = DocsUtil.readPublishedApps(tmp.resolve("published-apps.json")).stream()
                .filter(published -> published.slug().equals(slug)).findFirst().orElseThrow();
        return App.read(apps, entry);
    }

    /**
     * The page's article body, where everything the app's own files decide is rendered.
     */
    private static String body(final String page) {
        final int start = page.indexOf("<div class=\"article-body\">");
        return page.substring(start, page.indexOf("\n    </div>\n", start));
    }

    @Test
    public void testMainWritesAPagePerPublishedAppAndTheIndex(@TempDir final Path tmp) throws IOException {
        final Path apps = apps(tmp);
        final Path website = tmp.resolve("website");
        AppPageGenerator.main(new String[]{"-a", apps.toString(), "-p", tmp.resolve("published-apps.json").toString(),
                "-w", website.toString()});

        for (final String slug : List.of("crawl", "chat")) {
            assertTrue(Files.isRegularFile(website.resolve("apps/" + slug + ".html")), slug + " gets a page");
            assertEquals(SOURCE, Files.readString(website.resolve("apps/" + slug + "/" + slug + ".app.mtron")),
                    slug + "'s application file is copied as it is");
        }
        assertFalse(Files.exists(website.resolve("apps/draft.html")), "an app that is not published gets no page");
        final String index = Files.readString(website.resolve("apps/index.html"));
        assertTrue(index.contains("<a href=\"crawl.html\">crawl</a>") && index.contains("<a href=\"chat.html\">chat</a>"),
                "the index links each published app: " + index);
        assertFalse(index.contains("draft"), "and only those: " + index);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<title>crawl · PhaseShift Studio</title>                                       % the page is titled for its app",
            "<small class=\"article-subtitle\">a metatron bomb · A crawler.                  % the tagline and the summary",
            "built by claude-opus-5-5 in Claude Code desktop, 2026-12-25                     % the agent",
            "<h2>the problem</h2>                                                            % the prompt is the first section",
            "Build an mtron application that crawls.                                         % the prompt",
            ">Acceptance checks</h3>                                                         % the prompt headings sit under the section",
            "<td>agent</td><td>claude-opus-5-5 · claude · Claude Code desktop · max effort</td> % the agent row",
            "<td>minutes to the verified app</td><td>90</td>                                 % the times",
            "<td>tokens</td><td>161 requests · 238,413 output</td>                           % the tokens, grouped by thousands",
            "<td>tokens counted from</td><td>the session transcript</td>                     % where the tokens were counted",
            "<td>consulted</td><td>docs/skills, lib/phaseshift/clstr</td>                    % what the agent read",
            "<td>07:22:54</td><td>fetch, parse and store on one node</td>                   % the milestones",
            "<td>error messages</td><td>★★☆☆☆</td>                                           % a survey score as five stars",
            "<code>bin/metatron -b docs/apps/crawl/crawl.app.mtron</code>                    % how to run it",
            "<td>pages per peer</td><td>//1 2 · //2 4</td>                                   % the outcome",
            "<pre><code class=\"language-mtron\">[== crawl -- a metatron bomb ==]              % the source, a highlighted block",
            "&lt;Seed&gt;.repeat?&lt;=uri{*}                                                 % escaped",
            "x.org/${_}                                                                      % a template is no math",
            "<h2>experience</h2>                                                             % the experience",
            ">Survey</h3>                                                                    % the experience headings",
            "passed 10 checks on commit <code>f34a7ac42</code>, 2026-12-25                   % the verification",
            "href=\"../css/metatron.css\"                                                    % header assets resolve from apps/",
            "href=\"../css/theory-article.css\"                                              % the articles look",
            "href=\"../apps/index.html\"                                                     % the apps menu resolves from apps/",
            "<footer                                                                         % the site footer"})
    public void testPageCarriesEachPartOfTheApp(final String fragment, final String why, @TempDir final Path tmp)
            throws IOException {
        final String page = AppPageGenerator.renderPage(read(tmp, "crawl"));
        assertTrue(page.contains(fragment), why + ": " + page);
    }

    @Test
    public void testAPartTheAppLacksGivesNothing(@TempDir final Path tmp) throws IOException {
        final String crawl = AppPageGenerator.renderPage(read(tmp, "crawl"));
        assertFalse(crawl.contains(">crawl</h2>"), "the prompt's own title line gives way to the section: " + crawl);

        final String chat = body(AppPageGenerator.renderPage(read(tmp, "chat")));
        assertTrue(chat.contains("<td>agent</td><td>claude-opus-5-5</td>"), "the one field the record holds: " + chat);
        for (final String absent : List.of("<td>tool calls</td>", "effort", "<td>tokens</td>", "<th>milestone</th>",
                "<th>survey</th>", "<td>pages</td>"))
            assertFalse(chat.contains(absent), "a field the record lacks gives no row: " + absent + " in " + chat);
        assertTrue(chat.contains("Not verified yet: <code>bin/metatron-apps verify chat</code>"), chat);
        assertTrue(AppPageGenerator.renderPage(read(tmp, "chat")).contains("<title>chat · PhaseShift Studio</title>"),
                "a missing title is the slug");
    }

    @Test
    public void testIndexListsTheAppsThenEachTechniqueWithItsApps(@TempDir final Path tmp) throws IOException {
        final String index = AppPageGenerator.renderIndex(List.of(read(tmp, "crawl"), read(tmp, "chat")));

        assertTrue(index.contains("each one a metatron bomb"), "the tagline: " + index);
        assertTrue(index.contains("<tr><td><a href=\"crawl.html\">crawl</a></td><td>A crawler.</td><td>claude-opus-5-5</td>"
                + "<td>90</td><td>47</td><td>★★★★☆</td><td><code>f34a7ac42</code></td></tr>"), "a row per app: " + index);
        assertTrue(index.contains("<td>not yet</td>"), "an unverified app says so: " + index);
        assertTrue(index.contains("<li>a cluster from clstr harvest: <a href=\"crawl.html\">crawl</a>, <a href=\"chat.html\">chat</a></li>"),
                "a technique lists every app that shows it, in order: " + index);
        assertTrue(index.contains("<li>web pages read through http_client: <a href=\"crawl.html\">crawl</a></li>"), index);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "{\"requests\":161,\"output\":238413}  % 161 requests · 238,413 output",
            "{\"requests\":3,\"note\":\"n/a\"}     % 3 requests",
            "{\"note\":\"n/a\",\"model\":{}}       % ''",
            "{}                                    % ''"})
    public void testCountsShowOnlyNumbers(final String record, final String shown) {
        assertEquals(shown, AppPageGenerator.counts(JsonParser.parseString(record).getAsJsonObject()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"1 % ★☆☆☆☆", "4 % ★★★★☆", "5 % ★★★★★"})
    public void testAScoreIsFiveStarsFilledUpToIt(final String score, final String stars) {
        assertEquals(stars, AppPageGenerator.stars(JsonParser.parseString("{\"tooling\":" + score + "}").getAsJsonObject(), "tooling"));
        assertEquals("", AppPageGenerator.stars(new JsonObject(), "tooling"), "no score shows no stars");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "6", "-1", "4.5", "\"four\""})
    public void testAScoreThatIsNoWholeNumberFromOneToFiveStopsTheBuild(final String score) {
        final JsonObject survey = JsonParser.parseString("{\"tooling\":" + score + "}").getAsJsonObject();
        final MTronException refused = assertThrows(MTronException.class, () -> AppPageGenerator.stars(survey, "tooling"));
        assertTrue(refused.getMessage().contains("tooling"), "the refusal names the dimension: " + refused.getMessage());
    }

    @Test
    public void testWriteRewritesOnlyChangedFiles(@TempDir final Path tmp) throws IOException {
        final App crawl = read(tmp, "crawl");
        final Path website = tmp.resolve("website");

        assertEquals(2, AppPageGenerator.write(website, crawl), "a new page and its application file are written");
        assertEquals(0, AppPageGenerator.write(website, crawl), "an unchanged app writes nothing");
        Files.writeString(website.resolve("apps/crawl.html"), "stale\n");
        assertEquals(1, AppPageGenerator.write(website, crawl), "a changed page alone is rewritten");
        assertEquals(AppPageGenerator.renderPage(crawl), Files.readString(website.resolve("apps/crawl.html")),
                "and holds the current page again");
    }

    @Test
    public void testEachCommittedAppPageIsWhatItsFilesRender() throws IOException {
        // the site serves docs/website/apps as committed: each page's body is what the generator renders from the app
        for (final DocsUtil.PublishedApp entry : DocsUtil.readPublishedApps(Path.of("docs/published-apps.json"))) {
            final String committed = Files.readString(Path.of("docs/website/apps").resolve(entry.slug() + ".html"));
            assertEquals(body(AppPageGenerator.renderPage(App.read(Path.of("docs/apps"), entry))), body(committed),
                    entry.slug() + "'s committed page is stale: bin/metatron-site app");
        }
    }
}
