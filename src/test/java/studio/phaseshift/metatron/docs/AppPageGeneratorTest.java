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
import java.util.ArrayList;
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
                        "started": "2026-12-25T07:13:14-07:00",
                        "milestones": [ { "at": "2026-12-25T07:22:54-07:00", "what": "fetch, parse and store on one node" } ] },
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

    /**
     * Three gaps: two fixed, one open. Gap 1's merge is written in UTC, as a reflog may record it, and is the
     * same instant as 14:49:19-07:00, so every row that shows it asserts the page's one clock.
     */
    private static final String GAPS = """
            [ { "id": 1, "title": "a uri with an en dash does not round-trip", "status": "fixed",
                "found": { "at": "2026-12-25T07:40:30-07:00", "during": "docs probe 9" },
                "repro": "[a=>{<a–b>}]", "workaround": "percent-encode the dash",
                "filed": { "at": "2026-12-25T08:45:36-07:00", "as": "task: fix the uri round trip" },
                "fix": { "commits": ["88c1570cd", "c4a28e5f0"], "committed": "2026-12-25T14:47:56-07:00",
                         "merged": "2026-12-25T21:49:19+00:00" } },
              { "id": 2, "title": "order() over placed data fails", "status": "fixed",
                "found": { "at": "2026-12-25T08:09:59-07:00", "during": "the first boot" },
                "filed": { "at": "2026-12-25T08:45:43-07:00", "as": "task: fix kmerge" },
                "fix": { "commits": ["f34a7ac42"], "committed": "2026-12-25T13:31:34-07:00",
                         "merged": "2026-12-25T13:54:33-07:00" } },
              { "id": 3, "title": "no User-Agent", "status": "open",
                "found": { "at": "2026-12-25T07:38:02-07:00", "during": "docs probe 8" } } ]""";

    private static void revision(final Path dir, final int number, final String source, final String info,
                                 final boolean verified) throws IOException {
        final Path revision = Files.createDirectories(dir.resolve("revision").resolve(String.valueOf(number)));
        Files.writeString(revision.resolve(dir.getFileName() + ".app.mtron"), source);
        Files.writeString(revision.resolve("revision.json"), info);
        if (verified)
            Files.writeString(revision.resolve("verified.json"), "{ \"commit\": \"f34a7ac42\", \"date\": \"2026-12-25\", \"checks\": 10 }");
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
        if (verified) {
            Files.writeString(dir.resolve("gaps.json"), GAPS);
            revision(dir, 1, SOURCE.replace("until=>loop()?>1", "until=>loop()?>0"),
                    "{ \"at\": \"2026-12-25T08:42:49-07:00\", \"by\": \"claude-opus-5-5\", \"why\": \"as built\", \"gaps\": [] }",
                    false);
            revision(dir, 2, SOURCE,
                    "{ \"at\": \"2026-12-25T15:30:00-07:00\", \"by\": \"claude-opus-5-5\", \"why\": \"drop the workarounds\", \"gaps\": [1, 2] }",
                    true);
        }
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
        final int start = page.indexOf("<div class=\"article-body app-page\">");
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
            "built by claude-opus-5-5 in Claude Code desktop, 2026-12-25 · times at UTC-07:00 % the agent, and the clock its times are on",
            "<p>The agent's work on the application as it was first built.</p>               % the benchmarks are the first build's",
            "<p>What the application as it was first built held after its run:</p>           % so is the outcome",
            "<h2>the problem</h2>                                                            % the prompt is the first section",
            "Build an mtron application that crawls.                                         % the prompt",
            ">Acceptance checks</h3>                                                         % the prompt headings sit under the section",
            "<td>agent</td><td>claude-opus-5-5 · claude · Claude Code desktop · max effort</td> % the agent row",
            "<td>minutes to the verified app</td><td>90</td>                                 % the times",
            "<td>tokens</td><td>161 requests · 238,413 output</td>                           % the tokens, grouped by thousands",
            "<td>tokens counted from</td><td>the session transcript</td>                     % where the tokens were counted",
            "<td>consulted</td><td>docs/skills, lib/phaseshift/clstr</td>                    % what the agent read",
            "<td>2026-12-25 07:22</td><td>fetch, parse and store on one node</td>           % the milestones",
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
            "<footer                                                                         % the site footer",
            "<h2>found and fixed</h2>                                                        % the gaps the work found",
            "<tr id=\"gap-1\"><td>1</td><td>a uri with an en dash does not round-trip         % a gap row, an anchor to link",
            "repro <code>[a=&gt;{&lt;a–b&gt;}]</code> · workaround: percent-encode the dash   % its repro and workaround",
            "<td><code>88c1570cd</code> <code>c4a28e5f0</code></td><td>2026-12-25 14:49</td><td>7 h 08 m</td> % its fix and found to merged",
            "<td>3</td><td>no User-Agent<br><small>found during docs probe 8</small></td><td>2026-12-25 07:38</td><td>open</td><td></td><td>open</td> % an open gap",
            "<tr><td>2</td><td>35 m</td><td>4 h 45 m</td><td>22 m</td><td>5 h 44 m</td></tr> % where a fix took its time",
            "<td>2026-12-25 14:49</td><td>gap 1&#39;s fix merged to main</td>                % the timeline",
            "<h2>revisions</h2>                                                              % the revisions",
            "<a href=\"crawl/revision/2/index.html\">2</a></td><td>2026-12-25 15:30</td><td>claude-opus-5-5</td><td>drop the workarounds</td><td>gaps 1, 2</td><td>10 checks on <code>f34a7ac42</code></td> % a revision row",
            "<button class=\"nav-link active\" id=\"crawl-tab-2\" data-bs-toggle=\"tab\" data-bs-target=\"#crawl-revision-2\" % the last revision has the open tab",
            "<button class=\"nav-link\" id=\"crawl-tab-1\" data-bs-toggle=\"tab\" data-bs-target=\"#crawl-revision-1\" % each earlier revision has a tab",
            "<div class=\"tab-pane fade show active\" id=\"crawl-revision-2\" role=\"tabpanel\" aria-labelledby=\"crawl-tab-2\"> % its pane is shown",
            "drop the workarounds · by claude-opus-5-5, 2026-12-25 15:30 · passed 10 checks on <code>f34a7ac42</code> · <a href=\"crawl/revision/2/index.html\">its page</a> % a pane says why, by whom and its verification",
            "as built · by claude-opus-5-5, 2026-12-25 08:42 · not verified yet           % a revision not yet verified"})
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
                "<th>survey</th>", "<td>pages</td>", "<h2>found and fixed</h2>", "<h2>revisions</h2>", "nav-tabs"))
            assertFalse(chat.contains(absent), "a field the record lacks gives no row: " + absent + " in " + chat);
        assertTrue(chat.contains("Not verified yet: <code>bin/metatron-apps verify chat</code>"), chat);
        assertTrue(chat.contains("<pre><code class=\"language-mtron\">[== crawl -- a metatron bomb ==]"),
                "an app without revisions shows its one source: " + chat);
        assertTrue(AppPageGenerator.renderPage(read(tmp, "chat")).contains("<title>chat · PhaseShift Studio</title>"),
                "a missing title is the slug");
    }

    @Test
    public void testIndexListsTheAppsThenEachTechniqueWithItsApps(@TempDir final Path tmp) throws IOException {
        final String index = AppPageGenerator.renderIndex(List.of(read(tmp, "crawl"), read(tmp, "chat")));

        assertTrue(index.contains("each one a metatron bomb"), "the tagline: " + index);
        assertTrue(index.contains("<p>2 apps · 3 gaps found · 2 fixed · median found → merged 6 h 26 m · 2 revisions</p>"),
                "what the apps have found so far: " + index);
        assertTrue(index.contains("<tr><td><a href=\"crawl.html\">crawl</a></td><td>A crawler.</td><td>claude-opus-5-5</td>"
                + "<td>90</td><td>47</td><td>★★★★☆</td><td>2 of 3</td><td>2</td><td><code>f34a7ac42</code></td></tr>"),
                "a row per app: " + index);
        assertTrue(index.contains("<td>0 of 0</td><td>0</td><td>not yet</td>"), "an app with no gap, no revision and no verification: " + index);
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

        assertEquals(6, AppPageGenerator.write(website, crawl),
                "a new page, its application file, and each revision's page and file are written");
        assertEquals(SOURCE.replace("until=>loop()?>1", "until=>loop()?>0"),
                Files.readString(website.resolve("apps/crawl/revision/1/crawl.app.mtron")), "a revision's file is kept as it was");
        assertEquals(0, AppPageGenerator.write(website, crawl), "an unchanged app writes nothing");
        Files.writeString(website.resolve("apps/crawl.html"), "stale\n");
        assertEquals(1, AppPageGenerator.write(website, crawl), "a changed page alone is rewritten");
        assertEquals(AppPageGenerator.renderPage(crawl), Files.readString(website.resolve("apps/crawl.html")),
                "and holds the current page again");
    }

    @Test
    public void testARevisionPageShowsWhatChangedAndLinksTheRevisionsBesideIt(@TempDir final Path tmp) throws IOException {
        final App crawl = read(tmp, "crawl");
        final String second = AppPageGenerator.renderRevision(crawl, crawl.revisions().get(1));
        for (final String part : List.of(
                "<title>crawl · revision 2 · PhaseShift Studio</title>",
                "<small class=\"article-subtitle\">a metatron bomb · drop the workarounds <a href=\"crawl.app.mtron\">[mtron]</a>",
                "by claude-opus-5-5, 2026-12-25 15:30 UTC-07:00 · <a href=\"../1/index.html\">← revision 1</a> · <a href=\"../../../crawl.html\">the app</a></div>",
                "<p>Against revision 1:</p>",
                "<span class=\"app-diff-del\">-&lt;Seed&gt;.repeat",
                "until=&gt;loop()?&gt;0);</span>\n<span class=\"app-diff-add\">+&lt;Seed&gt;.repeat",
                "It uses the fixes for <a href=\"../../../crawl.html#gap-1\">gap 1</a>, a uri with an en dash does not round-trip; "
                        + "<a href=\"../../../crawl.html#gap-2\">gap 2</a>, order() over placed data fails.",
                "passed 10 checks on commit <code>f34a7ac42</code>",
                "href=\"../../../../css/metatron.css\""))
            assertTrue(second.contains(part), part + " in " + second);
        assertFalse(second.contains("revision 3"), "the last revision links no later one: " + second);

        final String first = AppPageGenerator.renderRevision(crawl, crawl.revisions().getFirst());
        assertTrue(first.contains("<p>The application as it was first built.</p>"), first);
        assertTrue(first.contains("<a href=\"../2/index.html\">revision 2 →</a>"), "the first links the next: " + first);
        assertFalse(first.contains("← revision"), "and no earlier one: " + first);
        assertTrue(first.contains("Not verified yet: <code>bin/metatron-apps verify crawl@1</code>"),
                "a revision not yet verified says how to verify it: " + first);
    }

    @Test
    public void testADiffKeepsThreeUnchangedLinesAroundEachChange() {
        assertEquals(List.of(" a", "+b"), AppPageGenerator.diff(List.of("a"), List.of("a", "b")), "an added line");
        assertEquals(List.of("@"), AppPageGenerator.diff(List.of("a", "b"), List.of("a", "b")), "no change leaves nothing out but the run");
        assertEquals(List.of("@", " b", " c", " d", "-e", "+X", " f", " g", " h", "@"),
                AppPageGenerator.diff(List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j"),
                        List.of("a", "b", "c", "d", "X", "f", "g", "h", "i", "j")),
                "a replaced line, the removed line first, three unchanged lines on either side");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"0 % 0 m", "2460 % 41 m", "25729 % 7 h 08 m", "183600 % 2 d 3 h"})
    public void testADurationIsWrittenInItsLargestUnits(final long seconds, final String written) {
        assertEquals(written, AppPageGenerator.duration(java.time.Duration.ofSeconds(seconds)));
    }

    @Test
    public void testTheEventsOfTheWorkRunInTimeOrder(@TempDir final Path tmp) throws IOException {
        final List<AppPageGenerator.Event> events = AppPageGenerator.events(read(tmp, "crawl"));
        assertEquals("the agent starts on the prompt", events.getFirst().what());
        assertEquals("revision 2: drop the workarounds", events.getLast().what());
        for (int i = 1; i < events.size(); i++)
            assertFalse(events.get(i).at().isBefore(events.get(i - 1).at()), "out of order: " + events);
        assertEquals(List.of("gap 3 found: no User-Agent", "gap 1 found: a uri with an en dash does not round-trip"),
                events.stream().map(AppPageGenerator.Event::what).filter(what -> what.endsWith("round-trip") || what.endsWith("User-Agent"))
                        .filter(what -> what.contains("found")).toList(), "the gaps in the order they were found");
    }

    @Test
    public void testAnAppBeforeItsFirstRevisionShowsItsOwnVerificationAndOneWithRevisionsItsLast(@TempDir final Path tmp)
            throws IOException {
        final Path apps = apps(tmp);
        final String verified = "{ \"commit\": \"0654bbf71\", \"date\": \"2026-12-24\", \"checks\": 3 }";
        Files.writeString(apps.resolve("chat/verified.json"), verified);
        Files.writeString(apps.resolve("crawl/verified.json"), verified);  // stale: crawl has revisions now
        final App chat = read(tmp, "chat");
        final App crawl = read(tmp, "crawl");
        assertTrue(AppPageGenerator.renderPage(chat).contains("passed 3 checks on commit <code>0654bbf71</code>, 2026-12-24"),
                "an app without revisions shows its own verification");
        assertTrue(AppPageGenerator.renderPage(crawl).contains("passed 10 checks on commit <code>f34a7ac42</code>"),
                "an app with revisions shows its last revision's");
        final String index = AppPageGenerator.renderIndex(List.of(crawl, chat));
        assertTrue(index.contains("<td>0 of 0</td><td>0</td><td><code>0654bbf71</code></td>"), index);
        assertFalse(index.contains("<td>2</td><td><code>0654bbf71</code></td>"), "the stale one is never shown: " + index);
    }

    @Test
    public void testARevisionWithoutItsRecordOrUsingAGapTheLedgerLacksStopsTheBuild(@TempDir final Path tmp)
            throws IOException {
        final Path apps = apps(tmp);
        final Path third = Files.createDirectories(apps.resolve("crawl/revision/3"));
        Files.writeString(third.resolve("crawl.app.mtron"), SOURCE);
        MTronException refused = assertThrows(MTronException.class, () -> read(tmp, "crawl"));
        assertTrue(refused.getMessage().contains("revision/3 holds no revision.json"), refused.getMessage());

        Files.writeString(third.resolve("revision.json"),
                "{ \"at\": \"2026-12-26T09:00:00-07:00\", \"by\": \"claude-opus-5-5\", \"why\": \"uses gap 9\", \"gaps\": [9] }");
        refused = assertThrows(MTronException.class, () -> read(tmp, "crawl"));
        assertTrue(refused.getMessage().contains("revision/3 uses the fix for gap 9"), refused.getMessage());
    }

    @Test
    public void testTheStatsCountInTheSingularAndTakeTheMiddleOfAnOddCount() {
        final JsonArray gaps = new JsonArray();
        for (final String merged : List.of("2026-12-25T09:00:00-07:00", "2026-12-25T10:00:00-07:00", "2026-12-25T12:00:00-07:00"))
            gaps.add(JsonParser.parseString("{ \"status\": \"fixed\", \"found\": { \"at\": \"2026-12-25T08:00:00-07:00\" },"
                    + " \"fix\": { \"merged\": \"" + merged + "\" } }"));
        final App one = new App(new DocsUtil.PublishedApp("one", "one", "", "", List.of()), "", "", new JsonObject(), "",
                gaps, List.of(new AppPageGenerator.Revision(1, "", new JsonObject(), new JsonObject())), new JsonObject());
        assertEquals("1 app · 3 gaps found · 3 fixed · median found → merged 2 h 00 m · 1 revision",
                AppPageGenerator.stats(List.of(one)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"07:22:54", "2026-12-25T07:22:54", "2026-12-25 07:22:54-07:00"})
    public void testATimeWithoutAnOffsetStopsTheBuild(final String at) {
        final JsonObject benchmark = JsonParser.parseString(
                "{ \"time\": { \"milestones\": [ { \"at\": \"" + at + "\", \"what\": \"one node\" } ] } }").getAsJsonObject();
        final App app = new App(new DocsUtil.PublishedApp("one", "one", "", "", List.of()), "", "", benchmark, "",
                new JsonArray(), List.of(), new JsonObject());
        final MTronException refused = assertThrows(MTronException.class, () -> AppPageGenerator.events(app));
        assertTrue(refused.getMessage().contains(at + " is not a time with an offset"), refused.getMessage());
    }

    @Test
    public void testEachCommittedAppPageIsWhatItsFilesRender() throws IOException {
        // the site serves docs/website/apps as committed: each page's body is what the generator renders from the
        // app, and each copied application file is the app's
        final Path site = Path.of("docs/website/apps");
        final List<App> apps = new ArrayList<>();
        for (final DocsUtil.PublishedApp entry : DocsUtil.readPublishedApps(Path.of("docs/published-apps.json"))) {
            final App app = App.read(Path.of("docs/apps"), entry);
            apps.add(app);
            final String stale = " is stale: bin/metatron-site app";
            assertEquals(body(AppPageGenerator.renderPage(app)), body(Files.readString(site.resolve(entry.slug() + ".html"))),
                    entry.slug() + "'s committed page" + stale);
            assertEquals(app.source(), Files.readString(site.resolve(entry.slug()).resolve(entry.slug() + ".app.mtron")),
                    entry.slug() + "'s copied application file" + stale);
            for (final AppPageGenerator.Revision revision : app.revisions()) {
                final Path dir = site.resolve(entry.slug()).resolve("revision").resolve(String.valueOf(revision.number()));
                assertEquals(body(AppPageGenerator.renderRevision(app, revision)), body(Files.readString(dir.resolve("index.html"))),
                        entry.slug() + "'s revision " + revision.number() + " page" + stale);
                assertEquals(revision.source(), Files.readString(dir.resolve(entry.slug() + ".app.mtron")),
                        entry.slug() + "'s revision " + revision.number() + " file" + stale);
            }
            // the application as it stands is its last revision, kept as it was
            if (!app.revisions().isEmpty())
                assertEquals(app.revisions().getLast().source(), app.source(),
                        entry.slug() + ".app.mtron differs from its last revision: make the change a revision");
        }
        assertEquals(body(AppPageGenerator.renderIndex(apps)), body(Files.readString(site.resolve("index.html"))),
                "the committed index" + " is stale: bin/metatron-site app");
    }
}
