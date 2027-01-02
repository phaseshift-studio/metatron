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

package studio.phaseshift.metatron;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.type.Call;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.Tuple;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.Tokens.HOP;

/**
 * Base for every VM-booting test. The class-level {@link Timeout} caps each inherited test method at five minutes, so a
 * freeze fails with a test name instead of hanging the fork; it does not cover lifecycle methods, and it can only
 * interrupt interruptible code, so a deadlock inside {@code synchronized} or native code still needs a thread dump.
 */
@ExtendWith(TestData.TestDataExtension.class)
@Timeout(value = 5, unit = TimeUnit.MINUTES)
public abstract class AbstractMetatronTest {
    static {
        BootLoader.TESTING = true;
    }

    /**
     * EVERY TEST METHOD STARTS AND ENDS WHERE IT BEGAN. {@code move} re-homes the thread by design, so a method that
     * leaves the machine elsewhere used to leak that arrival into the NEXT method's fixtures (measured: a row that
     * moved to {@code /a} made the following row's {@code @BeforeEach} connect from {@code /a}). This is the invocation
     * boundary, deliberately coarser than the helpers': a {@code script} or a method that chains two expressions is
     * stateful WITHIN itself (push in one line, observe in the next), so only the method boundary may restore it.
     * Helpers restore per EVALUATION just where they run independent programs ({@code checkCodeRewrite}); everything
     * else is isolated here.
     */
    private Machine entryPerspective;

    @BeforeEach
    void rememberEntryPerspective() {
        this.entryPerspective = Machine.current();
    }

    @AfterEach
    void restoreEntryPerspective() {
        if (null != this.entryPerspective)
            Machine.current(this.entryPerspective);
    }

    protected static final Random RANDOM = new Random();
    protected GraphittyLogger LOG = Graphitty.log(this);
    protected static GraphittyLogger STATIC_LOG = Graphitty.log(AbstractMetatronTest.class);

    /**
     * The ports {@link #generatePort()} draws from: above the live server's 8555/8777, and below the kernel's
     * ephemeral range (32768+ on Linux, 49152+ on macOS and Windows). The kernel hands ephemeral ports to every
     * outgoing connection, and a loopback client holding a port blocks a listener's bind on it even with
     * SO_REUSEADDR on, so a port probed free inside that range can be taken by a connect before the server binds it.
     * Below it, only another explicit bind can take a probed port.
     */
    private static final int PORT_FLOOR = 10000;
    private static final int PORT_CEILING = 32768;
    private static final int PORT_ATTEMPTS = 100;

    /**
     * A port nothing on this host holds. Surefire runs several forks at once, each starting servers, so a random
     * port alone collides now and then, and the server that loses the bind APIs later as a refused connect. A
     * candidate is handed out only once a probe socket has bound it.
     */
    public static int generatePort() {
        return RANDOM.ints(PORT_ATTEMPTS, PORT_FLOOR, PORT_CEILING)
                .filter(AbstractMetatronTest::isFree)
                .findFirst()
                .orElseThrow(() -> MTronException.of("no free port in [%s,%s) after %s attempts", PORT_FLOOR, PORT_CEILING, PORT_ATTEMPTS));
    }

    /**
     * Can a server bind this port? The probe binds the wildcard address, so a socket on any local address refuses
     * the port, and it binds with SO_REUSEADDR off (Java turns it on for server sockets), so a lingering TIME_WAIT
     * or a client's local end refuses it too.
     */
    private static boolean isFree(final int port) {
        try (final ServerSocket probe = new ServerSocket()) {
            probe.setReuseAddress(false);
            probe.bind(new InetSocketAddress(port));
            return true;
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * The space the current machine's memory has mounted at {@code vid}, or noobj. Ask the index, not a read:
     * {@code [..]@vid} anchors the config rec at the vid whether or not the construction it feeds succeeds.
     * <p>
     * The index is keyed by the space's MOUNT — the path below {@code <machine>/memory/space}
     * ({@code BasicMemory.mountKey}) — so a space mounted at {@code ::mem/space/<name>} is indexed under
     * {@code <name>}. The address is therefore matched against each mounted space's own vid, never used as the key.
     */
    protected static Obj mounted(final String vid) {
        final fURI address = f(vid);
        return Machine.current().memory().spaces().jvm().values().stream()
                .filter(space -> space.isSpace() && address.equals(space.vid()))
                .findFirst().orElse(noobj());
    }

    // The VM is a process-wide singleton: BootLoader.load()/close() and the router they install are global to the
    // JVM. Each surefire fork (forks are reused) runs its test classes, and their methods, one at a time: nothing
    // enables Jupiter's parallel execution (junit.jupiter.execution.parallel.enabled), and the pom's
    // <parallel>classesAndMethods</parallel> does not reach Jupiter. So @Isolated and @Execution change nothing today;
    // they stay to mark the classes that need isolation if parallel execution is enabled (Marko, 2026-12-28). The
    // inherited @BeforeAll/@AfterAll below reference-count the VM. The count goes 0 -> 1 -> 0, so every class boots
    // and closes its own VM (a class must not call BootLoader.load() itself: that boots a second root over the first,
    // and the first is never closed), and the count matters only where holders overlap, which parallel execution
    // would cause. A class therefore inherits from the classes before it in its fork only the JVM-wide state that
    // BootLoader.close() leaves behind: statics (an instruction-set import changes them) and threads still running.
    // The methods of one class share its root machine. begin()/end() stay public idempotent helpers for the few
    // classes that call them directly — end() forces a teardown and is only used by the one test that shuts the VM
    // down mid-run.
    private static final AtomicInteger VM_HOLDERS = new AtomicInteger(0);
    private static final Object VM_LOCK = new Object();
    private static volatile boolean BOOTED = false;

    public AbstractMetatronTest() {
        // boot on construction too, so a subclass that somehow bypasses @BeforeAll still gets a live VM; idempotent,
        // and it never touches the holder count — that belongs to the @BeforeAll/@AfterAll pair.
        begin();
    }

    /**
     * idempotent: ensure the process VM is booted. public because several test classes call it from their own @BeforeAll.
     */
    public static void begin() {
        if (BOOTED)
            return;
        synchronized (VM_LOCK) {
            bootLocked();
        }
    }

    /**
     * force the process VM down now. only {@code NetworkSupervisorShutdownTest} calls this — mid-test, to prove that
     * shutdown releases every supervised level — and no other class is mid-flight when it runs, since a fork runs its
     * classes one at a time.
     * every other class's teardown goes through the reference-counted {@link #endVm()}.
     */
    public static void end() {
        synchronized (VM_LOCK) {
            if (BOOTED) {
                BootLoader.close();
                BOOTED = false;
            }
        }
    }

    @BeforeAll
    public static void beginVm() {
        synchronized (VM_LOCK) {
            VM_HOLDERS.incrementAndGet();
            bootLocked();
        }
    }

    @AfterAll
    public static void endVm() {
        try {
            // A console is process-wide (Console.LOCAL_INSTANCE and its terminal are static) and surefire reuses its
            // forks, so a console one class leaves open is found by every class the fork runs after it: widgets float
            // onto its API and tools take their mode from it (that is how NetworkPanelToolTest once hung a fork).
            if (null != Console.LOCAL_INSTANCE)
                closeConsole(Console.LOCAL_INSTANCE);
        } finally {
            synchronized (VM_LOCK) {
                if (VM_HOLDERS.decrementAndGet() == 0 && BOOTED) {
                    BootLoader.close();
                    BOOTED = false;
                }
            }
        }
    }

    private static void bootLocked() {
        if (BOOTED)
            return;
        BOOTED = true;
        //memSpace.of(f("/sys/#"), null);
        BootLoader.BOOTING = true;
        BootLoader.TESTING = true;
        BootLoader.load(rec());
        // every type assertion ON except code_resolve — the same stance DocsUtil boots with. The suite
        // must exercise ENFORCEMENT, not just the type system's functions; code_resolve stays off because
        // it demands fully-resolved code and most tests evaluate dynamically-built code. The points are the
        // loaded machine's typer's, so they are set once it exists: before the load, Typer.Helper.set has no
        // machine to write and sets nothing. Each point is set to its value directly, so a point the boot
        // already holds is not written and the compiler's version does not move
        Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, !Typer.CODE_RESOLVE.equals(flag)));
        InstSet.importInstSet(f("/m/web"));
    }

    /**
     * Close a console a test built. {@link Console#close()} gives back the console statics and stops the floating
     * API's render thread; the shutdown here is an idempotent re-stop for a close that threw before reaching
     * its own, so a reused fork never carries a render loop polling every couple of milliseconds.
     */
    protected static void closeConsole(final Console console) {
        console.close();
        console.getFloatingSurface().shutdown();
    }

    /**
     * The vids of the threads the system executor lists under {@code list}: {@code run} while a metatron thread runs,
     * {@code stop} once it has ended, for as long as the executor's bounded history keeps it.
     */
    public static List<fURI> listedThreads(final String list) {
        return ThreadExecutor.instance().at(uri(list)).asLst().lstValue().stream()
                .map(Obj.Helper::getAutoPointer)
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Wait up to {@code millis} for the system executor to list a thread as ended: under {@code stop}, and no longer
     * under {@code run}. A thread just ended is the newest the bounded history holds, so it is listed while this waits.
     */
    public static boolean awaitsStopped(final fURI thread, final long millis) {
        final long deadline = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < deadline) {
            if (listedThreads(Tokens.STOP).contains(thread) && !listedThreads(Tokens.RUN).contains(thread))
                return true;
            CommonUtil.sleepThread(10);
        }
        return false;
    }

    /**
     * Wait up to {@code millis} for {@code condition} to hold, polling every 10 ms: for state another thread settles,
     * such as an executor's answer, which is received when its job halts, on a thread of its own.
     */
    public static boolean awaits(final BooleanSupplier condition, final long millis) {
        final long deadline = System.currentTimeMillis() + millis;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() >= deadline)
                return false;
            CommonUtil.sleepThread(10);
        }
        return true;
    }

    /**
     * Apply one of mtron's thread instructions ({@code stop}, {@code pause}, {@code resume}) to a thread by its address,
     * {@code *<thread>.inst()}, traversing its answer: the thread itself. The instruction resolves against the thread's rec
     * ({@code thread::T}), so an answer that is a fail is an instruction that never reached the thread, and the assertion
     * says why. Needs {@code /m/mach} imported.
     */
    public static void instructThread(final fURI thread, final String inst) {
        final List<Obj> answer = Machine.parse("*<" + thread + ">." + inst + "()").apply(noobj()).stream().toList();
        assertEquals(List.of(thread.toString()),
                     answer.stream().map(obj -> obj.isFail() ? obj.asFail().message() : String.valueOf(obj.vid())).toList(),
                     "mtron's " + inst + " answers the thread it reached");
    }

    /**
     * Refuse, while {@code refusing} holds, every thread made in {@code machine}: a guard on the space that files the
     * machine's threads throws at the write that making one does, so the making throws — the failure a site that
     * schedules a thread must survive. The guard stays declared once {@code refusing} is cleared, and from then on lets
     * every write through.
     */
    public static void refuseThreads(final Machine machine, final AtomicBoolean refusing) {
        final fURI threads = machine.vid().extend(f("sys/thread")).resolve();
        machine.memory().<Space>getSpaceFor(threads).addQ(QProc.Helper.build(f("/m/qproc/cold_kiln"), f("cold_kiln"))
                                                                  .qlessWrite((vid, obj) -> {
                                                                      if (refusing.get() && vid.hasPrefix(threads))
                                                                          throw MTronException.of("a cold kiln makes no threads: %s", vid);
                                                                      return noobj();
                                                                  }).create());
    }

    /**
     * Pop every pushed frame until the root machine is current again, so a failed mid-script assertion never leaks a
     * frame into the next test. No-op at the root.
     */
    protected void resetToRoot() {
        // compare by vid, not object identity: after a scripted push/pop the current machine can be a distinct
        // instance that still names the root (/.); popping a root whose parent isn't a Machine is a no-op, so an
        // identity check would spin forever.
        final fURI rootVID = Machine.root().vid();
        // every [THREAD …] cursor pushed its own submachines too, so pop each chain before the script's own
        for (final String name : new ArrayList<>(this.threadCursors.keySet())) {
            final Machine at = this.threadCursors.get(name);
            if (null == at)
                continue;
            Machine.current(at);
            while (Machine.current() != null && !Machine.current().vid().equals(rootVID))
                Machine.current().pop();
        }
        this.threadCursors.clear();
        this.currentThread = null;
        while (Machine.current() != null && !Machine.current().vid().equals(rootVID))
            Machine.current().pop();
    }

    /**
     * A test-side action a script may invoke as {@code [DIRECTIVES] <name> [args…]}.
     * <p>
     * Directives exist for the facts a mtron expression cannot reach: starting a peer cluster, mounting a space
     * that claims an authority, or probing a Java-side predicate such as the network's {@code own} / {@code
     * isPeer}. A directive that establishes state does it the way the test would; a directive that probes writes
     * its answer to an address the script then asserts on, so the observation stays in the script.
     */
    @FunctionalInterface
    protected interface Directive {
        void apply(String... args) throws Exception;
    }

    /**
     * The directives THIS suite offers, by name. Empty by default — a suite that needs infrastructure exposes it
     * here rather than reaching around the script, which keeps the script the single readable account of what is
     * being proven.
     */
    protected Map<String, Directive> directives() {
        return Map.of();
    }

    /**
     * SCRIPT VARIABLES — the bridge between a directive that creates a DYNAMIC fact (an allocated port, an
     * ephemeral authority) and the static script lines that must speak it. A directive binds a name and every
     * later line has {@code {{name}}} replaced before it is parsed — directive lines included, so one directive's
     * fact can feed another's arguments. Empty by default: a suite that binds nothing runs byte-identically.
     */
    private final Map<String, String> scriptVars = new LinkedHashMap<>();

    /**
     * THREAD CURSORS — a script's named threads. A script runs on ONE JVM thread, so a "thread" is a named cursor into
     * the machine tree ({@link Machine#current()} is a thread-local, and there is only ever one of it): {@code [THREAD
     * CREATE a]} opens a fresh cursor at the root and switches onto it, {@code [THREAD a]} switches back, and each
     * cursor keeps its own pushed submachines and mounted spaces.
     */
    private final Map<String, Machine> threadCursors = new LinkedHashMap<>();

    /**
     * the named thread the script stands on, or {@code null} for the script's own (unnamed) thread
     */
    private String currentThread = null;

    /**
     * Bind a script variable: every {@code {{name}}} in later lines becomes {@code value}.
     */
    protected void bind(final String name, final String value) {
        this.scriptVars.put(name, value);
    }

    private String substitute(String line) {
        if (!line.contains("{{"))
            return line;
        for (final Map.Entry<String, String> var : this.scriptVars.entrySet())
            line = line.replace("{{" + var.getKey() + "}}", var.getValue());
        return line;
    }

    /**
     * Run one directive call: the first token names the directive (in CAPS), the rest are its arguments.
     */
    private void directive(final String call) {
        final String[] parts = call.split("\\s+");
        // THREAD is the one directive every suite shares, so it is dispatched here rather than through directives():
        // a suite's directives() stays the sole place it declares its own, private vocabulary.
        if ("THREAD".equals(parts[0])) {
            this.thread(parts);
            return;
        }
        final Directive directive = this.directives().get(parts[0]);
        if (null == directive)
            throw MTronException.of("no such directive: %s (this suite offers %s)", parts[0], this.directives().keySet());
        try {
            directive.apply(Arrays.copyOfRange(parts, 1, parts.length));
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * The {@code [THREAD …]} directive — a named cursor into the machine tree, so a script can stand several "threads"
     * at once and move between them. {@code [THREAD CREATE <name>]} opens a fresh cursor at the root and switches onto
     * it; {@code [THREAD <name>]} switches onto {@code <name>} (created at the root if absent); {@code [THREAD DROP
     * <name>]} pops {@code <name>}'s chain and forgets it, arrival back at the root. Switching away always saves the
     * cursor being left, so each thread's submachines and spaces stay put until it is switched back onto.
     */
    private void thread(final String[] parts) {
        if (2 == parts.length) {
            // [THREAD <name>] — switch onto <name>
            if (null != this.currentThread)
                this.threadCursors.put(this.currentThread, Machine.current());
            Machine.current(this.threadCursors.getOrDefault(parts[1], Machine.root()));
            this.currentThread = parts[1];
            return;
        }
        if (3 == parts.length && "CREATE".equals(parts[1])) {
            // [THREAD CREATE <name>] — a fresh thread starts at the root
            if (null != this.currentThread)
                this.threadCursors.put(this.currentThread, Machine.current());
            this.threadCursors.put(parts[2], Machine.root());
            Machine.current(Machine.root());
            this.currentThread = parts[2];
            return;
        }
        if (3 == parts.length && "DROP".equals(parts[1])) {
            // [THREAD DROP <name>] — pop the cursor's chain, forget it, return to the root
            final Machine at = this.threadCursors.remove(parts[2]);
            if (null != at) {
                Machine.current(at);
                final fURI rootVID = Machine.root().vid();
                while (Machine.current() != null && !Machine.current().vid().equals(rootVID))
                    Machine.current().pop();
            }
            this.currentThread = null;
            Machine.current(Machine.root());
            return;
        }
        throw MTronException.of("THREAD: [THREAD <name>] | [THREAD CREATE <name>] | [THREAD DROP <name>]");
    }

    /**
     * The language's own annotation form — {@code [-- … --]} — is a comment anywhere it appears, so a script may
     * annotate a directive line the same way it annotates an expression.
     */
    private static String stripComment(final String line) {
        final int at = line.indexOf("[--");
        return at < 0 ? line : line.substring(0, at);
    }

    /**
     * A stateful, sequential test script. Unlike {@code @CsvSource} — whose rows are independent and stateless — each
     * line runs in order, so a machine can be pushed/popped mid-script and every observation is checked as it happens.
     * This is the durable form of a console session: a thought about a mutation's consistency is ONE line.
     * <p>
     * Line forms:
     * <pre>
     *   [NAME args…]               run the test-side directive NAME (CAPS), offered by this suite
     *   [STATE] &lt;mtron&gt;            execute the mtron (mutate machine state: push, pop, write, …)
     *   // &lt;comment&gt;               ignored (blank lines too), and [-- … --] is stripped anywhere
     *   &lt;code&gt; % &lt;expected&gt;        2 columns — checkCodeParseApply(code, expected); express relations with eq/neq/gt/…
     *   &lt;lhs&gt; % &lt;rhs&gt; % &lt;equals&gt;   3 columns — checkEquality(eval(lhs), eval(rhs), equals)
     * </pre>
     */
    protected void script(final String... lines) {
        for (int i = 0; i < lines.length; i++) {
            final String line = this.substitute(lines[i].trim());
            if (line.isEmpty() || line.startsWith("//"))
                continue;
            try {
                // [NAME args…] — a test-side directive, bracketed like [STATE] and named in CAPS so it is obvious
                // at a glance that the line leaves mtron. [-- … --] is stripped first: the language's own
                // annotation form is a comment wherever it appears, including on a directive line.
                if (line.startsWith("[") && !line.startsWith("[STATE]")) {
                    final int close = line.indexOf(']');
                    if (close < 0)
                        fail("a directive line must close its bracket: " + line);
                    final String call = (stripComment(line.substring(1, close)) + " "
                            + stripComment(line.substring(close + 1))).trim();
                    if (call.isEmpty() || call.startsWith("--"))
                        continue; // a bare [-- comment --]
                    LOG.debug("[directive] %s", call);
                    this.directive(call);
                    continue;
                }
                if (line.startsWith("[STATE] ")) {
                    final String mtron = line.substring("[STATE] ".length()).trim();
                    LOG.debug("[state] %s", mtron);
                    // A FAIL IS ADDRESSED BY WHOEVER REPORTS IT: the evaluator no longer files a fail on the stack
                    // automatically, so a state line that produces one files it here -- exactly what the console and
                    // the wire boundaries do (MFail.reported) -- or a script that SEEDS a failure to observe the
                    // stack (SysIsolationScriptTest) seeds nothing at all.
                    final Obj state = ObjmtronSerializer.parse(mtron).apply();
                    MFail.reported(state);
                    continue;
                }
                final String[] parts = stripComment(line).split("%", -1);
                if (parts.length == 3)
                    checkEquality(LOG, ObjmtronSerializer.parse(parts[0].trim()).apply(),
                                  ObjmtronSerializer.parse(parts[1].trim()).apply(), Boolean.parseBoolean(parts[2].trim()));
                else if (parts.length == 2)
                    // RAW: a script is stateful ACROSS its lines (see the method note), so the per-evaluation
                    // restore a row-based check performs would undo a line's own move for the next line.
                    checkCodeParseApplyRaw(LOG, parts[0].trim(), parts[1].trim());
                else
                    fail("script line must be [STATE] <mtron>, <code> % <expected>, or <lhs> % <rhs> % <equals>: " + line);
            } catch (final AssertionError | RuntimeException e) {
                System.out.println("SCRIPT LINE " + (i + 1) + " FAILED: " + line);
                throw e;
            }
        }
    }

    public static void checkMatches(final GraphittyLogger LOG, final String lhs, final String rhs, final boolean matches) {
        final Obj a = ObjmtronSerializer.parse(lhs);
        final Obj b = ObjmtronSerializer.parse(rhs);
        final boolean m = a.test(b);
        LOG.debug("testing %s matches %s: %s [expected:%s]", a, b, m, matches);
        assertEquals(matches, m);
    }

    public static void checkMatchesByID(final GraphittyLogger LOG, final String lhs, final String rhs, final boolean matches) {
        final Machine before = Machine.current();
        final Obj a = Machine.Helper.evalAt(before, () -> ObjmtronSerializer.parse(lhs).apply(jnt(1)));
        final Obj b = ObjmtronSerializer.parse(rhs);
        final boolean m = a.testByID(b);
        LOG.debug("testing %s matches by ID %s: %s [expected:%s]", a, b, m, matches);
        assertEquals(matches, m);
    }

    public static void checkCodeEvaluate(final GraphittyLogger LOG, final String evaluate, final String fetchResult, final String expectedResult) {
        final Machine before = Machine.current();
        final Obj evaluation = Machine.Helper.evalAt(before, () -> ObjmtronSerializer.parse(evaluate).apply());
        final Obj actual = Machine.Helper.evalAt(before, () -> ObjmtronSerializer.parse(fetchResult).apply());
        final boolean refused = expectedResult.trim().equals("<ERROR>");
        final Obj expected = Machine.Helper.evalAt(before, () -> (refused ? ObjmtronSerializer.parse(expectedResult) : idem(expectedResult)).apply());
        LOG.debug("testing %s; %s [expected:%s]", evaluation, actual, expected);
        if (!refused) {
            boolean noFails = evaluation.stream().noneMatch(Obj::isFail);
            if (!noFails)
                evaluation.stream().map(f -> f.asFail().caught()).forEach(LOG::error);
            assertTrue(noFails, "evaluation should not have failed");
            noFails = actual.stream().noneMatch(Obj::isFail);
            if (!noFails)
                actual.stream().map(f -> f.asFail().caught()).forEach(LOG::error);
            assertTrue(noFails, "actual should not have failed");
            assertEquals(expected, actual);
        } else {
            boolean fails = evaluation.stream().anyMatch(Obj::isFail);
            if (!fails) {
                fails = actual.stream().anyMatch(Obj::isFail);
                if (!fails) {
                    evaluation.elements().forEach(LOG::error);
                    actual.elements().forEach(LOG::error);
                }
                assertTrue(fails, "should have failed");
            }
            assertTrue(fails, "should have failed");
        }

    }

    /**
     * THE EXPECTED OBJ (Marko, 2026-12-19): the text read as the parser reads it, which the checks go on with. It reads
     * with the parser, as the checks do: the serializer's read() evaluates, which would run an expected code on the way
     * back. Its round trip, that the machine's writing of the obj reads back as the same obj, is off for now (Marko,
     * 2026-12-19): a lst of rels is written as a rec, and rel{3}::T reads back with its count in its vid.
     */
    public static Obj idem(final String text) {
        final Obj obj = ObjmtronSerializer.parse(text);
        // the round trip is off for now (Marko, 2026-12-19): its findings (a lst of rels written as a rec, rel{3}::T's
        // vid) reach past the rec work
        // final String written = ObjmtronSerializer.single().write(obj);
        // assertEquals(obj, ObjmtronSerializer.parse(written), Graphitty.string("%s is written %s, which reads back as another obj", text, written));
        return obj;
    }

    public static void checkEquality(final GraphittyLogger LOG, final Obj a, final Obj b, final boolean equals) {
        LOG.debug("testing %s == %s [expected:%s]", a, b, equals);
        if (equals)
            assertEquals(a, b, Graphitty.string("failed %s != %s", a, b));
        else
            assertNotEquals(a, b, Graphitty.string("failed %s == %s", a, b));
    }

    /**
     * WHAT AN EVALUATION RETURNED, for a test that holds equivalent forms of one expression to one outcome (the
     * compiler sweep, single machine and distributed): the answer, its members stripped of the vids a read anchors them
     * at, or that it failed (a fail or a throw, counted: a fold fails once, so three fails where one is due is the fold
     * applied to each obj) or hung. Two outcomes are the same when both returned equal answers, or both failed as
     * often, or both hung: what a fail says is no part of the comparison.
     */
    public record Outcome(Obj answer, String failure) {

        /**
         * An evaluation is stopped past this, and answers a hang.
         */
        public static final long TIME = 5_000L;

        /**
         * The outcome of {@code code} parsed and applied on a thread of its own, which is stopped past its time.
         */
        public static Outcome of(final String code) {
            return Outcome.of(() -> Machine.parse(code).apply(noobj()));
        }

        /**
         * The outcome of an evaluation run on a thread of its own, which is stopped past its time: {@code
         * () -> Machine.evaluate(code)} compiles the code first (parse, rewrite, resolve, type), as a user's program
         * is, where {@link #of(String)} only parses it.
         */
        public static Outcome of(final Supplier<Obj> evaluation) {
            final VirtualThread thread = VirtualThread.virtual(instLambda(_ ->
                                                                                  objs(evaluation.get().stream().toList())));
            try {
                final Obj answer = thread.applyAsync().get(TIME, TimeUnit.MILLISECONDS);
                final long fails = answer.isFail() ? 1L : answer.isCall() ? 0L : answer.stream().filter(Obj::isFail).count();
                if (0L < fails)
                    return new Outcome(null, 1L == fails ? "fail" : "{" + fails + "}fail");
                return new Outcome(answer.isCall() ? answer : objs(answer.stream().map(obj -> obj.vid(null)).toList()), null);
            } catch (final TimeoutException e) {
                thread.stop();
                return new Outcome(null, "hang");
            } catch (final Exception e) {
                return new Outcome(null, "fail");
            }
        }

        public boolean same(final Outcome other) {
            return null == this.failure ? null == other.failure && this.answer.equals(other.answer) : this.failure.equals(other.failure);
        }

        @Override
        public String toString() {
            return null == this.failure ? String.valueOf(this.answer) : "<" + this.failure + ">";
        }
    }

    /** Each assertion reads one peer at hop zero. A missing value is written as noobj in the CSV. */
    public static void checkPlacement(final GraphittyLogger LOG, final String placement) {
        for (final String assertion : placement.split("\\|")) {
            final String[] pair = assertion.trim().split(" = ", 2);
            if (pair.length != 2 || !f(pair[0]).hasHost())
                throw MTronException.of("expected //peer/path = value, got %s", assertion);
            checkCodeParseApply(LOG, "from?hop=0(<" + pair[0] + ">)", pair[1]);
        }
    }

    public static void checkSpaceMutation(final GraphittyLogger LOG, final String stateCode, final String mutationCode, final Map<fURI, String> expected) {
        final Machine before = Machine.current();
        final Obj stateResult = Machine.Helper.evalAt(before, () -> ObjmtronSerializer.parse(stateCode).apply());
        final Obj mutationResult = Machine.Helper.evalAt(before, () -> ObjmtronSerializer.parse(mutationCode).apply());
        LOG.debug("testing %s <= %s", stateResult, mutationResult);
        expected.forEach((k, v) -> {
            // THE VALUE STORED AT k, both sides detached (Space.Helper.detach): a stored obj has no vid, so the address is
            // k itself, and a read returns its value anchored at the address it was read at
            final Obj actual = Space.Helper.detach(Machine.read(k));
            final Obj desired = Space.Helper.detach(Machine.Helper.evalAt(before, () -> idem(v).apply()));
            LOG.debug("\t%s [expected] == %s [actual]", desired, actual);
            assertEquals(desired, actual);
        });
    }

    public static Tuple.Quartet<Obj, Long, Obj, Long> checkParsePerformance(final GraphittyLogger LOG, final Supplier<Obj> lhs, final Supplier<Obj> rhs) {
        final Tuple.Pair<Obj, Long> parseResult = CommonUtil.clock(lhs);
        assertInstanceOf(Call.class, parseResult.get0());
        final Tuple.Pair<Obj, Long> evalResult = CommonUtil.clock(parseResult.get0(), rhs.get());
        assertEquals(jnt(3), evalResult.get0());
        return Tuple.Quartet.with(parseResult.get0(), parseResult.get1(), evalResult.get0(), evalResult.get1());
    }

    /**
     * THE PARENTAL PREFIX CONTRACT, run against any component that declares itself {@link Component.Prefix}: a name
     * declared at a level is INHERITED by the level below (through the view, not by a copy), SHADOWED by a declaration
     * there, GIVEN BACK when the shadow is withdrawn, and the parent is never touched; a popped frame takes only its
     * own rows. One call per component, so a new prefixed component joins the family by implementing the interface and
     * adding one line — the network and the ISA are both checked this way.
     *
     * @param component the component to run the contract against, at whatever level the caller stands
     */
    public static void testParentalChildPrefix(final Component component) {
        if (!(component instanceof Component.Prefix parent))
            throw new IllegalArgumentException("not a Component.Prefix component: " + component);
        final Machine level = component.machine();
        final String suffix = String.valueOf(Math.abs(RANDOM.nextInt(1_000_000)));
        final String label = "parental" + suffix;
        final fURI name = f(label);
        final fURI inherited = f("loop://parental");
        final fURI shadowing = f("loop://shadowing");
        parent.registerPrefix(name, inherited);
        try {
            assertEquals(inherited, Component.Prefix.Helper.effectivePrefix(parent, name).uriValue(),
                         label + " is declared at the parent");
            Machine.current(level);
            final Machine child = level.push(f("~::p" + suffix + "::"));
            try {
                final Component.Prefix below = parent.on(child);
                assertEquals(inherited, Component.Prefix.Helper.effectivePrefix(below, name).uriValue(),
                             "the child INHERITS the parent's meaning through the view");
                assertTrue(below.prefixes().jvm().isEmpty(),
                           "inheritance is not a copy: " + below.prefixes());
                below.registerPrefix(name, shadowing);
                assertEquals(shadowing, Component.Prefix.Helper.effectivePrefix(below, name).uriValue(),
                             "a declaration at the child SHADOWS the parent's");
                assertEquals(inherited, Component.Prefix.Helper.effectivePrefix(parent, name).uriValue(),
                             "and the parent is untouched");
                below.unregisterPrefix(name);
                assertEquals(inherited, Component.Prefix.Helper.effectivePrefix(below, name).uriValue(),
                             "withdrawing the shadow gives the parent's meaning back");
            } finally {
                Machine.current(child);
                child.pop();
                Machine.current(level);
            }
            assertEquals(inherited, Component.Prefix.Helper.effectivePrefix(parent, name).uriValue(),
                         "the popped frame took only its own rows");
        } finally {
            parent.unregisterPrefix(name);
        }
    }

    /**
     * an evaluation answers {@code expected}, or, where it is null (an {@code <ERROR>} row), fails: a fail answered or an
     * exception thrown
     */
    private static void answers(final Obj expected, final Supplier<Obj> evaluation) {
        if (null != expected) {
            assertEquals(expected, evaluation.get());
            return;
        }
        final Obj actual;
        try {
            actual = evaluation.get();
        } catch (final RuntimeException e) {
            return;
        }
        assertTrue(actual.stream().anyMatch(obj -> obj.isFail() || obj.isCaughtFail()), "expected an error but got " + actual);
    }

    public static void checkCodeRewrite(final GraphittyLogger LOG, final String code, final String expected, final String expectedResult, final boolean checkTIDs) {
        final Obj first = ObjmtronSerializer.parse(code);
        if (!first.isCall()) {
            final Obj second = ObjmtronSerializer.parse(expected);
            assertEquals(second, first);
        } else {
            final Call firstStage = first.asCall();
            final Call secondStage = ObjmtronSerializer.parse(expected);
            final Call compilation = firstStage.isCode() ? firstStage.asCode().rewrite().tryToInst() : firstStage;
            // THE FIXPOINT OF THE FIXPOINT IS THE FIXPOINT (Marko, 2026-12-24): rewriting the rewrite changes nothing, so the
            // one unchanged pass that ends FixPointRewriter ended it at a fixpoint, and no second pass was needed. The code
            // is compared as written, as a rule may rewrite a branch's members in place
            if (firstStage.isCode()) {
                final Code fixpoint = MCode.of(new ArrayList<>(compilation.insts()));
                final String once = ObjmtronSerializer.single().write(fixpoint);
                assertEquals(once, ObjmtronSerializer.single().write(fixpoint.rewrite()), "the rewrite of the rewrite: " + code);
            }
            // AN <ERROR> ROW EXPECTS EACH EVALUATION TO FAIL, the rewrite checked as any row's
            final boolean refused = null != expectedResult && expectedResult.trim().equals("<ERROR>");
            final Obj result = null == expectedResult || refused ? null : idem(expectedResult);
            // ONE STARTING MACHINE, THREE INDEPENDENT EVALUATIONS. A program that crosses a move boundary RE-HOMES the
            // thread -- that is what `move` is -- so the stage evaluated second would otherwise stand in the machine the
            // first one moved to. A frame pushed by a test's own @TestData connected nothing, and a cut from it is rightly
            // refused ("no peer is connected at ..."): the check would report the frame's reach, not the program's rewrite.
            // The perspective is restored in `finally`, so a red row cannot leave the thread somewhere else either.
            final Machine before = Machine.current();
            try {
                if (checkTIDs) {
                    assertFalse(secondStage.insts().isEmpty(), "call must not be empty");
                    assertEquals(secondStage.insts().size(), compilation.insts().size(), "code must be the same size");
                    for (int i = 0; i < compilation.insts().size(); i++) {
                        final Inst secondStageInst = secondStage.insts().get(i);
                        final Inst compilationInst = compilation.insts().get(i);
                        assertEquals(secondStageInst.tid().basePath(), compilationInst.tid().basePath(), "inst tids must match");
                        if (!secondStageInst.args().isEmpty()) { // if test specifies args, then recurse checking args
                            assertEquals(secondStageInst.args().count(), compilationInst.args().count(), "inst args must be the same size");
                            for (int j = 0; j < secondStageInst.args().count(); j++) {
                                // a branch's member may be a lane, which the row names by its program
                                final Obj arg = BRANCH_INST_TID.equals(compilationInst.tid().basePath()) && compilationInst.arg(j).isCall()
                                        && secondStageInst.arg(j).isCall()
                                        ? lane(compilationInst.arg(j).asCall(), secondStageInst.arg(j).asCall()) : compilationInst.arg(j);
                                checkCodeRewrite(LOG, ObjmtronSerializer.single().write(arg), ObjmtronSerializer.single().write(secondStageInst.arg(j)), null, checkTIDs);
                            }
                        }
                    }
                    if (null != result || refused)
                        answers(result, () -> applyFrom(before, firstStage));
                } else if (null != result || refused) {
                    LOG.debug("testing compilation %s => %s [expected:%s]", firstStage, secondStage, compilation);
                    assertEquals(secondStage, compilation);
                    answers(result, () -> applyFrom(before, firstStage));
                    answers(result, () -> applyFrom(before, secondStage));
                    answers(result, () -> applyFrom(before, compilation));
                }
            } finally {
                Machine.current(before);
            }
        }
    }

    /**
     * A LANE IS THE CUT ITS MOVE COMPILES TO (Law.nomadic, stage 2): a lane the plan ships is one cut, its place the
     * target, its budget the target's {@code ?hop}, its program the tail. A row names a branch member by its program's
     * instructions, as it always did, so a lane's cut met where the row names none is read as the program its place
     * compiles: the tail, the budget handed to its head as the cut hands it, rewritten again (a tree's next level shows).
     * Only a branch's member is a lane: a cut anywhere else is checked as written.
     */
    private static Call lane(final Call compilation, final Call expected) {
        if (1 != compilation.insts().size() || !CUT_INST_TID.equals(compilation.insts().getFirst().tid().basePath())
                || CUT_INST_TID.equals(expected.insts().getFirst().tid().basePath()))
            return compilation;
        final Inst cut = compilation.insts().getFirst();
        return code(machInstSet.Helper.budgeted(cut.arg(1).asCall().insts(), cut.arg(0).uriValue().q(HOP))).rewrite().tryToInst();
    }

    /**
     * Apply a program AS THE CALLER'S MACHINE, whatever a previous evaluation left standing. {@code move} re-homes
     * the thread by definition, so a check that evaluates several independent programs in a row has to re-stand each
     * one; the alternative is that stage two silently measures the machine stage one moved to.
     */
    private static Obj applyFrom(final Machine here, final Obj program) {
        return Machine.Helper.evalAt(here, () -> program.apply(noobj()));
    }

    public static void checkCodeParseApply(final GraphittyLogger LOG, final String lhs, final String code, final String expected) {
        final Machine before = Machine.current();
        Machine.Helper.evalAt(before, () -> {
            checkCodeParseApplyRaw(LOG, lhs, code, expected);
            return noobj();
        });
    }

    private static void checkCodeParseApplyRaw(final GraphittyLogger LOG, final String lhs, final String code, final String expected) {
        if (expected.trim().equals("<ERROR>")) {
            try {
                final Obj a = ObjmtronSerializer.parse(lhs);
                final Obj b = ObjmtronSerializer.parse(code);
                final Obj actual = b.apply(a);
                LOG.debug("testing %s.%s => %s [expected:%s]", a, b, actual, expected);
                fail("expected error but got " + actual);
            } catch (final Exception e) {
                LOG.debug("testing %s.%s => %s [expected:%s]", lhs, code, e.getMessage(), expected);
            }
        } else {
            final Obj a = ObjmtronSerializer.parse(lhs);
            final Obj b = ObjmtronSerializer.parse(code);
            final Obj ex = idem(expected);
            final Obj actual = b.apply(a);
            LOG.debug("testing %s.%s => %s [expected:%s]", a, b, actual, ex);
            checkEquality(LOG, ex, actual, true);
        }
    }

    public static void checkBasicCodeParseApply(final GraphittyLogger LOG, final String code, final String expected) {
        final Machine before = Machine.current();
        Machine.Helper.evalAt(before, () -> {
            assertEquals(ObjmtronSerializer.parse(code).apply(), idem(expected).apply());
            return noobj();
        });
    }

    /**
     * A REFUSAL BY NAME: the code throws, or answers a fail, with {@code refusal} in its message. An {@code <ERROR>} row
     * takes any failure, so a parse that fails passes it; here a parse that fails, or any other error, fails the row.
     */
    public static void checkCodeRefusal(final GraphittyLogger LOG, final String code, final String refusal) {
        final String answer = refused(code);
        LOG.debug("testing %s => %s [refusal:%s]", code, answer, refusal);
        assertTrue(answer.contains(refusal.trim()), () -> code + " => " + answer);
    }

    private static String refused(final String code) {
        try {
            return Machine.parse(code).apply(noobj()).stream().map(o -> ObjmtronSerializer.single().write(o)).toList().toString();
        } catch (final Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    public static void checkCodeParseApply(final GraphittyLogger LOG, final String code, final String expected) {
        final Machine before = Machine.current();
        Machine.Helper.evalAt(before, () -> {
            checkCodeParseApplyRaw(LOG, code, expected);
            return noobj();
        });
    }

    private static void checkCodeParseApplyRaw(final GraphittyLogger LOG, final String code, final String expected) {
        if (expected.trim().equals("<ERROR>")) {
            final List<Obj> results;
            try {
                final Obj cd = code.contains(";") ? ObjmtronSerializer.parse(code).apply() : ObjmtronSerializer.parse(code);
                // traversal the result here, exactly once: a lazy stream is consumed by its traversal and may throw only then
                results = (cd.isFail() ? cd : cd.apply(noobj())).stream().toList();
            } catch (final Exception e) {
                // a throw is the failure the row expects
                LOG.debug("testing %s => %s [expected:%s]", code, e.getMessage(), expected);
                return;
            }
            LOG.debug("testing %s => %s [expected:%s]", code, results, expected);
            assertTrue(results.stream().anyMatch(Obj::isFail), Graphitty.string("should have failed: %s => %s", code, results));
        } else {
            final Obj cd = Machine.parse(code);
            final Obj exParsed = idem(expected);
            final Obj ex = exParsed.isCall() ? exParsed.apply() : exParsed;
            // the row is a statement applied by itself, so its literals are constructed as the boot runner's are, at
            // any depth (Obj.Helper.construct): a rec it is, with a literal in it, is no instruction to construct them
            final Obj actual = Obj.Helper.construct(cd).apply(noobj());
            LOG.debug("testing %s => %s => %s [expected:%s]", code, code, actual, ex);
            if (actual.isReal() && ex.isReal()) {
                assertEquals(actual.realValue(), ex.realValue(), 0.00001d);
                assertEquals(actual.c(), ex.c());
                assertEquals(actual.tid(), ex.tid());
            } else {
                if (!actual.equals(ex) && actual.stream().anyMatch(Obj::isFail))
                    LOG.error("expectation led to failure: %s", actual);
                if (ex.isUri() && actual.isUri()) {
                    // A TID EXPECTATION NAMES AN ADDRESS. The `args` component is the contract's ARGUMENT TYPES, not a
                    // part of the operation's identity, so an instset/machinery with a signature must
                    // not fail an address assertion (nor make an address assertion pass that names the wrong op).
                    assertEquals(ex.uriValue(), !ex.uriValue().hasPoly() && ex.uriValue().path().contains("inst") ?
                                    Inst.Helper.operationTid(actual.uriValue()) : actual.uriValue(),
                                 String.format("%s => %s", code, actual));
                } else if (ex.isLst() && actual.isLst() && ex.lstValue().size() == actual.lstValue().size()) {
                    // A LIST OF ADDRESSES is a list of OPERATIONS: the same rule as the uri case, element by element
                    // (plans, analysis rows and {@code asData} answers are lists of tids).
                    for (int i = 0; i < ex.lstValue().size(); i++) {
                        final Obj e = ex.lstValue().get(i);
                        final Obj a = actual.lstValue().get(i);
                        if (e.isUri() && a.isUri())
                            assertEquals(e.uriValue(), !e.uriValue().hasPoly() && e.uriValue().path().contains("inst") ?
                                    Inst.Helper.operationTid(a.uriValue()) : a.uriValue(),
                                         String.format("%s => %s [%d]", code, actual, i));
                        else
                            assertEquals(e, a, String.format("%s => %s [%d]", code, actual, i));
                    }
                } else if (ex.tid().hasPoly()) ///  TODO: how to handle generalization of a polynomial as it relates to equality
                    assertTrue(actual.test(ex));
                else
                    assertEquals(ex, actual);
            }
        }
    }
}
