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

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.algebra.Algebra;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.math.cat.catInstSet;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.SPACE_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Generates HTML documentation for metatron instruction sets by querying the
 * mtron VM directly (in-process) via the InstSet Java API.
 *
 * <h3>Usage</h3>
 * <pre>
 * java ...InstSetDocGenerator /m/mach -o docs/website/instset --website-template
 * java ...InstSetDocGenerator /m /m/mach /m/db/tble -o target/instsets
 * </pre>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class InstSetDocGenerator {

    private static final GraphittyLogger LOG = Graphitty.log(InstSetDocGenerator.class);
    /**
     * THE UI SERIALIZER, because every string on these pages is read by a person: it is the one
     * that renders the {@code ?rng<=dom(args)} shorthand a signature is written in, and
     * {@link ObjmtronUISerializer#prettyPrint()} is the instance for a file — nested and
     * indented, unclipped so a spec is never cut short, and with no color markup or pager,
     * which a page cannot resolve. The base {@link studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer}
     * is for DATA EXCHANGE (round-tripped text, raw query components), never for display; note
     * that {@code Obj.toString()} answers the data form.
     * <p>
     * ASSIGNED AFTER THE VM BOOTS ({@link #initSerializers()}), never in a field initializer: constructing the UI
     * serializer touches the mtron type system, whose {@code Obj.toString} answers through
     * {@code Obj.Helper.SERIALIZER} — a field that is still null while these classes are initializing, so an
     * eager initializer here fails the whole boot with an NPE from inside {@code objToString}.
     */
    private static ObjmtronUISerializer SER;
    private static TheoryDocGenerator theories;

    /**
     * The one place the page renderer's serializer is chosen — called by {@link #main} after {@code boot}.
     */
    static void initSerializers() {
        SER = ObjmtronUISerializer.prettyPrint();
    }

    private static final Path CSS_PATH = Path.of("docs/website/css/instset_doc.css");

    /**
     * THE HAND-WRITTEN SKILLS REFERENCES, one {@code <leaf>-instset-mtron.md} per documented set — the SOURCE
     * the markdown pass renders into the served {@code docs/website/skills} tree. The source is what the page
     * tests for (not the rendered {@code .html}): the instset pass runs BEFORE the markdown pass in the same
     * build. Relative to the project root, like {@link #CSS_PATH}, because the docs runners are launched there.
     */
    private static final Path SKILL_REFERENCES_PATH = Path.of("docs/skills/mtron/references");

    /**
     * Known instset VIDs, set before processing. Used by {@link #extractInstset(String)}.
     */
    private static Set<String> ALL_INSTSET_VIDS;

    /**
     * THE DOCUMENTED SETS — the scope every address question is answered in. {@link #main} sets it from the
     * command line; a test sets it directly so attribution can be exercised without a page build.
     */
    static void documented(final Collection<String> vids) {
        ALL_INSTSET_VIDS = new LinkedHashSet<>(vids);
    }

    // ========================================================================
    // Lightweight instset metadata (replaces InstSetInfo model record)
    // ========================================================================

    private record Meta(String vid, String name, String desc, String parent,
                        List<String> children, String full) {
    }

    /**
     * ONE PAGE'S MATERIAL, read before anything is rendered — the two passes exist because a page cannot be
     * complete on its own: the contracts a set declared at ANOTHER set's address live in that set's table,
     * so the attribution index has to be built from every page before the first one is written.
     *
     * @param insts       the insts whose ADDRESS this set holds (its own table, filtered to its jurisdiction)
     * @param declared    every contract this set DECLARED (its own rec {@code inst} list), own and elsewhere
     * @param contributed the declared subset whose address belongs to some other instruction set
     */
    private record Page(Meta meta, Set<Type> types, Set<Inst> insts, Set<Inst> rewrites,
                        List<SpaceEntry> spaces, Set<Obj> consts, List<Inst> declared,
                        List<Inst> contributed) {
    }

    // ========================================================================
    // MAIN
    // ========================================================================

    public static void main(final String[] args) throws IOException {
        String outputDir = "docs/website/instset";
        String bootFile = "boot/docs.mtron";
        String host = null;
        boolean websiteTemplate = true;
        boolean verbose = true;
        int buildNumber = 0;
        String relativeDepth = "..";
        // Positional args define the instset vid set — e.g. `InstSetDocGenerator /m/math`
        // builds just math. No positional args -> build the full default set (a "build all").
        final Set<String> instsetVids = new LinkedHashSet<>();
        boolean anyVid = false;

        int i = 0;
        while (i < args.length) {
            switch (args[i]) {
                case "-o", "--output" -> outputDir = args[++i];
                case "-b", "--boot" -> bootFile = args[++i];
                case "--host" -> host = args[++i];
                case "--website-template" -> websiteTemplate = true;
                case "--no-website-template" -> websiteTemplate = false;
                case "--relative-depth" -> relativeDepth = args[++i];
                case "--build" -> buildNumber = Integer.parseInt(args[++i]);
                case "-v", "--verbose" -> verbose = true;
                case "-q", "--quiet" -> verbose = false;
                default -> {
                    if (!args[i].startsWith("-")) {
                        instsetVids.add(args[i]);
                        anyVid = true;
                    }
                }
            }
            i++;
        }

        if (!anyVid) {
            instsetVids.addAll(List.of(
                    "/m", "/m/sys", "/m/dev/dckr", "/m/mach", "/m/math", "/m/math/cat", "/m/web", "/m/iot",
                    "/m/ai/llm", "/m/db/tble", "/m/db/dcmnt", "/m/db/grph",
                    "/m/db/vec"
            ));
        }

        if (instsetVids.isEmpty()) {
            LOG.info("Usage: InstSetDocGenerator <vid>... [-o <dir>] [--website-template] [--verbose]");
            LOG.info("Example: InstSetDocGenerator /m/mach -o docs/website/instset --website-template");
            System.exit(1);
        }

        documented(instsetVids);

        final Path outputPath = Path.of(outputDir).toAbsolutePath().normalize();
        Files.createDirectories(outputPath);

        LOG.info("booting metatron VM ...");
        boot(bootFile);

        SER = ObjmtronUISerializer.prettyPrint();
        final String depth = relativeDepth;
        int status = 1;
        try {
            /** inst tid => the instruction set that DECLARED it (not the one whose address holds it). */
            final Map<String, String> declaring = new LinkedHashMap<>();
            final List<Page> pages = new ArrayList<>();
            final Set<String> built = new LinkedHashSet<>(instsetVids);

            // THE SCOPE, MOUNTED FIRST — every requested set is imported before ANY page is read. A page
            // must not depend on the order its siblings were named in: a contribution is written into its
            // address owner's table only once its DECLARING set is imported, and /m is named first, so with
            // the import inside the read loop geo's as/has contracts were absent from /m's tables when /m
            // was read — and geo's own page never lists them either (their address is /m's). Published nowhere.
            for (final String vid : instsetVids) {
                if (vid.equals("/m")) continue;
                try {
                    InstSet.importInstSet(f(vid));
                } catch (final Throwable e) {
                    LOG.info("Failed to import " + vid + ": " + e.getMessage());
                }
            }

            // PASS ONE — read every page, collecting the declaration index as we go.
            for (final String vid : instsetVids) {
                try {
                    LOG.info("fetching: " + vid);
                    final Page page = readPage(vid);
                    pages.add(page);
                    // FIRST DECLARATION WINS: a contract declared by two sets is attributed to the one read
                    // first (the caller's vid order) — the nearest-vocabulary rule the VM uses elsewhere.
                    for (final Inst inst : page.declared())
                        declaring.putIfAbsent(inst.tid().toString(), vid);
                } catch (final Throwable e) {
                    LOG.info("Failed to process " + vid + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }

            // Only a website build owns the sibling theory directory. A stand-alone export
            // keeps its local type anchors and never writes outside its output directory.
            if (websiteTemplate && outputPath.equals(Path.of("docs/website/instset").toAbsolutePath()) && built.contains("/m")) {
                theories = new TheoryDocGenerator(pages.stream().flatMap(page -> page.types().stream()).toList(), built);
                theories.write(outputPath.resolveSibling("theory"), depth);
            }

            // PASS TWO — render. Every page now sees the COMPLETE declaration index, so an address page can
            // label a contract with its author and a declaring page can list what it provided elsewhere.
            for (final Page page : pages) {
                try {
                    final String html = generateHtml(page, declaring, built, websiteTemplate, depth, buildNumber);
                    final String filename = vidToFilename(page.meta().vid());
                    Files.writeString(outputPath.resolve(filename), html);
                    LOG.info("  -> " + outputPath.resolve(filename));
                } catch (final Throwable e) {
                    LOG.info("Failed to render " + page.meta().vid() + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }

            if (pages.size() > 1) {
                final String indexHtml = generateIndexHtml(pages, websiteTemplate, depth);
                Files.writeString(outputPath.resolve("index.html"), indexHtml);
                LOG.info("  -> " + outputPath.resolve("index.html"));
            }

            LOG.info("Done. " + pages.size() + " instset(s) generated.");
            status = 0;
        } catch (final Exception e) {
            LOG.error(e, "reference generation failed");
        } finally {
            BootLoader.close();
            System.exit(status);
        }
    }

    private static void boot(final String bootFile) {
        DocsUtil.bootVM(bootFile);
        // the category lift — as(object::T) / as(morphism::T) — lives in catInstSet;
        // import it up front so every type/inst rendered below can be lifted.
        InstSet.importInstSet(f("/m/math/cat"));
        // Re-register mInstSet types that were created as static fields
        // before the Router was initialized (ServiceLoader triggers early
        // class loading at BootLoader.load).  Without this, parentType() ->
        // T(fURI) creates bare types without predicates, breaking the
        // refinement chain display.
        Machine.current().memory().write(SPACE_TYPE.vid(), SPACE_TYPE);
    }

    // ========================================================================
    // DATA EXTRACTION
    // ========================================================================

    private static Meta extractMeta(final InstSet is, final String vid) {
        final String name = vid.substring(vid.lastIndexOf('/') + 1);
        String desc = fieldStr(is, "desc");
        if (desc == null || desc.isEmpty()) {
            // the set's own doc is attached via docWrap(this, ...) — read it off the set's ?docq
            final Rec isDoc = fetchDoc(f(vid));
            final String docDesc = isDoc == null ? null : fieldStr(isDoc, "desc");
            if (docDesc != null && !docDesc.isEmpty() && !"null".equals(docDesc))
                desc = docDesc;
        }
        final String full = SER.write(is);

        // Parent / children from space metadata
        String parent = null;
        final List<String> children = new ArrayList<>();
        final Obj spaceMeta = is.at("space");
        if (spaceMeta instanceof Rec spaceRec) {
            final Obj superRaw = spaceRec.at("super");
            if (superRaw instanceof Rec r) {
                String p = fieldStr(r, "pattern");
                if (p != null) {
                    p = p.replaceAll("/[#*]$", "");
                    if (!p.isEmpty()) parent = p;
                }
            } else if (superRaw != null && !superRaw.isNoObj()) {
                final String ref = resolveSpaceRef(SER.write(superRaw));
                if (!ref.isEmpty()) parent = ref;
            }

            final Obj sub = spaceRec.at("sub");
            if (sub instanceof Lst lst) {
                for (final Obj s : lst.jvm())
                    children.add(resolveSpaceRef(SER.write(s)));
            } else if (sub != null && !sub.isNoObj()) {
                children.add(resolveSpaceRef(SER.write(sub)));
            }
        }

        return new Meta(vid, name, desc, parent, children, full);
    }

    /**
     * A child space entry: URI, name, and its type object.
     */
    private record SpaceEntry(String vid, String name, Obj obj, String typeSpec) {
    }

    private static List<SpaceEntry> fetchSpaces(final InstSet is, final String instsetVid) {
        final List<SpaceEntry> spaces = new ArrayList<>();
        try {
            final Obj result = is.read(f("space/+"));
            if (result instanceof Lst lst) {
                for (final Obj item : lst.jvm()) {
                    final String uri = item instanceof Str s ? s.jvm() : SER.write(item);
                    final String name = DocsUtil.leafName(uri);
                    final Obj typeObj = Machine.read(f(uri));
                    spaces.add(new SpaceEntry(uri, name, typeObj, SER.write(typeObj)));
                }
            }
        } catch (final Exception e) {
            LOG.info("_fetchSpaces(" + instsetVid + "): " + e.getMessage());
        }
        return spaces;
    }

    // ── Documentation ──────────────────────────────────────────────────

    /**
     * Fetch the doc Rec for an object via {@code uri.addQ("docq")}.
     */
    static Rec fetchDoc(final fURI uri) {
        if (uri == null) return null;
        try {
            final Obj docObj = Machine.read(uri.addQ("docq"));
            if (docObj == null || docObj.isNoObj() || !(docObj instanceof Rec r)) return null;
            final String desc = fieldStr(r, "desc");
            if (desc == null || desc.isEmpty() || "no documentation available".equals(desc))
                return null;
            return r;
        } catch (final Exception e) {
            return null;
        }
    }

    /**
     * Fetch doc via the object's vid (works for types and consts).
     */
    private static Rec fetchDocByVid(final Obj obj) {
        return obj == null || obj.vid() == null ? null : fetchDoc(obj.vid());
    }

    /**
     * Fetch doc via the object's tid (works for insts and rewrites).
     */
    private static Rec fetchDocByTid(final Obj obj) {
        return obj == null || obj.tid() == null ? null : fetchDoc(obj.tid());
    }

    /**
     * THE DOC FOR THIS VERY CONTRACT — an instruction's {@code ?docq} answers by base path and then admits
     * on the dom/rng PATH, so an overloaded operation legitimately returns several docs (one of them a
     * sibling's, admitted because its dom refines the query's). A doc page must not show a sibling's prose,
     * so the doc whose {@code obj} field IS this inst wins; a single unambiguous doc is the fallback, and an
     * ambiguous answer is no doc at all (the row is still listed — better silent than wrong).
     * <p>
     * This matters more since {@code MInst.ARGS_IN_TID}: two contracts that differ only in their argument
     * types now coexist at the same base path, and the doc lookup compares dom/rng alone.
     */
    private static Rec fetchInstDoc(final Inst inst) {
        if (inst == null || inst.tid() == null) return null;
        final String tid = inst.tid().toString();
        Rec sole = null;
        int found = 0;
        for (final Obj candidate : Machine.read(inst.tid().addQ("docq")).stream().toList()) {
            if (!(candidate instanceof Rec doc)) continue;
            final String desc = fieldStr(doc, "desc");
            if (desc == null || desc.isEmpty() || "no documentation available".equals(desc)) continue;
            final Obj described = doc.at("obj");
            if (described != null && described.isInst() && tid.equals(described.tid().toString()))
                return doc;
            sole = doc;
            found++;
        }
        return found == 1 ? sole : null;
    }

    /**
     * WHAT AN INSTRUCTION SET DECLARED — its own {@code inst} rec list, unioned with its table.
     * <p>
     * The rec list is the AUTHOR's record and the table is the ADDRESS's, and they differ exactly where this
     * generator used to go wrong: memory routes a write to the most specific instruction set, so a set that
     * declares a contract at another set's address has it placed in THAT set's table (and its docs written
     * into that set's doc space) while the declaration stays in the declaring set's list. Reading the
     * address alone therefore loses the author.
     * <p>
     * Read through {@code jvm()}, never {@code at()}: a union level's {@code at()} traversals the enclosing
     * machine, which would answer the parent's declarations as this level's.
     */
    public static List<Inst> declaredInsts(final InstSet is) {
        final Map<String, Inst> rows = new LinkedHashMap<>();
        final Obj declared = is.jvm().get(uri(INST));
        if (declared != null && !declared.isNoObj() && declared.isLst())
            for (final Obj row : declared.lstValue())
                if (row.isInst())
                    rows.putIfAbsent(row.tid().toString(), row.as());
        // THE REC LIST IS THE AUTHOR'S RECORD AND IT IS COMPLETE where it exists, so the table is NOT unioned
        // in: a set's table also holds contracts OTHER sets declared at its addresses, and adding those would
        // make the address's owner claim its contributors' work. Only a set that keeps no declaration list
        // (it reports its insts from a static set) falls back to the table.
        if (rows.isEmpty())
            is.insts().forEach(inst -> rows.putIfAbsent(inst.tid().toString(), inst));
        return new ArrayList<>(rows.values());
    }

    /**
     * READ ONE PAGE — its metadata and the four kinds, separated into what this set HOLDS (address) and
     * what it DECLARED (author).
     */
    private static Page readPage(final String vid) {
        final InstSet is = (InstSet) Machine.read(f(vid));
        LOG.info("  read " + vid + " type=" + is.getClass().getSimpleName() + " noObj=" + is.isNoObj());
        final Meta meta = extractMeta(is, vid);

        // Types, insts, rewrites, consts come directly from the instset's own tables.  However,
        // checkPattern permits child-instset items when patterns overlap (e.g. /m/* matches
        // /m/db/tble/rrow).  Filter to only items whose most-specific matching instset prefix is the
        // current one.
        final fURI spacePattern = f(vid + "/space/#");
        final Set<Type> types = is.types().stream()
                .filter(t -> t.vid() != null && owns(t.vid().toString(), vid, ALL_INSTSET_VIDS))
                .filter(t -> !t.vid().test(spacePattern))
                .collect(Collectors.toSet());
        final Set<Inst> insts = is.insts().stream()
                .filter(inst -> owns(inst.tid().toString(), vid, ALL_INSTSET_VIDS))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        final Set<Inst> rewrites = is.rewrites().stream()
                .filter(rw -> owns(rw.tid().toString(), vid, ALL_INSTSET_VIDS))
                .collect(Collectors.toSet());
        final Set<Obj> consts = is.consts().stream()
                .filter(c -> c.vid() != null && owns(c.vid().toString(), vid, ALL_INSTSET_VIDS))
                .collect(Collectors.toSet());
        // Spaces are types whose VID matches /{instSet}/space/#
        final List<SpaceEntry> spaces = is.types().stream()
                .filter(t -> t.vid() != null && owns(t.vid().toString(), vid, ALL_INSTSET_VIDS))
                .filter(t -> t.vid().test(spacePattern))
                .map(s -> new SpaceEntry(s.vid().toString(), s.vid().name(), s, SER.write(s)))
                .toList();
        consts.removeIf(c -> c.vid().equals(f(vid)));

        // Move consts whose VIDs map to Type objects into types
        final List<Obj> constsToMove = new ArrayList<>();
        for (final Obj c : consts) {
            try {
                final Obj resolved = Machine.read(c.vid());
                if (resolved != null && !resolved.isNoObj() && resolved.isType()) {
                    types.add(resolved.asType());
                    constsToMove.add(c);
                }
            } catch (final Exception ignored) {
            }
        }
        consts.removeAll(constsToMove);

        // THE AUTHOR'S LIST — the contracts declared here, whether they were written to this address or another's.
        final List<Inst> declared = declaredInsts(is).stream()
                .filter(inst -> inst.tid() != null)
                .sorted(Comparator.comparing(inst -> inst.tid().toString()))
                .toList();
        final List<Inst> contributed = declared.stream()
                .filter(inst -> !owns(inst.tid().toString(), vid, ALL_INSTSET_VIDS))
                .toList();

        LOG.info("  " + vid + ": " + types.size() + " types, " + insts.size() + " insts, "
                         + rewrites.size() + " rewrites, " + spaces.size() + " spaces, " + consts.size() + " consts, "
                         + declared.size() + " declared (" + contributed.size() + " elsewhere)");
        if (vid.equals("/m")) {
            LOG.info("  /m types: " + types.stream().map(t -> String.valueOf(t.vid())).collect(Collectors.joining(", ")));
            LOG.info("  /m spaces: " + spaces.stream().map(s -> s.vid()).collect(Collectors.joining(", ")));
        }
        return new Page(meta, types, insts, rewrites, spaces, consts, declared, contributed);
    }

    // ========================================================================
    // HTML GENERATION
    // ========================================================================

    private static String generateHtml(final Page page,
                                       final Map<String, String> declaring, final Set<String> built,
                                       final boolean websiteTemplate, final String depth,
                                       final int buildNumber) {
        if (websiteTemplate) {
            final String header = SiteChrome.header(depth, DocsUtil.esc(page.meta().name()) + " - metatron Instruction Set",
                                                    "    <link rel=\"stylesheet\" href=\"" + depth + "/css/instset_doc.css\">");
            final String footer = SiteChrome.footer(depth);
            if (!header.isEmpty() && !footer.isEmpty()) {
                return header + bodyContent(page, declaring, built, buildNumber, depth) + footer;
            }
        }
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>%s - metatron instruction set reference</title>
                    <link rel="stylesheet" href="%s/css/metatron.css">
                    <link rel="stylesheet" href="%s/css/instset_doc.css">
                </head>
                <body>
                    <div class="container">
                        %s
                    </div>
                    <script src="%s/highlight/highlight.min.js"></script>
                    <script src="%s/highlight/languages/mtron.min.js"></script>
                    <script>hljs.highlightAll();</script>
                </body>
                </html>
                """.formatted(DocsUtil.esc(page.meta().name()), depth, depth,
                              bodyContent(page, declaring, built, buildNumber, depth), depth, depth);
    }

    private static String bodyContent(final Page page,
                                      final Map<String, String> declaring, final Set<String> built,
                                      final int buildNumber, final String depth) {
        final String instsetVid = page.meta().vid();
        final StringBuilder sb = new StringBuilder();
        sb.append(sectionHeader(page, built, depth));
        sb.append(sectionNav(page));
        sb.append(sectionRaw(page.meta()));
        sb.append(sectionToc(page));
        sb.append(sectionConsts(instsetVid, page.consts()));
        sb.append(sectionTypes(instsetVid, page.types(), built));
        sb.append(sectionSpaces(page.spaces(), instsetVid));
        sb.append(sectionInsts(instsetVid, page.insts(), declaring, built));
        sb.append(sectionContributed(instsetVid, page.contributed(), declaring, built));
        sb.append(sectionRewrites(instsetVid, page.rewrites()));
        sb.append(sectionFooter());
        sb.append(sectionScript());
        return sb.toString();
    }

    // ── Section: Masthead ─────────────────────────────────────────────

    /**
     * THE PAGE'S MASTHEAD — identity on the left, facts on the right. The old header centred a glowing title, an
     * uppercase eyebrow and the format chips on one axis, which read as a document cover; a reference page wants
     * its name, its size and its provenance readable at a glance, with content starting above the fold. Every
     * number here is the page's own (nothing is counted by hand).
     */
    private static String sectionHeader(final Page page, final Set<String> built, final String depth) {
        final Meta meta = page.meta();
        final String parentPath = meta.vid().substring(0, meta.vid().lastIndexOf('/'));
        final String descText = meta.desc() != null && !meta.desc().isEmpty() && !"null".equals(meta.desc())
                ? meta.desc().replace("\n", " ").strip() : "";
        final String descHtml = descText.isEmpty() ? ""
                : "<p class=\"instset-desc\">" + DocsUtil.esc(descText) + "</p>";
        return """
                <header class="instset-masthead container-xxl">
                    <div class="instset-masthead-id">
                        %1$s
                        <h1 class="instset-title"><span class="instset-title-slash">%2$s/</span>%3$s</h1>
                        %4$s
                    </div>
                    <div class="instset-masthead-meta">
                        <div class="instset-stats">%5$s</div>
                        <div class="instset-meta-foot">
                            %6$s
                            <span class="instset-built">built %7$s</span>
                        </div>
                    </div>
                </header>""".formatted(
                breadcrumb(meta.vid(), built, depth), DocsUtil.esc(parentPath), DocsUtil.esc(meta.name()),
                descHtml, statTiles(page), skillDocLinks(meta.vid(), depth), DocsUtil.esc(lastBuilt()));
    }

    /**
     * THE PATH TO THIS SET — {@code instruction sets: / m / sys}. Every ancestor that has a page of
     * its own is a link (the {@code built} set is the page build's own list, so a folder with no page,
     * e.g. {@code /m/db}, is plain text); the leaf is the page the reader is already on and is never a
     * link.
     */
    static String breadcrumb(final String instsetVid, final Set<String> built, final String depth) {
        final String pre = depth == null || depth.isEmpty() ? "" : depth + "/";
        final StringBuilder sb = new StringBuilder("<nav class=\"instset-breadcrumb\" aria-label=\"breadcrumb\">")
                .append("<a href=\"").append(DocsUtil.esc(pre)).append("instset/index.html\">instruction sets</a>")
                .append("<span class=\"instset-breadcrumb-sep instset-breadcrumb-colon\">:</span>");
        final String[] segments = instsetVid.replaceFirst("^/", "").split("/");
        final StringBuilder path = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            path.append('/').append(segments[i]);
            sb.append("<span class=\"instset-breadcrumb-sep\">/</span>");
            final String label = DocsUtil.esc(segments[i]);
            if (i < segments.length - 1 && built.contains(path.toString())) {
                sb.append("<a href=\"")
                        .append(DocsUtil.esc(pre + "instset/" + vidToFilename(path.toString())))
                        .append("\">").append(label).append("</a>");
            } else {
                sb.append("<span>").append(label).append("</span>");
            }
        }
        return sb.append("</nav>").toString();
    }

    /**
     * THE SET'S OWN REC — the serialized {@code instset} object, kept as a collapsible payload below the
     * masthead: provenance for the curious, not the first thing a reader needs.
     */
    private static String sectionRaw(final Meta meta) {
        final String parentPath = meta.vid().substring(0, meta.vid().lastIndexOf('/'));
        return """
                <div class="container-xxl">
                    <div class="instset-accordion-wrapper">
                        <div class="accordion accordion-flush" id="accordionInstSet">
                            <div class="accordion-item">
                                <h2 class="accordion-header" id="headingOne">
                                    <button class="accordion-button collapsed" type="button"
                                        data-bs-toggle="collapse" data-bs-target="#flush-collapseOne"
                                        aria-expanded="false" aria-controls="flush-collapseOne">
                                        <i class="bi bi-code-slash me-2"></i>%1$s/%2$s instset obj
                                    </button>
                                </h2>
                                <div id="flush-collapseOne" class="accordion-collapse collapse"
                                    aria-labelledby="flush-headingOne" data-bs-parent="#accordionInstSet">
                                    <div class="accordion-body">
                                        <pre><code class="hljs language-mtron">%3$s</code></pre>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>""".formatted(DocsUtil.esc(parentPath), DocsUtil.esc(meta.name()), DocsUtil.esc(meta.full()));
    }

    /**
     * THE MASTHEAD'S STAT TILES — only what this page actually holds; a zero is noise. Package-private so the
     * omission rule can be asserted without building a page.
     */
    static String statTiles(final Page page) {
        return statTiles(page.consts().size(), page.types().size(), page.spaces().size(),
                         page.insts().size(), page.rewrites().size(), page.contributed().size());
    }

    static String statTiles(final int consts, final int types, final int spaces, final int insts,
                            final int rewrites, final int contributed) {
        final StringBuilder sb = new StringBuilder();
        statTile(sb, types, "types");
        statTile(sb, insts, "insts");
        statTile(sb, spaces, "spaces");
        statTile(sb, consts, "consts");
        statTile(sb, rewrites, "rewrites");
        statTile(sb, contributed, "defined elsewhere");
        return sb.toString();
    }

    private static void statTile(final StringBuilder sb, final int count, final String label) {
        if (count <= 0) return;
        sb.append("<div class=\"instset-stat\"><span class=\"instset-stat-n\">").append(count)
                .append("</span><span class=\"instset-stat-l\">").append(label).append("</span></div>");
    }

    /**
     * THE TWO SKILLS RENDITIONS OF THIS SET — the processed markdown the site serves and the HTML the markdown
     * pass renders beside it — as the same {@code .article-format} chips the header's dropdowns use, in the
     * masthead's meta column.
     *
     * <p>Empty when the set has no skills document: not every set has one ({@code dcmnt}, {@code grph},
     * {@code vec} and {@code iot} do not), and a chip pointing at a page that was never written is worse than
     * no chip at all.
     */
    static String skillDocLinks(final String instsetVid, final String depth) {
        final String docName = DocsUtil.leafName(instsetVid) + "-instset-mtron";
        if (!Files.isRegularFile(SKILL_REFERENCES_PATH.resolve(docName + ".md")))
            return "";
        final String pre = depth == null || depth.isEmpty() ? "" : depth + "/";
        final String href = DocsUtil.esc(pre + "skills/mtron/references/" + docName);
        return "<div class=\"instset-formats\">"
                + "<span class=\"instset-formats-label\">skill:</span>"
                + "<a class=\"article-format\" href=\"" + href + ".html\">html</a>"
                + "<a class=\"article-format\" href=\"" + href + ".md\">md</a>"
                + "</div>";
    }

    // ── Section: Sticky section bar ────────────────────────────────────

    /**
     * THE STICKY SECTION BAR — the sections this page actually has, one link each. It stays under the site
     * navbar (see {@link #sectionScript()}) and marks the current section as the reader scrolls; the counts stay
     * in the masthead, where they are read once, not repeated on every scroll.
     */
    private static String sectionNav(final Page page) {
        return """
                <div class="instset-subnav" id="instset-subnav">
                    <div class="container-xxl">
                        <nav class="instset-subnav-inner" aria-label="sections">%s</nav>
                    </div>
                </div>""".formatted(subnavLinks(page.consts().size(), page.types().size(),
                                                page.spaces().size(), page.insts().size(), page.contributed().size(), page.rewrites().size()));
    }

    static String subnavLinks(final int consts, final int types, final int spaces, final int insts,
                              final int contributed, final int rewrites) {
        final StringBuilder sb = new StringBuilder();
        subnavLink(sb, "consts", "consts", consts);
        subnavLink(sb, "types", "types", types);
        subnavLink(sb, "spaces", "spaces", spaces);
        subnavLink(sb, "instructions", "insts", insts);
        subnavLink(sb, "defined", "external definition", contributed);
        subnavLink(sb, "rewrites", "rewrites", rewrites);
        return sb.toString();
    }

    private static void subnavLink(final StringBuilder sb, final String anchor, final String label, final int count) {
        if (count <= 0) return;
        sb.append("<a class=\"instset-subnav-link\" href=\"#").append(anchor)
                .append("\" data-target=\"").append(anchor).append("\">").append(label).append("</a>");
    }

    // ── Section: Table of Contents ─────────────────────────────────────

    private static String sectionToc(final Page page) {
        final String instsetVid = page.meta().vid();
        final String instsetName = page.meta().name();
        final Set<Type> types = page.types();
        final Set<Inst> insts = page.insts();
        final Set<Inst> rewrites = page.rewrites();
        final List<SpaceEntry> spaces = page.spaces();
        final Set<Obj> consts = page.consts();
        final StringBuilder cols = new StringBuilder();

        // Constants
        tocFlatGroup(cols, "constants", "bg-secondary", "C",
                     consts.stream()
                             .filter(c -> c.vid() != null)
                             .map(c -> tocPill(vidToAnchor(c.vid().toString()), c.vid().name(), "bg-secondary", "C"))
                             .sorted()
                             .collect(Collectors.joining()));

        // Types (grouped by branch)
        cols.append(tocTypesSection(instsetVid, instsetName, types));

        // Spaces
        tocFlatGroup(cols, "spaces", "bg-info text-dark", "S",
                     spaces.stream().sorted((a, b) -> a.name().compareTo(b.name()))
                             .map(s -> tocPill(vidToAnchor(s.vid()), s.name(), "bg-info text-dark", "S"))
                             .collect(Collectors.joining()));

        // Instructions — ONE PILL PER OPERATION, anchored at its base path (never at a variant's full tid:
        // that carries the variant that happened to be first, dom/rng/args query included, and is neither
        // stable across runs nor a usable link target for another page).
        tocFlatGroup(cols, "insts", "bg-success", "I",
                     insts.stream()
                             .filter(inst -> inst.tid() != null)
                             .collect(Collectors.toMap(
                                     inst -> inst.tid().name(),
                                     inst -> vidToAnchor(inst.tid().basePath().toString()),
                                     (a, b) -> a,
                                     LinkedHashMap::new))
                             .entrySet().stream()
                             .sorted(Map.Entry.comparingByKey())
                             .map(e -> tocPill(e.getValue(), e.getKey(), "bg-success", "I"))
                             .collect(Collectors.joining()));

        // Defined elsewhere — the contracts this set declared at ANOTHER set's address. They are documented
        // on the address's page too; this is the page that says who wrote them.
        tocFlatGroup(cols, "external definition", "bg-info", "D",
                     page.contributed().stream()
                             .collect(Collectors.toMap(
                                     inst -> inst.tid().name(),
                                     inst -> "defined-" + vidToAnchor(inst.tid().basePath().toString()),
                                     (a, b) -> a,
                                     LinkedHashMap::new))
                             .entrySet().stream()
                             .sorted(Map.Entry.comparingByKey())
                             .map(e -> tocPill(e.getValue(), e.getKey(), "bg-info", "D"))
                             .collect(Collectors.joining()));

        // Rewrites
        tocFlatGroup(cols, "rewrites", "bg-warning text-dark", "R",
                     rewrites.stream()
                             .filter(r -> r.tid() != null)
                             .collect(Collectors.toMap(
                                     r -> r.tid().name(),
                                     r -> vidToAnchor(r.tid().basePath().toString()),
                                     (a, b) -> a,
                                     LinkedHashMap::new))
                             .entrySet().stream()
                             .sorted(Map.Entry.comparingByKey())
                             .map(e -> tocPill(e.getValue(), e.getKey(), "bg-warning text-dark", "R"))
                             .collect(Collectors.joining()));

        if (cols.isEmpty()) return "";

        return """
                <div class="container-xxl mb-4">
                    <div class="card">
                        <div class="card-header"><h5 class="mb-0 text-primary">index</h5></div>
                        <div class="card-body">%s</div>
                    </div>
                </div>""".formatted(cols.toString());
    }

    private static String tocPill(final String href, final String name, final String badgeClass, final String letter) {
        return """
                <a href="#%s" class="d-inline-flex justify-content-between align-items-center \
                bg-dark text-light border border-secondary text-decoration-none px-2 py-1 me-1 mb-1" \
                style="min-width:180px;font-size:0.8rem;">
                    <span class="code" style="font-size:1.2rem;">%s</span>
                    <span class="pill-label badge %s ms-2">%s</span>
                </a>""".formatted(href, DocsUtil.esc(name), badgeClass, letter);
    }

    private static void tocFlatGroup(final StringBuilder sb, final String title, final String badgeClass,
                                     final String letter, final String pills) {
        if (pills.isEmpty()) return;
        sb.append("""
                          <div class="mb-3">
                              <h6 class="text-primary mb-2">%s</h6>
                              <div class="d-flex flex-wrap">%s</div>
                          </div>""".formatted(title, pills));
    }

    private static String tocTypesSection(final String instsetVid, final String instsetName,
                                          final Set<Type> types) {
        if (types.isEmpty()) return "";

        final Map<String, List<Type>> branches = new TreeMap<>(
                (a, b) -> {
                    int da = a.split("/").length, db = b.split("/").length;
                    return da != db ? Integer.compare(da, db) : a.compareTo(b);
                });

        final int instsetSegs = instsetVid.isEmpty() || instsetVid.equals("/")
                ? 0 : (int) instsetVid.chars().filter(c -> c == '/').count();

        for (final Type t : types.stream()
                .filter(t -> t.vid() != null)
                .sorted((a, b) -> a.vid().name().compareTo(b.vid().name()))
                .toList()) {
            final List<String> allSegs = t.vid().segments();
            if (allSegs.size() <= instsetSegs) continue;
            // Remainder = segments under this instset
            final List<String> rem = allSegs.subList(instsetSegs, allSegs.size() - 1);
            final String branch = rem.isEmpty() ? "" : String.join("/", rem);
            branches.computeIfAbsent(branch, _k -> new ArrayList<>()).add(t);
        }

        final StringBuilder rows = new StringBuilder();
        final List<Type> rootTypes = branches.remove("");

        if (rootTypes != null && !rootTypes.isEmpty()) {
            final String pills = rootTypes.stream()
                    .map(t -> tocPill(vidToAnchor(t.vid().toString()),
                                      t.vid() != null ? t.vid().name() : "", "bg-primary", "T"))
                    .collect(Collectors.joining());
            if (!branches.isEmpty()) {
                rows.append("<div class=\"d-flex align-items-start mb-1\">")
                        .append(branchLabel(instsetName))
                        .append("<div class=\"d-flex flex-wrap\">").append(pills).append("</div></div>");
            } else {
                rows.append("<div class=\"d-flex flex-wrap\">").append(pills).append("</div>");
            }
        }

        for (final var entry : branches.entrySet()) {
            final String pills = entry.getValue().stream()
                    .map(t -> tocPill(vidToAnchor(t.vid().toString()),
                                      t.vid() != null ? t.vid().name() : "", "bg-primary", "T"))
                    .collect(Collectors.joining());
            rows.append("<div class=\"d-flex align-items-start mb-1\">")
                    .append(branchLabel(entry.getKey()))
                    .append("<div class=\"d-flex flex-wrap\">").append(pills).append("</div></div>");
        }

        return """
                <div class="mb-3">
                    <h6 class="text-primary mb-2">types</h6>
                    %s
                </div>""".formatted(rows.toString());
    }

    private static String branchLabel(final String branch) {
        final String[] parts = branch.split("/");
        final String colStyle = "style=\"min-width:6rem;max-width:6rem;text-align:right;" +
                "padding-right:0.6rem;flex-shrink:0;\"";
        if (parts.length <= 1 || (parts.length == 1 && parts[0].isEmpty())) {
            return "<div " + colStyle + "><small class=\"micro-label fw-bold text-secondary\" " +
                    "style=\"font-family:monospace;\">" + DocsUtil.esc(branch) + "</small></div>";
        }
        final String parent = String.join("/", java.util.Arrays.copyOf(parts, parts.length - 1));
        final String terminal = DocsUtil.esc(parts[parts.length - 1]);
        return "<div " + colStyle + " style=\"min-width:6rem;max-width:6rem;text-align:right;" +
                "padding-right:0.6rem;flex-shrink:0;line-height:1.25;\" class=\"micro-label\">" +
                "<div style=\"font-size:0.6rem;opacity:0.45;font-family:monospace;white-space:nowrap;\">" +
                DocsUtil.esc(parent) + "&thinsp;/</div>" +
                "<div><small class=\"mini-label fw-bold text-secondary\" style=\"font-family:monospace;\">" +
                terminal + "</small></div></div>";
    }

    // ── Section: Constants ─────────────────────────────────────────────

    private static String sectionConsts(final String instsetVid, final Set<Obj> consts) {
        if (consts.isEmpty()) return "";
        final StringBuilder cards = new StringBuilder();
        for (final Obj c : consts.stream()
                .filter(c -> c.vid() != null)
                .sorted((a, b) -> a.vid().name().compareTo(b.vid().name()))
                .toList()) {
            final String name = c.vid() != null ? c.vid().name() : "";
            final String uri = c.vid() != null ? c.vid().toString() : "";
            final String gid = vidToAnchor(uri);
            final String defn = SER.write(c);
            final String defnBlock = !defn.isEmpty()
                    ? "<div class=\"card-body p-2\"><pre class=\"mb-0\"><code class=\"language-mtron\">"
                    + DocsUtil.esc(defn) + "</code></pre></div>" : "";
            final Rec doc = fetchDocByVid(c);
            cards.append("""
                                 <div class="card mb-3" id="%s">
                                     <div class="card-header d-flex justify-content-between align-items-center py-2">
                                         <span class="code text-secondary fw-bold">%s</span>
                                         <small class="text-muted code">%s</small>
                                     </div>
                                     %s
                                     %s
                                 </div>""".formatted(gid, DocsUtil.esc(name), DocsUtil.esc(uri), defnBlock, renderDoc(doc, gid, instsetVid)));
        }
        return """
                <div class="container-xxl mb-4" id="consts">
                    <h3 class="text-primary mb-3">constants <span class="pill-label badge bg-secondary">%d</span></h3>
                    %s
                </div>""".formatted(consts.size(), cards.toString());
    }

    // ── Section: Types ─────────────────────────────────────────────────

    // ── Category badges (algebraic theory chips) ───────────────────────

    /**
     * THE TYPE'S ALGEBRA, resolved once: the {@code law} block — {@code ring => /m/theory/ring_theory::[…]},
     * {@code add_group => …} — that says which algebraic structures the type models.
     * <p>
     * Read through {@link TheoryHelper#instances(Type)}, the ONE access point: the theory block of the declaration the type
     * makes beside itself ({@code ?decq}), read through {@code Machine.read} — a claim a builder staged is published
     * by the first such read. Reading the builder's staging log directly would bypass the store of record, and reading
     * the {@code as(object::T)} lift directly would resolve the same block a second way (the lift fills its
     * {@code theory} from this same access point) — so this asks the access point itself.
     */
    private static Algebra typeAlgebra(final Type t) {
        final Algebra laws = TheoryHelper.instances(t);
        return null == laws ? Algebra.empty() : laws;
    }

    /**
     * Render the algebraic theories a type models as theory chips. Distinct theories ({@code ring},
     * {@code group}, …) are deduped; each chip carries a hover tooltip with its {@code ?docq} description and
     * declared roles. An unmodeled type yields nothing.
     */
    private static String theoryChips(final Type t) {
        final Algebra law = typeAlgebra(t);
        if (law.isEmpty()) return "";
        final Map<String, Rec> theories = new TreeMap<>();
        for (final Obj value : law.jvm().values())
            if (value instanceof Rec instance)
                theories.putIfAbsent(instance.tid().name().replace("_theory", ""), instance);
        final StringBuilder chips = new StringBuilder();
        for (final Map.Entry<String, Rec> e : theories.entrySet())
            chips.append(theoryChip(e.getKey(), e.getValue()));
        return chips.toString();
    }

    /**
     * THE WHOLE ALGEBRA, one click away — a native {@code <dialog>} holding the type's {@code as(object::T)}
     * rec, the block a reader types at the console to see the theory instances, their role bindings, and the
     * morphism pair ({@code morphed_to}/{@code morphed_from}) in one place. The chips state WHICH structures
     * the type models (and whether it models any at all comes from {@link TheoryHelper#instances(Type)}); this
     * states WHAT each role is bound to, which is too much for a header and too little for a page of its own.
     * <p>
     * NATIVE {@code <dialog>}, NOT a Bootstrap modal, and that is a correctness choice: the site wraps every
     * page in {@code <main>} and styles it {@code position:relative; z-index:1}, which makes it a STACKING
     * CONTEXT. A fixed-position modal rendered inside it is painted below the body-level
     * {@code .modal-backdrop}, so the whole page (panel included) dims and the close button cannot be
     * clicked. {@code showModal()} puts the dialog in the browser's TOP LAYER, which escapes every ancestor
     * stacking context, so it opens above the backdrop and closes on the X, on the backdrop, or on Escape
     * with no library involved.
     */
    static String algebraModal(final Type t, final String typeAnchor, final Set<String> built) {
        final Algebra algebra = typeAlgebra(t);
        if (algebra.isEmpty()) return "";
        final Obj lifted = catInstSet.OBJECT_TYPE.constructor().apply(t);
        final String id = "algebra-" + typeAnchor;
        // TWO TABS, NOT ONE LONG SCROLL: the structured read says which structures the type models and what
        // each role is bound to; the mtron rec is the same fact in the language's own written form. They are the
        // same information at two densities, so they are offered side by side rather than stacked.
        final String body = algebraTabs(id,
                                        algebraTheories(algebra, built, t.vid()),
                                        algebraEncoding(SER.write(lifted instanceof Rec r ? r : algebra)));
        return algebraConnectogHtml(id,
                                 DocsUtil.esc(t.vid() != null ? t.vid().name() : "") + "::T algebra", body);
    }

    /**
     * THE PANEL'S TWO VIEWS AS TABS — "theories" (the structured table) and "mtron encoding" (the rec). Bootstrap
     * tab semantics, with ids derived from the dialog's own id so several type panels can coexist on a page.
     */
    static String algebraTabs(final String id, final String theories, final String encoding) {
        return """
                <div class="algebra-tabs">
                    <ul class="nav nav-tabs" role="tablist">
                        <li class="nav-item" role="presentation">
                            <button class="nav-link active" id="%1$s-theories-tab" data-bs-toggle="tab" \
                data-bs-target="#%1$s-theories" type="button" role="tab" \
                aria-controls="%1$s-theories" aria-selected="true">theory</button>
                        </li>
                        <li class="nav-item" role="presentation">
                            <button class="nav-link" id="%1$s-mtron-tab" data-bs-toggle="tab" \
                data-bs-target="#%1$s-mtron" type="button" role="tab" \
                aria-controls="%1$s-mtron" aria-selected="false">mtron</button>
                        </li>
                    </ul>
                    <div class="tab-content">
                        <div class="tab-pane fade show active" id="%1$s-theories" role="tabpanel" \
                aria-labelledby="%1$s-theories-tab">%2$s</div>
                        <div class="tab-pane fade" id="%1$s-mtron" role="tabpanel" \
                aria-labelledby="%1$s-mtron-tab">%3$s</div>
                    </div>
                </div>""".formatted(id, theories, encoding);
    }

    /**
     * THE WEB VIEW OF AN ALGEBRA — one block per structural theory the type models, read through the
     * {@link Algebra} view rather than by rec-at ceremony: {@code algebra.theories()} is the order the
     * declaration was written in, {@code algebra.theory(name)} the instance's role bindings.
     * <p>
     * Each role is a table row, and its value is the thing a reader wants to follow: an operation role
     * ({@code add => plus}) LINKS to that instruction's card on the page that documents it, while an element
     * role ({@code zero => 0}, {@code one => 1}) is the literal itself. The theory's own {@code ?docq}
     * description sits UNDER its name (its own line — a long definition squashed beside the chip made the
     * first grid row unreadable), and the chip itself is a link to the page that defines the theory type.
     */
    static String algebraTheories(final Algebra algebra, final Set<String> built) {
        return algebraTheories(algebra, built, null);
    }

    private static String algebraTheories(final Algebra algebra, final Set<String> built, final fURI carrier) {
        if (null == algebra || algebra.isEmpty()) return "";
        final StringBuilder sb = new StringBuilder("<div class=\"algebra-theories\">");
        for (final fURI theory : algebra.theories()) {
            // a query answers the declaration, and rec0() is the EMPTY rec — never an Optional, and never
            // noobj, so presence is `isEmpty()`, not `isNoObj()`
            final Rec declaration = algebra.theory(theory);
            if (declaration.isEmpty()) continue;
            final String name = theory.name();
            final String chip = "<span class=\"theory-chip theory-" + DocsUtil.esc(name) + "\">"
                    + DocsUtil.esc(name) + "</span>";
            final String href = theories != null && carrier != null && theories.includes(declaration.tid())
                    ? "../theory/" + TheoryDocGenerator.instanceHref(declaration.tid(), carrier, name)
                    : theoryHref(declaration, built);
            sb.append("<div class=\"algebra-theory\">")
                    .append("<div class=\"algebra-theory-head\">")
                    .append(null == href ? chip
                                    : "<a class=\"text-decoration-none\" href=\"" + href + "\">" + chip + "</a>")
                    .append(theoryLink(declaration, built));
            final Rec doc = fetchDoc(declaration.tid());
            final String desc = null == doc ? null : fieldStr(doc, "desc");
            if (null != desc && !desc.isEmpty())
                sb.append("<span class=\"algebra-theory-desc\">").append(DocsUtil.esc(specRest(desc))).append("</span>");
            sb.append("</div><table class=\"algebra-roles\">");
            for (final Map.Entry<Obj, Obj> role : declaration.jvm().entrySet()) {
                sb.append("<tr><th class=\"algebra-role\">")
                        .append(DocsUtil.esc(role.getKey().uriValue().name())).append("</th><td>")
                        .append(roleValueHtml(role.getValue(), built)).append("</td></tr>");
            }
            sb.append("</table></div>");
        }
        return sb.append("</div>").toString();
    }

    /**
     * WHERE THE THEORY TYPE IS DOCUMENTED — {@code <page>#<anchor of /m/theory/ring_theory>} — or null when this
     * build does not produce that page. One place, because the chip, its type label, and any later reader must
     * agree on the target.
     */
    private static String theoryHref(final Rec declaration, final Set<String> built) {
        final fURI tid = declaration.tid();
        if (null == tid) return null;
        final String home = extractInstset(tid.toString());
        if (home.isEmpty() || !built.contains(home)) return null;
        return vidToFilename(home) + "#" + vidToAnchor(tid.toString());
    }

    /**
     * A THEORY INSTANCE'S TYPE, as a link to the page that defines it ({@code /m/theory/ring_theory}) —
     * the structure's OWN identity, which the instance's name alone does not say.
     */
    private static String theoryLink(final Rec declaration, final Set<String> built) {
        final fURI tid = declaration.tid();
        if (null == tid) return "";
        final String label = DocsUtil.esc(tid.name());
        final String href = theoryHref(declaration, built);
        return null == href
                ? "<small class=\"algebra-theory-type code\">" + label + "</small>"
                : "<a class=\"algebra-theory-type code\" href=\"" + href + "\">" + label + "</a>";
    }

    /**
     * ONE ROLE'S BOUND VALUE. An operation role dereferences to the instruction that plays it — linked to
     * that instruction's card, because that is the next thing a reader wants to see — and every other role is
     * a literal, printed as the language writes it.
     */
    static String roleValueHtml(final Obj value, final Set<String> built) {
        return roleValueHtml(value, built, "");
    }

    static String roleValueHtml(final Obj value, final Set<String> built, final String prefix) {
        final Obj deref = value.dereference();
        if (deref.isInst()) {
            final Inst inst = deref.as();
            final String home = extractInstset(inst.tid().toString());
            final String label = mtronInline(inst.tid().name() + "()");
            if (home.isEmpty() || !built.contains(home) || null == inst.tid().basePath())
                return "<span class=\"algebra-value\">" + label + "</span>";
            return "<a class=\"text-decoration-none\" href=\"" + prefix + vidToFilename(home) + "#"
                    + vidToAnchor(inst.tid().basePath().toString()) + "\">" + label + "</a>";
        }
        return "<span class=\"algebra-value\">" + DocsUtil.esc(roleValue(value)) + "</span>";
    }

    /**
     * The SAME algebra in the language's own written form — the {@code as(object::T)} rec, in the panel's second
     * tab. It scrolls inside its own box (with the site's slim dark-red scrollbar) rather than growing the
     * dialog, because a deep rec is long and the reader is here for the structure.
     */
    static String algebraEncoding(final String mtron) {
        return "<pre class=\"algebra-mtron\"><code class=\"language-mtron\">"
                + DocsUtil.esc(mtron) + "</code></pre>";
    }

    /**
     * THE PANEL ITSELF — the trigger chip and the dialog that holds the body. Split from
     * {@link #algebraModal(Type, String, Set)} so the SHAPE can be stated by a test without a booted VM: the
     * stacking-context escape is a markup fact, not an algebra fact.
     */
    static String algebraConnectogHtml(final String id, final String title, final String body) {
        return """
                <div class="card-body py-2">
                    <button type="button" class="law-chip theory-chip algebra-open" \
                onclick="document.getElementById('%s').showModal();" \
                title="show the whole algebra">algebra</button>
                </div>
                <dialog class="algebra-dialog" id="%s" aria-label="%s" \
                onclick="if (event.target === this) this.close();">
                    <div class="algebra-dialog-head">
                        <span class="code text-primary">%s</span>
                        <button type="button" class="btn-close btn-close-white" \
                onclick="this.closest('dialog').close();" aria-label="close"></button>
                    </div>
                    %s
                </dialog>""".formatted(id, id, title, title, body);
    }

    /**
     * Render one theory badge with a hover tooltip: the theory name, its
     * {@code ?docq} description, and the role names the theory declares
     * ({@code add}/{@code mul}/{@code zero}/{@code one}, {@code op}/{@code id}/{@code inv}, …).
     * The tooltip content is rendered as DOM (a nested {@code .chip-tip} kept in the
     * page, hidden via opacity rather than {@code display:none}) so the site's MathJax
     * typesets the description's {@code \(…\)} math on load — a {@code title} attribute
     * would show the raw LaTeX unrendered. The role values for this particular type
     * live on the instance rec (the {@code as(object::T)} law block).
     */
    private static String theoryChip(final String name, final Rec instance) {
        final StringBuilder tip = new StringBuilder();
        tip.append("<span class=\"chip-tip-name\">").append(DocsUtil.esc(name)).append("</span>");
        final Rec doc = fetchDoc(instance.tid());
        if (doc != null) {
            final String desc = fieldStr(doc, "desc");
            if (desc != null && !desc.isEmpty())
                tip.append("<span class=\"chip-tip-desc\">").append(DocsUtil.esc(specRest(desc))).append("</span>");
        }
        final String roles = instance.jvm().entrySet().stream()
                .map(e -> e.getKey().uriValue().name() + " = " + roleValue(e.getValue()))
                .collect(Collectors.joining(", "));
        if (!roles.isEmpty())
            tip.append("<span class=\"chip-tip-roles\">").append(DocsUtil.esc(roles)).append("</span>");
        return "<span class=\"theory-chip theory-" + name + "\">" + DocsUtil.esc(name)
                + "<span class=\"chip-tip\">" + tip + "</span></span>";
    }

    /**
     * The display form of a role value off the {@code as(object::T)} law block: an
     * op role (an auto pointer to an inst) dereferences to the inst's name
     * ({@code plus}, {@code neg}, {@code inv}), an identity/element role to its
     * literal ({@code 0}, {@code 1}, {@code ""}).
     */
    static String roleValue(final Obj value) {
        final Obj deref = value.dereference();
        return deref.isInst() ? deref.tid().name() : cleanLiteral(deref);
    }

    /**
     * A compact literal for the tooltip: reals drop the serializer's full precision
     * ({@code 0.0} → {@code 0}), and a complex value — a pair of reals — renders as
     * {@code (real, imag)} rather than a verbose full-precision list.
     */
    private static String cleanLiteral(final Obj value) {
        if (value instanceof Real)
            return cleanReal(value.realValue());
        if (value instanceof Lst lst && lst.jvm().size() == 2
                && lst.jvm().get(0) instanceof Real && lst.jvm().get(1) instanceof Real)
            return "(" + cleanReal(lst.jvm().get(0).realValue()) + ", " + cleanReal(lst.jvm().get(1).realValue()) + ")";
        return SER.write(value);
    }

    private static String cleanReal(final double d) {
        // up to 4 decimals, trailing zeros trimmed, but at least one decimal kept —
        // so a real (1.0) is never rendered as an int (1)
        String s = String.format(Locale.ROOT, "%.4f", d);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s + "0" : s;
    }

    private static String sectionTypes(final String instsetVid, final Set<Type> types, final Set<String> built) {
        if (types.isEmpty()) return "";
        final StringBuilder cards = new StringBuilder();
        for (final Type t : types.stream()
                .filter(t -> t.vid() != null)
                .sorted((a, b) -> a.vid().name().compareTo(b.vid().name()))
                .toList()) {
            final String name = t.vid() != null ? t.vid().name() : "";
            final String uri = t.vid() != null ? t.vid().toString() : "";
            final String gid = vidToAnchor(uri);
            final String refines = superTypeRefines(t, instsetVid) + theoryChips(t)
                    + (theories != null && theories.includes(t.vid())
                    ? " <a class=\"theory-chip\" href=\"../theory/" + TheoryDocGenerator.file(t.vid()) + "\">explore theory</a>" : "");
            final String defn = SER.write(t);
            final String defnBlock = !defn.isEmpty()
                    ? "<div class=\"card-body p-2\"><pre class=\"mb-0\"><code class=\"language-mtron\">"
                    + DocsUtil.esc(defn) + "</code></pre></div>" : "";
            final String inheritedFields = renderInheritedFields(t, instsetVid);
            final String algebra = algebraModal(t, gid, built);
            final Rec doc = fetchDocByVid(t);
            cards.append("""
                                 <div class="card mb-3" id="%s">
                                     <div class="card-header d-flex justify-content-between align-items-center py-2">
                                         <span>
                                             <span class="code text-primary fw-bold">%s::T</span>
                                             %s
                                         </span>
                                         <small class="text-muted code">%s</small>
                                     </div>
                                     %s
                                     %s
                                     %s
                                     %s
                                 </div>""".formatted(gid, DocsUtil.esc(name), refines, DocsUtil.esc(uri),
                                                     defnBlock, algebra, inheritedFields, renderDoc(doc, gid, instsetVid)));
        }
        return """
                <div class="container-xxl mb-4" id="types">
                    <h3 class="text-primary mb-3">types <span class="pill-label badge bg-primary">%d</span></h3>
                    %s
                </div>""".formatted(types.size(), cards.toString());
    }

    // ── Refinement chain helpers ────────────────────────────────────────

    /**
     * Traversal up the refinement chain via {@link Type#parentType()}, collecting
     * each ancestor that carries its own predicate (structural requirements).
     * Stops at base types and the root type.
     */
    private static List<Type> refinementChain(final Type t) {
        final List<Type> chain = new ArrayList<>();
        Type current = t.parentType();
        LOG.info("refinementChain start: vid=" + t.vid() + " tid=" + t.tid() + " hasPred=" + t.hasPredicate());
        while (current != null && !current.isRootType()) {
            LOG.info("  ancestor: vid=" + current.vid() + " tid=" + current.tid()
                             + " hasPred=" + current.hasPredicate() + " isBase=" + current.isBaseType()
                             + " isaPred=" + current.isIsaPredicate());
            if (current.hasPredicate())
                chain.add(current);
            if (current.isBaseType()) break;
            current = current.parentType();
        }
        LOG.info("refinementChain result: " + chain.size() + " ancestors with predicates");
        return chain;
    }

    /**
     * Render this type's own predicate fields as a compact code block.
     */
    private static String renderOwnFields(final Type t) {
        if (!t.hasPredicate() && !t.hasConstructor()) return "";
        final StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card-body p-2\">");
        sb.append("<table class=\"type-fields-table\">");

        // Predicate fields
        if (t.hasPredicate()) {
            final String predStr = predicateToCompactStr(t);
            if (!predStr.isEmpty()) {
                sb.append("<tr>")
                        .append("<td class=\"field-label\">predicate</td>")
                        .append("<td><pre class=\"mb-0\"><code class=\"language-mtron\">").append(DocsUtil.esc(predStr)).append("</code></pre></td>")
                        .append("</tr>");
            }
        }

        // Constructor
        if (t.hasConstructor()) {
            final String ctorStr = SER.write(t.constructor());
            if (!ctorStr.isEmpty()) {
                sb.append("<tr>")
                        .append("<td class=\"field-label\">constructor</td>")
                        .append("<td><pre class=\"mb-0\"><code class=\"language-mtron\">").append(DocsUtil.esc(ctorStr)).append("</code></pre></td>")
                        .append("</tr>");
            }
        }

        sb.append("</table>");
        sb.append("</div>");
        return sb.toString();
    }

    /**
     * Render inherited fields from the refinement chain, each ancestor
     * grouped under a dimmed label linking to its type definition.
     */
    private static String renderInheritedFields(final Type t, final String instsetVid) {
        final List<Type> chain = refinementChain(t);
        if (chain.isEmpty()) return "";

        final StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"card-body p-2 inherited-fields\">");
        sb.append("<hr class=\"my-1\" style=\"opacity:0.3;\">");

        for (final Type ancestor : chain) {
            final String ancestorVid = ancestor.vid() != null ? ancestor.vid().toString() : "";
            final String ancestorName = ancestor.vid() != null ? ancestor.vid().name() : "";
            final String ancestorInstset = extractInstset(ancestorVid);
            final String ancAnchor = vidToAnchor(ancestorVid);

            // Build clickable label linking to the ancestor type
            final String label;
            if (!ancestorInstset.isEmpty() && !ancestorInstset.equals(instsetVid)) {
                final String target = vidToFilename(ancestorInstset) + "#" + ancAnchor;
                label = "<a href=\"" + target + "\" class=\"code inherited-link\">"
                        + DocsUtil.esc(ancestorName) + "::T</a>";
            } else {
                label = "<a href=\"#" + ancAnchor + "\" class=\"code inherited-link\">"
                        + DocsUtil.esc(ancestorName) + "::T</a>";
            }

            final String predStr = predicateToCompactStr(ancestor);
            final String fieldsHtml = !predStr.isEmpty()
                    ? " <code class=\"language-mtron inherited-code\" style=\"white-space:pre-wrap\">" + DocsUtil.esc(predStr) + "</code>"
                    : " <span class=\"text-muted fst-italic inherited-code\">(no additional requirements)</span>";

            sb.append("<div class=\"mb-1 inherited-row\">")
                    .append("<span class=\"text-muted instset-doc-small-code me-1\">↳</span>")
                    .append(label)
                    .append(fieldsHtml)
                    .append("</div>");
        }

        sb.append("</div>");
        return sb.toString();
    }

    /**
     * Extract a compact, human-readable predicate string from a type.
     * For isa-predicate types, renders just the inner predicate object.
     * For other predicates, serializes the full predicate call.
     */
    private static String predicateToCompactStr(final Type t) {
        if (!t.hasPredicate()) return "";
        if (t.isIsaPredicate()) {
            final Obj predObj = t.isPredicateObj();
            return predObj != null ? "?" + SER.write(predObj) : "";
        }
        return SER.write(t.predicate());
    }

    /**
     * "refines {@code <parent>::T}" — painted by HIGHLIGHT.JS, not by us.
     * <p>
     * The text is mtron: a URI, a {@code ::T} refinement, an identifier. The page already ships a mtron
     * grammar and runs {@code hljs.highlightAll()}, which selects {@code pre code}, so the line is wrapped in
     * an inline {@code pre > code.language-mtron} and the grammar decides the colors. Our own cyan is gone:
     * a token should have one color scheme on a page, and this one is the highlighter's.
     * <p>
     * The whole {@code pre} sits inside the link, so navigation survives the hand-off: the highlighter
     * replaces the CODE's contents, never the anchor around it.
     */
    private static String superTypeRefines(final Type t, final String instsetVid) {
        if (t == null || t.isRootType()) return "";
        final Type parent = t.parentType();
        if (parent == null || parent.isRootType()) return "";

        final fURI superVid = parent.vid();
        if (superVid == null) return "";

        final String superShort = superVid.toString();
        final String superInstset = extractInstset(superShort);
        final String anchor = vidToAnchor(superShort);
        final String target = (superInstset != null && !superInstset.isEmpty() && !superInstset.equals(instsetVid))
                ? vidToFilename(superInstset) + "#" + anchor
                : "#" + anchor;
        return "<span class=\"ms-2\">refines "
                + "<a href=\"" + target + "\" class=\"text-decoration-none text-reset\">"
                + mtronInline(superShort + "::T")
                + "</a></span>";
    }

    // ── Instruction declarations: process laws, inverse, derivation ────────────────────────────

    /**
     * AN INSTRUCTION'S DECLARED FACETS — the process {@link Law}s it obeys, its {@code inverse}, and its
     * {@code derivation} — as the badges and lines under its signature.
     * <p>
     * Read through {@link Law.Helper#lawsOf(fURI)}: the {@code decs::T} claim the instruction declares beside
     * itself ({@code ?decq}, staged by {@code InstBuilder} and published on first read), with its inverse replaced
     * when the carrier's algebra derives one. Reading the {@code ?decq} claim directly would silently miss that
     * derived inverse.
     * <p>
     * The declarations are PER CONTRACT (the entry is keyed by the contract's tid), so two specializations of
     * one operation can declare different laws — which is why these belong on the variant's own row and not
     * once in the card header.
     */
    private static String declarationLine(final Inst inst, final Set<String> built) {
        final Rec declared = Law.Helper.lawsOf(inst.tid());
        if (declared.isNoObj()) return "";
        final StringBuilder sb = new StringBuilder();
        final Obj laws = declared.atDirect(LAW);
        if (laws.isLst())
            for (final Obj law : laws.asLst().lstValue())
                sb.append(lawChip(Law.valueOf(law.uriValue().name())));
        final fURI inverse = TheoryHelper.roleAddress(declared, INVERSE);
        if (null != inverse)
            sb.append("<span class=\"text-muted instset-doc-small-code ms-2\">inverse:</span> ")
                    .append(inverseHtml(inverse, built));
        final Obj derivation = declared.atDirect(DERIVATION);
        if (derivation.isRec())
            sb.append("<span class=\"text-muted instset-doc-small-code ms-2\">derivation:</span> ")
                    .append(mtronInline(SER.write(derivation.asRec().atDirect(LHS))))
                    .append("<span class=\"mx-1 text-muted\">\u2261</span>")
                    .append(mtronInline(SER.write(derivation.asRec().atDirect(RHS))));
        if (sb.isEmpty()) return "";
        return "<div class=\"declared-row\">" + sb + "</div>";
    }

    /**
     * ONE LAW BADGE with a prose+LaTeX tooltip. The tooltip is DOM (a nested {@code .chip-tip}, hidden by
     * opacity rather than {@code display:none}) because MathJax only typesets markup it can see, and a
     * {@code title} attribute would show the raw {@code \(…\)}.
     */
    private static String lawChip(final Law law) {
        final String name = law.name();
        final String doc = lawDoc(law);
        final StringBuilder tip = new StringBuilder("<span class=\"chip-tip-name\">")
                .append(DocsUtil.esc(name)).append("</span>");
        if (!doc.isEmpty())
            tip.append("<span class=\"chip-tip-desc\">").append(DocsUtil.esc(doc)).append("</span>");
        final String chip = "<span class=\"law-chip law-" + name + "\">" + DocsUtil.esc(name)
                + "<span class=\"chip-tip\">" + tip + "</span></span>";
        return theories != null && theories.hasLaw(name)
                ? "<a href=\"../theory/laws.html#" + name + "\">" + chip + "</a>" : chip;
    }

    /**
     * The prose+LaTeX description of a process law — the equations from {@link Law}'s own javadoc, written
     * here because a compiler cannot read javadoc at run time and a reader of this page still needs them.
     */
    static String lawDoc(final Law law) {
        return LAW_DOC.getOrDefault(law.name(), "");
    }

    private static final Map<String, String> LAW_DOC = Map.ofEntries(
            Map.entry("align", "for compatible operands \\(x : A, y : B\\), the left type takes precedence. Convert \\(y\\) to \\(A\\) before applying the instruction"),
            Map.entry("absorption", "the lattice operations absorb one another: \\(a \\wedge (a \\vee b)=a=a \\vee (a \\wedge b)\\)"),
            Map.entry("absorbing", "an annihilator: \\(a \\cdot x = a\\) for every \\(x\\) — the operation's absorbing element"),
            Map.entry("partial", "pass-through or drop \\(A \\to A^{?}\\) — the optional, zeroable lift of a value (\\(\\{0,1\\}\\))"),
            Map.entry("floatable", "commutes through the stream ring's parallel/serial structure — the coefficient floats off \\(F \\backslash F_r\\)"),
            Map.entry("window", "selects a contiguous run by position. For offset \\(s\\) and length \\(n\\), both nonnegative, "
                    + "range keeps exactly the copies at zero-based positions \\(s \\le i < s+n\\). Negative bounds count from the end"),
            Map.entry("blocked", "cannot float past a barrier — a reduce anchors the coefficient in place"),
            Map.entry("pure", "the effect axis: it reads and writes no state outside the stream — the result is a function of the lhs and args alone, with no write, no print, no spawn. Declared, never inferred"),
            Map.entry("once", "the number of firings at this position in one execution satisfies \\(0 \\le N \\le 1\\). "
                    + "After firing, the instruction requests no further input"),
            Map.entry("nomadic", "the machine axis: applying it changes the current machine, so what follows it runs — and is compiled — in another machine, a compilation boundary no stage crosses. move, push, pop and cut declare it"),
            Map.entry("incidence", "every edge joins two vertices, a loop its one vertex twice, a vertex's incident edges and an edge's incident "
                    + "vertices are converses, counting multiplicities, and a vertex's adjacent vertices are its incident edges' incident vertices, "
                    + "the vertex itself once less for each incident edge: \\(|\\mathrm{incV}(e)|=2,\\quad \\mathrm{incE}^{\\top}=\\mathrm{incV},\\quad "
                    + "\\mathrm{adjV}(v)=\\mathrm{incV}(\\mathrm{incE}(v))-|\\mathrm{incE}(v)|\\,v\\)"),
            Map.entry("directed_incidence", "every edge has one tail and one head, the incidences and the adjacency are sums of their two "
                    + "directions, each direction's edge and end steps are converses, and adjacency composes them: "
                    + "\\(|\\mathrm{outV}(e)|=|\\mathrm{inV}(e)|=1,\\quad \\mathrm{incE}=\\mathrm{outE}+\\mathrm{inE},\\quad \\mathrm{incV}=\\mathrm{outV}+\\mathrm{inV},"
                    + "\\quad \\mathrm{adjV}=\\mathrm{out}+\\mathrm{in},\\quad \\mathrm{out}=\\mathrm{outE}\\cdot\\mathrm{inV},\\quad \\mathrm{in}=\\mathrm{inE}\\cdot\\mathrm{outV}\\)"),
            Map.entry("labeled_incidence", "each edge has exactly one label, a step called with a label keeps the edges that carry it, "
                    + "and adjacency follows the matching edges: \\(\\mathrm{outE}(\\ell)=\\mathrm{outE}\\cdot[\\mathrm{label}=\\ell],\\quad "
                    + "\\mathrm{out}(\\ell)=\\mathrm{outE}(\\ell)\\cdot\\mathrm{inV}\\)"),
            Map.entry("boolean_adjacency", "each ordered vertex pair has at most one edge: \\(A_{uv}\\in\\{0,1\\}\\), "
                    + "where \\(A_{uv}\\) counts edges from \\(u\\) to \\(v\\)"),
            Map.entry("action", "a monoid/group acting on a carrier — \\(f(gh)x = f(g)f(h)x\\)"),
            Map.entry("left_distributive", "distributes over \\(+\\) on the left — \\(a(b+c) = ab + ac\\)"),
            Map.entry("right_distributive", "distributes over \\(+\\) on the right — \\((a+b)c = ac + bc\\)"),
            Map.entry("anti_distributive", "the converse reverses a product — \\((a \\cdot b)^{\\top} = b^{\\top} \\cdot a^{\\top}\\)"),
            Map.entry("modular", "the modular (Dedekind) law — \\((a \\cdot b) \\wedge c = ((a \\wedge c \\cdot b^{\\top}) \\cdot b) \\wedge c\\): the meet with a composite pushed into its left factor (the semijoin pushdown)"),
            Map.entry("semi_right_distributive", "distributes over \\(+\\) on the right with a RE-APPLICATION — \\((a+b)c = (ac+bc)c\\), the reducer's distributivity (a near-ring, left-distributive only)"),
            Map.entry("magmadic", "a bare binary operation \\(A \\times A \\to A\\) — a magma: closure only, neither associativity nor an identity demanded"),
            Map.entry("monoidic", "an associative binary operation with an identity — \\((a \\cdot b) \\cdot c = a \\cdot (b \\cdot c)\\), \\(e \\cdot a = a \\cdot e = a\\)"),
            Map.entry("commutative", "\\(a \\cdot b = b \\cdot a\\)"),
            Map.entry("injective", "with the arguments fixed, equal outputs imply equal inputs: \\(f(x)=f(y) \\Rightarrow x=y\\)"),
            Map.entry("causal", "the first n of the output depend only on the first n of each input — \\(f(x_1, \\dots, x_m)|_n = f(x_1|_n, \\dots, x_m|_n)|_n\\): a causal (non-anticipative) stream function, so a prefix kept after the fold may be kept in each part first"),
            Map.entry("poset", "the carrier is partially ordered, and these instructions are its comparisons \\((A \\times A \\to bool)\\)"),
            Map.entry("align", "an instruction over its carrier: an operand declared with the instruction's domain is taken "
                    + "into the lhs's type before the instruction runs, as the lhs's type has precedence. A refinement is "
                    + "relabeled, a unit is converted, and operands that never meet are apart: eq and neq compare them "
                    + "as written, an order relation returns false, and an operation fails"),
            Map.entry("unit", "the identity element — \\(e \\cdot x = x \\cdot e = x\\)"),
            Map.entry("inverse", "the inverse element — \\(a \\cdot a^{-1} = a^{-1} \\cdot a = e\\)"),
            Map.entry("involution", "self-inverse, period two — \\(f(f(x)) = x\\)"),
            Map.entry("complement", "the complemented-lattice law — \\(a \\cdot \\mathrm{inv}(a) = \\mathrm{inv}(\\mathrm{id})\\) (for a Boolean algebra, \\(a \\wedge \\neg a = \\bot\\))"),
            Map.entry("orthogonal", "the summands are orthogonal — \\(\\pi_j(\\iota_k(x)) = \\delta_{jk}\\,x\\): a monomial is its own one summand, and the summands of a sum are its parts' summands"),
            Map.entry("idempotent", "\\(f(f(x)) = f(x)\\)"));

    /**
     * A mtron fragment that the page's highlighter paints: {@code pre > code.language-mtron} is what
     * {@code hljs.highlightAll()} selects, so this is the ONLY structure that gets grammar colors on an inline
     * fragment (a bare {@code code} is never highlighted).
     * <p>
     * The {@code mtron-inline} class is HEAVILY LEVERAGED, not decoration. The site chrome loads
     * {@code highlightjs-copy}, which puts a copy BUTTON inside every highlighted block; on a one-line
     * fragment that button covers the text (the reader sees "refines" and a "Copy to clipboard" rollover,
     * with the URI itself hidden underneath). The stylesheet hides that button for this class and strips the
     * block padding the button needs, so the fragment reads as part of the sentence it sits in. It is the
     * same suppression {@code docs/website/uri.html} applies to its terminal boxes.
     */
    static String mtronInline(final String text) {
        return "<pre class=\"d-inline mb-0 align-baseline mtron-inline\"><code class=\"language-mtron\">"
                + DocsUtil.esc(text) + "</code></pre>";
    }

    /**
     * THE INVERSE, clickable when the instruction it names is documented on a page of this build: the inverse
     * is a sibling CONTRACT, so its own card is the target (anchored by its operation, which is where the link
     * is received even when the inverse is another specialization of the same name).
     */
    private static String inverseHtml(final fURI inverse, final Set<String> built) {
        final Obj resolved = Machine.read(inverse);
        final Inst inst = resolved.isInst() ? resolved.as() : null;
        final String text = null == inst ? inverse.toString() : SER.write(inst);
        final String home = extractInstset(inverse.toString());
        if (home.isEmpty() || !built.contains(home) || null == inverse.basePath())
            return mtronInline(text);
        return "<a href=\"" + vidToFilename(home) + "#" + vidToAnchor(inverse.basePath().toString())
                + "\" class=\"text-decoration-none text-reset\">" + mtronInline(text) + "</a>";
    }

    // ── Section: Instructions ──────────────────────────────────────────

    /**
     * THE FILTER ABOVE THE INSTRUCTIONS — a labelled search box over the cards, with a live count of the
     * CONTRACTS still shown beside it. The unit is the contract, not the card: one name can hold several
     * polymorphic variants in a single card, so the count tracks the same 354 the section's badge states
     * on {@code /m} rather than the number of names.
     * <p>
     * The behaviour lives in {@link #sectionScript()}: it matches each card's {@code textContent} (name,
     * signatures and prose), hides whole cards so no gap is left behind, and clears on Escape or the
     * search input's own clear button. Package-private so the hooks a reader relies on — a labelled
     * search field and a polite live count — can be asserted without building a page.
     */
    static String instFilterHtml(final int contracts) {
        return """
                <div class="instset-inst-filter" role="search">
                    <label class="form-label instset-doc-small-code mb-1" for="instset-inst-filter">filter insts</label>
                    <div class="d-flex align-items-center gap-2">
                        <input type="search" id="instset-inst-filter"
                            class="form-control form-control-sm instset-inst-filter-input"
                            placeholder="filter by keyword" autocomplete="off" writecheck="false"
                            aria-controls="instructions" aria-describedby="instset-inst-filter-count">
                        <span id="instset-inst-filter-count" class="instset-inst-filter-count text-muted"
                            aria-live="polite" aria-atomic="true">showing %d of %d</span>
                    </div>
                </div>""".formatted(contracts, contracts);
    }

    private static String sectionInsts(final String instsetVid, final Set<Inst> insts,
                                       final Map<String, String> declaring, final Set<String> built) {
        if (insts.isEmpty()) return "";
        return """
                <div class="container-xxl mb-4" id="instructions">
                    <h3 class="text-primary mb-3">insts <span class="pill-label badge bg-success">%d</span></h3>
                    <p class="text-muted instset-doc-small-code" style="max-width:1100px;">
                        An inst::T contributed by another instruction set is documented at the set that declared it.
                    </p>
                    %s
                    %s
                </div>""".formatted(insts.size(), instFilterHtml(insts.size()),
                                    instCards(instsetVid, insts, declaring, built, false));
    }

    /**
     * THE SAME CONTRACTS, SEEN FROM THEIR AUTHOR — what this instruction set declared at another set's
     * address. The row is documented on the address's page too (that is where a reader looks for
     * {@code /m/inst/as}); this is the page that states who provided it and which of ITS types the contract
     * is for, which is the fact an address can never carry.
     */
    private static String sectionContributed(final String instsetVid, final List<Inst> contributed,
                                             final Map<String, String> declaring, final Set<String> built) {
        if (contributed.isEmpty()) return "";
        return """
                <div class="container-xxl mb-4" id="defined">
                    <h3 class="text-primary mb-3">external definition <span class="pill-label badge bg-info">%d</span></h3>
                    <p class="text-muted instset-doc-small-code" style="max-width:1100px;">
                        inst definitions that override an external instruction set's definition
                        are stored in the corresponding instruction set.
                    </p>
                    %s
                </div>""".formatted(contributed.size(), DocsUtil.esc(instsetVid),
                                    instCards(instsetVid, new LinkedHashSet<>(contributed), declaring, built, true));
    }

    /**
     * THE INST CARDS — one card per operation name, one clickable signature per contract (polymorphism is
     * what makes one address hold many contracts).
     *
     * @param contributedSection true when rendering the AUTHOR's view: each row is an address elsewhere and
     *                           gets a link back to the page that owns it, instead of a "defined by" chip
     */
    private static String instCards(final String instsetVid, final Set<Inst> insts,
                                    final Map<String, String> declaring, final Set<String> built,
                                    final boolean contributedSection) {
        // Group by name
        final Map<String, List<Inst>> groups = new LinkedHashMap<>();
        for (final Inst inst : insts) {
            if (inst.tid() == null) continue;
            groups.computeIfAbsent(inst.tid().name(), _k -> new ArrayList<>()).add(inst);
        }

        final StringBuilder cards = new StringBuilder();
        for (final String name : groups.keySet().stream().sorted().toList()) {
            final List<Inst> group = groups.get(name);
            // THE BASE PATH IS THE OPERATION'S STABLE IDENTITY — one card per name, whatever contracts it
            // holds. A variant's full tid carries whichever dom/rng/args happened to sort first, which is
            // neither stable across runs nor linkable from another page.
            final fURI basePath = group.get(0).tid().basePath();
            final String gid = (contributedSection ? "defined-" : "") + vidToAnchor(basePath.toString());

            // Collect unique docs across polymorphic variants
            final List<Rec> uniqueDocs = new ArrayList<>();
            final Map<String, Integer> seenRaw = new HashMap<>();
            final Map<String, Integer> variantTab = new HashMap<>();
            for (final Inst inst : group) {
                final Rec doc = fetchInstDoc(inst);
                if (doc != null) {
                    final String raw = SER.write(doc);
                    if (!seenRaw.containsKey(raw)) {
                        seenRaw.put(raw, uniqueDocs.size());
                        uniqueDocs.add(doc);
                    }
                    variantTab.put(inst.tid().toString(), seenRaw.get(raw));
                }
            }

            // Render signatures — the UI serializer already renders a contract as `?rng<=dom(args)`, so the
            // text is used as it comes: string surgery on it cannot linkify (it prints short names) and,
            // with args in the tid, could only corrupt it. The row carries its OWN declared facets: laws are
            // keyed per CONTRACT, so two specializations of one operation can declare different ones.
            final StringBuilder sigs = new StringBuilder();
            for (final Inst inst : group) {
                final String sig = SER.write(inst);
                final int tabIdx = variantTab.getOrDefault(inst.tid().toString(), 0);
                final String tabId = gid + "-doc-" + tabIdx;
                sigs.append("""
                                    <div class="variant-row">
                                    <pre class="mb-1 clickable-signature" style="font-size:0.85rem;cursor:pointer;" \
                                    onclick="document.getElementById('%s-tab').click();\
                                    document.getElementById('%s').scrollIntoView({behavior:'smooth',block:'center'});">\
                                    <code class="language-mtron">%s</code>%s</pre>
                                    %s
                                    </div>
                                    """.formatted(tabId, tabId, DocsUtil.esc(sig),
                                                  provenanceChip(inst, instsetVid, declaring, built, contributedSection),
                                                  declarationLine(inst, built)));
            }

            // the header's dom=>rng is the FIRST variant's, which is arbitrary for a polymorphic operation —
            // on the author's view every variant states its own, so the header carries none
            final String typeSig = contributedSection ? "" : typeSignatureHtml(instsetVid, group.get(0));
            final String intended = contributedSection ? intendedFor(instsetVid, group) : "";
            cards.append("""
                                 <div class="card mb-3 instset-inst-card" id="%s">
                                     <div class="card-header d-flex justify-content-between align-items-center py-2 \
                                     text-light border-bottom border-secondary">
                                         <span>
                                             <span class="code text-primary fw-bold">%s</span>
                                             %s
                                         </span>
                                         <small class="text-muted code">%s</small>
                                     </div>
                                     <div class="card-body p-2">%s</div>
                                     %s
                                     %s
                                 </div>""".formatted(gid, DocsUtil.esc(name), typeSig, DocsUtil.esc(basePath.toString()),
                                                     sigs.toString(), intended, renderMultiDoc(uniqueDocs, gid, instsetVid)));
        }
        return cards.toString();
    }

    /**
     * THE CHIP A ROW NEEDS TO STAY CORRECT. On an address page: "defined by <set>", linking to the
     * declaring page's own section for that operation. On a declaring page: "address: <set>", linking to
     * the page that documents the address. A row this page both owns and declared gets nothing.
     */
    static String provenanceChip(final Inst inst, final String instsetVid,
                                 final Map<String, String> declaring, final Set<String> built,
                                 final boolean contributedSection) {
        final String anchor = vidToAnchor(inst.tid().basePath().toString());
        if (contributedSection) {
            final String home = extractInstset(inst.tid().toString());
            if (home.isEmpty() || home.equals(instsetVid)) return "";
            // THE ADDRESS IS NOT OURS, so it is drawn in red: this contract lives at that set's operation,
            // documented there, and only DECLARED here.
            final String red = "<span class=\"text-danger\">" + DocsUtil.esc(home) + "</span>";
            return built.contains(home)
                    ? " <a href=\"" + vidToFilename(home) + "#" + anchor + "\" class=\"badge bg-secondary text-decoration-none ms-1\""
                    + " title=\"this operation's address belongs to " + DocsUtil.esc(home) + "\">address: " + red + "</a>"
                    : " <span class=\"badge bg-secondary ms-1\" title=\"address " + DocsUtil.esc(home) + "\">address: " + red + "</span>";
        }
        final String declaredBy = declaring.getOrDefault(inst.tid().toString(), instsetVid);
        if (declaredBy.isEmpty() || declaredBy.equals(instsetVid)) return "";
        final String title = "defined by " + DocsUtil.esc(declaredBy) + " — documented there as well";
        final String label = "defined by " + DocsUtil.esc(DocsUtil.leafName(declaredBy));
        return built.contains(declaredBy)
                ? " <a href=\"" + vidToFilename(declaredBy) + "#defined-" + anchor + "\" class=\"badge bg-info text-decoration-none ms-1\""
                + " title=\"" + title + "\">" + label + "</a>"
                : " <span class=\"badge bg-info ms-1\" title=\"" + title + "\">" + label + "</span>";
    }

    /**
     * "FOR USE WITH" — the types THIS set introduced that the contributed contracts name in their signature.
     * Derived, not asserted: a dom/rng/argument whose owner is this set is exactly what the contract is for,
     * which is the half of the story an address cannot tell.
     */
    private static String intendedFor(final String instsetVid, final List<Inst> group) {
        final Set<String> owned = new LinkedHashSet<>();
        for (final Inst inst : group) {
            collectOwnedType(inst.dom(), instsetVid, owned);
            collectOwnedType(inst.rng(), instsetVid, owned);
            if (inst.args() instanceof Lst args)
                args.jvm().forEach(arg -> collectOwnedType(arg, instsetVid, owned));
        }
        if (owned.isEmpty()) return "";
        final String links = owned.stream()
                .map(vid -> "<a href=\"#" + vidToAnchor(vid) + "\" class=\"code text-primary\">"
                        + DocsUtil.esc(DocsUtil.leafName(vid)) + "::T</a>")
                .collect(Collectors.joining(", "));
        return """
                <div class="card-body border-top py-2">
                    <small class="text-muted">for use with %s</small>
                </div>""".formatted(links);
    }

    private static void collectOwnedType(final Obj obj, final String instsetVid, final Set<String> owned) {
        if (obj == null || !obj.isType() || obj.vid() == null) return;
        final String vid = obj.vid().toString();
        if (instsetVid.equals(extractInstset(vid))) owned.add(vid);
    }

    // ── Section: Rewrites ──────────────────────────────────────────────

    private static String sectionRewrites(final String instsetVid, final Set<Inst> rewrites) {
        if (rewrites.isEmpty()) return "";
        final StringBuilder cards = new StringBuilder();
        for (final Inst rw : rewrites.stream()
                .sorted(Comparator.comparing(a -> a.tid().name()))
                .toList()) {
            final String name = rw.tid().name();
            final String uri = rw.tid().toString();
            final String gid = vidToAnchor(rw.tid().basePath().toString());
            final String sig = SER.write(rw);
            final String sigBlock = !sig.isEmpty()
                    ? "<div class=\"card-body p-2\"><pre class=\"mb-0\"><code class=\"language-mtron\">"
                    + DocsUtil.esc(sig) + "</code></pre></div>" : "";
            final String typeSig = typeSignatureHtml(instsetVid, rw);
            final Rec doc = fetchDocByTid(rw);
            cards.append("""
                                 <div class="card mb-3" id="%s">
                                     <div class="card-header d-flex justify-content-between align-items-center py-2">
                                         <span>
                                             <span class="code text-warning fw-bold">%s</span>
                                             %s
                                         </span>
                                         <small class="text-muted code">%s</small>
                                     </div>
                                     %s
                                     %s
                                 </div>""".formatted(gid, DocsUtil.esc(name), typeSig, DocsUtil.esc(uri), sigBlock, renderDoc(doc, gid, instsetVid)));
        }
        return """
                <div class="container-xxl mb-4" id="rewrites">
                    <h3 class="text-primary mb-3">rewrites <span class="pill-label badge bg-warning text-dark">%d</span></h3>
                    %s
                </div>""".formatted(rewrites.size(), cards.toString());
    }

    // ── Section: Spaces ────────────────────────────────────────────────

    private static String sectionSpaces(final List<SpaceEntry> spaces, final String instsetVid) {
        if (spaces.isEmpty()) return "";
        final StringBuilder cards = new StringBuilder();
        for (final SpaceEntry sp : spaces.stream().sorted((a, b) -> a.name().compareTo(b.name())).toList()) {
            final String gid = vidToAnchor(sp.vid());
            final String spec = sp.typeSpec() != null && !sp.typeSpec().isEmpty()
                    ? "<div class=\"mt-2\"><pre class=\"mb-0\"><code class=\"language-mtron\">"
                    + DocsUtil.esc(sp.typeSpec()) + "</code></pre></div>" : "";
            final Type spaceType = sp.obj() != null && sp.obj().isType()
                    ? sp.obj().asType()
                    : sp.obj() != null ? sp.obj().type().asType() : null;
            LOG.info("space " + sp.name() + ": obj=" + (sp.obj() != null ? sp.obj().getClass().getSimpleName() : "null")
                             + " isType=" + (sp.obj() != null ? sp.obj().isType() : "null")
                             + " spaceType=" + (spaceType != null ? spaceType.vid() : "null"));
            final String spaceInstset = extractInstset(sp.vid());
            final String inheritedFields = spaceType != null
                    ? renderInheritedFields(spaceType, spaceInstset) : "";
            final Rec doc = fetchDocByVid(sp.obj());
            cards.append("""
                                 <div class="card mb-3" id="%s">
                                     <div class="card-header d-flex justify-content-between align-items-center py-2">
                                         <a href="%s" class="code text-primary fw-bold text-decoration-none">%s</a>
                                         <small class="text-muted code">%s</small>
                                     </div>
                                     %s
                                     %s
                                     %s
                                 </div>""".formatted(gid, vidToFilename(sp.vid()), DocsUtil.esc(sp.name()), DocsUtil.esc(sp.vid()),
                                                     spec, inheritedFields, renderDoc(doc, gid, instsetVid)));
        }
        return """
                <div class="container-xxl mb-4" id="spaces">
                    <h3 class="text-primary mb-3">spaces <span class="pill-label badge bg-info">%d</span></h3>
                    %s
                </div>""".formatted(spaces.size(), cards.toString());
    }

    // ── Section: Footer ────────────────────────────────────────────────

    private static String sectionFooter() {
        return """
                <div class="container-xxl py-3 text-center">
                    <hr class="border-secondary">
                    <small class="text-muted">
                        generated by metatron instset doc generator<br>
                        &copy; PhaseShift Studio, LLC
                    </small>
                </div>""";
    }

    /**
     * THE PAGE'S OWN SCROLL AND FILTER BEHAVIOUR — the section bar sticks directly under the site navbar
     * (which reveals itself past 300px of scroll) and marks the section the reader is in; the instruction
     * filter hides whole cards whose text does not carry the query. It lives in the generated page, not
     * the shared footer, so the reference pages own the behaviour and every other page is untouched.
     */
    static String sectionScript() {
        return """
                <script>
                (function () {
                    var bar = document.getElementById('instset-subnav');
                    if (!bar) return;
                    var navbar = document.querySelector('nav.navbar.sticky-top');
                    var links = Array.prototype.slice.call(bar.querySelectorAll('.instset-subnav-link'));
                    var sections = links.map(function (a) {
                        return {link: a, section: document.getElementById(a.getAttribute('data-target'))};
                    }).filter(function (s) { return !!s.section; });
                    function offset() {
                        var navH = navbar ? navbar.offsetHeight : 0;
                        bar.style.top = (window.scrollY > 300 ? navH : 0) + 'px';
                    }
                    function spy() {
                        var active = null;
                        for (var i = 0; i < sections.length; i++) {
                            if (sections[i].section.getBoundingClientRect().top <= 120) active = sections[i].link;
                        }
                        for (var j = 0; j < links.length; j++) links[j].classList.remove('active');
                        if (active) active.classList.add('active');
                    }
                    function update() { offset(); spy(); }
                    window.addEventListener('scroll', update, {passive: true});
                    window.addEventListener('resize', update);
                    update();

                    // THE INSTRUCTION FILTER — a card is matched by its own visible text, and hiding it
                    // (rather than removing it) keeps every anchor and tab handler working while leaving
                    // no gap: `hidden` is display:none. The count is in CONTRACTS, not names, because one
                    // card can hold several polymorphic variants, and that is the number the badge states.
                    var filter = document.getElementById('instset-inst-filter');
                    var count = document.getElementById('instset-inst-filter-count');
                    var cards = Array.prototype.slice.call(
                        document.querySelectorAll('#instructions .instset-inst-card'));
                    if (filter && cards.length) {
                        var total = cards.reduce(function (n, card) {
                            return n + card.querySelectorAll('.clickable-signature').length;
                        }, 0);
                        var apply = function () {
                            var query = filter.value.trim().toLowerCase();
                            var shown = 0;
                            cards.forEach(function (card) {
                                var hit = !query || card.textContent.toLowerCase().indexOf(query) !== -1;
                                card.hidden = !hit;
                                if (hit) shown += card.querySelectorAll('.clickable-signature').length;
                            });
                            if (count) count.textContent = 'showing ' + shown + ' of ' + total;
                        };
                        filter.addEventListener('input', apply);
                        filter.addEventListener('search', apply);
                        filter.addEventListener('keydown', function (event) {
                            if (event.key === 'Escape') {
                                filter.value = '';
                                apply();
                            }
                        });
                        apply();
                    }
                })();
                </script>""";
    }

    /**
     * WHEN THIS PAGE WAS WRITTEN — "November 12, 2026". The date is the BUILDING MACHINE's, because that
     * is the fact a reader wants when a page looks stale; the minute is noise for a doc that changes
     * once a day at most.
     */
    static String lastBuilt() {
        return ZonedDateTime.now().format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US));
    }

    // ── Documentation rendering ────────────────────────────────────────

    private static String renderMultiDoc(final List<Rec> docs, final String gid, final String instsetVid) {
        if (docs == null || docs.isEmpty()) return "";
        if (docs.size() == 1) return renderSingleDoc(docs.get(0), instsetVid);

        final StringBuilder pills = new StringBuilder();
        final StringBuilder contents = new StringBuilder();
        for (int i = 0; i < docs.size(); i++) {
            final String tabId = gid + "-doc-" + i;
            final String active = i == 0 ? "active" : "";
            final String show = i == 0 ? "show active" : "";
            pills.append("""
                                 <li class="nav-item" role="presentation">
                                     <button class="nav-link py-1 px-2 %s text-start h-100"
                                         id="%s-tab" data-bs-toggle="pill" data-bs-target="#%s"
                                         type="button" role="tab" aria-selected="%s"
                                         style="font-size:0.75rem;max-width:60px;">
                                         <i class="bi bi-info-circle me-1"></i> %d
                                     </button>
                                 </li>""".formatted(active, tabId, tabId, i == 0 ? "true" : "false", i + 1));
            contents.append("""
                                    <div class="tab-pane fade %s" id="%s" role="tabpanel" aria-labelledby="%s-tab">
                                        %s
                                    </div>""".formatted(show, tabId, tabId, renderSingleDoc(docs.get(i), instsetVid)));
        }

        return """
                <div class="card-body border-top p-0">
                    <ul class="nav nav-pills p-2 bg-dark" id="%s-pills" role="tablist">
                        <li class="nav-item disabled me-2">
                            <span class="nav-link disabled py-1 px-0 text-muted" style="font-size:0.75rem;">polymorph:</span>
                        </li>
                        %s
                    </ul>
                    <div class="tab-content" id="%s-content">
                        %s
                    </div>
                </div>""".formatted(gid, pills.toString(), gid, contents.toString());
    }

    /**
     * Render a single doc Rec, or nothing.
     */
    private static String renderDoc(final Rec doc, final String gid, final String instsetVid) {
        if (doc == null) return "";
        return renderSingleDoc(doc, instsetVid);
    }

    private static String renderSingleDoc(final Rec doc, final String instsetVid) {
        if (doc == null) return "";
        final StringBuilder parts = new StringBuilder();

        // Description — any leading [nominal]/[structural]/[mapper]/... badge renders as a chip
        final String desc = fieldStr(doc, "desc");
        if (desc != null && !desc.isEmpty()) {
            parts.append("""
                                 <div class="card-body border-top py-2">
                                     <p class="mb-0 text-light">%1$s %2$s</p>
                                 </div>""".formatted(specChips(desc), DocsUtil.esc(specRest(desc))));
        }

        // Signature (dom/rng) + args
        final String dom = fieldStr(doc, "dom");
        final String rng = fieldStr(doc, "rng");
        final boolean hasSig = (dom != null && !dom.isEmpty()) || (rng != null && !rng.isEmpty());
        final Obj argsObj = doc.at("args");
        final boolean hasArgs = argsObj != null && !argsObj.isNoObj() && argsObj instanceof Rec;

        if (hasSig || hasArgs) {
            final StringBuilder inner = new StringBuilder();
            if (hasSig) {
                final String domHtml = preLink(specRest(dom),
                                               "text-info", instsetVid);
                final String rngHtml = preLink(specRest(rng),
                                               "text-success", instsetVid);
                final String domChips = specChips(dom);
                final String rngChips = specChips(rng);
                final String sigLabel = hasArgs ? "<small class=\"text-muted fw-bold\">sig:</small>\n    " : "";
                inner.append(sigLabel)
                        .append(mathPre(domChips + domHtml + " <span class=\"text-light\">=&gt;</span> " + rngChips + rngHtml));
            }
            if (hasArgs) {
                final StringBuilder rows = new StringBuilder();
                for (final Map.Entry<Obj, Obj> e : ((Rec) argsObj).jvm().entrySet()) {
                    final String keyStr = SER.write(e.getKey());
                    final String valStr = SER.write(e.getValue());
                    final String keyHtml = preLink(keyStr, "text-light", instsetVid);
                    final String valHtml = preLink(valStr, "text-info", instsetVid);
                    rows.append("  ").append(keyHtml)
                            .append(" <span class=\"text-light\">=&gt;</span> ")
                            .append(valHtml).append("\n");
                }
                final String mtClass = hasSig ? " mt-2 d-block" : "";
                inner.append("<small class=\"text-muted fw-bold").append(mtClass).append("\">args:</small>\n")
                        .append("    ").append(mathPre(rows.toString()));
            }
            parts.append("<div class=\"card-body py-2\">\n    ").append(inner.toString()).append("\n</div>");
        }

        // Examples
        final Obj exObj = doc.at("example");
        if (exObj instanceof Lst lst && !lst.jvm().isEmpty()) {
            final String examples = lst.jvm().stream()
                    .map(e -> DocsUtil.esc(QCollection.Docs.renderExample(e)))
                    .collect(Collectors.joining("\n"));
            parts.append("""
                                 <div class="card-body border-top py-2">
                                     <small class="text-muted fw-bold">examples:</small>
                                     <pre><code class="language-mtron" style="padding:0 0.75rem 0 !important">%s</code></pre>
                                 </div>""".formatted(examples));
        }

        return parts.toString();
    }

    // ── Spec / form badges — "[nominal]", "[structural]", "[generic]", "[mapper]", ... ──

    private static final Pattern LEADING_SPEC = Pattern.compile("^\\[([a-z][a-z0-9_]*)\\]\\s*");

    /**
     * The doc strings of types and instructions are automatically prefixed with a spec or
     * form badge — {@code [nominal]}/{@code [structural]} on types, {@code [generic]} on
     * unspecified dom/rng sides, {@code [mapper]}/{@code [fork]}/... on instructions —
     * extract those leading {@code [word]} prefixes as highlighted chip spans.
     */
    static String specChips(final String text) {
        if (text == null) return "";
        final StringBuilder chips = new StringBuilder();
        String rest = text.stripLeading();
        while (!rest.isEmpty()) {
            final Matcher m = LEADING_SPEC.matcher(rest);
            if (!m.find()) break;
            final String name = m.group(1).toLowerCase();
            chips.append("<span class=\"spec-chip spec-").append(name)
                    .append("\">").append(name).append("</span> ");
            rest = rest.substring(m.end());
        }
        return chips.toString().stripTrailing();
    }

    /**
     * A doc string with its leading {@code [word]} badge prefixes removed — what remains is the prose.
     */
    static String specRest(final String text) {
        if (text == null) return "";
        String rest = text.stripLeading();
        while (!rest.isEmpty()) {
            final Matcher m = LEADING_SPEC.matcher(rest);
            if (!m.find()) break;
            rest = rest.substring(m.end());
        }
        return rest.stripLeading();
    }

    // ── Type signature HTML ────────────────────────────────────────────

    private static String typeSignatureHtml(final String instsetVid, final Inst inst) {
        final Type domain = inst.dom();
        final Type range = inst.rng();
        if (domain == null && range == null) return "";

        final StringBuilder sb = new StringBuilder("<span class=\"ms-1\">");
        if (domain != null) {
            final String domStr = domain.vid() != null ? domain.vid().toString() : domain.tid().toString();
            sb.append("<span class=\"instset-doc-small-code\">")
                    .append(typeLink(domStr, "text-info", "domain", instsetVid))
                    .append("</span>");
        }
        sb.append("<span class=\"text-muted mx-1\">=&gt;</span>");
        if (range != null) {
            final String rngStr = range.vid() != null ? range.vid().toString() : range.tid().toString();
            sb.append("<span class=\"instset-doc-small-code\">")
                    .append(typeLink(rngStr, "text-success", "range", instsetVid))
                    .append("</span>");
        }
        return sb.append("</span>").toString();
    }

    private static String typeLink(final String full, final String cssClass,
                                   final String tooltip, final String instsetVid) {
        if (full == null || full.isEmpty()) {
            return "<span class=\"code " + cssClass + "\">?</span>";
        }

        // Only linkify actual type references (start with /)
        if (!full.startsWith("/")) {
            return "<span class=\"code " + cssClass + "\">" + DocsUtil.esc(full) + "</span>";
        }

        String shortName = full.substring(full.lastIndexOf('/') + 1);
        String typeName = shortName;
        final String qlessName = typeName.contains("?") ? typeName.substring(0, typeName.indexOf('?')) : typeName;
        final String clessName = qlessName.contains("{") ? qlessName.substring(0, qlessName.indexOf('{')) : qlessName;

        String cardinality = "";
        if (typeName.contains("{")) {
            final String card = typeName.substring(typeName.indexOf('{') + 1, typeName.indexOf('}'));
            cardinality = switch (card) {
                case "*" -> "maybe some ";
                case "?" -> "maybe ";
                case "+" -> "some ";
                case "0" -> "noobj ";
                default -> "";
            };
        }

        if (clessName.equals(clessName.toUpperCase())) {
            return "<a href=\"#\" data-bs-toggle=\"tooltip\" title=\"" + cardinality + "generic " + tooltip
                    + "\" class=\"code " + cssClass + "\">" + DocsUtil.esc(shortName) + "</a>";
        }

        final String typeInstset = extractInstset(full);
        final String anchor = vidToAnchor(full);
        final String target;
        if (typeInstset != null && !typeInstset.isEmpty() && !typeInstset.equals(instsetVid)) {
            target = vidToFilename(typeInstset) + "#" + anchor;
        } else {
            target = "#" + anchor;
        }

        return "<a href=\"" + target + "\" data-bs-toggle=\"tooltip\" title=\""
                + cardinality + tooltip + "\" class=\"code " + cssClass + "\">" + DocsUtil.esc(shortName) + "</a>";
    }

    /**
     * Return true when {@code instsetVid} is the longest matching prefix
     * of {@code itemVid} among all known instset VIDs.
     * <p>
     * Example: item "/m/db/tble/rrow" owns to "/m/db/tble", not "/m".
     */
    static boolean owns(final String itemVid, final String instsetVid,
                        final Collection<String> allInstsetVids) {
        if (itemVid == null || itemVid.isEmpty()) return false;
        String best = "";
        for (final String candidate : allInstsetVids) {
            if (itemVid.equals(candidate) || itemVid.startsWith(candidate + "/")) {
                if (candidate.length() > best.length())
                    best = candidate;
            }
        }
        return best.equals(instsetVid);
    }

    // ========================================================================
    // INDEX PAGE
    // ========================================================================

    private static String generateIndexHtml(final List<Page> pages,
                                            final boolean websiteTemplate, final String depth) {
        final StringBuilder cards = new StringBuilder();
        for (final Page page : pages) {
            final Meta meta = page.meta();
            final String filename = vidToFilename(meta.vid());
            final String iconName = iconName(DocsUtil.leafName(meta.vid()));
            final String iconPath = depth + "/images/icons/space/" + iconName + "-icon.svg";

            // Fallback to a generated description if none is present
            final String desc;
            if (meta.desc() != null && !meta.desc().isEmpty() && !"null".equals(meta.desc())) {
                desc = meta.desc();
            } else {
                desc = autoDescription(meta.vid());
            }

            final int nTypes = page.types().size();
            final int nInsts = page.insts().size();
            final int nSpaces = page.spaces().size();
            final int nConsts = page.consts().size();
            final int nRewrites = page.rewrites().size();
            final int nContributed = page.contributed().size();

            cards.append("""
                                 <div class="col-xl-4 col-md-6">
                                     <a href="%s" class="text-decoration-none">
                                         <div class="instset-card card">
                                             <div class="card-body d-flex flex-column p-2">
                                                 <div class="d-flex align-items-center gap-2 mb-1">
                                                     <img src="%s" alt="" class="instset-card-icon"
                                                          onerror="this.style.display='none'">
                                                     <span class="code text-primary fw-bold instset-card-title">%s</span>
                                                 </div>
                                                 <p class="text-muted instset-card-desc">%s</p>
                                                 <div class="instset-card-stats">
                                                     <div><span class="stat-label">consts</span><span class="stat-val">%d</span></div>
                                                     <div><span class="stat-label">types</span><span class="stat-val">%d</span></div>
                                                     <div><span class="stat-label">spaces</span><span class="stat-val">%d</span></div>
                                                     <div><span class="stat-label">insts</span><span class="stat-val">%d</span></div>
                                                     <div><span class="stat-label">defined&nbsp;elsewhere</span><span class="stat-val">%d</span></div>
                                                     <div><span class="stat-label">rewrites</span><span class="stat-val">%d</span></div>
                                                 </div>
                                             </div>
                                         </div>
                                     </a>
                                 </div>""".formatted(filename, iconPath, DocsUtil.esc(meta.vid()), DocsUtil.esc(desc),
                                                     nConsts, nTypes, nSpaces, nInsts, nContributed, nRewrites));
        }

        final String content = """
                <div class="container-xxl py-3">
                    <div class="text-center mb-4">
                        <h1 class="text-primary glow-text">metatron</h1>
                        <p class="subtitle text-light">instruction set architectures</p>
                    </div>
                    <div class="row g-2">%s</div>
                    <div class="py-3 text-center mt-4">
                        <hr class="border-secondary">
                        <small class="text-muted">
                            metatron instset doc generator &mdash; last built %s<br>
                            &copy; PhaseShift Studio, LLC
                        </small>
                    </div>
                </div>""".formatted(cards.toString(), DocsUtil.esc(lastBuilt()));

        if (websiteTemplate) {
            final String header = SiteChrome.header(depth, "metatron instruction sets",
                                                    "    <link rel=\"stylesheet\" href=\"" + depth + "/css/instset_doc.css\">");
            final String footer = SiteChrome.footer(depth);
            if (!header.isEmpty() && !footer.isEmpty()) {
                return header + content + footer;
            }
        }

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>metatron instruction set reference</title>
                    <link rel="stylesheet" href="%s/css/metatron.css">
                    <link rel="stylesheet" href="%s/css/instset_doc.css">
                </head>
                <body>
                    <div class="container">%s</div>
                </body>
                </html>""".formatted(depth, depth, content);
    }

    /**
     * Map leaf-name to icon filename (without extension).
     */
    private static String iconName(final String leafName) {
        return switch (leafName) {
            case "m" -> "mtron";
            default -> leafName;
        };
    }

    /**
     * Generate a short description for an instruction set from its URI.
     */
    private static String autoDescription(final String vid) {
        final String name = DocsUtil.leafName(vid);
        return switch (name) {
            case "m" -> "the core instruction set containing base types and fundamental operations";
            case "sys" -> "system-level utilities, environment variables, and boot configuration";
            case "mach" -> "machine primitives: console, router, threading, and i/o";
            case "math" -> "arithmetic, trigonometry, statistics, time, sizes, and currency";
            case "web" -> "web server, mime-types, http handlers, web socket sessions, and mcp gateway";
            case "iot" -> "internet-of-things, mqtt messaging, home assistant, and device integration";
            case "llm" -> "large language models, agents, tool use, chat sessions, and model catalogs";
            case "tble" -> "relational database spaces: sqlite, mariadb, mysql, and postgresql backends";
            case "dcmnt" -> "document database spaces backed by mongodb, documentdb with collection schemas";
            case "grph" -> "graph database spaces via tinkerpop and janusgraph";
            case "rdf" -> "rdf triple and quad stores with sparql-backed spaces";
            case "vec" -> "vector spaces for embeddings, similarity search, and tensor operations";
            default -> "the " + name + " instruction set";
        };
    }

    // ========================================================================
    // SHARED UTILITIES
    // ========================================================================

    /**
     * Get the string value of a record field, or null if missing.
     */
    static String fieldStr(final Obj rec, final String field) {
        if (!(rec instanceof Rec r)) return null;
        final Obj val = r.at(field);
        if (val == null || val.isNoObj()) return null;
        return val instanceof Str s ? s.jvm() : SER.write(val);
    }

    /**
     * Extract the owning instset from a type URI by finding the longest
     * known instset VID that is a prefix of the URI.
     * Example: /m/web/space/httpspace/socket → /m/web (when /m/web is known).
     */
    static String extractInstset(final String uri) {
        if (uri == null || uri.isEmpty()) return "";
        if (ALL_INSTSET_VIDS == null || ALL_INSTSET_VIDS.isEmpty()) {
            // Fallback: strip the last path segment
            final String[] parts = uri.replaceAll("^/+", "").split("/");
            if (parts.length <= 1) return parts.length == 1 ? "/" + parts[0] : "";
            return "/" + String.join("/", java.util.Arrays.copyOf(parts, parts.length - 1));
        }
        // Longest matching known instset prefix
        String best = "";
        for (final String candidate : ALL_INSTSET_VIDS) {
            if (uri.equals(candidate) || uri.startsWith(candidate + "/")) {
                if (candidate.length() > best.length())
                    best = candidate;
            }
        }
        return best.isEmpty() ? "" : best;
    }

    /**
     * Strip !* or * prefixes from space reference strings.
     */
    static String resolveSpaceRef(final String ref) {
        if (ref == null) return "";
        String r = ref.strip();
        while (!r.isEmpty() && (r.charAt(0) == '!' || r.charAt(0) == '*'))
            r = r.substring(1);
        return r;
    }

    /**
     * Convert a VID to a filename: /m/mach → _m_mach.html
     */
    static String vidToFilename(final String vid) {
        return vid.replace("/", "_").replaceFirst("^_", "") + ".html";
    }

    /**
     * Convert a VID to an HTML-safe anchor ID.
     * /m/web/socket → __m__web__socket   (double-underscore for /)
     */
    static String vidToAnchor(final String vid) {
        if (vid == null || vid.isEmpty()) return "";
        return vid.replace("/", "__");
    }

    /**
     * Slim type link for {@code <pre>} contexts — no {@code .code} class so
     * it inherits the surrounding font size / family.
     */
    private static String preLink(final String full, final String cssClass, final String instsetVid) {
        if (full == null || full.isEmpty()) return "?";
        final String shortName = full.substring(full.lastIndexOf('/') + 1);
        if (shortName.equals(shortName.toUpperCase())) {
            // generic type placeholder — not linkable
            return "<span class=\"" + cssClass + "\">" + DocsUtil.esc(shortName) + "</span>";
        }
        final String instset = extractInstset(full);
        final String anchor = vidToAnchor(full);
        final String target;
        if (instset != null && !instset.isEmpty() && !instset.equals(instsetVid)) {
            target = vidToFilename(instset) + "#" + anchor;
        } else {
            target = "#" + anchor;
        }
        return "<a href=\"" + target + "\" class=\"" + cssClass + "\">" + DocsUtil.esc(shortName) + "</a>";
    }

    /**
     * The aligned prose {@code <pre>} block the sig/args display uses. Its
     * contents are prose — type descriptions often carry LaTeX as
     * {@code \(…\)} — but MathJax skips {@code <pre>} by default
     * ({@code options.skipHtmlTags}) and only descends into it where the
     * {@code mathjax_process} class ({@code options.processHtmlClass}) is
     * present. So the block is marked <em>only</em> when it actually carries math:
     * a plain block is left exactly as it was.
     */
    private static String mathPre(final String html) {
        final String math = html.contains("\\(") || html.contains("\\[") ? " mathjax_process" : "";
        return "<pre class=\"mb-0 text-bright" + math
                + "\" style=\"font-family:monospace;font-size:0.8em;\">" + html + "</pre>";
    }

}
