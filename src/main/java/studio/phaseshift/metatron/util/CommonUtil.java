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

package studio.phaseshift.metatron.util;

import org.apache.lucene.search.spell.LevenshteinDistance;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Highlighter;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.*;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.LST_TID;
import static studio.phaseshift.metatron.Tokens.ORDER;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.ID_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.POSET_FORM;
import static studio.phaseshift.metatron.isa.m.type.Rec.Helper.cleanMap;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

public final class CommonUtil {

    private static final Pattern INT_PATTERN = Pattern.compile("-?\\d+");
    private static final Pattern REAL_PATTERN = Pattern.compile("-?\\d+(\\.\\d+)");
    private static final Pattern HEX_PATTERN = Pattern.compile("0x[0-9a-fA-F]+");

    // rec key order: int keys ascending; every other key (ring/compound/uri/
    // noobj markers) gets a stable within-run identity slot — this comparator
    // never throws, never renders, never resolves tids (all dangerous to call
    // while the vm is mid-dispatch)
    public static final Comparator<Obj> REC_KEY_ORDER = CommonUtil::compareRecKey;

    public static Map<Obj, Obj> orderedRecMap(final Map<Obj, Obj> source) {
        final TreeMap<Obj, Obj> ordered = new TreeMap<>(REC_KEY_ORDER);
        ordered.putAll(source);
        return ordered;
    }

    // sort a rec by int keys — but ONLY recs whose every key is int (any
    // non-int key returns the rec untouched, preserving original lookup
    // semantics). called from normal code paths, never from a rec constructor.
    public static Obj orderIntRec(final Obj result, final Rec context) {
        if (!result.isRec())
            return result;
        final Rec rec = result.asRec();
        final List<Map.Entry<Obj, Obj>> entries = new ArrayList<>(rec.recValue().entrySet());
        try {
            entries.sort((e1, e2) -> Long.compare(((Number) e1.getKey().jvm()).longValue(), ((Number) e2.getKey().jvm()).longValue()));
        } catch (final Exception e) {
            return result;
        }
        final Map<Obj, Obj> ordered = new LinkedHashMap<>();
        entries.forEach(e -> ordered.put(e.getKey(), e.getValue()));
        return rec(ordered, context.tid(), context.vid());
    }

    private static int compareRecKey(final Obj a, final Obj b) {
        final boolean ai = a.isInt();
        final boolean bi = b.isInt();
        if (ai != bi)
            return ai ? -1 : 1;
        if (ai) {
            try {
                return Long.compare(((Number) a.jvm()).longValue(), ((Number) b.jvm()).longValue());
            } catch (final Exception e) {
                // ring/joint int: fall to the identity slot below
            }
        }
        final int h1 = System.identityHashCode(a);
        final int h2 = System.identityHashCode(b);
        return h1 == h2 ? 0 : Integer.compare(h1, h2);
    }

    // ========================================
    // User-regex guards
    // ========================================

    /**
     * Quantifier-over-quantified-group (eg "(a+)+") is the classic
     * catastrophic structure — the backtracking java regex engine then
     * recurses without bound against long text, and the resulting
     * StackOverflowError is an Error, so it blows through Exception
     * handling and takes the worker thread (and, before the ws server
     * and mcpServer Throwable nets, the whole server) down.
     */
    private static final Pattern NESTED_QUANTIFIER = Pattern.compile("\\([^()]*[+*?]\\)[+*]{1,2}");

    public static Pattern guardPattern(final String pattern) {
        if (NESTED_QUANTIFIER.matcher(pattern).find())
            throw MTronException.of("regex pattern rejected — nested quantifiers risk catastrophic backtracking: %s", pattern);
        return Pattern.compile(pattern);
    }

    public static boolean findSafely(final Pattern rx, final String text) {
        return withMatcher(rx, text, Matcher::find);
    }

    /**
     * Run a matcher body with a StackOverflowError net — a pathological
     * pattern (or pathologically long text) that slips the structure check
     * must become a named failure, never a raw SOR on the worker thread.
     */
    public static <R> R withMatcher(final Pattern pattern, final String text, final Function<Matcher, R> body) {
        return overflowNet(pattern, () -> body.apply(pattern.matcher(text)));
    }

    /**
     * {@code text.split(regex)} for a user regex: {@link Pattern#split(CharSequence)} under the same
     * StackOverflowError net as {@link #withMatcher}.
     */
    public static String[] splitSafely(final Pattern pattern, final String text) {
        return overflowNet(pattern, () -> pattern.split(text));
    }

    private static <R> R overflowNet(final Pattern pattern, final Supplier<R> body) {
        try {
            return body.get();
        } catch (final StackOverflowError e) {
            throw MTronException.of("regex overflowed (pathological pattern/text): %s", pattern);
        }
    }


    private CommonUtil() {
        // do nothing
    }

    @SafeVarargs
    public static <T> List<T> arrayList(final T... elements) {
        final List<T> list = new ArrayList<>();
        Collections.addAll(list, elements);
        return list;
    }

    public static <T> Tuple.Pair<T, Long> clock(final Supplier<T> supplier) {
        final long start = System.currentTimeMillis();
        final T result = supplier.get();
        final Long stop = System.currentTimeMillis() - start;
        return Tuple.Pair.with(result, stop);
    }


    public static Tuple.Pair<Obj, Long> clock(final Obj lhs, final Obj rhs) {
        final long start = System.currentTimeMillis();
        final Obj result = lhs.apply(rhs);
        final Long stop = System.currentTimeMillis() - start;
        return Tuple.Pair.with(result, stop);
    }

    public static String getTimeStamp(final Long currentTimeInMillis) {
        final LocalDateTime time = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(null == currentTimeInMillis ? System.currentTimeMillis() : currentTimeInMillis),
                java.time.ZoneId.systemDefault());
        final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH");
        return time.format(formatter);
    }

    public static String snakeCase(final String s) {
        return Arrays.stream(s.split("(?=[A-Z])")).map(String::toLowerCase).collect(Collectors.joining("_"));
    }

    public static void sleepThread(final long millis) {
        try {
            Thread.sleep(millis);
        } catch (final InterruptedException e) {
            if (BootLoader.BOOTING)
                return;
            throw MTronException.of(e);
        }
    }

    public static void close(final Object object) {
        try {
            // AutoCloseable covers both java.io.Closeable and java.sql.Connection
            // (which extends AutoCloseable via Wrapper, not via java.io.Closeable)
            if (object instanceof AutoCloseable)
                ((AutoCloseable) object).close();
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    public static int width(final String s) {
        return Arrays.stream(s.split("\n")).map(Highlighter::visualLength).max(Integer::compareTo).orElse(0);
    }


    public static <A, B> B nullOrElse(final A object, final Supplier<B> ifNull, final Function<A, B> ifNotNull) {
        if (null == object)
            return ifNull.get();
        return ifNotNull.apply(object);
    }

    public static String indent(final String s, final int spaces) {
        return Arrays.stream(s.split("\n")).map(r -> " ".repeat(spaces) + r).reduce("", (a, b) -> a + "\n" + b).substring(1);
    }

    private static <K, V> Map<K, V> mapBuilder(final Supplier<Map<K, V>> supplier, final Object... args) {
        if (args.length == 1 && args[0] instanceof Map) {
            final Map<K, V> map = supplier.get();
            map.putAll((Map<K, V>) args[0]);
            return map;
        }
        return IntStream.iterate(0, i -> i < args.length, i -> i + 2)
                .filter(i -> i + 1 < args.length)
                .boxed()
                .collect(Collectors.toMap(
                        i -> (K) args[i],
                        i -> (V) args[i + 1],
                        (a, b) -> b,
                        supplier
                ));
    }

    public static Obj loop(final Obj lhs, final Function<Obj, Obj> loopFunction, final int times) {
        Obj result = lhs;
        for (int i = 0; i < times; i++) {
            result = loopFunction.apply(result);
        }
        return result;
    }

    public static boolean isInt(final String s) {
        return null != s && INT_PATTERN.matcher(s).matches();
    }

    /**
     * A hex literal, {@code 0x} and one or more hex digits: {@code 0x23456}. The round trip's tag is written so, as the
     * last segment of the answer's vid, and the client's air lock strips a last segment that is one (Marko, 2026-11-22).
     */
    public static boolean isHex(final String s) {
        return null != s && HEX_PATTERN.matcher(s).matches();
    }

    public static boolean isReal(final String s) {
        return null != s && REAL_PATTERN.matcher(s).matches();
    }

    public static <T> Supplier<T> lambda(final Supplier<T> object) {
        return object;
    }

    public static int countLines(final String str) {
        final String[] lines = str.split("\r\n|\r|\n");
        return lines.length;
    }

    public static String removeQuotes(final String quotedString) {
        String unquotedString = quotedString.trim();
        while (unquotedString.startsWith("\"") || unquotedString.startsWith("'")) {
            unquotedString = unquotedString.substring(1);
        }
        while (unquotedString.endsWith("\"") || unquotedString.endsWith("'")) {
            unquotedString = unquotedString.substring(0, unquotedString.length() - 1);
        }
        return unquotedString;
    }

    public static String normalize(String concept) {
        if (concept == null || concept.isBlank()) return "";
        concept = concept.trim().toLowerCase();
        // Basic singularization
        if (concept.endsWith("ies") && concept.length() > 3) {
            concept = concept.substring(0, concept.length() - 3) + "y";
        } else if (concept.endsWith("es") && concept.length() > 2) {
            // Handle cases like "indexes" -> "index", "buses" -> "bus"
            // If it ends in "ses", "xes", "ches", "shes", we strip "es"
            if (concept.endsWith("ses") || concept.endsWith("xes") || concept.endsWith("ches") || concept.endsWith("shes")) {
                concept = concept.substring(0, concept.length() - 2);
            } else {
                // Default to stripping "s" if it ends in "es" but not one of the above?
                // e.g., "apples" -> "apple" (ends in es)
                concept = concept.substring(0, concept.length() - 1);
            }
        } else if (concept.endsWith("s") && !concept.endsWith("ss") && concept.length() > 1) {
            concept = concept.substring(0, concept.length() - 1);
        }
        return concept.replace(' ', '_').replace("'", "").replace("\"", "").replace("&", "and");
    }

    // =========================================================================
    // Spell correction
    // =========================================================================

    /**
     * Lucene Levenshtein distance — returns a normalized similarity score
     * between 0.0 (completely different) and 1.0 (identical).
     */
    private static final LevenshteinDistance LEVENSHTEIN = new LevenshteinDistance();

    /**
     * Common English words loaded lazily from {@code dictionary_en.txt}
     * on the classpath.  One word per line; lines starting with {@code #}
     * are comments.  Compatible with SCOWL-generated word lists — drop a
     * SCOWL {@code wl.txt} (size 60 or larger) at this resource path to
     * replace the built-in dictionary.
     */
    private static Set<String> COMMON_WORDS = null;

    private static synchronized Set<String> commonWords() {
        if (COMMON_WORDS == null) {
            final InputStream in = CommonUtil.class.getResourceAsStream("dictionary_en.txt");
            if (in == null) {
                throw MTronException.of(
                        "dictionary_en.txt not found on classpath — "
                                + "ensure src/main/resources is on the classpath and "
                                + "dictionary_en.txt is included in the build");
            }
            final Set<String> words = new HashSet<>();
            try (final BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    final String word = line.trim().toLowerCase();
                    if (!word.isEmpty() && !word.startsWith("#") && word.length() >= 4) {
                        words.add(word);
                    }
                }
            } catch (final IOException e) {
                throw MTronException.of("failed to read dictionary_en.txt: %s", e.getMessage());
            }
            COMMON_WORDS = Collections.unmodifiableSet(words);
            System.err.println("INFO: loaded " + COMMON_WORDS.size() + " words from dictionary_en.txt");
        }
        return COMMON_WORDS;
    }

    /**
     * Correct the spelling of a word against the built-in dictionary of
     * common English words loaded from {@code dictionary_en.txt}.
     * Returns the closest match within an edit-distance threshold, or the
     * original word if no correction is found.
     * <p>
     * Words shorter than 4 characters are returned unchanged — they are
     * too short for reliable correction.
     *
     * @param word the word to check
     * @return the corrected word, or the original if no correction is needed
     */
    public static String correctSpelling(final String word) {
        return correctSpelling(word, commonWords());
    }

    /**
     * Correct the spelling of a word against a provided dictionary.
     * Returns the closest dictionary entry within an edit-distance threshold,
     * or the original word if no close match is found.
     * <p>
     * Words shorter than 4 characters or already present in the dictionary
     * are returned unchanged.
     *
     * @param word       the word to check
     * @param dictionary the set of correctly-spelled words to match against
     * @return the corrected word, or the original if no correction is needed
     */
    public static String correctSpelling(final String word, final Set<String> dictionary) {
        if (word == null || word.isBlank() || dictionary == null || dictionary.isEmpty())
            return word;

        final String normalized = word.toLowerCase().trim();

        // Very short words are too prone to false positives
        if (normalized.length() < 4)
            return word;

        // Already in dictionary — no correction needed
        if (dictionary.contains(normalized))
            return word;

        String bestMatch = null;
        float bestScore = 0.0f;

        for (final String candidate : dictionary) {
            if (candidate.length() < 4) continue; // skip short dictionary entries too
            final float score = LEVENSHTEIN.getDistance(normalized, candidate.toLowerCase());
            if (score > bestScore) {
                bestScore = score;
                bestMatch = candidate;
                if (score >= 1.0f) break; // exact match, can't do better
            }
        }

        // Threshold: require at least 75% similarity.
        // For words of length 4, a single edit gives 0.75 — we accept that.
        // For longer words, even two edits still clears 0.75.
        if (bestMatch != null && bestScore >= 0.75f) {
            return bestMatch;
        }
        return word;
    }

    public static fURI mintUUID(final fURI baseURI) {
        final String uuid = UUID.randomUUID().toString().toLowerCase();
        return null == baseURI ? f(uuid) : baseURI.extend(uuid);
    }

    public static fURI mintShortUUID(final fURI baseURI, boolean retryIfCollision) {
        return mintShortUUID(baseURI, retryIfCollision, false);
    }

    /**
     * A short id under {@code baseURI}, optionally written as a hex literal: {@code 0xa3f91c2b}, the round trip's tag,
     * which rides an answer's vid as its last segment and which the client's air lock recognizes by {@link #isHex}
     * (Marko, 2026-11-22). The collision check reads the id as written.
     */
    public static fURI mintShortUUID(final fURI baseURI, final boolean retryIfCollision, final boolean prefixHexCode) {
        return mintShortUUID(baseURI, retryIfCollision, prefixHexCode, 8);
    }

    /** Mint a UUID prefix, checking the resulting address at the requested length. */
    public static fURI mintShortUUID(final fURI baseURI, final boolean retryIfCollision, final boolean prefixHexCode, final int length) {
        if (length < 1 || length > 8) throw MTronException.of("short UUID length must be between 1 and 8: %s", length);
        final long capacity = 1L << (4 * length);
        final long start = UUID.randomUUID().getMostSignificantBits() >>> (64 - 4 * length);
        for (long offset = 0; offset < capacity; offset++) {
            final String hex = HexFormat.of().toHexDigits((start + offset) % capacity, length);
            final String segment = prefixHexCode ? "0x" + hex : hex;
            final fURI shortId = null == baseURI || baseURI.equals(f("::")) ? f(segment) : baseURI.extend(segment);
            if (!retryIfCollision || Machine.read(shortId).isNoObj()) return shortId;
        }
        throw MTronException.of("all %s short UUIDs of length %s are occupied under %s", capacity, length, baseURI);
    }

    public static String clipString(final String string, final int maxLength, final boolean ellipses) {
        if (string.length() < maxLength)
            return string;
        return string.substring(0, maxLength) + (ellipses ? "..." : "");
    }

    public static String replaceGroups(String s, final String leftDelim, final String rightDelim,
                                       final Function<String, String> replaceFunction) {
        String ss = s;
        int start_pos = 0;
        while (true) {
            // Find the start delimiter
            start_pos = ss.indexOf(leftDelim, start_pos);
            if (start_pos == -1) {
                break; // No more delimiters found
            }
            // Find the end delimiter
            int end_pos = ss.indexOf(rightDelim, start_pos + leftDelim.length());
            if (end_pos == -1) {
                break; // No matching end delimiter found
            }
            // Extract the substring between the delimiters
            String substring = ss.substring(start_pos + leftDelim.length(), end_pos - (start_pos + leftDelim.length()));
            // Apply the replacement function
            String replacement = replaceFunction.apply(substring);
            // Replace the substring in the original string
            ss = ss.substring(0, start_pos) + replacement + ss.substring(end_pos - start_pos + rightDelim.length());
            // Update the start position to continue scanning
            start_pos = start_pos + replacement.length();
        }
        return ss;
    }

    public static String readResource(final Class<?> rootClass, final String resourcePath, String... replacements) {
        String s = readResource(rootClass, resourcePath).toString();
        for (int i = 0; i < replacements.length; i += 2)
            s = s.replace(replacements[i], replacements[i + 1]);
        return s;
    }

    public static StringBuilder readResource(final Class<?> rootClass, final String resourcePath) {
        final InputStream inputStream = rootClass.getResourceAsStream(resourcePath);
        final StringBuilder sb = new StringBuilder();
        if (inputStream != null) {
            try (final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            } catch (final IOException e) {
                throw MTronException.of(e);
            }
        } else {
            throw MTronException.of("resource file not found: %s", resourcePath);
        }
        return sb;
    }

    public static void copyDirectory(final Path from, final Path to) {
        try (final Stream<Path> fileTraversal = Files.walk(from)) {
            fileTraversal.forEach(sourcePath -> {
                try {
                    // Resolve the relative path in the destination
                    Path targetPath = to.resolve(from.relativize(sourcePath));
                    // Create parent directories if they don't exist
                    if (Files.isDirectory(sourcePath)) {
                        Files.createDirectories(targetPath);
                    } else {
                        Files.copy(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (final IOException e) {
                    throw MTronException.of(e);
                }
            });
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * Recursively delete a directory and all its contents.
     */
    public static void deleteDirectory(final Path dir) {
        try (final Stream<Path> fileTraversal = Files.walk(dir)) {
            fileTraversal.sorted(java.util.Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (final IOException e) {
                            throw MTronException.of(e);
                        }
                    });
        } catch (final IOException e) {
            throw MTronException.of(e);
        }
    }

    public static final String HEADER_SEPARATOR = "####################";
    public static final String HEADER_FILE = "./conf/ansi_headers.txt";

    public static String getHeader(final String headerFile, final String headerName, final boolean applyGraphitty) {
        try {
            final Map<String, String> headers = new HashMap<>();
            StringBuilder current = new StringBuilder();
            final BufferedReader input = new BufferedReader(new InputStreamReader(new FileInputStream(headerFile)));
            String headerTitle = null;
            while (input.ready()) {
                final String line = input.readLine().stripTrailing();
                if (line.startsWith(HEADER_SEPARATOR) && line.endsWith(HEADER_SEPARATOR)) {
                    if (null != headerTitle && !current.isEmpty()) {
                        headers.put(headerTitle, current.toString());
                    }
                    current = new StringBuilder();
                    headerTitle = line.replace(HEADER_SEPARATOR, "").trim();
                } else {
                    current.append(line).append("\n");
                }
            }
            input.close();
            if (!current.isEmpty())
                headers.put(headerTitle, current.toString());
            final String fetchHeaderTitle = null == headerName || headerName.isBlank() ?
                    new ArrayList<>(headers.keySet()).get(new Random().nextInt(headers.size())) : headerName;
            final String fetchHeader = headers.get(fetchHeaderTitle);
            if (null == fetchHeader)
                throw MTronException.of("<unknown header: " + fetchHeaderTitle + ">");
            return applyGraphitty ? Graphitty.string(fetchHeader) : fetchHeader.toString();
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    public static class LstCollector implements Collector<Obj, List<Obj>, Lst> {

        final fURI vid;
        final fURI tid;

        public LstCollector() {
            this.vid = null;
            this.tid = LST_TID;
        }

        public LstCollector(final fURI tid, final fURI vid) {
            this.tid = tid;
            this.vid = vid;
        }

        @Override
        public Supplier<List<Obj>> supplier() {
            return ArrayList::new;
        }

        @Override
        public BiConsumer<List<Obj>, Obj> accumulator() {
            return List::add;
        }

        @Override
        public BinaryOperator<List<Obj>> combiner() {
            return (a, b) -> {
                a.addAll(b);
                return a;
            };
        }

        @Override
        public Function<List<Obj>, Lst> finisher() {
            return m -> lst(m, this.tid, this.vid);
        }

        @Override
        public Set<Characteristics> characteristics() {
            return Set.of();
        }
    }

    public static class ListCollector implements Collector<Obj, List<Obj>, List<Obj>> {

        private static final ListCollector INSTANCE = new ListCollector();

        private ListCollector() {
            // do nothing
        }

        public static ListCollector single() {
            return INSTANCE;
        }

        @Override
        public Supplier<List<Obj>> supplier() {
            return ArrayList::new;
        }

        @Override
        public BiConsumer<List<Obj>, Obj> accumulator() {
            return List::add;
        }

        @Override
        public BinaryOperator<List<Obj>> combiner() {
            return (a, b) -> {
                a.addAll(b);
                return a;
            };
        }

        @Override
        public Function<List<Obj>, List<Obj>> finisher() {
            return m -> m;
        }

        @Override
        public Set<Characteristics> characteristics() {
            return Set.of();
        }
    }

    public static class MapCollector implements Collector<Rel, Map<Obj, Obj>, Map<Obj, Obj>> {

        private static final MapCollector INSTANCE = new MapCollector();

        private MapCollector() {
            // do nothing
        }

        public static MapCollector single() {
            return INSTANCE;
        }

        @Override
        public Supplier<Map<Obj, Obj>> supplier() {
            return LinkedHashMap::new;
        }

        @Override
        public BiConsumer<Map<Obj, Obj>, Rel> accumulator() {
            return (map, rel) -> map.put(rel.first(), rel.second());
        }

        @Override
        public BinaryOperator<Map<Obj, Obj>> combiner() {
            return (a, b) -> {
                a.putAll(b);
                return a;
            };
        }

        @Override
        public Function<Map<Obj, Obj>, Map<Obj, Obj>> finisher() {
            return m -> m;
        }

        @Override
        public Set<Characteristics> characteristics() {
            return Set.of();
        }
    }


    public static class RecCollector implements Collector<Rel, Map<Obj, Obj>, Rec> {

        final fURI vid;
        final fURI tid;
        final Supplier<Map<Obj, Obj>> mapSupplier;

        public RecCollector() {
            this(REC_TID, null, LinkedHashMap::new);
        }

        public RecCollector(final fURI tid, final fURI vid) {
            this(tid, vid, LinkedHashMap::new);
        }

        public RecCollector(final fURI tid, final fURI vid, final Supplier<Map<Obj, Obj>> mapSupplier) {
            this.tid = tid;
            this.vid = vid;
            this.mapSupplier = mapSupplier;
        }

        @Override
        public Supplier<Map<Obj, Obj>> supplier() {
            return this.mapSupplier;
        }

        @Override
        public BiConsumer<Map<Obj, Obj>, Rel> accumulator() {
            return (a, b) -> {
                if (b.jvm().get0().isNoObj()) return;   // no-match marker — never a rec key
                a.compute(b.jvm().get0(), (k, v) -> b.jvm().get1().isNoObj() ? v : (null == v ? b.jvm().get1().c(c -> c.mult(b.c())) : v.append(b.jvm().get1().c(c -> c.mult(b.c())))));
            };
        }

        @Override
        public BinaryOperator<Map<Obj, Obj>> combiner() {
            return (a, b) -> {
                a.putAll(b);
                return cleanMap(a);
            };
        }

        @Override
        public Function<Map<Obj, Obj>, Rec> finisher() {
            return m -> rec(m, this.tid, this.vid);
        }

        @Override
        public Set<Characteristics> characteristics() {
            return Set.of();
        }
    }

    public static <V> List<V> mutableList(final List<V> list) {
        return new ArrayList<>(list);
    }

    public static <V> List<V> mutableList(final V... args) {
        return mutableList(List.of(args));
    }


    public static <K, V> Map<K, V> mutableMap(final Map<K, V> map) {
        return new LinkedHashMap<>(map);
    }

    public static <K, V> Map<K, V> mutableMap(final Object... args) {
        return mapBuilder(LinkedHashMap::new, args);
    }

    public static <K, V> Map<K, V> immutableMap(final Object... args) {
        return Map.copyOf(mapBuilder(LinkedHashMap::new, args));
    }

    public static <K, V> Map<K, V> mutableOrderedMap(final Object... args) {
        return mapBuilder(LinkedHashMap::new, args);
    }

    public static <K, V> Map<K, V> immutableOrderedMap(final Object... args) {
        return Map.copyOf(mapBuilder(LinkedHashMap::new, args));
    }

    /* ================================================================
     * Spinner
     * ================================================================ */

    /**
     * A terminal spinner that animates while blocking work runs on another thread.
     * <pre>{@code
     *   final var spinner = CommonUtil.spinner("loading...");
     *   try {
     *       ... blocking work ...
     *   } finally {
     *       spinner.stop();
     *   }
     * }</pre>
     */
    public static Spinner spinner(final String message, final boolean rainbow) {
        return new Spinner(message, null, rainbow);
    }

    public static final class Spinner implements AutoCloseable {
        private static final Map<String, String[]> FRAMES = Map.of(
                "level", new String[]{"▁", "▃", "▄", "▅", "▆", "▇", "█", "▇", "▆", "▅", "▄", "▃"},
                "braille1", new String[]{"⢎⡰", "⢎⡡", "⢎⡑", "⢎⠱", "⠎⡱", "⢊⡱", "⢌⡱", "⢆⡱"},
                "braille2", new String[]{"⣾", "⣽", "⣻", "⢿", "⡿", "⣟", "⣯", "⣷"},
                "braille3", new String[]{"⠋", "⠙", "⠹", "⠸", "⢰", "⣰", "⣠", "⣄", "⣆", "⡆", "⠇", "⠏"},
                "kitt", new String[]{"▉", "▊", "▋", "▌", "▍", "▎", "▏", "▎", "▍", "▌", "▋", "▊", "▉"},
                "bounce1", new String[]{".", "_", "-", "'", "-", "_"},
                "bounce2", new String[]{".", "o", "O", "°", "O", "o"},
                "triangle", new String[]{"◣", "◤", "◥", "◢"});

        private static final long INTERVAL_MS = 120;
        private String message;

        private final AtomicBoolean running = new AtomicBoolean(true);
        private final Thread thread;

        private Spinner(final String message, final String frameStyle, final boolean rainbow) {
            this.message = message;
            final String[] frame = null == frameStyle || "random".equals(frameStyle) ?
                    FRAMES.values()
                            .stream()
                            .skip(new Random().nextInt(FRAMES.size()))
                            .findFirst()
                            .orElse(FRAMES.get("line")) : FRAMES.get(frameStyle);
            this.thread = new Thread(() -> {
                int idx = 0;
                String currentFrame = "";
                while (running.get()) {
                    currentFrame = frame[idx++ % frame.length];
                    System.out.print("\r" + (rainbow ? Graphitty.string(Graphitty.sillyPrint(currentFrame, rainbow, false)) : currentFrame) + " " + this.message);
                    //System.out.flush();
                    try {
                        Thread.sleep(INTERVAL_MS);
                    } catch (final InterruptedException e) {
                        break;
                    }
                }
                System.out.print(Graphitty.string("{{-X-}}") + "\r"); // overwrite with spaces, then return to col 0
                System.out.flush();
            }, "spinner for [" + CommonUtil.clipString(message, 20, false) + "]");
            this.thread.setDaemon(true);
            //  this.thread.start();
            ThreadExecutor.instance().execute(this.thread);
        }

        /**
         * Stop the animation and wait for the line to clear.
         */
        public void stop() {
            if (!running.getAndSet(false))
                return;
            this.thread.interrupt();
            try {
                this.thread.join(200);
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }

        /**
         * Convenience for try-with-resources.
         */
        @Override
        public void close() {
            stop();
        }

        public void setMessage(final String format, final Object... args) {
            this.message = format.formatted(args);
        }
    }

    /* ================================================================
     * Tree traversing
     * ================================================================ */

    /**
     * A node visited during a {@link #treeConsumer} traversal.
     *
     * @param uri        the full URI of this node
     * @param name       the last segment of the URI (display name)
     * @param obj        the object at this URI, or {@link NoObj#noobj()} if none
     * @param depth      0 = root
     * @param isLast     true if this node is the last child of its parent
     * @param childCount number of immediate children (0 = leaf)
     * @param xref       the canonical target URI when this node's stored value is an
     *                   auto pointer ({@code !*} / {@code !@}); null when it is a
     *                   plain value or when the raw value was not an auto pointer
     */
    public record TreeEntry(fURI uri, String name, Obj obj, int depth,
                            boolean isLast, int childCount, fURI xref) {
        public TreeEntry(final fURI uri, final String name, final Obj obj, final int depth,
                         final boolean isLast, final int childCount) {
            this(uri, name, obj, depth, isLast, childCount, null);
        }

        /**
         * @return true if this node has children to expand.
         */
        public boolean hasChildren() {
            return childCount > 0;
        }
    }

    /**
     * Traversal a metatron space tree depth-first.
     * <p>
     * Starting from {@code root}, each node's children are discovered by reading
     * the branch URI {@code uri.extend("+/")}, which returns {@link Rel Rel}
     * objects mapping each child's path below {@code uri} to its value.
     * <p>
     * The consumer receives nodes in DFS pre-order so that a {@code TreeWidget}
     * can reconstruct the visual tree structure from the sequence of
     * {@link TreeEntry#isLast} flags and {@link TreeEntry#depth} changes.
     *
     * @param root     the root URI to start from
     * @param maxDepth maximum levels to descend (0 = root only)
     * @param consumer receives each node as it is visited
     */
    public static void treeConsumer(final fURI root, final int maxDepth,
                                    final Consumer<TreeEntry> consumer) {
        treeConsumer(root, maxDepth, Set.of(), consumer);
    }

    /**
     * Traversal a metatron space tree depth-first with per-branch expansion.
     * <p>
     * Nodes in {@code forceExpand} have their children read even when
     * {@code depth >= maxDepth}, enabling selective deepening of specific
     * branches without expanding the entire tree.
     *
     * @param root        the root URI to start from
     * @param maxDepth    maximum levels to descend (0 = root only)
     * @param forceExpand URIs whose children should always be read
     * @param consumer    receives each node as it is visited
     */
    public static void treeConsumer(final fURI root, final int maxDepth,
                                    final Set<fURI> forceExpand,
                                    final Consumer<TreeEntry> consumer) {
        _treeTraversal(root, maxDepth, forceExpand, 0, true, null, consumer);
    }

    private static void _treeTraversal(final fURI uri, final int maxDepth,
                                  final Set<fURI> forceExpand,
                                  final int depth, final boolean isLast,
                                  final fURI xref, final Consumer<TreeEntry> consumer) {
        final Obj obj = Machine.read(uri);
        // Directories carry the trailing / (a branch); the display name is the last real
        // segment, so strip the branch marker before naming (keep the branch uri for navigation).
        final String name = uri.asNode().name();

        final List<fURI> childUris = new ArrayList<>();
        final Map<fURI, fURI> childXrefs = new HashMap<>();
        if (depth < maxDepth || forceExpand.contains(uri)) {
            // Read direct children via +/ on the specific parent URI: each child keyed below the parent (a branch
            // read keys its arrows below its head, Space.Helper.head), with the stored obj as is, so a child whose
            // value is an auto pointer (!* / !@) reveals its canonical target here with no extra reads.
            Machine.read(uri.extend("+/")).stream()
                    .map(Obj::asRel)
                    .forEach(rel -> {
                        final fURI childUri = uri.extend(rel.first().uriValue());
                        if (childUri.equals(uri) || childUri.hasPattern())
                            return;
                        childUris.add(childUri);
                        Obj.Helper.getAutoPointer(rel.secondDirect()).ifPresent(target -> childXrefs.put(childUri, target));
                    });
            childUris.sort(Comparator.comparing(f -> f.asNode().name()));
        }

        consumer.accept(new TreeEntry(uri, name, obj, depth, isLast, childUris.size(), xref));

        for (int i = 0; i < childUris.size(); i++) {
            _treeTraversal(childUris.get(i), maxDepth, forceExpand, depth + 1,
                    i == childUris.size() - 1, childXrefs.get(childUris.get(i)), consumer);
        }
    }

    public static class ObjProjectionComparator implements Comparator<Obj> {

        private final Obj selector;

        private ObjProjectionComparator(final Obj selector) {
            this.selector = selector;
        }

        public static final ObjProjectionComparator of(final Obj projection) {
            return new ObjProjectionComparator(projection);
        }

        @Override
        public int compare(final Obj o1, final Obj o2) {
            // WHAT THE PROJECTION ANSWERS IS ORDERED AS ANY OBJ IS: by the order its type declares
            return ObjComparator.single().compare(this.selector.apply(o1), this.selector.apply(o2));
        }
    }

    /**
     * THE ORDER A TYPE DECLARES (Marko, 2026-12-02): each obj is read through the projection its type's {@code poset}
     * states in its {@code ?decq} (the {@code order} role), and the two readings are compared as the jvm values they
     * are: {@code id()} for a carrier ordered as itself (int, real, str, bool), {@code as(int::T)} for a datetime, which
     * orders by its instant whatever its zone, and {@code id()} for a uri, whose fURI compareTo is its order of
     * specificity (Marko, 2026-12-24). A type that declares no order cannot be compared, so a comparison or a sort of one
     * fails rather than answer an order its values do not have. Two types of one carrier meet in one first (Marko,
     * 2026-12-13): an hour and a minute compare as hours.
     */
    public static class ObjComparator implements Comparator<Obj> {

        private static final ObjComparator INSTANCE = new ObjComparator();

        public static ObjComparator single() {
            return INSTANCE;
        }

        private ObjComparator() {
//do nothing
        }

        @Override
        public int compare(final Obj o1, final Obj o2) {
            // AN ORDER IS ONE TYPE'S: two carriers share none, though each may project to an int (a datetime's epoch
            // millis is no int's peer). The type is read at its base path, as its declaration is keyed: a member of
            // point coefficient two (int{2}::1) is an int
            final fURI t1 = o1.tid().basePath();
            final fURI t2 = o2.tid().basePath();
            if (t1.equals(t2))
                return compare(declared(t1), o1, o2);
            // A REFINEMENT'S OWN ORDER STAYS ITS OWN (2026-12-24): a value of a carrier and a value of a refinement that
            // declares an order of its own share none, as a datetime orders by its instant and a uri by its specificity,
            // so no comparison or sort reads the one order on one pair and the other on the next; they shared none before
            // uri declared its order. Two refinements still meet in one, and so does a refinement ordered as its carrier is
            if (ownOrder(o1, t1, o2, t2) || ownOrder(o2, t2, o1, t1))
                throw MTronException.of("%s and %s share no order", T(t1), T(t2));
            // ...BUT TWO TYPES OF ONE CARRIER MEET IN ONE (Marko, 2026-12-13: an hour and a minute normalize to one time
            // and order): one side is taken into the other's type (Inst.Helper.align), so 90 minutes is an hour and a
            // half, before 26 hours. A pair meets the same way whichever end hands it in, in the type whose path sorts
            // first, else in the other, so a sort reads one order
            final boolean flip = t1.toString().compareTo(t2.toString()) > 0;
            final Obj first = loose(flip ? o2 : o1);
            final Obj second = loose(flip ? o1 : o2);
            final Obj[] met = met(first, second, t1, t2);
            final int order = compare(declared(met[1].tid().basePath()), met[0], met[1]);
            return flip ? -order : order;
        }

        /**
         * TWO VALUES IN ONE TYPE ({@link Inst.Helper#align}): the second taken into the first's type, else the first
         * into the second's, else the two share no order
         */
        private static Obj[] met(final Obj first, final Obj second, final fURI t1, final fURI t2) {
            final Obj into = Inst.Helper.align(first, second, false);
            if (!into.isFail())
                return new Obj[]{first, into};
            final Obj back = Inst.Helper.align(second, first, false);
            if (!back.isFail())
                return new Obj[]{back, second};
            throw MTronException.of("%s and %s share no order", T(t1), T(t2));
        }

        /**
         * THE VALUES IN ORDER, EACH READ ONCE (2026-12-31): a sort of n values compares some n log n pairs, and a pair
         * of one type compares what its type's order reads each value as. So a sort reads each value once, and compares
         * the readings, and a pair of two types meets as the comparator meets it ({@link #compare}): the order is the
         * comparator's, as kmerge, sup and inf read it. Ties go by written form, as a bag has no first, save values
         * sorted by a projection, which is applied once to each, and which keep their order on a tie.
         */
        public static List<Obj> sorted(final List<Obj> values, final Obj projection) {
            if (values.size() < 2)
                return values;
            final boolean projected = !projection.isNoObj();
            final Readings readings = new Readings(projected ? values.stream().map(projection::apply).toList() : values);
            final Integer[] positions = new Integer[values.size()];
            for (int i = 0; i < positions.length; i++)
                positions[i] = i;
            Arrays.sort(positions, (a, b) -> {
                final int order = readings.compare(a, b);
                return 0 != order || projected ? order : values.get(a).toString().compareTo(values.get(b).toString());
            });
            final List<Obj> sorted = new ArrayList<>(positions.length);
            for (final Integer position : positions)
                sorted.add(values.get(position));
            return sorted;
        }

        /**
         * the values of a sort, each read once under its own type's order, read when a pair of its type is first
         * compared
         */
        private static final class Readings {

            private final List<Obj> values;
            private final fURI[] types;
            private final Comparable<Object>[] read;
            private final Map<fURI, Inst> orders = new HashMap<>();

            private Readings(final List<Obj> values) {
                this.values = values;
                this.types = new fURI[values.size()];
                this.read = new Comparable[values.size()];
                for (int i = 0; i < this.types.length; i++)
                    this.types[i] = values.get(i).tid().basePath();
            }

            private int compare(final int a, final int b) {
                return this.types[a].equals(this.types[b]) ? this.reading(a).compareTo(this.reading(b)) :
                        INSTANCE.compare(this.values.get(a), this.values.get(b));
            }

            private Comparable<Object> reading(final int position) {
                if (null == this.read[position]) {
                    final Inst order = this.orders.computeIfAbsent(this.types[position], ObjComparator::declared);
                    this.read[position] = ObjComparator.reading(order, loose(this.values.get(position)));
                }
                return this.read[position];
            }
        }

        /** Whether the carrier's value meets a refinement of that carrier which declares an order other than the carrier's. */
        private static boolean ownOrder(final Obj carrier, final fURI carrierType, final Obj refined, final fURI refinedType) {
            if (!carrierType.equals(carrier.baseTypeID().basePath()) || !carrierType.equals(refined.baseTypeID().basePath()))
                return false;
            final Inst own = TheoryHelper.inst(T(refinedType), POSET_FORM, ORDER);
            return !own.isNoObj() && !own.equals(TheoryHelper.inst(T(carrierType), POSET_FORM, ORDER));
        }

        private static Inst declared(final fURI type) {
            final Inst order = TheoryHelper.inst(T(type), POSET_FORM, ORDER);
            if (order.isNoObj())
                throw MTronException.of("%s declares no order", T(type));
            return order;
        }

        /**
         * ONE COPY AT NO ADDRESS, what a member is read through. Its point coefficient is no part of its order
         * ({@code second{2}::3.0} is three seconds), and an order that casts (a datetime's {@code as(int::T)}) runs its
         * type's constructor, which builds its copy at the vid the obj carries and so writes it there
         * ({@link Obj.Helper#objCheckAndSave(Obj)}), where a comparison writes nothing. A unit obj with no vid is read as
         * it is.
         */
        private static Obj loose(final Obj obj) {
            return null == obj.vid() && obj.c().isOne() ? obj : obj.clone().self(obj.jvm(), obj.tid().one(), null);
        }

        /**
         * TWO OBJS UNDER ONE ORDER: the projection applied to each, once, and the two readings compared as the jvm values
         * they are. {@code id()} answers the obj itself, so a carrier ordered as itself is read without running the
         * projection. Once is the point: a projection may answer a value of the type it orders ({@code neg()} keeps an
         * int refinement's tid), which a second reading would turn back.
         */
        public static int compare(final Inst order, final Obj o1, final Obj o2) {
            return reading(order, o1).compareTo(reading(order, o2));
        }

        /**
         * what {@code order} reads {@code obj} as: the jvm value it projects, the obj's own under {@code id()}
         */
        private static Comparable<Object> reading(final Inst order, final Obj obj) {
            final Object value = (ID_INST_TID.equals(order.tid().basePath()) ? obj : order.apply(obj)).jvm();
            if (!(value instanceof Comparable))
                throw MTronException.of("%s is not comparable", value);
            return (Comparable<Object>) value;
        }
    }
}
