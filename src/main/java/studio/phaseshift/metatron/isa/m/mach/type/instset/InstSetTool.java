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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.space.fsSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

/** Validates a filesystem instruction set package and exercises it in a disposable copy. */
public final class InstSetTool {
    private static final GraphittyLogger LOG = Graphitty.log(InstSetTool.class);
    private static final String HEADER_TYPE =
            "rec::T[?[instset=>uri::T,{?}prefix=>uri::T,{?}author=>uri::T,desc=>str::T,{?}test=>uri::T]]";
    private static final String FILES = "instsetfiles:";

    private InstSetTool() {}

    public record Report(fURI instset, List<String> warnings, long testsPassed) {
        public Report {
            warnings = List.copyOf(warnings);
        }
    }

    /** Verify one package using the instruction set address as the suffix of its directory path. */
    public static Report verify(final Path directory) throws IOException {
        return verifyDirectory(directory.toAbsolutePath().normalize(), null);
    }

    /** Verify a package whose instruction set address is relative to a known package root. */
    public static Report verify(final Path root, final Path directory) throws IOException {
        final Path base = root.toAbsolutePath().normalize();
        final Path packagePath = directory.toAbsolutePath().normalize();
        if (!packagePath.startsWith(base) || packagePath.equals(base))
            throw MTronException.of("%s is not a package below %s", packagePath, base);
        return verifyDirectory(packagePath, base.relativize(packagePath));
    }

    private static Report verifyDirectory(final Path directory, final Path relative) throws IOException {
        if (null == directory.getFileName() || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
            throw MTronException.of("expected a package directory: %s", directory);
        final String name = directory.getFileName().toString();
        final Path source = directory.resolve(name + ".instset.mtron");
        requireFile(source);
        final var parsed = mParser.m_source_header().parse(Files.readString(source));
        if (parsed.isFailure())
            throw MTronException.of("invalid module header in %s: %s", source, parsed.getMessage());
        final mParser.SourceHeader header = parsed.get();
        if (!header.present() || !header.metadata().test(Machine.parse(HEADER_TYPE)))
            throw MTronException.of("expected a module header matching %s in %s", HEADER_TYPE, source);
        final Rec metadata = header.metadata();
        final fURI instset = metadata.atDirect(uri(INSTSET)).uriValue();
        if (!instset.isAbsolute() || instset.hasScheme() || instset.hasHost() || instset.hasMachine()
                || instset.hasQ() || instset.hasPattern() || instset.hasBranches() || instset.isBranch())
            throw MTronException.of("expected an absolute package path for instset in %s: %s", source, instset);
        final Path declared = Path.of("", instset.segments().toArray(String[]::new));
        if (declared.getNameCount() == 0
                || (null == relative ? !directory.endsWith(declared) : !relative.equals(declared)))
            throw MTronException.of("instset %s does not match package directory %s", instset, directory);

        final List<String> warnings = new ArrayList<>();
        for (final String field : List.of(PREFIX, "author", TEST))
            if (metadata.atDirect(uri(field)).isNoObj()) warnings.add("missing header field " + field);
        if (optionalDirectory(directory, "doc", warnings)) {
            requireFile(directory.resolve("doc").resolve(name + ".doc.md"));
            requireFile(directory.resolve("doc").resolve(name + ".doc.html"));
        }
        final boolean hasTests = optionalDirectory(directory, TEST, warnings);
        if (hasTests) requireFile(directory.resolve(TEST).resolve(name + ".test.mtron"));
        final boolean runTests = hasTests && !metadata.atDirect(uri(TEST)).isNoObj();
        final long passed = exercise(directory, source.getFileName().toString(), name, instset, runTests, warnings);
        warnings.forEach(warning -> LOG.warn("%s: %s", directory, warning));
        return new Report(instset, warnings, passed);
    }

    private static long exercise(
            final Path directory, final String filename, final String name, final fURI instset,
            final boolean runTests, final List<String> warnings) throws IOException {
        final Path temporary = Files.createTempDirectory("metatron-instset-");
        try {
            final Path copy = temporary.resolve(name);
            copyWithoutDocumentation(directory, copy);
            final Rec tests = ModuleSource.inFrame(() -> {
                fsSpace.of(copy.getFileSystem(), rec(
                        uri(PATTERN), uri(FILES + "#"),
                        uri(QPROC), lst(QCollection.mimeQ()),
                        uri(ROUTE), rec(uri(FILES), uri(f(copy.toString())))),
                        f("~::mem/space/instsetfiles"));
                final fURI source = f(FILES + filename);
                final Obj generated = MDoc.run(rec(uri("module"), uri(source), uri("output"), uri(FILES + "doc/")));
                if (generated.isFail()) throw generated.asFail().asException();
                return runTests ? MTest.run(source) : rec();
            });
            final String markdown = Files.readString(copy.resolve("doc").resolve(name + ".doc.md"));
            final String html = Files.readString(copy.resolve("doc").resolve(name + ".doc.html"));
            if (!markdown.startsWith("# " + name + "\n") || !markdown.contains("`" + instset + "`")
                    || !html.startsWith("<!doctype html>") || !html.contains(HTMLMarkdownSerializer.toHTML(markdown)))
                throw MTronException.of("invalid regenerated documentation for %s", directory);
            if (!runTests) return 0;
            if (tests.atDirect(uri("failed")).intValue() != 0)
                throw MTronException.of("module tests failed in %s: %s", directory, tests.atDirect(uri(FORMAT)));
            if (!tests.atDirect(uri(WIRE)).asRec().atDirect(uri("friendly")).boolValue())
                warnings.add("instruction set is not wire friendly: " + tests.atDirect(uri(WIRE)));
            return tests.atDirect(uri("passed")).intValue();
        } finally {
            CommonUtil.deleteDirectory(temporary);
        }
    }

    private static void copyWithoutDocumentation(final Path source, final Path target) throws IOException {
        try (final var tree = Files.walk(source)) {
            for (final Path path : tree.toList()) {
                final Path relative = source.relativize(path);
                if (relative.startsWith("doc")) continue;
                final Path output = target.resolve(relative);
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(output);
                else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) Files.copy(path, output);
            }
        }
    }

    private static boolean optionalDirectory(final Path packagePath, final String name, final List<String> warnings) {
        final Path path = packagePath.resolve(name);
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return true;
        if (!Files.notExists(path)) throw MTronException.of("expected a directory: %s", path);
        warnings.add("missing " + name + "/ directory");
        return false;
    }

    private static void requireFile(final Path path) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw MTronException.of("missing package file: %s", path);
    }
}
