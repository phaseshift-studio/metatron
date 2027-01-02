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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.opentest4j.MultipleFailuresError;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.TestData;
import studio.phaseshift.metatron.isa.m.db.vec.MatrixProduct;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.PartitionReport;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.ReplicaHistory;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Compiler;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.BasicCompiler;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.Assigner;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.structure.BasicStructureCompiler;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.isa.m.mach.network.layoutInstSet.checkLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mInstSet.SUM_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID;
import static studio.phaseshift.metatron.isa.m.db.vec.vecInstSet.DOT_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_DECISION_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * The menu in Ring Theoretic Distributed Structures. Subclasses choose how the two peers are reached.
 */
public abstract class AbstractDistributedStructuresTest extends AbstractMetatronTest {

    private static final String MESA = "mesa_ridge=>[name=>'Mesa Ridge',temp=>18,wind_kph=>12.5,raining=>false,readings=>{16,17,18}]";
    private static final String TAOS = "taos=>[name=>'Taos',temp=>23,wind_kph=>4.5,raining=>true,readings=>{21,22,23}]";
    private static final String SANTA_FE = "santa_fe=>[name=>'Santa Fe',temp=>18,wind_kph=>8.0,raining=>false,readings=>{15,16,18}]";
    private static final String NVIDIA = "nvidia_blackwell=>[name=>'NvidiaBlackwell',temp=>32,wind_kph=>96.0,raining=>false,readings=>{30,31,32}]";
    private static final String ROWS_AND_NESTED = "[</data/new/#>=>[[/data/new/" + MESA + ",/data/new/" + TAOS
            + ",/data/new/" + SANTA_FE + ",/data/new/" + NVIDIA + "],[/data/new=>[" + MESA + "," + TAOS + "," + SANTA_FE + "," + NVIDIA + "]]]]";

    private static final String STATION_ROWS = "[</data/weather/#>=>[[/data/weather=>[" + MESA + "]],[/data/weather=>[" + TAOS
            + "," + SANTA_FE + "," + NVIDIA + "]]]]";
    private static final String SPLIT_STATIONS = "[</data/new/#>=>["
            + "[/data/new/mesa_ridge=>[name=>'Mesa Ridge',wind_kph=>12.5],/data/new/taos=>[name=>'Taos',wind_kph=>4.5],"
            + "/data/new/santa_fe=>[name=>'Santa Fe',wind_kph=>8.0],/data/new/nvidia_blackwell=>[name=>'NvidiaBlackwell',wind_kph=>96.0]],"
            + "[/data/new/mesa_ridge=>[temp=>18,raining=>false,readings=>{16,17,18}],/data/new/taos=>[temp=>23,raining=>true,readings=>{21,22,23}],"
            + "/data/new/santa_fe=>[temp=>18,raining=>false,readings=>{15,16,18}],/data/new/nvidia_blackwell=>[temp=>32,raining=>false,readings=>{30,31,32}]]]]";
    private static final String WEATHER_REFERENCES = "[</data/new/#>=>[[/data/new=>[mesa_temp=>!*<//0/data/weather/mesa_ridge/temp>]],"
            + "[/data/new=>[taos_wind=>!*<//1/data/weather/taos/wind_kph>]]]]";

    private static final String POINT_SHARES = "[</data/new/#>=>[[/data/new/station=>[temp=>{2}18]],[/data/new/station=>[temp=>{3}18]]]]";

    private static final String FOUR_ENTRIES = "[/data/new/1=>1,/data/new/2=>2,/data/new/3=>3,/data/new/4=>4]";
    private static final String REPLICATED = "[</data/new/#>=>[" + FOUR_ENTRIES + "," + FOUR_ENTRIES + "]]";
    private static final String PARTITIONED = "[</data/new/#>=>[[/data/new/1=>1,/data/new/2=>2],[/data/new/3=>3,/data/new/4=>4]]]";
    private static final String PACKED_ROWS = "/data/new/ar/0=>[1,2,3],/data/new/ar/1=>[4,5,6],/data/new/bc/0=>[7,9,11]";
    private static final String PACKED_LOCAL = "[</data/new/#>=>[[" + PACKED_ROWS + ",/data/new/bc/1=>[8,10,12]],[=>]]]";
    private static final String PACKED_SPLIT = "[</data/new/#>=>[[" + PACKED_ROWS + "],[/data/new/bc/1=>[8,10,12]]]]";

    private static final String JOIN_LAYOUT = "[</data/new/#>=>[[/data/new/temps=>[mesa_ridge=>18,taos=>23,santa_fe=>18]],"
            + "[/data/new/bands=>[18=>cool,32=>hot],/data/new/warm=>[?>18=>warm]]]]";

    private static final String TAOS_LAYOUT = "[</data/new/#>=>[[/data/new/taos=>[temp=>23,wind_kph=>4.5]],"
            + "[/data/new=>[taos=>[temp=>23,wind_kph=>4.5]]]]]";
    private static final String STATION_PATHS = "*<//0/data/new/paths>";
    private static final String REMOVE_MESA = ".plus({-1}</data/weather/mesa_ridge/temp>)";
    private static final String RESTORE_MESA = ".plus(</data/weather/mesa_ridge/temp>)";

    private static final String SCAN_STATIONS = "[mesa_ridge=>[temp=>18],santa_fe=>[temp=>18],taos=>[temp=>23]]";
    private static final String SEED_SCAN = """
            //0/data/new/mesa_ridge -> [temp=>18];
            //0/data/new/santa_fe -> [temp=>18];
            //0/data/new/taos -> [temp=>23];
            //1/data/new/taos -> [temp=>23]
            """;
    private static final String SCAN_LAYOUT = "[</data/new/#>=>[[/data/new/mesa_ridge=>[temp=>18],/data/new/santa_fe=>[temp=>18],/data/new/taos=>[temp=>23]],"
            + "[/data/new/taos=>[temp=>23]]]]";
    private static final String SHARED_TEMPERATURE = "[mesa_ridge=>//0/data/new/mesa_ridge,santa_fe=>//0/data/new/mesa_ridge,taos=>//1/data/new/taos]";
    private static final String ONE_OWNER = "[mesa_ridge=>//0/data/new/mesa_ridge,santa_fe=>//0/data/new/santa_fe,taos=>//0/data/new/taos]";
    private static final String WRONG_TAOS = "[mesa_ridge=>//0/data/new/mesa_ridge,santa_fe=>//0/data/new/mesa_ridge,taos=>//0/data/new/mesa_ridge]";

    private static PeerCluster cluster;

    protected static void startPeers(final PeerCluster.Builder peers) {
        final String boot = "src/test/resources/boot/space/weather/peer.boot.mtron";
        // A join at one owner can read its other operand from the other owner.
        cluster = peers.bootAll(boot).interconnect().prefixes(f("//0"), f("//1")).create();
        // A wildcard read asks each peer for its own share, so the peers must recognize their names too.
        final Rec names = rec(uri("//0"), uri(cluster.node(1).authority().origin()),
                              uri("//1"), uri(cluster.node(2).authority().origin()));
        cluster.nodes().forEach(peer -> peer.to(names, f("::net/prefix")));
        Machine.Helper.evaluate(new File(boot));
        Machine.Helper.evaluate(new File("docs/articles/data/grph_build.mtron"));
        Machine.evaluate("import(/test/layout)");
        cluster.scriptAll("import(/test/layout)");
        Machine.evaluate("load_weather()");
    }

    private Obj savedSelector;

    @BeforeEach
    void rememberSelector() {
        this.savedSelector = Machine.current().compiler().decider().atDirect("apply");
    }

    @AfterEach
    void clearNewData() {
        Machine.current().compiler().decider().jvm().put(uri("apply"), this.savedSelector);
        // Row-wise layouts store descendants separately. Expand # at each peer so it stays out of MQTT publish topics.
        cluster.nodes().forEach(peer -> checkEquality(LOG, noobj(), peer.eval(Machine.parse("/data/new/# -> noobj")), true));
        Machine.evaluate("@::mem/space/data/route >>= [/data/new=>none,/data/new/+=>none,/data/new/+/name=>none,/data/new/+/temp=>none]");
        // With the fixture routes removed, clear the coordinator's separately stored entries too.
        Machine.evaluate("/data/new/# -> noobj");
        checkCodeParseApply(LOG, "</data/new/#>.stored()", "[=>]");
        cluster.nodes().forEach(peer -> peer.eval(Machine.parse("@::mem/space/data/route >>= [/data/new=>none]")));
        checkCodeParseApply(LOG, "*<//0/data/new>", "noobj");
        checkCodeParseApply(LOG, "*<//1/data/new>", "noobj");
    }

    @AfterAll
    static void stopPeers() {
        Machine.current().memory().removeSpace(f("::mem/space/data"));
        if (null != cluster)
            cluster.close();
    }

    @TestData({"//0/data/new/a -> 7", "//1/data/new/a -> 11"})
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "/data/new/a    % [</data/new/#>=>[[/data/new/a=>7],[/data/new/a=>11]]]",
            "//0/data/new/a % [</data/new/#>=>[[/data/new/a=>7],[/data/new/a=>11]]]"
    })
    void testLaneReferencesReadTheirOwnersFromHome(final String laneRead, final String layout) {
        checkLayout(cluster, layout);
        final Report report = new Report();
        Machine.current().compiler().apply(str("from(<//{0,1}" + laneRead + ">).count()"), report);
        final Rec visit = report.observations().jvm().stream().map(Obj::asRec)
                .filter(event -> uri("lanes").equals(event.atDirect("stage"))).findFirst().orElseThrow();
        final var refs = visit.atDirect("data/references").lstValue();
        checkEquality(LOG, jnt(refs.size()), jnt(2), true);
        for (final Obj entry : refs) {
            final Rec lane = entry.asRec();
            final Obj owner = lane.atDirect("place").asInst().arg(0);
            final Obj address = lane.atDirect("from").asInst().arg(0);
            checkEquality(LOG, uri(address.uriValue().origin()), owner, true);
            checkEquality(LOG, uri(address.uriValue().localize()), uri(laneRead), true);
            if (!laneRead.startsWith("//"))
                checkEquality(LOG, lane.at("from"), jnt(owner.equals(uri(cluster.node(1).authority().origin())) ? 7 : 11), true);
        }
    }

    /**
     * AN UPDATE CROSSES THE WIRE AS CODE (Machine.Helper#update): {@code <//0/x?update> -> |plus(2)} ships plus(2) to
     * //0, which applies it to its own slot, {@code _} bound there, and answers; the slot never comes home to change.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "//0/data/new/u -> 5; <//0/data/new/u?update> -> |plus(2); *//0/data/new/u   % 7",
            "//0/data/new/v -> 5; <//0/data/new/v?update> -> |plus(_); *//0/data/new/v   % 10",
            // a code that ran on nothing at the far side would arrive as its answer there (count() as 0): it crosses blocked
            "//1/data/new/w -> {42,43,44}; <//1/data/new/w?update> -> |count()            % 3",
            "//1/data/new/x -> 5; <//1/data/new/x?update> -> |count()                     % 1",
            "//1/data/new/y -> 5; <//1/data/new/y?update> -> |count(); *//1/data/new/y   % 5",
            // an anchored statement runs at the peer that stores its address (at_move), so the update's reads are that
            // peer's, and the next statement runs here again
            "//1/data/new/aq -> 100; //1/data/new/ar -> 5; @//1/data/new/ar >>= +(*/data/new/aq); *//1/data/new/ar % 105",
            "vat -> 7; //1/data/new/as -> 5; @//1/data/new/as >>= +2; *vat                % 7",
            // a replace that names its condition holds at the peer
            "//0/data/new/m -> 5; <//0/data/new/m?replace=min> -> 3; *//0/data/new/m     % 3",
            "<//0/data/new/c?replace=noobj> -> 1; <//0/data/new/c?replace=noobj> -> 2; *//0/data/new/c % 1",
    })
    void testAnUpdateIsAppliedAtThePeer(final String code, final String expected) {
        checkCodeParseApply(LOG, code.trim(), expected.trim());
    }

    /**
     * A PEER'S RELATIVE URI IS THE PEER'S (§8; Marko, 2026-12-21: "//1:::fs:asfas ... has to be 3"): //1:::x is variable
     * x on //1's root machine, which is sent localized (:::x) and which //1 reads and writes with its root machine
     * current, so it is never this machine's x nor another peer's. An anchored statement on one runs at the peer
     * (at_move), so its reads are the peer's variables: 100 + 5, where read here it would be 1 + 5.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "<//1:::rv> -> 5; *<//1:::rv>                                                       % 5",
            "rw -> 7; <//1:::rw> -> 5; *rw                                                       % 7",
            "<//0:::rnone> -> 5; *<//1:::rnone>                                                 % noobj",
            "rt -> 1; <//1:::rt> -> 100; <//1:::rs> -> 5; @<//1:::rs> >>= +(*rt); *<//1:::rs> % 105",
    })
    void testAPeersRelativeUriIsThePeers(final String code, final String expected) {
        checkCodeParseApply(LOG, code.trim(), expected.trim());
    }

    /**
     * A MERGE KEEPS EVERY PART OF A KEY (Machine.Helper#merge): two writes of one vertex's adjacency, placed by a hash
     * route, both stay at its owner, where a write keeps the last (the partq cut that lost vertex 536's edges).
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "@::mem/space/data/route >>= +[/data/new=>hash(<//{0,1}/data/new>)]; </data/new/?merge> -> [k=>{1,2},j=>{9}]; "
                    + "</data/new/?merge> -> [k=>{3}]; */data/new/k.count()   % 3",
    })
    void testAMergeKeepsEveryPartAtItsOwner(final String code, final String expected) {
        checkCodeParseApply(LOG, code.trim(), expected.trim());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "copies   % 100 % false % single_owner % " + REPLICATED,
            "copies   % 1   % false % local % " + REPLICATED,
            "parts    % 100 % false % multiple_owners % " + PARTITIONED,
            "mismatch % 100 % false % local % " + PARTITIONED,
            "copies   % 0   % true  % single_owner % " + REPLICATED,
            "parts    % 0   % true  % multiple_owners % " + PARTITIONED,
            "mismatch % 0   % true  % local % " + PARTITIONED,
    })
    void testAddressedSumDecision(final String fixture, final int home, final boolean distributed, final String mode, final String layout) {
        final Machine machine = Machine.current();
        final boolean copies = "copies".equals(fixture);
        final boolean mismatch = "mismatch".equals(fixture);
        final String path = "/data/new";
        final String places = "<//{0,1}/data/new>";
        if (copies || mismatch)
            Machine.evaluate("@::mem/space/data/route >>= +[/data/new=>" + (copies ? places : "hash(" + places + ")") + "]");
        for (int n = 1; n <= 4; n++) {
            if (mismatch) Machine.write(f(path + "/" + n), jnt(n));
            else {
                cluster.node(n <= 2 ? 1 : 2).to(jnt(n), f(path + "/" + n));
                if (copies) cluster.node(n <= 2 ? 2 : 1).to(jnt(n), f(path + "/" + n));
            }
        }
        checkLayout(cluster, layout);
        final Compiler compiler = mismatch ? compilerClaimingCopies(machine.compiler().structure().assigner()) : new BasicCompiler();
        if (distributed) compiler.decider().policy(uri("distributed"));
        final Obj address = uri((copies || mismatch ? "" : "//{0,1}") + path + "/+");
        final Rec lane = rec("dispatch_ns", jnt(1), "read_ns", jnt(1), "sum_ns", jnt(1), "return_ns", jnt(1));
        final Rec owners = rec(uri(cluster.node(1).authority().origin()), lane, uri(cluster.node(2).authority().origin()), lane);
        final Report report = new Report();
        if (!distributed) report.sumEstimates(address, rec("local", rec("read_ns", jnt(home), "sum_ns", jnt(1)),
                "owners", owners, "combine_ns", jnt(1)));
        final String query = "from?int{*}<=(<" + address.uriValue() + ">).sum()";
        final Code compiled = compiler.apply(str(query), report);
        checkEquality(LOG, report.selection().atDirect("mode"), uri(mode), true);
        final var lanes = report.selection().atDirect("lanes").lstValue();
        checkEquality(LOG, jnt(lanes.size()), jnt("multiple_owners".equals(mode) ? 2 : 1), true);
        for (final Obj task : lanes) {
            final Obj place = task.asRec().atDirect("place");
            final Obj target = task.asRec().atDirect("ref").asInst().arg(0);
            if (uri("~").equals(place)) checkEquality(LOG, target, address, true);
            else checkEquality(LOG, uri(target.uriValue().origin()), place, true);
        }
        if (!"local".equals(mode)) checkSumCuts(compiled, mode, report.selection().atDirect("choice"));
        checkEquality(LOG, machine.processor().apply(compiled).apply(noobj()), jnt(10), true);
        if (distributed && !mismatch) {
            final var decider = machine.compiler().decider();
            final Obj previous = decider.policy();
            final Report evaluation = new Report();
            try {
                decider.policy(uri("distributed"));
                checkEquality(LOG, evaluation.within(() -> Machine.evaluate(query)), jnt(10), true);
                checkEquality(LOG, evaluation.selection().atDirect("mode"), uri(mode), true);
                // The typer records the emitted program independently of the decider's candidate descriptions.
                final Code emitted = evaluation.observations().lstValue().stream().map(Obj::asRec)
                        .filter(visit -> uri("typer").equals(visit.atDirect("stage"))).findFirst().orElseThrow()
                        .atDirect("result").asCode();
                checkSumCuts(emitted, mode, evaluation.selection().atDirect("choice"));
            } finally {
                decider.policy(previous);
            }
        }
    }

    private static void checkSumCuts(final Code program, final String mode, final Obj choice) {
        final List<Inst> insts = program.insts();
        final boolean partitioned = "multiple_owners".equals(mode);
        assertEquals(partitioned ? 2 : 1, insts.size(), program.toString());
        final Inst first = insts.getFirst();
        final List<Obj> cuts;
        if (partitioned) {
            assertEquals(BRANCH_INST_TID, first.tid().basePath());
            assertEquals(SUM_INST_TID, insts.getLast().tid().basePath());
            cuts = first.args().lstValue();
        } else {
            cuts = List.of(first);
        }
        final Set<fURI> peers = Set.of(cluster.node(1).authority().origin(), cluster.node(2).authority().origin());
        final Set<fURI> expected = partitioned ? peers : Set.of(choice.uriValue());
        assertEquals(expected.size(), cuts.size());
        final Set<fURI> destinations = new HashSet<>();
        for (final Obj obj : cuts) {
            final Inst cut = obj.asInst();
            assertEquals(CUT_INST_TID, cut.tid().basePath());
            final fURI target = cut.arg(0).uriValue();
            assertEquals("0", target.q("hop"));
            destinations.add(target.origin());
            assertEquals(SUM_INST_TID, cut.arg(1).asCode().insts().getLast().tid().basePath());
        }
        assertEquals(expected, destinations);
        assertTrue(peers.containsAll(destinations), () -> "unexpected cut destinations " + destinations);
    }

    private static Compiler compilerClaimingCopies(final Assigner delegate) {
        class Copies extends Component.Base implements Assigner {
            Copies() { super(mutableMap(delegate.jvm()), delegate.tid(), null); }
            public Rec apply(final Obj read) { return delegate.apply(read); }
            public Rec placement(final fURI address) { return delegate.placement(address); }
            public Obj route(final fURI address) { return uri("//{0,1}/data/new"); }
        }
        return new BasicCompiler(mutableMap(uri("structure"),
                new BasicStructureCompiler(mutableMap(uri("assigner"), new Copies()), null)), null);
    }

    /** Each station lives on one peer. The routed read collects the requested stations from both peers. */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "*<//0/data/weather/mesa_ridge/temp>       % 18 % " + STATION_ROWS,
            "*<//1/data/weather/mesa_ridge/temp>       % noobj % " + STATION_ROWS,
            "*<//1/data/weather/taos/wind_kph>         % 4.5 % " + STATION_ROWS,
            "*<//0/data/weather/taos/wind_kph>         % noobj % " + STATION_ROWS,
            "*/data/weather/+/temp                   % {{2}18,23,32} % " + STATION_ROWS,
            "*</data/weather/+/temp:T>                % {mesa_ridge=>[T=>temp=>18],taos=>[T=>temp=>23],santa_fe=>[T=>temp=>18],nvidia_blackwell=>[T=>temp=>32]} % " + STATION_ROWS,
            "*</data/weather/+/{name:N,temp:T}> % {mesa_ridge=>[N=>name=>'Mesa Ridge',T=>temp=>18],taos=>[N=>name=>'Taos',T=>temp=>23],santa_fe=>[N=>name=>'Santa Fe',T=>temp=>18],nvidia_blackwell=>[N=>name=>'NvidiaBlackwell',T=>temp=>32]} % " + STATION_ROWS,
            "*<{//0/data/weather/mesa_ridge/temp:A,//1/data/weather/taos/wind_kph:B}> % {A=>[data=>[weather=>[mesa_ridge=>[temp=>18]]]],B=>[data=>[weather=>[taos=>[wind_kph=>4.5]]]]} % " + STATION_ROWS,
            "*<{//0/data/weather/mesa_ridge/temp:A,//1/data/weather/taos/wind_kph:B}>.count() % 2 % " + STATION_ROWS,
            "*</data/weather/+/{name:N,temp:T}>.count() % 4 % " + STATION_ROWS,
            "*</data/weather/+:S/temp>.count()        % 4 % " + STATION_ROWS,
            "*</data/weather/+:S/temp>.rng().rshift(S).rng()          % {{2}18,23,32} % " + STATION_ROWS,
            "*/data/weather/santa_fe/name            % 'Santa Fe' % " + STATION_ROWS,
            "*/data/weather/nvidia_blackwell/wind_kph % 96.0 % " + STATION_ROWS,
            "*/data/weather/nvidia_blackwell/raining  % false % " + STATION_ROWS,
            "*</data/weather/{mesa_ridge,taos}/temp> % {18,23} % " + STATION_ROWS,
            "*</data/weather/{mesa_ridge,taos}/readings> % {16,17,18,21,22,23} % " + STATION_ROWS,
    })
    void testWeatherPlacement(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    @TestData({
            "@::mem/space/data/route >>= +[/data/new=>hash(<//{0,1}/data/new>)]",
            "</data/new/field:A> -> 17"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "*</data/new/field%3AA>   | 17 | [</data/new/#>=>[[</data/new/field:A>=>17],[=>]]]",
            "*</data/new/+:VALUE>    | <field%3AA>=>[VALUE=>17] | [</data/new/#>=>[[</data/new/field:A>=>17],[=>]]]",
    })
    void testLiteralTagPlacement(final String code, final String expected, final String layout) {
        checkLayout(cluster, layout);
        checkCodeParseApply(LOG, code, expected);
    }

    /** Factoring common path segments must preserve each branch and allow an individual branch to be canceled. */
    @TestData({
            "@::mem/space/data/route >>= +[/data/new=>hash(<//{0,1}/data/new>)]",
            "/data/new -> [mesa_temp=>!*<//0/data/weather/mesa_ridge/temp>,taos_wind=>!*<//1/data/weather/taos/wind_kph>]"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "</a/b/d> + </a/c/d>                 % </a/{b,c}/d> % " + WEATHER_REFERENCES,
            "</a/b> + </c/d>                     % </{a/b,c/d}> % " + WEATHER_REFERENCES,
            "</a/{b,c}/d> + {-1}</a/c/d>         % </a/b/d> % " + WEATHER_REFERENCES,
            "</data/new/mesa_temp>.plus(</data/new/taos_wind>).*_                        % {18,4.5} % " + WEATHER_REFERENCES,
            "</data/new/{mesa_temp,taos_wind}>.plus({-1}</data/new/taos_wind>).*_       % 18 % " + WEATHER_REFERENCES,
            "</data/new/{mesa_temp,taos_wind}>.plus({-1}</data/new/mesa_temp>).*_       % 4.5 % " + WEATHER_REFERENCES,
    })
    void test_A_prefix_suffix_compression(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    /**
     * Compare station rows stored separately on peer 0 with the same rows stored as one record on peer 1.
     * Both layouts must answer the same leaf, wildcard column, and missing column reads.
     * Point aggregation bulks Mesa Ridge and Santa Fe's two temperatures of 18 into {@code {2}18}.
     */
    @TestData({
            "@::mem/space/data/route >>= +[/data/new=><//{0,1}/data/new>]",
            "*/data/weather/mesa_ridge.to(//0/data/new/mesa_ridge)",
            "*/data/weather/taos.to(//0/data/new/taos)",
            "*/data/weather/santa_fe.to(//0/data/new/santa_fe)",
            "*/data/weather/nvidia_blackwell.to(//0/data/new/nvidia_blackwell)",
            "*/data/weather.to(//1/data/new)"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "*<//0/data/new/mesa_ridge/temp> % *<//1/data/new/mesa_ridge/temp> % 18 % " + ROWS_AND_NESTED,
            "*<//0/data/new/taos/wind_kph>   % *<//1/data/new/taos/wind_kph>   % 4.5 % " + ROWS_AND_NESTED,
            "*<//0/data/new/taos/readings>   % *<//1/data/new/taos/readings>   % {21,22,23} % " + ROWS_AND_NESTED,
            "*<//0/data/new/+/temp>          % *<//1/data/new/+/temp>          % {{2}18,23,32} % " + ROWS_AND_NESTED,
            "*<//0/data/new/+/humidity>      % *<//1/data/new/+/humidity>      % noobj % " + ROWS_AND_NESTED,
    })
    void test_B_layout_invariant_views(final String rows, final String nested, final String expected, final String layout) {
        checkCodeParseApply(LOG, rows, expected);
        checkCodeParseApply(LOG, nested, expected);
        checkLayout(cluster, layout);
    }

    /**
     * Split the station records by field. Hop-zero reads must see the names only on peer 0 and the
     * temperatures only on peer 1. The routed read must still reconstruct every station, and a named
     * traversal through Taos must give the same relation before and after the split.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "from?hop=0(//1/data/weather/taos/{name,temp})     % {'Taos',23} % " + STATION_ROWS,
            "from?hop=0(//0/data/weather/taos/{name,temp})     % noobj % " + STATION_ROWS,
            "*</data/weather/taos/{name:N,temp:T}>             % taos=>[N=>name=>'Taos',T=>temp=>23] % " + STATION_ROWS,
            "split_weather().eq(*/data/weather)                % true % " + SPLIT_STATIONS,
            "split_weather(); from?hop=0(//0/data/new/+/name)  % {'Mesa Ridge','Taos','Santa Fe','NvidiaBlackwell'} % " + SPLIT_STATIONS,
            "split_weather(); from?hop=0(//1/data/new/+/name)  % noobj % " + SPLIT_STATIONS,
            "split_weather(); *?hop=0(//1/data/new/+/name)     % noobj % " + SPLIT_STATIONS,
            "split_weather(); from?hop=0(//0/data/new/+/temp)  % noobj % " + SPLIT_STATIONS,
            "split_weather(); from?hop=0(//1/data/new/+/temp)  % {{2}18,23,32} % " + SPLIT_STATIONS,
            "split_weather(); *</data/new/taos/{name:N,temp:T}> % taos=>[N=>name=>'Taos',T=>temp=>23] % " + SPLIT_STATIONS,
    })
    void test_C_colocation_and_dislocation(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    @Test
    void test_C_namedArmReferences() {
        Machine.evaluate("split_weather()");
        final Rec arrangement = Machine.current().compiler().structure().apply(uri("/data/new/taos/{name:N,temp:T}"));
        checkEquality(LOG, jnt(arrangement.atDirect("parts").asLst().count()), jnt(1), true);
        final List<Obj> references = arrangement.atDirect("references").lstValue();
        checkEquality(LOG, jnt(references.size()), jnt(2), true);
        final Rec values = rec();
        for (final Obj entry : references) {
            final Rec arm = entry.asRec();
            final fURI source = arm.atDirect("source").uriValue();
            final boolean name = source.equals(f("/data/new/taos/name:N"));
            final var peer = cluster.node(name ? 1 : 2);
            checkEquality(LOG, arm.atDirect("place"), uri(peer.authority().origin()), true);
            final Obj read = arm.atDirect("from");
            checkEquality(LOG, read.asInst().arg(0), uri(name ? "/data/new/taos/name?hop=0" : "/data/new/taos/temp?hop=0"), true);
            values.jvm().put(uri(source), peer.from(read.asInst().arg(0).uriValue()));
        }
        checkEquality(LOG, values, rec("/data/new/taos/name:N", str("Taos"), "/data/new/taos/temp:T", jnt(23)), true);
        checkCodeParseApply(LOG, "*</data/new/taos/{name:N,temp:T}>", "taos=>[N=>name=>'Taos',T=>temp=>23]");
    }

    /** Fold each peer's local temperatures and compare the combined result with the routed sum. */
    @ParameterizedTest
    @CsvSource(delimiter = '%', quoteCharacter = '"', value = {
            "branch(<//0>=>from?hop=0(/data/weather/+/temp).sum()) % 18 % " + STATION_ROWS,
            "branch(<//1>=>from?hop=0(/data/weather/+/temp).sum()) % 73 % " + STATION_ROWS,
            "branch(<//0>=>from?hop=0(/data/weather/+/temp).sum(),<//1>=>from?hop=0(/data/weather/+/temp).sum()).sum()   % 91 % " + STATION_ROWS,
            "*/data/weather/+/temp.sum() % 91 % " + STATION_ROWS,
            // at a place, //local is the place: its routed data is its own part
            "move(<//0>)..*//local/data/weather/+/temp.sum() % 18 % " + STATION_ROWS,
            "move(<//1>)..*//local/data/weather/+/temp.sum() % 73 % " + STATION_ROWS,
            "{move(<//{0,1}>).*//local/data/weather/+/temp.sum()}.sum() % 91 % " + STATION_ROWS,
            "0.move(<//0>).plus(*//local/data/weather/+/temp.sum()).move(<//1>).plus(*//local/data/weather/+/temp.sum()) % 91 % " + STATION_ROWS,
            "split_weather(); branch(<//0>=>from?hop=0(/data/new/+/temp).sum(),<//1>=>from?hop=0(/data/new/+/temp).sum()).sum() % 91 % " + SPLIT_STATIONS,
            "split_weather(); branch(<//0>=>from?hop=0(/data/new/+/temp).sum()) % 0 % " + SPLIT_STATIONS,
            "split_weather(); branch(<//1>=>from?hop=0(/data/new/+/temp).sum()) % 91 % " + SPLIT_STATIONS,
            "split_weather(); */data/new/+/temp.sum() % 91 % " + SPLIT_STATIONS,
    })
    void test_D_data_local_shard_and_routed_fiber(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    /** Write through //local at a place: a routed address is received in the place's own store, wherever its key is placed. */
    @Test
    void test_E_local_writes() {
        final String taosHere = "[</data/weather/#>=>[[/data/weather=>[" + MESA + ",taos=>[wind_kph=>1.5]]],[/data/weather=>[" + TAOS
                + "," + SANTA_FE + "," + NVIDIA + "]]]]";
        checkCodeParseApply(LOG, "move(<//0>)..1.5.to(//local/data/weather/taos/wind_kph)", "1.5");
        checkLayout(cluster, taosHere);
        checkCodeParseApply(LOG, "//0/data/weather/taos -> noobj", "noobj");
        checkLayout(cluster, STATION_ROWS);
    }

    /** Read the physical copies before replication, with Taos present on both peers, and after removal. */
    @Test
    void test_E_replicated_reads() {
        final String physicalReads = "branch(<//0>=>from?hop=0(/data/new/+/temp),<//1>=>from?hop=0(/data/new/+/temp))";
        checkCodeParseApply(LOG, "split_weather(); " + physicalReads + ".sum()", "91");
        checkCodeParseApply(LOG, physicalReads + ".sup()", "32");
        checkLayout(cluster, SPLIT_STATIONS);

        checkCodeParseApply(LOG, "*/data/new/taos/temp.to(//0/data/new/taos/temp)", "23");
        checkCodeParseApply(LOG, "from?hop=0(//0/data/new/taos/temp)", "23");
        checkCodeParseApply(LOG, "from?hop=0(//1/data/new/taos/temp)", "23");
        checkLayout(cluster, "[/data/new/taos=>[[/data/new/taos=>[name=>'Taos',wind_kph=>4.5,temp=>23]],[/data/new/taos=>[temp=>23,raining=>true,readings=>{21,22,23}]]]]");
        checkCodeParseApply(LOG, physicalReads + ".sum()", "114");
        checkCodeParseApply(LOG, physicalReads + ".sup()", "32");

        checkCodeParseApply(LOG, "//0/data/new/taos/temp -> noobj", "noobj");
        checkLayout(cluster, SPLIT_STATIONS);
        checkCodeParseApply(LOG, "from?hop=0(//0/data/new/taos/temp)", "noobj");
        checkCodeParseApply(LOG, physicalReads + ".sum()", "91");
        checkCodeParseApply(LOG, physicalReads + ".sup()", "32");
    }

    /**
     * Take the converse of a record in which two keys share a value. Looking up that value in the
     * converse must return both original keys, and a second converse must restore the original record.
     */
    @Test
    void test_F_inverted_index() {
        Machine.evaluate("split_weather()");
        checkLayout(cluster, SPLIT_STATIONS);
        final Rec temperatures = rec();
        for (final Obj key : Machine.evaluate("*/data/weather.dom()").stream().toList()) {
            final fURI traversal = f("/data/new").extend(key.uriValue()).extend("temp:T");
            final Rec arrangement = Machine.current().compiler().structure().apply(uri(traversal));
            final List<Obj> references = arrangement.atDirect("references").lstValue();
            checkEquality(LOG, jnt(references.size()), jnt(1), true);
            final Rec arm = references.getFirst().asRec();
            checkEquality(LOG, arm.atDirect("source"), uri(traversal), true);
            checkEquality(LOG, arm.atDirect("place"), uri(cluster.node(2).authority().origin()), true);
            temperatures.jvm().put(key, cluster.node(2).from(arm.atDirect("from").asInst().arg(0).uriValue()));
        }
        checkEquality(LOG, temperatures, Machine.evaluate("[mesa_ridge=>18,taos=>23,santa_fe=>18,nvidia_blackwell=>32]"), true);
        final Obj index = Machine.parse("conv()").apply(temperatures);
        checkEquality(LOG, Machine.parse("rshift(18)").apply(index), Machine.evaluate("{mesa_ridge,santa_fe}"), true);
        checkEquality(LOG, Machine.parse("conv()").apply(index), temperatures, true);
    }

    /**
     * Multiply two records whose values and keys partially match. Each match must retain its middle
     * vertex in the resulting traversal. A predicate key must admit exactly the values it accepts.
     */
    @TestData({
            "//0/data/new/temps -> [mesa_ridge=>18,taos=>23,santa_fe=>18]",
            "//1/data/new/bands -> [18=>cool,32=>hot]",
            "//1/data/new/warm -> [?>18=>warm]"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*<//0/data/new/temps> * *<//1/data/new/bands> % [mesa_ridge=>[18=>cool],santa_fe=>[18=>cool]] % " + JOIN_LAYOUT,
            "*<//0/data/new/temps> * *<//1/data/new/warm>  % [taos=>[23=>warm]]                             % " + JOIN_LAYOUT
    })
    void test_G_equi_join_and_where(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    /**
     * Fold an edge bag into outgoing and incoming adjacency records. Split edges of the same vertex
     * across peers and verify that adding the partial records reconstructs each whole adjacency record.
     */
    @Disabled("menu row H awaits test cases")
    @Test
    void test_H_adjacency_list_colocation() {
    }

    /**
     * On an acyclic graph, compare the two-hop record span with two successive steps. The positive
     * closure must contain traversals of every reachable positive length and terminate at the leaves.
     */
    @Disabled("menu row I awaits test cases")
    @Test
    void test_I_n_hop_traversal_and_transitive_closure() {
    }

    /**
     * Multiply two edge relations with two distinct traversals between the same endpoints. Contracting
     * the middle vertices must yield one endpoint relation with coefficient two.
     */
    @TestData({
            "//0/data/new/left -> {sum=>owner_history,sum=>peer_history}",
            "//1/data/new/right -> {owner_history=>single_owner,peer_history=>single_owner}",
            "from?hop=0(//0/data/new/left).to?<=rel{*}(/data/new/left_matrix)",
            "from?hop=0(//1/data/new/right).to?<=rel{*}(/data/new/right_matrix)"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "*/data/new/left_matrix * */data/new/right_matrix % {2}(sum=>single_owner)"
                    + " % //0/data/new/left = {sum=>owner_history,sum=>peer_history} | //1/data/new/right = {owner_history=>single_owner,peer_history=>single_owner} | //1/data/new/left = noobj | //0/data/new/right = noobj"
                    + " % [</data/new/#>=>[[/data/new/left=>{(sum=>owner_history),(sum=>peer_history)}],[/data/new/right=>{(owner_history=>single_owner),(peer_history=>single_owner)}]]]"
    })
    void test_J_sparse_matrix_multiplication_and_traversal_counts(final String query, final String expected, final String placement, final String layout) {
        checkPlacement(LOG, placement);
        checkLayout(cluster, layout);
        checkCodeParseApply(LOG, query, expected);
    }

    /** Pack A by row and B by column. Compare all four executable cell plans on the same physical matrices. */
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "0 % true  % single_owner % //0/data/new/ar/0 = [1,2,3] | //0/data/new/ar/1 = [4,5,6] | //0/data/new/bc/0 = [7,9,11] | //0/data/new/bc/1 = [8,10,12] | //1/data/new/+ = noobj % " + PACKED_LOCAL,
            "0 % false % local        % //0/data/new/ar/0 = [1,2,3] | //0/data/new/bc/0 = [7,9,11] | //1/data/new/+ = noobj % " + PACKED_LOCAL,
            "1 % true  % local        % //0/data/new/ar/0 = [1,2,3] | //0/data/new/ar/1 = [4,5,6] | //0/data/new/bc/0 = [7,9,11] | //1/data/new/bc/1 = [8,10,12] | //0/data/new/bc/1 = noobj | //1/data/new/ar/+ = noobj % " + PACKED_SPLIT,
    })
    void test_J_packed_matrix_product(final int lastOwner, final boolean servesDot, final String lastMode, final String placement, final String layout) {
        Machine.evaluate("import(/m/db/vec)");
        cluster.nodes().forEach(peer -> {
            peer.eval(Machine.parse("import(/m/db/vec)"));
            checkEquality(LOG, peer.eval(Machine.parse("vec::[2].dot(vec::[3])")), jnt(6), true);
        });
        final Obj a = Machine.evaluate("[[1,2,3],[4,5,6]]");
        final Obj b = Machine.evaluate("[[7,8],[9,10],[11,12]]");
        Machine.write(f("/data/new/A"), a);
        Machine.write(f("/data/new/B"), b);
        final List<PartitionReport> rows = new ArrayList<>();
        final List<PartitionReport> columns = new ArrayList<>();
        for (int i = 0; i < a.lstValue().size(); i++) {
            final Obj packed = a.lstValue().get(i);
            final fURI address = f("//0/data/new/ar/" + i);
            Machine.write(address, packed);
            rows.add(packedOperand("row", f("/data/new/A/" + i + "/+"), address, packed, servesDot));
        }
        for (int k = 0; k < b.lstValue().getFirst().lstValue().size(); k++) {
            final int index = k;
            final Obj packed = lst(b.lstValue().stream().map(line -> line.lstValue().get(index)).toList());
            final fURI address = f("//" + (k == 0 ? 0 : lastOwner) + "/data/new/bc/" + k);
            Machine.write(address, packed);
            columns.add(packedOperand("column", f("/data/new/B/+/" + k), address, packed, servesDot));
        }
        checkPlacement(LOG, placement);
        checkLayout(cluster, layout);
        final List<Obj> product = new ArrayList<>();
        for (final PartitionReport row : rows) {
            final List<Obj> values = new ArrayList<>();
            for (int k = 0; k < columns.size(); k++) {
                final PartitionReport column = columns.get(k);
                Machine.write(f("/data/new/row_report"), row);
                Machine.write(f("/data/new/column_report"), column);
                final Rec decision = Machine.evaluate("(*~::compiler/decider)./m/db/vec/inst/decide(*/data/new/row_report,*/data/new/column_report)").asRec();
                final Report report = new Report(decision.jvm(), null);
                final Rec selected = report.selection();
                final String mode = k == 0 && servesDot ? "single_owner" : lastMode;
                checkEquality(LOG, selected.atDirect("mode"), uri(mode), true);
                checkEquality(LOG, selected.atDirect("references/row"), row.ref(), true);
                checkEquality(LOG, selected.atDirect("references/column"), column.ref(), true);
                checkEquality(LOG, report.candidates().atDirect("local/cost/transferred_items"), jnt(6), true);
                checkEquality(LOG, selected.atDirect("cost/transferred_items"), jnt(mode.equals("local") ? 6 : 1), true);
                final Code execution = selected.atDirect("code").asCode();
                if (mode.equals("single_owner")) {
                    final var cut = execution.tryToInst().asInst();
                    checkEquality(LOG, uri(cut.tid().basePath()), uri(studio.phaseshift.metatron.isa.m.mach.machInstSet.CUT_INST_TID), true);
                    checkEquality(LOG, uri(cut.arg(0).uriValue().origin()), uri(cluster.node(1).authority().origin()), true);
                    final Code body = cut.arg(1).asCode();
                    checkEquality(LOG, body.insts().getFirst().arg(0), uri(row.ref().asInst().arg(0).uriValue().localize()), true);
                    checkEquality(LOG, body.insts().getLast().arg(0).asCode().insts().getFirst().arg(0),
                            uri(column.ref().asInst().arg(0).uriValue().localize()), true);
                }
                values.add(Machine.current().processor().apply(execution).apply(noobj()));
            }
            product.add(lst(values));
        }
        checkEquality(LOG, lst(product), Machine.evaluate("[[58,64],[139,154]]"), true);
        checkPlacement(LOG, placement);
        checkLayout(cluster, layout);
    }

    @Test
    void testPackedRowAndColumnAtTwoNamesForOnePeer() {
        final var peer = cluster.node(1);
        Machine.evaluate("import(/m/db/vec)");
        peer.eval(Machine.parse("import(/m/db/vec)"));
        final Obj row = Machine.evaluate("[1,2,3]");
        final Obj column = Machine.evaluate("[7,9,11]");
        final fURI origin = peer.authority().origin();
        final fURI left = origin.extend("data/new/row");
        final fURI right = origin.host("127.0.0.1").extend("data/new/column");
        Machine.write(left, row);
        Machine.write(origin.extend("data/new/column"), column);
        final Report report = MatrixProduct.decide(
                packedOperand("row", f("/A/0/+"), left, row, true),
                packedOperand("column", f("/B/+/0"), right, column, true), Machine.current().compiler().decider());
        final Rec selection = report.selection();
        checkEquality(LOG, selection.atDirect("choice"), uri(origin), true);
        checkEquality(LOG, selection.atDirect("cost/transferred_items"), jnt(1), true);
        checkEquality(LOG, Machine.current().processor().apply(selection.atDirect("code").asCode()).apply(noobj()), jnt(58), true);
    }

    private static PartitionReport packedOperand(final String category, final fURI logical, final fURI address, final Obj packed, final boolean servesDot) {
        final PartitionReport operand = new PartitionReport(address.q("hop", 0)).category(category).logicalRef(logical).observed(packed);
        if (servesDot) operand.jvm().put(uri("operation"), uri(DOT_TID));
        return operand;
    }

    @Test
    void testStandaloneCompilerLearnsFromCoordinatorExecution() {
        Machine.evaluate("@::mem/space/data/route >>= +[/data/new=><//{0,1}/data/new>]");
        Machine.write(f("/data/new/1"), jnt(7));
        final Compiler standalone = new BasicCompiler();
        standalone.decider().jvm().put(uri("policy"), uri("sum/owner_history/single_owner"));
        final var history = Machine.current().compiler().analyzer();
        final fURI probe = ReplicaHistory.probe(uri("/data/new/+"), uri("local"));
        final Obj query = str("from?int{*}<=(</data/new/+>).sum()");
        try {
            final Report cold = new Report();
            final Code compiled = standalone.apply(query, cold);
            checkEquality(LOG, cold.selection().atDirect("cost/latency_ns"), noobj(), true);
            checkEquality(LOG, Machine.evaluate(compiled), jnt(7), true);
            final Rec sample = history.analysis().atDirect(probe);
            checkEquality(LOG, sample.atDirect("count"), jnt(1), true);
            final Report warm = new Report();
            standalone.apply(query, warm);
            checkEquality(LOG, warm.selection().atDirect("cost/latency_ns"), sample.atDirect("total"), true);
            checkEquality(LOG, standalone.analyzer().analysis().atDirect(probe), noobj(), true);
        } finally {
            history.reset(probe);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "sum/{owner_history,peer_history}/single_owner    % 45 % local        % //0/data/new/+ = {1,2,3,4} | //1/data/new/+ = {1,2,3,4} % " + REPLICATED,
            "sum/{{2}owner_history,peer_history}/single_owner % 40 % single_owner % //0/data/new/+ = {1,2,3,4} | //1/data/new/+ = {1,2,3,4} % " + REPLICATED,
    })
    void testReplicatedSumHistory(final String policy, final int eastCost, final String mode, final String placement, final String layout) {
        Machine.evaluate("@::mem/space/data/route >>= +[/data/new=><//{0,1}/data/new>]");
        for (int n = 1; n <= 4; n++) Machine.write(f("/data/new/" + n), jnt(n));
        checkPlacement(LOG, placement);
        checkLayout(cluster, layout);
        final Machine machine = Machine.current();
        final Compiler compiler = machine.compiler();
        final Obj read = uri("/data/new/+");
        final Obj east = uri(cluster.node(1).authority().origin());
        final Obj west = uri(cluster.node(2).authority().origin());
        final Obj local = uri("local");
        final var analyzer = compiler.analyzer();
        final var localProbe = ReplicaHistory.probe(read, local);
        final var eastProbe = ReplicaHistory.probe(read, east);
        final var westProbe = ReplicaHistory.probe(read, west);
        final Obj previous = compiler.decider().jvm().put(uri("policy"), uri(policy));
        try {
            final String query = "from?int{*}<=(</data/new/+>).sum()";
            final Report cold = new Report();
            compiler.apply(str(query), cold);
            checkEquality(LOG, cold.selection().atDirect("choice"), local, true);
            checkEquality(LOG, cold.selection().at("cost/latency_ns"), noobj(), true);
            analyzer.record(localProbe, 42);
            analyzer.record(eastProbe, 20).record(eastProbe, 40);
            analyzer.record(westProbe, 60);
            final Report report = new Report();
            final Code compiled = compiler.apply(str(query), report);
            final Rec candidate = report.candidates().jvm().get(east).asRec();
            checkEquality(LOG, candidate.at("cost/latency_ns"), jnt(eastCost), true);
            checkEquality(LOG, report.selection().atDirect("mode"), uri(mode), true);
            final boolean home = "local".equals(mode);
            checkEquality(LOG, report.selection().atDirect("choice"), home ? local : east, true);
            final var probe = home ? localProbe : eastProbe;
            final int before = home ? 1 : 2;
            checkEquality(LOG, analyzer.analysis().atDirect(probe.extend("count")), jnt(before), true);
            checkEquality(LOG, machine.processor().apply(compiled).apply(noobj()), jnt(10), true);
            checkEquality(LOG, analyzer.analysis().atDirect(probe.extend("count")), jnt(before + 1), true);
            checkEquality(LOG, Machine.evaluate(compiled), jnt(10), true);
            checkEquality(LOG, compiled.apply(noobj()), jnt(10), true);
            checkEquality(LOG, analyzer.analysis().atDirect(probe.extend("count")), jnt(before + 3), true);
            checkEquality(LOG, Machine.evaluate(query), jnt(10), true);
            final Rec history = analyzer.analysis();
            final long count = List.of(localProbe, eastProbe, westProbe).stream()
                    .mapToLong(key -> history.atDirect(key.extend("count")).intValue()).sum();
            checkEquality(LOG, jnt(count), jnt(8), true);
            compiler.decider().jvm().remove(uri("policy"));
            final Rec unpriced = compiler.decider().apply(report);
            checkEquality(LOG, unpriced.atDirect("selection/choice"), local, true);
            checkEquality(LOG, unpriced.atDirect("selection/cost/latency_ns"), noobj(), true);
            checkEquality(LOG, candidate.at("cost/latency_ns"), jnt(eastCost), true);
            checkPlacement(LOG, placement);
            checkLayout(cluster, layout);
        } finally {
            if (previous == null) compiler.decider().jvm().remove(uri("policy"));
            else compiler.decider().jvm().put(uri("policy"), previous);
            analyzer.reset(localProbe).reset(eastProbe).reset(westProbe);
        }
    }

    /**
     * Seed a vertex of a finite acyclic graph and propagate with decay per edge. Where two paths of
     * different lengths meet, the activation must sum their weights, including one decay factor per hop.
     */
    @Disabled("menu row K awaits test cases")
    @Test
    void test_K_spreading_activation() {
    }

    /**
     * Give two prefixes a reference to the same stored subtree. Change a leaf at the shared target
     * and verify that both prefixes read the new value through their own paths.
     */
    @Test
    void test_L_shared_tail_dag() {
        cluster.node(1).to(Machine.parse("[temp=>18]"), f("/data/new/station"));
        Machine.evaluate("*<//0/data/new/station>.to(<//1/data/new/copy>)");
        Machine.evaluate("/data/new -> [left=>!*<//0/data/new/station>,right=>!*<//0/data/new/station>]");
        checkCodeParseApply(LOG, "</data/new/#>.stored()",
                "[/data/new=>[left=>!*<//0/data/new/station>,right=>!*<//0/data/new/station>]]");
        checkCodeParseApply(LOG, "*/data/new/left >> temp", "18");
        checkCodeParseApply(LOG, "*/data/new/right >> temp", "18");

        checkLayout(cluster, "[</data/new/#>=>[[/data/new/station=>[temp=>18]],[/data/new/copy=>[temp=>18]]]]");
        cluster.node(1).to(jnt(23), f("/data/new/station/temp"));
        checkCodeParseApply(LOG, "*/data/new/left >> temp", "23");
        checkCodeParseApply(LOG, "*/data/new/right >> temp", "23");
        checkCodeParseApply(LOG, "*<//1/data/new/copy/temp>", "18");
        checkLayout(cluster, "[</data/new/#>=>[[/data/new/station=>[temp=>23]],[/data/new/copy=>[temp=>18]]]]");
    }

    /**
     * Right quotient must remove a matching suffix and yield zero on a mismatch. Descending a
     * stored prefix must return the subtree whose leaves answer the corresponding full paths.
     */
    @TestData({
            "//0/data/new/taos -> [temp=>23,wind_kph=>4.5]",
            "//1/data/new -> [taos=>[temp=>23,wind_kph=>4.5]]"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "</data/new/taos/wind_kph> << wind_kph                   % </data/new/taos> % " + TAOS_LAYOUT,
            "</data/new/taos/wind_kph> << temp                       % noobj            % " + TAOS_LAYOUT,
            "<//0/data/new/taos/wind_kph>.lshift(wind_kph).*_ >> wind_kph % 4.5          % " + TAOS_LAYOUT,
            "<//1/data/new/taos/wind_kph>.lshift(wind_kph).*_ >> wind_kph % 4.5          % " + TAOS_LAYOUT,
            "*<//0/data/new> >> taos                                 % [temp=>23,wind_kph=>4.5] % " + TAOS_LAYOUT,
            "*<//1/data/new> >> taos                                 % [temp=>23,wind_kph=>4.5] % " + TAOS_LAYOUT,
            "*<//0/data/new/taos> >> wind_kph                        % *<//0/data/new/taos/wind_kph> % " + TAOS_LAYOUT,
            "*<//1/data/new/taos> >> wind_kph                        % *<//1/data/new/taos/wind_kph> % " + TAOS_LAYOUT,
            "*<//0/data/new/taos> >> humidity                        % noobj            % " + TAOS_LAYOUT,
            "*<//1/data/new/taos> >> humidity                        % noobj            % " + TAOS_LAYOUT
    })
    void test_M_subtree_quotient_and_checked_descent(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    /**
     * Apply overlapping additive writes in opposite orders at two peers. Once both peers have seen
     * the same updates, each affected address must have the same value and multiplicity at both.
     */
    @Disabled("menu row N awaits test cases")
    @Test
    void test_N_additive_crdts_and_calm_writes() {
    }

    /**
     * Subtract one occurrence from a repeated path in a factored sum. Its sibling must survive,
     * the path must disappear when its count reaches zero, and adding the delta back must restore it.
     */
    @TestData({"//0/data/new/paths -> </data/weather/{{2}mesa_ridge,taos}/temp>"})
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            STATION_PATHS + " % {{2}18,23} % [</data/new/#>=>[[/data/new/paths=></data/weather/{{2}mesa_ridge,taos}/temp>],[=>]]]",
            STATION_PATHS + REMOVE_MESA + " % {18,23} % [</data/new/#>=>[[/data/new/paths=></data/weather/{mesa_ridge,taos}/temp>],[=>]]]",
            STATION_PATHS + REMOVE_MESA + REMOVE_MESA + " % 23 % [</data/new/#>=>[[/data/new/paths=></data/weather/taos/temp>],[=>]]]",
            STATION_PATHS + REMOVE_MESA + REMOVE_MESA + RESTORE_MESA + " % {18,23} % [</data/new/#>=>[[/data/new/paths=></data/weather/{mesa_ridge,taos}/temp>],[=>]]]",
            STATION_PATHS + REMOVE_MESA + REMOVE_MESA + RESTORE_MESA + RESTORE_MESA + " % {{2}18,23} % [</data/new/#>=>[[/data/new/paths=></data/weather/{{2}mesa_ridge,taos}/temp>],[=>]]]"
    })
    void test_O_algebraic_deltas_and_refcounting(final String paths, final String expected, final String layout) {
        final Obj stored = Machine.evaluate(paths + ".to(//0/data/new/paths)");
        assertTrue(stored.isUri(), stored::toString);
        checkCodeParseApply(LOG, STATION_PATHS + ".*_", expected);
        checkLayout(cluster, layout);
        checkLayout(cluster, STATION_ROWS);
    }

    /**
     * Delete a prefix whose descendants span both peers. Deleting locally at each owner must give
     * the same remaining structure as deleting from the whole, including a sibling outside the prefix.
     */
    @Disabled("menu row P awaits test cases")
    @Test
    void test_P_distributed_delete_broadcast() {
    }

    /**
     * Subtract a key's diagonal relation from the identity and multiply by a record. The named row
     * must disappear, the other rows must survive, and applying the complement twice must give the same result.
     */
    @Disabled("menu row Q awaits test cases")
    @Test
    void test_Q_relational_key_complement() {
    }

    /**
     * Follow a pure traversal to a stored poly slot, transform its value, and commit through its resolved
     * vid. A fresh read at the original address must see the update and a neighboring slot must retain its value.
     */
    @TestData({
            "//0/data/new/taos -> [temp=>23,wind_kph=>4.5]",
            "//1/data/new -> [taos=>[temp=>23,wind_kph=>4.5]]"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "@<//0/data/new/taos> >> temp + 2 % *<//0/data/new/taos/temp> % 25 % [</data/new/#>=>[[/data/new/taos=>[temp=>25,wind_kph=>4.5]],[/data/new=>[taos=>[temp=>23,wind_kph=>4.5]]]]]",
            "@<//1/data/new> >> taos >> temp + 2 % *<//1/data/new/taos/temp> % 25 % [</data/new/#>=>[[/data/new/taos=>[temp=>23,wind_kph=>4.5]],[/data/new=>[taos=>[temp=>25,wind_kph=>4.5]]]]]"
    })
    void test_R_in_place_anchored_mutation(final String update, final String read, final String expected, final String layout) {
        checkCodeEvaluate(LOG, update, read, expected);
        checkLayout(cluster, layout);
    }

    /**
     * Compose instruction lists as data and fold them to execute. Use order-sensitive steps so that
     * reversing the list before folding produces the answer for the reversed execution order.
     */
    @Disabled("menu row S awaits test cases")
    @Test
    void test_S_staged_and_reversible_programs() {
    }

    /**
     * Compare a literal path, a single-segment wildcard, and a multi-segment wildcard by the paths
     * they accept. Overlapping routes must honor specificity and disjoint patterns must remain incomparable.
     */
    @Disabled("menu row T awaits test cases")
    @Test
    void test_T_pattern_subsumption_and_specificity() {
    }

    /** Share the two 18s: two subtree reads across two owners beat three reads at one owner. */
    @TestData({SEED_SCAN, """
            ~::compiler/decider/apply -> |inst?<=rec(){
              -<[reads=>rshift(reads),workload=>rshift(workload),resources=>rshift(resources),
                 process=>rshift(process),structure=>rshift(structure),observations=>rshift(observations),
                 candidates=>rshift(candidates),objective=>rshift(objective),selection=>-<[
                choice=>rshift(candidates).split()
                  .is(rng().rshift(cost/per_operation/scan/requests).count().gt(0))
                  .order?hop=0(rng().rshift(cost/per_operation/scan/requests)).rshift(0).dom(),
                reason=>'fewest subtree reads']].as(/m/mach/component/compiler/decision::T)
            }
            """})
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            SHARED_TEMPERATURE + " % " + ONE_OWNER + " % left  % " + SCAN_LAYOUT,
            ONE_OWNER + " % " + SHARED_TEMPERATURE + " % right % " + SCAN_LAYOUT
    })
    void test_U_fewest_subtree_reads(final String left, final String right, final String choice, final String layout) {
        checkScanSelection(left, right, choice, "requests", "fewest subtree reads", layout);
    }

    /** Keep the scan at one owner, even though it fetches one more subtree. */
    @TestData({SEED_SCAN, """
            ~::compiler/decider/apply -> |inst?<=rec(){
              -<[reads=>rshift(reads),workload=>rshift(workload),resources=>rshift(resources),
                 process=>rshift(process),structure=>rshift(structure),observations=>rshift(observations),
                 candidates=>rshift(candidates),objective=>[min=>owners],selection=>-<[
                choice=>rshift(candidates).split()
                  .is(rng().rshift(cost/per_operation/scan/requests).count().gt(0))
                  .order?hop=0(rng().rshift(partition/parts/by_owner).rshift(0).rshift(parts).dom().count()).rshift(0).dom(),
                reason=>'fewest owners']].as(/m/mach/component/compiler/decision::T)
            }
            """})
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            SHARED_TEMPERATURE + " % " + ONE_OWNER + " % right % " + SCAN_LAYOUT,
            ONE_OWNER + " % " + SHARED_TEMPERATURE + " % left  % " + SCAN_LAYOUT
    })
    void test_U_fewest_owners(final String left, final String right, final String choice, final String layout) {
        checkScanSelection(left, right, choice, "owners", "fewest owners", layout);
    }

    private void checkScanSelection(final String left, final String right, final String choice, final String objective, final String reason, final String layout) {
        final String layouts = "[wrong=>" + WRONG_TAOS + ",left=>" + left + ",right=>" + right + "]";
        final Rec decision = Machine.evaluate("(*::compiler/structure).decide(" + SCAN_STATIONS
                + ",[mesa_ridge/temp,santa_fe/temp,taos/temp]," + layouts + ")").asRec();
        checkEquality(LOG, decision.type(), T(MACH_DECISION_TID), true);
        // A rec sum drops empty subrecords. These fields must survive the choice of a layout.
        checkEquality(LOG, rec(), decision.atDirect("resources"), true);
        checkEquality(LOG, uri(objective), decision.at("objective/min"), true);
        checkEquality(LOG, uri(choice), decision.at("selection/choice"), true);
        checkEquality(LOG, str(reason), decision.at("selection/reason"), true);
        final Rec winner = decision.atDirect("candidates").asRec().atDirect(choice);
        checkEquality(LOG, rec(), winner.at("validation/mismatches"), true);
        checkEquality(LOG, rec(), winner.at("cost/setup"), true);
        checkEquality(LOG, Machine.evaluate(SCAN_STATIONS), Machine.evaluate(winner.atDirect("code").asCode()), true);
        checkLayout(cluster, layout);
    }

    /**
     * Give equivalent layouts an explicit cost. Verify that sharing identical subtrees preserves
     * every leaf read and that the optimizer chooses the least-cost layout among the candidates.
     */
    @TestData({
            "//0/data/new/first -> [temp=>18,unit=>celsius]",
            "//1/data/new/copy -> [temp=>18,unit=>celsius]",
            "//1/data/new/last -> [temp=>23,unit=>celsius]"
    })
    @Test
    void test_U_minimal_automaton_and_layout_optimizer() {
        checkLayout(cluster, "[</data/new/#>=>[[/data/new/first=>[temp=>18,unit=>celsius]],"
                + "[/data/new/copy=>[temp=>18,unit=>celsius],/data/new/last=>[temp=>23,unit=>celsius]]]]");
        final String reference = "[a=>[temp=>18,unit=>celsius],b=>[temp=>18,unit=>celsius],c=>[temp=>23,unit=>celsius]]";
        final String traversals = "[a/temp,a/unit,b/temp,b/unit,c/temp,c/unit,c/,<+/temp>]";
        final String copied = "[a=>//0/data/new/first,b=>//1/data/new/copy,c=>//1/data/new/last]";
        final String shared = "[a=>//0/data/new/first,b=>//0/data/new/first,c=>//1/data/new/last]";
        final String collapsed = "[a=>//0/data/new/first,b=>//0/data/new/first,c=>//0/data/new/first]";
        final String swapped = "[a=>//1/data/new/last,b=>//0/data/new/first,c=>//0/data/new/first]";
        final String decide = "(*::compiler/structure).decide(" + reference + "," + traversals + ",";
        final var failed = fail("row U subtree unavailable");
        final Rec decision = Machine.evaluate(decide + "[failed=>[a=><" + failed.vid() + ">],copied=>" + copied
                + ",shared=>" + shared + ",tied=>" + shared
                + ",collapsed=>" + collapsed + ",swapped=>" + swapped + "])").asRec();
        checkEquality(LOG, decision.type(), T(MACH_DECISION_TID), true);
        checkEquality(LOG, decision.at("selection/choice"), uri("shared"), true);
        checkEquality(LOG, decision.at("selection/reason"),
                str("fewest subtree reads per scan among layouts preserving the required traversals"), true);
        final Rec candidates = decision.atDirect("candidates");
        final PartitionReport selected = decision.atDirect("selection/partition");
        checkEquality(LOG, selected.size().atDirect("key_count"), jnt(3), true);
        final var owners = selected.cut(2, uri("by_owner"));
        checkEquality(LOG, jnt(owners.count()), jnt(2), true);
        checkEquality(LOG, owners.jvm().getFirst().asRec().atDirect("place"), uri("//0"), true);
        checkEquality(LOG, owners.jvm().getFirst().asRec().atDirect("ref").asInst().arg(0), uri("//0/data/new/first"), true);
        checkEquality(LOG, jnt(selected.cut(3, uri("by_owner")).count()), jnt(0), true);
        final var cut = selected.cut(2);
        checkEquality(LOG, jnt(cut.count()), jnt(2), true);
        final PartitionReport first = cut.jvm().getFirst().as();
        checkEquality(LOG, first.ref().asInst().arg(0), uri("//0/data/new/first"), true);
        checkEquality(LOG, first.size().atDirect("key_count"), jnt(2), true);
        final Rec a = first.parts(uri("a")).jvm().getFirst().asRec();
        final Rec b = first.parts(uri("b")).jvm().getFirst().asRec();
        checkEquality(LOG, a.atDirect("key"), uri("a"), true);
        checkEquality(LOG, b.atDirect("key"), uri("b"), true);
        checkEquality(LOG, a.atDirect("ref"), b.atDirect("ref"), true);
        final Rec locations = candidates.atDirect("shared/decompositions/by_location");
        final Rec sharedSubtree = locations.jvm().get(uri("//0/data/new/first")).asRec();
        final Rec copiedKey = candidates.atDirect("copied/decompositions/by_key/b");
        final Rec common = Report.Decomposition.sharedMembers(sharedSubtree, copiedKey);
        checkEquality(LOG, common.atDirect("b/left").lstValue().getFirst().asInst().arg(0), uri("//0/data/new/first"), true);
        checkEquality(LOG, common.atDirect("b/right").lstValue().getFirst().asInst().arg(0), uri("//1/data/new/copy"), true);
        checkEquality(LOG, common.atDirect("a"), noobj(), true);
        checkEquality(LOG, candidates.at("failed/cost/per_operation"), rec(), true);
        checkEquality(LOG, candidates.at("failed/validation/errors").recValue().get(uri(failed.vid())),
                str(failed.message()), true);
        failed.caught();
        checkEquality(LOG, candidates.at("tied/cost/per_operation/scan/requests"), jnt(2), true);
        checkEquality(LOG, candidates.at("copied/cost/per_operation/scan/requests"), jnt(3), true);
        checkEquality(LOG, candidates.at("shared/cost/per_operation/scan/requests"), jnt(2), true);
        checkEquality(LOG, candidates.at("shared/analysis/requests"), Machine.evaluate("counter::2"), true);
        checkEquality(LOG, candidates.at("collapsed/analysis/requests"), Machine.evaluate("counter::1"), true);
        checkEquality(LOG, candidates.at("collapsed/cost/per_operation"), rec(), true);
        final Rec swappedMismatches = candidates.at("swapped/validation/mismatches");
        checkEquality(LOG, swappedMismatches.recValue().get(uri("c/")),
                rec("expected", Machine.evaluate("c=>[temp=>23,unit=>celsius]"),
                        "actual", Machine.evaluate("c=>[temp=>18,unit=>celsius]")), true);
        checkEquality(LOG, swappedMismatches.recValue().getOrDefault(uri("+/temp"), noobj()), noobj(), true);
        final Rec mismatches = candidates.at("collapsed/validation/mismatches");
        checkEquality(LOG, mismatches.recValue().get(uri("c/temp")), rec("expected", jnt(23), "actual", jnt(18)), true);
        checkEquality(LOG, candidates.at("shared/validation/mismatches"), rec(), true);
        checkEquality(LOG, Machine.evaluate(candidates.atDirect("shared").asRec().atDirect("code").asCode()),
                Machine.evaluate(reference), true);
        final Rec rejected = Machine.evaluate("(*::compiler/structure).decide(" + reference
                + ",[<+/temp:T>],[swapped=>" + swapped + "])").asRec();
        final Rec tagged = rejected.at("candidates/swapped/validation/mismatches").recValue().get(uri("+/temp:T")).asRec();
        checkEquality(LOG, tagged.atDirect("expected"),
                Machine.evaluate("{a=>[T=>temp=>18],b=>[T=>temp=>18],c=>[T=>temp=>23]}"), true);
        checkEquality(LOG, rejected.atDirect("selection"), noobj(), true);
    }

    /**
     * Split a reference graph by the owners of both endpoints. Local references must fall in diagonal
     * blocks, cross-peer references in off-diagonal blocks, and summing the blocks must recover the graph.
     */
    @Disabled("menu row V awaits test cases")
    @Test
    void test_V_peirce_block_partitioning() {
    }

    /**
     * Divide a single entry's multiplicity unevenly between two peers. Verify each local share
     * and that their sum restores the original entry with its full coefficient.
     */
    @TestData({
            "//0/data/new/station -> [temp=>{2}18]",
            "//1/data/new/station -> [temp=>{3}18]"
    })
    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "from?hop=0(//0/data/new/station/temp)  % {2}18 % " + POINT_SHARES,
            "from?hop=0(//1/data/new/station/temp)  % {3}18 % " + POINT_SHARES,
            "*<//{0,1}/data/new/station/temp>       % {5}18 % " + POINT_SHARES,
            "*<//{0,1}/data/new/station/temp>.sum() % 90    % " + POINT_SHARES
    })
    void test_W_point_share_load_balancing(final String code, final String expected, final String layout) {
        checkCodeParseApply(LOG, code, expected);
        checkLayout(cluster, layout);
    }

    /** Swapping owners preserves the logical coefficient while violating the declared layout on both peers. */
    @TestData({"//0/data/new/station -> [temp=>{3}18]", "//1/data/new/station -> [temp=>{2}18]"})
    @Test
    void testLayoutRejectsSwappedShares() {
        checkCodeParseApply(LOG, "*<//{0,1}/data/new/station/temp>.sum()", "90");
        checkLayout(cluster, "[</data/new/#>=>[[/data/new/station=>[temp=>{3}18]],[/data/new/station=>[temp=>{2}18]]]]");
        final var mismatch = assertThrows(MultipleFailuresError.class, () -> checkLayout(cluster, POINT_SHARES));
        assertEquals(2, mismatch.getFailures().size());
    }

    /**
     * Interleave two sorted lists with equal keys, preserving each input's order and multiplicity.
     * Taking the first k after merging must agree with merging the local first k and taking k again.
     */
    @Disabled("menu row X awaits test cases")
    @Test
    void test_X_sorted_merge_and_interleaving() {
    }

    /**
     * Read through a wildcard host and compare with the sum of the named peer reads. In a two-hop
     * address the second name must resolve at the first peer. Exercise a crossroads at that peer as well.
     */
    @Disabled("menu row Y awaits test cases")
    @Test
    void test_Y_cluster_hosts_hops_and_crossroads() {
    }

    /**
     * Compare a read addressed to a peer with moving the frame there and reading locally. Push a
     * record to a trailing-slash address and verify at the destination that the merge preserves sibling entries.
     */
    @Disabled("menu row Z awaits test cases")
    @Test
    void test_Z_data_and_frame_mobility() {
    }
}
