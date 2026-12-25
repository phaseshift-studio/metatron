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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.docs.AppPageGenerator.App;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
     * Two published apps that share a technique, and a third that is not published.
     */
    private static Path apps(final Path tmp) throws IOException {
        final Path apps = tmp.resolve("apps");
        app(apps, "crawl", true);
        app(apps, "chat", false);
        app(apps, "draft", false);
        Files.writeString(tmp.resolve("published-apps.json"), """
                [ { "slug": "crawl", "title": "crawl", "icon": "bi-diagram-3", "summary": "A crawler.",
                    "techniques": ["a cluster from clstr harvest", "web pages read through http_client"] },
                  { "slug": "chat", "summary": "A chat.", "techniques": ["a cluster from clstr harvest"] },
                  { "slug": "draft", "enabled": false } ]""");
        return apps;
    }

    private static void app(final Path apps, final String slug, final boolean verified) throws IOException {
        final Path dir = apps.resolve(slug);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("prompt.md"), "# " + slug + "\n\nBuild an mtron application that crawls.\n\n"
                + "## Acceptance checks\n\n1. four peers are harvested\n");
        Files.writeString(dir.resolve(slug + ".app.mtron"), SOURCE);
        Files.writeString(dir.resolve("benchmark.json"), """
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
                  "survey": { "docs_findability": 4, "error_messages": 2, "overall": 4 } }""");
        Files.writeString(dir.resolve("experience.md"), "# Experience\n\n## Survey\n\nThe language part was fast.\n");
        if (verified)
            Files.writeString(dir.resolve("verified.json"), "{ \"commit\": \"f34a7ac42\", \"date\": \"2026-12-25\", \"checks\": 12 }");
    }

    private static App read(final Path tmp, final String slug) throws IOException {
        final Path apps = apps(tmp);
        return DocsUtil.readPublishedApps(tmp.resolve("published-apps.json")).stream()
                .filter(entry -> entry.slug().equals(slug)).findFirst().map(entry -> {
                    try {
                        return App.read(apps.resolve(slug), entry);
                    } catch (final IOException e) {
                        throw new IllegalStateException(e);
                    }
                }).orElseThrow();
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

    @Test
    public void testPageCarriesEachPartOfTheApp(@TempDir final Path tmp) throws IOException {
        final String page = AppPageGenerator.renderPage(read(tmp, "crawl"));

        assertTrue(page.contains("<title>crawl · PhaseShift Studio</title>"), "the page is titled for its app: " + page);
        assertTrue(page.contains("<small class=\"article-subtitle\">a metatron bomb · A crawler."),
                "the tagline and the summary sit under the title: " + page);
        assertTrue(page.contains("built by claude-opus-5-5 in Claude Code desktop, 2026-12-25"), "the agent: " + page);
        // the problem: the prompt's own title line gives way to the section, and its headings move one level down
        assertTrue(page.contains("<h2>the problem</h2>") && page.contains("Build an mtron application that crawls."),
                "the prompt is the first section: " + page);
        assertTrue(page.contains(">Acceptance checks</h3>"), "the prompt's headings sit under the section: " + page);
        assertFalse(page.contains(">crawl</h2>"), "the prompt's title line is dropped: " + page);
        // the benchmarks: grouped counts, the start, the milestones and the stars
        assertTrue(page.contains("<td>minutes to the verified app</td><td>90</td>"), "the times: " + page);
        assertTrue(page.contains("<td>tokens</td><td>161 requests · 238,413 output</td>"), "the tokens: " + page);
        assertTrue(page.contains("<td>tokens counted from</td><td>the session transcript</td>"), "their source: " + page);
        assertTrue(page.contains("<td>consulted</td><td>docs/skills, lib/phaseshift/clstr</td>"), "what it read: " + page);
        assertTrue(page.contains("<td>07:22:54</td><td>fetch, parse and store on one node</td>"), "the milestones: " + page);
        assertTrue(page.contains("<td>error messages</td><td>★★☆☆☆</td>"), "a survey score is five stars: " + page);
        // the app: how to run it, its outcome, and its source, escaped but otherwise as written
        assertTrue(page.contains("<code>bin/metatron -b docs/apps/crawl/crawl.app.mtron</code>"), "how to run it: " + page);
        assertTrue(page.contains("<td>pages per peer</td><td>//1 2 · //2 4</td>"), "the outcome: " + page);
        assertTrue(page.contains("<pre><code class=\"language-mtron\">[== crawl -- a metatron bomb ==]\n&lt;Seed&gt;.repeat"),
                "the source is a highlighted block, escaped: " + page);
        assertTrue(page.contains("${_}"), "a template is no math: the source keeps its ${...}: " + page);
        // the experience and the verification
        assertTrue(page.contains("<h2>experience</h2>") && page.contains(">Survey</h3>"), "the experience: " + page);
        assertTrue(page.contains("passed 12 checks on commit <code>f34a7ac42</code>, 2026-12-25"), "the verification: " + page);
        // the site chrome, its links climbing from apps/ to the root, the apps menu among them
        assertTrue(page.contains("href=\"../css/metatron.css\""), "header assets resolve one level down: " + page);
        assertTrue(page.contains("href=\"../css/theory-article.css\""), "the page wears the articles' look: " + page);
        assertTrue(page.contains("href=\"../apps/index.html\""), "the apps menu resolves from apps/: " + page);
        assertTrue(page.contains("<footer"), "the page carries the site footer: " + page);
    }

    @Test
    public void testAnUnverifiedAppSaysHowToVerifyIt(@TempDir final Path tmp) throws IOException {
        final String page = AppPageGenerator.renderPage(read(tmp, "chat"));

        assertTrue(page.contains("Not verified yet: <code>bin/metatron-apps verify chat</code>"), page);
        assertTrue(page.contains("<title>chat · PhaseShift Studio</title>"), "a missing title is the slug: " + page);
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

    @Test
    public void testWriteRewritesOnlyChangedFiles(@TempDir final Path tmp) throws IOException {
        final App crawl = read(tmp, "crawl");
        final Path website = tmp.resolve("website");

        assertEquals(2, AppPageGenerator.write(website, crawl), "a new page and its application file are written");
        assertEquals(0, AppPageGenerator.write(website, crawl), "an unchanged app writes nothing");
        Files.writeString(website.resolve("apps/crawl.html"), "stale\n");
        assertEquals(1, AppPageGenerator.write(website, crawl), "a changed page alone is rewritten");
    }
}
