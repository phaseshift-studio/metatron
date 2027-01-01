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

package studio.phaseshift.metatron.isa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.NoObj;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.isa.m.type.impl.MUri;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/**
 * ONE SCHEMA-INFERENCE SEMANTICS FOR EVERY DATABASE SPACE (Marko, 2026-11-16), proved on each backend that implements
 * this contract: SQLite, MySQL, MariaDB, PostgreSQL, Mongo, TinkerGraph, JanusGraph and Chroma. Mongo, the graphs and
 * Chroma derive no type from their data (Marko, 2026-12-26: "In no universe is it okay to do a linear scan of the
 * database to derive types"), so they skip the rows that infer one, and prove the declared rows alone.
 * <ul>
 *   <li>a field is required when every record of the collection has it, counted over every record (a sql NULL is an
 *   absent field), and optional ({@code {?}}) otherwise;</li>
 *   <li>a field's type is the LCD of the types of its values ({@code Type.Helper.findLCD});</li>
 *   <li>the collection's {@code ?typeq} holds the type, named by the collection's address, its records the level below
 *   it ({@code {2}T{*}});</li>
 *   <li>a write to an undeclared collection widens its type, so the type still holds every record;</li>
 *   <li>a declared collection keeps its declared type, and a write that breaks it is refused.</li>
 * </ul>
 * A row names its own collection, seeds records straight into the backend (data metatron never wrote), runs its writes
 * through the space, and then evaluates its read. In a row's code {@code $c} is the collection's address and {@code $T}
 * the type declared at its {@code ?typeq}, referred to there ({@code <$c?typeq>::T}), as the type's name, the
 * collection's address, reads as the collection's records. A write the type must refuse is marked with a leading
 * {@code !}.
 * <p>
 * Every read names records the type must EXCLUDE: a type reference that resolves to nothing constrains nothing, so a
 * read that only counted matches could pass with no type at all.
 */
public interface SchemaSpaceTestContract {

    /**
     * The address of a collection of this space: {@code db:kennel}, {@code mongo:kennel}, {@code /g/kennel}.
     */
    fURI schemaCollection(final String name);

    /**
     * Store records straight into the backend, past the space: data the space must discover, not data it wrote.
     */
    void seedCollection(final String name, final List<Rec> records);

    /**
     * Drop a collection's data, so a row starts from a store without it.
     */
    void dropDeducedCollection(final String collectionName);

    /**
     * Mount this backend's store at {@code pattern}, routed from the root ({@code route => [/ => <>]}), as Marko
     * mounted the fURI article's dataset in a docs VM (2026-12-12): a path's first segment is its collection
     * ({@code /fen/1} is fen's record 1), whatever the pattern's head. A schema other than {@code noobj} is the space's
     * {@code schema} field ({@link #withSchema}). The row that mounts the space unmounts and closes it.
     */
    Space mountRoutedFromRoot(final String pattern, final Obj schema);

    default Space mountRoutedFromRoot(final String pattern) {
        return this.mountRoutedFromRoot(pattern, NoObj.noobj());
    }

    /**
     * A space's config with the schema as its {@code schema} field, as is when the schema is {@code noobj}.
     */
    static Map<Obj, Obj> withSchema(final Map<Obj, Obj> config, final Obj schema) {
        final Map<Obj, Obj> fields = new LinkedHashMap<>(config);
        if (!schema.isNoObj()) fields.put(MUri.uri(Tokens.SCHEMA), schema);
        return fields;
    }

    static Stream<Arguments> schemaInferenceRows() {
        final List<String> none = List.of();
        final String defineFox = "rec::T[?[name=>str::T,age=>int::T]]@fox";
        final String declareFox = "$c?typeq -> {2}fox{*}::T";
        final String defineWolf = "rec::T[?[name=>str::T,age=>int::T]]@wolf";
        final String declareWolf = "$c?typeq -> {2}wolf{*}::T";
        return Stream.of(
                // ── writes through the space ──
                Arguments.of(
                        "a field every record has is required and typed by its values",
                        "kennel",
                        none,
                        List.of("$c/9001 -> [name=>'rex',age=>3]", "$c/9002 -> [name=>'fido',age=>5]"),
                        "{[name=>'kit',age=>2],[name=>'tom'],[age=>4],[name=>'kat',age=>'old']}.isa($T).count()",
                        "1"),
                Arguments.of(
                        "a field only some records have is optional",
                        "aviary",
                        none,
                        List.of("$c/9001 -> [name=>'tweety',age=>3]", "$c/9002 -> [name=>'polly']"),
                        "{[name=>'kit',age=>2],[name=>'tom'],[age=>4]}.isa($T).count()",
                        "2"),
                Arguments.of(
                        "a write that adds a field widens the type, which still holds every record",
                        "stable",
                        none,
                        List.of(
                                "$c/9001 -> [name=>'ed']",
                                "$c/9002 -> [name=>'trigger']",
                                "$c/9003 -> [name=>'silver',age=>9]"),
                        "*$c/+.isa($T).count()",
                        "3"),
                Arguments.of(
                        "a write that leaves out a required field makes it optional",
                        "burrow",
                        none,
                        List.of(
                                "$c/9001 -> [name=>'bugs',age=>3]",
                                "$c/9002 -> [name=>'peter',age=>5]",
                                "$c/9003 -> [name=>'thumper']"),
                        "*$c/+.isa($T).count()",
                        "3"),
                Arguments.of(
                        "a field given a value of another type widens, and every record still holds",
                        "hive",
                        none,
                        List.of(
                                "int::T[?>0]@larva",
                                "$c/9001 -> [name=>'maya',age=>larva::3]",
                                "$c/9002 -> [name=>'willy',age=>5]"),
                        "*$c/+.isa($T).count()",
                        "2"),
                Arguments.of(
                        "a widened field takes the lcd of its types (not either type) and stays required",
                        "apiary",
                        none,
                        List.of(
                                "int::T[?>0]@pupa",
                                "$c/9001 -> [name=>'maya',age=>pupa::3]",
                                "$c/9002 -> [name=>'willy',age=>5]"),
                        "{[name=>'barry',age=>-2],[name=>'buzz'],[name=>'drone',age=>'old']}.isa($T).count()",
                        "1"),
                // ── a declared collection ──
                Arguments.of(
                        "a declared collection keeps its declared type",
                        "den",
                        none,
                        List.of(defineFox, declareFox, "$c/9001 -> [name=>'reynard',age=>4,toy=>'hen']"),
                        "*$c?typeq",
                        "{2}fox{*}::T"),
                Arguments.of(
                        "a declared type refuses a write that breaks it, and stores nothing of it",
                        "lair",
                        none,
                        List.of(
                                defineWolf,
                                declareWolf,
                                "$c/9001 -> [name=>'akela',age=>7]",
                                "!$c/9002 -> [name=>'raksha']",
                                "!$c/9003 -> [name=>'grey',age=>'old']"),
                        "*$c/+.count()",
                        "1"),
                Arguments.of(
                        "a collection declared a union of types admits a record of any member, and refuses one of none",
                        "sett",
                        none,
                        List.of(
                                "rec::T[?[name=>str::T]]@badger",
                                "rec::T[?[age=>int::T]]@marten",
                                "$c?typeq -> {2}#{*}::T[union(badger::T,marten::T)]@mustelid",
                                "$c/9001 -> [name=>'brock']",
                                "$c/9002 -> [age=>4]",
                                "!$c/9003 -> [kind=>'stoat']"),
                        "*$c/+.count()",
                        "2"),
                // ── a declaration at another level ──
                Arguments.of(
                        "a declaration below the records says nothing of them: the collection is inferred where its store infers",
                        "nest",
                        none,
                        List.of(
                                "$c/+/+?typeq -> str{*}::T",
                                "$c/9001 -> [name=>'robin']",
                                "$c/9002 -> [name=>'wren',call=>'trill']",
                                "!$c/9003 -> [name=>'jay',age=>2]"),
                        "*$c/+.count()",
                        "2"),
                Arguments.of(
                        "a record declaration beside one below it keeps the collection declared",
                        "holt",
                        none,
                        List.of(
                                "rec::T[?[name=>str::T]]@otter",
                                "$c?typeq -> {2}otter{*}::T",
                                "$c/+/+?typeq -> str{*}::T",
                                "$c/9001 -> [name=>'tarka']",
                                "!$c/9002 -> [kind=>'river']",
                                "$c/9003 -> [name=>'ottilie']",
                                "!$c/9004 -> [kind=>'sea']"),
                        "*$c/+.count()",
                        "2"),
                // ── records the space never wrote ──
                Arguments.of(
                        "discovery requires a field every stored record has; one some lack is optional",
                        "roost",
                        List.of("[name=>'hedwig',age=>3]", "[name=>'errol',age=>9,toy=>'mouse']"),
                        none,
                        "{[name=>'kit',age=>2],[name=>'tom'],[name=>'kat',age=>2,toy=>'bone'],[name=>'kat',age=>'old']}.isa($T).count()",
                        "2"),
                Arguments.of(
                        "discovery counts presence over every stored record, past any sample",
                        "warren",
                        Stream.concat(
                                        IntStream.rangeClosed(1, 149)
                                                .mapToObj(i -> "[name=>'kit" + i + "',age=>" + i + "]"),
                                        Stream.of("[name=>'last']"))
                                .toList(),
                        none,
                        "{[name=>'tom'],[age=>4]}.isa($T).count()",
                        "1"),
                Arguments.of(
                        "discovery types a field by the lcd of its stored values",
                        "coop",
                        List.of("[name=>'henny',age=>3]", "[name=>'penny',age=>'old']"),
                        none,
                        "{[name=>'goosey',age=>true],[name=>'lucky']}.isa($T).count()",
                        "1"));
    }

    @ParameterizedTest
    @MethodSource("studio.phaseshift.metatron.isa.SchemaSpaceTestContract#schemaInferenceRows")
    default void testSchemaInference(
            final String description,
            final String collection,
            final List<String> seeds,
            final List<String> writes,
            final String read,
            final String expected) {
        this.dropDeducedCollection(collection);
        this.seedCollection(
                collection,
                seeds.stream()
                        .map(seed -> ObjmtronSerializer.parse(seed).apply().<Rec>as())
                        .toList());
        final fURI address = this.schemaCollection(collection);
        final fURI type = address.addQ(QCollection.TYPEQ);
        final UnaryOperator<String> bind =
                code -> code.replace("$c", address.toString()).replace("$T", ObjmtronSerializer.typeName(type) + "::T");
        final Machine machine = Machine.current();
        for (final String write : writes) {
            final boolean refused = write.startsWith("!");
            final String code = bind.apply(refused ? write.substring(1) : write);
            Obj result;
            try {
                result = Machine.Helper.evalAt(
                        machine, () -> ObjmtronSerializer.parse(code).apply());
            } catch (final MTronException e) {
                assertTrue(refused, description + ": " + code + " threw " + e.getMessage());
                continue;
            }
            if (refused)
                assertTrue(
                        result.stream().anyMatch(Obj::isFail),
                        description + ": should have been refused: " + code + " => " + result);
            else assertFalse(result.stream().anyMatch(Obj::isFail), description + ": " + code + " => " + result);
        }
        AbstractMetatronTest.checkCodeParseApply(
                Graphitty.log(SchemaSpaceTestContract.class), bind.apply(read), expected);
    }

    /**
     * A BRANCH READ OF THE SPACE'S ?typeq LISTS EVERY COLLECTION'S TYPE, KEYED BY ITS COLLECTION (Marko, 2026-12-06: "how
     * do I get all the types for all the tables in /usr/dr?"): the read infers the collections the space never wrote, and
     * each arrow holds what the collection's own ?typeq answers. The pattern keeps its meaning, read at its head: what
     * the space declares for its collections, nothing here.
     */
    @Test
    default void testABranchTypeqReadListsEveryCollectionsType() {
        this.dropDeducedCollection("fen");
        this.dropDeducedCollection("dell");
        this.seedCollection(
                "fen",
                List.of(ObjmtronSerializer.parse("[name=>'ratty',age=>3]")
                        .apply()
                        .<Rec>as()));
        this.seedCollection(
                "dell",
                List.of(ObjmtronSerializer.parse("[name=>'badger']").apply().<Rec>as()));
        final Map<fURI, Obj> listed = new LinkedHashMap<>();
        Machine.read(this.schemaCollection("+").asBranch().addQ(QCollection.TYPEQ)).stream()
                .forEach(arrow -> listed.put(
                        arrow.asRel().first().uriValue(), arrow.asRel().second()));
        for (final String collection : List.of("fen", "dell")) {
            final fURI typeq = this.schemaCollection(collection).addQ(QCollection.TYPEQ);
            assertTrue(listed.containsKey(f(collection)), collection + " is listed: " + listed.keySet());
            assertEquals(this.schemaCollection(collection), listed.get(f(collection)).vid(),
                    collection + "'s type, named by the collection's address");
            assertEquals(
                    Machine.read(typeq),
                    listed.get(f(collection)),
                    collection + "'s arrow holds what its ?typeq answers");
        }
        assertEquals(
                ObjmtronSerializer.parse("#{*}::T"),
                Machine.read(this.schemaCollection("+").addQ(QCollection.TYPEQ)));
    }

    /**
     * A COLLECTION READS WHERE ITS SPACE'S ROUTES PUT IT, WHATEVER THE PATTERN (2026-12-12): a space mounted at a branch
     * pattern routed from the root ({@code /{fen,dell}/#}), or at a single root ({@code /fen/#}), reads fen's record at
     * {@code /fen/1} and traversals below {@code /fen/+}. A document store named its documents below the pattern's head, so a
     * traversal below {@code /fen/+} read nothing, and a graph took the single root's {@code fen/1} for the db fen. The rows
     * are {@code the mount's pattern % its heads}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{fen,dell}/# % /fen,/dell",
            "/fen/#        % /fen",
    })
    default void testACollectionReadsWhereItsRoutesPutIt(final String pattern, final String heads) {
        this.dropDeducedCollection("fen");
        final GraphittyLogger log = Graphitty.log(SchemaSpaceTestContract.class);
        final Space mounted = this.mountRoutedFromRoot(pattern);
        try {
            AbstractMetatronTest.checkCodeEvaluate(
                    log, "/fen/1 -> [name=>'ratty',age=>3]", "*</fen/1/name>", "'ratty'");
            AbstractMetatronTest.checkCodeParseApply(log, "*</fen/+/name>", "'ratty'");
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
            this.dropDeducedCollection("fen");
        }
    }

    /**
     * A COLLECTION IS TYPED WHERE ITS SPACE'S ROUTES PUT IT (2026-12-12): its inferred type is kept at {@code /fen?typeq}
     * (Space.Helper.routeToSpace), a type that holds fen's records and refuses another. Built from the pattern's head, the
     * type was declared at {@code /{fen,dell}/fen?typeq} and {@code /fen/fen?typeq}, where no read of the collection
     * looks. A space that infers no type (a graph, Marko 2026-12-26) skips it.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{fen,dell}/# % /fen,/dell",
            "/fen/#        % /fen",
    })
    default void testACollectionIsTypedWhereItsRoutesPutIt(final String pattern, final String heads) {
        this.dropDeducedCollection("fen");
        final GraphittyLogger log = Graphitty.log(SchemaSpaceTestContract.class);
        final Space mounted = this.mountRoutedFromRoot(pattern);
        try {
            AbstractMetatronTest.checkCodeEvaluate(
                    log, "/fen/1 -> [name=>'ratty',age=>3]", "*</fen/1/name>", "'ratty'");
            assertEquals(f("/fen"), Machine.read(f("/fen?typeq")).vid(), "fen's type, named by the collection's address");
            AbstractMetatronTest.checkCodeParseApply(log, "{[name=>'mole',age=>4],[name=>4]}.isa("
                    + ObjmtronSerializer.typeName(f("/fen?typeq")) + "::T).count()", "1");
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
            this.dropDeducedCollection("fen");
        }
    }

    /**
     * A SPACE'S SCHEMA IS ITS SCHEMA FIELD, ROUTED AT EACH HEAD OF ITS PATTERN (Marko, 2026-12-24): mounted with
     * {@code schema => [location => /kennel]}, a space of its own whose fen type names fen's fields, the schema reads through the
     * space at each head's {@code schema} (routed from the root, a head is a collection, so the key is a record
     * position of it), a write there is refused, as spaces share a schema and it changes at its own address, and fen
     * is declared by it at fen's {@code ?typeq} when the space mounts: a record its type does not hold is refused, one
     * it holds admitted. The rows are {@code the mount's pattern % its heads}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{fen,dell}/# % /fen,/dell",
            "/fen/#        % /fen",
    })
    default void testASpacesSchemaIsItsSchemaFieldAtEachHead(final String pattern, final String heads) {
        this.dropDeducedCollection("fen");
        final GraphittyLogger log = Graphitty.log(SchemaSpaceTestContract.class);
        final Obj kennel = ObjmtronSerializer.eval(
                "memspace::[pattern=>/kennel/#,q=>[typeq::[=>],incrq::[=>]]]@<::mem/space/kennel>");
        Machine.write(f("/kennel/fen"), ObjmtronSerializer.parse("rec::T[?[name=>str::T,age=>int::T]]@/kennel/fen"));
        final Space schemed = this.mountRoutedFromRoot(pattern, MRec.rec(MUri.uri(Tokens.LOCATION), MUri.uri(f("/kennel"))));
        try {
            final String fen = ObjmtronSerializer.single().write(Machine.read(f("/kennel/fen")));
            for (final String head : heads.split(","))
                assertEquals(fen, ObjmtronSerializer.single().write(Machine.read(f(head.trim() + "/schema/fen"))),
                        () -> head + "'s schema is the kennel");
            // the mount declared fen as the kennel holds it, at fen's ?typeq, whose guard type checks fen's records
            AbstractMetatronTest.checkEquality(log, SchemaSpace.Helper.records(Machine.read(f("/kennel/fen")).asType()),
                    QCollection.held(schemed, SchemaSpace.Helper.address((SchemaSpace) schemed, "fen")), true);
            AbstractMetatronTest.checkCodeParseApply(log, "</fen/schema/fen> -> noobj", "<ERROR>");
            AbstractMetatronTest.checkCodeParseApply(log, "/fen/2 -> [name=>'mole',age=>'old']", "<ERROR>");
            AbstractMetatronTest.checkCodeEvaluate(
                    log, "/fen/3 -> [name=>'badger',age=>5]", "*</fen/3/name>", "'badger'");
        } finally {
            Machine.current().memory().removeSpace(schemed.vid());
            schemed.close();
            Machine.current().memory().removeSpace(kennel.vid());
            this.dropDeducedCollection("fen");
        }
    }
}
