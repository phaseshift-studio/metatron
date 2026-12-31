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

package studio.phaseshift.metatron.isa.m.web.space.ws.handler;

import org.java_websocket.WebSocket;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.machInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.web.space.ws.WebSocketRec;
import studio.phaseshift.metatron.isa.m.web.space.ws.wsServer;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.webInstSet;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.util.LinkedHashMap;
import java.util.Map;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.isa_;
import static studio.phaseshift.metatron.isa.m.type.Bool.BOOL_FALSE;
import static studio.phaseshift.metatron.isa.m.type.InstSet.A;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class mtron_wsHandler extends WebSocketRec {

    public static final fURI WS_MTRON_HANDLER_TID = WEB_ISA_TID.extend("ws").extend("mtron_ws");
    protected final GraphittyLogger LOG = Graphitty.log(this);

    public static final Type WS_MTRON_HANDLER_TYPE = TypeBuilder.build()
            .tid(webInstSet.MTRON_TID)
            .vid(WS_MTRON_HANDLER_TID)
            .isaPredicate(rec(
                    uri(IN).maybe().asUri(), isa_(webInstSet.MIME_OBJ_TYPE).else_(uri(MIME.MIMEType.APPLICATION_MTRON.value)),
                    uri(OUT).maybe().asUri(), isa_(webInstSet.MIME_OBJ_TYPE).else_(uri(MIME.MIMEType.APPLICATION_MTRON.value))))
            .constructor(mtron_ws -> new mtron_wsHandler(new LinkedHashMap<>(mtron_ws.asRec().jvm()), mtron_ws.asRec().vid())).create();


    /**
     * ON_MESSAGE — answer a message with the message itself. A frame is a program, and it is evaluated ONCE, as it
     * is read: by {@link #onMessage(WebSocket, String)} on a server session, by the input serializer on a client
     * that wears this protocol. What reaches this inst is therefore already the answer. Applying it once more was
     * the double apply: a value does not notice an application to noobj and a poly protects its members, but a
     * bare call-typed answer (a lambda, a quote) RAN on noobj, so the wire answered the application of the answer
     * where the console answered the answer.
     * <p>
     * The domain takes ANY coefficient ({@code #{**}}). Declared {@code #{?}}, a message with a coefficient did not
     * match it, so while {@code inst_dom} is checked the processor compressed the coefficient away: the function saw
     * {@code 34} for {@code {3}34} and sent that, and only the inst's own return regained the {@code {3}}. Declared
     * {@code #{*}}, zero to unbounded, a negative point did not match it, checked or not (an unchecked dom that takes
     * one runs a count it does not take on one copy): {@code {-5}5} and {@code {-1}5{4}} were both sent as {@code 5}.
     */
    public static Inst mtron_on_message(final WebSocketRec ws) {
        return instC(M_ISA_INST_TID.dom(ANY_TID).rng(ALL.maybe()), lst(T(ALL)), (lhs, inst) -> {
            try {
                // caughtTransient, not caught(): caught() deletes the fail from the fail
                // space — a write the message thread must not perform just to format a
                // reply (the transport boundary already caught the fail; this covers a
                // direct ON_MESSAGE apply)
                final Obj result = lhs.isFail() ? lhs.asFail().caughtTransient() : lhs;
                ws.logger().debug("answered mtron message: %s", result);
                ws.send(result);
                // emit the fail stack trace after the reply is sent, not during its
                // serialization (where the tracer's own fail registration would delay the
                // send and leave the client waiting)
                if (result.isFail() || result.isCaughtFail())
                    MTronException.emitStackTrace(result.asFail().jvm());
                return lhs;
            } catch (final Exception e) {
                final Fail failure = fail(e).caughtTransient();
                ws.logger().debug("error processing message: %s => %s", lhs, failure);
                ws.send(failure);
                MTronException.emitStackTrace(failure.jvm());
                return failure;
            }
        });
    }

    /**
     * The mtron protocol API, installed onto a {@link WebSocketRec} as GUARDED defaults — the same callbacks
     * the server handler wears, so a client that connects an mtron endpoint ({@code protocol => mtron_ws}) can answer
     * a server-initiated request. Explicit fields already on the rec win: the guards fill only what is absent.
     */
    public static void install(final WebSocketRec rec) {
        if (!rec.jvm().containsKey(uri(ON_MESSAGE)))
            rec.at(uri(ON_MESSAGE), mtron_on_message(rec), MUTABLE);
        if (!rec.jvm().containsKey(uri(ON_ERROR)))
            rec.at(uri(ON_ERROR), instC(M_ISA_INST_TID.dom(ALL.maybe()).rng(ALL.maybe()), lst(T(ALL)), (lhs, inst) -> {
                try {
                    rec.send(lhs);
                    return noobj();
                } catch (final Exception e) {
                    rec.logger().error("error processing error: %s", lhs, e);
                    return noobj();
                }
            }), MUTABLE);
        if (!rec.jvm().containsKey(uri(STATE)))
            rec.at(uri(STATE), instC(M_ISA_INST_TID.dom(A.maybe()).rng(BOOL_TID), lst(), (lhs, inst) -> {
                try {
                    return bool(rec.state());
                } catch (final Exception e) {
                    return BOOL_FALSE;
                }
            }), MUTABLE);
    }

    public mtron_wsHandler(final Map<Obj, Obj> jvm, final fURI vid) {
        super(jvm, WS_MTRON_HANDLER_TID, vid);
        install(this);
        this.jvm().put(uri(SEND), instC(M_ISA_INST_TID.dom(A.maybe()).rng(A.maybe()), lst(T(ALL.maybe())), (lhs, inst) -> {
            try {
                this.send(inst.arg(0));
                return inst.arg(0);
            } catch (final Exception e) {
                return noobj();
            }
        }));
    }

    /**
     * ONE EVALUATION PER FRAME. A text frame is read by this machine's own parser stage ({@link Machine#parse}) and
     * the program it denotes is compiled and run once ({@link Machine#evaluate(Code)}); the answer is what
     * {@code on_message} receives, and it replies with it as it stands.
     * <p>
     * The input serializer is not asked to evaluate, though {@code ObjmtronSerializer.read} does: it hands the
     * compiler TEXT, which a compiler that takes only {@code code::T} rejects, and when evaluation throws it falls
     * back to a bare parse. On those paths a frame arrived unevaluated and the handler's own application (the
     * second one everywhere else) was the only one, and a program that threw was run again from the start. Read
     * here, a frame is evaluated exactly once whichever compiler is installed, and a program that throws answers
     * its fail. A session whose input is not mtron (json, plain text) carries data and is read as it always was.
     */
    @Override
    public void onMessage(final WebSocket conn, final String message) {
        if (!this.evaluates()) {
            super.onMessage(conn, message);
            return;
        }
        // A FRAME'S STDOUT IS ITS SENDER'S (Marko, 2026-12-25): what the program prints, in every thread it starts and
        // while its answer is written, is kept, and the answer leads with it as the std:out of its source header
        // ([== | [std:out=>'3'] | ==] 1), which an mtron reader drops and a header-aware client acts on. Only an answer
        // written as mtron text can carry one: a json session's prints stay on the terminal, as they always were
        final MIME.MIMEType output = this.getIO().output();
        if (!output.isMtron() && !output.isMtronUI()) {
            this.answer(conn, message, null);
            return;
        }
        final mSystem.Capture printed = new mSystem.Capture();
        try {
            printed.run(() -> this.answer(conn, message, printed));
        } finally {
            // an answer that was never sent (an on_message that answers nothing) closes its capture here
            printed.close();
        }
    }

    private void answer(final WebSocket conn, final String message, final mSystem.Capture printed) {
        try {
            final Obj answer = this.evaluate(message);
            // the guard the serializer read applies: an uncaught fail would skip on_message's function, and the client
            // would wait out its deadline for a reply that is never sent
            this.answering(printed, () -> this.onMessage(conn, answer.isFail() ? answer.asFail().caughtTransient() : answer));
        } catch (final Throwable t) {
            // A RECEIVED FRAME IS ALWAYS ANSWERED. An ERROR escaping the frame (a printer's
            // StackOverflowError, an OOM) went past every Exception guard above to the worker's
            // guard, which drops the only channel that could carry the fail: the client saw a
            // closed connection (1006) and no reason at all — a remote sys_stat() looked like a
            // dead machine. Answer first; the connection survives its own failure.
            // The frame and the recursion's own top frames are logged: a StackOverflowError's first
            // frames name the loop, and a bare class name names nothing.
            LOG.warn("answered a frame whose evaluation escaped with %s: %s [%s]", t.getClass().getName(),
                     message.length() > 120 ? message.substring(0, 120) : message,
                     t.getStackTrace().length == 0 ? "no frames"
                             : t.getStackTrace()[0].toString() + (t.getStackTrace().length > 1 ? " <- " + t.getStackTrace()[1] : ""));
            final Fail failure = fail(t).caughtTransient();
            try {
                // what the program printed before it fell over is the reason a reader most wants beside the fail
                this.answering(printed, () -> this.send(failure));
            } catch (final Throwable ignored) {
                // the socket is already gone: nothing left to answer on
            }
            try {
                MTronException.emitStackTrace(failure.jvm());
            } catch (final Throwable ignored) {
                // the trace of a failure is diagnostics, never a reason to lose the answer
            }
        }
    }

    /**
     * Send this frame's answer, led by what its program printed (no capture: a json session's, which carries none).
     */
    private void answering(final mSystem.Capture printed, final Runnable send) {
        if (null == printed) send.run();
        else ScopedValue.where(ANSWERING, new Answering(this, printed)).run(send);
    }

    /**
     * Whether this session's frames are programs: its input is mtron (or mtron UI), so each frame is evaluated once and
     * answered under the tag its request carries, and {@code wsServer} may evaluate a connection's programs together.
     */
    public boolean evaluates() {
        final MIME.MIMEType input = this.getIO().input();
        return input.isMtron() || input.isMtronUI();
    }

    /**
     * One frame, where the session stands. The thread comes in at the machine the session's route serves; a frame
     * starts in the machine the last one ended in (read as a move reads its address, so a machine popped since leaves
     * the session at its route's) and the session adopts where this one ends BEFORE it is answered: a client sends its
     * next frame once it has the answer, and that frame must find the session where this one left it.
     */
    private Obj evaluate(final String frame) {
        // WHERE THE SESSION STANDS (Marko, 2026-12-15: "if a session is persisted ... move() is persisted on the server
        // side"): its record on the socket that served it holds the machine its last frame ended in. A frame runs on
        // whichever pooled thread takes it, so the session, not a thread, holds its location, as the console's prompt
        // holds a worker's arrival (AbstractThread#receivedPerspective). A session no server adopted keeps no location.
        final Machine route = Machine.current();
        final wsServer server = this.listener() instanceof wsServer adopted ? adopted : null;
        final fURI location = null == server ? null : server.standing(this.getWebSocket());
        if (null != location && !location.equals(route.vid())) {
            try {
                Machine.current(machInstSet.Helper.machineAt(route, location, "move"));
            } catch (final RuntimeException e) {
                // the arrival below records the route's machine in its place
                LOG.debug("session machine %s is gone, back to the route's", location);
            }
        }
        try {
            // the frame's text is the compiler's to read, so a frame sent before is the code it compiled to
            return Machine.evaluate(frame, input -> Network.Helper.received(route.network().analyzer(), input));
        } catch (final Exception e) {
            return fail(e);
        } finally {
            if (null != server)
                server.stand(this.getWebSocket(), Machine.current().vid());
            // the answer leaves from the route's machine, as every frame's always has
            Machine.current(route);
        }
    }

    public Obj apply(final Obj obj) {
        return this.sendRecv(obj);
    }
}
