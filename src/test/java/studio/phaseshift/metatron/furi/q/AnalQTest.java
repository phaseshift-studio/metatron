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

package studio.phaseshift.metatron.furi.q;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.Training;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.CommonUtil;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.furi.q.QCollection.ANALQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */

/**
 * Contract for a space with the {@code analq} QProc (Marko, 2026-11-23/24): every read and write through the space is
 * measured as its declaration states, and an address can ask to be measured on its own.
 * <ul>
 *   <li>the space's own analysis is read where its analyzer is held, {@code *::mem/space/<s>/analyzer/analysis};</li>
 *   <li>{@code *<addr>?analq} answers the address's own readings, {@code analysis::[=>]} where it measured nothing;</li>
 *   <li>{@code *<addr>/+?analq} and {@code *<addr>/#?analq} collate the readings of the addresses they match,
 *   {@code [<address> => analysis::[…]]}.</li>
 * </ul>
 * Each row is one mtron program run on a fresh analq: {@code $$} names {@link #analQBaseURI()}, and {@code $space}
 * {@link #analQSpaceURI()}, where the space's analyzer is held. A backend's data may outlive a row (fs, sqlite, dcmnt), so
 * a row that depends on what is stored
 * reads what it writes, or an address no row writes. A row that counts reads asks in the program itself, so the reads
 * the compiler makes while it resolves the program, before the request is taken, are never counted.
 */
public interface AnalQTest extends QProcTest {

    GraphittyLogger ANALQ_LOG = Graphitty.log(AnalQTest.class);

    /**
     * Base URI for analq test traffic (e.g. {@code /t/analq}).
     */
    fURI analQBaseURI();

    /**
     * The space with {@code analq} attached, adding it when the backend did not.
     */
    default Space analQSpace() {
        final Space space = this.getSpace();
        if (space.qs().lstValue().stream().noneMatch(q -> q instanceof QProc proc && proc.pattern().equals(ANALQ_PATTERN)))
            space.addQ(QCollection.analQ());
        return space;
    }

    /**
     * Where the space's analyzer is held, {@code <address>/analyzer}: the space's own address, which memory indexes it at.
     */
    default fURI analQSpaceURI() {
        return this.getSpace().vid();
    }

    /**
     * a row with its {@code $space} where the space's analyzer is held and its {@code $$} the analq base
     */
    default String analQRow(final String row) {
        return row.replace("$space", this.analQSpaceURI().toString()).replace("$$", this.analQBaseURI().toString());
    }

    /**
     * THE SPACE'S OWN ANALYSIS, one meter an event: a write and a read are timed, a delete is a write too, a miss a read
     * too, and pulling {@code ?analq} is no read at all. A read made while the program compiles is counted as well, so a
     * read is held to {@code gt(0)} where a write is counted exactly. The analyzer's {@code state} pauses it, and an
     * address's readings with it.
     */
    @Training.SkipTraining(reason = "the subject is the analysis a space's analq keeps; a row only holds on a space with analq attached, its $$ and $space filled in")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/a -> 1; *$space/analyzer/analysis.>>write/count                                                 % 1",
            "$$/a -> 1; $$/b -> 2; *$space/analyzer/analysis.>>write/count                                      % 2",
            "$$/a -> 1; *$$/a; *$space/analyzer/analysis.>>read/count.gt(0)                                     % true",
            "$$/a -> noobj; *$space/analyzer/analysis.>>delete/count                                            % 1",
            "$$/a -> noobj; *$space/analyzer/analysis.>>write/count                                             % 1",
            "$$/a -> 1; *$space/analyzer/analysis.>>delete                                                      % noobj",
            "*$$/missing; *$space/analyzer/analysis.>>miss/count.gt(0)                                          % true",
            "$space/analyzer/state -> inactive; $$/a -> 1; *$space/analyzer/analysis.>>write                   % noobj",
            "$space/analyzer/state -> inactive; $$/a -> 1; $space/analyzer/state -> active; $$/b -> 2; *$space/analyzer/analysis.>>write/count % 1",
            "*$$/a?analq; *$$/a?analq; *$space/analyzer/analysis.>>read                                         % noobj",
            "$$/a -> 1; *$$/a; *$space/analyzer/analysis.>>read/total.gt(0)                                     % true",
            "$$/a -> 1; *$space/analyzer/analysis.>>write/total.eq(*$space/analyzer/analysis.>>write/max)       % true",
            "$$/a -> 1; *$space/analyzer/analysis.>>write/min.eq(*$space/analyzer/analysis.>>write/max)         % true",
    })
    default void testAnalQAnalysis(final String code, final String expected) {
        this.analQSpace();
        AbstractMetatronTest.checkCodeParseApply(ANALQ_LOG, this.analQRow(code), this.analQRow(expected));
    }

    /**
     * AN ADDRESS THAT ASKS IS MEASURED ON ITS OWN, AS IT ASKED: a request is the type of its readings, an empty one asks
     * for all the declaration allows, and an address that never asked, or has measured nothing yet, answers
     * {@code analysis::[=>]}, never its data. A pattern collates the readings of the addresses it matches by address:
     * {@code +} the children, {@code #} every address below, merged by {@code .>>.sum()}. A wildcard access names no
     * address, one that asks with a query no q-proc speaks is the access at its address, and an address may have a
     * segment named after an event.
     */
    @Training.SkipTraining(reason = "the subject is what ?analq answers at an address of a space with analq attached; a row only holds there, its $$ filled in")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/a?analq -> analysis::[read=>counter::T]                                                         % analysis::[read=>counter::T]",
            "$$/a?analq -> analysis::[read=>counter::T]; $$/a -> 1; *$$/a; *$$/a; *$$/a?analq                   % analysis::[read=>counter::2]",
            "$$/a?analq -> analysis::[read=>counter::T]; $$/a -> 1; *$$/a?analq                                 % analysis::[=>]",
            "$$/a?analq -> analysis::[read=>counter::T]; $$/a -> 1; *$$/a; *$$/a?analq.>>write                  % noobj",
            "$$/a?analq -> analysis::[=>]; $$/a -> 2; *$$/a?analq.>>write/count                                 % 1",
            "$$/a?analq -> analysis::[write=>counter::T,delete=>counter::T]; $$/a -> 1; $$/a -> noobj; *$$/a?analq % analysis::[write=>counter::2,delete=>counter::1]",
            "$$/a?analq -> analysis::[write=>counter::T]; $$/a?k=v -> 1; *$$/a?analq                            % analysis::[write=>counter::1]",
            "$$/a?analq -> analysis::[read=>counter::T]; *$$/a?k=v; *$$/a?analq                                  % analysis::[read=>counter::1]",
            "$$/m?analq -> analysis::[read=>counter::T,miss=>counter::T]; *$$/m; *$$/m?analq                     % analysis::[read=>counter::1,miss=>counter::1]",
            "*$$/x?analq                                                                                         % analysis::[=>]",
            "$$/x -> 1; *$$/x; *$$/x?analq                                                                       % analysis::[=>]",
            "$$/a?analq -> analysis::[read=>counter::T]; *$$/x; *$$/x?analq                                     % analysis::[=>]",
            "$$/p/a?analq -> analysis::[read=>counter::T]; *$$/p/a; *$$/p/a; *$$/p/+?analq                      % [$$/p/a=>analysis::[read=>counter::2]]",
            "$$/p/a?analq -> analysis::[read=>counter::T]; $$/p/a/b?analq -> analysis::[read=>counter::T]; *$$/p/a; *$$/p/a/b; *$$/p/+?analq % [$$/p/a=>analysis::[read=>counter::1]]",
            "$$/p/a?analq -> analysis::[read=>counter::T]; $$/p/a/b?analq -> analysis::[read=>counter::T]; *$$/p/a; *$$/p/a/b; *$$/p/#?analq % [$$/p/a=>analysis::[read=>counter::1],$$/p/a/b=>analysis::[read=>counter::1]]",
            "$$/p/a?analq -> analysis::[read=>counter::T]; $$/p/b?analq -> analysis::[read=>counter::T]; *$$/p/a; *$$/p/b; *$$/p/b; *$$/p/+?analq.>>.sum() % analysis::[read=>counter::3]",
            "$$/p/v -> 9; *$$/p/+?analq                                                                          % analysis::[=>]",
            "$$/w/#?analq -> analysis::[read=>counter::T]; $$/w/a -> 1; *$$/w/#; *$$/w/#?analq                  % analysis::[=>]",
            "$$/read?analq -> analysis::[read=>counter::T]; *$$/read; *$$/read?analq                            % analysis::[read=>counter::1]",
            "$$/a?analq -> analysis::[read=>counter::T]; *$space/analyzer/request                               % [$$/a=>analysis::[read=>counter::T]]",
            "$$/a?analq -> analysis::[read=>counter::T]; *$$/a; *$space/analyzer/reading                        % [$$/a=>analysis::[read=>counter::1]]",
            "*$space/analyzer/cap                                                                                % [=>]",
            "$$/a?analq -> analysis::[read=>counter::T]; $space/analyzer/state -> inactive; *$$/a; *$$/a?analq  % analysis::[=>]",
    })
    default void testAnalQReadings(final String code, final String expected) {
        this.analQSpace();
        AbstractMetatronTest.checkCodeParseApply(ANALQ_LOG, this.analQRow(code), this.analQRow(expected));
    }

    /**
     * A REQUEST'S LIFE. A pattern measures each address it covers, an address's own request being the more specific;
     * {@code +} is more specific than {@code #}. A withdrawal is a write of noobj, and answers noobj (Marko, 2026-12-24):
     * the data stays, what a standing request covers keeps its readings, what the pattern alone measured goes with it,
     * an address nested below a withdrawn one keeps its own, and a wildcard in mid-path withdraws as any pattern does. A
     * request asked again with another kind is measured afresh.
     */
    @Training.SkipTraining(reason = "the subject is how analq requests are taken and withdrawn on a space with analq attached; a row only holds there, its $$ filled in")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "$$/tree/a -> 42; $$/tree/a?analq -> analysis::[read=>counter::T]; $$/tree/#?analq -> analysis::[read=>counter::T,miss=>counter::T,delete=>counter::T]; *$$/tree/a; *$$/tree/b; $$/tree/b -> noobj; *$$/tree/+?analq % [$$/tree/a=>analysis::[read=>counter::1],$$/tree/b=>analysis::[read=>counter::1,miss=>counter::1,delete=>counter::1]]",
            "$$/o/#?analq -> analysis::[read=>counter::T]; $$/o/+?analq -> analysis::[miss=>counter::T]; *$$/o/a; *$$/o/a?analq % analysis::[miss=>counter::1]",
            "$$/aw?analq -> analysis::[read=>counter::T]; $$/aw?analq -> noobj                                   % noobj",
            "$$/aw/#?analq -> analysis::[read=>counter::T]; $$/aw/#?analq -> noobj                               % noobj",
            "$$/aw?analq -> noobj                                                                                % noobj",
            "$$/tree/a -> 42; $$/tree/#?analq -> analysis::[read=>counter::T]; $$/tree/#?analq -> noobj; *$$/tree/a % 42",
            "$$/tree/a?analq -> analysis::[read=>counter::T]; $$/tree/#?analq -> analysis::[read=>counter::T]; *$$/tree/a; $$/tree/#?analq -> noobj; *$$/tree/a?analq % analysis::[read=>counter::1]",
            "$$/tree/#?analq -> analysis::[read=>counter::T]; *$$/tree/b; $$/tree/#?analq -> noobj; *$$/tree/+?analq % analysis::[=>]",
            "$$/tree/a?analq -> analysis::[read=>counter::T]; *$$/tree/a; $$/tree/a?analq -> noobj; *$space/analyzer/reading % [=>]",
            "$$/g/a?analq -> analysis::[read=>counter::T]; $$/g/a/x?analq -> analysis::[read=>counter::T]; *$$/g/a; *$$/g/a/x; *$$/g/a/x; $$/g/a?analq -> noobj; *$$/g/a/x?analq % analysis::[read=>counter::2]",
            "$$/tree/a?analq -> analysis::[read=>timer::T]; *$$/tree/a; $$/tree/+/status?analq -> analysis::[read=>counter::T]; $$/tree/+/status?analq -> noobj; *$$/tree/a; *$$/tree/a?analq.>>read/count % 2",
            "$$/tree/a?analq -> analysis::[read=>counter::T]; *$$/tree/a; $$/tree/a?analq -> analysis::[read=>timer::T]; *$$/tree/a; *$$/tree/a?analq.>>read/count % 1",
            "$$/k/#?analq -> analysis::[read=>counter::T]; *$$/k/a; $$/k/#?analq -> analysis::[read=>timer::T]; *$$/k/a; *$$/k/a?analq.>>read/count % 1",
    })
    default void testAnalQRequests(final String code, final String expected) {
        this.analQSpace();
        AbstractMetatronTest.checkCodeParseApply(ANALQ_LOG, this.analQRow(code), this.analQRow(expected));
    }

    /**
     * THE DECLARATION STATES WHAT THE SPACE MEASURES, OF ITSELF AND AT MOST OF AN ADDRESS: an event it names is measured
     * as the meter it names, one it does not name is not measured, and a declaration that names no event measures every
     * event as a timer. A request fits it or is refused: an event it does not name, a meter finer than it allows (a
     * timer under a counter), a gauge, a request that is no rec, and an address past its {@code max}. An address holds
     * one of the {@code max} slots from its request on, or from its first reading under a pattern, asks again in it, and
     * frees it when its request is withdrawn.
     */
    @Training.SkipTraining(reason = "the subject is a space's analq declaration; a row only holds on a space declaring the first column, its $$ and $space filled in")
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>timer::T]                                       % <ERROR>",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[write=>counter::T]                                    % <ERROR>",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>gauge::T]                                       % <ERROR>",
            "analq::[=>]                       % $$/a?analq -> 5                                                                % <ERROR>",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>counter::T]                                     % analysis::[read=>counter::T]",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>counter::T]; $$/b?analq -> analysis::[read=>counter::T] % <ERROR>",
            "analq::[read=>counter::T,max=>1]  % $$/read?analq -> analysis::[read=>counter::T]                                  % analysis::[read=>counter::T]",
            "analq::[max=>5]                   % $$/a?analq -> analysis::[write=>timer::T]                                      % analysis::[write=>timer::T]",
            "analq::[write=>counter::T]        % $$/a -> 1; $$/b -> 2; *$space/analyzer/analysis                               % analysis::[write=>counter::2]",
            "analq::[write=>counter::T]        % $$/a -> 1; *$$/a; *$space/analyzer/analysis.>>read                            % noobj",
            "analq::[write=>counter::T,delete=>counter::T] % $$/a -> 1; $$/a -> noobj; *$space/analyzer/analysis               % analysis::[write=>counter::2,delete=>counter::1]",
            "analq::[read=>counter::T]         % $$/a -> 1; *$$/a; *$space/analyzer/analysis.>>read.gt(0)                      % true",
            "analq::[max=>5]                   % $$/a -> 1; *$space/analyzer/analysis.>>write/count                            % 1",
            "analq::[max=>5]                   % *$space/analyzer/cap                                                          % [max=>5]",
            "analq::[read=>counter::T,max=>1]  % $$/p/#?analq -> analysis::[read=>counter::T]; *$$/p/a; *$$/p/b; *$$/p/#?analq % [$$/p/a=>analysis::[read=>counter::1]]",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>counter::T]; $$/a?analq -> analysis::[read=>counter::T] % analysis::[read=>counter::T]",
            "analq::[read=>counter::T,max=>1]  % $$/a?analq -> analysis::[read=>counter::T]; $$/a?analq -> noobj; $$/b?analq -> analysis::[read=>counter::T] % analysis::[read=>counter::T]",
    })
    default void testAnalQDeclaration(final String declaration, final String code, final String expected) {
        final Space space = this.getSpace();
        space.qs().lstValue().removeIf(q -> q instanceof QProc proc && proc.pattern().equals(ANALQ_PATTERN));
        space.addQ(ObjmtronSerializer.parse(declaration.trim()).as());
        AbstractMetatronTest.checkCodeParseApply(ANALQ_LOG, this.analQRow(code), this.analQRow(expected));
    }

    /**
     * THE MEASURED INTERVAL IS THE SOURCE'S OWN ACCESS, not the pipeline around it: a source that takes 5 millis to
     * answer is timed at 5 millis, so moving the clock outward (before the pre hooks) would fail this case. A Java
     * case, as no mtron makes a space's own read slow.
     */
    @Test
    default void testAnalQTimesTheAccessItself() {
        final Space space = this.analQSpace();
        QProc.Layer.read(space, this.analQBaseURI(), () -> {
            CommonUtil.sleepThread(5);
            return jnt(1);
        });
        final long max = Analyzer.Helper.analysis(space.analq()).at(uri("read")).asRec().at(uri("max")).intValue();
        assertTrue(max >= 5_000_000L, "the access's own 5ms, not the hooks around it, is what the timer holds: " + max);
    }
}
