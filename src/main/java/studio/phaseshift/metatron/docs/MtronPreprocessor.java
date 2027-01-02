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

import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pre-processes text containing mtron code blocks, evaluating each block's
 * expressions and replacing the block content with the mtron input/output
 * listing (mtron&gt; ... / ==&gt; ... lines).
 *
 * <p>The block format is configured at construction time by a block header
 * {@link Pattern} (see {@link #ADOC_HEADER} and {@link #MARKDOWN_HEADER}) plus
 * whether that pattern is the adoc species. The pattern's SECOND capture group
 * is the block body; the first is the adoc {@code role} or, for markdown, the
 * fence attributes (see below).</p>
 *
 * <h3>Fence attributes (markdown)</h3>
 * <p>A markdown fence may carry attributes after {@code mtron_pre}:</p>
 * <pre>
 * ```mtron_pre cast=repl-basics cols=100 rows=30 typing_delay=0.05
 * 1 + 1
 * ```
 * </pre>
 * <p>{@code cast=<name>} makes the block a terminal demo: {@link #compile}
 * returns its {@link Block}, and the caller (the markdown pass) renders the
 * block to {@code <name>.cast} while the block itself keeps rendering as the
 * listing. The listing and the recording are two renderings of ONE evaluation,
 * so they cannot disagree. {@code cols}, {@code rows} and {@code typing_delay}
 * structure the recording only.</p>
 *
 * <p>In markdown a {@code mtron_tutorial} fence pairs each visible input with its results.
 * A {@code mtron_pre} fence accepts {@code [TABLE layout=columns]} (the default for tables),
 * {@code [TABLE layout=paired]} or {@code [TABLE layout=stacked]}.</p>
 *
 * <h3>Inline directives (within block content)</h3>
 * <ul>
 *   <li>{@code [HIDDEN]} — evaluate, suppress from output</li>
 *   <li>{@code [NO_HEADER]} — suppress listing wrapper</li>
 *   <li>{@code [HEADER] text} — add header line above the block output</li>
 *   <li>{@code [ERROR]} — expect evaluation errors</li>
 *   <li>{@code [NO_OUTPUT]} — suppress output (show {@code ...})</li>
 *   <li>{@code [NO_PROMPT]} — suppress the {@code mtron>} input prompt</li>
 *   <li>{@code [THUMBNAIL]} — use this statement’s output as the experiment preview in Markdown</li>
 *   <li>{@code [MAXOUTPUT N]} — cap output at N lines</li>
 *   <li>{@code [TABLE]} — render the block as a table, one row per shown statement: the motif and
 *       the description from its {@code [-- motif | description --]} annotation, the code, and its
 *       results. adoc renders an adoc table (motif and description in adoc inline markup); markdown
 *       renders an html table (motif and description in html), as a markdown table cannot hold a
 *       multi-line listing. {@code [HEADER]} lines are not shown</li>
 *   <li>{@code /} at end-of-line — continue expression on next line</li>
 *   <li>{@code [-- <N> --]} — callout number marker (stripped, preserved in adoc colist)</li>
 *   <li>{@code [-- text --]} — a trailing annotation: kept in the listing, shown
 *       as the recording's caption bar, never typed</li>
 * </ul>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class MtronPreprocessor {

    // ── Block header patterns ─────────────────────────────────────

    /**
     * adoc {@code [mtron]----...----} blocks. group(1)=role, group(2)=body.
     */
    public static final Pattern ADOC_HEADER = Pattern.compile(
            "\\[mtron](?:,role=\"([^\"]+)\")?\\R----\\R(.*?)\\R----",
            Pattern.DOTALL);

    /**
     * markdown {@code mtron_pre} and {@code mtron_tutorial} fenced blocks. group(1)=fence
     * attributes (may be null), group(2)=body.
     */
    public static final Pattern MARKDOWN_HEADER = Pattern.compile(
            "(?m)^```mtron_(?:pre|tutorial)(?:[ \\t]+([^\\r\\n]*))?[ \\t]*\\R(.*?)^```[ \\t]*(?:\\R|$)",
            Pattern.DOTALL);

    /**
     * The fence attributes a markdown block may carry.
     */
    private static final Set<String> FENCE_ATTRIBUTES = Set.of(
            "cast", "cols", "rows", "typing_delay", "speed_rates", "speed_default", "title", "place");

    /**
     * One evaluated statement: what was typed, the exact listing line the page
     * shows for it (prompt + callout), what the console answered with, and
     * whether it is hidden from the reader (evaluated, never shown).
     */
    public record Statement(String input, String listing, List<String> output,
                            boolean hidden, boolean noPrompt, String caption, boolean thumbnail, boolean expectedFailure) {
    }

    /**
     * One evaluated block: its statements, the {@code [HEADER]} lines above it,
     * and the fence attributes it declared.
     */
    public record Block(List<Statement> statements, List<String> headers,
                        Map<String, String> attributes) {
    }

    /**
     * A compiled document: the processed text (what the page renders) and the
     * blocks that opted into a terminal recording.
     */
    public record Result(String text, List<Block> blocks) {
    }

    private final Pattern header;
    private final boolean adoc;
    private final Consumer<String> onFailure;

    /**
     * @param header block header pattern; its second capture group is the body
     * @param adoc   true for the adoc species (role + adoc listing wrapper),
     *               false for the markdown species (attributes + fence wrapper)
     */
    public MtronPreprocessor(final Pattern header, final boolean adoc) {
        this(header, adoc, message -> {});
    }

    public MtronPreprocessor(final Pattern header, final boolean adoc, final Consumer<String> onFailure) {
        this.onFailure = onFailure;
        this.header = header;
        this.adoc = adoc;
    }

    // ── Inline directive patterns ───────────────────────────────────

    private static final Pattern CALLOUT = Pattern.compile("\\[--\\s*<([0-9]+)>\\s*--]\\s*$");
    private static final Pattern HIDDEN = Pattern.compile("\\[HIDDEN]");
    private static final Pattern HEADER = Pattern.compile("\\[HEADER]\\s*(.*)");
    private static final Pattern NOHDR = Pattern.compile("\\[NO_HEADER]");
    private static final Pattern ERROR = Pattern.compile("\\[ERROR]");
    private static final Pattern NOOUT = Pattern.compile("\\[NO_OUTPUT]");
    private static final Pattern NOPROMPT = Pattern.compile("\\[NO_PROMPT]");
    private static final Pattern THUMBNAIL = Pattern.compile("\\[THUMBNAIL]");
    private static final Pattern MAXOUTPUT = Pattern.compile("\\[MAXOUTPUT (\\d+)]");
    private static final Pattern TABLE = Pattern.compile("\\[TABLE(?:,?\\s+layout=([\\w-]+))?]");
    private static final Pattern LEADING_DIRECTIVES = Pattern.compile("^([ \\t]*)(?:(?:"
                                                                              + String.join("|", HIDDEN.pattern(), NOHDR.pattern(), ERROR.pattern(), NOOUT.pattern(),
                                                                                            NOPROMPT.pattern(), THUMBNAIL.pattern(), MAXOUTPUT.pattern(), TABLE.pattern()) + ")[ \\t]*)+");
    /**
     * A trailing documentation annotation: shown as a caption, never typed.
     */
    private static final Pattern ANNOTATION = Pattern.compile("\\[--(.*?)--]\\s*$");

    private static final String INPUT_PROMPT = "mtron> ";
    private static final String INPUT_CONTINUATION = "\n" + " ".repeat(INPUT_PROMPT.length());
    /**
     * A table's cell separator: a character mtron never writes, so a {@code |} in code stays in its cell.
     */
    private static final String CELL = "¦";

    /**
     * The console's serializer without color: a listing prints what the console prints and clips where the console clips
     * (Marko, 2026-12-14). Its own clip, a rec or lst at 7 and a str at 35, cut the theory hierarchy at 7 of its 9 arrows.
     */
    private static final ObjmtronUISerializer SER = ObjmtronUISerializer.blackWhite();

    private static final GraphittyLogger LOG = Graphitty.log(MtronPreprocessor.class);

    // ── Process entry point ─────────────────────────────────────────

    /**
     * Process text, evaluating all mtron blocks matched by the configured
     * header. Each block is replaced with the same wrapper but with evaluated
     * input/output content (mtron&gt; ... / ==&gt; ... lines).
     *
     * @param text raw adoc or markdown source text
     * @return processed text with evaluated mtron blocks
     */
    public String process(final String text) {
        return this.compile(text).text();
    }

    /**
     * Evaluate every block once and return BOTH renderings' material: the
     * processed text the page uses, and the blocks that asked for a recording.
     *
     * @param text raw adoc or markdown source text
     */
    public Result compile(final String text) {
        final Matcher m = this.header.matcher(text);
        final StringBuilder sb = new StringBuilder();
        // A recording's launcher belongs at the TOP of the page (it opens a
        // modal, so its position in the prose is irrelevant) — collect the
        // markers and prepend them once the body is assembled.
        final List<Block> blocks = new ArrayList<>();
        while (m.find()) {
            final String first = m.group(1);
            final Map<String, String> attributes = this.adoc ? Map.of() : attributes(first);
            final String role = this.adoc ? first : null;
            final boolean tutorial = !this.adoc && m.group().startsWith("```mtron_tutorial");
            final String table = this.tableLayout(m.group(2), tutorial);
            final EvalResult result = this.evaluateBlock(m.group(2));
            final String listing;
            if (table != null || tutorial) {
                final List<Row> rows = Row.of(result.statements);
                listing = this.adoc ? wrapAdocTable(role, rows)
                        : "columns".equals(table) ? wrapMarkdownTable(rows)
                        : wrapExamples(rows, tutorial ? "tutorial" : table);
            } else {
                listing = this.wrapListing(result, role);
            }
            final String cast = attributes.get("cast");
            final StringBuilder marker = new StringBuilder();
            // A preview uses the answer already computed for the listing. An attribute preserves
            // indentation that Markdown would strip from a multiline pipe drawing in paragraph text.
            if (!this.adoc) {
                for (final Statement statement : result.statements) {
                    if (!statement.thumbnail() || statement.hidden() || statement.output().isEmpty()) continue;
                    final String answer = Graphitty.strip(String.join("\n", statement.output()));
                    marker.append("<div hidden data-thumbnail=\"")
                            .append(DocsUtil.esc(answer).replace("\n", "&#10;"))
                            .append("\"></div>\n\n");
                }
            }
            if (cast != null) {
                marker.append("<!-- cast: ").append(cast)
                        .append(attributes.containsKey("speed_rates")
                                        ? " speed_rates=\"" + attributes.get("speed_rates") + "\"" : "")
                        .append(attributes.containsKey("speed_default")
                                        ? " speed_default=\"" + attributes.get("speed_default") + "\"" : "")
                        .append(attributes.containsKey("title")
                                        ? " title=\"" + attributes.get("title") + "\"" : "")
                        .append(attributes.containsKey("place")
                                        ? " place=\"" + attributes.get("place") + "\"" : "")
                        .append(" -->\n");
            }
            // in place: the html pass decides whether this pill stays here (inline),
            // moves to the top row (top) or appears in both places (both)
            m.appendReplacement(sb, Matcher.quoteReplacement(marker + listing
                    + (!this.adoc && (tutorial || table != null) && m.end() < text.length() ? "\n\n" : "")));
            blocks.add(new Block(result.statements, result.headers, attributes));
        }
        m.appendTail(sb);

        // The launchers ride at the top of the page BODY — after any YAML
        // frontmatter, which the site pass reads the page title from (a comment
        // before the opening '---' would hide it). Rainbow [metatron]
        // replacement is adoc-only.
        final String out = sb.toString();
        return new Result(this.adoc && out.contains("[metatron]")
                                  ? out.replace("[metatron]", Graphitty.sillyPrint("metatron", true, true))
                                  : out, blocks);
    }

    /**
     * The fence attributes of a markdown block, validated: an unknown key is a
     * typo in a doc, so it fails loudly rather than being silently ignored.
     */
    static Map<String, String> attributes(final String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        final Map<String, String> out = new LinkedHashMap<>();
        final String text = raw.strip();
        int i = 0;
        while (i < text.length()) {
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) i++;
            if (i >= text.length()) break;
            final int eq = text.indexOf('=', i);
            if (eq < 0) {
                throw new IllegalArgumentException("attribute needs a value: '" + text.substring(i) + "'");
            }
            final String key = text.substring(i, eq).strip();
            final String value;
            final int next;
            if (eq + 1 < text.length() && text.charAt(eq + 1) == '"') {
                // quoted: a title may contain spaces and punctuation
                final int close = text.indexOf('"', eq + 2);
                if (close < 0) {
                    throw new IllegalArgumentException("unterminated quoted value for '" + key + "'");
                }
                value = text.substring(eq + 2, close);
                next = close + 1;
            } else {
                int end = eq + 1;
                while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
                value = text.substring(eq + 1, end);
                next = end;
            }
            if (!FENCE_ATTRIBUTES.contains(key)) {
                throw new IllegalArgumentException("unknown mtron_pre attribute '" + key + "'");
            }
            if ("cast".equals(key) && !value.matches("[A-Za-z0-9._-]+")) {
                throw new IllegalArgumentException("cast= needs a name of [A-Za-z0-9._-]+, got '" + value + "'");
            }
            out.put(key, value);
            i = next;
        }
        return out;
    }

    /** Keep expected failure line numbers outside the transcript so copies and recordings stay verbatim. */
    private String wrapListing(final EvalResult result, final String role) {
        final List<String> lines = new ArrayList<>(result.headers);
        final List<String> roles = new ArrayList<>();
        if (role != null) roles.add(role);
        for (final Statement statement : result.statements) {
            // Count physical lines, including input continuations and clipped, multiline answers.
            if (!statement.hidden()) lines.addAll(Arrays.asList(statement.listing().split("\n", -1)));
            if (statement.expectedFailure()) roles.add("expected-failure-" + (lines.size() + 1));
            for (final String output : statement.output())
                lines.addAll(Arrays.asList(output.split("\n", -1)));
        }
        if (result.noHeader) return String.join("\n", lines);
        if (this.adoc) return wrapAdoc(roles.isEmpty() ? null : String.join(" ", roles), lines);
        final String marker = roles.isEmpty() ? "" : "<div hidden class=\"" + String.join(" ", roles) + "\"></div>\n\n";
        return marker + wrapMarkdown(lines);
    }

    /**
     * adoc output wrapper: {@code [source,mtron,role="..."]} listing block.
     */
    private static String wrapAdoc(final String role, final List<String> lines) {
        final StringBuilder block = new StringBuilder();
        block.append("[source,mtron");
        if (role != null)
            block.append(",role=\"").append(role).append("\"");
        block.append("]\n----\n");
        for (final String line : lines)
            block.append(Graphitty.strip(line)).append('\n');
        block.append("----");
        return block.toString();
    }

    /**
     * One row of a {@code [TABLE]} block: the motif and the description of the statement's
     * {@code [-- motif | description --]} annotation, its code, and its results without their {@code ==>} prompt.
     */
    private record Row(String motif, String code, List<String> results, String description, String outputRole) {

        /**
         * A row per shown statement: a hidden statement is evaluated and makes no row.
         */
        static List<Row> of(final List<Statement> statements) {
            return statements.stream().filter(statement -> !statement.hidden()).map(statement -> {
                final String caption = null == statement.caption() ? "" : statement.caption();
                final int bar = caption.indexOf('|');
                return new Row(
                        bar < 0 ? caption : caption.substring(0, bar).strip(),
                        statement.input().replace(INPUT_CONTINUATION, "\n"),
                        statement.output().stream()
                                .map(line -> line.startsWith("==>")
                                        ? line.substring(3).replace("\n" + " ".repeat(Graphitty.RESULT_PROMPT_WIDTH), "\n")
                                        : line.stripLeading())
                                .toList(),
                        bar < 0 ? "" : caption.substring(bar + 1).strip(),
                        statement.expectedFailure() ? "expected-failure-1" : null);
            }).toList();
        }
    }

    /**
     * adoc output wrapper for a {@code [TABLE]} block: an adoc table whose code and output cells are listings, under a
     * separator mtron never writes. Each column is as wide as its content ({@code ~}), so a short motif leaves no gap and
     * the description takes the room the others do not need. The code never wraps (role {@code nowrap}, the site's
     * opt-out); the results wrap as any listing does. The motif and description are adoc inline markup, as written.
     */
    private static String wrapAdocTable(final String role, final List<Row> rows) {
        final StringBuilder table = new StringBuilder("[cols=\"~,~a,~a,~\",options=\"header\",separator=").append(CELL);
        if (role != null)
            table.append(",role=\"").append(role).append("\"");
        table.append("]\n|===\n")
                .append(CELL).append("motif ").append(CELL).append("code ")
                .append(CELL).append("output ").append(CELL).append("description\n");
        for (final Row row : rows)
            table.append('\n')
                    .append(CELL).append(row.motif()).append('\n')
                    .append(CELL).append('\n').append(wrapAdoc("nowrap", List.of(row.code()))).append('\n')
                    .append(CELL).append(row.results().isEmpty() ? "" : "\n" + wrapAdoc(row.outputRole(), row.results())).append('\n')
                    .append(CELL).append(row.description()).append('\n');
        return table.append("|===").toString();
    }

    /**
     * markdown output wrapper for a {@code [TABLE]} block: an html table, as a markdown table cannot hold a multi-line
     * listing. Each row is one physical line (a listing's line breaks are {@code &#10;}), so no blank line ends the
     * html block early. The code never wraps ({@code pre.nowrap}); the results wrap. The motif and description are
     * html, as written.
     */
    private static String wrapMarkdownTable(final List<Row> rows) {
        final StringBuilder table = new StringBuilder("<table>\n")
                .append("<thead><tr><th>motif</th><th>code</th><th>output</th><th>description</th></tr></thead>\n")
                .append("<tbody>\n");
        for (final Row row : rows)
            table.append("<tr><td>").append(row.motif())
                    .append("</td><td>").append(htmlListing(List.of(row.code()), "nowrap"))
                    .append("</td><td>").append(row.results().isEmpty() ? "" : htmlListing(row.results(), row.outputRole()))
                    .append("</td><td>").append(row.description()).append("</td></tr>\n");
        return table.append("</tbody>\n</table>").toString();
    }

    /** Keep each input with its own results, including when a statement produces several objects. */
    private static String wrapExamples(final List<Row> rows, final String layout) {
        final StringBuilder html = new StringBuilder("<div class=\"mtron-examples ").append(layout).append("\">");
        for (final Row row : rows) {
            html.append("\n<figure>");
            if (!row.motif().isEmpty() || !row.description().isEmpty()) {
                html.append("<figcaption><strong>").append(row.motif()).append("</strong> ")
                        .append(row.description()).append("</figcaption>");
            }
            html.append("<div><span>Input</span>").append(htmlListing(List.of(row.code()), null)).append("</div>");
            if (!row.results().isEmpty())
                html.append("<div><span>Output</span>").append(htmlListing(row.results(), row.outputRole())).append("</div>");
            html.append("</figure>");
        }
        return html.append("\n</div>").toString();
    }

    /**
     * An escaped {@code <pre><code class="language-mtron">} listing on one physical line, unwrapped if asked.
     */
    private static String htmlListing(final List<String> lines, final String role) {
        return (role == null ? "<pre>" : "<pre class=\"" + role + "\">") + "<code class=\"language-mtron\">"
                + DocsUtil.esc(Graphitty.strip(String.join("\n", lines))).replace("\n", "&#10;")
                + "</code></pre>";
    }

    /**
     * markdown output wrapper: {@code ```mtron} fenced listing block.
     */
    private static String wrapMarkdown(final List<String> lines) {
        final StringBuilder block = new StringBuilder();
        block.append("```mtron\n");
        for (final String line : lines)
            block.append(Graphitty.strip(line)).append('\n');
        block.append("```");
        return block.toString();
    }

    // ── Block evaluation ────────────────────────────────────────────

    /** Validate the entire block before any statement can change the machine. */
    private String tableLayout(final String body, final boolean tutorial) {
        if (!body.contains("[TABLE")) return null;
        String table = null;
        for (final String line : body.split("\n")) {
            final String raw = CALLOUT.matcher(line).replaceAll("").stripTrailing();
            if (HEADER.matcher(raw).matches()) continue;
            final Matcher layout = TABLE.matcher(raw);
            while (layout.find()) {
                if (tutorial) throw MTronException.of("use either mtron_tutorial or [TABLE]");
                table = layout.group(1) == null ? "columns" : layout.group(1);
                if (!Set.of("columns", "paired", "stacked").contains(table))
                    throw MTronException.of("unknown table layout '%s'", table);
                if (this.adoc && !"columns".equals(table))
                    throw MTronException.of("layout '%s' requires markdown", table);
            }
        }
        return table;
    }

    private static class EvalResult {
        final List<Statement> statements;
        final List<String> headers;
        final boolean noHeader;

        EvalResult(final List<Statement> statements, final List<String> headers,
                   final boolean noHeader) {
            this.statements = statements;
            this.headers = headers;
            this.noHeader = noHeader;
        }
    }

    /**
     * Evaluate a single block's body content.
     * Returns the evaluated statements.
     */
    private EvalResult evaluateBlock(final String body) {
        final var headers = new ArrayList<String>();
        final var statements = new ArrayList<Statement>();
        boolean noHeader = false;
        final StringBuilder acc = new StringBuilder();

        // ── Statement-scoped directive state ──────────────────────────────
        // Directives are read from any physical line of a statement and apply
        // to the whole statement — including a multi-line statement whose
        // physical lines end with "/" and are joined before evaluation.  The
        // state is reset once the statement has been evaluated.
        boolean thumbnail = false;
        boolean noPrompt = false;
        boolean noOutput = false;
        boolean error = false;
        boolean hidden = false;
        int maxOutput = 100;

        for (String raw : body.split("\n")) {
            raw = raw.stripTrailing();
            // ── Callout number: [-- <N> --] ──
            final Matcher cm = CALLOUT.matcher(raw);
            String calloutNumber = null;
            if (cm.find()) {
                calloutNumber = cm.group(1);
                raw = cm.replaceAll("").stripTrailing();
            }

            // ── Header line ──
            final Matcher hm = HEADER.matcher(raw);
            if (hm.matches()) {
                headers.add(hm.group(1));
                continue;
            }

            // ── Directives (statement-scoped) ──
            if (NOHDR.matcher(raw).find()) noHeader = true;
            if (ERROR.matcher(raw).find()) error = true;
            if (NOOUT.matcher(raw).find()) noOutput = true;
            if (NOPROMPT.matcher(raw).find()) noPrompt = true;
            if (HIDDEN.matcher(raw).find()) hidden = true;
            final Matcher maxm = MAXOUTPUT.matcher(raw);
            if (maxm.find()) maxOutput = Integer.parseInt(maxm.group(1));
            // Keep the source indent before the directives and discard their separators.
            final Matcher directives = LEADING_DIRECTIVES.matcher(raw);
            if (directives.find()) {
                thumbnail |= THUMBNAIL.matcher(directives.group()).find();
                raw = directives.replaceFirst("$1");
            }

            // ── Line continuation ──
            if (raw.endsWith("/")) {
                acc.append(raw.substring(0, raw.length() - 1).stripTrailing()).append(INPUT_CONTINUATION);
                continue;
            }

            acc.append(raw);
            // Remove any inline directives and strip the statement's edges.
            String expr = HIDDEN.matcher(acc).replaceAll("");
            expr = ERROR.matcher(expr).replaceAll("");
            expr = NOHDR.matcher(expr).replaceAll("");
            expr = TABLE.matcher(expr).replaceAll("");
            expr = NOOUT.matcher(expr).replaceAll("");
            expr = CALLOUT.matcher(expr).replaceAll("");
            expr = NOPROMPT.matcher(expr).replaceAll("");
            expr = MAXOUTPUT.matcher(expr).replaceAll("").strip();
            acc.setLength(0);
            if (expr.isEmpty()) continue;

            // A trailing [-- ... --] is the demo's caption (the page shows it
            // in the listing; the player shows it in the caption bar) — it is
            // documentation, not keystrokes, so the recording never types it.
            final Matcher annotation = ANNOTATION.matcher(expr);
            final String caption = annotation.find() ? annotation.group(1).strip() : null;
            final String typed = annotation.replaceAll("").strip();

            // ── Evaluate: the results accumulate into `outputs` so that the
            //    input line(s) never count toward, nor get clipped by,
            //    [MAXOUTPUT] ──
            final var outputs = new ArrayList<String>();
            boolean expectedFailure = false;
            try {
                Typer.Helper.set(Typer.CODE_RESOLVE, false);
                Typer.Helper.set(Typer.INST_RNG, false);
                // ONE RUN, AS THE CONSOLE RUNS A LINE (Executor.submit): the statement is read as a program, then applied
                // once. SER.read evaluates what it reads, and applying that answer again ran an applicable answer (a type,
                // an instruction) on noobj, so *monoid_theory and *$op showed nothing. A program's literals are
                // constructed when it runs (?proto, Marko 2026-12-26), and a statement with no instruction around it
                // constructs its own (Obj.Helper.construct), as the console's start() does
                final Obj input = Machine.parse(expr);
                final Obj result = constructOrFail(input).apply();
                if (result.isFail() && !error) {
                    LOG.error("no [ERROR] modifier in code block (docs are buggy): %s\n\t[{{r}}bad expression{{X}}]: %s\n", result, expr);
                    this.onFailure.accept(typed + " => " + result);
                } else if (error && !result.isFail()) {
                    this.onFailure.accept(typed + " expected an error, got " + result);
                }
                if (!hidden && !noOutput && !result.isNoObj()) {
                    expectedFailure = error && result.isFail();
                    result.stream().forEach(o -> outputs.add(resultLine(SER.write(o))));
                } else if (noOutput) {
                    outputs.add("...");
                } else if (!result.isNoObj() && input.isType()) {
                    outputs.add(resultLine(SER.write(input)));
                }
                // clear the machine's fail stack so errors don't leak across blocks (a block's own evaluation files
                // its fails under the computer that ran it, ~::proc/comp/<n>/fail)
                if (!hidden) SER.inputBytes("~::proc/fail -> noobj").apply();
            } catch (final Exception e) {
                if (!error) this.onFailure.accept(typed + " => " + e);
                expectedFailure = error && !hidden && !noOutput;
                if (!hidden) outputs.add("==>ERROR: " + e.getMessage());
            }

            // ── [MAXOUTPUT n]: clip the statement's rendered result lines
            //    only — the input line never counts toward the limit ──
            if (!outputs.isEmpty())
                MtronPreprocessor.clipOutputs(outputs, maxOutput);

            // ── An annotation-only line ([-- text --]) is the recording's
            //    status-bar note, not a typed statement: no prompt, no listing
            //    line, just a marker. ([== text ==] stays an inline comment,
            //    because mtron itself treats it as one.) ──
            if (typed.isEmpty() && caption != null) {
                statements.add(new Statement("", "", List.of(), true, true, caption, false, false));
                thumbnail = false;
                noPrompt = false;
                noOutput = false;
                error = false;
                hidden = false;
                maxOutput = 100;
                continue;
            }

            // ── The statement: the exact line the page shows, and the raw
            //    expression a recording would type ──
            final String listing = (noPrompt ? expr.replace(INPUT_CONTINUATION, "\n") : INPUT_PROMPT + expr)
                    + (calloutNumber == null ? "" : " ".repeat(5) + "\u200B" + calloutNumber + "\u200B");
            statements.add(new Statement(typed, listing, List.copyOf(outputs), hidden, noPrompt,
                                         caption == null || caption.isEmpty() ? null : caption, thumbnail,
                                         expectedFailure && maxOutput > 0 && !outputs.isEmpty()));

            // statement complete — reset statement-scoped directive state
            thumbnail = false;
            noPrompt = false;
            noOutput = false;
            error = false;
            hidden = false;
            maxOutput = 100;
        }

        return new EvalResult(statements, headers, noHeader);
    }

    /**
     * One result line: the {@code ==>} prompt, then the rendered value with each of its
     * continuation lines shifted past that prompt ({@link Graphitty#RESULT_PROMPT_WIDTH}) so
     * they read under the value rather than under the prompt.
     */
    private static String resultLine(final String written) {
        return "==>" + written.stripTrailing().replace("\n", "\n" + " ".repeat(Graphitty.RESULT_PROMPT_WIDTH));
    }

    /**
     * A statement with its literals constructed ({@link Obj.Helper#construct(Obj)}), or the fail a refusal is, as a
     * refused construction is the fail of the instruction that took the literal (Inst.apply). The docs pass renders a
     * statement's fail, and an exception as an error.
     */
    private static Obj constructOrFail(final Obj statement) {
        try {
            return Obj.Helper.construct(statement);
        } catch (final MTronException refusal) {
            return MFail.transientFail(refusal);
        }
    }

    /**
     * Clip the rendered result entries of a single statement so that their
     * total physical line count (every {@code "\n"}-separated part of each
     * entry) is at most {@code maxOutput}.  When anything is dropped, a
     * trailing {@code "   ..."} marker line is appended.  The statement's
     * input line is never part of {@code outputs}, so it is never clipped
     * nor counted toward the limit.
     */
    private static void clipOutputs(final List<String> outputs, final int maxOutput) {
        int total = 0;
        for (final String output : outputs)
            total += output.split("\n").length;
        if (total <= maxOutput) return;
        final var clipped = new ArrayList<String>();
        int budget = maxOutput;
        for (final String output : outputs) {
            if (budget <= 0) break;                     // drop every remaining entry
            final String[] parts = output.split("\n");
            if (parts.length <= budget) {
                clipped.add(output);
                budget -= parts.length;
            } else {
                clipped.add(String.join("\n", Arrays.copyOf(parts, budget)));   // cut the entry mid-line
                budget = 0;
            }
        }
        outputs.clear();
        outputs.addAll(clipped);
        outputs.add("   ...");
    }
}
