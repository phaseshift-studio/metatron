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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * The "agent skills" dropdown is generated from the published skills tree, so what it
 * lists is decided by HeaderGenerator's folder scans. A skill folder holds payload
 * beside its documents — diagram png/svg, SQLite dumps, a folder README — and none of
 * those is a page a reader can open, so the scan must drop them while keeping the
 * resources that ARE documents (a .py script, a .jsonl dataset, an extensionless
 * binary like `scripts/wsplus`).
 */
public class HeaderGeneratorTest extends AbstractMetatronTest {

    @Test
    public void testTractatusMenuFollowsPublicationOrder(@TempDir final Path tmp) throws IOException {
        final Path published = tmp.resolve("published-tractatus.json");
        Files.writeString(published, """
                [{"slug":"split-merge","title":"split & merge","desc":"control structures","enabled":true},
                 {"slug":"draft","desc":"work in progress","enabled":false},
                 {"slug":"boot","desc":"the boot loader"}]
                """);
        for (final String file : List.of("split-merge", "boot"))
            Files.createFile(tmp.resolve(file + ".adoc"));
        final var chapters = DocsUtil.readPublishedTractatus(published, tmp);
        assertEquals(List.of("split-merge", "draft", "boot"), chapters.stream().map(DocsUtil.TractatusSection::slug).toList());
        assertEquals(List.of("split-merge.html\">split &amp; merge", "boot.html\">boot"),
                Pattern.compile("href=\"tractatus/([^<]+)</a>").matcher(HeaderGenerator.renderTractatusMenu(chapters))
                        .results().map(match -> match.group(1)).toList());
        Files.writeString(published, """
                [{"slug":"missing","desc":"no chapter source","enabled":true}]
                """);
        org.junit.jupiter.api.Assertions.assertThrows(MTronException.class, () -> DocsUtil.readPublishedTractatus(published, tmp));
        Files.writeString(published, """
                [{"slug":"boot","desc":"first"},{"slug":"boot","desc":"second"}]
                """);
        org.junit.jupiter.api.Assertions.assertThrows(MTronException.class, () -> DocsUtil.readPublishedTractatus(published, tmp));
    }

    @Test
    public void testSkillHighlightsFollowPublicationOrder(@TempDir final Path tmp) throws IOException {
        final Path generated = tmp.resolve("website/skills");
        final Path references = Files.createDirectories(generated.resolve("mtron/references"));
        Files.createFile(generated.resolve("mtron/SKILL.md"));
        Files.createFile(references.resolve("already-built.md"));
        final Path sources = tmp.resolve("skills");
        Files.createFile(Files.createDirectories(sources.resolve("mtron/references")).resolve("new.md"));
        final Path published = tmp.resolve("published-highlights.json");
        Files.writeString(published, """
                [ {"skill":"mtron", "slug":"new", "title":"A & B", "enabled":true},
                  {"skill":"mtron", "slug":"draft", "enabled":false},
                  {"skill":"mtron", "slug":"already-built"} ]""");
        final var skills = HeaderGenerator.scanSkills(generated, sources);
        final var highlights = DocsUtil.readPublishedHighlights(published);
        assertEquals(List.of(new DocsUtil.PublishedHighlight("mtron", "new", "A & B"),
                new DocsUtil.PublishedHighlight("mtron", "already-built", "already-built")), highlights);
        final String menu = HeaderGenerator.renderSkillsMenu(skills, highlights);
        assertEquals(List.of("new", "already-built"), Pattern.compile("skill-highlight.*?references/([^/]+?)\\.html")
                .matcher(menu).results().map(row -> row.group(1)).toList());
        assertFalse(menu.contains("draft"));
        assertTrue(menu.contains("★</span>A &amp; B"));
        assertFalse(HeaderGenerator.renderSkillsMenu(skills, List.of()).contains("skill-highlight"));
        org.junit.jupiter.api.Assertions.assertThrows(MTronException.class, () ->
                HeaderGenerator.renderSkillsMenu(skills, List.of(new DocsUtil.PublishedHighlight("mtron", "../missing", "unknown"))));
    }

    @Test
    public void testSkillsMenuDropsPayloadButKeepsResources(@TempDir final Path tmp) throws IOException {
        final Path skill = tmp.resolve("mtron");
        Files.createDirectories(skill.resolve("references"));
        Files.createDirectories(skill.resolve("scripts"));
        Files.createDirectories(skill.resolve("assets"));
        Files.writeString(skill.resolve("SKILL.md"), "---\nname: mtron\n---\n");
        // kept: documents and raw resources
        Files.writeString(skill.resolve("references/type-system-mtron.md"), "---\nname: t\n---\n");
        Files.writeString(skill.resolve("references/README.md"), "a folder note, not a reference\n");
        Files.writeString(skill.resolve("scripts/wsplus"), "#!/usr/bin/env python3\n");
        Files.writeString(skill.resolve("scripts/unsloth_studio.py"), "print('x')\n");
        Files.writeString(skill.resolve("assets/mtron_training_dataset.jsonl"), "{}\n");
        // dropped: payload
        Files.writeString(skill.resolve("assets/README.md"), "the assets folder's own note\n");
        Files.writeString(skill.resolve("assets/cat-lift.png"), "\u0089PNG\n");
        Files.writeString(skill.resolve("assets/mach-stages.png"), "\u0089PNG\n");
        Files.writeString(skill.resolve("assets/diagram.svg"), "<svg/>\n");
        Files.writeString(skill.resolve("assets/drstynx.sqlite"), "SQLite format 3\n");

        final String menu = HeaderGenerator.renderSkillsMenu(HeaderGenerator.scanSkills(tmp, null), List.of());
        for (final String kept : List.of("references/type-system-mtron.html", "scripts/wsplus",
                "scripts/unsloth_studio.py", "assets/mtron_training_dataset.jsonl")) {
            assertTrue(menu.contains(kept), "the menu must still list " + kept + ": " + menu);
        }
        for (final String dropped : List.of("README", "cat-lift", "mach-stages", "diagram.svg", ".sqlite")) {
            assertFalse(menu.contains(dropped), "the menu must not list " + dropped + ": " + menu);
        }
    }

    @Test
    public void testInstSetMenuRendersATree() {
        final List<HeaderGenerator.InstSet> instsets = List.of(
                new HeaderGenerator.InstSet("/m", "m.html", "mtron", null),
                new HeaderGenerator.InstSet("/m/db/tble", "m_db_tble.html", "tble", "./skills/mtron/references/tble-instset-mtron.html"),
                new HeaderGenerator.InstSet("/m/db/vec", "m_db_vec.html", "vec", null),
                new HeaderGenerator.InstSet("/m/ai/llm", "m_ai_llm.html", "llm", "./skills/mtron/references/llm-instset-mtron.html"),
                new HeaderGenerator.InstSet("/m/dev/ide", "m_dev_ide.html", "ide", null),
                new HeaderGenerator.InstSet("/m/math/cat", "m_math_cat.html", "cat", "./skills/mtron/references/cat-instset-mtron.html"),
                new HeaderGenerator.InstSet("/m/sys/ui", "m_sys_ui.html", "ui", "./skills/mtron/references/ui-instset-mtron.html"),
                new HeaderGenerator.InstSet("/m/web/rdf", "m_web_rdf.html", "rdf", null));

        final String menu = HeaderGenerator.renderInstSetMenu(instsets, List.of());

        assertEquals(List.of("theory/index", "theory/laws", "theory/types", "instset/index"),
                Pattern.compile("href=\"\\./([^\"]+)\\.html\"").matcher(menu).results().limit(4).map(row -> row.group(1)).toList());

        // with no lib/ module there is no modules block
        assertFalse(menu.contains("modules</li>"), "no modules block without a module: " + menu);
        // leaves that name an instruction set are links to their generated page
        assertTrue(menu.contains("./instset/m_db_tble.html"), "tble leaf links: " + menu);
        assertTrue(menu.contains("./instset/m_ai_llm.html"), "llm leaf links");
        // the root /m is itself an instruction set, so it is a link, not a folder
        assertTrue(menu.contains("./instset/m.html"), "/m links to its own page");
        assertTrue(menu.contains("alt=\"mtron\"/>") && menu.contains("/m</a>"), "/m label present");
        // intermediate namespaces (/m/db, /m/dev, /m/ai) are folders, not links
        assertTrue(menu.contains("isa-folder"), "intermediate namespaces render as folders: " + menu);
        assertTrue(menu.contains("/m/db</li>"), "db folder header present");
        assertTrue(menu.contains("/m/dev</li>"), "dev folder header present");
        assertTrue(menu.contains("/m/ai</li>"), "ai folder header present");
        // a folder never links (no href for a pure namespace)
        assertFalse(menu.contains("href=\"./instset/m_db.html\""), "db is a folder, not a page");
        // depth classes indent children under their parent
        assertTrue(menu.contains("isa-depth-1"), "depth-1 indent present");
        assertTrue(menu.contains("isa-depth-2"), "depth-2 indent present");
        // children follow their parent in document order (pre-order traversal)
        final int dbFolder = menu.indexOf("/m/db</li>");
        final int tbleLeaf = menu.indexOf("./instset/m_db_tble.html");
        final int vecLeaf = menu.indexOf("./instset/m_db_vec.html");
        assertTrue(dbFolder < tbleLeaf && tbleLeaf < vecLeaf,
                "db children render under the db folder, in order: " + menu);
        // a set with a reference doc gets a [doc] pill next to its link
        assertTrue(menu.contains("./skills/mtron/references/tble-instset-mtron.html\">doc</a>"),
                "tble carries a doc pill: " + menu);
        assertTrue(menu.contains("class=\"article-row\""), "doc-bearing sets render as article rows");
        assertTrue(menu.contains("class=\"article-format\""), "the doc pill reuses the article-format box");
    }

    @Test
    public void testArticlesMenuRendersPublishedArticlesWithPillsForPresentRenditions(@TempDir final Path tmp) throws IOException {
        Files.writeString(tmp.resolve("stream-ring-theory.html"), "<html/>");
        Files.writeString(tmp.resolve("stream-ring-theory.md"), "---\nname: x\n---\n");
        Files.writeString(tmp.resolve("stream-ring-theory.pdf"), "pdf");
        Files.writeString(tmp.resolve("functional-uri.html"), "<html/>");
        Files.writeString(tmp.resolve("functional-uri.md"), "---\nname: x\n---\n");
        final List<DocsUtil.PublishedArticle> articles = List.of(
                new DocsUtil.PublishedArticle("stream-ring-theory", "Stream Ring Theory", "bi-gem"),
                new DocsUtil.PublishedArticle("functional-uri", "The Functional URI", "bi-link-45deg"));

        final String menu = HeaderGenerator.renderArticlesMenu(articles, tmp);

        assertTrue(menu.contains("href=\"./articles/stream-ring-theory.html\""), "html link: " + menu);
        assertTrue(menu.contains("./articles/stream-ring-theory.pdf\">pdf</a>"), "pdf pill: " + menu);
        assertTrue(menu.contains("./articles/stream-ring-theory.md\">md</a>"), "md pill: " + menu);
        assertTrue(menu.contains("./articles/functional-uri.md\">md</a>"), "md pill: " + menu);
        assertFalse(menu.contains("./articles/functional-uri.pdf"), "no pdf pill when no pdf present: " + menu);
        assertTrue(menu.indexOf("Stream Ring Theory") < menu.indexOf("The Functional URI"),
                "list order is dropdown order: " + menu);
    }

    @Test
    public void testPublishedListsSkipDisabledEntries(@TempDir final Path tmp) throws IOException {
        final Path instsets = tmp.resolve("published-instsets.json");
        Files.writeString(instsets, """
                [ { "vid": "/m", "enabled": true }, { "vid": "/m/web", "enabled": false },
                  { "vid": "/m/math", "enabled": true } ]""");
        assertEquals(List.of("/m", "/m/math"), List.copyOf(DocsUtil.readPublishedVids(instsets)));

        final Path articles = tmp.resolve("published-articles.json");
        Files.writeString(articles, """
                [ { "slug": "stream-ring-theory", "title": "Stream Ring Theory", "icon": "bi-gem", "enabled": true },
                  { "slug": "mm-adt", "title": "mm-adt (metatron precursor)", "icon": "bi-layout-wtf", "enabled": false } ]""");
        final List<DocsUtil.PublishedArticle> listed = DocsUtil.readPublishedArticles(articles);
        assertEquals(1, listed.size(), "disabled article dropped");
        assertEquals("stream-ring-theory", listed.getFirst().slug());

        final Path apps = tmp.resolve("published-apps.json");
        Files.writeString(apps, """
                [ { "slug": "wiki-graph", "title": "wiki-graph", "icon": "bi-diagram-3", "summary": "A crawler.",
                    "techniques": ["a cluster from clstr harvest"], "enabled": true },
                  { "slug": "draft", "enabled": false },
                  { "slug": "bare" } ]""");
        assertEquals(List.of(new DocsUtil.PublishedApp("wiki-graph", "wiki-graph", "bi-diagram-3", "A crawler.",
                                List.of("a cluster from clstr harvest")),
                        new DocsUtil.PublishedApp("bare", "bare", "", "", List.of())),
                DocsUtil.readPublishedApps(apps), "a disabled app is dropped, and a bare entry is its slug");

        final Path empty = tmp.resolve("empty.json");
        Files.writeString(empty, "[ { \"vid\": \"/m/web\", \"enabled\": false } ]");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> DocsUtil.readPublishedVids(empty));
    }

    @Test
    public void testModulesFollowTheInstSetTreeGroupedByOrg() {
        final List<HeaderGenerator.InstSet> instsets = List.of(new HeaderGenerator.InstSet("/m", "m.html", "mtron", null));
        final List<ModulePageGenerator.Module> modules = List.of(
                new ModulePageGenerator.Module("phaseshift", "clstr", false, false, true),
                new ModulePageGenerator.Module("phaseshift", "mtrx", true, true, true),
                new ModulePageGenerator.Module("zeta", "ring", true, false, true));

        final String menu = HeaderGenerator.renderInstSetMenu(instsets, modules);

        // the block follows the /m tree under its own header, and each org's folder heads its modules
        final List<String> order = Pattern.compile("\\./instset/m\\.html|>modules</li>|>phaseshift</li>|>zeta</li>"
                        + "|\\./lib/phaseshift/clstr/clstr\\.instset\\.mtron\"><i|\\./lib/phaseshift/mtrx/index\\.html\"><i"
                        + "|\\./lib/zeta/ring/ring\\.instset\\.mtron\"><i").matcher(menu).results().map(MatchResult::group).toList();
        assertEquals(List.of("./instset/m.html", ">modules</li>", ">phaseshift</li>",
                "./lib/phaseshift/clstr/clstr.instset.mtron\"><i", "./lib/phaseshift/mtrx/index.html\"><i",
                ">zeta</li>", "./lib/zeta/ring/ring.instset.mtron\"><i"), order, menu);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // markdown % html  % test  % the name opens                         % its pills
            "false     % false % false % ./lib/acme/widget/widget.instset.mtron % isa",
            "true      % false % true  % ./lib/acme/widget/widget.instset.mtron % isa test md",
            "false     % true  % false % ./lib/acme/widget/index.html            % isa html",
            "true      % true  % true  % ./lib/acme/widget/index.html            % isa test html md"})
    public void testModuleRowOpensItsPageOrItsSourceWithAPillPerFile(final boolean markdown, final boolean html,
                                                                    final boolean test, final String opens, final String pills) {
        final String menu = HeaderGenerator.renderInstSetMenu(List.of(),
                List.of(new ModulePageGenerator.Module("acme", "widget", markdown, html, test)));

        // the name links the framed page when there is an html reference to frame, else the source
        assertEquals(List.of(opens), Pattern.compile("href=\"([^\"]*)\"><i class=\"bi bi-box ").matcher(menu).results()
                .map(m -> m.group(1)).toList(), menu);
        // Only the modules section lists the module's files. The theory indexes have their own shortcuts.
        final String modules = menu.substring(menu.indexOf(">modules</li>"));
        final Map<String, String> files = Map.of("isa", "./lib/acme/widget/widget.instset.mtron",
                "test", "./lib/acme/widget/test/widget.test.mtron",
                "md", "./lib/acme/widget/doc/widget.doc.md", "html", "./lib/acme/widget/doc/widget.doc.html");
        assertEquals(Arrays.stream(pills.split(" ")).map(label -> files.get(label) + " " + label).toList(),
                Pattern.compile("class=\"article-format\" href=\"([^\"]*)\">(\\w+)</a>").matcher(modules).results()
                        .map(m -> m.group(1) + " " + m.group(2)).toList(), modules);
    }

    @Test
    public void testModuleNamesAreEscaped() {
        final String menu = HeaderGenerator.renderInstSetMenu(List.of(),
                List.of(new ModulePageGenerator.Module("r&d", "x'y", true, true, true)));

        assertTrue(menu.contains("></i>r&amp;d</li>"), "the org is escaped: " + menu);
        assertTrue(menu.contains("></i>x&#39;y</a>"), "the module's name is escaped: " + menu);
        assertTrue(menu.contains("href=\"./lib/r&amp;d/x&#39;y/index.html\""), "the page link is escaped: " + menu);
        assertTrue(menu.contains("href=\"./lib/r&amp;d/x&#39;y/doc/x&#39;y.doc.md\">md</a>"), "a pill link is escaped: " + menu);
        assertFalse(menu.contains("r&d") || menu.contains("x'y"), "no name is left raw: " + menu);
    }

    @Test
    public void testAppsMenuOpensTheIndexThenEachAppWithItsMtronPill() throws IOException {
        final String menu = HeaderGenerator.renderAppsMenu(List.of(
                new DocsUtil.PublishedApp("wiki-graph", "wiki-graph", "bi-diagram-3", "", List.of()),
                new DocsUtil.PublishedApp("r-and-d", "R&D", "bi-gear", "", List.of())));

        assertTrue(menu.contains("href=\"./apps/index.html\"") && menu.contains("all apps</a>"),
                "the first row opens the index: " + menu);
        assertTrue(menu.contains("href=\"./apps/wiki-graph.html\""), "an app's title opens its page: " + menu);
        assertTrue(menu.contains("href=\"./apps/wiki-graph/wiki-graph.app.mtron\">mtron</a>"),
                "its pill opens the application file: " + menu);
        assertTrue(menu.contains("R&amp;D</a>"), "titles are escaped: " + menu);
        assertTrue(menu.indexOf("wiki-graph.html") < menu.indexOf("r-and-d.html"), "list order is dropdown order: " + menu);
        assertEquals("", HeaderGenerator.renderAppsMenu(List.of()), "no app renders no dropdown");
        // the committed header holds what the committed list renders, so the next site build leaves it as it is
        final String header = Files.readString(Path.of("docs/website/includes/header.html"));
        final String region = header.substring(header.indexOf("<!-- APPS-MENU:START -->") + "<!-- APPS-MENU:START -->".length(),
                header.indexOf("<!-- APPS-MENU:END -->"));
        assertEquals(HeaderGenerator.renderAppsMenu(DocsUtil.readPublishedApps(Path.of("docs/published-apps.json"))).strip(),
                region.strip(), "the header's apps menu is what docs/published-apps.json renders (bin/metatron-site header)");
    }

    @Test
    public void testMainWritesTheLibModulesAndTheAppsIntoTheHeader(@TempDir final Path tmp) throws IOException {
        final Path instsets = Files.createDirectories(tmp.resolve("instset"));
        final Path icons = Files.createDirectories(tmp.resolve("icons"));
        Files.writeString(instsets.resolve("m.html"), "<html></html>\n");
        Files.writeString(icons.resolve("mtron-icon.svg"), "<svg/>\n");
        // a module the repository's own lib/ does not hold, so a -l that fell back to ./lib would miss it
        final Path lib = tmp.resolve("lib");
        Files.createDirectories(lib.resolve("acme/widget"));
        Files.writeString(lib.resolve("acme/widget/widget.instset.mtron"), "[== widget ==]\n");
        final Path header = tmp.resolve("header.html");
        Files.writeString(header, "<nav>\n            <!-- INSTSET-MENU:START -->\n            <!-- INSTSET-MENU:END -->\n"
                + "            <!-- SKILLS-MENU:START -->\n            <!-- SKILLS-MENU:END -->\n"
                + "            <!-- APPS-MENU:START -->\n            <!-- APPS-MENU:END -->\n</nav>\n");
        final Path apps = tmp.resolve("published-apps.json");
        Files.writeString(apps, "[ { \"slug\": \"widgets\", \"title\": \"widgets\", \"icon\": \"bi-box\" } ]");

        HeaderGenerator.main(new String[]{"-i", instsets.toString(), "-c", icons.toString(),
                "-s", tmp.resolve("skills").toString(), "-h", header.toString(), "-l", lib.toString(),
                "--published-apps", apps.toString()});

        final String written = Files.readString(header);
        final String menu = written.substring(written.indexOf("<!-- INSTSET-MENU:START -->"), written.indexOf("<!-- INSTSET-MENU:END -->"));
        assertTrue(menu.contains("./instset/m.html"), "the /m tree is in the instruction-sets menu: " + written);
        assertTrue(menu.contains("href=\"./lib/acme/widget/widget.instset.mtron\""),
                "and so is the module the -l tree holds: " + written);
        final String appsMenu = written.substring(written.indexOf("<!-- APPS-MENU:START -->"), written.indexOf("<!-- APPS-MENU:END -->"));
        assertTrue(appsMenu.contains("href=\"./apps/widgets.html\""), "the published app is in the apps menu: " + written);

        // a list whose only app is disabled empties the region: the build writes that app no page to link
        Files.writeString(apps, "[ { \"slug\": \"widgets\", \"title\": \"widgets\", \"enabled\": false } ]");
        HeaderGenerator.main(new String[]{"-i", instsets.toString(), "-c", icons.toString(),
                "-s", tmp.resolve("skills").toString(), "-h", header.toString(), "-l", lib.toString(),
                "--published-apps", apps.toString()});
        final String emptied = Files.readString(header);
        final String emptiedMenu = emptied.substring(emptied.indexOf("<!-- APPS-MENU:START -->") + "<!-- APPS-MENU:START -->".length(),
                emptied.indexOf("<!-- APPS-MENU:END -->"));
        assertEquals("", emptiedMenu.strip(), "no app, no dropdown: " + emptied);
    }

    @Test
    public void testUnlistedFilesAreDecidedByTheFilename(@TempDir final Path tmp) {
        // extensionless resources are listed; the extension is matched case-insensitively
        assertTrue(HeaderGenerator.isListed(tmp.resolve("wsplus")), "an extensionless resource is listed");
        assertTrue(HeaderGenerator.isListed(tmp.resolve("dataset.jsonl")));
        assertTrue(HeaderGenerator.isListed(tmp.resolve("SKILL.md")));
        assertTrue(HeaderGenerator.isListed(tmp.resolve("notes.txt")));
        assertFalse(HeaderGenerator.isListed(tmp.resolve("cat-lift.png")));
        assertFalse(HeaderGenerator.isListed(tmp.resolve("CAT-LIFT.PNG")), "the extension is case-insensitive");
        assertFalse(HeaderGenerator.isListed(tmp.resolve("diagram.svg")));
        assertFalse(HeaderGenerator.isListed(tmp.resolve("drstynx.sqlite")));
        // Path.endsWith compares path elements, not name suffixes: the old filter let
        // every .sqlite dump through
        assertFalse(tmp.resolve("drstynx.sqlite").endsWith(".sqlite"));
        // a folder's own note, whatever its case
        assertFalse(HeaderGenerator.isListed(tmp.resolve("README.md")));
        assertFalse(HeaderGenerator.isListed(tmp.resolve("readme.md")));
    }

    @Test
    public void testJournalMenuUsesSourcesBeforeRendering(@TempDir final Path tmp) throws IOException {
        Files.writeString(tmp.resolve("AGENTS.md"), "---\nname: Instructions\n---\n");
        assertEquals("", HeaderGenerator.renderJournalMenu(tmp));
        Files.writeString(tmp.resolve("first.md"), "---\nname: Learning A & B\n---\n");
        final String menu = HeaderGenerator.renderJournalMenu(tmp);
        assertTrue(menu.contains("Learning A &amp; B"));
        assertTrue(menu.contains("href=\"./journal/first.html\""));
        assertTrue(menu.contains("href=\"./journal/first.md\""));
        final String header = Files.readString(Path.of("docs/website/includes/header.html"));
        final String start = "<!-- JOURNAL-MENU:START -->";
        final String region = header.substring(header.indexOf(start) + start.length(), header.indexOf("<!-- JOURNAL-MENU:END -->"));
        assertEquals(HeaderGenerator.renderJournalMenu(Path.of("docs/journal")).strip(), region.strip());
    }
}
