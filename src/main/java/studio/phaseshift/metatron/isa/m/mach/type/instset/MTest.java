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
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MARKDOWN_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.STRCT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.stream.Stream;
import studio.phaseshift.metatron.docs.InstSetDocGenerator;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Processor;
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
    private static final String COVERAGE = "coverage";
    private static final String COVERED = "covered";
    private static final String UNTESTED = "untested";
    private static final String WARNINGS = "warnings";
    private static final String EXAMPLES = "examples";
    private static final String FILES = "files";
    private static final String HEADER_TYPE =
            "rec::T[?[instset=>uri::T,{?}prefix=>uri::T,{?}author=>uri::T,{?}icon=>uri::T,desc=>str::T,{?}test=>uri::T]]";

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
                .desc("verify module tests and documentation, with statistics, wire checks and a formatted table")
                .body((lhs, inst) -> MTronException.wrap(
                        () -> run(lhs.asRec().atDirect(uri(MODULE)).uriValue())))
                .create();
    }

    public static Rec run(final fURI address) {
        final Machine parent = Machine.current();
        try {
            if (!ModuleSource.isModule(address)) {
                final Rec declaration = ModuleSource.readInstSet(address);
                final Rec suite = readSuite(address);
                return ModuleSource.inFrame(() -> run(address, InstSet.declare(declaration), suite, parent));
            }
            final ModuleSource module = ModuleSource.read(address);
            if (packaged(module)) validateHeader(module);
            if (!"lib".equals(address.scheme()))
                return ModuleSource.inFrame(() -> run(module, module.mount(), parent));
            return ModuleSource.inFrame(() -> {
                InstSet.importInstSet(STRCT_ISA_TID);
                InstSet.importInstSet(WEB_ISA_TID);
                InstSet.importInstSet(MATH_ISA_TID);
                Machine.evaluate("@<~::proc/tracer> >>= [timeout=>[future=>millis::120000.0]]");
                final Machine environment = Machine.current();
                return ModuleSource.inFrame(() -> run(module, module.mount(), environment));
            });
        } catch (final RuntimeException failure) {
            return report(address, address, List.of(), rec(), rec(), new MDoc.Checks(), List.of(),
                    List.of(address + ": " + failure.getMessage()));
        }
    }

    private static boolean packaged(final ModuleSource module) {
        return "lib".equals(module.address().scheme()) || MDoc.moduleName(module).equals(module.address().retract(1).name());
    }

    private static void validateHeader(final ModuleSource module) {
        final Rec metadata = module.metadata();
        if (!metadata.test(Machine.parse(HEADER_TYPE)))
            throw MTronException.of("expected a module header matching %s in %s", HEADER_TYPE, module.address());
        final fURI declared = metadata.atDirect(uri(INSTSET)).uriValue();
        final fURI root = module.address().retract(1);
        if (declared.hasScheme() || declared.hasLocation() || declared.hasQ() || declared.isBranch()
                || !MDoc.moduleName(module).equals(declared.name())
                || ("lib".equals(module.address().scheme()) && !root.segments().equals(declared.segments())))
            throw MTronException.of("instset %s does not match package directory %s", declared, root);
    }

    // A package build validates the guide when it publishes it. Running it here too
    // would repeat side effects and require the HTML before its first publication.
    static Rec runCases(final ModuleSource module, final InstSet isa, final Machine parent) {
        final Coverage coverage = new Coverage(isa);
        return report(module.address(), isa.vid(), testCases(module, parent, coverage), coverage.report(), wireReport(isa, parent),
                new MDoc.Checks(), List.of(), List.of());
    }

    private static Rec run(final ModuleSource module, final InstSet isa, final Machine parent) {
        final List<String> failures = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final boolean packaged = packaged(module);
        if (packaged)
            for (final String field : List.of(PREFIX, "author", TEST))
                if (module.metadata().atDirect(uri(field)).isNoObj()) warnings.add("missing header field " + field);
        final Coverage coverage = new Coverage(isa);
        final List<Rec> cases = new ArrayList<>();
        try {
            cases.addAll(testCases(module, parent, coverage));
            if (cases.isEmpty() && packaged) {
                final fURI tests = module.address().retract(1).extend(TEST);
                if (Machine.Helper.evalAt(parent, () -> ModuleSource.missingDirectory(tests)))
                    warnings.add("missing test/ directory");
                else failures.add("missing test source such as " + tests.extend(MDoc.moduleName(module) + ".test.mtron"));
            }
        } catch (final RuntimeException e) {
            failures.add(module.address() + ": " + e);
        }
        final MDoc.Checks docs = new MDoc.Checks();
        try {
            final MDoc.Reference reference = MDoc.reference(module, isa);
            warnings.addAll(reference.warnings());
            docs.reference(reference.markdown());
            Machine.Helper.evalAt(parent, () -> {
                docs.guides(module, packaged, warnings);
                return noobj();
            });
        } catch (final RuntimeException e) {
            docs.failures.add(module.address() + ": " + e);
        }
        return report(module.address(), isa.vid(), cases, coverage.report(), wireReport(isa, parent), docs, warnings, failures);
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
        final Coverage coverage = new Coverage(isa);
        final List<Rec> cases = suite.jvm().entrySet().stream()
                .map(entry -> runCase(entry.getKey(), source, entry.getValue(), coverage))
                .toList();
        final MDoc.Checks docs = new MDoc.Checks();
        final fURI sourceDoc = address.extend(DOC);
        Machine.Helper.evalAt(parent, () -> Machine.read(sourceDoc)).stream()
                .filter(value -> value.isStr() && value.tid().basePath().equals(MARKDOWN_TID))
                .forEach(value -> docs.guide(sourceDoc, value.strValue()));
        return report(address, isa.vid(), cases, coverage.report(), wireReport(isa, parent), docs, new ArrayList<>(), List.of());
    }

    private static Obj messages(final List<String> messages) {
        return lst(messages.stream().map(message -> (Obj) str(message)));
    }

    private static Rec report(final fURI address, final fURI instset, final List<Rec> cases, final Rec coverage, final Rec wire,
                              final MDoc.Checks docs, final List<String> warnings, final List<String> failures) {
        final long passed = cases.stream().filter(result -> result.atDirect(uri(PASSED)).boolValue()).count();
        final List<String> issues = new ArrayList<>(failures);
        issues.addAll(docs.failures);
        final List<String> notices = new ArrayList<>(warnings);
        if (!wire.atDirect(uri(FRIENDLY)).isNoObj() && !wire.atDirect(uri(FRIENDLY)).boolValue())
            notices.add("instruction set is not wire friendly");
        final Rec doc = rec(uri(FILES), jnt(docs.files), uri(EXAMPLES), jnt(docs.examples),
                uri(PASSED), jnt(docs.examples - docs.failed), uri(FAILED), jnt(docs.failed),
                uri(FAILURES), messages(docs.failures));
        final Map<Obj, Obj> fields = mutableMap(
                uri(INSTSET), uri(instset), uri(MODULE), uri(address),
                uri(CASES), lst(cases.stream().map(Obj.class::cast)),
                uri(TOTAL), jnt(cases.size()), uri(PASSED), jnt(passed), uri(FAILED), jnt(cases.size() - passed),
                uri(WIRE), wire, uri(DOC), doc, uri(WARNINGS), messages(notices), uri(FAILURES), messages(issues),
                uri(SUCCESS), bool(issues.isEmpty() && passed == cases.size()));
        fields.put(uri(COVERAGE), coverage);
        fields.put(uri(FORMAT), str(format(rec(fields))));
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
        // A # read would traversal the leaves of the files' values, not the files.
        // Count the literal path components, including the empty component that introduces a peer's local scheme.
        final fURI head = pattern.path(pattern.path().stream()
                .takeWhile(step -> !"+".equals(step) && !"#".equals(step))
                .toList());
        // The caller owns the module address and its peer connections. Tests execute in the suite frame.
        final Obj directory = pattern.hasPattern() ? Machine.Helper.evalAt(parent, () -> Machine.read(head)) : noobj();
        final Stream<fURI> files = pattern.hasPattern() ? ModuleSource.files(head, directory) : Stream.of(pattern);
        final fURI match = pattern.hasHost() ? pattern.localize() : pattern;
        return files.filter(file ->
                        file.name().endsWith(".test.mtron") && (file.hasHost() ? file.localize() : file).test(match))
                .sorted(Comparator.comparing(fURI::toString))
                .toList();
    }

    private static List<Rec> testCases(final ModuleSource module, final Machine parent, final Coverage coverage) {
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
                    cases.add(runCase(fileName, path, parsed, coverage));
                } else {
                    parsed.asRec().jvm().forEach((name, test) -> cases.add(runCase(name, path, test, coverage)));
                }
                return noobj();
            });
        }
        if (cases.isEmpty() && !module.metadata().atDirect(uri(TEST)).isNoObj())
            throw MTronException.of("no test files matched %s under %s", module.metadata().atDirect(uri(TEST)), module.address());
        return cases;
    }

    private static Rec runCase(final Obj name, final fURI file, final Obj test, final Coverage coverage) {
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
                final Obj actual = Processor.Helper.observe(coverage,
                        () -> code.isStr() ? Machine.evaluate(code.strValue()) : code.apply(noobj()));
                coverage.value(actual);
                final boolean passed = expect.isType() && FAIL_TID.equals(expect.tid().basePath())
                        ? actual.isFail() : expect.equals(actual);
                return result(name, file, passed, expect, actual, passed ? "" : "run       " + code);
            } catch (final RuntimeException e) {
                return result(name, file, false, expect, noobj(), "run       " + code + "\n        " + e);
            }
        });
    }

    // Observe only the run expression. Parsing expectations, evaluating guides and checking the
    // wire representation must never give a declaration credit for a test.
    private static final class Coverage implements Processor.Observation {
        // Binding can specialize the signature. A body shared by two declarations cannot identify either one alone.
        private final Map<Inst.f, String> bodies = new IdentityHashMap<>();
        private final Set<String> instructions = new LinkedHashSet<>();
        private final Set<String> types = new LinkedHashSet<>();
        private final Set<String> invoked = ConcurrentHashMap.newKeySet();
        private final Set<String> seen = ConcurrentHashMap.newKeySet();

        Coverage(final InstSet isa) {
            for (final Inst inst : InstSetDocGenerator.declaredInsts(isa)) {
                final String key = inst.tid().toString();
                this.instructions.add(key);
                if (inst.hasf()) this.bodies.merge(inst.f(), key, (previous, current) -> "");
            }
            for (final Obj type : MDoc.declarations(isa, TYPE))
                if (type.vid() != null) this.types.add(type.vid().toString());
        }

        @Override
        public void applying(final Obj lhs, final Inst inst) {
            final String body = this.bodies.get(inst.f());
            if (body != null && !body.isEmpty()) this.invoked.add(body);
            else if (this.instructions.contains(inst.tid().toString())) this.invoked.add(inst.tid().toString());
            if (this.seen.size() == this.types.size()) return;
            this.value(lhs);
            if (inst.args().isLst())
                for (final Obj arg : inst.args().lstValue()) this.value(arg);
            else if (inst.args().isRec())
                for (final Obj arg : inst.args().asRec().jvm().values()) this.value(arg);
        }

        @Override
        public void value(final Obj value) {
            if (this.types.isEmpty() || value == null) return;
            final fURI type = value.isType() ? value.vid() : value.tid();
            if (type == null) return;
            final String key = type.basePath().toString();
            if (this.types.contains(key)) this.seen.add(key);
        }

        Rec report() {
            return rec(uri(INST), counts(this.instructions, this.invoked),
                    uri(TYPE), counts(this.types, this.seen));
        }

        private static Rec counts(final Set<String> declared, final Set<String> covered) {
            return rec(uri(TOTAL), jnt(declared.size()), uri(COVERED), jnt(covered.size()),
                    uri(UNTESTED), messages(declared.stream().filter(key -> !covered.contains(key)).toList()));
        }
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
        return value.isPolyStruct() && value.asPoly().elements().anyMatch(MTest::containsNativeBody);
    }

    public static String summary(final List<Rec> reports) {
        long tests = 0, passed = 0, examples = 0, verified = 0, failed = 0;
        for (final Rec report : reports) {
            tests += report.atDirect(uri(TOTAL)).intValue();
            passed += report.atDirect(uri(PASSED)).intValue();
            final Rec doc = report.atDirect(uri(DOC));
            examples += doc.atDirect(uri(EXAMPLES)).intValue();
            verified += doc.atDirect(uri(PASSED)).intValue();
            if (!report.atDirect(uri(SUCCESS)).boolValue()) failed++;
        }
        return "Modules: " + reports.size() + "   Failed modules: " + failed + "\n"
                + table(tests, passed, examples, verified);
    }

    private static String table(final long tests, final long passed, final long examples, final long verified) {
        return """
                ┌────────────────┬────────┬────────┬────────┐
                │ Check          │  Total │ Passed │ Failed │
                ├────────────────┼────────┼────────┼────────┤
                │ Tests          │ %6d │ %6d │ %6d │
                │ Examples       │ %6d │ %6d │ %6d │
                ├────────────────┼────────┼────────┼────────┤
                │ Total          │ %6d │ %6d │ %6d │
                └────────────────┴────────┴────────┴────────┘
                """.formatted(tests, passed, tests - passed, examples, verified, examples - verified,
                tests + examples, passed + verified, tests + examples - passed - verified);
    }

    private static String format(final Rec report) {
        final Rec doc = report.atDirect(uri(DOC));
        final StringBuilder text = new StringBuilder(report.atDirect(uri(SUCCESS)).boolValue() ? "PASS  " : "FAIL  ")
                .append(report.<Obj>atDirect(uri(INSTSET))).append(" (").append(report.<Obj>atDirect(uri(MODULE)))
                .append(")\n")
                .append(table(report.atDirect(uri(TOTAL)).intValue(), report.atDirect(uri(PASSED)).intValue(),
                        doc.atDirect(uri(EXAMPLES)).intValue(), doc.atDirect(uri(PASSED)).intValue()));
        final Rec coverage = report.atDirect(uri(COVERAGE));
        for (final String field : List.of(INST, TYPE)) {
            final Obj row = coverage.atDirect(uri(field));
            if (!row.isRec()) continue;
            text.append("  ").append(field).append(" coverage  ").append(row.asRec().atDirect(uri(COVERED)).intValue())
                    .append('/').append(row.asRec().atDirect(uri(TOTAL)).intValue()).append('\n');
            for (final Obj missing : row.asRec().atDirect(uri(UNTESTED)).lstValue())
                text.append("    untested ").append(field).append("  ").append(missing.strValue()).append('\n');
        }
        for (final String field : List.of(FAILURES, WARNINGS))
            report.atDirect(uri(field)).asLst().lstValue().forEach(message ->
                    text.append(field.equals(FAILURES) ? "  FAIL  " : "  WARN  ").append(message.strValue()).append('\n'));
        report.atDirect(uri(CASES)).asLst().lstValue().forEach(obj -> {
            final Rec result = obj.asRec();
            final Obj name = result.atDirect(uri(NAME));
            if (result.atDirect(uri(PASSED)).boolValue()) return;
            text.append("  FAIL  ").append(name).append('\n');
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
        });
        final Rec wire = report.atDirect(uri(WIRE));
        if (wire.atDirect(uri(FRIENDLY)).isNoObj()) return text.toString();
        text.append("mtron wire round trip: ")
                .append(wire.atDirect(uri(FRIENDLY)).boolValue() ? "OK" : "issues found");
        wire.jvm().forEach((field, entries) -> {
            if (!entries.isLst()) return;
            final long count = entries.asLst().lstValue().stream()
                    .filter(check -> !check.asRec().atDirect(uri(FRIENDLY)).boolValue()).count();
            if (count > 0) text.append("\n  ").append(field).append("  ").append(count)
                    .append(" issues (see >>wire>>").append(field).append(')');
        });
        return text.toString();
    }
}
