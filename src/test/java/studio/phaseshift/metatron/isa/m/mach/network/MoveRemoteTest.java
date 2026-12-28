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

package studio.phaseshift.metatron.isa.m.mach.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import studio.phaseshift.metatron.isa.m.type.Obj;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.math.mathInstSet.MATH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import studio.phaseshift.metatron.isa.m.mach.type.Network;

/**
 * move(uri) with an authority is a scatter: the nomadic extractor cuts the chain at the move into
 * {@code cut(<~::uri::>, tail)}, the cut ships {@code start(lhs).move(clipped).<tail>} through the peer's eval, and the
 * reply scatters.
 * The loop peer is the identity client, so a shipped program evaluates against the local machine.
 * <p>
 * WHICH HALF RESOLVES WHAT — the distinction these rows exist to assert. Only the <b>cut's target</b> is this
 * machine's to resolve, because only that is what this machine DIALS: {@code move(<//self::a::>)} ships to
 * {@code loop://self::a::}, never to the bare name, which the machine that receives the tail has never heard of. The
 * <b>tail ships verbatim</b>: it is a program, re-planned where it is received, so a nested {@code move(<//self::b::>)}
 * keeps its written form and is resolved by the receiving machine's own tables. Aligning it here would bake THIS
 * machine's denotation into a program meant to be re-homed — a peer whose {@code self} means something else (or
 * nothing) would then run a place its tables never named. The boundaries AROUND this rewrite — the crossing rule, the
 * state boundary, the refusal, and the name table that decides — are the matrix in {@link MoveBoundariesTest}.
 */
public class MoveRemoteTest extends AbstractMetatronTest {

    /**
     * {@code timeout(code, time)} and the time it takes ({@code second::n}) are {@code /m/math}'s.
     */
    @BeforeAll
    public static void importMathInstSet() {
        InstSet.importInstSet(MATH_ISA_TID);
    }

    @BeforeEach
    void connect() {
        // TWO TABLES, TWO SLOTS, ONE PLACE. A name can be written in the SCHEME slot (`self:/a` — the ISA keeps
        // import written forms) or in the AUTHORITY slot (`//self/a` — the network keeps peer names), and each table
        // resolves only the slot it owns. Both answer loop://self, so the rows below write one place three ways.
        Machine.current().instset().registerPrefix(f("self"), f("loop://self"));
        Machine.current().network().registerPrefix(f("self"), f("loop://self"));
        // A THIRD THING AGAIN IS REACH: a name is denotation, a connect is reach, and a cut can only ship to a peer
        // this machine level connected -- which is also why the rows are evaluated where this machine stands.
        Network.Helper.connect(Machine.current().network(), f("loop://self"));
    }

    @AfterEach
    void disconnect() {
        Machine.current().network().drop(f("loop://self"));
    }

    @TestData(value = {
            // THE SAME NAME DECLARED AS DATA, in the written form the access point validates: the table is ::net/prefix and
            // its rows are keyed by the marked name the accessor shows (`//self`), stored under the bare label.
            "::net/prefix -> [//self=>loop://self]",
            "push(~::a::)",
            "push(<~::..::b::>)",
            "move(<::>)",
            "push(~::c::)",
            "move(<::>)"}, oneTime = true)
    @ParameterizedTest
    @CsvSource(value = {
            "5.move(<//self::a::>).plus(1).mult(2)                                                                                  % start(5).cut?<=int(<loop://self::a::>,plus?int<=int(1).mult?int<=int(2))                                                                                  % 12",
            "5.move(<//self::a::>).mult(2).plus(1)                                                                                  % start(5).cut?<=int(<loop://self::a::>,mult?int<=int(2).plus?int<=int(1))                                                                                  % 11",
            "{1,2,3}.move(<//self::a::>).mult(2).plus(1).sum()                                                                      % start({1,2,3}).cut?<=int{3}(<loop://self::a::>,mult?int<=int(2).plus?int<=int(1).sum?int<=int{*}())                                                                      % 15",
            // THE TAIL SHIPS AS WRITTEN, nested moves and all, each instruction typed as this machine typed it
            // (Marko, 2026-12-02): `move(<//self::b::>)` keeps the name, because the machine that receives the tail is the one
            // that resolves it. Here the loop peer IS this machine, so the name
            // resolves against the same table and /b is the seeded frame -- the answer is unchanged either way.
            "{1,2,3}.move(<//self::a::>).mult(2).plus(1).sum().move(<//self::b::>).plus(7).plus(1)                                % start({1,2,3}).cut?<=int{3}(<loop://self::a::>,mult?int<=int(2).plus?int<=int(1).sum?int<=int{*}().move?int{*}<=int{?}(<//self::b::>).plus?int<=int(7).plus?int<=int(1))                                % 23",
            // ... INCLUDING ONE NESTED IN A CODE ARGUMENT, which the extractor never traversals: a branch's arguments
            // are the receiver's to re-plan too. The `loop://self::c::` beside it is written out, so this row asserts
            // that BOTH written forms survive untouched.
            "{1,2,3}.move(<//self::a::>).branch(move(<//self::b::>).mult(2),plus(7).move(<loop://self::c::>).plus(1)).plus(8).prod() % start({1,2,3}).cut?<=int{3}(<loop://self::a::>,branch(move(<//self::b::>).mult(2),plus(7).move(<loop://self::c::>).plus(1)).plus(8).prod()) % 9767520",
            // A MEMBER THAT IS ONE CUT ANSWERS THE PEER'S RESULT: the rewriter descends into a branch's members, so
            // move(<//self::b::>).mult(2).plus(1) becomes the lone inst cut(<loop://self::b::>,mult(2).plus(1)), and the branch
            // applies it as an inst. The cut answered its shipping code, unrun, and the branch handed that code on as a value.
            "1.branch(move(<//self::b::>).mult(2).plus(1),plus(7))                                                                 % start(1).branch(cut(<loop://self::b::>,mult(2).plus(1)),plus(7))                                                                 % {3,8}",
            // A KEY IS SUGAR FOR ITS LANE (Law.nomadic, stage 3; Marko, 2026-11-24: "whole lane at p straight to cut"): a
            // keyed branch compiles to the cuts its keys name, each lane whole at its place, the keys gone, and every lane
            // handed the whole lhs (a key's ?split, the deal it once stated, is retired: a deal is a partition's)
            "5.branch(<//self::a::> => plus(1),<//self::b::> => mult(2))                                                                    % start(5).branch(cut(<loop://self::a::>,plus(1)),cut(<loop://self::b::>,mult(2)))                                                % {6,10}",
            // THE CUT'S TARGET IS THE SENDER'S TO RESOLVE -- the one thing that IS aligned: `self:/a` (the ISA slot)
            // and `//self/a` (the network slot) are two written forms of one place, and both ship as loop://self/a. That
            // place is the peer's data /a (rulings 6 and 10), and a cut is received in a machine, so the sender refuses it
            // before anything ships: a machine is written with its labels, //self::a::, which the ISA slot writes as no
            // machine yet (§8)
            "5.move(<self:/a>).plus(1).mult(2)                                                                                        % start(5).cut?<=int(<loop://self/a>,plus?int<=int(1).mult?int<=int(2))                                                                                        % <ERROR>",
            // ... AND THE SAME TARGET FROM THE OTHER SLOT: the authority written form resolves through the network's
            // table (`self:` through the ISA's), so `//self/a` ends at the very same cut.
            "5.move(<//self/a>).plus(1).mult(2)                                                                                        % start(5).cut?<=int(<loop://self/a>,plus?int<=int(1).mult?int<=int(2))                                                                                        % <ERROR>",
            // ... AND A LOCAL MOVE IS A CUT TOO (Law.nomadic, Marko 2026-11-24): code is never compiled past a machine
            // change, so the tail is the cut's, compiled by the machine the move is received in. Every row starts at the root
            // (checkCodeRewrite re-stands the caller's machine before each evaluation, so no earlier row can leave the
            // thread somewhere else), and up from the root pops past it (ruling 18): the move compiles to its cut, which
            // the root refuses
            "5.move(<~::..>).plus(1)                                                                                                     % start(5).cut?<=int(<~::..>,plus?int<=int(1))                                                                                               % <ERROR>",
            // A BARE MOVE IS A MOVE UP, and the extractor runs before every other rule: the tail is as written
            "5.move().plus(1)                                                                                                         % start(5).cut?<=int(<~::..>,plus?int<=int(1))                                                                                               % <ERROR>",
            "5.move(<~::a::>).plus(0)                                                                                                      % start(5).cut?<=int(<~::a::>,plus?int<=int(0))                                                                                                % 5",
            // THE CUT GATHERS ITS STREAM (dom A{*}), and a tail of one instruction maps over all of it
            "{1,2,3}.move(<~::..>).plus(1)                                                                                               % start({1,2,3}).cut?<=int{3}(<~::..>,plus?int<=int(1))                                                                                         % <ERROR>",
            "{1,2,3}.move(<::>).plus(1)                                                                                                  % start({1,2,3}).cut?<=int{3}(<::>,plus?int<=int(1))                                                                                            % {2,3,4}",
            // THE TAIL IS COMPILED BY THE MACHINE THAT RECEIVES IT: only /b's network calls loop://self `//only`, so
            // the move inside the tail reaches the peer only because /b compiled it (the root would ship to a name it
            // never declared). A tail of one instruction too: /b compiles move(<//only::c::>) into the cut that reaches
            // the peer, where run as it was written, a move instruction cannot leave this server
            "5.move(<~::b::>).move(<//only::c::>).plus(1)                                                                                     % start(5).cut?<=int(<~::b::>,move(<//only::c::>).plus?int<=int(1))                                                                               % 6",
            "5.move(<~::b::>).move(<//only::c::>)                                                                                             % start(5).cut?<=int(<~::b::>,move(<//only::c::>))                                                                                       % 5",
            // ... AND AFTER A STEP THAT DECLARES ITS RANGE: plus(1) states int, and a move's range is still no declared
            // range (Law.nomadic), so the move after it is left for /b to compile, where //only is a name. The cut keeps
            // #{*}, as it does after any step that answers per obj
            "5.plus(1).move(<~::b::>).move(<//only::c::>).plus(1)                                                                             % start(5).plus(1).cut(<~::b::>,move(<//only::c::>).plus?int<=int(1))                                                                         % 7",
            // BACK() ENDS THE CUT (Marko, 2026-12-04: "back() would stop the cut()"): what follows it is cut to the machine the
            // move was made in, the root here, and a move closed where it is made goes nowhere, so the pair is dropped
            "5.move(<~::a::>).plus(1).back().plus(2)                                                                                       % start(5).cut?<=int(<~::a::>,plus?int<=int(1)).cut(<::>,plus(2))                                                                     % 8",
            "5.move(<~::a::>).back().plus(1)                                                                                               % start(5).plus(1)                                                                                                                % 6",
            // a chain that ends at a back() is received where the move was made
            "5.move(<~::a::>).plus(1).back()                                                                                               % start(5).cut?<=int(<~::a::>,plus?int<=int(1)).cut(<~>,move(<::>))                                                                 % 6",
            // a cut written after a move that stays a move is not the one the extractor gave it: what follows is cut again
            "5.move{2}(<~::..>).cut(<~>,plus(1)).plus(2)                                                                                 % start(5).move{2}(<~::..>).cut(<~>,cut?<=int{*}(<~>,plus(1)).plus(2))                                                              % <ERROR>",
            "5.move{2}(<::>).cut(<~>,plus(1)).plus(2)                                                                                    % start(5).move{2}(<::>).cut(<~>,cut?<=int{*}(<~>,plus(1)).plus(2))                                                                 % {2}8",
            // a route moves hop by hop: the first hop is the cut, and the rest is a move its receiver resolves
            // Both authorities of a computed route belong to the same destination expression.
            "5.move(<//self//${_}>).plus(1) % start(5).cut(<//self//${_}>,plus?int<=int(1)) % <ERROR>",
            "5.move(<//self::a:://self::b::>).plus(1)                                                                                       % start(5).cut?<=int(<loop://self::a::>,move(<//self::b::>).plus?int<=int(1))                                                          % 6",
    }, delimiter = '%')
    void testMoveRewrite(final String code, final String expected, final String expectedResult) {
        // REACH IS PER MACHINE, and every frame the shipped program STANDS IN needs the connect: the first move drops
        // the tail in /a, and the tail's own move then ships from THERE -- /a never inherits the root's peer (that
        // is what `push` refuses), and a branch may address the sibling frames, so each of them declares the peer a
        // receiving machine's own frames would have. connect is ensure-peered, so the declaration is idempotent, and
        // evalAt puts the thread back before the row runs.
        for (final String frame : List.of("::a::", "::b::", "::c::"))
            Machine.Helper.evalAt(f(frame), () -> Network.Helper.connect(Machine.current().network(), f("loop://self")));
        // A NAME ONLY /b DECLARED: a prefix row is received in its own level's table, so the root has no //only
        Machine.Helper.evalAt(f("::b::"), () -> Machine.current().network().registerPrefix(f("only"), f("loop://self")));
        checkCodeRewrite(LOG, code, expected, expectedResult, false);
    }

    /**
     * BACK() CLOSES THE NEAREST OPEN MOVE (Marko, 2026-12-04), so the pairs nest like
     * parentheses and the chain snakes through the machines with no nested scope. Every machine answers its own
     * {@code ~/who}, so the string each row builds is the trail it traversed: a star ({@code move(1)…back()…move(2)…back()}
     * is 1, home, 2, home) and a path ({@code move(1).move(2).back().move(3).back().back()} is 1, 2, 1, 3, 1, home),
     * through this server's tree, through a host, and through both. The statements after a back() run at home, so they
     * read home's stack ({@code x} below), where without it the rest of the whole chain moved and read nothing. A back()
     * with no open move is refused where it runs. Each row: the expression % its answer.
     */
    @TestData(value = {
            "~/who -> 'h'",
            "push(~::p::)",
            "~/who -> 'p'",
            "move(<::>)",
            "push(~::s::)",
            "~/who -> 's'",
            "move(<::>)",
            "push(~::r::)",
            "~/who -> 'r'",
            "move(<::>)"}, oneTime = true)
    @ParameterizedTest
    @CsvSource(value = {
            "'>'.move(<::p::>).plus(*~/who).plus(*~/who)                                                                                         % '>pp'",
            "'>'.move(<::p::>).plus(*~/who).back().plus(*~/who)                                                                                  % '>ph'",
            "'>'.move(<::p::>).plus(*~/who).back().plus(*~/who).move(<::s::>).plus(*~/who).back().plus(*~/who)                                      % '>phsh'",
            "'>'.move(<::p::>).plus(*~/who).move(<::s::>).plus(*~/who).back().plus(*~/who).move(<::r::>).plus(*~/who).back().plus(*~/who).back().plus(*~/who) % '>psprph'",
            "'>'.move(<//self::p::>).plus(*~/who).back().plus(*~/who).move(<//self::s::>).plus(*~/who).back().plus(*~/who)                          % '>phsh'",
            "'>'.move(<//self::p::>).plus(*~/who).move(<::s::>).plus(*~/who).back().plus(*~/who).back().plus(*~/who)                                % '>psph'",
            "'>'.move(<::p::>).plus(*~/who).move(<//self::s::>).plus(*~/who).back().plus(*~/who).back().plus(*~/who)                                % '>psph'",
            // A ROUTE MOVES HOP BY HOP (Marko, 2026-12-04), as a route is read: move(<//0::a:://1::b::>) is move(<//0::a::>).move(<//1::b::>),
            // each hop resolved where it is taken, and each a move a back() closes
            "'>'.move(<//self::p:://self::s::>).plus(*~/who)                                                                                        % '>s'",
            "'>'.move(<//self::p:://self::s::>).plus(*~/who).back().plus(*~/who).back().plus(*~/who)                                                % '>sph'",
            "'>'.move(<//self//self::s::>).plus(*~/who)                                                                                          % '>s'",
            "'>'.move(<//self::p:://self::s:://self::r::>).plus(*~/who).back().back().plus(*~/who)                                                     % '>rp'",
            "'>'.move(<::p::>).plus(*~/who).move(<//self::s:://self::r::>).plus(*~/who).back().back().plus(*~/who).back().plus(*~/who)                 % '>prph'",
            // a back() closes the nearest open timeout or move (Marko, 2026-12-19): a move and its back() inside a timed
            // tail, and a timed tail inside a move
            "'>'.timeout(second::5.0).move(<::p::>).plus(*~/who).back().plus(*~/who).back().plus(*~/who)                                          % '>phh'",
            "'>'.move(<::p::>).timeout(second::5.0).plus(*~/who).back().plus(*~/who).back().plus(*~/who)                                          % '>pph'",
            "1.branch(move(<//self::p:://self::s::>).plus(1),plus(2))                                                                               % {2,3}",
            // a branch member is a chain of its own: its back() returns to the machine the member started in
            "'>'.move(<::p::>).plus(*~/who).branch(plus(*~/who),move(<::s::>).plus(*~/who).back().plus(*~/who)).plus(*~/who)                        % {'>ppp','>pspp'}",
            // the statements after a back() run at home, and read home's stack and space
            "7.to(x).move(<::p::>).plus(1).back().plus(*x)                                                                                       % 15",
            "7.to(x).move(<::p::>).plus(1).back(); 2.plus(*x)                                                                                    % 9",
            "7.to(x).move(<//self::p::>).plus(1).back(); 2.plus(*x)                                                                              % 9",
            "7.to(x).move(<::p::>).plus(1); 2.plus(*x)                                                                                           % 2",
            "'>'.move(<::p::>).back(); *~/who                                                                                                    % 'h'",
            "'>'.move(<::p::>); *~/who                                                                                                           % 'p'",
            "{1,2,3}.move(<//self::p::>).plus(1).back().sum()                                                                                    % 9",
            // a fold after an in-tree back() and an empty stream into it answer as their twins without the moves
            "{1,2,3}.move(<::p::>).plus(1).back().sum()                                                                                          % 9",
            "5.move(<::p::>).is(gt(9)).back().count()                                                                                            % 0",
            // a move closed where it is made goes nowhere, but its point is the value's and is kept: {3}5 counts 3
            "5.move{3}(<::p::>).back().count()                                                                                                   % 3",
            "5.move{0}(<::p::>).back().count()                                                                                                   % 0",
            // explain() after a back() is still the return home: it explains the whole chain, cuts included, and runs
            // nothing, where the returned cut would have run the stretch and explained only what follows the back()
            "5.move(<::p::>).plus(1).back().plus(2).explain()>>format.has('cut').count()                                                         % 1",
            // explain() before the back() already returned home, so that back() closes no move
            "5.move(<::p::>).plus(1).explain().back()                                                                                            % <ERROR>",
            // a back() with no open move is refused where it runs
            "5.back()                                                                                                                         % <ERROR>",
            "5.move(<::p::>).back().back()                                                                                                       % <ERROR>",
    }, delimiter = '%', quoteCharacter = '"')
    void testBackClosesTheNearestMove(final String mtron, final String answer) {
        for (final String frame : List.of("::p::", "::s::", "::r::"))
            Machine.Helper.evalAt(f(frame), () -> Network.Helper.connect(Machine.current().network(), f("loop://self")));
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A CUT DISTRIBUTES OVER THE SUM ITS PLACE WRITES (Marko, 2026-12-10): {@code cut(<//{0,1}>, tail)} is
     * {@code cut(<//0>, tail) + cut(<//1>, tail)}, so a move to a sum of places is a lane at each term, the lanes run at
     * once, each handed the whole lhs and answering from its own machine ({@code ~/who}), through a peer or in this
     * server's tree, and a keyed branch's sum key is the same lanes. The thread follows none of them: what follows the
     * move's back() runs at home, while a statement with no back() before it is every lane's, as the rest of the code is
     * a move's. Two names for one place sum to it counted twice, and a lane that fails is held in its place. Each row:
     * the expression % its answer.
     */
    @TestData(value = {
            "~/who -> 'h'",
            "push(~::p::)",
            "~/who -> 'p'",
            "move(<::>)",
            "push(~::s::)",
            "~/who -> 's'",
            "move(<::>)",
            "push(~::r::)",
            "~/who -> 'r'",
            "move(<::>)"}, oneTime = true)
    @ParameterizedTest
    @CsvSource(value = {
            "'>'.move(<//self::{p,s}::>).plus(*~/who)                     % {'>p','>s'}",
            "'>'.move(<::{p,s}::>).plus(*~/who)                           % {'>p','>s'}",
            "'>'.cut(<loop://self::{p,s}::>,plus(*~/who))                 % {'>p','>s'}",
            "'>'.cut(<::{p,s,r}::>,plus(*~/who))                          % {'>p','>s','>r'}",
            "{1,2,3}.move(<//self::{p,s}::>).sum()                        % {2}6",
            "{1,2,3}.move(<::{p,s}::>).sum()                              % {2}6",
            "'>'.move(<//self::{p,s}::>)                                   % {2}'>'",
            "'>'.timeout(move(<//self::{p,s}::>).plus(*~/who),second::5.0) % {'>p','>s'}",
            "'>'.branch(<//self::{p,s}::> => plus(*~/who))                 % {'>p','>s'}",
            // the thread stands in one machine, never in a sum of them
            "'>'.move(<//self::{p,s}::>).plus(*~/who).back().plus(*~/who) % {'>ph','>sh'}",
            "'>'.move(<::{p,s}::>).plus(*~/who).back().plus(*~/who)       % {'>ph','>sh'}",
            "'>'.move(<::{p,s}::>).back(); *~/who                          % 'h'",
            "'>'.move(<::{p,s}::>); *~/who                                 % {'p','s'}",
            // a cut written after a move to a sum is that lane's tail, never the move's own
            "'>'.move(<::{p,s}::>).cut(<~>,plus(*~/who))                   % {'>p','>s'}",
            // a term of point zero is neither run nor shipped: p writes nothing
            "'>'.cut(<::{{0}p,s}::>,to(~/seen)); *<::p::/seen>            % noobj",
            "'>'.cut(<::{{0}p,s}::>,to(~/seen)); *<::s::/seen>            % '>'",
            // //0 and //1 both name loop://self, so the sum is that place counted twice
            "'>'.move(<//{0,1}::p::>).plus(*~/who)                         % {2}'>p'",
            "'>'.move(<//{self,nobody}::p::>).plus(*~/who)                 % <ERROR>",
    }, delimiter = '%', quoteCharacter = '"')
    void testACutDistributesOverASumOfPlaces(final String mtron, final String answer) {
        this.connectFramesAndRun(mtron, answer);
    }

    /**
     * {@code //local} IS THE CURRENT AUTHORITY (ruling 22, Marko 2026-12-10: "treat it like ~"): bare, it is this host
     * and the machine the code stands in, so after a move to p it is p; {@code //local/who} is {@code ~/who}, and a
     * machine part is this host's own. Code through the loop peer never leaves this host, a written cut and a keyed
     * branch read it as a move does, and a sum holds it beside a peer. Each row: the expression % its answer.
     */
    @TestData(value = {
            "~/who -> 'h'",
            "push(~::p::)",
            "~/who -> 'p'",
            "move(<::>)",
            "push(~::s::)",
            "~/who -> 's'",
            "move(<::>)",
            "push(~::r::)",
            "~/who -> 'r'",
            "move(<::>)"}, oneTime = true)
    @ParameterizedTest
    @CsvSource(value = {
            "'>'.move(<//local::p::>).plus(*~/who)                        % '>p'",
            "'>'.move(<//local>).plus(*~/who)                             % '>h'",
            "'>'.move(<::p::>).move(<//local>).plus(*~/who)               % '>p'",
            "'>'.move(<::p::>).plus(*//local/who)                         % '>p'",
            "'>'.move(<//local::p::>).move(<//local::s::>).plus(*~/who)   % '>s'",
            "'>'.move(<//local::p::>).plus(*~/who).back().plus(*~/who)    % '>ph'",
            "'>'.move(<//self::p::>).plus(*//local/who)                   % '>p'",
            "'>'.cut(<//local::s::>,plus(*~/who))                          % '>s'",
            "'>'.move(<::p::>).cut(<//local>,plus(*~/who))                 % '>p'",
            "'>'.branch(<//local> => plus(*~/who))                         % '>h'",
            "'>'.move(<//{local,self}::p::>).plus(*~/who)                 % {2}'>p'",
            "'>'.move(<//{local,self}::{p,s}::>).plus(*~/who)             % {{2}'>p',{2}'>s'}",
            "'>'.move(<//local/who>).plus(1)                               % <ERROR>",
    }, delimiter = '%', quoteCharacter = '"')
    void testLocalIsTheCurrentAuthority(final String mtron, final String answer) {
        this.connectFramesAndRun(mtron, answer);
    }

    private void connectFramesAndRun(final String mtron, final String answer) {
        for (final String frame : List.of("::p::", "::s::", "::r::"))
            Machine.Helper.evalAt(f(frame), () -> Network.Helper.connect(Machine.current().network(), f("loop://self")));
        Machine.current().network().registerPrefix(f("0"), f("loop://self"));
        Machine.current().network().registerPrefix(f("1"), f("loop://self"));
        try {
            checkCodeParseApply(LOG, mtron.trim(), answer.trim());
        } finally {
            Machine.current().network().unregisterPrefix(f("0"));
            Machine.current().network().unregisterPrefix(f("1"));
            for (final String frame : List.of("::p::", "::s::", "::r::"))
                Machine.Helper.evalAt(f(frame), () -> Machine.current().network().drop(f("loop://self")));
        }
    }

    /**
     * A LANE THAT FAILS IS HELD IN ITS PLACE: a sum's lanes merge as a branch's do, so the lane no peer answers fails
     * beside the one that answers, and the cut does not fail whole.
     */
    @Test
    void testALaneThatFailsIsHeldInItsPlace() {
        final List<Obj> answers = Machine.evaluate("5.move(<//{self,nobody}>).plus(1)").stream().toList();
        // the answering lane, and the failing lane held in its place beside it
        checkEquality(LOG, jnt(6), objs(answers.stream().filter(answer -> !answer.isFail()).toList()), true);
        checkEquality(LOG, jnt(1), jnt(answers.stream().filter(Obj::isFail).count()), true);
    }

    /**
     * THE CUT'S DOM IS THE STREAM THAT FLOWS INTO THE MOVE (Marko, 2026-11-25: "the rng of the previous inst should be
     * the dom of the next"). The extractor mints the cut, so it states that dom where a chain with its own seed hands
     * the move its whole stream at once: the seed's int for one int and int{4} for four, a fold's one int, times the
     * fold's point and the move's. Anywhere else the count is not known, so the cut keeps its {*} and still gathers: after
     * an instruction that answers per obj, after a fold that runs a range of times, in a branch member compiled without
     * its lhs, where the stream may hold nothing (an empty fold, a ;'s empty seed, a point of zero), and where its count
     * is known only as a range (a move{2,3}, a count{2,3}(), whose split never ended). Each of those rows has its twin
     * without the move, which answers the same. A cut's tail is code, any count of it, none included. A cut written with
     * no tail has the ABSENT tail, noobj, the zero, and answers nothing without shipping anything (Marko, 2026-11-25);
     * a move that ends a chain compiles to a cut with the EMPTY tail, the unit, which answers its lhs. Each row: the
     * expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "1.move(<//self>).plus(2).explain()>>format.has('cut +int::T ').count()                                % 1",
            "{1,2,3,4}.move(<//self>).plus(2).explain()>>format.has('cut +int[{]4[}]::T ').count()                 % 1",
            "1.move(<//self>).plus(2).explain()>>per_inst>>1>>c_dom                                               % 1",
            "{1,2,3,4}.move(<//self>).plus(2).explain()>>per_inst>>1>>c_dom                                       % 4",
            "{1,2,3,4}.count().move(<//self>).plus(2).explain()>>format.has('cut +int::T ').count()                % 1",
            "5.move{3}(<//self>).count().explain()>>format.has('cut +int[{]3[}]::T ').count()                      % 1",
            "{1,2,3,4}.plus(1).move(<//self>).count().explain()>>format.has('cut +int[{][*][}]::T ').count()        % 1",
            "{1,2,3,4}.move(<//self>).count()                                                                     % 4",
            "{1,2,3,4}.plus(1).move(<//self>).count()                                                             % 4",
            "{1,2,3,4}.plus(1).count()                                                                            % 4",
            "5.move{3}(<//self>).count()                                                                          % 3",
            "{1,2,3,4}.count().move(<//self>).plus(2)                                                             % 6",
            // the tail is code, never one obj, so a tail of one instruction with a point binds against the stated dom
            "5.move(<//self>).plus{2}(1)                                                                          % {2}6",
            // a fold's own point is copies of what flows on, so the cut takes them all
            "{1,2,3,4}.count{2}().move(<//self>).count()                                                          % 2",
            "{1,2,3,4}.count{2}().move(<//self>).count().explain()>>format.has('cut +int[{]2[}]::T ').count()     % 1",
            "{1,2,3,4}.count{2}().count()                                                                         % 2",
            // a fold run a range of times, a stream that may hold nothing, a ;'s empty seed, a point of zero and a member
            // with no seed of its own: the cut keeps {*}, and each row answers as its twin without the move does
            "{1,2,3}.{1,2}count().move(<//self>).count()                                                          % 2",
            "{1,2,3}.{1,2}count().count()                                                                         % 2",
            "{1,2,3}.is(gt(5)).sup().move(<//self>).count()                                                       % 0",
            "{1,2,3}.is(gt(5)).sup().count()                                                                      % 0",
            "{1,2,3}.is(gt(5)).inf().move(<//self>).count()                                                       % 0",
            "{1,2,3}.is(gt(5)).inf().count()                                                                      % 0",
            "{1,2,3}.is(gt(5)).mean().move(<//self>).count()                                                      % 0",
            "{1,2,3}.is(gt(5)).mean().count()                                                                     % 0",
            "5; move(<//self>).count()                                                                            % 0",
            "5; count()                                                                                           % 0",
            "5.move{0}(<//self>).count()                                                                          % 0",
            "{0}5.count()                                                                                         % 0",
            // a range count keeps {*} (each explain row fails fast where a stated range would never end its split)
            "5.move{2,3}(<//self>).count().explain()>>format.has('cut +[^ ]+[{][*][}]::T ').count()               % 1",
            "{2,3}5.move(<//self>).count().explain()>>format.has('cut +[^ ]+[{][*][}]::T ').count()               % 1",
            "{1,2,3,4}.count{2,3}().move(<//self>).count().explain()>>format.has('cut +[^ ]+[{][*][}]::T ').count() % 1",
            "5.move{2,3}(<//self>).count()                                                                        % 3",
            "{2,3}5.move(<//self>).count()                                                                        % 3",
            "{2,3}5.count()                                                                                       % 3",
            "{1,2,3,4}.count{2,3}().move(<//self>).count()                                                        % 3",
            "{1,2,3,4}.count{2,3}().count()                                                                       % 3",
            "2.5.branch(sum().move(<//self>).plus(1.0))                                                           % 3.5",
            "2.5.branch(sum().plus(1.0))                                                                          % 3.5",
            // a tail of one instruction may run any number of times, none included. The absent tail answers nothing
            // and ships nothing: to a place no peer is connected at, the same cut with a tail fails
            "5.move(<//self>).{?}plus(1)                                                                          % {5,6}",
            "5.cut(<loop://self>)                                                                                 % noobj",
            "5.cut(<loop://unconnected>)                                                                             % noobj",
            "5.cut(<loop://unconnected>,plus(1))                                                                     % <ERROR>",
    }, delimiter = '%')
    void testTheCutsDomIsTheStreamThatFlowsIn(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A destination computed from the input has the same routing and return semantics as its literal written form.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.move(<//self>)                     % 5",
            "1.move(<//${_}>).plus(2)             % 3",
            "1.move{2}(<//${_}>).count()          % 2",
            "1.{2}move(<//${_}>).plus(2)          % 3",
            "1.timeout(move(<//${_}>).plus(2),second::5.0) % 3",
            "1.branch(move(<//${_}>).plus(1),plus(2)) % {2,3}",
            "1..<//${_}>.move(_).map(17)          % 17",
            "1.move(<//${_}>)                     % 1",
            "1.move(<//${_}>).cut(<~>,plus(3))   % 4",
            "1.move(<//${_}>).plus(2).back().mult(3) % 9",
            "1.move(<//${_}//self>).plus(2)      % 3",
            "2.move(<//${_}>).plus(2)             % <ERROR>",
            "5.move(_).plus(1)                    % <ERROR>",
    }, delimiter = '%')
    void testRuntimeMove(final String program, final String expected) {
        Machine.current().network().registerPrefix(f("1"), f("loop://self"));
        try {
            checkCodeParseApply(LOG, program, expected);
        } finally {
            Machine.current().network().unregisterPrefix(f("1"));
        }
    }

    @ParameterizedTest
    @CsvSource(value = {
            "fail             % destination lookup failed",
            "<//${_}>         % move destination must evaluate to one concrete uri",
            "{<//a>,<//b>}    % move destination must evaluate to one concrete uri",
    }, delimiter = '%')
    void testInvalidDestination(final String result, final String message) {
        final Obj value = "fail".equals(result) ? fail("destination lookup failed") : ObjmtronSerializer.parse(result);
        final Obj expression = instLambda((lhs, inst) -> value);
        final Obj answer = instB(CUT_INST_TID, lst(expression, ObjmtronSerializer.parse("plus(1)"))).apply(jnt(1));
        assertTrue(answer.isFail() && answer.toString().contains(message), answer::toString);
    }

    /**
     * A ROUTE IS READ AND WRITTEN HOP BY HOP (Marko, 2026-11-28: one access point for one hop and many): the machine each
     * authority names is handed the rest of the route ({@code localize()}) and reads or writes it through its own access point,
     * so {@code //self//self/tmp/route/a} takes two trips through the loop peer, and a three-hop route three, arrival
     * where a local write is received.
     */
    @Test
    void testARouteIsReadAndWrittenHopByHop() {
        checkCodeParseApply(LOG, "//self//self/tmp/route/a -> 5", "5");
        checkCodeParseApply(LOG, "*/tmp/route/a", "5");
        checkCodeParseApply(LOG, "*//self//self/tmp/route/a", "5");
        checkCodeParseApply(LOG, "*//self//self//self/tmp/route/a", "5");
    }

    /**
     * PURE_FROM READS AN ADDRESS THAT NAMES ITS MACHINE (Marko, 2026-11-28): a scheme and a host, here through the loop
     * peer as from() reads it, and the same on every machine. A //name, a rooted path and a relative one each name a
     * part of the machine that runs the read, so it refuses them, and a machine no peer serves is no read of nothing:
     * it fails, where an answer of noobj would pass for an empty address. Each row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.to(</tmp/pure/a>).map(pure_from(<loop://self/tmp/pure/a>))    % 5",
            "pure_from(<ws://localhost:1/tmp/pure/a>)                        % <ERROR>",
            "pure_from(<//self/tmp/pure/a>)                                  % <ERROR>",
            "pure_from(</tmp/pure/a>)                                        % <ERROR>",
            "pure_from(<a>)                                                  % <ERROR>",
    }, delimiter = '%')
    void testAPureReadNamesItsMachine(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A BAG IS WRITTEN WHOLE THROUGH A PEER (Marko, 2026-11-30): the loop peer's to() runs the write here by the barrier
     * call a bag is written by (Network.Helper.to), so every name is received at the address, as a local write stores them,
     * where a plain to() kept only the last. A plain to() over a stream still writes one obj at a time.
     */
    @Test
    void testABagIsWrittenWholeThroughAPeer() {
        checkCodeParseApply(LOG, "//self/tmp/bags/a -> {lop,vadas,josh}", "{lop,vadas,josh}");
        checkCodeParseApply(LOG, "*/tmp/bags/a", "{lop,vadas,josh}");
        checkCodeParseApply(LOG, "{lop,ripple}.to?uri{*}<=uri{*}(<//self/tmp/bags/b>)", "{lop,ripple}");
        checkCodeParseApply(LOG, "*/tmp/bags/b", "{lop,ripple}");
    }

    /**
     * A HOST MOVE'S POINT IS THE VALUE'S: the value passes through a move unchanged, so the point rides on the lhs the
     * cut ships, and a fold in the tail counts it; a span on a host is idempotent, the target being absolute. Each
     * row: the expression % its answer.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "5.move{3}(<//self>).plus(1)  % {3}6",
            "5.move{3}(<//self>).count()  % 3",
            "5.{2}move(<//self>).plus(1)  % 6",
    }, delimiter = '%')
    void testAHostMoveCarriesItsPoint(final String mtron, final String answer) {
        checkCodeParseApply(LOG, mtron.trim(), answer.trim());
    }

    /**
     * A CHAIN RESOLVED BEFORE IT IS COMPILED IS CUT ALL THE SAME (the console resolved a line first): the extractor
     * matches the move by its base path, and the resolved tid's range and domain do not hide it.
     */
    @Test
    void testAResolvedChainStillShips() {
        final Code resolved = ObjmtronSerializer.parse("5.move(<//self>).plus(1).mult(2)").asCode().resolve(noobj()).asCode();
        checkEquality(LOG, jnt(12), Machine.evaluate(resolved), true);
    }
}
