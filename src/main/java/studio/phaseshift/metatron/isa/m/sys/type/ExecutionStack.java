/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it/or modify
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

package studio.phaseshift.metatron.isa.m.sys.type;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.util.MTronException;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

/*
 * The mtron-level execution stack: one frame per instruction step the current
 * thread is inside (arg resolution, inst apply, space reads/writes).  The
 * frames are a render-only artifact — they are attached to fail generation so
 * that `catch(cause())` and the fail-space entries show *where in the mtron
 * pipeline* an error happened, alongside the java stack (Throwable) which is
 * captured for free at fail creation.
 *
 * Thread-locality: each thread owns its Deque.  Spawned worker threads start
 * with an empty stack (a deliberately conservative choice — never share the
 * parent's Deque, whose push/pop could corrupt the parent's history).
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ExecutionStack {

    public enum ExState {
        create_value,
        create_type,
        resolve_inst,
        resolve_inst_args,
        apply_inst,
        apply_args
    }

    // cap so a runaway pipeline cannot unboundedly grow a fail message
    private static final int MAX_FRAMES = 64;
    // clip frame text so the fail message stays readable
    private static final int MAX_FRAME_LEN = 120;

    /**
     * Cumulative work budget per top-level expression. The depth cap
     * (MAX_FRAMES) bounds how *deep* the pipeline may nest, but not how much
     * work one expression may do: a self-referential space (insts whose tids
     * reference each other) spins flat, within depth, indefinitely — the
     * 140%-CPU freeze. Counted per top-level expression: the first push onto
     * an empty stack starts a fresh count. Overridable with
     * -Dmetatron.execution.workBudget when a legitimate read is simply big.
     */
    static final long DEFAULT_WORK_BUDGET = 50_000_000L;
    static volatile long workBudget = Long.getLong("metatron.execution.workBudget", DEFAULT_WORK_BUDGET);
    private static final ThreadLocal<ThreadStack> STACK = new ThreadLocal<>();

    private static final class ThreadStack {
        private final Deque<Frame> frames = new ArrayDeque<>();
        private long ops;
    }

    private interface Frame {
        ExecutionState snapshot();
    }

    private record InstructionFrame(ExState state, fURI tid) implements Frame {
        public ExecutionState snapshot() {
            return exec(state, String.valueOf(tid));
        }
    }

    public record ExecutionState(ExState state, String message, Obj obj, Obj... objs) implements Frame {
        public ExecutionState snapshot() {
            return this;
        }
    }

    /**
     * Compact frame factories — one for state+message only, one adding a safe obj tid note.
     */
    public static ExecutionState exec(final ExState state, final String message) {
        return new ExecutionState(state, message, null);
    }

    public static ExecutionState exec(final ExState state, final String message, final Obj obj) {
        return new ExecutionState(state, message, obj);
    }

    private static ThreadStack stack() {
        ThreadStack stack = STACK.get();
        if (null == stack)
            STACK.set(stack = new ThreadStack());
        return stack;
    }

    /**
     * Push a frame unless the stack has already reached its cap, in which case
     * the push is skipped (and reported to the caller, so it will not later
     * pop a frame that never was received) — the cap bounds the rendered fail
     * message against runaway depth, and the pop-for-push invariant holds
     * either way. Every push attempt also charges the expression's cumulative
     * work budget; a flat spin (a self-referential read that never gets
     * deeper, just repeats) trips it with a named failure instead of running
     * the core to death.
     */
    public static boolean push(final ExecutionState state) {
        return pushFrame(state);
    }

    private static boolean pushFrame(final Frame state) {
        final ThreadStack stack = stack();
        final long ops = stack.frames.isEmpty() ? 1L : stack.ops + 1;
        if (ops > workBudget) {
            // reset so a surviving frame left over from this failure does not
            // poison the next expression on this thread with an inherited
            // count — the next push starts a fresh budget
            stack.ops = 0L;
            throw MTronException.of("computation budget exceeded (%d frame operations in one expression) — unbounded work, likely a self-referential read; name a bounded subpath or a specific inst", workBudget);
        }
        stack.ops = ops;
        if (stack.frames.size() < MAX_FRAMES) {
            stack.frames.push(state);
            return true;
        }
        return false;
    }

    public static void pop() {
        final Deque<Frame> stack = stack().frames;
        if (null == stack.peek())
            // a pop with no was received push — only reachable if something popped
            // outside {@link #frame}; the thread identity is the first clue
            throw MTronException.of("execution state stack corrupted — pop on empty stack (thread: %s)", Thread.currentThread().getName());
        stack.pop();
    }

    public static <T> T frame(final ExecutionState state, final Supplier<T> supplier) {
        return withFrame(state, supplier);
    }

    /** Record the instruction tid at entry and render it when a trace is requested. */
    public static <T> T frame(final ExState state, final fURI tid, final Supplier<T> supplier) {
        return withFrame(new InstructionFrame(state, tid), supplier);
    }

    private static <T> T withFrame(final Frame state, final Supplier<T> supplier) {
        final boolean pushed = pushFrame(state);
        try {
            return supplier.get();
        } finally {
            if (pushed)
                pop();
        }
    }

    /**
     * Snapshot render of the stack — innermost step first, without mutating
     * it (safe to call from any thread and at fail-generation time).
     * Consecutive identical frames (the signature of a self-referential read
     * looping on itself) collapse to one line plus a counted marker, so a
     * runaway renders as the loop it is instead of a staircase of it — and a
     * collapsed run consumes a single indent level, not one per frame.
     */
    public static String generateStackTrace() {
        final ThreadStack stack = STACK.get();
        if (null == stack || stack.frames.isEmpty())
            return "";
        final List<ExecutionState> snapshot = List.copyOf(stack.frames).stream().map(Frame::snapshot).toList();
        final StringBuilder builder = new StringBuilder();
        int indent = 0;
        int i = 0;
        while (i < snapshot.size()) {
            final ExecutionState state = snapshot.get(i);
            int n = 1;
            while (i + n < snapshot.size() && linesEqual(state, snapshot.get(i + n)))
                n++;
            appendFrame(builder, indent++, state);
            if (n > 1)
                // the marker is its own visual level — the next frame nests one
                // level below it, keeping the staircase's one-level-per-line rule
                appendLine(builder, indent++, "… (×" + (n - 1) + " more — same frame repeated: " + state.state().name()
                        + (null == state.message() || state.message().isEmpty() ? "" : ": " + state.message()));
            i += n;
        }
        return builder.toString();
    }

    private static void appendFrame(final StringBuilder builder, final int level, final ExecutionState state) {
        appendLine(builder, level, renderLine(state));
    }

    private static void appendLine(final StringBuilder builder, final int level, final String text) {
        if (!builder.isEmpty())
            builder.append('\n');
        // content only: the outermost frame starts at column zero and every frame below it steps
        // three columns in.  Where this block is received -- past the '==>' result prompt it is reported
        // under -- is the writer's business, not the stack's (see Graphitty.RESULT_PROMPT_WIDTH)
        builder.repeat(" ", 3 * Math.max(0, level));
        builder.append("\\_").append(text);
    }

    private static String renderLine(final ExecutionState state) {
        StringBuilder line = new StringBuilder(state.state().name() + (null == state.message() || state.message().isEmpty() ? "" : ": " + state.message()));
        if (null != state.obj())
            line.append(" lhs=").append(tidOf(state.obj()));
        final Obj[] objs = state.objs();
        if (null != objs)
            for (final Obj obj : objs)
                line.append(", ").append(tidOf(obj));
        if (line.length() > MAX_FRAME_LEN)
            line = new StringBuilder(line.substring(0, MAX_FRAME_LEN) + "...");
        return line.toString();
    }

    private static boolean linesEqual(final ExecutionState a, final ExecutionState b) {
        return renderLine(a).equals(renderLine(b));
    }

    private static String tidOf(final Obj obj) {
        try {
            final var tid = obj.tid();
            return null == tid ? String.valueOf(obj) : tid.toString();
        } catch (final Exception e) {
            return obj.getClass().getSimpleName();
        }
    }

    public static boolean empty() {
        final ThreadStack stack = STACK.get();
        return null == stack || stack.frames.isEmpty();
    }

    public static void clear() {
        STACK.remove();
    }

}
