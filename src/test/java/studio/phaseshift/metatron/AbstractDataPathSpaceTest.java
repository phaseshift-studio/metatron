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

package studio.phaseshift.metatron;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Uri;

import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MReal.real;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * Abstract contract test for {@link studio.phaseshift.metatron.isa.AbstractDataPathSpace}:
 * the shared deduced flat-key-value routing and the collection-creation migration.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public abstract class AbstractDataPathSpaceTest extends AbstractDataPathTest {

    public AbstractDataPathSpaceTest(final fURI baseURI, final Supplier<Space> spaceSupplier) {
        super(baseURI, spaceSupplier);
    }

    /**
     * A non-reserved base URI used to exercise the deduced flat namespace
     * (e.g. {@code mongo:scratch} / {@code db:scratch}).
     */
    protected abstract fURI deducedBaseUri();

    /**
     * Whether a flat entry can be migrated into a structured collection
     * losslessly.  Document stores can (schemaless); schema-fixed tables cannot
     * promote a mono value, so they skip {@link #testFlatMigration}.
     */
    protected boolean supportsLosslessFlatMigration() {
        return true;
    }

    /**
     * Drop the deduced test collection so tests stay order-independent.
     */
    public void dropDeducedCollection(final String collectionName) {
    }

    /**
     * Mount this backend's store at {@code pattern}, routed from the root ({@code route => [/ => <>]}), as Marko
     * mounted the fURI article's dataset in a docs VM (2026-12-12): a path's first segment is its collection
     * ({@code /fen/1} is fen's entry 1), whatever the pattern's head. A schema other than {@code noobj} is the space's
     * {@code schema} field. The row that mounts the space unmounts and closes it.
     */
    public abstract Space mountRoutedFromRoot(final String pattern, final Obj schema);

    public Space mountRoutedFromRoot(final String pattern) {
        return this.mountRoutedFromRoot(pattern, noobj());
    }

    /**
     * A dedicated collection (derived from {@link #deducedBaseUri()}) so these
     * tests never collide with the shared deduced-flat namespace.
     */
    private fURI deducedCollection(final String name) {
        return this.deducedBaseUri().retract(1).extend(name);
    }

    @Test
    public void testFlatDeduction() {
        final Space space = this.spaceSupplier.get();
        try {
            // mono → deduced flat, round-trips exactly
            space.write(this.deducedBaseUri().extend("a/b/c"), jnt(23));
            assertEquals(jnt(23), space.read(this.deducedBaseUri().extend("a/b/c")).selfVID(null));
            // list → deduced flat, round-trips exactly
            space.write(this.deducedBaseUri().extend("lst"), lst(jnt(1), jnt(2), jnt(3)));
            assertEquals(lst(jnt(1), jnt(2), jnt(3)),
                    space.read(this.deducedBaseUri().extend("lst")).selfVID(null));
        } finally {
            space.close();
        }
    }

    @Test
    public void testFlatMigration() {
        Assumptions.assumeTrue(this.supportsLosslessFlatMigration(),
                "space does not support lossless flat migration");
        final String collection = this.deducedBaseUri().segments().getFirst();
        final Space space = this.spaceSupplier.get();
        try {
            // Park a mono under an unknown collection (deduced flat).
            space.write(this.deducedBaseUri().extend("a/b/c"), jnt(23));
            // A Rec write creates the collection and migrates the parked entry.
            space.write(this.deducedBaseUri().extend("xyz"),
                    rec(uri("id"), str("xyz"), uri("k"), jnt(1)));
            // The mono is now a structured entry at the same address.
            assertEquals(jnt(23), space.read(this.deducedBaseUri().extend("a/b/c")).selfVID(null));
            // The triggering Rec is intact.
            assertEquals(str("xyz"),
                    space.read(this.deducedBaseUri().extend("xyz")).selfVID(null)
                            .asRec().at(uri("id")));
        } finally {
            space.close();
            this.dropDeducedCollection(collection);
        }
    }

    // =========================================================================
    //  DataPath extension navigation — shared contract across spaces
    // =========================================================================

    /**
     * DataPath extension navigation must work when the field value is a bare
     * Lst, not just a Rec: /collection/entry/field/0 must resolve the element
     * (the trailing index must not be ignored), and the deeper
     * rec -&gt; rec -&gt; lst structure must keep working.  The extension-index write
     * path is covered too.
     */
    @Test
    public void testDataPathExtensionOnLstColumn() {
        final fURI collection = this.deducedCollection("dp_lst_ext");
        final fURI entry = collection.extend("0");
        final fURI nested = collection.extend("4");
        try {
            // bare Lst field — index must resolve
            this.space.write(entry, rec(uri("a"), lst(jnt(10), jnt(20), jnt(30))));
            final Obj elem0 = this.space.read(entry.extend("a/0"));
            assertTrue(elem0.isInt(),
                    "extension index on a list-valued field must resolve the element, got: " + elem0);
            assertEquals(jnt(10), Space.Helper.detach(elem0));

            // wildcard index / field navigation on the bare list field
            assertEquals(objs(jnt(10), jnt(20), jnt(30)),
                    Space.Helper.detach(this.space.read(entry.extend("a/+"))),
                    "wildcard index should enumerate every list element");
            assertEquals(jnt(10), Space.Helper.detach(this.space.read(entry.extend("+/0"))),
                    "wildcard field + index 0 should resolve the first element");
            assertEquals(objs(jnt(10), jnt(20), jnt(30)),
                    Space.Helper.detach(this.space.read(entry.extend("+/+"))),
                    "wildcard field + wildcard index should enumerate all elements");

            // nested Rec holding a list — must keep resolving
            this.space.write(nested, rec(uri("a"), rec(uri("b"), lst(jnt(11), jnt(22), jnt(33)))));
            final Obj deep0 = this.space.read(nested.extend("a/b/0"));
            assertTrue(deep0.isInt(),
                    "extension index on a nested list must resolve the element, got: " + deep0);
            assertEquals(jnt(11), Space.Helper.detach(deep0));

            // extension-index write: update just element 0 of the bare list field
            this.space.write(entry.extend("a/0"), jnt(99));
            assertEquals(jnt(99), Space.Helper.detach(this.space.read(entry.extend("a/0"))),
                    "extension-index write should update just element 0");
            assertEquals(jnt(20), Space.Helper.detach(this.space.read(entry.extend("a/1"))),
                    "element 1 should be untouched by the element-0 update");
        } finally {
            this.dropDeducedCollection(collection.name());
        }
    }

    /**
     * The uri {@code >>} traversal must descend through every level of a stored
     * entry just like a memSpace rec: collection -&gt; entry -&gt; rec fields -&gt;
     * list indices -&gt; nested rec keys.  Regression: on a tbleSpace row the traversal
     * stopped at the entry uri (/row/+) because a field-position wildcard was
     * treated as a literal column name, and wildcard extension reads were
     * navigated instead of being left for unrollPoly to expand into child uris.
     */
    @Test
    public void testUriGraphTreeTraversal() {
        final fURI collection = this.deducedCollection("dp_walk");
        final fURI entry = collection.extend("0");
        try {
            this.space.write(entry, rec(
                    uri("title"), str("a title"),
                    uri("message"), lst(jnt(1), rec(uri("a"), str("b")), jnt(3))));

            // collection >> entry
            assertEquals(uri(entry),
                    Uri.Helper.rshiftUri(uri(collection), noobj()));
            // entry >> rec fields
            assertEquals(objs(uri(entry.extend("title")), uri(entry.extend("message"))),
                    Uri.Helper.rshiftUri(uri(entry), noobj()));
            // rec field >> list indices
            assertEquals(objs(uri(entry.extend("message/0")),
                            uri(entry.extend("message/1")),
                            uri(entry.extend("message/2"))),
                    Uri.Helper.rshiftUri(uri(entry.extend("message")), noobj()));
            // list element (a rec) >> nested rec keys
            assertEquals(uri(entry.extend("message/1/a")),
                    Uri.Helper.rshiftUri(uri(entry.extend("message/1")), noobj()));
        } finally {
            this.dropDeducedCollection(collection.name());
        }
    }

    /**
     * The mirror of {@link #testDataPathExtensionOnLstColumn}: a bare Lst whose
     * elements are Recs, accessed through a single uri dereference.
     * /collection/entry/0/a must resolve the rec field (the rec must not be
     * skipped), with wildcard variants for the index and/or the field position.
     */
    @Test
    public void testDataPathExtensionOnRecInLst() {
        final fURI collection = this.deducedCollection("dp_lst_rec");
        final fURI entry = collection.extend("0");
        try {
            // bare Rec elements in a Lst — field must resolve via index
            this.space.write(entry, lst(rec(uri("a"), jnt(10)), rec(uri("a"), jnt(20))));
            assertEquals(jnt(10), Space.Helper.detach(this.space.read(entry.extend("0/a"))),
                    "lst index 0 -> rec field a should resolve");
            assertEquals(jnt(20), Space.Helper.detach(this.space.read(entry.extend("1/a"))),
                    "lst index 1 -> rec field a should resolve");

            // wildcard index / field navigation on the list of recs
            assertEquals(objs(jnt(10), jnt(20)), Space.Helper.detach(this.space.read(entry.extend("+/a"))),
                    "wildcard index should enumerate every rec element's field a");
            assertEquals(jnt(10), Space.Helper.detach(this.space.read(entry.extend("0/+"))),
                    "lst index 0 + wildcard field should resolve the rec's value");
            assertEquals(objs(jnt(10), jnt(20)), Space.Helper.detach(this.space.read(entry.extend("+/+"))),
                    "wildcard index + wildcard field should enumerate all rec values");
        } finally {
            this.dropDeducedCollection(collection.name());
        }
    }

    // =========================================================================
    //  A cell reads back what was written — shared contract across spaces
    // =========================================================================

    /**
     * A REAL READS BACK THE DOUBLE IT WROTE (2026-12-12): {@code real::T} is a double, so a row, a field and a field
     * across the rows each read back the value written, to the last bit. tble bound a real as a JDBC float and declared
     * its column {@code REAL} (PostgreSQL's float4), so the orbital periods of the fURI article's dataset, written into
     * a sqlite table space, came back as float32's nearest double: 365.256 as 365.2560119628906, 686.98 as
     * 686.97998046875 and 4332.589 as 4332.5888671875. No float holds these three, and the comparison is exact. The
     * rows are keyed as the article keys them.
     */
    @Test
    public void testARealReadsBackTheDoubleItWrote() {
        final fURI collection = this.deducedCollection("dp_real");
        try {
            this.space.write(collection.extend("earth"), rec(uri("radius"), jnt(6371), uri("period"), real(365.256)));
            this.space.write(collection.extend("mars"), rec(uri("radius"), jnt(3390), uri("period"), real(686.98)));
            this.space.write(collection.extend("jupiter"),
                    rec(uri("radius"), jnt(69911), uri("period"), real(4332.589)));
            assertEquals(real(365.256),
                    Space.Helper.detach(this.space.read(collection.extend("earth"))).asRec().at(uri("period")),
                    "a row reads back the real written");
            assertEquals(real(686.98), Space.Helper.detach(this.space.read(collection.extend("mars/period"))),
                    "a field reads back the real written");
            assertEquals(objs(real(365.256), real(686.98), real(4332.589)),
                    Space.Helper.detach(this.space.read(collection.extend("+/period"))),
                    "a field across the rows reads back each real written");
        } finally {
            this.dropDeducedCollection(collection.name());
        }
    }

    /**
     * A REFERENCE CELL READS AS WRITTEN, AND A READ BELOW IT RE-DOCKS AT ITS REFERENT (2026-12-12), as a memspace's rec
     * reads: the cell holds the {@code !*} written, whether the referent's key is an int or a str, the cell's address
     * answers the referent, and an address below the cell answers what the referent holds there. tble assumed an int
     * key (the write of {@code !*<…/t1>} threw NumberFormatException on "t1") and answered an address below the cell
     * with the cell, so {@code next/ganymede} read the whole referent. The rows are {@code the first row's key % the
     * second's}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "0  % 1",
            "t0 % t1",
    })
    public void testAReferenceCellReadsAsWrittenAndBelowItAtItsReferent(final String first, final String second) {
        final fURI collection = this.deducedCollection("dp_ref");
        try {
            this.space.write(collection.extend(first), rec(uri("europa"), jnt(180), uri("ganymede"), jnt(0),
                    uri("next"), auto_from_(collection.extend(second)).tryToInst()));
            this.space.write(collection.extend(second), rec(uri("europa"), jnt(90), uri("ganymede"), jnt(180),
                    uri("next"), auto_from_(collection.extend(first)).tryToInst()));
            checkEquality(LOG, auto_from_(collection.extend(second)).tryToInst(),
                    Space.Helper.detach(this.space.read(collection.extend(first))).asRec().recValue().get(uri("next")),
                    true);
            final fURI next = collection.extend(first).extend("next");
            assertEquals(jnt(90), Space.Helper.detach(this.space.read(next)).asRec().at(uri("europa")),
                    "the cell's address answers its referent");
            assertEquals(jnt(180), Space.Helper.detach(this.space.read(next.extend("ganymede"))),
                    "an address below the cell answers what the referent holds there");
        } finally {
            this.dropDeducedCollection(collection.name());
        }
    }

    // =========================================================================
    //  A space mounted at a pattern routed from the root
    // =========================================================================

    /**
     * A REFERENCE CELL READS AS WRITTEN WHEREVER ITS SPACE IS MOUNTED (2026-12-12): under a branch pattern routed from
     * the root ({@code /{fen,dell}/#}) or a single root ({@code /fen/#}), the cell is rebuilt at its referent's own
     * address (Space.Helper.routeToSpace), and a read below it re-docks there. Rebuilt below the pattern's head, a
     * document's DBRef read back {@code !*</{fen,dell}/fen/1>} ({@code /fen/fen/1} under the single root), which
     * answers nothing. The rows are {@code the mount's pattern}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{fen,dell}/#",
            "/fen/#",
    })
    public void testAReferenceCellReadsAsWrittenWhereverItsSpaceIsMounted(final String pattern) {
        this.dropDeducedCollection("fen");
        final Space mounted = this.mountRoutedFromRoot(pattern);
        try {
            mounted.write(f("/fen/1"), rec(uri("name"), str("ratty")));
            mounted.write(f("/fen/2"),
                    rec(uri("name"), str("mole"), uri("friend"), auto_from_(f("/fen/1")).tryToInst()));
            checkEquality(LOG, auto_from_(f("/fen/1")).tryToInst(),
                    Space.Helper.detach(mounted.read(f("/fen/2"))).asRec().recValue().get(uri("friend")), true);
            assertEquals(str("ratty"), Space.Helper.detach(mounted.read(f("/fen/2/friend/name"))),
                    "an address below the cell answers what the referent holds there");
        } finally {
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
            this.dropDeducedCollection("fen");
        }
    }

    /**
     * A FLAT ENTRY IS LISTED WHERE ITS SPACE'S ROUTES PUT IT (2026-12-12): a value written below no collection the
     * store holds (the deduced flat namespace) is named at its own address under a branch pattern routed from the root
     * or a single root, so a traversal below {@code /fen/+} reaches it. Named below the pattern's head, a graph's flat entry
     * was listed at {@code /{fen,dell}/fen/a/b} ({@code /fen/fen/a/b} under the single root), which no traversal of /fen
     * meets. The rows are {@code the mount's pattern}.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/{fen,dell}/#",
            "/fen/#",
    })
    public void testAFlatEntryIsListedWhereItsSpacesRoutesPutIt(final String pattern) {
        this.dropDeducedCollection("fen");
        final Space mounted = this.mountRoutedFromRoot(pattern);
        try {
            mounted.write(f("/fen/a/b"), jnt(23));
            assertEquals(jnt(23), Space.Helper.detach(mounted.read(f("/fen/+/b"))),
                    "a traversal below /fen/+ reaches the entry");
        } finally {
            mounted.write(f("/fen/a/b"), noobj());
            Machine.current().memory().removeSpace(mounted.vid());
            mounted.close();
        }
    }
}
