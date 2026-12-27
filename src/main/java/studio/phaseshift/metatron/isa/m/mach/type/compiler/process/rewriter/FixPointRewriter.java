/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.mach.type.compiler.process.rewriter;

import static studio.phaseshift.metatron.Tokens.PROCESS;
import static studio.phaseshift.metatron.Tokens.COUNT;
import static studio.phaseshift.metatron.Tokens.IN;
import static studio.phaseshift.metatron.Tokens.MAX;
import static studio.phaseshift.metatron.Tokens.OUT;
import static studio.phaseshift.metatron.Tokens.REWRITE;
import static studio.phaseshift.metatron.Tokens.TIME;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.BRANCH_INST_TID;
import static studio.phaseshift.metatron.isa.m.mach.machInstSet.MACH_FIXPOINT_REWRITER_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MCode.code;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.decider.Report;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Rewriter;

import static studio.phaseshift.metatron.Tokens.PASS;
import static studio.phaseshift.metatron.Tokens.RULES;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import studio.phaseshift.metatron.isa.m.type.Code;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.BranchInst;
import studio.phaseshift.metatron.isa.m.type.impl.MCode;
import studio.phaseshift.metatron.util.MTronException;

/*
 * FixPointRewriter — the concrete {@code fixpoint_rewriter::T}: rewrites code to a fixpoint over the
 * rewrite rules. It carries the whole rewrite algorithm — the {@code max} rec entry (default 1) is
 * the convergence window, i.e. the number of stable passes before the fixpoint is accepted.
 * <p>
 * The rules are ordered once per vocabulary and remembered ({@code Rewriter.Helper.sort}), so the pass
 * looks their applied order up rather than re-deriving it for every code value.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class FixPointRewriter extends AbstractRewriter {

    private static final FixPointRewriter INSTANCE =
            new FixPointRewriter(mutableMap(), MACH_FIXPOINT_REWRITER_TID, null);

    public static FixPointRewriter single() {
        return INSTANCE;
    }

    public FixPointRewriter() {
        this(mutableMap(), MACH_FIXPOINT_REWRITER_TID, null);
    }

    public FixPointRewriter(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
    }

    /**
     * The meters' roots, parsed once: a rule's keys extend the profile's {@code rewrite} and the analyzer's
     * {@code process/rewrite/rules} by its name, each with its time, in and out ({@link #recordRule}), where every pass
     * parsed both roots again.
     */
    private static final fURI PROFILED = f(REWRITE);
    private static final fURI ANALYZED = f(PROCESS).extend(REWRITE).extend("rules");
    private static final fURI PASSES = f(PROCESS).extend(REWRITE).extend("passes");

    private static void recordRule(final Analyzer analyzer, final fURI rule, final int in, final int out, final long elapsed) {
        analyzer.record(rule.extend(TIME), elapsed);
        analyzer.incr(rule.extend(IN), in);
        analyzer.incr(rule.extend(OUT), out);
    }

    @Override
    public Code apply(final Obj code) {
        final Code c = code.asCode();
        final AtomicReference<Code> rewritten = new AtomicReference<>(c);
        // A PASS THAT CHANGES NOTHING ENDS THE FIXPOINT (Marko, 2026-12-24: "try it. see what fails, see what slows
        // down"; nothing failed, and the rewrite stage ran 23% faster): a pass is unchanged when its instructions equal
        // what it was handed, args included. The code's hash skips them (Inst hashes its tid and vid), so an args-only
        // rewrite (a branch's members, a predicate) read as unchanged, and a second pass stood guard
        List<Inst> last = List.copyOf(c.codeValue());
        int done = this.at(MAX).orElse(jnt(1)).intValue().intValue();
        final Report report = Report.current();
        final boolean recording = report != Report.NoopReport.INSTANCE;
        while (done != 0) {
            // THE RULES ARE THIS REWRITER'S OWN (rewrites()): by default they come from INSTRUCTION MEMORY, not from
            // the data index — the machine's own instset is the union of every ISA this frame uses (own level, its
            // imports, the enclosing machine's), so a rewrite declared in a child applies in that child and dies with
            // its frame, and an ISA no longer has to be a registered space for its rules to fire. A refinement may name
            // another set. THE ORDER IS WHAT THE RULES DECLARE (?pre, ?post, ?zindex), memoized per rule set
            // (Rewriter.Helper.sort): this method runs once per value AND once per branch member it descends into.
            final List<Inst> rules = Rewriter.Helper.sort(this.rewrites());
            // a PROFILED run measures each rule, keyed by its leaf name: its time, and the instructions it took in and
            // gave back (rewrite/<rule>/time, in, out) -- the reduction profile() reports
            final Analyzer profile = Analyzer.PROFILE.get();
            final Analyzer analyzer = Rewriter.Helper.ANALYZER.isBound() ? Rewriter.Helper.ANALYZER.get() : null;
            if (null != analyzer) analyzer.incr(PASSES, 1);
            final List<Obj> observations = recording ? new ArrayList<>(rules.size()) : List.of();
            rules.forEach(r -> {
                // this.logger().warn("rewrite: %s", r);
                // this.logger().warn("code: %s", rewritten.get());
                final long t0 = recording ? System.nanoTime() : Analyzer.Helper.start(null != profile ? profile : analyzer);
                final Code before = rewritten.get();
                // capture the inst count BEFORE apply: rewriters mutate the code in place
                // (selfJVM), so reading before.size() after the fact reports the post size.
                final int in = before.codeValue().size();
                final List<Inst> input = null == analyzer && !recording ? List.of() : List.copyOf(before.codeValue());
                final Obj out = r.apply(before);
                final long elapsed = null == profile && null == analyzer && !recording ? 0 : System.nanoTime() - t0;
                if (out.isCode()) rewritten.set(out.asCode());
                else if (out.isObjInst())
                    // a mtron rule can collapse a chain to one instruction
                    rewritten.set(MCode.of(out.asInst().insts(), before.tid(), before.vid()));
                if (recording)
                    observations.add(rec("rule", uri(r.tid()), IN, jnt(in), OUT, jnt(rewritten.get().codeValue().size()),
                                         "changed", bool(!input.equals(rewritten.get().codeValue())), "time_ns", jnt(elapsed)));
                if (null != profile || null != analyzer) {
                    final int size = rewritten.get().codeValue().size();
                    if (null != profile) recordRule(profile, PROFILED.extend(r.tid().name()), in, size, elapsed);
                    if (null != analyzer) {
                        final fURI path = ANALYZED.extend(r.tid().name());
                        recordRule(analyzer, path, in, size, elapsed);
                        if (!input.equals(rewritten.get().codeValue())) analyzer.incr(path.extend(COUNT), 1);
                    }
                }
            });
            // bottom-up after the pass: the rules are flat on the top-level chain, so a call-type inst argument
            // — a branch's member, a map's function — is rewritten by the very same rules before the top-level
            // pass sees it, and the fixpoint iterates over a branch that carries a branch. Recursion is
            // strictly descending (an argument is a proper sub-code), so it terminates.
            if (recording)
                report.record(PROCESS, PASS, uri(this.tid()), lst(observations), rec(RULES, jnt(observations.size())));
            // A PASS THAT REWROTE A MEMBER IS NO UNCHANGED PASS: a member a rule rewrote in place leaves its branch equal to
            // the one it was (the same member object, its instructions swapped), so the rules run again over the members
            final Code descended = descend(rewritten.get());
            final boolean members = descended != rewritten.get();
            rewritten.set(descended);
            final List<Inst> now = List.copyOf(descended.codeValue());
            if (!members && last.equals(now)) done--;
            last = now;
        }
        return rewritten.get();
    }

    /**
     * The same rules, one level down into the additive members: branch is the code ring's additive op, and its
     * members are the one place like terms compose, so a member that is itself a call is rewritten to the
     * fixpoint by {@link #apply} before the top-level pass groups the members (a branch that carries a branch
     * reduces itself first). Only the members of branch insts are descended into — the arguments of every other
     * inst stay exactly as written, because the chain rules are not compositional over a derivation's slots.
     * A branch whose members all come back unchanged keeps its object identity, and a member that came in as an
     * inst stays an inst (a single-instruction rewrite unwraps back to its inst). A MEMBER A RULE REWROTE IN PLACE IS A
     * CHANGED MEMBER (2026-12-24): {@code selfJVM} swaps a code's instructions and keeps the code, so the member comes
     * back as itself, and its branch is built again, so the pass counts as changed. The compile still holds the walk
     * such a member was before (open: AbstractTbleSpaceTest.testABranchMembersPlanRuns). A MEMBER CHANGES BY VALUE,
     * NEVER BY IDENTITY (2026-12-26): it is changed when it, or the instructions it held, are not equal to what they
     * were, args included, as a pass is unchanged when its instructions equal what it was handed ({@link #apply}). An
     * equal copy is no change: {@link #apply} wraps a rule's instruction answer in a code through {@code Call#insts()},
     * which clones a lone instruction, so a member of one instruction a rule answered as it stood (an update,
     * {@code >>=}, that matched nothing) came back equal and distinct, and counted by identity it changed on every pass
     * and the fixpoint never ended (InstSetTest$ModuleRuntime.buildsFromAPeerSpace). A LAYOUT'S HOME LANE IS COMPILED
     * WHERE IT RUNS, as every lane is: its lane's thread evaluates it ({@code BranchInst#lane}), so the master leaves it
     * as written. A rewrite here would hide what the layout's readers read off it, a seeded lane's own
     * {@code start(part)} (profile() wrapped it, and law_shard planned it into a layout of its own).
     */
    private Code descend(final Code code) {
        boolean changed = false;
        final List<Inst> out = new ArrayList<>(code.insts().size());
        for (final Inst inst : code.insts()) {
            if (!BRANCH_INST_TID.equals(inst.tid().basePath()) || 0 == inst.args().count()) {
                out.add(inst);
                continue;
            }
            final List<Obj> args = inst.args().elements().toList();
            // a layout its lanes refuse (a split it cannot perform) is descended as written: it refuses where it runs
            List<BranchInst.Lane> lanes;
            try {
                lanes = BranchInst.isLayout(inst) && !inst.args().isRec() ? BranchInst.lanes(inst) : null;
            } catch (final MTronException e) {
                lanes = null;
            }
            final List<Obj> built = new ArrayList<>(args.size());
            boolean argChanged = false;
            for (int i = 0; i < args.size(); i++) {
                final Obj arg = args.get(i);
                if (null != lanes && lanes.get(i).home()) {
                    built.add(arg);
                    continue;
                }
                // A MEMBER REWRITTEN TO NOTHING IS THE UNIT, NEVER THE ZERO: neg().neg() and plus(0) do nothing to an
                // obj, so the empty code is 1, id() (tryToInst), the path that passes its obj on, where noobj, the 0,
                // kills it (1.branch(id(),neg(),neg().neg()) answered {1,-1}). As id() it is a like term of an id()
                // beside it, so the two collapse and bulk: id{2}() (Marko, 2026-11-10: a rewrite also aligns a member
                // with its parallel branches)
                final List<Inst> was = arg.isCode() ? List.copyOf(arg.asCode().codeValue()) : List.of();
                final Code rewritten = arg.isCall() && 0 < arg.asCall().insts().size() ? apply(arg) : null;
                final Obj next = null == rewritten ? arg : rewritten.tryToInst();
                final List<Inst> now = arg.isCode() ? arg.asCode().codeValue() : List.of();
                // A MEMBER CHANGES BY VALUE, NEVER BY IDENTITY: an instruction a rule answers comes back a copy
                // (apply), and a copy counted as a change changed every pass. The same instruction is compared by
                // identity first, so a member no rule touched costs no equals
                if (!Objects.equals(arg, next) || was.size() != now.size() || IntStream.range(0, now.size())
                        .anyMatch(k -> was.get(k) != now.get(k) && !was.get(k).equals(now.get(k))))
                    argChanged = true;
                built.add(next);
            }
            if (argChanged) {
                changed = true;
                out.add(inst.args(lst(built)));
            } else out.add(inst);
        }
        return changed ? code(out) : code;
    }
}
