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

package studio.phaseshift.metatron.isa.m.type;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.impl.MType;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.Tokens.ALL_STAR;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;

/**
 * {@link FiberedRec}: a call about a fiber's value answers the bundle with that fiber moved (the LIFT), a call that
 * changes a fiber's type answers its results (the PROJECTION), and a call about the bundle itself is the bundle's
 * alone. A type can't be overwritten, so every world first writes {@code noobj} at the names it declares.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class FiberedRecTest extends AbstractMetatronTest {

    /**
     * THE LIFT KEEPS THE BUNDLE (Marko, 2026-11-09). {@code person[age]} exposes the int at {@code age}, so
     * {@code plus(1)} is about that int, and the answer is the person with its age moved — not the {@code 30} the
     * fiber computed:
     * <pre>
     * person[age]::[name=>'marko',age=>29].plus(1)   =>   person[age]::[name=>'marko',age=>30]
     * </pre>
     * The bundle survives the call, so a chain keeps lifting; navigating to the fiber ({@code >>age}) is how a call
     * comes down. Every fiber the call is about runs it — the parallel fibers — and the answer is still one bundle,
     * with a field that is no fiber ({@code tag}, {@code currency}, {@code device}) carried as it was, and the
     * bundle's own multiplicity kept ({@code {2}person}).
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "pair -> noobj",
            "pair -> rec[a,b]::T[?[a=>int::T,b=>int::T,tag=>str::T]]@pair",
            "money -> noobj",
            "money -> rec[amount]::T[?[amount=>real::T,currency=>str::T]]@money",
            "reading -> noobj",
            "reading -> rec[value]::T[?[value=>real::T,device=>str::T]]@reading",
            "marko -> person[age]::[name=>'marko',age=>29]@marko",
            "tick -> |inst?<=int(){ plus(1) }",
    })
    @CsvSource(value = {
            "person[age]::[name=>'marko',age=>29].plus(1)                            % person[age]::[name=>'marko',age=>30]",
            "person[age]::[name=>'marko',age=>29].plus(1).type()                     % rec[age]::T[?[name=>str::T,age=>int::T]]@person[age]",
            "person[age]::[name=>'marko',age=>29] + 1                                % person[age]::[name=>'marko',age=>30]",
            "person[age]::[name=>'marko',age=>29].plus(1).plus(1)                    % person[age]::[name=>'marko',age=>31]",
            "{2}person[age]::[name=>'marko',age=>29].plus(1)                         % {2}person[age]::[name=>'marko',age=>30]",
            "*marko.plus(1)                                                          % person[age]::[name=>'marko',age=>30]",
            // an instruction declared on the fiber's type lifts like a built-in one
            "*marko.tick()                                                           % person[age]::[name=>'marko',age=>30]",
            "*marko.plus(1)>>age                                                     % 30",
            "*marko.plus(1).type()                                                   % rec[age]::T[?[name=>str::T,age=>int::T]]@person[age]",
            // the parallel fibers: both ints move, in one bundle, and tag (a field, not a fiber) stays
            "pair[a,b]::[a=>1,b=>2,tag=>'x'].plus(10)                            % pair[a,b]::[a=>11,b=>12,tag=>'x']",
            "pair[a,b]::[a=>8,b=>4,tag=>'x'].div(2)                              % pair[a,b]::[a=>4,b=>2,tag=>'x']",
            // the fields that are no fiber ride along: a currency is never stripped, a reading keeps its device
            "money[amount]::[amount=>9.99,currency=>'USD'].mult(2.0)                   % money[amount]::[amount=>19.98,currency=>'USD']",
            "reading[value]::[value=>21.5,device=>'thermo-7'].mult(1.8).plus(32.0)    % reading[value]::[value=>70.7,device=>'thermo-7']",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheLiftKeepsTheBundle(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE PARALLEL FIBERS EACH TAKE THEIR OWN OVERLOAD. A call that is not about the bundle itself is resolved by every
     * fiber against the object it holds, so fibers of different types each run the overload of their own type:
     * {@code bump} adds 1 at the int {@code hits} and {@code '!'} at the str {@code label}, in one call. That holds for a
     * bundle read at run time ({@code *tg}) and for a literal, whose call is resolved when the code compiles — there the
     * call compiles to its lift, never to the one overload the bundle's type happened to bind. When one fiber's type
     * changes, the call projects to every fiber's result ({@code shout}: the int stays an int, the str becomes a bool).
     * Three fibers lift as two do.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "tagged -> noobj",
            "tagged -> rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged",
            "tg -> tagged[hits,label]::[hits=>1,label=>'hi']@tg",
            "bump?dom=int -> |inst?<=int(){ plus(1) }",
            "bump?dom=str -> |inst?<=str(){ plus('!') }",
            "shout?dom=int -> |inst?<=int(){ plus(1) }",
            "shout?dom=str -> |inst?<=str(){ true }",
            "trio -> noobj",
            "trio -> rec[a,b,c]::T[?[a=>int::T,b=>int::T,c=>int::T]]@trio",
    })
    @CsvSource(value = {
            "*tg.bump()                                              % tagged[hits,label]::[hits=>2,label=>'hi!']",
            "tagged[hits,label]::[hits=>1,label=>'hi'].bump()           % tagged[hits,label]::[hits=>2,label=>'hi!']",
            "tagged[hits,label]::[hits=>1,label=>'hi'].bump().type()    % rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged[hits,label]",
            "*tg.bump().bump()                                       % tagged[hits,label]::[hits=>3,label=>'hi!!']",
            "tagged[hits,label]::[hits=>1,label=>'hi'].bump().bump()    % tagged[hits,label]::[hits=>3,label=>'hi!!']",
            "*tg.shout()                                             % {2,true}",
            "tagged[hits,label]::[hits=>1,label=>'hi'].shout()          % {2,true}",
            "trio[a,b,c]::[a=>1,b=>2,c=>3].plus(1)             % trio[a,b,c]::[a=>2,b=>3,c=>4]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheParallelFibersEachTakeTheirOwnOverload(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * {@code @} WRITES BACK, {@code *} DOES NOT. A lift keeps the address its bundle was read with, and a result that
     * carries an address is written back to it — so a call on {@code @marko} is a state transition (two hits take the
     * {@code hp} from 100 to 54), while the same call on the copy {@code *marko} is a value and the stored marko is
     * untouched. A projection answers its results and writes nothing back: after {@code hurt(23).gt(50)} the stored
     * {@code hp} is the hurt's 77. Fibers moved by one call are written back together ({@code @px.plus(10)}). A keyed
     * update writes back the same way: {@code @marko >>= [hp=>minus(23)]} stores the moved bundle once, while on the
     * copy it is a value.
     */
    @Training.SkipTraining(reason = "each row is an evaluation followed by a separate read of the stored marko, not one expression->value pair")
    @ParameterizedTest
    @TestData(value = {
            "human -> noobj",
            "human -> rec[hp]::T[?[name=>str::T,age=>int::T,hp=>int::T]]@human",
            "marko -> human[hp]::[name=>'marko',age=>29,hp=>100]@marko",
            "|inst?int<=int(int::T){ minus(*0) }@hurt",
            "pair -> noobj",
            "pair -> rec[a,b]::T[?[a=>int::T,b=>int::T,tag=>str::T]]@pair",
            "px -> pair[a,b]::[a=>1,b=>2,tag=>'x']@px",
    })
    @CsvSource(value = {
            // evaluate                     % read back      % stored
            "@marko.hurt(23)                % *marko>>hp     % 77",
            "@marko.hurt(23).hurt(23)       % *marko>>hp     % 54",
            "*marko.hurt(23)                % *marko>>hp     % 100",
            "@marko.hurt(23).gt(50)         % *marko>>hp     % 77",
            "@px.plus(10)                   % *px            % pair[a,b]::[a=>11,b=>12,tag=>'x']",
            "@marko >>= [hp=>minus(23)]     % *marko>>hp     % 77",
            "*marko >>= [hp=>minus(23)]     % *marko>>hp     % 100",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAnAnchoredLiftWritesBack(final String evaluate, final String fetch, final String stored) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, evaluate, fetch, stored);
    }

    /**
     * THE BUNDLE TAKES ITS OWN INSTRUCTIONS. A call about the bundle itself — a typer, a generic domain, the rec
     * form, or the bundle's own name — runs on the bundle alone, and its fibers are not asked. What the bundle reads
     * is flat (Marko, 2026-12-15): a key asked of it is asked of its fibers, so the squad's name and its lead's both
     * answer, and a rank only the lead carries is the squad's. Naming the fiber's type ({@code ?<=ninja}) reaches into
     * it. {@code plus} is both: a rec argument merges into the bundle (the rec form is the bundle's), an int argument
     * lifts onto the int fiber.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "squad -> noobj",
            "squad -> rec[lead]::T[?[lead=>rec::T,name=>str::T]]@squad",
            "kai -> squad[lead]::[name=>'alpha',lead=>ninja::[name=>'kai',rank=>3]]@kai",
            "muster -> |inst?<=squad(){ 'mustered' }",
    })
    @CsvSource(value = {
            "*kai.type()                                                     % rec[lead]::T[?[lead=>rec::T,name=>str::T]]@squad[lead]",
            "*kai.muster()                                                   % 'mustered'",
            "*kai>>name                                                      % {'alpha','kai'}",
            "*kai>>rank                                                      % 3",
            "*kai>>lead>>rank                                                % 3",
            "*kai>>?<=ninja(rank)                                            % 3",
            "person[age]::[name=>'marko',age=>29].plus([city=>'santafe'])   % person[age]::[name=>'marko',age=>29,city=>'santafe']",
            "person[age]::[name=>'marko',age=>29].plus(1)                    % person[age]::[name=>'marko',age=>30]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheBundleTakesItsOwnInstructions(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE LIFT IS ONE LEVEL DEEP. A fiber resolves the call against the object it holds, so a bundle at a fiber is
     * applied to as itself and never lifted again: {@code troop[unit,size]} moves its {@code size} on a
     * {@code plus(1)}, while the int at its person's {@code age} — two fibers down — stays. One {@code >>} makes the
     * person the bundle, and its age lifts.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "troop -> noobj",
            "troop -> rec[unit,size]::T[?[unit=>rec::T,size=>int::T]]@troop",
            "nest -> troop[unit,size]::[unit=>person[age]::[name=>'marko',age=>29],size=>4]@nest",
    })
    @CsvSource(value = {
            "*nest.plus(1)          % troop[unit,size]::[unit=>person[age]::[name=>'marko',age=>29],size=>5]",
            "*nest>>unit.plus(1)    % person[age]::[name=>'marko',age=>30]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheLiftIsOneLevelDeep(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A CALL THAT CHANGES A FIBER'S TYPE IS A PROJECTION (Marko, 2026-11-09): it answers the instruction's results,
     * not the rec::T. {@code gt(18)} turns the int at {@code age} into a bool, so it answers {@code true} — and a
     * {@code money} compared is a bool, not a money; {@code rank} turns the ninja at {@code lead} into an int, so it
     * answers {@code 11}. ONE fiber that changes type is enough. A filter changes a count, never a type (Marko,
     * 2026-12-15), so it lifts as a conjunction: {@code large} keeps both ints of {@code [a=>8,b=>9]} (the pair comes
     * back) and drops the {@code 4} of {@code [a=>8,b=>4]}, which leaves no pair. A fail at a fiber is not the
     * identity: it propagates — {@code div(0)} has no int answer, and a str {@code power} breaks {@code rank}'s range —
     * or a call that broke on a fiber would read as a success.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "ninja -> noobj",
            "ninja -> rec::T@ninja",
            "squad -> noobj",
            "squad -> rec[lead]::T[?[lead=>rec::T,name=>str::T]]@squad",
            "pair -> noobj",
            "pair -> rec[a,b]::T[?[a=>int::T,b=>int::T,tag=>str::T]]@pair",
            "money -> noobj",
            "money -> rec[amount]::T[?[amount=>real::T,currency=>str::T]]@money",
            "rank -> |inst?rng=int&dom=ninja(){ >>power }",
            "|inst?int{?}<=int(){ is(gt(5)) }@large",
    })
    @CsvSource(value = {
            "person[age]::[name=>'marko',age=>29].gt(18)                                       % true",
            "money[amount]::[amount=>9.99,currency=>'USD'].gt(5.0)                               % true",
            "squad[lead]::[name=>'alpha',lead=>ninja::[name=>'kai',power=>11]].rank()         % 11",
            "pair[a,b]::[a=>8,b=>9,tag=>'x'].large()                                       % pair[a,b]::[a=>8,b=>9,tag=>'x']",
            "pair[a,b]::[a=>8,b=>4,tag=>'x'].large()                                       % noobj",
            "person[age]::[name=>'marko',age=>29].div(0)                                       % <ERROR>",
            "squad[lead]::[name=>'alpha',lead=>ninja::[name=>'kai',power=>'feeble']].rank()   % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testATypeChangingCallIsAProjection(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A KEYED UPDATE KEEPS THE BUNDLE. {@code >>=} applies a rec of instructions key by key — the instruction at
     * {@code a} runs on the field at {@code a} — and keeps every field it does not name. So two fibers of one type can
     * take different instructions ({@code a=>plus(1)}, {@code b=>mult(2)}), which a single call's lift cannot, and a
     * field that is no fiber ({@code tag}) is in reach too: {@code >>=} is the rec form, which the bundle owns. The
     * answer is re-typed with the bundle's own type ({@code Poly.Helper.updateRecursion}), so it must still be the
     * bundle: a bool at {@code age}, a deleted fiber, or a {@code _} key that also sends {@code plus(10)} to the str at
     * {@code tag} fails the bundle's type. The rule recs act on the bundle as a monoid: the empty rule is the identity,
     * two updates are one update with both rules, rules on different keys commute and rules on one key do not; a
     * literal is a constant, so it is idempotent and a later literal at the same key wins.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "pair -> noobj",
            "pair -> rec[a,b]::T[?[a=>int::T,b=>int::T,tag=>str::T]]@pair",
            "marko -> person[age]::[name=>'marko',age=>29]@marko",
    })
    @CsvSource(value = {
            "person[age]::[name=>'marko',age=>29] >>= [age=>plus(1)]                  % person[age]::[name=>'marko',age=>30]",
            "person[age]::[name=>'marko',age=>29].update([age=>plus(1)]).type()       % rec[age]::T[?[name=>str::T,age=>int::T]]@person[age]",
            "*marko >>= [age=>+1]                                                     % person[age]::[name=>'marko',age=>30]",
            // two fibers of one type, two instructions; and a field that is no fiber
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>plus(1),b=>mult(2)]          % pair[a,b]::[a=>2,b=>4,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [tag=>plus('!')]                 % pair[a,b]::[a=>1,b=>2,tag=>'x!']",
            // the monoid: the identity, a key the bundle lacks, two updates as one, commuting and non-commuting rules
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [=>]                             % pair[a,b]::[a=>1,b=>2,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [c=>3]                           % pair[a,b]::[a=>1,b=>2,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>plus(1)] >>= [b=>mult(2)]    % pair[a,b]::[a=>2,b=>4,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [b=>mult(2)] >>= [a=>plus(1)]    % pair[a,b]::[a=>2,b=>4,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>plus(1)] >>= [a=>mult(2)]    % pair[a,b]::[a=>4,b=>2,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>mult(2)] >>= [a=>plus(1)]    % pair[a,b]::[a=>3,b=>2,tag=>'x']",
            // a literal is a constant: idempotent, and the later one wins
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>5] >>= [a=>5]                % pair[a,b]::[a=>5,b=>2,tag=>'x']",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [a=>5] >>= [a=>7]                % pair[a,b]::[a=>7,b=>2,tag=>'x']",
            // the answer must still be the bundle
            "person[age]::[name=>'marko',age=>29] >>= [age=>gt(18)]                   % <ERROR>",
            "person[age]::[name=>'marko',age=>29] >>= [age=>none]                     % <ERROR>",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] >>= [_=>plus(10)]                    % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAKeyedUpdateKeepsTheBundle(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A KEYED SELECT ANSWERS A PLAIN REC. {@code ==} applies a rec of instructions key by key, as {@code >>=} does,
     * but keeps only the keys both sides name and types its answer with the PATTERN's type
     * ({@code Poly.Helper.selectRecRecursion}), so the answer is a plain rec even when every field is named: a select
     * projects where an update lifts. {@code _} keeps a value as it is, and no key in common answers {@code noobj}.
     * Every expectation here is a plain rec, which the check compares by equality (a bracketed expectation, as in
     * {@code person[age]::[…]}, is checked with {@code test()} and would also accept a plain rec of its structure).
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "pair -> noobj",
            "pair -> rec[a,b]::T[?[a=>int::T,b=>int::T,tag=>str::T]]@pair",
    })
    @CsvSource(value = {
            "person[age]::[name=>'marko',age=>29] == [age=>plus(1)]                        % [age=>30]",
            "person[age]::[name=>'marko',age=>29] == [name=>_,age=>plus(1)]                % [name=>'marko',age=>30]",
            "person[age]::[name=>'marko',age=>29].select([name=>_,age=>plus(1)]).type()    % rec::T",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] == [a=>plus(1),b=>mult(2)]                % [a=>2,b=>4]",
            "pair[a,b]::[a=>1,b=>2,tag=>'x'] == [_=>_]                                 % [a=>1,b=>2,tag=>'x']",
            "person[age]::[name=>'marko',age=>29] == [=>]                                  % noobj",
            "person[age]::[name=>'marko',age=>29] == [city=>'santafe']                     % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAKeyedSelectAnswersAPlainRec(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE LIFT IS A MONOID ACTION. A bundle is the product of its fibers, and the lift lets an instruction on a fiber's
     * type act on the product, so it keeps composition and identity: two lifted calls are the lift of their composite
     * ({@code maul} is {@code hurt(2).hurt(3)} on a ninja), a span powers the lift as it powers the instruction, and an
     * instruction that answers its own ninja leaves the bundle as it is. Each law is paired with the value one of its
     * sides answers, so a law cannot hold by both sides failing alike.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja<=ninja(){ hurt(2).hurt(3) }@maul",
            "|inst?ninja<=ninja(){ id() }@same",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
    })
    @CsvSource(value = {
            "*kai.hurt(2).hurt(3).eq(*kai.maul())                 % true",
            "*kai.maul()>>role>>hp                                 % 95",
            "*kai.{3}hurt(2).eq(*kai.hurt(2).hurt(2).hurt(2))      % true",
            "*kai.{3}hurt(2)>>role>>hp                             % 94",
            "*kai.same().eq(*kai)                                  % true",
            "*kai.same()>>role>>hp                                 % 100",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheLiftIsAMonoidAction(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * LIFTS ON DISJOINT FIBERS COMMUTE. {@code hurt} is about the ninja at {@code role} and {@code graze} about the
     * horse at {@code mount}, so neither reaches what the other moves, and the two orders answer one bundle: the
     * fibers are independent factors of the product.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?horse<=horse(){ >>= [stamina=> + 1] }@graze",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
    })
    @CsvSource(value = {
            "*kai.hurt(2).graze().eq(*kai.graze().hurt(2))    % true",
            "*kai.hurt(2).graze()>>role>>hp                   % 98",
            "*kai.hurt(2).graze()>>mount>>stamina             % 6",
    }, delimiter = '%', quoteCharacter = '~')
    public void testLiftsOnDisjointFibersCommute(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * LIFTING COMMUTES WITH PROJECTING. Navigating to a fiber after a lifted call reads what the call computed there,
     * so lifting and then projecting equals projecting and then calling: {@code >>role} is equivariant. This is the law
     * that lets a chain ending in a projection skip rebuilding the bundle.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?horse<=horse(){ >>= [stamina=> + 1] }@graze",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
    })
    @CsvSource(value = {
            "*kai.hurt(2)>>role.eq(*kai>>role.hurt(2))      % true",
            "*kai.graze()>>mount.eq(*kai>>mount.graze())    % true",
            "*kai>>role.hurt(2)>>hp                         % 98",
    }, delimiter = '%', quoteCharacter = '~')
    public void testLiftingCommutesWithProjecting(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE PARALLEL FIBERS MOVE IN LOCKSTEP. A call about two fibers of one type moves both in one step, the diagonal
     * action, and a span runs the lockstep as many times: three steps of {@code hurt(2)} on both ninjas are one
     * {@code hurt(6)} on both.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "duo -> noobj",
            "duo -> rec[a,b]::T@duo",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team",
    })
    @CsvSource(value = {
            "*team.hurt(2)                          % duo[a,b]::[a=>ninja::[hp=>98,weapon=>uzi],b=>ninja::[hp=>48,weapon=>sai]]",
            "*team.{3}hurt(2).eq(*team.hurt(6))     % true",
            "*team.{3}hurt(2)>>b>>hp                % 44",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheParallelFibersMoveInLockstep(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A LIFT DISTRIBUTES OVER A STREAM. A lifted call takes one bundle at a time, so a stream of bundles answers the
     * stream of their lifts: {@code start(*kai,*marko).hurt(2)} is {@code start(*kai.hurt(2),*marko.hurt(2))}, whether
     * the bundles share a type or not, and a plain ninja in the same stream takes the call itself. Each bundle comes back
     * a bundle, so its own name still reads.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T@duo",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
            "marko -> human[role,mount]::[name=>'marko',age=>29,role=>ninja::[hp=>90,weapon=>sai],mount=>horse::[stamina=>3]]@marko",
            "team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team",
    })
    @CsvSource(value = {
            "start(*kai,*marko).hurt(2)>>role>>hp                        % {98,88}",
            "start(*kai,*marko).hurt(2)>>name                            % {'kai','marko'}",
            "start(*kai,*team).hurt(2)>>role>>hp                         % 98",
            "start(*kai,*team).hurt(2)>>a>>hp                            % 98",
            "start(*kai,*team).hurt(2)>>b>>hp                            % 48",
            "start(*kai,ninja::[hp=>10,weapon=>uzi]).hurt(2)>>role>>hp   % 98",
            // the human answers hp through its role, the ninja its own
            "start(*kai,ninja::[hp=>10,weapon=>uzi]).hurt(2)>>hp         % {98,8}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testALiftDistributesOverAStream(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A COUNT IS NO TYPE (Marko, 2026-12-15). A call that changes only how many a fiber holds does not project by
     * itself: the bundle takes its fibers' answers one combination at a time. The filter {@code slay} is a conjunction,
     * so a duo whose ninjas both pass comes back and one with a fallen ninja leaves no duo. {@code spar} answers each
     * ninja twice, unhurt and hurt, so kai becomes two bundles and the duo two times two, each a's answer beside each
     * b's. The call's point copies the whole bundle, and a span is traversed on the call, each run a lift of its own, so a
     * run's ninjas stay together on a read bundle and on a literal one, a negative run is the call's converse, and a
     * run after a projection takes the call itself on what the projection answered.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T@duo",
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay",
            "|inst?ninja{*}<=ninja(){ {0,1}hurt(10) }@spar",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
            "team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team",
    })
    @CsvSource(value = {
            // a lifted filter is a conjunction: both ninjas pass, one falls, both fall
            "*team.hurt(-20).slay()                          % duo[a,b]::[a=>ninja::[hp=>120,weapon=>uzi],b=>ninja::[hp=>70,weapon=>sai]]",
            "*team.slay()                                    % noobj",
            "*team.hurt(45).slay()                           % noobj",
            // a fiber that answers several makes a bundle for each, every a's answer beside every b's
            "*kai.spar()>>role>>hp                           % {100,90}",
            "*kai.spar()>>name                               % {2}'kai'",
            "*team.spar().count()                            % 4",
            "*team.spar().is(>>a>>hp.eq(90))>>b>>hp          % {50,40}",
            // the point copies the bundle: three duos, each hurt once
            "*team.hurt{3}(2).count()                        % 3",
            "*team.hurt{3}(2)                                % {3}duo[a,b]::[a=>ninja::[hp=>98,weapon=>uzi],b=>ninja::[hp=>48,weapon=>sai]]",
            // a span is traversed on the call, each run a lift: a run's ninjas stay together
            "*team.{0,2}hurt(2).count()                      % 3",
            "*team.{0,2}hurt(2).is(>>a>>hp.eq(98))>>b>>hp    % 48",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].{0,2}hurt(2).is(>>a>>hp.eq(96))>>b>>hp % 46",
            // a negative run is the call's converse, built from the call's own arguments
            "person[age]::[name=>'marko',age=>29].{-1}plus(1)        % person[age]::[name=>'marko',age=>28]",
            // a run after a projection takes the call on what the projection answered
            "*team.{2}hurt?ninja<=(2)                        % {ninja::[hp=>96,weapon=>uzi],ninja::[hp=>46,weapon=>sai]}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testACountIsNoType(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * SEVERAL BUNDLES WRITE NOTHING BACK. An anchored lift that answers one bundle writes it back at the bundle's
     * address ({@code @kai.hurt(2)}), but a call that answers several ({@code spar} makes two kais) has no one bundle to
     * store, so the stored kai stays as it was.
     */
    @Training.SkipTraining(reason = "each row is an evaluation followed by a separate read of the stored kai, not one expression->value pair")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{*}<=ninja(){ {0,1}hurt(10) }@spar",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
    })
    @CsvSource(value = {
            // evaluate        % read back         % stored
            "@kai.spar()       % *kai>>role>>hp    % 100",
            "@kai.hurt(2)      % *kai>>role>>hp    % 98",
    }, delimiter = '%', quoteCharacter = '~')
    public void testSeveralBundlesWriteNothingBack(final String evaluate, final String fetch, final String stored) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, evaluate, fetch, stored);
    }

    /**
     * A FIBER THAT HOLDS COPIES IS FOLDED WHOLE. A pattern fiber reads equal values bulked, {@code trail::[2.0,2.0]} at
     * {@code geo/+} being {@code {2}2.0}, and a reducer lifted onto it takes the value as the fiber holds it, every copy
     * folded, as it would at the fiber itself.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "trail -> noobj",
            "trail -> lst::T[?[real::T,real::T]]@trail",
            "hiker -> noobj",
            "hiker -> rec[geo/+]::T[?[name=>str::T,geo=>trail::T]]@hiker",
    })
    @CsvSource(value = {
            "hiker[geo/+]::[name=>'marko',geo=>trail::[2.0,2.0]].sum?<=real{*}()   % 4.0",
            "hiker[geo/+]::[name=>'marko',geo=>trail::[2.0,3.5]].sum?<=real{*}()   % 5.5",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAFiberThatHoldsCopiesIsFoldedWhole(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A RANGE THE CALLER WRITES DECIDES (Marko, 2026-12-15). With no range written, a call lifts unless a fiber changes
     * type. A written range overrides that: the bundle's type ({@code ?human<=}, {@code ?duo<=}) lifts, and any other
     * ({@code ?ninja<=}) projects to the fibers' answers, which must be of that range, so {@code hurt?int<=} (a ninja is
     * no int) and {@code shout?int<=} (its str fiber answers a bool) fail. A lift writes back what its fibers held, so
     * asking for the bundle when a fiber changes type ({@code shout?tagged<=}) fails too.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T@duo",
            "tagged -> noobj",
            "tagged -> rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged",
            "shout?dom=int -> |inst?<=int(){ plus(1) }",
            "shout?dom=str -> |inst?<=str(){ true }",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "kai -> human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]]@kai",
            "team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team",
            "jin -> human[role,mount]::[name=>'jin',age=>25,role=>ninja::[hp=>90,weapon=>sai],mount=>horse::[stamina=>4]]@jin",
    })
    @CsvSource(value = {
            "*kai.hurt(2)>>role>>hp                                    % 98",
            "*kai.hurt?human<=(2)>>role>>hp                            % 98",
            "*kai.hurt?ninja<=(2)                                      % ninja::[hp=>98,weapon=>uzi]",
            "*team.hurt?duo<=(2)>>b>>hp                                % 48",
            "*team.hurt?ninja<=(2)                                     % {ninja::[hp=>98,weapon=>uzi],ninja::[hp=>48,weapon=>sai]}",
            "*kai.hurt?int<=(2)                                        % <ERROR>",
            "tagged[hits,label]::[hits=>1,label=>'hi'].shout?int<=()      % <ERROR>",
            "tagged[hits,label]::[hits=>1,label=>'hi'].shout?tagged<=()   % <ERROR>",
            // over a stream of bundles, a written range decides member by member
            "start(*kai,*jin).hurt(2)>>name                            % {'kai','jin'}",
            "start(*kai,*jin).hurt?ninja<=(2)>>hp                      % {98,88}",
            "start(*kai,*jin).hurt?ninja<=(2)>>name                    % noobj",
            // along a chain, a written range decides at the step that writes it
            "*team.hurt(2).hurt?ninja<=(2)                             % {ninja::[hp=>96,weapon=>uzi],ninja::[hp=>46,weapon=>sai]}",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].hurt(2).hurt?ninja<=(2)   % {ninja::[hp=>96,weapon=>uzi],ninja::[hp=>46,weapon=>sai]}",
            // ... and types the step after it, so the argument of that step binds by the range written, never by a guess
            "*kai.hurt?human<=(2).is(test(rec::T))>>role>>hp           % 98",
            "*kai.hurt?human<=(2).is(test(int::T))>>role>>hp           % noobj",
            // ... in a run of it as written too, so the step after the run meets the run's count, not noobj's zero
            "*kai.{2}hurt?human<=(2).is(test(rec::T))>>role>>hp        % 96",
            "*kai.{2}hurt?human<=(2).is(test(int::T))>>role>>hp        % noobj",
            "*kai.{0,2}hurt?human<=(2).is(test(rec::T))>>role>>hp      % {100,98,96}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAWrittenRangeDecides(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A FIBER'S KEYS ARE THE BUNDLE'S (Marko, 2026-12-15: "every KEY asked of the rec is a KEY asked of registered
     * fibers. And there is no need to shadow as we can return streams"). A key asked of a bundle is asked at its own
     * level and below each fiber's path, {@code >>obj} reading {@code >>{obj,fiber/obj}}, the answers summed, and a
     * trailing / answers with the path that yielded each. An update runs each rule where its key lives, at every level
     * that holds it, and adds a key none holds at the bundle's own. The converse needs nothing new: its traversals already
     * answer {@code c=>fiber}. A slot the value does not fiber ({@code box[,]}) is not asked. The bundle's type is judged
     * on its own fields: a person whose ninja carries a name too is still a person, and answers both names.
     * <p>
     * ONE LEVEL (Marko, 2026-12-15: "we are asking for the fibers of x, not the fibers of x's fibers"): a fiber that is
     * itself a bundle answers its own fields, so the {@code a} in its fiber2 is not the outer bundle's. Depth is
     * written: fiber2 is one of the fiber's own keys, so {@code fiber2/a} reaches it, and {@code >>fiber} makes the
     * inner bundle the one asked. An update reaches the same places a read does, and a path rule is the nested rule it
     * writes, so {@code fiber/a} asks the inner bundle as {@code >>fiber>>a} does.
     * <p>
     * Every key is asked, an int too, and a pattern reads each level's matches. A fiber holding a bag answers with
     * each rec in it, and each takes the update of the keys it holds. A fiber the bundle never writes back, a pattern's
     * matches ({@code trail[stops/+]}) or a namespace's ({@code loc[geo:location]}), is read as the lift reads it and
     * takes no write, so a key only it holds is added to the bundle's own fields. An address into a stored bundle
     * ({@code *bx/obj}) reads as {@code >>} does.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "box -> noobj",
            "box -> rec[fiber]::T@box",
            "ninja -> noobj",
            "ninja -> rec::T[?[name=>str::T,hp=>int::T]]@ninja",
            "person -> noobj",
            "person -> rec[role]::T[?[name=>str::T,role=>ninja::T]]@person",
            "nest -> noobj",
            "nest -> rec[fiber2]::T@nest",
            "trail -> noobj",
            "trail -> rec[stops/+]::T@trail",
            "loc -> noobj",
            "loc -> rec[geo:location]::T@loc",
            "opt -> noobj",
            "opt -> rec[{?}role]::T@opt",
            "pairbox -> noobj",
            "pairbox -> rec[a,b]::T@pairbox",
            "rider -> noobj",
            "rider -> rec[role,mount]::T@rider",
            "hurt -> noobj",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "bx -> box::[obj=>32,fiber=>[obj=>22]]@bx",
    })
    @CsvSource(value = {
            "box::[obj=>32,fiber=>[obj=>22]]>>obj                      % {32,22}",
            "*bx>>obj                                                  % {32,22}",
            "start(*bx)>>obj                                           % {32,22}",
            "box::[obj=>32,fiber=>[c=>22]]>>c                          % 22",
            "box::[obj=>32,fiber=>[obj=>22]]>>fiber                    % [obj=>22]",
            // a branch uri answers the path that yielded each value
            "box::[obj=>32,fiber=>[obj=>22]]>>obj/                     % {obj=>32,fiber/obj=>22}",
            "box::[a=>b,fiber=>[c=>d]]>>c/                             % fiber/c=>d",
            "box[,]::[obj=>32,fiber=>[obj=>22]]>>obj                   % 32",
            "box::[a=>b,fiber=>[c=>d]]<<d                              % [c=>fiber]",
            "box::[obj=>32,fiber=>[obj=>22]] >>= [obj=>plus(1)]        % box::[obj=>33,fiber=>[obj=>23]]",
            "box::[obj=>32,fiber=>[c=>22]] >>= [c=>plus(1)]            % box::[obj=>32,fiber=>[c=>23]]",
            "box::[obj=>32,fiber=>[c=>22]] >>= [c=>7]                  % box::[obj=>32,fiber=>[c=>7]]",
            "box::[obj=>32,fiber=>[c=>22]] >>= [d=>7]                  % box::[obj=>32,fiber=>[c=>22],d=>7]",
            "box[,]::[obj=>32,fiber=>[obj=>22]] >>= [obj=>plus(1)]     % box[,]::[obj=>33,fiber=>[obj=>22]]",
            "person::[name=>'marko',role=>ninja::[name=>'dark',hp=>9]]>>name   % {'marko','dark'}",
            "person::[name=>'marko',role=>ninja::[name=>'dark',hp=>9]]>>hp     % 9",
            // a path key is written where it is read, a plain rec's too
            "[obj=>32,fiber=>[obj=>22]] >>= [fiber/obj=>plus(1)]       % [obj=>32,fiber=>[obj=>23]]",
            // one level: the fiber's fiber2 is the fiber's, and depth is written
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>a                          % {1,2}",
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>{a,fiber2/a}               % {1,2,3}",
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>fiber>>a                   % {2,3}",
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>a/                         % {a=>1,fiber/a=>2}",
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]] >>= [a=>plus(10)]           % box::[a=>11,fiber=>nest::[a=>12,fiber2=>[a=>3]]]",
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]] >>= [fiber2/a=>plus(10)]    % box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>13]]]",
            // a path rule is the nested rule it writes: through a fiber the fiber is asked, as >> asks it; a bag at the
            // path is replaced, not appended to, and a first key that holds no poly keeps its value
            "box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]] >>= [fiber/a=>plus(10)]     % box::[a=>1,fiber=>nest::[a=>12,fiber2=>[a=>13]]]",
            "[x=>box::[obj=>32,fiber=>[obj=>22]]] >>= [x/obj=>plus(1)]                  % [x=>box::[obj=>33,fiber=>[obj=>23]]]",
            "[q=>[tz=>{1,2}]] >>= [q/tz=>3]                                             % [q=>[tz=>3]]",
            "[a=>5] >>= [a/b=>6]                                                        % [a=>5,a/b=>6]",
            // every key is asked, an int too, and a pattern reads each level's matches
            "box::[0=>a,fiber=>[0=>b]]>>0                                               % {a,b}",
            "box::[obj=>32,fiber=>[obj=>22]]>><+>                                       % {32,[obj=>22],22}",
            "box::[obj=>32,fiber=>[obj=>22]]>><+/>                                      % {obj=>32,fiber=>[obj=>22],obj=>22}",
            // an address into a stored bundle reads as >> does
            "*bx/obj                                                                    % {32,22}",
            // a fiber that holds a bag: each rec in it answers, and takes the update of the keys it holds
            "box::[obj=>32,fiber=>{[obj=>1,n=>1],[obj=>2,n=>2]}]>>obj                   % {32,1,2}",
            "box::[obj=>32,fiber=>{[obj=>1,n=>1],[obj=>2,n=>2]}] >>= [obj=>plus(1)]     % box::[obj=>33,fiber=>{[obj=>2,n=>1],[obj=>3,n=>2]}]",
            // a pattern's matches and a namespace's fiber are read, and take no write: a key only they hold is added
            "trail::[stops=>[[obj=>1],[obj=>2]]]>>obj                                    % {1,2}",
            "trail::[stops=>[[obj=>1],[obj=>2]]]>>obj/                                   % obj=>{1,2}",
            "trail::[stops=>[[obj=>1],[obj=>2]]] >>= [obj=>9]                            % trail::[stops=>[[obj=>1],[obj=>2]],obj=>9]",
            "loc::[name=>'k',geo:location=>[lat=>1,lng=>2]]>>lat                         % 1",
            "loc::[name=>'k',geo:location=>[lat=>1,lng=>2]] >>= [lat=>9]                 % loc::[name=>'k',geo:location=>[lat=>1,lng=>2],lat=>9]",
            // an absent optional fiber is not asked
            "opt::[name=>'x']>>name                                                     % 'x'",
            "opt::[name=>'x'] >>= [name=>'y']                                           % opt::[name=>'y']",
            // a fiber named at coefficient one is the bundle's own field: a sibling fiber's key does not stand in for it
            "pairbox::[a=>[b=>1]]                                                       % <ERROR>",
            // the lift reads a fiber's value at the bundle's own level: the role the mount holds is no second role
            "rider::[role=>ninja::[name=>'a',hp=>10],mount=>[role=>ninja::[name=>'b',hp=>20]]].hurt(1)   % rider::[role=>ninja::[name=>'a',hp=>9],mount=>[role=>ninja::[name=>'b',hp=>20]]]",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAFibersKeysAreTheBundles(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A WRITE INTO A STORED BUNDLE GOES WHERE ITS KEY LIVES, one level, as a read reads: {@code bx/obj} writes the
     * bundle's obj and its fiber's, a key no level holds is the bundle's own, and a fiber's fiber is not written.
     */
    @Training.SkipTraining(reason = "each row is a write followed by a separate read of the stored bundle, not one expression->value pair")
    @ParameterizedTest
    @TestData(value = {
            "box -> noobj",
            "box -> rec[fiber]::T@box",
            "nest -> noobj",
            "nest -> rec[fiber2]::T@nest",
            "opt -> noobj",
            "opt -> rec[{?}role]::T@opt",
            "bx -> box::[obj=>32,fiber=>[obj=>22]]@bx",
            "cp -> *bx",
            "nx -> box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]@nx",
            "bm -> box::[obj=>32,fiber=>{[obj=>1,n=>1],[obj=>2,n=>2]}]@bm",
            "ox -> opt::[name=>'x']@ox",
            "node -> noobj",
            "node -> rec[next{+}]::T@node",
            "nd -> node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]@nd",
            "nb -> node::[val=>1,next=>{node::[val=>2],node::[val=>3,next=>node::[val=>4]]}]@nb",
            "trip -> noobj",
            "trip -> rec[stops/0]::T@trip",
            "tp -> trip::[name=>'t',stops=>[[x=>1],[x=>2]]]@tp",
            "kit -> noobj",
            "kit -> rec[gear]::T@kit",
            "wielder -> noobj",
            "wielder -> rec[role/weapon]::T@wielder",
            "wd -> wielder::[role=>kit::[hp=>1,gear=>[weapon=>[dmg=>5]]]]@wd",
    })
    @CsvSource(value = {
            // write            % read back         % stored
            "nd/val -> 9        % *nd               % node::[val=>9,next=>node::[val=>9,next=>node::[val=>9]]]",
            // a span traversals into a bag a node holds, member by member
            "nb/val -> 9        % *nb               % node::[val=>9,next=>{node::[val=>9],node::[val=>9,next=>node::[val=>9]]}]",
            // a path slot steps into a lst at its index
            "tp/x -> 9          % *tp               % trip::[name=>'t',stops=>[[x=>9],[x=>2]]]",
            // a path slot steps at each rec's own level: the kit's weapon is its gear's, two levels down, so the
            // wielder takes the key itself
            "wd/dmg -> 9        % *wd               % wielder::[role=>kit::[hp=>1,gear=>[weapon=>[dmg=>5]]],dmg=>9]",
            "bx/obj -> 99       % *bx               % box::[obj=>99,fiber=>[obj=>99]]",
            "bx/c -> 7          % *bx               % box::[obj=>32,fiber=>[obj=>22],c=>7]",
            "nx/a -> 9          % *nx               % box::[a=>9,fiber=>nest::[a=>9,fiber2=>[a=>3]]]",
            "bm/obj -> 9        % *bm               % box::[obj=>9,fiber=>{[obj=>9,n=>1],[obj=>9,n=>2]}]",
            "ox/name -> 'y'     % *ox               % opt::[name=>'y']",
            // a copy of the bundle keeps its fiber: the write makes new values, it changes none in place
            "bx/obj -> 99       % *cp>>fiber>>obj   % 22",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAWriteGoesWhereTheKeyLives(final String evaluate, final String fetch, final String stored) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, evaluate, fetch, stored);
    }

    /**
     * A RAW READ IS FLAT TOO ({@link Rec#atDirect}): a bundle's fibers answer it as they answer {@link Rec#at}, and a
     * value that resolves on read ({@code !*<../x>}) stays unresolved in it, a fiber's too.
     */
    @Training.SkipTraining(reason = "asserts the raw read of a parsed bundle, not what an expression evaluates to")
    @ParameterizedTest
    @TestData(value = {
            "box -> noobj",
            "box -> rec[fiber]::T@box",
    })
    @CsvSource(value = {
            // bundle                                       % key  % read     % raw answers % one raw answer resolves on read
            "box::[obj=>32,fiber=>[obj=>22]]                % obj  % {32,22}  % 2           % false",
            "box::[obj=>32,fiber=>[x=>5,obj=>!*<../x>]]     % obj  % {32,5}   % 2           % true",
    }, delimiter = '%', quoteCharacter = '~')
    public void testARawReadIsFlat(final String bundle, final String key, final String read, final long raw, final boolean auto) {
        final Rec value = ObjmtronSerializer.parse(bundle).asRec();
        final Obj at = ObjmtronSerializer.parse(key);
        assertEquals(ObjmtronSerializer.parse(read), value.<Obj>at(at), bundle + ">>" + key);
        assertEquals(raw, value.<Obj>atDirect(at).stream().count(), bundle + " read raw at " + key);
        assertEquals(auto, value.<Obj>atDirect(at).stream().anyMatch(answer -> Obj.Helper.isAuto(answer) || Obj.Helper.isAutoPointer(answer)),
                bundle + " read raw at " + key);
    }

    /**
     * A BUNDLE IS JUDGED ON ITS OWN FIELDS: a fiber's keys answer reads, never a structure check. A soldier whose own age
     * and whose role's weapon would together fill {@code mixed}'s structure is no {@code mixed}, and one that holds both
     * itself is. A rider is a ninja by its own role, and not by the role its mount holds.
     */
    @Training(
            instruction = "given the definitions in the test data, does {{{value}}} match {{{type}}}?",
            input = "{{{@TestData}}}; {{{value}}}.isa({{{type}}}).count().gt(0)",
            output = "{{{matches}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T]]@ninja",
            "mixed -> noobj",
            "mixed -> rec::T[?[age=>int::T,weapon=>str::T]]@mixed",
            "soldier -> noobj",
            "soldier -> rec[role]::T@soldier",
            "rider -> noobj",
            "rider -> rec[role,mount]::T@rider",
    })
    @CsvSource(value = {
            // value                                                          % type       % matches
            "soldier::[age=>30,role=>[weapon=>'uzi']]                         % mixed::T   % false",
            "soldier::[age=>30,weapon=>'uzi',role=>[name=>'kai']]             % mixed::T   % true",
            "rider::[role=>ninja::[hp=>1],mount=>[role=>[hp=>2]]]             % ninja::T   % true",
            "rider::[role=>[name=>'x'],mount=>[role=>ninja::[hp=>2]]]         % ninja::T   % false",
    }, delimiter = '%', quoteCharacter = '~')
    public void testABundleIsJudgedOnItsOwnFields(final String value, final String type, final boolean matches) {
        checkMatches(LOG, value, type, matches);
    }

    /**
     * A SLOT IS A BRACKET ENTRY, {@code {point}slot{span}} (the span and point coefficient algebra). Its POINT is the
     * point coefficient at the slot: {@code {0}} switches the slot off (Marko, 2026-12-15: "person[{0}mount] is a clever for
     * switching a fiber off"), so {@code pm[{0}mount]} fibers every declared slot but the mount, a slot declared off
     * ({@code pz}'s {@code {0}mount}) is switched on by naming it, and a point the value does not hold, one member where
     * {@code {2}member} asks two or two where {@code {?}role} asks at most one, is no such value. A value that names a
     * slot keeps each coefficient of the declaration's it leaves at one. Its SPAN is a power of its path: a range is the
     * sum of its powers, traversed a step at a time and halting where the recs hold no further step, so
     * {@code node[next{+}]} reads every node of a list and an update moves each once, and a branch's words traversal together,
     * {@code tree[{left,right}{+}]} every node of a binary tree (Marko, 2026-12-15: "that's neat"). Power 0 is the
     * bundle itself, so {@code next{0,1}} reads the bundle's own fields a second time and {@code next{0}} is the
     * identity (Marko, 2026-12-15: "There is something to be said about caputring the reverberation"), as a place two
     * slots reach is read for each and moved once. The empty word steps nowhere: {@code {,next}{2}} is
     * {@code (1+next)^2}, the bundle once, next twice and next/next once, and unbounded it is refused.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "pm -> noobj",
            "pm -> rec[role,mount]::T@pm",
            "band -> noobj",
            "band -> rec[member]::T@band",
            "node -> noobj",
            "node -> rec[next{+}]::T@node",
            "chain -> noobj",
            "chain -> rec[next{1,2}]::T@chain",
            "tree -> noobj",
            "tree -> rec[{left,right}{+}]::T@tree",
            "twice -> noobj",
            "twice -> rec[next{0,1}]::T@twice",
            "pz -> noobj",
            "pz -> rec[role,{0}mount]::T@pz",
            "maybe -> noobj",
            "maybe -> rec[{?}role]::T@maybe",
            "crowd -> noobj",
            "crowd -> rec[{*}member]::T@crowd",
            "ident -> noobj",
            "ident -> rec[next{0}]::T@ident",
            "star -> noobj",
            "star -> rec[next{*}]::T@star",
            "dup -> noobj",
            "dup -> rec[next,next{1,2}]::T@dup",
            "pair -> noobj",
            "pair -> rec[{left,right}]::T@pair",
            "bin -> noobj",
            "bin -> rec[<{,next}{2}>]::T@bin",
    })
    @CsvSource(value = {
            // a zero point switches a slot off, and a bracket that names no slot at a nonzero point keeps the rest
            "pm::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp                          % {1,2}",
            "pm[{0}mount]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp                % 1",
            "pm[role,{0}mount]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp           % 1",
            "pm[{0}role,{0}mount]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp        % noobj",
            "pm[{0}horse]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]                     % <ERROR>",
            // a slot declared off is one a value may fiber: naming it switches it on
            "pz::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp                          % 1",
            "pz[mount]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp                   % 2",
            "pz[role,mount]::[name=>'p',role=>[hp=>1],mount=>[hp=>2]]>>hp              % {1,2}",
            // a point is the point coefficient the slot holds
            "band[{2}member]::[member=>{[n=>1],[n=>2]}]>>n                              % {1,2}",
            "band[{2,3}member]::[member=>{[n=>1],[n=>2],[n=>3]}]>>n                     % {1,2,3}",
            "band[{2}member]::[member=>[n=>1]]                                           % <ERROR>",
            "band[{2,3}member]::[member=>{[n=>1],[n=>2],[n=>3],[n=>4]}]                  % <ERROR>",
            "maybe::[name=>'m']>>name                                                   % 'm'",
            "maybe::[role=>[hp=>1]]>>hp                                                 % 1",
            "maybe::[role=>{[hp=>1],[hp=>2]}]                                           % <ERROR>",
            "crowd::[name=>'c']>>name                                                   % 'c'",
            "crowd::[member=>{[n=>1],[n=>2],[n=>3]}]>>n                                 % {1,2,3}",
            // a span is a power of the slot's path, and a range the sum of its powers, as far as the recs hold them
            "node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]>>val                % {1,2,3}",
            "node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]>>val/               % {val=>1,next/val=>2,next/next/val=>3}",
            "node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]] >>= [val=>plus(10)] % node::[val=>11,next=>node::[val=>12,next=>node::[val=>13]]]",
            "chain::[val=>1,next=>[val=>2,next=>[val=>3,next=>[val=>4]]]]>>val           % {1,2,3}",
            "tree::[val=>1,left=>[val=>2],right=>[val=>3,left=>[val=>4]]]>>val           % {1,2,3,4}",
            "tree::[val=>1,left=>[val=>2],right=>[val=>3,left=>[val=>4]]] >>= [val=>plus(1)] % tree::[val=>2,left=>[val=>3],right=>[val=>4,left=>[val=>5]]]",
            // a branch with no span is its words once, each where the rec holds it
            "pair::[left=>[v=>1],right=>[v=>2]]>>v                                       % {1,2}",
            "pair::[left=>[v=>1]]>>v                                                     % 1",
            // a value that writes a slot's point keeps its declared span, and one that writes the span keeps its own
            "node[{1,2}next]::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]>>val     % {1,2,3}",
            "chain[next{2}]::[val=>1,next=>[val=>2,next=>[val=>3,next=>[val=>4]]]]>>val  % {1,3}",
            // a path is a composition of reads: the node at next is itself a bundle, so it reads its own span again
            "node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]>>next/val           % {2,{2}3}",
            // and so is a nested rule (open: whether a rule into a bundle's place reads that place's span again)
            "node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]] >>= [next=>[val=>plus(100)]] % node::[val=>1,next=>node::[val=>102,next=>node::[val=>203]]]",
            // power 0 is the bundle itself: its own fields are read again, and span 0 is the identity alone
            "twice::[val=>1,next=>[val=>2]]>>val                                         % {{2}1,2}",
            "ident::[val=>1,next=>[val=>2]]>>val                                         % {2}1",
            "star::[val=>1,next=>[val=>2,next=>[val=>3]]]>>val                           % {{2}1,2,3}",
            // a place two slots reach is read for each and moved once
            "dup::[val=>1,next=>[val=>2,next=>[val=>3]]]>>val                            % {1,{2}2,3}",
            "dup::[val=>1,next=>[val=>2,next=>[val=>3]]] >>= [val=>plus(10)]             % dup::[val=>11,next=>[val=>12,next=>[val=>13]]]",
            // the empty word steps nowhere: (1+next)^2, and without a bound, refused
            "bin::[val=>1,next=>[val=>2,next=>[val=>3]]]>>val                            % {{2}1,{2}2,3}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testASlotsCoefficients(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE EMPTY WORD STEPS NOWHERE ({@code {,next}}, the identity), so a span over it without a bound reaches each
     * place infinitely often: it is refused by name before it traversals, forward ({@code {+}}) and up its holders
     * ({@code {-}}), where the traversal would otherwise never end.
     */
    @Training.SkipTraining(reason = "asserts a refusal's message under a timeout, not an expression->value pair")
    @ParameterizedTest
    @TestData(value = {
            "endless -> noobj",
            "endless -> rec[<{,next}{+}>]::T@endless",
            "climb -> noobj",
            "climb -> rec[<{,mount}{-}>]::T@climb",
            "lp -> [mount=>climb::[name=>'c']]@lp",
    })
    @CsvSource(value = {
            "endless::[val=>1]>>val",
            "@lp/mount>>name",
    }, delimiter = '%')
    public void testAnUnboundedEmptyWordIsRefused(final String code) {
        final Machine machine = Machine.current();
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Machine.Helper.evalAt(machine, () -> {
            String answer;
            try {
                answer = Machine.parse(code).apply(noobj()).stream().map(String::valueOf).toList().toString();
            } catch (final Exception e) {
                answer = String.valueOf(e.getMessage());
            }
            final String refusal = answer;
            assertTrue(refusal.contains("spans the empty word without bound"), () -> code + " => " + refusal);
            return noobj();
        }), code);
    }

    /**
     * A CALL LIFTS ALONG A SPAN as it lifts along a slot (Marko, 2026-12-15: "calls lifting along spans -- gotcha"):
     * every place the bundle's slots name past the bundle itself is a fiber of its own, so {@code squad[next{+}]} hurts
     * every ninja of its list and {@code wing[{left,right}{+}]} every ninja of its tree. The places are the parallel
     * fibers: each answers on what the bundle held there, and each answer is grafted back where its place was, so a
     * lifted filter is a conjunction over all of them, a place that answers several makes a bundle for each, and a call
     * that changes a place's type projects to every place's answer, the ninja at next still holding the unhurt one
     * below it. A place two slots reach takes the call once, a place that holds a bag answers member by member, each
     * at the count it holds and each keeping what is below it, and a node that is itself a bundle is applied to as
     * itself, its ninja lifted once, as the outer span's place. A holder the converse reaches is never written, so a
     * steed whose only slot climbs to its rider meets no call.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T]]@ninja",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay",
            "|inst?ninja{*}<=ninja(){ {0,1}hurt(10) }@spar",
            "|inst?int<=ninja(){ >>hp }@vitals",
            "squad -> noobj",
            "squad -> rec[next{+}]::T@squad",
            "wing -> noobj",
            "wing -> rec[{left,right}{+}]::T@wing",
            "pair -> noobj",
            "pair -> rec[{left,right}]::T@pair",
            "twin -> noobj",
            "twin -> rec[next,next{1,2}]::T@twin",
            "band -> noobj",
            "band -> rec[member]::T@band",
            "steed -> noobj",
            "steed -> rec[mount{-1}]::T@steed",
            "rider -> ninja::[hp=>100,mount=>steed::[name=>'llamrei']]@rider",
            "sq -> squad::[name=>'s',next=>ninja::[hp=>100,next=>ninja::[hp=>50]]]@sq",
    })
    @CsvSource(value = {
            // every ninja of the list, and of the tree, and each word of a branch once
            "*sq.hurt(2)                                    % squad::[name=>'s',next=>ninja::[hp=>98,next=>ninja::[hp=>48]]]",
            "wing::[name=>'w',left=>ninja::[hp=>10,left=>ninja::[hp=>20]],right=>ninja::[hp=>30]].hurt(1) % wing::[name=>'w',left=>ninja::[hp=>9,left=>ninja::[hp=>19]],right=>ninja::[hp=>29]]",
            "pair::[left=>ninja::[hp=>10],right=>ninja::[hp=>20]].hurt(1) % pair::[left=>ninja::[hp=>9],right=>ninja::[hp=>19]]",
            // a lifted filter is a conjunction over every place, and a place that answers several makes a bundle for each
            "*sq.slay()                                     % noobj",
            "*sq.hurt(-20).slay()                           % squad::[name=>'s',next=>ninja::[hp=>120,next=>ninja::[hp=>70]]]",
            "*sq.spar().count()                             % 4",
            // a call that changes a place's type projects to every place's answer, each on what the bundle held there
            "*sq.vitals()                                   % {100,50}",
            "*sq.hurt?ninja<=(2)                            % {ninja::[hp=>98,next=>ninja::[hp=>50]],ninja::[hp=>48]}",
            // a place two slots reach takes the call once
            "twin::[next=>ninja::[hp=>100,next=>ninja::[hp=>50]]].hurt(2) % twin::[next=>ninja::[hp=>98,next=>ninja::[hp=>48]]]",
            // a place that holds a bag answers member by member, each keeping what is below it
            "squad::[next=>{ninja::[hp=>10],ninja::[hp=>20,next=>ninja::[hp=>30]]}].hurt(1) % squad::[next=>{ninja::[hp=>9],ninja::[hp=>19,next=>ninja::[hp=>29]]}]",
            "band[{2}member]::[member=>{ninja::[hp=>10],ninja::[hp=>20]}].hurt(1) % band[{2}member]::[member=>{ninja::[hp=>9],ninja::[hp=>19]}]",
            // a node that is itself a bundle is applied to as itself: its ninja is lifted once, as the outer span's place
            "squad::[next=>squad::[next=>ninja::[hp=>5]]].hurt(1) % squad::[next=>squad::[next=>ninja::[hp=>4]]]",
            // a holder is never written: the call meets no place of a steed whose slot climbs
            "@rider/mount.hurt(1)                           % noobj",
    }, delimiter = '%', quoteCharacter = '~')
    public void testACallLiftsAlongASpan(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A NEGATIVE SPAN IS THE CONVERSE (Marko, 2026-12-15: "you'd get the human by dereferencing the retraction of the
     * uri you used to access the ninja"). A steed anchored at {@code @arthur/mount} is held by arthur, so a steed whose
     * declaration names {@code mount{-1}} reads arthur's fields as its own: the arrow of the fiber flipped, the knight
     * a fiber of the steed. The address is the anchor's: {@code *} detaches a copy from its address, so neither
     * {@code *arthur/mount} nor {@code *arthur>>mount} has a holder, nor has a literal, while the anchored chain
     * {@code @arthur>>mount} keeps the address. A steed whose address ends in no word of its slot was not reached
     * through it, and one stored at the word alone has no address above it. A range across zero traversals both ways, the
     * parent, the node and its children ({@code child{-1,1}}, the node read twice as the identity counts it again),
     * {@code child{-2,-1}} climbs two holders and {@code child{-2}} reads the second alone, and a branch climbs through
     * whichever word the address ends in, each of two where it ends in both ({@code {b,a/b}{-1}} at {@code orb/a/b}).
     */
    @Training.SkipTraining(reason = "reads stored values by address, seeded by @TestData, so the row input is not self-contained")
    @ParameterizedTest
    @TestData(value = {
            "knight -> noobj",
            "knight -> rec::T@knight",
            "steed -> noobj",
            "steed -> rec[mount{-1}]::T@steed",
            "arthur -> knight::[name=>'arthur',mount=>steed::[name=>'llamrei',speed=>9]]@arthur",
            "kin -> noobj",
            "kin -> rec[child{-1,1}]::T@kin",
            "tk -> [name=>'root',child=>kin::[name=>'a',child=>kin::[name=>'b']]]@tk",
            "up -> noobj",
            "up -> rec[child{-2,-1}]::T@up",
            "tu -> [name=>'root',child=>[name=>'a',child=>up::[name=>'b']]]@tu",
            "two -> noobj",
            "two -> rec[child{-2}]::T@two",
            "tw -> [name=>'root',child=>[name=>'a',child=>two::[name=>'b']]]@tw",
            "kid -> noobj",
            "kid -> rec[{left,right}{-1}]::T@kid",
            "tr -> [name=>'root',left=>kid::[name=>'l'],right=>kid::[name=>'r']]@tr",
            "stable -> [name=>'barn',s1=>steed::[name=>'x',speed=>1]]@stable",
            "perch -> noobj",
            "perch -> rec[roost{-1}]::T@perch",
            "roost -> perch::[name=>'solo']@roost",
            "overlap -> noobj",
            "overlap -> rec[{b,a/b}{-1}]::T@overlap",
            "orb -> [name=>'r',a=>[name=>'m',b=>overlap::[name=>'x']]]@orb",
    })
    @CsvSource(value = {
            // the holder through the converse: arthur's name is the steed's too
            "*arthur/mount>>speed                       % 9",
            "@arthur/mount>>name                        % {'llamrei','arthur'}",
            // an anchored chain keeps the address
            "@arthur>>mount>>name                       % {'llamrei','arthur'}",
            // no address, no holder: a detached copy, a step of a detached chain, a literal
            // (open: Marko's "*marko gives you the holder" reads the holder through the anchor alone)
            "*arthur/mount>>name                        % 'llamrei'",
            "*arthur>>mount>>name                       % 'llamrei'",
            "steed::[name=>'x',speed=>1]>>name           % 'x'",
            // an address that ends in no word of the slot, or in the word alone, has no holder
            "@stable/s1>>name.count()                   % 1",
            "@roost>>name.count()                       % 1",
            // both ways: the parent, the node again (the identity) and its child
            "@tk/child>>name                            % {{2}'a','root','b'}",
            // two holders up, and the second alone
            "@tu/child/child>>name                      % {'b','a','root'}",
            // (open) an address read through a bundle reads its span as it goes: tk/child/child is b twice, as the
            // node and as the identity's node, and each b is held by a
            "@tk/child/child>>name                      % {{4}'b',{2}'a'}",
            "@tw/child/child>>name                      % {'b','root'}",
            // a branch climbs through the word its address ends in
            "@tr/left>>name                             % {'l','root'}",
            "@tr/right>>name                            % {'r','root'}",
            // an address that ends in two of the words has a holder through each, the converse of their sum
            "@orb/a/b>>name                             % {'x','m','r'}",
    }, delimiter = '%', quoteCharacter = '~')
    public void testANegativeSpanIsTheConverse(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * A HOLDER IS READ AND NEVER WRITTEN: arthur's name reads as the steed's own, but a write or an update to the steed
     * anchored at {@code @arthur/mount} moves the steed alone, since arthur is another value at its own address.
     */
    @Training.SkipTraining(reason = "each row is an evaluation followed by a separate read of the stored knight, not one expression->value pair")
    @ParameterizedTest
    @TestData(value = {
            "knight -> noobj",
            "knight -> rec::T@knight",
            "steed -> noobj",
            "steed -> rec[mount{-1}]::T@steed",
            "arthur -> knight::[name=>'arthur',mount=>steed::[name=>'llamrei',speed=>9]]@arthur",
    })
    @CsvSource(value = {
            // evaluate                          % read back              % stored
            "@arthur/mount >>= [name=>'x']       % *arthur>>name          % 'arthur'",
            "@arthur/mount >>= [name=>'x']       % *arthur>>mount>>name   % 'x'",
            "arthur/mount/name -> 'y'            % *arthur>>name          % 'arthur'",
            "arthur/mount/name -> 'y'            % *arthur>>mount>>name   % 'y'",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAHolderIsNeverWritten(final String evaluate, final String fetch, final String stored) {
        AbstractMetatronTest.checkCodeEvaluate(LOG, evaluate, fetch, stored);
    }

    /**
     * A VALUE NAMES THE SLOTS IT FIBERS (Marko, 2026-12-15: "a type definition specifies which slots of a rec can be
     * fibers. value creation specifies which slots will be fibered"). {@code person} declares {@code role} and
     * {@code mount} fiberable: a person written without a bracket fibers both, {@code person[role]} the role alone, so
     * the horse takes no {@code feed} and the call answers {@code noobj}, and {@code person[,]} none, a rec of no
     * fibers, so {@code hurt} meets nothing it is about. Retyping switches them: after {@code as(person[mount]::T)}
     * the horse takes {@code feed} and the ninja no {@code hurt}, and {@code as(person::T)} fibers both again. A slot
     * may be a path below one the declaration names ({@code role/weapon}), its type read off the structures on the way down
     * (a ninja's weapon is a str). A bracket names slots, never types: {@code person[ninja]} and a slot the declaration
     * does not name are unable to determine their type.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>str::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "person -> noobj",
            "person -> rec[role,mount]::T[?[name=>str::T,role=>ninja::T,mount=>horse::T]]@person",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?horse<=horse(){ >>= [stamina=> + 1] }@feed",
            "|inst?str<=str(){ plus('!') }@sharpen",
            "kai -> person[role]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]]@kai",
    })
    @CsvSource(value = {
            // no bracket: every slot the declaration names
            "person::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].hurt(2)>>role>>hp                 % 98",
            "person::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].feed()>>mount>>stamina            % 6",
            // the role alone
            "person[role]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].hurt(2)>>role>>hp           % 98",
            "person[role]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].feed()                      % noobj",
            // none: a rec of no fibers
            "person[,]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]]>>name                          % 'kai'",
            "person[,]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].hurt(2)                        % <ERROR>",
            // retyping switches them
            "*kai.feed()                                   % noobj",
            "*kai.as(person[mount]::T)                     % person[mount]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]]",
            "*kai.as(person[mount]::T).feed()>>mount>>stamina  % 6",
            "*kai.as(person[mount]::T).hurt(2)             % noobj",
            "*kai.as(person::T).hurt(2)>>role>>hp          % 98",
            "person[mount]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].feed()>>mount>>stamina     % 6",
            // a path below a slot, typed by the structures on the way down
            "person[role/weapon]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]].sharpen()>>role>>weapon  % 'sai!'",
            // a bracket names slots, never types
            "person[ninja]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]]                            % <ERROR>",
            "person[rank]::[name=>'kai',role=>ninja::[hp=>100,weapon=>'sai'],mount=>horse::[stamina=>5]]                             % <ERROR>",
    }, delimiter = '%', quoteCharacter = '~')
    public void testAValueNamesTheSlotsItFibers(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * THE LIFT IS TYPED (Marko, 2026-12-15: "it forces the compiler to type hurt as hurt?human<=human()"). What a lift
     * answers on a bundle's type is asked of each fiber's type as the lift asks each fiber's value: the bundle, counted
     * by the product of the counts its fibers answer ({@code hurt} answers one ninja at each, so one duo; the filter
     * {@code slay} none or one at each, so a duo or none; {@code spar} any number, so any number of duos), or, when a
     * fiber changes type or the call writes another range, the projection, counted by the sum of its fibers' answers
     * ({@code vigor} reads two ints off a duo and one off a human, whose horse it is not about; {@code size} an int and
     * a real off a tagged, typed by what the two share). Only what the run time is bound to do is typed: an overload
     * that declares no range ({@code bump}), a range wider than the fiber's type of the same form ({@code heal}
     * answers a rec, which a healed ninja still is) and a fiber that may be absent (an optional value in the bracket,
     * {@code scout}'s {@code {?}role}, or an optional type in the structure, {@code ranger}'s {@code role=>rec{?}::T})
     * leave it to the run time.
     */
    @Training.SkipTraining(reason = "asserts the compiler's type for a lift, not what the code evaluates to")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T,role=>ninja::T,mount=>horse::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T[?[a=>ninja::T,b=>ninja::T]]@duo",
            "scout -> noobj",
            "scout -> rec[{?}role]::T[?[name=>str::T]]@scout",
            "ranger -> noobj",
            "ranger -> rec[role]::T[?[name=>str::T,role=>ninja{?}::T]]@ranger",
            "tagged -> noobj",
            "tagged -> rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay",
            "|inst?ninja{*}<=ninja(){ {0,1}hurt(10) }@spar",
            "|inst?int<=ninja(){ >>hp }@vigor",
            "|inst?rec<=ninja(){ >>= [hp=> + 1] }@heal",
            "bump?dom=int -> |inst?<=int(){ plus(1) }",
            "bump?dom=str -> |inst?<=str(){ plus('!') }",
            "size?dom=int -> |inst?int<=int(){ plus(0) }",
            "size?dom=str -> |inst?real<=str(){ 1.5 }",
    })
    @CsvSource(value = {
            // bundle type         % call               % what the lift answers on it
            "duo[a,b]      % hurt(2)            % duo[a,b]",
            "duo[a,b]      % slay()             % duo[a,b]{?}",
            "duo[a,b]      % spar()             % duo[a,b]{*}",
            "duo[a,b]      % vigor()            % /m/int{2}",
            "duo[a,b]      % hurt?ninja<=(2)    % ninja{2}",
            "duo[a,b]      % hurt?duo<=(2)      % duo[a,b]",
            "human[role,mount]    % hurt(2)            % human[role,mount]",
            "human[role,mount]    % slay()             % human[role,mount]{?}",
            "human[role,mount]    % vigor()            % /m/int",
            "tagged[hits,label]       % size()             % #{2}",
            "tagged[hits,label]       % bump()             % null",
            "duo[a,b]      % heal()             % null",
            "scout[role]          % hurt(2)            % null",
            "ranger[role]         % hurt(2)            % null",
    }, delimiter = '%')
    public void testTheLiftIsTyped(final String bundle, final String call, final String range) {
        final Obj parsed = ObjmtronSerializer.parse(call);
        final Inst inst = parsed.isCode() ? parsed.asCode().insts().getFirst() : (Inst) parsed;
        final Type lifted = FiberedRec.Helper.range(MType.T(fURI.Singleton.f(bundle)), inst);
        assertEquals(range, null == lifted ? "null" : Obj.Helper.specificTypeId(lifted).c(lifted.c()).toString(),
                bundle + "." + call);
    }

    /**
     * THE CALL AFTER A LIFT RESOLVES AGAINST THE BUNDLE. The compiler types the call after a lift by what the lift
     * answers, so on a duo {@code hurt(2).slay()} compiles {@code slay} to its own lift, never to the one ninja's
     * overload, and a chain of {@code hurt}s lifts at every step. A lifted filter's {@code {?}} drops its 0 wing as a
     * filter's does, so after {@code lively} on a tagged the two {@code bump}s still resolve, to their lift. After a
     * projection the call meets what the projection answered: the ninjas {@code hurt?ninja<=} answers take the ninja's
     * {@code greet}, the ints {@code vigor} answers their own {@code plus}. An untyped lift ({@code bump} declares no
     * range) leaves a call of several definitions for run time.
     */
    @Training.SkipTraining(reason = "asserts what the compiled call is, not what the code evaluates to")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "duo -> noobj",
            "duo -> rec[a,b]::T[?[a=>ninja::T,b=>ninja::T]]@duo",
            "tagged -> noobj",
            "tagged -> rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay",
            "|inst?int<=ninja(){ >>hp }@vigor",
            "|inst?int{?}<=int(){ is(gt(0)) }@lively",
            "bump?dom=int -> |inst?<=int(){ plus(1) }",
            "bump?dom=str -> |inst?<=str(){ plus('!') }",
            "greet?dom=ninja -> |inst?str<=ninja(){ 'hai' }",
            "greet?dom=horse -> |inst?str<=horse(){ 'neigh' }",
    })
    @CsvSource(value = {
            // code                                                         % the last call compiled: lift, unbound, or its domain
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].hurt(2).slay()                  % lift",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].slay().hurt(2)                  % lift",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].hurt(2).hurt(2).hurt(2)         % lift",
            "tagged[hits,label]::[hits=>1,label=>'hi'].lively().bump()   % lift",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].hurt?ninja<=(2).greet()         % ninja",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].vigor().plus(1)                 % /m/int",
            "tagged[hits,label]::[hits=>1,label=>'hi'].bump().bump()     % unbound",
    }, delimiter = '%')
    public void testTheCallAfterALiftResolvesAgainstTheBundle(final String code, final String compiledAs) {
        final Code compiled = Machine.current().compiler().process().apply(ObjmtronSerializer.parse(code)).asCode();
        final Inst last = compiled.insts().getLast();
        assertEquals(compiledAs, !last.hasf() ? "unbound"
                        : ALL.equals(last.tid().dom()) && ALL_STAR.equals(last.tid().rng()) ? "lift"
                        : String.valueOf(last.tid().dom()),
                code + " compiled to " + compiled);
    }

    /**
     * THE LIFT TAKES ANY OBJ. The type the compiler gives a lift is its own knowledge, never a contract the lift is held
     * to: a stream of several types lifts member by member, a ninja among humans taking its own {@code hurt} and a
     * duo among humans lifting as a duo, and
     * every member takes its own {@code greet}. A bundle's own overload goes before a fiber's ({@code greet} on a human
     * is the human's, after a lift too), and a bundle with none lifts the call to its fibers. What
     * the run time decides stays the run time's: a {@code heal} that keeps its ninja lifts, a fiber that is absent
     * leaves nothing to lift ({@code noobj}, a miss and no failure), a projection reads what is there, and a filter's
     * survivors and a fan-out's bundles lift on.
     */
    @Training(
            instruction = "given the definitions in the test data, what does {{{code}}} evaluate to?",
            input = "{{{@TestData}}}; {{{code}}}",
            output = "{{{expected}}}")
    @ParameterizedTest
    @TestData(value = {
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T,role=>ninja::T,mount=>horse::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T[?[a=>ninja::T,b=>ninja::T]]@duo",
            "scout -> noobj",
            "scout -> rec[{?}role]::T[?[name=>str::T]]@scout",
            "ranger -> noobj",
            "ranger -> rec[role]::T[?[name=>str::T,role=>ninja{?}::T]]@ranger",
            "tagged -> noobj",
            "tagged -> rec[hits,label]::T[?[hits=>int::T,label=>str::T]]@tagged",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "|inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay",
            "|inst?ninja{*}<=ninja(){ {0,1}hurt(10) }@spar",
            "|inst?int<=ninja(){ >>hp }@vigor",
            "|inst?rec<=ninja(){ >>= [hp=> + 1] }@heal",
            "bump?dom=int -> |inst?<=int(){ plus(1) }",
            "bump?dom=str -> |inst?<=str(){ plus('!') }",
            "size?dom=int -> |inst?int<=int(){ plus(0) }",
            "size?dom=str -> |inst?real<=str(){ 1.5 }",
            "greet?dom=human -> |inst?str<=human(){ 'hello' }",
            "greet?dom=ninja -> |inst?str<=ninja(){ 'hai' }",
            "team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team",
            "pairing -> noobj",
            "pairing -> rec[{?}a,{?}b]::T@pairing",
    })
    @CsvSource(value = {
            "start(human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]],ninja::[hp=>10,weapon=>uzi]).hurt(2)>>hp     % {98,8}",
            "start(human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]],duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]).hurt(2)>>a>>hp                          % 98",
            "start(human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]],ninja::[hp=>10,weapon=>uzi]).greet()          % {'hello','hai'}",
            // a bundle's own overload goes before a fiber's, after a lift too; a bundle with none lifts the call
            "human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]].greet()                                              % 'hello'",
            "human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]].hurt(2).greet()                                      % 'hello'",
            "*team.greet()                                            % {2}'hai'",
            "*team.hurt(2).greet()                                    % {2}'hai'",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].heal()>>b>>hp                                        % 51",
            "scout[role]::[name=>'ezra'].hurt(2)                     % noobj",
            "scout[role]::[name=>'ezra',role=>ninja::[hp=>100,weapon=>uzi]].hurt(2)>>role>>hp  % 98",
            "ranger[role]::[name=>'ezra'].hurt(2)                    % noobj",
            "ranger[role]::[name=>'ezra',role=>ninja::[hp=>100,weapon=>uzi]].hurt(2)>>role>>hp % 98",
            "pairing[a,b]::[a=>ninja::[hp=>100,weapon=>uzi]].vigor()  % 100",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].hurt(-20).slay().hurt(2)>>b>>hp                      % 68",
            "duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]].spar().count()                                       % 4",
    }, delimiter = '%', quoteCharacter = '~')
    public void testTheLiftTakesAnyObj(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }

    /**
     * WHERE THE LIFT DOES NOT REACH YET. Each row asserts today's answer, and its TODO says what it should become, so a fix
     * flips it:
     * <ul>
     *   <li>A bundle passed as an ARGUMENT is not lowered to its fiber: {@code person[age]} is accepted where an int is
     *       expected, but nothing hands the int over, so {@code 5.plus(*marko)} fails.</li>
     *   <li>A mapper over a MULTIPLICITY path fiber ({@code rec[geo/+]}) answers {@code noobj}, where mapping each
     *       value and writing the lst back would lift.</li>
     *   <li>A fiber NAMED LIKE AN INSTRUCTION ({@code count}) is resolved to the instruction's address — the bracket
     *       reads {@code rec[/m/inst/count]} — so the bundle has no fiber at {@code count}, and the call meets the
     *       instruction's address as the rec's own and fails.</li>
     *   <li>A call BOUND FOR A FIBER'S OVERLOAD AHEAD OF A MIXED STREAM types the call after it by that overload's
     *       range: on a human beside a ninja, {@code hurt} binds the ninja's, so {@code greet} binds the ninja's too,
     *       and the human, lifted, answers its ninja's {@code 'hai'} rather than its own {@code 'hello'}. The same
     *       stated range is what a lane ships, where it reads as written ({@link FiberedRec.Helper#written}).</li>

     * </ul>
     */
    @Training.SkipTraining(reason = "the rows assert open gaps, not the answers mtron should give")
    @ParameterizedTest
    @TestData(value = {
            "person -> noobj",
            "person -> rec[age]::T[?[name=>str::T,age=>int::T]]@person",
            "marko -> person[age]::[name=>'marko',age=>29]@marko",
            "trail -> noobj",
            "trail -> lst::T[?[real::T,real::T]]@trail",
            "hiker -> noobj",
            "hiker -> rec[geo/+]::T[?[name=>str::T,geo=>trail::T]]@hiker",
            "rambler -> hiker[geo/+]::[name=>'marko',geo=>trail::[2.0,3.5]]@rambler",
            "counted -> noobj",
            "counted -> rec[count]::T[?[count=>int::T]]@counted",
            "ninja -> noobj",
            "ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja",
            "horse -> noobj",
            "horse -> rec::T[?[stamina=>int::T]]@horse",
            "human -> noobj",
            "human -> rec[role,mount]::T[?[name=>str::T,age=>int::T]]@human",
            "duo -> noobj",
            "duo -> rec[a,b]::T@duo",
            "|inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt",
            "greet?dom=human -> |inst?str<=human(){ 'hello' }",
            "greet?dom=ninja -> |inst?str<=ninja(){ 'hai' }",
    })
    @CsvSource(value = {
            "5.plus(*marko)                                   % <ERROR>",   // TODO: 34
            "person::[name=>'marko',age=>29].plus?<=int(1)    % person::[name=>'marko',age=>30]",
            "*rambler.plus(1.0)                               % noobj",     // TODO: hiker[geo/+]::[name=>'marko',geo=>trail::[3.0,4.5]]
            "counted[count]::[count=>1].plus(1)                 % <ERROR>",   // TODO: counted[count]::[count=>2]
            "start(human[role,mount]::[name=>'kai',age=>30,role=>ninja::[hp=>100,weapon=>uzi],mount=>horse::[stamina=>5]],ninja::[hp=>10,weapon=>uzi]).hurt(2).greet()  % {2}'hai'",   // TODO: {'hello','hai'}
    }, delimiter = '%', quoteCharacter = '~')
    public void testWhereTheLiftDoesNotReachYet(final String code, final String expected) {
        AbstractMetatronTest.checkCodeParseApply(LOG, code, expected);
    }
}
