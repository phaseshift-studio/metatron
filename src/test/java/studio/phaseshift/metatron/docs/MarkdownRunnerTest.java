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
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Site-html pass of the docs pipeline (MarkdownRunner --html), which moved in
 * from the deleted docs/SkillHtmlRenderer: body conversion is delegated to
 * HTMLMarkdownSerializer; the chrome — frontmatter h1 title, .md → .html href
 * rewriting, heading shift, header/footer — is assembled by
 * MarkdownRunner.renderSiteHtml. The multi-character mtron operators (=>, -<,
 * >=, <=, >>=) are ASCII in the source and must stay that way in the rendered
 * html — never typographically "compressed" into single Unicode look-alikes
 * such as ⇒, ≥ or ≤ (the flexmark engine HTMLMarkdownSerializer shares with the
 * old renderer passes them through verbatim).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@Isolated("Sets the process-wide TikZ renderer override")
public class MarkdownRunnerTest extends AbstractMetatronTest {

    // single-codepoint look-alikes that ligature fonts draw for the ASCII runs
    private static final String LOOKALIKES = "\u21D2\u21D0\u2265\u2264\u27F9\u27F8\u27FE\u2919\u291A"; // ⇒ ⇐ ≥ ≤ ⟹ ⟸ ⟾ ⤙ ⤚

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"false % false", "true % false", "true % true"})
    void testDistributedArticlePolicy(final boolean distributed, final boolean singleBoot, @TempDir final Path tmp)
            throws Exception {
        final Path articles = Files.createDirectory(tmp.resolve("articles"));
        final Path output = tmp.resolve("processed");
        final String read = "*~::compiler/decider/policy\n17\n";
        Files.writeString(articles.resolve("a.md"), "```mtron_pre\n" + read + "[HIDDEN] ~::compiler/decider/policy -> marker\n```\n");
        Files.writeString(articles.resolve("b.md"), "```mtron_pre\n" + read + "```\n");

        // The CLI closes its VM and exits. Give it the module flags and classpath of this build's JVM.
        final List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(arg -> arg.startsWith("--add-") || arg.startsWith("--enable-native-access")).forEach(command::add);
        command.addAll(List.of("-XX:ActiveProcessorCount=2", "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                MarkdownRunner.class.getName(), articles.toString(), "-o", output.toString()));
        if (distributed) command.add("--distributed");
        if (singleBoot) command.add("--single-boot");
        final ProcessBuilder runner = new ProcessBuilder(command);
        runner.environment().remove("MTRON_DISTRIBUTED");
        run(runner, tmp.resolve("runner.log"));
        final List<String> initial = distributed ? List.of("==>distributed", "==>17") : List.of("==>17");
        assertEquals(initial, results(output.resolve("a.md")));
        assertEquals(singleBoot ? List.of("==>marker", "==>17") : initial, results(output.resolve("b.md")));
        // A PAGE IS ITS OWN VM (Marko, 2026-12-27): booted per page, each page's VM closes after it, where a single boot
        // closes its one VM at the end. The runner closes on the thread a boot names metatron-main; each boot's shutdown
        // hook closes once more at exit, on a thread of its own
        final List<String> shutdowns = Files.readString(tmp.resolve("runner.log")).lines().filter(line -> line.contains("shutdown")).toList();
        assertEquals(singleBoot ? 1L : 2L, shutdowns.stream().filter(line -> line.contains("metatron-main") && line.contains("successfully")
                && !line.contains("unsuccessfully")).count(), String.join("\n", shutdowns));
        assertTrue(shutdowns.stream().noneMatch(line -> line.contains("unsuccessfully")), String.join("\n", shutdowns));
    }

    private static List<String> results(final Path page) throws IOException {
        return Files.readString(page).lines().filter(line -> line.startsWith("==>")).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"0 % false", "1 % true"})
    void testDistributedArticleWrapper(final String setting, final boolean expected, @TempDir final Path tmp)
            throws Exception {
        // Dry-run prints the runner command. Stub the wrapper's image inspection to keep Docker out of the fixture.
        final Path bin = Files.createDirectory(tmp.resolve("bin"));
        final Path docker = Files.writeString(bin.resolve("docker"), "#!/bin/sh\nexit 1\n");
        assertTrue(docker.toFile().setExecutable(true));
        Files.copy(Path.of("bin/metatron-docker"), bin.resolve("metatron-docker"));
        Files.createDirectories(tmp.resolve("bin/lib"));
        Files.copy(Path.of("bin/lib/build_password.sh"), tmp.resolve("bin/lib/build_password.sh"));
        Files.createDirectories(tmp.resolve("dist/docker"));
        Files.copy(Path.of("dist/docker/Dockerfile.build"), tmp.resolve("dist/docker/Dockerfile.build"));
        final ProcessBuilder wrapper = new ProcessBuilder("sh", bin.resolve("metatron-docker").toString(), "build", "docs", "docs/articles");
        wrapper.environment().put("PATH", bin + ":" + wrapper.environment().get("PATH") + ":/opt/dsh-tools/bin");
        wrapper.environment().put("DRY_RUN", "1");
        wrapper.environment().put("METATRON_HOST_REPO", tmp.toString());
        wrapper.environment().put("MTRON_DISTRIBUTED", setting);
        final Path log = tmp.resolve("wrapper.log");
        run(wrapper, log);
        final String invocation = Files.readString(log).lines()
                .filter(line -> line.contains(MarkdownRunner.class.getName() + " docs/articles ")).findFirst().orElseThrow();
        assertEquals(expected, List.of(invocation.strip().split("\\s+")).contains("--distributed"), invocation);
    }

    private static void run(final ProcessBuilder builder, final Path log) throws Exception {
        final Process process = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), () -> "timed out: " + builder.command());
            if (process.exitValue() != 0) org.junit.jupiter.api.Assertions.fail(Files.readString(log));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    public void testSkillsContainerClimbsToWebsiteSkillsDir(@TempDir final Path tmp) throws IOException {
        // ws/skills/mtron/references — the canonical container is the ancestor named "skills"
        final Path container = tmp.resolve("ws").resolve("skills");
        final Path references = container.resolve("mtron").resolve("references");
        Files.createDirectories(references.resolve("sub"));

        assertEquals(container, MarkdownRunner.skillsContainer(references));
        assertEquals(container, MarkdownRunner.skillsContainer(references.resolve("sub")));
        // a tree with no "skills" ancestor is not a website skills container (probe outputs)
        final Path plain = tmp.resolve("probe-output");
        Files.createDirectories(plain);
        assertNull(MarkdownRunner.skillsContainer(plain));
    }

    @Test
    public void testRenderedSiteFileTypesetsMath(@TempDir final Path tmp) throws IOException {
        // A skill doc whose prose carries authored LaTeX (the mtron SKILL.md intro):
        // the page must carry the delimiters the site's MathJax renders, with the
        // LaTeX intact — while metatron's own ${…} splice stays verbatim.
        final Path references = tmp.resolve("skills").resolve("mtron").resolve("references");
        Files.createDirectories(references);
        final Path md = references.resolve("structure.md");
        Files.writeString(md, """
                ---
                name: structure
                description: split-graph fidelity probe
                ---

                The structure is a split graph whose vertex sets are $V = U \\cup O$.
                Prose splices such as ${_} are metatron, not math, and the set $O$ holds objs.
                """);
        final Path skillsDir = tmp.resolve("skills");

        assertTrue(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a new page must be written");
        assertFalse(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a second pass must write nothing (idempotent)");
        final String html = Files.readString(references.resolve("structure.html"));

        assertTrue(html.contains("\\(V = U \\cup O\\)"),
                "authored $…$ must reach the page as \\(…\\) with its LaTeX intact: " + html);
        assertTrue(html.contains("\\(O\\)"), "every authored span must convert: " + html);
        assertFalse(html.contains("$V = U"),
                "the authored dollar written form must not survive into the page: " + html);
        assertTrue(html.contains("${_}"), "the metatron ${…} splice must stay verbatim: " + html);
        assertTrue(html.contains("mathjax"),
                "the page must load the engine that renders \\(…\\): " + html);
    }

    @Test
    public void testRenderedSiteFileKeepsOperators(@TempDir final Path tmp) throws IOException {
        // A minimal website skills container: <tmp>/skills/mtron/references/ops.md
        final Path references = tmp.resolve("skills").resolve("mtron").resolve("references");
        Files.createDirectories(references);
        final Path md = references.resolve("ops.md");
        Files.writeString(md, """
                ---
                name: ops
                description: operator fidelity probe
                ---

                # Operator fidelity

                Use `a=>b`, `x-<y`, `n>=0`, `n<=1` and `p>>=q` in code; `a=>b` again in prose.
                """);
        final Path skillsDir = tmp.resolve("skills");

        assertTrue(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a new page must be written");
        assertFalse(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a second pass must write nothing (idempotent)");
        final String html = Files.readString(references.resolve("ops.html"));

        // page chrome: the frontmatter owns the single h1 title, the description the line beneath it
        assertTrue(html.contains("class=\"skill-title"), "page must carry the frontmatter h1 chrome: " + html);
        assertTrue(html.contains("<h1 class=\"skill-title mb-1\">ops</h1>"),
                "the h1 must carry the frontmatter name: " + html);
        assertTrue(html.contains("<small>operator fidelity probe</small>"),
                "the description must sit under the h1: " + html);

        assertFalse(containsAny(html, LOOKALIKES),
                "rendered html file must not contain a compressed single-character look-alike");
        final String text = decode(html);
        for (final String operator : new String[]{"=>", "-<", ">=", "<=", ">>="}) {
            assertTrue(text.contains(operator),
                    "rendered html file must keep the operator " + operator + " verbatim");
        }
    }

    @Test
    public void testRenderedSiteFileOptsIntoLegend(@TempDir final Path tmp) throws IOException {
        // A [legend] line opts the page into the contents nav and its heading anchors;
        // a sibling without the flag gets neither.
        final Path references = tmp.resolve("skills").resolve("mtron").resolve("references");
        Files.createDirectories(references);
        Files.writeString(references.resolve("guide.md"), """
                ---
                name: guide
                description: legend opt-in probe
                ---

                [legend]

                ## Setup

                ## Teardown
                """);
        Files.writeString(references.resolve("plain.md"), """
                ---
                name: plain
                description: no legend
                ---

                ## Setup
                """);
        final Path skillsDir = tmp.resolve("skills");

        assertTrue(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a new page must be written");
        assertFalse(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "a second pass must write nothing (idempotent)");

        final String guide = Files.readString(references.resolve("guide.html"));
        final String plain = Files.readString(references.resolve("plain.html"));

        final int nav = guide.indexOf("<nav class=\"legend-index");
        assertTrue(nav >= 0, "the [legend] flag injects the legend: " + guide);
        assertEquals("""
                <nav class="legend-index legend-right" aria-label="Contents">
                <details>
                <summary>Contents</summary>
                <ul>
                <li class="legend-lvl-3"><a href="#sec-setup">Setup</a></li>
                <li class="legend-lvl-3"><a href="#sec-teardown">Teardown</a></li>
                </ul>
                </details>
                </nav>""", guide.substring(nav, guide.indexOf("</nav>", nav) + "</nav>".length()),
                "the legend links each shifted heading's anchor");
        assertTrue(guide.contains("<h3 id=\"sec-setup\">Setup</h3>"), "headings gain anchors: " + guide);
        assertTrue(guide.contains("<h3 id=\"sec-teardown\">Teardown</h3>"), "headings gain anchors: " + guide);
        assertFalse(guide.contains("[legend]"), "the flag itself must not reach the page: " + guide);

        assertFalse(plain.contains("legend-index"), "no flag, no legend: " + plain);
        assertFalse(plain.contains("id=\"sec-"), "no flag, no auto anchors: " + plain);
    }

    /**
     * The frontmatter value forms the skill docs actually write: a plain scalar on
     * one line, a plain scalar wrapped onto indented lines (which folds back to one
     * line), and the {@code |} / {@code >} block scalars with their chomping
     * indicators. A value owns every line indented deeper than its key — and
     * nothing else — so a following key at the key's own indentation closes it.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "description: operator fidelity%description%operator fidelity%a one-line plain scalar",
            "'description:\n  The /m/db/tble instruction set:\n    a JDBC database as a space.'%description%The /m/db/tble instruction set: a JDBC database as a space.%a plain scalar wrapped onto deeper lines folds to one line",
            "'description: |\n  one\n  two'%description%'one\ntwo'%a literal block keeps its line breaks",
            "'description: |-\n  one\n  two'%description%'one\ntwo'%literal with strip chomping",
            "'description: >\n  one\n  two'%description%one two%a folded block folds its breaks to spaces",
            "'description: >-\n  one\n  two'%description%one two%folded with strip chomping",
            "'description: >\n  one\n\n  two'%description%'one\ntwo'%a blank line in a folded block is a break",
            "'description: |\n  one\n    two'%description%'one\n  two'%deeper indentation survives in a literal block",
            "'description: |\n  one\n  two\nname: ops'%description%'one\ntwo'%a following key at the same indentation ends the block",
            "'description: |\nlist: x'%description%''%an empty block scalar",
            "'  description: |\n    one\n    two'%description%'one\ntwo'%an indented key owns its own block",
            "name: ops%description%''%a missing key yields the empty value",
            "namespace: x%name%''%a longer key must not match",
            "'namespace: x\ndescription: yes'%description%yes%a sibling key still matches",
    }, delimiter = '%')
    public void testFrontmatterScalarForms(final String front, final String key, final String expected, final String desc) {
        assertEquals(expected, DocsUtil.extract(front, key), desc);
    }

    /**
     * The bug this guards: a block-scalar (or wrapped) description used to reach
     * the page chrome truncated to its first line, because the extractor returned
     * the first non-blank line of the block and stopped there.
     */
    @Test
    public void testRenderedPageCarriesTheWholeDescription(@TempDir final Path tmp) throws IOException {
        final Path references = tmp.resolve("skills").resolve("mtron").resolve("references");
        Files.createDirectories(references);
        Files.writeString(references.resolve("tble.md"), """
                ---
                name: tble instruction set
                description:
                  The /m/db/tble instruction set and the tblespace::T it belongs to:
                    a JDBC database mounted as a metatron space.
                  TRIGGER: when a read may be pushed down into SQL.
                ---

                # tble

                body
                """);

        assertTrue(MarkdownRunner.renderSiteHtml(tmp.resolve("skills")) >= 1, "a new page must be written");
        final String html = Files.readString(references.resolve("tble.html"));
        assertTrue(html.contains("<small>The /m/db/tble instruction set and the tblespace::T it belongs to: "
                        + "a JDBC database mounted as a metatron space. TRIGGER: when a read may be pushed down into SQL.</small>"),
                "the whole description must reach the page chrome, not its first line: " + html);
    }

    @Test
    public void testSiteHtmlPassSkipsStrayMarkdownInContainer(@TempDir final Path tmp) throws IOException {
        // The container holds a real skill (SKILL.md + references/) and a stray .md
        // (mtron/assets/README.md). The site-html pass must render the skill docs and
        // skip the stray file — not crash climbing its parents up to the filesystem
        // root, where Path.getFileName() is null (docs/website/skills carries such a
        // stray: mtron/assets/README.md).
        final Path skillsDir = tmp.resolve("skills");
        final Path skillRoot = skillsDir.resolve("mtron");
        Files.createDirectories(skillRoot.resolve("references"));
        Files.createDirectories(skillRoot.resolve("assets"));
        Files.writeString(skillRoot.resolve("SKILL.md"), """
                ---
                name: mtron
                description: stray-file probe skill
                ---

                # The skill

                body here
                """);
        Files.writeString(skillRoot.resolve("references").resolve("ops.md"), """
                ---
                name: ops
                description: reference doc
                ---

                # Ops

                reference body
                """);
        Files.writeString(skillRoot.resolve("assets").resolve("README.md"), """
                # asset notes (not a skill doc — must neither crash nor render)
                """);

        assertTrue(MarkdownRunner.renderSiteHtml(skillsDir) >= 1, "the skill docs must be rendered");
        assertTrue(Files.exists(skillRoot.resolve("SKILL.html")), "SKILL.md must get a sibling html");
        assertTrue(Files.exists(skillRoot.resolve("references").resolve("ops.html")),
                "references/*.md must get a sibling html");
        assertFalse(Files.exists(skillRoot.resolve("assets").resolve("README.html")),
                "a stray non-skill .md must not be rendered to html");
        // page chrome must link the website stylesheet (depth-rewritten by SiteChrome)
        final String html = Files.readString(skillRoot.resolve("SKILL.html"));
        assertTrue(html.contains("css/metatron.css"), "page chrome must link the website stylesheet: " + html);
        assertEquals(0, MarkdownRunner.renderSiteHtml(skillsDir), "a second pass must write nothing (idempotent)");
    }

    /**
     * The freshness test the markdown pass now gates its write on. A doc whose blocks
     * all render as written — or that has no {@code mtron_pre} block at all — still has
     * to reach the website tree with its own prose and frontmatter, so the gate is the
     * <em>copy</em> being current, not evaluation having changed the text. {@code MISSING}
     * stands for "no copy on disk yet" and {@code +NL} for a line break (so the CSV
     * stays one row per case).
     */
    @ParameterizedTest
    @CsvSource(value = {
            "body with no evaluated blocks%MISSING%false%a missing copy must be written",
            "body with no evaluated blocks%body with no evaluated blocks%true%an identical copy must not be rewritten",
            "body with no evaluated blocks+NL%body with no evaluated blocks%true%the writer strips trailing whitespace, so the source's trailing blank line is not a change",
            "body with no evaluated blocks%body with no evaluated blocks+NL%false%a copy still carrying a trailing blank line is stale (it is rewritten once, then stays current)",
            "edited body%[-- stale copy --]%false%a stale copy must be rewritten",
    }, delimiter = '%')
    public void testProcessedCopyFreshness(final String processed, final String existing, final boolean current,
                                          final String desc) throws IOException {
        final Path target = Files.createTempDirectory("processed-copy").resolve("doc.md");
        if (!"MISSING".equals(existing)) Files.writeString(target, existing.replace("+NL", "\n"));
        assertEquals(current, MarkdownRunner.isCurrent(target, processed.replace("+NL", "\n")), desc);
    }

    @Test
    public void testArticlesContainerClimbsToWebsiteArticlesDir(@TempDir final Path tmp) throws IOException {
        // ws/articles — the canonical article container is the ancestor named "articles"
        final Path container = tmp.resolve("ws").resolve("articles");
        Files.createDirectories(container.resolve("sub"));

        assertEquals(container, MarkdownRunner.articlesContainer(container));
        assertEquals(container, MarkdownRunner.articlesContainer(container.resolve("sub")));
        // a tree with no "articles" ancestor is not a website articles container
        final Path plain = tmp.resolve("probe-output");
        Files.createDirectories(plain);
        assertNull(MarkdownRunner.articlesContainer(plain));
    }

    @Test
    public void testArticleTreeCollectsEveryArticle(@TempDir final Path tmp) throws IOException {
        // The theory-articles source tree (docs/articles): every .md is an article, though
        // none is a SKILL.md or under references/, and nothing but a .md is one. An agent
        // instructions file (AGENTS.md, and the CLAUDE.md importing it) is no article.
        final Path articles = tmp.resolve("articles");
        Files.createDirectories(articles.resolve("drafts"));
        Files.writeString(articles.resolve("stream-ring-theory.md"),
                "---\nname: Stream Ring Theory\ndescription: d\n---\n\nbody\n");
        Files.writeString(articles.resolve("drafts/span-and-point.md"), "---\nname: Span and Point\n---\n");
        Files.writeString(articles.resolve("geometry.tex"), "\\section{geometry}\n");
        Files.writeString(articles.resolve("AGENTS.md"), "# Articles\n");
        Files.writeString(articles.resolve("CLAUDE.md"), "@AGENTS.md\n");
        Files.writeString(articles.resolve("drafts/AGENTS.md"), "# Drafts\n");
        assertEquals(List.of(articles.resolve("drafts/span-and-point.md"), articles.resolve("stream-ring-theory.md")),
                MarkdownRunner.collectMarkdownFiles(articles),
                "every .md of an articles tree but an agent instructions file enters the markdown pass, sorted");
        // one article given alone is that article, and an instructions file given alone is nothing
        assertEquals(List.of(articles.resolve("stream-ring-theory.md")),
                MarkdownRunner.collectMarkdownFiles(articles.resolve("stream-ring-theory.md")));
        assertEquals(List.of(), MarkdownRunner.collectMarkdownFiles(articles.resolve("AGENTS.md")),
                "a glob such as docs/articles/*.md hands the instructions file over alone");

        // ...while a skill tree takes SKILL.md and references/*.md only: a stray .md stays
        // out, even under a directory of the skill that happens to be named articles
        final Path skills = tmp.resolve("skills");
        Files.createDirectories(skills.resolve("mtron/references"));
        Files.createDirectories(skills.resolve("mtron/articles"));
        Files.writeString(skills.resolve("mtron/SKILL.md"), "---\nname: mtron\n---\n");
        Files.writeString(skills.resolve("mtron/references/type.md"), "---\nname: type\n---\n");
        Files.writeString(skills.resolve("mtron/notes.md"), "scratch\n");
        Files.writeString(skills.resolve("mtron/articles/draft.md"), "scratch\n");
        assertEquals(List.of(skills.resolve("mtron/SKILL.md"), skills.resolve("mtron/references/type.md")),
                MarkdownRunner.collectMarkdownFiles(skills),
                "SKILL.md and references/*.md are a skill tree's documents");
    }

    @Test
    public void testRenderedArticleCarriesTheoryChrome(@TempDir final Path tmp) throws IOException {
        // A minimal website articles container: <tmp>/articles/geometry.md
        final Path articles = tmp.resolve("articles");
        Files.createDirectories(articles);
        Files.writeString(articles.resolve("geometry.md"), """
                ---
                name: The Geometry of Data Is the Program
                description: why a function's signature is the structure of the data it traversals
                author: |
                  Ada Lovelace
                  Countess of Lovelace
                citation: >
                  Lovelace, A., “Notes on the Analytical Engine,”
                  Scientific Memoirs, 1843.
                ---

                **Theorem.** A coefficient is arithmetic: `{1,2,{10}3}.count()`.

                Multiplicity is a $(min, max)$ pair, so $\\{1\\} \\to \\{1\\}$ is a map.

                ## Live proof

                ```mtron
                mtron> {1,2,{10}3}.count()
                ==>12
                ```
                """);

        assertTrue(MarkdownRunner.renderArticleHtml(articles) >= 1, "a new article page must be written");
        assertEquals(0, MarkdownRunner.renderArticleHtml(articles), "a second pass must write nothing (idempotent)");

        final String html = Files.readString(articles.resolve("geometry.html"));
        // frontmatter owns the single h1 title, the description the subtitle beneath it
        assertTrue(html.contains("class=\"article-title"), "article must carry the frontmatter h1 chrome: " + html);
        assertTrue(html.contains("<h1 class=\"article-title mb-1\">The Geometry of Data Is the Program</h1>"),
                "the h1 must carry the frontmatter name: " + html);
        // the description is the page's subtitle and it links the article's markdown
        // representation — the .md copy the markdown pass writes beside the page
        assertTrue(html.contains("<small class=\"article-subtitle\">"
                        + "why a function's signature is the structure of the data it traversals "
                        + "<a href=\"geometry.md\">[markdown]</a></small>"),
                "the subtitle must link the article's markdown representation: " + html);
        // author and citation are frontmatter chrome: the `|` byline keeps its two
        // lines, the folded `>` citation one, and neither is body prose
        assertTrue(html.contains("<div class=\"article-author\">Ada Lovelace<br>Countess of Lovelace</div>"),
                "the frontmatter author must render as a byline: " + html);
        assertTrue(html.contains("<div class=\"article-citation\">Lovelace, A., “Notes on the Analytical Engine,” "
                        + "Scientific Memoirs, 1843.</div>"),
                "the folded citation must render as one reference line: " + html);
        final String body = html.substring(html.indexOf("article-body"));
        assertFalse(body.contains("Ada Lovelace") || body.contains("Scientific Memoirs"),
                "byline and citation belong to the chrome, not the body: " + body);
        // the article stylesheet rides the {{EXTRA_HEAD}} token and its href is
        // depth-rewritten (articles is one level under the website root)
        assertTrue(html.contains("../css/theory-article.css"),
                "the article stylesheet href must be depth-rewritten: " + html);
        // authored $…$ becomes the delimiter the site's global MathJax owns, with
        // its LaTeX intact (markdown's escapes would otherwise eat \{ and \\)
        assertTrue(html.contains("\\(\\{1\\} \\to \\{1\\}\\)"),
                "article math must reach the page as \\(…\\) with its LaTeX intact: " + html);
        assertTrue(html.contains("\\((min, max)\\)"), "inline math must convert: " + html);
        assertFalse(html.contains("katex"),
                "the article pass must not inject a second math engine: " + html);
        assertFalse(containsAny(html, LOOKALIKES),
                "rendered article must not contain a compressed single-character look-alike");
    }

    @Test
    public void testArticleHtmlPassSkipsMarkdownWithoutFrontmatter(@TempDir final Path tmp) throws IOException {
        // A .md without YAML frontmatter (a raw paper like stream-ring-theory.md)
        // is not a "theory article" — it must be skipped, not rendered with an
        // empty title.
        final Path articles = tmp.resolve("articles");
        Files.createDirectories(articles);
        Files.writeString(articles.resolve("paper.md"), """
                # A raw paper (no frontmatter)

                body here
                """);
        Files.writeString(articles.resolve("theory.md"), """
                ---
                name: A Theory Article
                description: has frontmatter
                ---

                body
                """);

        assertTrue(MarkdownRunner.renderArticleHtml(articles) >= 1, "the frontmatter article must render");
        assertTrue(Files.exists(articles.resolve("theory.html")), "the frontmatter article gets an html");
        assertFalse(Files.exists(articles.resolve("paper.html")), "a .md without frontmatter is not a theory article");
    }

    @Test
    public void testArticleTikzFenceIsRenderedAndLinked(@TempDir final Path tmp) throws IOException {
        final Path articles = tmp.resolve("articles");
        Files.createDirectories(articles);
        Files.writeString(articles.resolve("geometry.md"), """
                ---
                name: TikZ Article
                description: a fence becomes a figure
                ---

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """);
        final Path renderer = DocsRunnerProcess.fakeRenderer(tmp);
        final String previous = System.setProperty("mtron.tikz.renderer", renderer.toString());
        try {
            assertTrue(MarkdownRunner.renderArticleHtml(articles) >= 1, "the article must render");
        } finally {
            restoreTikzRenderer(previous);
        }
        final String html = Files.readString(articles.resolve("geometry.html"));
        assertTrue(html.contains("<img src=\"images/geometry/fig-01.svg\" alt=\"figure 1\""),
                "the fence becomes an image link to the rendered SVG: " + html);
        final Path tex = articles.resolve("images/geometry/fig-01.tex");
        assertTrue(Files.readString(tex).contains("\\begin{tikzcd}"), "the source is isolated to a sidecar");
        assertTrue(Files.exists(articles.resolve("images/geometry/fig-01.svg")),
                "the SVG is rendered beside its sidecar");
    }

    @Test
    public void testSkillTikzFenceIsRenderedAndLinked(@TempDir final Path tmp) throws IOException {
        final Path skills = tmp.resolve("skills");
        final Path references = skills.resolve("mtron").resolve("references");
        Files.createDirectories(references);
        Files.writeString(references.resolve("ops.md"), """
                ---
                name: ops
                description: a skill fence becomes a figure
                ---

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """);
        final Path renderer = DocsRunnerProcess.fakeRenderer(tmp);
        final String previous = System.setProperty("mtron.tikz.renderer", renderer.toString());
        try {
            assertTrue(MarkdownRunner.renderSiteHtml(skills) >= 1, "the skill page must render");
        } finally {
            restoreTikzRenderer(previous);
        }
        final String html = Files.readString(references.resolve("ops.html"));
        assertTrue(html.contains("<img src=\"images/ops/fig-01.svg\" alt=\"figure 1\""),
                "the skill fence becomes an image link to its SVG: " + html);
        final Path tex = references.resolve("images/ops/fig-01.tex");
        assertTrue(Files.readString(tex).contains("\\begin{tikzcd}"), "the source is isolated to a sidecar");
        assertTrue(Files.exists(references.resolve("images/ops/fig-01.svg")));
    }

    @Test
    public void testMarkdownPassCompilesTikzFence(@TempDir final Path tmp) throws IOException, InterruptedException {
        final Path input = tmp.resolve("guide.md");
        Files.writeString(input, """
                # guide

                ```tikzd
                \\begin{tikzcd}
                A \\arrow{r} B
                \\end{tikzcd}
                ```
                """);
        final Path out = tmp.resolve("out");
        final Path renderer = DocsRunnerProcess.fakeRenderer(tmp);
        final DocsRunnerProcess.Result result =
                DocsRunnerProcess.run(MarkdownRunner.class, renderer, input.toString(), "-o", out.toString());
        assertEquals(0, result.exitCode(), result::output);
        final String processed = Files.readString(out.resolve("guide.md"));
        assertTrue(processed.contains("![figure 1](images/guide/fig-01.svg)"), processed);
        assertTrue(Files.readString(out.resolve("images/guide/fig-01.tex")).contains("\\begin{tikzcd}"));
        assertTrue(Files.exists(out.resolve("images/guide/fig-01.svg")));
    }

    private static void restoreTikzRenderer(final String previous) {
        if (previous == null) System.clearProperty("mtron.tikz.renderer");
        else System.setProperty("mtron.tikz.renderer", previous);
    }

    private static boolean containsAny(final String s, final String chars) {
        for (int i = 0; i < chars.length(); i++) {
            if (s.indexOf(chars.charAt(i)) >= 0) return true;
        }
        return false;
    }

    /// Flexmark-escape reversal (the html may legitimately carry the operators as &gt; / &lt;).
    private static String decode(final String html) {
        return html.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'");
    }

    @Test
    public void testJournalRendersWithRelativeNavigation(@TempDir final Path tmp) throws IOException {
        final Path journal = Files.createDirectories(tmp.resolve("website/journal"));
        final Path entry = journal.resolve("entry.md");
        Files.writeString(entry, "---\nname: A day in mtron\nauthor: An agent\n---\n\nMy first expression.\n");
        Files.writeString(journal.resolve("AGENTS.md"), "# Instructions\n");
        assertEquals(List.of(entry), MarkdownRunner.collectMarkdownFiles(journal));
        assertEquals(journal.toRealPath(), MarkdownRunner.articlesContainer(entry));
        assertEquals(1, MarkdownRunner.renderArticleHtml(journal));
        final String html = Files.readString(journal.resolve("entry.html"));
        assertTrue(html.contains("A day in mtron"));
        assertTrue(html.contains("href=\"../css/journal.css\""));
        assertTrue(html.contains("A field notebook"));
        assertTrue(html.contains("An agent"));
        assertTrue(html.contains("href=\"entry.md\""));
        assertTrue(html.contains("href=\"../journal/"));
        assertFalse(Files.exists(journal.resolve("AGENTS.html")));
        assertEquals(0, MarkdownRunner.renderArticleHtml(journal));
    }

    @Test
    public void testSingleArticleHtmlPassRendersOnlyThatArticle(@TempDir final Path tmp) throws IOException {
        final Path articles = Files.createDirectories(tmp.resolve("website/articles"));
        Files.writeString(articles.resolve("geometry.md"), """
                ---
                name: The Geometry of Data
                description: why a signature is the structure of its data
                ---

                Body of geometry.
                """);
        Files.writeString(articles.resolve("other.md"), """
                ---
                name: Another Article
                description: untouched by the single-file pass
                ---

                Body of other.
                """);
        assertEquals(1, MarkdownRunner.renderArticleHtml(articles, "geometry.md"),
                "the named article must be rendered");
        assertTrue(Files.exists(articles.resolve("geometry.html")), "the page sits beside its markdown");
        assertFalse(Files.exists(articles.resolve("other.html")),
                "the single-file pass must leave the other articles untouched");
        final String html = Files.readString(articles.resolve("geometry.html"));
        assertTrue(html.contains("<h1 class=\"article-title mb-1\">The Geometry of Data</h1>"), () -> html);
        assertTrue(html.contains("theory-article.css"), () -> html);
        assertEquals(0, MarkdownRunner.renderArticleHtml(articles, "geometry.md"), "a second pass writes nothing");
    }

    @Test
    public void testSingleFileArticleBuildWritesProcessedMarkdownAndItsPage(@TempDir final Path tmp)
            throws IOException, InterruptedException {
        final Path source = Files.createDirectories(tmp.resolve("docs/articles"));
        final Path articles = Files.createDirectories(tmp.resolve("website/articles"));
        final Path empty = Files.createDirectories(tmp.resolve("empty-article-pass"));
        Files.writeString(source.resolve("a-article.md"), """
                ---
                name: A Single Article
                description: an article built alone
                ---

                ```mtron_pre
                *~::compiler/decider/policy
                17
                ```
                """);
        Files.writeString(source.resolve("b-article.md"), """
                ---
                name: B Article
                description: another article
                ---

                Body b.
                """);
        // pass 1: the markdown pass writes the processed copy into the website articles container
        DocsRunnerProcess.Result result = DocsRunnerProcess.run(MarkdownRunner.class, null,
                source.resolve("a-article.md").toString(), "-o", articles.toString());
        assertEquals(0, result.exitCode(), result::output);
        final Path processed = articles.resolve("a-article.md");
        assertTrue(Files.exists(processed), result::output);
        assertTrue(Files.readString(processed).contains("==>17"), result::output);
        // pass 2 (bin/metron-site's --html --only pass): renders that article's page beside the copy
        result = DocsRunnerProcess.run(MarkdownRunner.class, null, "--html", empty.toString(),
                "-o", articles.toString(), "--only", "a-article.md");
        assertEquals(0, result.exitCode(), result::output);
        final Path page = articles.resolve("a-article.html");
        assertTrue(Files.exists(page), result::output);
        assertFalse(Files.exists(articles.resolve("b-article.html")), "the other article is left untouched");
        final String html = Files.readString(page);
        assertTrue(html.contains("<h1 class=\"article-title mb-1\">A Single Article</h1>"), () -> html);
    }
}
