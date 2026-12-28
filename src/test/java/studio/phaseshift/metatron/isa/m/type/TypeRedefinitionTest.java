package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.api.AfterEach;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.Tokens.STR_TID;
import static studio.phaseshift.metatron.Tokens.INT_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

/**
 * THE KILL-FIRST RULE for types: a defining request ({@code X::T[...]@name}) that differs from what the name already
 * holds is refused by default. A machine can opt into silent replacement through its typer.
 */
public class TypeRedefinitionTest extends AbstractMetatronTest {

    private static final studio.phaseshift.metatron.furi.fURI VID = f("redefinition_probe");
    private static final String KILL = "redefinition_probe -> noobj";
    private static final String POLICY = "~::compiler/process/typer/refuse_redefinition";

    @AfterEach
    void restore() {
        Machine.evaluate(POLICY + " -> true");
        ObjmtronSerializer.parse(KILL).apply();
    }

    private static void define(final String field, final studio.phaseshift.metatron.furi.fURI fieldType) {
        ObjmtronSerializer.parse("rec::T[?[" + field + "=>" + fieldType + "]]@" + VID).apply();
    }

    @Test
    void redefinitionReplacesTheNameWhileRefusalIsOff() {
        checkCodeParseApply(LOG, "*" + POLICY, "true");
        Machine.evaluate(POLICY + " -> false");
        this.define("a", INT_TID);
        // THE DECLARATION IS SNAPSHOT AS TEXT: the registered Type is a shared object, and a redefinition is received by
        // re-typing it in place, so object identity cannot tell before from after -- the rendered definition can.
        final String before = String.valueOf(T(VID));
        this.define("b", STR_TID);
        assertNotEquals(before, String.valueOf(T(VID)), "with refusal off the new definition replaces the old one");
    }

    @Test
    void aChangeOfBaseTypeRequiresPermission() {
        ObjmtronSerializer.parse("int::T@" + VID).apply();
        ObjmtronSerializer.parse("str::T@" + VID).apply();
        assertEquals(INT_TID, T(VID).tid());
        Machine.evaluate(POLICY + " -> false");
        ObjmtronSerializer.parse("str::T@" + VID).apply();
        assertEquals(STR_TID, T(VID).tid());
    }

    @Test
    void replacementDropsAnOmittedPredicateAndConstructor() {
        ObjmtronSerializer.parse("int::T[?>0][plus(1)]@" + VID).apply();
        assertEquals(2L, Machine.evaluate(VID + "::1").intValue());
        Machine.evaluate(POLICY + " -> false");
        ObjmtronSerializer.parse("int::T@" + VID).apply();
        assertEquals(-2L, Machine.evaluate(VID + "::-2").intValue());
    }

    @Test
    void onlyARefusedChangeWarns() {
        final ListAppender<ILoggingEvent> messages = new ListAppender<>();
        final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        messages.start();
        root.addAppender(messages);
        try {
            define("a", INT_TID);
            define("a", INT_TID);
            Machine.evaluate(POLICY + " -> false");
            define("b", STR_TID);
            assertEquals(0, messages.list.stream().filter(event -> event.getFormattedMessage().contains("unable to redefine " + VID)).count());
            Machine.evaluate(POLICY + " -> true");
            define("a", INT_TID);
            assertEquals(1, messages.list.stream().filter(event -> event.getFormattedMessage().contains("unable to redefine " + VID)).count());
        } finally {
            root.detachAppender(messages);
            messages.stop();
        }
    }

    @Test
    void aPushedMachineHasItsOwnPolicy() {
        Machine.evaluate(POLICY + " -> false");
        final Machine child = Machine.current().push(f("~::type_policy::"));
        try {
            checkCodeParseApply(LOG, "*" + POLICY, "false");
            Machine.evaluate(POLICY + " -> true");
            checkCodeParseApply(LOG, "*" + POLICY, "true");
            define("a", INT_TID);
            final String original = String.valueOf(T(VID));
            define("b", STR_TID);
            assertEquals(original, String.valueOf(T(VID)));
        } finally {
            child.pop();
        }
        checkCodeParseApply(LOG, "*" + POLICY, "false");
    }

    @Test
    void refusalKeepsTheRegisteredTypeUntilTheNameIsKilled() {
        this.define("a", INT_TID);
        final String first = String.valueOf(T(VID));
        this.define("b", STR_TID);
        assertEquals(first, String.valueOf(T(VID)), "the registered type is kept — noobj() its vid first, then redefine");
        // the escape hatch: clear the name, then the next definition is the first one
        ObjmtronSerializer.parse(KILL).apply();
        this.define("b", STR_TID);
        assertNotEquals(first, String.valueOf(T(VID)), "after the kill the new definition is received");
    }

    @Test
    void theSameDeclarationIsIdempotentAndNeverWarns() {
        this.define("a", INT_TID);
        final String first = String.valueOf(T(VID));
        this.define("a", INT_TID);   // the SAME declaration, re-parsed (distinct lambda bodies)
        assertEquals(first, String.valueOf(T(VID)), "a declaration that writes the same type is a no-op, not a redefinition");
    }

    /**
     * A TYPE OF SEVERAL NAMES IS REFUSED AT A NAME AS THAT NAME ALONE IS (Marko, 2026-12-26: "int::T@<{c,d}> ... Thats:
     * int::T@c int::T@d"): with refusal on, a declaration under a branched vid keeps the type a name already holds.
     */
    @Test
    void aBranchedVidIsRefusedAtANameAsTheNameAloneIs() {
        this.define("a", INT_TID);
        final String first = String.valueOf(T(VID));
        try {
            ObjmtronSerializer.parse("rec::T[?[b=>" + STR_TID + "]]@<{redefinition_probe,redefinition_probe_b}>").apply();
            assertEquals(first, String.valueOf(T(VID)), "the name keeps its registered type, as int::T@c alone would");
        } finally {
            ObjmtronSerializer.parse("redefinition_probe_b -> noobj").apply();
        }
    }
}
