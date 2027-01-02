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

package studio.phaseshift.metatron.algebra.rewrite;

import com.google.common.base.Objects;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.impl.MRec;
import studio.phaseshift.metatron.util.Tuple;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import static studio.phaseshift.metatron.isa.m.mInstSet.REWRITER_TYPE_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class RewriterBuilder extends MRec {

    protected final List<Inst> sourceInsts;
    protected List<Inst> matchInsts;
    protected List<Tuple.Pair<Inst, Integer>> matchChainPairs = List.of();
    protected Predicate<List<Inst>> matchPredicate = null;
    protected boolean repeat = false;
    protected boolean matchC = true;
    public List<fURI> allow = new ArrayList<>();
    public List<fURI> disallow = new ArrayList<>();

    private RewriterBuilder(final List<Inst> sourceInsts) {
        // no-arg super() + self() skips MObj's objCheckAndSave (a full type test) — a Rewriter
        // is a throwaway matcher created once per rule application, never serialized or read back,
        // so re-validating its REWRITER_TYPE rec on the hot path is pure waste.
        super();
        this.self(mutableMap(), REWRITER_TYPE_TID, null);
        this.sourceInsts = sourceInsts;
    }

    public static RewriterBuilder search(final List<Inst> sourceInsts) {
        return new RewriterBuilder(sourceInsts);
    }

    public RewriterBuilder match(final List<Inst> matchInsts, final Predicate<List<Inst>> predicate) {
        this.matchInsts = matchInsts;
        this.matchPredicate = predicate;
        return this;
    }

    public RewriterBuilder match(final List<Inst> matchInsts) {
        this.matchInsts = matchInsts;
        return this;
    }

    /**
     * Match a chain of {@code (inst, min-chain-length)} pairs — the general form of a
     * sequential match, where {@code <inst, 1>} is the single-inst case.  A chain matches
     * a maximal run of each {@code inst} of length at least its minimum, so {@code <rshift, 2>}
     * matches two or more consecutive rshift instructions.  Consume with {@link #rewriteChain}.
     * (Varargs so it doesn't erase-clash with {@link #match(List)}.)
     */
    public RewriterBuilder match(final Tuple.Pair<Inst, Integer>... matchPairs) {
        this.matchChainPairs = List.of(matchPairs);
        return this;
    }

    public RewriterBuilder repeat() {
        this.repeat = true;
        return this;
    }


    public RewriterBuilder matchCC() {
        this.matchC = true;
        return this;
    }

    public boolean allow(final Inst rewrite) {
        return this.allow.stream().anyMatch(id -> Inst.Helper.matchesSignature(rewrite.tid(), id)) && this.disallow.stream().noneMatch(id -> Inst.Helper.matchesSignature(rewrite.tid(), id));
    }


    private static boolean instsMatch(final Inst match, final Inst source) {
        // THE OPERATION DECIDES, NOT THE CONTRACT'S WRITTEN FORM: a tid carrying `args` declares its argument types, and
        // that must not stop a rule from matching the operation (a rewrite fires on what the instruction DOES).
        if (!Inst.Helper.operationTid(source.tid()).test(Inst.Helper.operationTid(match.tid())))
            return false;
        /*if(!source.dom().test(match.dom()))
            return false;
        if(!source.rng().test(match.rng()))
            return false;*/
        // A SPAN IS A RUN OF THE OPERATION, NOT THE OPERATION: {2}count() is count().count(), so a pattern step matches
        // a source step only at the same span. fURI.test judges the point (within the pattern's), never the span, and
        // sql_where_count took isa(...).{2}count() as one count: 5 where the traversal answers 1.
        if (!source.tid().s().equals(match.tid().s()))
            return false;
        if (match.args().isEmpty())
            return true;
        if (match.args().count() != source.args().count())
            return false;
        for (int i = 0; i < match.args().count(); i++) {

            Obj matchArg = match.arg(i);
            final Obj sourceArg = source.arg(i);
            //if( sourceArg.isNoObj() && matchArg.isNoObj())
            // return false;
            if (matchArg.isObjCall()) {
                //if (matchArg.isCall())
                //  matchArg = matchArg.apply(sourceArg);
                if (!sourceArg.test(matchArg))
                    return false;
            } else if (!source.arg(i).tid().basePath().equals(match.arg(i).tid().basePath()))
                return false;
            //if (!source.arg(i).test(match.arg(i))) // TODO: why is this matching on map
            //    return false;
        }
        return true;
    }

    public List<Inst> rewrite(final Function<Map<Inst, Inst>, List<Inst>> rewriteFunc) {
        List<Inst> current = this.sourceInsts;
        if (this.matchPredicate != null && !this.matchPredicate.test(this.matchInsts))
            return current;
        List<Inst> last = List.of();
        while (!Objects.equal(current, last)) {
            last = current;
            current = internalRewrite(this.matchInsts, current, rewriteFunc);
            if (!this.repeat)
                break;
        }
        return current;
    }

    /**
     * Rewrite a {@link #match(Tuple.Pair...) chain} of instructions: each maximal run of a
     * pair's inst (length at least its minimum) is passed whole to the function.  Unlike the
     * map-based {@link #rewrite(Function)}, a chain may repeat the same inst — the map can't
     * hold duplicate pattern keys, but a run can.
     */
    public List<Inst> rewriteChain(final Function<List<Inst>, List<Inst>> rewriteFunc) {
        List<Inst> current = this.sourceInsts;
        List<Inst> last = List.of();
        while (!Objects.equal(current, last)) {
            last = current;
            current = internalChainRewrite(this.matchChainPairs, current, rewriteFunc);
            if (!this.repeat)
                break;
        }
        return current;
    }

    private static List<Inst> internalChainRewrite(final List<Tuple.Pair<Inst, Integer>> pairs,
                                                   final List<Inst> source,
                                                   final Function<List<Inst>, List<Inst>> rewriteFunc) {
        final List<Inst> out = new ArrayList<>();
        int i = 0;
        while (i < source.size()) {
            int cursor = i;
            final List<Inst> matched = new ArrayList<>();
            boolean ok = true;
            for (final Tuple.Pair<Inst, Integer> pair : pairs) {
                final int runStart = cursor;
                while (cursor < source.size() && instsMatch(pair.get0(), source.get(cursor)))
                    cursor++;
                if (cursor - runStart < pair.get1()) {
                    ok = false;
                    break;
                }
                matched.addAll(source.subList(runStart, cursor));
            }
            if (ok) {
                out.addAll(rewriteFunc.apply(matched));
                i = cursor;
            } else {
                out.add(source.get(i));
                i++;
            }
        }
        return out;
    }


    private static List<Inst> internalRewrite(final List<Inst> matchInsts, final List<Inst> sourceInsts, final Function<Map<Inst, Inst>, List<Inst>> rewriteFunc) {
        final Map<Inst, Inst> matchMap = new LinkedHashMap<>();
        final List<Inst> newInsts = new ArrayList<>();
        if (matchInsts.size() > sourceInsts.size())
            return sourceInsts;
        for (int i = 0; i < sourceInsts.size(); i++) {
            if (matchInsts.size() > (sourceInsts.size() - i)) {
                newInsts.add(sourceInsts.get(i));
                continue;
            }
            final List<Inst> subSource = sourceInsts.subList(i, i + matchInsts.size());
            boolean found = true;
            for (int j = 0; j < matchInsts.size(); j++) {
                if (!instsMatch(matchInsts.get(j), subSource.get(j))) { // TWWEAK
                    newInsts.add(sourceInsts.get(i));
                    found = false;
                    matchMap.clear();
                    break;
                } else {
                    matchMap.put(matchInsts.get(j), subSource.get(j));
                }
            }
            if (found) {
                newInsts.addAll(rewriteFunc.apply(matchMap));
                i = i + matchInsts.size() - 1;
            }
        }
        return newInsts;
    }
}
