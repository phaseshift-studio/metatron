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
import studio.phaseshift.metatron.isa.m.math.mathInstSet;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.Uri.uri_noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The execution engine behind a prompt — or behind anything else that has code to run.
 * No console in it: code is pushed onto {@link #queue}, a step runs the next unit and
 * answers it — a value straight onto {@link #results}, a started machine as the step's
 * handoff — and the consumer takes the answer with {@link #answer()}, committing a
 * started machine back as its value with resolved.
 * <p>
 * The ledger holds plain data only: a running machine is the one thing the doors cannot
 * carry — its graph reaches out to the very spaces it runs in — so the ledger keeps the
 * value a machine answers, never the machine itself.
 * <p>
 * A step runs a unit to the started-machine boundary and stops there.
 * A bare value is not a program, so it is shown, not consumed.
 * When a redirect target sits on {@link #input}, a unit is handed on to it as
 * written, so nothing this machine compiled runs elsewhere.
 * <p>
 * The console is one consumer of it — the {@code <alt>}+{@code b} detach
 * question, the join, the landing machine's perspective, and the status bar,
 * panes and turns all live on the console side, in
 * {@link Console#execute(String)}.
 * <p>
 * {@link #queue} and {@link #results} are append-only {@code Lst}s — ledgers,
 * not channels: consumption advances a position, it never drains them, so a
 * read of the rec (the {@code submit} and {@code result} doors) sees the whole
 * history of what went in and what came out.
 */
public final class Executor extends MRec {

    private final Uri defaultUser;
    /**
     * The code pushed in — one unit per prompt segment, in push order — kept
     * for as long as the executor stands.
     */
    public final Lst queue = lst();

    /**
     * The answers pushed out, in step order: for a machine unit the started
     * machine itself (its answer to read when the consumer joins it),
     * otherwise the value the unit answered — kept for as long as the executor stands.
     */
    public final Lst results = lst();

    /**
     * The next unit on {@link #queue} a step has not yet taken.
     */
    private long queueAt = 0;

    /**
     * The next answer on {@link #results} a consumer has not yet taken.
     */
    private long resultAt = 0;

    public Executor(final fURI defaultUser, final fURI vid) {
        super(mutableMap(), REC_TID, vid);
        this.recValue().put(uri("submit"), this.queue);
        // this.recValue().put(uri("result"), this.results);
        this.defaultUser = null == defaultUser ? uri_noobj() : uri(defaultUser);
    }

    public Executor() {
        this(null, null);
    }

    @Override
    public <O extends Obj> O at(final Obj key) {
        return (O) (key.equals(uri("result")) ? this.results : super.at(key));
    }


    /**
     * The redirect target: a unit is applied on it rather than on a started
     * machine when set.
     */
    public Inst input = noobj();

    /**
     * The step just taken — INFO ordinarily, WARN when a machine was started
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
     * Push one parsed line onto the queue as a single unit, tagged as the
     * console's default user.
     *
     * @param line the parsed line, already resolved to a metatron value
     */
    public synchronized Executor push(final Obj line) {
        return this.push(line, this.defaultUser);
    }

    /**
     * Push one parsed line onto the queue tagged as {@code user} — the shared
     * console's way for an agent (via MCP) to mark its own submissions apart
     * from the console's.
     *
     * @param line the parsed line, already resolved to a metatron value
     * @param user who submits it; a noobj tags it as the console's default user
     */
    public synchronized Executor push(final Obj line, final Uri user) {
        if (null == line || line.isNoObj()) return this;
        this.queue.push(makeSubmission(null == user || user.isNoObj() ? this.defaultUser : user, line));
        return this;
    }

    private Rec makeSubmission(final Uri user, final Obj submit) {
        return rec(uri(USER), user, uri(CODE), submit, uri(DATE), mathInstSet.nowDatetime());
    }

    /**
     * @return true when a unit stands on the queue that a step has not yet taken
     */
    public synchronized boolean ready() {
        return this.queueAt < this.queue.count();
    }

    /**
     * Run the next untaken unit:
     *
     * <ul>
     * <li>a value — applied against {@code noobj}(); its answer is pushed.</li>
     * <li>a unit with a redirect target — applied on the target; its answer
     * is pushed.</li>
     * <li>otherwise — compiled in the frame the thread stands in, started
     * through the machine's processor, and the started machine is pushed.</li>
     * </ul>
     * <p>
     * The unit stays on the ledger; the step advances past it. A step that
     * throws has already advanced, so its unit is not retried.
     * <p>
     * Nothing here waits on the machine or on a person: joining, detaching and
     * showing are the consumer's.
     */
    public synchronized void step() {
        if (!this.ready()) return;
        final Obj unit = this.queue.at((int) this.queueAt).asRec().at(CODE);
        this.queueAt++;
        this.state = Level.INFO;
        final Obj answer;
        if (!unit.isCode() && !unit.isInst()) {
            // A BARE VALUE IS NOT A PROGRAM.  `{2}1` is a multiplicity of 1: it must be shown, not
            // consumed.  Pushing it through the compiler/processor folds the coefficient (the test helper
            // applies it directly — `parse(...).apply(noobj())` — which is why the suite and the console
            // disagreed), so a value short-circuits here and answers as itself.
            answer = unit.apply();
        } else if (!this.input.isNoObj()) {
            // A REDIRECTED LINE IS ITS DESTINATION'S TO COMPILE: it is handed on as written, so nothing this
            // machine compiled (a cut aligned to its names, lanes planned over its peers) runs elsewhere.
            answer = this.input.apply(unit);
        } else {
            // WHERE THE THREAD STANDS.  Not a vid: that RESOLVES (to the root's machine), so
            // accessMachine returns it and any fallback is dead code -- which is why seeding the fallback
            // with Machine.current() changed nothing.  A line must run in the frame of reference, or
            // a move cannot persist across lines: the consumer would keep asking where it started.
            final Machine machine = Machine.current();
            final Code code = unit.asCode();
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
            mach.applyAsync();
            answer = mach;
        }
        // the result event is the answer wrapped with the moment it was produced, so the submit and result
        // ledgers read as one date-ordered stream (`<executor>/+/+` ordered by `date`), the console's own view
        final Rec resultRec = rec(mutableMap(uri(OBJ), answer, uri(DATE), mathInstSet.nowDatetime()));
        this.results.push(resultRec);
    }

    /**
     * The turn is over (a job was detached): whatever still stands on the
     * queue does not run — the step advances past it instead of executing it,
     * so the units stay on the ledger, visible on the rec, as the ones the
     * turn left unrun.
     */
    public synchronized void clear() {
        this.queueAt = this.queue.count();
    }

    /**
     * Take the next answer the consumer has not yet taken — the step's
     * answer, at the consumer's position on {@link #results} — and keep it
     * on the ledger for a read of the rec.
     *
     * @return the answer, or {@code noobj()} once every answer has been taken
     */
    public synchronized Obj answer() {
        if (this.resultAt >= this.results.count()) return noobj();
        // the ledger holds the wrapped result event (obj + date); the consumer takes the obj it wrapped
        final Obj r = this.results.at((int) this.resultAt++).asRec().at(uri(OBJ));
        try {
            ObjmtronUISerializer.single().write(r);
            return r;
        } catch (final Exception e) {
            return fail(e);
        }
    }

    /**
     * @return the level of the step just taken (see {@link #state})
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
