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
/// ///////////////////////////////////////////////

import org.slf4j.bridge.SLF4JBridgeHandler;
import studio.phaseshift.metatron.algebra.Law;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.algebra.Scale;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.BasicProcessCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.typer.BasicTyper;
import studio.phaseshift.metatron.isa.m.mach.type.machine.BasicMachine;
import studio.phaseshift.metatron.isa.m.mach.type.network.NetworkSupervisor;
import studio.phaseshift.metatron.isa.m.mach.type.processor.Tracer;
import studio.phaseshift.metatron.isa.m.mach.type.processor.tracer.BasicTracer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.AbstractThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.CoreThread;
import studio.phaseshift.metatron.isa.m.mach.type.thread.mThread;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.LogObj;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.space.fsSpace;
import studio.phaseshift.metatron.isa.m.sys.sysInstSet;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.EmojiTable;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.space.http.httpClient;
import studio.phaseshift.metatron.isa.m.web.space.stdio.handler.mcp_stdioHandler;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRecClient;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_MACHINE_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.block_;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_INST_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.space.ws.wsServer.WS_CLIENT_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

public class BootLoader implements Rec, Feature.SelfClone {
    private static final String SUREFIRE_REAL_CLASS_PATH = "surefire.real.class.path";
    /// ////////////////////////////////////////////////////////////////////////
    /// the global variables that must be gc()'d on close
    /// ////////////////////////////////////////////////////////////////////////
    public static boolean BOOTING = true;
    /**
     * A single machine (a non-root frame) is being closed via pop/shutdown, rather than the whole boot. Set around
     * {@code AbstractMachine.close()}'s teardown so {@code GraphittyObjLogger} does not print its "no space embedded
     * logger" fallback while the frame's own log sink is being torn down with the rest of its spaces.
     */
    public static boolean CLOSING = false;

    public static boolean TESTING = false;
    public static boolean ONE_SHOT = false;

    /**
     * A COMPILE IS NEVER INTERACTIVE (-c; Marko, 2026-12-27): a console the boot opens is not built while it is set,
     * so the boot ends, the run stays one-shot and the compile runs. -e and -f keep the console a boot opens.
     */
    public static volatile boolean COMPILING = false;
    /**
     * Read-only type-test mode. When {@code true}, type-checking and obj
     * construction run without the incidental space-write (clone+save) side
     * effects: {@code Obj.Helper.objCheckAndSave} becomes check-only and
     * {@code Rec.test} resolves values without autoResolve. Defaults {@code false}
     * so production behavior is byte-for-byte unchanged; the test harness flips
     * this on to keep classification cheap and side-effect free.
     */
    public static boolean RO_TEST = false;

    public static volatile boolean REBOOT = false;
    /**
     * Exit code returned to the shell when a restart is requested.
     * {@code bin/metatron} loops when it sees this code.
     */
    public static final int EXIT_REBOOT = 100;

    public static java.util.function.IntConsumer EXIT_HANDLER = System::exit;
    private static final GraphittyLogger LOG;
    public static volatile Machine ROOT_MACHINE = null;
    public static Rec ARGS;
    /**
     * The levels every machine's log sink starts with, published to {@link Machine.Helper#bootstrap(Machine)} before the root is minted.
     */
    public static Rec LOG_LEVELS = rec(uri(WARN), lst(uri(ALL)));
    /**
     * Tracks the currently executing metatron thread on this Java thread.
     */
    public static final ThreadLocal<AbstractThread> CURRENT_THREAD = new ThreadLocal<>();
    /**
     * Keeps the main thread alive in headless mode (no console REPL to block it).
     * Not final: reset per boot — the system thread parks here until {@link #close()} releases it, and the latch is a
     * one-shot. A previous boot's countDown leaves it at zero, so a reboot in the same JVM (the test harness, the
     * :reboot loop) would let its system thread pass await() immediately and complete — writing its rhs into its rec —
     * while load() is still writing that rec, racing {@code Rec.Helper.stripNone} over the same LinkedHashMap.
     */
    private static CountDownLatch SHUTDOWN_LATCH = new CountDownLatch(1);

    static {
        LOG = Graphitty.log(new BootLoader());
    }

    /**
     * RESET THE CACHES A BOOT MAY SAFELY RESET — the ones that hold DERIVED answers, never the source data.
     * Called before anything mounts so a fresh VM never answers from the previous boot's memo:
     *
     * <pre>{@code BootLoader.resetMemos();}</pre>
     *
     * <p>What it clears, and why each is a memo:
     * <ul>
     *   <li>{@link Law.Helper#reset()} — the derivations snapshot (the defining equations instructions declare);</li>
     *   <li>{@link TheoryHelper#reset()} — the algebra memo (each type's algebra, as its {@code ?decq} answered);</li>
     *   <li>{@link Scale#reset()} — the units the boot's {@code ?decq} writes declared (Java's units remain);</li>
     *   <li>{@code Inst.Helper.resetMeetings()} — how two operands' types meet, decided once per pair of tids;</li>
     *   <li>{@code QCollection.LAZY_PUBLISH} — the reader hook, reinstalled by {@link PendingWrites#install()}.</li>
     * </ul>
     *
     * <p><b>A test VM keeps one memo across its boots</b> (Marko, 2026-12-16): {@code QCollection.ADMITTED}, the
     * {@code ?decq} claims its boots admitted, so a boot that publishes an equal claim at the same address skips the
     * tests it passed (over 40% of a test's boot). It is installed only when {@link #TESTING}, so a production reboot is
     * still a fresh world, and {@link #resetCaches()} drops it with the source data.
     *
     * <p><b>It does NOT touch the staged-write log or the build-time indices.</b> Those are written once, at CLASS
     * INITIALIZATION ({@code InstBuilder.create()}/{@code TypeBuilder.create()} compose them into
     * {@link PendingWrites}, {@code InstBuilder.DECLARED_FORMS}, {@code TypeBuilder.INSTS}), and a later boot never
     * runs that initialization again. Clearing them here made a declaration exist only in the boot that staged it:
     * the first VM (reset before its own imports stage) worked, every later VM lost its inst declarations, and a
     * law-derived rewrite (the distributed combiner) silently stopped firing. That is the bug this method exists to
     * prevent.
     */
    public static void resetMemos() {
        Law.Helper.reset();
        TheoryHelper.reset();
        Scale.reset();
        Inst.Helper.resetMeetings();
        QCollection.LAZY_PUBLISH = address -> false;
    }

    /**
     * RESET EVERYTHING, INCLUDING THE SOURCE DATA — the staged-write log and the build-time indices.
     *
     * <p>Use this only when the JVM's class initialization WILL RUN AGAIN afterwards (a fresh process, or a test that
     * reloads the instsets), because after this call nothing can replay what was already composed: the declarations
     * were staged once, at class-init. For a boot, call {@link #resetMemos()} instead — a boot must never delete its
     * own source of truth.
     */
    public static void resetCaches() {
        resetMemos();
        QCollection.ADMITTED = null;
        PendingWrites.reset();
        InstBuilder.reset();
        TypeBuilder.reset();
    }

    public static void main(final String[] args) throws IOException {
        // Route java.util.logging through SLF4J/logback so all logging is unified
        SLF4JBridgeHandler.removeHandlersForRootLogger();
        SLF4JBridgeHandler.install();
        // --- CLI flag parsing ------------------------------------------------
        String bootFile = null;
        String evalExpr = null;
        String filePath = null;
        String compileFile = null;
        boolean noData = false;
        String extraArgs = null;
        fURI webSocket = null;
        boolean generateMode = false;
        boolean pipeMode = false;
        boolean quiet = false;
        boolean mcp = false;
        boolean showVersion = false;
        boolean showHelp = args.length == 0;
        String legacyArgs = null;

        int i = 0;
        while (i < args.length) {
            final String arg = args[i];
            switch (arg) {
                case "-b", "--boot" -> {
                    if (++i < args.length) bootFile = args[i];
                    else {
                        System.err.println("metatron: -b requires a file argument");
                        EXIT_HANDLER.accept(1);
                    }
                }
                case "-w", "--ws" -> {
                    try {
                        if (++i < args.length) webSocket = f(args[i]);
                        else {
                            webSocket = f("ws://localhost:8555/mtron");
                        }
                    } catch (final Exception e) {
                        System.err.println("metatron: -w requires a legal websocket uri");
                        EXIT_HANDLER.accept(1);
                    }
                }
                case "-e", "--eval" -> {
                    if (++i < args.length) evalExpr = args[i];
                    else {
                        System.err.println("metatron: -e requires an expression argument");
                        EXIT_HANDLER.accept(1);
                    }
                }
                case "-f", "--file" -> {
                    if (++i < args.length) filePath = args[i];
                    else {
                        System.err.println("metatron: -f requires a file argument");
                        EXIT_HANDLER.accept(1);
                    }
                }
                case "-c", "--compile" -> {
                    if (++i < args.length) compileFile = args[i];
                    else {
                        System.err.println("metatron: -c requires an output file argument");
                        EXIT_HANDLER.accept(1);
                    }
                }
                case "-g", "--generate" -> {
                    if (++i < args.length) filePath = args[i];
                    else {
                        System.err.println("metatron: -g requires a file or directory argument");
                        EXIT_HANDLER.accept(1);
                    }
                    generateMode = true;
                }
                case "--no-data" -> noData = true;
                case "--mcp" -> mcp = true;
                case "-p", "--pipe" -> pipeMode = true;
                case "-q", "--quiet" -> quiet = true;
                case "-v", "--version" -> showVersion = true;
                case "-h", "--help" -> showHelp = true;
                default -> {
                    // positional: [rec expr], legacy, or bare expression
                    if (arg.startsWith("[")) {
                        if (args.length == 1) legacyArgs = arg;
                        else extraArgs = arg;
                    } else if (evalExpr == null && filePath == null) {
                        evalExpr = arg; // bare expression (no -e needed)
                        showHelp = false;
                    } else {
                        System.err.println("metatron: unknown option: " + arg);
                        System.err.println("Try 'metatron --help' for more information.");
                        EXIT_HANDLER.accept(1);
                    }
                }
            }
            i++;
        }

        // --- stdio MCP mode ---------------------------------------------------
        // --mcp claims stdin and stdout for the protocol, so it can not share them with a mode that reads
        // stdin (-p) or prints one result and exits (-e/-f/-c), nor with a websocket client run (-w).
        if (mcp && (evalExpr != null || filePath != null || pipeMode || generateMode || null != webSocket)) {
            System.err.println("metatron: --mcp can not be combined with -e/-f/-c/-p/-g/-w (it owns stdin and stdout)");
            EXIT_HANDLER.accept(1);
        }
        // take stdout before anything can write to it: fd 1 is the mcp wire on a stdio session
        if (mcp) studio.phaseshift.metatron.isa.m.web.space.stdio.StdioProtocol.install();
        // -c compiles the file -f names, and runs nothing: no expression, no piped input
        if (null != compileFile && (null == filePath || generateMode || null != evalExpr || pipeMode)) {
            System.err.println("metatron: -c compiles the file -f names, with no -e, -p or -g");
            EXIT_HANDLER.accept(1);
        }
        if (noData && null == compileFile) {
            System.err.println("metatron: --no-data goes with -c");
            EXIT_HANDLER.accept(1);
        }

        // --- Immediate-exit flags -------------------------------------------
        if (showVersion) {
            System.out.println("metatron " + METATRON_VERSION);
            EXIT_HANDLER.accept(0);
        }
        if (showHelp) {
            printHelp();
            EXIT_HANDLER.accept(0);
        }

        if (generateMode) {
            final Generator generator = new Generator(filePath);
            generator.start();
            EXIT_HANDLER.accept(0);
        }

        // --- An -f file's header: its boot args when no boot is given (-b) ---------------
        // Marko, 2026-12-27: "the boot args are used when no boot is provided". A compiled file names the boot it was
        // linked against there, and an app the boot it runs on. The body is the source with its header blanked, its
        // lines where they were.
        String fileBody = null;
        Rec fileArgs = null;
        if (null != filePath && !generateMode) {
            try {
                final var parsed = mParser.m_source_header().parse(Files.readString(Path.of(filePath)));
                if (parsed.isFailure())
                    throw MTronException.of("invalid header in %s (offset %d): %s", filePath, parsed.getPosition(),
                                            parsed.getMessage());
                final mParser.SourceHeader header = parsed.get();
                fileBody = header.body();
                if (null == bootFile && header.present()) fileArgs = header.metadata();
            } catch (final IOException | MTronException e) {
                System.err.println("metatron: " + e.getMessage());
                EXIT_HANDLER.accept(1);
            }
        }

        // --- Boot file resolution: -b flag -> the -f file's header -> $METATRON_BOOT env -> null ----
        if (bootFile == null && (null == fileArgs || !fileArgs.has(BOOT))) bootFile = System.getenv("METATRON_BOOT");
        // an stdio session with no profile of its own gets the portless one
        if (bootFile == null && mcp) bootFile = "boot/mcp.boot.mtron";

        // --- Suppress diagnostic output for eval/piping mode -----------------
        if (quiet || evalExpr != null || filePath != null) LogObj.setSLF4J("error");

        // --- Build ARGS rec for load() --------------------------------------
        if (legacyArgs != null) {
            // legacy: single mtron-expression string
            try {
                ARGS = ObjmtronSerializer.parse(legacyArgs).as();
                if (!quiet)
                    LogObj.setSLF4J(
                            ARGS.has(uri("log"))
                                    ? ARGS.at(uri("log")).uriValue().toString()
                                    : "info");
            } catch (final Exception e) {
                LOG.error(e);
                EXIT_HANDLER.accept(1);
            }
            if (!quiet) LOG.info("unparsed boot args:\n%s", legacyArgs);
        } else {
            ARGS = rec();
            // merge extra mtron-rec args (e.g. '[log=>info,a=>b]')
            if (extraArgs != null) {
                try {
                    ARGS.jvm().putAll(ObjmtronSerializer.parse(extraArgs).as().jvmAs());
                } catch (final Exception e) {
                    LOG.error(e);
                    EXIT_HANDLER.accept(1);
                }
            }
            // -b flag takes priority over any boot in extraArgs
            if (bootFile != null) ARGS.jvm().put(uri(BOOT), uri(bootFile));
            if (evalExpr != null || filePath != null || quiet || mcp) ARGS.jvm().putIfAbsent(uri("log"), uri("error"));
            if (mcp) ARGS.jvm().put(uri(MCP), uri(STDIO));
            if (null != webSocket) ARGS.jvm().put(uri(WS), uri(webSocket));
            if (null != fileArgs) mergeHeader(ARGS, fileArgs);
        }

        // the boot a compile links against, as it was asked for (prepareBootSource resolves it)
        final Obj linkBoot = ARGS.has(BOOT) ? ARGS.at(BOOT) : noobj();
        String bootSource = null;
        try {
            bootSource = prepareBootSource(ARGS, true, quiet);
        } catch (final IOException | MTronException e) {
            LOG.error(e);
            EXIT_HANDLER.accept(1);
        }

        // a profile can declare `mcp => stdio` itself (so `-b boot/mcp.boot.mtron` behaves like the flag):
        // the header args are parsed by now, and fd 1 has to be claimed before the profile prints anything
        if (!mcp && ARGS.has(uri(MCP))) studio.phaseshift.metatron.isa.m.web.space.stdio.StdioProtocol.install();

        // --- Boot the system ------------------------------------------------
        if (evalExpr != null || filePath != null) ONE_SHOT = true;
        COMPILING = null != compileFile;
        BootLoader.load(ARGS, bootSource);

        // --- Evaluate expression or file, print result to stdout, exit ------
        if (evalExpr != null || filePath != null) {
            int exitCode = 0;
            try {
                // Read piped stdin (-p flag, _ placeholder binds to this)
                Obj stdinObj = noobj();
                if (pipeMode) {
                    final String stdinStr = new String(System.in.readAllBytes()).trim();
                    // piped stdin is a value, read as one: its literals constructed (mParser.parseValue)
                    if (!stdinStr.isEmpty()) stdinObj = mParser.parseValue(stdinStr).apply();
                }
                // Evaluate expression
                final Obj result;
                if (!stdinObj.isNoObj()) {
                    // Piped: parsed expression applied with stdin as lhs
                    // e.g. "_ + 5" with stdin "3" → plus(_, 5).apply(3) → 8
                    result = Obj.Helper.construct(mParser.parse(evalExpr)).apply(stdinObj);
                } else if (evalExpr != null) {
                    result = Machine.evaluate(evalExpr);
                } else if (null != compileFile) {
                    result = compile(filePath, fileBody, compileFile, linkBoot, noData);
                } else {
                    result = Machine.evaluate(fileBody);
                }
                if (!result.isNoObj()) {
                    System.out.print(ObjmtronSerializer.single().write(result) + "\n");
                    // member by member, as the console does: a statement's fail comes back beside what later ones answer
                    result.stream().filter(o -> o.isFail() || o.isCaughtFail())
                            .forEach(o -> MTronException.emitStackTrace(o.asFail().jvm()));
                }
            } catch (final Exception e) {
                System.err.println("metatron: " + e.getMessage());
                exitCode = 1;
            } finally {
                COMPILING = false;
                close();
                EXIT_HANDLER.accept(REBOOT ? EXIT_REBOOT : exitCode);
            }
        }

        // --- Headless mode: signal restart via exit code -----------------
        // not while serving a stdio session: exiting 100 makes bin/metatron swap the JVM under a live pipe,
        // which strands in-flight requests and answers a strict client's next initialize with silence
        if (REBOOT && !mcp) {
            BootLoader.close();
            System.exit(EXIT_REBOOT);
        } else if (REBOOT) LOG.warn("reset ignored while serving mcp stdio — restart the harness to reboot the vm");
    }

    /**
     * -w: THE FIRST THING AFTER BOOT — connect {@code target}, name it //0, and point the console's lines at it
     * ({@code :remote //0}). An ordinary ws client and prefix: nothing about the wire changes.
     */
    static fURI attachWebSocket(final fURI target) {
        final WebSocketRecClient ws = new WebSocketRecClient(new WebSocketRec(
                mutableMap(uri(HOST), uri(target)),
                WS_CLIENT_TID,
                CommonUtil.mintShortUUID(f("::net/client/ws"), true)));
        //ws.connect();
        Machine.current().network().registerPrefix(f("//0"), target);
        final Console console = Console.LOCAL_INSTANCE;
        if (null != console) {
            final Obj command = console.at("menu/remote");
            if (!command.isNoObj())
                command.apply(str("//0"));
        }
        return target;
    }

    private static void printHelp() {
        final String help = """
                Usage: metatron [OPTIONS]

                metatron: a ring-oriented virtual machine and language

                options:
                  -b, --boot <file>       boot configuration file (env: $METATRON_BOOT)
                  -w, --ws <uri>          boot, then point the console at a metatron node (prefix //0)
                  -e, --eval <expr>       evaluate an mtron expression
                  -f, --file <file>       evaluate an mtron source file; no -b boots header [== | [boot=>..] | ==]
                  -c, --compile <file>    compile the -f file into <file>; with -b it links to the boot
                  --no-data               with -c: the compile reads no data; the program is planned when it runs
                  -g, --generate <file>   generate a custom mtron boot
                  -p, --pipe              read stdin as pipe input
                  --mcp                   mcp server on stdin/stdout (defaults to -b boot/mcp.boot.mtron)
                  -q, --quiet             suppress diagnostic output (for piping)
                  -v, --version           print version and exit
                  -h, --help              show this help message

                  A bare positional argument is treated as an -e expression.

                examples:
                  metatron "1 + 2"
                  metatron "1 + 2" | metatron -p "_ + 5"
                  metatron -f bomb.mtron
                  metatron -f app.mtron -c app.c.mtron                             # compile and link to core
                  metatron -b boot/console.boot.mtron -f app.mtron -c app.c.mtron  # compile and link the boot
                  metatron -b boot/boot.mtron
                  METATRON_BOOT=boot/peer.boot.mtron metatron "*/sys/env/USER"

                """;
        System.out.print(help);
    }

    /**
     * -c: COMPILE THE -f FILE AND RUN NONE OF IT ({@link Machine#compile}), and write the compiled program to {@code
     * out} as mtron, one statement a line ({@link ObjmtronUISerializer#writeProgram}). The compiler is a linker (Marko,
     * 2026-12-27): it links the program's names against the vocabulary of the machine it compiles on, the boot's, and
     * leaves a name it can not link to link when the program runs. A program compiled on a boot starts with a header
     * naming it ({@code [== | [boot=><boot>] | ==]}), the boot -f boots to run it when no -b is given. stderr reports
     * the time, the names this machine does not know, left to link when the program runs, and the instruction sets
     * beyond the core the program links against.
     *
     * @return noobj: a compile answers nothing
     */
    private static Obj compile(final String in, final String body, final String out, final Obj boot, final boolean noData)
            throws IOException {
        if (MIME.MIMEType.APPLICATION_MTRON != MIME.MIMEType.fromExtension(out, MIME.MIMEType.APPLICATION_MTRON))
            throw MTronException.of("-c writes mtron (%s), not %s", MIME.MIMEType.APPLICATION_MTRON.value, out);
        final long start = System.nanoTime();
        // the compile's reads of data are known (Cache.TOUCHED), and with --no-data refused (Cache.NO_DATA)
        final AtomicBoolean touched = new AtomicBoolean();
        ScopedValue.Carrier compiling = ScopedValue.where(Cache.TOUCHED, touched);
        if (noData)
            compiling = compiling.where(Cache.NO_DATA, Boolean.TRUE);
        final Obj compiled = compiling.call(() -> Machine.compile(body));
        if (compiled.isFail())
            throw MTronException.of(compiled.asFail().jvm());
        final String header = boot.isUri()
                ? "[== | " + ObjmtronSerializer.single().write(rec(new LinkedHashMap<>(Map.of(uri(BOOT), boot)))) + " | ==]\n"
                : "";
        // one statement a line, laid out as an instruction's body is, by the pretty printer (Marko, 2026-12-27)
        Files.writeString(Path.of(out), header + ObjmtronUISerializer.prettyPrint().writeProgram(compiled) + "\n");
        System.err.printf("metatron: compiled %s to %s in %d ms%n", in, out, (System.nanoTime() - start) / 1_000_000);
        final Set<String> unknown = new TreeSet<>();
        final Set<String> vocabulary = new TreeSet<>();
        links(compiled, unknown, vocabulary);
        if (!unknown.isEmpty())
            System.err.printf("metatron: unknown here, left to link when it runs: %s%n", String.join(", ", unknown));
        if (!vocabulary.isEmpty())
            System.err.printf("metatron: linked against %s%n", String.join(", ", vocabulary));
        // A COMPILE THAT READ DATA PLANNED AGAINST IT (Marko, 2026-12-27): a written program outlives the data it was
        // planned on, where the compile cache never keeps such a compile
        if (touched.get())
            System.err.println("metatron: the compile read data, so the program is planned against it as it stands: "
                               + "recompile when it changes, or compile with --no-data (::compiler/process/data => false) "
                               + "to plan it when it runs");
        return noobj();
    }

    /**
     * The names a compiled program calls that this machine does not know, at any depth, a blocking instruction's
     * arguments included (a cut's code links where it is received, and a name unknown here may be known there), and the
     * instruction sets beyond the core ({@code /m}) its linked calls come from. An unlinked call this machine knows (a
     * read, or an end after a call it could not type) links when it runs, and is not reported: only a boot that knows a
     * name could link it here. A name is known when reading it answers its declarations, as the resolver reads them.
     */
    private static void links(final Obj obj, final Set<String> unknown, final Set<String> vocabulary) {
        if (obj.isNoObj())
            return;
        if (obj.isCode()) {
            obj.asCode().insts().forEach(inst -> links(inst, unknown, vocabulary));
            return;
        }
        if (obj.isRel()) {
            links(obj.asRel().first(), unknown, vocabulary);
            links(obj.asRel().second(), unknown, vocabulary);
            return;
        }
        if (!obj.isInst())
            return;
        final Inst inst = obj.asInst();
        final fURI operation = inst.tid().basePath();
        if (inst.hasf())
            Machine.current().instset().members().stream().map(member -> member.vid()).filter(Objects::nonNull)
                    .filter(operation::hasPrefix)
                    .max(Comparator.comparingInt((final fURI vid) -> vid.toString().length()))
                    .filter(vid -> !M_ISA_TID.equals(vid))
                    .ifPresent(vid -> vocabulary.add(vid.toString()));
        else if (Machine.read(operation).isNoObj())
            unknown.add(operation.toString());
        inst.args().elements().forEach(arg -> links(arg, unknown, vocabulary));
    }

    /**
     * Resolve the boot address to a LOCAL FILE path.  A bare path (no {@code ://}) and a {@code file://} uri are
     * taken as file paths; an {@code http(s)://} uri (or any other {@code ://} scheme) is fetched once and cached
     * to a temp file.  Idempotent: resolving an already-local path returns it unchanged.
     */
    static fURI resolveBootFile(final fURI bootUri) throws IOException {
        if (!bootUri.hasScheme() || bootUri.scheme().equalsIgnoreCase("file"))
            return bootUri.localize().trim();
        // http(s):// (or any other scheme) — fetch once and cache to a temp file
        final String text = httpClient.fetchText(bootUri);
        final Path tmp = Files.createTempFile("metatron-boot-", ".mtron");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        return f(tmp.toString());
    }

    private static void mergeHeader(final Rec args, final Rec header) {
        // An explicit setting on the invocation takes precedence over the selected profile.
        final Obj refuse = args.at("typer/refuse_redefinition");
        args.jvm().putAll(header.jvm());
        if (!refuse.isNoObj()) {
            // A path key and a nested field would otherwise yield both values on a read.
            args.jvm().remove(uri("typer/refuse_redefinition"));
            args.at(uri("typer/refuse_redefinition"), refuse, MUTABLE);
        }
    }

    private static String readBootSource(final Rec args, final boolean legacy, final boolean quiet) throws IOException {
        final fURI address = args.at(BOOT).uriValue();
        final Path bootPath = Path.of(address.toString());
        final String source = Files.readString(bootPath);
        final var parsed = mParser.m_source_header().parse(source);
        if (parsed.isFailure())
            throw MTronException.of(
                    "invalid boot header in %s (offset %d): %s", bootPath, parsed.getPosition(), parsed.getMessage());
        final mParser.SourceHeader header = parsed.get();
        if (header.present()) {
            mergeHeader(args, header.metadata());
        } else if (legacy) {
            mergeLegacyBootArgs(args, bootPath, source, quiet);
        }
        return header.body();
    }

    private static void mergeLegacyBootArgs(
            final Rec args, final Path bootPath, final String source, final boolean quiet) {
        final List<String> lines = source.lines().toList();
        final int start = IteratorUtil.indexedStream(lines.iterator())
                .filter(line -> line.get1().startsWith("[== boot args ==]"))
                .map(line -> line.get0())
                .findFirst()
                .orElse(-1);
        if (start < 0) return;
        final int end = IteratorUtil.indexedStream(lines.iterator())
                .filter(line -> line.get1().startsWith("[===============]"))
                .map(line -> line.get0())
                .findFirst()
                .orElse(-1);
        if (end <= start) {
            LOG.warn("boot args section not properly closed in %s", bootPath);
            return;
        }
        final String header = String.join("\n", lines.subList(start + 1, end));
        if (!quiet) LOG.info("header boot args:\n%s", header);
        final Obj parsed = ObjmtronSerializer.parse(header);
        if (parsed.isRec()) mergeHeader(args, parsed.asRec());
        else LOG.warn("boot args block did not parse as a rec — ignoring: %s", parsed);
    }

    private static String prepareBootSource(final Rec args, final boolean legacy, final boolean quiet)
            throws IOException {
        final Set<fURI> visited = new HashSet<>();
        while (args.has(BOOT)) {
            final fURI requested = args.at(BOOT).uriValue();
            if (!visited.add(requested)) throw MTronException.of("boot profile selection repeats %s", requested);
            final fURI file = resolveBootFile(requested);
            final fURI local = file.isAbsolute() ? file.resolve().asAbsolute() : file;
            args.at(uri(BOOT), uri(local), MUTABLE);
            final String source = readBootSource(args, legacy && visited.size() == 1, quiet);
            final Obj selected = args.at(BOOT);
            if (selected.isUri() && (local.equals(selected.uriValue()) || requested.equals(selected.uriValue()))) {
                args.at(uri(BOOT), uri(local), MUTABLE);
                return source;
            }
        }
        return "";
    }

    public static void load(final Rec args) {
        load(args, null);
    }

    private static void load(final Rec args, final String bootSource) {
        if (BOOTING) {
            final String source;
            try {
                source = bootSource == null ? prepareBootSource(args, false, true) : bootSource;
            } catch (final IOException e) {
                throw MTronException.of(e);
            }
            LOG.info("final boot args:\n%s", args);
            final Obj logLevel = args.at(LOGG).orElse(uri(WARN));
            LogObj.setSLF4J(logLevel.uriValue().toString());
            LOG.info("%s", Graphitty.sillyPrint("booting metatron", true, true));
            /// /// INITIAL PHASE OF BOOT PROCESS /// ///
            Runtime.getRuntime().addShutdownHook(new Thread(BootLoader::close));
            LOG.info(
                    "available instruction sets\n\t(via %s%s)%s",
                    "META-INF/services/",
                    InstSet.class.getCanonicalName(),
                    InstSet.loadInstSetProvider(ALL)
                            .map(p -> p.type()
                                    .getAnnotation(InstSet.JREService.class)
                                    .vid())
                            .reduce("", (a, b) -> a + "\n\t\t" + b));
            /// /// SET THE TRACER'S STACK STATE /// ///
            // the tracer is the processor's, in the typer's form: its `stack` field names the trace points, every one
            // off by default, and a boot profile names only the points it overrides (`tracer/stack => [java_stack =>
            // true]`)
            LOG.info("registering the {{c}}x_ers{{X}}...");
            Rec tracerStack =
                    rec(new java.util.LinkedHashMap<>(Tracer.defaults().jvm()));
            for (final java.util.Map.Entry<Obj, Obj> point :
                    args.at("tracer/stack").orElse(rec()).asRec().recValue().entrySet())
                tracerStack = tracerStack.at(point.getKey(), point.getValue());
            final Tracer tracer = BasicTracer.of(
                    rec(STACK, tracerStack, TIMEOUT, rec("future", real(5000.0, mathInstSet.MATH_MILLIS_TID, null)),
                        Tracer.FAIL, rec(HALT, jnt(10L))));
            LOG.info("{{c}}tracer{{X}} registered: %s", tracer);
            /// /// INSTRUCTION SIGNATURE ENCODING /// ///
            // the `args` component of an instruction tid is OPT-IN and read from a JVM system property ONCE, at
            // MInst's class-init -- so the instsets' boot-time registrations are minted long before anything can
            // ask. Print the state: otherwise a tid expectation that lacks `args=[...]` looks like a resolver bug
            // when it is only that `-Dmtron.inst.args-in-tid=true` never reached this JVM (the pom property feeds
            // surefire, not a console/launcher JVM).
            // ON is the norm, so it is INFO; OFF is a deliberate opt-out and says so at WARN — an accidental
            // `-Dmtron.inst.args-in-tid=false` is the failure that would otherwise look like a resolver bug (tids
            // that "lost" their args).
            if (MInst.ARGS_IN_TID)
                LOG.info("{{c}}inst args in tid{{X}}: true — instruction tids carry their declared argument types");
            else LOG.warn("{{c}}inst args in tid{{X}}: false — instruction tids omit their declared argument types");
            /// /// SET THE TYPER'S CHECK STATE /// ///
            // the typer IS the state: its `check` field names the type-check points, and the boot default is every
            // point ON except code_resolve. A boot profile names only the points it wants to OVERRIDE
            // (`typer/check => [code_resolve => true]`; the legacy `typer/stage` written form is honored too), merged
            // over that default — naming one point must not silently disable the other four.
            Rec typerCheck = rec(new java.util.LinkedHashMap<>(Typer.defaults().jvm()));
            final java.util.Map<Obj, Obj> checkOverrides = args.at("typer/check")
                    .orElse(args.at("typer/stage").orElse(rec()))
                    .asRec()
                    .recValue();
            for (final java.util.Map.Entry<Obj, Obj> stage : checkOverrides.entrySet())
                typerCheck = typerCheck.at(stage.getKey(), stage.getValue());
            final Typer typer = BasicTyper.of(typerCheck);
            final Obj refuse = args.at("typer/refuse_redefinition");
            if (!refuse.isNoObj()) typer.at(uri(Typer.REFUSE_REDEFINITION), refuse, MUTABLE);
            // the unfold bounds the same way: a profile names only the bounds it changes (`typer/unfold => [uri =>
            // 1000]`),
            // written over the defaults the typer seeds
            for (final java.util.Map.Entry<Obj, Obj> bound :
                    args.at("typer/unfold").orElse(rec()).asRec().recValue().entrySet())
                typer.at(
                        uri(Typer.UNFOLD.name() + "/"
                                    + bound.getKey().uriValue().name()),
                        bound.getValue(),
                        MUTABLE);
            LOG.info("{{c}}typer{{X}} registered: %s", typer);
            /// /// START OF BOOTING PROCESS /// ///
            String hostname = null;
            try {
                hostname = InetAddress.getLocalHost().getHostName();
            } catch (final Exception e) {
                hostname = System.getenv(HOSTNAME);
            }
            if (null == hostname) LOG.warn("booting metatron on a non-networked jvm");
            else {
                args.at(LOCAL, uri(hostname), MUTABLE);
            }
            final fURI SYS_VID = f("/sys");

            final Space sysSpace = memSpace.of(SYS_VID.extend(ALL), null);
            sysSpace.addQ(QCollection.docQ());
            sysSpace.addQ(QCollection.subQ());
            sysSpace.addQ(QCollection.incrQ());
            sysSpace.addQ(QCollection.mimeQ());
            sysSpace.addQ(QCollection.lockQ());
            Machine.write(f("/sys?docq"), QCollection.Docs.doc("local system resources"));
            Machine.write(f("/sys/mach?docq"), QCollection.Docs.doc("machine templates"));
            Machine.write(f("/sys/mach/default?docq"), QCollection.Docs.doc("default machine template"));
            Machine.write(
                    "/sys/info",
                    auto_(instB(SYS_INST_TID.extend("sys_stat"), lst())).tryToInst());
            Machine.write(f("/sys/info?docq"), QCollection.Docs.doc("local physical machine information"));
            Machine.write(f("/sys/thread?docq"), QCollection.Docs.doc("metatron threads globally"));
            // published before the root is minted: bootstrap seeds the sink during construction, so [log=>…] must be
            // readable by then
            LOG_LEVELS = rec(logLevel, lst(uri(ALL)));
            /// CREATE A ROUTER AND ATTACH IT TO SYS
            // minted from the template at /sys/mach, so the root has all five slots. Built by the
            // pattern/vid constructor it had only pattern, primary, memory and network — an address space
            // that could not execute, and whose ::compiler and ::proc were simply absent.
            // The root's vid is `/` — the one address that is not inside any space, which is the correct
            // description of a frame of reference. It is deliberately NOT written into /sys any more: a root
            // stored inside the address space it defines is what forced the old /sys/router self-reference.
            // `*` reaches it instead, through Memory's fallback to the machine's own rec.
            ROOT_MACHINE = BasicMachine.of(MACH_MACHINE_TID, f("::"));
            Machine.current(Machine.root()); // the boot runs as root: every library registers where it is written
            // Machine.current().memory().addSpace(sysSpace.self(sysSpace.jvm(), sysSpace.tid(),
            // SYS_VID.extend("space/sys")).as());
            LOG.debug("router location: %s", ROOT_MACHINE.vid());
            // the typer is the compiler's fourth stage, so its state lives at ::compiler/process/typer — install the instance
            // the boot configured rather than a global registry
            final BasicProcessCompiler process = new BasicProcessCompiler(mutableMap(uri(TYPER), typer), null);
            ROOT_MACHINE.compiler(new BasicCompiler(mutableMap(uri(PROCESS), process), null));
            // the tracer is the processor's, so its state lives at ::proc/tracer, as the typer's at ::compiler/process/typer
            ROOT_MACHINE.processor().at(uri(TRACER), tracer, MUTABLE);
            Machine.write(f("/sys/tmp"), str("""

                                                     use /sys/tmp as a temporary location for objs.
                                                     note that /sys/tmp can be automatically garbage collected at any time.

                                                     """));
            Machine.write(
                    f("/sys/emoji"),
                    EmojiTable.EMOJIS.entrySet().stream()
                            .map(kv -> rel(uri(kv.getKey()), str(kv.getValue())))
                            .collect(new CommonUtil.RecCollector()));
            // LOAD STDIO INSTRUCTIONS
            Machine.write(
                    "/sys/io/stdout",
                    docWrap(
                            instC(
                                    f("/sys/io/stdout").dom(ALL.maybe()).rng(ALL.maybe()),
                                    lst(T(ALL.maybe())),
                                    (lhs, inst) -> {
                                        final Object arg = inst.arg(0).jvm();
                                        if (arg != null) mSystem.out().println(arg);
                                        return lhs;
                                    }),
                            "maybe an obj",
                            "maybe an obj",
                            Map.of(),
                            "prints arg jvm object to stdout (the terminal, or the std:out of the answer whose evaluation printed it) and emits lhs obj as rhs obj"));
            Machine.write(
                    "/sys/io/stdin",
                    block_(docWrap(
                            instC(f("/sys/io/stdin").dom(ALL.maybe()).rng(STR_TID), lst(), (lhs, inst) -> {
                                final Scanner scanner = new Scanner(System.in);
                                final String input = scanner.nextLine();
                                return str(input);
                            }),
                            "maybe an obj",
                            "a single line of input",
                            Map.of(),
                            "read a line of input from the running terminal"))
                            .tryToInst());
            // Machine.authority().registerRedirect(f("stdout"), f("/sys/io/stdout"));
            // Machine.authority().registerRedirect(f("stdin"), f("/sys/io/stdin"));
            /// LOAD DEFAULT INSTRUCTION SET (/m and /m/mach)
            // THE READER HOOK AND THE CACHES COME FIRST: an algebra read happens during a set's own setup, so the
            // lazy `?decq` publication must be installed before the first mount, and the memos (TheoryHelper's
            // algebras, Law.Helper's derivations) must not carry a previous boot's answers.
            resetMemos();
            PendingWrites.install();
            if (TESTING && null == QCollection.ADMITTED)
                QCollection.ADMITTED = new java.util.concurrent.ConcurrentHashMap<>();
            // InstSet.mount is the ONE access point: an ISA is registered for address AND referred into the machine's own
            // instset. Hand-registering these three with addSpace alone is why `instset()` could not answer for
            // /m — the base language — while it answered for every ISA imported later through `import`.
            final InstSet m = new mInstSet();
            InstSet.mount(m);
            m.setup();
            //
            final InstSet sys = new sysInstSet();
            InstSet.mount(sys);
            sys.setup();
            ///  LOAD SYSTEM ENVIRONMENTAL VARIABLES
            System.getenv().entrySet().stream()
                    .map(kv -> new AbstractMap.SimpleEntry<>(
                            SYS_VID.extend("env").extend(kv.getKey()), str(kv.getValue())))
                    .sorted(Map.Entry.comparingByKey(Comparator.comparing(fURI::name)))
                    .forEach(kv -> Machine.write(kv.getKey(), kv.getValue()));

            //
            final InstSet mach = new machInstSet();
            InstSet.mount(mach);
            mach.setup();
            /// PUBLISH THE STAGED DECLARATIONS NO SET CLAIMED
            // a set publishes its own jurisdiction at mount (PendingWrites.drainUnder in AbstractInstSet.setup), so the
            // residue is what sits outside every mounted prefix: a leaf-vid set's `…?decq` write is BESIDE its vid, not
            // under it, and the jurisdiction rule (the address equals the prefix or starts with prefix + "/") therefore
            // never reaches it. Only the DECLARATIONS are swept: `?decq`/`?docq` are value replaces and therefore
            // idempotent, while re-publishing an instruction or a type into an already populated space re-registers it
            // (see PendingWrites' class javadoc). An empty log answers 0, which is the ordinary case.
            PendingWrites.drainRest();
            /// WRITE THE BOOT ARGS TO THE ROUTER STACK
            Machine.write(f("boot/args"), args);
            Thread.currentThread().setName("metatron-main");
            // a fresh latch per boot: the system thread parks on it until close() releases it, and the latch is a
            // static one-shot — a previous boot's countDown left it at zero, so this boot's system thread would
            // otherwise pass await() and complete while load() still writes it into /sys/thread/main.
            SHUTDOWN_LATCH = new CountDownLatch(1);
            LOG.info("starting system thread");
            final CoreThread systemThread = docWrap(
                    CoreThread.core(
                            instLambda(_ -> {
                                try {
                                    SHUTDOWN_LATCH.await();
                                } catch (final InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }
                                return noobj();
                            }),
                            mThread.CURRENT_SYS_THREAD.extend("main")),
                    "this root thread waits till all child threads are complete and then releases a latch to initiate metatron shutdown procedure");
            systemThread.applyAsync();
            Machine.write(mThread.CURRENT_SYS_THREAD.extend("main"), systemThread);
            BootLoader.CURRENT_THREAD.set(systemThread);
            ///////////////////////////////////////////////////////////////
            if (args.has(uri(Tokens.BOOT))) {
                LOG.info(
                        "\t {{m}}BEGIN:{{g}} evaluating provided boot loader: {{b}}%s{{X}}\n",
                        args.at(uri(Tokens.BOOT)).uriValue());
                final Path bootPath = Path.of(args.at(Tokens.BOOT).uriValue().toString());
                fsSpace.makeFile(bootPath).vid(f("boot/file"));
                final long count = Machine.Helper.evaluate(source, e -> {
                            LOG.error(
                                    "{{r}}%s{{X}} starting at line {{y}}%d{{X}}\n%s",
                                    e.parseException(), e.lineNumber() + 1, e.lineString());
                            if (Tracer.Helper.javaStack()) e.parseException().printStackTrace(System.err);
                        })
                        .count();
                LOG.info(
                        "processed boot input: {{b}}%s{{/b}} {{g}}[{{y}}out: %d{{/y}}]{{/g}}",
                        args.at(Tokens.BOOT).uriValue(), count);
                LOG.info(
                        "\t {{m}}END:{{g}} evaluating provided boot loader: {{b}}%s{{X}}\n",
                        args.at(uri(Tokens.BOOT)).uriValue());
            }
            // a stdio session was asked for and the profile did not mount a carrier — attach the default
            // one. Idempotent by construction (mcp_stdioHandler.serving()), so a profile that DID mount one
            // wins and --mcp stays sugar over the profile rather than a competing code path.
            if (args.has(uri(MCP)) && !mcp_stdioHandler.serving()) {
                LOG.info("attaching the default mcp stdio carrier");
                // a fallback must never take the boot down with it: a profile that failed to mount its own
                // carrier still deserves to report why, rather than dying with no output at all (2026-09-26)
                try {
                    final Obj attached = mcp_stdioHandler.of(rec(mutableMap(uri(HOST), uri("mcp_mtron"))));
                    if (attached.isFail()) LOG.error("unable to attach the default mcp stdio carrier: %s", attached);
                } catch (final Throwable e) {
                    LOG.error(
                            "unable to attach the default mcp stdio carrier: %s",
                            null == e.getMessage() ? e.getClass().getName() : e.getMessage());
                }
            }
            // the log sink is no longer written here: Machine.Helper.bootstrap(machine) seeds one per machine at
            // <vid>/sys/log
            // from LOG_LEVELS (published above), and GraphittyObjLogger reads it ~-relative per frame.
            /////////////////////////////////////////////////////////////////
            // -w: THE FIRST THING AFTER BOOT — connect the running metatron, name it //0, and point the console's
            // lines at it. An ordinary ws_client and prefix, before BOOTING lets the console read its first
            // prompt, so the prompt already carries move(//0)..; nothing about the wire changes
            if (args.has(uri(WS))) {
                try {
                    attachWebSocket(args.at(uri(WS)).uriValue());
                } catch (final Exception e) {
                    LOG.error("unable to remote the console to -w: %s", e.getMessage());
                }
            }
            LOG.info("%s {{g}}successfully{{/g}} booted", Graphitty.sillyPrint("metatron", true, true));
            BOOTING = false;
            System.gc();
            /// /// END OF BOOTING PROCESS /// ///
            // If a console (or other blocking component) was loaded from the boot script, it
            // will have blocked mParser.eval() above and we never reach here.  In headless mode
            // (no console, not testing) we reach here immediately -- park the main thread so the
            // JVM stays alive until SIGTERM triggers close() → SHUTDOWN_LATCH.countDown().
            final String surefireClassPath = System.getProperty(SUREFIRE_REAL_CLASS_PATH);
            if (!TESTING && !ONE_SHOT && (surefireClassPath == null || surefireClassPath.isEmpty())) {
                try {
                    SHUTDOWN_LATCH.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        } else {
            LOG.warn("boot processes previously completed -- ignoring request to boot");
        }
    }

    public static void close() {
        try {
            BOOTING = true;
            SHUTDOWN_LATCH.countDown(); // release headless main-thread park (no-op if already 0)
            if (!ONE_SHOT) LOG.none("\n");
            Machine.Helper.closeSources();
            Machine.root().close();
            // the root closed its own level; a frame that connected and was never popped still holds a supervised one
            NetworkSupervisor.closeAll();
            ROOT_MACHINE = null;
            ARGS = null;
            ThreadExecutor.instance().shutdown();
            LOG.info("%s {{g}}successfully{{/g}} shutdown", Graphitty.sillyPrint("metatron", true, true));
        } catch (final Exception e) {
            LOG.error("%s {{r}}unsuccessfully{{/r}} shutdown: %s\n\t", Graphitty.sillyPrint("metatron", true, true), e);
        }
    }

    @Override
    public Map<Obj, Obj> jvm() {
        return ARGS.jvm();
    }

    @Override
    public Rec self(final Object jvm, final fURI tid, final fURI vid) {
        return this;
    }

    @Override
    public fURI tid() {
        return f(Tokens.BOOT);
    }

    @Override
    public fURI vid() {
        return f(Tokens.BOOT);
    }

    @Override
    public Rec clone(final Object jvm, final fURI tid, final fURI vid) {
        return Feature.SelfClone.super.clone(jvm, tid, vid);
    }

    @Override
    public Obj clone() {
        return Feature.SelfClone.super.clone();
    }
}
