import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.network.PeerCluster;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.*;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** Compile and execute addressed sums on an isolated home machine and two WebSocket peers. */
public final class SumDecisionExample {
    public static void main(final String[] args) {
        BootLoader.BOOTING = true;
        BootLoader.TESTING = true;
        BootLoader.load(rec());
        InstSet.importInstSet(f("/m/web"));
        try (PeerCluster peers = PeerCluster.build(2).wsServers().prefixes(f("//east"), f("//west")).create()) {
            final fURI east = peers.node(1).authority().origin();
            final fURI west = peers.node(2).authority().origin();
            final Rec routes = rec(uri("/data/copies"), uri(f("//east/n/copy").plus(f("//west/n/copy"))));
            final memSpace space = memSpace.of(rec("pattern", uri("/data/#"), "route", routes), f("::mem/space/data"));
            try {
                for (int n = 1; n <= 4; n++) Machine.write(f("/data/home/" + n), jnt(n));
                for (int n = 1; n <= 4; n++) {
                    for (int peer = 1; peer <= 2; peer++) peers.node(peer).to(jnt(n), f("/n/copy/" + n));
                    peers.node(n <= 2 ? 1 : 2).to(jnt(n), f("/n/part/" + n));
                }
                // Illustrative latency estimates in ns. The actual programs run on these three machines.
                final Rec owners = rec(uri(east), lane(10), uri(west), lane(20));
                run("/data/home/+", "local", 90, owners);
                run("/data/copies/+", "single_owner", 90, owners);
                run("/data/copies/+", "local", 15, owners);
                run("//{east,west}/n/part/+", "multiple_owners", 90, owners);

                // Sample each legal alternative once. Subsequent reports use only completed runs.
                Machine.current().compiler().decider().jvm().put(uri("policy"), uri("sum/{{2}owner_history,peer_history}/single_owner"));
                run("/data/copies/+", "local", 1, owners);
                run("/data/copies/+", "single_owner", 90, owners);
                run("/data/copies/+", "single_owner", 90, rec(uri(east), lane(20), uri(west), lane(10)));
                final Report learned = new Report();
                final Code next = Machine.current().compiler().apply(str("from?int{*}<=(</data/copies/+>).sum()"), learned);
                final Obj answer = Machine.current().processor().apply(next).apply(noobj());
                System.out.println("observed choice = " + learned.selection().atDirect("choice") + ", evidence = "
                        + learned.selection().atDirect("evidence") + ", result = " + answer);
                if (!answer.equals(jnt(10)) || learned.selection().atDirect("evidence").asRec().isEmpty())
                    throw new IllegalStateException("Expected a measured choice and 10: " + learned.selection());
            } finally {
                space.close();
            }
        } finally {
            BootLoader.close();
        }
    }

    private static Rec lane(final long sum) {
        return rec("dispatch_ns", jnt(5), "read_ns", jnt(10), "sum_ns", jnt(sum), "return_ns", jnt(5));
    }

    private static void run(final String address, final String mode, final long localRead, final Rec owners) {
        final Rec estimates = rec("local", rec("read_ns", jnt(localRead), "sum_ns", jnt(10)),
                                  "owners", owners, "combine_ns", jnt(2));
        final Report report = new Report().sumEstimates(uri(address), estimates);
        final String query = "from?int{*}<=(<" + address + ">).sum()";
        final Machine machine = Machine.current();
        final Code compiled = machine.compiler().apply(str(query), report);
        final Rec selected = report.selection();
        final Obj value = machine.processor().apply(compiled).apply(noobj());
        System.out.println(query + " -> " + selected.atDirect("mode") + " (" + selected.at("cost/latency_ns")
                + " ns), code = " + selected.atDirect("code") + ", result = " + value);
        if (!uri(mode).equals(selected.atDirect("mode")) || !value.isInt() || value.intValue() != 10)
            throw new IllegalStateException("Expected " + mode + " and 10. Candidates: " + report.candidates());
    }
}
