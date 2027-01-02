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

import org.asciidoctor.Asciidoctor;
import org.asciidoctor.Options;
import org.asciidoctor.SafeMode;
import org.slf4j.event.Level;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CLI tool that processes AsciiDoc files containing mtron code blocks.
 * Replaces the Python {@code docs-code-parser.py} with in-process mtron evaluation
 * through the docs pass ({@link MtronPreprocessor}), which runs a statement as the console runs a line, and optionally
 * generates HTML via AsciiDoctorJ.
 *
 * <h3>Usage</h3>
 * <pre>
 * java studio.phaseshift.metatron.docs.AsciiDocRunner &lt;input&gt; [-o &lt;output&gt;] [-p &lt;prefix&gt;]
 *     [-b &lt;boot&gt;] [--html &lt;dir&gt;] [--published-tractatus &lt;file&gt;] [--copy_only &lt;true|false&gt;] [--verbose] [-t &lt;timeout&gt;]
 * </pre>
 *
 * <p>{@code --html <dir>} writes each page where the site build puts it: {@code index} and
 * {@code start} at the website root, the tractatus arrival ({@code tractatus.adoc}) at
 * {@code tractatus/index.html}, and a chapter listed in {@code published-tractatus.json} at
 * {@code tractatus/<name>.html}. A single-file run renders the same page, at the same path,
 * with the same chrome as the book build; an adoc the book renders no page for (a fragment, or
 * one the chapter list does not name) gets the standalone page {@code <dir>/<name>.html}.</p>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class AsciiDocRunner {

    private static final String VERSION = "0.1-SNAPSHOT";
    private static final GraphittyLogger LOG = Graphitty.log(AsciiDocRunner.class);

    public static void main(final String[] args) throws IOException {
        // ── Parse CLI arguments ──────────────────────────────────────────
        // Defaults so you can right-click → run in IntelliJ with no args.
        // Reads from docs/website/adoc/, writes to target/temp/ (matches Maven pipeline).
        String input = "docs/website/adoc";
        String output = "target/temp";
        String prefix = "docs/python/prefix.adoc";
        Path publishedTractatus = Path.of("docs/published-tractatus.json");
        String htmlDir = "docs/website";   // --html <dir> → generate tractatus.html there
        String boot = "boot/docs.mtron";   // --boot <file>  → boot file for ISA imports
        boolean verbose = true;
        boolean copyOnly = false;
        int timeout = 8;
        // --single-boot: boot the VM once for all files instead of once per file
        //   (or -Dmtron.singleBoot=true). Toggle to measure how much state bleeds
        //   between adoc files when the VM is reused instead of rebuilt per file.
        // --reverse: process files in reverse sorted order — an order-dependence
        //   probe for state bleed (or -Dmtron.reverse=true).
        boolean singleBoot = Boolean.parseBoolean(System.getProperty("mtron.singleBoot", "false"));
        boolean reverse = Boolean.parseBoolean(System.getProperty("mtron.reverse", "false"));
        Level level = verbose ? Level.INFO : Level.ERROR;

        int i = 0;
        while (i < args.length) {
            switch (args[i]) {
                case "-o", "--output" -> output = args[++i];
                case "-p", "--prefix" -> prefix = args[++i];
                case "--published-tractatus" -> publishedTractatus = Path.of(args[++i]);
                case "--html" -> htmlDir = args[++i];
                case "-b", "--boot" -> boot = args[++i];
                case "-d", "--verbose" -> verbose = true;
                case "-c", "--copy_only" -> copyOnly = "true".equals(args[++i]);
                case "-t", "--timeout" -> timeout = Integer.parseInt(args[++i]);
                case "--single-boot" -> singleBoot = true;
                case "--reverse" -> reverse = true;
                case "-v", "--version" -> {
                    LOG.info("Docs Runner v" + VERSION);
                    return;
                }
                default -> input = args[i];
            }
            i++;
        }
        LOG.info("\n[Docs Runner v" + VERSION + "]\n\targs: " + String.join(" ", args));
        // ── Load .env files ──────────────────────────────────────────────
        loadDotEnv(Path.of(System.getProperty("user.home"), ".metatron", "env"));
        loadDotEnv(Path.of(".asciidoc.env").toAbsolutePath());
        // Diagnostic: is OS env injection working?
        System.err.println("[env] OS_ENV size = " + OS_ENV.size());
        System.err.println("[env] ENV_VAR_CTOR = " + (ENV_VAR_CTOR != null ? "available" : "NULL"));
        // Dump loaded env (to stderr so it doesn't mix with doc output)
        System.err.println("[env] keys loaded:");
        System.getProperties().forEach((k, v) -> {
            final String key = k.toString().toUpperCase();
            if (key.contains("API_KEY") || key.contains("TOKEN") || key.contains("SECRET")
                    || key.contains("ENDPOINT") || key.contains("MODEL") || key.contains("ORG_ID"))
                System.err.printf("  %s = %s  (getenv: %s)%n", k, v,
                        System.getenv(k.toString()) != null ? "YES" : "NO");
        });
        System.err.println("[env] done");

        final Path inputPath = Path.of(input).toAbsolutePath().normalize();
        final Path outputPath = Path.of(output).toAbsolutePath().normalize();
        final Path htmlPath = htmlDir != null ? Path.of(htmlDir).toAbsolutePath().normalize() : null;

        // Guard: never overwrite source files in-place.
        if (inputPath.equals(outputPath)) {
            throw new IllegalArgumentException("ERROR: output directory must differ from input directory.\n"
                    + "  input:  " + inputPath + "\n"
                    + "  output: " + outputPath + "\n"
                    + "  Source .adoc files must never be overwritten.");
        }

        LOG.info(inputPath + " => " + outputPath);

        // ── Read prefix file ─────────────────────────────────────────────
        List<String> prefixLines = null;
        if (prefix != null) {
            final Path prefixPath = Path.of(prefix);
            if (Files.exists(prefixPath) && Files.isRegularFile(prefixPath)) {
                prefixLines = Files.readAllLines(prefixPath);
                if (verbose)
                    LOG.info("prefix file: " + prefix + " (" + prefixLines.size() + " lines)");
            }
        }

        // ── Collect .adoc files ──────────────────────────────────────────
        // single-file mode: <input> is one .adoc file → build only that file plus any
        // .adoc files it (transitively) includes. a directory → the full book build (as before).
        final boolean singleFile = Files.isRegularFile(inputPath)
                && inputPath.getFileName().toString().endsWith(".adoc");
        final Path adocBaseDir = singleFile ? inputPath.getParent() : inputPath;
        final List<Path> adocFiles = new ArrayList<>();
        if (singleFile) {
            adocFiles.addAll(collectAdocIncludes(adocBaseDir, inputPath));
            LOG.info("single-file mode: " + inputPath.getFileName()
                    + " + " + (adocFiles.size() - 1) + " transitive .adoc include(s)");
        } else {
            try (var stream = Files.list(inputPath)) {
                stream.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().endsWith(".adoc"))
                        .sorted()
                        .forEach(adocFiles::add);
            }
        }

        if (adocFiles.isEmpty()) {
            LOG.info("no .adoc files found in " + inputPath);
            return;
        }

        // ── Ensure output directory exists ───────────────────────────────
        Files.createDirectories(outputPath);
        if (htmlPath != null)
            Files.createDirectories(htmlPath);

        // ── Copy-only mode ───────────────────────────────────────────────
        if (copyOnly) {
            for (final Path file : adocFiles) {
                final Path outFile = outputPath.resolve(file.getFileName());
                if (verbose)
                    LOG.info("copying " + file.getFileName() + " -> " + outFile);
                Files.writeString(outFile, Files.readString(file));
            }
            if (verbose)
                LOG.info("done (copy only)");
            return;
        }

        if (reverse) Collections.reverse(adocFiles);
        LOG.info("processing " + adocFiles.size() + " adoc files (singleBoot=" + singleBoot + ", reverse=" + reverse + ")");

        ////////////////////////////////////////////////////////////////////////////////////
        ////////////////////////////////////////////////////////////////////////////////////
        ////////////////////////////////////////////////////////////////////////////////////

        if (singleBoot) DocsUtil.bootVM(boot);
        final long buildStart = System.nanoTime();
        for (final Path file : adocFiles) {
            // ── Bootstrap metatron VM ────────────────────────────────────────
            // Fresh VM per file by default; with --single-boot the VM was booted once above.
            if (!singleBoot) DocsUtil.bootVM(boot);
            // ── Copy adoc files and preprocess ──────────────────────

            LOG.info(Graphitty.sillyPrint("\n\nprocessing " + file.getFileName() + "...\n\n", true, true));
            final long t0 = System.nanoTime();
            final Path outFile = outputPath.resolve(file.getFileName());
            String content = Files.readString(file);
            content = Legend.injectAsciiDoc(content);   // inject legend + anchors
            content = new MtronPreprocessor(MtronPreprocessor.ADOC_HEADER, true).process(content);    // evaluate [mtron] blocks
            if (htmlPath != null)
                content = TikzPreprocessor.processAdoc(content, pagePath(stem(file), htmlPath), htmlPath).text();
            Files.writeString(outFile, content.stripTrailing());
            LOG.info("  processed " + file.getFileName() + " (" + DocsUtil.elapsedMs(t0) + "ms)");
            ThreadExecutor.instance().shutdownNow();
            //BootLoader.close();
        }
        LOG.info("processing complete — " + adocFiles.size() + " files, " + DocsUtil.elapsedMs(buildStart) + "ms (singleBoot="
                + singleBoot + ", reverse=" + reverse + ")");

        ////////////////////////////////////////////////////////////////////////////////////
        ////////////////////////////////////////////////////////////////////////////////////
        ////////////////////////////////////////////////////////////////////////////////////


        // ── Copy supporting files (images, etc.) ────
        // (header.html/footer.html are NOT copied for the include:: mechanism
        // anymore — SiteChrome reads them straight from docs/website/includes.)
        final Path includesDir = adocBaseDir.getParent().resolve("includes");
        final List<Path> supportDirs = new ArrayList<>();
        supportDirs.add(adocBaseDir);
        if (Files.isDirectory(includesDir)) supportDirs.add(includesDir);
        for (final Path dir : supportDirs) {
            try (var stream = Files.list(dir)) {
                stream.filter(f -> Files.isRegularFile(f) && !f.getFileName().toString().endsWith(".adoc"))
                        .forEach(f -> {
                            try {
                                Files.copy(f, outputPath.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                            } catch (IOException ignored) {
                            }
                        });
            }
        }

        // Single-file and full builds use the same list for the index and chapter paths.
        if (htmlPath != null) {
            final List<DocsUtil.TractatusSection> chapters = Files.isRegularFile(adocBaseDir.resolve("tractatus.adoc"))
                    ? DocsUtil.readPublishedTractatus(publishedTractatus, adocBaseDir) : List.of();
            try (final Asciidoctor asciidoctor = Asciidoctor.Factory.create()) {
                if (singleFile) {
                    final String stem = stem(inputPath);
                    final Path processed = outputPath.resolve(inputPath.getFileName());
                    if (CHROME_PAGES.contains(stem)) {
                        renderChromePage(asciidoctor, processed, htmlPath.resolve(stem + ".html"), outputPath, "");
                    } else if ("tractatus".equals(stem)) {
                        Files.createDirectories(htmlPath.resolve("tractatus"));
                        renderTractatusIndex(asciidoctor, outputPath, htmlPath, chapters);
                    } else if (chapters.stream().anyMatch(chapter -> chapter.slug().equals(stem))) {
                        Files.createDirectories(htmlPath.resolve("tractatus"));
                        renderSectionPage(asciidoctor, processed, tractatusPage(htmlPath, stem), outputPath);
                    } else {
                        // not a page of the book build: keep the standalone single-file page at the website root
                        LOG.info("[docs-runner] " + inputPath.getFileName() + " is not a book page (not "
                                + String.join("/", CHROME_PAGES) + ", tractatus, or a listed Tractatus chapter)"
                                + " — rendering the standalone page " + htmlPath.resolve(stem + ".html"));
                        renderChromePage(asciidoctor, processed, htmlPath.resolve(stem + ".html"), outputPath, "");
                    }
                } else {
                    for (final String page : CHROME_PAGES) {
                        renderChromePage(asciidoctor, outputPath.resolve(page + ".adoc"),
                                htmlPath.resolve(page + ".html"), outputPath, "");
                    }
                    renderTractatus(asciidoctor, outputPath, htmlPath, chapters);
                }
            }
        }

        LOG.info("done");
        BootLoader.close();
        System.exit(0);
    }

    /**
     * The standalone ("chrome") pages rendered in book mode at the website root:
     * {@code index} (homepage) and {@code start} (quick start). The tractatus is no
     * longer one super-page: {@link #renderTractatus} renders its table of contents plus
     * one page per section under {@code tractatus/}.
     */
    private static final List<String> CHROME_PAGES = List.of("index", "start");

    private static final Pattern TITLE_ATTR = Pattern.compile("^:title:\\s*(.+)$", Pattern.MULTILINE);

    /** The heading of a tractatus section (its own page title), e.g. {@code == Coefficients}. */
    private static final Pattern SECTION_HEADING = Pattern.compile("^={1,6}\\s+(.+?)\\s*$", Pattern.MULTILINE);

    /**
     * The attribute header prepended to a tractatus section before it is rendered as
     * its own page: the section .adoc files carry no header (they are fragments the
     * old single-page {@code tractatus.adoc} used to {@code include::}), so the same
     * header the arrival page declares is reproduced here. Keep in sync with the
     * header block in {@code docs/website/adoc/tractatus.adoc}.
     */
    private static final String SECTION_HEADER = """
            :revnumber: 0.1-alpha
            :imagesdir: ../images
            :favicon: ../favicon.ico
            :highlightjsdir: ../highlight
            :source-highlighter: highlight.js
            :highlightjs-languages: mtron,bash,json
            :highlightjs-theme: monokai
            :icons: font
            :icon-set: fas
            :stem: latexmath
            :sectnums!:
            :!toc:
            :linkcss!:
            :license-url: https://www.gnu.org/licenses/agpl-3.0.html
            :license-title: AGPLv3
            :lang: en
            :max-width: 100%
            :app-name: metatron
            :version-label: ring-oriented computing
            :docname: metatron documentation
            :L: latexmath
            :nofooter:
            :noheader:
            :!header-footer:
            :!example-caption:

            """;

    /**
     * Render one .adoc to a full page: the Asciidoctor body fragment (no header/
     * footer — the chrome comes from {@link SiteChrome}) wrapped with the shared
     * website header/footer at depth 0 (top-level). The page title is the
     * document's {@code :title:} attribute, falling back to the default.
     */
    private static void renderChromePage(final Asciidoctor asciidoctor, final Path sourceAdoc,
                                         final Path htmlOut, final Path baseDir, final String depth) throws IOException {
        if (!Files.exists(sourceAdoc)) {
            LOG.warn("[docs-runner] " + sourceAdoc.getFileName() + " not found — skipping HTML");
            return;
        }
        final String adoc = Files.readString(sourceAdoc);
        writePage(htmlOut, SiteChrome.header(depth, titleOf(adoc), "")
                + convert(asciidoctor, adoc, baseDir) + SiteChrome.footer(depth));
    }

    /** Insert escaped labels into the rendered HTML so descriptions are never interpreted as AsciiDoc. */
    private static void renderTractatusIndex(final Asciidoctor asciidoctor, final Path outputPath, final Path htmlPath,
                                             final List<DocsUtil.TractatusSection> chapters) throws IOException {
        final String adoc = Files.readString(outputPath.resolve("tractatus.adoc"));
        final StringBuilder rows = new StringBuilder();
        for (final DocsUtil.TractatusSection chapter : chapters) {
            final String label = "<span>" + DocsUtil.esc(chapter.desc()) + "</span><span class=\"chapter-key\">"
                    + DocsUtil.esc(chapter.title()) + "</span>";
            if (chapter.enabled())
                rows.append("<li><a class=\"chapter-link\" href=\"").append(chapter.slug()).append(".html\">")
                        .append(label).append("</a></li>\n");
            else
                rows.append("<li class=\"tractatus-draft\"><span aria-disabled=\"true\">").append(label)
                        .append("<span class=\"visually-hidden\"> (in progress)</span></span></li>\n");
        }
        final String body = convert(asciidoctor, adoc, outputPath).replace("<!-- TRACTATUS-CHAPTERS -->", rows.toString().stripTrailing());
        writePage(tractatusIndex(htmlPath), SiteChrome.header("..", titleOf(adoc), "") + body + SiteChrome.footer(".."));
    }

    /** Render the contents and the available chapters, including drafts for local review. */
    private static void renderTractatus(final Asciidoctor asciidoctor, final Path outputPath, final Path htmlPath,
                                        final List<DocsUtil.TractatusSection> chapters) throws IOException {
        final Path arrival = outputPath.resolve("tractatus.adoc");
        if (!Files.exists(arrival)) {
            LOG.warn("[docs-runner] tractatus.adoc not found — skipping the tractatus");
            return;
        }
        Files.createDirectories(htmlPath.resolve("tractatus"));
        renderTractatusIndex(asciidoctor, outputPath, htmlPath, chapters);
        for (final DocsUtil.TractatusSection section : chapters) {
            final String file = section.slug();
            final Path source = outputPath.resolve(file + ".adoc");
            if (!Files.exists(source)) {
                LOG.warn("[docs-runner] tractatus section missing: " + source.getFileName());
                continue;
            }
            renderSectionPage(asciidoctor, source, tractatusPage(htmlPath, file), outputPath);
        }
    }

    /** Render one tractatus section .adoc as its own page, at depth 1 ({@code ../}). */
    private static void renderSectionPage(final Asciidoctor asciidoctor, final Path source,
                                          final Path htmlOut, final Path baseDir) throws IOException {
        final String body = Files.readString(source);
        final String title = sectionTitle(body);
        writePage(htmlOut, SiteChrome.header("..", title,
                "<link href=\"../css/tractatus.css\" rel=\"stylesheet\">")
                + convert(asciidoctor, SECTION_HEADER + body, baseDir) + SiteChrome.footer(".."));
    }

    /** The file's stem: its name without the {@code .adoc} suffix. */
    private static String stem(final Path file) {
        final String name = file.getFileName().toString();
        return name.endsWith(".adoc") ? name.substring(0, name.length() - ".adoc".length()) : name;
    }

    /** The tractatus arrival page: {@code <html>/tractatus/index.html}. */
    private static Path tractatusIndex(final Path htmlPath) {
        return htmlPath.resolve("tractatus").resolve("index.html");
    }

    /** A tractatus section's page: {@code <html>/tractatus/<stem>.html}. */
    private static Path tractatusPage(final Path htmlPath, final String stem) {
        return htmlPath.resolve("tractatus").resolve(stem + ".html");
    }

    /**
     * Where the site build places the page for an adoc stem: {@code index} and {@code start} at
     * the website root, the tractatus arrival under {@code tractatus/}, every other page under
     * {@code tractatus/}. TikZ sidecars and single-file pages both use this path.
     */
    private static Path pagePath(final String stem, final Path htmlPath) {
        if (CHROME_PAGES.contains(stem)) return htmlPath.resolve(stem + ".html");
        if ("tractatus".equals(stem)) return tractatusIndex(htmlPath);
        return tractatusPage(htmlPath, stem);
    }

    /** A section's own page title, from its first heading (e.g. {@code == Coefficients}). */
    private static String sectionTitle(final String adoc) {
        final Matcher m = SECTION_HEADING.matcher(adoc);
        return m.find() ? m.group(1).strip() : "Tractatus";
    }

    /** Convert {@code adoc} to a body fragment with the shared Asciidoctor options. */
    private static String convert(final Asciidoctor asciidoctor, final String adoc, final Path baseDir) {
        return asciidoctor.convert(adoc, Options.builder()
                .safe(SafeMode.UNSAFE)
                .standalone(false)
                .toFile(false)
                .baseDir(baseDir.toFile())
                .build());
    }

    private static void writePage(final Path htmlOut, final String page) throws IOException {
        Files.writeString(htmlOut, page);
        LOG.info("[docs-runner] " + htmlOut.getFileName() + " -> " + htmlOut);
    }

    /**
     * The document title from its {@code :title:} attribute ({@code :title: Quick
     * Start — metatron}), or the default when absent.
     */
    private static String titleOf(final String adoc) {
        final Matcher m = TITLE_ATTR.matcher(adoc);
        return m.find() ? m.group(1).strip() : "PhaseShift Studio";
    }

    private static final Pattern ADOC_INCLUDE = Pattern.compile("include::\\s*([\\w./-]+\\.adoc)");

    /// In single-file mode, collect the target plus every (transitively) included .adoc file so
    /// `include::X.adoc[]` resolves when only that file is (re)built.
    private static Set<Path> collectAdocIncludes(final Path baseDir, final Path start) {
        final Set<Path> needed = new LinkedHashSet<>();
        final Deque<Path> pending = new ArrayDeque<>();
        needed.add(start);
        pending.add(start);
        while (!pending.isEmpty()) {
            final Path cur = pending.poll();
            final List<String> lines;
            try {
                lines = Files.readAllLines(cur);
            } catch (final IOException ignored) {
                continue;
            }
            for (final String line : lines) {
                final Matcher m = ADOC_INCLUDE.matcher(line);
                while (m.find()) {
                    final Path dep = baseDir.resolve(m.group(1)).normalize();
                    if (!dep.equals(cur) && Files.isRegularFile(dep) && needed.add(dep)) {
                        pending.add(dep);
                    }
                }
            }
        }
        return needed;
    }

    /**
     * Constructor for {@code ProcessEnvironment$Variable}, used to safely inject
     * env entries so {@code System.getenv()} iteration doesn't crash.
     */
    private static final Constructor<?> ENV_VAR_CTOR = findEnvVarCtor();
    /**
     * Mutable OS environment map (populated via reflection once).
     */
    @SuppressWarnings("unchecked")
    private static final Map<String, Object> OS_ENV = initEnvMap();

    private static Constructor<?> findEnvVarCtor() {
        try {
            final Class<?> c = Class.forName("java.lang.ProcessEnvironment$Variable");
            // Dump available constructors for diagnosis
            for (final Constructor<?> ctor : c.getDeclaredConstructors()) {
                ctor.setAccessible(true);
                final StringBuilder sig = new StringBuilder("  Variable(");
                for (final Class<?> p : ctor.getParameterTypes())
                    sig.append(p.getSimpleName()).append(", ");
                sig.append(")");
                System.err.println("[env] " + sig);
                // Accept any constructor that takes 2 or more params
                if (ctor.getParameterCount() >= 2) return ctor;
            }
        } catch (final Exception e) {
            System.err.println("[env] warning: cannot access ProcessEnvironment$Variable: " + e.getMessage());
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "java:S3011"})
    private static Map<String, Object> initEnvMap() {
        // Try ProcessEnvironment.theEnvironment (JDK 9+)
        try {
            final Class<?> pe = Class.forName("java.lang.ProcessEnvironment");
            final Field f = pe.getDeclaredField("theEnvironment");
            f.setAccessible(true);
            return (Map<String, Object>) f.get(null);
        } catch (final Exception ignored) {
        }
        // Fallback: unwrap UnmodifiableMap from System.getenv()
        try {
            final Map<String, String> env = System.getenv();
            for (final Field field : env.getClass().getDeclaredFields()) {
                if (Map.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return (Map<String, Object>) field.get(env);
                }
            }
        } catch (final Exception ignored) {
        }
        return Collections.emptyMap();
    }

    /**
     * Inject a KEY=value into the OS environment, wrapping the value properly.
     */
    private static void injectEnv(final String key, final String val) {
        System.setProperty(key, val);
        if (!OS_ENV.isEmpty() && ENV_VAR_CTOR != null) {
            try {
                final Object varObj;
                final int count = ENV_VAR_CTOR.getParameterCount();
                if (count == 2)
                    varObj = ENV_VAR_CTOR.newInstance(key, val);
                else if (count == 3)
                    varObj = ENV_VAR_CTOR.newInstance(key, val, key.hashCode());
                else
                    throw new IllegalArgumentException("unexpected Variable ctor param count: " + count);
                OS_ENV.put(key, varObj);
                // Also update case-insensitive env if available
                try {
                    final Class<?> pe = Class.forName("java.lang.ProcessEnvironment");
                    final Field ci = pe.getDeclaredField("theCaseInsensitiveEnvironment");
                    ci.setAccessible(true);
                    @SuppressWarnings("unchecked") final Map<String, Object> ciEnv = (Map<String, Object>) ci.get(null);
                    ciEnv.put(key, varObj);
                } catch (final Exception ignored) {
                }
            } catch (final Exception e) {
                System.err.println("[env] WARNING: cannot inject " + key + ": " + e.getMessage());
            }
        }
    }

    /**
     * Load KEY=value pairs from a dot-env file into both {@link System#getProperties}
     * and the OS environment (via reflection, so {@code /sys/env/KEY} resolves).
     * Lines starting with {@code #} are comments; blank lines are skipped.
     * Missing files are silently ignored.
     */
    private static void loadDotEnv(final Path path) {
        if (!Files.exists(path)) {
            System.err.println("[env] not found: " + path);
            return;
        }
        System.err.println("[env] loading: " + path);
        try {
            int count = 0;
            for (final String line : Files.readAllLines(path)) {
                final String trimmed = line.strip();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                final int eq = trimmed.indexOf('=');
                if (eq < 0) continue;
                final String key = trimmed.substring(0, eq).strip();
                final String val = trimmed.substring(eq + 1).strip();
                injectEnv(key, val);
                System.err.printf("[env]   %s = %s%n", key, mask(val));
                count++;
            }
            System.err.println("[env] " + count + " key(s) loaded from " + path.getFileName());
        } catch (final IOException e) {
            System.err.println("[env] error reading " + path + ": " + e.getMessage());
        }
    }

    /**
     * Mask an API key for display: show first 4 and last 4 chars.
     */
    private static String mask(final String s) {
        if (s == null) return "null";
        if (s.length() <= 8) return "***";
        return s.substring(0, 4) + "..." + s.substring(s.length() - 4);
    }
}
