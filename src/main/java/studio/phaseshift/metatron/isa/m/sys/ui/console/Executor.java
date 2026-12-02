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
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Computer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The execution engine behind a prompt — or behind anything else that has code to run, an agent sharing the console
 * included. No console in it: {@link #submit} puts a line on the {@link #queue} ledger and runs it as one act, and
 * every answer lands on the {@link #results} ledger.
 * <p>
 * THE LEDGERS ARE ONE STREAM IN TWO LISTS. Every entry takes the next {@code seq} of one count, so the submits and the
 * answers, merged on it (the {@code history} door), read in the order they happened: an answer comes after its submit,
 * each naming the submit it answers ({@code submit}), so a submitter that waits for the answer to land before its next
 * line (console_submit does) reads submit then answer, and jobs that overlap read as they overlapped. Both are
 * append-only: a read of the rec (the {@code submit}, {@code result} and {@code history} doors) sees the whole history.
 * <p>
 * The result ledger holds answers only, never a running machine: a machine's graph reaches out to the very spaces it
 * runs in, and a machine that read this ledger would hold itself. A value answers at once; a started machine answers
 * when it halts. The doors answer the ledgers as they stand, so a job that reads them reads what was answered before
 * it, never its own read.
 * <p>
 * A bare value is not a program, so it is shown, not consumed. When a redirect target sits on {@link #input}, a line
 * is handed on to it as written, so nothing this machine compiled runs elsewhere.
 * <p>
 * The console is one consumer of it — the {@code <alt>}+{@code b} detach question, the join, the landing machine's
 * perspective, and the status bar, panes and turns all live on the console side, in
 * {@link Console#execute(String)}.
 */
public final class Executor extends MRec {

    private final Uri defaultUser;
    /**
     * The submits, {@code [seq, user, code, date]}, one per line in the order they came — kept for as long as the
     * executor stands.
     */
    public final Lst queue = lst(new CopyOnWriteArrayList<>());

    /**
     * The answers, {@code [seq, submit, obj, date]} and the {@code machine} that answered when one was started, in the
     * order they landed — kept for as long as the executor stands.
     */
    public final Lst results = lst(new CopyOnWriteArrayList<>());

    /**
     * The started machines still running, by vid: the live handle a halt needs. A machine's address cannot serve:
     * the processor files a re-coded copy there once the run starts, and stopping the copy stops nothing. Guarded by
     * the executor's lock, so a job is let go in the same act its answer lands: always running or answered.
     */
    private final Map<fURI, Computer> running = new HashMap<>();

    /**
     * The next entry's place in the stream the two ledgers make.
     */
    private long seq = 0;

    /**
     * The console's address space, {@code <console>/#} (the executor stands at {@code <console>/executor}): an answer
     * whose vid lies in it lands as a pointer to that vid, never a copy (see {@link #land}). Null without a vid.
     */
    private final fURI console;

    public Executor(final fURI defaultUser, final fURI vid) {
        super(mutableMap(), REC_TID, vid);
        this.recValue().put(uri(SUBMIT), this.queue);
        this.defaultUser = null == defaultUser ? uri_noobj() : uri(defaultUser);
        this.console = null == vid ? null : vid.retract(1).extend("#");
    }

    public Executor() {
        this(null, null);
    }

    /**
     * The doors answer the ledgers AS THEY STAND, a copy: what a reader read stays what it read, and it never holds
     * the answer of the job that read it, which lands after the read. The {@code history} door is the stream itself:
     * both ledgers merged on seq, copied under the executor's lock so no entry lands between the two.
     */
    @Override
    public <O extends Obj> O at(final Obj key) {
        if (key.equals(uri(RESULT)))
            return (O) this.door(RESULT, new ArrayList<>(this.results.lstValue()));
        if (key.equals(uri(SUBMIT)))
            return (O) this.door(SUBMIT, new ArrayList<>(this.queue.lstValue()));
        if (key.equals(uri(HISTORY)))
            synchronized (this) {
                final List<Obj> stream = new ArrayList<>(this.queue.lstValue());
                stream.addAll(this.results.lstValue());
                stream.sort(Comparator.comparingLong(entry -> entry.asRec().at(uri(SEQ)).intValue()));
                return (O) this.door(HISTORY, stream);
            }
        return super.at(key);
    }

    /**
     * A door's copy, carrying the door's address as its vid: stamped, never written (a write would file the copy at
     * the door), so a job that answers a door read lands as a pointer to the door (see {@link #land}).
     */
    private Lst door(final String key, final List<Obj> entries) {
        final Lst copy = lst(entries);
        return null == this.vid() ? copy : (Lst) copy.selfVID(this.vid().extend(key));
    }


    /**
     * The redirect target: a line is applied on it rather than on a started
     * machine when set.
     */
    public Inst input = noobj();

    /**
     * The submit just run — INFO ordinarily, WARN when a machine was started
     * with dynamic inst resolution (a consumer that draws a status line can
     * read the fact here).
     */
    private Level state = Level.INFO;

    /**
     * Whether an agent may submit through the shared console — off until the console turns it on.
     */
    private boolean collab = false;

    /**
     * The max pending units the queue holds before it refuses — -1 is unbounded.
     */
    private long queueSize = -1;

    /**
     * Submit a parsed line, tagged as {@code user}, and run it — ONE ACT under the executor's lock, so no other
     * submitter (the console and an agent share this executor) can run this line or be handed its answer:
     *
     * <ul>
     * <li>a value — applied against {@code noobj}(); its answer lands at once.</li>
     * <li>a line with a redirect target — applied on the target; its answer lands at once.</li>
     * <li>otherwise — compiled in the frame the thread stands in and started through the machine's processor; the
     * started machine is answered here, and its own answer lands when it halts.</li>
     * </ul>
     * A line that cannot run answers the fail that stopped it, and that lands like any answer.
     * <p>
     * Nothing here waits on the machine or on a person: joining, detaching and showing are the caller's.
     *
     * @param line the parsed line
     * @param user who submits it; a noobj tags it as the console's default user
     * @return the answer — a value, a fail, or the started machine
     */
    public synchronized Obj submit(final Obj line, final Uri user) {
        if (null == line || line.isNoObj()) return noobj();
        final long submit = this.seq++;
        this.queue.push(rec(uri(SEQ), jnt(submit), uri(USER), null == user || user.isNoObj() ? this.defaultUser : user,
                uri(CODE), line, uri(DATE), mathInstSet.nowDatetime()));
        this.state = Level.INFO;
        try {
            if (!line.isCode() && !line.isInst())
                // A BARE VALUE IS NOT A PROGRAM.  `{2}1` is a multiplicity of 1: it must be shown, not
                // consumed.  Pushing it through the compiler/processor folds the coefficient (the test helper
                // applies it directly — `parse(...).apply(noobj())` — which is why the suite and the console
                // disagreed), so a value short-circuits here and answers as itself.
                return this.land(submit, line.apply(), null);
            if (!this.input.isNoObj())
                // A REDIRECTED LINE IS ITS DESTINATION'S TO COMPILE: it is handed on as written, so nothing this
                // machine compiled (a cut aligned to its names, lanes planned over its peers) runs elsewhere.
                return this.land(submit, this.input.apply(line), null);
            // WHERE THE THREAD STANDS.  Not a vid: that RESOLVES (to the root's machine), so
            // accessMachine returns it and any fallback is dead code -- which is why seeding the fallback
            // with Machine.current() changed nothing.  A line must run in the frame of reference, or
            // a move cannot persist across lines: the consumer would keep asking where it started.
            final Machine machine = Machine.current();
            final Code code = line.asCode();
            // THE LINE IS COMPILED BEFORE ANYTHING READS ITS RESOLUTION, as the ws eval compiles a program: read
            // first, a tail's instructions, the landing machine's to resolve, were reported here.
            final Code compiled = machine.compiler().apply(code).asCode();
            final List<Inst> unresolved = Call.Helper.getUnresolvedInsts(compiled);
            if (!unresolved.isEmpty()) {
                if (Typer.Helper.codeResolve())
                    throw MTronException.of("unable to fully resolve code. execution will require dynamic inst resolution for:\n\t%s", unresolved.stream().map(Obj::tid).toList());
                this.state = Level.WARN;
                code.logger().status(DEBUG, "{{y}}dynamic resolution{{X}}: %s", unresolved.stream().map(i -> "{{b}}" + i.tid() + "{{y}}@" + i.vid() + "{{X}}").reduce("", (a, b) -> a + "," + b).substring(1));
            }
            final Computer mach = machine.processor().apply(compiled);
            this.running.put(mach.vid(), mach);
            mach.applyAsync();
            // THE MACHINE ANSWERS WHEN IT HALTS, on a thread of its own: whoever started it may detach it or never
            // wait for it (an agent's slow job), and its answer still lands, after everything that landed first
            FutureObj.async(instLambda((lhs, inst) -> {
                Obj halted;
                try {
                    halted = mach.future().get();
                } catch (final Exception e) {
                    // the fail that ended it: an interrupt (a halt), a cancel, a raise
                    halted = fail(e);
                }
                synchronized (this) {
                    this.land(submit, halted, mach);
                    this.running.remove(mach.vid());
                }
                return noobj();
            }));
            return mach;
        } catch (final Exception e) {
            return this.land(submit, fail(e), null);
        }
    }

    /**
     * Land an answer: the next entry of the stream, naming the submit it answers and the machine that answered it, if
     * one did. The submitter is handed the answer as it came; the ledger holds (Marko, 2026-12-02):
     * <ul>
     * <li>a fail CAUGHT: an obj the ledger's readers can interact with, not a poisoning fail;</li>
     * <li>an answer read from the console's own space (the console, this executor, its doors) as a LAZY POINTER to
     * where it was read: a copy would nest every earlier read of the console in every later one, so k reads of a door
     * rendered 2<sup>k</sup> times over, and a read of the executor would keep changing after it landed. An {@code @}
     * read anchors, so its vid says where it lives ({@code <console>/#}); a {@code *} read clones, so its vid is gone
     * and {@link #readOf} finds the place by Java identity;</li>
     * <li>anything else as itself.</li>
     * </ul>
     * <p>
     * NOTHING IS RENDERED HERE. A landing runs on whatever thread answered (a job's watcher, an agent's MCP call), and
     * the console's renderer pages a render taller than the terminal through {@code less} on the console's own
     * terminal: a render check here opened the pager under the person's prompt, which then read their keys and left
     * its mouse reports ({@code <;68;2M}) in their input.
     *
     * @return the answer as it came, for the submitter
     */
    private synchronized Obj land(final long submit, final Obj answer, final Computer machine) {
        // where in the console the answer was read, if it was: an @ read keeps its vid, a * read is found by identity
        final fURI read = answer.isFail() ? null
                : null != this.console && null != answer.vid() && answer.vid().test(this.console) ? answer.vid()
                : this.readOf(answer);
        final Obj landed = answer.isFail() ? answer.asFail().caught()
                : null != read ? auto_from_(read).tryToInst()
                : answer;
        this.results.push(rec(uri(SEQ), jnt(this.seq++), uri(SUBMIT), jnt(submit),
                uri(MACHINE), null == machine ? noobj() : uri(machine.vid()),
                uri(OBJ), landed, uri(DATE), mathInstSet.nowDatetime()));
        this.notifyAll();
        return answer;
    }

    /**
     * WHERE IN THE CONSOLE A {@code *} READ WAS TAKEN, by Java identity, or null. The read cloned what it read, so the
     * answer is never the console's own obj and carries no vid to test; but the clone is shallow and shares the
     * console's own parts. A read of the console holds this executor, a read of the executor holds its ledgers, and a
     * read of a door holds the ledgers' entries: the submit door's, the result door's, or both (the history door).
     */
    private fURI readOf(final Obj answer) {
        if (null == this.vid())
            return null;
        final Collection<?> parts = answer.jvm() instanceof Map<?, ?> map ? map.values()
                : answer.jvm() instanceof List<?> list ? list : List.of();
        if (parts.isEmpty())
            return null;
        if (parts.stream().anyMatch(part -> part == this))
            return this.vid().retract(1);
        if (parts.stream().anyMatch(part -> part == this.queue || part == this.results))
            return this.vid();
        final Set<Object> submits = Collections.newSetFromMap(new IdentityHashMap<>());
        submits.addAll(this.queue.lstValue());
        final Set<Object> answers = Collections.newSetFromMap(new IdentityHashMap<>());
        answers.addAll(this.results.lstValue());
        if (parts.stream().allMatch(submits::contains))
            return this.vid().extend(SUBMIT);
        if (parts.stream().allMatch(answers::contains))
            return this.vid().extend(RESULT);
        return parts.stream().allMatch(part -> submits.contains(part) || answers.contains(part)) ? this.vid().extend(HISTORY) : null;
    }

    /**
     * @return the machine still running at {@code machine}, live — or noobj once it halted (its answer then on
     * {@link #results}), or when this executor never ran it
     */
    public synchronized Obj running(final fURI machine) {
        final Computer job = this.running.get(machine);
        return null == job ? noobj() : job;
    }

    /**
     * The answer the job at {@code machine} landed, its ledger entry, waiting up to {@code millis} for it to land:
     * whoever is handed it then finds it on the ledger too, and every later entry after it. The entry, not its obj, so a
     * job that answered nothing has still landed.
     *
     * @return the landed entry, or the empty rec when none landed in time (the job still runs, or this executor never
     * ran it)
     */
    public synchronized Rec answered(final fURI machine, final long millis) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + millis;
        while (true) {
            final Rec landed = this.results.lstValue().stream().map(Obj::asRec)
                    .filter(answer -> uri(machine).equals(answer.at(uri(MACHINE))))
                    .findFirst().orElse(rec0());
            final long remaining = deadline - System.currentTimeMillis();
            if (!landed.isEmpty() || remaining <= 0)
                return landed;
            this.wait(remaining);
        }
    }

    /**
     * @return the level of the submit just run (see {@link #state})
     */
    public Level state() {
        return this.state;
    }

    /**
     * @return whether an agent may submit through the shared console
     */
    public boolean collab() {
        return this.collab;
    }

    /**
     * Set whether an agent may submit through the shared console.
     */
    public Executor collab(final boolean collab) {
        this.collab = collab;
        return this;
    }

    /**
     * @return the max pending units the queue holds (-1 is unbounded)
     */
    public long queueSize() {
        return this.queueSize;
    }

    /**
     * Set the max pending units the queue holds before it refuses (-1 is unbounded).
     */
    public Executor queueSize(final long queueSize) {
        this.queueSize = queueSize;
        return this;
    }
}
