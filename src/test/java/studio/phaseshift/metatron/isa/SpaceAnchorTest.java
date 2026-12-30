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
 * vid, the root's and every member's ({@link Space.Helper#strip}); a read returns a copy anchored at the address it
 * read from ({@link Space.Helper#anchorPlain}); {@code *} detaches that copy and {@code @} anchors mutations to it; and
 * {@code Machine.write} resolves {@code ~} before anything else, so no relative vid is ever stored.
 * <p>
 * What the store holds is read through a DETACHED traversal: {@code *x>>a} reads the member the store keeps, with no
 * anchor of its own, so its vid is the vid stored inside. An ANCHORED traversal anchors each step at its own address
 * ({@link Space.Helper#anchorRead(Obj, Obj, Obj)}): {@code @x>>a} is {@code @x/a}.
 */
public class SpaceAnchorTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(
            value = {
                // ~ is resolved before anything else: the anchor is the absolute address (the root's ~/x is /x)
                "~/anchor/a -> 5; @~/anchor/a.vid()                                      % </anchor/a>",
                "~/anchor/b -> 5; *~/anchor/b.vid()                                      % noobj",
                // a read anchors a copy: the store keeps no vid, so a second read anchors at the absolute address again
                "~/anchor/c -> 5; @~/anchor/c; @~/anchor/c.vid()                         % </anchor/c>",
                // an @ path read leaves the store unanchored, at any depth
                "/anchor/d -> [a=>1]; @/anchor/d/a; */anchor/d>>a.vid()                  % noobj",
                "/anchor/e -> [a=>[b=>1]]; @/anchor/e/a/b; */anchor/e                    % [a=>[b=>1]]",
                "/anchor/f -> [a=>[b=>1]]; @/anchor/f/a/b; */anchor/f>>a>>b.vid()        % noobj",
                // a member's vid is not stored, but its construction still wrote it where it said it goes
                "/anchor/g -> [a=>5@/anchor/h]; */anchor/g>>a.vid()                      % noobj",
                "/anchor/i -> [a=>5@/anchor/j]; */anchor/i                               % [a=>5]",
                "/anchor/k -> [a=>5@/anchor/l]; */anchor/l                               % 5",
                // a read anchors where it read from, not where the written obj came from
                "5@/anchor/m; /anchor/n -> @/anchor/m; @/anchor/n.vid()                  % </anchor/n>",
                "5@/anchor/o; /anchor/p -> @/anchor/o; */anchor/p.vid()                  % noobj",
                // @ anchors mutations to the source, through a whole chain; * detaches
                "/anchor/q -> 5; @/anchor/q.plus(1); */anchor/q                          % 6",
                "/anchor/r -> 5; @/anchor/r.plus(1).plus(1); */anchor/r                  % 7",
                "/anchor/s -> 5; */anchor/s.plus(1); */anchor/s                          % 5",
                "/anchor/t -> [a=>1]; @/anchor/t >>= [a=>2]; */anchor/t                  % [a=>2]",
                "/anchor/u -> [a=>1]; */anchor/u >>= [a=>2]; */anchor/u                  % [a=>1]",
                // a pattern @ read anchors each match at its own address, and leaves the store unanchored
                "/anchor/v -> [a=>1,b=>2]; @/anchor/v/+.vid()                            % {</anchor/v/a>,</anchor/v/b>}",
                "/anchor/w -> [a=>1,b=>2]; @/anchor/w/+; */anchor/w>>a.vid()             % noobj",
                // the write answers the writer's own obj: the store strips a copy, never the obj it was handed
                "</anchor/wa>.ref(5@/anchor/wb).vid()                                    % </anchor/wb>",
                "/anchor/wc -> 5@/anchor/wd; @/anchor/wc.vid()                           % </anchor/wc>",
                // every poly strips its members: a list's, a relation's, a stream's (each member anchored on read)
                "/anchor/la -> [5@/anchor/lb,6]; */anchor/la>>0.vid()                    % noobj",
                "/anchor/lc -> [5@/anchor/ld,6]; */anchor/lc                             % [5,6]",
                "/anchor/ra -> (a=>5@/anchor/rb); */anchor/ra.>>.vid()                   % noobj",
                // !* detaches each answer of a pattern it reads, as * does
                "/anchor/pp/a -> 1; /anchor/pp/b -> 2; /anchor/pq -> [c=>!*</anchor/pp/+>]; @/anchor/pq/c.vid() % noobj",
                // a branch write writes each term its own copy, and a pattern write each target: none keeps a vid
                "/anchor/{ba,bb} -> [a=>5@/anchor/bc]; */anchor/bb>>a.vid()              % noobj",
                "/anchor/{bd,be} -> 5; @/anchor/be.vid()                                 % </anchor/be>",
                "/anchor/pa/a -> 1; /anchor/pa/b -> 2; /anchor/pa/+ -> 7@/anchor/pb; */anchor/pa/+ % {2}7",
                "/anchor/pc/a -> 1; /anchor/pc/b -> 2; /anchor/pc/+ -> 7@/anchor/pd; @/anchor/pc/b.vid() % </anchor/pc/b>",
                // A VARIABLE binds no vid either (Marko's console, 2026-12-05: [a=>1,b=>2]@x; @x/a + 2; *x answered
                // [a=>3@x/a,b=>2]): an anchor on it is its name, and a value bound from an anchor is no anchor to its
                // source
                "[a=>1,b=>2]@svx; @svx/a + 2; *svx                                        % [a=>3,b=>2]",
                "svb -> 5@/anchor/svb; @svb.vid()                                         % <svb>",
                "5@/anchor/svm; svn -> @/anchor/svm; @svn.plus(1); */anchor/svm           % 5",
                "5@/anchor/svo; svp -> @/anchor/svo; @svp.plus(1); *svp                   % 6",
                // AN ANCHORED WALK STAYS ANCHORED (Marko, 2026-12-05: "@x>>a is a matter of meaning. The user is saying
                // the
                // thing at x, return its a"): each step of an @ read is anchored at its own address, so @x>>a is @x/a
                // and a
                // mutation through the step writes back, at any depth, while * traversals a detached copy
                "/anchor/wk/a -> [a=>1,b=>2]; @/anchor/wk/a>>a.vid()                     % </anchor/wk/a/a>",
                "/anchor/wk/b -> [a=>1,b=>2]; @/anchor/wk/b>>a + 2; */anchor/wk/b        % [a=>3,b=>2]",
                "/anchor/wk/c -> [a=>1,b=>2]; */anchor/wk/c>>a + 2; */anchor/wk/c        % [a=>1,b=>2]",
                "/anchor/wk/d -> [a=>[b=>1]]; @/anchor/wk/d>>a>>b + 1; */anchor/wk/d     % [a=>[b=>2]]",
                "/anchor/wk/e -> [a=>[b=>1]]; @/anchor/wk/e>><a/b>.vid()                % </anchor/wk/e/a/b>",
                "/anchor/wk/f -> [a=>1,b=>2]; @/anchor/wk/f.>>.vid()                     % {</anchor/wk/f/a>,</anchor/wk/f/b>}",
                "/anchor/wk/g -> [a=>[b=>1]]; @/anchor/wk/g>>a>>b.vid().<<               % </anchor/wk/g/a>",
                "[a=>1,b=>2]@svw; @svw>>a + 2; *svw                                       % [a=>3,b=>2]",
                // a lst's slot is its index, from the end when negative: @x>>1 writes back as @x/1 does
                "/anchor/wk/h -> [1,2,3]; @/anchor/wk/h/1 + 10; */anchor/wk/h            % [1,12,3]",
                "/anchor/wk/i -> [1,2,3]; @/anchor/wk/i>>1 + 10; */anchor/wk/i           % [1,12,3]",
                "/anchor/wk/j -> [1,2,3]; @/anchor/wk/j>>(-1).vid()                      % </anchor/wk/j/2>",
                "/anchor/wk/k -> [5,6]; @/anchor/wk/k.>>.vid()                           % {</anchor/wk/k/0>,</anchor/wk/k/1>}",
                // a key that names no one address steps as it is: a pattern's match, a relation, a branch (whose write
                // would
                // be received on every term: [a=>1] became [a=>2,b=>2]), a key with a query, an ascent
                "/anchor/wk/l -> [a=>1]; @/anchor/wk/l>><+>.vid()                        % noobj",
                "/anchor/wk/m -> [a=>1]; @/anchor/wk/m>><a/>.vid()                       % noobj",
                "/anchor/wk/n -> [a=>1]; @/anchor/wk/n>><{a,b}> + 1; */anchor/wk/n       % [a=>1]",
                "/anchor/wk/o -> [a=>1]; @/anchor/wk/o>><a?k=v>.vid()                    % noobj",
                "/anchor/wk/p -> [a=>[b=>1],c=>2]; @/anchor/wk/p>>a>><../c>.vid()        % noobj",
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
                "/anchor/ua -> 2; </anchor/ua?update> -> |plus(2); */anchor/ua                % 4",
                // the answer is the slot's, anchored there as @/anchor/ub.plus(2) returns
                "/anchor/ub -> 2; </anchor/ub?update>.ref(|plus(2)).vid()                     % </anchor/ub>",
                // _ is the slot's value, bound where the update is received
                "/anchor/uc -> 2; </anchor/uc?update> -> |plus(_); */anchor/uc                % 4",
                "/anchor/ud -> 2; </anchor/ud?update> -> |plus(0); */anchor/ud                % 2",
                // count maps the slot to an int: it answers, and the slot is left as it was
                "/anchor/ue -> {42,43,44}; </anchor/ue?update> -> |count()                    % 3",
                "/anchor/uj -> 5; </anchor/uj?update> -> |count()                             % 1",
                "/anchor/uf -> {42,43,44}; </anchor/uf?update> -> |count(); */anchor/uf       % {42,43,44}",
                // >>= runs at the slot as any instruction does
                "/anchor/ug -> [a=>1,b=>2]; </anchor/ug?update> -> |update([a=>+2,b=>6]); */anchor/ug % [a=>3,b=>6]",
                // an empty slot has nothing to update
                "</anchor/uh?update> -> |plus(2); */anchor/uh                                 % noobj",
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
                "/anchor/ma -> [a=>{1,2}]; </anchor/ma?merge> -> [a=>{3}]; */anchor/ma           % [a=>{1,2,3}]",
                "/anchor/mb -> {1,2,4}; </anchor/mb?merge> -> 3; */anchor/mb                    % {1,2,4,3}",
                // an empty slot takes the value, and a value merged twice counts twice
                "</anchor/mc?merge> -> 5; */anchor/mc                                           % 5",
                "/anchor/md -> 5; </anchor/md?merge> -> 5; */anchor/md.count()                  % 2",
                // a slot inside a stored rec takes the sum, never the sum appended to what it held
                "/anchor/mg -> [a=>{1,2,4}]; </anchor/mg/a?merge> -> 3; */anchor/mg            % [a=>{1,2,4,3}]",
                // a keyed value merged at a branch merges key by key
                "/anchor/me/a -> 1; </anchor/me/?merge> -> [a=>2,b=>3]; */anchor/me              % [a=>{1,2},b=>3]",
                // a variable merges where it is bound, as a space's slot does, and keeps no second binding
                "svr -> 8; <svr?merge> -> 5; *svr                                                % {8,5}",
                "[a=>{1,2,4}]@svs; <svs/a?merge> -> 3; *svs                                      % [a=>{1,2,4,3}]",
                // the partq cut: two lanes each wrote part of vertex 536's adjacency
                "</anchor/mf/?merge> -> [536=>{542,600}]; </anchor/mf/?merge> -> [536=>{700},537=>{1}]; */anchor/mf/536.count() % 3",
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
                "/anchor/qa -> 5; </anchor/qa?replace=min> -> 3; */anchor/qa                     % 3",
                "/anchor/qb -> 5; </anchor/qb?replace=min> -> 7; */anchor/qb                     % 5",
                "/anchor/qc -> 5; </anchor/qc?replace=max> -> 7; */anchor/qc                     % 7",
                "</anchor/qd?replace=min> -> 7; */anchor/qd                                      % 7",
                "/anchor/qe -> 5; </anchor/qe?replace=min> -> 7                                  % noobj",
                // noobj is {0}: only an empty slot is written, so the first writer wins
                "</anchor/qf?replace=noobj> -> 1; </anchor/qf?replace=noobj> -> 2; */anchor/qf   % 1",
                "/anchor/qg -> 5; </anchor/qg?replace={1,}_> -> 6; */anchor/qg                  % 6",
                "</anchor/qh?replace={1,}_> -> 6; */anchor/qh                                   % noobj",
                // each key by its own condition: the answer is the keys written
                "/anchor/qi/a -> 5; /anchor/qi/b -> 5; </anchor/qi/?replace=min> -> [a=>3,b=>7]  % [a=>3]",
                "/anchor/qj/a -> 5; /anchor/qj/b -> 5; </anchor/qj/?replace=min> -> [a=>3,b=>7]; */anchor/qj % [a=>3,b=>5]",
                // a variable holds its condition where it is bound; a plain ?replace binds x, never a second x
                "svt -> 5; <svt?replace=min> -> 3; *svt                                           % 3",
                "svu -> 8; <svu?replace> -> 5; *svu                                               % 5",
                "svv -> 8; <svv?replace> -> 5; *<svv?merge>                                       % 5",
            },
            delimiter = '%')
    void testAConditionalReplaceWritesWhereItHolds(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A point coefficient condition counts the values the slot holds (Machine.Helper#replace), and a slot that holds an
     * endless stream has no count (cInt#bound): the write refuses rather than read the missing bound.
     */
    @ParameterizedTest
    @CsvSource(
            value = {
                "/anchor/qk -> {+}5; </anchor/qk?replace={1,}_> -> 6     % stream runs to infinity and does not converge",
                "/anchor/ql -> {*}5; </anchor/ql?replace={,3}_> -> 6     % stream runs to infinity and does not converge",
            },
            delimiter = '%')
    void testAConditionalReplaceRefusesAnEndlessSlot(final String code, final String refusal) {
        AbstractMetatronTest.checkCodeRefusal(LOG, code, refusal);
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
                        ObjmtronSerializer.parse("</anchor/mz?merge> -> 1").apply();
                    return null;
                })));
            for (final Future<?> one : running)
                one.get(120, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/anchor/mz.count()", String.valueOf(threads * rounds));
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
        ObjmtronSerializer.parse("/anchor/uz -> 0").apply();
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            final List<Future<?>> running = new ArrayList<>();
            for (int t = 0; t < threads; t++)
                running.add(pool.submit(() -> Machine.Helper.evalAt(machine, () -> {
                    for (int r = 0; r < rounds; r++)
                        ObjmtronSerializer.parse("</anchor/uz?update> -> |plus(1)").apply();
                    return null;
                })));
            for (final Future<?> one : running)
                one.get(120, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            Machine.current(machine);
        }
        AbstractMetatronTest.checkCodeParseApply(LOG, "*/anchor/uz", String.valueOf(threads * rounds));
    }

    /**
     * In a pushed frame, {@code ~} is the frame's location: the anchor is {@code ::anchorf::/x}, never {@code ~/x}, and
     * a writer's own {@code ~} vid is resolved with the address it is written to.
     */
    @StatefulParametrizedTest
    @StatefulCSVSource({
        "[STATE] push(~::anchorf::)",
        "~/x -> 5; @~/x.vid()                         % <::anchorf::/x>",
        "*~/x.vid()                                   % noobj",
        "@~/x; @~/x.vid()                             % <::anchorf::/x>",
        "~/k -> [q=>1]; @~/k/q.vid()                  % <::anchorf::/k/q>",
        "*~/k>>q.vid()                                % noobj",
        "@~/k>>q.vid()                                % <::anchorf::/k/q>",
        "(6@~/w).vid()                                % <::anchorf::/w>",
        "@~/w.vid()                                   % <::anchorf::/w>",
        "@~/w.plus(1); *~/w                           % 7",
        // a component's field is anchored at its absolute address too, never at the store's key below the component
        "~::net/host -> <ws://anchor.example:8555>; @~::net/host.vid()  % <::anchorf::net/host>",
        // a bag stored at one address keeps no member's vid, and carries no anchor: no member writes itself back
        // over the bag (an anchored bag's mutation is open). One statement a row: a ; chain after a bag ends in noobj
        "[STATE] ~/bag -> {5@/anchor/bagm,6}",
        "*~/bag                                       % {5,6}",
        "@~/bag.plus(1)                               % {6,7}",
        "*~/bag                                       % {5,6}",
        // a part a machine mounts keeps no vid inside it, nor does a write below the mount
        "[STATE] ~::anchormount -> [a=>5@/anchor/mm]",
        "*~::anchormount                              % [a=>5]",
        "*~::anchormount>>a.vid()                     % noobj",
        "[STATE] ~::anchormount/b -> 6@/anchor/mn",
        "*~::anchormount                              % [a=>5,b=>6]",
        "*~::anchormount>>b.vid()                     % noobj",
        // a component's field keeps no vid: the compiler's typer check, written through an anchor, last, as it switches
        // range checks off (in the frame's own compiler, which the pop drops)
        "[STATE] /anchor/flag -> false",
        "[STATE] ~::compiler/process/typer/check/inst_rng -> @/anchor/flag",
        "*~::compiler/process/typer/check/inst_rng                % false",
        "*~::compiler/process/typer/check>>inst_rng.vid()         % noobj",
        "[STATE] pop()",
        "*~.vid()                                     % <::>",
    })
    void testAFrameAnchorsItsLocation() {}

    /**
     * A STEP BELOW A Q-PROC'S ADDRESS IS NO ANCHOR (Space.Helper.anchorRead): a poly anchored at /x?analq returns its steps as
     * values, since its key below would be another address's q-proc, while an address query stays on the step's address.
     * A poly anchored at a q-proc's answer is hard to reach from mtron, so the helper is asked directly.
     */
    @Test
    void testAStepBelowAQProcAddressIsNoAnchor() {
        assertNull(
                Space.Helper.anchorRead(jnt(1), rec(uri("a"), jnt(1)).selfVID(f("/anchor/qx?analq")), uri("a"))
                        .vid(),
                "a step below a q-proc's address answers a value");
        assertEquals(
                f("/anchor/qy/a?a=3"),
                Space.Helper.anchorRead(jnt(1), rec(uri("a"), jnt(1)).selfVID(f("/anchor/qy?a=3")), uri("a"))
                        .vid(),
                "a step below an address query is anchored with the query on its address");
    }

    /**
     * A FAIL STACK KEEPS NO VID, as a space keeps none: a filed fail answers the address it was filed at, the processor
     * holds it stripped, and an {@code @} read anchors it there, so catching it removes it.
     */
    @Test
    void testAFailStackKeepsNoVidAndAnAnchorCatchesIt() {
        final Fail filed = MFail.fail("an anchor probe, filed in the machine's stack");
        assertNotNull(filed.vid(), "a filed fail answers the address it was filed at: " + filed);
        // the stack holds the fail there (a fail's equality ignores its vid), with no vid of its own
        checkEquality(LOG, filed, Machine.read(filed.vid()), true);
        assertNull(Machine.read(filed.vid()).vid(), "and the stack holds it with no vid: " + Machine.read(filed.vid()));
        // an @ read anchors it at its address, so catching it removes it
        ObjmtronSerializer.parse("@<" + filed.vid() + ">.catch(_)").apply();
        checkEquality(LOG, noobj(), Machine.read(filed.vid()), true);
    }

    /**
     * A WRITE THROUGH A PEER IS RECEIVED AS A LOCAL WRITE IS: the peer's store keeps no vid, and a read there anchors
     * the address it read. A loop peer is this machine and serializes nothing, so the far side is read back
     * here; that what crosses a wire carries no vid is stated over a real socket (NetworkWsDialTest).
     */
    @Test
    void testAWriteThroughAPeerStoresNoVid() {
        final Network network = Machine.current().network();
        Network.Helper.connect(network, f("loop://self"));
        try {
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "/anchor/y -> [a=>1]; <loop://self/anchor/z> -> @/anchor/y; @/anchor/z.vid()", "</anchor/z>");
            AbstractMetatronTest.checkCodeParseApply(
                    LOG, "<loop://self/anchor/zz> -> [a=>5@/anchor/zy]; */anchor/zz>>a.vid()", "noobj");
            AbstractMetatronTest.checkCodeParseApply(LOG, "*/anchor/zz", "[a=>5]");
        } finally {
            // reach is per level, and a peer left behind would make every later test in this VM look distributed
            network.drop(f("loop://self"));
        }
    }
}
