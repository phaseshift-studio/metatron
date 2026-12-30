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

package studio.phaseshift.metatron.isa.m.web.type;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.processor.monad.StatefulMonad;
import studio.phaseshift.metatron.isa.m.mach.type.thread.FutureObj;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.util.MTronException;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.BASE_TYPES;
import static studio.phaseshift.metatron.Tokens.QPROC;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public interface ObjSerializer<T> extends Rec, Serializer<Obj, T>, InstSetProviderObj {

    fURI OBJ_SERIAL_TID = fURI.Singleton.f("/m/web");
    fURI OBJ_MTRON_SERIALIZER_TID = OBJ_SERIAL_TID.extend("serializer").extend("mtron");
    fURI OBJ_MTRON_UI_SERIALIZER_VID = OBJ_SERIAL_TID.extend("serializer").extend("mtron-ui");
    fURI OBJ_BYTE_BUFFER_SERIALIZER_TID = OBJ_SERIAL_TID.extend("serializer").extend("bytebuffer");
    fURI OBJ_MTRON_STRING_SERIALIZER_VID = OBJ_SERIAL_TID.extend("serializer").extend("string").extend("clean");
    fURI OBJ_BYTE_BUFFER_SERIALIZER_VID = OBJ_SERIAL_TID.extend("serializer").extend("bytebuffer");

    ByteBuffer outputBytes(final Obj obj) throws MTronException;

    Obj inputBytes(final ByteBuffer bytes) throws MTronException;

    default Obj inputBytes(final byte[] bytes) {
        return this.inputBytes(ByteBuffer.wrap(bytes));
    }

    default Obj inputBytes(final String stringToBytes) {
        return this.inputBytes(ByteBuffer.wrap(stringToBytes.getBytes()));
    }

    default T write(final Obj obj) throws MTronException {
        try {
            if (null == obj || obj.isNoObj())
                return this.writeNoObj(noobj());
            return switch (obj) {
                case NoObj objs -> this.writeNoObj(objs);
                case Bytes objs -> this.writeBytes(objs);
                case Fail objs -> this.writeFail(objs);
                case Bool objs -> this.writeBool(objs);
                case Int objs -> this.writeInt(objs);
                case Real objs -> this.writeReal(objs);
                case Str objs -> this.writeStr(objs);
                case Uri objs -> this.writeUri(objs);
                case Rel objs -> this.writeRel(objs);
                case StatefulMonad objs -> this.writeMonad(objs);
                case Lst objs -> this.writeLst(objs);
                case Rec objs -> this.writeRec(objs);
                case Inst objs -> this.writeInst(objs);
                case Code objs -> this.writeCode(objs);
                case Objs objs -> this.writeObjs(objs);
                case Type objs -> this.writeType(objs);
                // A PINNED FUTURE IS A HANDLE: a future with an address is a promise the reader can visit later,
                // so the wire carries where it lives; one with no address resolves as it always has.
                case FutureObj<?> objs -> this.write(null == objs.vid()
                        ? objs.get(Machine.current().processor().tracer().futureTimeoutMillis())
                        : uri(objs.vid()));
                default -> throw MTronException.of("unknown obj class: %s", obj.getClass());
            };
        } catch (final Exception e) {
            throw MTronException.of(e);
        }
    }

    Obj read(final T data) throws MTronException;

    /// //////////////////////////////

    default T writeBytes(final Bytes b) {
        return this.write(b);
    }

    default T writeNoObj(final NoObj n) {
        return this.write(n);
    }

    default T writeFail(final Fail f) {
        return this.write(f);
    }

    default T writeBool(final Bool b) {
        return this.write(b);
    }

    default T writeInt(final Int i) {
        return this.write(i);
    }

    default T writeReal(final Real r) {
        return this.write(r);
    }

    default T writeStr(final Str s) {
        return this.write(s);
    }

    default T writeUri(final Uri u) {
        return this.write(u);
    }

    default T writeRel(final Rel r) {
        return this.write(r);
    }

    default T writeLst(final Lst l) {
        return this.write(l);
    }

    default T writeRec(final Rec r) {
        return this.write(r);
    }

    default T writeInst(final Inst i) {
        return this.write(i);
    }

    default T writeCode(final Code c) {
        return this.write(c);
    }

    default T writeObjs(final Objs o) {
        return this.write(o);
    }

    default T writeType(final Type t) {
        return this.write(t);
    }

    default T writeMonad(final StatefulMonad m) {
        return this.write(m);
    }


    /// ////////////////////////////////

    default Fail readFail(final T t) {
        return (Fail) this.read(t);
    }

    private static <O extends Obj> O castOrName(final Obj read, final String expected) {
        // a fail read back must API its own reason — a raw cast would
        // report as a bare ClassCastException with the original cause lost
        if (read instanceof Fail fail)
            throw MTronException.of("read expected %s, got fail: %s", expected, fail.message());
        return (O) read;
    }

    default Bytes readBytes(final T t) {
        return castOrName(this.read(t), "bytes");
    }


    default Bool readBool(final T t) {
        return castOrName(this.read(t), "bool");
    }


    default Objs readObjs(final T t) {
        return castOrName(this.read(t), "objs");
    }

    default Int readInt(final T t) {
        return castOrName(this.read(t), "int");
    }

    default Real readReal(final T t) {
        return castOrName(this.read(t), "real");
    }

    default Str readStr(final T t) {
        return castOrName(this.read(t), "str");
    }

    default Uri readUri(final T t) {
        return castOrName(this.read(t), "uri");
    }

    default Rel readRel(final T t) {
        return castOrName(this.read(t), "rel");
    }

    default Lst readLst(final T t) {
        return castOrName(this.read(t), "lst");
    }

    default Rec readRec(final T t) {
        return castOrName(this.read(t), "rec");
    }

    default Inst readInst(final T t) {
        return castOrName(this.read(t), "inst");
    }

    default Code readCode(final T t) {
        return castOrName(this.read(t), "code");
    }

    /**
     * WHAT THE MTRON AND LOSSLESS JSON WRITERS DECIDE (ObjByteBufferSerializer and ObjBSONSerializer write every rec
     * field): which fields of a rec travel, and a fail's levels.
     */
    final class Helper {

        private Helper() {
        }

        /**
         * THE FIELDS OF A REC THAT TRAVEL. A BUILT OBJ TRAVELS AS ITS DATA: reading it re-runs its type's constructor
         * wherever it is received, so the Java bodies that constructor derived (a client's status and send, its rec of
         * overrides) are left out and derived again there, against that machine. An instset leaves its q table out.
         * Every other rec travels whole.
         *
         * @param rec the rec to write
         * @return its fields that travel, in order
         */
        public static Map<Obj, Obj> dataFields(final Rec rec) {
            if (rec instanceof InstSet) return without(rec, field -> field.getKey().equals(uri(QPROC)));
            return built(rec) ? without(rec, field -> isJava(field.getValue())) : rec.jvm();
        }

        /**
         * THE FIELDS OF A REC IN THE LOSSLESS FORM (application/x-mtron+json): every field but an instset's q table. A
         * built obj's Java members travel too (Marko, 2026-12-15), each written with its body's language alone
         * ({@code lambda: java}), so a reader that shows the obj (the portal) shows them as the machine's console does;
         * a machine that reads it derives them again from the type's constructor, as it does from x-mtron.
         *
         * @param rec the rec to write
         * @return its fields that travel, in order
         */
        public static Map<Obj, Obj> losslessFields(final Rec rec) {
            return rec instanceof InstSet ? without(rec, field -> field.getKey().equals(uri(QPROC))) : rec.jvm();
        }

        /**
         * AN INSTRUCTION'S ARGUMENTS FOR A WRITER: a pointer argument is written as a pointer, as one in a rec or a lst
         * is, never as the obj at its address (Marko, 2026-12-29: {@code |(|!*a)} is {@code block(!*a)}).
         * {@link Lst#elements()} reads every pointer in the lst, a code that starts with one included, and runs an initial
         * instruction, so {@code block(!*a)} was written with the obj at {@code a}.
         *
         * @param inst the instruction to write
         * @return its arguments in order, a keyed one as its rel
         */
        public static Stream<Obj> arguments(final Inst inst) {
            return inst.args().isLst() ? inst.args().lstValue().stream() : inst.args().<Obj>elements();
        }

        /**
         * Whether a type's obj is built: the type its tid names has a constructor, which derives what Java members the
         * obj has wherever it is read.
         */
        public static boolean constructed(final fURI tid) {
            if (null == tid || BASE_TYPES.contains(tid.big().basePath()) || !Machine.loaded()) return false;
            final Obj type = Machine.read(tid.big());
            return type.isType() && type.asType().hasConstructor();
        }

        /**
         * THE LEVELS OF A FAIL, outermost first, each level's own message (reading right gets to the root). A level
         * whose text is already embedded in the level above's message (the root's "inst apply failure: detail") is not
         * repeated; genuinely distinct levels, even two identical "args do not match" levels, each keep theirs. The
         * mtron parser builds the cause chain back from them ({@code mParser.m_fail}).
         *
         * @param fail the fail to write
         * @return its levels' messages, outermost first
         */
        public static List<String> failLevels(final Fail fail) {
            final List<String> levels = new ArrayList<>();
            Fail current = fail;
            String above = null;
            while (current != null) {
                final String msg = current.message() != null ? current.message() : "";
                if (null == above || !(!msg.isEmpty() && above.length() > msg.length() && above.contains(msg)))
                    levels.add(msg);
                above = msg;
                current = current.cause().orElse(null);
            }
            return levels;
        }

        private static Map<Obj, Obj> without(final Rec rec, final Predicate<Map.Entry<Obj, Obj>> dropped) {
            return rec.jvm().entrySet().stream()
                    .filter(dropped.negate())
                    .collect(
                            LinkedHashMap::new,
                            (map, field) -> map.put(field.getKey(), field.getValue()),
                            Map::putAll);
        }

        /**
         * Whether {@code rec} is BUILT and holds what its constructor derived: a Java body ({@link #isJava}) in a rec
         * whose type has a constructor, which {@link Obj.Helper#construct} re-runs wherever the rec is read. A rec of a
         * base type, or one that holds no Java body, is never looked up.
         */
        private static boolean built(final Rec rec) {
            return rec.jvm().values().stream().anyMatch(Helper::isJava) && constructed(rec.tid());
        }

        /**
         * Whether {@code obj} is a Java body — an instruction that contains a Java lambda rather than mtron code
         * ({@link Inst#containsJavaFunction}), a lst of instructions whose functions are Java lambdas, or a rec whose
         * every member is a Java body: a client's rec of overrides, and the instset its constructor indexes them in
         * ({@code instset=>[inst=>[...]]}, {@link InstSetProviderObj}), less the q table every instset has. A lst's
         * members are only asked whether they are such instructions, so a lst closes no cycle and reads no argument,
         * and a rec is read as it always was, up to its first member that is no Java body. Text can name it, but it
         * cannot carry it.
         */
        private static boolean isJava(final Obj obj) {
            if (obj.isObjInst()) return obj.asInst().containsJavaFunction();
            if (obj.isLst())
                return !obj.asLst().isEmpty()
                        && obj.lstValue().stream().allMatch(member -> member.isObjInst() && member.asInst().isJavaFunction());
            if (!obj.isRec()) return false;
            if (!obj.isInstSet())
                return !obj.asRec().isEmpty() && obj.asRec().jvm().values().stream().allMatch(Helper::isJava);
            final Map<Obj, Obj> members = without(obj.asRec(), field -> field.getKey().equals(uri(QPROC)));
            return !members.isEmpty() && members.values().stream().allMatch(Helper::isJava);
        }
    }
}
