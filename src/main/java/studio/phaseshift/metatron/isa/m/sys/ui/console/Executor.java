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

package studio.phaseshift.metatron.isa.m.sys.ui.console;

import org.slf4j.event.Level;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.type.ThreadExecutor;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.FIFOLst;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.PrintStream;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.START_INST_TID;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.clipString;
import static studio.phaseshift.metatron.util.CommonUtil.mintShortUUID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The execution engine behind a prompt — or behind anything else that has code to run, an agent sharing the console
 * included. No console in it: {@link #submit} puts a line on the {@link #history} and runs it, and every answer is received
 * on the {@link #history} after it.
 * <p>
 * ONE FUNNEL (Marko, 2026-12-03). Every event — a submit, an answer, a chat line — enters through {@link #post}: it
 * takes the next {@code seq} of one count, joins its ledger (a FIFO of the newest {@link ThreadExecutor#HISTORY}, as
 * the VM keeps its ended threads and computers), wakes whoever waits on the executor, and is PUBLISHED at its access point
 * ({@code <executor>/history}, {@code <executor>/chat}) to the {@code ?subq} subscriptions of the space the console
 * stands in. Where an agent's work is shown is a subscriber's business, never the executor's: the console subscribes
 * one (see {@link Console}), and anyone can subscribe another.
 * <p>
 * THE HISTORY IS ONE STREAM. An answer comes after its submit, naming the submit it answers ({@code submit}) and who
 * submitted it ({@code user}), so jobs that overlap read as they overlapped. The {@code submit} and {@code result}
 * access points are the stream's submits and answers, the {@code history} access point the stream itself, and the {@code chat} access point
 * the discussion beside it — a ledger of its own, so talk never interleaves with work. Every access point answers a copy.
 * <p>
 * The history holds answers only, never a running machine: a machine's graph reaches out to the very spaces it runs
 * in, and a machine that read this ledger would hold itself. For the same reason the ledgers are not on the rec: the
 * rec holds what an agent is ALLOWED ({@code allow}) and where the console shows its work ({@code out}), and a read of
 * the console (which holds this executor) stays finite.
 * <p>
 * A bare value is not a program, so it is shown, not consumed. When a redirect target sits on {@link #input}, a line
 * is handed on to it as written, so nothing this machine compiled runs elsewhere.
 * <p>
 * The console is one consumer of it — the {@code <alt>}+{@code b} detach question, the join, the arrival machine's
 * perspective, and the status bar, panes and turns all live on the console side, in
 * {@link Console#execute(String)}.
 */
public final class Executor extends MRec {

    /**
     * The level of the submit this thread just ran: INFO ordinarily, WARN when a machine was started with dynamic inst
     * resolution. Per thread, so the console and an agent submitting at once never read each other's level.
     */
    private static final ThreadLocal<Level> STATE = ThreadLocal.withInitial(() -> Level.INFO);

    /**
     * Who a submit without a user is tagged as: the console's own user. The console reads it to tell its own entries
     * from the ones it shares.
     */
    Uri defaultUser;

    /**
     * The stream of submits, {@code [seq, user, code, date]}, and answers, {@code [seq, submit, user, machine, obj,
     * date]}, in the order they happened: the newest {@link ThreadExecutor#HISTORY}.
     */
    public final FIFOLst history = new FIFOLst(ThreadExecutor.HISTORY);

    /**
     * The discussion beside the work, {@code [seq, user, text, date]}: the newest {@link ThreadExecutor#HISTORY}.
     */
    public final FIFOLst chat = new FIFOLst(ThreadExecutor.HISTORY);

    /**
     * The started machines still running, by vid: the live handle a halt needs, and what each has printed. A machine's
     * address cannot serve: the processor files a re-coded copy there once the run starts, and stopping the copy stops
     * nothing. A job is let go in the same act its answer is received: always running or answered.
     */
    private final Map<fURI, Job> running = new HashMap<>();

    /**
     * A RUNNING JOB: its machine, and its stdout, a capture bound for its whole run (its threads too), read while it
     * runs ({@link #printed(fURI)}) and taken with its answer when it is received, as {@code std:out}.
     */
    private record Job(Computer computer, mSystem.Capture printed) {
    }

    /**
     * THE PROMISES, by address, in the order they were made: a job that outlives its kickoff budget is pinned here
     * instead of being waited on. The SLOT holds a {@code [state=>run, at=><address>]} rec while the job runs and
     * the WHOLE answer once it is received (the ledger keeps a clipped preview), so a read never blocks on a future.
     * The live future and its job stay in Java, where {@link #resolve(fURI, long)} and {@link #halt(fURI)} find
     * them: a rec resolves a FutureObj the moment it is put in one, which is why the future never sits in space.
     */
    private final Map<fURI, Obj> slots = new LinkedHashMap<>();
    private final Map<fURI, FutureObj<?>> futures = new HashMap<>();
    private final Map<fURI, Computer> jobs = new HashMap<>();

    /**
     * The next entry's place in the stream every ledger shares.
     */
    private long seq = 0;

    /**
     * The console's address space, {@code <console>/#}: an answer whose vid lies in it is received as a pointer to that vid,
     * never a copy (see {@link #is received}). The executor itself lives below the machine's processor
     * ({@code ~/proc/executor}); this space is the console it serves. Null without a console.
     */
    private fURI console;

    /**
     * Whether a console has adopted this executor (see {@link #served()}).
     */
    private boolean served;

    /**
     * The redirect target: a line is applied on it rather than on a started machine when set.
     */
    public volatile Inst input = noobj();

    public Executor(final fURI defaultUser, final fURI vid) {
        super(mutableMap(), REC_TID, vid);
        // WHAT AN AGENT MAY DO through a shared console, by tool: submitting is off until the console turns it on,
        // and halting stays off (an agent that can halt can stop the person's own job)
        this.recValue().put(uri(ALLOW), rec(mutableMap(uri(SUBMIT), bool(false), uri(STATUS), bool(true),
                                                       uri(HALT), bool(false), uri(HISTORY), bool(true), uri(CHAT), bool(true))));
        this.recValue().put(uri(OUT), uri(CONSOLE));
        this.defaultUser = null == defaultUser ? uri_noobj() : uri(defaultUser);
        this.console = null == vid ? null : vid.retract(1).extend("#");
    }

    public Executor() {
        this(null, null);
    }

    /**
     * ADOPT A CONSOLE. The console this executor serves names the address space an answer read from it is received at as a
     * pointer, and the user a submit without one is tagged as. An executor is adopted once (see {@link #served()});
     * one no console adopts keeps answering with no space of its own and a noobj user.
     */
    public Executor serves(final fURI consoleVID, final fURI user) {
        if (null == consoleVID) return this;
        this.served = true;
        this.console = consoleVID.extend("#");
        this.defaultUser = null == user ? uri_noobj() : uri(user);
        return this;
    }

    /**
     * Whether a console has adopted this executor. The VM's executor is the process's console's; a second console
     * in the same process — a shape only fixtures have — is a session of its own and mints its own executor, as
     * every console did before the VM had one.
     */
    public boolean served() {
        return this.served;
    }

    /**
     * The console's address space, {@code <console>/#}: an answer whose vid lies in it is received as a pointer to where
     * it was read, never a copy. Null for an executor no console has adopted.
     */
    fURI consoleSpace() {
        return this.console;
    }

    /**
     * The access points answer the ledgers AS THEY STAND, a copy: what a reader read stays what it read, and it never holds
     * the answer of the job that read it, which is received after the read.
     */
    @Override
    public <O extends Obj> O at(final Obj key) {
        if (key.equals(uri(HISTORY)))
            return (O) this.access(HISTORY, this.history.lstValue().stream());
        if (key.equals(uri(SUBMIT)))
            return (O) this.access(SUBMIT, this.history.lstValue().stream().filter(entry -> entry.asRec().has(uri(CODE))));
        if (key.equals(uri(RESULT)))
            return (O) this.access(RESULT, this.history.lstValue().stream().filter(entry -> entry.asRec().has(uri(SUBMIT))));
        if (key.equals(uri(CHAT)))
            return (O) this.access(CHAT, this.chat.lstValue().stream());
        if (key.equals(uri(FUTURE))) {
            final Map<Obj, Obj> view = new LinkedHashMap<>();
            synchronized (this) {
                this.slots.forEach((address, value) -> view.put(uri(address.name()), value));
            }
            return (O) rec(mutableMap(view));
        }
        return super.at(key);
    }

    /**
     * An access point's copy, carrying the access point's address as its vid: stamped, never written (a write would file the copy at
     * the access point), so a job that answers an access point read is received as a pointer to the access point (see {@link #is received}).
     */
    private Lst access(final String key, final Stream<Obj> entries) {
        final Lst copy = lst(entries.toArray(Obj[]::new));
        return null == this.vid() ? copy : (Lst) copy.selfVID(this.vid().extend(key));
    }

    /**
     * Submit a line of mtron text, tagged as {@code user}, and run it. The submit and its answer each take their place
     * in the stream, and the answer names the submit, so no submitter (the console and an agent share this executor)
     * is handed another's answer; nothing but the funnel holds the executor's lock, so a slow compile or a redirect to
     * a remote peer holds up no other submitter.
     *
     * <ul>
     * <li>a value, or a line the compiler leaves a value ({@code 5.plus(0)} compiles to {@code start(5)}) — answered as
     * itself; its answer is received at once.</li>
     * <li>a line with a redirect target — read and applied on the target; its answer is received at once.</li>
     * <li>otherwise — compiled in the frame the thread stands in and started through the machine's processor; the
     * started machine is answered here, and its own answer is received when it halts.</li>
     * </ul>
     * A line that cannot run answers the fail that stopped it, and that is received like any answer.
     * <p>
     * THE LINE IS HANDED TO THE COMPILER AS TEXT, as {@link Machine#evaluate(String)} hands it (Marko, 2026-12-25:
     * "let Machine.evaluate(String) do it"): the compiler's parse stage reads it, and a line compiled before, where
     * nothing it was compiled from has changed, is the code it compiled to (the process compiler's cache).
     * <p>
     * Nothing here waits on the machine or on a person: joining, detaching and showing are the caller's.
     *
     * @param line the line, as typed
     * @param user who submits it; a noobj tags it as the console's default user
     * @return the answer — a value, a fail, or the started machine
     */
    public Obj submit(final String line, final Uri user) {
        if (null == line || line.isBlank()) return noobj();
        final Uri who = null == user || user.isNoObj() ? this.defaultUser : user;
        final Obj submit = this.post(this.history, HISTORY, uri(USER), who, uri(CODE), str(line)).at(uri(SEQ));
        STATE.set(Level.INFO);
        Computer started = null;
        try {
            if (!this.input.isNoObj()) {
                // A REDIRECTED LINE IS ITS DESTINATION'S TO COMPILE: it is read here, never compiled, and handed on as
                // written, so nothing this machine compiled (a cut aligned to its names, lanes planned over its peers)
                // runs elsewhere. A bare value is no program (below), and answers as itself.
                final Obj read = Machine.parse(line);
                // answered here, at once: what it prints goes to the submitter's own stdout too (an agent's tool call)
                final mSystem.Capture printed = this.capture(who, mSystem.Helper.bound() ? mSystem.out() : null);
                return this.receive(submit, who, printed.call(() -> read.isCode() || read.isInst() ? this.input.apply(read) :
                        Obj.Helper.construct(read).apply()), null, printed);
            }
            // WHERE THE THREAD STANDS.  Not a vid: that RESOLVES (to the root's machine), so
            // accessMachine returns it and any fallback is dead code -- which is why seeding the fallback
            // with Machine.current() changed nothing.  A line must run in the frame of reference, or
            // a move cannot persist across lines: the consumer would keep asking where it started.
            final Machine machine = Machine.current();
            // THE LINE IS COMPILED BEFORE ANYTHING READS ITS RESOLUTION, as the ws eval compiles a program: read
            // first, a tail's instructions, the arrival machine's to resolve, were reported here.
            final Obj program = Machine.compile(line);
            // a line that does not parse or compile answers its fail as it came
            if (program.isFail())
                return this.receive(submit, who, program, null, null);
            final Code compiled = program.asCode();
            final Call head = compiled.tryToInst();
            if (head.isInst() && START_INST_TID.equals(head.tid().basePath())
                    && head.asInst().args().values().noneMatch(arg -> arg.isCode() || arg.isInst()))
                // A BARE VALUE IS NOT A PROGRAM.  `{2}1` is a multiplicity of 1: it must be shown, not
                // consumed.  Pushing it through the processor folds the coefficient (the test helper
                // applies it directly — `parse(...).apply(noobj())` — which is why the suite and the console
                // disagreed), so a value short-circuits here and answers as itself. The compiler lifts a value to
                // start(value) (Parser.Helper.toCode), so a program that starts values and does nothing else is a
                // value, run as Machine.evaluate runs a program of one instruction.
                return this.receive(submit, who, head.asInst().apply(noobj()), null, null);
            final List<Inst> unresolved = Call.Helper.getUnresolvedInsts(compiled);
            if (!unresolved.isEmpty()) {
                if (Typer.Helper.codeResolve())
                    throw MTronException.of("unable to fully resolve code. execution will require dynamic inst resolution for:\n\t%s", unresolved.stream().map(Obj::tid).toList());
                STATE.set(Level.WARN);
                compiled.logger().status(DEBUG, "{{y}}dynamic resolution{{X}}: %s", unresolved.stream().map(i -> "{{b}}" + i.tid() + "{{y}}@" + i.vid() + "{{X}}").reduce("", (a, b) -> a + "," + b).substring(1));
            }
            final Computer mach = machine.processor().apply(compiled);
            // THE JOB'S STDOUT IS ITS SUBMITTER'S: bound before it starts, so every thread it starts prints there too
            final mSystem.Capture printed = this.capture(who, null);
            synchronized (this) {
                this.running.put(mach.vid(), new Job(mach, printed));
            }
            started = mach;
            printed.run(mach::applyAsync);
            // THE MACHINE ANSWERS WHEN IT HALTS, on a thread of its own: whoever started it may detach it or never
            // wait for it (an agent's slow job), and its answer still is received, after everything that was received first
            FutureObj.async(instLambda((lhs, inst) -> {
                Obj halted;
                try {
                    halted = mach.future().get();
                } catch (final Exception e) {
                    // the fail that ended it: an interrupt (a halt), a cancel, a raise
                    halted = fail(e);
                }
                this.receive(submit, who, halted, mach, null);
                this.settle(mach.future(), halted);
                return noobj();
            }));
            return mach;
        } catch (final Exception | StackOverflowError e) {
            // A JOB WHOSE ANSWER CANNOT LAND IS NO JOB: started without its watcher, it would run unseen and stay
            // listed as running forever, so it is stopped and its fail is received in its place
            if (null != started)
                started.stop();
            return this.receive(submit, who, e instanceof StackOverflowError ? fail("stack overflow evaluating console input at %s", MTronException.originOf(e)) : fail(e), started, null);
        }
    }

    /**
     * SUBMIT WITH A BUDGET: run {@code line} through the funnel and wait at most {@code budgetMs} for the answer.
     * A job that halts inside the budget answers the MANIFEST; one that does not is PINNED — its future is filed
     * at {@code <executor>/future/<id>} and answered as the handle, and the caller reads or waits there later
     * ({@link #resolve(fURI, long)}). A pinned future is written as its address on the wire.
     */
    public Obj submit(final String line, final Uri user, final long budgetMs) {
        final Obj answer = this.submit(line, user);
        if (!(answer instanceof Computer job))
            return answer;
        try {
            return job.future().get(Math.max(0L, budgetMs), TimeUnit.MILLISECONDS);
        } catch (final TimeoutException e) {
            return this.promise(job);
        } catch (final Exception e) {
            return fail(e);
        }
    }

    /**
     * PIN a job that outlived its budget: file its future under {@code <executor>/future/<id>} and answer it.
     */
    private Obj promise(final Computer job) {
        if (null == this.vid())
            return job.future(); // no address to keep it at: the caller waits on the future itself
        final fURI address = mintShortUUID(this.vid().extend(FUTURE), true);
        final FutureObj<?> future = job.future().pin(address);
        final Obj slot = rec(mutableMap(uri(Tokens.STATE), uri(RUN), uri("at"), uri(address)));
        synchronized (this) {
            this.slots.put(address, slot);
            this.futures.put(address, future);
            this.jobs.put(address, job);
            this.trimPromises();
        }
        // IN SPACE, not only in the rec: a reader visits <executor>/future/<id>, and a stored entry below a part
        // answers there (::proc/tracer/… writes the same way); a rec synthesized by at() is not descended into
        Machine.write(address, slot);
        return future;
    }

    /**
     * Keep the promise table the size of the ledgers, letting go of the OLDEST SETTLED promise first: a running
     * one is never evicted, or its answer would have no slot to is received in.
     */
    private void trimPromises() {
        for (final Iterator<fURI> addresses = this.slots.keySet().iterator();
             this.slots.size() > ThreadExecutor.HISTORY && addresses.hasNext(); ) {
            final fURI address = addresses.next();
            if (!this.futures.containsKey(address)) {
                addresses.remove();
                this.jobs.remove(address);
            }
        }
    }

    /**
     * SETTLE a pinned promise: the slot answers the WHOLE answer once the job is received, and the job is let go.
     */
    private void settle(final FutureObj<?> future, final Obj answer) {
        final fURI address = future.vid();
        if (null == address || null == this.vid())
            return;
        synchronized (this) {
            if (null == this.futures.remove(address))
                return; // not pinned: the ledger has the answer
            this.jobs.remove(address);
            this.slots.put(address, answer);
        }
        Machine.write(address, answer);
    }

    /**
     * THE ANSWER AT A PROMISE'S ADDRESS: the value once it was received, the future itself while it runs (or when the
     * wait expires), and a fail when the job halted with one. An unknown address answers noobj.
     */
    public Obj resolve(final fURI address, final long millis) {
        final FutureObj<?> future;
        synchronized (this) {
            future = this.futures.get(address);
        }
        if (null != future) {
            if (millis <= 0L && !future.isDone())
                return future; // a poll: answer where it stands, never wait
            try {
                return future.get(Math.max(0L, millis), TimeUnit.MILLISECONDS);
            } catch (final TimeoutException e) {
                return future;
            } catch (final Exception e) {
                return fail(e);
            }
        }
        synchronized (this) {
            return this.slots.getOrDefault(address, noobj());
        }
    }

    /**
     * HALT the job behind a promise, by its handle: {@code true} when one was found and asked to stop.
     */
    public boolean halt(final fURI address) {
        final Computer job;
        synchronized (this) {
            job = this.jobs.get(address);
        }
        if (null == job)
            return false;
        job.stop();
        return true;
    }

    /**
     * THE STATE OF THE JOB behind a promise, or the answer the slot now holds.
     */
    public Obj status(final fURI address) {
        synchronized (this) {
            final Computer job = this.jobs.get(address);
            if (null != job)
                return job.state();
        }
        return this.resolve(address, 0L);
    }

    /**
     * A chat line: talk beside the work, on the {@link #chat} ledger, never run.
     *
     * @param user who says it; a noobj tags it as the console's default user
     * @param text what is said
     * @return the posted entry
     */
    public Rec chat(final Uri user, final Obj text) {
        return this.post(this.chat, CHAT, uri(USER), null == user || user.isNoObj() ? this.defaultUser : user, uri(TEXT), text);
    }

    /**
     * Land an answer: the next entry of the stream, naming the submit it answers, who submitted it, and the machine
     * that answered it, if one did — which is let go in the same act. The submitter is handed the answer as it came;
     * the ledger holds (Marko, 2026-12-02):
     * <ul>
     * <li>a fail CAUGHT: an obj the ledger's readers can interact with, not a poisoning fail;</li>
     * <li>an answer read from the console's own space (the console, this executor, its access points) as a LAZY POINTER to
     * where it was read: a copy would nest every earlier read of the console in every later one, so k reads of an access point
     * rendered 2<sup>k</sup> times over, and a read of the executor would keep changing after it was received. An {@code @}
     * read anchors, so its vid says where it lives ({@code <console>/#}); a {@code *} read clones, so its vid is gone
     * and {@link #readOf} finds the place by Java identity;</li>
     * <li>anything else as itself.</li>
     * </ul>
     * <p>
     * NOTHING IS RENDERED HERE. An arrival runs on whatever thread answered (a job's watcher, an agent's MCP call), and
     * the console's renderer pages a render taller than the terminal through {@code less} on the console's own
     * terminal: a render check here opened the pager under the person's prompt, which then read their keys and left
     * its mouse reports ({@code <;68;2M}) in their input.
     *
     * @return the answer as it came, for the submitter
     */
    private synchronized Obj receive(final Obj submit, final Uri user, final Obj answer, final Computer machine,
                                  final mSystem.Capture printed) {
        // where in the console the answer was read, if it was: an @ read keeps its vid, a * read is found by identity
        final fURI read = answer.isFail() ? null
                : null != this.consoleSpace() && null != answer.vid() && answer.vid().test(this.consoleSpace())
                ? answer.vid()
                : this.readOf(answer);
        final Obj received = answer.isFail() ? answer.asFail().caught()
                : null != read ? auto_from_(read).tryToInst()
                : clip(answer);
        // WHAT THE JOB PRINTED LANDS WITH ITS ANSWER, as std:out: a started job is let go as it is received, and its capture
        // closes (a thread it started that outlives it prints to the terminal)
        final Job job = null == machine ? null : this.running.remove(machine.vid());
        final mSystem.Capture kept = null == job ? printed : job.printed();
        final String text = null == kept ? "" : kept.take();
        final Obj[] fields = {uri(SUBMIT), submit, uri(USER), user,
                uri(MACHINE), null == machine ? noobj() : uri(machine.vid()), uri(OBJ), received};
        this.post(this.history, HISTORY, text.isEmpty() ? fields : Stream.concat(
                Arrays.stream(fields), Stream.of(uri(STD_OUT), clipPrinted(text))).toArray(Obj[]::new));
        return answer;
    }

    /**
     * A JOB'S STDOUT, a capture shown where its answer is shown: the console's own job on its terminal, as a print
     * always was, and a shared one there only while the executor's {@code out} is {@code console} ({@code :collab
     * out}), asked as each print arrives. The job's answer keeps what it printed either way.
     *
     * @param submitter the submitter's own stdout, which a job answered at once prints to as well, or null
     */
    private mSystem.Capture capture(final Uri user, final PrintStream submitter) {
        return new mSystem.Capture(text -> {
            if (this.defaultUser.equals(user) || uri(CONSOLE).equals(this.at(uri(OUT))))
                GraphittyLogger.terminal(text);
            if (null != submitter)
                submitter.print(text);
        });
    }

    /**
     * What the job running at {@code machine} has printed so far: nothing once it has been received (its answer's
     * {@code std:out} then holds it), or when this executor never ran it.
     */
    public synchronized String printed(final fURI machine) {
        final Job job = this.running.get(machine);
        return null == job ? "" : job.printed().text();
    }

    /**
     * What the stream keeps of a job's printed text: the text while it is short, else a clipped preview, as it keeps
     * a fat answer ({@link #clip}).
     */
    private static Obj clipPrinted(final String text) {
        return text.length() <= LANDED_CLIP ? str(text)
                : str(clipString(text, LANDED_CLIP, true) + " [clipped " + text.length() + " chars]");
    }

    /**
     * How large an answer may serialize before the stream keeps a clipped preview instead of the obj: a job that
     * answered a fat obj (a whole transcript, a big doc) is a bounded preview on the ledger, never the obj itself.
     * The submitter is still handed the answer whole ({@link #is received} returns it); the stream — history, chat, the
     * shared panel, an agent's window — reads the clipped form.
     */
    private static final int LANDED_CLIP = 4096;

    /**
     * The value the stream keeps for a was received answer: the obj itself while it renders small, else a clipped preview
     * (the diagnostic serializer's clip limits, hard-cut to {@link #LANDED_CLIP} so a fat top-level string cannot
     * pass through the nested clip). A fail and a lazy pointer are never clipped — the fail must stay a fail (a
     * reader asks {@code isCaughtFail}), and a pointer is already lazy.
     */
    private static Obj clip(final Obj answer) {
        final int size = ObjmtronSerializer.single().outputBytes(answer).array().length;
        if (size <= LANDED_CLIP)
            return answer;
        return str(clipString(ObjmtronUISerializer.diagnostic().write(answer), LANDED_CLIP, true)
                           + " [clipped " + size + " bytes]");
    }

    /**
     * THE FUNNEL: every event of the executor enters here, as one act under its lock. The entry takes the next seq
     * (first) and the date (last), joins its ledger, wakes every waiter, and is published at its access point.
     * <p>
     * THE PUBLICATION IS A NOTIFICATION, NOT THE DELIVERY: {@code ?subq} runs each subscription on a virtual thread of its
     * own, so two publications may be delivered out of order. A subscriber that shows the stream reads the ledger from
     * the last seq it showed, in order (see {@link Console}); the entry is handed along for one that does not care.
     * Only a space that declares {@code subq} is asked for its subscriptions: anywhere else the read is refused, and an
     * executor standing there publishes nothing (a console cannot stand there: its panes subscribe at its address).
     *
     * @param ledger the ledger the entry joins
     * @param access   the access point it is published at
     * @param fields the entry's own keys and values
     * @return the posted entry
     */
    private synchronized Rec post(final FIFOLst ledger, final String access, final Obj... fields) {
        final Obj[] rest = Arrays.copyOf(fields, fields.length + 2);
        rest[fields.length] = uri(DATE);
        rest[fields.length + 1] = mathInstSet.nowDatetime();
        final Rec entry = rec(uri(SEQ), jnt(this.seq++), rest);
        ledger.offer(entry, false);
        this.notifyAll();
        if (null != this.vid()) {
            final fURI address = this.vid().extend(access);
            try {
                if (QCollection.subscribable(address)) {
                    final Obj subscriptions = Machine.read(address.addQ(SUBQ));
                    if (subscriptions.isLst() && !subscriptions.asLst().isEmpty())
                        QCollection.publish(subscriptions.asLst().elements(), address, entry);
                }
            } catch (final Exception e) {
                // a notification that cannot be sent loses no entry: the ledger has it, and the next one sends for both
                this.logger().debug("unable to publish %s: %s", address, e.getMessage());
            }
        }
        return entry;
    }

    /**
     * WHERE IN THE CONSOLE A {@code *} READ WAS TAKEN, by Java identity, or null. The read cloned what it read, so the
     * answer is never the console's own obj and carries no vid to test; but the clone is shallow and shares the
     * console's own parts. A read of the console holds this executor, a read of the executor holds its allowances, and
     * a read of an access point holds the ledgers' entries: the stream's submits, its answers, both, or the chat's.
     */
    private fURI readOf(final Obj answer) {
        if (null == this.vid())
            return null;
        final Collection<?> parts = answer.jvm() instanceof Map<?, ?> map ? map.values()
                : answer.jvm() instanceof List<?> list ? list : List.of();
        if (parts.isEmpty())
            return null;
        // a read of the console holds this executor, so it points at the console; everything else this executor
        // holds points at the executor's own address, below the processor
        if (parts.stream().anyMatch(part -> part == this))
            return null == this.console ? null : this.console.retract(1);
        if (parts.stream().anyMatch(part -> part == this.recValue().get(uri(ALLOW))))
            return this.vid();
        final Set<Object> history = Collections.newSetFromMap(new IdentityHashMap<>());
        history.addAll(this.history.lstValue());
        if (parts.stream().allMatch(history::contains))
            return this.vid().extend(parts.stream().allMatch(part -> ((Obj) part).asRec().has(uri(CODE))) ? SUBMIT
                                             : parts.stream().allMatch(part -> ((Obj) part).asRec().has(uri(SUBMIT))) ? RESULT
                    : HISTORY);
        final Set<Object> chat = Collections.newSetFromMap(new IdentityHashMap<>());
        chat.addAll(this.chat.lstValue());
        return parts.stream().allMatch(chat::contains) ? this.vid().extend(CHAT) : null;
    }

    /**
     * @return the machine still running at {@code machine}, live — or noobj once it halted (its answer then on
     * {@link #history}), or when this executor never ran it
     */
    public synchronized Obj running(final fURI machine) {
        final Job job = this.running.get(machine);
        return null == job ? noobj() : job.computer();
    }

    /**
     * The answer the job at {@code machine} was received, its ledger entry, waiting up to {@code millis} for it to is received:
     * whoever is handed it then finds it on the ledger too, and every later entry after it. The entry, not its obj, so a
     * job that answered nothing has still was received.
     *
     * @return the was received entry, or the empty rec when none was received in time (the job still runs, this executor never
     * ran it, or its answer is older than the history keeps)
     */
    public synchronized Rec answered(final fURI machine, final long millis) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + millis;
        while (true) {
            final Rec received = this.history.lstValue().stream().map(Obj::asRec)
                    .filter(answer -> uri(machine).equals(answer.at(uri(MACHINE))))
                    .findFirst().orElse(rec0());
            final long remaining = deadline - System.currentTimeMillis();
            if (!received.isEmpty() || remaining <= 0)
                return received;
            this.wait(remaining);
        }
    }

    /**
     * Wait up to {@code millis} for an entry at or past {@code seq} to be posted on any ledger — the long poll that
     * spares a reader its polling.
     *
     * @return the next seq to be posted
     */
    public synchronized long await(final long seq, final long millis) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + millis;
        for (long remaining = millis; this.seq <= seq && remaining > 0; remaining = deadline - System.currentTimeMillis())
            this.wait(remaining);
        return this.seq;
    }

    /**
     * @return the level of the submit this thread just ran (see {@link #STATE})
     */
    public Level state() {
        return STATE.get();
    }

    /**
     * Every entry of the stream and the chat, in seq order: both ledgers read in one act of the funnel's lock, so no
     * entry posted between the two reads is missed (an entry posted to the history after its read and one posted to
     * the chat before its read would otherwise leave a hole below a seq the reader has passed).
     *
     * @return the entries both ledgers hold, by seq
     */
    public synchronized List<Rec> entries() {
        return Stream.concat(this.history.lstValue().stream(), this.chat.lstValue().stream())
                .map(Obj::asRec)
                .sorted(Comparator.comparingLong(entry -> entry.at(uri(SEQ)).intValue()))
                .toList();
    }

    /**
     * @return whether an agent may use {@code tool} ({@code submit}, {@code status}, {@code halt}, {@code history},
     * {@code chat}) through the shared console: what the {@code allow} rec says, and no when it says nothing
     */
    public boolean allows(final String tool) {
        return this.at(uri(ALLOW)).orElse(rec0()).at(uri(tool)).orElse(bool(false)).boolValue();
    }

    /**
     * Allow or refuse an agent {@code tool} through the shared console.
     */
    public Executor allow(final String tool, final boolean allowed) {
        // an allow rec written away is made again: the empty rec answers reads, and is never written through
        this.recValue().computeIfAbsent(uri(ALLOW), key -> rec(mutableMap())).asRec().at(uri(tool), bool(allowed), MUTABLE);
        return this;
    }
}
