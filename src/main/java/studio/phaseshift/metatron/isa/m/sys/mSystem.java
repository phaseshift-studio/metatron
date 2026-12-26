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

package studio.phaseshift.metatron.isa.m.sys;

import org.jline.utils.AttributedString;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.HEADER_AWARE;
import static studio.phaseshift.metatron.Tokens.STD_OUT;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * metatron's stdio: the one place input is read from and text is written to, so that a host can take
 * over the terminal without anything else having to know.
 *
 * <p>The console is one such host — while it runs it owns the tty, holds it for keys and mouse, and
 * its reader consumes whatever is typed — but it is only one: a pipe, a test, an embedding
 * application or another user interface each own input in their own way.  So input is a stream with
 * an installer rather than a call into any of them:
 *
 * <pre>{@code
 *   mSystem.in()                       // the stream every consumer reads
 *   mSystem.in(myTerminalStream)       // a host that owns the terminal hands its input over
 *   mSystem.readLine()                 // one line, whoever is providing it
 * }</pre>
 *
 * <p>By default {@link #in()} is {@code System.in}, which is right for a pipe
 * ({@code echo "3" | metatron -p -e "_ + 5"}) and for anything headless.  The console installs a
 * stream that serves the lines its own reader takes, so {@code sys:stdin}, a human chat model and
 * any other consumer read exactly what the person is typing, with no knowledge of the console
 * between them.
 *
 * <p>A JOB'S STDOUT BELONGS TO WHOEVER SUBMITTED IT (Marko, 2026-12-25), as a remote command's does to
 * the ssh that ran it. A server's process is shared by its console, its agents and its peers, so the
 * process's stdout reaches whoever owns the terminal and never the caller: an agent that printed to debug
 * its mtron saw nothing. Output is therefore scoped to an evaluation. The host that runs one (a ws session's
 * frame, an mcp tool call, an agent's tool, the shared console's job) binds a {@link Capture} around it,
 * {@code ThreadExecutor} carries the binding into every thread the evaluation starts (as it carries a
 * timeout's deadline), and the host leads the answer it writes with what was printed, as the
 * {@code std:out} of a source header ({@link Helper#header(String)}):
 *
 * <pre>{@code
 *   [== | [std:out=>'3'] | ==] 1          // 1.print(+2), answered over a ws session or an mcp tool call
 * }</pre>
 *
 * <p>Every mtron reader drops the header with the other comments, so the answer reads as it always did.
 * A client that is header aware acts on it ({@link Helper#replay(String)}): what the far side printed is
 * printed on this side, to the stdout of whoever asked, so a print in a lane travels home hop by hop.
 *
 * <p>A CAPTURE LIVES AS LONG AS ITS ANSWER. The host takes what was printed when it writes the answer
 * ({@link Capture#take()}), and the capture closes: a thread the evaluation started that outlives it (a server, a
 * supervisor, a transport's worker) prints where an unbound print goes, the terminal, never into a buffer nobody
 * reads. Work that is nobody's evaluation runs unbound from the start ({@link Helper#unbound(Runnable)}): a
 * subscription's delivery is the subscriber's, and a prompt to the person at the terminal is the terminal's.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class mSystem {

    private static volatile InputStream in = System.in;

    /**
     * The capture the current evaluation's host bound, read by {@link #out()} while it is open. Unbound, or once its
     * host has answered, an evaluation prints to the process's own stdout.
     */
    private static final ScopedValue<Capture> OUT = ScopedValue.newInstance();

    /**
     * What {@link Helper#unbound(Runnable)} binds: a capture that is closed from the start, so what runs under it
     * prints to the terminal and carries no stdout into the threads it starts.
     */
    private static final Capture UNBOUND = new Capture().closed();

    private mSystem() {
    }

    /** The input every consumer reads: the terminal, a pipe, or a host's own stream. */
    public static InputStream in() {
        return mSystem.in;
    }

    /**
     * Hand input over — called by whoever owns it (see the console, which installs a stream over its
     * own reader).  A null stream restores {@code System.in}.
     */
    public static void in(final InputStream stream) {
        mSystem.in = null == stream ? System.in : stream;
    }

    /**
     * The output consumers write to: the stdout the current evaluation's host bound (its {@link Capture}), else
     * {@code System.out}, which the console captures into its screen (see {@code Console.installStdoutCapture}).
     */
    public static PrintStream out() {
        return Helper.bound() ? OUT.get().stream : System.out;
    }

    /**
     * One line of input, without its line ending, or null at end of input.
     * <p>
     * Read from {@link #in()} byte by byte rather than through a buffered reader: the stream may be
     * a host's line service, and a reader that buffers ahead would take input meant for the next
     * read.  {@code \r} is dropped so a terminal in either line discipline reads the same.
     */
    public static String readLine() {
        try {
            final InputStream stream = in();
            final ByteArrayOutputStream line = new ByteArrayOutputStream();
            int c = stream.read();
            while (c >= 0 && '\n' != c) {
                if ('\r' != c) line.write(c);
                c = stream.read();
            }
            if (c < 0 && line.size() == 0) return null;
            return line.toString(StandardCharsets.UTF_8);
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    /**
     * WHAT AN EVALUATION PRINTED, kept for the host that bound it: the first {@link #LIMIT} bytes, and a count of
     * the rest. A capture may also show what it keeps as it arrives ({@code also}), as the shared console shows a
     * job's prints on the terminal while it keeps them for the job's answer. It lives as long as the answer it is
     * for: {@link #take()} hands the text to the host and closes it, and a closed capture keeps nothing (what is
     * still written to it goes to the process's stdout).
     */
    public static final class Capture extends OutputStream {

        /**
         * How much of what an evaluation printed is kept: a loop that prints without end is cut off here, so the
         * answer it leads stays an answer.
         */
        public static final int LIMIT = 16 * 1024;

        private final ByteArrayOutputStream kept = new ByteArrayOutputStream();
        private final Consumer<String> also;
        private final PrintStream stream;
        private long dropped = 0L;
        private boolean open = true;

        public Capture() {
            this(null);
        }

        /**
         * @param also where each write is shown as it arrives, or null to keep it only
         */
        public Capture(final Consumer<String> also) {
            this.also = also;
            this.stream = new PrintStream(this, true, StandardCharsets.UTF_8);
        }

        private Capture closed() {
            this.open = false;
            return this;
        }

        /**
         * Run {@code body} with this capture as its stdout, in every thread it starts too.
         */
        public <T> T call(final Supplier<T> body) {
            return ScopedValue.where(OUT, this).call(body::get);
        }

        /**
         * Run {@code body} with this capture as its stdout, in every thread it starts too.
         */
        public void run(final Runnable body) {
            ScopedValue.where(OUT, this).run(body);
        }

        @Override
        public void write(final int b) {
            this.write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public void write(final byte[] bytes, final int offset, final int length) {
            final boolean taken;
            synchronized (this) {
                taken = this.open;
                if (taken) {
                    final int room = Math.max(0, LIMIT - this.kept.size());
                    this.kept.write(bytes, offset, Math.min(room, length));
                    this.dropped += Math.max(0, length - room);
                }
            }
            // SHOWN OUTSIDE THE LOCK: a terminal that blocks (a paused tty, a slow pane) holds up no reader of the
            // text, and a reader (the shared console's history) never waits on the terminal
            if (!taken) System.out.write(bytes, offset, length);
            else if (null != this.also) this.also.accept(new String(bytes, offset, length, StandardCharsets.UTF_8));
        }

        /**
         * What was printed so far, as text a reader can take in: the terminal's color codes are dropped (a print's
         * markup was already rendered to them), and what did not fit is counted.
         */
        public synchronized String text() {
            final String text = AttributedString.stripAnsi(this.kept.toString(StandardCharsets.UTF_8));
            return 0L == this.dropped ? text : text + " [clipped " + this.dropped + " bytes]";
        }

        /**
         * What was printed, for the answer the host writes, and the capture closes: what is printed after the answer
         * (a trace, a thread the evaluation started that outlives it) is no part of it, and goes to the terminal.
         */
        public synchronized String take() {
            final String text = this.text();
            this.close();
            return text;
        }

        /**
         * Whether the capture still takes what is printed: its host has not answered yet.
         */
        public synchronized boolean open() {
            return this.open;
        }

        @Override
        public synchronized void close() {
            this.open = false;
            this.kept.reset();
        }
    }

    public static final class Helper {

        private Helper() {
        }

        /**
         * Whether a host bound the stdout of the evaluation this thread runs, and has not answered yet.
         */
        public static boolean bound() {
            return OUT.isBound() && OUT.get().open();
        }

        /**
         * The body with the stdout this thread's evaluation is bound to, for the thread that runs it: read here, on
         * the thread that hands the work over (see {@code ThreadExecutor}). A capture whose host has answered is
         * carried no further.
         */
        public static Runnable carry(final Runnable body) {
            if (!bound()) return body;
            final Capture capture = OUT.get();
            return () -> ScopedValue.where(OUT, capture).run(body);
        }

        /**
         * Run {@code body} as no evaluation's: what it prints goes to the terminal, and the threads it starts carry no
         * stdout. For work that belongs to someone other than the evaluation it happens to run in: a subscription's
         * delivery (the subscriber's, not the writer's), a prompt to the person at the terminal.
         */
        public static void unbound(final Runnable body) {
            ScopedValue.where(OUT, UNBOUND).run(body);
        }

        /**
         * The source header an answer leads with when its evaluation printed, {@code [== | [std:out=>'…'] | ==] },
         * else nothing. The printed text is a str in the header's rec, so it is quoted as any str is written: no text
         * can close the header early, and a reader that drops comments never sees it.
         */
        public static String header(final String printed) {
            if (printed.isEmpty()) return "";
            return "[== | " + ObjmtronSerializer.single().write(rec(uri(STD_OUT), str(printed))) + " | ==] ";
        }

        /**
         * What the source header leading {@code text} says was printed (its std:out), or nothing when no header leads
         * it. A HEADER IS READ AS AN ANSWER IS ({@link Obj.Helper#SELF_VID}): what a peer wrote there is built where
         * it says, never stored here, and its std:out is taken as written, never resolved.
         */
        public static String printed(final String text) {
            final int end = mParser.sourceHeaderEnd(text);
            if (end < 0) return "";
            final Obj printed = ScopedValue.where(Obj.Helper.SELF_VID, true).call(() -> {
                final var parsed = mParser.m_source_header().parse(text.substring(0, end));
                if (!parsed.isSuccess()) return noobj();
                final mParser.SourceHeader header = parsed.get();
                return header.metadata().<Obj>atDirect(uri(STD_OUT));
            });
            return printed.isStr() ? printed.strValue() : "";
        }

        /**
         * {@code text} without the header leading it, and without the space {@link #header(String)} writes after it:
         * the answer, read by its own reader. Nothing in the header is read, so a reader that is not header aware
         * builds nothing a peer wrote there.
         */
        public static String body(final String text) {
            final int end = mParser.sourceHeaderEnd(text);
            if (end < 0) return text;
            return text.substring(end < text.length() && ' ' == text.charAt(end) ? end + 1 : end);
        }

        /**
         * A HEADER-AWARE READ of {@code text}: what its header says was printed on the far side is printed here, on
         * this thread's stdout.
         *
         * @return the text the header led (an answer, for a reader to read on)
         */
        public static String replay(final String text) {
            out().print(printed(text));
            return body(text);
        }

        /**
         * Whether a client acts on the source header leading an answer it reads ({@code header_aware=>true}): a ws or
         * an mcp client.
         */
        public static boolean headerAware(final Rec client) {
            final Obj aware = client.atDirect(uri(HEADER_AWARE));
            return aware.isBool() && aware.boolValue();
        }
    }
}
