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
import static studio.phaseshift.metatron.isa.m.mInstSet.MTEST_TEST_TID;
import static studio.phaseshift.metatron.isa.m.mTypes.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/** Runs an instruction set's mtron test cases and reports their results and wire round trips. */
public final class MTest {

    private static final fURI MTEST = M_ISA_TID.extend("mtest");
    private static final String MODULE = "module";
    private static final String CASES = "cases";
    private static final String EXPECT = "expect";
    private static final String ACTUAL = "actual";
    private static final String PASSED = "passed";
    private static final String FAILED = "failed";
    private static final String FRIENDLY = "friendly";

    private MTest() {}

    public static Type type() {
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MTEST, "an instruction set module's test configuration")
                .isaPredicate(rec(uri(MODULE), URI_TYPE))
                .create();
    }

    public static Inst instruction() {
        return InstBuilder.build()
                .tid(M_ISA_INST_TID.extend(RUN))
                .dom(MTEST)
                .rng(REC_TID)
                .argLst()
                .desc("run a module's tests and report its mtron wire serialization checks")
                .body((lhs, inst) -> MTronException.wrap(
                        () -> run(lhs.asRec().atDirect(uri(MODULE)).uriValue())))
                .create();
    }

    public static Rec run(final fURI address) {
        final Machine parent = Machine.current();
        if (!ModuleSource.isModule(address)) {
            final Rec declaration = ModuleSource.readInstSet(address);
            final Rec suite = readSuite(address);
            return ModuleSource.inFrame(() -> run(address, InstSet.declare(declaration), suite, parent));
        }
        final ModuleSource module = ModuleSource.read(address);
        return ModuleSource.inFrame(() -> run(module, module.mount(), parent));
    }

    static Rec run(final ModuleSource module, final InstSet isa, final Machine parent) {
        return report(module.address(), isa, testCases(module, parent), parent);
    }

    static Rec readSuite(final fURI address) {
        final fURI source = address.extend(TEST);
        final Obj suite = Machine.read(source);
        final Obj type = Machine.read(MTEST_TEST_TID);
        if (!(type instanceof Type testType) || !suite.test(testType))
            throw MTronException.of("expected a test suite at %s: %s", source, suite);
        return suite.asRec();
    }

    static Rec run(final fURI address, final InstSet isa, final Rec suite, final Machine parent) {
        final fURI source = address.extend(TEST);
        final List<Rec> cases = suite.jvm().entrySet().stream()
                .map(entry -> runCase(entry.getKey(), source, entry.getValue()))
                .toList();
        return report(address, isa, cases, parent);
    }

    private static Rec report(
            final fURI address, final InstSet isa, final List<Rec> cases, final Machine parent) {
        final long passed = cases.stream()
                .filter(result -> result.atDirect(uri(PASSED)).boolValue())
                .count();
        final Map<Obj, Obj> fields = mutableMap(
                uri(INSTSET), uri(isa.vid()),
                uri(MODULE), uri(address),
                uri(CASES), lst(cases.stream().map(Obj.class::cast)),
                uri(TOTAL), jnt(cases.size()),
                uri(PASSED), jnt(passed),
                uri(FAILED), jnt(cases.size() - passed),
                uri(WIRE), wireReport(isa, parent));
        fields.put(uri(FORMAT), str(format(rec(fields), false)));
        return rec(fields);
    }

    static List<fURI> testSources(final ModuleSource module, final Machine parent) {
        final Obj selector = module.metadata().atDirect(uri(TEST));
        if (!selector.isNoObj() && !selector.isUri())
            throw MTronException.of("module test metadata must be a relative URI: %s", selector);
        final fURI tests = selector.isNoObj() ? f("test/#") : selector.uriValue();
        if (tests.hasScheme() || tests.hasHost() || !tests.isRelative())
            throw MTronException.of("test paths are relative to the module: %s", tests);
        final fURI pattern = module.address().retract(1).extend(tests);
        // Read the directory's lazy tree, then fetch only selected files as bytes.
        // A # read would walk the leaves of the files' values, not the files.
        // Count the literal path components, including the empty component that introduces a peer's local scheme.
        final fURI head = pattern.path(pattern.path().stream()
                .takeWhile(step -> !"+".equals(step) && !"#".equals(step))
                .toList());
        // The caller owns the module address and its peer connections. Tests execute in the suite frame.
        final Obj directory = pattern.hasPattern() ? Machine.Helper.evalAt(parent, () -> Machine.read(head)) : noobj();
        final Stream<fURI> files = pattern.hasPattern() ? testFiles(head, directory) : Stream.of(pattern);
        final fURI match = pattern.hasHost() ? pattern.localize() : pattern;
        return files.filter(file ->
                        file.name().endsWith(".test.mtron") && (file.hasHost() ? file.localize() : file).test(match))
                .sorted(Comparator.comparing(fURI::toString))
                .toList();
    }

    private static List<Rec> testCases(final ModuleSource module, final Machine parent) {
        final List<Rec> cases = new ArrayList<>();
        for (final fURI path : testSources(module, parent)) {
            final Obj value = Machine.Helper.evalAt(parent, () -> Machine.read(ModuleSource.asBytes(path)));
            final Obj fileName = uri(f(path.name().replaceFirst("[.]test[.]mtron$", "")));
            if (!value.isBytes()) {
                cases.add(result(fileName, path, false, noobj(), value, "unable to read test source bytes"));
                continue;
            }
            final String source = new String(value.asBytes().jvm().array(), StandardCharsets.UTF_8);
            ModuleSource.inFrame(() -> {
                // a test file is a value, read as one: its typed expectations constructed (?proto, Marko 2026-12-26)
                final Obj parsed;
                try {
                    parsed = ObjmtronSerializer.parse(source);
                } catch (final RuntimeException e) {
                    cases.add(result(fileName, path, false, noobj(), noobj(), "cannot parse test source: " + e));
                    return noobj();
                }
                if (!parsed.isRec()) {
                    cases.add(result(fileName, path, false, noobj(), parsed, "expected a test record"));
                } else if (parsed.asRec().jvm().isEmpty()) {
                    cases.add(result(fileName, path, false, noobj(), parsed, "empty test suite"));
                } else if (parsed.asRec().jvm().containsKey(uri(RUN))) {
                    cases.add(runCase(fileName, path, parsed));
                } else {
                    parsed.asRec().jvm().forEach((name, test) -> cases.add(runCase(name, path, test)));
                }
                return noobj();
            });
        }
        if (cases.isEmpty() && !module.metadata().atDirect(uri(TEST)).isNoObj())
            throw MTronException.of("no test files matched %s under %s", module.metadata().atDirect(uri(TEST)), module.address());
        return cases;
    }

    private static Stream<fURI> testFiles(final fURI directory, final Obj tree) {
        if (tree.isFail()) throw MTronException.of("unable to list tests at %s: %s", directory, tree);
        if (!tree.isRec()) return Stream.empty();
        return tree.asRec().jvm().entrySet().stream()
                .filter(entry -> entry.getKey().isUri())
                .flatMap(entry -> {
                    final fURI child = directory.extend(entry.getKey().uriValue());
                    return entry.getValue().isRec() ? testFiles(child, entry.getValue()) : Stream.of(child);
                });
    }

    private static Rec runCase(final Obj name, final fURI file, final Obj test) {
        return ModuleSource.inFrame(() -> {
            if (!name.isUri() || !test.isRec())
                return result(name, file, false, noobj(), test, "expected a URI key and a test record");
            final Obj run = test.asRec().atDirect(uri(RUN));
            final Obj code = run.isLst() && run.asLst().lstValue().size() == 1
                    ? run.asLst().lstValue().getFirst()
                    : run;
            final Obj expect = test.asRec().atDirect(uri(EXPECT));
            if ((!code.isObjCall() && !code.isStr()) || !test.asRec().jvm().containsKey(uri(EXPECT)))
                return result(name, file, false, expect, noobj(), "expected a quoted call or source string and an expect field");
            try {
                // Defer construction of invalid typed values until this case runs.
                final Obj actual = code.isStr() ? Machine.evaluate(code.strValue()) : code.apply(noobj());
                final boolean passed = expect.isType() && FAIL_TID.equals(expect.tid().basePath())
                        ? actual.isFail() : expect.equals(actual);
                return result(name, file, passed, expect, actual, passed ? "" : "run       " + code);
            } catch (final RuntimeException e) {
                return result(name, file, false, expect, noobj(), "run       " + code + "\n        " + e);
            }
        });
    }

    private static Rec result(
            final Obj name,
            final fURI file,
            final boolean passed,
            final Obj expect,
            final Obj actual,
            final String message) {
        return rec(
                uri(NAME),
                name,
                uri(SOURCE),
                uri(file),
                uri(PASSED),
                bool(passed),
                uri(EXPECT),
                expect,
                uri(ACTUAL),
                actual,
                uri(MESSAGE),
                message.isEmpty() ? noobj() : str(message));
    }

    static Rec wireReport(final InstSet isa, final Machine parent) {
        final Map<Obj, Obj> checks = new LinkedHashMap<>();
        checks.put(uri(INSTSET), lst(wireCheck(isa, parent)));
        for (final String field : List.of(CONST, TYPE, INST, SUGAR, REWRITE)) {
            final Obj declarations = isa.jvm().get(uri(field));
            if (null != declarations && declarations.isLst())
                checks.put(
                        uri(field),
                        lst(declarations.asLst().lstValue().stream().map(value -> (Obj) wireCheck(value, parent))));
        }
        final boolean friendly = checks.values().stream()
                .flatMap(entries -> entries.asLst().lstValue().stream())
                .allMatch(check -> check.asRec().atDirect(uri(FRIENDLY)).boolValue());
        checks.put(uri(FRIENDLY), bool(friendly));
        return rec(checks);
    }

    private static Rec wireCheck(final Obj declaration, final Machine parent) {
        final Obj label = null == declaration.vidOrTid() ? noobj() : uri(declaration.vidOrTid());
        try {
            if (containsNativeBody(declaration))
                return rec(uri(NAME), label, uri(FRIENDLY), bool(false), uri(MESSAGE), str("contains a Java function"));
            // A field carried as data travels inside a record; decoding an instruction
            // by itself could run it, and would not test that it survived as a declaration.
            final Obj value = declaration instanceof InstSet ? declaration : rec(uri(RESULT), declaration);
            final var bytes = ObjmtronSerializer.declarationBytes(value);
            final String expected = new String(bytes.array(), StandardCharsets.UTF_8);
            return Machine.Helper.evalAt(
                    parent,
                    () -> ModuleSource.inFrame(() -> {
                        final Obj decoded = ObjmtronSerializer.single().inputBytes(bytes);
                        final boolean same =
                                !decoded.isFail() && expected.equals(ObjmtronSerializer.declaration(decoded));
                        return rec(
                                uri(NAME),
                                label,
                                uri(FRIENDLY),
                                bool(same),
                                uri(MESSAGE),
                                same
                                        ? noobj()
                                        : str(
                                                decoded.isFail()
                                                        ? decoded.toString()
                                                        : "mtron wire round trip changed the declaration"));
                    }));
        } catch (final RuntimeException e) {
            return rec(uri(NAME), label, uri(FRIENDLY), bool(false), uri(MESSAGE), str(String.valueOf(e.getMessage())));
        }
    }

    private static boolean containsNativeBody(final Obj value) {
        if (value instanceof InstSet) return false;
        if (value.isType()) {
            final Call predicate = value.asType().predicate();
            final Call constructor = value.asType().constructor();
            return (null != predicate && predicate.containsJavaFunction())
                    || (null != constructor && constructor.containsJavaFunction());
        }
        if (value.isObjCall()) return value.asCall().containsJavaFunction();
        return value.isPoly() && value.asPoly().elements().anyMatch(MTest::containsNativeBody);
    }

    static String summary(final long passed, final long failed) {
        return (passed + failed) + " tests, " + passed + " passed, " + failed + " failed";
    }

    static String format(final Rec report, final boolean failuresOnly) {
        final StringBuilder text =
                new StringBuilder(report.atDirect(uri(INSTSET)).toString())
                        .append(" (").append(report.<Obj>atDirect(uri(MODULE))).append(")\n");
        report.atDirect(uri(CASES)).asLst().lstValue().forEach(obj -> {
            final Rec result = obj.asRec();
            final Obj name = result.atDirect(uri(NAME));
            final boolean passed = result.atDirect(uri(PASSED)).boolValue();
            if (passed && failuresOnly) return;
            text.append(passed ? "  PASS  " : "  FAIL  ").append(name).append('\n');
            if (!passed) {
                text.append("        source    ")
                        .append(result.<Obj>atDirect(uri(SOURCE)))
                        .append('\n');
                final Obj message = result.atDirect(uri(MESSAGE));
                if (message.isStr())
                    text.append("        ").append(message.strValue()).append('\n');
                text.append("        expected  ")
                        .append(result.<Obj>atDirect(uri(EXPECT)))
                        .append('\n')
                        .append("        actual    ")
                        .append(result.<Obj>atDirect(uri(ACTUAL)))
                        .append('\n');
            }
        });
        text.append(summary(report.atDirect(uri(PASSED)).intValue(), report.atDirect(uri(FAILED)).intValue()))
                .append('\n');
        if (failuresOnly) return text.toString();
        final Rec wire = report.atDirect(uri(WIRE));
        text.append("mtron wire round trip: ")
                .append(wire.atDirect(uri(FRIENDLY)).boolValue() ? "OK" : "issues found");
        wire.jvm().forEach((field, entries) -> {
            if (!entries.isLst()) return;
            entries.asLst().lstValue().stream()
                    .filter(check -> !check.asRec().atDirect(uri(FRIENDLY)).boolValue())
                    .forEach(check -> text.append("\n  ")
                            .append(field)
                            .append(' ')
                            .append(check.asRec().<Obj>atDirect(uri(NAME)))
                            .append("  ")
                            .append(check.asRec().<Obj>atDirect(uri(MESSAGE))));
        });
        return text.toString();
    }
}
