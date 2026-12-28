package studio.phaseshift.metatron.util;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.q.QProcIntegrationTest;
import studio.phaseshift.metatron.furi.q.TypeQTest;
import studio.phaseshift.metatron.isa.Sugar;
import studio.phaseshift.metatron.isa.m.ai.llm.llmInstSetTest;
import studio.phaseshift.metatron.isa.m.db.vec.vecInstSetTest;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mInstSetCases;
import studio.phaseshift.metatron.isa.m.mInstSetTest;
import studio.phaseshift.metatron.isa.m.mParserTest;
import studio.phaseshift.metatron.isa.m.mach.machInstSetTest;
import studio.phaseshift.metatron.isa.m.math.mathInstSetTest;
import studio.phaseshift.metatron.isa.m.parse.CodeParseTest;
import studio.phaseshift.metatron.isa.m.parse.InstParseTest;
import studio.phaseshift.metatron.isa.m.sys.sysInstSetTest;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializerTest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Extracts training data from @ParameterizedTest/@CsvSource annotated methods
 * and converts them into a JSONL format suitable for Unsloth fine-tuning.
 */
public class UnslothTrainingDatasetExtractor {

    private static final GraphittyLogger LOG = new GraphittyLogger(UnslothTrainingDatasetExtractor.class);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // Lowercased raw class name → display-friendly name for instruction derivation
    private static final Map<String, String> RENAME = Map.of(
            "threadexecutor", "virtual",
            "tinkergrphspace", "grphspace",
            "furiawareindexedschema", "tblespace",
            "scoringinstresolver", "inst",
            "firstfindinstresolver", "inst"
    );

    // Tracks how many times each rename key was applied during extraction
    private static final Map<String, Integer> RENAME_COUNT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Directive prepended to every entry's {@code instruction} field (a system-style prefix).
     * Empty by default — the model is trained as a general mtron/metatron assistant, and the
     * assistant persona is supplied at inference time via the system prompt rather than baked
     * into the training data. Override at runtime with {@code -Dmtron.training.directive="..."}.
     */
    private static final String INSTRUCTION_DIRECTIVE = System.getProperty(
            "mtron.training.directive", ""
    );

    static String[] targetClasses() {
        return new String[]{
                //BootLoaderCLITest.class.getCanonicalName(),
                //TokenMapperTest.class.getCanonicalName(),
                //DataPathTest.class.getCanonicalName(),
                //cIntTest.class.getCanonicalName(),
                //fURITest.class.getCanonicalName(),
                QProcIntegrationTest.class.getCanonicalName(),
                TypeQTest.class.getCanonicalName(),
                //dcmntSpaceTest.class.getCanonicalName(),
                //TinkerGrphSpaceTest.class.getCanonicalName(),
                llmInstSetTest.class.getCanonicalName(),
                mInstSetTest.class.getCanonicalName(),
                mInstSetCases.class.getCanonicalName(),
                mParserTest.class.getCanonicalName(),
                CodeParseTest.class.getCanonicalName(),
                InstParseTest.class.getCanonicalName(),
                BoolTest.class.getCanonicalName(),
                CodeTest.class.getCanonicalName(),
                FailTest.class.getCanonicalName(),
                InstTest.class.getCanonicalName(),
                IntTest.class.getCanonicalName(),
                LstTest.class.getCanonicalName(),
                NoObjTest.class.getCanonicalName(),
                ObjsTest.class.getCanonicalName(),
                RealTest.class.getCanonicalName(),
                RecTest.class.getCanonicalName(),
                RelTest.class.getCanonicalName(),
                StrTest.class.getCanonicalName(),
                TypeTest.class.getCanonicalName(),
                UriTest.class.getCanonicalName(),
                //LazyObjsTest.class.getCanonicalName(),
                //ObjJavaSerializerTest.class.getCanonicalName(),
                //ObjSQLSerializerTest.class.getCanonicalName(),
                sysInstSetTest.class.getCanonicalName(),
                machInstSetTest.class.getCanonicalName(),
                //fsSpaceTest.class.getCanonicalName(),
                mathInstSetTest.class.getCanonicalName(),
                //ThreadExecutorTest.class.getCanonicalName(),
                //fURIAwareIndexedSchemaTest.class.getCanonicalName(),
                //tbleInstSetTest.class.getCanonicalName(),
                vecInstSetTest.class.getCanonicalName(),
                //ObjHTMLSerializerTest.class.getCanonicalName(),
                ObjJSONSerializerTest.class.getCanonicalName(),
                //ObjMarkdownSerializerTest.class.getCanonicalName(),
                //CommonUtilTest.class.getCanonicalName(),
                //MTronExceptionTest.class.getCanonicalName(),
        };
    }

    public static void main(String[] args) {
        final String[] targetClasses = targetClasses();
        // Methods to skip during extraction: "SimpleClassName.methodName"
        final Set<String> ignoreTestMethods = Set.of(
                // "BootLoaderCLITest.someFlakyTest",
                // "mInstSetTest.someSlowTest"
        );

        List<Training.Entry> dataset = new ArrayList<>();
        List<ClassStats> allStats = new ArrayList<>();
        int failedClasses = 0;

        LOG.info("=== Starting extraction from %d test classes ===%n", targetClasses.length);

        for (String className : targetClasses) {
            try {
                Class<?> clazz = Class.forName(className);
                ClassStats stats = extractFromClass(clazz, dataset, ignoreTestMethods);
                allStats.add(stats);
                // Track rename row counts
                String renameKey = renameKey(clazz);
                if (renameKey != null && RENAME.containsKey(renameKey)) {
                    RENAME_COUNT.merge(renameKey, stats.rowsExtracted, Integer::sum);
                }
                LOG.info("  %s: %d methods, %d @PT, %d rows",
                        clazz.getSimpleName(),
                        stats.totalMethods,
                        stats.parameterizedTestCount,
                        stats.rowsExtracted);
            } catch (ClassNotFoundException e) {
                failedClasses++;
                LOG.info("  NOT FOUND: %s", className);
            }
        }

        // ── Meta-knowledge entries about mtron ──
        addMetaKnowledge(dataset);

        // ── Declarative knowledge from the language reference docs ──
        addReferenceKnowledge(dataset);

        final Path outputPath = Paths.get(System.getProperty("user.dir"), ".metatron/skills/mtron/assets", "mtron_training_dataset.jsonl");
        final byte[] jsonl = writeJsonl(dataset, outputPath);
        final Path manifestPath = writeManifest(outputPath, jsonl, dataset.size());

        // ── Summary ──
        int totalMethods = allStats.stream().mapToInt(s -> s.totalMethods).sum();
        int totalPT = allStats.stream().mapToInt(s -> s.parameterizedTestCount).sum();
        int totalRows = allStats.stream().mapToInt(s -> s.rowsExtracted).sum();
        int totalIgnored = allStats.stream().mapToInt(s -> s.methodsIgnored).sum();
        int totalSkipped = allStats.stream().mapToInt(s -> s.rowsSkipped).sum();
        int classesWithData = (int) allStats.stream().filter(s -> s.rowsExtracted > 0).count();
        int classesEmpty = (int) allStats.stream().filter(s -> s.rowsExtracted == 0).count();

        LOG.none("==============================================\n");
        LOG.none("          EXTRACTION SUMMARY REPORT           \n");
        LOG.none("==============================================\n");
        LOG.none("  Classes targeted:         %4d\n", targetClasses.length);
        LOG.none("  Classes loaded:           %4d\n", allStats.size());
        LOG.none("  Classes failed:           %4d\n", failedClasses);
        LOG.none("  Classes with data:        %4d\n", classesWithData);
        LOG.none("  Classes empty:            %4d\n", classesEmpty);
        LOG.none("  Total methods scanned:    %4d\n", totalMethods);
        LOG.none("  @ParameterizedTest meth:  %4d\n", totalPT);
        LOG.none("  Methods ignored:          %4d\n", totalIgnored);
        LOG.none("  Rows extracted:           %4d\n", totalRows);
        LOG.none("  Rows skipped (col mismatch):%4d\n", totalSkipped);
        LOG.none("  Dataset entries written:  %4d\n", dataset.size());
        if (!RENAME.isEmpty()) {
            LOG.none("----------------------------------------------\n");
            LOG.none("  Name remappings:\n");
            RENAME.forEach((from, to) -> {
                int count = RENAME_COUNT.getOrDefault(from, 0);
                LOG.info("    %s -- %d renamed --> %s\n", from, count, to);
            });
        }
        LOG.none("----------------------------------------------\n");
        LOG.none("  Output: %s\n", outputPath);
        LOG.none("  Manifest: %s\n", manifestPath);
        LOG.none("==============================================\n");
    }

    /**
     * Derives a domain-specific instruction from the test class name.
     * <p>
     * InstSet tests (e.g. mathInstSetTest) → "using the /math instruction set"
     * Type tests (e.g. StrTest, IntTest) → "involving str type operations"
     * Fallback → generic mtron evaluation prompt.
     */
    /**
     * Extracts the rename-map key from a test class: strips {@code Test} or {@code InstSetTest}
     * suffix and lowercases. Returns {@code null} if the class doesn't match expected naming.
     */
    private static String renameKey(Class<?> clazz) {
        String name = clazz.getSimpleName();
        if (name.endsWith("InstSetTest"))
            return name.substring(0, name.length() - "InstSetTest".length()).toLowerCase();
        if (name.endsWith("Test"))
            return name.substring(0, name.length() - "Test".length()).toLowerCase();
        return null;
    }

    private static void addMetaKnowledge(List<Training.Entry> dataset) {
        final String INSTR = "Answer this question about the mtron language and metatron virtual machine accurately and concisely.";
        // ── Core identity ──
        dataset.add(new Training.Entry(INSTR,
                "what is mtron?",
                "mtron is the functional programming language of the metatron vm, a distributed data-oriented computing system built in Java. mtron expressions navigate typed spaces via URI-based paths. It supports mono types (int, real, str, bool, uri, bytes), poly types (rec, lst), and call types (inst, code). Operations include .select(), .where(), .count(), .plus(), .as(), and path traversal with wildcards (+ for single segment, # for multi-segment).",
                null
        ));
        dataset.add(new Training.Entry(INSTR,
                "What is the Metatron VM?",
                "Metatron is a distributed data-oriented computing language and virtual machine. It uses Spaces as fundamental data containers, Instruction Sets (InstSets) for domain-specific operations, and a universal type system called Obj. The VM is booted via BootLoader and instruction sets are discovered through SPI. Key instruction domains include /m (core language), /m/mach (machine/IO), /m/web (HTTP/WebSocket), /m/db/grph (graph DB), /m/db/tble (SQL), /m/math (math), and /m/db/vec (vectors).",
                null
        ));
        // ── Type system ──
        dataset.add(new Training.Entry(INSTR,
                "What types exist in mtron?",
                "mtron has three categories of types. Mono types: bool (true/false), int (integers), real (floating point), str (strings), uri (uniform resource identifiers), bytes (binary data). Poly types: rec (records/maps with key-value pairs), lst (lists/sequences). Call types: inst (instructions with domain/range), code (executable code blocks). Types are structural and Turing Complete using [?predicate] refinement. Base types have tid == vid (e.g. int::T@int).",
                null
        ));
        dataset.add(new Training.Entry(INSTR,
                "What is the difference between tid and vid in mtron?",
                "In mtron, every Obj has a tid (Type ID) and vid (Value ID). For a type: vid is the type's name (e.g. 'nat') and tid is its refinement (e.g. 'int' giving int::T[?>0]@nat). For a value: vid is the value's location in space (e.g. nat::29@/usr/marko/age) and tid is the type constraining it. tid == vid for base types, creating loops in the identifier chain.",
                null
        ));
        // ── Expressions and evaluation ──
        dataset.add(new Training.Entry(INSTR,
                "How do you evaluate a mtron expression?",
                "mtron expressions are evaluated by navigating typed spaces. Use *<uri> to dereference (read from a space) and <uri> -> <obj> to reference (write). Instructions follow the pattern inst?rng<=dom(args){code}. Expressions support method chaining: {int{10}::1}.plus(_) evaluates to int{10}::2. The la-palette uses .== for selection/mutation and =?= for verification across Rec, Str, Uri, and Lst types.",
                null
        ));
        // ── Common operations ──
        dataset.add(new Training.Entry(INSTR,
                "What are common mtron operators and operations?",
                "Common mtron operations include: .select(predicate) to filter records, .where(predicate) for conditional filtering, .count() to count elements, .plus(x) for addition, .as(type) for type casting, outE()/inE() for graph edge traversal, /+/ for wildcard single-segment navigation, /#/ for multi-segment wildcards, >> for projection, -> for assignment, and * for dereference. Records use {key=>value, ...} syntax and lists use [a,b,c] syntax.",
                null
        ));
        // ── Spaces ──
        dataset.add(new Training.Entry(INSTR,
                "What are Spaces in mtron?",
                "Spaces are the fundamental data containers in Metatron. They implement rec::T and are registered in the Router upon construction (automatic when extending AbstractSpace). Spaces are read/written via URI paths: *<uri> dereferences and <uri> -> <obj> references. Key space types include memSpace (in-memory), fsSpace (filesystem), tble spaces (SQL databases), grph spaces (TinkerPop graph), dcmnt spaces (document stores), and vec spaces (vectors). Spaces can be linked via rel::T relations.",
                null
        ));
        // ── Capability ──
        dataset.add(new Training.Entry(INSTR,
                "Can you help me write mtron code?",
                "Yes. I can evaluate mtron expressions, explain mtron syntax and type semantics, help write mtron queries for graph traversal (TinkerPop/Gremlin-style), SQL queries via tble spaces, vector operations, and general Metatron VM programming. I understand mtron's URI-based navigation, type system with mono/poly/call types, instruction sets, space architecture, and the la-palette symmetry pattern for structural selection and verification.",
                null
        ));
        // ── Sugar reference + training pairs (generated from mInstSet.sugars()) ──
        final String SUGAR_TO = "Convert this mtron sugar expression to its desugared form";
        final String SUGAR_FROM = "Convert this mtron desugared call to its sugar form";
        try {
            mInstSet isa = new mInstSet();
            for (final Sugar s : isa.sugars()) {
                String token = s.getStartToken().trim();
                String instName = s.getInstChain().getFirst().name();

                // Build sugar form and desugared examples from Sugar metadata
                String sugarEx, desugEx;
                switch (s.getPosition()) {
                    case WRAP -> {
                        // _/ a \_  ↔  a.within()   OR   a._/ b \_  ↔  a.within(b)
                        sugarEx = "a._/ b \\_".replace("_/", s.getStartToken().trim())
                                .replace("\\_", s.getEndToken().trim());
                        desugEx = "a." + instName + "(b)";
                    }
                    case INFIX -> {
                        // a & b  ↔  a.and(b)
                        sugarEx = "a" + s.getStartToken() + "b";
                        desugEx = "a." + instName + "(b)";
                    }
                    case PREFIX -> {
                        if (s.getArgCount() == 0) {
                            // Standalone tokens like _, ^* vs postfix like ;, >-, >>
                            boolean standalone = token.equals("_") || token.equals("^*");
                            sugarEx = standalone ? token : "a " + token;
                            desugEx = standalone ? instName + "()" : "a." + instName + "()";
                        } else {
                            // Check if token is a true prefix (binds left, e.g. * a → mult(a))
                            boolean isPrefix = token.startsWith("*") || token.equals("|");
                            if (isPrefix) {
                                sugarEx = token + " a";
                                desugEx = instName + "(a)";
                            } else {
                                // a + b  ↔  a.plus(b)
                                sugarEx = "a " + token + " b";
                                desugEx = "a." + instName + "(b)";
                            }
                        }
                    }
                    default -> {
                        sugarEx = token;
                        desugEx = instName + "()";
                    }
                }

                // Reference: what is this sugar?
                dataset.add(new Training.Entry(INSTR,
                        "What is the mtron sugar operator '" + token + "'?",
                        "'" + token + "' is sugar for " + instName + "(). Example: " + sugarEx + " → " + desugEx,
                        null));
                // Training pair: sugar → desugar
                dataset.add(new Training.Entry(SUGAR_TO, sugarEx, desugEx, null));
                // Training pair: desugar → sugar (skip for multi-inst chains — too ambiguous)
                if (s.getInstChain().size() == 1) {
                    dataset.add(new Training.Entry(SUGAR_FROM, desugEx, sugarEx, null));
                }
            }
            LOG.info("  Sugar entries generated: %d sugars", isa.sugars().size());
        } catch (Exception e) {
            LOG.warn("  Could not extract sugars: %s", e.getMessage());
        }
    }

    /**
     * Adds declarative knowledge entries generated from the mtron reference markdown
     * docs — one entry per top-level ({@code ##}) section, framed as a question whose
     * answer is the (cleaned) section body. This gives the model verbal knowledge of
     * the language, complementing the procedural expression→result entries.
     */
    private static void addReferenceKnowledge(List<Training.Entry> dataset) {
        final String INSTR = "Answer this question about the mtron language and metatron virtual machine accurately and concisely.";
        final String[] QUESTIONS = {
                "What is %s in mtron?",
                "Explain the mtron concept: %s.",
                "Tell me about %s in mtron.",
                "Define %s as used in mtron."
        };
        final List<String> files = List.of(
                "docs/website/skills/mtron/references/m-instset-mtron.md",
                "docs/website/skills/mtron/references/type-system-mtron.md",
                "docs/website/skills/mtron/references/tble-instset-mtron.md",
                "docs/website/skills/mtron/references/math-instset-mtron.md",
                "docs/website/skills/mtron/references/sys-instset-mtron.md",
                "docs/website/skills/mtron/references/web-instset-mtron.md",
                "docs/website/skills/mtron/SKILL.md"
        );
        int count = 0;
        for (final String file : files) {
            final String md;
            try {
                md = Files.readString(Paths.get(System.getProperty("user.dir"), file));
            } catch (final IOException e) {
                LOG.warn("  Could not read reference file %s: %s", file, e.getMessage());
                continue;
            }
            // Split on top-level (##) sections. Element 0 is the frontmatter + H1 + intro — skip it.
            final String[] sections = md.split("(?m)^## ");
            for (int i = 1; i < sections.length; i++) {
                final String[] parts = sections[i].split("\n", 2);
                if (parts.length < 2) continue;
                final String title = cleanReferenceTitle(parts[0]);
                if (title.equalsIgnoreCase("references")) continue;  // skip the SKILL.md index section
                final String body = cleanReferenceBody(parts[1]);
                if (title.isEmpty() || body.isEmpty()) continue;
                final String question = String.format(QUESTIONS[count % QUESTIONS.length], title);
                dataset.add(new Training.Entry(INSTR, question, body, null));
                count++;
            }
        }
        LOG.info("  Reference knowledge entries generated: %d", count);
    }

    /**
     * Strips a leading "N. " section number and markdown from a section title.
     */
    private static String cleanReferenceTitle(String title) {
        String t = title.trim().replaceFirst("^\\d+\\.\\s*", "");
        t = t.replace("**", "").replace("`", "");
        return t.trim();
    }

    /**
     * Cleans a section body: drops fences, sub-header markers, bold, links, and trailing rules.
     */
    private static String cleanReferenceBody(String body) {
        String b = body;
        b = b.replaceFirst("(?s)\\s*---\\s*$", "");            // trailing horizontal rule
        b = b.replaceAll("```[a-zA-Z_]*\\s*", "");             // code fence markers (keep code)
        b = b.replaceAll("(?m)^.*[\\u2500-\\u257F\\u22EE-\\u22F1].*\\R?", "");  // drop ASCII-art diagram lines
        b = b.replaceAll("(?m)^#{3,4}\\s*", "");               // ### / #### sub-header markers
        b = b.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");  // markdown links -> text
        b = b.replace("**", "").replace("__", "");             // bold
        b = b.replace("`", "");                                // inline code delimiters
        return b.trim();
    }

    static ClassStats extractFromClass(Class<?> clazz, List<Training.Entry> dataset, Set<String> ignoreTestMethods) {
        int totalMethods = 0;
        int ptCount = 0;
        int methodsIgnored = 0;
        int rowsExtracted = 0;
        int rowsSkipped = 0;
        String simpleName = clazz.getSimpleName();

        final Method[] methods = clazz.getDeclaredMethods();
        // Reflection order is unspecified; sort so that two regenerations agree byte for byte.
        Arrays.sort(methods, Comparator.comparing(Method::getName).thenComparingInt(Method::getParameterCount));

        for (Method method : methods) {
            totalMethods++;
            if (method.isAnnotationPresent(ParameterizedTest.class)) {
                ptCount++;
                final String methodKey = simpleName + "." + method.getName();
                if (ignoreTestMethods.contains(methodKey)) {
                    methodsIgnored++;
                    LOG.warn("  SKIPPED (ignore list): %s", methodKey);
                    continue;
                }
                // A disabled test asserts nothing, so its rows carry no verified expectation.
                if (method.isAnnotationPresent(Disabled.class) || clazz.isAnnotationPresent(Disabled.class)) {
                    methodsIgnored++;
                    LOG.warn("  SKIPPED (@Disabled): %s", methodKey);
                    continue;
                }

                CsvSource csv = method.getAnnotation(CsvSource.class);
                if (csv != null) {
                    final Training.Extractor.Extraction extraction = Training.Extractor.from(method, csv);
                    dataset.addAll(extraction.entries());
                    rowsExtracted += extraction.entries().size();
                    rowsSkipped += extraction.skipped();
                }
            }
        }

        return new ClassStats(totalMethods, ptCount, rowsExtracted, rowsSkipped, methodsIgnored);
    }

    /**
     * Renders the corpus as JSONL bytes and writes it atomically. The same bytes are hashed into
     * the manifest, so a model can be tied to the exact corpus it was trained on.
     */
    private static byte[] writeJsonl(List<Training.Entry> entries, Path path) {
        final StringBuilder jsonl = new StringBuilder();
        for (Training.Entry entry : entries) {
            final String instruction = INSTRUCTION_DIRECTIVE.isEmpty()
                    ? entry.instruction()
                    : INSTRUCTION_DIRECTIVE + "\n\n" + entry.instruction();
            jsonl.append(new Training.Entry(instruction, entry.input(), entry.output(), entry.sourceMethod()).toJson())
                    .append('\n');
        }
        final byte[] bytes = jsonl.toString().getBytes(StandardCharsets.UTF_8);
        writeAtomically(path, bytes);
        return bytes;
    }

    /**
     * Writes the artifact's identity next to it: content hash, size, entry count and the rule that
     * selected instructions. {@code generatedAt} is deliberately the only non-reproducible field,
     * and it lives here rather than in the corpus.
     */
    static Path writeManifest(final Path dataset, final byte[] bytes, final int entries) {
        final Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("artifact", dataset.getFileName().toString());
        manifest.put("sha256", sha256(bytes));
        manifest.put("bytes", bytes.length);
        manifest.put("entries", entries);
        manifest.put("instructionSelection", "Math.floorMod(hash(method#row), templates)");
        manifest.put("generatedAt", Instant.now().toString());
        // Derived from the artifact name, so `X.jsonl` -> `X.manifest.json` for both the full
        // corpus and the verified one.
        final String name = dataset.getFileName().toString().replace(".jsonl", "") + ".manifest.json";
        final Path manifestPath = dataset.resolveSibling(name);
        writeAtomically(manifestPath, GSON.toJson(manifest).getBytes(StandardCharsets.UTF_8));
        return manifestPath;
    }

    static void writeAtomically(final Path target, final byte[] bytes) {
        try {
            Files.createDirectories(target.getParent());
            final Path tmp = Files.createTempFile(target.getParent(), ".mtron-dataset", ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (final IOException e) {
            throw MTronException.of("could not write %s: %s", target, e.getMessage());
        }
    }

    static String sha256(final byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (final NoSuchAlgorithmException e) {
            throw MTronException.of("SHA-256 unavailable: %s", e.getMessage());
        }
    }

    static class ClassStats {
        final int totalMethods;
        final int parameterizedTestCount;
        final int rowsExtracted;
        final int rowsSkipped;
        final int methodsIgnored;

        ClassStats(int totalMethods, int parameterizedTestCount, int rowsExtracted, int rowsSkipped, int methodsIgnored) {
            this.totalMethods = totalMethods;
            this.parameterizedTestCount = parameterizedTestCount;
            this.rowsExtracted = rowsExtracted;
            this.rowsSkipped = rowsSkipped;
            this.methodsIgnored = methodsIgnored;
        }
    }
}
