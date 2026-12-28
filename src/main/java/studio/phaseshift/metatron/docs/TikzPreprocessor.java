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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts {@code tikzd} documentation blocks, renders each block to SVG through
 * {@code bin/render-tikz.py}, and substitutes the result into the document.
 *
 * <p>A markdown source writes the figure source in a {@code ```tikzd} fence; an
 * AsciiDoc source writes it in a {@code [tikzd]} listing block. The source is
 * isolated to {@code fig-NN.tex}, rendered to {@code fig-NN.svg}, and the block is
 * replaced by a reference to the SVG. Module documentation instead embeds the SVG
 * directly, so the generated HTML stays a single file beside the authored Markdown.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class TikzPreprocessor {

    /** A markdown {@code ```tikzd} fence (the {@code tikzcd} and {@code tikcd} written forms are accepted too). */
    public static final Pattern MARKDOWN_BLOCK = Pattern.compile(
            "(?m)^```(?:tikzd|tikzcd|tikcd)(?:[ \\t]+([^\\r\\n]*))?[ \\t]*\\R(.*?)^```[ \\t]*$", Pattern.DOTALL);

    /** An AsciiDoc {@code [tikzd]} listing block (the {@code tikzcd} and {@code tikcd} written forms are accepted too). */
    public static final Pattern ADOC_BLOCK = Pattern.compile(
            "(?m)^\\[(?:tikzd|tikzcd|tikcd)(?:[ \\t,]+([^\\]]*))?][ \\t]*\\R----\\R(.*?)^----[ \\t]*$", Pattern.DOTALL);

    private static final String XML_DECLARATION = "\\A\\s*<\\?xml[^>]*\\?>\\s*";
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9._-]+");

    /** A rendering script override, mainly for tests that cannot run the TeX toolchain. */
    private static final String SCRIPT_PROPERTY = "mtron.tikz.renderer";

    /**
     * The rendered result: the document text with every block substituted, plus
     * the isolated {@code .tex} sources and their {@code .svg} renders.
     */
    public record Result(String text, List<Path> sources, List<Path> figures) {
        public Result {
            sources = List.copyOf(sources);
            figures = List.copyOf(figures);
        }
    }

    /**
     * An inline rendering: the markdown text with a stable comment marker where each
     * figure stood, and the HTML fragment that replaces each marker.
     */
    public record Inline(String text, Map<String, String> figures) {
        public Inline {
            figures = Map.copyOf(figures);
        }
    }

    /**
     * Renders the given {@code .tex} sidecars to sibling {@code .svg} files.
     */
    @FunctionalInterface
    interface Renderer {
        void render(List<Path> texFiles) throws IOException;
    }

    private TikzPreprocessor() {
    }

    /**
     * Process the markdown {@code ```tikzd} fences of a website document. The
     * sidecars live under {@code images/<document-stem>/} beside the output document,
     * and each fence becomes a markdown image link to its SVG.
     */
    public static Result processMarkdown(final String markdown, final Path outputMarkdown) throws IOException {
        return processMarkdown(markdown, outputMarkdown, TikzPreprocessor::renderWithScript);
    }

    static Result processMarkdown(final String markdown, final Path outputMarkdown, final Renderer renderer)
            throws IOException {
        final Path document = outputMarkdown.toAbsolutePath().normalize();
        final Path figureDir = document.getParent().resolve("images").resolve(stem(document));
        return replace(markdown, MARKDOWN_BLOCK, renderer, figureDir, (figure, n, attrs) -> {
            final String href = document.getParent().relativize(figure).toString().replace('\\', '/');
            final String width = attrs.get("width");
            if (width != null && !width.isBlank())
                return "<img src=\"" + DocsUtil.esc(href) + "\" alt=\"" + DocsUtil.esc(alt(attrs, n))
                        + "\" width=\"" + DocsUtil.esc(width) + "\">";
            return "![" + alt(attrs, n) + "](" + href + ")";
        });
    }

    private static String alt(final Map<String, String> attributes, final int number) {
        final String alt = attributes.get("alt");
        return alt == null || alt.isBlank() ? "figure " + number : alt;
    }

    /**
     * Process the AsciiDoc {@code [tikzd]} blocks of a page rendered to
     * {@code htmlDocument}. The sidecars live under {@code images/<page-stem>/} in
     * {@code websiteRoot}; each block becomes a passthrough figure whose image source
     * resolves from the final page to the SVG.
     */
    public static Result processAdoc(final String adoc, final Path htmlDocument, final Path websiteRoot)
            throws IOException {
        return processAdoc(adoc, htmlDocument, websiteRoot, TikzPreprocessor::renderWithScript);
    }

    static Result processAdoc(final String adoc, final Path htmlDocument, final Path websiteRoot,
                              final Renderer renderer) throws IOException {
        final Path document = htmlDocument.toAbsolutePath().normalize();
        final Path root = websiteRoot.toAbsolutePath().normalize();
        final Path figureDir = root.resolve("images").resolve(stemPath(root.relativize(document)));
        return replace(adoc, ADOC_BLOCK, renderer, figureDir, (figure, n, attrs) -> {
            final String src = document.getParent().relativize(figure).toString().replace('\\', '/');
            final String width = attrs.get("width");
            return "++++\n<figure class=\"tikz-figure\"><img src=\"" + DocsUtil.esc(src)
                    + "\" alt=\"" + DocsUtil.esc(alt(attrs, n)) + "\""
                    + (width == null || width.isBlank() ? "" : " width=\"" + DocsUtil.esc(width) + "\"")
                    + "></figure>\n++++";
        });
    }

    /**
     * Process the markdown {@code ```tikzd} fences of a module reference, whose SVG
     * is embedded directly in the generated HTML. The figures are rendered into
     * {@code workDir}; the returned map replaces each marker with a complete figure.
     */
    public static Inline processMarkdownInline(final String markdown, final Path workDir) throws IOException {
        return processMarkdownInline(markdown, workDir, TikzPreprocessor::renderWithScript);
    }

    static Inline processMarkdownInline(final String markdown, final Path workDir, final Renderer renderer)
            throws IOException {
        final Path figures = workDir.toAbsolutePath().normalize().resolve("figures");
        final Map<String, String> rendered = new LinkedHashMap<>();
        final Result result = replace(markdown, MARKDOWN_BLOCK, renderer, figures, (figure, n, attrs) -> {
            final String marker = "<!-- mtron-tikz:" + n + " -->";
            final String alt = attrs.get("alt");
            rendered.put(marker, "<figure class=\"tikz-figure\""
                    + (alt == null || alt.isBlank() ? "" : " role=\"img\" aria-label=\"" + DocsUtil.esc(alt) + "\"")
                    + ">" + inlineSvg(figure, n) + "</figure>");
            return marker;
        });
        return new Inline(result.text(), rendered);
    }

    private record Block(String body, String name, Map<String, String> attributes) {
    }

    private static Result replace(
            final String source, final Pattern pattern, final Renderer renderer, final Path figureDir,
            final Replacement replacement) throws IOException {
        final Matcher matcher = pattern.matcher(source);
        final List<Block> blocks = new ArrayList<>();
        final Set<String> names = new HashSet<>();
        int position = 0;
        while (matcher.find()) {
            position++;
            final Map<String, String> attributes = attributes(matcher.group(1));
            final String name = attributes.getOrDefault(
                    "fig", String.format(Locale.ROOT, "fig-%02d", position));
            if (!names.add(name))
                throw new IllegalArgumentException("duplicate tikz figure name '" + name + "'");
            blocks.add(new Block(matcher.group(2), name, attributes));
        }
        if (blocks.isEmpty()) return new Result(source, List.of(), List.of());

        Files.createDirectories(figureDir);
        final List<Path> texFiles = new ArrayList<>();
        final List<Path> svgFiles = new ArrayList<>();
        for (final Block block : blocks) {
            final Path tex = figureDir.resolve(block.name() + ".tex");
            final String body = block.body();
            Files.writeString(tex, body.endsWith("\n") ? body : body + "\n", StandardCharsets.UTF_8);
            texFiles.add(tex);
            svgFiles.add(figureDir.resolve(block.name() + ".svg"));
        }
        renderer.render(List.copyOf(texFiles));

        for (final Path svg : svgFiles)
            if (!Files.isRegularFile(svg))
                throw new IOException("render-tikz did not produce " + svg);

        matcher.reset(source);
        final StringBuilder out = new StringBuilder();
        int index = 0;
        while (matcher.find()) {
            final Block block = blocks.get(index);
            final String replacementText = replacement.apply(svgFiles.get(index), index + 1, block.attributes());
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacementText));
            index++;
        }
        matcher.appendTail(out);
        return new Result(out.toString(), texFiles, svgFiles);
    }

    private static Map<String, String> attributes(final String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        final Map<String, String> out = new LinkedHashMap<>();
        final String text = raw.strip();
        int i = 0;
        while (i < text.length()) {
            while (i < text.length() && (Character.isWhitespace(text.charAt(i)) || text.charAt(i) == ',')) i++;
            if (i >= text.length()) break;
            final int eq = text.indexOf('=', i);
            if (eq < 0)
                throw new IllegalArgumentException("tikz block attribute needs a value: '" + text.substring(i) + "'");
            final String key = text.substring(i, eq).strip();
            final String value;
            final int next;
            if (eq + 1 < text.length() && text.charAt(eq + 1) == '"') {
                final StringBuilder quoted = new StringBuilder();
                int close = eq + 2;
                boolean closed = false;
                while (close < text.length()) {
                    final char c = text.charAt(close);
                    if (c == '\\' && close + 1 < text.length()) {
                        quoted.append(text.charAt(close + 1));
                        close += 2;
                        continue;
                    }
                    if (c == '"') {
                        closed = true;
                        close++;
                        break;
                    }
                    quoted.append(c);
                    close++;
                }
                if (!closed)
                    throw new IllegalArgumentException("unterminated quoted value for '" + key + "'");
                value = quoted.toString();
                next = close;
            } else {
                int end = eq + 1;
                while (end < text.length() && !Character.isWhitespace(text.charAt(end))
                        && text.charAt(end) != ',') end++;
                value = text.substring(eq + 1, end);
                next = end;
            }
            switch (key) {
                case "fig" -> {
                    if (!NAME.matcher(value).matches())
                        throw new IllegalArgumentException("fig= needs a name of [A-Za-z0-9._-]+, got '" + value + "'");
                }
                case "alt", "width" -> {
                }
                default -> throw new IllegalArgumentException("unknown tikz block attribute '" + key + "'");
            }
            out.put(key, value);
            i = next;
        }
        return out;
    }

    // Inline SVGs share the page's ID namespace. The renderer restarts glyph and clip IDs for each figure.
    private static final Pattern SVG_FRAGMENT = Pattern.compile(
            "(\\s+id\\s*=\\s*[\"']|\\s+(?:xlink:)?href\\s*=\\s*[\"']#|url\\(\\s*[\"']?#)");

    private static String inlineSvg(final Path svg, final int position) throws IOException {
        final String content = Files.readString(svg, StandardCharsets.UTF_8).replaceFirst(XML_DECLARATION, "");
        return SVG_FRAGMENT.matcher(content).replaceAll("$1mtron-tikz-" + position + "-");
    }

    private static void renderWithScript(final List<Path> texFiles) throws IOException {
        final Path script = renderScript();
        final List<String> command = new ArrayList<>();
        command.add("python3");
        command.add(script.toString());
        command.add("--no-open");
        for (final Path tex : texFiles) command.add(tex.toString());
        final ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(script.getParent().getParent().toFile());
        builder.redirectErrorStream(true);
        final Process process = builder.start();
        final String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        final int status;
        try {
            status = process.waitFor();
        } catch (final InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while rendering TikZ figures", e);
        }
        if (status != 0)
            throw new IOException("render-tikz failed (exit " + status + "):\n" + output);
    }

    private static Path renderScript() throws IOException {
        final String override = System.getProperty(SCRIPT_PROPERTY);
        if (override != null && !override.isBlank()) {
            final Path script = Path.of(override).toAbsolutePath().normalize();
            if (Files.isRegularFile(script)) return script;
            throw new IOException(SCRIPT_PROPERTY + " names a missing script: " + script);
        }
        for (Path dir = Path.of("").toAbsolutePath().normalize(); dir != null; dir = dir.getParent()) {
            final Path script = dir.resolve("bin").resolve("render-tikz.py");
            if (Files.isRegularFile(script)) return script;
        }
        throw new IOException("bin/render-tikz.py not found from " + Path.of("").toAbsolutePath());
    }

    private static String stem(final Path document) {
        final String name = document.getFileName().toString();
        final int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static Path stemPath(final Path document) {
        final Path parent = document.getParent();
        final String stem = stem(document);
        return parent == null ? Path.of(stem) : parent.resolve(stem);
    }

    @FunctionalInterface
    private interface Replacement {
        String apply(Path figure, int number, Map<String, String> attributes) throws IOException;
    }
}
