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
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static studio.phaseshift.metatron.Tokens.STD_OUT;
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
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class mSystem {

    private static volatile InputStream in = System.in;

    /**
     * The stdout the current evaluation's host bound, read by {@link #out()}. Unbound, an evaluation prints to the
     * process's own stdout.
     */
    private static final ScopedValue<PrintStream> OUT = ScopedValue.newInstance();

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
        return OUT.isBound() ? OUT.get() : System.out;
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
     * job's prints on the terminal while it keeps them for the job's answer.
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

        /**
         * Run {@code body} with this capture as its stdout, in every thread it starts too.
         */
        public <T> T call(final Supplier<T> body) {
            return ScopedValue.where(OUT, this.stream).call(body::get);
        }

        /**
         * Run {@code body} with this capture as its stdout, in every thread it starts too.
         */
        public void run(final Runnable body) {
            ScopedValue.where(OUT, this.stream).run(body);
        }

        @Override
        public synchronized void write(final int b) {
            this.write(new byte[]{(byte) b}, 0, 1);
        }

        @Override
        public synchronized void write(final byte[] bytes, final int offset, final int length) {
            final int room = Math.max(0, LIMIT - this.kept.size());
            this.kept.write(bytes, offset, Math.min(room, length));
            this.dropped += Math.max(0, length - room);
            if (null != this.also) this.also.accept(new String(bytes, offset, length, StandardCharsets.UTF_8));
        }

        /**
         * What was printed, as text a reader can take in: the terminal's color codes are dropped (a print's
         * markup was already rendered to them), and what did not fit is counted.
         */
        public synchronized String text() {
            final String text = AttributedString.stripAnsi(this.kept.toString(StandardCharsets.UTF_8));
            return 0L == this.dropped ? text : text + " [clipped " + this.dropped + " bytes]";
        }
    }

    public static final class Helper {

        private Helper() {
        }

        /**
         * Whether a host bound the stdout of the evaluation this thread runs.
         */
        public static boolean bound() {
            return OUT.isBound();
        }

        /**
         * The body with the stdout this thread's evaluation is bound to, for the thread that runs it: read here, on
         * the thread that hands the work over (see {@code ThreadExecutor}).
         */
        public static Runnable carry(final Runnable body) {
            if (!OUT.isBound()) return body;
            final PrintStream stream = OUT.get();
            return () -> ScopedValue.where(OUT, stream).run(body);
        }

        /**
         * The source header an answer leads with when its evaluation printed, {@code [== | [std:out=>'…'] | ==] },
         * else nothing. The printed text is a str in the header's rec, so it is quoted as any str is written: no text
         * can close the header early, and a reader that drops comments never sees it.
         */
        public static String header(final String printed) {
            if (null == printed || printed.isEmpty()) return "";
            return "[== | " + ObjmtronSerializer.single().write(rec(uri(STD_OUT), str(printed))) + " | ==] ";
        }

        /**
         * The source header leading {@code text}: present only when one does, and absent when what leads it is no
         * header a reader can take (as a reader that drops comments would never know).
         */
        public static mParser.SourceHeader headerOf(final String text) {
            // a header, and any comment before it, opens with a bracket: text that does not is read as it stands,
            // without a copy (a frame is read here as it arrives)
            for (int i = 0; i < text.length(); i++) {
                if (Character.isWhitespace(text.charAt(i))) continue;
                if ('[' != text.charAt(i)) return new mParser.SourceHeader(rec(), text, false);
                break;
            }
            try {
                final var parsed = mParser.m_source_header().parse(text);
                if (parsed.isSuccess()) return parsed.get();
            } catch (final Exception e) {
                // no header a reader can take: the text is read as it stands
            }
            return new mParser.SourceHeader(rec(), text, false);
        }

        /**
         * What the source header leading {@code text} says was printed (its std:out), or null when no header leads
         * it or the header says nothing was.
         */
        public static String printed(final String text) {
            final mParser.SourceHeader header = headerOf(text);
            if (!header.present()) return null;
            final Obj printed = header.metadata().at(uri(STD_OUT));
            return printed.isStr() ? printed.strValue() : null;
        }

        /**
         * A HEADER-AWARE READ of {@code text}: what its header says was printed on the far side is printed here, on
         * this thread's stdout.
         *
         * @return the text the header led, the header blanked (an answer, for a reader to read on)
         */
        public static String replay(final String text) {
            final String printed = printed(text);
            if (null != printed) out().print(printed);
            return body(text);
        }

        /**
         * {@code text} without the header leading it, its side effects dropped: a reader that is not header aware.
         */
        public static String body(final String text) {
            final mParser.SourceHeader header = headerOf(text);
            return header.present() ? header.body() : text;
        }
    }
}
