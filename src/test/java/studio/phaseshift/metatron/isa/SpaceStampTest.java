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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.StatefulCSVSource;
import studio.phaseshift.metatron.StatefulParametrizedTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Fail;
import studio.phaseshift.metatron.isa.m.type.impl.MFail;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * A STORED OBJ HAS NO VID (Marko, 2026-12-05): "vids are not store with an obj (nor internal to a poly's objs). The @
 * vid stamping is stripped (one write) and added (on read) at the Space.read/write boundary." So a write strips every
 * vid, the root's and every member's ({@link Space.Helper#strip}); a read answers a copy stamped with the address it
 * answered from ({@link Space.Helper#stamp}); {@code *} detaches that copy and {@code @} anchors mutations to it; and
 * {@code Machine.write} resolves {@code ~} before anything else, so no relative vid is ever stored.
 * <p>
 * What the store holds is read through a DETACHED traversal: {@code *x>>a} reads the member the store keeps, with no stamp
 * of its own, so its vid is the vid stored inside. An ANCHORED traversal anchors each step at its own address
 * ({@link Space.Helper#anchor(Obj, Obj, Obj)}): {@code @x>>a} is {@code @x/a}.
 */
public class SpaceStampTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(
            value = {
                // ~ is resolved before anything else: the stamp is the absolute address (the root's ~/x is /x)
                "~/stamp/a -> 5; @~/stamp/a.vid()                                        % </stamp/a>",
                "~/stamp/b -> 5; *~/stamp/b.vid()                                        % noobj",
                // a read stamps a copy: the store keeps no vid, so a second read stamps the absolute address again
                "~/stamp/c -> 5; @~/stamp/c; @~/stamp/c.vid()                            % </stamp/c>",
                // an @ path read leaves the store unstamped, at any depth
                "/stamp/d -> [a=>1]; @/stamp/d/a; */stamp/d>>a.vid()                     % noobj",
                "/stamp/e -> [a=>[b=>1]]; @/stamp/e/a/b; */stamp/e                       % [a=>[b=>1]]",
                "/stamp/f -> [a=>[b=>1]]; @/stamp/f/a/b; */stamp/f>>a>>b.vid()           % noobj",
                // a member's vid is not stored, but its construction still wrote it where it said it goes
                "/stamp/g -> [a=>5@/stamp/h]; */stamp/g>>a.vid()                         % noobj",
                "/stamp/i -> [a=>5@/stamp/j]; */stamp/i                                  % [a=>5]",
                "/stamp/k -> [a=>5@/stamp/l]; */stamp/l                                  % 5",
                // a read stamps where it answered from, not where the written obj came from
                "5@/stamp/m; /stamp/n -> @/stamp/m; @/stamp/n.vid()                      % </stamp/n>",
                "5@/stamp/o; /stamp/p -> @/stamp/o; */stamp/p.vid()                      % noobj",
                // @ anchors mutations to the source, through a whole chain; * detaches
                "/stamp/q -> 5; @/stamp/q.plus(1); */stamp/q                             % 6",
                "/stamp/r -> 5; @/stamp/r.plus(1).plus(1); */stamp/r                     % 7",
                "/stamp/s -> 5; */stamp/s.plus(1); */stamp/s                             % 5",
                "/stamp/t -> [a=>1]; @/stamp/t >>= [a=>2]; */stamp/t                     % [a=>2]",
                "/stamp/u -> [a=>1]; */stamp/u >>= [a=>2]; */stamp/u                     % [a=>1]",
                // a pattern @ read stamps each match with its own address, and leaves the store unstamped
                "/stamp/v -> [a=>1,b=>2]; @/stamp/v/+.vid()                              % {</stamp/v/a>,</stamp/v/b>}",
                "/stamp/w -> [a=>1,b=>2]; @/stamp/w/+; */stamp/w>>a.vid()                % noobj",
                // the write answers the writer's own obj: the store strips a copy, never the obj it was handed
                "</stamp/wa>.ref(5@/stamp/wb).vid()                                      % </stamp/wb>",
                "/stamp/wc -> 5@/stamp/wd; @/stamp/wc.vid()                              % </stamp/wc>",
                // every poly strips its members: a list's, an arrow's, a stream's (each member stamped on read)
                "/stamp/la -> [5@/stamp/lb,6]; */stamp/la>>0.vid()                       % noobj",
                "/stamp/lc -> [5@/stamp/ld,6]; */stamp/lc                                % [5,6]",
                "/stamp/ra -> (a=>5@/stamp/rb); */stamp/ra.>>.vid()                      % noobj",
                // !* detaches each answer of a pattern it reads, as * does
                "/stamp/pp/a -> 1; /stamp/pp/b -> 2; /stamp/pq -> [c=>!*</stamp/pp/+>]; @/stamp/pq/c.vid()  % noobj",
                // a branch write writes each term its own copy, and a pattern write each target: none keeps a vid
                "/stamp/{ba,bb} -> [a=>5@/stamp/bc]; */stamp/bb>>a.vid()                 % noobj",
                "/stamp/{bd,be} -> 5; @/stamp/be.vid()                                   % </stamp/be>",
                "/stamp/pa/a -> 1; /stamp/pa/b -> 2; /stamp/pa/+ -> 7@/stamp/pb; */stamp/pa/+   % {2}7",
                "/stamp/pc/a -> 1; /stamp/pc/b -> 2; /stamp/pc/+ -> 7@/stamp/pd; @/stamp/pc/b.vid() % </stamp/pc/b>",
                // A VARIABLE binds no vid either (Marko's console, 2026-12-05: [a=>1,b=>2]@x; @x/a + 2; *x answered
                // [a=>3@x/a,b=>2]): an anchor on it is its name, and a value bound from an anchor is no anchor to its
                // source
                "[a=>1,b=>2]@svx; @svx/a + 2; *svx                                        % [a=>3,b=>2]",
                "svb -> 5@/stamp/svb; @svb.vid()                                          % <svb>",
                "5@/stamp/svm; svn -> @/stamp/svm; @svn.plus(1); */stamp/svm              % 5",
                "5@/stamp/svo; svp -> @/stamp/svo; @svp.plus(1); *svp                     % 6",
                // AN ANCHORED WALK STAYS ANCHORED (Marko, 2026-12-05: "@x>>a is a matter of meaning. The user is saying
                // the
                // thing at x, return its a"): each step of an @ read is anchored at its own address, so @x>>a is @x/a
                // and a
                // mutation through the step writes back, at any depth, while * traversals a detached copy
                "/stamp/wk/a -> [a=>1,b=>2]; @/stamp/wk/a>>a.vid()                       % </stamp/wk/a/a>",
                "/stamp/wk/b -> [a=>1,b=>2]; @/stamp/wk/b>>a + 2; */stamp/wk/b           % [a=>3,b=>2]",
                "/stamp/wk/c -> [a=>1,b=>2]; */stamp/wk/c>>a + 2; */stamp/wk/c           % [a=>1,b=>2]",
                "/stamp/wk/d -> [a=>[b=>1]]; @/stamp/wk/d>>a>>b + 1; */stamp/wk/d        % [a=>[b=>2]]",
                "/stamp/wk/e -> [a=>[b=>1]]; @/stamp/wk/e>><a/b>.vid()                  % </stamp/wk/e/a/b>",
                "/stamp/wk/f -> [a=>1,b=>2]; @/stamp/wk/f.>>.vid()                       % {</stamp/wk/f/a>,</stamp/wk/f/b>}",
                "/stamp/wk/g -> [a=>[b=>1]]; @/stamp/wk/g>>a>>b.vid().<<                 % </stamp/wk/g/a>",
                "[a=>1,b=>2]@svw; @svw>>a + 2; *svw                                       % [a=>3,b=>2]",
                // a lst's slot is its index, from the end when negative: @x>>1 writes back as @x/1 does
                "/stamp/wk/h -> [1,2,3]; @/stamp/wk/h/1 + 10; */stamp/wk/h               % [1,12,3]",
                "/stamp/wk/i -> [1,2,3]; @/stamp/wk/i>>1 + 10; */stamp/wk/i              % [1,12,3]",
                "/stamp/wk/j -> [1,2,3]; @/stamp/wk/j>>(-1).vid()                        % </stamp/wk/j/2>",
                "/stamp/wk/k -> [5,6]; @/stamp/wk/k.>>.vid()                             % {</stamp/wk/k/0>,</stamp/wk/k/1>}",
                // a key that names no one address steps as it is: a pattern's match, a relation, a branch (whose write
                // would
                // be received on every term: [a=>1] became [a=>2,b=>2]), a key with a query, an ascent
                "/stamp/wk/l -> [a=>1]; @/stamp/wk/l>><+>.vid()                          % noobj",
                "/stamp/wk/m -> [a=>1]; @/stamp/wk/m>><a/>.vid()                         % noobj",
                "/stamp/wk/n -> [a=>1]; @/stamp/wk/n>><{a,b}> + 1; */stamp/wk/n          % [a=>1]",
                "/stamp/wk/o -> [a=>1]; @/stamp/wk/o>><a?k=v>.vid()                      % noobj",
                "/stamp/wk/p -> [a=>[b=>1],c=>2]; @/stamp/wk/p>>a>><../c>.vid()          % noobj",
            },
            delimiter = '%')
    void testAStoredObjHasNoVid(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * {@code ?update} applies the written code where the write is received (Machine.Helper#update): to the slot, read anchored
     * as {@code @x} reads it, and the anchored answer writes itself back, so only a change of the slot's value is
     * written.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "/stamp/ua -> 2; </stamp/ua?update> -> |plus(2); */stamp/ua                   % 4",
                // the answer is the slot's, anchored there as @/stamp/ub.plus(2) answers
                "/stamp/ub -> 2; </stamp/ub?update>.ref(|plus(2)).vid()                       % </stamp/ub>",
                // _ is the slot's value, bound where the update is received
                "/stamp/uc -> 2; </stamp/uc?update> -> |plus(_); */stamp/uc                   % 4",
                "/stamp/ud -> 2; </stamp/ud?update> -> |plus(0); */stamp/ud                   % 2",
                // count maps the slot to an int: it answers, and the slot is left as it was
                "/stamp/ue -> {42,43,44}; </stamp/ue?update> -> |count()                      % 3",
                "/stamp/uj -> 5; </stamp/uj?update> -> |count()                               % 1",
                "/stamp/uf -> {42,43,44}; </stamp/uf?update> -> |count(); */stamp/uf          % {42,43,44}",
                // >>= runs at the slot as any instruction does
                "/stamp/ug -> [a=>1,b=>2]; </stamp/ug?update> -> |update([a=>+2,b=>6]); */stamp/ug % [a=>3,b=>6]",
                // an empty slot has nothing to update
                "</stamp/uh?update> -> |plus(2); */stamp/uh                                   % noobj",
                // a variable is updated where it is bound, as a space's slot is
                "svq -> 2; <svq?update> -> |plus(2); *svq                                     % 4",
            },
            delimiter = '%')
    void testAnUpdateAppliesWhereItIsWritten(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * {@code ?merge} appends where the write is received (Machine.Helper#merge): the slot keeps its value plus the written one,
     * the sum the rec ring's plus is, so two parts of one key's value both stay, where a write keeps the last.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "/stamp/ma -> [a=>{1,2}]; </stamp/ma?merge> -> [a=>{3}]; */stamp/ma              % [a=>{1,2,3}]",
                "/stamp/mb -> {1,2,4}; </stamp/mb?merge> -> 3; */stamp/mb                       % {1,2,4,3}",
                // an empty slot takes the value, and a value merged twice counts twice
                "</stamp/mc?merge> -> 5; */stamp/mc                                             % 5",
                "/stamp/md -> 5; </stamp/md?merge> -> 5; */stamp/md.count()                     % 2",
                // a slot inside a stored rec takes the sum, never the sum appended to what it held
                "/stamp/mg -> [a=>{1,2,4}]; </stamp/mg/a?merge> -> 3; */stamp/mg               % [a=>{1,2,4,3}]",
                // a keyed value merged at a branch merges key by key
                "/stamp/me/a -> 1; </stamp/me/?merge> -> [a=>2,b=>3]; */stamp/me                 % [a=>{1,2},b=>3]",
                // a variable merges where it is bound, as a space's slot does, and keeps no second binding
                "svr -> 8; <svr?merge> -> 5; *svr                                                % {8,5}",
                "[a=>{1,2,4}]@svs; <svs/a?merge> -> 3; *svs                                      % [a=>{1,2,4,3}]",
                // the partq cut: two lanes each wrote part of vertex 536's adjacency
                "</stamp/mf/?merge> -> [536=>{542,600}]; </stamp/mf/?merge> -> [536=>{700},537=>{1}]; */stamp/mf/536.count() % 3",
            },
            delimiter = '%')
    void testAMergeAppendsWhereItIsWritten(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A {@code ?replace} that names its condition writes only where it holds (Machine.Helper#replace): min and max
     * compare with the slot's value, and a point coefficient counts the values the slot holds. A write that holds
     * returns its obj, one that does not returns noobj, and a branch returns the keys written.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "/stamp/qa -> 5; </stamp/qa?replace=min> -> 3; */stamp/qa                        % 3",
                "/stamp/qb -> 5; </stamp/qb?replace=min> -> 7; */stamp/qb                        % 5",
                "/stamp/qc -> 5; </stamp/qc?replace=max> -> 7; */stamp/qc                        % 7",
                "</stamp/qd?replace=min> -> 7; */stamp/qd                                        % 7",
                "/stamp/qe -> 5; </stamp/qe?replace=min> -> 7                                    % noobj",
                // noobj is {0}: only an empty slot is written, so the first writer wins
                "</stamp/qf?replace=noobj> -> 1; </stamp/qf?replace=noobj> -> 2; */stamp/qf      % 1",
                "/stamp/qg -> 5; </stamp/qg?replace={1,}_> -> 6; */stamp/qg                     % 6",
                "</stamp/qh?replace={1,}_> -> 6; */stamp/qh                                     % noobj",
                // each key by its own condition: the answer is the keys written
                "/stamp/qi/a -> 5; /stamp/qi/b -> 5; </stamp/qi/?replace=min> -> [a=>3,b=>7]     % [a=>3]",
                "/stamp/qj/a -> 5; /stamp/qj/b -> 5; </stamp/qj/?replace=min> -> [a=>3,b=>7]; */stamp/qj % [a=>3,b=>5]",
                // a variable holds its condition where it is bound; a plain ?replace binds x, never a second x
                "svt -> 5; <svt?replace=min> -> 3; *svt                                           % 3",
                "svu -> 8; <svu?replace> -> 5; *svu                                               % 5",
                "svv -> 8; <svv?replace> -> 5; *<svv?merge>                                       % 5",
            },
            delimiter = '%')
    void testAConditionalReplaceWritesWhereItHolds(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /** A store applies its merges one at a time (Machine.Helper#merge): every thread's merges are written. */
    @Test
    void testConcurrentMergesOfOneSlotAllWrite() throws Exception {
        final int threads = 8;
        final int rounds = 50;
        final Machine machine = Machine.current();
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            final List<Future<?>> running = new ArrayList<>();
            for (int t = 0; t < threads; t++)
                running.add(pool.submit(() -> Machine.Helper.evalAt(machine, () -> {
                    for (int r = 0; r < rounds; r++)
                        ObjmtronSerializer.parse("</stamp/mz?merge> -> 1").apply();
                    return null;
                })));
            for (final Future<?> one : running)
                one.get(120, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/stamp/mz.count()", String.valueOf(threads * rounds));
    }

    /**
     * A store applies its updates one at a time (Machine.Helper#update): threads that each add one to a single slot
     * never read the same old value, so every addition is received.
     */
    @Test
    void testConcurrentUpdatesOfOneSlotAllWrite() throws Exception {
        final int threads = 8;
        final int rounds = 50;
        final Machine machine = Machine.current();
        ObjmtronSerializer.parse("/stamp/uz -> 0").apply();
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            final List<Future<?>> running = new ArrayList<>();
            for (int t = 0; t < threads; t++)
                running.add(pool.submit(() -> Machine.Helper.evalAt(machine, () -> {
                    for (int r = 0; r < rounds; r++)
                        ObjmtronSerializer.parse("</stamp/uz?update> -> |plus(1)").apply();
                    return null;
                })));
            for (final Future<?> one : running)
                one.get(120, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/stamp/uz", String.valueOf(threads * rounds));
    }

    /**
     * In a pushed frame, {@code ~} is the frame's location: the stamp is {@code ::stampf::/x}, never {@code ~/x}, and a
     * writer's own {@code ~} vid is resolved with the address it is written to.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
        "[STATE] push(~::stampf::)",
        "~/x -> 5; @~/x.vid()                         % <::stampf::/x>",
        "*~/x.vid()                                   % noobj",
        "@~/x; @~/x.vid()                             % <::stampf::/x>",
        "~/k -> [q=>1]; @~/k/q.vid()                  % <::stampf::/k/q>",
        "*~/k>>q.vid()                                % noobj",
        "@~/k>>q.vid()                                % <::stampf::/k/q>",
        "(6@~/w).vid()                                % <::stampf::/w>",
        "@~/w.vid()                                   % <::stampf::/w>",
        "@~/w.plus(1); *~/w                           % 7",
        // a component's field is anchored at its absolute address too, never at the store's key below the component
        "~::net/host -> <ws://stamp.example:8555>; @~::net/host.vid()   % <::stampf::net/host>",
        // a bag stored at one address keeps no member's vid, and carries no anchor: no member writes itself back
        // over the bag (an anchored bag's mutation is open). One statement a row: a ; chain after a bag ends in noobj
        "[STATE] ~/bag -> {5@/stamp/bagm,6}",
        "*~/bag                                       % {5,6}",
        "@~/bag.plus(1)                               % {6,7}",
        "*~/bag                                       % {5,6}",
        // a part a machine mounts keeps no vid inside it, nor does a write below the mount
        "[STATE] ~::stampmount -> [a=>5@/stamp/mm]",
        "*~::stampmount                               % [a=>5]",
        "*~::stampmount>>a.vid()                      % noobj",
        "[STATE] ~::stampmount/b -> 6@/stamp/mn",
        "*~::stampmount                               % [a=>5,b=>6]",
        "*~::stampmount>>b.vid()                      % noobj",
        // a component's field keeps no vid: the compiler's typer check, written through an anchor, last, as it switches
        // range checks off (in the frame's own compiler, which the pop drops)
        "[STATE] /stamp/flag -> false",
        "[STATE] ~::compiler/process/typer/check/inst_rng -> @/stamp/flag",
        "*~::compiler/process/typer/check/inst_rng                % false",
        "*~::compiler/process/typer/check>>inst_rng.vid()         % noobj",
        "[STATE] pop()",
        "*~.vid()                                     % <::>",
    })
    void testAFrameStampsItsLocation() {}

    /**
     * A STEP BELOW A Q-PROC'S ADDRESS IS NO ANCHOR (Space.Helper.anchor): a poly anchored at /x?analq answers its steps as
     * values, since its key below would be another address's q-proc, while an address query stays on the step's address.
     * A poly anchored at a q-proc's answer is hard to reach from mtron, so the helper is asked directly.
     */
    @Test
    void testAStepBelowAQProcAddressIsNoAnchor() {
        assertNull(
                Space.Helper.anchor(jnt(1), rec(uri("a"), jnt(1)).selfVID(f("/stamp/qx?analq")), uri("a"))
                        .vid(),
                "a step below a q-proc's address answers a value");
        assertEquals(
                f("/stamp/qy/a?a=3"),
                Space.Helper.anchor(jnt(1), rec(uri("a"), jnt(1)).selfVID(f("/stamp/qy?a=3")), uri("a"))
                        .vid(),
                "a step below an address query is anchored with the query on its address");
    }

    /**
     * A FAIL STACK KEEPS NO VID, as a space keeps none: a filed fail answers the address it was filed at, the processor
     * holds it stripped, and an {@code @} read anchors it there, so catching it removes it.
     */
    @Test
    void testAFailStackKeepsNoVidAndAnAnchorCatchesIt() {
        final Fail filed = MFail.fail("a stamp probe, filed in the machine's stack");
        assertNotNull(filed.vid(), "a filed fail answers the address it was filed at: " + filed);
        // the stack holds the fail there (a fail's equality ignores its vid), with no vid of its own
        checkEquality(LOG, filed, Machine.read(filed.vid()), true);
        assertNull(Machine.read(filed.vid()).vid(), "and the stack holds it with no vid: " + Machine.read(filed.vid()));
        // an @ read anchors it at its address, so catching it removes it
        ObjmtronSerializer.parse("@<" + filed.vid() + ">.catch(_)").apply();
        checkEquality(LOG, noobj(), Machine.read(filed.vid()), true);
    }

    /**
     * A WRITE THROUGH A PEER IS RECEIVED AS A LOCAL WRITE IS: the peer's store keeps no vid, and a read there anchors the
     * address it answered from. A loop peer is this machine and serializes nothing, so the far side is read back here;
     * that what crosses a wire carries no vid is stated over a real socket (NetworkWsDialTest).
     */
    @Test
    void testAWriteThroughAPeerStoresNoVid() {
        final Network network = Machine.current().network();
        Network.Helper.connect(network, f("loop://self"));
        try {
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "/stamp/y -> [a=>1]; <loop://self/stamp/z> -> @/stamp/y; @/stamp/z.vid()", "</stamp/z>");
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "<loop://self/stamp/zz> -> [a=>5@/stamp/zy]; */stamp/zz>>a.vid()", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/stamp/zz", "[a=>5]");
        } finally {
            // reach is per level, and a peer left behind would make every later test in this VM look distributed
            network.drop(f("loop://self"));
        }
    }
}
