package studio.phaseshift.metatron.isa.m.type.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.ARGS;
import static studio.phaseshift.metatron.Tokens.REC_TID;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.INT_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.REAL_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The predicate's SLOT DOCS travel with the declaration: {@code isaPredicate(DocArg…)} states the structure AND what each
 * slot is, and {@code create()} publishes both at {@code <vid>?docq} — the {@code args} slot keyed by the predicate's
 * own keys, so a doc can never describe a slot the predicate does not have.
 */
public class TypeBuilderDocArgsTest extends AbstractMetatronTest {

    @Test
    void predicateArgDocsShipWithTheDocqWrite() {
        final Obj slot = uri("instruction_set_architecture");
        final Type built = TypeBuilder.build()
                .tid(REC_TID)
                .vid(f("/m/typebuilder/predicate_doc_probe"), "a probe type whose slots are documented")
                .isaPredicate(TypeBuilder.DocArg.of(slot, T(REC_TID), "the machine's instruction set architecture"))
                .create();
        PendingWrites.drainUnder(f("/m/typebuilder"));
        final Obj doc = Machine.read(PendingWrites.docq(built.vid()));
        assertTrue(doc.isRec(), "the type's documentation reached ?docq: " + doc);
        final Obj args = doc.asRec().at(uri(ARGS));
        assertTrue(args.isRec(), "the doc carries an args slot: " + doc);
        assertEquals("the machine's instruction set architecture", args.asRec().at(slot).asStr().strValue(),
                "the slot doc is keyed by the predicate's own key: " + args);
        assertEquals("a probe type whose slots are documented", doc.asRec().at(uri("desc")).asStr().strValue(),
                "the object's own description travels beside the slot docs: " + doc);
    }

    /**
     * A UNION'S MEMBER DOCS travel with it as a predicate's slot docs do (Marko, 2026-12-24): {@code unionPredicate}
     * states the members AND what each is, as a table ({@code DocArg}, keyed by the name each gives) or a map (keyed by
     * the member), and {@code create()} publishes them at {@code <vid>?docq}.
     */
    @Test
    void unionMemberDocsShipWithTheDocqWrite() {
        final Obj whole = uri("whole");
        final Type table = TypeBuilder.build()
                .tid(ALL)
                .vid(f("/m/typebuilder/union_doc_table"), "an int or a real, by table")
                .unionPredicate(TypeBuilder.DocArg.of(whole, INT_TYPE, "a whole number"),
                        TypeBuilder.DocArg.of(uri("fraction"), REAL_TYPE, "a fraction"))
                .create();
        final Type mapped = TypeBuilder.build()
                .tid(ALL)
                .vid(f("/m/typebuilder/union_doc_map"), "an int or a real, by map")
                .unionPredicate(List.<Obj>of(INT_TYPE, REAL_TYPE), Map.<Obj, String>of(INT_TYPE, "a whole number", REAL_TYPE, "a fraction"))
                .create();
        PendingWrites.drainUnder(f("/m/typebuilder"));
        assertEquals(List.of(INT_TYPE, REAL_TYPE), table.getUnionPredicate());
        assertEquals(List.of(INT_TYPE, REAL_TYPE), mapped.getUnionPredicate());
        final Obj tableArgs = Machine.read(PendingWrites.docq(table.vid())).asRec().at(uri(ARGS));
        assertEquals("a whole number", tableArgs.asRec().at(whole).asStr().strValue(), tableArgs::toString);
        final Obj mappedArgs = Machine.read(PendingWrites.docq(mapped.vid())).asRec().at(uri(ARGS));
        assertEquals(Set.of("a whole number", "a fraction"),
                mappedArgs.asRec().elements().map(arg -> arg.second().asStr().strValue()).collect(Collectors.toSet()),
                mappedArgs::toString);
    }

    /**
     * THE DOCS DESCRIBE THE SHAPE THE PREDICATE DECLARES (Marko, 2026-12-25): {@code create()} refuses a type whose slot
     * docs and isa rec disagree (a doc for a field the rec does not declare, a field with no doc, a doc at another
     * coefficient than its field's) and takes a doc that traversals into the rec a field declares, field by field, never into
     * a field whose name only begins as the doc's does. A type whose isa is no rec (a lst) or that states no isa is not
     * held to its docs. Each row is a type of its own (its name % its isa, - for none % its docs % what create()
     * answers), its docs named by their keys as an instruction set writes them: {@code {?}host} is
     * {@code uri(HOST).maybe()}, {@code uri::T} the type and {@code 0} a position.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', textBlock = """
            aligned      % [{?}host=>uri::T,header=>rec::T]  % {?}host header  % created
            coefficient  % [{?}host=>uri::T]                 % host            % host is documented at 1, declared at ?
            undeclared   % [{?}host=>uri::T]                 % {?}host {?}port % {?}port is documented, not declared
            undocumented % [{?}host=>uri::T,{?}port=>int::T] % {?}host         % {?}port is declared, not documented
            traversed       % [{?}cache=>[{?}run=>lst::T]]      % {?}cache/run    % created
            walked_at_1  % [{?}cache=>[{?}run=>lst::T]]      % cache/run       % cache/run is documented at 1, declared at ?
            walked_off   % [{?}cache=>[{?}run=>lst::T]]      % {?}cache/halted % {?}cache/halted is documented, not declared
            boundary     % [{?}cache=>[{?}run=>lst::T]]      % {?}cachex/run   % {?}cachex/run is documented, not declared; {?}cache is declared, not documented
            typed        % [{?}host=>uri::T,uri::T=>int::T]  % {?}host uri::T  % created
            typed_off    % [{?}host=>uri::T,uri::T=>int::T]  % {?}host         % uri::T is declared, not documented
            positional   % [int::T,str::T]                   % 0 1 2           % created
            no_isa       % -                                 % {?}anything     % created
            """)
    void testTheDocsDescribeTheStructureThePredicateDeclares(final String name, final String predicate, final String docs, final String expected) {
        final fURI vid = f("/m/typebuilder/aligned").extend(name);
        final Map<Obj, String> slotDocs = new LinkedHashMap<>();
        for (final String key : docs.trim().split("\\s+"))
            slotDocs.put(docKey(key), "the " + key);
        final TypeBuilder builder = TypeBuilder.build().tid(REC_TID).vid(vid, "a probe type whose docs name its fields");
        final String answer = created(() -> ("-".equals(predicate) ? builder.slots(slotDocs) :
                builder.isaPredicate(ObjmtronSerializer.parse(predicate).apply(), slotDocs)).create());
        PendingWrites.drainUnder(f("/m/typebuilder"));
        checkEquality(LOG, str("created".equals(expected) ? expected :
                "the docs of " + vid + " describe another structure than its predicate: " + expected), str(answer), true);
    }

    /**
     * a doc key as an instruction set writes it: {@code {?}x} is {@code uri(x).maybe()}, a type is read as a rec's key is
     * (the predicate's typed keys are), and a number is a position
     */
    private static Obj docKey(final String key) {
        if (key.startsWith("{?}"))
            return docKey(key.substring(3)).maybe();
        if (key.contains("::"))
            return ObjmtronSerializer.parse("[" + key + "=>1]").apply().asRec().jvm().keySet().iterator().next();
        return key.chars().allMatch(Character::isDigit) ? jnt(Long.parseLong(key)) : uri(key);
    }

    /**
     * "created" when the type is created, else why it is refused
     */
    private static String created(final Supplier<Type> create) {
        try {
            create.get();
            return "created";
        } catch (final MTronException e) {
            return e.getMessage();
        }
    }
}
